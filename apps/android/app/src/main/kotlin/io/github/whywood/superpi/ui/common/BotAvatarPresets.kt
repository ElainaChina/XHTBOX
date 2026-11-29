package io.github.whywood.superpi.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.whywood.superpi.R
import io.github.whywood.superpi.design.DdType
import io.github.whywood.superpi.design.superPiColors
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class BotAvatarPreset(
    val id: String,
    val labelZh: String,
    val labelEn: String,
)

internal object BotAvatarPresets {
    val ALL: List<BotAvatarPreset> = listOf(
        BotAvatarPreset("01-cloud", "云朵", "Cloud"),
        BotAvatarPreset("02-star", "星辰", "Star"),
        BotAvatarPreset("03-house", "小屋", "House"),
        BotAvatarPreset("04-moon", "弯月", "Moon"),
        BotAvatarPreset("05-raindrop", "雨滴", "Raindrop"),
        BotAvatarPreset("06-flower", "花朵", "Flower"),
        BotAvatarPreset("07-heart", "爱心", "Heart"),
        BotAvatarPreset("08-umbrella", "小伞", "Umbrella"),
        BotAvatarPreset("09-bell", "铃铛", "Bell"),
        BotAvatarPreset("10-sailboat", "帆船", "Sailboat"),
        BotAvatarPreset("11-balloon", "气球", "Balloon"),
        BotAvatarPreset("12-leaf", "绿叶", "Leaf"),
    )

    private val PRESET_IDS: Set<String> = ALL.mapTo(HashSet()) { it.id }

    // Matches Web's botAvatarPresets.ts FNV-1a 32-bit hashes of the exact bundled 192x192 transparent RGBA PNG data URLs.
    private val DATA_URL_HASH_TO_ID: Map<String, String> = mapOf(
        "05780f32" to "01-cloud",
        "7d1cc9b0" to "01-cloud",
        "55ff360d" to "02-star",
        "00bb7314" to "02-star",
        "ec1b3b63" to "03-house",
        "e051e181" to "03-house",
        "90b98457" to "04-moon",
        "acf9ca47" to "04-moon",
        "d90ef214" to "05-raindrop",
        "4c64ea0e" to "05-raindrop",
        "72f0e76c" to "06-flower",
        "3aed9c11" to "06-flower",
        "35c317ec" to "07-heart",
        "ea0ab836" to "07-heart",
        "8b634213" to "08-umbrella",
        "0c7bf1e0" to "08-umbrella",
        "cfeaedae" to "09-bell",
        "6b920afc" to "09-bell",
        "c3e47553" to "10-sailboat",
        "f7d97626" to "10-sailboat",
        "6db33c28" to "11-balloon",
        "4886dd65" to "11-balloon",
        "17bfca3e" to "12-leaf",
        "ce4a8670" to "12-leaf",
    )

    private val FILE_OR_URL_REGEX = Regex("""(?:^|[/\\])(?:preset-)?(\d{2}-[a-z]+)-(?:aether|astra)\.png(?:$|\?)""", RegexOption.IGNORE_CASE)
    private val bitmapCache = ConcurrentHashMap<String, ImageBitmap>()

    private fun fnv1a32(input: String): UInt {
        var h = 0x811c9dc5u
        for (i in input.indices) {
            h = h xor input[i].code.toUInt()
            h *= 16777619u
        }
        return h
    }

    internal fun fnv1aHex(input: String): String =
        fnv1a32(input).toString(16).padStart(8, '0')

    fun assetPath(presetId: String, dark: Boolean): String =
        "bots/$presetId-${if (dark) "astra" else "aether"}.png"

    fun defaultPresetId(name: String, isHome: Boolean = false): String {
        if (isHome) return "01-cloud"
        val seed = name.trim().ifEmpty { "bot" }
        val idx = (fnv1a32(seed) % ALL.size.toUInt()).toInt()
        return ALL[idx].id
    }

    fun detectPresetId(avatar: String?): String? {
        val clean = avatar?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean.startsWith("preset:")) {
            val id = clean.removePrefix("preset:")
            return id.takeIf { it in PRESET_IDS }
        }
        val match = FILE_OR_URL_REGEX.find(clean)
        if (match != null) {
            val id = match.groupValues[1].lowercase(Locale.ROOT)
            if (id in PRESET_IDS) return id
        }
        if (clean.startsWith("data:image/png;base64,")) {
            return DATA_URL_HASH_TO_ID[fnv1aHex(clean)]
        }
        return null
    }

    fun loadAssetBytes(context: Context, presetId: String, dark: Boolean): ByteArray? =
        runCatching {
            context.applicationContext.assets.open(assetPath(presetId, dark)).use { it.readBytes() }
        }.getOrNull()

    fun loadAssetDataUrl(context: Context, presetId: String, dark: Boolean): String? {
        val bytes = loadAssetBytes(context, presetId, dark) ?: return null
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)
    }

    fun loadAssetAndroidBitmap(context: Context, presetId: String, dark: Boolean): Bitmap? {
        val bytes = loadAssetBytes(context, presetId, dark) ?: return null
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }

    suspend fun loadAssetImageBitmap(context: Context, presetId: String, dark: Boolean): ImageBitmap? {
        val key = "$presetId:${if (dark) "astra" else "aether"}"
        bitmapCache[key]?.let { return it }
        return withContext(Dispatchers.IO) {
            val decoded = loadAssetAndroidBitmap(context, presetId, dark)?.asImageBitmap()
            if (decoded != null) bitmapCache[key] = decoded
            decoded
        }
    }
}

@Composable
internal fun BotPresetAvatarGrid(
    selectedPresetId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = superPiColors()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isZh = (configuration.locales.get(0) ?: Locale.getDefault()).language.equals("zh", ignoreCase = true)
    val rows = BotAvatarPresets.ALL.chunked(6)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.bot_avatar_presets),
            style = DdType.bodySmall,
            color = colors.inkTertiary,
        )
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowPresets.forEach { preset ->
                        val isSelected = selectedPresetId == preset.id
                        val label = if (isZh) preset.labelZh else preset.labelEn
                        val img by produceState<ImageBitmap?>(initialValue = null, preset.id, colors.dark) {
                            value = BotAvatarPresets.loadAssetImageBitmap(context, preset.id, colors.dark)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) colors.accentSoft else Color.Transparent)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.dp,
                                    color = if (isSelected) colors.accent else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .semantics {
                                    contentDescription = label
                                    selected = isSelected
                                }
                                .clickable(role = Role.Button) { onSelect(preset.id) }
                                .testTag("bot_avatar_preset_${preset.id}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (img != null) {
                                Image(
                                    bitmap = img!!,
                                    contentDescription = null,
                                    modifier = Modifier.size(40.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
