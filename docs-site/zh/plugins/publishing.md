---
title: 发布到市场
description: 把插件发布到 Sora-Market 的完整流程，涵盖条目结构 v3、制品托管、校验和、签名注册表与审核清单。
outline: deep
---

# 发布到市场

[Sora-Market](https://github.com/Sadami3066/Sora-Market) 是官方插件目录。它保存双语条目清单、在 GitHub Releases 上托管 `.ddp` 制品，并把签名后的 `registry.json` 发布到 GitHub Pages。Sora 应用通过该注册表提供 **插件 → 市场**。

本页覆盖条目格式、制品托管、发布/签名/校验流程与审核规则。

## 目录结构

| 路径 | 用途 |
|---|---|
| `entries/plugin/`、`entries/skill/`、`entries/mcp/` | 每个条目一个 JSON 清单；`registry.json` 是生成物，绝不手工编辑 |
| `icons/` | 条目图标（`<name>.png`，≤ 128 KB） |
| `previews/` | 可选的插件竖版预览图 |
| `keys/market-public.pem` | 用于校验注册表签名的 ECDSA P-256 公钥 |
| `scripts/` | `publish.mjs`、`sign.mjs`、`validate.mjs`、`verify-ddp.mjs` |
| `.github/workflows/` | PR 结构校验、签名后的 Pages 部署、每日制品复核 |

生成的 `registry.json` 结构如下：

```json
{
  "schemaVersion": 3,
  "generatedAt": "2026-11-30T00:00:00Z",
  "keyId": "ec256:0123456789abcdef",
  "entries": [ /* 条目对象 */ ]
}
```

| 字段 | 规则 |
|---|---|
| `schemaVersion` | 必须为 `3` |
| `generatedAt` | 由 `publish.mjs` 写入 |
| `keyId` | `ec256:` 加上市场公钥 DER 的 SHA-256 前 16 位十六进制 |
| `entries` | 1–512 条；整个文件不超过 2 MB |

注册表用市场私钥签名（`registry.json.sig`），应用在展示条目之前用公钥校验签名。

## 条目结构（v3）

```json
{
  "type": "plugin",
  "id": "io.github.sadami3066.sora.plugin.hello",
  "version": "0.1.0",
  "name": { "zh": "你好", "en": "Hello" },
  "summary": {
    "zh": "一句话说明用途",
    "en": "One line about what it does"
  },
  "description": {
    "zh": "两到四行说明用途与限制。",
    "en": "Two to four lines explaining usage and limits."
  },
  "icon": "icons/hello.png",
  "tags": { "zh": ["示例", "工具"], "en": ["Example", "Utility"] },
  "artifact": {
    "url": "https://github.com/Sadami3066/Sora-Market/releases/download/plugins-v0.1.0/hello-0.1.0.ddp",
    "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
    "size": 1
  },
  "plugin": {
    "apiLevel": 7,
    "minHostVersion": "0.1.0",
    "publisherKeyId": "ed25519:0000000000000000000000000000000000000000000000000000000000000000",
    "publisherName": "Your Name",
    "requiredAccess": "normal",
    "version": "0.1.0"
  },
  "category": "dev"
}
```

| 字段 | 必需 | 规则 |
|---|---|---|
| `type` | 是 | `plugin`、`skill` 或 `mcp`；必须与所在目录一致 |
| `id` | 是 | 条目间唯一；插件必须等于 `.ddp` 清单内的 `id` |
| `version` | 是 | 语义化版本字符串；插件必须等于 `plugin.version` 与制品文件名 |
| `name` | 是 | `{ zh, en }`，均非空 |
| `summary` | 是 | `{ zh, en }`，均非空 |
| `description` | 是 | `{ zh, en }`，均非空；面向用户的文案，不写开发说明 |
| `tags` | 是 | `{ zh: [...], en: [...] }`，非空字符串数组；每种语言 2–4 个标签 |
| `category` | 否 | `office`、`content`、`dev`、`study`、`research`、`business`、`design`、`life` 之一 |
| `icon` | 否 | `icons/<name>.png`，PNG，≤ 128 KB。`publish.mjs` 会追加 `?v=<12 位内容哈希>` |
| `artifact.url` | 是 | 公开制品的 `https://` 链接 |
| `artifact.sha256` | 是 | 64 位小写十六进制，逐字节匹配文件 |
| `artifact.size` | 是 | 正整数字节数；插件 ≤ 50 MB，技能 ≤ 20 MB |
| `plugin` | 插件必需 | 插件身份块，见下文 |
| `skill` | 技能必需 | `license` 与 `source`（`https://`） |
| `mcp` | MCP 必需 | `url`（`https://`）、`transport: "http"`、`headers`、`auth`/`authHint` |

插件块：

| 字段 | 规则 |
|---|---|
| `plugin.version` | 必须等于顶层 `version` |
| `plugin.apiLevel` | 必须为 `7` |
| `plugin.minHostVersion` | 不低于 `"0.1.0"`，且不高于当前宿主版本 |
| `plugin.publisherKeyId` | `ed25519:` 加 64 位小写十六进制；必须等于包签名中的 `keyId` |
| `plugin.publisherName` | 可选显示名；客户端回落到 keyId 的前 12 个字符 |
| `plugin.requiredAccess` | `normal`、`adb` 或 `root`；必须如实反映插件真正需要的层级 |
| `plugin.previews` | 可选 1–6 张 HTTPS 竖版图（9:20），推荐 1080×2400 |

MCP 条目只接受远程 HTTP 端点。注册表不保存凭据，也不保存本地命令。

## 制品托管与命名

插件以 GitHub Release 资源形式分发：

| 项目 | 约定 |
|---|---|
| 发布标签 | 插件套件发布使用 `plugins-v<version>`，例如 `plugins-v0.1.0` |
| 资源名 | `<module>-<version>.ddp`，例如 `amap-0.1.0.ddp` |
| 校验和 | 在资源旁上传 `SHA256SUMS.txt` |
| 稳定性 | 链接必须长期可公开下载；优先使用 GitHub Releases |

资源名、`entry.version`、`plugin.version` 与 `assets/plugin.json` 中的 `version` 必须全部一致。不一致会被校验器与每日制品复核发现。

### 计算 sha256 与大小

```bash
sha256sum amap-0.1.0.ddp
wc -c < amap-0.1.0.ddp
```

把精确的小写十六进制摘要写入 `artifact.sha256`，把字节数写入 `artifact.size`。绝不要从构建日志估算大小：该数字会与下载到的文件逐字节核对。

## 发布流程

环境要求：Node.js ≥ 22 与 `git`。脚本只使用 Node 标准库，无需安装其他依赖。

1. **构建并签名。** 提升 `version` 与 `versionName`，更新 `versionCode`，产出插件包：

```bash
./gradlew assemblePlugin signPlugin verifyPlugin
```

2. **创建发布并上传制品。** 创建标签 `plugins-v0.1.0`，上传所有 `<module>-0.1.0.ddp` 与 `SHA256SUMS.txt`。

3. **更新条目。** 编辑 `entries/plugin/<id>.json`：`version`、`plugin.version`、`plugin.minHostVersion`、`artifact.url`、`artifact.sha256`、`artifact.size`，并更新双语文案。图标放入 `icons/`，预览图放入 `previews/`。

4. **重新生成注册表。**

```bash
node scripts/publish.mjs
```

该脚本校验每个条目的 `type` 与所在目录一致，为本地图标追加内容哈希，并写出带 `schemaVersion: 3` 与市场 `keyId` 的 `registry.json`。

5. **签名注册表**（使用市场私钥）：

```bash
node scripts/sign.mjs --key /secure/market-private.pem
# 或：node scripts/sign.mjs --key-env MARKET_SIGNING_KEY
```

输出为 `registry.json.sig`，即用 `keys/market-public.pem` 校验的 SHA-256 签名。

6. **校验**全部内容，包括下载制品：

```bash
node scripts/validate.mjs --pub keys/market-public.pem
```

| 参数 | 作用 |
|---|---|
| `--pub <path>` | 校验注册表签名所用的公钥（默认 `keys/market-public.pem`） |
| `--in <path>` / `--sig <path>` | 校验其他注册表/签名文件对 |
| `--schema-only` | 只做结构校验；跳过签名与制品下载 |
| `--no-sig` | 跳过注册表签名校验，但仍校验制品 |
| `--skip-artifacts` | 跳过制品下载 |
| `--tolerate-network` | 把瞬时网络故障降级为警告 |

对插件而言，校验会下载每个 `.ddp`，重新核对 SHA-256 与大小，再校验内部清单（`id`、`version`、`apiLevel`、`minHostVersion`）与 Ed25519 发布者签名，包括 `publisherKeyId` 是否等于签名中的 `keyId`。对跳过检查的参数，拉取请求的 CI 仍会执行结构校验。

7. **向 `Sora-Market` 提交拉取请求。** 若 PR CI 的结构校验失败，先修正条目；维护者按下面的清单审核。合并后，发布工作流用市场密钥签名 `registry.json`、部署到 GitHub Pages，并逐字节校验线上端点。每日工作流会复核所有已发布制品。

## 发布者身份

发布者 `keyId` 是签名密钥的 Ed25519 指纹：

```bash
openssl pkey -pubin -in plugin-signing.pub -outform DER | sha256sum
```

`signPlugin` 会打印同样的 `publisher keyId`。市场条目、包签名与信任存储都使用它：

- 首次安装以首次信任（TOFU）记录 `keyId → publicKey`。
- 同一插件 `id` 的更新必须使用同一把密钥。换密钥就是换发布者：自动升级会被拒绝。
- `plugin.publisherKeyId` 必须与签名完全一致；校验器会在审核前拒绝不一致。

惯例是一个发布者一把密钥。不要为每个插件单独生成密钥；无论哪种方式，用户与市场都会把它视为同一发布者。

## 版升级规则

| 规则 | 说明 |
|---|---|
| 同一 `id` | 更新保持同一插件 id |
| 版本更高 | 新 `version` 必须大于已发布版本；`plugin.version` 与制品文件名随之更新 |
| 同一发布者密钥 | 新包必须用该发布者已记录的密钥签名 |
| 全部一致 | `entry.version` = `plugin.version` = `assets/plugin.json` 版本 = `<module>-<version>.ddp` |
| `minHostVersion` | 仅当插件确实需要更新的宿主时才提升 |
| 迁移说明 | 更新条目用双语文案说明行为变化与迁移步骤 |
| 更换 `keyId` | 只在有意更换发布者身份时进行；已有安装将不再收到更新 |

## 审核清单

维护者按以下规则审核每个条目：

- [ ] 源码公开可访问，许可证允许再分发（MIT、Apache-2.0、CC-BY 等），仓库中保留 LICENSE 或源码链接。
- [ ] `artifact.sha256` 与发布文件一致，大小合理（插件 ≤ 50 MB，技能 ≤ 20 MB）。
- [ ] 发布标签与资源名符合约定（`plugins-v<version>`、`<module>-<version>.ddp`）。
- [ ] `entry.version`、`plugin.version` 与资源文件名三者一致。
- [ ] 包签名有效，`plugin.publisherKeyId` 匹配 `^ed25519:[0-9a-f]{64}$`，且等于 `META-INF/plugin-signature.json` 中的 `keyId`。
- [ ] `plugin.apiLevel` 为 `7`；`plugin.minHostVersion` 不低于 `0.1.0` 且不高于当前宿主。
- [ ] `plugin.publisherName` 存在时属于与 `publisherKeyId` 相同的发布者。
- [ ] `plugin.requiredAccess` 如实说明所需访问层级（`normal`/`adb`/`root`），需要 Root 的插件说明原因。
- [ ] `plugin.previews` 存在时为 1–6 张符合插件的 HTTPS 竖版图（9:20）。
- [ ] `category` 属于允许值且与插件用途相符。
- [ ] `name`、`summary`、`description`、`tags` 均有 `zh` 与 `en`；英文自然，无开发说明或内部链接；每种语言 2–4 个标签。
- [ ] 图标为 PNG 且 ≤ 128 KB，来源可追溯；`?v=` 哈希与文件内容一致。

## 政策

上架条目必须为 Sora 增加真实能力：插件、技能与远程 MCP 连接器。禁止内容包括：

- 恶意或破坏性行为：窃取凭据、聊天或文件；未披露的数据外传；破坏用户数据；绕过系统权限；静默安装；隐藏行为；提权后门。
- 凭据滥用：分发他人账号、使用窃取的 API 密钥、代替用户登录第三方账号，或收集与插件功能无关的隐私数据。
- 描述严重不符：宣传的功能与实际工具、技能或页面不符，或把未声明的能力夹带进包中。
- 侵权与违规：盗版、破解，或违反当地法律与平台条款的内容。品牌图标只能用于标识其来源。

维护者可因安全、侵权、损坏或违反政策移除条目。已安装的插件不会被远程卸载；应用只是不再为该条目提供更新。若某个曾被信任的密钥转为破坏性，维护者可将其拉黑，之后来自它的条目都会被拒绝。

发布者对自己的插件行为、许可证与更新负责。插件以与应用相同的进程和权限运行，因此安装页会展示发布者、签名与声明能力；用户应只安装来源可信的插件。
