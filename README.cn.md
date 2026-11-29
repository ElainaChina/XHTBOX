<div align="center">

<img src="docs/media/mascot.webp" width="96" alt="Sora" />

# Sora

**跨端个人 AI 智能体生态 —— Android · Desktop · JVM Host · 自托管中继 · 插件平台**

<sub>本地优先的多端智能体系统：Orch 多端协同调度、Memory v3 长期记忆、内置桌面浏览器实时操控、流体星云浮层与 `.ddp` 插件体系。</sub>

[English](README.md) · 简体中文

<a href="https://github.com/Sadami3066/Sora/releases/latest"><img src="https://img.shields.io/github/v/release/Sadami3066/Sora?style=for-the-badge&logo=github&label=%E4%B8%8B%E8%BD%BD%E6%9C%80%E6%96%B0%E7%89%88&color=111111" alt="下载最新 Sora 发行版" /></a>

<img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 10+" />
<img src="https://img.shields.io/badge/Desktop-Win%20%7C%20macOS%20%7C%20Linux-4B5563?style=flat-square&logo=electron&logoColor=white" alt="Desktop" />
<img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
<img src="https://img.shields.io/badge/TypeScript-Node%2024%2B-3178C6?style=flat-square&logo=typescript&logoColor=white" alt="TypeScript" />
<a href="https://github.com/Sadami3066/Sora/actions/workflows/ci-android.yml"><img src="https://github.com/Sadami3066/Sora/actions/workflows/ci-android.yml/badge.svg" alt="Android CI" /></a>
<a href="https://github.com/Sadami3066/Sora/actions/workflows/ci-host.yml"><img src="https://github.com/Sadami3066/Sora/actions/workflows/ci-host.yml/badge.svg" alt="Host CI" /></a>
<a href="https://github.com/Sadami3066/Sora/actions/workflows/ci-desktop.yml"><img src="https://github.com/Sadami3066/Sora/actions/workflows/ci-desktop.yml/badge.svg" alt="Desktop CI" /></a>
<a href="https://github.com/Sadami3066/Sora/actions/workflows/ci-ts.yml"><img src="https://github.com/Sadami3066/Sora/actions/workflows/ci-ts.yml/badge.svg" alt="Relay & Protocol CI" /></a>
<a href="https://github.com/Sadami3066/Sora/actions/workflows/ci-plugins.yml"><img src="https://github.com/Sadami3066/Sora/actions/workflows/ci-plugins.yml/badge.svg" alt="Plugins CI" /></a>
<img src="https://img.shields.io/badge/License-Apache--2.0-blue?style=flat-square" alt="Apache-2.0" />

</div>

[整体架构](#整体架构) · [模块与生态](#模块与生态) · [快速上手](#快速上手) · [本地开发](#本地开发) · [文档导航](#文档导航) · [参与贡献](#参与贡献)

---

## 概览

**Sora** 是一套本地优先、多端互通的个人 AI 智能体生态：

- **Android 客户端（`apps/android`）**：基于 Jetpack Compose 构建（`io.github.sadami3066.sora`）。支持流畅动态光晕的**系统级唤醒浮层**、内置 Alpine/proot（及 Root）Linux 环境、无线 ADB 与后台虚拟屏自动化、交互式 HTML 小程序以及已签名 `.ddp` 插件。
- **桌面端与 Web 工作台（`apps/desktop` + `apps/web` + `apps/host`）**：Electron 跨平台桌面壳搭配本地 JVM `sora` 宿主常驻服务。内置多 Bot 工作区、代码/预览/Diff 编辑器、终端、Git Worktree，以及可由智能体实时操控、随时一键**接管 / 恢复**并框选网页元素截图发回对话的**内置桌面浏览器**。
- **Orch 多端协作与宿主热切换**：把任意对话切换为 Orch 调度台，拆解任务并在本地或已配对的远程手机/电脑上调度持久 Worker，将富媒体卡片与文件回传到对话中，还可在在线设备间动态迁移 **Orch 主宿主（`mesh-v2`）**。
- **跨端共享核心（`core/runtime-api`、`core/runtime`、`core/relay`）**：Kotlin Multiplatform 核心（`JvmCommon` + `Android`），保证手机与桌面宿主共用同一套 JSONL 会话格式、Memory v3、定时任务、审批与远程路由引擎。
- **长期记忆 Memory v3**：活档案、人物与关系、近期事件与待办、深层记忆索引四大配额，支持按 Bot 配置记忆范围、可回退历史审计与跨设备增量整理。
- **自托管中继（`apps/relay` + `packages/protocol`）**：轻量 Node.js ≥ 24 HTTPS/WSS 中继服务（`@sora/relay 0.2.0`、`@sora/protocol 0.2.0`），负责固定 CA 指纹配对、在线状态感知、跨端 Bot/Worker 路由、文件分块传输与 Memory v3 增量同步。
- **插件体系（`plugins/`）**：内置 10 个官方 `.ddp` 插件（`feishu`、`wecom`、`micloud`、`mail`、`amap`、`rail`、`hotel`、`ride`、`themes`、`mcpui-demo`），提供第三方 Gradle 启动模板与端到端回归夹具。

所有对话记录、模型密钥与工作区文件默认留在你自己的设备本地，不经过第三方中心服务器，仅与你配置的模型服务商或自托管中继通信。

## 整体架构

```mermaid
flowchart LR
    subgraph Mobile["Android 手机端 · apps/android"]
        AND["Sora Android 客户端 (io.github.sadami3066.sora)"]
        OVL["星云光晕浮层 · 无线 ADB · Alpine proot"]
        PLUG["签名 .ddp 插件 (plugins/official)"]
        AND --- OVL
        AND <--> PLUG
    end

    subgraph PC["桌面端工作站 · Win / macOS / Linux"]
        EL["Electron 桌面壳 (apps/desktop)"]
        WEB["React 工作台 + 内置浏览器 (apps/web)"]
        HOST["JVM Host 宿主服务 (apps/host · Ktor + CLI)"]
        EL <--> WEB
        WEB <-->|"HTTP / SSE / 深链 sora://"| HOST
    end

    subgraph SharedCore["跨端共享 KMP 核心"]
        CORE["core/runtime · core/relay · core/runtime-api"]
        MEM["Memory v3 · Orch 编排 · JSONL 会话权威日志"]
        CORE --- MEM
    end

    subgraph Sync["自托管中继 · 可选"]
        RLY["Sora Relay (@sora/relay)"]
        PRT["@sora/protocol (JSON 契约向量)"]
        DB[("SQLite WAL · Memory v3 与整理租约")]
        RLY --- PRT
        RLY --- DB
    end

    subgraph Ext["外部生态仓库"]
        SDK["Sora-KotlinSDK (io.github.sadami3066.sora.sdk)"]
        MKT["Sora-Market (ECDSA 签名目录与 .ddp 分发)"]
        MVN["Sora-Maven (SDK · plugin-api · design)"]
    end

    AND --> SharedCore
    HOST --> SharedCore
    AND <-->|"WSS / HTTPS · CA 指纹固定"| RLY
    HOST <-->|"WSS / HTTPS · Mesh v2 与宿主切换"| RLY
    SharedCore -.->|"Agent 运行时"| SDK
    AND -.->|"插件 / 技能 / 远程 MCP"| MKT
    PLUG -.->|"compileOnly"| MVN
```

## 模块与生态

### 本仓库内（Monorepo）

| 目录 | 技术栈 | 职责 |
|---|---|---|
| [`core/runtime-api/`](core/runtime-api/) | Kotlin JVM | 隔离运行时与宿主实现的纯契约层（工具、审批、记忆、计划任务接口） |
| [`core/runtime/`](core/runtime/) | Kotlin Multiplatform | JSONL 会话引擎、Orch 编排调度、Memory v3（SQLite/FTS5）、定时任务、技能与 MCP |
| [`core/relay/`](core/relay/) | Kotlin Multiplatform | 中继 WebSocket/HTTP 客户端、跨端 Bot/Worker 网关、Orch 主宿主热切换 |
| [`apps/android/`](apps/android/) | Kotlin · Compose · Gradle | Android 客户端、流体星云浮层、proot/ADB/Root 桥接、`:design` (`1.1.0`) 与 `:plugin-api` (`2.0.2`) |
| [`apps/host/`](apps/host/) | Kotlin · Ktor · Clikt | 桌面端 JVM Host 守护进程与 CLI（`sora`）、本地 REST/SSE 接口、桌面浏览器工具桥 |
| [`apps/web/`](apps/web/) | React 19 · TypeScript · Vite | 桌面与浏览器 UI 工作台、内置浏览器面板、Orch 协作视图与管理中心 |
| [`apps/desktop/`](apps/desktop/) | Electron · TypeScript · esbuild | 原生桌面壳（`io.github.sadami3066.sora.desktop`）、系统托盘、`sora://` 深链、`WebContentsView` |
| [`apps/relay/`](apps/relay/) | Node 24 · TypeScript · SQLite | 自托管中继服务（`@sora/relay`）、配对鉴权、连接在线态、`mesh-v2` 路由与 Memory v3 |
| [`packages/protocol/`](packages/protocol/) | TypeScript · JSON Vectors | TypeScript 与 Kotlin 共用的线协议帧校验、Memory v3 契约与测试向量（`@sora/protocol`） |
| [`plugins/`](plugins/) | Kotlin · `.ddp` | 官方插件集（`plugins/official`）、社区起步模板（`plugins/template`）与回归夹具（`plugins/sample`） |

### 外部生态仓库

| 仓库 | 定位 | 链接 |
|---|---|---|
| **Sora-KotlinSDK** | 独立可复用的 KMP（`Android` + `JVM`）Agent 运行时 SDK（`pi-ai`、`pi-agent`、`pi-mcp`、`pi-coding-agent`） | [Sadami3066/Sora-KotlinSDK](https://github.com/Sadami3066/Sora-KotlinSDK) |
| **Sora-Market** | 经 ECDSA 签名的插件、技能与远程 MCP 市场目录与制品托管 | [Sadami3066/Sora-Market](https://github.com/Sadami3066/Sora-Market) |
| **Sora-Maven** | 静态 GitHub Pages Maven 仓库，托管 `Sora-KotlinSDK`、`plugin-api` 与 `design` 依赖 | [Sadami3066/Sora-Maven](https://github.com/Sadami3066/Sora-Maven) |
| **sora-website** | Sora 产品官网、下载页与设计展示站 | [Sadami3066/sora-website](https://github.com/Sadami3066/sora-website) |
| **Sora-Purge** & **sysu-materials-sora** | 基于 `Sora-Maven` 构建的独立插件生态项目 | [Sora-Purge](https://github.com/Sadami3066/Sora-Purge) · [sysu-materials-sora](https://github.com/Sadami3066/sysu-materials-sora) |

## 快速上手

### 1. 安装 Android 客户端

1. 从 [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest) 下载 `Sora-<version>.apk`（例如 `Sora-2.0.3.apk`，要求 Android 10+）。
2. 按首次引导添加模型服务商（支持 42 家内置 Provider 或自定义 OpenAI 兼容端点）并初始化内置 Alpine Linux 环境。
3. 如需让智能体操作手机屏幕，可在 **设置 → 系统访问** 开启无线调试或 Root；将 Sora 设为默认数字助理后即可全局长按电源键唤起流体星云浮层。

> 说明：由于应用包名从 `io.github.whywood.superpi` 升级为 `io.github.sadami3066.sora`，旧包升级前请先导出重要会话记录。

### 2. 安装或源码运行桌面端

1. 从 [GitHub Releases](https://github.com/Sadami3066/Sora/releases?q=desktop-v) 下载对应平台安装包（`AppImage` / `deb` / `dmg` / Windows `nsis` 安装包）。
2. 或从源码直接启动：

```bash
pnpm install
./gradlew :apps:host:installDist --no-daemon
pnpm --filter @sora/web build
pnpm dev:desktop
```

本地用户数据默认位于 `~/.sora`（启动时自动兼容回退 `~/.super-pi`），发布与签名密钥默认读取 `~/.config/sora/secrets`（兼容 `~/.config/superpi/secrets`）。

### 3. 自部署多端中继（`apps/relay`）

```bash
# 使用 GHCR 容器镜像一键部署
docker run -d --name sora-relay \
  -p 8443:8443 -v sora-relay-data:/data \
  ghcr.io/sadami3066/sora-relay:latest

# 或从源码启动（自动签发局域网自签证书并输出扫码配对链接）
pnpm install
./apps/relay/scripts/dev-relay.sh
```

完整环境变量（`SORA_*`）、`sora-relay.service` 系统服务配置与证书签发请见 [中继部署指南](docs/user/self-hosting-relay.md)。

## 本地开发

```bash
# TypeScript 工作区（@sora/protocol, @sora/relay, @sora/web, @sora/desktop）
pnpm install
pnpm typecheck
pnpm test
pnpm build:web
pnpm build:desktop

# Host CLI 与共享核心 JVM 测试（无需安装 Android SDK）
./scripts/gradlew-locked -Psora.hostOnly=true :verifyModuleBoundaries :core:runtime:jvmTest :core:relay:jvmTest :apps:host:check :apps:host:installDist

# 全仓库完整验收（JDK 21 + Android SDK 36）
./scripts/check-all.sh
```

若需直接在本地联调同级目录 `../Sora-KotlinSDK`，可加参数 `-Psora.localSdk=true` 或设置环境变量 `SORA_LOCAL_SDK=1`。

多端发版 Tag 约定（`vX.Y.Z`、`desktop-v*`、`relay-v*`、`plugin-api-v*`、`plugin-*-v*`）请见 [发布工程文档](docs/contributing/release.md)。

## 文档导航

- **终端用户**：[文档总目录](docs/README.md) · [用户起步指南](docs/user/getting-started.md) · [中继部署指南](docs/user/self-hosting-relay.md) · [2.0.3 发布说明](release-notes/v2.0.3.md)
- **插件开发者**：[插件生态总览](docs/plugins/README.md) · [快速上手](docs/plugins/quickstart.md) · [清单与 `.ddp` 打包](docs/plugins/manifest-and-packaging.md) · [运行时 API](docs/plugins/runtime-api.md) · [UI 扩展与设计系统](docs/plugins/ui-extensions.md) · [市场上架政策](docs/plugins/market-policy.md)
- **贡献者与维护者**：[整体架构](docs/contributing/architecture.md) · [开发指南](docs/contributing/development.md) · [发布工程](docs/contributing/release.md) · [上下文与工具参考](docs/contributing/context/README.md)

## 参与贡献与安全反馈

欢迎提交 Issue 与 Pull Request，贡献前请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)。如发现安全问题请勿公开披露，请按 [SECURITY.md](SECURITY.md) 私下上报。

## 许可证

本仓库自有源码基于 [Apache-2.0](LICENSE) 开源；内置第三方组件、Linux 二进制、字体与视觉素材声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
