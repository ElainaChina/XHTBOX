# Getting Started with Sora

Applies to Sora 2.0.3+. Where UI wording evolves, the app screen itself is authoritative.

## 1. Install & First Launch

### Android App (`io.github.sadami3066.sora`)

- Requires **Android 10 or newer**.
- Download `Sora-2.0.3.apk` (or the latest `Sora-X.Y.Z.apk`) from [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest).
- First launch walks through onboarding (provider keys, optional Relay pairing, permissions, Alpine Linux workspace setup). You can skip any step and adjust later in **Settings**.
- Sora works **local-first**: API keys, session logs, and memories live on your device.

### Desktop App (`apps/desktop`)

- Install the `Sora-<version>-<arch>` package for Windows, macOS, or Linux, or run from source with `pnpm dev:desktop`.
- Desktop embeds the React workbench, manages a local JVM `sora` Host daemon automatically, registers `sora://` deep links, and exposes the **Built-in Desktop Browser** and file/terminal/diff tools.

## 2. Models, Thinking Effort & Chat

- **42 built-in providers** (API key or OAuth) plus custom OpenAI-compatible endpoints (`https://`, or plain `http://` for loopback/LAN).
- Pick model and **thinking effort** (`off` through `max`) per session; slash commands include `/compact`, `/goal`, and `/skill:<name>`.
- Attach up to 20 files per message; inspect token/cost breakdowns via the context ring.

## 3. Bots, Unified Settings & Workspaces

- Open the drawer to manage local and remote bots — each bot has custom avatar presets (transparent 2D artworks or custom crop), description, system instructions, workspace folder, and per-bot tool policies (skills, `.ddp` plugins, connectors/MCP, screen/browser tools, mini-apps).
- Both **Bot Settings** (local) and **Remote Bot Settings** (paired device) use the same clean settings layout rather than overflowing menus.
- Choose **memory scope** per bot (`Personal`, `Work only`, or `Off`).

## 4. Orch Mode (Multi-Device Orchestration & Host Handover)

- Switch any conversation between **Bot** and **Orch** using the top pill switch.
- **Team & Workers**: choose which local and paired remote bots can serve as workers (default up to 5 slots per bot). The coordinator decomposes tasks, launches persistent workers across your phone and desktop, and streams progress cards and artifacts back inline.
- **Interactive controls**: open any worker chip to inspect live steps, approve tool prompts, send queued follow-ups while it runs/waits, switch its model, or pause/stop it.
- **Live Host Handover (`mesh-v2`)**: paired devices sharing a Relay can switch which online device acts as the active **Orch Host** without losing workers or scheduled timers.

## 5. Desktop Built-in Browser Workbench

- Open the **Browser** tab in the right workbench to preview `localhost` apps or browse live pages alongside your chat.
- **Agent control & Take-Over**: when Sora drives the browser (`navigate`, `click`, `type`, `scroll`, `screenshot`), a status banner lets you click **Take over** at any time to pause automation immediately, and **Resume Sora** when ready.
- **Visual Element Clipping**: pick any DOM element on the page, attach a comment and screenshot, and send it straight into either Bot chat or an Orch worker.
- **Permission modes**: in `Workspace Auto` or `Full Auto`, non-blocked sites run smoothly without repetitive prompts while explicit site `Deny` rules remain enforced.

## 6. Android Overlay, Virtual Screen & Linux

- **Fluid Nebula Aura Overlay**: set Sora as your OS digital assistant (or tap the floating bubble) to summon the overlay over any app with multi-layered aurora animations.
- **System Access Tiers**:
  - **Normal**: bundled Alpine/`proot` Linux workspace, files, calendar, plugins.
  - **Wireless debugging (ADB)**: UI inspection, tap/scroll/type, background virtual display (auto-pauses on protected payment/password screens).
  - **Root**: native chroot shell with system root authorization.
- **Mini-Apps & Plugins**: run agent-generated mini-apps with isolated SQLite state, or install signed `.ddp` plugins from **Sora-Market**.

## 7. Memory v3 & Timers

- **Memory v3** organizes long-term knowledge into **Profile**, **Relations**, **Timeline**, and **Deep index** (`memory_search` + FTS5), with per-turn quotas, reversible activity logs, and cross-device sync via Relay.
- **Timers**: schedule one-time, daily, weekday, weekly, or cron prompts targeting any conversation, including Orch host handover preservation.

## 8. Multi-Device Relay & Updates

- Pair phones and Desktop through your [Self-Hosting Relay](self-hosting-relay.md) using QR/deep links pinned by CA SHA-256 fingerprint (`#fp=...`).
- Automatic Android update checks poll `Sadami3066/Sora` releases (no more than once every 24h) and verify APK SHA-256 digests before installing.
