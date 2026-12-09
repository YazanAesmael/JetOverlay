package com.yazan.jetoverlay

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Where overlays go on screen and where a drop counts, checked against what the window manager actually shows.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.R)
class OverlayGeometryTest {

    @get:Rule
    val overlays = OverlayTestRule()

    @Test
    fun droppingOnTheVisibleTargetDismisses() {
        dropOnVisibleTarget("portrait")
    }

    @Test
    fun droppingJustOutsideTheCatchRadiusDoesNotDismiss() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "near", initialX = 100, initialY = 600)) }
        val window = overlays.waitForWindow("near")
        val target = overlays.dismissTargetFrame()
        val (x, y) = overlays.centreOnScreen(window)

        // 88 dp is the default catch radius; 110 dp straight above the target's centre is a near miss.
        val toY = target.exactCenterY() - 110 * overlays.density
        val release = overlays.pressAndMove(x, y, target.exactCenterX(), toY)
        overlays.waitUntil("dismiss target shown") { overlays.dismissTargetVisible() }
        release()

        overlays.waitUntil("dismiss target hidden") { !overlays.dismissTargetVisible() }
        assertTrue("a drop 110 dp from the target must not dismiss", OverlaySdk.isOverlayActive("near"))
    }

    @Test
    fun theDismissTargetSitsAboveTheNavigationBar() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "any", initialX = 100, initialY = 600)) }
        overlays.waitForWindow("any")
        val target = overlays.dismissTargetFrame()
        val safe = overlays.safeArea()
        assertTrue("target $target must be inside the safe area $safe", safe.contains(target))
        assertEquals("target centred", safe.exactCenterX(), target.exactCenterX(), 2f)
    }

    @Test
    fun anOverlayShownOffScreenIsPutInsideTheSafeArea() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "far", initialX = -5_000, initialY = 100_000))
        }
        val window = overlays.waitForWindow("far")
        val safe = overlays.safeArea()
        overlays.waitUntil("overlay inside $safe") { safe.contains(overlays.rectOnScreen(window)) }
        val rect = overlays.rectOnScreen(window)
        assertEquals("left edge", safe.left, rect.left)
        assertEquals("bottom edge", safe.bottom, rect.bottom)
    }

    @Test
    fun anOverlayAtTheOriginIsJustBelowTheStatusBar() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "origin")) }
        val window = overlays.waitForWindow("origin")
        val safe = overlays.safeArea()
        val rect = overlays.rectOnScreen(window)
        assertEquals(safe.left, rect.left)
        assertEquals(safe.top, rect.top)
        assertEquals(0, overlays.windowParams(window).x)
        assertEquals(0, overlays.windowParams(window).y)
    }

    @Test
    fun anOverlayDroppedPartlyOffScreenSlidesBack() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "edge", initialX = 100, initialY = 600)) }
        val window = overlays.waitForWindow("edge")
        val (x, y) = overlays.centreOnScreen(window)

        // Drag far past the left edge; while the finger is down the overlay may hang over it.
        val release = overlays.pressAndMove(x, y, 1f, y)
        val hanging = overlays.rectOnScreen(window)
        release()

        val safe = overlays.safeArea()
        assertTrue("while dragged the overlay hangs over the edge: $hanging", hanging.left < safe.left)
        assertTrue("but stays grabbable: $hanging", hanging.right - safe.left >= (48 * overlays.density).roundToInt() - 1)
        overlays.waitUntil("overlay back inside $safe") { safe.contains(overlays.rectOnScreen(window)) }
        assertEquals(safe.left, overlays.rectOnScreen(window).left)
    }

    @Test
    fun touchesOutsideAnOverlayAreNotTakenByIt() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "modal", initialX = 100, initialY = 600)) }
        val window = overlays.waitForWindow("modal")
        val flags = overlays.windowParams(window).flags
        assertTrue(
            "FLAG_NOT_TOUCH_MODAL must be set",
            flags and android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0
        )
    }

    /**
     * Turns the screen to landscape and back with auto-rotate off, restoring the user's own rotation settings at
     * the end. An overlay docked to the bottom-right corner stays docked to it, stays inside the safe area, and
     * a drop on the visible target still dismisses in landscape.
     */
    @Test
    fun rotationKeepsOverlaysOnScreenAndTheTargetReachable() {
        val accelerometer = overlays.shell("settings get system accelerometer_rotation").trim()
        val userRotation = overlays.shell("settings get system user_rotation").trim()
        // A launcher in front would keep the screen in portrait.
        val activity: Activity = overlays.instrumentation.startActivitySync(
            Intent(overlays.context, RotatableTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            overlays.shell("settings put system accelerometer_rotation 0")
            setRotation(Surface.ROTATION_0)

            overlays.onMain {
                OverlaySdk.show(overlays.context, OverlayConfig(id = "corner", initialX = 100_000, initialY = 100_000))
            }
            val window = overlays.waitForWindow("corner")
            assertDockedBottomRight(window, "portrait")

            setRotation(Surface.ROTATION_90)
            waitDockedBottomRight(window, "landscape")
            assertDockedBottomRight(window, "landscape")

            // Several turns in a row: no drift, no jump.
            repeat(2) {
                setRotation(Surface.ROTATION_0)
                waitDockedBottomRight(window, "portrait")
                setRotation(Surface.ROTATION_90)
                waitDockedBottomRight(window, "landscape")
            }
            overlays.onMain { OverlaySdk.hide("corner") }
            overlays.waitUntil("window removed") { !overlays.isAttached(window) }
            overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }

            dropOnVisibleTarget("landscape")
        } finally {
            restore("user_rotation", userRotation)
            restore("accelerometer_rotation", accelerometer)
            overlays.onMain { activity.finish() }
        }
    }

    private fun dropOnVisibleTarget(where: String) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "trash", initialX = 100, initialY = 300)) }
        val window = overlays.waitForWindow("trash")
        val target = overlays.dismissTargetFrame()
        val (x, y) = overlays.centreOnScreen(window)

        val release = overlays.pressAndMove(x, y, target.exactCenterX(), target.exactCenterY())
        overlays.waitUntil("dismiss target shown ($where)") { overlays.dismissTargetVisible() }
        // The overlay's centre is on the target's centre, as the user sees them.
        val (cx, cy) = overlays.centreOnScreen(window)
        val miss = hypot(cx - target.exactCenterX(), cy - target.exactCenterY())
        assertTrue("overlay centre ($cx, $cy) vs target $target ($where)", miss < 4 * overlays.density)
        release()

        overlays.waitUntil("overlay dismissed ($where)") { !OverlaySdk.isOverlayActive("trash") }
        overlays.waitUntil("window removed ($where)") { !overlays.isAttached(window) }
        overlays.waitUntil("dismiss target hidden ($where)") { !overlays.dismissTargetVisible() }
        overlays.waitUntil("service stopped ($where)") { !overlays.isServiceRunning() }
    }

    private fun waitDockedBottomRight(window: android.view.View, where: String) {
        try {
            overlays.waitUntil("overlay re-placed in $where", 5_000) { isDockedBottomRight(window) }
        } catch (e: AssertionError) {
            val params = overlays.windowParams(window)
            throw AssertionError(
                "$where: overlay ${overlays.rectOnScreen(window)} params (${params.x}, ${params.y}) " +
                    "safe ${overlays.safeArea()} moves ${overlays.events.filterIsInstance<com.yazan.jetoverlay.api.OverlayEvent.Moved>().takeLast(4)} " +
                    "log ${overlays.logged.filter { "DIAG" in it }.takeLast(6)}",
                e,
            )
        }
    }

    private fun isDockedBottomRight(window: android.view.View): Boolean {
        val rect = overlays.rectOnScreen(window)
        val safe = overlays.safeArea()
        return abs(rect.right - safe.right) <= 1 && abs(rect.bottom - safe.bottom) <= 1
    }

    private fun assertDockedBottomRight(window: android.view.View, where: String) {
        val rect: Rect = overlays.rectOnScreen(window)
        val safe = overlays.safeArea()
        assertTrue("$where: overlay $rect inside $safe", safe.contains(rect))
        assertEquals("$where: right edge", safe.right.toFloat(), rect.right.toFloat(), 1f)
        assertEquals("$where: bottom edge", safe.bottom.toFloat(), rect.bottom.toFloat(), 1f)
    }

    private fun setRotation(rotation: Int) {
        overlays.shell("settings put system user_rotation $rotation")
        val display = overlays.context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        overlays.waitUntil("display rotation $rotation", 10_000) { display.rotation == rotation }
        // Let the windows settle in the new orientation.
        android.os.SystemClock.sleep(600)
    }

    private fun restore(name: String, value: String) {
        if (value == "null" || value.isEmpty()) overlays.shell("settings delete system $name")
        else overlays.shell("settings put system $name $value")
    }
}
