package io.github.sadami3066.sora.localmodel

/**
 * 内置模型目录。每个模型提供三个下载源（HuggingFace / hf-mirror / ModelScope），
 * 每源都带独立的 size 与 sha256：换源时若元数据不同则丢弃旧片段，避免拼接损坏。
 */
object ModelCatalog {

    data class Source(
        val id: String,
        val label: String,
        val url: String,
        val sizeBytes: Long,
        val sha256: String,
    )

    data class Spec(
        val id: String,
        val displayName: String,
        val family: String,
        val parameters: String,
        val quant: String,
        val fileName: String,
        val sizeBytes: Long,
        val contextLength: Int,
        val descriptionZh: String,
        val descriptionEn: String,
        val sources: List<Source>,
    )

    private const val QWEN_05B_FILE = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
    private const val QWEN_15B_FILE = "qwen2.5-1.5b-instruct-q4_k_m.gguf"

    val models: List<Spec> = listOf(
        Spec(
            id = "qwen2.5-0.5b-q4",
            displayName = "Qwen2.5 0.5B",
            family = "Qwen2.5",
            parameters = "0.5B",
            quant = "Q4_K_M",
            fileName = QWEN_05B_FILE,
            sizeBytes = 491_400_032L,
            contextLength = 8192,
            descriptionZh = "最轻量，适合快速问答与低内存设备",
            descriptionEn = "Lightest option for quick Q&A and low-memory devices",
            sources = listOf(
                Source(
                    id = "huggingface",
                    label = "HuggingFace",
                    url = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/$QWEN_05B_FILE",
                    sizeBytes = 491_400_032L,
                    sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
                ),
                Source(
                    id = "hf-mirror",
                    label = "hf-mirror",
                    url = "https://hf-mirror.com/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/$QWEN_05B_FILE",
                    sizeBytes = 491_400_032L,
                    sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
                ),
                Source(
                    id = "modelscope",
                    label = "ModelScope",
                    url = "https://modelscope.cn/models/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/master/$QWEN_05B_FILE",
                    sizeBytes = 491_400_032L,
                    sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
                ),
            ),
        ),
        Spec(
            id = "qwen2.5-1.5b-q4",
            displayName = "Qwen2.5 1.5B",
            family = "Qwen2.5",
            parameters = "1.5B",
            quant = "Q4_K_M",
            fileName = QWEN_15B_FILE,
            sizeBytes = 1_117_320_736L,
            contextLength = 8192,
            descriptionZh = "中文与指令跟随更好，适合日常助手",
            descriptionEn = "Better Chinese and instruction following for daily use",
            sources = listOf(
                Source(
                    id = "huggingface",
                    label = "HuggingFace",
                    url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/$QWEN_15B_FILE",
                    sizeBytes = 1_117_320_736L,
                    sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
                ),
                Source(
                    id = "hf-mirror",
                    label = "hf-mirror",
                    url = "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/$QWEN_15B_FILE",
                    sizeBytes = 1_117_320_736L,
                    sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
                ),
                Source(
                    id = "modelscope",
                    label = "ModelScope",
                    url = "https://modelscope.cn/models/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/master/$QWEN_15B_FILE",
                    sizeBytes = 1_117_320_736L,
                    sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
                ),
            ),
        ),
    )

    fun find(id: String): Spec? = models.firstOrNull { it.id == id }
}
