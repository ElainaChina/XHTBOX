package io.github.sadami3066.sora.localmodel

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 功能一 F1-C 验收：三源换源、断点续传（Range）、大小/哈希/魔数校验、取消。
 * 全部使用本机 HTTP 假源，不依赖外网。
 */
class ModelDownloaderTest {

    private lateinit var root: File
    private lateinit var server: HttpServer
    private lateinit var scope: CoroutineScope
    private lateinit var downloader: ModelDownloader
    private val rangeHeaders = CopyOnWriteArrayList<String>()

    private val payload = ByteArray(64 * 1024) { index ->
        if (index < 4) "GGUF"[index].code.toByte() else ((index * 31) % 251).toByte()
    }
    private val payloadSha = sha256(payload)

    @Before
    fun setUp() {
        root = File.createTempFile("xht-model-dl", "").let { file ->
            file.delete()
            file.mkdirs()
            file
        }
        rangeHeaders.clear()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = Executors.newFixedThreadPool(4)
            createContext("/ok", ::serveFull)
            createContext("/404", ::serveMissing)
            createContext("/bad-sha", ::serveBadSha)
            createContext("/no-magic", ::serveNoMagic)
            createContext("/truncate", ::serveTruncated)
            createContext("/slow", ::serveSlow)
            createContext("/range", ::serveRange)
            start()
        }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        downloader = ModelDownloader(root, OkHttpClient.Builder().build(), scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.stop(0)
        root.deleteRecursively()
    }

    private fun url(path: String): String = "http://127.0.0.1:${server.address.port}$path"

    private fun spec(vararg sources: ModelCatalog.Source): ModelCatalog.Spec = ModelCatalog.Spec(
        id = "test-model",
        displayName = "测试模型",
        family = "test",
        parameters = "0.1B",
        quant = "Q4",
        fileName = "test-model.gguf",
        sizeBytes = payload.size.toLong(),
        contextLength = 1024,
        descriptionZh = "",
        descriptionEn = "",
        sources = sources.toList(),
    )

    private fun source(
        id: String,
        path: String,
        size: Long = payload.size.toLong(),
        sha: String = payloadSha,
    ) = ModelCatalog.Source(id, id, url(path), size, sha)

    @Test
    fun downloadsAndVerifiesFromFirstSource() {
        downloader.start(spec(source("hf", "/ok")))
        val progress = awaitPhase(ModelDownloader.Phase.DONE)

        assertEquals(100, progress.percent)
        val file = File(File(root, "test-model"), "test-model.gguf")
        assertTrue(file.isFile)
        assertEquals(payload.size.toLong(), file.length())
        assertFalse(File(file.parentFile, "test-model.gguf.part").exists())
        assertFalse(File(file.parentFile, "test-model.gguf.part.meta").exists())
    }

    @Test
    fun fallsBackToNextSourceWhenFirstFails() {
        downloader.start(spec(source("dead", "/404"), source("alive", "/ok")))
        val progress = awaitPhase(ModelDownloader.Phase.DONE)

        assertEquals("alive", progress.sourceLabel)
        assertTrue(File(File(root, "test-model"), "test-model.gguf").isFile)
    }

    @Test
    fun resumesWithRangeHeaderAfterInterruptedDownload() {
        // 两个源内容与元数据一致：第一个源只发一半就断开，第二个源应带 Range 续传。
        downloader.start(spec(source("flaky", "/truncate"), source("steady", "/range")))
        awaitPhase(ModelDownloader.Phase.DONE)

        assertTrue("未发送 Range 续传请求：$rangeHeaders", rangeHeaders.isNotEmpty())
        val range = rangeHeaders.last()
        assertTrue("Range 起点应大于 0：$range", range.startsWith("bytes="))
        val offset = range.removePrefix("bytes=").removeSuffix("-").toLong()
        assertTrue("Range 起点应为已下载字节数：$range", offset in 1 until payload.size)

        val file = File(File(root, "test-model"), "test-model.gguf")
        assertEquals(payload.size.toLong(), file.length())
        assertTrue(file.readBytes().contentEquals(payload))
    }

    @Test
    fun failsWhenHashMismatch() {
        val badSpec = spec(
            ModelCatalog.Source("bad", "bad", url("/bad-sha"), payload.size.toLong(), payloadSha),
        )
        downloader.start(badSpec)
        val progress = awaitPhase(ModelDownloader.Phase.FAILED)

        assertTrue(progress.message?.contains("SHA-256") == true)
        assertFalse(File(File(root, "test-model"), "test-model.gguf").exists())
    }

    @Test
    fun downloadsRemoteModelWithoutShaAndStillChecksGgufMagic() {
        // 远程检索可能拿不到 SHA-256：此时只校验体积与 GGUF 魔数，仍应成功。
        downloader.start(spec(source("remote", "/ok", sha = "")))
        val progress = awaitPhase(ModelDownloader.Phase.DONE)

        assertEquals(100, progress.percent)
        assertTrue(File(File(root, "test-model"), "test-model.gguf").isFile)
    }

    @Test
    fun failsWhenFileIsNotGguf() {
        val body = payload.copyOf().also { it[0] = 'X'.code.toByte() }
        val noMagic = ModelCatalog.Source(
            "plain",
            "plain",
            url("/no-magic"),
            body.size.toLong(),
            sha256(body),
        )
        downloader.start(spec(noMagic))
        val progress = awaitPhase(ModelDownloader.Phase.FAILED)

        assertTrue(progress.message?.contains("GGUF") == true)
    }

    @Test
    fun cancelStopsDownload() {
        val slowSpec = ModelCatalog.Spec(
            id = "slow-model",
            displayName = "慢速模型",
            family = "test",
            parameters = "0.1B",
            quant = "Q4",
            fileName = "slow.gguf",
            sizeBytes = payload.size.toLong(),
            contextLength = 1024,
            descriptionZh = "",
            descriptionEn = "",
            sources = listOf(source("slow", "/slow")),
        )
        downloader.start(slowSpec)
        assertTrue(waitFor { downloader.isDownloading(slowSpec.id) })
        downloader.cancel(slowSpec.id)
        val progress = awaitPhaseFor(slowSpec.id, ModelDownloader.Phase.CANCELLED, timeoutMs = 10_000)

        assertEquals(ModelDownloader.Phase.CANCELLED, progress.phase)
    }

    private fun awaitPhase(
        phase: ModelDownloader.Phase,
        timeoutMs: Long = 15_000,
    ): ModelDownloader.Progress = awaitPhaseFor("test-model", phase, timeoutMs)

    private fun awaitPhaseFor(
        modelId: String,
        phase: ModelDownloader.Phase,
        timeoutMs: Long,
    ): ModelDownloader.Progress {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val progress = downloader.progressFor(modelId)
            if (progress.phase == phase) return progress
            if (progress.phase == ModelDownloader.Phase.FAILED && phase != ModelDownloader.Phase.FAILED) {
                throw AssertionError("下载提前失败：${progress.message}")
            }
            Thread.sleep(25)
        }
        throw AssertionError("等待 $phase 超时，当前=${downloader.progressFor(modelId)}")
    }

    private fun waitFor(condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(10)
        }
        return false
    }

    private fun serveFull(exchange: HttpExchange) = exchange.use {
        it.sendResponseHeaders(200, payload.size.toLong())
        it.responseBody.write(payload)
    }

    private fun serveMissing(exchange: HttpExchange) = exchange.use {
        it.sendResponseHeaders(404, -1)
    }

    private fun serveBadSha(exchange: HttpExchange) = exchange.use {
        val body = payload.copyOf().also { bytes -> bytes[bytes.size - 1] = (bytes.last() + 1).toByte() }
        it.sendResponseHeaders(200, body.size.toLong())
        it.responseBody.write(body)
    }

    private fun serveNoMagic(exchange: HttpExchange) = exchange.use {
        val body = payload.copyOf().also { bytes -> bytes[0] = 'X'.code.toByte() }
        it.sendResponseHeaders(200, body.size.toLong())
        it.responseBody.write(body)
    }

    private fun serveTruncated(exchange: HttpExchange) = exchange.use {
        it.sendResponseHeaders(200, payload.size.toLong())
        it.responseBody.write(payload, 0, payload.size / 2)
        it.responseBody.flush()
        // 关闭连接制造“不完整下载”，模拟网络中断。
        it.close()
    }

    private fun serveSlow(exchange: HttpExchange) = exchange.use {
        it.sendResponseHeaders(200, payload.size.toLong())
        val chunk = 512
        var written = 0
        while (written < payload.size) {
            val length = minOf(chunk, payload.size - written)
            it.responseBody.write(payload, written, length)
            it.responseBody.flush()
            written += length
            Thread.sleep(20)
        }
    }

    private fun serveRange(exchange: HttpExchange) = exchange.use {        val header = it.requestHeaders.getFirst("Range")
        if (header != null) rangeHeaders.add(header)
        val offset = header
            ?.removePrefix("bytes=")
            ?.substringBefore('-')
            ?.toLongOrNull()
            ?.coerceIn(0L, payload.size.toLong())
            ?: 0L
        val remaining = (payload.size - offset).toInt()
        if (offset > 0) {
            it.sendResponseHeaders(206, remaining.toLong())
            it.responseHeaders.add("Content-Range", "bytes $offset-${payload.size - 1}/${payload.size}")
            it.responseBody.write(payload, offset.toInt(), remaining)
        } else {
            it.sendResponseHeaders(200, payload.size.toLong())
            it.responseBody.write(payload)
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
