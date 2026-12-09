package com.yazan.jetoverlay.api

/**
 * Where overlays may go on screen, and what happens to them when the screen changes.
 *
 * Positions are kept inside the **safe area**: the screen minus the status bar, the navigation bar and any display
 * cutout, so an overlay never sits where the system would take the touch.
 *
 * @property keepOnScreen When true (the default), an overlay is always fully inside the safe area: when it is shown,
 * when it is dropped after a drag (it slides back if it was dropped partly off screen), when its size changes and
 * after a rotation. An overlay larger than the safe area covers it. When false, an overlay may rest partly off
 * screen, but never so far that it cannot be grabbed again: at least 48 dp of it stays inside the safe area on each
 * axis. In both modes an overlay can be dragged past an edge while the finger is down, by the same 48 dp rule.
 * @property onRotation What happens to overlays when the screen rotates or its size changes.
 */
public data class OverlayPositionConfig(
    val keepOnScreen: Boolean = true,
    val onRotation: OverlayRotationBehavior = OverlayRotationBehavior.KEEP_RELATIVE_POSITION,
)

/** What happens to overlays when the screen rotates or its size changes (see [OverlayPositionConfig.onRotation]). */
public enum class OverlayRotationBehavior {
    /**
     * Each overlay keeps its relative place on screen: one in the bottom-right corner stays in the bottom-right
     * corner. Then the rules of [OverlayPositionConfig.keepOnScreen] apply.
     */
    KEEP_RELATIVE_POSITION,

    /**
     * Each overlay goes back to its [OverlayConfig.initialX] and [OverlayConfig.initialY]. Then the rules of
     * [OverlayPositionConfig.keepOnScreen] apply.
     */
    RESET_TO_INITIAL,
}
