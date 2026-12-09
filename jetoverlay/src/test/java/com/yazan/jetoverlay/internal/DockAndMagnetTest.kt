package com.yazan.jetoverlay.internal

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class DockAndMagnetTest {

    private val area = PixelArea(0, 0, 1000, 2000)
    private val minVisible = 126 // 48 dp at 2.625

    private fun dock(x: Int, y: Int = 500, width: Int = 200, height: Int = 200, peek: Int? = null, margin: Int = 0, keepOnScreen: Boolean = true) =
        OverlayPlacement.dock(x, y, width, height, area, peek, margin, keepOnScreen, minVisible)

    // ---------------------------------------------------------------------------------------------- docking

    @Test
    fun aWindowDocksToTheEdgeNearerItsCentre() {
        assertEquals(PixelPosition(0, 500), dock(x = 100))
        assertEquals(PixelPosition(800, 500), dock(x = 700))
        // Centre at 499 is left of the middle (500); at 500 it goes right.
        assertEquals(0, dock(x = 399).x)
        assertEquals(800, dock(x = 400).x)
    }

    @Test
    fun aWindowDroppedPastAnEdgeDocksToThatEdge() {
        assertEquals(0, dock(x = -150).x)
        assertEquals(800, dock(x = 950).x)
    }

    @Test
    fun theMarginKeepsAGapToTheEdge() {
        assertEquals(24, dock(x = 100, margin = 24).x)
        assertEquals(776, dock(x = 700, margin = 24).x)
        assertEquals(0, dock(x = 100, margin = -5).x)
    }

    @Test
    fun withPeekOnlyThePeekStaysOnScreen() {
        assertEquals(-50, dock(x = 100, peek = 150).x)       // 150 of 200 px visible on the left
        assertEquals(850, dock(x = 700, peek = 150).x)       // 150 visible on the right
        assertEquals(-50, dock(x = 100, peek = 150, margin = 40).x) // margin is not used with peek
    }

    @Test
    fun peekNeverHidesMoreThanStaysGrabbable() {
        assertEquals(-(200 - minVisible), dock(x = 100, peek = 10).x)
        assertEquals(1000 - minVisible, dock(x = 700, peek = 0).x)
    }

    @Test
    fun aWindowNarrowerThanThePeekIsFullyVisible() {
        assertEquals(0, dock(x = 10, width = 100, peek = 150).x)
        assertEquals(900, dock(x = 800, width = 100, peek = 150).x)
    }

    @Test
    fun verticallyTheUsualRulesApply() {
        assertEquals(1800, dock(x = 100, y = 5000).y)
        assertEquals(0, dock(x = 100, y = -300).y)
        // Without keepOnScreen it may hang over, keeping 48 dp visible.
        assertEquals(2000 - minVisible, dock(x = 100, y = 5000, keepOnScreen = false).y)
    }

    @Test
    fun aWindowWithNoSizeYetDocksByItsPosition() {
        assertEquals(0, dock(x = 100, width = 0).x)
        assertEquals(1000, dock(x = 700, width = 0).x)
    }

    @Test
    fun dockingIsStable() {
        for (x in listOf(-500, 0, 250, 399, 400, 600, 800, 1500)) {
            for (peek in listOf(null, 150, 10)) {
                val once = dock(x = x, peek = peek)
                assertEquals("x=$x peek=$peek", once, dock(x = once.x, y = once.y, peek = peek))
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- magnet

    private val target = PixelPoint(500f, 1800f)

    @Test
    fun noPullOutsideTheRadiusOrWithoutStrength() {
        val far = PixelPoint(500f, 1400f)
        assertEquals(far, OverlayPlacement.magnet(far, target, radius = 400f, strength = 1f))
        val near = PixelPoint(500f, 1700f)
        assertEquals(near, OverlayPlacement.magnet(near, target, radius = 400f, strength = 0f))
        assertEquals(near, OverlayPlacement.magnet(near, target, radius = 0f, strength = 1f))
        assertEquals(near, OverlayPlacement.magnet(near, target, radius = Float.NaN, strength = 1f))
    }

    @Test
    fun thePullGrowsTowardTheTargetAndNeverOvershoots() {
        val radius = 400f
        var previous = -1f
        for (d in 0..399 step 7) {
            val centre = PixelPoint(target.x + d * 0.6f, target.y - d * 0.8f)
            val pulled = OverlayPlacement.magnet(centre, target, radius, strength = 0.5f)
            val pulledDistance = hypot(pulled.x - target.x, pulled.y - target.y)
            assertTrue("d=$d pulled=$pulledDistance", pulledDistance <= d + 0.01f)
            // Farther in, farther out: the overlay never jumps back while the finger moves away.
            assertTrue("d=$d not monotonic", pulledDistance >= previous - 0.01f)
            previous = pulledDistance
        }
    }

    @Test
    fun fullStrengthAtTheCentreLandsOnTheTarget() {
        val centre = PixelPoint(target.x + 3f, target.y - 4f)
        val pulled = OverlayPlacement.magnet(centre, target, radius = 400f, strength = 1f)
        assertTrue(hypot(pulled.x - target.x, pulled.y - target.y) < 0.1f)
        // Strength above 1 is treated as 1.
        assertEquals(pulled, OverlayPlacement.magnet(centre, target, radius = 400f, strength = 5f))
    }

    @Test
    fun theMagnetPullsADropIntoTheCatchRadius() {
        val geometry = DismissGeometry(catchRadius = 231f, pullRadius = 394f) // 88 and 150 dp at 2.625
        val centre = PixelPoint(target.x, target.y - 260f)                     // just outside the catch radius
        assertTrue(!geometry.evaluate(centre.x, centre.y, target.x, target.y).isOver)
        val pulled = OverlayPlacement.magnet(centre, target, radius = 394f, strength = 0.5f)
        assertTrue(geometry.evaluate(pulled.x, pulled.y, target.x, target.y).isOver)
    }

    // ---------------------------------------------------------------------------------------------- target colour

    @Test
    fun theTargetColourFollowsProximity() {
        val normal = Color.Black
        val near = Color.Yellow
        val active = Color.Red
        assertEquals(normal, dismissTargetColor(DismissProximity.NONE, normal, near, active))
        assertEquals(near, dismissTargetColor(DismissProximity.NEAR, normal, near, active))
        assertEquals(active, dismissTargetColor(DismissProximity.OVER, normal, near, active))
        // Without a near colour, nothing changes until the overlay is over the target.
        assertEquals(normal, dismissTargetColor(DismissProximity.NEAR, normal, Color.Unspecified, active))
    }

    // ---------------------------------------------------------------------------------------------- saved positions

    @Test
    fun aSavedPositionSurvivesItsTextForm() {
        val saved = SavedPosition(PixelPosition(-50, 1946), PixelArea(0, -152, 1080, 2209))
        assertEquals(saved, SavedPosition.decode(saved.encode()))
    }

    @Test
    fun damagedSavedPositionsAreIgnored() {
        for (text in listOf(null, "", "1,2", "1,2,3,4,5", "a,2,0,0,10,10", "1,2,0,0,10,10,7", "1,2,10,0,0,10")) {
            assertNull(text, SavedPosition.decode(text))
        }
    }
}
