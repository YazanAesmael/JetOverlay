package com.yazan.jetoverlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import kotlin.math.roundToInt

/** Colours the recolour buttons cycle through. */
private val palette = options.map { it.color.value.toLong() }

private fun nextColor(current: Any?): Long = palette[(palette.indexOf(current) + 1).mod(palette.size)]

/**
 * Buttons that exercise the SDK the way the library's checks need: payload updates, hiding one overlay and
 * showing another in one step, a fixed-size window next to a dp ruler, and the drag switch.
 */
@Composable
fun DemoChecks(activeOverlays: Map<String, OverlaySdk.ActiveOverlay>, showShape: (OverlayOption) -> Unit) {
    val context = LocalContext.current
    val shapesOnScreen = activeOverlays.filterKeys { id -> options.any { it.id == id } }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Checks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    enabled = shapesOnScreen.isNotEmpty(),
                    onClick = {
                        shapesOnScreen.forEach { (_, overlay) ->
                            OverlaySdk.show(context, overlay.config, payload = nextColor(overlay.payload))
                        }
                    }
                ) { Text("Recolour: show again") }
                FilledTonalButton(
                    enabled = shapesOnScreen.isNotEmpty(),
                    onClick = {
                        shapesOnScreen.forEach { (id, overlay) -> OverlaySdk.update(id, nextColor(overlay.payload)) }
                    }
                ) { Text("update()") }
            }

            val red = options.first { it.id == "circle_red" }
            val blue = options.first { it.id == "box_blue" }
            OutlinedButton(
                enabled = red.id in activeOverlays && blue.id !in activeOverlays,
                onClick = {
                    OverlaySdk.hide(red.id)
                    showShape(blue)
                }
            ) { Text("Hide Red and show Blue in one step") }

            FixedCardCheck(cardOnScreen = DemoOverlays.FIXED_CARD_ID in activeOverlays)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Dragging", modifier = Modifier.weight(1f))
                Switch(
                    checked = DemoOverlays.dragEnabled,
                    onCheckedChange = { enabled ->
                        // Windows keep the drag setting they were created with, so start from a clean slate.
                        OverlaySdk.activeOverlays.value.keys.forEach { OverlaySdk.hide(it) }
                        DemoOverlays.initialize(dragEnabled = enabled)
                    }
                )
            }
        }
    }
}

/** A 200 dp ruler and a button that shows a 200 x 120 dp overlay right below it, left edges aligned. */
@Composable
private fun FixedCardCheck(cardOnScreen: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.getTop(density)
    var rulerLeft by remember { mutableIntStateOf(0) }
    var rulerBottom by remember { mutableIntStateOf(0) }

    Text("200 dp", style = MaterialTheme.typography.labelSmall)
    DpRuler(
        width = DemoOverlays.fixedCardWidth,
        modifier = Modifier.onGloballyPositioned { coordinates ->
            val position = coordinates.positionOnScreen()
            rulerLeft = position.x.roundToInt()
            rulerBottom = position.y.roundToInt() + coordinates.size.height
        }
    )
    Spacer(Modifier.height(4.dp))
    OutlinedButton(
        enabled = !cardOnScreen,
        onClick = {
            OverlaySdk.show(
                context = context,
                config = OverlayConfig(
                    id = DemoOverlays.FIXED_CARD_ID,
                    initialX = rulerLeft,
                    // Overlay y starts below the status bar; the ruler's position is measured from the screen top.
                    initialY = rulerBottom - statusBarTop + with(density) { 8.dp.roundToPx() },
                    width = DemoOverlays.fixedCardWidth,
                    height = DemoOverlays.fixedCardHeight
                )
            )
        }
    ) { Text("Show a 200 × 120 dp card under the ruler") }
}

/** A horizontal ruler [width] long with a tick every 50 dp. */
@Composable
fun DpRuler(width: Dp, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Canvas(modifier = modifier.width(width).height(16.dp)) {
        val stroke = 2.dp.toPx()
        drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = stroke)
        val step = 50.dp.toPx()
        var x = 0f
        while (x <= size.width + 0.5f) {
            drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke)
            x += step
        }
    }
}

/**
 * Shown instead of the panel when a debug launch skipped [OverlaySdk.initialize]: calling show() then has to
 * fail at the call site with a clear message.
 */
@Composable
fun NotInitializedCheck() {
    val context = LocalContext.current
    var result by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "SDK not initialised (debug launch with skip_init)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    result = try {
                        OverlaySdk.show(context, OverlayConfig(id = "too_early"))
                        "show() returned without an error"
                    } catch (e: IllegalStateException) {
                        "${e::class.simpleName}: ${e.message}"
                    }
                }) { Text("Call show()") }
                OutlinedButton(onClick = { DemoOverlays.initialize() }) { Text("Initialise") }
            }
            result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
