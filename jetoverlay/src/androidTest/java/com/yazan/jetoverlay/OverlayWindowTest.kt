package com.yazan.jetoverlay

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.OverlayShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt
import android.graphics.Color as AndroidColor

@RunWith(AndroidJUnit4::class)
class OverlayWindowTest {

    @get:Rule
    val overlays = OverlayTestRule()

    private fun px(dp: Int) = (dp * overlays.density).roundToInt()

    @Test
    fun widthAndHeightAreDensityIndependentPixels() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "fixed", width = 200.dp, height = 120.dp))
        }

        val window = overlays.waitForWindow("fixed")
        val density = overlays.context.resources.displayMetrics.density
        assertEquals((200 * density).roundToInt(), overlays.onMain { window.width })
        assertEquals((120 * density).roundToInt(), overlays.onMain { window.height })
    }

    @Test
    fun aShadowGivesTheWindowRoomAroundTheContent() {
        // 10 dp of blur and 4 dp of offset: 14 dp of room on every side of the 64 dp content.
        val shadow = OverlayShadow(radius = 10.dp, offset = DpOffset(0.dp, 4.dp))
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "shadowed", shadow = shadow)) }

        val window = overlays.waitForWindow("shadowed")
        val expected = px(64) + 2 * px(14)
        overlays.waitUntil("window sized to the content and the room") {
            val (width, height) = overlays.onMain { window.width to window.height }
            abs(width - expected) <= 1 && abs(height - expected) <= 1
        }
    }

    @Test
    fun aFixedSizeWithAShadowIsTheSizeOfTheContent() {
        val shadow = OverlayShadow(radius = 10.dp, offset = DpOffset(0.dp, 4.dp))
        overlays.onMain {
            val config = OverlayConfig(id = "fixed", width = 100.dp, height = 60.dp, shadow = shadow)
            OverlaySdk.show(overlays.context, config)
        }

        val window = overlays.waitForWindow("fixed")
        assertEquals(px(100) + 2 * px(14), overlays.onMain { window.width })
        assertEquals(px(60) + 2 * px(14), overlays.onMain { window.height })
        // The content fills what the room leaves.
        val content = overlays.hosts.getValue("fixed")
        assertTrue(overlays.onMain { content.width } >= px(100))
    }

    @Test
    fun theShadowIsDrawnInTheRoomAroundTheContentInItsColour() {
        // A solid red band 6 dp wide around the magenta content (spread), blurred by 4 dp; 10 dp of room.
        val shadow = OverlayShadow(radius = 4.dp, spread = 6.dp, color = Color.Red, offset = DpOffset.Zero)
        overlays.onMain {
            val config = OverlayConfig(id = "red", initialX = 200, initialY = 600, shadow = shadow)
            OverlaySdk.show(overlays.context, config)
        }
        val window = overlays.waitForWindow("red")
        Thread.sleep(300)
        val location = overlays.onMain { IntArray(2).also(window::getLocationOnScreen) }
        val height = overlays.onMain { window.height }
        val screenshot = overlays.instrumentation.uiAutomation.takeScreenshot()
        // 3 dp left of the content, halfway down: inside the red band.
        val pixel = screenshot.getPixel(location[0] + px(10) - px(3), location[1] + height / 2)
        screenshot.recycle()
        val (r, g, b) = Triple(AndroidColor.red(pixel), AndroidColor.green(pixel), AndroidColor.blue(pixel))
        assertTrue("shadow pixel was $r,$g,$b", r > 180 && g < 90 && b < 90)
    }

    @Test
    fun draggedOverlayFollowsTheFinger() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "drag", initialX = 100, initialY = 900))
        }
        val window = overlays.waitForWindow("drag")
        val start = overlays.windowParams(window)
        val (x, y) = overlays.centreOnScreen(window)

        val release = overlays.pressAndMove(x, y, x + 200f, y - 300f)
        var moved = start
        val followed = runCatching {
            overlays.waitUntil("window under the finger", timeoutMs = 2_000) {
                moved = overlays.windowParams(window)
                abs(moved.x - start.x - 200) <= 1 && abs(moved.y - start.y + 300) <= 1
            }
        }.isSuccess
        release()

        assertTrue("window moved by (${moved.x - start.x}, ${moved.y - start.y}), finger by (200, -300)", followed)
        assertTrue("a drag away from the target must not dismiss", OverlaySdk.isOverlayActive("drag"))
    }

    @Test
    fun droppingAnOverlayOnTheDismissTargetHidesIt() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "trash", initialX = 100, initialY = 600))
        }
        val window = overlays.waitForWindow("trash")
        val (x, y) = overlays.centreOnScreen(window)

        // Drop the overlay's centre on the target's centre, where the window manager draws it.
        val target = overlays.dismissTargetFrame()
        val release = overlays.pressAndMove(x, y, target.exactCenterX(), target.exactCenterY())
        overlays.waitUntil("dismiss target shown") { overlays.dismissTargetVisible() }
        release()

        overlays.waitUntil("overlay dismissed") { !OverlaySdk.isOverlayActive("trash") }
        overlays.waitUntil("window removed") { !overlays.isAttached(window) }
        overlays.waitUntil("dismiss target hidden") { !overlays.dismissTargetVisible() }
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
    }

    @Test
    fun anOverlayCanHideItselfFromItsOwnClickHandler() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "closable", initialX = 100, initialY = 900))
        }
        val window = overlays.waitForWindow("closable")
        val (x, y) = overlays.centreOnScreen(window)

        overlays.tap(x, y)

        overlays.waitUntil("overlay hidden") { !OverlaySdk.isOverlayActive("closable") }
        overlays.waitUntil("window removed") { !overlays.isAttached(window) }
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
        assertEquals(1, overlays.taps["closable"]?.get())
    }
}
