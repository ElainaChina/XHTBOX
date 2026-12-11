package io.github.sadami3066.sora.localmodel

import android.content.Context
import android.content.SharedPreferences
import io.github.sadami3066.sora.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 本地模型的速度档位（参照 IRIDIS 的资源档位语义：档位决定「推理能用多少手机算力」，
 * 而不是限速）。档位只影响加载时的线程数，切换后需重新加载模型才生效。
 */
enum class LocalSpeed(val labelRes: Int, val threadsHint: Int) {
    SAVING(R.string.local_speed_saving, 2),
    BALANCED(R.string.local_speed_balanced, 3),
    FAST(R.string.local_speed_fast, 4);

    /** 实际线程数：上限由档位给出，不超过设备核数，至少 2 条。 */
    fun threads(cores: Int = Runtime.getRuntime().availableProcessors()): Int =
        threadsHint.coerceAtMost(cores.coerceAtLeast(2)).coerceAtLeast(2)

    fun next(): LocalSpeed = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(index: Int): LocalSpeed = entries.getOrElse(index) { FAST }
    }
}

/**
 * 本地模型对话偏好：是否让模型思考、速度档位。
 *
 * - 思考：Qwen3 系支持 `/think`、`/no_think` 软开关。小模型在手机上思考既慢又容易把
 *   `max_tokens` 吃光，默认关闭；用户在输入框里打开后才注入 `/think`。
 * - 速度：见 [LocalSpeed]。
 *
 * 进程内单例，服务端（[OpenAiCompatServer]）与输入框共用同一份值，改动即时生效。
 */
object LocalChatPrefs {

    private const val PREFS = "local_chat_prefs"
    private const val KEY_THINKING = "thinking"
    private const val KEY_SPEED = "speed"

    @Volatile private var prefs: SharedPreferences? = null

    /** 是否允许模型思考（默认关）。 */
    val thinking = MutableStateFlow(false)

    /** 当前速度档位（默认极速，与旧行为「核数上限 4」一致）。 */
    val speed = MutableStateFlow(LocalSpeed.FAST)

    fun initialize(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val opened = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = opened
            thinking.value = opened.getBoolean(KEY_THINKING, false)
            speed.value = LocalSpeed.of(opened.getInt(KEY_SPEED, LocalSpeed.FAST.ordinal))
        }
    }

    fun setThinking(enabled: Boolean) {
        thinking.value = enabled
        prefs?.edit()?.putBoolean(KEY_THINKING, enabled)?.apply()
    }

    fun toggleThinking(): Boolean {
        val next = !thinking.value
        setThinking(next)
        return next
    }

    fun setSpeed(value: LocalSpeed) {
        speed.value = value
        prefs?.edit()?.putInt(KEY_SPEED, value.ordinal)?.apply()
    }

    fun cycleSpeed(): LocalSpeed {
        val next = speed.value.next()
        setSpeed(next)
        return next
    }
}