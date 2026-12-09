package com.yazan.jetoverlay.api

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.ContextWrapper
import com.yazan.jetoverlay.internal.OverlayPlatform
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import com.yazan.jetoverlay.internal.OverlayWindowController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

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

    // ---------------------------------------------------------------------------------------------------------
    // Events
    // ---------------------------------------------------------------------------------------------------------

    /** Runs [block] while collecting [OverlaySdk.events], and returns what was sent. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun eventsDuring(block: () -> Unit): List<OverlayEvent> {
        val events = mutableListOf<OverlayEvent>()
        runTest(UnconfinedTestDispatcher()) {
            val job = backgroundScope.launch { OverlaySdk.events.toList(events) }
            block()
            job.cancel()
        }
        return events
    }

    @Test
    fun aMissingPermissionIsAFailedEventWithItsReason() {
        initialize()
        platform.canDraw = false

        val events = eventsDuring { OverlaySdk.show(context, OverlayConfig(id = "denied")) }

        val failed = events.single() as OverlayEvent.Failed
        assertEquals("denied", failed.id)
        assertEquals(OverlayFailureReason.PERMISSION_MISSING, failed.reason)
        assertTrue(failed.message, "denied" in failed.message)
    }

    @Test
    fun serviceStartFailuresAreFailedEventsWithTheMatchingReason() {
        initialize()
        platform.startError = IllegalStateException("not allowed")
        val refused = eventsDuring { OverlaySdk.show(context, OverlayConfig(id = "background")) }
        assertEquals(OverlayFailureReason.SERVICE_START_NOT_ALLOWED, (refused.single() as OverlayEvent.Failed).reason)

        platform.startError = SecurityException("no permission")
        val failed = eventsDuring { OverlaySdk.show(context, OverlayConfig(id = "insecure")) }
        assertEquals(OverlayFailureReason.SERVICE_START_FAILED, (failed.single() as OverlayEvent.Failed).reason)

        platform.startError = null
        platform.foregroundProblem = "the app's manifest does not declare FOREGROUND_SERVICE"
        val manifest = eventsDuring { OverlaySdk.show(context, OverlayConfig(id = "manifest")) }
        val event = manifest.single() as OverlayEvent.Failed
        assertEquals(OverlayFailureReason.SERVICE_START_FAILED, event.reason)
        assertTrue(event.message, "FOREGROUND_SERVICE" in event.message)
    }

    @Test
    fun hideSendsDismissedNotByTheUserAndOnlyForActiveOverlays() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"))

        val events = eventsDuring {
            OverlaySdk.hide("a")
            OverlaySdk.hide("a")
            OverlaySdk.hide("never")
        }

        assertEquals(listOf(OverlayEvent.Dismissed("a", byUser = false)), events)
    }

    @Test
    fun hideAllRemovesEveryOverlayAndReportsEachOne() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"))
        OverlaySdk.show(context, OverlayConfig(id = "b"))

        val events = eventsDuring { OverlaySdk.hideAll() }

        assertTrue(OverlaySdk.activeOverlays.value.isEmpty())
        assertEquals(
            setOf(OverlayEvent.Dismissed("a", byUser = false), OverlayEvent.Dismissed("b", byUser = false)),
            events.toSet()
        )
        assertTrue(eventsDuring { OverlaySdk.hideAll() }.isEmpty())
    }

    @Test
    fun theUserDismissesWithTheTargetOrTheStopAction() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "dropped"))
        OverlaySdk.show(context, OverlayConfig(id = "stopped"))

        val events = eventsDuring {
            OverlaySdk.dismissByUser("dropped")
            OverlaySdk.hideAllOnStop()
        }

        assertEquals(
            listOf(OverlayEvent.Dismissed("dropped", byUser = true), OverlayEvent.Dismissed("stopped", byUser = true)),
            events
        )
    }

    @Test
    fun aServiceStoppedFromOutsideDismissesItsOverlaysNotByTheUser() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"))

        val events = eventsDuring { OverlaySdk.onServiceStoppedFromOutside() }

        assertEquals(listOf(OverlayEvent.Dismissed("a", byUser = false)), events)
    }

    @Test
    fun shownAndMovedComeFromTheService() {
        val events = eventsDuring {
            OverlaySdk.onShown("a")
            OverlaySdk.onMoved("a", 10, 20)
        }

        assertEquals(listOf(OverlayEvent.Shown("a"), OverlayEvent.Moved("a", 10, 20)), events)
    }

    // ---------------------------------------------------------------------------------------------------------
    // Permissions
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun canShowNeedsThePermissionAndAWorkingManifest() {
        assertTrue(OverlaySdk.canShow(context))

        platform.canDraw = false
        assertFalse(OverlaySdk.canShow(context))

        platform.canDraw = true
        platform.foregroundProblem = "missing"
        assertFalse(OverlaySdk.canShow(context))
    }

    // ---------------------------------------------------------------------------------------------------------
    // Inline content
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun inlineContentNeedsNoFactoryOrInitialize() {
        OverlaySdk.show(context, OverlayConfig(id = "inline")) { }

        assertTrue(OverlaySdk.isOverlayActive("inline"))
        assertEquals(1, platform.starts)
    }

    @Test
    fun inlineContentIsReplacedByShowingAgainButNotByUpdate() {
        OverlaySdk.show(context, OverlayConfig(id = "inline")) { }
        val first = OverlaySdk.activeOverlays.value.getValue("inline").payload

        assertFalse(OverlaySdk.update("inline", "payload"))
        assertTrue(OverlaySdk.activeOverlays.value.getValue("inline").payload === first)
        assertTrue(logger.lines.toString(), logger.lines.any { it.startsWith("W") && "inline" in it })

        OverlaySdk.show(context, OverlayConfig(id = "inline")) { }
        assertFalse(OverlaySdk.activeOverlays.value.getValue("inline").payload === first)
    }

    @Test
    fun aPayloadShowStillNeedsAFactoryWhenOnlyInlineInitializeWasCalled() {
        OverlaySdk.initialize()
        try {
            OverlaySdk.show(context, OverlayConfig(id = "needs-factory"), payload = 1)
            fail("show() with a payload needs a content factory")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty(), "factory" in e.message.orEmpty())
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Position
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun moveToAndGetPositionOfAnInactiveOverlay() {
        assertFalse(OverlaySdk.moveTo("missing", 1, 2))
        assertEquals(null, OverlaySdk.getPosition("missing"))
    }

    @Test
    fun beforeTheWindowExistsMoveToSetsWhereItStarts() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a", initialX = 5, initialY = 6))
        assertEquals(OverlayPosition(5, 6), OverlaySdk.getPosition("a"))

        assertTrue(OverlaySdk.moveTo("a", 100, 200))

        assertEquals(OverlayPosition(100, 200), OverlaySdk.getPosition("a"))
        assertEquals(OverlayPosition(100, 200), OverlaySdk.pendingPositions["a"])

        OverlaySdk.hide("a")
        assertTrue(OverlaySdk.pendingPositions.isEmpty())
    }

    @Test
    fun withAWindowMoveToAndGetPositionGoToTheService() {
        initialize()
        OverlaySdk.show(context, OverlayConfig(id = "a"))
        val controller = FakeController()
        OverlaySdk.windowController = controller

        assertTrue(OverlaySdk.moveTo("a", 7, 8, animated = true))

        assertEquals(listOf(Triple("a", OverlayPosition(7, 8), true)), controller.moves)
        assertEquals(OverlayPosition(7, 8), OverlaySdk.getPosition("a"))
        assertTrue(OverlaySdk.pendingPositions.isEmpty())
    }

    // ---------------------------------------------------------------------------------------------------------
    // Logger
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun theLoggerCanBeReplacedAndRestored() {
        assertTrue(OverlaySdk.logger === logger)
        OverlaySdk.logger = OverlayLogger.Default
        assertTrue(OverlaySdk.logger === OverlayLogger.Default)
    }

    // ---------------------------------------------------------------------------------------------------------
    // Limit
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun overTheLimitANewOverlayIsRefusedWithLimitReached() {
        OverlaySdk.initialize(limitConfig = OverlayLimitConfig(maxOverlays = 2), factory = { _, _, _ -> })
        OverlaySdk.show(context, OverlayConfig(id = "a"))
        OverlaySdk.show(context, OverlayConfig(id = "b"))

        val events = eventsDuring {
            OverlaySdk.show(context, OverlayConfig(id = "c"))
            OverlaySdk.show(context, OverlayConfig(id = "a"), payload = "again") // already showing: not a new one
        }

        assertEquals(listOf("a", "b"), OverlaySdk.activeOverlays.value.keys.toList())
        assertEquals("again", OverlaySdk.activeOverlays.value.getValue("a").payload)
        val failed = events.single() as OverlayEvent.Failed
        assertEquals("c", failed.id)
        assertEquals(OverlayFailureReason.LIMIT_REACHED, failed.reason)
        assertTrue(failed.message, "2" in failed.message)
    }

    @Test
    fun replaceOldestMakesRoomAndReportsTheOneThatWent() {
        OverlaySdk.initialize(
            limitConfig = OverlayLimitConfig(maxOverlays = 2, whenFull = OverlayLimitBehavior.REPLACE_OLDEST),
            factory = { _, _, _ -> },
        )
        OverlaySdk.show(context, OverlayConfig(id = "a"))
        OverlaySdk.show(context, OverlayConfig(id = "b"))
        OverlaySdk.moveTo("a", 1, 1)

        val events = eventsDuring { OverlaySdk.show(context, OverlayConfig(id = "c")) }

        assertEquals(listOf("b", "c"), OverlaySdk.activeOverlays.value.keys.toList())
        assertEquals(listOf(OverlayEvent.Dismissed("a", byUser = false)), events)
        assertFalse(OverlaySdk.pendingPositions.containsKey("a"))
    }

    @Test
    fun aSmallerLimitLeavesOverlaysOnScreenAndAppliesToTheNextShow() {
        initialize()
        listOf("a", "b", "c").forEach { OverlaySdk.show(context, OverlayConfig(id = it)) }

        OverlaySdk.initialize(limitConfig = OverlayLimitConfig(maxOverlays = 1, whenFull = OverlayLimitBehavior.REPLACE_OLDEST))
        assertEquals(3, OverlaySdk.activeOverlays.value.size)

        OverlaySdk.show(context, OverlayConfig(id = "d")) { }
        assertEquals(listOf("d"), OverlaySdk.activeOverlays.value.keys.toList())
    }

    @Test(expected = IllegalArgumentException::class)
    fun aLimitBelowOneIsAMistake() {
        OverlayLimitConfig(maxOverlays = 0)
    }

    private class FakeController : OverlayWindowController {
        val moves = mutableListOf<Triple<String, OverlayPosition, Boolean>>()
        private val positions = HashMap<String, OverlayPosition>()

        override fun moveTo(id: String, x: Int, y: Int, animated: Boolean): Boolean {
            moves += Triple(id, OverlayPosition(x, y), animated)
            positions[id] = OverlayPosition(x, y)
            return true
        }

        override fun position(id: String): OverlayPosition? = positions[id]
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
