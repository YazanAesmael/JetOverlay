package com.yazan.jetoverlay.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionClampTest {

    private val portrait = PixelArea(left = 0, top = 0, right = 1080, bottom = 2424)
    private val landscape = PixelArea(left = 0, top = 0, right = 2424, bottom = 1080)

    @Test
    fun windowInsideTheAreaIsNotMoved() {
        assertEquals(PixelPosition(100, 200), PositionClamp.clamp(100, 200, 263, 263, portrait))
    }

    @Test
    fun windowPastTheStartEdgesIsPulledBackIn() {
        assertEquals(PixelPosition(0, 0), PositionClamp.clamp(-500, -40, 263, 263, portrait))
    }

    @Test
    fun windowPastTheEndEdgesIsPulledBackIn() {
        assertEquals(PixelPosition(1080 - 263, 2424 - 263), PositionClamp.clamp(5000, 9999, 263, 263, portrait))
    }

    @Test
    fun windowTouchingTheEdgesIsNotMoved() {
        assertEquals(PixelPosition(0, 0), PositionClamp.clamp(0, 0, 263, 263, portrait))
        assertEquals(PixelPosition(817, 2161), PositionClamp.clamp(817, 2161, 263, 263, portrait))
    }

    @Test
    fun zeroSizeWindowCanReachEveryEdge() {
        assertEquals(PixelPosition(1080, 2424), PositionClamp.clamp(2000, 3000, 0, 0, portrait))
        assertEquals(PixelPosition(0, 0), PositionClamp.clamp(-5, -5, 0, 0, portrait))
    }

    @Test
    fun negativeSizeIsTreatedAsZero() {
        // WRAP_CONTENT is -2; an unmeasured window must not be clamped as if it were 2 px past the edge.
        assertEquals(PixelPosition(1080, 2424), PositionClamp.clamp(2000, 3000, -2, -2, portrait))
    }

    @Test
    fun windowExactlyTheSizeOfTheAreaIsPinnedToIt() {
        assertEquals(PixelPosition(0, 0), PositionClamp.clamp(300, -300, 1080, 2424, portrait))
    }

    @Test
    fun windowWiderThanTheAreaKeepsCoveringIt() {
        val width = 1500 // 420 px wider than the screen

        assertEquals(0, PositionClamp.clampAxis(100, width, 0, 1080))
        assertEquals(-420, PositionClamp.clampAxis(-1000, width, 0, 1080))
        // Anywhere in between is allowed: the window still covers the whole area.
        assertEquals(-200, PositionClamp.clampAxis(-200, width, 0, 1080))
    }

    @Test
    fun windowTallerThanALandscapeScreenCanStillBeGrabbedAndMovedSideways() {
        val clamped = PositionClamp.clamp(x = 3000, y = 500, width = 300, height = 1200, area = landscape)

        assertEquals(2424 - 300, clamped.x)
        assertEquals(0, clamped.y)
        // The window covers the full height, so any point of the screen's height lands on it.
        assertTrue(clamped.y <= landscape.top && clamped.y + 1200 >= landscape.bottom)
    }

    @Test
    fun everyClampedWindowOverlapsTheArea() {
        val sizes = listOf(0, 1, 263, 1080, 2424, 5000)
        for (area in listOf(portrait, landscape, PixelArea(0, 152, 1080, 2361))) {
            for (w in sizes) for (h in sizes) {
                for (x in -6000..6000 step 997) for (y in -6000..6000 step 1009) {
                    val p = PositionClamp.clamp(x, y, w, h, area)
                    val where = "x=$x y=$y w=$w h=$h area=$area -> $p"
                    if (w <= area.width) {
                        assertTrue(where, p.x >= area.left && p.x + w <= area.right)
                    } else {
                        assertTrue(where, p.x <= area.left && p.x + w >= area.right)
                    }
                    if (h <= area.height) {
                        assertTrue(where, p.y >= area.top && p.y + h <= area.bottom)
                    } else {
                        assertTrue(where, p.y <= area.top && p.y + h >= area.bottom)
                    }
                }
            }
        }
    }

    @Test
    fun areaThatDoesNotStartAtZeroIsRespected() {
        // Window space that starts below a 152 px status bar and ends above a 63 px navigation bar.
        val area = PixelArea(left = 0, top = 152, right = 1080, bottom = 2361)

        assertEquals(PixelPosition(0, 152), PositionClamp.clamp(-10, 0, 263, 263, area))
        assertEquals(PixelPosition(817, 2361 - 263), PositionClamp.clamp(900, 2400, 263, 263, area))
    }

    @Test
    fun clampingIsIdempotent() {
        val once = PositionClamp.clamp(-777, 4321, 263, 1200, landscape)
        val twice = PositionClamp.clamp(once.x, once.y, 263, 1200, landscape)

        assertEquals(once, twice)
    }

    @Test
    fun invertedAreaIsTreatedAsEmptyWithoutThrowing() {
        val inverted = PixelArea(left = 500, top = 500, right = 100, bottom = 100)

        assertEquals(0, inverted.width)
        assertEquals(0, inverted.height)
        assertEquals(PixelPosition(500, 500), PositionClamp.clamp(900, 900, 0, 0, inverted))
        val p = PositionClamp.clamp(0, 0, 50, 50, inverted)
        assertTrue("$p", p.x in 450..500 && p.y in 450..500)
    }
}
