package com.yazan.jetoverlay.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class OverlayPlacementTest {

    // A phone-like screen in dp, turned into pixels at each density: status bar 24 dp, navigation bar 48 dp.
    private fun portrait(density: Float) = screen(411, 923, top = 24, bottom = 48, left = 0, right = 0, density)

    // The same phone turned: the cutout (24 dp) on the left, a gesture bar (20 dp) at the bottom.
    private fun landscape(density: Float) = screen(923, 411, top = 0, bottom = 20, left = 24, right = 0, density)

    private fun screen(w: Int, h: Int, top: Int, bottom: Int, left: Int, right: Int, density: Float): ScreenGeometry {
        fun px(dp: Int) = (dp * density).roundToInt()
        return ScreenGeometry(
            screen = PixelArea(0, 0, px(w), px(h)),
            safe = PixelArea(px(left), px(top), px(w) - px(right), px(h) - px(bottom)),
            density = density,
        )
    }

    private val orientations: List<(Float) -> ScreenGeometry> = listOf(::portrait, ::landscape)

    @Test
    fun windowAreaIsTheSafeAreaShiftedByTheOrigin() {
        val area = OverlayPlacement.windowArea(PixelArea(10, 152, 1080, 2298), PixelPosition(0, 152))
        assertEquals(PixelArea(10, 0, 1080, 2146), area)
    }

    @Test
    fun estimatedOriginIsTheTopLeftOfTheSafeArea() {
        for (density in DENSITIES) {
            for (orientation in orientations) {
                val geometry = orientation(density)
                val expected = PixelPosition(geometry.safe.left, geometry.safe.top)
                assertEquals(expected, OverlayPlacement.estimatedOrigin(geometry))
            }
        }
    }

    @Test
    fun anOriginBetweenTheScreenAndTheSafeAreaCornersIsPlausible() {
        for (density in DENSITIES) {
            for (orientation in orientations) {
                val geometry = orientation(density)
                val safe = geometry.safe
                assertTrue(OverlayPlacement.isPlausibleOrigin(PixelPosition(0, 0), geometry))
                assertTrue(OverlayPlacement.isPlausibleOrigin(PixelPosition(safe.left, safe.top), geometry))
                assertTrue(OverlayPlacement.isPlausibleOrigin(PixelPosition(0, safe.top), geometry))
            }
        }
    }

    @Test
    fun anOriginMeasuredFromAWindowThatHasNotMovedYetIsNotPlausible() {
        // The emulator case: a window that docked at y = 912 in landscape still reported its portrait place.
        val landscape = ScreenGeometry(PixelArea(0, 0, 2400, 1080), PixelArea(128, 0, 2400, 1080), density = 2.625f)
        assertFalse(OverlayPlacement.isPlausibleOrigin(PixelPosition(128, 1192), landscape))
        assertFalse(OverlayPlacement.isPlausibleOrigin(PixelPosition(-40, 0), landscape))
        assertFalse(OverlayPlacement.isPlausibleOrigin(PixelPosition(200, 0), landscape))
        assertFalse(OverlayPlacement.isPlausibleOrigin(PixelPosition(0, -10), landscape))
    }

    @Test
    fun aWindowShownAtTheOriginStaysThereWhenItFits() {
        for (density in DENSITIES) {
            for (orientation in orientations) {
                val geometry = orientation(density)
                val area = OverlayPlacement.windowArea(geometry.safe, OverlayPlacement.estimatedOrigin(geometry))
                val size = geometry.px(64f)
                val minVisible = geometry.px(48f)
                val position =
                    OverlayPlacement.constrain(0, 0, size, size, area, keepOnScreen = true, minVisible = minVisible)
                assertEquals("density=$density", PixelPosition(0, 0), position)
            }
        }
    }

    @Test
    fun keepOnScreenPullsAWindowShownOutsideBackIntoTheSafeArea() {
        for (density in DENSITIES) {
            for (orientation in orientations) {
                val geometry = orientation(density)
                val area = OverlayPlacement.windowArea(geometry.safe, OverlayPlacement.estimatedOrigin(geometry))
                val size = geometry.px(64f)
                for ((x, y) in listOf(-500 to -500, 100_000 to 100_000, -1 to 100_000, 100_000 to -1)) {
                    val minVisible = geometry.px(48f)
                    val p =
                        OverlayPlacement.constrain(x, y, size, size, area, keepOnScreen = true, minVisible = minVisible)
                    val where = "density=$density at ($x, $y) -> $p in $area"
                    assertTrue(where, p.x >= area.left && p.x + size <= area.right)
                    assertTrue(where, p.y >= area.top && p.y + size <= area.bottom)
                }
            }
        }
    }

    @Test
    fun withoutKeepOnScreenAtLeast48DpStaysGrabbable() {
        for (density in DENSITIES) {
            for (orientation in orientations) {
                val geometry = orientation(density)
                val area = OverlayPlacement.windowArea(geometry.safe, OverlayPlacement.estimatedOrigin(geometry))
                val size = geometry.px(120f)
                val min = geometry.px(48f)
                for ((x, y) in listOf(-100_000 to -100_000, 100_000 to 100_000)) {
                    val p = OverlayPlacement.constrain(x, y, size, size, area, keepOnScreen = false, minVisible = min)
                    val visibleX = minOf(p.x + size, area.right) - maxOf(p.x, area.left)
                    val visibleY = minOf(p.y + size, area.bottom) - maxOf(p.y, area.top)
                    assertEquals("density=$density", min, visibleX)
                    assertEquals("density=$density", min, visibleY)
                }
            }
        }
    }

    @Test
    fun keepGrabbableLetsAWindowHangOverTheEdgeButNoFurther() {
        val area = PixelArea(0, 0, 1000, 2000)
        assertEquals(PixelPosition(-50, 1900), OverlayPlacement.keepGrabbable(-50, 1900, 200, 200, area, 48))
        assertEquals(PixelPosition(-152, -152), OverlayPlacement.keepGrabbable(-999, -999, 200, 200, area, 48))
        assertEquals(PixelPosition(952, 1952), OverlayPlacement.keepGrabbable(5000, 5000, 200, 200, area, 48))
    }

    @Test
    fun keepGrabbableKeepsASmallWindowWhole() {
        // A 30 px window is smaller than the 48 px rule: all of it stays inside.
        val area = PixelArea(0, 0, 1000, 2000)
        assertEquals(PixelPosition(0, 0), OverlayPlacement.keepGrabbable(-999, -999, 30, 30, area, 48))
        assertEquals(PixelPosition(970, 1970), OverlayPlacement.keepGrabbable(5000, 5000, 30, 30, area, 48))
    }

    @Test
    fun keepGrabbableSurvivesDegenerateInput() {
        val empty = PixelArea(100, 100, 100, 100)
        assertEquals(PixelPosition(100, 100), OverlayPlacement.keepGrabbable(0, 0, 0, 0, empty, 48))
        assertEquals(PixelPosition(0, 0), OverlayPlacement.keepGrabbable(0, 0, -5, -5, PixelArea(0, 0, 10, 10), -1))
        // An inverted area is treated as empty, not as an exception: the window touches it.
        assertEquals(PixelPosition(40, 40), OverlayPlacement.keepGrabbable(0, 0, 10, 10, PixelArea(50, 50, 0, 0), 48))
    }

    @Test
    fun proportionalKeepsTheCornerAcrossARotation() {
        for (density in DENSITIES) {
            val from = portrait(density)
            val to = landscape(density)
            val fromArea = OverlayPlacement.windowArea(from.safe, OverlayPlacement.estimatedOrigin(from))
            val toArea = OverlayPlacement.windowArea(to.safe, OverlayPlacement.estimatedOrigin(to))
            val size = from.px(64f)

            // Bottom-right corner stays bottom-right.
            val (right, bottom) = fromArea.right - size to fromArea.bottom - size
            val corner = OverlayPlacement.proportional(right, bottom, size, size, fromArea, toArea)
            val clamped = OverlayPlacement.constrain(corner.x, corner.y, size, size, toArea, true, to.px(48f))
            assertEquals("density=$density", PixelPosition(toArea.right - size, toArea.bottom - size), clamped)

            // Docked to the left edge, halfway down: still docked, still halfway.
            val halfway = fromArea.top + (fromArea.height - size) / 2
            val docked = OverlayPlacement.proportional(fromArea.left, halfway, size, size, fromArea, toArea)
            assertEquals("density=$density", toArea.left, docked.x)
            assertTrue("density=$density $docked", abs(docked.y - (toArea.top + (toArea.height - size) / 2)) <= 1)

            // The centre stays the centre.
            val middle = OverlayPlacement.proportional(
                fromArea.left + (fromArea.width - size) / 2, fromArea.top + (fromArea.height - size) / 2,
                size, size, fromArea, toArea,
            )
            assertTrue("density=$density $middle", abs(middle.x + size / 2 - (toArea.left + toArea.width / 2)) <= 2)
            assertTrue("density=$density $middle", abs(middle.y + size / 2 - (toArea.top + toArea.height / 2)) <= 2)
        }
    }

    @Test
    fun rotatingThereAndBackDoesNotDrift() {
        for (density in DENSITIES) {
            val a = portrait(density)
            val b = landscape(density)
            val areaA = OverlayPlacement.windowArea(a.safe, OverlayPlacement.estimatedOrigin(a))
            val areaB = OverlayPlacement.windowArea(b.safe, OverlayPlacement.estimatedOrigin(b))
            val size = a.px(64f)
            val start = PixelPosition(areaA.width / 3, areaA.height / 4)
            var p = start
            repeat(10) {
                p = OverlayPlacement.proportional(p.x, p.y, size, size, areaA, areaB)
                p = OverlayPlacement.proportional(p.x, p.y, size, size, areaB, areaA)
            }
            assertTrue("density=$density drifted from $start to $p", abs(p.x - start.x) <= 3 && abs(p.y - start.y) <= 3)
        }
    }

    @Test
    fun proportionalHandlesAnEmptyArea() {
        val p = OverlayPlacement.proportional(10, 10, 20, 20, PixelArea(0, 0, 0, 0), PixelArea(0, 0, 200, 100))
        assertEquals(PixelPosition(90, 40), p)
    }

    @Test
    fun centreOnScreenAddsTheOrigin() {
        assertEquals(PixelPoint(150f, 352f), OverlayPlacement.centreOnScreen(100, 150, 100, 100, PixelPosition(0, 152)))
    }

    @Test
    fun estimatedTargetSitsAboveTheSafeBottom() {
        for (density in DENSITIES) {
            for (orientation in orientations) {
                val geometry = orientation(density)
                val centre = OverlayPlacement.estimatedTargetCentre(geometry, geometry.px(40f), geometry.px(60f))
                assertEquals(geometry.screen.width / 2f, centre.x, 0.5f)
                assertEquals(geometry.safe.bottom - geometry.px(40f) - geometry.px(60f) / 2f, centre.y, 0.5f)
                assertTrue(centre.y < geometry.safe.bottom)
            }
        }
    }

    /**
     * The point of Phase 2: an overlay dropped right on the visible target is dismissed in every density and
     * orientation, and one dropped well clear of it is not.
     */
    @Test
    fun aDropOnTheVisibleTargetDismissesEverywhere() {
        for (density in DENSITIES) {
            for (orientation in orientations) {
                val geometry = orientation(density)
                val origin = OverlayPlacement.estimatedOrigin(geometry)
                val dismiss = OverlayPlacement.dismissGeometry(88f, 150f, density)
                val target = OverlayPlacement.estimatedTargetCentre(geometry, geometry.px(40f), geometry.px(60f))
                val size = geometry.px(64f)

                // Window position that puts the overlay's centre on the target's centre.
                val onTarget = PixelPosition(
                    (target.x - origin.x - size / 2f).roundToInt(),
                    (target.y - origin.y - size / 2f).roundToInt(),
                )
                val centre = OverlayPlacement.centreOnScreen(onTarget.x, onTarget.y, size, size, origin)
                assertTrue("density=$density", dismiss.evaluate(centre.x, centre.y, target.x, target.y).isOver)

                // 100 dp above the target is not a drop.
                val above =
                    OverlayPlacement.centreOnScreen(onTarget.x, onTarget.y - geometry.px(100f), size, size, origin)
                assertTrue("density=$density", !dismiss.evaluate(above.x, above.y, target.x, target.y).isOver)
            }
        }
    }

    private companion object {
        val DENSITIES = listOf(1.0f, 2.0f, 2.625f, 3.5f)
    }
}
