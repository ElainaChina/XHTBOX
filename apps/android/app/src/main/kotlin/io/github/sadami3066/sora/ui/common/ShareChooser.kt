package io.github.sadami3066.sora.ui.common

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import io.github.sadami3066.sora.MainActivity

internal fun shareChooser(context: Context, intent: Intent, title: String): Intent =
    Intent.createChooser(intent, title).apply {
        putExtra(
            Intent.EXTRA_EXCLUDE_COMPONENTS,
            arrayOf(ComponentName(context.packageName, MainActivity::class.java.name)),
        )
    }
