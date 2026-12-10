package com.yazan.jetoverlay.internal

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import com.yazan.jetoverlay.api.OverlayShadow

/**
 * Keeps the room [shadow] needs around the content and draws the shadow behind it, in its shape, inside that room:
 * nothing is drawn past the window's edge, where Android would cut it off. Nothing without a shadow.
 */
internal fun Modifier.overlayShadow(shadow: OverlayShadow?): Modifier {
    if (shadow == null) return this
    return padding(WindowSizing.room(shadow)).dropShadow(
        shape = shadow.shape,
        shadow = Shadow(radius = shadow.radius, color = shadow.color, spread = shadow.spread, offset = shadow.offset),
    )
}
