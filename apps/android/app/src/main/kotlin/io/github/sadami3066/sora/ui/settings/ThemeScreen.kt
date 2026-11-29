package io.github.sadami3066.sora.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.design.DdGroupCard
import io.github.sadami3066.sora.design.DdIcon
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdPressable
import io.github.sadami3066.sora.design.DdRowDivider
import io.github.sadami3066.sora.design.DdSectionLabel
import io.github.sadami3066.sora.design.DdSegmentedControl
import io.github.sadami3066.sora.design.DdSpacing
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.theme.ThemeAppearanceMode
import io.github.sadami3066.sora.theme.ThemeChoice
import io.github.sadami3066.sora.theme.ThemeOption
import io.github.sadami3066.sora.theme.ThemeSource
import io.github.sadami3066.sora.ui.common.ThemeMiniPreview

@Composable
fun ThemeScreen(
    builtIn: List<ThemeOption>,
    fromPlugins: List<ThemeOption>,
    current: ThemeChoice,
    appearance: ThemeAppearanceMode,
    onSelectAppearance: (ThemeAppearanceMode) -> Unit,
    onBack: () -> Unit,
    onSelect: (ThemeChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = soraColors()
    val systemLabel = stringResource(R.string.settings_theme_appearance_system)
    val lightLabel = stringResource(R.string.settings_theme_appearance_light)
    val darkLabel = stringResource(R.string.settings_theme_appearance_dark)
    DdPageScaffold(
        modifier = modifier.testTag("theme_settings"),
        topBar = {
            DdIconButton(
                icon = DdIcons.ArrowLeft,
                onClick = onBack,
                contentDescription = stringResource(R.string.settings_back),
                tint = colors.ink,
                iconSize = 21.dp,
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DdSpacing.ScreenHorizontal),
        ) {
            Text(
                text = stringResource(R.string.settings_theme),
                style = DdType.pageTitle,
                color = colors.ink,
            )
            Spacer(Modifier.height(DdSpacing.Xl))
            DdSectionLabel(
                stringResource(R.string.settings_theme_appearance),
                Modifier.padding(start = DdSpacing.Xs),
            )
            Spacer(Modifier.height(DdSpacing.Sm))
            DdSegmentedControl(
                options = ThemeAppearanceMode.entries,
                selected = appearance,
                onSelect = onSelectAppearance,
                enabled = current !is ThemeChoice.Pack,
            ) { mode ->
                when (mode) {
                    ThemeAppearanceMode.SYSTEM -> systemLabel
                    ThemeAppearanceMode.LIGHT -> lightLabel
                    ThemeAppearanceMode.DARK -> darkLabel
                }
            }
            Spacer(Modifier.height(22.dp))
            DdSectionLabel(
                stringResource(R.string.settings_theme_builtin),
                Modifier.padding(start = DdSpacing.Xs),
            )
            Spacer(Modifier.height(DdSpacing.Sm))
            BuiltInThemeGrid(
                options = builtIn,
                current = current,
                onSelect = onSelect,
            )
            Spacer(Modifier.height(22.dp))
            DdSectionLabel(
                stringResource(R.string.settings_theme_from_plugins),
                Modifier.padding(start = DdSpacing.Xs),
            )
            Spacer(Modifier.height(DdSpacing.Sm))
            if (fromPlugins.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_theme_empty),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = DdSpacing.Sm),
                    style = DdType.bodySmall,
                    color = colors.inkTertiary,
                )
            } else {
                DdGroupCard {
                    fromPlugins.forEachIndexed { index, option ->
                        if (index > 0) DdRowDivider(leadingInset = DdSpacing.RowHorizontal)
                        ThemeRow(
                            option = option,
                            selected = option.id == current,
                            onClick = { onSelect(option.id) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(DdSpacing.Huge))
        }
    }
}

@Composable
private fun BuiltInThemeGrid(
    options: List<ThemeOption>,
    current: ThemeChoice,
    onSelect: (ThemeChoice) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEach { option ->
                    ThemeGridCard(
                        option = option,
                        selected = option.id == current,
                        onClick = { onSelect(option.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ThemeGridCard(
    option: ThemeOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = soraColors()
    val preview = option.colors
    val currentLabel = stringResource(R.string.settings_theme_current)
    val cardShape = RoundedCornerShape(16.dp)
    val previewShape = RoundedCornerShape(11.dp)
    val cardBorderWidth = if (selected) 1.5.dp else 0.75.dp
    val cardBorderColor = if (selected) colors.accent else colors.hairline
    DdPressable(
        onClick = onClick,
        modifier = modifier
            .testTag("theme_card_${option.id.key}")
            .semantics { this.selected = selected },
        shape = cardShape,
        contentDescription = if (selected) "${option.label} $currentLabel" else option.label,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.surface)
                .border(cardBorderWidth, cardBorderColor, cardShape)
                .padding(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(previewShape)
                    .background(preview.paper)
                    .border(0.75.dp, preview.hairline, previewShape),
            ) {
                ThemeCardAtmospherePreview(
                    choice = option.id,
                    dark = preview.dark,
                    modifier = Modifier.fillMaxSize(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.5.dp)) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(preview.codeKeyword))
                            Box(Modifier.size(5.dp).clip(CircleShape).background(preview.codeString))
                            Box(Modifier.size(5.dp).clip(CircleShape).background(preview.codeFunction))
                        }
                        Box(
                            Modifier
                                .width(18.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(preview.ink.copy(alpha = 0.72f)),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.56f)
                                .height(11.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(preview.userBubble)
                                .border(0.75.dp, preview.userBubbleBorder, RoundedCornerShape(5.dp)),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.54f)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(preview.inkSecondary.copy(alpha = 0.65f)),
                        )
                        Box(
                            Modifier
                                .width(16.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(preview.accent),
                        )
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = option.label,
                        style = DdType.label.copy(
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = secondaryLabel(option),
                        style = DdType.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                        color = colors.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        DdIcon(icon = DdIcons.Check, tint = colors.onAccent, size = 12.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeRow(
    option: ThemeOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = soraColors()
    val currentLabel = stringResource(R.string.settings_theme_current)
    DdPressable(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RectangleShape,
        contentDescription = if (selected) "${option.label} $currentLabel" else option.label,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = DdSpacing.RowHorizontal, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThemeMiniPreview(
                preview = option.colors,
                selected = selected,
                selectedBorder = colors.accent,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = option.label,
                    style = DdType.body,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = secondaryLabel(option),
                    style = DdType.chip,
                    color = colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Spacer(Modifier.width(DdSpacing.Md))
                DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp)
            }
        }
    }
}

@Composable
private fun ThemeCardAtmospherePreview(
    choice: ThemeChoice,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    if (choice == ThemeChoice.Minimal || choice is ThemeChoice.Pack) return
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        when (choice) {
            ThemeChoice.Pi -> if (dark) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF38BDF8).copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(w * 0.80f, h * 0.16f),
                        radius = w * 0.62f,
                    ),
                    center = Offset(w * 0.80f, h * 0.16f),
                    radius = w * 0.62f,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF818CF8).copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(w * 0.20f, h * 0.24f),
                        radius = w * 0.54f,
                    ),
                    center = Offset(w * 0.20f, h * 0.24f),
                    radius = w * 0.54f,
                )
                // Miniature 4-point star sparkle
                val sx = w * 0.78f
                val sy = h * 0.26f
                val sr = 4.2.dp.toPx()
                val star = Path().apply {
                    moveTo(sx, sy - sr)
                    quadraticTo(sx + sr * 0.18f, sy - sr * 0.18f, sx + sr, sy)
                    quadraticTo(sx + sr * 0.18f, sy + sr * 0.18f, sx, sy + sr)
                    quadraticTo(sx - sr * 0.18f, sy + sr * 0.18f, sx - sr, sy)
                    quadraticTo(sx - sr * 0.18f, sy - sr * 0.18f, sx, sy - sr)
                    close()
                }
                drawPath(star, Color(0xFFE0F2FE).copy(alpha = 0.88f))
                listOf(
                    Offset(w * 0.18f, h * 0.26f),
                    Offset(w * 0.46f, h * 0.16f),
                    Offset(w * 0.34f, h * 0.56f),
                    Offset(w * 0.64f, h * 0.48f),
                ).forEach { pt ->
                    drawCircle(Color(0xFFE0F2FE).copy(alpha = 0.72f), radius = 1.dp.toPx(), center = pt)
                }
            } else {
                // Crystal sky zenith wash + sculpted pure-white cumulus cloud (zero yellow)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFFBFDBFE).copy(alpha = 0.58f),
                        0.48f to Color(0xFFDBEAFE).copy(alpha = 0.22f),
                        1f to Color.Transparent,
                    ),
                )
                val cloud = Path().apply {
                    moveTo(-w * 0.05f, h * 0.78f)
                    cubicTo(w * 0.05f, h * 0.52f, w * 0.22f, h * 0.46f, w * 0.34f, h * 0.56f)
                    cubicTo(w * 0.42f, h * 0.34f, w * 0.64f, h * 0.32f, w * 0.74f, h * 0.48f)
                    cubicTo(w * 0.86f, h * 0.44f, w * 0.98f, h * 0.54f, w * 1.06f, h * 0.72f)
                    lineTo(w * 1.06f, h)
                    lineTo(-w * 0.05f, h)
                    close()
                }
                drawPath(cloud, Color.White.copy(alpha = 0.94f))
                drawPath(
                    cloud,
                    color = Color(0xFF93C5FD).copy(alpha = 0.34f),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            ThemeChoice.Oceanic -> if (dark) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFF0E495C).copy(alpha = 0.55f),
                        0.6f to Color.Transparent,
                    ),
                )
                val shaft = Path().apply {
                    moveTo(w * 0.54f, 0f)
                    lineTo(w * 0.74f, 0f)
                    lineTo(w * 0.56f, h * 0.72f)
                    lineTo(w * 0.38f, h * 0.72f)
                    close()
                }
                drawPath(shaft, Color(0xFF2DD4BF).copy(alpha = 0.14f))
                val wave = Path().apply {
                    moveTo(0f, h * 0.72f)
                    cubicTo(w * 0.30f, h * 0.56f, w * 0.66f, h * 0.86f, w, h * 0.68f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(wave, Color(0xFF14B8A6).copy(alpha = 0.22f))
                val crest = Path().apply {
                    moveTo(0f, h * 0.72f)
                    cubicTo(w * 0.30f, h * 0.56f, w * 0.66f, h * 0.86f, w, h * 0.68f)
                }
                drawPath(crest, Color(0xFF5EEAD4).copy(alpha = 0.48f), style = Stroke(1.1.dp.toPx()))
                listOf(
                    Offset(w * 0.24f, h * 0.44f),
                    Offset(w * 0.72f, h * 0.34f),
                    Offset(w * 0.56f, h * 0.56f),
                ).forEach { pt ->
                    drawCircle(Color(0xFF5EEAD4).copy(alpha = 0.72f), radius = 1.2.dp.toPx(), center = pt)
                }
            } else {
                // Sunlit sea-glass wash + diagonal caustic ray + layered turquoise wave contours
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFFA7F3D0).copy(alpha = 0.28f),
                        0.55f to Color(0xFFCCFBF1).copy(alpha = 0.12f),
                        1f to Color.Transparent,
                    ),
                )
                val ray = Path().apply {
                    moveTo(w * 0.58f, 0f)
                    lineTo(w * 0.78f, 0f)
                    lineTo(w * 0.54f, h * 0.68f)
                    lineTo(w * 0.36f, h * 0.68f)
                    close()
                }
                drawPath(ray, Color(0xFF2DD4BF).copy(alpha = 0.16f))
                val backWave = Path().apply {
                    moveTo(0f, h * 0.64f)
                    cubicTo(w * 0.28f, h * 0.50f, w * 0.64f, h * 0.76f, w, h * 0.58f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(backWave, Color(0xFF5EEAD4).copy(alpha = 0.26f))
                val frontWave = Path().apply {
                    moveTo(0f, h * 0.78f)
                    cubicTo(w * 0.34f, h * 0.64f, w * 0.68f, h * 0.88f, w, h * 0.74f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(frontWave, Color(0xFF0D9488).copy(alpha = 0.18f))
                val crest = Path().apply {
                    moveTo(0f, h * 0.64f)
                    cubicTo(w * 0.28f, h * 0.50f, w * 0.64f, h * 0.76f, w, h * 0.58f)
                }
                drawPath(crest, Color(0xFF0D9488).copy(alpha = 0.42f), style = Stroke(1.dp.toPx()))
            }

            ThemeChoice.TokyoNight -> if (dark) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFBB9AF7).copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(w * 0.72f, h * 0.84f),
                        radius = w * 0.68f,
                    ),
                    center = Offset(w * 0.72f, h * 0.84f),
                    radius = w * 0.68f,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFF7768E).copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(w * 0.28f, h * 0.86f),
                        radius = w * 0.58f,
                    ),
                    center = Offset(w * 0.28f, h * 0.86f),
                    radius = w * 0.58f,
                )
                // Minimalist Tokyo skyline + spire silhouette
                val skyColor = Color(0xFF0E1020).copy(alpha = 0.85f)
                drawRect(skyColor, Offset(w * 0.08f, h * 0.66f), Size(w * 0.14f, h * 0.34f))
                drawRect(skyColor, Offset(w * 0.26f, h * 0.56f), Size(w * 0.12f, h * 0.44f))
                drawRect(skyColor, Offset(w * 0.60f, h * 0.60f), Size(w * 0.14f, h * 0.40f))
                drawRect(skyColor, Offset(w * 0.78f, h * 0.52f), Size(w * 0.14f, h * 0.48f))
                val spire = Path().apply {
                    moveTo(w * 0.48f, h * 0.36f)
                    lineTo(w * 0.53f, h)
                    lineTo(w * 0.43f, h)
                    close()
                }
                drawPath(spire, skyColor)
                // Gossamer diagonal rain streaks
                listOf(
                    Offset(w * 0.20f, h * 0.14f),
                    Offset(w * 0.56f, h * 0.12f),
                    Offset(w * 0.82f, h * 0.18f),
                ).forEach { pt ->
                    drawLine(
                        color = Color(0xFF7AA2F7).copy(alpha = 0.34f),
                        start = pt,
                        end = Offset(pt.x - 4.dp.toPx(), pt.y + 12.dp.toPx()),
                        strokeWidth = 0.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            } else {
                // Crisp indigo stationery sky + diagonal glass-tower shafts + subtle Tokyo skyline
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFFC7D2FE).copy(alpha = 0.42f),
                        0.55f to Color(0xFFE0E7FF).copy(alpha = 0.16f),
                        1f to Color.Transparent,
                    ),
                )
                val shaft = Path().apply {
                    moveTo(w * 0.62f, 0f)
                    lineTo(w * 0.82f, 0f)
                    lineTo(w * 0.58f, h * 0.72f)
                    lineTo(w * 0.42f, h * 0.72f)
                    close()
                }
                drawPath(shaft, Color(0xFF6366F1).copy(alpha = 0.10f))
                val skyFill = Color(0xFF4F46E5).copy(alpha = 0.15f)
                drawRect(skyFill, Offset(w * 0.08f, h * 0.68f), Size(w * 0.14f, h * 0.32f))
                drawRect(skyFill, Offset(w * 0.26f, h * 0.58f), Size(w * 0.12f, h * 0.42f))
                drawRect(skyFill, Offset(w * 0.62f, h * 0.62f), Size(w * 0.12f, h * 0.38f))
                drawRect(skyFill, Offset(w * 0.78f, h * 0.54f), Size(w * 0.14f, h * 0.46f))
                val spire = Path().apply {
                    moveTo(w * 0.48f, h * 0.38f)
                    lineTo(w * 0.53f, h)
                    lineTo(w * 0.43f, h)
                    close()
                }
                drawPath(spire, skyFill)
            }

            ThemeChoice.Minimal, is ThemeChoice.Pack -> Unit
        }
    }
}

@Composable
private fun secondaryLabel(option: ThemeOption): String {
    val tone = when (option.id) {
        ThemeChoice.Pi -> stringResource(R.string.settings_theme_pi_subtitle)
        ThemeChoice.Minimal -> stringResource(R.string.settings_theme_minimal_subtitle)
        ThemeChoice.Oceanic -> stringResource(R.string.settings_theme_oceanic_subtitle)
        ThemeChoice.TokyoNight -> stringResource(R.string.settings_theme_tokyo_night_subtitle)
        is ThemeChoice.Pack -> if (option.dark) {
            stringResource(R.string.settings_theme_dark)
        } else {
            stringResource(R.string.settings_theme_light)
        }
    }
    val source = option.source as? ThemeSource.Plugin ?: return tone
    return "$tone · ${source.pluginName}"
}
