# 小海兔BOX 开发计划书 v3.2

> 版本：v3.2（新增功能级溯源表，收敛更新源与术语）
> 日期：2026-12-11
> 仓库：<https://github.com/ElainaChina/XHTBOX>
> 本地路径：`/workspace/sora-src`（历史目录名，不代表产品名或更新源）
> 适用：Android 客户端（`apps/android`）及仓库内相关模块
> 说明：本文件是当前唯一权威计划书。`docs/dev/v0.2.0-plan.md`、`docs/dev/v0.2.1-plan.md` 仅作历史归档，不再维护。

---

## 1. 开工前必读（强制）

### 1.1 强制阅读声明

**任何开发、修复、发版、交付动作开始前，必须先完整阅读以下内容：**

1. 本章「1. 开工前必读」全文；
2. 第 2 章「工作流程总览」；
3. 本次任务实际会走到的流程章节，尤其是该章的「注意事项」与「常见坑」。

**未完成上述阅读，不得修改源码、不得提交、不得触发 CI、不得发送交付包。**

每次阶段收尾或换窗口时，交接说明的第一行必须写：

```text
已读 v3.2 工作流程与注意事项。
```

违反阅读要求的返工，不计入正常开发迭代，按流程事故复盘。

### 1.2 当前基线

| 项 | 值 |
| --- | --- |
| 远端仓库 | `ElainaChina/XHTBOX`（分支 `main`） |
| 当前应用版本 | `versionName 0.2.1` / `versionCode 202` |
| 包名 | `com.xhtbox`（不可更改） |
| minSdk / targetSdk / compileSdk | 29 / 36 / 36 |
| ABI | 仅 `arm64-v8a` |
| 签名证书 | `xhtbox-release.p12`，别名 `xhtbox`，SHA-256 `68:94:4A:E9:7A:5F:05:65:BD:06:A4:B3:AF:AA:FC:DF:F6:51:3A:EE:71:B4:BB:0C:E9:9A:21:F7:A5:09:AB:1C` |
| 应用更新源（唯一） | `UpdatePolicy.RELEASE_REPO = "ElainaChina/XHTBOX"`；OTA 与发布资产走本项目 Releases，市场 registry 由本项目自有渠道托管 |
| 工具链分发（非应用更新源） | GitHub Release tag `toolchain-0.2.0`，仅供开发环境还原 |
| 构建方式 | 统一由 GitHub Actions 完成，本地不编译 |

### 1.3 来源与溯源（仅用于对比与维护）

- 本项目「小海兔BOX」基于上游开源仓库二次开发，不是上游的官方分发版。
- 上游项目：Sora。
- 上游仓库：<https://github.com/Sadami3066/Sora>。
- 基线版本：tag `v0.1.0`。
- 基线 commit：`a7f96152d61b9f8f6aee5ea4997c910549c3ce4b`。
- 上游许可证：Apache License 2.0。
- 用途：仅用于代码对比、上游安全修复参考、许可证署名与后续维护，不参与运行时更新，也不指向任何上游发版渠道。
- **运行时更新源只有一个**：本项目自有渠道（`ElainaChina/XHTBOX` Releases 的应用 OTA 与发布资产，以及自有市场 registry）。上游仓库不是本项目的更新源。
- 逐项来源、基线 commit、上游源码路径与我方对应文件见 **1.4 功能溯源表**。

### 1.4 功能溯源表

用途：某个功能出问题时，按本表直接打开上游同名实现逐行对比，快速判断是上游行为、移植偏差还是本项目改造引入。

本表约定：

- **上游 Sora**：<https://github.com/Sadami3066/Sora>，基线 tag `v0.1.0`，commit `a7f96152d61b9f8f6aee5ea4997c910549c3ce4b`（2026-11-30）。
- **IRIDIS**：<https://github.com/WWRJ3321/IRIDIS>，对照基线 tag `v3.4.3`，commit `3d316e377792ef0e6fe9317f9b712f7b039fcb1e`（2026-12-08，2026-12-11 核对的 `main` HEAD）。
- 来源类型：**上游移植**＝整体取自上游，仅改包名/品牌/少量适配；**二次改造**＝以上游实现为基础做了结构修改或重写；**自研**＝上游无对应实现。
- 下表「上游仓库」列使用 `owner/repo` 简写，完整地址见上；「基线 commit」列使用短哈希。
- 路径缩写：我方 `.../` = `apps/android/app/src/main/kotlin/io/github/sadami3066/sora`；IRIDIS 上游 `.../` = `app/src/main/java/com/iris/localai`；Sora 上游 `.../` = `apps/android/app/src/main/kotlin/io/github/sadami3066/sora`。

对照命令：

```bash
# 上游 Sora：当前仓库已包含基线提交，可直接 git show
git show a7f96152:core/runtime/src/jvmCommonMain/kotlin/io/github/sadami3066/sora/runtime/RuntimeLog.kt \
  > /tmp/upstream-RuntimeLog.kt
diff -u /tmp/upstream-RuntimeLog.kt \
  apps/android/app/src/main/kotlin/io/github/sadami3066/sora/data/log/AppLog.kt

# IRIDIS：按基线 commit 检出后对比
git clone https://github.com/WWRJ3321/IRIDIS /tmp/iridis
cd /tmp/iridis && git checkout 3d316e377792ef0e6fe9317f9b712f7b039fcb1e
diff -u app/src/main/java/com/iris/localai/engine/llama/LlamaEngine.kt \
  /workspace/sora-src/apps/android/app/src/main/kotlin/io/github/sadami3066/sora/localmodel/LlamaEngineLite.kt
```

> 我方文件多为重命名、拆分、改包名后的结果，`diff` 只用于定位逻辑差异，不要求文件名或类名一致。

| 功能/模块 | 来源类型 | 上游仓库 | 基线 commit | 上游源码路径/模块 | 我方对应文件 | 改造点摘要 |
| --- | --- | --- | --- | --- | --- | --- |
| 本地模型 native 引擎 | 二次改造（移植 IRIDIS） | `WWRJ3321/IRIDIS` | `3d316e37` | `app/src/main/cpp/jni_bridge.cpp`、`app/src/main/cpp/iris_engine.cpp`、`app/src/main/cpp/CMakeLists.txt` | `apps/android/app/src/main/cpp/llama_jni.cpp`、`apps/android/app/src/main/cpp/CMakeLists.txt` | 重写 JNI 契约为 `nativeLoadModel/nativeGenerate/nativeCancel` 等，库名改 `libsora_llama.so`；包名改 `localmodel`；仅 `arm64-v8a`；`BUILD_SHARED_LIBS=OFF`，默认 `c++_static` |
| 引擎封装/流式生成/取消 | 二次改造 | `WWRJ3321/IRIDIS` | `3d316e37` | `app/src/main/java/com/iris/localai/engine/llama/LlamaEngine.kt`、`.../LlamaNative.kt` | `.../localmodel/LlamaEngineLite.kt`、`.../LlamaNative.kt`、`.../Utf8Assembler.kt` | 单实例串行；加载/释放、聊天模板、流式回调、取消、状态与错误码；UTF-8 跨块拼接；不依赖 UI |
| 三源下载与断点续传 | 二次改造 | `WWRJ3321/IRIDIS` | `3d316e37` | `app/src/main/java/com/iris/localai/util/io/HttpDownload.kt`、`.../data/DownloadSources.kt`、`.../data/ModelDirs.kt` | `.../localmodel/ModelDownloader.kt`、`.../LocalModelStore.kt` | 三源自动回退；`.part` + `.meta` 断点；换源丢弃旧片段；长度/SHA-256/GGUF 魔数校验；无 SHA 分支；`StateFlow` 进度 |
| 模型清单与设备推荐 | 二次改造 | `WWRJ3321/IRIDIS` | `3d316e37` | `app/src/main/java/com/iris/localai/data/DefaultModels.kt`、`.../RecommendedCatalog.kt`、`.../DeviceRecommend.kt`、`.../ModelSort.kt` | `.../localmodel/ModelCatalog.kt`、`.../ModelFit.kt`、`.../DeviceProfile.kt` | 11 个 GGUF 清单逐条核实文件名/体积/SHA-256；内存与存储档位；推荐/热门/最新/适合本机四分类评分 |
| 远程 GGUF 检索 | 二次改造 | `WWRJ3321/IRIDIS` | `3d316e37` | `app/src/main/java/com/iris/localai/data/GgufSearch.kt`、`.../ui/models/GgufRepoSheet.kt` | `.../localmodel/GgufRemoteSearch.kt` | HuggingFace / hf-mirror / ModelScope 检索；文件树解析；分卷合并；非 GGUF 过滤；远程 Spec 构造 |
| 本地模型下载页 | 二次改造 | `WWRJ3321/IRIDIS` | `3d316e37` | `app/src/main/java/com/iris/localai/ui/models/DownloadModelsScreen.kt`、`.../ModelsScreen.kt`、`.../ModelConfigSheet.kt` | `apps/android/app/src/main/kotlin/io/github/sadami3066/sora/ui/localmodel/LocalModelScreen.kt`、`res/values/strings_localmodel.xml` | 搜索框 + 四分类 + 内存档位卡片 + 量化文件选择弹层；嵌入「模型设置」双 tab |
| 内嵌 OpenAI 兼容服务 | 自研 | —（IRIDIS 无对应实现） | — | — | `.../localmodel/OpenAiCompatServer.kt`、`.../LocalModelService.kt`、`.../LocalModelManager.kt`、`.../ChatFormat.kt` | 仅绑定 `127.0.0.1`；`/health`、`/v1/models`、`/v1/chat/completions`；SSE 与非流式；可选 Bearer；前台服务持有引擎 |
| 日志系统 | 自研（仅接入上游 RuntimeLog / CrashReporter） | `Sadami3066/Sora` | `a7f96152` | `core/runtime/src/jvmCommonMain/.../RuntimeLog.kt`、`core/runtime/src/androidMain/.../RuntimeLog.android.kt`、`app/src/main/kotlin/.../data/crash/CrashReporter.kt`、`.../CrashLogStore.kt` | `.../data/log/AppLog.kt`、`.../LogEvent.kt`、`.../LogCatalog.kt`、`.../LogPipeline.kt`、`.../Redactor.kt`、`.../JsonlFileSink.kt`、`.../Telemetry.kt`、`ui/log/LogsScreen.kt`；改造 `.../data/crash/CrashReporter.kt`、`.../CrashLogStore.kt` | 结构化事件、五级三色、JSONL 落盘、脱敏、轮转、内存环、txt+jsonl 导出、落盘兜底；上游 RuntimeLog 经 Sink 接入；崩溃报告转交本系统 |
| 插件平台/API | 二次改造（基于上游插件平台） | `Sadami3066/Sora` | `a7f96152` | `apps/android/plugin-api/**`、`plugins/**`、`app/src/main/kotlin/.../plugin/**` | 同路径；`apps/android/plugin-api/compat/level-7.allowlist` | 移除 miniapp capability/service 与相关路由；API 移除记入 level-7 allowlist；插件签名、TOFU 与加载规则保持 |
| 市场/registry | 二次改造 | `Sadami3066/Sora` | `a7f96152` | `app/src/main/kotlin/.../market/MarketDefaults.kt`、`.../market/MarketRepositoryImpl.kt`、`.../ui/common/market/**` | `.../market/MarketDefaults.kt`（已修改）、`apps/android/app/src/main/assets/market/registry.json`、`registry.json.sig` | 市场基址自有化；registry 换签清空；内置兜底；远程→缓存→内置加载顺序保持 |
| 桌面端 | 上游移植 | `Sadami3066/Sora` | `a7f96152` | `apps/desktop/**` | `apps/desktop/**` | 未做功能改造，仅随仓库版本/品牌文件同步；升级或排障时先对照上游 |
| Host | 二次改造 | `Sadami3066/Sora` | `a7f96152` | `apps/host/src/main/kotlin/io/github/sadami3066/sora/host/**` | 同路径；`TerminalAndMiniappRoutes.kt` → `TerminalRoutes.kt` | 移除 miniapp 路由与控制面字段；终端、工作区、Bot 路由保留 |
| 更新检查/OTA | 二次改造 | `Sadami3066/Sora` | `a7f96152` | `app/src/main/kotlin/.../data/update/UpdatePolicy.kt`、`.../UpdateManager.kt` | 同路径 | `RELEASE_REPO` 改 `ElainaChina/XHTBOX`；`APK_PREFIX` 改 `XHTBOX_`；版本比较、SHA-256、包名/versionCode 校验沿用 |
| 发版/CI | 二次改造 | `Sadami3066/Sora` | `a7f96152` | `.github/workflows/ci-android.yml`、`.github/workflows/release-android.yml`、`.github/workflows/release.yml` | 同路径；新增 `.github/workflows/release-apk.yml`、`.github/workflows/build-llama-android.yml` | 新增 APK 快通道；新增 llama.cpp native 构建；签名 staging 与版本校验；移除 miniapp 相关路径 |
| 品牌/图标/版本 | 二次改造 | `Sadami3066/Sora` | `a7f96152` | `apps/android/app/src/main/res/values*/strings*.xml`、`res/drawable-nodpi/ic_launcher_foreground.png`、`.../ic_launcher_monochrome.png`、`.../ic_notification.png`、`assets/branding/README.md`、`core/runtime/src/jvmCommonMain/.../AgentRuntimeHost.kt` | 同路径；`apps/android/app/build.gradle.kts` | 可见文案 `Sora` → 「小海兔」；默认 bot 名称；猫头图标三层重绘；版本 `0.2.1 / 202` |

功能台账与上表对应关系：F1-01→第 1 行；F1-02→第 2 行；F1-03→第 3 行；F1-04→第 4 行；F1-05→第 5 行；F1-06/F1-09→第 6 行；F1-07/F1-08→第 7 行；F2-01～F2-07→第 8 行；F4-01→第 13 行；F4-02→第 10 行；B-01～B-03→第 15 行。插件平台、桌面端、Host、发版/CI 不在 Android 功能台账内，分别对应第 9、11、12、14 行。

### 1.5 术语与命名约定

| 术语 | 含义与用法 |
| --- | --- |
| 小海兔BOX | 项目名、计划书名、证书 CN |
| 小海兔 | 应用显示名（`app_name`），用户可见品牌 |
| XHTBOX / xhtbox | 仓库名、包名 `com.xhtbox`、证书名与资产前缀，属技术标识 |
| Sora（上游） | 仅出现在「来源与溯源」（含 1.4 表）与「许可证」；历史资产名 `Sora-<version>.apk` 属待收口项（F4-05），不表示更新源 |
| `sora-src` / `io.github.sadami3066.sora` / `~/.config/sora` / `libsora_llama.so` | 从上游继承的历史代码、路径与二进制标识，保持原样；不属于品牌文案，也不代表更新源 |
| 自持更新源 | 本项目自有渠道：`ElainaChina/XHTBOX` Releases（OTA/发布资产）+ 自有 market registry，唯一 OTA 来源 |

一致性规则：

1. 用户可见文案统一用「小海兔」；项目与文档统一用「小海兔BOX」。
2. 除历史代码标识外，不再新增以 `Sora` 命名的用户可见内容或发布资产；新资产统一使用 `XHTBOX_` 前缀。
3. 文档中提到「更新源」时，默认且仅指自持更新源；工具链 Release 必须注明「非应用更新源」。

### 1.6 身份与版本铁律

- **包名不可改**：`applicationId = com.xhtbox`。改包名等于换应用，老用户无法覆盖升级。
- **签名不可换**：所有版本必须使用同一张 `xhtbox-release.p12`。换证书会让已安装用户只能卸载重装并丢失数据。
- **versionCode 必须单调递增**：历史值为 `0.1.1 = 111`、`0.1.2 = 120`、`0.2.0 = 201`、`0.2.1 = 202`；下一版必须 `≥ 203`，禁止回退或复用。
- **versionName 与 Release tag 一致**：tag 形如 `v0.2.2`，`versionName` 必须是 `0.2.2`，CI 会逐字校验。
- **更新包命名**：应用内更新器只从自持更新源 `ElainaChina/XHTBOX` 的 Releases 读取，优先匹配 `XHTBOX_<versionName>.apk`。当前快通道仍输出历史资产名 `Sora-<version>.apk`，更新器会回退选中同源的第一个 APK；两者只是同一更新源下的不同资产名，不是两个更新源。后续统一为 `XHTBOX_` 前缀，测试包不得使用该前缀。
- **JNI 包名不可改**：`com.iris.localai.engine.llama` 与现有 JNI 符号绑定，改动会导致 native 调用失败。
- **SDK 命名空间不动**：`io.github.sadami3066.sora` 是上游继承的代码命名空间，不是品牌，也不是更新源，严禁全局替换。

### 1.7 功能台账（已完成，均未验证）

> 当前所有功能都尚未验证。本计划书只保留功能名称，不再保留详细任务清单与验收细节。
> 验证由用户逐项提出后再进行，AI 不得自行标记「已验证」。

| 编号 | 功能名称 | 状态 |
| --- | --- | --- |
| F1-01 | 本地模型引擎与 JNI 原生层 | (已开发未验证) |
| F1-02 | 模型加载、流式生成与取消 | (已开发未验证) |
| F1-03 | 三源模型下载与断点续传 | (已开发未验证) |
| F1-04 | GGUF 模型清单与设备推荐 | (已开发未验证) |
| F1-05 | HuggingFace / hf-mirror / ModelScope 远程检索 | (已开发未验证) |
| F1-06 | 本地模型下载页与四分类 | (已开发未验证) |
| F1-07 | 内嵌 OpenAI 兼容服务 | (已开发未验证) |
| F1-08 | 前台服务与本地模型管理 | (已开发未验证) |
| F1-09 | 「模型设置」双 tab | (已开发未验证) |
| F2-01 | 日志事件模型与分级三色 | (已开发未验证) |
| F2-02 | 日志落盘、轮转、脱敏与内存环 | (已开发未验证) |
| F2-03 | 日志查看页与健康快照 | (已开发未验证) |
| F2-04 | 本地埋点 Telemetry | (已开发未验证) |
| F2-05 | 日志落盘兜底 | (已开发未验证) |
| F2-06 | 日志导出 txt + jsonl | (已开发未验证) |
| F2-07 | Java 崩溃捕获 | (已开发未验证) |
| F4-01 | 应用内更新源接入自持渠道 | (已开发未验证) |
| F4-02 | 市场 registry 自有签名与空目录兜底 | (已开发未验证) |
| B-01 | 品牌文案统一「小海兔」 | (已开发未验证) |
| B-02 | 猫头图标 | (已开发未验证) |
| B-03 | 版本 0.2.1 / 202 | (已开发未验证) |

### 1.8 待办池（未开发）

| 编号 | 事项 | 状态 |
| --- | --- | --- |
| F2-08 | 系统级崩溃兜底（ApplicationExitInfo / native signal / 主线程卡顿） | 未开发 |
| F3-01 | 插件外部开发规格 | 未开发 |
| F3-02 | 技能外部开发规格 | 未开发 |
| F3-03 | 连接器（MCP）外部开发规格 | 未开发 |
| F3-04 | 小程序 bridge 全量协议规格 | 未开发 |
| F4-03 | 市场条目产物全面自持 | 未开发 |
| F4-04 | 内置兜底 registry 内容替换 | 未开发 |
| F4-05 | 发布资产统一 `XHTBOX_` 前缀 | 未开发 |
| V-01 | 已开发功能逐项真机验收 | 待用户逐项提出 |

### 1.9 关键文件索引

| 用途 | 文件 |
| --- | --- |
| 本计划书 | `docs/dev/development-plan.md` |
| 环境版本清单 | `docs/dev/environment.md` |
| 环境安装脚本 | `scripts/dev/setup-env.sh` |
| llama.cpp 拉取脚本 | `scripts/dev/fetch-llama.sh` |
| 版本号 | `apps/android/app/build.gradle.kts` |
| 应用名 | `apps/android/app/src/main/res/values/strings.xml` |
| 应用更新源（唯一） | `apps/android/app/src/main/kotlin/io/github/sadami3066/sora/data/update/UpdatePolicy.kt` |
| 发版说明 | `release-notes/vX.Y.Z.md` |
| Android CI | `.github/workflows/ci-android.yml` |
| Android 出包（快） | `.github/workflows/release-apk.yml` |
| Android 出包（全） | `.github/workflows/release-android.yml` |
| 统一发版 | `.github/workflows/release.yml` |
| 原生构建 | `.github/workflows/build-llama-android.yml` |

---

## 2. 工作流程总览

### 2.1 七步闭环

```text
开工前必读
   ↓
① 环境准备 → ② 开发 → ③ 提交推送 → ④ CI 出包 → ⑤ 交付 → ⑥ 留档 → ⑦ 验收
                                                        ↑                    │
                                                        └──── 用户反馈 ←─────┘
```

### 2.2 各阶段职责

| 阶段 | 做什么 | 主要产出 | 本地是否构建 |
| --- | --- | --- | --- |
| ① 环境准备 | 还原或确认工具链、仓库、凭据 | 可用环境 | 否 |
| ② 开发 | 只改源码、做定向静态检查 | 源码 diff | 否 |
| ③ 提交推送 | 小步提交、推送 `main`、按需打 tag | 远端提交 / tag | 否 |
| ④ CI 出包 | GitHub Actions 编译、单测、lint、签名、上传 Release | APK / Release 链接 | 否 |
| ⑤ 交付 | 把链接、校验值、改动说明发给用户 | 飞书消息 | 否 |
| ⑥ 留档 | 计划书入库、源码包与证书包发飞书 | 压缩包 / 提交 | 否 |
| ⑦ 验收 | 用户真机逐项验证，AI 按反馈修复 | 验收记录 / 新版本 | 否 |

### 2.3 默认路径

除非任务明确只做文档或留档，否则一律走：

```text
改源码 → push main → 等 CI · Android 绿 → 打 tag → 触发 Release · APK (Fast) → 取 Release 资产链接 → 发飞书 → 更新留档
```

### 2.4 流程总原则

1. **先读后做**：未读第 1 章与本流程章节，不动手。
2. **本地只改源码**：编译、单测、lint、打包全部交给 GitHub Actions。
3. **小步推送**：每完成一个可回退的改动就提交，远端始终可继续。
4. **一次只解决一个问题**：失败重跑前先定位第一处错误。
5. **交付即留档**：每次交付都同步更新计划书与源码包，避免再次丢失。

---

## 3. 流程一：环境准备

### 3.1 何时需要

| 任务类型 | 是否需要环境 |
| --- | --- |
| 只改 Kotlin / 资源 / 文档 / 工作流 | 不需要。直接开发，编译交给 CI |
| 需要本地查看 Android SDK / NDK 路径 | 需要还原工具链 |
| 需要本地运行 `fetch-llama.sh` 或检查 native 源码 | 需要还原工具链 |
| 需要本地出包 | 不开展。统一走 CI |

> 结论：绝大多数任务不需要装环境。不要为了「保险」重复下载 JDK / SDK / NDK。

### 3.2 首选方式：从本项目 Release 还原工具链

环境和工具已打包发布在本项目 GitHub Release（**非应用更新源**），**下次直接还原，不要重复下载安装**：

| 项 | 值 |
| --- | --- |
| Release | 「环境与工具 · v0.2.0」 |
| tag | `toolchain-0.2.0` |
| 资产 | `xhtbox-dev-toolchain-0.2.0-linux-x64.tar.zst`（约 1.43 GB） |
| 还原脚本 | 包内 `restore.sh` |

```bash
# 1) 下载工具链包（只需一次）
curl -L --fail -o /tmp/xhtbox-dev-toolchain-0.2.0-linux-x64.tar.zst \
  https://github.com/ElainaChina/XHTBOX/releases/download/toolchain-0.2.0/xhtbox-dev-toolchain-0.2.0-linux-x64.tar.zst

# 2) 解压到固定目录
mkdir -p "$HOME/toolchain"
tar -I zstd -xf /tmp/xhtbox-dev-toolchain-0.2.0-linux-x64.tar.zst -C "$HOME/toolchain"

# 3) 执行包内还原脚本
cd "$HOME/toolchain"
bash restore.sh

# 4) 还原后确认
export JAVA_HOME="$HOME/tools/jdk-17.0.13+11"
export ANDROID_HOME="$HOME/android-sdk"
java -version
```

同 Release 还附有 `xhtbox-0.2.0-201-release-test.apk`，仅作历史测试包，不是应用更新源，也不作为当前交付物。

### 3.3 工具链版本清单

| 组件 | 版本 |
| --- | --- |
| JDK | Temurin 17.0.13+11 |
| Gradle | 9.8.2（wrapper 固定） |
| Android Gradle Plugin | 9.4.1 |
| Kotlin | 2.4.21 |
| compileSdk / targetSdk | 36 / 36 |
| minSdk | 29 |
| Build Tools | 36.0.0 |
| NDK | 27.2.12479018 |
| CMake | 3.22.1 |
| llama.cpp | v1.1.1 / `171527522610996f5f0acf12334e185156ca8f44`（不入库，脚本拉取） |

### 3.4 仓库与凭据

```bash
cd /workspace/sora-src
git remote -v          # 应为 ElainaChina/XHTBOX
git status --short     # 开工前应干净
git log --oneline -5
```

- Git 推送凭据由本机 credential store 提供，不写入仓库、不写入本计划书。
- GitHub API 操作使用环境变量 `GH_TOKEN` 或 `gh auth login`，禁止把 PAT 明文写进文档或提交记录。
- 签名证书放在仓库外（如 `~/.config/sora/secrets/`），`keystore.properties` 只写本地路径，已被 `.gitignore` 排除。

### 3.5 注意事项

1. **优先还原，不重装**：`~/toolchain`、`~/tools`、`~/android-sdk`、`~/.gradle` 一旦存在就复用。
2. **不清理缓存**：Gradle 依赖、NDK、CMake、llama.cpp 源码都可能被 CI 或后续任务复用。
3. **证书只读**：`xhtbox-release.p12` 只复制、不移动、不改名、不提交。
4. **路径固定**：`JAVA_HOME`、`ANDROID_HOME` 按还原结果设置；不要混用系统自带 JDK。
5. **受限网络**：Gradle 不读 `http_proxy` 环境变量，必须写 `systemProp.*` 到 `~/.gradle/gradle.properties`。

### 3.6 常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| Gradle wrapper 下载后校验失败 | `distributionUrl` 指向腾讯镜像，zip 与官方 sha256 不符 | 下载官方 `gradle-9.8.2-bin.zip` 放入 `~/.gradle/wrapper/dists/gradle-9.8.2-bin/<hash>/`，或直接用工具链包内的缓存 |
| 依赖下载卡住 / 超时 | 只设了环境变量代理 | 在 `~/.gradle/gradle.properties` 写 `systemProp.http(s).proxyHost/Port` |
| 构建报 foojay / IBM_SEMERU 崩溃 | 项目已移除 foojay resolver，旧环境残留 | 确认 `settings.gradle.kts` 未启用 foojay；使用工具链内 JDK 17 |
| `android {}` 配置报找不到 `execution` | AGP 9.4.1 没有该 DSL | 不要添加 `execution {}` |
| 重启后工具链丢失 | 写到 `/tmp` 或容器临时层 | 工具链与缓存放 `$HOME`；交付物放 `/workspace` |
| 误以为必须本地 `fetch-llama.sh` | CI 会自行拉取固定版本 | 只有检查 native 源码时才需要本地拉取 |

---

## 4. 流程二：开发

### 4.1 开工动作

1. 读第 1 章、第 2 章、本章「注意事项 / 常见坑」。
2. 用一句话写下本次目标，确认只做这一件事。
3. 用 Explore 子代理或 `Grep` 定位文件与真实签名，禁止整读大文件。
4. 只读改动点前后片段，确认调用方与数据结构后再落笔。
5. 涉及 UI / 接线时，先 `grep` 组件与被调方法的真实签名。

### 4.2 改动边界

- 只改源码、资源、文档、工作流、脚本。
- 不新增二进制依赖、不提交 `.so`、不提交 APK、不提交证书。
- 不改包名、不改 JNI 包路径、不换签名。
- 不为「以后可能用到」新增抽象、开关或兼容层。
- 不做与当前任务无关的重构、格式化或注释补充。

### 4.3 版本与资产命名

发版类改动必须同时处理：

1. `apps/android/app/build.gradle.kts`：`versionCode` 递增（当前 202，下一版 ≥ 203），`versionName` 更新；
2. `release-notes/vX.Y.Z.md`：新增发版说明，内容非空；
3. tag：与 `versionName` 完全一致；
4. 交付说明：写清版本、包名、证书指纹、可覆盖安装的前提；
5. 正式更新包资产名统一为 `XHTBOX_<versionName>.apk`；当前快通道历史产物名 `Sora-<version>.apk` 属待收口项（F4-05）。
6. 测试包资产名：**不得**使用 `XHTBOX_` 前缀，避免污染应用内更新源。

### 4.4 编码约定

- 新增用户可见文案必须同步 `values-en`，否则 CI lint 的 `MissingTranslation` 是 error 级，会中断构建。
- 非 Composable 函数（如 `onClick` 回调）不得调用 `@Composable` 函数；需要格式化的辅助函数保持纯函数。
- JNI 类与被调方法需要 R8 keep 规则，新增 native 入口时同步检查。
- native 只保留 `arm64-v8a`，构建配置显式 `abiFilters += "arm64-v8a"`。
- NDK r27 默认 16 KB 页对齐；不要引入会破坏对齐的第三方 `.so`。
- 本地模型走 OpenAI 兼容协议；请求端点指向应用进程内部，不新造传输层。
- 日志文案与错误码分离：错误码稳定，文案可改；不要把中文当检索主键。

### 4.5 注意事项

1. **不跑编译**：不执行 `./gradlew assemble*`、`test*`、`lint*`、`check`。
2. **不跑单测**：新增逻辑的验证交给 CI；本地只用 grep / 阅读做静态确认。
3. **定向检查**：只查改动文件、调用点、资源键、工作流字段，不做全仓扫描。
4. **改动可回退**：每个逻辑块独立，避免一次性大改导致无法定位失败点。
5. **保留品牌一致性**：可见文案用「小海兔」；代码命名空间与协议字段保持原样。

### 4.6 常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| CI lint 报 `MissingTranslation` | 新增 `values/strings.xml` 键未加 `values-en` | 同步补英文；不要删 lint 规则 |
| release 包运行崩溃、debug 正常 | R8 裁剪掉 JNI 类或回调 | 补 keep 规则，确认 `libsora_llama.so` 被打入 |
| 模型下载完成但加载失败 | 分卷文件未合并、GGUF 魔数或 SHA 校验失败 | 检查分卷合并、体积、SHA 与 GGUF magic |
| SSE 流式解析异常 | chunk 结构不符合 `chat.completion.chunk` | 对齐标准字段，补 `[DONE]` 收尾 |
| 超长历史导致上下文溢出 | 服务端未截断 | 在服务端按上下文窗口截断，不依赖客户端 |
| 远程下载按钮可点但必然失败 | 未按剩余存储禁用 | 下载前检查剩余空间，不足直接中文提示 |
| 改了 `applicationId` 导致覆盖安装失败 | 误改包名 | 恢复 `com.xhtbox`，包名永不改 |
| 新增 native 入口后 CI 通过但运行报 `UnsatisfiedLinkError` | JNI 符号或包路径不匹配 | 保持 `com.iris.localai.engine.llama`，核对符号表 |

### 4.7 开发完成标准

开发完成的定义是「源码改动完成 + 自查完成 + 可提交」，不是「本地构建通过」：

- [ ] 需求涉及的源码 / 资源 / 文档已改完；
- [ ] 新增文案已补 `values-en`；
- [ ] 版本号、发版说明（如涉及发版）已更新；
- [ ] `git diff --check` 无空白错误；
- [ ] 改动范围与任务一致，无顺手重构；
- [ ] 已准备提交信息与需要观察的 CI 步骤。

---

## 5. 流程三：提交推送

### 5.1 提交前检查

```bash
cd /workspace/sora-src
git status --short
git diff --stat
git diff --check
```

确认：

- 没有 `xhtbox-release.p12`、`keystore.properties`、`local.properties`、`build/`、`.gradle/`、APK、日志；
- 没有明文 token、密码、证书口令；
- 版本号与 `release-notes` 一致（如本次发版）；
- 改动文件与任务描述一致。

### 5.2 提交粒度与信息

- 一个逻辑改动一个提交；文档、源码、CI 修复分开提交。
- 提交信息用 `type(scope): 中文摘要`，例如：
  - `feat(android): 本地模型页增加存储预检`
  - `fix(log): 修复导出空包`
  - `docs(dev): 更新开发计划书 v3.2`
  - `ci(android): 修正原生产物收集路径`
- 不在提交信息里写「验证通过」「已测试」等未经验证的结论。

### 5.3 推送

```bash
git push origin main
```

- 远端 `main` 是唯一集成分支。
- 推送失败先 `git pull --rebase origin main`，解决冲突后再推；不要强推 `main`。
- 推送后记录提交短哈希，写入交接说明与交付消息。

### 5.4 tag

只在发版时打 tag：

```bash
git tag v0.2.2          # 必须与 versionName 一致
git push origin v0.2.2
```

- 快通道要求 tag 是 `main` 的祖先（即 tag 指向的提交已在 `main` 历史中）。
- 不移动已发布 tag；需要重发时提升版本号，而不是强推旧 tag。
- tag push 不会触发 `ci-android` / `ci-plugins` / `build-llama-android`（它们只监听 `main` 的 paths 或 PR）；必须先让 `main` 的 CI 绿，再打 tag。

### 5.5 注意事项

1. **先 CI 后 tag**：不要 CI 还没跑完就 tag + 出包。
2. **tag 与版本逐字一致**：`v0.2.2` 对应 `versionName = "0.2.2"`。
3. **发版说明必须存在**：首次创建 Release 时，`release-notes/<tag>.md` 必须非空。
4. **不提交密钥**：仓库是公开的，任何 token / p12 / 口令都不能入库。
5. **小步推送**：宁可多推几次，不要攒一个巨大提交。

### 5.6 常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| 快通道报「tag 不在 main 历史内」 | tag 打在未合并提交或直接打在旧提交上 | 先把提交合入 `main`，再移动/重建 tag |
| `version parity` 步骤失败 | tag 与 `versionName` 不一致 | 统一两者后重新提交、重新打 tag |
| 首次 Release 创建失败 | 缺 `release-notes/<tag>.md` | 补文件并提交到 tag 指向的树 |
| push 被拒绝 | 远端有新提交 | `git pull --rebase origin main` 后重推 |
| CI 没被触发 | 只改了文档或路径不在监听列表 | 文档改动不需要 Android CI；需要时手动 dispatch |
| 密钥出现在 `git status` | 本地配置放在仓库内 | 移到仓库外，并在 `.gitignore` 确认已排除 |

---

## 6. 流程四：CI 出包

### 6.1 工作流地图

| 工作流 | 触发 | 用途 | 时限 |
| --- | --- | --- | --- |
| `CI · Android` | push `main`（Android/core/gradle 路径）、PR、手动 | 全量编译 + 单测 + lint + assembleDebug + api-compat | 30 分钟 |
| `CI · llama.cpp Native (Android)` | cpp / fetch 脚本 / app 构建脚本变更、PR、手动 | 编译 `libsora_llama.so` | 60 分钟 |
| `CI · Plugins` | 插件相关路径 | 插件编译与检查 | 见工作流 |
| Host / Core JVM 检查（`.github/workflows/ci-host.yml`） | host / core JVM 相关路径 | JVM 侧检查 | 见工作流 |
| `Release · APK (Fast)` | 手动 dispatch | 构建 + 正式签名 + 上传 Release | 20 分钟 |
| `Release · Android` | 手动 dispatch | 全量检查 + 正式签名出包（备用全通道） | 60 分钟 |
| 统一发版工作流（`.github/workflows/release.yml`） | 推送 `vX.Y.Z` tag | 本项目全平台统一 Release（自持渠道） | 见工作流 |

> 当前 Android-only 发版走 `Release · APK (Fast)`。统一发版工作流（`release.yml`）的 meta 校验会因 `apps/host`、`apps/web`、`apps/desktop`、`apps/relay` 仍为 `0.1.2` 而失败，这是预期，不是构建故障。

### 6.2 常规出包路径（快通道）

前置条件：`main` 上的 `CI · Android` 已绿；tag 已推送且是 `main` 祖先；`release-notes/<tag>.md` 已存在。

```bash
# 方式 A：gh CLI
gh workflow run "Release · APK (Fast)" -f tag=v0.2.2
gh run list --workflow="Release · APK (Fast)" --limit 5

# 方式 B：GitHub API（GH_TOKEN 由环境提供，不写进文档）
curl -X POST \
  -H "Authorization: Bearer $GH_TOKEN" \
  -H "Accept: application/vnd.github+json" \
  https://api.github.com/repos/ElainaChina/XHTBOX/actions/workflows/release-apk.yml/dispatches \
  -d '{"ref":"main","inputs":{"tag":"v0.2.2"}}'
```

成功后产物：

```text
# Release 页面（从资产列表下载 APK）
https://github.com/ElainaChina/XHTBOX/releases/tag/v0.2.2
https://github.com/ElainaChina/XHTBOX/releases/download/v0.2.2/SHA256SUMS.txt
```

### 6.3 查看进度与失败日志

```bash
gh run watch <run-id>
gh run view <run-id> --log-failed
gh run cancel <run-id>     # 有新提交时取消旧运行
```

只读第一处 error，不要在没看日志的情况下重复 rerun。

### 6.4 出包后的文件级校验

不安装、不跑设备，只做文件级确认：

1. Release 资产存在且大小合理（当前约 41 MB 量级）；
2. `SHA256SUMS.txt` 与 APK 匹配；
3. 版本号、包名、证书指纹与预期一致（可在 CI 日志或本地 `apksigner verify --print-certs` 查看，不要求安装）；
4. 资产名符合交付约定（测试包不带 `XHTBOX_` 前缀）。

### 6.5 注意事项

1. **Secrets 名称逐字一致**：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`。写成 `KEY_ALIAS` 会静默取空，报 `No key with alias '' found`。
2. **签名只在 CI 落地**：证书 base64 与口令来自仓库 Secrets，不落到仓库文件。
3. **不要重复全量**：日常出包用快通道；只有 tag 对应提交的 CI 已绿才允许快通道。
4. **缓存自动复用**：`gradle/actions/setup-gradle` 复用 Gradle 依赖与 wrapper；native 产物只随 cpp 变更重建。
5. **失败先读日志**：定位根因后一次改完，再触发下一次。

### 6.6 常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `No key with alias '' found` | Secret 名与工作流 env 不一致，或 alias 为空 | 对照工作流逐字修正 Secrets；用长度诊断行确认非空 |
| lint `MissingTranslation` 中断 | 新增中文键缺英文 | 补 `values-en` 后重推 |
| api-compat 失败 | 插件 API 基线差异 | 按要求更新 allowlist，或恢复兼容签名 |
| `libsora_llama.so` 收集失败 | AGP 中间目录大小写随构建类型变化 | 按文件名 `find`，不要硬编码 `Release` 目录 |
| native 构建超时 | NDK 首次编译 + llama.cpp 全量 | 确认缓存命中；只在 cpp 变更时触发 |
| 快通道 20 分钟超时 | 冷缓存 + 全量下载 | 重跑一次利用缓存；仍超时改用 `Release · Android` |
| 统一发版工作流 meta 失败 | 其他端版本仍为 0.1.2 | Android-only 版本忽略；不要为此改其他端版本 |
| tag push 后 CI 没跑 | 工作流只监听 `main` 路径 | 先 push `main`，等 CI 绿，再 tag + dispatch |
| 同一分支多次触发互相取消 | `concurrency` 设置 | 正常行为；等最新一次运行结果 |

---

## 7. 流程五：交付

### 7.1 交付内容

每条交付消息至少包含：

1. 版本：`versionName` 与 `versionCode`；
2. 下载链接：自持更新源 `ElainaChina/XHTBOX` 的 Release 资产直链（大文件不直发）；
3. 校验：SHA-256 或 `SHA256SUMS.txt` 链接；
4. 包名与签名说明：`com.xhtbox`、证书 SHA-256 后 8 位、可否覆盖安装；
5. 本版改动摘要：只写用户可感知的变化；
6. 安装前提：Android 10+、arm64；
7. 验证状态：明确写「本版功能尚未验证，请按项反馈」。

### 7.2 发送到飞书

目标会话：用户 671004（`oc_9db8bde8103998897b0cadfd75b7d634`）。

```bash
# 发送文件（≤30 MB），路径必须是当前目录下的相对路径
lark-cli im +messages-send --as user \
  --chat-id oc_9db8bde8103998897b0cadfd75b7d634 \
  --file ./XHTBOX_签名证书与开发计划书_备份_20261211_v3.2.zip

# 发送文字/链接
lark-cli im +messages-send --as user \
  --chat-id oc_9db8bde8103998897b0cadfd75b7d634 \
  --markdown $'## 小海兔 v0.2.2\n\n- 下载：https://...\n- SHA-256：...'
```

### 7.3 APK 直发还是链接

| 情况 | 方式 |
| --- | --- |
| 文件 ≤ 30 MB | 可直接发飞书文件 |
| APK 约 40 MB | 发 Release 链接 + SHA-256，不直发 |
| 源码包约 20 MB | 可直发飞书，同时保留 Git 提交 |
| 证书包约 30 KB | 直发飞书，提醒离线备份 |

### 7.4 注意事项

1. **测试包不污染更新源**：测试资产名不得以 `XHTBOX_` 开头。
2. **交付即说明未验证**：不要把 CI 绿等同于功能可用。
3. **链接优先**：大文件走 Release，避免飞书上传失败或超时。
4. **一条消息说清**：版本、链接、校验、改动、安装前提、验证状态。
5. **不公开证书口令**：交付消息不写 p12 口令；口令只在证书包说明中。

### 7.5 常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| lark-cli 报 `unsafe file path` | 传了绝对路径 | 先 `cd` 到文件所在目录，用相对路径 |
| 文件发送失败 | 超过大小限制或网络中断 | 改用 Release 链接 |
| 用户装不上 | 签名不一致或 versionCode 未递增 | 核对证书指纹与版本号；必要时让用户卸载重装（会丢数据） |
| 用户看不到更新提示 | Release 未标记 latest、tag 版本不高于当前版本，或资产不是 APK | 核对 latest、版本号与资产后缀 |
| 中文文件名乱码 | 终端/工具编码问题 | 准备 ASCII 副本名再发送 |

---

## 8. 流程六：留档

### 8.1 留档四件套

每次阶段收尾或发版，至少保留：

1. **Git**：源码提交 + tag（如发版）；
2. **计划书**：本文件随仓库提交；
3. **源码包**：`XHTBOX-<version>-source.tar.gz` 发飞书；
4. **证书与计划书包**：`XHTBOX_签名证书与开发计划书_备份_<日期>_v<计划书版本>.zip` 发飞书。

### 8.2 源码包

```bash
cd /workspace
tar --exclude='sora-src/.git' --exclude='sora-src/build' \
    --exclude='sora-src/.gradle' --exclude='sora-src/.kotlin' \
    --exclude='sora-src/local.properties' --exclude='sora-src/keystore.properties' \
    --exclude='sora-src/*.p12' --exclude='sora-src/*.jks' \
    -czf XHTBOX-0.2.2-source.tar.gz sora-src
```

- 包名带版本号，避免覆盖历史留档。
- 发送前用 `tar -tzf` 确认可读，不含证书、口令、`local.properties`。
- 飞书消息注明提交短哈希与包含的里程碑。

### 8.3 证书与计划书包

固定结构：

```text
XHTBOX_签名证书与开发计划书_备份_<日期>_v<计划书版本>.zip
├── 小海兔BOX_开发计划书_v3.2.md
├── v0.2.0-实施方案.md（可选，仅历史备份参考，不在仓库）
└── 签名证书/
    ├── xhtbox-release.p12
    └── 说明.txt
```

打包前：

1. 计划书为仓库当前版本（与 Git 提交一致）；
2. `说明.txt` 更新为当前版本、包内清单、证书指纹；
3. 不含明文 PAT、GitHub token；
4. 用 `unzip -t` 校验压缩包完整；
5. 用包内口令校验 p12 可读、指纹一致：优先 `keytool -list`；环境无 keytool 时用 `openssl pkcs12 -in xhtbox-release.p12 -clcerts -nokeys -passin env:P12_PASS | openssl x509 -noout -fingerprint -sha256`（先 `export P12_PASS='包内口令'`）。

### 8.4 注意事项

1. **证书永不入 Git**：只进飞书备份包和离线介质。
2. **口令与证书分开存**：飞书包内可以带说明，但日常不要把口令贴到聊天正文。
3. **留档可恢复**：压缩包内必须能独立读出计划书、证书、口令说明。
4. **保留历史**：不删除旧留档，新包用日期与版本区分。
5. **留档后回报**：消息里写清包内文件、大小、SHA-256、证书指纹。

### 8.5 常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| 解压后中文文件名乱码 | 打包工具编码不一致 | 用 `zip -r` 并统一 UTF-8；必要时提供 ASCII 文件名副本 |
| p12 读不出 | 口令错误或文件损坏 | 用 `keytool -list -storetype PKCS12` 或 `openssl pkcs12` 验证；重新从备份复制 |
| 包内计划书是旧版 | 打包前未同步仓库文件 | 以 `docs/dev/development-plan.md` 当前内容为准重新复制 |
| 误把 `.git` 打进源码包 | 打包排除规则缺失 | 使用上面的 `--exclude`，打包后 `tar -tzf` 抽查 |
| 压缩包过大发不出 | 包含 `build/`、`.gradle/`、模型文件 | 排除构建产物与大模型 |

---

## 9. 流程七：验收

### 9.1 原则

- **当前所有功能均未验证**，包括已开发功能和 CI 已出包版本。
- 验收由用户提出，AI 不自派验收任务、不自行判定通过。
- 一次只验收一项，避免多项问题混在一起无法定位。
- 验收结论只认用户真机反馈；CI 绿、编译通过、单测通过都不等于功能验证。

### 9.2 单项验收单模板

```text
功能编号：
功能名称：
版本 / versionCode：
安装方式：覆盖安装 / 全新安装
前置条件：
操作步骤：
预期结果：
实际结果：
日志：有 / 无（导出包）
结论：通过 / 不通过 / 阻塞
```

### 9.3 验收流程

1. 用户指定要验收的功能编号；
2. AI 提供对应版本、安装前提与操作步骤；
3. 用户真机操作并回传结果（失败时附日志导出）；
4. AI 只针对该问题修复，回到「开发 → 提交 → CI 出包 → 交付」；
5. 用户复验通过后，才在功能台账把状态改为「已验证（日期）」；
6. 未通过项保留「已开发未验证」，不删除。

### 9.4 注意事项

1. **版本必须递增**：每次修复出包都要提升 `versionCode`，否则无法覆盖安装。
2. **签名必须一致**：换签名会导致只能卸载重装。
3. **日志优先**：失败时先让用户导出日志，不靠猜。
4. **一次一项**：不要把多个功能打包成一次验收。
5. **记录留痕**：验收结论写入本文件或独立验收记录，并随提交入库。

### 9.5 常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| 安装时报签名冲突 | 使用了不同证书或 debug 包 | 确认正式证书指纹；卸载旧包会丢数据，需先说明 |
| 安装报版本降级 | `versionCode` 未递增 | 提升 versionCode 后重新出包 |
| 用户测的是旧包 | 缓存或链接指向旧 Release | 核对版本号与 Release 资产时间 |
| 日志导出为空 | 主目录不可写但未走兜底，或导出范围错误 | 检查兜底目录与导出逻辑 |
| 日志包含敏感信息 | 脱敏未覆盖新增字段 | 补 Redactor 规则后再交付 |
| 功能「看起来好了」但未复验 | 把修复当成验收通过 | 必须用户复验确认 |

---

## 10. 节约时间与算力（强制）

> 本章是硬约束，优先级高于「想本地确认一下」的冲动。

### 10.1 铁律

**本地只改源码，不跑编译、不跑单测、不跑 lint、不打包。**

| 本地禁止 | 说明 |
| --- | --- |
| `./gradlew assemble*` | 打包统一交 CI |
| `./gradlew test*` | 单测统一交 CI |
| `./gradlew lint*` / `check` | 全量检查统一交 CI |
| `externalNativeBuild*` | native 编译交 CI |
| 安装 JDK / SDK / NDK 后本地试构建 | 环境只用于查看路径或检查源码 |

允许的本地动作：

- 阅读源码、`grep` 签名、`git diff --check`；
- 脚本语法检查（如 `bash -n`）、JSON 格式检查（如 `python3 -m json.tool`）；
- 压缩包完整性校验（`unzip -t`、`tar -tzf`）；
- 证书只读校验（`keytool -list` 或 `openssl pkcs12`）；
- Git 操作与飞书发送。

### 10.2 编译出包统一交 GitHub Actions

- 所有编译、单测、lint、API 兼容检查、native 构建、签名、Release 上传，全部由 GitHub Actions 执行。
- 本地不产出 APK，不以本地构建结果作为交付依据。
- 只有 CI 报编译错误时，才根据日志改代码，然后重新推送。

### 10.3 定向检查代替全量

| 场景 | 定向检查 |
| --- | --- |
| 改 Kotlin 逻辑 | `grep` 调用点与真实签名；只读改动文件与相邻片段 |
| 改资源文案 | 只查新增键及 `values-en` 对应键 |
| 改工作流 | 只核对触发路径、Secrets 名、命令、timeout |
| 改脚本 | `bash -n`；只跑不依赖构建的最小命令 |
| 改文档 | 只做链接、版本号、命令核对 |
| 改版本 | 只核对 `versionName`、`versionCode`、`release-notes`、tag 四处一致 |

禁止用「全量单测跑一遍」「全仓 grep 一遍」「整个文件通读」来替代定位。

### 10.4 复用构建缓存

1. **Gradle 缓存**：`gradle/actions/setup-gradle` 自动复用依赖与 wrapper，不清 `~/.gradle`。
2. **native 缓存**：llama.cpp 固定版本；只有 `cpp/**`、`fetch-llama.sh` 或 app 构建脚本变更时才重建 `libsora_llama.so`。
3. **工具链缓存**：按 3.2 还原一次后，直接复用 `~/toolchain`、`~/tools`、`~/android-sdk`，不重复下载安装。
4. **产物复用**：同一提交的 CI 通过后，出包只跑签名与打包，不重复全量检查（快通道设计目的）。
5. **不清理缓存**：任何「清缓存重来」都要有明确失败证据，否则禁止。

### 10.5 阶段收尾换新窗口并写交接说明

每个阶段（一个功能块、一次发版、一次验收修复）收尾时：

1. 先把当前状态提交并推送；
2. 写交接说明；
3. 再换新窗口继续。

交接说明模板：

```text
已读 v3.2 工作流程与注意事项。

## 交接说明 <日期/阶段>
目标：
已完成：
未完成 / 下一步：
关键文件：
提交 / 分支：
CI run / Release：
环境状态：
已知问题：
禁止事项：
```

交接说明必须让下一个窗口不看历史对话也能继续，禁止写「如上」「刚才那个」。

### 10.6 失败重跑的成本控制

1. **先读日志**：`gh run view <run-id> --log-failed`，定位第一处 error。
2. **只改根因**：同类问题批量改完再推，避免一次只改一个错别字。
3. **取消旧运行**：有新提交时取消被取代的运行，避免重复占用 runner。
4. **不盲目 rerun**：同一失败原因最多重跑 2 次；仍失败则停下写交接、换窗口或请用户决策。
5. **区分失败类型**：
   - 代码/资源错误 → 改代码；
   - Secrets / 权限 → 改配置；
   - 网络/缓存抖动 → 允许重跑一次；
   - 预期失败（如统一发版工作流的 meta）→ 不重跑，换正确通道。
6. **文档改动不触发 Android CI**：路径过滤已生效，不要手动 dispatch 全量。
7. **复用成功产物**：CI 已绿的提交直接出包；不要为「再确认一次」重跑全量。

### 10.7 量化红线

- 同一任务只触发 **1 次**全量 CI；失败重跑不超过 **2 次**。
- 本地构建命令执行次数：**0**。
- 单个任务主上下文整读大文件：**0 次**；用 `grep` + 片段阅读。
- 每次阶段收尾：**1 份**交接说明 + **1 次**提交推送。
- 交付前必须已完成：版本核对、`release-notes`、CI 绿、资产可下载。

---

## 11. 合规与安全边界

### 11.1 许可证

- 上游项目（Sora）主仓库：Apache License 2.0；
- IRIDIS：Apache-2.0；
- llama.cpp：MIT。

三者均允许修改与自用。需要保留：

- `LICENSE` 与 `THIRD_PARTY_NOTICES.md` 原文；
- 显著修改文件的修改标注；
- 版权与署名行；
- 应用内「关于—开源许可」页的上游项目与许可证说明。

### 11.2 用途边界

本软件为个人自用：不上架、不对外分发，仅覆盖安装自有设备（含软件更新渠道）。若未来对外分发，需按 Apache-2.0 附许可证与修改标注，并逐条确认市场条目与模型文件的再分发授权。

### 11.3 密钥与证书

- `xhtbox-release.p12` 是唯一能升级老用户的证书，丢失只能换证书并让用户卸载重装。
- 证书不入 Git、不进公开渠道、不写进计划书。
- 历史文档中出现过的明文凭据（如 PAT）应视为已泄露，必须轮换；本计划书不再记录任何明文 token。
- 签名口令只放在证书包说明与离线密码管理器中，聊天正文不重复张贴。

### 11.4 日志隐私

- 日志存应用私有目录，默认零上报。
- 导出前统一脱敏：Authorization、`sk-` / `ghp_` 前缀、手机号、邮箱、URL token。
- 用户主动导出才离开设备，导出前提示可能包含对话内容。

---

## 12. 风险与对策

| 风险 | 影响 | 对策 |
| --- | --- | --- |
| 签名不一致 | 无法覆盖安装，用户丢数据 | 固定证书；出包前核对指纹；证书离线备份 |
| versionCode 未递增 | 安装被系统拒绝 | 每次出包递增，当前从 203 起 |
| R8 裁剪 JNI | release 包运行崩溃 | 维护 keep 规则；CI 出包后做文件级检查 |
| SDK 仅支持 HTTP 接入 | 无法直连引擎 | 保持内嵌 OpenAI 兼容服务路线 |
| SSE 时序复杂 | 流式中断、卡死 | 日志 traceId 串联；服务端截断与超时 |
| 单仓库单点 | 更新/市场不可用 | 多源回退、缓存、内置 registry 兜底 |
| APK 体积大 | 飞书直发失败 | 走 GitHub Release 链接 |
| 网络受限 | 依赖下载失败 | 工具链 Release 还原；Gradle 代理写 `systemProp.*` |
| 统一发版工作流 meta 预期失败 | 误判为构建故障 | Android-only 走快通道，不改其他端版本 |
| 功能未验证即交付 | 用户遇到问题 | 交付消息明确「未验证」，逐项验收 |

---

## 附录 A：常用命令速查

```bash
# 仓库状态
cd /workspace/sora-src
git status --short
git log --oneline -5

# 提交推送
git add -A
git commit -m "docs(dev): 更新开发计划书 v3.2"
git push origin main

# 打 tag
git tag v0.2.2
git push origin v0.2.2

# 触发快通道出包
gh workflow run "Release · APK (Fast)" -f tag=v0.2.2
gh run list --workflow="Release · APK (Fast)" --limit 5
gh run watch <run-id>
gh run view <run-id> --log-failed
gh run cancel <run-id>

# 工具链还原
mkdir -p "$HOME/toolchain"
tar -I zstd -xf xhtbox-dev-toolchain-0.2.0-linux-x64.tar.zst -C "$HOME/toolchain"
cd "$HOME/toolchain" && bash restore.sh

# 飞书发送（相对路径）
lark-cli im +messages-send --as user \
  --chat-id oc_9db8bde8103998897b0cadfd75b7d634 \
  --file ./XHTBOX_签名证书与开发计划书_备份_20261211_v3.2.zip

# 留档校验
unzip -t XHTBOX_签名证书与开发计划书_备份_20261211_v3.2.zip
tar -tzf XHTBOX-0.2.2-source.tar.gz | head
```

## 附录 B：文件与命名约定

| 类型 | 约定 |
| --- | --- |
| 计划书 | `docs/dev/development-plan.md`，版本 v3.2 |
| 环境文档 | `docs/dev/environment.md` |
| 发版说明 | `release-notes/vX.Y.Z.md` |
| 正式更新包 | `XHTBOX_<versionName>.apk`（更新器优先） |
| 当前快通道历史产物 | `Sora-<version>.apk`（与 `XHTBOX_` 同属自有 Releases，待统一命名，见 F4-05） |
| 测试包 | 不得以 `XHTBOX_` 开头 |
| 源码包 | `XHTBOX-<version>-source.tar.gz` |
| 证书与计划书包 | `XHTBOX_签名证书与开发计划书_备份_<日期>_v<计划书版本>.zip` |
| 功能状态 | `(已开发未验证)` / `已验证（日期）` / `未开发` |

---

**再次强调：开工前必须先阅读第 1 章「开工前必读」、第 2 章「工作流程总览」以及本次流程章节的「注意事项」与「常见坑」。未读不得动手。**
