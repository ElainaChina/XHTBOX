---
title: 测试与签名
description: 插件的单元测试配置、Ed25519 签名密钥生成与 CI 配置、签名校验与问题排查。
outline: deep
---

# 测试与签名

插件在用户能运行它之前要过两道关：你写的测试，以及证明发布者身份、防止包被修改的 Ed25519 签名。本页同时覆盖二者。

## 单元测试

插件是 Android 应用模块，因此单元测试放在 `src/test/kotlin`，在 JVM 上用 JUnit 4 运行。在模块中添加测试依赖：

```kotlin
dependencies {
    testImplementation("io.github.sadami3066.sora:plugin-api:2.0.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
    testImplementation(platform("androidx.compose:compose-bom:2026.03.00"))
    testImplementation("androidx.compose.runtime:runtime")
    testImplementation("androidx.compose.ui:ui")
    testImplementation("androidx.compose.foundation:foundation")
    testImplementation("androidx.compose.material3:material3")
}
```

运行测试：

```bash
./gradlew :testDebugUnitTest
```

官方插件仓库用 `./scripts/check.sh` 对所有模块执行测试、签名与校验；CI 对拉取请求执行同样的任务。

### 测试什么

| 范围 | 方法 |
|---|---|
| 纯逻辑 | 把格式化、解析、提示词文本与状态转换抽成顶层函数，直接测试 |
| 本地化文案 | 对每种语言各调用一次并断言语言特定片段；断言英文输出中不含中文字符 |
| 工具行为 | 用 `pluginTool(...)` 构建工具，在 `runTest` 中用伪造的 `PluginToolCall` 执行 |
| 依赖宿主的代码 | 把宿主调用藏在自己的接口后面，或实现一个伪造的 `PluginHost` |
| JSON 负载 | 解析 `PluginToolResult.details`/卡片 payload 并断言期望键 |

示例：通过真实工厂与伪造调用测试工具。

```kotlin
import io.github.sadami3066.sora.plugin.api.PluginRunSignal
import io.github.sadami3066.sora.plugin.api.PluginToolCall
import io.github.sadami3066.sora.plugin.api.PluginToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

private class FakeCall(
    override val args: kotlinx.serialization.json.JsonObject,
    override val sessionId: String = "test-session",
) : PluginToolCall {
    override val callId: String = "call-1"
    override val signal: PluginRunSignal? = PluginRunSignal.None
    val partials = mutableListOf<PluginToolResult>()
    override fun partial(result: PluginToolResult) {
        partials += result
    }
}

class GreetingToolTest {
    private val tool = greetingTool()

    @Test
    fun greetsTheProvidedName() = runTest {
        val call = FakeCall(buildJsonObject { put("name", "Ada") })
        val result = tool.execute(call)
        assertEquals("Hello, Ada!", result.text)
        assertEquals(false, result.isError)
    }

    @Test
    fun reportsMissingNameAsError() = runTest {
        val result = tool.execute(FakeCall(buildJsonObject { }))
        assertEquals(true, result.isError)
    }
}
```

### 伪造宿主

`PluginHost` 有五个属性与 36 个服务访问器。实现测试用到的部分，其余抛出 `PluginServiceUnavailable`：

```kotlin
import android.content.Context
import io.github.sadami3066.sora.plugin.api.*
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

internal open class FakeHost : PluginHost {
    override val manifest: PluginManifest get() = unavailable("manifest")
    override val context: Context get() = unavailable("context")
    override val dataDir: File get() = unavailable("dataDir")
    override val assetsDir: File get() = unavailable("assetsDir")
    override val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    override fun text(source: LocalizedText, vararg args: Any): String = source.resolve("en") ?: ""

    override fun logs(): LogService = object : LogService {
        override fun log(level: PluginLogLevel, message: String, error: Throwable?) = Unit
    }

    override fun settings(): PluginSettingsService = InMemorySettings()

    override fun linux(): LinuxService = unavailable("linux")
    override fun screen(): ScreenService = unavailable("screen")
    // ... 其余访问器同理

    private fun unavailable(name: String): Nothing = throw PluginServiceUnavailable(name)
}

class InMemorySettings : PluginSettingsService {
    private val values = mutableMapOf<String, String>()
    override suspend fun get(key: String): String? = values[key]
    override suspend fun put(key: String, value: String) { values[key] = value }
    override suspend fun remove(key: String) { values.remove(key) }
    override suspend fun clear() { values.clear() }
    override suspend fun keys(): Set<String> = values.keys
    override suspend fun snapshot(): Map<String, String> = values.toMap()
    override suspend fun getJson(key: String): JsonObject? =
        values[key]?.let { Json.parseToJsonElement(it) as? JsonObject }
    override suspend fun putJson(key: String, value: JsonObject) { values[key] = value.toString() }
    override fun observe(key: String?): Flow<Map<String, String>> = flowOf(values.toMap())
}
```

然后用 `plugin.contributions(FakeHost())` 测试贡献、用 `plugin.skills(FakeHost())` 测试技能，依此类推。Compose 插槽内容在没有 instrumentation 环境时较难测试；请让渲染逻辑保持轻薄，把计算移到普通函数中。

## 签名密钥

签名密钥是一对 Ed25519 密钥，以两个共享基础路径的 PEM 文件保存：

```text
keys/plugin-signing.pem   PKCS#8 私钥（"BEGIN PRIVATE KEY"）
keys/plugin-signing.pub   X.509 SubjectPublicKeyInfo（"BEGIN PUBLIC KEY"）
```

### 用模板任务生成

```bash
./gradlew generateSigningKey
```

模板会创建 `keys/plugin-signing.pem` 与 `.pub`，收窄私钥权限，并拒绝覆盖已存在的密钥对。要重新生成就同时删除两个文件——但请先读下面的警告。

官方插件仓库不提供密钥生成任务；它的密钥由维护者密钥库提供，缺少密钥时共享构建脚本会给出提示并失败。

### 用 OpenSSL 生成

```bash
openssl genpkey -algorithm ED25519 -out plugin-signing.pem
openssl pkey -in plugin-signing.pem -pubout -out plugin-signing.pub
chmod 600 plugin-signing.pem
```

Ed25519 需要 JDK 15 及以上；插件工具链使用 JDK 17，平台 Provider 始终可用。

### 读取发布者 keyId

`keyId` 是 DER 编码公钥的 SHA-256：

```bash
openssl pkey -pubin -in plugin-signing.pub -outform DER | sha256sum
# keyId = "ed25519:" + 64 位小写十六进制摘要
```

`signPlugin` 会打印相同的值。市场条目与安装确认页都把它当作发布者指纹。

### 任务从哪里找密钥

| 优先级 | 来源 | 说明 |
|---|---|---|
| 1 | `-PpluginSigningKey=<base>` | 优先级最高；基础路径不带 `.pem`/`.pub` |
| 2 | `SORA_PLUGIN_SIGNING_KEY` | 环境变量，值同样是基础路径 |
| 3 | `$SORA_SECRETS_DIR/plugin-signing` | 密钥目录；若其中存在 `.pem` 则使用 |
| 4 | `~/.config/sora/secrets/plugin-signing` | 默认本地密钥位置 |
| 5 | `<rootProject>/keys/plugin-signing` | 仓库默认位置 |

官方插件使用的共享脚本实现了全部五级；模板任务支持 `-PpluginSigningKey`，默认 `keys/plugin-signing`。私钥要放在仓库之外或被 gitignore，绝不提交：拿到它的人就能以该发布者身份发布更新。

### CI 配置

CI 把私钥 PEM 存为密钥（发布构建使用 `PLUGIN_SIGNING_KEY`），落盘到临时目录，推导公钥，再把基础路径传给 Gradle：

```bash
printf '%s\n' "$PLUGIN_SIGNING_KEY" > "$RUNNER_TEMP/plugin-signing.pem"
chmod 600 "$RUNNER_TEMP/plugin-signing.pem"
openssl pkey -in "$RUNNER_TEMP/plugin-signing.pem" -pubout -out "$RUNNER_TEMP/plugin-signing.pub"
./gradlew verifyPlugin -PpluginSigningKey="$RUNNER_TEMP/plugin-signing"
```

拉取请求的 CI 从不接触真实密钥：它生成一对临时 Ed25519 密钥，把 `plugin-api` 与 `design` 发布到 `mavenLocal`，再用这对一次性密钥执行签名检查。这证明打包与签名流程可用，同时不暴露真实密钥。

密钥规则：

- 每个发布者一把密钥，而不是每个插件一把：你发布的所有插件都使用它。
- 备份 `.pem`。丢失后现有安装无法再收到更新——新密钥就是新发布者。
- 不要在 CI 日志里通过命令行参数传递密钥，也不要打印它。
- 轮换只能通过接受新的发布者身份完成；市场会记录新的 `publisherKeyId`。

## 校验已签名的包

```bash
./gradlew verifyPlugin
```

任务读取 `META-INF/plugin-signature.json`，重新计算规范化条目摘要，检查 `keyId` 并校验 Ed25519 签名。成功时输出：

```text
Signature OK: build/plugin/my-plugin.ddp (keyId=ed25519:...)
```

`signPlugin` 在报告成功之前也会自校验刚写出的包，并打印发布者 `keyId`、整包 SHA-256 与条目摘要。请记录 `keyId` 与包 SHA-256 用于发布元数据。

`verifyPlugin` 能证明与不能证明的内容：

| 能证明 | 不能证明 |
|---|---|
| 压缩包内容与签名摘要一致 | 清单能通过宿主校验 |
| `keyId` 与签名文件中的公钥一致 | 宿主会接受该 API 级别或最低宿主版本 |
| 与该公钥对应的私钥签了此包 | 该包与市场条目指向的文件一致 |

宿主校验（id、版本、能力、权限、组件、插槽）在安装时执行并返回具体错误码；见 [清单与打包](/zh/plugins/manifest-and-packaging)。

## 签名细节

完整格式见 [清单与打包](/zh/plugins/manifest-and-packaging)。关键不变量：

- 被签名的消息是规范化条目摘要：所有非 `META-INF/` 条目按条目名的 UTF-8 字节序排序，每个条目一行：`<sha256> <解压后大小> <名称>\n`。
- `keyId` 必须等于 `ed25519:` 加上 DER 公钥的 SHA-256；宿主会重新计算并拒绝不一致。
- 整包 SHA-256 在安装时记录，每次加载前重新校验，因此被原地修改的包在签名校验之前就会被拒绝。
- 更新必须沿用发布者密钥。不同密钥会被视为不同发布者，无法升级已有安装。

## 问题排查

| 现象 | 原因 | 处理 |
|---|---|---|
| `missing signing key: .../plugin-signing.pem` | 基础路径错误，或密钥对从未生成 | 传 `-PpluginSigningKey=<base>` 或生成密钥对；确认基础路径旁同时存在 `.pem` 与 `.pub` |
| `InvalidKeyException` / `EncodedKeySpec` 错误 | PEM 不是 PKCS#8 Ed25519 私钥（例如 EC 或 RSA 密钥） | 用 `openssl genpkey -algorithm ED25519` 或 `generateSigningKey` 重新生成 |
| `signed bundle failed self-verification` | `.pub` 与 `.pem` 不配对，或文件被编辑过 | 从同一来源重新生成密钥对；绝不混用不同密钥的两半 |
| 安装时签名错误 | `.ddp` 在签名后被修改、条目被以不同名称/大小重打包，或 `META-INF/plugin-signature.json` 缺失 | 对最终交付的压缩包签名；不要重新压缩已签名的包 |
| 安装时发布者不匹配 | 新版本用了不同密钥 | 沿用原始私钥；丢失的密钥无法替换给已有安装 |
| 安装时 `keyId` 不匹配 | 签名文件被手工修改，或 `keyId` 抄自另一把密钥 | 重新执行 `signPlugin`；绝不编辑签名 JSON |
| `verifyPlugin` 通过但安装失败 | 清单校验、版本冲突或工具名冲突 | 阅读安装错误码并检查 [校验错误码](/zh/plugins/manifest-and-packaging) |
| 每次构建签名后的哈希都不同 | APK 重建并非逐字节一致 | 属正常现象：对准备发布的制品签名，再计算并公布它的 SHA-256 |
| `Ed25519 not available` | 运行 Gradle 的 JDK 低于 15 | 用 JDK 17 运行 Gradle |

签名与打包的依赖关系：

- `signPlugin` 依赖 `assemblePlugin`；再次运行 `verifyPlugin` 会按顺序重跑 assemble、sign 与 verify。
- `assemblePlugin` 依赖 `assembleDebug`，打包的是 **debug** APK。插件模块不产出 release APK；两种构建类型都关闭了压缩混淆。
- 固定的条目时间戳让同一 APK 的未签名包可复现，但签名包始终包含签名条目，因此它的 SHA-256 与未签名包不同。
