package io.github.sadami3066.sora.localmodel

/** 测试用原生桥：不加载 .so，字节块可精确控制 UTF-8 截断与取消时机。 */
internal class FakeLlamaBridge(
    override val available: Boolean = true,
    private val loadResult: Long = 1L,
    private val backend: String = "fake-backend",
    private val chunks: List<ByteArray> = listOf("你好，小海兔".toByteArray()),
    private val status: Int = 0,
    private val chunkDelayMs: Long = 0,
) : LlamaBridge {

    @Volatile var cancelled: Boolean = false
        private set
    @Volatile var lastError: String = ""
    var loadCount: Int = 0
        private set
    var freeCount: Int = 0
        private set
    var lastPrompt: String? = null
        private set

    override fun backendInfo(): String = backend

    override fun lastError(): String = lastError

    override fun loadModel(path: String, nCtx: Int, nThreads: Int): Long {
        loadCount += 1
        if (loadResult == 0L) lastError = "模拟加载失败"
        return loadResult
    }

    override fun freeModel(handle: Long) {
        freeCount += 1
    }

    override fun cancel(handle: Long) {
        cancelled = true
    }

    override fun applyChatTemplate(
        handle: Long,
        messages: List<LocalChatMessage>,
        thinking: Boolean,
    ): String = ""

    override fun generate(
        handle: Long,
        prompt: String,
        params: GenerationParams,
        sink: TokenSink,
    ): Int {
        lastPrompt = prompt
        for (chunk in chunks) {
            if (cancelled) return 2
            sink.onToken(chunk)
            if (chunkDelayMs > 0) Thread.sleep(chunkDelayMs)
        }
        return if (cancelled) 2 else status
    }
}
