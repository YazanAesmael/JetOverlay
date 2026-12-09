package com.yazan.jetoverlay.internal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import kotlin.math.hypot

/**
 * How close a dragged overlay is to the dismiss target.
 */
internal enum class DismissProximity {
    /** Outside the pull radius: no feedback, a drop here keeps the overlay. */
    NONE,

    /** Inside the pull radius but outside the catch radius: visual feedback only, a drop here keeps the overlay. */
    NEAR,

    /** Inside the catch radius: a drop here dismisses the overlay. */
    OVER,
}

/**
 * What [DismissGeometry.evaluate] decided for one drag position.
 *
 * @property proximity How close the overlay is to the target.
 * @property scale Scale to draw the dragged content with (1 = full size).
 * @property alpha Alpha to draw the dragged content with (1 = opaque).
 */
internal data class DismissFeedback(
    val proximity: DismissProximity,
    val scale: Float,
    val alpha: Float,
) {
    /** True when a drop at this position dismisses the overlay. */
    val isOver: Boolean get() = proximity == DismissProximity.OVER

    companion object {
        /** No feedback: full size, opaque, not over the target. */
        val None = DismissFeedback(DismissProximity.NONE, scale = 1f, alpha = 1f)
    }
}

/**
 * Pure geometry for drag-to-dismiss, free of Android and Compose types so it can be unit tested on the JVM.
 *
 * All distances use the same unit as the coordinates given to [evaluate].
 *
 * The feedback is linear in the distance between the two centres: at [pullRadius] or farther the content is drawn
 * at full size and opacity; at the target centre it is drawn at `1 - maxScaleReduction` scale and
 * `1 - maxAlphaReduction` alpha.
 *
 * @param catchRadius A drop closer than this dismisses the overlay.
 * @param pullRadius Feedback starts closer than this. Must not be smaller than [catchRadius].
 * @param maxScaleReduction How much the content shrinks at the target centre (0 to 1).
 * @param maxAlphaReduction How much the content fades at the target centre (0 to 1).
 */
internal class DismissGeometry(
    val catchRadius: Float,
    val pullRadius: Float = catchRadius,
    val maxScaleReduction: Float = DEFAULT_MAX_SCALE_REDUCTION,
    val maxAlphaReduction: Float = DEFAULT_MAX_ALPHA_REDUCTION,
) {
    init {
        require(catchRadius >= 0f) { "catchRadius must be >= 0, was $catchRadius" }
        require(pullRadius >= catchRadius) { "pullRadius ($pullRadius) must be >= catchRadius ($catchRadius)" }
        require(maxScaleReduction in 0f..1f) { "maxScaleReduction must be in 0..1, was $maxScaleReduction" }
        require(maxAlphaReduction in 0f..1f) { "maxAlphaReduction must be in 0..1, was $maxAlphaReduction" }
    }

    /**
     * Decides the proximity and the visual feedback for an overlay whose centre is at
     * ([overlayCenterX], [overlayCenterY]) while the target's centre is at ([targetCenterX], [targetCenterY]).
     */
    fun evaluate(
        overlayCenterX: Float,
        overlayCenterY: Float,
        targetCenterX: Float,
        targetCenterY: Float,
    ): DismissFeedback {
        val distance = hypot(
            (overlayCenterX - targetCenterX).toDouble(),
            (overlayCenterY - targetCenterY).toDouble(),
        )
        val pull = pullRadius.toDouble()
        if (!(distance < pull)) return DismissFeedback.None

        // 0 at the edge of the pull radius, 1 at the target centre.
        val progress = ((pull - distance) / pull).coerceIn(0.0, 1.0).toFloat()
        val proximity = if (distance < catchRadius.toDouble()) DismissProximity.OVER else DismissProximity.NEAR
        return DismissFeedback(
            proximity = proximity,
            scale = 1f - (progress * maxScaleReduction),
            alpha = 1f - (progress * maxAlphaReduction),
        )
    }

    companion object {
        /** Content shrinks from 1.0 to 0.4 at the target centre. */
        const val DEFAULT_MAX_SCALE_REDUCTION = 0.6f

        /** Content fades from 1.0 to 0.3 at the target centre. */
        const val DEFAULT_MAX_ALPHA_REDUCTION = 0.7f
    }
}

/** The dismiss target's background for [proximity]: [near] only applies when it is specified. */
internal fun dismissTargetColor(proximity: DismissProximity, normal: Color, near: Color, active: Color): Color =
    when (proximity) {
        DismissProximity.NONE -> normal
        DismissProximity.NEAR -> if (near.isSpecified) near else normal
        DismissProximity.OVER -> active
    }
