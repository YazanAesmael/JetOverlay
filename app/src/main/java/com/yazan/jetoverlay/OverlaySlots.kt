package com.yazan.jetoverlay

import kotlin.math.cos
import kotlin.math.sin

/**
 * Start position (top-left, in pixels) for overlay number [index] of [count] in the demo.
 *
 * The overlays are spread evenly on a circle of [radius] around ([centerX], [centerY]) so they do not stack.
 * [halfSize] shifts the window so that the overlay's centre, not its corner, sits on the circle.
 */
fun circleSlot(index: Int, count: Int, centerX: Int, centerY: Int, radius: Int, halfSize: Int): Pair<Int, Int> {
    val angle = Math.toRadians((360.0 / count) * index)
    val x = (centerX + radius * cos(angle)).toInt() - halfSize
    val y = (centerY + radius * sin(angle)).toInt() - halfSize
    return x to y
}
