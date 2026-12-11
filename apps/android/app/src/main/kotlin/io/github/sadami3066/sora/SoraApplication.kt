package io.github.sadami3066.sora

import android.app.Application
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
}
