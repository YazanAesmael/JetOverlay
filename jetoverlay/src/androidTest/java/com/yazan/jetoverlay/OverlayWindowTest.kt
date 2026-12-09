package com.yazan.jetoverlay

import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class OverlayWindowTest {

    @get:Rule
    val overlays = OverlayTestRule()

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
    fun draggedOverlayFollowsTheFinger() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "drag", initialX = 100, initialY = 900)) }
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
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "trash", initialX = 100, initialY = 600)) }
        val window = overlays.waitForWindow("trash")
        val start = overlays.windowParams(window)
        val (x, y) = overlays.centreOnScreen(window)
        val size = overlays.onMain { window.width to window.height }

        // The drop counts when the window's centre, in window coordinates, is near the bottom-centre target.
        val metrics = overlays.context.resources.displayMetrics
        val dx = metrics.widthPixels / 2f - (start.x + size.first / 2f)
        val dy = metrics.heightPixels - 150f - (start.y + size.second / 2f)
        val release = overlays.pressAndMove(x, y, x + dx, y + dy)
        overlays.waitUntil("dismiss target shown") { overlays.dismissTargetVisible() }
        release()

        overlays.waitUntil("overlay dismissed") { !OverlaySdk.isOverlayActive("trash") }
        overlays.waitUntil("window removed") { !overlays.isAttached(window) }
        overlays.waitUntil("dismiss target hidden") { !overlays.dismissTargetVisible() }
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
    }

    @Test
    fun anOverlayCanHideItselfFromItsOwnClickHandler() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "closable", initialX = 100, initialY = 900)) }
        val window = overlays.waitForWindow("closable")
        val (x, y) = overlays.centreOnScreen(window)

        overlays.tap(x, y)

        overlays.waitUntil("overlay hidden") { !OverlaySdk.isOverlayActive("closable") }
        overlays.waitUntil("window removed") { !overlays.isAttached(window) }
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
        assertEquals(1, overlays.taps["closable"]?.get())
    }
}
