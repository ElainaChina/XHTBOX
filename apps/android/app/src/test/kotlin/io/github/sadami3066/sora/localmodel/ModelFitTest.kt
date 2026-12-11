package io.github.sadami3066.sora.localmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelFitTest {

    private val gib = 1024L * 1024 * 1024

    private fun device(ramGb: Int, storageGb: Int = 32, abis: List<String> = listOf("arm64-v8a")) =
        ModelFit.Device(
            totalRamBytes = ramGb * gib,
            availableStorageBytes = storageGb * gib,
            abis = abis,
        )

    private fun spec(
        id: String,
        parameterCount: Long,
        sizeBytes: Long,
        downloads: Long = 0,
        releasedAt: String = "",
        featured: Boolean = false,
    ) = ModelCatalog.Spec(
        id = id,
        displayName = id,
        family = "test",
        parameters = "test",
        quant = "Q4_K_M",
        fileName = "$id.gguf",
        sizeBytes = sizeBytes,
        contextLength = 8192,
        descriptionZh = "",
        descriptionEn = "",
        sources = emptyList(),
        parameterCount = parameterCount,
        downloads = downloads,
        releasedAt = releasedAt,
        featured = featured,
    )

    @Test
    fun memoryLevelUsesRuntimeOverheadAndThresholds() {
        val ram6 = 6 * gib
        assertEquals(ModelFit.Level.ENOUGH, ModelFit.memoryLevel(1_280_835_840L, ram6))
        assertEquals(ModelFit.Level.TIGHT, ModelFit.memoryLevel(2_740_937_888L, 4 * gib))
        assertEquals(ModelFit.Level.SHORT, ModelFit.memoryLevel(5_680_522_464L, 4 * gib))
        assertEquals(ModelFit.Level.SHORT, ModelFit.memoryLevel(0L, ram6))
        assertEquals(ModelFit.Level.SHORT, ModelFit.memoryLevel(1024L, 0L))
    }

    @Test
    fun storageLevelKeepsHeadroom() {
        assertEquals(ModelFit.Level.ENOUGH, ModelFit.storageLevel(2_000_000_000L, 3_000_000_000L))
        assertEquals(ModelFit.Level.TIGHT, ModelFit.storageLevel(2_000_000_000L, 2_200_000_000L))
        assertEquals(ModelFit.Level.SHORT, ModelFit.storageLevel(2_000_000_000L, 2_000_000_000L))
    }

    @Test
    fun recommendPrefersLargestModelThatFits() {
        val specs = listOf(
            spec("small", 600_000_000L, 396_705_472L),
            spec("medium", 2_000_000_000L, 1_280_835_840L),
            spec("large", 4_000_000_000L, 2_740_937_888L),
            spec("huge", 9_000_000_000L, 5_680_522_464L),
        )
        val ranked = ModelFit.recommend(specs, device(ramGb = 6))
        assertEquals(listOf("large", "medium", "small"), ranked.map { it.id })
    }

    @Test
    fun recommendDropsModelsThatDoNotFitMemoryStorageOrAbi() {
        val specs = listOf(
            spec("tiny", 600_000_000L, 396_705_472L),
            spec("huge", 9_000_000_000L, 5_680_522_464L),
        )
        assertEquals(listOf("tiny"), ModelFit.recommend(specs, device(ramGb = 2)).map { it.id })
        assertTrue(ModelFit.recommend(specs, device(ramGb = 8, storageGb = 0)).isEmpty())
        assertTrue(ModelFit.recommend(specs, device(ramGb = 8, abis = listOf("x86_64"))).isEmpty())
    }

    @Test
    fun suitableAndPopularAndNewestSortByTheirOwnKeys() {
        val specs = listOf(
            spec("a", 600_000_000L, 396_705_472L, downloads = 10, releasedAt = "2025-01-01"),
            spec("b", 2_000_000_000L, 1_280_835_840L, downloads = 500, releasedAt = "2026-03-02"),
            spec("c", 4_000_000_000L, 2_740_937_888L, downloads = 200, releasedAt = "2024-09-20"),
        )
        assertEquals(listOf("b", "c", "a"), ModelFit.popular(specs).map { it.id })
        assertEquals(listOf("b", "a", "c"), ModelFit.newest(specs).map { it.id })
        assertTrue(ModelFit.suitable(specs, device(ramGb = 8)).isNotEmpty())
    }

    @Test
    fun estimateAndFormatAreStable() {
        assertEquals(1_140_000_000L, ModelFit.estimateQ4Bytes(2_000_000_000L))
        assertEquals(0L, ModelFit.estimateQ4Bytes(0L))
        assertEquals("397 MB", ModelFit.formatSize(396_705_472L))
        assertEquals("1.12 GB", ModelFit.formatSize(1_117_320_736L))
        assertEquals("5.68 GB", ModelFit.formatSize(5_680_522_464L))
        assertEquals("—", ModelFit.formatSize(0L))
    }

    @Test
    fun nonArmDeviceIsNeverRecommended() {
        val device = device(ramGb = 8, abis = listOf("armeabi-v7a"))
        assertFalse(device.supportsLocalEngine)
        assertEquals(
            Double.NEGATIVE_INFINITY,
            ModelFit.score(spec("a", 600_000_000L, 396_705_472L), device),
            0.0,
        )
    }
}
