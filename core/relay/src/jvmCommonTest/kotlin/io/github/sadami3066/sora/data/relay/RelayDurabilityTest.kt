package io.github.sadami3066.sora.data.relay

import io.github.sadami3066.sora.runtime.ConversationSummary
import io.github.sadami3066.sora.ui.chat.testing.FakeAgentRuntime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RelayDurabilityTest {
    private val defaultBots = listOf(RelayBot("home", "PI"))

    @Test
    fun botPromptDeduplicatesByClientRequestId() = runTest {
        val host = FakeAgentRuntime().apply {
            sessions = listOf(ConversationSummary("s-1", "Chat", 100L, "/s1.jsonl", "/home"))
        }
        val sent = mutableListOf<JsonObject>()
        val server = RemoteAgentServer(host, { defaultBots }, { sent.add(it); true }, backgroundScope)
        runCurrent()

        val params = buildJsonObject {
            put("botId", "home")
            put("sessionId", "s-1")
            put("text", "deploy once")
            put("clientRequestId", "req-dedupe-1")
        }

        server.handle(RelayServerFrame.Route(id = "r-1", from = "dev-2", method = "bot.prompt", params = params))
        runCurrent()
        server.handle(RelayServerFrame.Route(id = "r-2", from = "dev-2", method = "bot.prompt", params = params))
        runCurrent()

        assertEquals(listOf("deploy once"), host.sent)
        val okReplies = sent.filter { it["type"]?.jsonPrimitive?.content == "route_ok" }
        assertEquals(2, okReplies.size)
    }

    @Test
    fun botResumeIncludesPositiveHostEpoch() = runTest {
        val host = FakeAgentRuntime().apply {
            sessions = listOf(ConversationSummary("s-1", "Chat", 100L, "/s1.jsonl", "/home"))
        }
        val sent = mutableListOf<JsonObject>()
        val server = RemoteAgentServer(host, { defaultBots }, { sent.add(it); true }, backgroundScope)
        runCurrent()

        server.handle(
            RelayServerFrame.Route(
                id = "r-res",
                from = "dev-2",
                method = "bot.resume",
                params = buildJsonObject {
                    put("botId", "home")
                    put("sessionId", "s-1")
                    put("lastSeq", 0L)
                },
            ),
        )
        runCurrent()

        val ok = sent.first { it["type"]?.jsonPrimitive?.content == "route_ok" }
        val result = ok.getValue("result").jsonObject
        val epoch = result.getValue("hostEpoch").jsonPrimitive.long
        assertTrue("Expected positive hostEpoch in bot.resume response", epoch > 0L)
    }
}
