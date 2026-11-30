---
title: 快速上手
description: 用起始模板构建、签名、安装并调试你的第一个 Sora 插件。
outline: deep
---

# 快速上手

本页把一个插件从空目录带到设备上已安装的签名 `.ddp`。全程使用 `plugins/template/` 起始工程与公开的 Sora-Maven 仓库。

## 环境要求

| 项目 | 版本 |
|---|---|
| JDK | 17 |
| Android SDK | `compileSdk 36`、`minSdk 29` |
| Gradle | 9.8.2（模板自带 wrapper） |
| 宿主应用 | Sora `v0.1.0`，Android 10 及以上设备或模拟器 |

在 `local.properties` 中设置 `sdk.dir=/path/to/Android/Sdk`，或导出 `ANDROID_HOME`。

## 工程配置

1. 复制模板并改名：

```bash
cp -R plugins/template my-plugin
cd my-plugin
```

2. 在 `settings.gradle.kts` 中修改工程名；`rootProject.name` 决定 `.ddp` 文件名：

```kotlin
rootProject.name = "my-plugin"
```

3. 在 `build.gradle.kts` 中修改 `namespace`、`applicationId`、`versionCode` 与 `versionName`。模板已经对齐宿主工具链：

```kotlin
plugins {
    id("com.android.application") version "9.4.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

val pluginApiVersion = "2.0.2"

android {
    namespace = "io.github.sadami3066.sora.plugintemplate"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.sadami3066.sora.plugintemplate"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
    buildTypes { release { isMinifyEnabled = false } }
}
```

4. 重命名 `src/main/kotlin` 下的包与入口类，并同步修改 `src/main/assets/plugin.json` 中的 `entryClass`。

### 仓库配置

`settings.gradle.kts` 必须能从 Sora-Maven 解析 SDK，并把 `mavenLocal` 放在最前，用于 SDK 的本地发布：

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenLocal {
            content { includeGroup("io.github.sadami3066.sora") }
        }
        maven {
            url = uri("https://sadami3066.github.io/Sora-Maven")
            content { includeGroup("io.github.sadami3066.sora") }
        }
        google()
        mavenCentral()
    }
}
```

### 依赖

宿主库一律使用 `compileOnly`：运行时由宿主提供，打进插件包会造成类冲突。模板声明如下：

```kotlin
dependencies {
    compileOnly("io.github.sadami3066.sora:plugin-api:2.0.2")
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
    compileOnly(platform("androidx.compose:compose-bom:2026.03.00"))
    compileOnly("androidx.compose.ui:ui")
    compileOnly("androidx.compose.foundation:foundation")
    compileOnly("androidx.compose.material3:material3")
}
```

| 制品 | 版本 | 说明 |
|---|---|---|
| `io.github.sadami3066.sora:plugin-api` | `2.0.2` | 唯一的契约制品；已通过 `api()` 携带 `design 1.1.0` |
| `io.github.sadami3066.sora:design` | `1.1.0` | Compose 设计体系；可选地显式 `compileOnly` 固定版本 |
| Compose BOM | `2026.03.00` | 与宿主 Compose 版本一致 |
| `kotlinx-coroutines-core` | `1.11.0` | 宿主版本 |
| `kotlinx-serialization-json` | `1.12.0` | 宿主版本 |
| AGP / Kotlin | `9.4.1` / `2.4.21` | 与宿主工具链一致 |
| JVM 目标 | 17 | `jvmToolchain`/`jvmTarget` |

宿主库**不要**使用 `implementation`，也不要把 `plugin-api`、`design`、Compose、协程或序列化打包进插件包。第三方库可以使用，但会被打进 `classes*.dex`，且不能与宿主已有的包名、类名冲突。

## 清单

清单位于插件内的 `src/main/assets/plugin.json`。当前套件的完整最小清单：

```json
{
  "id": "io.github.sadami3066.sora.plugin.hello",
  "version": "0.1.0",
  "apiLevel": 7,
  "minHostVersion": "0.1.0",
  "ui": { "apiLevel": 3 },
  "capabilities": ["logs", "settings"],
  "entryClass": "io.github.sadami3066.sora.plugin.hello.HelloPlugin",
  "name": { "default": "Hello", "zh": "你好", "en": "Hello" },
  "summary": {
    "default": "A minimal Sora plugin.",
    "zh": "一个最小的 Sora 插件。",
    "en": "A minimal Sora plugin."
  },
  "icon": "asset:icon.png",
  "publisher": { "name": "Your Name" },
  "provides": {
    "tools": ["hello"],
    "skills": [],
    "uiSlots": [],
    "pages": []
  },
  "defaultEnabled": true
}
```

所有字段（包括能力、权限与组件）见 [清单与打包](/zh/plugins/manifest-and-packaging)。

## 最小插件

入口类实现 `SoraPlugin`。`availability` 是唯一必须实现的方法，其余都有默认空实现。

```kotlin
package io.github.sadami3066.sora.plugin.hello

import io.github.sadami3066.sora.plugin.api.Contributions
import io.github.sadami3066.sora.plugin.api.PluginAvailability
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.api.PromptSection
import io.github.sadami3066.sora.plugin.api.SoraPlugin
import io.github.sadami3066.sora.plugin.api.available
import io.github.sadami3066.sora.plugin.api.contributions
import io.github.sadami3066.sora.plugin.api.pluginTool
import io.github.sadami3066.sora.plugin.api.promptSection
import io.github.sadami3066.sora.plugin.api.textResult
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class HelloPlugin : SoraPlugin {

    override suspend fun availability(host: PluginHost): PluginAvailability = available()

    override fun promptSections(host: PluginHost): List<PromptSection> = listOf(
        promptSection(
            id = "hello",
            body = "The Hello plugin is installed. Call `hello` to greet the user.",
        ),
    )

    override fun contributions(host: PluginHost): Contributions = contributions(
        tools = listOf(
            pluginTool(
                name = "hello",
                description = "Greet the given name.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("name") {
                            put("type", "string")
                            put("description", "Name to greet.")
                        }
                    }
                    put("required", buildJsonArray { add(JsonPrimitive("name")) })
                },
            ) { call ->
                val name = call.args["name"]?.jsonPrimitive?.content.orEmpty()
                host.logs().info("hello called for $name")
                textResult("Hello, $name!")
            },
        ),
    )
}
```

这里用到的宿主服务（`logs`、`settings`）必须在 `capabilities` 中声明；未声明的服务会抛出 `PluginServiceUnavailable`。全部访问器与模型见 [运行时 API](/zh/plugins/runtime-api)。

## 构建、签名与校验

模板自带四个 Gradle 任务，都位于 `plugin` 任务组。

```bash
./gradlew generateSigningKey  # 仅首次：生成 keys/plugin-signing.pem 与 .pub
./gradlew assemblePlugin      # build/plugin/my-plugin.unsigned.ddp
./gradlew signPlugin          # build/plugin/my-plugin.ddp + META-INF/plugin-signature.json
./gradlew verifyPlugin        # 按宿主规则重新校验签名
```

| 任务 | 作用 |
|---|---|
| `generateSigningKey` | 在 `keys/plugin-signing.pem` 与 `.pub` 生成 Ed25519 密钥对；已存在时拒绝覆盖。仅模板提供，官方共享脚本假定密钥已由密钥库提供 |
| `assemblePlugin` | 构建 debug APK 并重打包为 `<module>.unsigned.ddp`，只保留 `classes*.dex`、`assets/**`、`lib/**`，条目时间戳固定 |
| `signPlugin` | 对规范化条目摘要签名并写入 `META-INF/plugin-signature.json`；输出发布者 `keyId`、整包 SHA-256 与条目摘要 |
| `verifyPlugin` | 重新计算摘要并按声明的 `keyId` 校验签名；成功时输出 `Signature OK` |

签名密钥按无扩展名的基础路径解析。模板读取 `-PpluginSigningKey=<base>`（默认 `keys/plugin-signing`）。官方插件使用的共享脚本还接受 `SORA_PLUGIN_SIGNING_KEY`、`$SORA_SECRETS_DIR/plugin-signing`、`~/.config/sora/secrets/plugin-signing`，最后回落到 `keys/plugin-signing`。密钥生成与 CI 配置见 [测试与签名](/zh/plugins/testing-and-signing)。

私钥必须保密：拿到它的人就能以同一插件身份发布更新。模板把 `keys/` 加入 gitignore；请备份密钥，绝不提交。

`verifyPlugin` 只证明签名与包内容一致，**不证明**宿主会接受清单——导入前仍需检查 id、版本、能力、权限与组件。

## 安装到设备

安装入口只有一个：导入本地 `.ddp`。

1. 把 `build/plugin/my-plugin.ddp` 传到设备（USB、adb push 或文件管理器下载）。
2. 用文件管理器以 Sora 打开该文件、分享给 Sora，或在 **插件 → 导入插件** 中选择它。
3. 查看确认页：名称、版本、体积、整包 SHA-256、发布者名称与 `keyId`、将提供的工具/技能/页面/提示词覆盖，以及能力、权限与组件声明。
4. 确认。宿主记录发布者密钥（首次信任）、解包，并在 `defaultEnabled` 为 true 时立即启用插件。

更新使用同一入口，必须由同一发布者密钥签名，且 `version` 更高。更新后 `host.dataDir` 中的运行数据会保留。

## 调试循环

| 步骤 | 方法 |
|---|---|
| 查看插件日志 | 所有服务调用都走 `host.logs()`，宿主写入 logcat，标签为 `SoraPlugin/<pluginId>`：`adb logcat -s SoraPlugin/io.github.sadami3066.sora.plugin.hello` |
| 确认插件已加载 | 插件页行内显示阶段；失败行会显示加载、校验或激活的错误文本 |
| 查看工具结果 | 在对话中运行工具；卡片内容、错误与 details 由 `PluginToolResult` 渲染 |
| 刷新贡献 | 页面操作改变了工具、技能或页面后调用 `host.requestContributionsRefresh()`；忙碌会话会在本轮结束后重建 |
| 单元测试 | `./gradlew :testDebugUnitTest`；见 [测试与签名](/zh/plugins/testing-and-signing) |
| 修改后重建 | `./gradlew verifyPlugin` 会按顺序重新执行 assemble、sign、verify |

首次运行常见问题：

| 现象 | 原因 |
|---|---|
| 运行时抛出 `PluginServiceUnavailable` | `plugin.json` 中缺少该访问器的能力；补上后重新安装 |
| `ClassNotFoundException` | `entryClass` 与实际类名不一致，或类不在根 `classes*.dex` 中 |
| `NoSuchMethodException` | 入口类没有公开的无参构造器 |
| 安装被签名错误拒绝 | `.ddp` 在签名后被修改、密钥已更换，或签名条目缺失 |
| UI 区块不渲染 | `ui.apiLevel` 超出范围，或 `ui.kotlin`/`ui.compose` 与宿主不匹配；UI 被停用但插件其他部分仍工作 |
| 清单错误码 | 见 [清单与打包](/zh/plugins/manifest-and-packaging) 中的校验错误码 |

## 下一步

- [清单与打包](/zh/plugins/manifest-and-packaging) —— 完整结构、`.ddp` 格式、签名规范与版本规则。
- [运行时 API](/zh/plugins/runtime-api) —— 每个宿主服务与贡献类型。
- [UI 扩展](/zh/plugins/ui-extensions) —— 页面、插槽、工具卡片与设计体系。
- [测试与签名](/zh/plugins/testing-and-signing) —— 单元测试、密钥与签名排查。
- [发布到市场](/zh/plugins/publishing) —— 通过 Sora-Market 分发插件包。
