package com.yazan.jetoverlay

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayDismissConfig
import com.yazan.jetoverlay.api.OverlayDockConfig
import com.yazan.jetoverlay.api.OverlayEvent
import com.yazan.jetoverlay.api.OverlayFailureReason
import com.yazan.jetoverlay.api.OverlayLimitBehavior
import com.yazan.jetoverlay.api.OverlayLimitConfig
import com.yazan.jetoverlay.api.OverlayPositionConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import kotlin.math.roundToInt

/** Phase 4 features on a real device: docking, magnet, target colours, haptics, limit, remembered positions. */
@RunWith(AndroidJUnit4::class)
class OverlayFeaturesTest {

    private val rule = OverlayRuleHolder()

    private val overlays: OverlayTestRule get() = rule.current

    private fun px(dp: Int) = (dp * overlays.density).roundToInt()

    @Test
    fun aDroppedOverlayDocksToTheNearerEdgeWithItsPeek() = rule.with(
        positionConfig = OverlayPositionConfig(docking = OverlayDockConfig(peek = 48.dp)),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "dock", initialX = 300, initialY = 600)) }
        val window = overlays.waitForWindow("dock")
        val safe = overlays.safeArea()
        val peek = px(48)

        // Shown left of the middle: it docks left, 48 dp on screen.
        overlays.waitUntil("docked left") { overlays.rectOnScreen(window).let { it.right - safe.left == peek } }

        // Dragged past the middle and dropped: it slides to the right edge.
        val (x, y) = overlays.centreOnScreen(window)
        val release = overlays.pressAndMove(x, y, safe.exactCenterX() + px(80), y + px(40))
        release()
        try {
            overlays.waitUntil("docked right") { overlays.rectOnScreen(window).let { safe.right - it.left == peek } }
        } catch (e: AssertionError) {
            throw AssertionError("rect ${overlays.rectOnScreen(window)} safe $safe peek $peek touch ($x, $y) events ${overlays.events}", e)
        }
        val rest = OverlaySdk.getPosition("dock")!!
        overlays.waitUntil("Moved at rest") { OverlayEvent.Moved("dock", rest.x, rest.y) in overlays.events }
    }

    /** Docking only in portrait: in landscape the overlay is fully on screen; back in portrait it docks again. */
    @Test
    fun withoutLandscapeDockingTheOverlayComesOutInLandscape() = rule.with(
        positionConfig = OverlayPositionConfig(docking = OverlayDockConfig(peek = 48.dp, inLandscape = false)),
    ) {
        val accelerometer = overlays.shell("settings get system accelerometer_rotation").trim()
        val userRotation = overlays.shell("settings get system user_rotation").trim()
        // A launcher in front would keep the screen in portrait.
        val activity: Activity = overlays.instrumentation.startActivitySync(
            Intent(overlays.context, RotatableTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            overlays.shell("settings put system accelerometer_rotation 0")
            setRotation(Surface.ROTATION_0)
            overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "portrait", initialX = 0, initialY = 600)) }
            val window = overlays.waitForWindow("portrait")
            overlays.waitUntil("peeking in portrait") {
                overlays.rectOnScreen(window).let { it.left < overlays.safeArea().left && it.right - overlays.safeArea().left == px(48) }
            }

            setRotation(Surface.ROTATION_90)
            overlays.waitUntil("fully on screen in landscape") {
                overlays.safeArea().let { safe -> safe.width() > safe.height() && safe.contains(overlays.rectOnScreen(window)) }
            }

            setRotation(Surface.ROTATION_0)
            overlays.waitUntil("peeking again in portrait") {
                overlays.rectOnScreen(window).let { it.right - overlays.safeArea().left == px(48) }
            }
        } finally {
            restore("user_rotation", userRotation)
            restore("accelerometer_rotation", accelerometer)
            overlays.onMain { activity.finish() }
        }
    }

    private fun setRotation(rotation: Int) {
        overlays.shell("settings put system user_rotation $rotation")
        val display = overlays.context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        overlays.waitUntil("display rotation $rotation", 10_000) { display.rotation == rotation }
        Thread.sleep(600)
    }

    private fun restore(name: String, value: String) {
        if (value == "null" || value.isEmpty()) overlays.shell("settings delete system $name")
        else overlays.shell("settings put system $name $value")
    }

    @Test
    fun moveToAndAResizeDockAgain() = rule.with(
        positionConfig = OverlayPositionConfig(docking = OverlayDockConfig(margin = 16.dp)),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "dock", initialX = 900, initialY = 600)) }
        val window = overlays.waitForWindow("dock")
        val safe = overlays.safeArea()
        overlays.waitUntil("docked right with margin") { safe.right - overlays.rectOnScreen(window).right == px(16) }

        overlays.onMain { OverlaySdk.moveTo("dock", 10, 900) }
        overlays.waitUntil("moveTo docks left") { overlays.rectOnScreen(window).left - safe.left == px(16) }

        // A fixed size much wider than before: it stays docked left, with its margin.
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "dock", width = 200.dp, height = 80.dp)) }
        overlays.waitUntil("resized") { overlays.rectOnScreen(window).width() == px(200) }
        overlays.waitUntil("still docked left") { overlays.rectOnScreen(window).left - safe.left == px(16) }
    }

    @Test
    fun hidingAnOverlayWhileItSlidesStopsTheSlideCleanly() = rule.with(
        positionConfig = OverlayPositionConfig(docking = OverlayDockConfig()),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "sliding", initialX = 0, initialY = 600)) }
        val window = overlays.waitForWindow("sliding")
        val safe = overlays.safeArea()
        val (x, y) = overlays.centreOnScreen(window)
        val release = overlays.pressAndMove(x, y, safe.exactCenterX() + px(60), y)
        release()
        overlays.onMain { OverlaySdk.hide("sliding") }

        overlays.waitUntil("window removed") { !overlays.isAttached(window) }
        Thread.sleep(500) // longer than the slide
        assertTrue(overlays.logged.toString(), overlays.logged.none { "Could not move" in it })
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
    }

    @Test
    fun theMagnetTurnsANearMissIntoADismiss() = rule.with(
        dismissConfig = OverlayDismissConfig(magnetRadius = 150.dp, magnetStrength = 1f, haptics = true),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "pulled", initialX = 100, initialY = 300)) }
        val window = overlays.waitForWindow("pulled")
        val target = overlays.dismissTargetFrame()
        val (x, y) = overlays.centreOnScreen(window)

        // 100 dp above the target is outside the 88 dp catch radius; at full strength the magnet pulls it in.
        val release = overlays.pressAndMove(x, y, target.exactCenterX(), target.exactCenterY() - px(100))
        Thread.sleep(200) // let the last move reach the window
        val (pulledX, pulledY) = overlays.centreOnScreen(window)
        val pulledBy = target.exactCenterY() - px(100) - pulledY
        assertTrue("pulled toward the target by $pulledBy px (x $pulledX)", pulledBy < -px(20))
        release()

        overlays.waitUntil("dismissed by the user") { OverlayEvent.Dismissed("pulled", byUser = true) in overlays.events }
    }

    @Test
    fun outsideTheMagnetRadiusADropKeepsTheOverlay() = rule.with(
        dismissConfig = OverlayDismissConfig(magnetRadius = 150.dp, magnetStrength = 1f),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "kept", initialX = 100, initialY = 300)) }
        val window = overlays.waitForWindow("kept")
        val target = overlays.dismissTargetFrame()
        val (x, y) = overlays.centreOnScreen(window)
        val release = overlays.pressAndMove(x, y, target.exactCenterX(), target.exactCenterY() - px(170))
        release()
        Thread.sleep(400)
        assertTrue(OverlaySdk.isOverlayActive("kept"))
        assertFalse(overlays.events.any { it is OverlayEvent.Dismissed })
    }

    @Test
    fun theTargetTakesTheNearColourWhileAnOverlayIsNearIt() = rule.with(
        dismissConfig = OverlayDismissConfig(nearBackgroundColor = Color(0xFF00C853)),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "near", initialX = 100, initialY = 300)) }
        val window = overlays.waitForWindow("near")
        val target = overlays.dismissTargetFrame()
        val (x, y) = overlays.centreOnScreen(window)
        // 120 dp away: inside the 150 dp feedback radius, outside the 88 dp catch radius.
        val release = overlays.pressAndMove(x, y, target.exactCenterX(), target.exactCenterY() - px(120))
        Thread.sleep(600) // the colour animates for 300 ms
        val screenshot = overlays.instrumentation.uiAutomation.takeScreenshot()
        release()
        // Inside the circle, below the icon.
        val pixel = screenshot.getPixel(target.centerX(), target.centerY() + px(24))
        screenshot.recycle()
        val (r, g, b) = Triple(AndroidColor.red(pixel), AndroidColor.green(pixel), AndroidColor.blue(pixel))
        assertTrue("target pixel was $r,$g,$b", g > 150 && r < 80 && b < 120)
    }

    @Test
    fun overTheLimitTheOldestOverlayMakesRoom() = rule.with(
        limitConfig = OverlayLimitConfig(maxOverlays = 1, whenFull = OverlayLimitBehavior.REPLACE_OLDEST),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "first", initialX = 0, initialY = 300)) }
        val first = overlays.waitForWindow("first")
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "second", initialX = 300, initialY = 600)) }
        overlays.waitForWindow("second")

        overlays.waitUntil("first removed") { !overlays.isAttached(first) }
        assertEquals(listOf("second"), OverlaySdk.activeOverlays.value.keys.toList())
        assertTrue(OverlayEvent.Dismissed("first", byUser = false) in overlays.events)
    }

    @Test
    fun overTheLimitANewOverlayIsRefused() = rule.with(limitConfig = OverlayLimitConfig(maxOverlays = 1)) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "first", initialX = 0, initialY = 300)) }
        overlays.waitForWindow("first")
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "second")) }

        val failed = overlays.events.filterIsInstance<OverlayEvent.Failed>().single()
        assertEquals(OverlayFailureReason.LIMIT_REACHED, failed.reason)
        Thread.sleep(300)
        assertEquals(1, overlays.systemWindows().count { it.gravity.startsWith("TOP") })
    }

    @Test
    fun aRememberedPositionIsWhereTheOverlayComesBack() = rule.with(
        positionConfig = OverlayPositionConfig(rememberPositions = true),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "remembered", initialX = 0, initialY = 0)) }
        var window = overlays.waitForWindow("remembered")
        overlays.onMain { OverlaySdk.moveTo("remembered", 400, 900) }
        overlays.waitUntil("moved") { overlays.windowParams(window).let { it.x == 400 && it.y == 900 } }
        overlays.onMain { OverlaySdk.hide("remembered") }
        overlays.waitUntil("hidden") { !overlays.isAttached(window) }
        overlays.hosts.remove("remembered")

        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "remembered", initialX = 0, initialY = 0)) }
        window = overlays.waitForWindow("remembered")
        overlays.windowParams(window).let { assertEquals(400 to 900, it.x to it.y) }

        // Forgotten: the next show starts at its initial position again.
        overlays.onMain {
            OverlaySdk.hide("remembered")
            OverlaySdk.clearSavedPositions(overlays.context)
        }
        overlays.waitUntil("hidden again") { !overlays.isAttached(window) }
        overlays.hosts.remove("remembered")
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "remembered", initialX = 0, initialY = 0)) }
        window = overlays.waitForWindow("remembered")
        overlays.windowParams(window).let { assertEquals(0 to 0, it.x to it.y) }
    }

    /** A place reached by dragging is remembered too, also when a slow drag already reported it before the drop. */
    @Test
    fun aDraggedPositionIsRemembered() = rule.with(
        positionConfig = OverlayPositionConfig(rememberPositions = true),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "dragged", initialX = 100, initialY = 600)) }
        var window = overlays.waitForWindow("dragged")
        val (x, y) = overlays.centreOnScreen(window)
        // Moves further apart than the Moved throttle: each one is reported, the last too, so the drop adds no new place.
        val release = overlays.pressAndMove(x, y, x + 200f, y + 400f, steps = 6, stepMs = 150)
        release()
        Thread.sleep(600)
        val dropped = overlays.windowParams(window).let { it.x to it.y }
        assertTrue("the drag moved the overlay", dropped != (100 to 600))
        overlays.onMain { OverlaySdk.hide("dragged") }
        overlays.waitUntil("hidden") { !overlays.isAttached(window) }
        overlays.hosts.remove("dragged")

        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "dragged", initialX = 100, initialY = 600)) }
        window = overlays.waitForWindow("dragged")
        overlays.windowParams(window).let { assertEquals(dropped, it.x to it.y) }
    }
}

/**
 * Lets each test pick its own [OverlayTestRule] configuration: [with] runs the test body inside a rule built with
 * the given configs.
 */
class OverlayRuleHolder {
    lateinit var current: OverlayTestRule

    fun with(
        dismissConfig: OverlayDismissConfig = OverlayDismissConfig(),
        positionConfig: OverlayPositionConfig = OverlayPositionConfig(),
        limitConfig: OverlayLimitConfig = OverlayLimitConfig(),
        body: () -> Unit,
    ) {
        current = OverlayTestRule(dismissConfig = dismissConfig, positionConfig = positionConfig, limitConfig = limitConfig)
        current.apply(object : Statement() {
            override fun evaluate() = body()
        }, org.junit.runner.Description.EMPTY).evaluate()
    }
}
