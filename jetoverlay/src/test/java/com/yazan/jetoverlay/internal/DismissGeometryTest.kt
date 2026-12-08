package com.yazan.jetoverlay.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt

class DismissGeometryTest {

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
     * Locks in the 1.2.2 behaviour: the same hover decision and bit-identical scale and alpha as the collision
     * code that lived in OverlayService, for a grid of window positions, window sizes (zero, odd, larger than
     * the screen) and screen sizes (portrait, landscape, small).
     */
    @Test
    fun matchesTheOriginalServiceCollisionExactly() {
        val screens = listOf(1080 to 2424, 2424 to 1080, 720 to 1280, 1 to 1)
        val sizes = listOf(0 to 0, 263 to 263, 1 to 3, 157 to 401, 3000 to 3000)
        var checked = 0
        var over = 0
        for ((screenWidth, screenHeight) in screens) {
            for ((w, h) in sizes) {
                for (x in -400..screenWidth + 400 step 37) {
                    for (y in -400..screenHeight + 400 step 41) {
                        val expected = originalCollision(x, y, w, h, screenWidth, screenHeight)
                        val actual = legacy.evaluate(
                            overlayCenterX = (x + (w / 2)).toFloat(),
                            overlayCenterY = (y + (h / 2)).toFloat(),
                            targetCenterX = (screenWidth / 2).toFloat(),
                            targetCenterY = (screenHeight - 150).toFloat(),
                        )
                        val where = "x=$x y=$y w=$w h=$h screen=${screenWidth}x$screenHeight"
                        assertEquals(where, expected.hovering, actual.isOver)
                        assertEquals(where, expected.scale.toRawBits(), actual.scale.toRawBits())
                        assertEquals(where, expected.alpha.toRawBits(), actual.alpha.toRawBits())
                        checked++
                        if (expected.hovering) over++
                    }
                }
            }
        }
        // The grid must exercise both sides of the radius, or the comparison above proves little.
        assertTrue("checked=$checked", checked > 10_000)
        assertTrue("over=$over", over > 100)
    }

    private data class OriginalEffects(val hovering: Boolean, val scale: Float, val alpha: Float)

    /** Verbatim copy of the collision maths from OverlayService.checkDismissCollision in 1.2.2. */
    private fun originalCollision(x: Int, y: Int, w: Int, h: Int, screenWidth: Int, screenHeight: Int): OriginalEffects {
        val overlayCenterX = x + (w / 2)
        val overlayCenterY = y + (h / 2)
        val targetCenterX = screenWidth / 2
        val targetCenterY = screenHeight - 150
        val distance = hypot(
            (overlayCenterX - targetCenterX).toDouble(),
            (overlayCenterY - targetCenterY).toDouble()
        )
        val threshold = 350.0
        return if (distance < threshold) {
            val progress = ((threshold - distance) / threshold).coerceIn(0.0, 1.0).toFloat()
            OriginalEffects(true, 1f - (progress * 0.6f), 1f - (progress * 0.7f))
        } else {
            OriginalEffects(false, 1f, 1f)
        }
    }
}
