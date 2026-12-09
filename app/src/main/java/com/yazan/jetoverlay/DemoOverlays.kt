package com.yazan.jetoverlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlayDismissConfig
import com.yazan.jetoverlay.api.OverlayNotificationConfig
import com.yazan.jetoverlay.api.OverlaySdk

/**
 * The demo's SDK setup. It lives here so the drag switch in the panel can initialise the SDK again.
 */
object DemoOverlays {

    /** A window with a fixed size, to compare with the dp ruler in the panel. */
    const val FIXED_CARD_ID = "fixed_card"
    val fixedCardWidth = 200.dp
    val fixedCardHeight = 120.dp

    /** Whether overlays can be dragged, as last passed to [initialize]. */
    var dragEnabled by mutableStateOf(true)
        private set

    /** False only when a debug launch skipped [initialize] (see [MainActivity]). */
    var initialized by mutableStateOf(false)
        private set

    fun initialize(dragEnabled: Boolean = this.dragEnabled) {
        OverlaySdk.initialize(
            notificationConfig = OverlayNotificationConfig(),
            dismissConfig = OverlayDismissConfig(dragEnabled = dragEnabled),
            factory = { modifier, id, payload ->
                if (id == FIXED_CARD_ID) {
                    FixedCardContent(modifier = modifier, id = id)
                } else {
                    val color = (payload as? Long)?.let { Color(it.toULong()) } ?: Color.Gray
                    OverlayShapeContent(modifier = modifier, id = id, color = color)
                }
            }
        )
        this.dragEnabled = dragEnabled
        initialized = true
    }
}

/** Fills its fixed-size window edge to edge, with a bright border so the window's size is easy to measure. */
@Composable
fun FixedCardContent(modifier: Modifier, id: String) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF263238))
            .border(2.dp, Color(0xFFFFEB3B))
            .clickable { OverlaySdk.hide(id) },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "200 × 120 dp\nTap to close",
            color = Color.White,
            textAlign = TextAlign.Center
        )
    }
}
