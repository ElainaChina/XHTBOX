package io.github.sadami3066.sora.plugin

import androidx.annotation.StringRes

interface PluginStrings {
    fun get(@StringRes id: Int): String

    fun get(@StringRes id: Int, vararg args: Any): String
}
