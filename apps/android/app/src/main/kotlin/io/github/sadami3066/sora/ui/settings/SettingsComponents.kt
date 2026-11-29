package io.github.sadami3066.sora.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors

@Composable
internal fun StatusPill(text: String, active: Boolean) {
    val colors = soraColors()
    val contentColor = if (active) colors.success else colors.inkTertiary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (active) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(colors.success),
            )
        }
        Text(
            text = text,
            style = DdType.chip,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}
