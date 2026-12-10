package com.yazan.jetoverlay.api

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * A drop shadow drawn behind an overlay's content, in the content's [shape]. Overlays have no shadow unless their
 * [OverlayConfig.shadow] sets one.
 *
 * Android cuts off whatever is drawn outside a window, so a shadow drawn by the content itself ends in a hard edge
 * at the window's border. With an [OverlayShadow], the library makes the window larger on every side by the room
 * the shadow needs (its [radius], [spread] and [offset]) and draws the whole shadow there. Positions, the window
 * size and keeping overlays on screen then apply to that larger window: an overlay at `initialX = 0` has its
 * content that much in from the edge, and a fixed [OverlayConfig.width] is the content's width.
 *
 * ```kotlin
 * OverlayConfig(id = "chat", shadow = OverlayShadow(shape = CircleShape, radius = 12.dp))
 * ```
 *
 * @param shape The outline of the content, for example `CircleShape` for a round chat head. The shadow takes this
 * shape and the content's size.
 * @param radius How far the shadow blurs, from 0 (a sharp edge) up.
 * @param color The shadow's colour, including its transparency.
 * @param offset Moves the shadow; the default, slightly down, looks like light from above.
 * @param spread Grows the shadow before it is blurred (negative values shrink it).
 */
public data class OverlayShadow(
    val shape: Shape = RoundedCornerShape(16.dp),
    val radius: Dp = 12.dp,
    val color: Color = Color.Black.copy(alpha = 0.3f),
    val offset: DpOffset = DpOffset(0.dp, 4.dp),
    val spread: Dp = 0.dp,
) {
    init {
        require(radius.value.isFinite() && radius.value >= 0f) { "radius must be 0 dp or more, was $radius" }
        require(spread.value.isFinite()) { "spread must be a finite size, was $spread" }
        require(offset.x.value.isFinite() && offset.y.value.isFinite()) { "offset must be finite, was $offset" }
    }
}
