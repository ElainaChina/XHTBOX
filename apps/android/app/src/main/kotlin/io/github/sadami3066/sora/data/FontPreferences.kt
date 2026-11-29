package io.github.sadami3066.sora.data

import android.content.Context
import io.github.sadami3066.sora.design.DdFontStyle
import io.github.sadami3066.sora.design.DdFonts

class FontPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun read(): DdFontStyle = DdFontStyle.fromId(preferences.getString(KEY_FONT_STYLE, null))

    fun save(style: DdFontStyle) {
        preferences.edit().putString(KEY_FONT_STYLE, style.id).apply()
        DdFonts.apply(style)
        DdFonts.preload(appContext)
    }

    companion object {
        private const val FILE_NAME = "font_settings"
        private const val KEY_FONT_STYLE = "font_style"
    }
}
