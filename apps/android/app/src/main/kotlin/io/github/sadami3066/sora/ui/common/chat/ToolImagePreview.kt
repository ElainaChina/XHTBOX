package io.github.sadami3066.sora.ui.common.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.design.DdAlpha
import io.github.sadami3066.sora.design.DdIcon
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdMotion
import io.github.sadami3066.sora.design.DdPressable
import io.github.sadami3066.sora.design.DdSpacing
import io.github.sadami3066.sora.design.DdSpinner
import io.github.sadami3066.sora.design.LocalDdMotionEnabled
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.runtime.ToolResultPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun ToolResultPayload?.imageBlocks(): List<ToolResultPayload.Block.Image> = when (this) {
    is ToolResultPayload.Blocks -> blocks
        .filterIsInstance<ToolResultPayload.Block.Image>()
        .filter { it.data.isNotBlank() }
        .take(MAX_TOOL_PREVIEW_IMAGES)
    else -> emptyList()
}

@Composable
internal fun ToolImageThumbnailRow(
    toolId: Long,
    images: List<ToolResultPayload.Block.Image>,
    modifier: Modifier = Modifier,
) {
    var enlarged by remember { mutableStateOf<ToolResultPayload.Block.Image?>(null) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(DdSpacing.Sm),
    ) {
        images.forEachIndexed { index, image ->
            ToolImageThumbnail(
                image = image,
                testTag = "tool_image_thumb_${toolId}_$index",
                onClick = { enlarged = image },
            )
        }
    }

    enlarged?.let { target ->
        ToolImageLightboxDialog(
            image = target,
            onDismiss = { enlarged = null },
        )
    }
}

@Composable
private fun ToolImageThumbnail(
    image: ToolResultPayload.Block.Image,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = soraColors()
    val motionEnabled = LocalDdMotionEnabled.current
    val shape = RoundedCornerShape(10.dp)
    val cacheKey = remember(image.mimeType, image.data.length, System.identityHashCode(image.data)) {
        toolImageCacheKey(image.data, THUMBNAIL_MAX_PX)
    }
    val cached = remember(cacheKey) { ToolImageBitmapCache.get(cacheKey) }
    val loaded by produceState<CachedToolImage?>(initialValue = cached, cacheKey) {
        if (cached != null) {
            value = cached
            return@produceState
        }
        // Let the parent expand animation render its initial frames before decoding base64 off-thread.
        withFrameNanos { }
        withFrameNanos { }
        value = decodeToolImageBitmap(
            raw = image.data,
            maxDimension = THUMBNAIL_MAX_PX,
            cacheKey = cacheKey,
        )
    }
    val ready = loaded
    val imageAlpha by animateFloatAsState(
        targetValue = if (ready != null) 1f else 0f,
        animationSpec = if (motionEnabled && cached == null) tween(DdMotion.FAST, easing = DdMotion.EaseOut) else snap(),
        label = "tool-thumb-alpha",
    )
    Box(
        modifier = Modifier
            .height(88.dp)
            .widthIn(min = 68.dp, max = 148.dp)
            .clip(shape)
            .background(colors.wash)
            .border(0.75.dp, colors.hairline.copy(alpha = DdAlpha.Hairline), shape)
            .clickable(
                role = Role.Image,
                onClickLabel = stringResource(R.string.chat_process_tool_image_zoom),
                onClick = onClick,
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        if (ready != null) {
            Image(
                bitmap = ready.imageBitmap,
                contentDescription = stringResource(R.string.chat_process_tool_image_zoom),
                modifier = Modifier
                    .height(88.dp)
                    .widthIn(min = 68.dp, max = 148.dp)
                    .graphicsLayer { alpha = imageAlpha },
                contentScale = ContentScale.Crop,
            )
        } else {
            DdIcon(
                icon = DdIcons.Image,
                tint = colors.inkTertiary,
                size = 18.dp,
            )
        }
    }
}

@Composable
private fun ToolImageLightboxDialog(
    image: ToolResultPayload.Block.Image,
    onDismiss: () -> Unit,
) {
    val fullKey = remember(image.mimeType, image.data.length, System.identityHashCode(image.data)) {
        toolImageCacheKey(image.data, FULLSCREEN_MAX_PX)
    }
    val loaded by produceState<CachedToolImage?>(initialValue = null, fullKey) {
        value = decodeToolImageBitmap(
            raw = image.data,
            maxDimension = FULLSCREEN_MAX_PX,
            cacheKey = null,
        )
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale <= 1.01f) Offset.Zero else offset + panChange
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (scale <= 1.01f) onDismiss() },
                        onDoubleTap = {
                            if (scale > 1.05f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            val ready = loaded
            if (ready != null) {
                Image(
                    bitmap = ready.imageBitmap,
                    contentDescription = stringResource(R.string.chat_process_tool_image_preview),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .transformable(state = transformState),
                    contentScale = ContentScale.Fit,
                )
            } else {
                DdSpinner(size = 24.dp, strokeWidth = 2.dp, color = Color.White.copy(alpha = 0.8f))
            }

            DdPressable(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(DdSpacing.Md)
                    .size(44.dp)
                    .testTag("tool_image_lightbox_close"),
                shape = CircleShape,
                background = Color.Black.copy(alpha = 0.55f),
                contentDescription = stringResource(R.string.chat_process_tool_image_close),
            ) {
                DdIcon(
                    icon = DdIcons.Close,
                    tint = Color.White,
                    size = 20.dp,
                )
            }
        }
    }
}

internal fun toolImageCacheKey(raw: String, maxDimension: Int): String {
    val len = raw.length
    val head = if (len <= 48) raw else raw.substring(0, 48)
    val tail = if (len <= 48) "" else raw.substring(len - 48)
    return "$len:$maxDimension:$head:$tail"
}

private suspend fun decodeToolImageBitmap(
    raw: String,
    maxDimension: Int,
    cacheKey: String?,
): CachedToolImage? {
    if (cacheKey != null) {
        ToolImageBitmapCache.get(cacheKey)?.let { return it }
    }
    return withContext(Dispatchers.IO) {
        val base64 = if (raw.startsWith("data:", ignoreCase = true)) {
            val idx = raw.indexOf("base64,", ignoreCase = true)
            if (idx >= 0) raw.substring(idx + 7) else raw
        } else {
            raw
        }
        val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return@withContext null
        if (bytes.isEmpty()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val decoded: Bitmap = runCatching {
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }.getOrNull() ?: return@withContext null
        val wrapped = CachedToolImage(
            imageBitmap = decoded.asImageBitmap(),
            byteCount = decoded.byteCount.coerceAtLeast(1),
        )
        if (cacheKey != null) {
            ToolImageBitmapCache.put(cacheKey, wrapped)
        }
        wrapped
    }
}

private data class CachedToolImage(
    val imageBitmap: ImageBitmap,
    val byteCount: Int,
)

private const val MAX_TOOL_PREVIEW_IMAGES = 4
private const val THUMBNAIL_MAX_PX = 288
private const val FULLSCREEN_MAX_PX = 2048
private const val TOOL_IMAGE_CACHE_BYTES = 6 * 1024 * 1024

private object ToolImageBitmapCache {
    private val cache = object : LruCache<String, CachedToolImage>(TOOL_IMAGE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: CachedToolImage): Int = value.byteCount
    }

    fun get(key: String): CachedToolImage? = cache.get(key)

    fun put(key: String, image: CachedToolImage) {
        cache.put(key, image)
    }
}
