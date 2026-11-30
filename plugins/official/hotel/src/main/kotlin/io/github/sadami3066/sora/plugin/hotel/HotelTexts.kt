package io.github.sadami3066.sora.plugin.hotel

import io.github.sadami3066.sora.plugin.api.LocalizedText
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.api.localizedText

internal fun literal(zh: String, en: String): LocalizedText = localizedText(mapOf("default" to zh, "zh" to zh, "en" to en))

internal fun PluginHost.t(zh: String, en: String): String = text(literal(zh, en))

internal fun PluginHost.tf(zh: String, en: String, vararg args: Any): String = text(literal(zh, en), *args)

internal val STAGE_INSTALL = literal("正在安装酒店服务…", "Installing the hotel service…")
internal val STAGE_UPDATE = literal("正在更新酒店服务…", "Updating the hotel service…")
internal val STAGE_CHECK = literal("正在检查登录状态…", "Checking sign-in status…")
internal val STAGE_LOGIN = literal("正在准备登录…", "Preparing sign-in…")
internal val STAGE_WAITING = literal("等待浏览器授权…", "Waiting for browser authorization…")
internal val STAGE_LOGOUT = literal("正在退出登录…", "Signing out…")
internal val ERROR_UNKNOWN = literal("操作失败，请重试。", "The operation failed; try again.")
internal val ERROR_LOGIN = literal("登录未完成，请重试。", "Sign-in did not complete; try again.")
internal val ERROR_LINUX = literal("需要 Linux 运行环境。", "A Linux environment is required.")
internal val ERROR_COPY = literal("复制失败", "Copy failed")
internal val SNACKBAR_INSTALLED = literal("酒店服务安装完成", "Hotel service installed")
internal val SNACKBAR_UPDATED = literal("酒店服务已更新", "Hotel service updated")
internal val SNACKBAR_LOGGED_IN = literal("酒店账号已登录", "Hotel account signed in")
internal val SNACKBAR_COPIED = literal("授权链接已复制", "Authorization link copied")

private val CANCEL_FEE_FROM = Regex("""^(\d{4}-\d{2}-\d{2}) 起取消扣 (.+)$""")

private val CANCEL_FEE = Regex("""^取消扣 (.+)$""")

internal fun hotelDistanceText(meters: Int?, translate: HotelTranslate): String? {
    val value = meters ?: return null
    return if (value < 1000) {
        translate("$value 米", "$value m")
    } else {
        val kilometers = String.format(java.util.Locale.ROOT, "%.1f", value / 1000.0)
        translate("$kilometers 公里", "$kilometers km")
    }
}

internal fun hotelCancellationText(raw: String?, translate: HotelTranslate): String? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        text == "不可取消" -> translate(text, "Non-refundable")
        text == "可免费取消" -> translate(text, "Free cancellation")
        else -> {
            CANCEL_FEE_FROM.matchEntire(text)?.let { match ->
                return translate(text, "Cancellation fee ${match.groupValues[2]} from ${match.groupValues[1]}")
            }
            CANCEL_FEE.matchEntire(text)?.let { match ->
                return translate(text, "Cancellation fee ${match.groupValues[1]}")
            }
            text
        }
    }
}
