package io.github.sadami3066.sora.vscreen

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualScreenAudioMuterTest {
    @Test
    fun mutePersistsPriorModeAndRestoreAllResetsAndDeletesStateFile() {
        val dir = kotlin.io.path.createTempDirectory("vscreen-audio-muter").toFile()
        try {
            val stateFile = File(dir, "muted.txt")
            val calls = mutableListOf<List<String>>()
            val muter = VirtualScreenAudioMuter(stateFile = stateFile) { cmd ->
                calls += cmd.toList()
                when {
                    cmd.getOrNull(2) == "get" -> 0 to "Uid mode: PLAY_AUDIO: allow"
                    else -> 0 to ""
                }
            }

            assertTrue(muter.mutePackage("com.example.video"))
            assertTrue(stateFile.isFile)
            assertEquals("com.example.video=allow\n", stateFile.readText())
            assertEquals(
                listOf("cmd", "appops", "set", "com.example.video", "PLAY_AUDIO", "ignore"),
                calls.last(),
            )

            // Idempotent repeat mute does not re-query or overwrite prior mode.
            val countBefore = calls.size
            assertTrue(muter.mutePackage("com.example.video"))
            assertEquals(countBefore, calls.size)

            muter.restoreAll()
            assertFalse(stateFile.exists())
            assertEquals(
                listOf("cmd", "appops", "set", "com.example.video", "PLAY_AUDIO", "allow"),
                calls.last(),
            )
            assertTrue(muter.mutedPackages().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun startupRestoresStaleCrashStateFromDisk() {
        val dir = kotlin.io.path.createTempDirectory("vscreen-audio-recover").toFile()
        try {
            val stateFile = File(dir, "muted.txt")
            stateFile.writeText("com.example.music=default\ncom.example.game=allow\n")
            val calls = mutableListOf<List<String>>()
            val muter = VirtualScreenAudioMuter(stateFile = stateFile) { cmd ->
                calls += cmd.toList()
                0 to ""
            }

            muter.restoreStaleFromDisk()

            assertFalse(stateFile.exists())
            assertEquals(
                listOf(
                    listOf("cmd", "appops", "set", "com.example.music", "PLAY_AUDIO", "default"),
                    listOf("cmd", "appops", "set", "com.example.game", "PLAY_AUDIO", "allow"),
                ),
                calls,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun skipsProtectedAndAlreadyIgnoredPackages() {
        val dir = kotlin.io.path.createTempDirectory("vscreen-audio-skip").toFile()
        try {
            val stateFile = File(dir, "muted.txt")
            val calls = mutableListOf<List<String>>()
            val muter = VirtualScreenAudioMuter(stateFile = stateFile) { cmd ->
                calls += cmd.toList()
                0 to "PLAY_AUDIO: ignore"
            }

            assertFalse(muter.mutePackage("com.android.systemui"))
            assertFalse(muter.mutePackage("io.github.sadami3066.sora"))
            assertTrue(calls.isEmpty())

            assertFalse(muter.mutePackage("com.example.already.muted"))
            assertEquals(1, calls.size) // only 'get', no 'set'
            assertFalse(stateFile.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun unmutePackageRestoresSingleAppWhenLandedOnMain() {
        val dir = kotlin.io.path.createTempDirectory("vscreen-audio-single").toFile()
        try {
            val stateFile = File(dir, "muted.txt")
            val calls = mutableListOf<List<String>>()
            val muter = VirtualScreenAudioMuter(stateFile = stateFile) { cmd ->
                calls += cmd.toList()
                if (cmd.getOrNull(2) == "get") 0 to "No operations." else 0 to ""
            }

            assertTrue(muter.mutePackage("com.example.chat"))
            muter.unmutePackage("com.example.chat")

            assertFalse(stateFile.exists())
            assertEquals(
                listOf("cmd", "appops", "set", "com.example.chat", "PLAY_AUDIO", "default"),
                calls.last(),
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}
