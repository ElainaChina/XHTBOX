---
layout: home
title: Sora — Local-first personal AI agent
titleTemplate: false
description: Sora is a local-first personal AI agent across Android, Desktop, and a self-hosted Relay — with signed plugins, Memory v3, and multi-device Orch orchestration.

hero:
  name: Sora
  text: One assistant across every device
  tagline: Local-first personal AI agent across Android, Desktop, and self-hosted Relay.
  image:
    src: /mascot.webp
    alt: Sora mascot
  actions:
    - theme: brand
      text: Get Started
      link: /guide/getting-started
    - theme: alt
      text: Explore Plugins
      link: /plugins/overview

features:
  - title: Local-first and private
    details: Conversations, API keys, workspaces, and memories stay on your own hardware. Sora only talks to the model endpoints you configure and the Relay you host.
  - title: Android, Desktop, one runtime
    details: A native Compose assistant with a system-wide overlay on Android, an Electron workbench with a built-in browser on desktop — sharing the same Kotlin Multiplatform core.
  - title: Signed plugin platform
    details: Build Kotlin plugins against plugin-api, sign .ddp bundles with Ed25519, and distribute them through Sora-Market. Install once, use the tools in every bot.
  - title: Orch orchestration and Memory v3
    details: Turn any conversation into an orchestrator that dispatches persistent workers across paired devices, while Memory v3 keeps profile, people, and timeline in sync.
  - title: Self-hosted Relay
    details: Pair phones and desktops through a lightweight Node.js Relay you deploy with Docker or systemd. TLS is pinned by CA fingerprint — no third-party server in the middle.
  - title: Open source, end to end
    details: Apache-2.0 monorepo covering the Android app, desktop shell, shared runtime, Relay, protocol, plugin SDK, and this documentation site.
---

## See Sora in action

<div class="sora-showcase-desktop">
  <figure class="sora-shot">
    <img src="/screenshots/desktop-workbench-light.png" alt="Sora Desktop workbench in Cumulus Light" loading="lazy" />
    <figcaption>Desktop Workbench — Cumulus Light, task checklist &amp; ongoing goals</figcaption>
  </figure>
  <figure class="sora-shot">
    <img src="/screenshots/desktop-orch-dark.png" alt="Sora Desktop Orch multi-device orchestration in Starfield Dark" loading="lazy" />
    <figcaption>Orch Multi-Device Orchestration — Starfield Dark across desktop &amp; phone</figcaption>
  </figure>
</div>

<div class="sora-showcase-mobile">
  <figure class="sora-shot">
    <img src="/screenshots/android-home-light.png" alt="Sora Android home screen" loading="lazy" />
    <figcaption>Android Home — calm, focused entry</figcaption>
  </figure>
  <figure class="sora-shot">
    <img src="/screenshots/android-market-light.png" alt="Sora Plugin Market on Android" loading="lazy" />
    <figcaption>Sora Market — signed plugins on demand</figcaption>
  </figure>
  <figure class="sora-shot">
    <img src="/screenshots/android-basetools-light.png" alt="Per-bot Base tools configuration on Android" loading="lazy" />
    <figcaption>Per-Bot Boundaries — granular base tool control</figcaption>
  </figure>
</div>

## One assistant, three surfaces

| Surface | What it gives you | Read more |
| --- | --- | --- |
| **Android** | A system-wide assistant overlay, a bundled Alpine Linux workspace, ADB and Root automation, mini apps, and signed plugins. | [Android guide](/guide/android) |
| **Desktop** | Multi-bot chats, code and diff editing, a terminal, git worktrees, and a built-in browser the agent can drive while you watch. | [Desktop guide](/guide/desktop) |
| **Relay** | Optional self-hosted sync: presence, cross-device bot and worker routing, file transfer, and shared Memory v3. | [Self-hosting Relay](/guide/self-hosting-relay) |

## Start from where you are

- **New to Sora** — install the app, connect a model provider, and send your first task: [Getting Started](/guide/getting-started).
- **Running several devices** — pair a phone and a desktop, then let one conversation orchestrate both: [Orch orchestration](/guide/orchestration).
- **Building on Sora** — ship a signed plugin to the market: [Plugin development](/plugins/overview).
- **Reading the internals** — sessions, tool harness, wire protocol: [Architecture](/architecture/overview).

## Requirements

| Component | Requirement |
| --- | --- |
| Android app | Android 10 or newer, `arm64-v8a` for the bundled Linux environment |
| Desktop app | Windows, macOS, or Linux, 64-bit |
| Desktop from source | JDK 21, Node.js 24+, pnpm |
| Relay | Node.js 24+ or Docker, a persistent data directory, TLS for internet-facing use |
| Model access | An API key, OAuth account, or custom OpenAI-compatible endpoint |

## Install from source

```bash
# Desktop workbench (Kotlin host sidecar + Electron shell)
pnpm install
./gradlew :apps:host:installDist --no-daemon
pnpm --filter @sora/web build
pnpm dev:desktop
```

```bash
# Optional Relay, from source with automatic LAN TLS and a pairing link
pnpm install
./apps/relay/scripts/dev-relay.sh
```

Release installers for Android and desktop are published on [GitHub Releases](https://github.com/Sadami3066/Sora/releases/latest).
