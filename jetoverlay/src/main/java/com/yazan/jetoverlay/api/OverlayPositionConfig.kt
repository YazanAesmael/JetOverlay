package com.yazan.jetoverlay.api

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
 * @property docking When set, overlays at rest sit against the left or right edge, whichever is nearer. Null (the
 * default) leaves them where they are dropped.
 * @property rememberPositions When true, each overlay's position is saved on the device when it comes to rest, and
 * an overlay shown again with the same id, even after the app restarted, starts there instead of at
 * [OverlayConfig.initialX] and [OverlayConfig.initialY]. A position asked for with [OverlaySdk.moveTo] before the
 * window is on screen still wins. Saved positions are kept on screen like any other. Clear them with
 * [OverlaySdk.clearSavedPositions].
 */
public data class OverlayPositionConfig(
    val keepOnScreen: Boolean = true,
    val onRotation: OverlayRotationBehavior = OverlayRotationBehavior.KEEP_RELATIVE_POSITION,
    val docking: OverlayDockConfig? = null,
    val rememberPositions: Boolean = false,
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

/**
 * Docking to the side edges (see [OverlayPositionConfig.docking]). An overlay at rest goes to the edge nearer its
 * centre: after a drop it slides there, and it docks again when its size changes, after a rotation and after
 * [OverlaySdk.moveTo] (whose `x` then chooses the side). Vertically, [OverlayPositionConfig.keepOnScreen] applies.
 *
 * @property peek How much of a docked overlay stays on screen; the rest hides past the edge. Null (the default) keeps
 * the whole overlay on screen. At least 48 dp stays on screen, so the overlay can always be grabbed again.
 * @property margin The gap between a fully visible docked overlay and the edge. Not used with [peek].
 * @property inLandscape Whether overlays dock while the screen is wider than it is tall. When false, overlays in
 * landscape follow [OverlayPositionConfig.keepOnScreen] only.
 * @property overshoot Whether the slide to the edge overshoots a little and settles back, instead of slowing down
 * into place.
 */
public data class OverlayDockConfig(
    val peek: Dp? = null,
    val margin: Dp = 0.dp,
    val inLandscape: Boolean = true,
    val overshoot: Boolean = true,
)
