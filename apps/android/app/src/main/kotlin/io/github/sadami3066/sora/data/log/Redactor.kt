package io.github.sadami3066.sora.data.log

/**
 * 脱敏层：在事件进入 sink 之前统一处理（Redactor 在 sink 之前，不指望每个调用点自觉）。
 * 规则：Authorization 头、sk-/ghp_ 前缀密钥、手机号、邮箱、URL token 参数
 * → 替换为「前缀 + **** + 后四位」。
 */
object Redactor {

    private val AUTHORIZATION = Regex("(?i)(authorization\\s*[:=]\\s*)(bearer\\s+)?([A-Za-z0-9._~+\\-/]+=*)")

    private val BEARER_INLINE = Regex("(?i)(bearer\\s+)([A-Za-z0-9._~+\\-/]{12,})")

    private val KEY_PREFIX = Regex("(?i)((?:sk|ghp|github_pat|gsk|xoxb|xoxp|xapp)[\\-_][A-Za-z0-9_\\-]{8,})")

    /** URL query 中的敏感参数名（token/key/secret/passwd/signature 等）。 */
    private val URL_SENSITIVE_PARAM = Regex(
        "(?i)([?&#](?:access_?token|auth|api_?key|apikey|key|secret|token|passwd|password|signature|sign|session_?id|credential)s?=)([^&\\s\"']+)",
    )

    private val PHONE = Regex("(?<!\\d)(1[3-9]\\d{9})(?!\\d)")

    private val EMAIL = Regex("([A-Za-z0-9._%+\\-])[A-Za-z0-9._%+\\-]*(@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,})")

    /** 长随机串兜底：16 位以上混合十六进制/常见 base64 形态的疑似密钥。 */
    private val LONG_SECRET = Regex("(?i)\\b([a-f0-9]{32,}|[A-Za-z0-9_\\-]{40,})\\b")

    fun redact(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = raw
        out = AUTHORIZATION.replace(out) { match ->
            val value = match.groupValues[3]
            match.groupValues[1] + (match.groupValues[2]) + mask(value)
        }
        out = BEARER_INLINE.replace(out) { match -> match.groupValues[1] + mask(match.groupValues[2]) }
        out = KEY_PREFIX.replace(out) { match -> mask(match.groupValues[1]) }
        out = URL_SENSITIVE_PARAM.replace(out) { match -> match.groupValues[1] + mask(match.groupValues[2]) }
        out = PHONE.replace(out) { match -> mask(match.groupValues[1]) }
        out = EMAIL.replace(out) { match -> match.groupValues[1] + "****" + match.groupValues[2] }
        // 长随机串兜底放最后，避免先于结构化规则破坏上下文
        out = LONG_SECRET.replace(out) { match -> mask(match.groupValues[1]) }
        return out
    }

    fun redactThrowable(throwable: Throwable): String =
        redact(runCatching { throwable.stackTraceToString() }.getOrDefault(throwable.javaClass.name))

    private fun mask(value: String): String {
        if (value.length <= 4) return "****"
        val keep = if (value.length <= 8) 2 else 4
        return value.take(minOf(4, value.length - keep)) + "****" + value.takeLast(keep)
    }
}
