package com.yazan.jetoverlay.internal

import androidx.compose.ui.unit.dp

/**
 * Every tuning number the library uses, in one place, with the reason for each value.
 *
 * Distances are in dp so the behaviour is the same on every screen density and in every orientation.
 */
internal object OverlayDefaults {

    /**
     * A drop dismisses the overlay when its centre is closer than this to the centre of the dismiss target.
     * About one and a half times the default 60 dp target: generous enough to hit with a thumb, small enough that
     * the bottom of the screen stays usable, even in landscape where the screen is short.
     */
    val CATCH_RADIUS = 88.dp

    /**
     * The dragged overlay starts to shrink and fade closer than this to the target, as a warning before it would be
     * dismissed. Larger than [CATCH_RADIUS] so the feedback starts before the drop would count.
     */
    val FEEDBACK_RADIUS = 150.dp

    /** Gap between the bottom of the safe area (above the navigation bar) and the dismiss target. */
    val TARGET_BOTTOM_MARGIN = 40.dp

    /**
     * How much of an overlay stays on screen, on each axis, while it is dragged past an edge: the minimum touch
     * target size Android recommends, so the overlay can always be grabbed again.
     */
    val MIN_GRABBABLE = 48.dp

    /**
     * How far an accessibility "Move" action moves an overlay: big enough to see the move, small enough to place the
     * overlay with a few steps.
     */
    val NUDGE_STEP = 64.dp

    /** How long an overlay dropped partly off screen takes to slide back into view. */
    const val SNAP_BACK_DURATION_MS = 200L

    /**
     * How long an overlay takes to slide to the edge it docks to. A little longer than [SNAP_BACK_DURATION_MS], so the
     * overshoot has time to settle.
     */
    const val DOCK_DURATION_MS = 300L

    /** How far the slide to a docking edge overshoots (the tension of an `OvershootInterpolator`; 2 is its default). */
    const val DOCK_OVERSHOOT_TENSION = 1.2f

    /** The service notification's id. */
    const val NOTIFICATION_ID = 101
}
