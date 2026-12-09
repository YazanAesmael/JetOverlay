package com.yazan.jetoverlay.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt

class DismissGeometryTest {

    /** A plain 350 px radius, the size the 1.2.x service used, as a convenient example. */
    private val legacy = DismissGeometry(catchRadius = 350f)

    @Test
    fun farFromTargetGivesNoFeedback() {
        val feedback = legacy.evaluate(100f, 100f, 540f, 2274f)

        assertEquals(DismissFeedback.None, feedback)
        assertFalse(feedback.isOver)
    }

    @Test
    fun exactlyOnTheRadiusIsOutside() {
        val feedback = legacy.evaluate(540f, 2274f - 350f, 540f, 2274f)

        assertEquals(DismissProximity.NONE, feedback.proximity)
        assertEquals(1f, feedback.scale)
        assertEquals(1f, feedback.alpha)
    }

    @Test
    fun justInsideTheRadiusIsOverWithAlmostNoEffect() {
        val feedback = legacy.evaluate(540f, 2274f - 349f, 540f, 2274f)

        assertEquals(DismissProximity.OVER, feedback.proximity)
        assertEquals(1f - (1f / 350f) * 0.6f, feedback.scale, 1e-6f)
        assertEquals(1f - (1f / 350f) * 0.7f, feedback.alpha, 1e-6f)
    }

    @Test
    fun atTheTargetCentreTheEffectIsStrongest() {
        val feedback = legacy.evaluate(540f, 2274f, 540f, 2274f)

        assertEquals(DismissProximity.OVER, feedback.proximity)
        assertEquals(0.4f, feedback.scale, 1e-6f)
        assertEquals(0.3f, feedback.alpha, 1e-6f)
    }

    @Test
    fun halfwayTheEffectIsHalfway() {
        val feedback = legacy.evaluate(540f + 175f, 2274f, 540f, 2274f)

        assertEquals(0.7f, feedback.scale, 1e-6f)
        assertEquals(0.65f, feedback.alpha, 1e-6f)
    }

    @Test
    fun distanceIsTheSameInEveryDirection() {
        val d = 200f
        val diagonal = d / sqrt(2f)
        val results = listOf(
            legacy.evaluate(d, 0f, 0f, 0f),
            legacy.evaluate(-d, 0f, 0f, 0f),
            legacy.evaluate(0f, d, 0f, 0f),
            legacy.evaluate(0f, -d, 0f, 0f),
            legacy.evaluate(diagonal, diagonal, 0f, 0f),
            legacy.evaluate(-diagonal, -diagonal, 0f, 0f),
        )

        results.forEach {
            assertEquals(DismissProximity.OVER, it.proximity)
            assertEquals(results.first().scale, it.scale, 1e-5f)
            assertEquals(results.first().alpha, it.alpha, 1e-5f)
        }
    }

    @Test
    fun effectGrowsSteadilyTowardsTheTarget() {
        var previousScale = 1f
        var previousAlpha = 1f
        for (distance in 350 downTo 0 step 5) {
            val feedback = legacy.evaluate(distance.toFloat(), 0f, 0f, 0f)
            assertTrue("scale at $distance", feedback.scale <= previousScale)
            assertTrue("alpha at $distance", feedback.alpha <= previousAlpha)
            previousScale = feedback.scale
            previousAlpha = feedback.alpha
        }
    }

    @Test
    fun betweenCatchAndPullRadiusIsNearAndDoesNotDismiss() {
        val geometry = DismissGeometry(catchRadius = 100f, pullRadius = 300f)

        assertEquals(DismissProximity.NONE, geometry.evaluate(300f, 0f, 0f, 0f).proximity)
        assertEquals(DismissProximity.NEAR, geometry.evaluate(299f, 0f, 0f, 0f).proximity)
        assertEquals(DismissProximity.NEAR, geometry.evaluate(100f, 0f, 0f, 0f).proximity)
        assertEquals(DismissProximity.OVER, geometry.evaluate(99f, 0f, 0f, 0f).proximity)
        assertFalse(geometry.evaluate(200f, 0f, 0f, 0f).isOver)
        assertTrue(geometry.evaluate(50f, 0f, 0f, 0f).isOver)
    }

    @Test
    fun nearFeedbackFollowsThePullRadius() {
        val geometry = DismissGeometry(catchRadius = 100f, pullRadius = 300f)

        val feedback = geometry.evaluate(150f, 0f, 0f, 0f)

        assertEquals(1f - 0.5f * 0.6f, feedback.scale, 1e-6f)
        assertEquals(1f - 0.5f * 0.7f, feedback.alpha, 1e-6f)
    }

    @Test
    fun targetAtTheScreenEdgeStillWorks() {
        // Target centred on the corner of the screen, overlay partly off-screen.
        val atCorner = legacy.evaluate(-100f, 2424f + 50f, 0f, 2424f)

        assertEquals(DismissProximity.OVER, atCorner.proximity)
        assertEquals(1f - ((350.0 - hypot(100.0, 50.0)) / 350.0).toFloat() * 0.6f, atCorner.scale, 1e-6f)
    }

    @Test
    fun zeroRadiiNeverDismissAndNeverDivideByZero() {
        val geometry = DismissGeometry(catchRadius = 0f, pullRadius = 0f)

        assertEquals(DismissFeedback.None, geometry.evaluate(0f, 0f, 0f, 0f))
        assertEquals(DismissFeedback.None, geometry.evaluate(10f, 10f, 0f, 0f))
    }

    @Test
    fun customReductionsAreApplied() {
        val geometry = DismissGeometry(catchRadius = 100f, maxScaleReduction = 0f, maxAlphaReduction = 1f)

        val feedback = geometry.evaluate(0f, 0f, 0f, 0f)

        assertEquals(1f, feedback.scale, 0f)
        assertEquals(0f, feedback.alpha, 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun pullRadiusSmallerThanCatchRadiusIsRejected() {
        DismissGeometry(catchRadius = 200f, pullRadius = 100f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeCatchRadiusIsRejected() {
        DismissGeometry(catchRadius = -1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun scaleReductionAboveOneIsRejected() {
        DismissGeometry(catchRadius = 10f, maxScaleReduction = 1.5f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun alphaReductionBelowZeroIsRejected() {
        DismissGeometry(catchRadius = 10f, maxAlphaReduction = -0.1f)
    }

    /**
     * The dismiss zone is defined in dp, so it covers the same physical distance on every density, in portrait and
     * in landscape. (Up to 1.2.x it was a fixed 350 px from a point 150 px above the bottom of the screen, so it was
     * huge on low-density screens and covered most of the height in landscape.)
     */
    @Test
    fun dpRadiiCoverTheSameDistanceOnEveryDensityAndOrientation() {
        for (density in DENSITIES) {
            val geometry = OverlayPlacement.dismissGeometry(catchRadiusDp = 88f, feedbackRadiusDp = 150f, density = density)
            for ((widthDp, heightDp) in listOf(411 to 923, 923 to 411)) {
                val targetX = widthDp * density / 2f
                val targetY = (heightDp - 100) * density
                val where = "density=$density screen=${widthDp}x${heightDp}dp"

                // 87 dp away, in any direction, is a drop; 89 dp is not.
                for ((dx, dy) in listOf(1f to 0f, 0f to -1f, -0.6f to -0.8f)) {
                    val inside = geometry.evaluate(targetX + dx * 87f * density, targetY + dy * 87f * density, targetX, targetY)
                    val outside = geometry.evaluate(targetX + dx * 89f * density, targetY + dy * 89f * density, targetX, targetY)
                    assertTrue(where, inside.isOver)
                    assertFalse(where, outside.isOver)
                    // Between the catch and feedback radii the overlay is warned but not dismissed.
                    assertEquals(where, DismissProximity.NEAR, outside.proximity)
                }
                val far = geometry.evaluate(targetX, targetY - 151f * density, targetX, targetY)
                assertEquals(where, DismissProximity.NONE, far.proximity)

                // The feedback depends only on the distance in dp.
                val halfway = geometry.evaluate(targetX, targetY - 75f * density, targetX, targetY)
                assertEquals(where, 1f - 0.5f * 0.6f, halfway.scale, 1e-4f)
                assertEquals(where, 1f - 0.5f * 0.7f, halfway.alpha, 1e-4f)
            }
        }
    }

    @Test
    fun feedbackRadiusBelowTheCatchRadiusIsRaisedToIt() {
        val geometry = OverlayPlacement.dismissGeometry(catchRadiusDp = 100f, feedbackRadiusDp = 20f, density = 2f)
        assertEquals(200f, geometry.catchRadius, 0f)
        assertEquals(200f, geometry.pullRadius, 0f)
    }

    @Test
    fun unspecifiedRadiiFallBackToTheDefaults() {
        val geometry = OverlayPlacement.dismissGeometry(Float.NaN, Float.NaN, density = 2f)
        assertEquals(OverlayDefaults.CATCH_RADIUS.value * 2f, geometry.catchRadius, 0f)
        assertEquals(OverlayDefaults.FEEDBACK_RADIUS.value * 2f, geometry.pullRadius, 0f)
    }

    @Test
    fun negativeRadiusNeverDismisses() {
        val geometry = OverlayPlacement.dismissGeometry(catchRadiusDp = -10f, feedbackRadiusDp = -10f, density = 2f)
        assertFalse(geometry.evaluate(0f, 0f, 0f, 0f).isOver)
    }

    private companion object {
        val DENSITIES = listOf(1.0f, 2.0f, 2.625f, 3.5f)
    }
}
