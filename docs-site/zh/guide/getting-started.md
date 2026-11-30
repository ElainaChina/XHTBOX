---
title: 快速开始
description: 在 Android 或桌面端安装 Sora，连接模型服务，配置你的第一个 Bot。
outline: deep
---

# 快速开始

Sora 是本地优先的个人 AI 智能体。Android 客户端、桌面工作台与可选的自托管中继共用同一套运行时，因此在一个界面上配置好的 Bot，在其它界面上行为一致。

## 开始之前

| 需要准备 | 说明 |
| --- | --- |
| Android 设备 | Android 10 或更高版本，用于运行手机客户端（`io.github.sadami3066.sora`）。 |
| 桌面系统 | Windows、macOS 或 Linux，用于运行 Electron 工作台。 |
| 模型访问 | 受支持服务商的 API Key 或 OAuth 账号，或任意兼容 OpenAI 的自定义端点。 |
| 可选中继 | 一台 Linux 主机或容器平台，装有 Node.js 24+，用于多设备配对。 |

Sora 不依赖任何托管账号体系。密钥、对话与文件都留在你自己的设备上；网络请求只发往你配置的模型服务，以及你自建的中继（如果启用）。

## 在 Android 上安装

1. 从 [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest) 下载最新的 `Sora-<版本>.apk`。
2. 打开 APK，按系统提示允许从浏览器或文件管理器安装。
3. 启动 Sora，完成首次引导。

首次引导包含几步：

- **你的名字** —— Sora 如何称呼你。
- **你的 Bot** —— 默认 Bot 的名称与头像，之后可以随时修改。
- **外观** —— 主题与阅读偏好。
- **模型服务** —— 添加 API Key、使用 OAuth 登录受支持的服务商，或接入兼容 OpenAI 的自定义端点。
- **联网搜索（可选）** —— 需要实时搜索结果时添加搜索服务商的 Key。
- **工作模式** —— 日常对话从 **Bot** 模式开始；**Orch** 模式用于多步骤、跨设备的任务。

所有引导步骤都可以跳过，之后再在**设置**中调整。

### 把 Sora 设为系统助手

要从任意界面唤起浮层：

- 在 Android 系统设置中把 Sora 设为默认数字助理，或
- 开启悬浮窗，在任意应用上点击悬浮球。

浮层里有输入框、语音输入，以及切换 Bot 或会话的入口。

## 在桌面端安装

从 [GitHub Releases](https://github.com/Sadami3066/Sora/releases?q=desktop-v) 下载对应平台的安装包：

| 平台 | 安装包 |
| --- | --- |
| Linux | `AppImage`、`deb`、`rpm`、`tar.gz` |
| macOS | `dmg`、`zip` |
| Windows | `nsis` 安装程序、便携版可执行文件 |

桌面应用会自动管理本地 JVM 宿主服务，注册 `sora://` 深链协议，并将用户数据存放在 `~/.sora`。

### 从源码运行桌面端

```bash
pnpm install
./gradlew :apps:host:installDist --no-daemon
pnpm --filter @sora/web build
pnpm dev:desktop
```

启动后，工作台通过本机回环的 HTTP/SSE 接口与宿主服务通信。工作台布局与内置浏览器见[桌面端指南](/zh/guide/desktop)。

## 配置模型并开始对话

- 每个会话可单独选择服务商与模型；只有在任务确实需要时才调高**思考强度**（`off` 到 `max`）。
- 输入框支持斜杠命令：`/compact` 压缩会话上下文，`/goal` 记录长期目标，`/skill:<名称>` 运行已安装的技能。
- 单条消息最多可附加 20 个文件；上下文环会显示 token 与费用明细。
- 对话以会话日志的形式保存在本地，可恢复、复制分支或导出。

## 选择系统访问级别

Sora 的工具在特定的执行级别下运行。建议先用 **Standard**，确有需要再升级。

| 级别 | 能做什么 | 需要的授权 |
| --- | --- | --- |
| **Standard** | 内置 Alpine Linux 工作区、文件、日历、小程序、插件 | 无需额外权限 |
| **无线调试（ADB）** | 读取屏幕、点击/滑动/输入、后台虚拟屏自动化 | 在**设置 → 系统访问**中配对一次 |
| **Root** | 与 Standard 共享文件、独立快照的系统级 Linux 环境 | 设备已获取 Root |

应用会始终显示当前实际生效的级别；高一级不可用时会自动回退。细节与限制见 [Android 指南](/zh/guide/android)。

## 用 Bot 组织工作

每个 Bot 都是一套独立的助手配置，拥有自己的：

- 头像、简介与系统指令，
- 工作区目录，
- 工具策略 —— 技能、插件、MCP 连接器、屏幕/浏览器工具、小程序，
- 记忆范围：**Personal**、**Work only** 或 **Off**。

一次安装可以托管多个 Bot，已配对的设备之间也可以把对方的 Bot 当作远程 Worker 使用。

## 连接多台设备（可选）

如果你的设备不止一台，并希望它们共享 Bot、记忆与协同状态，可以部署中继并配对设备：

1. 按[自部署中继](/zh/guide/self-hosting-relay)的步骤启动中继，拿到配对链接。
2. 在每台设备上打开**设置 → 连接设备**，粘贴配对链接，然后输入登录密钥（第一台设备）或短时效配对码。
3. 配对链接中包含 CA 指纹（`#fp=…`）；若服务器指纹不匹配，Sora 会直接拒绝连接。

## 第一批可以尝试的事

- 在 **Orch** 模式里交给它一个多步骤任务，观察 Worker 以任务卡片的形式出现。
- 让 Sora 生成一个**小程序**（例如"做一个阅读打卡"），并把它添加到手机桌面。
- 从 **Sora-Market** 安装一个签名插件，再为某个 Bot 启用。
- 新建一个**定时任务**（一次、每天、工作日、周末或每周），在指定时间向某个会话发送提示。

## 更新

Android 版本最多每 24 小时检查一次 `Sadami3066/Sora` 的最新发布，下载对应的 APK、校验发布页给出的 SHA-256 摘要后才允许安装。桌面端通过下载新的安装包更新。

## 下一步

- [Android 指南](/zh/guide/android) —— 浮层、Linux 环境、ADB、Root、小程序。
- [桌面端指南](/zh/guide/desktop) —— 工作台、内置浏览器、命令行。
- [Orch 多端协同](/zh/guide/orchestration) —— 团队、Worker 与宿主热切换。
- [Memory v3 记忆](/zh/guide/memory) —— Sora 记住了什么，以及如何控制。
- [自部署中继](/zh/guide/self-hosting-relay) —— Docker、systemd、TLS。
