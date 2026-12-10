package com.yazan.jetoverlay

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlayDismissConfig
import com.yazan.jetoverlay.api.OverlayDockConfig
import com.yazan.jetoverlay.api.OverlayLimitBehavior
import com.yazan.jetoverlay.api.OverlayLimitConfig
import com.yazan.jetoverlay.api.OverlayNotificationConfig
import com.yazan.jetoverlay.api.OverlayPositionConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.OverlayShadow
import com.yazan.jetoverlay.app.R
import com.yazan.jetoverlay.ui.theme.Brand
import kotlin.math.roundToInt

/** The behaviour switches on the demo screen. The library's own defaults are all off; the demo starts with some on. */
data class DemoSettings(
    val docking: Boolean = true,
    val magnet: Boolean = true,
    val haptics: Boolean = true,
    val dragging: Boolean = true,
    val rememberPositions: Boolean = false,
    val atMostThree: Boolean = false,
    val shadows: Boolean = true,
)

/** Configures JetOverlay for the demo. [DemoApplication] calls [apply] once; each switch calls it again. */
object DemoSetup {

    var settings by mutableStateOf(DemoSettings())
        private set

    /** The shadow for an overlay of [shape], or none when the Shadows switch is off. Applies to overlays shown next. */
    fun shadow(shape: Shape): OverlayShadow? =
        if (settings.shadows) {
            OverlayShadow(shape = shape, radius = 14.dp, color = Color.Black.copy(alpha = 0.35f))
        } else {
            null
        }

    fun apply(context: Context, settings: DemoSettings = this.settings) {
        if (!settings.rememberPositions && this.settings.rememberPositions) OverlaySdk.clearSavedPositions(context)
        OverlaySdk.initialize(
            notificationConfig = OverlayNotificationConfig(
                channelName = "Floating demos",
                title = "JetOverlay demo",
                message = "Overlays are on screen. Tap to open the demo.",
                iconResId = R.drawable.ic_stat_overlay,
            ),
            dismissConfig = OverlayDismissConfig(
                dragEnabled = settings.dragging,
                activeBackgroundColor = Brand.Pink,
                nearBackgroundColor = if (settings.magnet) Brand.Indigo else Color.Unspecified,
                magnetRadius = if (settings.magnet) 150.dp else 0.dp,
                haptics = settings.haptics,
            ),
            positionConfig = OverlayPositionConfig(
                docking = if (settings.docking) OverlayDockConfig() else null,
                rememberPositions = settings.rememberPositions,
            ),
            limitConfig = if (settings.atMostThree) {
                OverlayLimitConfig(maxOverlays = 3, whenFull = OverlayLimitBehavior.REPLACE_OLDEST)
            } else {
                OverlayLimitConfig()
            },
            // Overlays shown with a payload are drawn here, from their payload's type. The stopwatch and the mini
            // player are shown with inline content instead and do not pass through the factory.
            factory = { modifier, id, payload ->
                when (payload) {
                    is Contact -> ChatHead(modifier, id, payload)
                    is Match -> ScoreCard(modifier, payload)
                }
            },
        )
        this.settings = settings
    }
}

/** [dp] in pixels on this device: overlay positions are in pixels. */
fun Context.px(dp: Int): Int = (dp * resources.displayMetrics.density).roundToInt()
