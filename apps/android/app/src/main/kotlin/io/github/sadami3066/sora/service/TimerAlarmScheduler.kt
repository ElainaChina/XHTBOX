package io.github.sadami3066.sora.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.sadami3066.sora.runtime.Timer

/**
 * Schedules a single Doze-proof [AlarmManager] wakeup for the earliest enabled [Timer].
 * When the alarm fires, [TimerAlarmReceiver] wakes [AgentService] so [TimerService.onSystemWake]
 * delivers overdue timers even when the device was asleep.
 */
object TimerAlarmScheduler {
    const val ACTION_TIMER_ALARM = "io.github.sadami3066.sora.action.TIMER_ALARM"
    private const val REQUEST_CODE = 4201
    private const val MIN_DELAY_MS = 1_000L

    internal fun nextTriggerAtMs(
        timers: List<Timer>,
        nowMs: Long = System.currentTimeMillis(),
    ): Long? {
        val earliest = timers
            .asSequence()
            .filter { it.enabled }
            .mapNotNull { it.nextRunAt }
            .minOrNull()
            ?: return null
        return maxOf(earliest, nowMs + MIN_DELAY_MS)
    }

    fun syncNextAlarm(
        context: Context,
        timers: List<Timer>,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val appContext = context.applicationContext ?: context
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = alarmPendingIntent(appContext)
        val triggerAt = nextTriggerAtMs(timers, nowMs)
        if (triggerAt == null) {
            runCatching { alarmManager.cancel(pendingIntent) }
            return
        }
        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }.onFailure { error ->
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
            Diagnostics.log(appContext, "timer-alarm: exact alarm schedule fallback", error)
        }
    }

    private fun alarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, TimerAlarmReceiver::class.java).setAction(ACTION_TIMER_ALARM)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TimerAlarmScheduler.ACTION_TIMER_ALARM) return
        val appContext = context.applicationContext ?: context
        AgentService.wakeForTimers(appContext)
    }
}
