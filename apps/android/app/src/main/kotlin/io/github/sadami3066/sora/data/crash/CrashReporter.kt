package io.github.sadami3066.sora.data.crash

import android.app.Application
import android.os.Build
import io.github.sadami3066.sora.BuildConfig
import io.github.sadami3066.sora.data.log.AppLog
import java.io.File

object CrashReporter {
    fun install(application: Application) {
        val store = CrashLogStore(File(application.filesDir, DIRECTORY))
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val handler = Thread.UncaughtExceptionHandler { thread, error ->
            val entry = runCatching {
                store.record(
                    thread = thread,
                    error = error,
                    info = CrashInfo(
                        versionName = BuildConfig.VERSION_NAME,
                        versionCode = BuildConfig.VERSION_CODE.toLong(),
                        device = "${Build.MANUFACTURER} ${Build.MODEL}",
                        androidSdk = Build.VERSION.SDK_INT,
                    ),
                )
            }.getOrNull()
            // 崩溃瞬间的日志尾：内存环同步 dump 到 crash-<时间戳>.logs.jsonl
            runCatching {
                AppLog.onUncaught(
                    thread,
                    error,
                    File(store.crashDirectory(), "crash-${entry?.recordedAt ?: System.currentTimeMillis()}.logs.jsonl"),
                )
            }
            if (previous != null) previous.uncaughtException(thread, error)
        }
        Thread.setDefaultUncaughtExceptionHandler(handler)
    }

    fun storeOf(application: Application): CrashLogStore =
        CrashLogStore(File(application.filesDir, DIRECTORY))

    private const val DIRECTORY = "crash"
}
