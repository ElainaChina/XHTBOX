# Changelog

## 0.1.0

Initial plugin suite. All Sora plugins are reset to the `0.1.0` product line and target Sora `0.1.0`.

### Modules

Twelve plugin modules, all at `version` `0.1.0` with `minHostVersion` `0.1.0` and `apiLevel` 7:

| Module | Repository | Description |
|---|---|---|
| `amap` | official | Amap Maps: places, nearby POIs, routes, and weather |
| `feishu` | official | Feishu messages, calendar, docs, drive, mail, and tasks through `lark-cli` |
| `hotel` | official | RollingGo Hotels search, rooms, and pending bookings |
| `mail` | official | IMAP/SMTP mailbox with in-chat mail cards |
| `micloud` | official | Xiaomi Cloud notes, to-dos, SMS, contacts, photos, and recordings |
| `rail` | official | 12306 train search, times, and seat availability |
| `ride` | official | DiDi Ride estimates, orders, and driver status |
| `wecom` | official | WeCom messages, mail, docs, schedules, and to-dos through `wecom-cli` |
| `mcpui-demo` | official | Development sample for the MCP result card/UI pipeline (not a market listing) |
| `sysu` | personal | SYSU campus services CLI: CAS/NetID, timetable, grades, LMS, sports booking |
| `wechat` | personal | Personal WeChat CLI runtime wrapper |
| `zanao` | personal | Zanao campus market CLI with the bundled token helper |

### Platform contract

- Built against `plugin-api` `2.0.2` and `design` `1.1.0` from Sora-Maven; host libraries are `compileOnly` and never bundled.
- Every plugin is packaged as a signed `.ddp`: `classes*.dex`, `assets/**` (including `assets/plugin.json`), optional `lib/**`, and `META-INF/plugin-signature.json`.
- Ed25519 signing via the shared `assemblePlugin → signPlugin → verifyPlugin` task chain, with `keyId` derived from the signing public key and publisher trust pinned on first install.
- Themes are retired: theme switching is part of the in-app design system, so the former themes plugin is no longer built or listed.

### Distribution

- Market release `plugins-v0.1.0`: the eight market listings from the official catalog plus the three personal plugins are published at `0.1.0` against Sora `0.1.0`.
- The `mcpui-demo` sample and the `cli-common` shared module are repository-only and never appear in the market.
- Plugin artifacts are attached to the `plugins-v0.1.0` release; the market catalog update carries matching checksums and `publisherKeyId` values.
