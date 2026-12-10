package com.yazan.jetoverlay.api

import androidx.compose.ui.graphics.Color

/**
 * Blocks the screen below the overlays while an overlay with a scrim is on screen: a layer covers the whole screen
 * under the overlays and takes every touch, so the app below gets none. Overlays have no scrim unless their
 * [OverlayConfig.scrim] sets one.
 *
 * Use it for an overlay the user should deal with first, or to keep stray touches away from the app below. The
 * overlays above the layer, including ones shown later, still take touches. The status bar, the navigation bar and
 * their gestures stay usable, so the user can always go home, go back or stop the overlays from the notification.
 * The layer goes away with the last overlay that has a scrim.
 *
 * ```kotlin
 * OverlayConfig(id = "alert", scrim = OverlayScrim(color = Color.Black.copy(alpha = 0.4f)))
 * ```
 *
 * @param color The layer's colour; [Color.Transparent] (the default) blocks touches without changing how the screen
 * looks, a translucent colour also dims it.
 */
public data class OverlayScrim(val color: Color = Color.Transparent)
