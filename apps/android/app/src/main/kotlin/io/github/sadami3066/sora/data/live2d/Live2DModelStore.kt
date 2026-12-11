package io.github.sadami3066.sora.data.live2d

import io.github.sadami3066.sora.runtime.AtomicFileIo
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** 已挂载的 Live2D 模型（id 即私有目录名，modelJson 为相对模型目录的入口文件）。 */
data class Live2DModelInfo(
    val id: String,
    val name: String,
    val modelJson: String,
    val importedAt: Long,
)

/** 渲染库状态：pixi.js / pixi-live2d-display / Cubism Core 是否都已安装。 */
data class Live2DVendorStatus(
    val installed: Set<String>,
) {
    val missing: List<String> get() = Live2DModelStore.VENDOR_FILES - installed
    val ready: Boolean get() = missing.isEmpty()
}

/** 模型或渲染库导入失败：code 稳定，detail 为可读原因。 */
class Live2DImportException(
    val code: String,
    val detail: String,
    cause: Throwable? = null,
) : IllegalStateException(detail, cause)

/**
 * M4 Live2D 资产通道（计划书 1.11.2 M4 第 1 条）：
 * 模型与渲染库都落在应用私有目录（files/live2d/），仓库零二进制、模型不入 Git。
 * 导入只接受 zip，做条目安全与总量限额检查；模型必须能定位到唯一的 `.model3.json`，
 * 且该文件声明的 Moc / Textures 在包内真实存在，缺一即拒收。
 *
 * 目录结构：
 * - `vendor/`：pixi.min.js、pixi-live2d-display.min.js、live2dcubismcore.js
 * - `bot/<botId>/<modelId>/`：模型文件 + `.sora-live2d.json` 元数据
 * - `bot/<botId>/selected.txt`：当前挂载的模型 id；`mouth-mode.txt`：口型档位（rms / vowel）
 */
class Live2DModelStore(private val rootDir: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun vendorDir(): File = File(rootDir, "vendor")

    /** WebView 胶水页的 baseURL 根（files/live2d/）。 */
    fun baseDir(): File = rootDir

    fun modelDir(botId: String, modelId: String): File = File(botDir(botId), modelId)

    /** 供 WebView 使用的相对路径（相对 files/live2d/ 根目录）。 */
    fun modelEntryRelativePath(botId: String, modelId: String): String? {
        val meta = readMeta(botId, modelId) ?: return null
        return "${relativeBotDir(botId)}/$modelId/${meta.modelJson}"
    }

    suspend fun list(botId: String): List<Live2DModelInfo> = withContext(Dispatchers.IO) {
        val dir = botDir(botId)
        dir.listFiles()
            .orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { readMeta(botId, it.name) }
            .sortedByDescending { it.importedAt }
    }

    suspend fun selected(botId: String): String? = withContext(Dispatchers.IO) {
        val file = File(botDir(botId), SELECTED_FILE)
        if (!file.isFile) return@withContext null
        runCatching { file.readText(Charsets.UTF_8).trim() }.getOrNull()
            ?.takeIf { it.isNotEmpty() && modelDir(botId, it).isDirectory }
    }

    suspend fun select(botId: String, modelId: String?): Unit = withContext(Dispatchers.IO) {
        val file = File(botDir(botId), SELECTED_FILE)
        if (modelId == null) {
            if (file.exists()) file.delete()
        } else {
            require(modelDir(botId, modelId).isDirectory) { "model not found: $modelId" }
            AtomicFileIo.writeTextAtomicallySync(file, modelId)
        }
    }

    suspend fun mouthMode(botId: String): String = withContext(Dispatchers.IO) {
        val file = File(botDir(botId), MOUTH_MODE_FILE)
        val value = if (file.isFile) runCatching { file.readText(Charsets.UTF_8).trim() }.getOrNull() else null
        if (value == MOUTH_MODE_VOWEL) MOUTH_MODE_VOWEL else MOUTH_MODE_RMS
    }

    suspend fun setMouthMode(botId: String, mode: String): Unit = withContext(Dispatchers.IO) {
        val value = if (mode == MOUTH_MODE_VOWEL) MOUTH_MODE_VOWEL else MOUTH_MODE_RMS
        AtomicFileIo.writeTextAtomicallySync(File(botDir(botId), MOUTH_MODE_FILE), value)
    }

    /** 导入模型 zip；返回落盘后的模型信息。失败抛出 [Live2DImportException]。 */
    suspend fun importModel(botId: String, bytes: ByteArray): Live2DModelInfo = withContext(Dispatchers.IO) {
        val staging = File(rootDir, "tmp/${UUID.randomUUID()}")
        try {
            unzipInto(bytes, staging)
            val modelFiles = staging.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".model3.json", ignoreCase = true) }
                .toList()
            if (modelFiles.isEmpty()) {
                throw Live2DImportException("model_entry_missing", "压缩包内未找到 .model3.json")
            }
            if (modelFiles.size > 1) {
                throw Live2DImportException(
                    "model_entry_ambiguous",
                    "压缩包内存在 ${modelFiles.size} 个 .model3.json，请按单个模型打包",
                )
            }
            val modelJsonFile = modelFiles.single()
            val modelRoot = modelJsonFile.parentFile
                ?: throw Live2DImportException("model_entry_invalid", "无法定位模型目录")
            val meta = parseModelMeta(modelJsonFile, modelRoot)
            val modelId = uniqueModelId(botId, meta.slug)
            val target = modelDir(botId, modelId)
            target.parentFile?.mkdirs()
            if (!modelRoot.renameTo(target)) {
                modelRoot.copyRecursively(target, overwrite = true)
            }
            writeMeta(
                botId,
                modelId,
                Live2DModelInfo(
                    id = modelId,
                    name = meta.name,
                    modelJson = modelJsonFile.relativeTo(modelRoot).invariantSeparatorsPath,
                    importedAt = System.currentTimeMillis(),
                ),
            )
            readMeta(botId, modelId) ?: throw Live2DImportException("model_write_failed", "模型元数据写入失败")
        } finally {
            runCatching { staging.deleteRecursively() }
            runCatching {
                val tmp = File(rootDir, "tmp")
                if (tmp.listFiles()?.isEmpty() == true) tmp.delete()
            }
        }
    }

    suspend fun deleteModel(botId: String, modelId: String): Unit = withContext(Dispatchers.IO) {
        modelDir(botId, modelId).deleteRecursively()
        if (selected(botId) == modelId) select(botId, null)
    }

    suspend fun vendorStatus(): Live2DVendorStatus = withContext(Dispatchers.IO) {
        Live2DVendorStatus(
            installed = VENDOR_FILES.filterTo(mutableSetOf()) { File(vendorDir(), it).isFile },
        )
    }

    /** 导入渲染库 zip：按文件名（basename）收录已知三个文件，其余条目忽略。 */
    suspend fun importVendor(bytes: ByteArray): Live2DVendorStatus = withContext(Dispatchers.IO) {
        val staging = File(rootDir, "tmp/${UUID.randomUUID()}")
        try {
            unzipInto(bytes, staging)
            val matched = staging.walkTopDown()
                .filter { it.isFile && it.name in VENDOR_FILES }
                .toList()
            if (matched.isEmpty()) {
                throw Live2DImportException(
                    "vendor_missing",
                    "压缩包内未找到 ${VENDOR_FILES.joinToString(" / ")}",
                )
            }
            vendorDir().mkdirs()
            matched.forEach { file ->
                file.copyTo(File(vendorDir(), file.name), overwrite = true)
            }
            vendorStatus()
        } finally {
            runCatching { staging.deleteRecursively() }
        }
    }

    // ── 内部 ─────────────────────────────────────────────────────────

    private fun botDir(botId: String): File = File(rootDir, relativeBotDir(botId))

    private fun relativeBotDir(botId: String): String = "bot/${safeSegment(botId)}"

    private fun safeSegment(raw: String): String {
        val safe = raw.trim()
            .map { char -> if (char.isLetterOrDigit() || char == '-' || char == '_') char else '-' }
            .joinToString("")
            .trim('-')
        return safe.ifEmpty { "bot" }
    }

    private fun uniqueModelId(botId: String, slug: String): String {
        val dir = botDir(botId)
        var candidate = slug
        var index = 2
        while (File(dir, candidate).exists()) {
            candidate = "$slug-$index"
            index += 1
        }
        return candidate
    }

    private fun readMeta(botId: String, modelId: String): Live2DModelInfo? {
        val dir = modelDir(botId, modelId)
        val metaFile = File(dir, META_FILE)
        if (!metaFile.isFile) return null
        return runCatching {
            val root = json.parseToJsonElement(metaFile.readText(Charsets.UTF_8)).jsonObject
            Live2DModelInfo(
                id = modelId,
                name = root.text("name")?.trim()?.takeIf { it.isNotEmpty() } ?: modelId,
                modelJson = root.text("modelJson")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@runCatching null,
                importedAt = root.text("importedAt")?.toLongOrNull() ?: 0L,
            )
        }.getOrNull()
    }

    private fun writeMeta(botId: String, modelId: String, info: Live2DModelInfo) {
        val payload = buildJsonObject {
            put("name", info.name)
            put("modelJson", info.modelJson)
            put("importedAt", info.importedAt)
        }
        AtomicFileIo.writeBytesAtomicallySync(
            File(modelDir(botId, modelId), META_FILE),
            payload.toString().toByteArray(Charsets.UTF_8),
        )
    }

    private data class ModelMeta(val name: String, val slug: String)

    /** 读取 model3.json：Name 作展示名；Moc / Textures 必须在包内存在。 */
    private fun parseModelMeta(modelJsonFile: File, modelRoot: File): ModelMeta {
        val root = runCatching {
            json.parseToJsonElement(modelJsonFile.readText(Charsets.UTF_8)).jsonObject
        }.getOrElse { error ->
            throw Live2DImportException("model_json_invalid", "model3.json 解析失败：${error.message}", error)
        }
        val references = root["FileReferences"] as? JsonObject
            ?: throw Live2DImportException("model_json_invalid", "model3.json 缺少 FileReferences")
        val moc = references.text("Moc")?.trim().orEmpty()
        if (moc.isEmpty()) {
            throw Live2DImportException("model_json_invalid", "model3.json 缺少 FileReferences.Moc")
        }
        val missing = mutableListOf<String>()
        if (!File(modelRoot, moc).isFile) missing += moc
        (references["Textures"] as? JsonArray).orEmpty().forEach { element ->
            val texture = (element as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (texture.isNotEmpty() && !File(modelRoot, texture).isFile) missing += texture
        }
        if (missing.isNotEmpty()) {
            throw Live2DImportException(
                "model_asset_missing",
                "模型引用文件缺失：${missing.joinToString(", ").take(120)}",
            )
        }
        val name = root.text("Name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: modelJsonFile.nameWithoutExtension.removeSuffix(".model3")
        return ModelMeta(name = name, slug = safeSegment(name).ifEmpty { "model" })
    }

    /** 安全解包：拒绝绝对路径、目录穿越、反斜杠与冒号；限制条目数与总量。 */
    private fun unzipInto(bytes: ByteArray, target: File) {
        target.mkdirs()
        val rootPath = target.canonicalPath
        var entries = 0
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name.isEmpty()) continue
                if (name.startsWith("/") || name.contains("\\") || name.contains(':') ||
                    name.split('/').any { it == ".." }
                ) {
                    throw Live2DImportException("entry_unsafe", "zip 条目路径不安全：$name")
                }
                if (entry.isDirectory) continue
                entries += 1
                if (entries > MAX_ENTRIES) {
                    throw Live2DImportException("entry_limit", "压缩包条目数超出上限")
                }
                val out = File(target, name)
                if (!out.canonicalPath.startsWith(rootPath + File.separator)) {
                    throw Live2DImportException("entry_unsafe", "zip 条目路径越界：$name")
                }
                out.parentFile?.mkdirs()
                val buffer = ByteArray(8 * 1024)
                out.outputStream().use { stream ->
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_TOTAL_BYTES) {
                            throw Live2DImportException("entry_limit", "压缩包总大小超出上限")
                        }
                        stream.write(buffer, 0, read)
                    }
                }
            }
        }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    companion object {
        /** 根目录名（相对 filesDir），与 RuntimeGraph / 路由共用以保持一致。 */
        const val DIR = "live2d"
        const val MOUTH_MODE_RMS = "rms"
        const val MOUTH_MODE_VOWEL = "vowel"

        val VENDOR_FILES = listOf(
            "pixi.min.js",
            "pixi-live2d-display.min.js",
            "live2dcubismcore.js",
        )

        private const val META_FILE = ".sora-live2d.json"
        private const val SELECTED_FILE = "selected.txt"
        private const val MOUTH_MODE_FILE = "mouth-mode.txt"
        private const val MAX_ENTRIES = 4_096
        private const val MAX_TOTAL_BYTES = 256L * 1024 * 1024
    }
}
