package com.yazan.jetoverlay.api

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.ContextWrapper
import com.yazan.jetoverlay.internal.OverlayLogger
import com.yazan.jetoverlay.internal.OverlayPlatform
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OverlaySdkTest {

    private val context: Context = ContextWrapper(null)
    private val platform = FakePlatform()
    private val logger = RecordingLogger()

    @Before
    fun setUp() {
        OverlaySdk.resetForTesting()
        OverlaySdk.platform = platform
        OverlaySdk.logger = logger
    }

    @After
    fun tearDown() {
        OverlaySdk.resetForTesting()
    }

    private fun initialize() {
        OverlaySdk.initialize(factory = { _, _, _ -> })
    }

    @Test
    fun showBeforeInitializeThrowsAtTheCallSite() {
        try {
            OverlaySdk.show(context, OverlayConfig(id = "early"))
            fail("show() before initialize() must throw")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty(), "initialize" in e.message.orEmpty())
        }
        assertFalse(OverlaySdk.isOverlayActive("early"))
        assertEquals(0, platform.starts)
    }

    @Test
    fun showAddsTheOverlayAndStartsTheService() {
        initialize()

        OverlaySdk.show(context, OverlayConfig(id = "a"), payload = 1)

        assertTrue(OverlaySdk.isOverlayActive("a"))
        assertEquals(1, platform.starts)
    }

    @Test
    fun showDoesNotStartTheServiceAgainWhileItIsRunning() {
        initialize()
        OverlaySdk.serviceRunning = true

        OverlaySdk.show(context, OverlayConfig(id = "a"))
        OverlaySdk.show(context, OverlayConfig(id = "b"))

        assertEquals(0, platform.starts)
        assertEquals(setOf("a", "b"), OverlaySdk.activeOverlays.value.keys)
    }

    @Test
    fun showStartsTheServiceAgainOnceItHasStopped() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"))
        OverlaySdk.hide("a")
        OverlaySdk.serviceRunning = false

        OverlaySdk.show(context, OverlayConfig(id = "b"))

        assertEquals(2, platform.starts)
    }

    @Test
    fun aServiceStoppedFromOutsideTakesItsOverlaysWithIt() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"))
        OverlaySdk.show(context, OverlayConfig(id = "b"))

        OverlaySdk.onServiceStoppedFromOutside()

        assertTrue(OverlaySdk.activeOverlays.value.isEmpty())
        assertTrue(logger.lines.toString(), logger.lines.any { it.startsWith("W") && "a" in it && "b" in it })
    }

    @Test
    fun showWithoutTheOverlayPermissionIsNotAddedAndIsLogged() {
        initialize()
        platform.canDraw = false

        OverlaySdk.show(context, OverlayConfig(id = "denied"))

        assertFalse(OverlaySdk.isOverlayActive("denied"))
        assertEquals("the service must not be started for nothing", 0, platform.starts)
        assertTrue(logger.lines.toString(), logger.lines.any { "denied" in it })
    }

    @Test
    fun showingAnActiveOverlayAgainUpdatesItEvenIfThePermissionCheckFails() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"), payload = 1)
        platform.canDraw = false

        OverlaySdk.show(context, OverlayConfig(id = "a"), payload = 2)

        assertEquals(2, OverlaySdk.activeOverlays.value.getValue("a").payload)
    }

    @Test
    fun aServiceThatCouldNotEnterTheForegroundIsNotStartedAndTheProblemIsLogged() {
        initialize()
        platform.foregroundProblem = "the app's manifest does not declare android.permission.FOREGROUND_SERVICE_SPECIAL_USE"

        OverlaySdk.show(context, OverlayConfig(id = "stripped"))

        assertFalse(OverlaySdk.isOverlayActive("stripped"))
        assertEquals(0, platform.starts)
        assertTrue(logger.lines.toString(), logger.lines.any { it.startsWith("E") && "stripped" in it && "FOREGROUND_SERVICE_SPECIAL_USE" in it })
    }

    @Test
    fun theForegroundCheckIsSkippedWhileTheServiceIsRunning() {
        initialize()
        OverlaySdk.serviceRunning = true
        platform.foregroundProblem = "would fail"

        OverlaySdk.show(context, OverlayConfig(id = "a"))

        assertTrue(OverlaySdk.isOverlayActive("a"))
    }

    @Test
    fun serviceStartRefusedByAndroidDoesNotThrowAndRollsTheOverlayBack() {
        initialize()
        // ForegroundServiceStartNotAllowedException (Android 12+) is an IllegalStateException.
        platform.startError = IllegalStateException("startForegroundService() not allowed")

        OverlaySdk.show(context, OverlayConfig(id = "background"))

        assertFalse(OverlaySdk.isOverlayActive("background"))
        assertTrue(logger.lines.toString(), logger.lines.any { it.startsWith("E") && "background" in it })
    }

    @Test
    fun anyOtherServiceStartFailureIsAlsoContained() {
        initialize()
        platform.startError = SecurityException("missing foreground service permission")

        OverlaySdk.show(context, OverlayConfig(id = "insecure"))

        assertFalse(OverlaySdk.isOverlayActive("insecure"))
        assertTrue(logger.lines.toString(), logger.lines.any { it.startsWith("E") && "insecure" in it })
    }

    @Test
    fun aFailedStartOnlyRollsBackTheOverlayThatTriggeredIt() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "ok"))
        platform.startError = IllegalStateException("not allowed")

        OverlaySdk.show(context, OverlayConfig(id = "refused"))

        assertTrue(OverlaySdk.isOverlayActive("ok"))
        assertFalse(OverlaySdk.isOverlayActive("refused"))
    }

    @Test
    fun updateReplacesThePayloadOfAnActiveOverlay() {
        initialize()
        val config = OverlayConfig(id = "a", initialX = 10)
        OverlaySdk.show(context, config, payload = "old")

        val updated = OverlaySdk.update("a", "new")

        assertTrue(updated)
        assertEquals(OverlaySdk.ActiveOverlay(config, "new"), OverlaySdk.activeOverlays.value.getValue("a"))
        assertEquals("update() must not start the service again", 1, platform.starts)
    }

    @Test
    fun updateOfAnInactiveIdReturnsFalseAndAddsNothing() {
        initialize()

        assertFalse(OverlaySdk.update("missing", "payload"))
        assertTrue(OverlaySdk.activeOverlays.value.isEmpty())
    }

    @Test
    fun theStopActionHidesEveryOverlay() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"))
        OverlaySdk.show(context, OverlayConfig(id = "b"))

        OverlaySdk.hideAllOnStop()

        assertTrue(OverlaySdk.activeOverlays.value.isEmpty())
    }

    @Test
    fun hideAndIsOverlayActiveWorkBeforeInitialize() {
        OverlaySdk.hide("nothing")

        assertFalse(OverlaySdk.isOverlayActive("nothing"))
    }

    private class FakePlatform : OverlayPlatform {
        var canDraw = true
        var foregroundProblem: String? = null
        var startError: Throwable? = null
        var starts = 0

        override fun canDrawOverlays(context: Context) = canDraw

        override fun foregroundServiceProblem(context: Context) = foregroundProblem

        override fun startOverlayService(context: Context) {
            starts++
            startError?.let { throw it }
        }

        override fun startForeground(service: Service, notificationId: Int, notification: Notification) = Unit
    }

    private class RecordingLogger : OverlayLogger {
        val lines = mutableListOf<String>()
        override fun debug(message: String) {
            lines += "D $message"
        }

        override fun warn(message: String, throwable: Throwable?) {
            lines += "W $message"
        }

        override fun error(message: String, throwable: Throwable?) {
            lines += "E $message"
        }
    }
}
