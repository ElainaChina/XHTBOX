---
title: 插件总览
description: Sora 插件是什么、宿主如何加载它、它能贡献什么，以及 API 级别如何约束兼容性。
outline: deep
---

# 插件总览

Sora 插件是一个 Android Kotlin 模块，用来给 Sora 增加能力：智能体可以调用的工具、可以加载的技能、提示词段落、事件钩子，以及 Compose UI。插件针对公开 SDK 编译，打包成带签名的 `.ddp` 包，在包签名与清单都校验通过后，被加载进 Sora 应用进程内部。

没有任何插件被编译进应用：每个插件都以 `.ddp` 文件的形式由用户导入。当前契约是 `plugin-api 2.0.2` 与 `design 1.1.0`，插件 API 级别 `7`，UI API 级别 `3`，宿主为 Sora `v0.1.0`。

```kotlin
class HelloPlugin : SoraPlugin {
    override suspend fun availability(host: PluginHost): PluginAvailability = available()

    override fun contributions(host: PluginHost): Contributions = contributions(
        tools = listOf(
            pluginTool(
                name = "hello",
                description = "Return a greeting.",
                parameters = buildJsonObject { put("type", "object") },
            ) { textResult("hello from a plugin") },
        ),
    )
}
```

## 插件是什么

| 项目 | 说明 |
|---|---|
| 语言与运行时 | Kotlin/JVM，运行在 Sora 应用的 Android 运行时上 |
| 契约 | `io.github.sadami3066.sora:plugin-api:2.0.2`，包名 `io.github.sadami3066.sora.plugin.api` |
| UI 工具包 | Jetpack Compose，通过共享的 `design` 模块（`io.github.sadami3066.sora:design:1.1.0`） |
| 包格式 | `.ddp` 压缩包：`classes*.dex` + `assets/**`（含 `assets/plugin.json`）+ 可选 `lib/**`，使用 Ed25519 签名 |
| 入口 | 实现 `SoraPlugin` 且带无参构造器的类，由清单中的 `entryClass` 指定 |
| 身份 | `id`（小写反向域名）加上由签名密钥推导的发布者 `keyId` |
| 宿主 | Sora `v0.1.0`，API 级别 `7`，UI API 级别 `3` |

插件不是一个独立应用：构建出 `.ddp` 的 APK 只是打包载体。Sora 会忽略插件 APK 的清单、资源与签名，只加载其中的 dex 代码与 assets。

## 宿主进程模型

插件运行在**宿主进程内，使用宿主的 UID**。没有沙箱、没有独立进程，声明之外也没有权限收窄。

- 宿主用内存类加载器加载 `classes*.dex`，并把 `assets/**` 解包到插件的版本目录。`host.dataDir` 是插件私有的持久目录，升级后仍然保留；`host.assetsDir` 是当前安装版本只读的 assets 目录。
- 宿主是 parent-first 的：`plugin-api`、`design`、Compose、协程与序列化只在宿主中存在。插件把它们声明为 `compileOnly`，绝不打包进自己的包。
- 插件代码可以调用应用已获得的所有 Android API、反射宿主内部实现、结束进程。签名、能力、权限与组件声明表达的是意图并驱动安装确认，并不是安全边界。
- 安装按版本进行：新版本暂存时保留旧版本作为回滚点，插件的运行数据始终留在 `dataDir` 中并在升级后保留。
- 安装是一次信任决定：首次导入会显示发布者、`keyId`、整包 SHA-256、体积与声明使用的能力，并以首次信任（TOFU）记录发布者。之后的更新必须使用同一把密钥签名。

实践原则：只安装来源可信的插件；对于你不愿以代码形式运行的第三方工具来源，使用 下文「何时做插件、何时做 MCP 服务器」中的 MCP 服务器。

## 插件能贡献什么

| 贡献 | API | 效果 |
|---|---|---|
| 工具 | `contributions(host)`、`contributionsFor(host, session)` → `PluginTool` | 可供模型调用、带 JSON Schema 参数、可渲染结果并支持流式中间结果的函数 |
| 技能 | `skills(host)` → `PluginSkill` | 把 `SKILL.md` 文档物化到智能体技能目录 |
| 提示词段落 | `promptSections(host)` → `PromptSection` | 按优先级追加到系统提示词 |
| 提示词覆盖 | `PromptOverridePlugin.promptOverride(host)`（实验性） | 声明 `prompt` 能力后替换智能体的前言、规则或段落 |
| 事件与钩子 | `Contributions` 中返回的 `PluginHooks` | 观察事件，以及提示词、输入、工具调用前后的转换与拦截 |
| UI 插槽 | `ui(host)` → `SlotBinding` | 为工具卡片或自定义消息类型渲染 Compose 内容 |
| 工具结果渲染器 | `ui(host)` 返回值实现 `ToolResultRendererContributor` | 为 MCP、插件或内置工具结果渲染 Compose 卡片 |
| 页面 | `PluginUiContributions.pages` → `PluginPage` | 带参数、返回值与浮层形态的完整 Compose 页面 |
| 输入框动作 | `PluginUiContributions.composerActions` | 聊天输入框中的快捷动作，点击打开插件页面 |
| 自定义消息卡片 | `chat().sendMessage(...)`、`chat().postCustomMessage(...)` | 以消息形式写入会话的卡片 |

`PluginHost` 是插件唯一获得的入口。它暴露宿主服务（Linux 执行、文件、网络、设备、通知、媒体、联系人、日历等）、插件清单、目录、协程作用域与本地化文本解析。详见 [运行时 API](/zh/plugins/runtime-api) 中有完整能力映射表。

## 能力与权限模型

清单里有三种声明描述插件使用什么。它们在安装时校验，并显示在确认页上。

| 声明 | 含义 | 示例 |
|---|---|---|
| `capabilities`（必需） | 插件调用的宿主服务。未声明的访问器会在运行时抛出 `PluginServiceUnavailable` | `["settings", "device", "network", "logs"]` |
| `permissions` | 插件会请求的 Android 运行时权限与特殊授权 | `["location.fine", "notifications.post"]` |
| `components` | 由宿主代理的平台组件：后台任务、前台服务、通知监听、无障碍、分享、深链 | `{"background": true, "deeplinks": ["sync"]}` |

宿主强制执行的规则：

- 未声明能力的服务访问器不会被注入，调用时抛出 `PluginServiceUnavailable`。
- 每个权限都需要其所属能力（`PERMISSION_WITHOUT_CAPABILITY`），未知或重复的权限值会被拒绝（`INVALID_PERMISSION`）。
- 每个启用的组件都需要对应能力（`COMPONENT_WITHOUT_CAPABILITY`），深链路径必须合法且不重复（`INVALID_DEEPLINK`）。
- 能力共 39 项：18 项基础能力与 21 项设备/系统能力。完整表格与运行时模型见 [运行时 API](/zh/plugins/runtime-api) 中有完整能力映射表。

能力是可用性边界，不是沙箱：宿主可以拒绝注入某个服务，但无法阻止插件代码以其他方式接触到同一能力。请如实声明，让用户在安装前做出判断。

## 生命周期

插件会经历以下阶段，可在插件页看到：

| 阶段 | 含义 |
|---|---|
| `INSTALLED` | 已安装但未加载 |
| `ACTIVE` | 已启用并正常运行，贡献生效 |
| `DEGRADED` | 已启用，但 `availability()` 返回不可用；技能被停用并展示原因 |
| `FAILED` | 加载、激活或启用失败 |
| `DISABLED` | 被用户关闭，或多次失败后自动停用 |
| `PENDING_RESTART` | 新版本已暂存，等待无忙碌会话时激活 |

`SoraPlugin` 回调：

| 回调 | 触发时机 |
|---|---|
| `availability(host)` | 每次刷新时；返回 `unavailable("原因")` 进入降级 |
| `onEnable(host)` / `onDisable(host)` | 用户启用或停用插件时；已启用的插件在启动时也会收到 `onEnable` |
| `onUpgrade(host, fromVersion)` | 新版本激活过程中、成为当前版本之前 |
| `contributions(host)` / `contributionsFor(host, session)` | 贡献被物化时（全局一次，每个会话一次） |
| `skills(host)` / `promptSections(host)` / `ui(host)` | 刷新时，且仅在插件已加载并启用时 |
| `uninstall(host)` | 用户删除插件之前；用于清理插件自身的外部副作用 |
| `close()` | 停用、卸载、更新或进程退出时；宿主会先取消插件作用域 |

每个插件都有自己的 `CoroutineScope`（`host.scope`），基于 `SupervisorJob`。不要把 `host` 或 `scope` 缓存在插件字段里：重新启用的插件会被重新加载并获得新的宿主。长时间任务挂在 `host.scope` 上，而不是依赖页面生命周期。

## API 级别兼容性

宿主在安装与加载时校验 `apiLevel`。当前是级别 `7`；宿主只接受 `7`，省略 `apiLevel` 时默认取 `BASELINE_API_LEVEL`（`7`）。

| apiLevel | SDK | 宿主 | 说明 |
|---|---|---|---|
| 5 | `plugin-api 0.8.1` | `1.0.3` 及更早 | 历史契约，自 `1.0.4` 起拒绝 |
| 6 | `plugin-api 1.0.x`–`1.4.x` | `1.0.4`–`1.4.3` | 工厂构造、事件接口、设备/系统能力 |
| 7 | `plugin-api 2.0.x` | `0.1.0` 及更新 | 当前契约：Sora 包名与类名、39 项能力、UI API 级别 3 |

在同一个 API 级别内，SDK 只做二进制兼容的新增：新的可选接口、带默认实现的方法、新常量与工厂函数。删除或重命名公开 API、修改语义，都需要新的 `apiLevel`。旧级别的插件必须针对当前 SDK 重新构建并重新签名。

运行时常量：

```kotlin
PLUGIN_API_LEVEL = 7        // 宿主实现的契约级别
BASELINE_API_LEVEL = 7      // plugin.json 省略 apiLevel 时的默认值
MIN_SUPPORTED_API_LEVEL = 7 // 宿主仍接受的最低级别
HOST_UI_API_LEVEL = 3       // Compose 插槽与页面 API 级别
PLUGIN_API_VERSION = "2.0.0" // 2.0 契约线
DEFAULT_LANGUAGE = "default" // 每个 LocalizedText 必需的键
```

清单里还有两类版本边界：

- `version` —— 插件自身版本，`major.minor.patch` 加可选后缀。当前插件套件为 `0.1.0`。
- `minHostVersion` —— 插件支持的最低宿主版本；当前套件写 `"0.1.0"`。比较时只看 `major.minor.patch`，后缀会被忽略。
- `ui.apiLevel` —— Compose UI 级别，使用 `3`。超出范围时只会停用插件的 UI。

## 何时做插件、何时做 MCP 服务器

| 问题 | 插件（`.ddp`） | MCP 服务器 |
|---|---|---|
| 代码在哪里运行 | Sora 应用进程内，使用应用 UID | 自己的进程或远程 HTTP 端点 |
| 能增加什么 | 工具、技能、提示词、钩子、Compose UI、卡片、页面 | 通过 MCP 协议提供工具、资源与提示词 |
| 信任模型 | Ed25519 签名加安装确认；代码等价于应用代码 | 网络与授权边界；Sora 内不运行代码 |
| 故障影响 | 崩溃可能导致应用退出 | 与宿主进程隔离 |
| 分发 | 通过 Sora-Market 注册表或本地文件分发的签名 `.ddp` | 任意可访问的 Streamable HTTP 端点 |
| 适合场景 | 设备能力、宿主 UI、你可控的本地/CLI 自动化 | 第三方服务、团队共享工具、远程数据 |

需要宿主设备服务、UI 界面或事件钩子时，做插件。第三方工具来源、共享服务，以及你不愿以 Sora 全部权限运行的代码，用 MCP 服务器。

## 接下来

- [快速上手](/zh/plugins/quickstart) —— 复制模板并产出一个已签名的 `.ddp`。
- [清单与打包](/zh/plugins/manifest-and-packaging) —— 每个清单字段、`.ddp` 结构与签名规范。
- [运行时 API](/zh/plugins/runtime-api) —— 完整的 `SoraPlugin` 与 `PluginHost` 接口。
- [UI 扩展](/zh/plugins/ui-extensions) —— 插槽、页面、卡片与 `design` 体系。
- [测试与签名](/zh/plugins/testing-and-signing) —— 单元测试、密钥与校验。
- [发布到市场](/zh/plugins/publishing) —— Sora-Market 条目与发布流程。
