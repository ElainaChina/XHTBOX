package io.github.sadami3066.sora.localmodel

import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 远程 GGUF 实时检索：HuggingFace（经 hf-mirror / huggingface.co 自动回退）与 ModelScope。
 *
 * 只接受 llama.cpp 可直接加载的 GGUF 仓库；MNN / LiteRT / MLX / ONNX / GPTQ / AWQ 一律过滤。
 * 解析逻辑全部是纯函数，网络层只负责取 JSON，便于单测。
 */
class GgufRemoteSearch(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {

    enum class Site { HF, MS }

    data class Hit(
        val id: String,
        val site: Site,
        val downloads: Long = 0L,
        val likes: Long = 0L,
        val updated: String = "",
        val gated: Boolean = false,
        val parameterCount: Long = 0L,
        val architecture: String? = null,
        val gatedByLicense: Boolean = false,
    ) {
        /** 用于列表的内存档位估算。 */
        val estimatedBytes: Long get() = ModelFit.estimateQ4Bytes(parameterCount)
    }

    data class FileOption(
        val path: String,
        val sizeBytes: Long,
        val sha256: String,
        val quant: String?,
        val splitParts: Int = 1,
    ) {
        val name: String get() = path.substringAfterLast('/')
    }

    data class SearchResult(
        val hits: List<Hit>,
        val errors: List<String> = emptyList(),
    )

    suspend fun search(query: String, limit: Int = 20): SearchResult = withContext(Dispatchers.IO) {
        val keyword = query.trim()
        coroutineScope {
            val hf = async { runCatching { searchHf(keyword, limit) } }
            val ms = async { runCatching { searchModelscope(keyword, limit) } }
            val hfResult = hf.await()
            val msResult = ms.await()
            val errors = buildList {
                hfResult.exceptionOrNull()?.let { add("HuggingFace：${it.shortMessage()}") }
                msResult.exceptionOrNull()?.let { add("ModelScope：${it.shortMessage()}") }
            }
            val merged = LinkedHashMap<String, Hit>()
            mergeBySite(hfResult.getOrNull().orEmpty(), msResult.getOrNull().orEmpty()).forEach { hit ->
                merged.putIfAbsent(hit.id.lowercase(Locale.US), hit)
            }
            SearchResult(merged.values.toList(), errors)
        }
    }

    /** 仓库里的 GGUF 文件 → 可下载选项（分卷合并、过滤投影文件），按体积升序。 */
    suspend fun files(hit: Hit): List<FileOption> = withContext(Dispatchers.IO) {
        val entries = when (hit.site) {
            Site.MS -> parseMsTree(getWithFallback(listOf(MS_HOST)) { "${it}/api/v1/models/${hit.id}/repo/files?Recursive=true" })
            Site.HF -> parseHfTree(getWithFallback(HF_HOSTS) { "$it/api/models/${hit.id}/tree/main?recursive=true" })
        }
        group(entries)
    }

    fun specFor(hit: Hit, file: FileOption): ModelCatalog.Spec {
        val quant = file.quant ?: hit.id.substringAfterLast('-')
        val parameters = parameterLabel(hit.parameterCount)
        val repoName = hit.id.substringAfter('/')
        val label = file.name.removeSuffix(".gguf").removeSuffix(".GGUF")
        return ModelCatalog.Spec(
            id = buildString {
                append("remote-")
                append(hit.id.replace('/', '-').replace(':', '-'))
                append('-')
                append(label)
            },
            displayName = label.ifBlank { repoName },
            family = repoName,
            parameters = parameters,
            quant = quant,
            fileName = file.name,
            sizeBytes = file.sizeBytes,
            contextLength = 8192,
            descriptionZh = "来自 ${hit.site.label()} 的 GGUF 模型，按需下载",
            descriptionEn = "GGUF model from ${hit.site.label()}, downloaded on demand",
            sources = sourcesFor(hit, file),
            parameterCount = hit.parameterCount,
            repoId = hit.id,
            architecture = hit.architecture,
            downloads = hit.downloads,
            releasedAt = hit.updated,
            featured = false,
        )
    }

    private fun sourcesFor(hit: Hit, file: FileOption): List<ModelCatalog.Source> {
        val encoded = encodePath(file.path)
        val hfUrls = listOf(
            Triple("huggingface", "HuggingFace", "https://huggingface.co/${hit.id}/resolve/main/$encoded"),
            Triple("hf-mirror", "hf-mirror", "https://hf-mirror.com/${hit.id}/resolve/main/$encoded"),
        )
        val msUrl = Triple(
            "modelscope",
            "ModelScope",
            "https://modelscope.cn/models/${hit.id}/resolve/master/$encoded",
        )
        val ordered = if (hit.site == Site.MS) {
            listOf(msUrl) + hfUrls
        } else {
            hfUrls + msUrl
        }
        return ordered.map { (id, label, url) ->
            ModelCatalog.Source(
                id = id,
                label = label,
                url = url,
                sizeBytes = file.sizeBytes,
                sha256 = file.sha256,
            )
        }
    }

    private fun searchHf(query: String, limit: Int): List<Hit> {
        val path = buildString {
            append("/api/models?")
            if (query.isNotBlank()) append("search=${encode(query)}&")
            append("filter=gguf&sort=downloads&direction=-1&limit=$limit")
            append("&expand%5B%5D=downloads&expand%5B%5D=likes&expand%5B%5D=lastModified")
            append("&expand%5B%5D=gated&expand%5B%5D=gguf&expand%5B%5D=tags")
        }
        return parseHfSearch(getWithFallback(HF_HOSTS) { it + path })
    }

    private fun searchModelscope(query: String, limit: Int): List<Hit> {
        val body = buildString {
            append("{\"PageSize\":$limit,\"PageNumber\":1,\"SortBy\":\"DownloadsCount\",\"Target\":\"\",")
            append("\"SingleCriterion\":[],")
            append("\"Criterion\":[{\"category\":\"libraries\",\"predicate\":\"contains\",\"values\":[\"gguf\"]}],")
            append("\"Name\":")
            append(JsonPrimitive(query))
            append('}')
        }
        val request = Request.Builder()
            .url("$MS_HOST/api/v1/dolphin/models")
            .put(body.toRequestBody(JSON_MEDIA))
            .build()
        return parseMsSearch(execute(request))
    }

    private fun getWithFallback(hosts: List<String>, path: (String) -> String): String {
        var last: Exception? = null
        for (host in hosts) {
            try {
                val request = Request.Builder().url(path(host)).get().build()
                return execute(request)
            } catch (error: Exception) {
                last = error
            }
        }
        throw last ?: IOException("网络错误")
    }

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) {
                throw IOException("需要登录才能访问（HTTP ${response.code}）")
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body.string()
        }
    }

    private fun Throwable.shortMessage(): String {
        val message = message?.trim().orEmpty()
        return if (message.isBlank()) javaClass.simpleName else message.take(80)
    }

    private fun Site.label(): String = when (this) {
        Site.HF -> "HuggingFace"
        Site.MS -> "ModelScope"
    }

    companion object {
        private const val MS_HOST = "https://modelscope.cn"
        private val HF_HOSTS = listOf("https://hf-mirror.com", "https://huggingface.co")
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }
        private val SPLIT = Regex("-(\\d{5})-of-(\\d{5})\\.gguf$", RegexOption.IGNORE_CASE)
        private val QUANT = Regex(
            "(?i)(i?q\\d+(?:_[a-z0-9]+)+|i?q\\d+|f16|bf16|f32|f64)",
        )
        private val PARAMS = Regex(
            "(?i)(?<![a-z0-9.])(?:e|a)?(\\d+(?:\\.\\d+)?)([bm])(?![a-z0-9])",
        )
        private val NON_GGUF = Regex(
            "(?i)(-mnn$|litert|[-_]mlx|onnx|gptq|[-_]awq|safetensors|openvino|-qnn)",
        )

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.num(key: String): Long =
            (this[key] as? JsonPrimitive)?.longOrNull
                ?: (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong()
                ?: 0L

        private fun gatedOf(value: Any?): Boolean = when (value) {
            null -> false
            is Boolean -> value
            is String -> value.isNotBlank() && !value.equals("false", ignoreCase = true)
            is JsonPrimitive -> value.booleanOrNull ?: !value.contentOrNull.isNullOrBlank()
            else -> true
        }

        fun parameterCountOf(id: String): Long {
            val match = PARAMS.find(id.substringAfter('/').replace('_', '-')) ?: return 0L
            val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
            return if (match.groupValues[2].equals("b", ignoreCase = true)) {
                (value * 1_000_000_000L).toLong()
            } else {
                (value * 1_000_000L).toLong()
            }
        }

        /** 只接受 GGUF 仓库：名字不能是其它格式的转换产物。 */
        fun looksGguf(id: String): Boolean = '/' in id && !NON_GGUF.containsMatchIn(id)

        fun parameterLabel(parameterCount: Long): String = when {
            parameterCount <= 0L -> "未知"
            parameterCount >= 1_000_000_000L -> {
                val billions = parameterCount / 1_000_000_000.0
                if (billions == billions.toLong().toDouble()) {
                    "${billions.toLong()}B"
                } else {
                    String.format(Locale.US, "%.1fB", billions)
                }
            }
            else -> String.format(Locale.US, "%.0fM", parameterCount / 1_000_000.0)
        }

        fun quantOf(fileName: String): String? =
            QUANT.find(fileName.removeSuffix(".gguf").removeSuffix(".GGUF"))?.value?.uppercase(Locale.US)

        /** 解析 HF `api/models?filter=gguf` 结果；tags 里没有 gguf 的条目跳过。 */
        fun parseHfSearch(body: String): List<Hit> {
            val array = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return emptyList()
            return array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj.str("id") ?: obj.str("modelId") ?: return@mapNotNull null
                if (!looksGguf(id)) return@mapNotNull null
                val tags = (obj["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                if (tags != null && "gguf" !in tags.map { it.lowercase(Locale.US) }) return@mapNotNull null
                val gguf = obj["gguf"] as? JsonObject
                Hit(
                    id = id,
                    site = Site.HF,
                    downloads = obj.num("downloads"),
                    likes = obj.num("likes"),
                    updated = date(obj.str("lastModified")),
                    gated = gatedOf(obj["gated"]),
                    parameterCount = parameterCountOf(id),
                    architecture = gguf?.str("architecture"),
                )
            }
        }

        /** 解析 ModelScope dolphin 检索结果；只保留 libraries 含 gguf 的仓库。 */
        fun parseMsSearch(body: String): List<Hit> {
            val models = runCatching {
                json.parseToJsonElement(body).jsonObject["Data"]
                    ?.jsonObject?.get("Model")
                    ?.jsonObject?.get("Models") as? JsonArray
            }.getOrNull() ?: return emptyList()
            return models.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val path = obj.str("Path") ?: return@mapNotNull null
                val name = obj.str("Name") ?: return@mapNotNull null
                val id = "$path/$name"
                if (!looksGguf(id)) return@mapNotNull null
                val libraries = (obj["Libraries"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.US) }
                if (libraries != null && "gguf" !in libraries) return@mapNotNull null
                val epoch = obj.num("LastUpdatedTime")
                Hit(
                    id = id,
                    site = Site.MS,
                    downloads = obj.num("Downloads"),
                    likes = obj.num("Stars"),
                    updated = if (epoch > 0) java.time.Instant.ofEpochSecond(epoch).toString().take(10) else "",
                    gated = obj.num("ApprovalMode") != 0L ||
                        (obj["IsAccessible"] != null && obj.num("IsAccessible") == 0L),
                    parameterCount = parameterCountOf(name),
                )
            }
        }

        /** HF tree → (路径, 体积, sha256)。LFS oid 就是文件 SHA-256。 */
        fun parseHfTree(body: String): List<Triple<String, Long, String>> {
            val array = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return emptyList()
            return array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                if (obj.str("type") != "file") return@mapNotNull null
                val path = obj.str("path") ?: return@mapNotNull null
                val lfs = obj["lfs"] as? JsonObject
                val size = lfs?.num("size")?.takeIf { it > 0 } ?: obj.num("size")
                Triple(path, size, lfs?.str("oid").orEmpty())
            }
        }

        /** ModelScope repo/files → (路径, 体积, sha256)；魔搭不暴露 sha256。 */
        fun parseMsTree(body: String): List<Triple<String, Long, String>> {
            val files = runCatching {
                json.parseToJsonElement(body).jsonObject["Data"]
                    ?.jsonObject?.get("Files") as? JsonArray
            }.getOrNull() ?: return emptyList()
            return files.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                if (obj.str("Type") != "blob") return@mapNotNull null
                val path = obj.str("Path") ?: return@mapNotNull null
                Triple(path, obj.num("Size"), "")
            }
        }

        /**
         * GGUF 文件清单 → 下载选项：过滤 mmproj 投影文件，分卷合成一项，按体积升序。
         * 同名分卷只保留完整的一组；返回的 path 是第一卷（llama.cpp 实际打开的入口）。
         */
        fun group(entries: List<Triple<String, Long, String>>): List<FileOption> {
            val gguf = entries.filter {
                it.first.endsWith(".gguf", ignoreCase = true) && !isProjector(it.first)
            }
            val (splits, singles) = gguf.partition { SPLIT.containsMatchIn(it.first) }
            val splitGroups = splits.groupBy { entry ->
                val match = SPLIT.find(entry.first)
                if (match == null) entry.first else entry.first.replaceRange(match.range, "") + "#" + match.groupValues[2]
            }.values.mapNotNull { parts ->
                val sorted = parts.sortedBy { SPLIT.find(it.first)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
                val expected = SPLIT.find(sorted.first().first)?.groupValues?.get(2)?.toIntOrNull() ?: 0
                if (sorted.size != expected) return@mapNotNull null
                val main = sorted.first()
                FileOption(
                    path = main.first,
                    sizeBytes = sorted.sumOf { it.second },
                    sha256 = main.third,
                    quant = quantOf(main.first),
                    splitParts = sorted.size,
                )
            }
            val singleOptions = singles.map { (path, size, sha) ->
                FileOption(path, size, sha, quantOf(path))
            }
            return (singleOptions + splitGroups).sortedBy { it.sizeBytes }
        }

        /** mmproj / 视觉投影文件：不是独立模型，不放进下载选项。 */
        fun isProjector(path: String): Boolean =
            path.substringAfterLast('/').contains("mmproj", ignoreCase = true)

        private fun date(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return if (Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(raw)) raw.take(10) else raw
        }

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

        /** 路径逐段编码，保留 `/`（HF / 魔搭的 resolve 路径）。 */
        fun encodePath(path: String): String = path.split('/').joinToString("/") { encode(it) }

        /** 两个站点的结果交替合并，避免同站点霸屏；热门排序仍按下载量。 */
        fun mergeBySite(hf: List<Hit>, ms: List<Hit>): List<Hit> {
            val sortedHf = hf.sortedByDescending { it.downloads }
            val sortedMs = ms.sortedByDescending { it.downloads }
            return buildList {
                for (index in 0 until maxOf(sortedHf.size, sortedMs.size)) {
                    sortedHf.getOrNull(index)?.let(::add)
                    sortedMs.getOrNull(index)?.let(::add)
                }
            }
        }
    }
}
