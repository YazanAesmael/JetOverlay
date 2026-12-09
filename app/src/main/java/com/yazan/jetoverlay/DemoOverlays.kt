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
import com.yazan.jetoverlay.api.OverlayDockConfig
import com.yazan.jetoverlay.api.OverlayLimitBehavior
import com.yazan.jetoverlay.api.OverlayLimitConfig
import com.yazan.jetoverlay.api.OverlayNotificationConfig
import com.yazan.jetoverlay.api.OverlayPositionConfig
import com.yazan.jetoverlay.api.OverlaySdk

/** The optional features the demo's switches turn on (all off by default, as in the library). */
data class DemoFeatures(
    val docking: Boolean = false,
    val magnet: Boolean = false,
    val haptics: Boolean = false,
    val rememberPositions: Boolean = false,
    val limitThree: Boolean = false,
)

/**
 * The demo's SDK setup. It lives here so the switches in the panel can initialise the SDK again.
 */
object DemoOverlays {

    /** A window with a fixed size, to compare with the dp ruler in the panel. */
    const val FIXED_CARD_ID = "fixed_card"
    val fixedCardWidth = 200.dp
    val fixedCardHeight = 120.dp

    /** Whether overlays can be dragged, as last passed to [initialize]. */
    var dragEnabled by mutableStateOf(true)
        private set

    /** The optional features, as last passed to [initialize]. */
    var features by mutableStateOf(DemoFeatures())
        private set

    /** False only when a debug launch skipped [initialize] (see [MainActivity]). */
    var initialized by mutableStateOf(false)
        private set

    fun initialize(dragEnabled: Boolean = this.dragEnabled, features: DemoFeatures = this.features) {
        OverlaySdk.initialize(
            notificationConfig = OverlayNotificationConfig(),
            dismissConfig = OverlayDismissConfig(
                dragEnabled = dragEnabled,
                // Magnet: pulled in from 150 dp, and the target turns amber once an overlay is near it.
                magnetRadius = if (features.magnet) 150.dp else 0.dp,
                magnetStrength = 0.6f,
                nearBackgroundColor = if (features.magnet) Color(0xFFFFA000) else Color.Unspecified,
                haptics = features.haptics,
            ),
            positionConfig = OverlayPositionConfig(
                docking = if (features.docking) OverlayDockConfig(peek = 48.dp) else null,
                rememberPositions = features.rememberPositions,
            ),
            limitConfig = if (features.limitThree) {
                OverlayLimitConfig(maxOverlays = 3, whenFull = OverlayLimitBehavior.REPLACE_OLDEST)
            } else {
                OverlayLimitConfig()
            },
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
        this.features = features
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
