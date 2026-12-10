package com.yazan.jetoverlay

import android.app.Activity
import android.content.Intent
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayScrim
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Touches outside the overlays reach the app below, unless an overlay with a scrim is on screen. */
@RunWith(AndroidJUnit4::class)
class OverlayScrimTest {

    @get:Rule
    val overlays = OverlayTestRule()

    private lateinit var activity: Activity
    private val activityTaps = AtomicInteger()

    @Before
    fun startAnAppBelow() {
        activity = overlays.instrumentation.startActivitySync(
            Intent(overlays.context, RotatableTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        overlays.onMain {
            activity.window.decorView.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) activityTaps.incrementAndGet()
                true
            }
        }
        overlays.instrumentation.waitForIdleSync()
    }

    @After
    fun finishTheApp() {
        overlays.onMain { activity.finish() }
    }

    @Test
    fun withoutAScrimTouchesBesideTheOverlayReachTheAppBelow() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "open")) }
        overlays.waitForWindow("open")

        tapTheMiddleOfTheScreen()
        overlays.waitUntil("the app below got the tap") { activityTaps.get() == 1 }
    }

    @Test
    fun aScrimBlocksTheAppBelowButNotTheOverlay() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "modal", scrim = OverlayScrim())) }
        val window = overlays.waitForWindow("modal")

        tapTheMiddleOfTheScreen()
        Thread.sleep(500)
        assertEquals("the app below must not get the tap", 0, activityTaps.get())

        // The overlay above the scrim still takes its own taps.
        val (x, y) = overlays.centreOnScreen(window)
        overlays.tap(x, y)
        overlays.waitUntil("the overlay got its tap") { overlays.taps["modal"]?.get() == 1 }

        // With the overlay gone, touches reach the app below again.
        overlays.onMain { OverlaySdk.hide("modal") }
        overlays.waitUntil("overlay hidden") { !OverlaySdk.isOverlayActive("modal") }
        Thread.sleep(300)
        tapTheMiddleOfTheScreen()
        overlays.waitUntil("the app below got the tap") { activityTaps.get() == 1 }
    }

    @Test
    fun theScreenStaysBlockedUntilTheLastOverlayWithAScrimIsGone() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "first", scrim = OverlayScrim()))
            OverlaySdk.show(overlays.context, OverlayConfig(id = "second", initialY = 400, scrim = OverlayScrim()))
        }
        overlays.waitForWindow("second")

        overlays.onMain { OverlaySdk.hide("first") }
        Thread.sleep(300)
        tapTheMiddleOfTheScreen()
        Thread.sleep(500)
        assertEquals("still blocked by the second overlay", 0, activityTaps.get())

        // Shown again without a scrim: the screen is free.
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "second", initialY = 400)) }
        Thread.sleep(300)
        tapTheMiddleOfTheScreen()
        overlays.waitUntil("the app below got the tap") { activityTaps.get() == 1 }
    }

    private fun tapTheMiddleOfTheScreen() {
        val metrics = overlays.context.resources.displayMetrics
        overlays.tap(metrics.widthPixels / 2f, metrics.heightPixels * 0.6f)
    }
}
