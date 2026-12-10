package io.github.sadami3066.sora.data.log

import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * JSONL 文件 sink：私有目录 files/logs/，按天切分，单文件超 5MB 追加序号轮转。
 * 保留策略：logs/ 与 crash/ 合计超过 [TOTAL_CAP_BYTES] 时删除最旧文件。
 * 任何内部异常静默失败（不抛到业务层），由调用方记录 XHT-SYS-0002。
 */
class JsonlFileSink(
    private val logsDir: File,
    private val crashDir: File? = null,
    private val maxFileBytes: Long = MAX_FILE_BYTES,
    private val totalCapBytes: Long = TOTAL_CAP_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var currentFile: File? = null
    private var currentDay: String = ""
    private var currentWriter: BufferedWriter? = null
    private var currentSize: Long = 0
    private var rollSequence: Int = 0

    /** 追加一批事件；失败返回 false（不抛出）。 */
    fun append(lines: List<String>): Boolean = try {
        synchronized(lock) {
            val writer = ensureWriter() ?: return false
            for (line in lines) {
                writer.write(line)
                writer.write("\n")
                currentSize += line.length + 1
            }
            writer.flush()
            if (currentSize >= maxFileBytes) rollLocked()
            true
        }
    } catch (_: Exception) {
        closeQuietly()
        false
    }

    /** 同步读取今天及轮转序号文件之外不需要——dump 由内存环负责，这里仅提供目录。 */
    fun directory(): File = logsDir

    fun enforceRetention() {
        runCatching { retentionLocked() }
    }

    private fun ensureWriter(): BufferedWriter? {
        val day = dayString(clock())
        if (writerValidFor(day)) return currentWriter
        closeWriterLocked()
        currentDay = day
        rollSequence = 0
        return openLocked(day)
    }

    private fun writerValidFor(day: String): Boolean =
        currentWriter != null && currentFile != null && currentDay == day && currentFile?.isFile == true

    private fun openLocked(day: String): BufferedWriter? {
        val dirReady = runCatching { logsDir.mkdirs() || logsDir.isDirectory }.getOrDefault(false)
        if (!dirReady) return null
        val file = File(logsDir, "app-$day-${"%02d".format(Locale.US, rollSequence)}.jsonl")
        val exists = file.isFile
        val writer = BufferedWriter(
            OutputStreamWriter(FileOutputStream(file, true), StandardCharsets.UTF_8),
            WRITE_BUFFER,
        )
        currentFile = file
        currentSize = if (exists) file.length() else 0
        currentWriter = writer
        return writer
    }

    private fun rollLocked() {
        closeWriterLocked()
        rollSequence += 1
        openLocked(currentDay)
        enforceRetention()
    }

    private fun closeWriterLocked() {
        runCatching { currentWriter?.flush() }
        runCatching { currentWriter?.close() }
        currentWriter = null
        currentFile = null
        currentSize = 0
    }

    private fun closeQuietly() {
        synchronized(lock) { closeWriterLocked() }
    }

    private fun retentionLocked() {
        val candidates = buildList {
            addAll(listFiles(logsDir))
            crashDir?.let { addAll(listFiles(it)) }
        }.filter { it.isFile }
            .sortedBy { it.lastModified() }
        var total = candidates.sumOf { it.length() }
        for (file in candidates) {
            if (total <= totalCapBytes) break
            val size = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) total -= size
        }
    }

    private fun listFiles(dir: File): List<File> =
        runCatching { dir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())

    private fun dayString(timestampMs: Long): String =
        DAY_FORMAT.get()!!.format(Date(timestampMs))

    companion object {
        const val MAX_FILE_BYTES: Long = 5L * 1024L * 1024L
        const val TOTAL_CAP_BYTES: Long = 30L * 1024L * 1024L
        private const val WRITE_BUFFER = 16 * 1024
        private val DAY_FORMAT = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("yyyyMMdd", Locale.US)
        }
    }
}
