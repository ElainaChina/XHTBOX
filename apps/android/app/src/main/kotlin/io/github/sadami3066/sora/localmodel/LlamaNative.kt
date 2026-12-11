package io.github.sadami3066.sora.localmodel

/**
 * JNI 契约（功能一）。
 *
 * 所有方法都是阻塞的；调用方负责放到 IO/Default 线程。句柄生命周期由
 * [LlamaEngineLite] 管理，禁止在 UI 线程直接调用。
 */
internal object LlamaNative {

    /** arm64 设备且 APK 内含 libsora_llama.so 时为 true。 */
    val available: Boolean by lazy {
        runCatching { System.loadLibrary("sora_llama") }.isSuccess
    }

    external fun nativeBackendInfo(): String

    external fun nativeLastError(): String

    external fun nativeLoadModel(path: String, nCtx: Int, nThreads: Int): Long

    external fun nativeFreeModel(handle: Long)

    external fun nativeCancel(handle: Long)

    /**
     * 应用模型自带的聊天模板。
     * [thinking] 为 false 时，原生层会在提示词结尾预填一个空思考块，让模型直接写答案
     * （Qwen3 系只认提示词结构，不认消息里的 `/no_think`）。
     */
    external fun nativeApplyChatTemplate(
        handle: Long,
        roles: Array<String>,
        contents: Array<String>,
        addAssistant: Boolean,
        thinking: Boolean,
    ): String

    /**
     * @return 0 正常完成，1 失败，2 已取消。
     * [sink] 实现 [TokenSink]，逐 token 接收 UTF-8 字节（可能截断多字节字符）。
     */
    external fun nativeGenerate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        seed: Int,
        sink: TokenSink,
    ): Int
}

/** 原生层逐 token 回调；实现类必须保留精确方法名 `onToken([B)V`。 */
fun interface TokenSink {
    fun onToken(bytes: ByteArray)
}
