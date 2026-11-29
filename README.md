<div align="center">

<img src="docs/media/mascot.webp" width="96" alt="Sora" />

# Sora

**Cross-Platform Personal AI Agent Ecosystem — Android · Desktop · JVM Host · Self-Hosted Relay · Plugins**

<sub>Local-first assistant with Orch multi-device orchestration, Memory v3, live Desktop Browser control, fluid Nebula overlay, and signed `.ddp` plugins.</sub>

English · [简体中文](README.cn.md)

<a href="https://github.com/Sadami3066/Sora/releases/latest"><img src="https://img.shields.io/github/v/release/Sadami3066/Sora?style=for-the-badge&logo=github&label=Download&color=111111" alt="Download latest Sora release" /></a>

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

[Architecture](#architecture) · [Packages & Repositories](#packages--repositories) · [Quick Start](#quick-start) · [Development](#development) · [Documentation](#documentation) · [Contributing](#contributing)

---

## Overview

**Sora** is a local-first, cross-device personal AI agent ecosystem:

- **Android (`apps/android`)**: Native Jetpack Compose assistant (`io.github.sadami3066.sora`). Summon the fluid **Nebula Aura Overlay** from anywhere on your phone, run Linux commands inside Alpine/proot (or Root), automate phone UI via Wireless ADB and background virtual display, run interactive HTML mini-apps, and load signed `.ddp` plugins.
- **Desktop & Web (`apps/desktop` + `apps/web` + `apps/host`)**: Cross-platform Electron workbench powered by the local JVM `sora` Host sidecar. Includes multi-bot chats, file/code preview & diff editing, integrated terminal, git worktrees, and a **Built-in Desktop Browser** with live agent control, instant **Take over / Resume** handoff, and visual element capture straight into chat.
- **Orch Mode (Multi-Device Orchestration & Host Handover)**: Turn any conversation into an orchestrator that dispatches persistent local and remote-device workers, streams cards and deliverables back inline, accepts queued follow-ups, and supports live **Orch Host Handover** across paired devices (`mesh-v2`).
- **Shared Core (`core/runtime-api`, `core/runtime`, `core/relay`)**: Kotlin Multiplatform runtime (`JvmCommon` + `Android`) powering both the mobile app and desktop host daemon with identical session logs, Memory v3, timers, approvals, and relay sync.
- **Memory v3**: Four-budget long-term memory — living profile, people & relations, timeline & to-dos, and deep FTS5 search index — with per-bot memory scope, revertible history, consolidation leases, and multi-device sync.
- **Self-Hosted Relay (`apps/relay` + `packages/protocol`)**: Lightweight Node.js ≥ 24 HTTPS/WSS server (`@sora/relay 0.2.0`, `@sora/protocol 0.2.0`) for CA-pinned pairing, live presence, bot/worker routing, workspace attachment transfer, and Memory v3 sync.
- **Plugins (`plugins/`)**: Ten official `.ddp` modules (`feishu`, `wecom`, `micloud`, `mail`, `amap`, `rail`, `hotel`, `ride`, `themes`, `mcpui-demo`), a standalone third-party Gradle starter template, and E2E verification fixtures.

All conversations, provider keys, and workspaces stay on your own hardware by default, communicating only with the model endpoints or self-hosted relay you configure.

## Architecture

```mermaid
flowchart LR
    subgraph Mobile["Android Device · apps/android"]
        AND["Sora Android App (io.github.sadami3066.sora)"]
        OVL["Nebula Aura Overlay · ADB · Alpine proot"]
        PLUG["Signed .ddp Plugins (plugins/official)"]
        AND --- OVL
        AND <--> PLUG
    end

    subgraph PC["Desktop Workstation · Win / macOS / Linux"]
        EL["Electron Shell (apps/desktop)"]
        WEB["React Workbench + Built-in Browser (apps/web)"]
        HOST["JVM Host Sidecar (apps/host · Ktor + CLI)"]
        EL <--> WEB
        WEB <-->|"HTTP / SSE / Deep Link (sora://)"| HOST
    end

    subgraph SharedCore["Shared Kotlin Multiplatform Core"]
        CORE["core/runtime · core/relay · core/runtime-api"]
        MEM["Memory v3 · Orch Orchestrator · JSONL Logs"]
        CORE --- MEM
    end

    subgraph Sync["Self-Hosted Relay · Optional"]
        RLY["Sora Relay (@sora/relay)"]
        PRT["@sora/protocol (JSON Vectors)"]
        DB[("SQLite WAL · Memory v3 & Leases")]
        RLY --- PRT
        RLY --- DB
    end

    subgraph Ext["Companion Repositories"]
        SDK["Sora-KotlinSDK (io.github.sadami3066.sora.sdk)"]
        MKT["Sora-Market (ECDSA Registry & .ddp Assets)"]
        MVN["Sora-Maven (SDK · plugin-api · design)"]
    end

    AND --> SharedCore
    HOST --> SharedCore
    AND <-->|"WSS / HTTPS · CA Pinning"| RLY
    HOST <-->|"WSS / HTTPS · Mesh v2 & Orch Handover"| RLY
    SharedCore -.->|"Agent Harness"| SDK
    AND -.->|"Plugins · Skills · MCP"| MKT
    PLUG -.->|"compileOnly"| MVN
```

## Packages & Repositories

### Inside this Monorepo

| Path | Stack | Responsibility |
|---|---|---|
| [`core/runtime-api/`](core/runtime-api/) | Kotlin JVM | Pure runtime contracts decoupling tool/approval/memory abstractions from hosts |
| [`core/runtime/`](core/runtime/) | Kotlin Multiplatform | Session JSONL engine, Orch orchestration, Memory v3 SQLite/FTS5, timers, skills, MCP |
| [`core/relay/`](core/relay/) | Kotlin Multiplatform | Relay WebSocket/HTTP client, multi-device bot/worker gateway, live Orch host failover |
| [`apps/android/`](apps/android/) | Kotlin · Compose · Gradle | Android client, Nebula overlay, Alpine/proot + Wireless ADB/Root bridge, `:design` (`1.1.0`), `:plugin-api` (`2.0.2`) |
| [`apps/host/`](apps/host/) | Kotlin · Ktor · Clikt | Desktop JVM Host daemon & CLI (`sora`), REST/SSE local API, Desktop Browser bridge |
| [`apps/web/`](apps/web/) | React 19 · TypeScript · Vite | Desktop & browser UI workbench, Built-in Browser panel, Orch workspace, management center |
| [`apps/desktop/`](apps/desktop/) | Electron · TypeScript · esbuild | Native window shell (`io.github.sadami3066.sora.desktop`), tray, `sora://` deep links, `WebContentsView` browser host |
| [`apps/relay/`](apps/relay/) | Node 24 · TypeScript · SQLite | Self-hosted relay (`@sora/relay`), pairing, presence, `mesh-v2` routing, Memory v3 & leases |
| [`packages/protocol/`](packages/protocol/) | TypeScript · JSON Vectors | Canonical wire frames, validation schemas, and shared TypeScript/Kotlin test vectors (`@sora/protocol`) |
| [`plugins/`](plugins/) | Kotlin · `.ddp` | Official plugins (`plugins/official`), starter template (`plugins/template`), compat sample (`plugins/sample`) |

### Ecosystem Repositories

| Repository | Purpose | Link |
|---|---|---|
| **Sora-KotlinSDK** | Reusable KMP (`Android` + `JVM`) agent runtime SDK (`pi-ai`, `pi-agent`, `pi-mcp`, `pi-coding-agent`) | [Sadami3066/Sora-KotlinSDK](https://github.com/Sadami3066/Sora-KotlinSDK) |
| **Sora-Market** | ECDSA-signed plugin, skill & remote MCP catalog served via GitHub Pages | [Sadami3066/Sora-Market](https://github.com/Sadami3066/Sora-Market) |
| **Sora-Maven** | Static GitHub Pages Maven host for `Sora-KotlinSDK`, `plugin-api`, and `design` artifacts | [Sadami3066/Sora-Maven](https://github.com/Sadami3066/Sora-Maven) |
| **sora-website** | Product showcase, download portal, and design showcase site | [Sadami3066/sora-website](https://github.com/Sadami3066/sora-website) |
| **Sora-Purge** & **sysu-materials-sora** | Standalone showcase/ecosystem plugin repositories built on `Sora-Maven` | [Sora-Purge](https://github.com/Sadami3066/Sora-Purge) · [sysu-materials-sora](https://github.com/Sadami3066/sysu-materials-sora) |

## Quick Start

### 1. Install on Android

1. Download `Sora-<version>.apk` (for example `Sora-2.0.3.apk`) from [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest) (requires Android 10+).
2. Follow onboarding to add a model provider (42 built-in providers or custom OpenAI-compatible endpoints) and initialize the in-app Alpine Linux environment.
3. Optionally enable **Wireless debugging** or **Root** under **Settings → System access** to allow virtual-screen UI automation, and set Sora as your default assistant app to invoke the **Nebula Aura Overlay**.

> Note: Upgrading from older `io.github.whywood.superpi` builds uses the new `io.github.sadami3066.sora` application ID — export important sessions before uninstalling an old package.

### 2. Install or Run on Desktop

1. Download the `Sora-<version>-<arch>` installer (`AppImage`/`deb`, `dmg`, or `nsis` `.exe`) from [GitHub Releases](https://github.com/Sadami3066/Sora/releases?q=desktop-v).
2. Or run Desktop from source:

```bash
pnpm install
./gradlew :apps:host:installDist --no-daemon
pnpm --filter @sora/web build
pnpm dev:desktop
```

User data is stored in `~/.sora` (with automatic compatibility fallback for `~/.super-pi`) and maintainer secrets read `~/.config/sora/secrets` (fallback `~/.config/superpi/secrets`).

### 3. Self-Host the Relay (`apps/relay`)

```bash
# Docker (published on relay-v* tags)
docker run -d --name sora-relay \
  -p 8443:8443 -v sora-relay-data:/data \
  ghcr.io/sadami3066/sora-relay:latest

# Or from source with automatic LAN TLS cert & pairing QR link
pnpm install
./apps/relay/scripts/dev-relay.sh
```

See [Self-Hosting Relay](docs/user/self-hosting-relay.md) for `SORA_*` environment variables, systemd (`sora-relay.service`), and TLS certificate pinning.

## Development

```bash
# TypeScript workspace (@sora/protocol, @sora/relay, @sora/web, @sora/desktop)
pnpm install
pnpm typecheck
pnpm test
pnpm build:web
pnpm build:desktop

# Host CLI + Shared Core JVM tests (no Android SDK needed)
./scripts/gradlew-locked -Psora.hostOnly=true :verifyModuleBoundaries :core:runtime:jvmTest :core:relay:jvmTest :apps:host:check :apps:host:installDist

# Full Android + Core + Host + Plugins suite (JDK 21 + Android SDK 36)
./scripts/check-all.sh
```

To build against a sibling checkout of `../Sora-KotlinSDK` without publishing to Maven, pass `-Psora.localSdk=true` or export `SORA_LOCAL_SDK=1`.

For release tagging conventions (`vX.Y.Z`, `desktop-v*`, `relay-v*`, `plugin-api-v*`, `plugin-*-v*`), see [Release Engineering](docs/contributing/release.md).

## Documentation

- **Users**: [Documentation Index](docs/README.md) · [Getting Started](docs/user/getting-started.md) · [Self-Hosting Relay](docs/user/self-hosting-relay.md) · [Release Notes 2.0.3](release-notes/v2.0.3.md)
- **Plugin Authors**: [Plugin Overview](docs/plugins/README.md) · [Quick Start](docs/plugins/quickstart.md) · [Manifest & Packaging](docs/plugins/manifest-and-packaging.md) · [Runtime API](docs/plugins/runtime-api.md) · [UI Extensions](docs/plugins/ui-extensions.md) · [Market Policy](docs/plugins/market-policy.md)
- **Contributors**: [Architecture](docs/contributing/architecture.md) · [Developer Guide](docs/contributing/development.md) · [Release Engineering](docs/contributing/release.md) · [Context Reference](docs/contributing/context/README.md)

## Contributing & Security

Issues and PRs are welcome—read [CONTRIBUTING.md](CONTRIBUTING.md) first. Please report security vulnerabilities privately as described in [SECURITY.md](SECURITY.md).

## License

Code in this repository is licensed under [Apache-2.0](LICENSE). Third-party components, bundled Linux binaries, fonts, and brand assets are documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
