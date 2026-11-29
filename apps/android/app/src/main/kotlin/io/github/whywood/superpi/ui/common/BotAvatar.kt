package io.github.whywood.superpi.ui.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.whywood.superpi.design.superPiColors
import io.github.whywood.superpi.runtime.RuntimeWorkspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun BotAvatar(
    workspace: RuntimeWorkspace,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    BotAvatar(
        name = workspace.name,
        avatar = workspace.avatar,
        isHome = workspace.isHome,
        modifier = modifier,
        size = size,
    )
}

@Composable
internal fun BotAvatar(
    name: String,
    avatar: String?,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    isHome: Boolean = false,
) {
    val colors = superPiColors()
    val context = LocalContext.current
    val explicitPresetId = BotAvatarPresets.detectPresetId(avatar)
    val hasCustomImage = !avatar.isNullOrBlank() && explicitPresetId == null
    val presetId = explicitPresetId ?: if (!hasCustomImage) {
        BotAvatarPresets.defaultPresetId(name, isHome)
    } else {
        null
    }

    val loadedPreset by produceState<ImageBitmap?>(initialValue = null, presetId, colors.dark) {
        value = if (presetId != null) {
            BotAvatarPresets.loadAssetImageBitmap(context, presetId, colors.dark)
        } else {
            null
        }
    }
    val loadedCustom by produceState<LoadedCustomAvatar?>(initialValue = null, avatar, hasCustomImage) {
        value = if (hasCustomImage) loadAvatarFile(avatar) else null
    }

    if (presetId != null && loadedPreset != null) {
        // Transparent Sora Bot silhouettes render unclipped and slightly larger so their organic shapes breathe cleanly.
        val visualSize = size * 1.18f
        Image(
            bitmap = loadedPreset!!,
            contentDescription = name,
            modifier = modifier.size(visualSize),
            contentScale = ContentScale.Fit,
        )
    } else if (loadedCustom != null) {
        val custom = loadedCustom!!
        if (custom.transparent) {
            val visualSize = size * 1.15f
            Image(
                bitmap = custom.bitmap,
                contentDescription = name,
                modifier = modifier.size(visualSize),
                contentScale = ContentScale.Fit,
            )
        } else {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .border(1.dp, colors.hairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = custom.bitmap,
                    contentDescription = name,
                    modifier = Modifier.size(size).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    } else {
        PiBrandMark(
            size = size,
            modifier = modifier,
            contentDescription = name,
        )
    }
}

private data class LoadedCustomAvatar(
    val bitmap: ImageBitmap,
    val transparent: Boolean,
)

private fun hasTransparentCorners(bitmap: Bitmap): Boolean {
    if (!bitmap.hasAlpha() || bitmap.width < 2 || bitmap.height < 2) return false
    val w = bitmap.width - 1
    val h = bitmap.height - 1
    val corners = intArrayOf(
        bitmap.getPixel(0, 0),
        bitmap.getPixel(w, 0),
        bitmap.getPixel(0, h),
        bitmap.getPixel(w, h),
    )
    return corners.count { AndroidColor.alpha(it) < 24 } >= 3
}

private suspend fun loadAvatarFile(path: String?): LoadedCustomAvatar? {
    val file = path?.takeIf { it.isNotBlank() } ?: return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = if (file.startsWith("data:image/")) {
                val base64Marker = ";base64,"
                val markerIndex = file.indexOf(base64Marker)
                if (markerIndex <= 0) return@runCatching null
                val bytes = java.util.Base64.getDecoder().decode(file.substring(markerIndex + base64Marker.length))
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else {
                BitmapFactory.decodeFile(file)
            } ?: return@runCatching null
            LoadedCustomAvatar(
                bitmap = rawBitmap.asImageBitmap(),
                transparent = hasTransparentCorners(rawBitmap),
            )
        }.getOrNull()
    }
}
