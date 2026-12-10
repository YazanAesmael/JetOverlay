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
 * @property shadow A drop shadow behind the content, in the content's shape; null (the default) for none. The window
 * grows by the room the shadow needs, so [width] and [height] stay the content's size (see [OverlayShadow]).
 * @property scrim Blocks the screen below the overlays while this overlay is on screen, so no touch reaches the app
 * below; null (the default) lets touches outside the overlays through (see [OverlayScrim]).
 *
 * The initial position only places a new window: showing an id that is already on screen keeps its current
 * position (the user may have dragged it) but applies a new width, height, shadow or scrim.
 */
public data class OverlayConfig(
    val id: String,
    val initialX: Int = 0,
    val initialY: Int = 0,
    val width: Dp = Dp.Unspecified,
    val height: Dp = Dp.Unspecified,
    val shadow: OverlayShadow? = null,
    val scrim: OverlayScrim? = null,
) {
    /** For apps built against 1.x: the constructor before [shadow] and [scrim] were added. */
    @Deprecated("Kept for binary compatibility with 1.x.", level = DeprecationLevel.HIDDEN)
    public constructor(
        id: String,
        initialX: Int = 0,
        initialY: Int = 0,
        width: Dp = Dp.Unspecified,
        height: Dp = Dp.Unspecified,
    ) : this(id, initialX, initialY, width, height, shadow = null, scrim = null)

    /** For apps built against 1.x: `copy` before [shadow] and [scrim] were added. It keeps both. */
    @Deprecated("Kept for binary compatibility with 1.x.", level = DeprecationLevel.HIDDEN)
    public fun copy(
        id: String = this.id,
        initialX: Int = this.initialX,
        initialY: Int = this.initialY,
        width: Dp = this.width,
        height: Dp = this.height,
    ): OverlayConfig = OverlayConfig(id, initialX, initialY, width, height, shadow, scrim)
}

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
