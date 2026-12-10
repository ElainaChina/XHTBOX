package io.github.sadami3066.sora.data.log

import io.github.sadami3066.sora.runtime.RuntimeLog
import java.nio.file.Files
import java.nio.file.Path
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 功能二 M1 验收的 JVM 等价物：人为触发多类事件，断言 .jsonl 落盘与
 * logcat 通道（android.util.Log 在 JVM 测试中被 runCatching 保护）内容正确。
 */
class LogSystemTest {

    private lateinit var tmp: Path
    private lateinit var logsDir: Path
    private lateinit var crashDir: Path

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("xhtlog-test")
        logsDir = tmp.resolve("logs")
        crashDir = tmp.resolve("crash")
        AppLog.resetForTest()
    }

    @After
    fun tearDown() {
        AppLog.resetForTest()
        tmp.toFile().deleteRecursively()
    }

    // ── 序列化 ───────────────────────────────────────────────────────

    @Test
    fun `event serializes to parseable jsonl`() {
        val event = LogEvent(
            timestampMs = 1700000000000L,
            level = LogEvent.Level.ERROR,
            module = LogEvent.Module.ENG,
            code = "XHT-ENG-0103",
            message = "模型加载失败：内存不足",
            args = mapOf("可用内存" to "200MB", "需要" to "1GB"),
            traceId = "trace-1",
            stack = "java.lang.RuntimeException: oom\n\tat test",
        )
        val parsed = JSONObject(event.toJsonLine())
        assertEquals("ERROR", parsed.getString("level"))
        assertEquals("ENG", parsed.getString("module"))
        assertEquals("XHT-ENG-0103", parsed.getString("code"))
        assertEquals("模型加载失败：内存不足", parsed.getString("msg"))
        assertEquals("200MB", parsed.getJSONObject("args").getString("可用内存"))
        assertEquals("trace-1", parsed.getString("traceId"))
        assertTrue(parsed.getString("stack").contains("RuntimeException"))
    }

    @Test
    fun `escaping survives quotes and newlines`() {
        val event = LogEvent(
            timestampMs = 1L,
            level = LogEvent.Level.INFO,
            module = LogEvent.Module.SYS,
            code = "XHT-T-0001",
            message = "带 \"引号\" 和\n换行",
        )
        val parsed = JSONObject(event.toJsonLine())
        assertEquals("带 \"引号\" 和\n换行", parsed.getString("msg"))
    }

    // ── 目录 ─────────────────────────────────────────────────────────

    @Test
    fun `catalog lookup knows reserved codes and falls back`() {
        assertEquals("模型加载失败：内存不足", LogCatalog.lookup("XHT-ENG-0103").title)
        assertTrue(LogCatalog.lookup("XHT-ENG-0103").affectsHealth)
        assertTrue(LogCatalog.lookup("XHT-NET-0302").title.contains("下载中断"))
        assertTrue(LogCatalog.lookup("XHT-UNKNOWN-9999").title.contains("未知事件"))
        assertTrue(LogCatalog.all().size >= 10)
    }

    // ── 文件 sink / 落盘 ─────────────────────────────────────────────

    @Test
    fun `ten distinct event codes all land in jsonl`() {
        val pipeline = LogPipeline(JsonlFileSink(logsDir.toFile()), clock = { 1000L })
        val modules = LogEvent.Module.entries
        val levels = listOf(
            LogEvent.Level.FATAL,
            LogEvent.Level.ERROR,
            LogEvent.Level.WARN,
            LogEvent.Level.INFO,
            LogEvent.Level.DEBUG,
        )
        repeat(10) { index ->
            pipeline.submit(
                LogEvent(
                    timestampMs = 1000L,
                    level = levels[index % levels.size],
                    module = modules[index % modules.size],
                    code = "XHT-T-01%02d".format(index),
                    message = "触发事件 $index",
                ),
            )
        }
        pipeline.flushNow()
        val lines = readLines()
        assertEquals(10, lines.size)
        val codes = lines.map { JSONObject(it).getString("code") }.toSet()
        assertEquals(10, codes.size)
    }

    @Test
    fun `same code within rate window is suppressed then summarized`() {
        var now = 1000L
        val pipeline = LogPipeline(JsonlFileSink(logsDir.toFile()), clock = { now })
        fun event() = LogEvent(now, LogEvent.Level.WARN, LogEvent.Module.NET, "XHT-T-0201", "断流重连")
        pipeline.submit(event())
        pipeline.submit(event())
        pipeline.submit(event())
        pipeline.submit(event())
        now += 11_000
        pipeline.submit(event())
        pipeline.flushNow()
        val lines = readLines()
        // 首条 + 窗口后摘要 + 新事件
        assertEquals(3, lines.size)
        val summary = JSONObject(lines[1])
        assertEquals("XHT-T-0201", summary.getString("code"))
        assertEquals(3, summary.getJSONObject("args").getInt("期间重复"))
    }

    @Test
    fun `different tags sharing one code are not cross suppressed`() {
        var now = 1000L
        val pipeline = LogPipeline(JsonlFileSink(logsDir.toFile()), clock = { now })
        repeat(3) { index ->
            pipeline.submit(
                LogEvent(
                    timestampMs = now,
                    level = LogEvent.Level.WARN,
                    module = LogEvent.Module.PVD,
                    code = "XHT-SYS-0402",
                    message = "core 警告 $index",
                    sourceTag = "Tag$index",
                ),
            )
        }
        pipeline.flushNow()
        assertEquals(3, readLines().size)
    }

    @Test
    fun `overflow drops oldest low level events and records counter`() {
        var now = 1000L
        val pipeline = LogPipeline(
            JsonlFileSink(logsDir.toFile()),
            queueCapacity = 2,
            clock = { now },
        )
        repeat(6) { index ->
            pipeline.submit(
                LogEvent(now, LogEvent.Level.INFO, LogEvent.Module.SYS, "XHT-T-03%02d".format(index), "事件$index"),
            )
        }
        pipeline.flushNow()
        val lines = readLines()
        assertTrue(lines.any { it.contains("XHT-SYS-0001") })
        // 6 条提交中 4 条被逐出（e0-e3），幸存 2 条 + 1 条丢弃计数
        val survivorInfos = lines.count { it.contains("XHT-T-03") }
        assertEquals(2, survivorInfos)
        // 内存环不受队列丢弃影响：6 条全部可追溯
        assertEquals(6, pipeline.ringSnapshot().size)
    }

    @Test
    fun `dump sync writes ring to crash file`() {
        val pipeline = LogPipeline(JsonlFileSink(logsDir.toFile()), clock = { 1000L })
        repeat(3) { index ->
            pipeline.submit(
                LogEvent(1000L, LogEvent.Level.ERROR, LogEvent.Module.SYS, "XHT-T-04%02d".format(index), "事前日志$index"),
            )
        }
        val target = crashDir.resolve("crash-42.logs.jsonl").toFile()
        pipeline.dumpSync(target)
        assertTrue(target.isFile)
        assertEquals(3, target.readLines().size)
        assertTrue(target.readText().contains("XHT-T-0402"))
    }

    @Test
    fun `file sink rolls over at size cap`() {
        val sink = JsonlFileSink(logsDir.toFile(), maxFileBytes = 128)
        val bigLine = "x".repeat(64)
        assertTrue(sink.append(listOf(bigLine, bigLine)))
        assertTrue(sink.append(listOf(bigLine, bigLine)))
        val files = logsDir.toFile().listFiles().orEmpty()
        assertTrue(files.size >= 2)
    }

    // ── AppLog 门面 / 桥接 / 崩溃 ────────────────────────────────────

    @Test
    fun `debug events gated by switch`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile(), debug = false)
        AppLog.debug(LogEvent.Module.SYS, "XHT-T-0501", "不应出现")
        AppLog.setDebugEnabled(true)
        AppLog.debug(LogEvent.Module.SYS, "XHT-T-0501", "应当出现")
        val found = awaitFileContains { it.contains("应当出现") }
        assertTrue("debug 事件应落盘", found)
        assertFalse(readLines().any { it.contains("不应出现") })
    }

    @Test
    fun `redaction applied before pipeline`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile())
        AppLog.warn(
            LogEvent.Module.NET,
            "XHT-T-0601",
            "请求失败 token=ghp_ABCDEFGHIJKLMNOPQRSTUVWXYZ123456",
        )
        assertTrue(awaitFileContains { it.contains("ghp_****") })
        assertFalse(readLines().any { it.contains("ABCDEFGHIJKLMNOPQRSTUVWXYZ123456") })
    }

    @Test
    fun `core runtime sink bridges tags into pipeline`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile())
        AppLog.installCoreSink()
        RuntimeLog.info("ProviderCatalog", "snapshot built providers=5")
        assertTrue(awaitFileContains { it.contains("ProviderCatalog") && it.contains("XHT-SYS-0401") })
        val line = readLines().first { it.contains("ProviderCatalog") }
        assertEquals("PVD", JSONObject(line).getString("module"))
    }

    @Test
    fun `uncaught exception emits fatal and dumps crash tail`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile())
        val dumpTarget = crashDir.resolve("crash-1234.logs.jsonl").toFile()
        AppLog.onUncaught(
            Thread.currentThread(),
            RuntimeException("boom with sk-abcdefghijklmnop1234"),
            dumpTarget,
        )
        assertTrue(dumpTarget.isFile)
        val dump = dumpTarget.readText()
        assertTrue(dump.contains("XHT-SYS-0301"))
        assertFalse(dump.contains("sk-abcdefghijklmnop1234"))
        assertTrue(dump.contains("未捕获异常"))
    }

    @Test
    fun `trace ids are unique and serialized`() {
        val a = AppLog.newTraceId()
        val b = AppLog.newTraceId()
        assertNotEquals(a, b)
        AppLog.init(logsDir.toFile(), crashDir.toFile())
        AppLog.info(LogEvent.Module.UPD, "XHT-T-0701", "更新检查", traceId = a)
        assertTrue(awaitFileContains { it.contains(a) })
        val line = readLines().first { it.contains(a) }
        assertNotNull(JSONObject(line).getString("traceId"))
    }

    // ── M2 查看与导出 ────────────────────────────────────────────────

    @Test
    fun `snapshot returns newest first`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile())
        AppLog.info(LogEvent.Module.SYS, "XHT-T-0801", "第一条")
        AppLog.warn(LogEvent.Module.SYS, "XHT-T-0802", "第二条")
        val snapshot = AppLog.snapshot()
        assertEquals("XHT-T-0802", snapshot.first().code)
        assertEquals("XHT-T-0801", snapshot.last().code)
    }

    @Test
    fun `export bundle zips logs and crash with prefixes`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile())
        AppLog.info(LogEvent.Module.SYS, "XHT-T-0803", "打包前落盘")
        assertTrue(awaitFileContains { it.contains("XHT-T-0803") })
        crashDir.toFile().mkdirs()
        crashDir.resolve("app_report-1.txt").toFile().writeText("report")
        val zip = tmp.resolve("bundle.zip").toFile()
        assertTrue(AppLog.exportBundle(zip))
        assertTrue(zip.isFile)
        val names = java.util.zip.ZipFile(zip).use { zf ->
            zf.entries().asSequence().map { it.name }.toList()
        }
        assertTrue(names.any { it.startsWith("logs/") && it.endsWith(".jsonl") })
        assertTrue(names.contains("crash/app_report-1.txt"))
    }

    @Test
    fun `export bundle returns false when no files`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile())
        val zip = tmp.resolve("empty.zip").toFile()
        assertFalse(AppLog.exportBundle(zip))
        assertFalse(zip.isFile)
    }

    // ── 落盘兜底 / M3 埋点 / M5 导出打磨 ─────────────────────────────

    @Test
    fun `file sink falls back when primary directory is not writable`() {
        val blocked = tmp.resolve("blocked").toFile().apply { writeText("not a directory") }
        val fallback = tmp.resolve("fallback").toFile()
        val sink = JsonlFileSink(blocked, fallbackDir = fallback)
        assertTrue(sink.append(listOf("""{"code":"XHT-T-0901"}""")))
        assertTrue(sink.usingFallback())
        val files = fallback.listFiles().orEmpty()
        assertEquals(1, files.size)
        assertTrue(files.single().readText().contains("XHT-T-0901"))
    }

    @Test
    fun `export bundle writes readable txt next to every jsonl`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile(), fallbackDir = tmp.resolve("fallback").toFile())
        AppLog.info(LogEvent.Module.SYS, "XHT-T-0902", "可读文本测试", args = mapOf("键" to "值"))
        assertTrue(awaitFileContains { it.contains("XHT-T-0902") })
        val zip = tmp.resolve("bundle-txt.zip").toFile()
        assertTrue(AppLog.exportBundle(zip))
        val contents = java.util.zip.ZipFile(zip).use { zf ->
            zf.entries().asSequence().associate { entry ->
                entry.name to zf.getInputStream(entry).bufferedReader().readText()
            }
        }
        val txtName = contents.keys.first { it.startsWith("logs/") && it.endsWith(".txt") }
        assertTrue(contents.getValue(txtName).contains("可读文本测试"))
        assertTrue(contents.getValue(txtName).contains("键=值"))
        assertTrue(contents.containsKey("manifest.txt"))
    }

    @Test
    fun `telemetry events bypass rate limit and stay searchable`() {
        AppLog.init(logsDir.toFile(), crashDir.toFile(), fallbackDir = tmp.resolve("fallback").toFile())
        repeat(5) { index ->
            Telemetry.track(Telemetry.Event.CHAT_SEND, mapOf("序号" to index.toString()))
        }
        val deadline = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < deadline &&
            readLines().count { it.contains("XHT-USE-0101") } < 5
        ) {
            Thread.sleep(25)
        }
        assertEquals(5, readLines().count { it.contains("XHT-USE-0101") })
    }

    @Test
    fun `every telemetry code is registered in catalog`() {
        Telemetry.Event.entries.forEach { event ->
            assertTrue("未登记埋点码 ${event.code}", event.known)
            assertEquals(event.label, LogCatalog.lookup(event.code).title)
        }
    }

    // ── helpers ──────────────────────────────────────────────────────

    private fun readLines(): List<String> =
        logsDir.toFile().listFiles().orEmpty()
            .filter { it.name.endsWith(".jsonl") }
            .flatMap { it.readLines() }
            .filter { it.isNotBlank() }

    private fun awaitFileContains(timeoutMs: Long = 5000, predicate: (String) -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (readLines().any(predicate)) return true
            Thread.sleep(25)
        }
        return readLines().any(predicate)
    }
}
