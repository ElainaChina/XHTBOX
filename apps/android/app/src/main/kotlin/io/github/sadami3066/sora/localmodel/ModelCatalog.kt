package io.github.sadami3066.sora.localmodel

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.Serializable

/**
 * 内置 GGUF 模型目录。只收录 llama.cpp 能直接加载的 GGUF（当前引擎不支持 MNN / LiteRT）。
 *
 * 每个模型提供最多三个下载源（HuggingFace / hf-mirror / ModelScope），每源都带独立的
 * size 与 sha256：换源时若元数据不同则丢弃旧片段，避免拼接损坏。
 *
 * 清单参考 IRIDIS 的 GGUF 项，文件名、体积与 SHA-256 于 2026-12-11 用
 * HuggingFace tree API 逐条核实（LFS oid 即文件 SHA-256），ModelScope 用
 * repo/files API 确认同名文件存在（Hy-MT3 无魔搭镜像，只有两源）。
 */
object ModelCatalog {

    @Serializable
    data class Source(
        val id: String,
        val label: String,
        val url: String,
        val sizeBytes: Long,
        val sha256: String,
    )

    @Serializable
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
        /** 参数规模（用于推荐评分与体积估算），0 = 未知。 */
        val parameterCount: Long = 0L,
        /** HF 仓库 id，用于展示与远程同源判断。 */
        val repoId: String = "",
        /** 架构（qwen3 / qwen35 / gemma4 …），仅作展示与诊断。 */
        val architecture: String? = null,
        /** HF 下载量，用于「热门」排序。 */
        val downloads: Long = 0L,
        /** HF 最后更新时间（ISO-8601），用于「最新」排序。 */
        val releasedAt: String = "",
        /** 精选标记：推荐页优先展示。 */
        val featured: Boolean = false,
    ) {
        val isGguf: Boolean get() = fileName.endsWith(".gguf", ignoreCase = true)
    }

    private fun sources(
        repoId: String,
        fileName: String,
        sizeBytes: Long,
        sha256: String,
        modelScope: Boolean = true,
    ): List<Source> = buildList {
        add(
            Source(
                id = "huggingface",
                label = "HuggingFace",
                url = "https://huggingface.co/$repoId/resolve/main/$fileName",
                sizeBytes = sizeBytes,
                sha256 = sha256,
            ),
        )
        add(
            Source(
                id = "hf-mirror",
                label = "hf-mirror",
                url = "https://hf-mirror.com/$repoId/resolve/main/$fileName",
                sizeBytes = sizeBytes,
                sha256 = sha256,
            ),
        )
        if (modelScope) {
            add(
                Source(
                    id = "modelscope",
                    label = "ModelScope",
                    url = "https://modelscope.cn/models/$repoId/resolve/master/$fileName",
                    sizeBytes = sizeBytes,
                    sha256 = sha256,
                ),
            )
        }
    }

    /** 内置精选清单：按参数规模从小到大，方便低配设备从前往后挑。 */
    val models: List<Spec> = listOf(
        Spec(
            id = "qwen3-0.6b-q4",
            displayName = "Qwen3 0.6B",
            family = "Qwen3",
            parameters = "0.6B",
            quant = "Q4_K_M",
            fileName = "Qwen3-0.6B-Q4_K_M.gguf",
            sizeBytes = 396_705_472L,
            contextLength = 8192,
            descriptionZh = "最快最省内存，适合低配设备与短问答",
            descriptionEn = "Fastest and lightest, built for low-memory devices",
            sources = sources(
                repoId = "unsloth/Qwen3-0.6B-GGUF",
                fileName = "Qwen3-0.6B-Q4_K_M.gguf",
                sizeBytes = 396_705_472L,
                sha256 = "ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a",
            ),
            parameterCount = 600_000_000L,
            repoId = "unsloth/Qwen3-0.6B-GGUF",
            architecture = "qwen3",
            downloads = 346_189L,
            releasedAt = "2025-06-23",
            featured = true,
        ),
        Spec(
            id = "qwen2.5-0.5b-q4",
            displayName = "Qwen2.5 0.5B",
            family = "Qwen2.5",
            parameters = "0.5B",
            quant = "Q4_K_M",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            sizeBytes = 491_400_032L,
            contextLength = 8192,
            descriptionZh = "超轻量，适合快速问答与低内存设备",
            descriptionEn = "Ultra-light option for quick Q&A and low-memory devices",
            sources = sources(
                repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
                fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
                sizeBytes = 491_400_032L,
                sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
            ),
            parameterCount = 500_000_000L,
            repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            architecture = "qwen2",
            downloads = 704_514L,
            releasedAt = "2024-09-20",
            featured = true,
        ),
        Spec(
            id = "qwen3-1.7b-q4",
            displayName = "Qwen3 1.7B",
            family = "Qwen3",
            parameters = "1.7B",
            quant = "Q4_K_M",
            fileName = "Qwen3-1.7B-Q4_K_M.gguf",
            sizeBytes = 1_107_409_472L,
            contextLength = 8192,
            descriptionZh = "推理与中文均衡，日常助手的甜点档",
            descriptionEn = "Balanced reasoning and Chinese for everyday use",
            sources = sources(
                repoId = "unsloth/Qwen3-1.7B-GGUF",
                fileName = "Qwen3-1.7B-Q4_K_M.gguf",
                sizeBytes = 1_107_409_472L,
                sha256 = "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897",
            ),
            parameterCount = 1_700_000_000L,
            repoId = "unsloth/Qwen3-1.7B-GGUF",
            architecture = "qwen3",
            downloads = 542_533L,
            releasedAt = "2025-06-08",
            featured = true,
        ),
        Spec(
            id = "qwen2.5-1.5b-q4",
            displayName = "Qwen2.5 1.5B",
            family = "Qwen2.5",
            parameters = "1.5B",
            quant = "Q4_K_M",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            sizeBytes = 1_117_320_736L,
            contextLength = 8192,
            descriptionZh = "中文与指令跟随扎实，适合日常助手",
            descriptionEn = "Solid Chinese and instruction following for daily use",
            sources = sources(
                repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
                fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
                sizeBytes = 1_117_320_736L,
                sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
            ),
            parameterCount = 1_500_000_000L,
            repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            architecture = "qwen2",
            downloads = 1_060_245L,
            releasedAt = "2024-09-20",
            featured = true,
        ),
        Spec(
            id = "qwen3.5-2b-q4",
            displayName = "Qwen3.5 2B",
            family = "Qwen3.5",
            parameters = "2B",
            quant = "Q4_K_M",
            fileName = "Qwen3.5-2B-Q4_K_M.gguf",
            sizeBytes = 1_280_835_840L,
            contextLength = 8192,
            descriptionZh = "新一代小模型，理解与写作明显更强",
            descriptionEn = "New-generation small model with stronger writing",
            sources = sources(
                repoId = "unsloth/Qwen3.5-2B-GGUF",
                fileName = "Qwen3.5-2B-Q4_K_M.gguf",
                sizeBytes = 1_280_835_840L,
                sha256 = "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
            ),
            parameterCount = 2_000_000_000L,
            repoId = "unsloth/Qwen3.5-2B-GGUF",
            architecture = "qwen35",
            downloads = 775_238L,
            releasedAt = "2026-03-02",
            featured = true,
        ),
        Spec(
            id = "gemma4-e2b-q4",
            displayName = "Gemma 4 E2B",
            family = "Gemma 4",
            parameters = "2B",
            quant = "Q4_K_M",
            fileName = "gemma-4-E2B-it-Q4_K_M.gguf",
            sizeBytes = 3_106_738_272L,
            contextLength = 8192,
            descriptionZh = "多语言与设备端优化，指令跟随稳定",
            descriptionEn = "Multilingual, on-device tuned, stable instruction following",
            sources = sources(
                repoId = "unsloth/gemma-4-E2B-it-GGUF",
                fileName = "gemma-4-E2B-it-Q4_K_M.gguf",
                sizeBytes = 3_106_738_272L,
                sha256 = "740185b21d22ceb83a11c3aa62ad5842ef32c70f6096d756bbee85a1e4ec34b8",
            ),
            parameterCount = 2_000_000_000L,
            repoId = "unsloth/gemma-4-E2B-it-GGUF",
            architecture = "gemma4",
            downloads = 1_073_250L,
            releasedAt = "2026-07-17",
            featured = false,
        ),
        Spec(
            id = "spark-x2.6-4b-q4",
            displayName = "Spark X2.6 4B",
            family = "Spark",
            parameters = "4B",
            quant = "Q4_K_M",
            fileName = "Spark-X2.6-4B-Q4_K_M.gguf",
            sizeBytes = 2_621_104_768L,
            contextLength = 8192,
            descriptionZh = "角色扮演与创意写作，语气更活泼",
            descriptionEn = "Role-play and creative writing with a livelier voice",
            sources = sources(
                repoId = "bartowski/Spark-X2.6-4B-GGUF",
                fileName = "Spark-X2.6-4B-Q4_K_M.gguf",
                sizeBytes = 2_621_104_768L,
                sha256 = "30b77e2ede85c37da7071048c91fcf47c3e8cbfad51971640530f8ba9753301a",
            ),
            parameterCount = 4_000_000_000L,
            repoId = "bartowski/Spark-X2.6-4B-GGUF",
            architecture = "spark2_5",
            downloads = 19_735L,
            releasedAt = "2026-10-20",
            featured = false,
        ),
        Spec(
            id = "nanbeige4.2-3b-q4",
            displayName = "Nanbeige 4.2 3B",
            family = "Nanbeige",
            parameters = "3B",
            quant = "Q4_K_M",
            fileName = "Nanbeige_Nanbeige4.2-3B-Q4_K_M.gguf",
            sizeBytes = 2_684_023_968L,
            contextLength = 8192,
            descriptionZh = "中文创意与对话，风格自然",
            descriptionEn = "Natural Chinese conversation and creative writing",
            sources = sources(
                repoId = "bartowski/Nanbeige_Nanbeige4.2-3B-GGUF",
                fileName = "Nanbeige_Nanbeige4.2-3B-Q4_K_M.gguf",
                sizeBytes = 2_684_023_968L,
                sha256 = "b92d2e35c9876b0c4bc671996360204f4149d0546c23d5954d5eb3b106c81f24",
            ),
            parameterCount = 3_000_000_000L,
            repoId = "bartowski/Nanbeige_Nanbeige4.2-3B-GGUF",
            architecture = "nanbeige",
            downloads = 20_021L,
            releasedAt = "2026-07-28",
            featured = false,
        ),
        Spec(
            id = "qwen3.5-4b-q4",
            displayName = "Qwen3.5 4B",
            family = "Qwen3.5",
            parameters = "4B",
            quant = "Q4_K_M",
            fileName = "Qwen3.5-4B-Q4_K_M.gguf",
            sizeBytes = 2_740_937_888L,
            contextLength = 8192,
            descriptionZh = "质量与速度平衡，8GB 设备的主力选择",
            descriptionEn = "Best balance of quality and speed for 8 GB devices",
            sources = sources(
                repoId = "unsloth/Qwen3.5-4B-GGUF",
                fileName = "Qwen3.5-4B-Q4_K_M.gguf",
                sizeBytes = 2_740_937_888L,
                sha256 = "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4",
            ),
            parameterCount = 4_000_000_000L,
            repoId = "unsloth/Qwen3.5-4B-GGUF",
            architecture = "qwen35",
            downloads = 1_647_261L,
            releasedAt = "2026-03-02",
            featured = true,
        ),
        Spec(
            id = "qwen3.5-9b-q4",
            displayName = "Qwen3.5 9B",
            family = "Qwen3.5",
            parameters = "9B",
            quant = "Q4_K_M",
            fileName = "Qwen3.5-9B-Q4_K_M.gguf",
            sizeBytes = 5_680_522_464L,
            contextLength = 8192,
            descriptionZh = "生成质量最高，建议 12GB 及以上内存",
            descriptionEn = "Highest quality; 12 GB RAM or more recommended",
            sources = sources(
                repoId = "unsloth/Qwen3.5-9B-GGUF",
                fileName = "Qwen3.5-9B-Q4_K_M.gguf",
                sizeBytes = 5_680_522_464L,
                sha256 = "03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8",
            ),
            parameterCount = 9_000_000_000L,
            repoId = "unsloth/Qwen3.5-9B-GGUF",
            architecture = "qwen35",
            downloads = 2_842_089L,
            releasedAt = "2026-03-02",
            featured = false,
        ),
        Spec(
            id = "hy-mt3-1.8b-q4",
            displayName = "Hy-MT3 1.8B",
            family = "Hunyuan",
            parameters = "1.8B",
            quant = "Q4_0",
            fileName = "Hy-MT3-1.8B-Q4_0.gguf",
            sizeBytes = 1_079_996_704L,
            contextLength = 8192,
            descriptionZh = "中英互译专用，体积小、速度快",
            descriptionEn = "Dedicated Chinese-English translation, small and fast",
            sources = sources(
                repoId = "Ahmadmardini/Hy-MT3-1.8B-Q4_0-GGUF",
                fileName = "Hy-MT3-1.8B-Q4_0.gguf",
                sizeBytes = 1_079_996_704L,
                sha256 = "dbb41f6e60c5577bfb0989494bf303e095d95050b7d0027d0f90dbde4c823e5e",
                modelScope = false,
            ),
            parameterCount = 1_800_000_000L,
            repoId = "Ahmadmardini/Hy-MT3-1.8B-Q4_0-GGUF",
            architecture = "hunyuan-dense",
            downloads = 537L,
            releasedAt = "2026-11-27",
            featured = false,
        ),
    ).sortedBy { it.parameterCount }

    /** 远程检索后注册的模型（含已下载持久化恢复的条目）。 */
    private val extras = ConcurrentHashMap<String, Spec>()

    fun register(spec: Spec) {
        extras[spec.id] = spec
    }

    fun unregister(id: String) {
        extras.remove(id)
    }

    fun find(id: String): Spec? = models.firstOrNull { it.id == id } ?: extras[id]

    /** 内置 + 远程注册的全部模型。 */
    fun all(): List<Spec> = models + extras.values.sortedBy { it.displayName }

    fun findByName(fileName: String): Spec? =
        (models + extras.values).firstOrNull { it.fileName.equals(fileName, ignoreCase = true) }
}
