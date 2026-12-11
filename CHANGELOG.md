# Changelog

## 0.2.1

### Android

- **本地模型下载页重构**：顶部搜索框接入 HuggingFace / hf-mirror / ModelScope 远程实时检索（防抖 450ms）；分类改为「推荐 / 热门 / 最新 / 适合本机」；卡片展示名称、简介、体积、量化格式与内存档位（内存够用 / 偏紧 / 可能不够），推荐依据设备内存、可用存储与 CPU ABI 自制排序。
- **只支持 GGUF**：模型清单参考 IRIDIS 的 GGUF 项，逐条核实 HuggingFace tree API 的真实文件名、体积与 LFS SHA-256，并确认 ModelScope 同名镜像；MNN / LiteRT 条目不再出现。
- **远程下载**：搜索结果可按仓库挑选量化文件（含分卷合并），下载沿用三源自动回退；远程模型登记到本机并在重启后恢复，SHA-256 缺失时仍校验体积与 GGUF 魔数。
- **设置页整合**：原「服务商」与「本地模型」合并为「模型设置」，顶部两个 tab 切换；服务商配置数据与入口行为保持不变。聊天页底部「去设置」改为打开「模型设置」首页。
- **品牌**：默认 bot 名称与工具提示里残留的可见 `Sora` 统一改为「小海兔」。
- **版本**：`0.2.1` / `versionCode 202`。

## 0.2.0

### Breaking changes

- **plugin-api: mini-app service removed.** `MiniappService` and its models (`MiniappApp`, `MiniappCreateRequest`, `MiniappEntry`, `MiniappEntryKind`, `MiniappInvalid`, `MiniappRun`, `MiniappScan`) are gone; plugins must not declare the `miniapp` capability. The removals are recorded in `apps/android/plugin-api/compat/level-7.allowlist` instead of bumping `PLUGIN_API_LEVEL`, so existing level-7 plugins keep loading.

## 0.1.0

Initial release. Sora is one product line at `0.1.0`: the Android app, the Desktop client, the self-hosted Relay, the shared Kotlin Multiplatform runtime, `@sora/protocol`, and the signed `.ddp` plugin platform.

### Platform

- **Android app `0.1.0`** (`io.github.sadami3066.sora`, `versionCode` 100, Android 10+/API 29+): Jetpack Compose assistant with the fluid Nebula Aura overlay, local JSONL sessions, the shared agent runtime, Alpine/`proot` Linux, Wireless ADB and Root system-access tiers, background virtual display, mini-apps, and an in-app updater that verifies the APK SHA-256 digest before installing.
- **Desktop client `0.1.0`**: Electron shell with the React 19 + Vite workbench and a local JVM `sora` Host sidecar; multi-bot chat, file/code preview and diff editing, integrated terminal, git worktrees and checkpoints, `sora://` deep links, and the Built-in Desktop Browser with live agent control, take-over/resume, and visual element capture.
- **Shared KMP runtime `0.1.0`** (`core/runtime-api`, `core/runtime`, `core/relay`): one agent engine for Android and JVM hosts, with JSONL session authority, tool approvals, jobs and timers, skills and MCP, compaction, CA-pinned Relay transport, and `mesh-v2` Orch host handover.
- **Self-hosted Relay `0.1.0`** (`apps/relay`, Node.js 24): HTTPS/WSS pairing, device presence, bot/worker routing, workspace file transfer, and Memory v3 sync; SQLite storage, CA-fingerprint pinning, per-device revocable tokens, a published Docker image, and `SORA_*` environment configuration.
- **Memory v3**: four budgets (living profile, people and relations, timeline and to-dos, deep FTS5 index), per-bot memory scope, reversible activity history, consolidation leases, and incremental cross-device sync over the Relay.
- **Orch / Super Mode**: multi-device orchestration with persistent local and remote workers, inline progress cards and artifacts, queued steering and follow-ups, and live Orch host handover across paired devices.
- **Models**: 42 built-in providers (API key or OAuth) plus custom OpenAI-compatible endpoints, per-session model and thinking level (`off` through `max`), context compaction, and automatic retries.
- **Bilingual UI**: English and Simplified Chinese across Android, Web, and Desktop; light and dark design tokens shared through the `design` module.

### Plugins

- **Plugin platform**: external plugins are Kotlin/Android modules compiled against the public SDK, packaged as Ed25519-signed `.ddp` bundles, verified before install and before every load, and pinned to the first-seen publisher `keyId`.
- **11 market plugins reset to `0.1.0`**: `amap`, `feishu`, `hotel`, `mail`, `micloud`, `rail`, `ride`, `wecom`, `sysu`, `wechat`, and `zanao`, all at API level 7 with `minHostVersion` `0.1.0`; the `mcpui-demo` module ships as a development sample rather than a market listing.
- **Official plugin suite**: nine modules in `plugins/official/` (Amap Maps, Feishu, RollingGo Hotels, Mail, MCP UI Demo, Xiaomi Cloud, 12306 Railway, DiDi Ride, WeCom) with a shared `cli-common` internal module, plus the standalone `plugins/template/` starter and the `plugins/sample/` E2E fixture.
- **SDK artifacts**: `plugin-api` `2.0.2` (API level 7, host UI API level 3) and `design` `1.1.0` published to Sora-Maven and consumed with `compileOnly`; the plugin ABI is checked against committed baselines.
- **Themes retired**: theme switching is part of the in-app design system, so no theme plugin is published or listed.

### Infrastructure and Docs

- **`@sora/protocol` `0.1.0`**: canonical client/server frame types and validators, bot/worker/`super.*`/`mesh-v2` route methods, Memory v3 wire schemas, and shared JSON test vectors.
- **Sora-Market**: the plugin, skill, and remote MCP catalog is served as an ECDSA-signed `registry.json` from GitHub Pages, with per-entry validation and checksum verification of published artifacts.
- **Sora-Maven**: static Maven repository for `plugin-api`, `design`, and the Kotlin SDK artifacts used by plugin builds.
- **Documentation site**: a bilingual VitePress site under `docs-site/` covering the user guide, plugin development, architecture, and contributing, deployed to GitHub Pages.
- **CI and releases**: tag-driven GitHub Actions for Android (`vX.Y.Z`), Desktop (`desktop-v*`), Relay (`relay-v*`), Plugin API (`plugin-api-v*`), and official plugins (`plugin-*-v*`); Android tags alone promote a release to Latest so the in-app updater stays on the app line.
- **Repository docs**: `README.md`/`README.cn.md`, `docs/` guides, `CONTRIBUTING.md`, and `SECURITY.md` rewritten for the `0.1.0` layout and version scheme.
