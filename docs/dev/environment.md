# 开发环境与版本清单

Android 构建所需的可复现环境。受限网络下 Gradle/JVM 不读取
`http_proxy` 环境变量，必须写入 `~/.gradle/gradle.properties` 的 `systemProp.*`。

> 执行方式与流程约束见 [development-plan.md](development-plan.md) v3.1。
> 工具链已发布在本项目 Release（非应用更新源）tag `toolchain-0.2.0`，资产
> `xhtbox-dev-toolchain-0.2.0-linux-x64.tar.zst`（含 `restore.sh`）；
> 下次直接解压并执行 `restore.sh`，不要重复下载安装 JDK/SDK/NDK。

## 版本清单

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| JDK | Temurin 17.0.13+11 | Gradle/AGP 均使用该 JDK |
| Gradle | 9.8.2 | wrapper 固定，官方 sha256 `21bd5da2…e389607` |
| Android Gradle Plugin | 9.4.1 | 见 `gradle/libs.versions.toml` |
| Kotlin | 2.4.21 | 见 `gradle/libs.versions.toml` |
| compileSdk / targetSdk | 36 | |
| minSdk | 29 | |
| Build Tools | 36.0.0 | |
| NDK | 27.2.12479018 | 编译 `libsora_llama.so` |
| CMake | 3.22.1 | SDK 内置版本 |
| llama.cpp | v1.1.1 / `171527522610996f5f0acf12334e185156ca8f44` | 不入库，脚本拉取 |

## 一键安装

```bash
bash scripts/dev/setup-env.sh \
  --jdk-root "$HOME/tools" \
  --sdk-root "$HOME/android-sdk" \
  --proxy 127.0.0.1:18080   # 直连网络可省略 --proxy
```

脚本会：

1. 下载并解压 Temurin JDK 17，写入 `~/.gradle/gradle.properties` 的
   `org.gradle.java.home` 与（可选）代理；
2. 下载 Android commandline-tools，安装 platform 36、build-tools 36.0.0、
   platform-tools、NDK 27.2.12479018、CMake 3.22.1 并接受 license；
3. 写入项目根 `local.properties` 的 `sdk.dir`。

完成后：

```bash
export JAVA_HOME="$HOME/tools/jdk-17.0.13+11"
export ANDROID_HOME="$HOME/android-sdk"
bash scripts/dev/fetch-llama.sh
./gradlew :apps:android:app:testDebugUnitTest
```

## 备注

- Gradle wrapper 的 `distributionUrl` 指向腾讯镜像，但其 zip 与官方校验和不符；
  首次构建若校验失败，可下载官方 `gradle-9.8.2-bin.zip` 放入
  `~/.gradle/wrapper/dists/gradle-9.8.2-bin/<hash>/`（脚本会自动处理）。
- 根 `settings.gradle.kts` 已移除 foojay toolchain resolver：项目显式使用
  JDK 17，不需要在线解析工具链，离线/受限网络下反而会卡死。
- AGP 9.4.1 的 `android {}` 没有 `execution {}` DSL，勿添加。
- 工具链压缩包（JDK/SDK/NDK）作为 Release 资产「环境与工具」发布，
  不直接提交进仓库（单文件 100MB 限制）。
