package io.github.sadami3066.sora.localmodel

import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogEvent
import io.github.sadami3066.sora.data.log.Telemetry
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** 三源下载 + 断点续传 + 完整性校验。 */
class ModelDownloader(
    private val rootDir: File,
    private val client: OkHttpClient = OkHttpClient.Builder().build(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    enum class Phase { IDLE, RUNNING, VERIFYING, DONE, FAILED, CANCELLED }

    data class Progress(
        val modelId: String,
        val phase: Phase = Phase.IDLE,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val sourceLabel: String? = null,
        val message: String? = null,
    ) {
        val percent: Int
            get() = if (totalBytes <= 0) 0 else ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
    }

    @Serializable
    private data class PartialMeta(
        val sizeBytes: Long,
        val sha256: String,
        val sourceId: String,
        val downloadedBytes: Long,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val jobs = ConcurrentHashMap<String, Job>()
    private val _progress = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val progress: StateFlow<Map<String, Progress>> = _progress.asStateFlow()

    fun progressFor(modelId: String): Progress =
        _progress.value[modelId] ?: Progress(modelId)

    fun isDownloading(modelId: String): Boolean = jobs[modelId]?.isActive == true

    /** 开始下载（幂等：同一模型重复调用不会并行）。 */
    fun start(spec: ModelCatalog.Spec) {
        if (isDownloading(spec.id)) return
        Telemetry.track(
            Telemetry.Event.MODEL_DOWNLOAD_START,
            mapOf("模型" to spec.displayName, "大小MB" to (spec.sizeBytes / 1024 / 1024).toString()),
        )
        jobs[spec.id] = scope.launch {
            try {
                runDownload(spec)
            } catch (cancel: CancellationException) {
                update(spec.id) { it.copy(phase = Phase.CANCELLED, message = "已取消") }
                Telemetry.track(Telemetry.Event.MODEL_DOWNLOAD_CANCEL, mapOf("模型" to spec.displayName))
                throw cancel
            } catch (error: Exception) {
                update(spec.id) {
                    it.copy(phase = Phase.FAILED, message = error.message ?: "下载失败")
                }
                Telemetry.track(
                    Telemetry.Event.MODEL_DOWNLOAD_FAIL,
                    mapOf("模型" to spec.displayName, "原因" to (error.message ?: error.javaClass.simpleName)),
                )
            } finally {
                jobs.remove(spec.id)
            }
        }
    }

    fun cancel(modelId: String) {
        // 任务可能尚未真正开跑：先落状态，保证 UI 立刻看到“已取消”。
        val running = jobs[modelId]?.isActive == true
        if (running) {
            update(modelId) { it.copy(phase = Phase.CANCELLED, message = "已取消") }
        }
        jobs[modelId]?.cancel()
    }

    private suspend fun runDownload(spec: ModelCatalog.Spec) {
        update(spec.id) {
            Progress(spec.id, Phase.RUNNING, 0, spec.sizeBytes, message = "准备下载")
        }
        var lastError = "没有可用下载源"
        for (source in spec.sources) {
            currentCoroutineContext().ensureActive()
            update(spec.id) {
                it.copy(sourceLabel = source.label, totalBytes = source.sizeBytes, message = null)
            }
            val result = trySource(spec, source)
            if (result == null) {
                update(spec.id) {
                    it.copy(phase = Phase.VERIFYING, message = "校验文件完整性")
                }
                currentCoroutineContext().ensureActive()
                val verified = verify(spec, source)
                currentCoroutineContext().ensureActive()
                if (verified != null) {
                    lastError = verified
                    AppLog.warn(
                        LogEvent.Module.NET,
                        "XHT-NET-0301",
                        "模型校验失败：${spec.displayName}",
                        mapOf("源" to source.label, "原因" to verified),
                    )
                    File(modelDir(spec), spec.fileName + ".part").delete()
                    continue
                }
                val part = partFile(spec)
                val target = modelFile(spec)
                target.parentFile?.mkdirs()
                if (!part.renameTo(target)) {
                    lastError = "无法写入模型文件"
                    continue
                }
                metaFile(spec).delete()
                update(spec.id) {
                    it.copy(
                        phase = Phase.DONE,
                        downloadedBytes = spec.sizeBytes,
                        totalBytes = spec.sizeBytes,
                        message = null,
                    )
                }
                Telemetry.track(
                    Telemetry.Event.MODEL_DOWNLOAD_DONE,
                    mapOf("模型" to spec.displayName, "源" to source.label),
                )
                AppLog.info(
                    LogEvent.Module.ENG,
                    "XHT-ENG-0105",
                    "模型下载完成：${spec.displayName}",
                    mapOf("源" to source.label, "文件" to target.name),
                )
                return
            }
            lastError = result
            AppLog.warn(
                LogEvent.Module.NET,
                "XHT-NET-0302",
                "模型下载源不可用，尝试下一个源",
                mapOf("模型" to spec.displayName, "源" to source.label, "原因" to result),
            )
        }
        update(spec.id) { it.copy(phase = Phase.FAILED, message = lastError) }
        Telemetry.track(
            Telemetry.Event.MODEL_DOWNLOAD_FAIL,
            mapOf("模型" to spec.displayName, "原因" to lastError),
        )
    }

    /** 尝试一个源。成功返回 null；失败返回错误描述（保留 .part 供下次续传）。 */
    private suspend fun trySource(spec: ModelCatalog.Spec, source: ModelCatalog.Source): String? {
        val dir = modelDir(spec).apply { mkdirs() }
        val part = File(dir, spec.fileName + ".part")
        var offset = resumableOffset(spec, source, part)
        if (offset == source.sizeBytes) return null

        var restartAllowed = true
        while (true) {
            currentCoroutineContext().ensureActive()
            val builder = Request.Builder().url(source.url)
                .header("User-Agent", "XHTBOX-Android/${io.github.sadami3066.sora.BuildConfig.VERSION_NAME}")
            if (offset > 0) builder.header("Range", "bytes=$offset-")
            val request = builder.build()
            try {
                client.newCall(request).execute().use { response ->
                    if (response.code == 416 && offset > 0) {
                        if (part.length() == source.sizeBytes) return null
                        part.delete()
                        offset = 0
                        if (restartAllowed) {
                            restartAllowed = false
                            return trySource(spec, source)
                        }
                        return "服务器拒绝续传范围"
                    }
                    if (!response.isSuccessful) {
                        return "HTTP ${response.code}"
                    }
                    val body = response.body
                    val responseOffset = if (response.code == 206) offset else 0L
                    if (response.code == 200 && offset > 0) {
                        // 服务端忽略 Range：清空重下，避免拼接错位。
                        part.delete()
                    }
                    FileOutputStream(part, responseOffset > 0).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(BUFFER_BYTES)
                            var downloaded = responseOffset
                            var lastUpdate = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastUpdate >= PROGRESS_INTERVAL_MS) {
                                    lastUpdate = now
                                    update(spec.id) {
                                        it.copy(
                                            phase = Phase.RUNNING,
                                            downloadedBytes = downloaded,
                                            totalBytes = source.sizeBytes,
                                        )
                                    }
                                }
                            }
                            output.flush()
                            writeMeta(spec, source, downloaded)
                            update(spec.id) {
                                it.copy(downloadedBytes = downloaded, totalBytes = source.sizeBytes)
                            }
                            if (downloaded < source.sizeBytes) {
                                return "下载不完整（$downloaded/${source.sizeBytes}）"
                            }
                        }
                    }
                    return null
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: IOException) {
                writeMeta(spec, source, part.length())
                return error.message ?: "网络中断"
            }
        }
    }

    /** 仅当 .part 存在且 meta 与当前源的内容标识一致时才续传。 */
    private fun resumableOffset(
        spec: ModelCatalog.Spec,
        source: ModelCatalog.Source,
        part: File,
    ): Long {
        val meta = readMeta(spec)
        // 远程检索来的模型可能拿不到 SHA-256：此时只按体积与 .part 续传，下载完仍校验 GGUF 魔数。
        val shaCompatible = meta != null &&
            (meta.sha256.isBlank() || source.sha256.isBlank() || meta.sha256.equals(source.sha256, ignoreCase = true))
        val valid = meta != null &&
            meta.sizeBytes == source.sizeBytes &&
            shaCompatible &&
            part.isFile
        if (!valid) {
            part.delete()
            metaFile(spec).delete()
            writeMeta(spec, source, 0)
            return 0
        }
        return part.length().coerceAtMost(source.sizeBytes)
    }

    private fun verify(spec: ModelCatalog.Spec, source: ModelCatalog.Source): String? {
        val part = partFile(spec)
        if (!part.isFile) return "下载文件不存在"
        if (part.length() != source.sizeBytes) return "文件大小不符（${part.length()}/${source.sizeBytes}）"
        val digest = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (source.sha256.isNotBlank() && !actual.equals(source.sha256, ignoreCase = true)) {
            return "SHA-256 校验失败"
        }
        val magic = ByteArray(4)
        part.inputStream().use { it.read(magic) }
        if (String(magic, Charsets.US_ASCII) != "GGUF") return "不是有效的 GGUF 模型"
        return null
    }

    private fun modelDir(spec: ModelCatalog.Spec): File = File(rootDir, spec.id)

    private fun modelFile(spec: ModelCatalog.Spec): File = File(modelDir(spec), spec.fileName)

    private fun partFile(spec: ModelCatalog.Spec): File = File(modelDir(spec), spec.fileName + ".part")

    private fun metaFile(spec: ModelCatalog.Spec): File = File(modelDir(spec), spec.fileName + ".part.meta")

    private fun readMeta(spec: ModelCatalog.Spec): PartialMeta? = runCatching {
        json.decodeFromString<PartialMeta>(metaFile(spec).readText())
    }.getOrNull()

    private fun writeMeta(spec: ModelCatalog.Spec, source: ModelCatalog.Source, downloaded: Long) {
        runCatching {
            metaFile(spec).writeText(
                json.encodeToString(
                    PartialMeta.serializer(),
                    PartialMeta(source.sizeBytes, source.sha256, source.id, downloaded),
                ),
            )
        }
    }

    private fun update(modelId: String, transform: (Progress) -> Progress) {
        _progress.update { current ->
            val existing = current[modelId] ?: Progress(modelId)
            current + (modelId to transform(existing))
        }
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
        const val PROGRESS_INTERVAL_MS = 250L
    }
}
