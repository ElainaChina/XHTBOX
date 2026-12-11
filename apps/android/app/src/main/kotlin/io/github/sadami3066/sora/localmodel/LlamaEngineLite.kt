package io.github.sadami3066.sora.localmodel

import io.github.sadami3066.sora.data.log.Telemetry
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 可替换的原生桥，便于 JVM 单测不加载 .so。 */
internal interface LlamaBridge {
    val available: Boolean
    fun backendInfo(): String
    fun lastError(): String
    fun loadModel(path: String, nCtx: Int, nThreads: Int): Long
    fun freeModel(handle: Long)
    fun cancel(handle: Long)
    fun applyChatTemplate(
        handle: Long,
        messages: List<LocalChatMessage>,
        thinking: Boolean = true,
    ): String
    fun generate(handle: Long, prompt: String, params: GenerationParams, sink: TokenSink): Int
}

internal object JniLlamaBridge : LlamaBridge {
    override val available: Boolean get() = LlamaNative.available
    override fun backendInfo(): String = LlamaNative.nativeBackendInfo()
    override fun lastError(): String = LlamaNative.nativeLastError()
    override fun loadModel(path: String, nCtx: Int, nThreads: Int): Long =
        LlamaNative.nativeLoadModel(path, nCtx, nThreads)

    override fun freeModel(handle: Long) = LlamaNative.nativeFreeModel(handle)
    override fun cancel(handle: Long) = LlamaNative.nativeCancel(handle)

    override fun applyChatTemplate(
        handle: Long,
        messages: List<LocalChatMessage>,
        thinking: Boolean,
    ): String =
        LlamaNative.nativeApplyChatTemplate(
            handle,
            messages.map { it.role }.toTypedArray(),
            messages.map { it.content }.toTypedArray(),
            true,
            thinking,
        )

    override fun generate(handle: Long, prompt: String, params: GenerationParams, sink: TokenSink): Int =
        LlamaNative.nativeGenerate(
            handle,
            prompt,
            params.maxTokens,
            params.temperature,
            params.topP,
            params.topK,
            params.seed,
            sink,
        )
}

data class GenerationParams(
    val maxTokens: Int = 512,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val seed: Int = Random.nextInt(),
    /** 是否允许模型先思考；false 时原生层预填空思考块，模型直接作答。 */
    val thinking: Boolean = true,
    /** 该模型是否属于「会思考」的家族；原生层模板判定失败时，Kotlin 侧据此兜底预填。 */
    val thinkingModel: Boolean = false,
)

data class LoadConfig(
    val contextLength: Int = 4096,
    val threads: Int = 4,
)

sealed interface GenerationChunk {
    data class Token(val text: String) : GenerationChunk
    data object Done : GenerationChunk
    data object Cancelled : GenerationChunk
}

class LlamaEngineException(message: String) : Exception(message)

/**
 * 本地推理引擎（Lite）：单实例、串行执行，负责模型加载/释放、聊天模板、
 * 流式生成与取消。UI 与前台服务共用同一实例。
 */
class LlamaEngineLite internal constructor(
    private val bridge: LlamaBridge = JniLlamaBridge,
) {

    sealed interface State {
        data object Unloaded : State
        data object Loading : State
        data class Ready(val modelPath: String, val backend: String) : State
        data class Failed(val message: String) : State
    }

    private val mutex = Mutex()
    private val _state = MutableStateFlow<State>(State.Unloaded)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var handle: Long = 0L

    /** 生成序号：只有「当前这一代」才有权取消原生推理，避免上一条流程的
     * 取消信号把刚开始的新一条打死（曾表现为点了发送却毫无输出）。 */
    private val generationSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val activeGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    val isReady: Boolean get() = handle != 0L

    /** 是否有加载/生成正在占用引擎（速度档位切换时据此决定是否立刻重载）。 */
    val isBusy: Boolean get() = mutex.isLocked

    suspend fun load(path: String, config: LoadConfig = LoadConfig()): Result<State.Ready> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!bridge.available) {
                    val message = "当前设备缺少本地推理运行库（需 arm64-v8a）"
                    _state.value = State.Failed(message)
                    Telemetry.track(Telemetry.Event.MODEL_LOAD_FAIL, mapOf("原因" to "运行库缺失"))
                    return@withLock Result.failure(LlamaEngineException(message))
                }
                if (!File(path).isFile) {
                    val message = "模型文件不存在：${File(path).name}"
                    _state.value = State.Failed(message)
                    Telemetry.track(Telemetry.Event.MODEL_LOAD_FAIL, mapOf("原因" to "文件不存在"))
                    return@withLock Result.failure(LlamaEngineException(message))
                }
                freeLocked()
                _state.value = State.Loading
                Telemetry.track(
                    Telemetry.Event.MODEL_LOAD_START,
                    mapOf("文件" to File(path).name, "上下文" to config.contextLength.toString()),
                )
                val started = System.currentTimeMillis()
                val loaded = bridge.loadModel(path, config.contextLength, config.threads)
                if (loaded == 0L) {
                    val message = bridge.lastError().ifBlank { "模型加载失败" }
                    _state.value = State.Failed(message)
                    Telemetry.track(Telemetry.Event.MODEL_LOAD_FAIL, mapOf("原因" to message))
                    return@withLock Result.failure(LlamaEngineException(message))
                }
                handle = loaded
                val info = bridge.backendInfo()
                _state.value = State.Ready(path, info)
                Telemetry.track(
                    Telemetry.Event.MODEL_LOAD_DONE,
                    mapOf(
                        "文件" to File(path).name,
                        "耗时秒" to ((System.currentTimeMillis() - started) / 1000).toString(),
                    ),
                )
                Result.success(State.Ready(path, info))
            }
        }

    suspend fun unload() = withContext(Dispatchers.IO) {
        mutex.withLock {
            freeLocked()
            _state.value = State.Unloaded
        }
    }

    /** 取消当前生成（可从任意线程调用）。 */
    fun cancel() {
        val current = handle
        if (current != 0L) bridge.cancel(current)
    }

    /** 流式生成；调用方取消 Flow 会同时取消原生生成。 */
    fun generate(
        messages: List<LocalChatMessage>,
        params: GenerationParams = GenerationParams(),
    ): Flow<GenerationChunk> = channelFlow {
        val current = handle
        if (current == 0L) {
            close(LlamaEngineException("请先加载本地模型"))
            return@channelFlow
        }
        if (messages.isEmpty()) {
            close(LlamaEngineException("消息为空"))
            return@channelFlow
        }
        val generationId = generationSeq.incrementAndGet()
        activeGeneration.set(generationId)
        val assembler = Utf8Assembler()
        val promptChars = messages.sumOf { it.content.length }
        Telemetry.track(
            Telemetry.Event.GENERATE_START,
            mapOf(
                "提示字数" to when {
                    promptChars < 500 -> "<500"
                    promptChars < 2000 -> "500-2000"
                    else -> ">2000"
                },
                "最大token" to params.maxTokens.toString(),
                "思考开关" to if (params.thinking) "开" else "关",
            ),
        )
        val job = launch(Dispatchers.IO) {
            try {
                mutex.withLock {
                    if (handle == 0L) throw LlamaEngineException("模型已卸载")
                    val prompt = applyThinkingPrefill(
                        bridge.applyChatTemplate(current, messages, params.thinking).ifBlank {
                            chatmlPrompt(messages)
                        },
                        params.thinking,
                        params.thinkingModel,
                    )
                    val started = System.currentTimeMillis()
                    var firstTokenAt = 0L
                    var producedChars = 0
                    val status = bridge.generate(
                        current,
                        prompt,
                        params,
                        TokenSink { bytes ->
                            val text = assembler.feed(bytes)
                            if (text.isNotEmpty()) {
                                if (firstTokenAt == 0L) firstTokenAt = System.currentTimeMillis()
                                producedChars += text.length
                                trySend(GenerationChunk.Token(text))
                            }
                        },
                    )
                    assembler.flush().takeIf { it.isNotEmpty() }?.let {
                        producedChars += it.length
                        trySend(GenerationChunk.Token(it))
                    }
                    when (status) {
                        0 -> {
                            Telemetry.track(
                                Telemetry.Event.GENERATE_DONE,
                                mapOf(
                                    "输出字数" to producedChars.toString(),
                                    "耗时秒" to ((System.currentTimeMillis() - started) / 1000).toString(),
                                    "首字秒" to if (firstTokenAt == 0L) "-" else
                                        ((firstTokenAt - started) / 1000).toString(),
                                ),
                            )
                            trySend(GenerationChunk.Done)
                        }
                        2 -> {
                            Telemetry.track(Telemetry.Event.GENERATE_CANCEL)
                            trySend(GenerationChunk.Cancelled)
                        }
                        else -> throw LlamaEngineException(
                            bridge.lastError().ifBlank { "本地推理失败" },
                        )
                    }
                    activeGeneration.compareAndSet(generationId, 0L)
                }
                close()
            } catch (cancel: CancellationException) {
                close()
                throw cancel
            } catch (error: Exception) {
                Telemetry.track(
                    Telemetry.Event.GENERATE_FAIL,
                    mapOf("原因" to (error.message ?: error.javaClass.simpleName)),
                )
                close(error)
            }
        }
        awaitClose {
            job.cancel()
            if (activeGeneration.compareAndSet(generationId, 0L)) {
                val currentHandle = handle
                if (currentHandle != 0L) bridge.cancel(currentHandle)
            }
        }
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)

    private fun freeLocked() {
        val current = handle
        if (current != 0L) {
            runCatching { bridge.freeModel(current) }
        }
        handle = 0L
    }

    companion object {
        val shared: LlamaEngineLite by lazy { LlamaEngineLite() }
    }
}
