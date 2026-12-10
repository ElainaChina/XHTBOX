package io.github.sadami3066.sora.localmodel

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.sadami3066.sora.MainActivity
import io.github.sadami3066.sora.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 本地模型前台服务：加载当前模型并托管 OpenAI 兼容 HTTP 服务。
 * 通知常驻，用户可随时停止；服务停止时释放引擎，避免占用内存。
 */
class LocalModelService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        LocalModelManager.initialize(this)
        createChannel()
        startForegroundCompat(getString(R.string.local_model_notice_loading))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        scope.launch {
            val result = LocalModelManager.serveActive()
            result.onSuccess { port ->
                updateNotification(getString(R.string.local_model_notice_running, port))
            }.onFailure { error ->
                val message = error.message ?: "unknown error"
                LocalModelManager.lastError.value = message
                updateNotification(getString(R.string.local_model_notice_error, message))
                delay(3000)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        LocalModelManager.stopServing()
        LocalModelManager.engine.cancel()
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(3000) { LocalModelManager.engine.unload() }
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun shutdown() {
        LocalModelManager.stopServing()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundCompat(text: String) {
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(text), type)
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification_local_model)
        .setContentTitle(getString(R.string.local_model_title))
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setContentIntent(openAppIntent())
        .addAction(0, getString(R.string.local_model_notice_stop), stopIntent())
        .build()

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun stopIntent(): PendingIntent = PendingIntent.getService(
        this,
        1,
        Intent(this, LocalModelService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.local_model_notice_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "io.github.sadami3066.sora.LOCAL_MODEL_START"
        const val ACTION_STOP = "io.github.sadami3066.sora.LOCAL_MODEL_STOP"
        private const val CHANNEL_ID = "local_model_service"
        private const val NOTIFICATION_ID = 4301
    }
}
