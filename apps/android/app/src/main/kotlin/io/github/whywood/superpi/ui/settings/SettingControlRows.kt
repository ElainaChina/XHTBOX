package io.github.whywood.superpi.ui.settings

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.whywood.superpi.design.DdIcon
import io.github.whywood.superpi.design.DdIcons
import io.github.whywood.superpi.design.DdInfoTooltip
import io.github.whywood.superpi.design.DdListRow
import io.github.whywood.superpi.design.DdMenu
import io.github.whywood.superpi.design.DdMenuItem
import io.github.whywood.superpi.design.DdPressable
import io.github.whywood.superpi.design.DdSlider
import io.github.whywood.superpi.design.DdSpacing
import io.github.whywood.superpi.design.DdSwitch
import io.github.whywood.superpi.design.DdType
import io.github.whywood.superpi.design.LocalDdRowHorizontalPadding
import io.github.whywood.superpi.design.superPiColors
import kotlin.math.roundToInt

@Composable
private fun InfoActionRow(
    title: String,
    infoText: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    value: String? = null,
    showChevron: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = superPiColors()
    val alpha = if (enabled) 1f else 0.42f
    val description = listOfNotNull(title, value).joinToString(", ")
    DdPressable(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RectangleShape,
        enabled = enabled,
        contentDescription = description,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = LocalDdRowHorizontalPadding.current, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f, fill = false),
                    style = DdType.body,
                    color = colors.ink.copy(alpha = alpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                DdInfoTooltip(text = infoText)
            }
            if (trailing != null) {
                Spacer(Modifier.width(DdSpacing.Sm))
                trailing()
            } else if (value != null) {
                Text(
                    text = value,
                    modifier = Modifier.padding(start = 8.dp).widthIn(max = 140.dp),
                    style = DdType.bodySmall,
                    color = colors.inkTertiary.copy(alpha = alpha),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showChevron) {
                Spacer(Modifier.width(6.dp))
                DdIcon(
                    icon = DdIcons.ChevronRight,
                    tint = colors.inkTertiary.copy(alpha = alpha),
                    size = 16.dp,
                )
            }
        }
    }
}

@Composable
internal fun SwitchSettingRow(
    title: String,
    subtitle: String? = null,
    infoText: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
    if (!infoText.isNullOrBlank() && subtitle.isNullOrBlank()) {
        InfoActionRow(
            title = title,
            infoText = infoText,
            onClick = { onCheckedChange(!checked) },
            enabled = enabled,
            modifier = Modifier.testTag(tag),
            trailing = {
                DdSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                    stateDescription = title,
                )
            },
        )
    } else {
        DdListRow(
            title = title,
            subtitle = subtitle,
            subtitleMaxLines = 2,
            enabled = enabled,
            onClick = { onCheckedChange(!checked) },
            modifier = Modifier.testTag(tag),
            trailing = {
                DdSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                    stateDescription = title,
                )
            },
        )
    }
}

@Composable
internal fun <T> SettingsDropdownRow(
    title: String,
    subtitle: String? = null,
    infoText: String? = null,
    value: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    rowTag: String,
    optionTag: (T) -> String,
    enabled: Boolean = true,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (!infoText.isNullOrBlank() && subtitle.isNullOrBlank()) {
            InfoActionRow(
                title = title,
                infoText = infoText,
                value = value,
                enabled = enabled,
                onClick = { onExpandedChange(true) },
                showChevron = true,
                modifier = Modifier.testTag(rowTag),
            )
        } else {
            DdListRow(
                title = title,
                subtitle = subtitle,
                subtitleMaxLines = 2,
                value = value,
                enabled = enabled,
                onClick = { onExpandedChange(true) },
                showChevron = true,
                modifier = Modifier.testTag(rowTag),
            )
        }
        DdMenu(
            expanded = expanded && enabled,
            onDismissRequest = { onExpandedChange(false) },
            menuWidth = maxWidth,
        ) {
            options.forEach { option ->
                DdMenuItem(
                    text = optionLabel(option),
                    onClick = {
                        onExpandedChange(false)
                        onSelect(option)
                    },
                    selected = option == selected,
                    testTag = optionTag(option),
                )
            }
        }
    }
}

@Composable
internal fun SteppedIntSliderRow(
    title: String,
    subtitle: String?,
    valueText: @Composable (Int) -> String,
    value: Int,
    min: Int,
    max: Int,
    stepSize: Int,
    normalize: (Int) -> Int,
    onChange: (Int) -> Unit,
    sliderTag: String,
    enabled: Boolean = true,
    infoText: String? = null,
) {
    val colors = superPiColors()
    var sliderValue by remember(value) { mutableIntStateOf(normalize(value)) }
    Column(
        Modifier.fillMaxWidth().padding(
            horizontal = LocalDdRowHorizontalPadding.current,
            vertical = DdSpacing.Md,
        ),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f, fill = false),
                    style = DdType.body,
                    color = if (enabled) colors.ink else colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!infoText.isNullOrBlank()) {
                    DdInfoTooltip(text = infoText)
                }
            }
            Spacer(Modifier.width(DdSpacing.Sm))
            Text(
                text = valueText(sliderValue),
                style = DdType.numeric,
                color = if (enabled) colors.inkSecondary else colors.inkTertiary,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = DdType.bodySmall,
                color = colors.inkTertiary,
            )
        }
        DdSlider(
            value = sliderValue.toFloat(),
            onValueChange = { raw -> sliderValue = normalize(raw.roundToInt()) },
            onValueChangeFinished = { onChange(sliderValue) },
            enabled = enabled,
            valueRange = min.toFloat()..max.toFloat(),
            steps = ((max - min) / stepSize - 1).coerceAtLeast(0),
            modifier = Modifier.fillMaxWidth().testTag(sliderTag),
        )
    }
}
