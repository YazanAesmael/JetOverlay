package com.yazan.jetoverlay.internal

import kotlin.math.roundToInt

/**
 * Where a dragged window belongs, given the finger's position on screen.
 *
 * The position is worked out from where the finger went down, not by adding up small moves, so the point that was
 * touched stays under the finger: no drift from rounding each move, no loss of the touch-slop distance, and no lag
 * when the window manager is a frame behind.
 *
 * @param startX the window's x when the finger went down, in pixels
 * @param startY the window's y when the finger went down, in pixels
 * @param downRawX the finger's x on screen when it went down
 * @param downRawY the finger's y on screen when it went down
 */
internal class DragTracker(
    private val startX: Int,
    private val startY: Int,
    private val downRawX: Float,
    private val downRawY: Float,
) {
    fun positionFor(rawX: Float, rawY: Float): PixelPosition =
        PixelPosition(
            x = startX + (rawX - downRawX).roundToInt(),
            y = startY + (rawY - downRawY).roundToInt(),
        )
}
