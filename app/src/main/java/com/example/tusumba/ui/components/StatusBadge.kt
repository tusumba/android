package com.example.tusumba.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal enum class StatusTone { Neutral, Positive, Attention, Negative }

@Composable
internal fun StatusBadge(text: String, tone: StatusTone = StatusTone.Neutral, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when (tone) {
        StatusTone.Neutral -> colors.secondaryContainer to colors.onSecondaryContainer
        StatusTone.Positive -> colors.tertiaryContainer to colors.onTertiaryContainer
        StatusTone.Attention -> colors.primaryContainer to colors.onPrimaryContainer
        StatusTone.Negative -> colors.errorContainer to colors.onErrorContainer
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = background,
        contentColor = foreground,
    ) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge)
    }
}
