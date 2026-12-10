// jetoverlay/src/main/java/com/yazan/jetoverlay/api/OverlayConfig.kt

package com.yazan.jetoverlay.api

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * Configuration for a single overlay instance.
 *
 * This class defines the initial properties of an overlay window, such as its unique identifier
 * and starting position on the screen.
 *
 * @property id A unique identifier for this overlay. Used to update or hide specific overlays.
 * @property initialX The initial X position of the window's left edge, in pixels. Defaults to 0.
 * @property initialY The initial Y position of the window's top edge, in pixels, measured from the top of the area
 * where Android places overlay windows (below the status bar on most devices). Defaults to 0.
 * @property width The window width in dp. Defaults to [Dp.Unspecified], which sizes the window to its content;
 * zero or negative values do the same.
 * @property height The window height in dp. Defaults to [Dp.Unspecified], which sizes the window to its content;
 * zero or negative values do the same.
 *
 * The initial position only places a new window: showing an id that is already on screen keeps its current
 * position (the user may have dragged it) but applies a new width or height.
 */
public data class OverlayConfig(
    val id: String,
    val initialX: Int = 0,
    val initialY: Int = 0,
    val width: Dp = Dp.Unspecified,
    val height: Dp = Dp.Unspecified
)

/**
 * A functional interface for defining the UI content of an overlay.
 *
 * Implementations of this interface are responsible for emitting the Composable content
 * that will be rendered inside the floating window. Content is composed once per window and recomposes when the
 * overlay's payload changes.
 */
public fun interface OverlayContentFactory {
    /**
     * Composable content for the overlay.
     *
     * @param modifier A [Modifier] provided by the SDK; apply it to the root layout of your content, or to the element
     * users tap if that is not the root. It carries the overlay's accessibility actions ([overlayAccessibility]), so
     * TalkBack offers them on that element; add your own with `modifier.overlayAccessibility(actions)`. Dragging is
     * handled by the SDK around your content and does not depend on it.
     * @param id The unique identifier of the overlay being rendered.
     * @param payload The overlay's current payload, from [OverlaySdk.show] or [OverlaySdk.update]. Your content
     * recomposes when it changes.
     */
    @Composable
    public fun Content(
        modifier: Modifier,
        id: String,
        payload: Any?,
    )
}
