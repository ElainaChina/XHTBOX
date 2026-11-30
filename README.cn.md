<div align="center">

<img src="docs/media/mascot.webp" width="88" alt="Sora" />

# Sora

### 你的个人 AI，就在你手边的每一台设备上。

横跨 Android 与桌面端的同一个助手。默认本地优先，需要时多端协同，并可通过签名插件按需生长。

[English](README.md) · 简体中文

<p>
  <a href="https://github.com/Sadami3066/Sora/releases/latest"><img src="https://img.shields.io/github/v/release/Sadami3066/Sora?style=for-the-badge&logo=github&label=%E4%B8%8B%E8%BD%BD&color=2563EB" alt="下载 Sora 最新版本" /></a>
  <a href="https://sadami3066.github.io/Sora/zh/"><img src="https://img.shields.io/badge/%E6%96%87%E6%A1%A3%E4%B8%8E%E6%8F%92%E4%BB%B6_API-sadami3066.github.io%2FSora-141A24?style=for-the-badge&logo=vitepress&logoColor=white" alt="Sora 文档与插件 API" /></a>
</p>

<p>
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/%E6%A1%8C%E9%9D%A2%E7%AB%AF-Windows%20%7C%20macOS%20%7C%20Linux-444F63?style=flat-square" alt="Windows macOS Linux" />
  <img src="https://img.shields.io/badge/License-Apache--2.0-2563EB?style=flat-square" alt="Apache-2.0" />
</p>

<br />

<img src="docs/media/screenshots/desktop-workbench-light.png" width="100%" alt="Sora 桌面端白云浅色工作台" />

<sub>桌面工作台（白云浅色）—— 清透排版、透明过程时间线、任务清单与长期目标进度。</sub>

</div>

<p align="center">
  <a href="#产品与设计">产品与设计</a> ·
  <a href="#跨设备体验">桌面与手机</a> ·
  <a href="#写给开发者sora-是如何造出来的">架构与工程</a> ·
  <a href="#下载安装">下载安装</a> ·
  <a href="https://sadami3066.github.io/Sora/zh/">在线文档</a> ·
  <a href="#参与贡献">参与贡献</a>
</p>

---

## 产品与设计

大多数 AI 工具被困在别人的浏览器标签页里。它们擅长谈论你的工作，却碰不到你的文件、看不见你的手机，也帮不了眼前正在操作的窗口；标签页一关，上下文便随之消散。

**Sora 从一个更朴素的问题出发：** 如果你的助手就住你自己随身携带、每天工作的设备上，守住清晰的能力边界，又能在你点头时真正伸出手去办事，它会是什么样子？

### 克制，是为了让你专注于事本身

Sora 的每一块界面都围绕可读性与平静感打磨，而不是堆叠控件：

- **两套完整调色，而不是简单反色。** *白云浅色*（`#F2F6FB`）与 *星空深色*（`#070B18`）分别针对对比度、分隔线、弱化文字与代码块独立校色，正午通透，深夜不刺眼。
- **层级靠留白与字重，不靠层层加框。** 一屏只留一个视觉重心，统一线性图标，动效克制而连续，只用来解释状态变化，绝不喧宾夺主。
- **过程完全透明，结果保持安静。** Sora 读文件、跑命令或浏览网页时，每一步都会实时收纳进可展开的时间线里；任务完成后，最终回答干干净净地呈现出来。

---

## 跨设备体验

### 桌面端 —— 坐在你身旁的工作台

对话与项目文件、实时 Diff、内置终端和 Git Worktree 自然并排。当任务需要上网处理时，Sora 会在对话旁展开**内置浏览器**：你可以实时看到它的每一次点击与读取，遇到登录、支付或最终确认，轻点**接管（Take over）**立刻亲自操作，完成后点**继续（Resume）**交还给它。

<div align="center">
  <img src="docs/media/screenshots/desktop-orch-dark.png" width="100%" alt="Sora 桌面端星空深色 Orch 多端协同" />
  <br />
  <sub>Orch 多端协同（星空深色）—— 在同一条对话里，同时调度你的电脑工作站与配对的 Android 手机。</sub>
</div>

### Android 端 —— 原生流畅，装进口袋的真实能力

Sora Android 不是套壳网页。在任意应用里都能唤出流光**星云浮层（Nebula Aura）**；需要时手机本地自带完整 Linux 工作区，也能安全执行自动化操作，并通过 **Sora 插件市场**一键安装经过签名的扩展能力。

<div align="center">
  <table>
    <tr>
      <td align="center" width="33%">
        <img src="docs/media/screenshots/android-home-light.png" width="100%" alt="Sora Android 主界面" />
        <br />
        <sub><strong>清透首屏</strong><br />随时待命，没有多余打扰。</sub>
      </td>
      <td align="center" width="33%">
        <img src="docs/media/screenshots/android-market-light.png" width="100%" alt="Sora Android 插件市场" />
        <br />
        <sub><strong>签名插件市场</strong><br />邮件、地图、出行、校园，一键即用。</sub>
      </td>
      <td align="center" width="33%">
        <img src="docs/media/screenshots/android-basetools-light.png" width="100%" alt="Sora Bot 基础工具配置" />
        <br />
        <sub><strong>清晰的 Bot 边界</strong><br />按需开关每个 Bot 的基础工具权限。</sub>
      </td>
    </tr>
  </table>
</div>

### 一个助手，边界分明

- **Orch 多端协同。** 把任意会话切换为 **Orch 模式**，即可在已配对的手机与电脑之间派发持久 Worker：在沙发上用手机吩咐电脑编译跑测试，或在书桌前让手机替你查一下某款 App。一条主线，两台设备，无需来回复制粘贴。
- **长期目标与后台任务。** 把带验收条件的多步目标交给 Sora 自主推进，或安排定时提醒与后台长任务，不阻塞当前对话。
- **按 Bot 定制能力开关。** 每个 Bot 都有独立的指令、记忆范围和**基础工具配置**——陪你写作的 Bot 不需要后台命令，也不需要碰你的屏幕。
- **看得见、可撤回的个人记忆。** Sora 在本地记住你的偏好、关系与进行中的事项，每一条都可以随时查看、修改或回滚。
- **默认本地优先。** 聊天记录、API 密钥、工作区和记忆全部留在你自己的硬件上；Sora 只连接你配置的模型服务（内置 40+ 服务商、OAuth 与任意兼容 OpenAI 的自定义端点），以及可选的自部署中继。

---

## 写给开发者：Sora 是如何造出来的

如果你想读源码、做二次开发、自己部署中继，或者为 Sora 写插件，下面是底层真正的取舍，以及为什么边界这样划分。

### 四个让系统长期不腐烂的工程决定

1. **同一套共享运行时，杜绝两端分叉。**
   Android 客户端（`apps/android`）与桌面端 JVM 宿主服务（`apps/host`）编译的是同一份 Kotlin Multiplatform 运行时（`core/runtime`、`core/relay`、`core/runtime-api`）。会话日志、Memory v3、工具策略过滤、`goal` / `job` 执行循环、定时器与 `mesh-v2` 线协议只写一次，并用跨语言协议测试向量（`packages/protocol`）共同约束。没有“凑合的移动端”，也没有“用 TypeScript 重写一遍的桌面端”。
2. **纯文本日志与 SQLite，而不是黑盒状态泥潭。**
   每条对话都是磁盘上可追加的 JSONL 日志（桌面端位于 `~/.sora`，Android 位于应用私有目录）；Memory v3 基于 SQLite WAL + FTS5 全文索引、四套显式预算（活档案、人物关系、时间线与待办、深度检索）以及归并租约，确保多端同步可预测。超长工具输出会自动落盘为带行号预览的临时文件，不撑爆上下文窗口。所有状态都能直接检查、备份和 `grep`。
3. **严谨的工具执行层与统一策略收敛。**
   核心文件与检索工具（`read`、`edit`、`write`、`bash`、`grep`、`find`、`ls`）强制执行“先读后改”校验、二进制保护与有界截断；可选基础工具（联网搜索、网页读取、任务清单、`goal`、`job`、定时任务）及平台专属范围（屏幕、小程序、内置浏览器）在 Android 与 Host 上统一经过同一个 `BotBaseToolPolicy` 裁剪——关闭一项工具会同时把它从工具注册表与系统提示词中移除，并干净通知活跃会话。
4. **签名插件生态，以及足够薄、可验证的中继。**
   第三方插件是以 Kotlin 编写的 `.ddp` 归档包，基于 `explicitApi` 且受 ABI 门禁保护的 `plugin-api` 编译，所有能力在清单中显式声明；安装时会对市场索引与 `.ddp` 包本身双重校验 Ed25519 签名。可选的自托管中继（`apps/relay`，Node 24 + SQLite）只负责带鉴权的帧路由、在线状态、附件中转与 Memory v3 同步，并用 CA 证书指纹固定 TLS。关掉中继，全部本地功能照常运转。

### 系统架构

```mermaid
flowchart LR
    subgraph Mobile["Android · apps/android"]
        AND["Sora Android (Compose)"]
        OVL["Nebula Aura · Alpine proot · ADB/Root"]
        PLUG["Ed25519 签名 .ddp 插件"]
        AND --- OVL
        AND <--> PLUG
    end

    subgraph Desktop["桌面端 · Win / macOS / Linux"]
        EL["Electron 外壳 (apps/desktop)"]
        WEB["React 19 工作台与内置浏览器 (apps/web)"]
        HOST["JVM 宿主守护与 CLI (apps/host · Ktor)"]
        EL <--> WEB
        WEB <-->|"HTTP / SSE / sora://"| HOST
    end

    subgraph Core["共享 KMP 运行时"]
        RT["core/runtime · core/relay · core/runtime-api"]
        DATA["JSONL 日志 · SQLite WAL Memory v3 · 工具执行层"]
        RT --- DATA
    end

    subgraph Relay["可选自托管中继"]
        RLY["@sora/relay (Node 24 · SQLite)"]
        PRT["@sora/protocol (跨语言 JSON 测试向量)"]
        RLY --- PRT
    end

    subgraph Eco["生态仓库"]
        SDK["Sora-KotlinSDK"]
        MKT["Sora-Market (签名插件市场)"]
        MVN["Sora-Maven (SDK · plugin-api · design)"]
    end

    AND --> Core
    HOST --> Core
    AND <-->|"WSS / HTTPS · CA 指纹固定"| Relay
    HOST <-->|"WSS / HTTPS · mesh-v2 与 Orch 交接"| Relay
    Core -.-> SDK
    AND -.-> MKT
    PLUG -.->|"compileOnly"| MVN
```

### 仓库模块一览

| 路径 | 技术栈 | 职责 |
| --- | --- | --- |
| [`core/runtime-api/`](core/runtime-api/) | Kotlin JVM | 纯契约层，将工具、审批、记忆抽象与宿主实现彻底解耦 |
| [`core/runtime/`](core/runtime/) | Kotlin Multiplatform | JSONL 会话引擎、Orch 调度、Memory v3（SQLite/FTS5）、`goal`/`job`、定时器、Skills、MCP |
| [`core/relay/`](core/relay/) | Kotlin Multiplatform | Relay WebSocket/HTTP 客户端、跨设备 Bot/Worker 路由、Orch 宿主无缝交接 |
| [`apps/android/`](apps/android/) | Kotlin · Compose | Android 客户端（`io.github.sadami3066.sora`）、星云浮层、Alpine/proot、无线 ADB/Root、`:design`、`:plugin-api` |
| [`apps/host/`](apps/host/) | Kotlin · Ktor · Clikt | 桌面端 JVM 宿主守护与独立 `sora` CLI、本地 REST/SSE API、桌面内置浏览器桥接 |
| [`apps/web/`](apps/web/) | React 19 · TypeScript · Vite | 桌面与浏览器工作台界面、内置浏览器面板、Orch 协作视图、管理中心 |
| [`apps/desktop/`](apps/desktop/) | Electron · TypeScript | 原生窗口壳（`io.github.sadami3066.sora.desktop`）、托盘、`sora://` 深链、`WebContentsView` 宿主 |
| [`apps/relay/`](apps/relay/) | Node 24 · TypeScript · SQLite | 自托管中继（`@sora/relay`），负责设备配对、在线状态、`mesh-v2` 路由与 Memory v3 同步 |
| [`packages/protocol/`](packages/protocol/) | TypeScript · JSON | 线协议结构定义与 Kotlin/TypeScript 共享测试向量（`@sora/protocol`） |
| [`plugins/`](plugins/) | Kotlin · `.ddp` | 9 个官方插件（`amap`、`feishu`、`hotel`、`mail`、`mcpui-demo`、`micloud`、`rail`、`ride`、`wecom`）、第三方模板与兼容样例 |
| [`docs-site/`](docs-site/) | VitePress | 中英双语产品与插件 API 文档站，自动部署至 [GitHub Pages](https://sadami3066.github.io/Sora/zh/) |

### 配套生态仓库

| 仓库 | 说明 |
| --- | --- |
| [Sadami3066/Sora-KotlinSDK](https://github.com/Sadami3066/Sora-KotlinSDK) | 可复用的 KMP（`Android` + `JVM`）智能体核心 SDK（`pi-ai`、`pi-agent`、`pi-mcp`、`pi-coding-agent`） |
| [Sadami3066/Sora-Market](https://github.com/Sadami3066/Sora-Market) | Ed25519 签名的插件、技能与远程 MCP 市场索引，托管于 GitHub Pages |
| [Sadami3066/Sora-Maven](https://github.com/Sadami3066/Sora-Maven) | 静态 Maven 仓库，承载 `Sora-KotlinSDK`、`plugin-api` 与 `design` 制品 |
| [Sadami3066/sora-website](https://github.com/Sadami3066/sora-website) | 产品展示与下载门户 |
| [Sora-Purge](https://github.com/Sadami3066/Sora-Purge) · [sysu-materials-sora](https://github.com/Sadami3066/sysu-materials-sora) | 基于 `Sora-Maven` 独立构建的生态插件仓库示例 |

---

## 下载安装

所有平台安装包均随统一版本同步发布在 [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest)（附完整 `SHA256SUMS.txt` 校验）：

| 平台 | 发布制品 | 环境要求 |
| --- | --- | --- |
| **Android** | `Sora-0.1.0.apk`（正式签名通用包） | Android 10+（内置 Alpine Linux 需 `arm64-v8a`） |
| **Linux** | `AppImage`、`.deb`、`.rpm`、`.tar.gz`（`x64`） | 64 位 Linux |
| **Windows** | NSIS 安装包（`*-setup.exe`）、便携版（`*-portable.exe`） | Windows 10/11（64 位） |
| **macOS** | Apple Silicon（`arm64`）与 Intel（`x64`）`.dmg` / `.zip` | macOS 12+ |
| **独立 Host CLI** | `sora-host-0.1.0-<platform>.tar.gz` / `.zip` | 无界面 JVM 宿主与 `sora` CLI（JDK 21+） |
| **自托管中继** | `ghcr.io/sadami3066/sora-relay:0.1.0` / `:latest`（及源码归档） | Docker 或 Node.js 24+ |

### 一条命令跑起自托管中继

```bash
# Docker（推荐）
docker run -d --name sora-relay \
  -p 8443:8443 -v sora-relay-data:/data \
  ghcr.io/sadami3066/sora-relay:latest

# 或从源码启动：自动签发局域网 TLS 证书并输出扫码配对链接
pnpm install
./apps/relay/scripts/dev-relay.sh
```

---

## 在线文档与插件 API

完整的中英双语产品指南、插件 SDK 手册与架构文档已托管至 GitHub Pages：

👉 **[https://sadami3066.github.io/Sora/zh/](https://sadami3066.github.io/Sora/zh/)**

- **用户指南**：[快速开始](https://sadami3066.github.io/Sora/zh/guide/getting-started) · [Android 指南](https://sadami3066.github.io/Sora/zh/guide/android) · [桌面端指南](https://sadami3066.github.io/Sora/zh/guide/desktop) · [Orch 多端协同](https://sadami3066.github.io/Sora/zh/guide/orchestration) · [Memory v3](https://sadami3066.github.io/Sora/zh/guide/memory) · [自部署中继](https://sadami3066.github.io/Sora/zh/guide/self-hosting-relay)
- **插件开发**：[插件总览](https://sadami3066.github.io/Sora/zh/plugins/overview) · [快速上手](https://sadami3066.github.io/Sora/zh/plugins/quickstart) · [Runtime API 参考](https://sadami3066.github.io/Sora/zh/plugins/runtime-api) · [UI 扩展](https://sadami3066.github.io/Sora/zh/plugins/ui-extensions) · [清单与打包](https://sadami3066.github.io/Sora/zh/plugins/manifest-and-packaging) · [测试与签名](https://sadami3066.github.io/Sora/zh/plugins/testing-and-signing) · [发布到市场](https://sadami3066.github.io/Sora/zh/plugins/publishing)
- **架构与贡献**：[架构总览](https://sadami3066.github.io/Sora/zh/architecture/overview) · [工具执行层](https://sadami3066.github.io/Sora/zh/architecture/tool-harness) · [线协议](https://sadami3066.github.io/Sora/zh/architecture/protocol) · [参与贡献](https://sadami3066.github.io/Sora/zh/architecture/contributing) · [v0.1.0 发布说明](release-notes/v0.1.0.md)

---

## 从源码构建

环境要求：**JDK 21**、**Node.js 24+**、**pnpm 10+**；仅构建 Android 或插件时需要 **Android SDK 36**。

```bash
# 1. 本地运行桌面工作台（Kotlin 宿主服务 + React 界面 + Electron 外壳）
pnpm install
./gradlew :apps:host:installDist --no-daemon
pnpm build:web
pnpm dev:desktop

# 2. 运行全量 TypeScript 类型检查与单元测试（web / desktop / relay / protocol）
pnpm check:ts

# 3. 本地预览文档站
pnpm dev:docs

# 4. 运行共享核心与 Host JVM 测试（无需 Android SDK）
./scripts/gradlew-locked -Psora.hostOnly=true \
  :verifyModuleBoundaries :core:runtime:jvmTest :core:relay:jvmTest :apps:host:check
```

如需直接对接同级目录下的 `../Sora-KotlinSDK` 开发，传入 `-Psora.localSdk=true` 或设置 `SORA_LOCAL_SDK=1`。

---

## 参与贡献

欢迎提交 Issue、Pull Request、第三方插件或文档改进：

- 提交代码前请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)。
- 如发现安全漏洞，请按 [SECURITY.md](SECURITY.md) 私下报告。
- 版本变更见 [CHANGELOG.md](CHANGELOG.md) 与 [plugins/CHANGELOG.md](plugins/CHANGELOG.md)。

## 开源协议

本仓库代码遵循 [Apache License 2.0](LICENSE) 协议开源。内置运行时、字体与第三方开源组件声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
