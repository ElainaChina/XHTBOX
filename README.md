<div align="center">

<img src="docs/media/mascot.webp" width="88" alt="Sora" />

# Sora

### Your personal AI, on every device you own.

One assistant across Android and Desktop. Local-first by default, orchestrated across devices when you need both, and extensible through signed plugins.

English · [简体中文](README.cn.md)

<p>
  <a href="https://github.com/Sadami3066/Sora/releases/latest"><img src="https://img.shields.io/github/v/release/Sadami3066/Sora?style=for-the-badge&logo=github&label=Download&color=2563EB" alt="Download latest Sora release" /></a>
  <a href="https://sadami3066.github.io/Sora/"><img src="https://img.shields.io/badge/Docs_%26_Plugin_API-sadami3066.github.io%2FSora-141A24?style=for-the-badge&logo=vitepress&logoColor=white" alt="Sora Documentation & Plugin API" /></a>
</p>

<p>
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Desktop-Windows%20%7C%20macOS%20%7C%20Linux-444F63?style=flat-square" alt="Windows macOS Linux" />
  <img src="https://img.shields.io/badge/License-Apache--2.0-2563EB?style=flat-square" alt="Apache-2.0" />
</p>

<br />

<img src="docs/media/screenshots/desktop-workbench-light.png" width="100%" alt="Sora Desktop Workbench in Cumulus Light" />

<sub>Desktop Workbench in Cumulus Light — calm typography, transparent step timelines, task checklists, and long-running goals.</sub>

</div>

<p align="center">
  <a href="#the-product">Product &amp; Craft</a> ·
  <a href="#across-your-devices">Desktop &amp; Android</a> ·
  <a href="#for-engineers-how-sora-is-built">Architecture</a> ·
  <a href="#download-sora">Download</a> ·
  <a href="https://sadami3066.github.io/Sora/">Documentation</a> ·
  <a href="#contributing--community">Contributing</a>
</p>

---

## The Product

Most AI tools live inside someone else's browser tab. They can write about your work, yet they cannot touch your files, see your phone, or help inside the window right in front of you. Close the tab, and the context evaporates.

**Sora starts from a simpler idea:** your assistant should live on the devices you already carry and work on — quietly, privately, and with real hands when you invite it to help.

### Designed to stay out of your way

Every surface in Sora is shaped around reading and calm focus rather than visual noise:

- **Two complete palettes, not an inverted filter.** *Cumulus Light* (`#F2F6FB`) and *Starfield Dark* (`#070B18`) are tuned independently for contrast, borders, muted labels, and code blocks — clear at noon and effortless at midnight.
- **Hierarchy through space, not boxes.** One focal point per screen, linear iconography, and restrained motion that clarifies state transitions instead of competing for attention.
- **Honest progress, quiet answers.** While Sora reads files, runs checks, or navigates a page, every step streams inside a collapsible timeline. When it finishes, the answer stands cleanly on its own.

---

## Across Your Devices

### On your Desktop — a workbench that works beside you

Your conversations sit next to your workspace files, live diffs, integrated terminal, and git worktrees. When a task crosses onto the web, Sora opens its **built-in browser** right beside the chat: watch it click, scroll, and inspect pages in real time, then press **Take over** whenever you want the wheel — for a login, a payment, or a final review — and **Resume** when you are ready.

<div align="center">
  <img src="docs/media/screenshots/desktop-orch-dark.png" width="100%" alt="Sora Orch Multi-Device Orchestration in Starfield Dark" />
  <br />
  <sub>Orch Mode in Starfield Dark — coordinate persistent workers across your desktop workstation and paired Android phone from a single thread.</sub>
</div>

### In your Pocket — native speed, real capabilities

Sora for Android is not a shrunk-down web view. Summon the fluid **Nebula Aura overlay** from anywhere on your phone, keep a real Linux workspace in your pocket when you need it, automate repetitive on-screen chores safely, and expand what Sora can do with one-tap **signed plugins** from Sora Market.

<div align="center">
  <table>
    <tr>
      <td align="center" width="33%">
        <img src="docs/media/screenshots/android-home-light.png" width="100%" alt="Sora Android Home" />
        <br />
        <sub><strong>Calm entry</strong><br />Awake and ready — no clutter between you and the task.</sub>
      </td>
      <td align="center" width="33%">
        <img src="docs/media/screenshots/android-market-light.png" width="100%" alt="Sora Plugin Market on Android" />
        <br />
        <sub><strong>Signed Sora Market</strong><br />Add travel, mail, maps, or campus tools with one tap.</sub>
      </td>
      <td align="center" width="33%">
        <img src="docs/media/screenshots/android-basetools-light.png" width="100%" alt="Per-Bot Base Tools on Android" />
        <br />
        <sub><strong>Clear bot boundaries</strong><br />Decide exactly which tools each bot may use.</sub>
      </td>
    </tr>
  </table>
</div>

### One mind, clear boundaries

- **Orch multi-device orchestration.** Switch any conversation into **Orch** to dispatch persistent workers across your paired desktop and phone. Ask from the couch while your workstation compiles and tests; start at your desk while your phone checks an app.
- **Goals and background work.** Give Sora a multi-step objective with a clear finish condition, or schedule recurring reminders and background commands that keep moving without blocking your chat.
- **Per-bot capability controls.** Every bot carries its own persona, instructions, memory scope, and **Base tools** switchboard — a quiet writing partner does not need terminal jobs or screen control.
- **Memory you can read and undo.** Sora remembers preferences, people, and ongoing context locally on your device, and lets you inspect, edit, or revert any change at any time.
- **Private by default.** Conversations, API keys, workspaces, and memories stay on your own hardware. Sora connects only to the model providers you configure (40+ built-in providers, OAuth, or any OpenAI-compatible endpoint) and, if you choose to pair devices, a lightweight Relay you host yourself.

---

## For Engineers: How Sora Is Built

If you want to inspect, hack on, self-host, or write plugins for Sora, here is what is actually under the hood and why the boundaries are drawn where they are.

### Four engineering decisions that keep it sane

1. **One shared runtime — zero mobile/desktop drift.**
   Both the Android app (`apps/android`) and the Desktop JVM sidecar (`apps/host`) compile the exact same Kotlin Multiplatform runtime (`core/runtime`, `core/relay`, `core/runtime-api`). Session logs, Memory v3, tool policy gating, `goal` / `job` execution loops, timers, and `mesh-v2` wire handling are written once and verified against shared protocol test vectors (`packages/protocol`). Android is not a second-class port, and Desktop is not a TypeScript reimplementation of the agent loop.
2. **Plain files and SQLite, not an opaque state soup.**
   Every conversation is an append-only JSONL log on disk (`~/.sora` on desktop, app-private storage on Android). Memory v3 runs on SQLite WAL with FTS5 full-text indexing, four explicit token budgets (living profile, people & relations, timeline & to-dos, deep search), and consolidation leases so multi-device sync stays deterministic. Large tool outputs spill cleanly to disk with line-indexed previews instead of thrashing the context window.
3. **A strict tool harness with uniform bot policies.**
   Core file and search tools (`read`, `edit`, `write`, `bash`, `grep`, `find`, `ls`) enforce read-before-edit checks, binary guards, and bounded output truncation. Optional built-in tools (web search/fetch, checklist, `goal`, `job`, timers) plus platform scopes (screen, mini-apps, built-in browser) pass through a single canonical `BotBaseToolPolicy` on both Android and Host — disabling a tool removes it from both the tool registry and the system prompt, and notifies active sessions cleanly.
4. **Signed plugins and a dumb, verifiable Relay.**
   Plugins are Kotlin `.ddp` archives compiled against an explicit-API, ABI-checked `plugin-api`, declaring every capability up front and verified with Ed25519 signatures at install time (both the registry index and each `.ddp` package). The optional Relay (`apps/relay`, Node 24 + SQLite) only handles authenticated routing, presence, attachment transfer, and Memory v3 sync over TLS pinned by CA fingerprint. Turn the Relay off, and every local feature keeps working without complaint.

### System Architecture

```mermaid
flowchart LR
    subgraph Mobile["Android · apps/android"]
        AND["Sora Android (Compose)"]
        OVL["Nebula Aura · Alpine proot · ADB/Root"]
        PLUG["Ed25519-Signed .ddp Plugins"]
        AND --- OVL
        AND <--> PLUG
    end

    subgraph Desktop["Desktop · Win / macOS / Linux"]
        EL["Electron Shell (apps/desktop)"]
        WEB["React 19 Workbench & Browser UI (apps/web)"]
        HOST["JVM Host Daemon & CLI (apps/host · Ktor)"]
        EL <--> WEB
        WEB <-->|"HTTP / SSE / sora://"| HOST
    end

    subgraph Core["Shared KMP Runtime"]
        RT["core/runtime · core/relay · core/runtime-api"]
        DATA["JSONL Logs · SQLite WAL Memory v3 · Tool Harness"]
        RT --- DATA
    end

    subgraph Relay["Optional Self-Hosted Relay"]
        RLY["@sora/relay (Node 24 · SQLite)"]
        PRT["@sora/protocol (Canonical JSON Vectors)"]
        RLY --- PRT
    end

    subgraph Eco["Ecosystem"]
        SDK["Sora-KotlinSDK"]
        MKT["Sora-Market (Signed Registry)"]
        MVN["Sora-Maven (SDK · plugin-api · design)"]
    end

    AND --> Core
    HOST --> Core
    AND <-->|"WSS / HTTPS · CA Pinning"| Relay
    HOST <-->|"WSS / HTTPS · mesh-v2 & Handover"| Relay
    Core -.-> SDK
    AND -.-> MKT
    PLUG -.->|"compileOnly"| MVN
```

### Monorepo Map

| Module | Stack | Role |
| --- | --- | --- |
| [`core/runtime-api/`](core/runtime-api/) | Kotlin JVM | Pure contracts decoupling runtime, tools, approvals, and memory from hosts |
| [`core/runtime/`](core/runtime/) | Kotlin Multiplatform | JSONL session engine, Orch orchestration, Memory v3 (SQLite/FTS5), `goal`/`job`, timers, skills, MCP |
| [`core/relay/`](core/relay/) | Kotlin Multiplatform | Relay WebSocket/HTTP client, multi-device bot/worker routing, live Orch host handover |
| [`apps/android/`](apps/android/) | Kotlin · Compose | Android app (`io.github.sadami3066.sora`), Nebula overlay, Alpine/proot, Wireless ADB/Root, `:design`, `:plugin-api` |
| [`apps/host/`](apps/host/) | Kotlin · Ktor · Clikt | Desktop JVM sidecar & standalone `sora` CLI, local REST/SSE API, Desktop Browser bridge |
| [`apps/web/`](apps/web/) | React 19 · TypeScript · Vite | Desktop & browser workbench, Built-in Browser panel, Orch workspace, management center |
| [`apps/desktop/`](apps/desktop/) | Electron · TypeScript | Native window shell (`io.github.sadami3066.sora.desktop`), tray, `sora://` deep links, `WebContentsView` host |
| [`apps/relay/`](apps/relay/) | Node 24 · TypeScript · SQLite | Self-hosted relay (`@sora/relay`) for pairing, presence, `mesh-v2` routing, and Memory v3 sync |
| [`packages/protocol/`](packages/protocol/) | TypeScript · JSON | Wire frame schemas and cross-language Kotlin/TypeScript test vectors (`@sora/protocol`) |
| [`plugins/`](plugins/) | Kotlin · `.ddp` | 9 official plugins (`amap`, `feishu`, `hotel`, `mail`, `mcpui-demo`, `micloud`, `rail`, `ride`, `wecom`), starter template & compat sample |
| [`docs-site/`](docs-site/) | VitePress | Bilingual documentation & Plugin API site deployed to [GitHub Pages](https://sadami3066.github.io/Sora/) |

### Companion Repositories

| Repository | Purpose |
| --- | --- |
| [Sadami3066/Sora-KotlinSDK](https://github.com/Sadami3066/Sora-KotlinSDK) | Reusable KMP (`Android` + `JVM`) agent SDK (`pi-ai`, `pi-agent`, `pi-mcp`, `pi-coding-agent`) |
| [Sadami3066/Sora-Market](https://github.com/Sadami3066/Sora-Market) | Ed25519-signed plugin, skill, and remote MCP registry served over GitHub Pages |
| [Sadami3066/Sora-Maven](https://github.com/Sadami3066/Sora-Maven) | Static Maven repository hosting `Sora-KotlinSDK`, `plugin-api`, and `design` artifacts |
| [Sadami3066/sora-website](https://github.com/Sadami3066/sora-website) | Product landing site and download portal |
| [Sora-Purge](https://github.com/Sadami3066/Sora-Purge) · [sysu-materials-sora](https://github.com/Sadami3066/sysu-materials-sora) | Standalone ecosystem plugin repositories built against `Sora-Maven` |

---

## Download Sora

Every platform ships together in each unified release on [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest) (`SHA256SUMS.txt` included):

| Platform | Artifacts | Requirements |
| --- | --- | --- |
| **Android** | `Sora-0.1.0.apk` (signed universal release) | Android 10+ (`arm64-v8a` for bundled Alpine Linux) |
| **Linux** | `AppImage`, `.deb`, `.rpm`, `.tar.gz` (`x64`) | 64-bit Linux |
| **Windows** | NSIS Setup (`*-setup.exe`), Portable (`*-portable.exe`) | Windows 10/11 (64-bit) |
| **macOS** | Apple Silicon (`arm64`) & Intel (`x64`) `.dmg` and `.zip` | macOS 12+ |
| **Standalone Host CLI** | `sora-host-0.1.0-<platform>.tar.gz` / `.zip` | Headless JVM sidecar + `sora` CLI (JDK 21+) |
| **Self-Hosted Relay** | `ghcr.io/sadami3066/sora-relay:0.1.0` & `:latest` (or tarball) | Docker or Node.js 24+ |

### Quick Self-Host Relay

```bash
# Docker (recommended)
docker run -d --name sora-relay \
  -p 8443:8443 -v sora-relay-data:/data \
  ghcr.io/sadami3066/sora-relay:latest

# Or from source with automatic LAN TLS certificate & QR pairing link
pnpm install
./apps/relay/scripts/dev-relay.sh
```

---

## Documentation & Plugin API

Full bilingual documentation (English & 中文) is published on GitHub Pages:

👉 **[https://sadami3066.github.io/Sora/](https://sadami3066.github.io/Sora/)**

- **Users**: [Getting Started](https://sadami3066.github.io/Sora/guide/getting-started) · [Android Guide](https://sadami3066.github.io/Sora/guide/android) · [Desktop Guide](https://sadami3066.github.io/Sora/guide/desktop) · [Orch Multi-Device](https://sadami3066.github.io/Sora/guide/orchestration) · [Memory v3](https://sadami3066.github.io/Sora/guide/memory) · [Self-Hosting Relay](https://sadami3066.github.io/Sora/guide/self-hosting-relay)
- **Plugin Authors**: [Plugin Overview](https://sadami3066.github.io/Sora/plugins/overview) · [Quickstart](https://sadami3066.github.io/Sora/plugins/quickstart) · [Runtime API Reference](https://sadami3066.github.io/Sora/plugins/runtime-api) · [UI Extensions](https://sadami3066.github.io/Sora/plugins/ui-extensions) · [Manifest & Packaging](https://sadami3066.github.io/Sora/plugins/manifest-and-packaging) · [Testing & Signing](https://sadami3066.github.io/Sora/plugins/testing-and-signing) · [Publishing](https://sadami3066.github.io/Sora/plugins/publishing)
- **Contributors**: [Architecture](https://sadami3066.github.io/Sora/architecture/overview) · [Tool Harness](https://sadami3066.github.io/Sora/architecture/tool-harness) · [Protocol](https://sadami3066.github.io/Sora/architecture/protocol) · [Contributing](https://sadami3066.github.io/Sora/architecture/contributing) · [v0.1.0 Release Notes](release-notes/v0.1.0.md)

---

## Build from Source

Prerequisites: **JDK 21**, **Node.js 24+**, **pnpm 10+**, and **Android SDK 36** (only for Android/plugin builds).

```bash
# 1. Run Desktop workbench locally (Kotlin Host sidecar + React UI + Electron)
pnpm install
./gradlew :apps:host:installDist --no-daemon
pnpm build:web
pnpm dev:desktop

# 2. Run TypeScript checks & unit tests across web, desktop, relay, protocol
pnpm check:ts

# 3. Preview the documentation site locally
pnpm dev:docs

# 4. Run shared core + Host JVM tests (no Android SDK needed)
./scripts/gradlew-locked -Psora.hostOnly=true \
  :verifyModuleBoundaries :core:runtime:jvmTest :core:relay:jvmTest :apps:host:check
```

To build against a sibling checkout of `../Sora-KotlinSDK`, pass `-Psora.localSdk=true` or set `SORA_LOCAL_SDK=1`.

---

## Contributing & Community

Issues, pull requests, plugins, and translations are all welcome:

- Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a PR.
- Report security issues privately following [SECURITY.md](SECURITY.md).
- Track releases in [CHANGELOG.md](CHANGELOG.md) and [plugins/CHANGELOG.md](plugins/CHANGELOG.md).

## License

Sora is licensed under the [Apache License 2.0](LICENSE). Third-party notices for bundled runtimes, fonts, and open-source components are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
