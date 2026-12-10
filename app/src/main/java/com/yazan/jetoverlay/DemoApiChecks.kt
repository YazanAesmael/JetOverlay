package com.yazan.jetoverlay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayEvent
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.overlayAccessibility
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The id of the overlay shown with inline content. */
const val INLINE_CLOCK_ID = "inline_clock"

/**
 * Buttons for the control API (moveTo, getPosition, hideAll), an overlay with inline content, and a log of
 * [OverlaySdk.events].
 */
@Composable
fun DemoApiChecks(activeOverlays: Map<String, OverlaySdk.ActiveOverlay>) {
    val context = LocalContext.current
    val events = DemoEventLog.lines
    // The overlay the move buttons act on: the first shape that is on screen.
    val target = activeOverlays.keys.sorted().firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Control and events", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    enabled = target != null,
                    onClick = { target?.let { OverlaySdk.moveTo(it, 0, 0, animated = true) } },
                ) { Text("moveTo top-left") }
                FilledTonalButton(
                    enabled = target != null,
                    onClick = { target?.let { OverlaySdk.moveTo(it, Int.MAX_VALUE, Int.MAX_VALUE) } },
                ) { Text("moveTo bottom-right") }
                OutlinedButton(
                    enabled = activeOverlays.isNotEmpty(),
                    onClick = { OverlaySdk.hideAll() },
                ) { Text("hideAll()") }
                OutlinedButton(
                    enabled = INLINE_CLOCK_ID !in activeOverlays,
                    onClick = {
                        OverlaySdk.show(context, OverlayConfig(id = INLINE_CLOCK_ID, initialX = 40, initialY = 260)) {
                            InlineClock()
                        }
                    },
                ) { Text("Show inline clock") }
            }
            Text(
                text = target?.let { "getPosition($it) = ${OverlaySdk.getPosition(it)}" } ?: "No overlay on screen",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("Events", style = MaterialTheme.typography.labelMedium)
            if (events.isEmpty()) Text("none yet", style = MaterialTheme.typography.bodySmall)
            events.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/**
 * The latest [OverlaySdk.events], newest first. It collects for the whole process, from [start], so no event is
 * missed while the log is scrolled out of view or the app is in the background.
 */
object DemoEventLog {
    val lines = mutableStateListOf<String>()
    private var job: Job? = null

    fun start() {
        if (job != null) return
        job = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            OverlaySdk.events.collect { event ->
                lines.add(0, event.describe())
                while (lines.size > 8) lines.removeAt(lines.lastIndex)
            }
        }
    }
}

private fun OverlayEvent.describe(): String = when (this) {
    is OverlayEvent.Shown -> "Shown $id"
    is OverlayEvent.Failed -> "Failed $id $reason"
    is OverlayEvent.Dismissed -> "Dismissed $id byUser=$byUser"
    is OverlayEvent.Moved -> "Moved $id ($x, $y)"
}

/** Inline overlay content with its own state: it counts seconds and taps, without any payload. */
@Composable
private fun InlineClock() {
    var seconds by remember { mutableIntStateOf(0) }
    var taps by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            seconds++
        }
    }
    Box(
        modifier = Modifier
            .background(Color(0xFF1565C0), RoundedCornerShape(16.dp))
            // The element users tap carries the overlay's accessibility actions, so TalkBack has one stop.
            .overlayAccessibility()
            .clickable { taps++ }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("Inline: ${seconds}s, $taps taps", color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}
