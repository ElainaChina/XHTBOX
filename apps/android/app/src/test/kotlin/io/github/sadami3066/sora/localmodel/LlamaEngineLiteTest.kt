package io.github.sadami3066.sora.localmodel

import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 功能一 F1-B 验收：加载/释放、流式拼装（含 UTF-8 跨块）、取消与错误码。 */
class LlamaEngineLiteTest {

    private fun modelFile(): File =
        File.createTempFile("fake-model", ".gguf").apply {
            writeText("GGUF")
            deleteOnExit()
        }

    @Test
    fun loadFailsWhenBinaryMissing() = runBlocking {
        val engine = LlamaEngineLite(FakeLlamaBridge(available = false))
        val result = engine.load(modelFile().absolutePath)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("arm64-v8a") == true)
        assertTrue(engine.state.value is LlamaEngineLite.State.Failed)
    }

    @Test
    fun loadFailsWhenFileMissing() = runBlocking {
        val engine = LlamaEngineLite(FakeLlamaBridge())
        val result = engine.load("/tmp/不存在的模型.gguf")

        assertTrue(result.isFailure)
        assertTrue(engine.state.value is LlamaEngineLite.State.Failed)
    }

    @Test
    fun loadReportsBackendAndUnloadFreesHandle() = runBlocking {
        val bridge = FakeLlamaBridge(backend = "llama.cpp test")
        val engine = LlamaEngineLite(bridge)

        val result = engine.load(modelFile().absolutePath)
        assertTrue(result.isSuccess)
        assertEquals("llama.cpp test", result.getOrNull()?.backend)
        assertTrue(engine.isReady)

        engine.unload()
        assertFalse(engine.isReady)
        assertEquals(1, bridge.freeCount)
        assertTrue(engine.state.value is LlamaEngineLite.State.Unloaded)
    }

    @Test
    fun generateStreamsTokensAcrossUtf8Boundary() = runBlocking {
        val text = "小海兔本地推理"
        val bytes = text.toByteArray()
        // 故意在第 2 个字节处切断一个汉字，模拟 token 把一个字符拆开。
        val bridge = FakeLlamaBridge(
            chunks = listOf(bytes.copyOfRange(0, 2), bytes.copyOfRange(2, bytes.size)),
        )
        val engine = LlamaEngineLite(bridge)
        engine.load(modelFile().absolutePath)

        val chunks = withTimeout(10_000) {
            engine.generate(listOf(LocalChatMessage(LocalChatMessage.USER, "你好"))).toList()
        }
        val output = chunks.filterIsInstance<GenerationChunk.Token>().joinToString("") { it.text }

        assertEquals(text, output)
        assertTrue(chunks.last() is GenerationChunk.Done)
    }

    @Test
    fun generateFailsWithoutLoadedModel() = runBlocking {
        val engine = LlamaEngineLite(FakeLlamaBridge())
        val error = runCatching {
            withTimeout(5_000) {
                engine.generate(listOf(LocalChatMessage(LocalChatMessage.USER, "hi"))).toList()
            }
        }.exceptionOrNull()

        assertTrue(error is LlamaEngineException)
    }

    @Test
    fun cancelProducesCancelledChunk() = runBlocking {
        val bridge = FakeLlamaBridge(
            chunks = List(200) { "字".toByteArray() },
            chunkDelayMs = 10,
        )
        val engine = LlamaEngineLite(bridge)
        engine.load(modelFile().absolutePath)

        val chunks = mutableListOf<GenerationChunk>()
        val job = launch {
            withTimeout(10_000) {
                engine.generate(listOf(LocalChatMessage(LocalChatMessage.USER, "写长文")))
                    .collect { chunks.add(it) }
            }
        }
        Thread.sleep(100)
        engine.cancel()
        job.join()

        assertTrue("未收到取消信号：$chunks", chunks.any { it is GenerationChunk.Cancelled })
        assertTrue(bridge.cancelled)
    }

    @Test
    fun nativeFailureSurfacesLastError() = runBlocking {
        val bridge = FakeLlamaBridge(status = 1)
        val engine = LlamaEngineLite(bridge)
        engine.load(modelFile().absolutePath)

        val error = runCatching {
            withTimeout(5_000) {
                engine.generate(listOf(LocalChatMessage(LocalChatMessage.USER, "hi"))).toList()
            }
        }.exceptionOrNull()

        assertTrue(error is LlamaEngineException)
    }
}
