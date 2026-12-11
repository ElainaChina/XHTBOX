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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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
/** 思考片段缓存上限（字符），避免长时间推理占满内存。 */
private const val MAX_THINK_HELD = 8192

/**
 * 思考开关（对照 IRIDIS ThinkSwitch）：
 *
 * - 消息里显式写了 `/think` / `/no_think` → 覆盖一切，尊重用户；
 * - 否则用请求体带来的 `reasoning_effort` / `thinking`；
 * - 再否则用输入框「思考」胶囊里的值（[LocalChatPrefs]）。
 *
 * 开关的**执行**不在这里：真正生效靠原生层在提示词结尾预填空思考块
 * （见 `llama_jni.cpp`，与 IRIDIS `engine::format_prompt` 一致）。
 * 只在文本里追加 `/no_think` 对 Qwen3 的 jinja 模板无效——那正是「永远停在
 * 正在深度思考」的根因。
 */
internal fun explicitThinkingSwitch(messages: List<LocalChatMessage>): Boolean? {
    val text = messages.filter { it.role == "user" }.joinToString("\n") { it.content }
    return when {
        text.contains("/no_think", ignoreCase = true) -> false
        text.contains("/think", ignoreCase = true) -> true
        else -> null
    }
}

/** `reasoning_effort` 的字面值 → 是否真的思考（`none` / `off` / `minimal` 视为不思考）。 */
internal fun reasoningEffortAllowsThinking(effort: String?): Boolean? {
    val value = effort?.trim()?.lowercase() ?: return null
    return when (value) {
        "", "none", "off", "minimal" -> false
        else -> true
    }
}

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
                val trimmedPayload = payload.copy(
                    messages = budgeted,
                    thinking = resolveThinking(payload),
                )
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
        fun boolean(field: JsonElement?): Boolean? {
            val raw = (field as? JsonPrimitive)?.content?.trim()?.lowercase() ?: return null
            return when (raw) {
                "true", "1", "on", "yes" -> true
                "false", "0", "off", "no" -> false
                else -> null
            }
        }
        val messages = runCatching {
            (root["messages"] as? JsonArray)?.map { item ->
                val obj = item as? JsonObject
                LocalChatMessage(
                    role = ((obj?.get("role") as? JsonPrimitive)?.content ?: "user"),
                    content = text(obj?.get("content")),
                )
            }.orEmpty()
        }.getOrNull() ?: return null
        val reasoningEffort = (root["reasoning_effort"] as? JsonPrimitive)?.contentOrNull
        val thinkingFlag = boolean(root["thinking"]) ?: boolean(root["enable_thinking"])
        val thinking = thinkingFlag ?: reasoningEffortAllowsThinking(reasoningEffort)
        // 思考开着时给足预算（否则思考把 max_tokens 吃光、答案一个字都出不来）；关掉时按输入框的
        // 「极速」语义压到 1024，回答更短更快。
        val defaultMaxTokens = if ((thinking ?: LocalChatPrefs.thinking.value) == true) 2048 else 1024
        return ChatCompletionRequest(
            model = (root["model"] as? JsonPrimitive)?.content ?: "local",
            messages = messages,
            stream = (root["stream"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
            temperature = number(root["temperature"]) ?: 0.7f,
            topP = number(root["top_p"]) ?: 0.9f,
            maxTokens = (number(root["max_tokens"])?.toInt() ?: defaultMaxTokens).coerceIn(64, 2048),
            seed = number(root["seed"])?.toInt(),
            reasoningEffort = reasoningEffort,
            thinking = thinking,
        )
    }

    /** 本次请求是否让模型思考：请求体优先，缺省跟随输入框「思考」胶囊。 */
    private fun resolveThinking(request: ChatCompletionRequest): Boolean =
        explicitThinkingSwitch(request.messages)
            ?: request.thinking
            ?: LocalChatPrefs.thinking.value

    /** 会先思考的模型家族；只有它们才需要在提示词里预填思考块。 */
    private fun isThinkingModel(model: String): Boolean {
        val name = model.lowercase()
        return name.contains("qwen3") || name.contains("qwen35") || name.contains("gemma4")
    }

    private fun completeOnce(output: OutputStream, request: ChatCompletionRequest, model: String) {
        val text = StringBuilder()
        val thinking = resolveThinking(request)
        // 关思考才剥推理块；开思考时原样上行，界面能看见字在动，不会停在空白处。
        val hideThink = !thinking
        val think = ThinkFilter()
        var cancelled = false
        runBlocking {
            engine.generate(
                request.messages,
                GenerationParams(
                    maxTokens = request.maxTokens,
                    temperature = request.temperature,
                    topP = request.topP,
                    seed = request.seed ?: kotlin.random.Random.nextInt(),
                    thinking = thinking,
                    thinkingModel = isThinkingModel(model),
                ),
            ).collect { chunk ->
                when (chunk) {
                    is GenerationChunk.Token -> text.append(if (hideThink) think.push(chunk.text) else chunk.text)
                    GenerationChunk.Cancelled -> cancelled = true
                    GenerationChunk.Done -> Unit
                }
            }
        }
        if (hideThink) text.append(think.flush())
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
        val thinking = resolveThinking(request)
        val hideThink = !thinking
        val think = ThinkFilter()
        var cancelled = false
        runBlocking {
            engine.generate(
                request.messages,
                GenerationParams(
                    maxTokens = request.maxTokens,
                    temperature = request.temperature,
                    topP = request.topP,
                    seed = request.seed ?: kotlin.random.Random.nextInt(),
                    thinking = thinking,
                    thinkingModel = isThinkingModel(model),
                ),
            ).collect { chunk ->
                when (chunk) {
                    is GenerationChunk.Token -> emit(
                        buildJsonObject {
                            put(
                                "content",
                                if (hideThink) think.push(chunk.text) else chunk.text,
                            )
                        }.toString(),
                        null,
                    )
                    GenerationChunk.Cancelled -> cancelled = true
                    GenerationChunk.Done -> Unit
                }
            }
        }
        val held = if (hideThink) think.flush() else ""
        if (held.isNotEmpty()) emit(buildJsonObject { put("content", held) }.toString(), null)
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
 * F4-09（过滤部分）：剥离思考模型的 `<think>…</think>` 片段，跨 chunk 保留未闭合标签的
 * 前缀尾巴；流结束仍未闭合视为思考内容整体丢弃。折叠展示属后续 UI 工作。
 */
internal class ThinkFilter {
    private var inThink = false
    private val held = StringBuilder()

    fun push(text: String): String {
        if (text.isEmpty()) return ""
        held.append(text)
        val out = StringBuilder()
        while (true) {
            if (inThink) {
                val end = held.indexOf("</think>")
                if (end < 0) {
                    // 思考片段要留着：万一 max_tokens 在 `` 之前用完，
                    // flush() 需要把这段内容交出去，否则调用方只会拿到空白。
                    if (held.length > MAX_THINK_HELD) {
                        held.delete(0, held.length - MAX_THINK_HELD)
                    }
                    return out.toString()
                }
                held.delete(0, end + "</think>".length)
                inThink = false
                continue
            }
            val start = held.indexOf("<think>")
            if (start < 0) {
                val keep = partialTail(held, "<think>")
                out.append(held, 0, held.length - keep)
                held.delete(0, held.length - keep)
                return out.toString()
            }
            out.append(held, 0, start)
            held.delete(0, start + "<think>".length)
            inThink = true
        }
    }

    fun flush(): String {
        // 思考没闭合（被 max_tokens 截断）时也要把已生成内容交出去，
        // 否则调用方拿到的是一段空白，用户看到的就是「卡住不动」。
        val rest = held.toString()
        held.setLength(0)
        inThink = false
        return rest
    }

    private fun partialTail(s: CharSequence, tag: String): Int {
        for (k in minOf(tag.length - 1, s.length) downTo 1) {
            if (s.endsWith(tag.substring(0, k))) return k
        }
        return 0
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
    }
}
