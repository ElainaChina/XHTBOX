# Release Engineering

Sora uses **tag-driven GitHub Actions** across the monorepo. Because the Android app's in-app updater monitors `/releases/latest` on `Sadami3066/Sora`, only Android tags (`vX.Y.Z`) promote a release to **Latest**; all other components publish with `--latest=false`.

## Tag & Workflow Matrix

| Target | Tag Pattern | Workflow | Artifact / Output | Marks `Latest`? |
|---|---|---|---|---|
| **Android App** | `vX.Y.Z` (e.g. `v2.1.0`) | [`release-android.yml`](../../.github/workflows/release-android.yml) | Signed `Sora-X.Y.Z.apk` + `SHA256SUMS.txt` | **Yes** |
| **Desktop** | `desktop-vX.Y.Z` | [`release-desktop.yml`](../../.github/workflows/release-desktop.yml) | Win (`nsis`), macOS (`dmg`), Linux (`AppImage`/`deb`) installers (`Sora-${version}-${arch}.${ext}`) | No |
| **Relay** | `relay-vX.Y.Z` | [`release-relay.yml`](../../.github/workflows/release-relay.yml) | Docker `ghcr.io/sadami3066/sora-relay:X.Y.Z` & `:latest`, `sora-relay-X.Y.Z.tar.gz` | No |
| **Plugin API / Design** | `plugin-api-vX.Y.Z` | [`release-plugin-api.yml`](../../.github/workflows/release-plugin-api.yml) | Pushes AAR/POM/sources (`io.github.sadami3066.sora`) to `Sora-Maven` | N/A |
| **Official Plugins** | `plugin-<module>-vX.Y.Z` | [`release-plugin.yml`](../../.github/workflows/release-plugin.yml) | Signed `<module>-<ver>.ddp`, checksums, optional Market PR | No |
| **KotlinSDK** *(companion repo)* | `vX.Y.Z` | `Sora-KotlinSDK` `release-maven.yml` | Pushes JVM/Android SDK artifacts (`io.github.sadami3066.sora.sdk`) to `Sora-Maven` | Yes (on SDK repo) |

All release workflows also support manual `workflow_dispatch` from the GitHub Actions tab.

## Android App Release Contract (`vX.Y.Z`)

1. Sync `apps/android/app/src/main/assets/market/registry.json` (+ `.sig`) from `Sora-Market` when updating bundled catalog seeds.
2. Update `versionCode` (+1 strictly higher than prior release) and `versionName = "X.Y.Z"` in `apps/android/app/build.gradle.kts`, plus `CHANGELOG.md`.
3. Write user-facing notes at `release-notes/vX.Y.Z.md` (the in-app updater renders the GitHub release body verbatim).
4. Run full verification (`:verifyModuleBoundaries`, `:verifyPackageBoundaries`, unit tests, `:apps:android:app:assembleRelease`) and smoke-test the minified APK on a real device, then push commit and tag:

```bash
git tag v2.1.0
git push origin main v2.1.0
```

### Android Release Signing & R8 Notes

- **Required Secrets on `Sadami3066/Sora`**:
  - `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`
- **Certificate Continuity**: Changing the release keystore prevents in-place upgrades (`android:allowBackup="false"`, so uninstalling removes local sessions/keys). Keep `~/.config/sora/secrets/android-release.keystore` backed up offline.
- **Note on Legacy Package Migration**: Moving from `io.github.whywood.superpi` to `io.github.sadami3066.sora` changes Android `applicationId`, so the old and new apps install side-by-side without overwriting each other.

## Desktop Multi-Platform Release (`desktop-vX.Y.Z`)

`release-desktop.yml` builds on `ubuntu-24.04`, `windows-latest`, `macos-latest` (`arm64`), and `macos-15-intel` (`x64`), compiling `:apps:host:installDist`, `@sora/web`, and `@sora/desktop` before packaging installers via `electron-builder.yml` (`appId: io.github.sadami3066.sora.desktop`, URI scheme `sora://`).

## Maven Artifact Publishing (`Sora-Maven`)

Both `Sora` (`release-plugin-api.yml`) and `Sora-KotlinSDK` (`release-maven.yml`) push artifacts (`io.github.sadami3066.sora:*` and `io.github.sadami3066.sora.sdk:*`) over SSH using a dedicated write-scoped deploy key (`MAVEN_DEPLOY_KEY` paired with `Sora-Maven`).

## Official Plugins (`release-plugin.yml`)

- Uses `PLUGIN_SIGNING_KEY` (Ed25519 PKCS#8 PEM).
- Tagging `plugin-feishu-v2.8.0` builds, tests, signs, and attaches `feishu-<version>.ddp` + SHA-256 summary.
- `workflow_dispatch` with `module: all` bundles all 10 official plugins into `plugins-YYYYMMDD`.
- When `MARKET_PUSH_TOKEN` is configured, uploads `.ddp` assets to `Sora-Market` Releases and opens a catalog update PR.

## Local Release Smoke Commands

```bash
# Local signed release APK (reads ~/.config/sora/secrets/keystore.properties or ~/.config/superpi/secrets fallback)
cd apps/android && ./scripts/build.sh release

# Local signed plugin verification
cd plugins/official && ./scripts/gradlew-locked :feishu:verifyPlugin --no-daemon
```
