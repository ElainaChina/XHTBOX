package io.github.sadami3066.sora

import android.app.Application
import io.github.sadami3066.sora.data.crash.CrashReporter
import io.github.sadami3066.sora.design.DdFonts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass

private val fontWarmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class SoraApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        runCatching { HiddenApiBypass.addHiddenApiExemptions("") }
        graph = AppGraph(this)
        DdFonts.apply(graph.fontPreferences.read())
        graph.processRuntime.startAsync()
        fontWarmupScope.launch { DdFonts.preload(this@SoraApplication) }
    }
}
