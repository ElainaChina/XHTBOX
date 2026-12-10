package io.github.sadami3066.sora.runtime

import io.github.sadami3066.sora.sdk.ai.RequestAbortedException
import io.github.sadami3066.sora.sdk.coding.tools.CodingTool
import io.github.sadami3066.sora.sdk.coding.tools.textResult
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val MAX_PRESENTED_ITEMS = 4

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif")
private val HTML_EXTENSIONS = setOf("html", "htm")
private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "webm", "mkv", "m4v", "3gp")

private val presentParameters: JsonObject = buildJsonObject {
    put("type", "object")
    putJsonObject("properties") {
        putJsonObject("items") {
            put("type", "array")
            put("minItems", 1)
            put("maxItems", MAX_PRESENTED_ITEMS)
            put("description", "One to four finished works to deliver to the user")
            putJsonObject("items") {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("type") {
                        put("type", "string")
                        putJsonArray("enum") {
                            add(JsonPrimitive("file"))
                            add(JsonPrimitive("image"))
                            add(JsonPrimitive("video"))
                            add(JsonPrimitive("html"))
                            add(JsonPrimitive("card"))
                        }
                        put(
                            "description",
                            "file: any generated file; image: picture shown inline; video: clip shown with a cover and player; html: web page shown inline; card: a card produced by a tool, shown when it adds value",
                        )
                    }
                    putJsonObject("path") {
                        put("type", "string")
                        put(
                            "description",
                            "For file, image, video and html: explicit absolute filesystem path",
                        )
                    }
                    putJsonObject("id") {
                        put("type", "string")
                        put(
                            "description",
                            "For card: the card id shown in a tool result",
                        )
                    }
                    putJsonObject("title") {
                        put("type", "string")
                        put("description", "Optional display title")
                    }
                }
                putJsonArray("required") { add(JsonPrimitive("type")) }
            }
        }
    }
    put("required", buildJsonArray { add(JsonPrimitive("items")) })
}

fun presentTool(
    cardExists: ((String) -> Boolean)? = null,
    artifactResolver: (suspend (String) -> File?)? = null,
    session: () -> BoundSession?,
): CodingTool = CodingTool(
    name = "present",
    description = "Deliver finished work to the user: files, images, videos, web pages, or a card produced by a tool. Use type=card with the id shown in a tool result when showing that card helps the answer; skip cards that add nothing to the text.",
    parameters = presentParameters,
    label = "present",
    promptSnippet = "Deliver finished work to the user: files, images, pages, or cards from tool results",
    execute = { _, args, signal, _ ->
        signal?.throwIfAborted()
        val bound = session()
        if (bound == null) {
            textResult("Session is not bound", isError = true)
        } else {
            try {
                val items = parsePresentedItems(args, File(bound.cwd), cardExists, artifactResolver)
                textResult(presentedItemsJson(items).toString())
            } catch (error: RequestAbortedException) {
                throw error
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                textResult(error.message ?: "invalid present arguments", isError = true)
            }
        }
    },
)

private suspend fun parsePresentedItems(
    args: JsonObject,
    cwd: File,
    cardExists: ((String) -> Boolean)?,
    artifactResolver: (suspend (String) -> File?)?,
): List<JsonObject> {
    val items = args["items"] as? JsonArray
        ?: throw IllegalArgumentException("items must be an array")
    if (items.size !in 1..MAX_PRESENTED_ITEMS) {
        throw IllegalArgumentException("items needs 1..$MAX_PRESENTED_ITEMS entries")
    }
    return items.mapIndexed { index, element ->
        normalizeItem(index, element, cwd, cardExists, artifactResolver)
    }
}

private suspend fun normalizeItem(
    index: Int,
    element: JsonElement,
    cwd: File,
    cardExists: ((String) -> Boolean)?,
    artifactResolver: (suspend (String) -> File?)?,
): JsonObject {
    val item = element as? JsonObject
        ?: throw IllegalArgumentException("items[$index] must be an object")
    val type = item.argumentString("type")?.lowercase(Locale.US)
        ?: throw IllegalArgumentException("items[$index].type is required")
    val title = item.argumentString("title")
    return when (type) {
        "file" -> fileItem(index, item, cwd, title, PresentKind.FILE, artifactResolver)
        "image" -> fileItem(index, item, cwd, title, PresentKind.IMAGE, artifactResolver)
        "video" -> fileItem(index, item, cwd, title, PresentKind.VIDEO, artifactResolver)
        "html" -> fileItem(index, item, cwd, title, PresentKind.HTML, artifactResolver)
        "card" -> cardItem(index, item, cardExists)
        else -> throw IllegalArgumentException(
            "items[$index].type must be one of file, image, video, html, card",
        )
    }
}

private fun cardItem(index: Int, item: JsonObject, cardExists: ((String) -> Boolean)?): JsonObject {
    val id = item.argumentString("id")
        ?: throw IllegalArgumentException("items[$index].id is required for card")
    if (cardExists != null && !cardExists(id)) {
        throw IllegalArgumentException(
            "card not found in this session: $id (use a tool call id from a completed tool result)",
        )
    }
    return buildJsonObject {
        put("type", "card")
        put("id", id)
        item.argumentString("title")?.let { put("title", it) }
    }
}

private enum class PresentKind(val json: String) {
    FILE("file"),
    IMAGE("image"),
    VIDEO("video"),
    HTML("html"),
}

private suspend fun fileItem(
    index: Int,
    item: JsonObject,
    cwd: File,
    title: String?,
    kind: PresentKind,
    artifactResolver: (suspend (String) -> File?)?,
): JsonObject {
    val rawPath = item.argumentString("path")
        ?: throw IllegalArgumentException("items[$index].path is required")
    val file = if (rawPath.startsWith(SuperRuntime.WORKER_ARTIFACT_SCHEME)) {
        artifactResolver?.invoke(rawPath)
            ?: throw IllegalArgumentException("artifact not found: $rawPath")
    } else {
        artifactResolver?.invoke(rawPath) ?: resolvePresentedFile(rawPath, cwd)
    }
    if (kind != PresentKind.FILE) {
        val extension = file.extension.lowercase(Locale.US)
        if (kind == PresentKind.IMAGE && extension !in IMAGE_EXTENSIONS) {
            throw IllegalArgumentException("items[$index].path is not an image: $rawPath")
        }
        if (kind == PresentKind.VIDEO && extension !in VIDEO_EXTENSIONS) {
            throw IllegalArgumentException("items[$index].path is not a video: $rawPath")
        }
        if (kind == PresentKind.HTML && extension !in HTML_EXTENSIONS) {
            throw IllegalArgumentException("items[$index].path is not an html page: $rawPath")
        }
        if (!file.exists()) {
            throw IllegalArgumentException("items[$index].path does not exist: $rawPath")
        }
    }
    if (!file.exists()) throw IllegalArgumentException("path does not exist: $rawPath")
    if (!file.canRead()) throw IllegalArgumentException("path is not readable: $rawPath")
    if (!file.isFile) {
        throw IllegalArgumentException("items[$index].path is a directory: $rawPath")
    }
    return buildJsonObject {
        put("type", kind.json)
        put("path", file.absolutePath)
        put("name", file.name.ifBlank { rawPath.substringAfterLast('/') })
        put("mime", mimeOf(file.name))
        title?.let { put("title", it) }
    }
}

private fun resolvePresentedFile(rawPath: String, cwd: File): File {
    return File(requireAbsolutePath(rawPath))
}

private fun presentedItemsJson(items: List<JsonObject>): JsonObject = buildJsonObject {
    putJsonArray("items") {
        items.forEach { item -> add(item) }
    }
}

private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "bmp" -> "image/bmp"
    "heic" -> "image/heic"
    "heif" -> "image/heif"
    "avif" -> "image/avif"
    "txt", "log" -> "text/plain"
    "md", "markdown" -> "text/markdown"
    "json" -> "application/json"
    "xml" -> "application/xml"
    "yaml", "yml" -> "application/x-yaml"
    "toml" -> "application/toml"
    "csv" -> "text/csv"
    "html", "htm" -> "text/html"
    "css" -> "text/css"
    "js" -> "application/javascript"
    "pdf" -> "application/pdf"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "mp4" -> "video/mp4"
    "mov" -> "video/quicktime"
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "m4v" -> "video/x-m4v"
    "3gp" -> "video/3gpp"
    "mp3" -> "audio/mpeg"
    else -> "application/octet-stream"
}

private fun JsonObject.argumentString(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
