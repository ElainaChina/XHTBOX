package io.github.sadami3066.sora.localmodel

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 功能一 F1-D 验收：回环 OpenAI 兼容接口（health/models/非流式/SSE/鉴权/错误体）。 */
class OpenAiCompatServerTest {

    private lateinit var engine: LlamaEngineLite
    private lateinit var server: OpenAiCompatServer
    private lateinit var client: OkHttpClient
    private lateinit var baseUrl: String

    @Before
    fun setUp() = runBlocking {
        val model = File.createTempFile("server-model", ".gguf").apply {
            writeText("GGUF")
            deleteOnExit()
        }
        engine = LlamaEngineLite(FakeLlamaBridge(chunks = listOf("你好".toByteArray(), "！".toByteArray())))
        engine.load(model.absolutePath)
        server = OpenAiCompatServer(engine, { "test-model" })
        server.start(0)
        baseUrl = "http://127.0.0.1:${server.boundPort}"
        client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    @After
    fun tearDown() {
        server.stop()
        runBlocking { engine.unload() }
    }

    private fun get(path: String): okhttp3.Response =
        client.newCall(Request.Builder().url(baseUrl + path).build()).execute()

    private fun post(path: String, body: String): okhttp3.Response =
        client.newCall(
            Request.Builder()
                .url(baseUrl + path)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build(),
        ).execute()

    @Test
    fun healthAndModelsDescribeLoadedModel() {
        get("/health").use { response ->
            assertEquals(200, response.code)
            val json = JSONObject(response.body.string())
            assertEquals("ok", json.getString("status"))
            assertEquals("test-model", json.getString("model"))
            assertEquals("fake-backend", json.getString("backend"))
        }
        get("/v1/models").use { response ->
            assertEquals(200, response.code)
            val json = JSONObject(response.body.string())
            assertEquals("test-model", json.getJSONArray("data").getJSONObject(0).getString("id"))
        }
    }

    @Test
    fun chatCompletionReturnsFullText() {
        post(
            "/v1/chat/completions",
            """{"model":"test-model","messages":[{"role":"user","content":"你好"}]}""",
        ).use { response ->
            assertEquals(200, response.code)
            val json = JSONObject(response.body.string())
            val choice = json.getJSONArray("choices").getJSONObject(0)
            assertEquals("你好！", choice.getJSONObject("message").getString("content"))
            assertEquals("stop", choice.getString("finish_reason"))
        }
    }

    @Test
    fun streamingUsesServerSentEvents() {
        post(
            "/v1/chat/completions",
            """{"model":"test-model","stream":true,"messages":[{"role":"user","content":"你好"}]}""",
        ).use { response ->
            assertEquals(200, response.code)
            assertEquals("text/event-stream", response.header("Content-Type")?.substringBefore(';'))
            val body = response.body.string()
            assertTrue(body.contains("data: "))
            assertTrue(body.contains("[DONE]"))
            val content = body.lineSequence()
                .filter { it.startsWith("data: ") && it != "data: [DONE]" }
                .mapNotNull { line ->
                    runCatching {
                        JSONObject(line.removePrefix("data: "))
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("delta")
                            .optString("content")
                    }.getOrNull()
                }
                .joinToString("")
            assertEquals("你好！", content)
        }
    }

    @Test
    fun emptyMessagesRejected() {
        post("/v1/chat/completions", """{"messages":[]}""").use { response ->
            assertEquals(400, response.code)
            assertTrue(response.body.string().contains("messages"))
        }
    }

    @Test
    fun bearerTokenEnforcedWhenConfigured() {
        val secured = OpenAiCompatServer(engine, { "test-model" }, authToken = "secret")
        secured.start(0)
        try {
            val url = "http://127.0.0.1:${secured.boundPort}/health"
            client.newCall(Request.Builder().url(url).build()).execute().use {
                assertEquals(401, it.code)
            }
            client.newCall(
                Request.Builder().url(url).header("Authorization", "Bearer secret").build(),
            ).execute().use {
                assertEquals(200, it.code)
            }
        } finally {
            secured.stop()
        }
    }

    @Test
    fun unknownPathReturns404() {
        get("/v2/unknown").use { response ->
            assertEquals(404, response.code)
            assertTrue(response.body.string().contains("not found"))
        }
    }
}
