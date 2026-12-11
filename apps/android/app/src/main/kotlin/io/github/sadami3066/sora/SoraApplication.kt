package io.github.sadami3066.sora

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.os.Build
import io.github.sadami3066.sora.data.crash.CrashReporter
import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogEvent
import io.github.sadami3066.sora.design.DdFonts
import io.github.sadami3066.sora.localmodel.LocalModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File

private val fontWarmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class SoraApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // 日志系统最先启动：崩溃链路与后续所有排障依赖它
        AppLog.init(
            logsDir = File(filesDir, "logs"),
            crashTailDir = File(filesDir, "crash"),
        )
        AppLog.installCoreSink()
        AppLog.info(
            LogEvent.Module.SYS,
            "XHT-SYS-0101",
            "应用启动",
            args = mapOf(
                "版本" to BuildConfig.VERSION_NAME,
                "versionCode" to BuildConfig.VERSION_CODE.toString(),
                "机型" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
                "系统" to "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
            ),
        )
        CrashReporter.install(this)
        reportLastExitReason()
        runCatching { HiddenApiBypass.addHiddenApiExemptions("") }
            .onFailure {
                AppLog.warn(LogEvent.Module.SYS, "XHT-SYS-0003", "HiddenApiBypass 豁免失败", throwable = it)
            }
        LocalModelManager.initialize(this)
        graph = AppGraph(this)
        LocalModelManager.catalogRefresher = { graph.reloadCustomProviders() }
        LocalModelManager.removeStaleProviderEntry()
        DdFonts.apply(graph.fontPreferences.read())
        graph.processRuntime.startAsync()
        fontWarmupScope.launch { DdFonts.preload(this@SoraApplication) }
        AppLog.info(LogEvent.Module.SYS, "XHT-SYS-0102", "启动流程完成")
    }

    /**
     * F2-08：启动时读取最近一次退出原因（ApplicationExitInfo，每次启动最多取 1 条）。
     * 上次为 native crash / 普通崩溃 / 低内存被杀 / ANR 时记入运行日志，API < 30 跳过。
     */
    private fun reportLastExitReason() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val manager = getSystemService(ActivityManager::class.java) ?: return
            val exit = manager.getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull() ?: return
            val reasonLabel: String
            val notable: Boolean
            when (exit.reason) {
                ApplicationExitInfo.REASON_CRASH -> { reasonLabel = "CRASH"; notable = true }
                ApplicationExitInfo.REASON_CRASH_NATIVE -> { reasonLabel = "CRASH_NATIVE"; notable = true }
                ApplicationExitInfo.REASON_LOW_MEMORY -> { reasonLabel = "LOW_MEMORY"; notable = true }
                ApplicationExitInfo.REASON_ANR -> { reasonLabel = "ANR"; notable = true }
                else -> { reasonLabel = exit.reason.toString(); notable = false }
            }
            if (!notable) return
            AppLog.warn(
                LogEvent.Module.SYS,
                "XHT-SYS-0302",
                "上次应用异常退出（ApplicationExitInfo）",
                mapOf(
                    "原因" to "$reasonLabel(${exit.reason})",
                    "描述" to (exit.description?.take(200) ?: ""),
                ),
            )
        }
    }
}
