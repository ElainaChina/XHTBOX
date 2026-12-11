package io.github.sadami3066.sora.localmodel

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs

/** 读取本机内存、剩余存储与 CPU ABI，供模型推荐使用。 */
object DeviceProfile {

    fun read(context: Context): ModelFit.Device {
        val app = context.applicationContext
        val activityManager = app.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }
        val storage = runCatching {
            StatFs(app.filesDir.absolutePath).availableBytes
        }.getOrDefault(0L)
        return ModelFit.Device(
            totalRamBytes = memory.totalMem.takeIf { it > 0L } ?: 0L,
            availableStorageBytes = storage,
            abis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
        )
    }
}
