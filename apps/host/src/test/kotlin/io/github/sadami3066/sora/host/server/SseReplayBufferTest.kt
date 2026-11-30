package io.github.sadami3066.sora.host.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SseReplayBufferTest {
    @Test
    fun replaysContiguousFramesSinceLastEventId() {
        val buffer = SseReplayBuffer(hostEpoch = 1001L, capacity = 16)
        buffer.record("busy_changed", """{"busy":true}""", lowPriority = false)
        buffer.record("text_delta", """{"delta":"hi"}""", lowPriority = true)
        buffer.record("busy_changed", """{"busy":false}""", lowPriority = false)

        val result = buffer.replaySince("1001:1")
        assertTrue(result is SseReplayResult.Replay)
        val replay = result as SseReplayResult.Replay
        assertEquals(listOf(2L, 3L), replay.frames.map { it.seq })
        assertEquals(3L, replay.latestSeq)
        assertTrue(replay.frames[0].wireFrame.startsWith("id: 1001:2\nevent: text_delta\n"))
    }

    @Test
    fun triggersResyncOnEpochMismatchOrEviction() {
        val buffer = SseReplayBuffer(hostEpoch = 2002L, capacity = 3)
        repeat(6) { idx ->
            buffer.record("text_delta", """{"i":$idx}""", lowPriority = true)
        }

        val wrongEpoch = buffer.replaySince("9999:5")
        assertTrue(wrongEpoch is SseReplayResult.ResyncRequired)
        assertEquals("epoch_mismatch", (wrongEpoch as SseReplayResult.ResyncRequired).reason)

        val evicted = buffer.replaySince("2002:1")
        assertTrue(evicted is SseReplayResult.ResyncRequired)
        assertEquals("evicted", (evicted as SseReplayResult.ResyncRequired).reason)

        val fresh = buffer.replaySince("2002:4")
        assertTrue(fresh is SseReplayResult.Replay)
        assertEquals(listOf(5L, 6L), (fresh as SseReplayResult.Replay).frames.map { it.seq })

        val atTip = buffer.replaySince("2002:6")
        assertTrue(atTip is SseReplayResult.Replay)
        assertTrue((atTip as SseReplayResult.Replay).frames.isEmpty())

        val noId = buffer.replaySince(null)
        assertTrue(noId is SseReplayResult.NoReplayNeeded)
    }
}
