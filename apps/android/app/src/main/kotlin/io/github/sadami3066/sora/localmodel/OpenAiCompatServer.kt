package io.github.sadami3066.sora.localmodel

import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogEvent
import io.github.sadami3066.sora.data.log.Telemetry
import java.io.BufferedInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject

/**
 * 内嵌 OpenAI 兼容服务：仅绑定 127.0.0.1，供本机插件/脚本调用。
 *
 * 支持：
 *  - `GET /health`
 *  - `GET /v1/models`
 *  - `POST /v1/chat/completions`（`stream=true` 走 SSE）
 */
class OpenAiCompatServer(
    private val engine: LlamaEngineLite,
    private val modelId: () -> String,
    private val authToken: String? = null,
) {

    private val running = AtomicBoolean(false)
    private val executor = Executors.newFixedThreadPool(4) { runnable ->
        Thread(runnable, "local-openai").apply { isDaemon = true }
    }

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile var boundPort: Int = 0
        private set

    val isRunning: Boolean get() = running.get()

    fun start(port: Int = DEFAULT_PORT) {
        if (!running.compareAndSet(false, true)) return
        try {
            val socket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            boundPort = socket.localPort
            executor.execute { acceptLoop(socket) }
            Telemetry.track(Telemetry.Event.SERVER_START, mapOf("端口" to boundPort.toString()))
        } catch (error: Exception) {
            running.set(false)
            throw error
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundPort = 0
        Telemetry.track(Telemetry.Event.SERVER_STOP)
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running.get() && !socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: SocketException) {
                break
            } catch (_: IOException) {
                continue
            }
            runCatching { executor.execute { handleClient(client) } }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val request = try {
                readRequest(input) ?: return
            } catch (_: Exception) {
                return
            }
            val output = client.getOutputStream()
            try {
                route(request, output)
            } catch (error: Exception) {
                runCatching { writeJsonError(output, 500, error.message ?: "internal error") }
            }
        }
    }

    private fun route(request: HttpRequest, output: OutputStream) {
        val path = request.path.substringBefore('?')
        if (request.method == "OPTIONS") {
            writeEmpty(output, 204)
            return
        }
        if (authToken != null && request.header("authorization") != "Bearer $authToken") {
            writeJsonError(output, 401, "invalid api key")
            return
        }
        when {
            request.method == "GET" && path == "/health" -> {
                val body = buildJsonObject {
                    put("status", "ok")
                    put("model", modelId())
                    put("backend", (engine.state.value as? LlamaEngineLite.State.Ready)?.backend ?: "unloaded")
                }.toString()
                writeJson(output, 200, body)
            }

            request.method == "GET" && path == "/v1/models" -> {
                val created = System.currentTimeMillis() / 1000
                val body = buildJsonObject {
                    put("object", "list")
                    put(
                        "data",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("id", modelId())
                                    put("object", "model")
                                    put("created", created)
                                    put("owned_by", "xhtbox-local")
                                },
                            )
                        },
                    )
                }.toString()
                writeJson(output, 200, body)
            }

            request.method == "POST" && path == "/v1/chat/completions" -> {
                val payload = parseRequest(request.body)
                if (payload == null) {
                    AppLog.warn(
                        LogEvent.Module.SYS,
                        "XHT-SYS-0505",
                        "对话请求体解析失败，已拒绝",
                        mapOf("头部" to request.body.take(200)),
                    )
                    writeJsonError(output, 400, "invalid JSON body")
                    return
                }
                if (payload.messages.isEmpty()) {
                    writeJsonError(output, 400, "messages is required")
                    return
                }
                // P0 崩溃修复：超长 agent 负载直接送入 llama.cpp 会超出固定上下文造成
                // native 崩溃（F2-08 未开发前无任何日志）。先按预算裁剪/拒绝。
                val budgeted = applyPromptBudget(payload.messages)
                if (budgeted == null) {
                    AppLog.warn(
                        LogEvent.Module.SYS,
                        "XHT-SYS-0506",
                        "对话负载超出本地上下文预算，已拒绝（不送入引擎）",
                        mapOf("消息数" to payload.messages.size.toString()),
                    )
                    writeJsonError(output, 400, "prompt exceeds local model context budget")
                    return
                }
                if (budgeted.size != payload.messages.size) {
                    AppLog.info(
                        LogEvent.Module.SYS,
                        "XHT-SYS-0404",
                        "对话负载超出预算，已裁剪历史消息",
                        mapOf("原条数" to payload.messages.size.toString(), "保留条数" to budgeted.size.toString()),
                    )
                }
                val trimmedPayload = payload.copy(messages = budgeted)
                if (!engine.isReady) {
                    writeJsonError(output, 503, "local model is not loaded")
                    return
                }
                val model = payload.model.ifBlank { modelId() }
                Telemetry.track(
                    Telemetry.Event.SERVER_REQUEST,
                    mapOf("流式" to payload.stream.toString(), "消息数" to payload.messages.size.toString()),
                )
                if (payload.stream) {
                    streamCompletion(output, trimmedPayload, model)
                } else {
                    completeOnce(output, trimmedPayload, model)
                }
            }

            else -> writeJsonError(output, 404, "not found")
        }
    }

    /**
     * P0 崩溃修复：按引擎固定上下文（与 LocalModelManager 的 8192 上限一致）估算
     * token 预算，超出时保留 system 与最新消息、从旧到新丢弃；单条（system 或最后一条
     * 用户消息）自身超预算时返回 null，由调用方直接 400，绝不把超长 prompt 送入引擎。
     */
    internal fun applyPromptBudget(messages: List<LocalChatMessage>): List<LocalChatMessage>? {
        val contextTokens = 8192
        val budget = contextTokens - 1024 - 256 // 预留输出与模板余量
        fun estimate(text: String): Int {
            var cjk = 0
            for (c in text) if (c.code > 0x2E7F) cjk++
            return cjk + (text.length - cjk) / 4 + 8 // CJK≈1 token/字，其他≈4 字符/token，每条模板开销
        }
        val systemPrefix = messages.takeWhile { it.role == "system" }
        val rest = messages.drop(systemPrefix.size)
        val systemUsed = systemPrefix.sumOf { estimate(it.content) }
        if (systemUsed + (rest.lastOrNull()?.let { estimate(it.content) } ?: 0) > budget) return null
        if (systemUsed + rest.sumOf { estimate(it.content) } <= budget) return messages
        val kept = mutableListOf<LocalChatMessage>()
        var used = systemUsed
        for (m in rest.reversed()) {
            val t = estimate(m.content)
            if (used + t > budget) continue
            kept.add(0, m)
            used += t
        }
        return systemPrefix + kept
    }

    /**
     * 宽容解析：兼容 OpenAI 生态的常见请求形态（pi SDK 会把 content 编码为
     * 分片数组、部分消息 content 为 null，严格 @Serializable 解析会整体失败）。
     */
    private fun parseRequest(body: String): ChatCompletionRequest? {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        fun text(field: JsonElement?): String = when (field) {
            null, is JsonNull -> ""
            is JsonPrimitive -> field.content
            is JsonArray -> field.joinToString("\n") { part ->
                when (part) {
                    is JsonPrimitive -> part.content
                    is JsonObject -> ((part["text"] ?: part["content"]) as? JsonPrimitive)?.content ?: ""
                    else -> ""
                }
            }
            else -> ""
        }
        fun number(field: JsonElement?): Float? = (field as? JsonPrimitive)?.content?.toFloatOrNull()
        fun stopSequences(field: JsonElement?): List<String> = when (field) {
            null, is JsonNull -> emptyList()
            is JsonPrimitive -> listOf(field.content)
            is JsonArray -> field.mapNotNull { (it as? JsonPrimitive)?.content }
            else -> emptyList()
        }.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_STOP_SEQUENCES)
        val messages = runCatching {
            (root["messages"] as? JsonArray)?.map { item ->
                val obj = item as? JsonObject
                LocalChatMessage(
                    role = ((obj?.get("role") as? JsonPrimitive)?.content ?: "user"),
                    content = text(obj?.get("content")),
                )
            }.orEmpty()
        }.getOrNull() ?: return null
        return ChatCompletionRequest(
            model = (root["model"] as? JsonPrimitive)?.content ?: "local",
            messages = messages,
            stream = (root["stream"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
            temperature = number(root["temperature"]) ?: 0.7f,
            topP = number(root["top_p"]) ?: 0.9f,
            maxTokens = number(root["max_tokens"])?.toInt() ?: 512,
            seed = number(root["seed"])?.toInt(),
            stop = stopSequences(root["stop"]),
        )
    }

    private fun completeOnce(output: OutputStream, request: ChatCompletionRequest, model: String) {
        val text = StringBuilder()
        val think = ThinkFilter()
        val stop = StopSequenceFilter(request.stop)
        var cancelled = false
        runBlocking {
            engine.generate(
                request.messages,
                GenerationParams(
                    maxTokens = request.maxTokens,
                    temperature = request.temperature,
                    topP = request.topP,
                    seed = request.seed ?: kotlin.random.Random.nextInt(),
                ),
            ).takeWhile { !stop.stopped }.collect { chunk ->
                when (chunk) {
                    is GenerationChunk.Token -> text.append(stop.push(think.push(chunk.text)))
                    GenerationChunk.Cancelled -> cancelled = true
                    GenerationChunk.Done -> Unit
                }
            }
        }
        if (!stop.stopped) text.append(stop.push(think.flush()))
        val reasoning = think.thinking.toString()
        val created = System.currentTimeMillis() / 1000
        val body = buildJsonObject {
            put("id", "chatcmpl-${System.currentTimeMillis()}")
            put("object", "chat.completion")
            put("created", created)
            put("model", model)
            put(
                "choices",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("index", 0)
                            put(
                                "message",
                                buildJsonObject {
                                    put("role", "assistant")
                                    put("content", text.toString())
                                    // F4-09 折叠展示：思考内容走 reasoning_content，由客户端折叠渲染
                                    if (reasoning.isNotEmpty()) put("reasoning_content", reasoning)
                                },
                            )
                            put("finish_reason", if (cancelled) "cancelled" else "stop")
                        },
                    )
                },
            )
            put(
                "usage",
                buildJsonObject {
                    put("prompt_tokens", 0)
                    put("completion_tokens", 0)
                    put("total_tokens", 0)
                },
            )
        }.toString()
        writeJson(output, 200, body)
    }

    private fun streamCompletion(output: OutputStream, request: ChatCompletionRequest, model: String) {
        val created = System.currentTimeMillis() / 1000
        val id = "chatcmpl-${System.currentTimeMillis()}"
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/event-stream; charset=utf-8\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.UTF_8))
        output.flush()
        fun emit(deltaJson: String, finish: String?) {
            val payload = buildJsonObject {
                put("id", id)
                put("object", "chat.completion.chunk")
                put("created", created)
                put("model", model)
                put(
                    "choices",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("index", 0)
                                put("delta", Json.parseToJsonElement(deltaJson))
                                put("finish_reason", finish?.let { JsonPrimitive(it) } ?: JsonNull)
                            },
                        )
                    },
                )
            }
            val data = "data: ${payload}\n\n"
            output.write(data.toByteArray(StandardCharsets.UTF_8))
            output.flush()
        }
        emit("""{"role":"assistant"}""", null)
        val think = ThinkFilter()
        val stop = StopSequenceFilter(request.stop)
        var reasoningEmitted = 0
        fun emitReasoning() {
            val reasoning = think.thinking
            if (reasoning.length <= reasoningEmitted) return
            val delta = reasoning.substring(reasoningEmitted)
            reasoningEmitted = reasoning.length
            emit(buildJsonObject { put("reasoning_content", delta) }.toString(), null)
        }
        var cancelled = false
        runBlocking {
            engine.generate(
                request.messages,
                GenerationParams(
                    maxTokens = request.maxTokens,
                    temperature = request.temperature,
                    topP = request.topP,
                    seed = request.seed ?: kotlin.random.Random.nextInt(),
                ),
            ).takeWhile { !stop.stopped }.collect { chunk ->
                when (chunk) {
                    is GenerationChunk.Token -> {
                        val content = stop.push(think.push(chunk.text))
                        emitReasoning()
                        if (content.isNotEmpty()) {
                            emit(buildJsonObject { put("content", content) }.toString(), null)
                        }
                    }
                    GenerationChunk.Cancelled -> cancelled = true
                    GenerationChunk.Done -> Unit
                }
            }
        }
        if (!stop.stopped) {
            val held = stop.push(think.flush())
            emitReasoning()
            if (held.isNotEmpty()) emit(buildJsonObject { put("content", held) }.toString(), null)
        }
        emit("{}", if (cancelled) "cancelled" else "stop")
        output.write("data: [DONE]\n\n".toByteArray(StandardCharsets.UTF_8))
        output.flush()
    }

    private fun writeJson(output: OutputStream, status: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status ${statusText(status)}\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun writeJsonError(output: OutputStream, status: Int, message: String) {
        val body = buildJsonObject {
            put(
                "error",
                buildJsonObject {
                    put("message", message)
                    put("type", "invalid_request_error")
                    put("code", status)
                },
            )
        }.toString()
        writeJson(output, status, body)
    }

    private fun writeEmpty(output: OutputStream, status: Int) {
        val header = "HTTP/1.1 $status ${statusText(status)}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Headers: authorization, content-type\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
            "Content-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(StandardCharsets.UTF_8))
        output.flush()
    }

    private fun statusText(status: Int): String = when (status) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        503 -> "Service Unavailable"
        else -> "Internal Server Error"
    }

/**
 * F4-09：把思考模型的 `<think>…</think>` 从正文剥离并单独收集（thinking），
 * 正文继续流式输出；思考内容经 `reasoning_content` 下发，由客户端折叠展示。
 * 跨 chunk 保留未闭合标签的前缀尾巴；流结束仍未闭合的思考内容整体丢弃正文、只进 thinking。
 */
internal class ThinkFilter {
    private var inThink = false
    private val held = StringBuilder()
    val thinking = StringBuilder()

    fun push(text: String): String {
        if (text.isEmpty()) return ""
        held.append(text)
        val out = StringBuilder()
        while (true) {
            if (inThink) {
                val end = held.indexOf(CLOSE)
                if (end < 0) {
                    val keep = partialTail(held, CLOSE)
                    thinking.append(held, 0, held.length - keep)
                    held.delete(0, held.length - keep)
                    return out.toString()
                }
                thinking.append(held, 0, end)
                held.delete(0, end + CLOSE.length)
                inThink = false
                continue
            }
            val start = held.indexOf(OPEN)
            if (start < 0) {
                val keep = partialTail(held, OPEN)
                out.append(held, 0, held.length - keep)
                held.delete(0, held.length - keep)
                return out.toString()
            }
            out.append(held, 0, start)
            held.delete(0, start + OPEN.length)
            inThink = true
        }
    }

    fun flush(): String {
        val rest = held.toString()
        held.setLength(0)
        if (inThink) {
            thinking.append(rest)
            inThink = false
            return ""
        }
        return rest
    }

    private fun partialTail(s: CharSequence, tag: String): Int {
        for (k in minOf(tag.length - 1, s.length) downTo 1) {
            if (s.endsWith(tag.substring(0, k))) return k
        }
        return 0
    }

    private companion object {
        const val OPEN = "<think>"
        const val CLOSE = "</think>"
    }
}

/**
 * F4-09 stop 序列：跨 chunk 截断首个命中的停止序列，并暂存「可能是停止序列前缀」的尾巴，
 * 命中后置 stopped，由调用方 `takeWhile` 取消上游生成，避免继续消耗 token。
 */
internal class StopSequenceFilter(private val stops: List<String>) {
    private val held = StringBuilder()

    @Volatile
    var stopped: Boolean = false
        private set

    fun push(text: String): String {
        if (text.isEmpty() || stopped) return ""
        if (stops.isEmpty()) return text
        held.append(text)
        val hit = earliestHit()
        if (hit != null) {
            val out = held.substring(0, hit)
            held.setLength(0)
            stopped = true
            return out
        }
        val keep = partialTail()
        val out = held.substring(0, held.length - keep)
        held.delete(0, held.length - keep)
        return out
    }

    fun flush(): String {
        if (stopped) {
            held.setLength(0)
            return ""
        }
        val rest = held.toString()
        held.setLength(0)
        return rest
    }

    private fun earliestHit(): Int? =
        stops.map { held.indexOf(it) }.filter { it >= 0 }.minOrNull()

    private fun partialTail(): Int {
        var keep = 0
        for (stop in stops) {
            for (k in minOf(stop.length - 1, held.length) downTo 1) {
                if (held.endsWith(stop.substring(0, k))) {
                    keep = maxOf(keep, k)
                    break
                }
            }
        }
        return keep
    }
}

private class HttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String,
    ) {
        fun header(name: String): String? = headers[name.lowercase()]
    }

    private fun readRequest(input: BufferedInputStream): HttpRequest? {
        val requestLine = readHeaderLine(input) ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readHeaderLine(input) ?: break
            if (line.isEmpty()) break
            val index = line.indexOf(':')
            if (index > 0) headers[line.substring(0, index).trim().lowercase()] = line.substring(index + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length > MAX_BODY_BYTES) return null
        val body = if (length <= 0) "" else String(readExactly(input, length), StandardCharsets.UTF_8)
        return HttpRequest(parts[0], parts[1], headers, body)
    }

    /** 逐字节读 CRLF 行，避免 BufferedReader 越过头部吞掉 body。 */
    private fun readHeaderLine(input: BufferedInputStream): String? {
        val buffer = java.io.ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value < 0) return if (buffer.size() == 0) null else buffer.toString("UTF-8")
            if (value == '\n'.code) break
            if (value == '\r'.code) continue
            buffer.write(value)
        }
        return buffer.toString("UTF-8")
    }

    private fun readExactly(input: BufferedInputStream, length: Int): ByteArray {
        val data = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(data, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return if (offset == length) data else data.copyOf(offset)
    }

    companion object {
        const val DEFAULT_PORT = 11435
        private const val SOCKET_TIMEOUT_MS = 30_000
        private const val MAX_BODY_BYTES = 4 * 1024 * 1024
        private const val MAX_STOP_SEQUENCES = 8
    }
}
