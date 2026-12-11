package io.github.sadami3066.sora.localmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GgufRemoteSearchTest {

    private val hfHit = GgufRemoteSearch.Hit(
        id = "unsloth/Qwen3.5-4B-GGUF",
        site = GgufRemoteSearch.Site.HF,
        downloads = 1_647_261L,
        updated = "2026-03-02",
        parameterCount = 4_000_000_000L,
        architecture = "qwen35",
    )

    @Test
    fun parsesHuggingFaceSearchAndDropsNonGgufRepos() {
        val body = """
            [
              {"id":"unsloth/Qwen3.5-4B-GGUF","downloads":1647261,"likes":639,
               "lastModified":"2026-03-02T14:08:17.000Z","gated":false,
               "tags":["gguf","text-generation"],"gguf":{"architecture":"qwen35"}},
              {"id":"someone/Model-MNN","downloads":9,"tags":["gguf"]},
              {"id":"someone/Model-litert-lm","downloads":9,"tags":["gguf"]},
              {"id":"someone/Model-safetensors","downloads":9,"tags":["safetensors"]}
            ]
        """.trimIndent()
        val hits = GgufRemoteSearch.parseHfSearch(body)
        assertEquals(1, hits.size)
        assertEquals("unsloth/Qwen3.5-4B-GGUF", hits.single().id)
        assertEquals(1_647_261L, hits.single().downloads)
        assertEquals("2026-03-02", hits.single().updated)
        assertEquals(4_000_000_000L, hits.single().parameterCount)
        assertEquals("qwen35", hits.single().architecture)
    }

    @Test
    fun parsesModelscopeSearchAndKeepsGatedFlag() {
        val body = """
            {"Code":200,"Data":{"Model":{"Models":[
              {"Path":"unsloth","Name":"Qwen3.5-4B-GGUF","Downloads":12,"Stars":1,
               "LastUpdatedTime":1780000000,"ApprovalMode":0,"IsAccessible":1,"Libraries":["gguf"]},
              {"Path":"someone","Name":"Foo-MNN","Downloads":3,"Libraries":["gguf","mnn"]},
              {"Path":"someone","Name":"Bar-GGUF","Downloads":3,"ApprovalMode":1,"Libraries":["gguf"]}
            ]}}}
        """.trimIndent()
        val hits = GgufRemoteSearch.parseMsSearch(body)
        assertEquals(2, hits.size)
        assertEquals("unsloth/Qwen3.5-4B-GGUF", hits.first().id)
        assertTrue(hits.last().gated)
    }

    @Test
    fun parsesTreeAndKeepsLfsSha256() {
        val body = """
            [
              {"type":"file","path":"Qwen3.5-4B-Q4_K_M.gguf","size":100,
               "lfs":{"size":2740937888,"oid":"00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4"}},
              {"type":"file","path":"mmproj-BF16.gguf","size":675568768},
              {"type":"file","path":"README.md","size":5},
              {"type":"directory","path":"sub"}
            ]
        """.trimIndent()
        val tree = GgufRemoteSearch.parseHfTree(body)
        assertEquals(3, tree.size)
        assertEquals(2_740_937_888L, tree.first().second)
        assertEquals("00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4", tree.first().third)
    }

    @Test
    fun groupFiltersProjectorsAndMergesSplitFiles() {
        val entries = listOf(
            Triple("Qwen3.5-4B-Q4_K_M.gguf", 500L, "sha-single"),
            Triple("Qwen3.5-4B-Q5_K_M-00001-of-00002.gguf", 100L, "sha-1"),
            Triple("Qwen3.5-4B-Q5_K_M-00002-of-00002.gguf", 100L, "sha-2"),
            Triple("mmproj-BF16.gguf", 10L, "sha-proj"),
            Triple("README.md", 1L, ""),
        )
        val options = GgufRemoteSearch.group(entries)
        assertEquals(2, options.size)
        val split = options.first { it.splitParts == 2 }
        assertEquals(200L, split.sizeBytes)
        assertEquals("Q5_K_M", split.quant)
        assertEquals("Qwen3.5-4B-Q5_K_M-00001-of-00002.gguf", split.path)
        assertEquals("Q4_K_M", options.first { it.splitParts == 1 }.quant)
    }

    @Test
    fun specForBuildsThreeSourcesWithRealMetadata() {
        val file = GgufRemoteSearch.FileOption(
            path = "Qwen3.5-4B-Q4_K_M.gguf",
            sizeBytes = 2_740_937_888L,
            sha256 = "sha-value",
            quant = "Q4_K_M",
        )
        val spec = GgufRemoteSearch().specFor(hfHit, file)
        assertEquals("remote-unsloth-Qwen3.5-4B-GGUF-Qwen3.5-4B-Q4_K_M", spec.id)
        assertEquals("unsloth/Qwen3.5-4B-GGUF", spec.repoId)
        assertEquals(2_740_937_888L, spec.sizeBytes)
        assertEquals("Q4_K_M", spec.quant)
        assertEquals(3, spec.sources.size)
        assertEquals("hf-mirror", spec.sources[1].id)
        assertTrue(spec.sources[1].url.contains(spec.repoId))
        assertTrue(spec.sources[1].url.contains(file.path))
        assertEquals("sha-value", spec.sources[1].sha256)
    }

    @Test
    fun nameHelpersCoverCommonQuantAndParameterShapes() {
        assertEquals("Q4_K_M", GgufRemoteSearch.quantOf("Qwen3.5-4B-Q4_K_M.gguf"))
        assertEquals("Q4_0", GgufRemoteSearch.quantOf("Hy-MT3-1.8B-Q4_0.gguf"))
        assertEquals("Q8_0", GgufRemoteSearch.quantOf("Model-Q8_0.gguf"))
        assertEquals(null, GgufRemoteSearch.quantOf("Model.gguf"))

        assertEquals(4_000_000_000L, GgufRemoteSearch.parameterCountOf("unsloth/Qwen3.5-4B-GGUF"))
        assertEquals(2_000_000_000L, GgufRemoteSearch.parameterCountOf("unsloth/gemma-4-E2B-it-GGUF"))
        assertEquals(30_000_000_000L, GgufRemoteSearch.parameterCountOf("Qwen3-30B-A3B-GGUF"))
        assertEquals(0L, GgufRemoteSearch.parameterCountOf("unknown/repo"))

        assertEquals("4B", GgufRemoteSearch.parameterLabel(4_000_000_000L))
        assertEquals("1.7B", GgufRemoteSearch.parameterLabel(1_700_000_000L))
        assertEquals("600M", GgufRemoteSearch.parameterLabel(600_000_000L))
        assertEquals("未知", GgufRemoteSearch.parameterLabel(0L))
    }

    @Test
    fun mergeInterleavesSitesByDownloads() {
        val hf = listOf(hfHit, hfHit.copy(id = "a/b-GGUF", downloads = 10))
        val ms = listOf(hfHit.copy(id = "c/d-GGUF", site = GgufRemoteSearch.Site.MS, downloads = 100))
        val merged = GgufRemoteSearch.mergeBySite(hf, ms)
        assertEquals(listOf("unsloth/Qwen3.5-4B-GGUF", "c/d-GGUF", "a/b-GGUF"), merged.map { it.id })
    }
}
