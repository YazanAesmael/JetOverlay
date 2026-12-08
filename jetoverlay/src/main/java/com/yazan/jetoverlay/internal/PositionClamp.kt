package com.yazan.jetoverlay.internal

/** A window position in pixels (top-left corner). */
internal data class PixelPosition(val x: Int, val y: Int)

/**
 * A rectangular area in pixels, such as the screen. [right] and [bottom] are exclusive, like `android.graphics.Rect`.
 * An area whose right or bottom lies before its left or top is treated as empty.
 */
internal data class PixelArea(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/**
 * Keeps an overlay window recoverable by clamping its top-left position to an area (usually the screen).
 *
 * Pure Kotlin, free of Android and Compose types so it can be unit tested on the JVM.
 *
 * Rules, applied to each axis independently:
 * - A window that fits is kept fully inside the area.
 * - A window larger than the area is kept covering the whole area: it can still slide so that every part of it
 *   can be brought into view, but it never leaves a gap, so it can always be grabbed again.
 * - A negative size (an unmeasured window) is treated as 0.
 */
internal object PositionClamp {

    /**
     * Clamps one axis.
     *
     * @param position The window's start edge (left or top).
     * @param size The window's size along this axis.
     * @param areaStart The area's start edge.
     * @param areaEnd The area's end edge (exclusive).
     * @return The clamped start edge.
     */
    fun clampAxis(position: Int, size: Int, areaStart: Int, areaEnd: Int): Int {
        val safeSize = size.coerceAtLeast(0)
        val safeEnd = areaEnd.coerceAtLeast(areaStart)
        val min = areaStart
        val max = safeEnd - safeSize
        return if (min <= max) {
            position.coerceIn(min, max)
        } else {
            // Larger than the area: any position from "end edges aligned" to "start edges aligned" covers it fully.
            position.coerceIn(max, min)
        }
    }

    /**
     * Clamps a window of [width] x [height] whose top-left corner is at ([x], [y]) to [area].
     */
    fun clamp(x: Int, y: Int, width: Int, height: Int, area: PixelArea): PixelPosition = PixelPosition(
        x = clampAxis(x, width, area.left, area.right),
        y = clampAxis(y, height, area.top, area.bottom),
    )
}
