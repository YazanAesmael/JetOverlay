package com.yazan.jetoverlay.service

import android.animation.ValueAnimator
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.OverlayViewWrapper
import com.yazan.jetoverlay.internal.PixelPosition
import com.yazan.jetoverlay.internal.SavedPosition

/**
 * One overlay window and its state. [entry], [scale] and [alpha] are Compose state: the content reads them and
 * redraws when they change.
 */
internal class OverlayWindow(
    val id: String,
    val view: OverlayViewWrapper,
    val params: WindowManager.LayoutParams,
    entry: OverlaySdk.ActiveOverlay,
) {
    var entry: OverlaySdk.ActiveOverlay by mutableStateOf(entry)

    /** The overlay shrinks and fades as it nears the dismiss target while dragged. */
    var scale: Float by mutableFloatStateOf(1f)
    var alpha: Float by mutableFloatStateOf(1f)

    /** True while a finger drags the window. */
    var dragged: Boolean = false

    /** The slide to a new place (after a drop, a moveTo or an accessibility move), while it runs. */
    var slide: ValueAnimator? = null

    /** Set when the screen changed during a drag: the next move restarts the drag from the window's new place. */
    var reanchor: Boolean = false

    /** The position last sent as a Moved event, and when. */
    var lastReported: PixelPosition? = null
    var lastReportedAt: Long = 0L

    /** The last place saved for OverlayPositionConfig.rememberPositions, so an unchanged place is not saved again. */
    var lastSaved: SavedPosition? = null

    /** True while the window is dragged or sliding, when its params run ahead of where it is drawn. */
    val isMoving: Boolean get() = dragged || slide != null

    val position: PixelPosition get() = PixelPosition(params.x, params.y)

    /** The size the window has, or will have when it is laid out, in pixels; 0 while unknown. */
    fun size(): Pair<Int, Int> {
        val width = view.width.takeIf { it > 0 } ?: params.width.coerceAtLeast(0)
        val height = view.height.takeIf { it > 0 } ?: params.height.coerceAtLeast(0)
        return width to height
    }

    /** Puts the shrink-and-fade effect back to normal. */
    fun resetEffects() {
        scale = 1f
        alpha = 1f
    }
}
