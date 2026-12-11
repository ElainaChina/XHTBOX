package io.github.sadami3066.sora.localmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun catalogOnlyContainsVerifiedGgufFiles() {
        assertTrue(ModelCatalog.models.isNotEmpty())
        val ids = ModelCatalog.models.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        ModelCatalog.models.forEach { spec ->
            assertTrue("${spec.id} 不是 GGUF", spec.isGguf)
            assertTrue("${spec.id} 缺少参数规模", spec.parameterCount > 0L)
            assertTrue("${spec.id} 没有下载源", spec.sources.isNotEmpty())
            assertTrue("${spec.id} 体积未核实", spec.sizeBytes > 0L)
            spec.sources.forEach { source ->
                assertEquals("${spec.id}/${source.id} 体积与模型不一致", spec.sizeBytes, source.sizeBytes)
                assertTrue("${spec.id}/${source.id} URL 不含文件名", source.url.contains(spec.fileName))
                assertTrue("${spec.id}/${source.id} URL 不含仓库", source.url.contains(spec.repoId))
                assertTrue(
                    "${spec.id}/${source.id} SHA-256 格式不对",
                    source.sha256.isBlank() || source.sha256.matches(Regex("[0-9a-f]{64}")),
                )
            }
            assertTrue(
                "${spec.id} 的仓库不是 GGUF",
                !spec.repoId.contains("-MNN") && !spec.repoId.contains("litert", ignoreCase = true),
            )
        }
    }

    @Test
    fun hfMirrorAndModelScopeSourcesStayInFallbackOrder() {
        ModelCatalog.models.forEach { spec ->
            val ids = spec.sources.map { it.id }
            assertTrue("${spec.id} 缺少 HuggingFace 源", ids.first() == "huggingface")
            assertTrue("${spec.id} 缺少 hf-mirror 源", ids.contains("hf-mirror"))
            assertTrue(ids.indexOf("hf-mirror") < ids.indexOf("modelscope") || "modelscope" !in ids)
        }
    }

    @Test
    fun remoteSpecRegistersAndResolvesUntilUnregistered() {
        val spec = ModelCatalog.Spec(
            id = "remote-test-model",
            displayName = "Remote Test",
            family = "test",
            parameters = "1B",
            quant = "Q4_K_M",
            fileName = "remote-test.gguf",
            sizeBytes = 1_000L,
            contextLength = 8192,
            descriptionZh = "",
            descriptionEn = "",
            sources = emptyList(),
        )
        assertNull(ModelCatalog.find(spec.id))
        ModelCatalog.register(spec)
        assertSame(spec, ModelCatalog.find(spec.id))
        assertTrue(ModelCatalog.all().any { it.id == spec.id })
        assertEquals(spec, ModelCatalog.findByName("remote-test.gguf"))
        ModelCatalog.unregister(spec.id)
        assertNull(ModelCatalog.find(spec.id))
    }

    @Test
    fun builtInModelsKeepStableIdsForInstalledFiles() {
        assertTrue(ModelCatalog.find("qwen2.5-0.5b-q4") != null)
        assertTrue(ModelCatalog.find("qwen2.5-1.5b-q4") != null)
        assertEquals(
            "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            ModelCatalog.find("qwen2.5-1.5b-q4")?.fileName,
        )
    }
}
