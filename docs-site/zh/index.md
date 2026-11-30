---
layout: home
title: Sora — 本地优先的个人 AI 智能体
titleTemplate: false
description: Sora 是本地优先的个人 AI 智能体，覆盖 Android、桌面端与自托管中继，支持签名插件、Memory v3 长期记忆与 Orch 多端协同。

hero:
  name: Sora
  text: 跨设备，同一个助手
  tagline: 本地优先的个人 AI 智能体，覆盖 Android、桌面端与自托管中继。
  image:
    src: /mascot.webp
    alt: Sora 吉祥物
  actions:
    - theme: brand
      text: 开始使用
      link: /zh/guide/getting-started
    - theme: alt
      text: 插件开发
      link: /zh/plugins/overview

features:
  - title: 本地优先，数据私有
    details: 对话、模型密钥、工作区与长期记忆都留在你自己的设备上；Sora 只连接你配置的模型服务与自建中继。
  - title: Android 与桌面，共用同一运行时
    details: 手机端是带系统级浮层的原生 Compose 应用，桌面端是内置浏览器的 Electron 工作台，共用同一套 Kotlin Multiplatform 核心。
  - title: 签名插件与插件市场
    details: 基于 plugin-api 用 Kotlin 开发插件，以 Ed25519 签名的 .ddp 包分发到 Sora-Market；安装一次，所有 Bot 都能用。
  - title: Orch 协同与 Memory v3
    details: 把任意对话切换为 Orch 调度台，在已配对设备上派发持久 Worker；Memory v3 同步活档案、人物关系与时间线。
  - title: 自部署中继
    details: 用 Docker 或 systemd 部署轻量 Node.js 中继，手机与电脑即可配对互通；TLS 以 CA 指纹固定，不经过任何第三方服务器。
  - title: 端到端开源
    details: Apache-2.0 单仓库：Android 客户端、桌面壳、共享运行时、中继、线协议、插件 SDK 与本文档站。
---

## 界面一览

<div class="sora-showcase-desktop">
  <figure class="sora-shot">
    <img src="/screenshots/desktop-workbench-light.png" alt="Sora 桌面端白云浅色工作台" loading="lazy" />
    <figcaption>桌面工作台 —— 白云浅色、任务清单与长期目标</figcaption>
  </figure>
  <figure class="sora-shot">
    <img src="/screenshots/desktop-orch-dark.png" alt="Sora 桌面端星空深色 Orch 多端协同" loading="lazy" />
    <figcaption>Orch 多端协同 —— 星空深色下同时调度电脑与手机</figcaption>
  </figure>
</div>

<div class="sora-showcase-mobile">
  <figure class="sora-shot">
    <img src="/screenshots/android-home-light.png" alt="Sora Android 主界面" loading="lazy" />
    <figcaption>Android 主界面 —— 克制清透的首屏</figcaption>
  </figure>
  <figure class="sora-shot">
    <img src="/screenshots/android-market-light.png" alt="Sora Android 插件市场" loading="lazy" />
    <figcaption>Sora 插件市场 —— 签名插件一键安装</figcaption>
  </figure>
  <figure class="sora-shot">
    <img src="/screenshots/android-basetools-light.png" alt="Sora Bot 基础工具配置" loading="lazy" />
    <figcaption>Bot 能力边界 —— 细粒度基础工具开关</figcaption>
  </figure>
</div>

## 一个助手，三个界面

| 界面 | 能力 | 继续阅读 |
| --- | --- | --- |
| **Android** | 系统级助手浮层、内置 Alpine Linux 工作区、ADB 与 Root 自动化、小程序与签名插件。 | [Android 指南](/zh/guide/android) |
| **桌面端** | 多 Bot 对话、代码与 Diff 编辑、终端、Git Worktree，以及智能体可实时操控、你可随时接管的内置浏览器。 | [桌面端指南](/zh/guide/desktop) |
| **中继** | 可选的自托管同步：在线状态、跨端 Bot 与 Worker 路由、文件传输、共享 Memory v3。 | [自部署中继](/zh/guide/self-hosting-relay) |

## 从这里开始

- **第一次使用** —— 安装应用、连接模型服务、发出第一个任务：[快速开始](/zh/guide/getting-started)。
- **有多台设备** —— 配对手机与电脑，让一个对话同时调度两端：[Orch 多端协同](/zh/guide/orchestration)。
- **想扩展能力** —— 开发并发布签名插件：[插件开发](/zh/plugins/overview)。
- **想读懂内部** —— 会话、工具执行层与线协议：[架构总览](/zh/architecture/overview)。

## 环境要求

| 组件 | 要求 |
| --- | --- |
| Android 客户端 | Android 10 或更高版本；内置 Linux 环境需要 `arm64-v8a` |
| 桌面端 | Windows、macOS 或 Linux，64 位 |
| 桌面端源码运行 | JDK 21、Node.js 24+、pnpm |
| 中继 | Node.js 24+ 或 Docker，持久化数据目录；公网部署需配置 TLS |
| 模型访问 | API Key、OAuth 账号，或兼容 OpenAI 的自定义端点 |

## 从源码运行

```bash
# 桌面工作台（Kotlin 宿主服务 + Electron 外壳）
pnpm install
./gradlew :apps:host:installDist --no-daemon
pnpm --filter @sora/web build
pnpm dev:desktop
```

```bash
# 可选的中继：自动签发局域网 TLS 证书并输出配对链接
pnpm install
./apps/relay/scripts/dev-relay.sh
```

Android 与桌面端的正式安装包见 [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest)。
