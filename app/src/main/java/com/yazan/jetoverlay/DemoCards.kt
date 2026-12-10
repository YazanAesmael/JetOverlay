package com.yazan.jetoverlay

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlaySdk

@Composable
internal fun SetupCard(
    canShow: Boolean,
    notificationsAllowed: Boolean,
    onAllowOverlays: () -> Unit,
    onAllowNotifications: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Before you start", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            SetupStep(
                icon = Icons.Rounded.Layers,
                title = "Display over other apps",
                text = "Required. Android asks the user in Settings.",
                done = canShow,
                tag = "allow_overlays",
                onAllow = onAllowOverlays,
            )
            SetupStep(
                icon = Icons.Rounded.Notifications,
                title = "Notifications",
                text = "Recommended. Shows the notification that keeps overlays alive.",
                done = notificationsAllowed,
                tag = "allow_notifications",
                onAllow = onAllowNotifications,
            )
        }
    }
}

@Composable
private fun SetupStep(
    icon: ImageVector,
    title: String,
    text: String,
    done: Boolean,
    tag: String,
    onAllow: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (done) Icons.Rounded.CheckCircle else icon,
            contentDescription = null,
            tint = if (done) Color(0xFF16A34A) else MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!done) Button(onClick = onAllow, modifier = Modifier.testTag(tag)) { Text("Allow") }
    }
}

@Composable
internal fun ControlCard(activeIds: Set<String>, onScatter: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = when (activeIds.size) {
                    0 -> "No overlay on screen"
                    1 -> "1 overlay on screen"
                    else -> "${activeIds.size} overlays on screen"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = onScatter, enabled = activeIds.isNotEmpty()) {
                    Text("Scatter with moveTo()")
                }
                OutlinedButton(
                    onClick = {
                        DemoActions.hideAll()
                    },
                    enabled = activeIds.isNotEmpty(),
                    modifier = Modifier.testTag("hide_all"),
                ) { Text("hideAll()") }
            }
        }
    }
}

@Composable
internal fun BehaviourCard() {
    val context = LocalContext.current
    val settings = DemoSetup.settings
    fun change(new: DemoSettings) = DemoSetup.apply(context, new)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Setting("Dock to the edges", "Overlays at rest slide to the nearer side", settings.docking) {
                change(settings.copy(docking = it))
            }
            Setting("Magnetic dismiss target", "Pulls overlays in and changes colour when near", settings.magnet) {
                change(settings.copy(magnet = it))
            }
            Setting("Haptics", "Feedback on drag, over the target and on drop", settings.haptics) {
                change(settings.copy(haptics = it))
            }
            Setting(
                title = "Remember positions",
                text = "Overlays come back where they were, even after a restart",
                checked = settings.rememberPositions,
            ) {
                change(settings.copy(rememberPositions = it))
            }
            Setting("Shadows", "In each overlay's shape, for overlays shown next", settings.shadows) {
                change(settings.copy(shadows = it))
            }
            Setting("At most 3 overlays", "A fourth replaces the oldest", settings.atMostThree) {
                change(settings.copy(atMostThree = it))
            }
            Setting("Allow dragging", "Off: overlays stay put and get every touch", settings.dragging, last = true) {
                // Windows keep the drag setting they were created with, so the demo starts from a clean screen.
                DemoActions.hideAll()
                change(settings.copy(dragging = it))
            }
        }
    }
}

@Composable
private fun Setting(
    title: String,
    text: String,
    checked: Boolean,
    last: Boolean = false,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
    if (!last) HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun EventsCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (EventLog.lines.isEmpty()) {
                Text(
                    "OverlaySdk.events will appear here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            EventLog.lines.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(eventColor(line.kind), CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = line.kind,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(76.dp),
                    )
                    Text(
                        text = listOf(line.id, line.detail).filter { it.isNotEmpty() }.joinToString("  "),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun eventColor(kind: String): Color = when (kind) {
    "Shown" -> Color(0xFF22C55E)
    "Moved" -> Color(0xFF0EA5E9)
    "Dismissed" -> Color(0xFFF59E0B)
    else -> Color(0xFFEF4444)
}
