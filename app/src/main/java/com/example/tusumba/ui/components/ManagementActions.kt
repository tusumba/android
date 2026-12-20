package com.example.tusumba.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.tusumba.R

internal data class ManagementAction(
    @StringRes val title: Int,
    val icon: ImageVector,
    val tag: String? = null,
    val onClick: () -> Unit,
)

@Composable
internal fun ManagementActions(actions: List<ManagementAction>) {
    if (actions.isEmpty()) return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            Text(
                stringResource(R.string.ui_management),
                Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
                    .semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            actions.forEachIndexed { index, action ->
                if (index > 0) {
                    HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant)
                }
                Row(
                    Modifier.fillMaxWidth().then(if (action.tag != null) Modifier.testTag(action.tag) else Modifier)
                        .clickable(onClick = action.onClick).heightIn(min = 60.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            Icon(action.icon, null, Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Text(stringResource(action.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

internal object ManagementIcons {
    val Edit = Icons.Default.Edit
    val Statistics = ImageVector.Builder(
        name = "Statistics",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 13f); lineTo(8f, 13f); lineTo(8f, 21f); lineTo(3f, 21f); close()
            moveTo(10f, 8f); lineTo(15f, 8f); lineTo(15f, 21f); lineTo(10f, 21f); close()
            moveTo(17f, 3f); lineTo(22f, 3f); lineTo(22f, 21f); lineTo(17f, 21f); close()
        }
    }.build()
    val Team = Icons.Default.Person
    val Participants = Icons.Default.List
    val Tickets = Icons.Default.Settings
    val Sales = Icons.Default.ShoppingCart
}
