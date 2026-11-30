package io.github.sadami3066.sora.runtime

import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

/**
 * Crash-safe atomic file I/O with explicit `FileChannel.force(true)` and best-effort
 * parent directory sync so sudden power loss cannot leave 0-byte or half-written state files.
 */
object AtomicFileIo {
    fun writeTextAtomicallySync(target: File, content: String, syncParentDir: Boolean = true) {
        writeBytesAtomicallySync(target, content.toByteArray(Charsets.UTF_8), syncParentDir)
    }

    fun writeBytesAtomicallySync(target: File, bytes: ByteArray, syncParentDir: Boolean = true) {
        val parent = target.absoluteFile.parentFile
            ?: throw IllegalStateException("target has no parent directory: ${target.path}")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IllegalStateException("cannot create directory: ${parent.absolutePath}")
        }
        val tmp = File(parent, ".${target.name}.${UUID.randomUUID().toString().replace("-", "").take(10)}.tmp")
        var moved = false
        try {
            FileChannel.open(
                tmp.toPath(),
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE_NEW,
            ).use { channel ->
                val buffer = ByteBuffer.wrap(bytes)
                while (buffer.hasRemaining()) {
                    channel.write(buffer)
                }
                channel.force(true)
            }
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            moved = true
            if (syncParentDir) {
                syncDirectoryBestEffort(parent)
            }
        } finally {
            if (!moved) {
                runCatching { Files.deleteIfExists(tmp.toPath()) }
            }
        }
    }

    fun quarantineCorruptFile(target: File): File? {
        if (!target.isFile) return null
        val parent = target.absoluteFile.parentFile ?: return null
        val base = File(parent, "${target.name}.corrupt")
        val destination = if (!base.exists()) {
            base
        } else {
            var idx = 1
            var candidate = File(parent, "${target.name}.corrupt-$idx")
            while (candidate.exists() && idx < 100) {
                idx++
                candidate = File(parent, "${target.name}.corrupt-$idx")
            }
            candidate
        }
        val renamed = runCatching {
            Files.move(target.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        }.getOrDefault(false)
        return if (renamed) destination else null
    }

    private fun syncDirectoryBestEffort(dir: File) {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        if (os.contains("win")) return
        runCatching {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { channel ->
                channel.force(true)
            }
        }
    }
}
