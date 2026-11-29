#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh

PACKAGE="io.github.sadami3066.sora"
TEST_PACKAGE="io.github.sadami3066.sora.test"
RUNNER="androidx.test.runner.AndroidJUnitRunner"
TEST_CLASS="io.github.sadami3066.sora.plugin.manager.ExternalPluginE2ETest"
DEVICE_DIR="/sdcard/Android/data/${PACKAGE}/files/plugin-e2e"
PLUGINS_DIR="${PLUGINS_DIR:-$(cd "$(sora_repo_root)/../../plugins" && pwd)}"
E2E_MODULE="${E2E_MODULE:-sample}"
E2E_DDP="${E2E_DDP:-${PLUGINS_DIR}/${E2E_MODULE}/build/plugin/${E2E_MODULE}.ddp}"

if [[ -z "$PLUGINS_DIR" || ! -d "$PLUGINS_DIR" ]]; then
  echo "插件仓库不存在：${PLUGINS_DIR:-未找到}（用 PLUGINS_DIR 指定插件目录路径）" >&2
  exit 1
fi

sora_require_adb
serial="$(sora_device_serial)"
if sdk="$(sora_android_sdk)"; then
  export ANDROID_HOME="$sdk"
  export ANDROID_SDK_ROOT="$sdk"
fi

if [[ ! -f "$E2E_DDP" ]]; then
  if [[ -x "$PLUGINS_DIR/$E2E_MODULE/gradlew" ]]; then
    (cd "$PLUGINS_DIR/$E2E_MODULE" && ./gradlew verifyPlugin)
  elif [[ -d "$PLUGINS_DIR/$E2E_MODULE" && -x "$PLUGINS_DIR/scripts/gradlew-locked" ]]; then
    (cd "$PLUGINS_DIR" && ./scripts/gradlew-locked ":${E2E_MODULE}:verifyPlugin")
  else
    echo "缺少测试夹具：$E2E_DDP（插件仓库需有 ${E2E_MODULE} 模块，或用 E2E_DDP 指定已签名包）" >&2
    exit 1
  fi
fi

./scripts/gradlew-locked :apps:android:app:assembleDebug :apps:android:app:assembleDebugAndroidTest

sora_install_apk "$serial" app/build/outputs/apk/debug/app-debug.apk
sora_install_apk "$serial" app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

sora_clear_app_dir "$serial" "$DEVICE_DIR"
sora_stage_app_file "$serial" "$E2E_DDP" "$DEVICE_DIR" plugin-sample-signed.ddp

sora_instrument "$serial" "$TEST_CLASS" "${TEST_PACKAGE}/${RUNNER}"
