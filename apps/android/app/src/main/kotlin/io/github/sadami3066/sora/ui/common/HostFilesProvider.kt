package io.github.sadami3066.sora.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.sadami3066.sora.data.HostFiles

internal val LocalHostFiles = staticCompositionLocalOf<HostFiles> { error("HostFiles is not provided") }

@Composable
internal fun ProvideHostFiles(hostFiles: HostFiles, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHostFiles provides hostFiles, content = content)
}
