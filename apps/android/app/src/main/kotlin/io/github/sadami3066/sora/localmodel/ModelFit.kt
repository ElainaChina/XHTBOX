package io.github.sadami3066.sora.localmodel

import java.util.Locale
import kotlin.math.ln

/**
 * 设备能力与模型推荐（纯逻辑，可单测）。
 *
 * 运行内存估算：GGUF 权重常驻 + 少量 KV cache / 运行时开销，按文件体积的 1.15 倍计。
 * 只有 arm64-v8a 能加载本地引擎（APK 只打包 arm64 的 libsora_llama.so）。
 */
object ModelFit {

    enum class Level { ENOUGH, TIGHT, SHORT }

    data class Device(
        val totalRamBytes: Long,
        val availableStorageBytes: Long,
        val abis: List<String>,
    ) {
        val supportsLocalEngine: Boolean
            get() = abis.any { it.equals("arm64-v8a", ignoreCase = true) }
    }

    private const val RUNTIME_OVERHEAD = 1.15
    private const val MEMORY_ENOUGH_RATIO = 0.55
    private const val MEMORY_TIGHT_RATIO = 0.85
    private const val STORAGE_ENOUGH_RATIO = 1.20
    private const val STORAGE_TIGHT_RATIO = 1.05

    /** 内存档位：够用 / 偏紧 / 不够。 */
    fun memoryLevel(modelBytes: Long, totalRamBytes: Long): Level {
        if (modelBytes <= 0L || totalRamBytes <= 0L) return Level.SHORT
        val ratio = modelBytes * RUNTIME_OVERHEAD / totalRamBytes
        return when {
            ratio <= MEMORY_ENOUGH_RATIO -> Level.ENOUGH
            ratio <= MEMORY_TIGHT_RATIO -> Level.TIGHT
            else -> Level.SHORT
        }
    }

    fun memoryLevel(spec: ModelCatalog.Spec, device: Device): Level =
        memoryLevel(spec.sizeBytes, device.totalRamBytes)

    /** 剩余存储档位：够 / 偏紧 / 不够。 */
    fun storageLevel(sizeBytes: Long, availableBytes: Long): Level = when {
        sizeBytes <= 0L -> Level.SHORT
        availableBytes >= sizeBytes * STORAGE_ENOUGH_RATIO -> Level.ENOUGH
        availableBytes >= sizeBytes * STORAGE_TIGHT_RATIO -> Level.TIGHT
        else -> Level.SHORT
    }

    fun storageLevel(spec: ModelCatalog.Spec, device: Device): Level =
        storageLevel(spec.sizeBytes, device.availableStorageBytes)

    fun fitsInMemory(spec: ModelCatalog.Spec, device: Device): Boolean =
        memoryLevel(spec, device) != Level.SHORT

    fun fitsOnStorage(spec: ModelCatalog.Spec, device: Device): Boolean =
        storageLevel(spec, device) != Level.SHORT

    /** 本机能否运行：引擎 ABI、内存、存储三项都满足。 */
    fun fits(spec: ModelCatalog.Spec, device: Device): Boolean =
        device.supportsLocalEngine && fitsInMemory(spec, device) && fitsOnStorage(spec, device)

    /**
     * 推荐分：内存档位为主，剩余内存越高越好；同档位内参数越大质量越好。
     * 不适合本机的模型返回负无穷（不进入推荐 / 适合本机）。
     */
    fun score(spec: ModelCatalog.Spec, device: Device): Double {
        if (!device.supportsLocalEngine) return Double.NEGATIVE_INFINITY
        val memory = memoryLevel(spec, device)
        if (memory == Level.SHORT) return Double.NEGATIVE_INFINITY
        val storage = storageLevel(spec, device)
        if (storage == Level.SHORT) return Double.NEGATIVE_INFINITY
        val tier = if (memory == Level.ENOUGH) 1000.0 else 500.0
        val headroom = if (device.totalRamBytes <= 0L) {
            0.0
        } else {
            (1.0 - spec.sizeBytes * RUNTIME_OVERHEAD / device.totalRamBytes).coerceIn(0.0, 1.0)
        }
        val quality = ln(spec.parameterCount.coerceAtLeast(1L).toDouble()) * 45.0
        val storagePenalty = if (storage == Level.ENOUGH) 0.0 else -40.0
        return tier + headroom * 60.0 + quality + storagePenalty
    }

    /** 推荐：只保留本机跑得动（内存 + 存储 + arm64）的模型，按推荐分从高到低。 */
    fun recommend(specs: List<ModelCatalog.Spec>, device: Device): List<ModelCatalog.Spec> =
        specs
            .filter { fits(it, device) }
            .sortedWith(
                compareByDescending<ModelCatalog.Spec> { score(it, device) }
                    .thenByDescending { it.featured }
                    .thenBy { it.sizeBytes },
            )

    /** 适合本机：与推荐同源，但弱化「精选」偏好，直接把最合适的排前面。 */
    fun suitable(specs: List<ModelCatalog.Spec>, device: Device): List<ModelCatalog.Spec> =
        specs
            .filter { fits(it, device) }
            .sortedWith(
                compareByDescending<ModelCatalog.Spec> { score(it, device) }
                    .thenBy { it.sizeBytes },
            )

    /** 热门：按来源下载量降序。 */
    fun popular(specs: List<ModelCatalog.Spec>): List<ModelCatalog.Spec> =
        specs.sortedWith(
            compareByDescending<ModelCatalog.Spec> { it.downloads }
                .thenByDescending { it.parameterCount },
        )

    /** 最新：按来源更新时间降序（ISO 日期字符串可直接比较）。 */
    fun newest(specs: List<ModelCatalog.Spec>): List<ModelCatalog.Spec> =
        specs.sortedWith(
            compareByDescending<ModelCatalog.Spec> { it.releasedAt }
                .thenByDescending { it.downloads },
        )

    /** 远程仓库的 Q4 体积估算（约 0.57 byte/参数），用于列表里的内存档位提示。 */
    fun estimateQ4Bytes(parameterCount: Long): Long =
        if (parameterCount <= 0L) 0L else parameterCount * 57 / 100

    /** 人类可读体积（十进制，与模型站一致）：397 MB / 1.12 GB / 5.68 GB。 */
    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "—"
        return if (bytes < 1_000_000_000L) {
            String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
        } else {
            String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
        }
    }
}
