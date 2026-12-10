#!/usr/bin/env bash
# 小海兔 Android v0.2.0 可复现环境安装脚本（不需要 root）。
#
# 用法：
#   bash scripts/dev/setup-env.sh [--jdk-root DIR] [--sdk-root DIR] [--proxy HOST:PORT]
#
# 安装：Temurin JDK 17 + Android SDK 36 + build-tools 36.0.0 + NDK 27.2 + CMake 3.22.1，
# 并写入 ~/.gradle/gradle.properties 与项目 local.properties。
set -euo pipefail

JDK_VERSION="17.0.13+11"
JDK_DIR_NAME="jdk-17.0.13+11"
JDK_URL="https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.13%2B11/OpenJDK17U-jdk_x64_linux_hotspot_17.0.13_11.tar.gz"
CMDLINE_TOOLS_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
GRADLE_VERSION="9.8.2"
GRADLE_SHA256="21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607"
GRADLE_URL="https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip"

JDK_ROOT="${HOME}/tools"
SDK_ROOT="${HOME}/android-sdk"
PROXY=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --jdk-root) JDK_ROOT="$2"; shift 2 ;;
    --sdk-root) SDK_ROOT="$2"; shift 2 ;;
    --proxy) PROXY="$2"; shift 2 ;;
    *) echo "未知参数: $1" >&2; exit 2 ;;
  esac
done

mkdir -p "$JDK_ROOT" "$SDK_ROOT"

# ── JDK ────────────────────────────────────────────────────────────────────
if [[ ! -x "$JDK_ROOT/$JDK_DIR_NAME/bin/java" ]]; then
  echo "==> 下载 Temurin JDK $JDK_VERSION"
  curl -fL --retry 3 --max-time 900 -o "$JDK_ROOT/jdk17.tar.gz" "$JDK_URL"
  tar xzf "$JDK_ROOT/jdk17.tar.gz" -C "$JDK_ROOT"
  rm -f "$JDK_ROOT/jdk17.tar.gz"
fi
export JAVA_HOME="$JDK_ROOT/$JDK_DIR_NAME"
export PATH="$JAVA_HOME/bin:$PATH"
"$JAVA_HOME/bin/java" -version

# ── Android SDK ────────────────────────────────────────────────────────────
SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$SDKMANAGER" ]]; then
  echo "==> 下载 Android commandline-tools"
  tmpzip="$(mktemp -t cmdline-tools.XXXXXX.zip)"
  curl -fL --retry 3 --max-time 900 -o "$tmpzip" "$CMDLINE_TOOLS_URL"
  mkdir -p "$SDK_ROOT/cmdline-tools"
  rm -rf "$SDK_ROOT/cmdline-tools/latest" "$SDK_ROOT/cmdline-tools/cmdline-tools"
  unzip -q "$tmpzip" -d "$SDK_ROOT/cmdline-tools"
  mv "$SDK_ROOT/cmdline-tools/cmdline-tools" "$SDK_ROOT/cmdline-tools/latest"
  rm -f "$tmpzip"
fi

PROXY_ARGS=()
if [[ -n "$PROXY" ]]; then
  PROXY_HOST="${PROXY%%:*}"
  PROXY_PORT="${PROXY##*:}"
  PROXY_ARGS=(--proxy=http --proxy_host="$PROXY_HOST" --proxy_port="$PROXY_PORT")
  export JAVA_OPTS="-Dhttp.proxyHost=$PROXY_HOST -Dhttp.proxyPort=$PROXY_PORT -Dhttps.proxyHost=$PROXY_HOST -Dhttps.proxyPort=$PROXY_PORT"
fi

echo "==> 安装 SDK 组件"
yes | "$SDKMANAGER" --sdk_root="$SDK_ROOT" "${PROXY_ARGS[@]}" --licenses >/dev/null
"$SDKMANAGER" --sdk_root="$SDK_ROOT" "${PROXY_ARGS[@]}" \
  "platform-tools" "platforms;android-36" "build-tools;36.0.0" \
  "ndk;27.2.12479018" "cmake;3.22.1"

# ── Gradle 配置 ────────────────────────────────────────────────────────────
GRADLE_HOME_DIR="${HOME}/.gradle"
mkdir -p "$GRADLE_HOME_DIR"
GRADLE_PROPS="$GRADLE_HOME_DIR/gradle.properties"
touch "$GRADLE_PROPS"
set_prop() {
  local key="$1" value="$2"
  if grep -q "^${key}=" "$GRADLE_PROPS" 2>/dev/null; then
    sed -i "s#^${key}=.*#${key}=${value}#" "$GRADLE_PROPS"
  else
    printf '%s=%s\n' "$key" "$value" >> "$GRADLE_PROPS"
  fi
}
set_prop "org.gradle.java.home" "$JAVA_HOME"
if [[ -n "$PROXY" ]]; then
  set_prop "systemProp.http.proxyHost" "${PROXY%%:*}"
  set_prop "systemProp.http.proxyPort" "${PROXY##*:}"
  set_prop "systemProp.https.proxyHost" "${PROXY%%:*}"
  set_prop "systemProp.https.proxyPort" "${PROXY##*:}"
  set_prop "systemProp.http.nonProxyHosts" "localhost|127.0.0.1"
  set_prop "systemProp.https.nonProxyHosts" "localhost|127.0.0.1"
fi

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
printf 'sdk.dir=%s\n' "$SDK_ROOT" > "$REPO_ROOT/local.properties"

# ── Gradle distribution 校验兜底 ───────────────────────────────────────────
# 腾讯镜像的 zip 与官方 sha256 不一致，首次构建会失败；预置官方发行包。
if ! "$REPO_ROOT/gradlew" --version >/dev/null 2>&1; then
  echo "==> 预置 Gradle $GRADLE_VERSION 官方发行包"
  tmpzip="$(mktemp -t gradle.XXXXXX.zip)"
  curl -fL --retry 3 --max-time 900 -o "$tmpzip" "$GRADLE_URL"
  echo "$GRADLE_SHA256  $tmpzip" | sha256sum -c -
  dist_dir="$(find "$GRADLE_HOME_DIR/wrapper/dists/gradle-${GRADLE_VERSION}-bin" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | head -1 || true)"
  if [[ -z "$dist_dir" ]]; then
    dist_dir="$GRADLE_HOME_DIR/wrapper/dists/gradle-${GRADLE_VERSION}-bin/manual"
    mkdir -p "$dist_dir"
  fi
  cp "$tmpzip" "$dist_dir/gradle-${GRADLE_VERSION}-bin.zip"
  rm -f "$tmpzip"
fi

cat <<EOF

环境就绪：
  JAVA_HOME=$JAVA_HOME
  ANDROID_HOME=$SDK_ROOT
  local.properties 已写入

下一步：
  bash scripts/dev/fetch-llama.sh
  ./gradlew :apps:android:app:testDebugUnitTest
EOF
