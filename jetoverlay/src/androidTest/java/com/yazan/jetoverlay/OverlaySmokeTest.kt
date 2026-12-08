package com.yazan.jetoverlay

import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Shows real overlay windows on a device. The rule grants the overlay and notification permissions to the test
 * package through the shell, so the device needs no manual setup.
 */
@RunWith(AndroidJUnit4::class)
class OverlaySmokeTest {

    @get:Rule
    val overlays = OverlayTestRule()

    @Test
    fun showAddsAnOverlayWindowAndHideRemovesItAndStopsTheService() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "smoke", initialX = 40, initialY = 400)) }

        val window = overlays.waitForWindow("smoke")
        assertTrue(OverlaySdk.isOverlayActive("smoke"))
        val params = overlays.windowParams(window)
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
        assertEquals(40, params.x)
        assertEquals(400, params.y)
        assertTrue("service should be running", overlays.isServiceRunning())

        overlays.onMain { OverlaySdk.hide("smoke") }

        overlays.waitUntil("overlay window removed") { !overlays.isAttached(window) }
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
        assertFalse(OverlaySdk.isOverlayActive("smoke"))
    }

    @Test
    fun serviceKeepsRunningUntilTheLastOverlayIsHidden() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "first", initialX = 0, initialY = 300))
            OverlaySdk.show(overlays.context, OverlayConfig(id = "second", initialX = 200, initialY = 600))
        }
        val first = overlays.waitForWindow("first")
        val second = overlays.waitForWindow("second")

        overlays.onMain { OverlaySdk.hide("first") }
        overlays.waitUntil("first window removed") { !overlays.isAttached(first) }
        assertTrue(overlays.isAttached(second))
        assertTrue("service should still be running", overlays.isServiceRunning())

        overlays.onMain { OverlaySdk.hide("second") }
        overlays.waitUntil("second window removed") { !overlays.isAttached(second) }
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
    }
}
