package com.yazan.jetoverlay

import android.Manifest
import android.app.Notification
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.AndroidOverlayPlatform
import com.yazan.jetoverlay.internal.OverlayPlatform
import com.yazan.jetoverlay.internal.findForegroundServiceProblem
import com.yazan.jetoverlay.service.OverlayService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayServiceLifecycleTest {

    @get:Rule
    val overlays = OverlayTestRule()

    @Test
    fun hidingOneOverlayAndShowingAnotherInOneStepKeepsTheNewOneAndTheService() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "a", initialY = 300)) }
        overlays.waitForWindow("a")

        overlays.onMain {
            OverlaySdk.hide("a")
            OverlaySdk.show(overlays.context, OverlayConfig(id = "b", initialY = 600))
        }

        val b = overlays.waitForWindow("b")
        SystemClock.sleep(1_500) // long enough for a wrongly scheduled stop to take effect
        assertTrue("b must still be attached", overlays.isAttached(b))
        assertTrue("b must still be active", OverlaySdk.isOverlayActive("b"))
        assertTrue("service must still be running", overlays.isServiceRunning())
    }

    @Test
    fun serviceStartedWithNothingToShowStopsItself() {
        // What Android does when it restarts the service after the app's process died: no overlays exist any more.
        overlays.context.startForegroundService(Intent(overlays.context, OverlayService::class.java))
        overlays.waitUntil("service started") { overlays.isServiceRunning() }

        overlays.waitUntil("service stopped by itself", timeoutMs = 5_000) { !overlays.isServiceRunning() }
    }

    @Test
    fun theNotificationStopActionHidesEveryOverlayAndStopsTheService() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "one", initialY = 300))
            OverlaySdk.show(overlays.context, OverlayConfig(id = "two", initialY = 600))
        }
        val one = overlays.waitForWindow("one")
        val two = overlays.waitForWindow("two")

        // What the notification action sends.
        overlays.context.startService(Intent(overlays.context, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))

        overlays.waitUntil("service stopped", timeoutMs = 5_000) { !overlays.isServiceRunning() }
        assertTrue(OverlaySdk.activeOverlays.value.isEmpty())
        assertFalse(overlays.isAttached(one))
        assertFalse(overlays.isAttached(two))
    }

    @Test
    fun theForegroundCheckPassesForTheLibraryManifestAndFailsWhenSomethingIsMissing() {
        val context = overlays.context
        assertNull(findForegroundServiceProblem(context))

        val withoutPermission = findForegroundServiceProblem(context, permissions = listOf(Manifest.permission.READ_CONTACTS))
        assertTrue(withoutPermission.orEmpty(), "READ_CONTACTS" in withoutPermission.orEmpty())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val notDeclared = findForegroundServiceProblem(context, service = ComponentName(context, "com.example.Missing"))
            assertTrue(notDeclared.orEmpty(), "com.example.Missing" in notDeclared.orEmpty())
        }
    }

    @Test
    fun serviceThatCannotEnterTheForegroundStopsAndRollsBackItsOverlays() {
        OverlaySdk.platform = object : OverlayPlatform by AndroidOverlayPlatform {
            override fun startForeground(service: Service, notificationId: Int, notification: Notification) {
                // A real failure here also makes Android end the app, because the service stops without entering
                // the foreground. Entering it first keeps the test process alive so it can check the library's
                // side: the overlay is rolled back, the failure logged, and the service stopped.
                AndroidOverlayPlatform.startForeground(service, notificationId, notification)
                throw IllegalStateException("test: startForeground refused")
            }
        }

        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "refused")) }

        overlays.waitUntil("overlay rolled back", timeoutMs = 5_000) { !OverlaySdk.isOverlayActive("refused") }
        overlays.waitUntil("service stopped", timeoutMs = 5_000) { !overlays.isServiceRunning() }
        assertFalse("no window may stay behind", overlays.hosts["refused"]?.let { overlays.isAttached(it.rootView) } ?: false)
        assertTrue(overlays.logged.toString(), overlays.logged.any { "refused" in it || "foreground" in it })
    }
}
