package com.yazan.jetoverlay

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayEvent
import com.yazan.jetoverlay.api.OverlayFailureReason
import com.yazan.jetoverlay.api.OverlayNotificationConfig
import com.yazan.jetoverlay.api.OverlayPosition
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** The Phase 3 API on a real device: events, permission helpers, moveTo, hideAll, inline content, notification tap. */
@RunWith(AndroidJUnit4::class)
class OverlayApiTest {

    private val tapIntent: PendingIntent by lazy {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        PendingIntent.getActivity(
            context,
            7,
            Intent(context, RotatableTestActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @get:Rule
    val overlays = OverlayTestRule(notificationConfig = OverlayNotificationConfig(contentIntent = tapIntent))

    @Test
    fun aDropOnTheTargetSendsShownMovedAndDismissedByTheUser() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "events", initialX = 100, initialY = 300)) }
        val window = overlays.waitForWindow("events")
        overlays.waitUntil("Shown event") { OverlayEvent.Shown("events") in overlays.events }

        val target = overlays.dismissTargetFrame()
        val (x, y) = overlays.centreOnScreen(window)
        val release = overlays.pressAndMove(x, y, target.exactCenterX(), target.exactCenterY())
        release()

        overlays.waitUntil("Dismissed by the user") { OverlayEvent.Dismissed("events", byUser = true) in overlays.events }
        val moves = overlays.events.filterIsInstance<OverlayEvent.Moved>()
        // 30 moves over about half a second, throttled to one per 100 ms.
        assertTrue("moves: $moves", moves.isNotEmpty() && moves.size <= 10)
        assertEquals(1, overlays.events.count { it is OverlayEvent.Shown })
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
    }

    @Test
    fun withoutThePermissionCanShowIsFalseAndShowSendsFailed() {
        overlays.allowOverlays(false)
        assertFalse(overlays.onMain { OverlaySdk.canShow(overlays.context) })

        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "denied")) }

        val failed = overlays.events.filterIsInstance<OverlayEvent.Failed>().single()
        assertEquals(OverlayFailureReason.PERMISSION_MISSING, failed.reason)
        assertFalse(OverlaySdk.isOverlayActive("denied"))

        overlays.allowOverlays(true)
        assertTrue(overlays.onMain { OverlaySdk.canShow(overlays.context) })
    }

    @Test
    fun thePermissionIntentOpensTheSettingsScreenForThisApp() {
        val intent = OverlaySdk.permissionIntent(overlays.context)
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, intent.action)
        assertEquals("package:${overlays.context.packageName}", intent.dataString)
        assertNotNull("a settings screen handles it", intent.resolveActivity(overlays.context.packageManager))
    }

    @Test
    fun moveToMovesTheWindowKeepsItOnScreenAndReportsIt() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "move", initialX = 100, initialY = 300)) }
        val window = overlays.waitForWindow("move")

        assertTrue(overlays.onMain { OverlaySdk.moveTo("move", 200, 700) })
        overlays.waitUntil("moved") { overlays.windowParams(window).let { it.x == 200 && it.y == 700 } }
        assertEquals(OverlayPosition(200, 700), OverlaySdk.getPosition("move"))
        overlays.waitUntil("Moved event") { OverlayEvent.Moved("move", 200, 700) in overlays.events }

        // Far off screen: kept inside the safe area.
        overlays.onMain { OverlaySdk.moveTo("move", 100_000, 100_000, animated = true) }
        val safe = overlays.safeArea()
        overlays.waitUntil("slid to the bottom-right corner") {
            val rect = overlays.rectOnScreen(window)
            rect.right == safe.right && rect.bottom == safe.bottom
        }
        val resting = OverlaySdk.getPosition("move")!!
        overlays.waitUntil("Moved event at rest") { OverlayEvent.Moved("move", resting.x, resting.y) in overlays.events }

        assertFalse(overlays.onMain { OverlaySdk.moveTo("not-shown", 0, 0) })
    }

    @Test
    fun moveToBeforeTheWindowExistsIsWhereItStarts() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "early", initialX = 0, initialY = 0))
            OverlaySdk.moveTo("early", 150, 500)
        }
        val window = overlays.waitForWindow("early")
        val params = overlays.windowParams(window)
        assertEquals(150, params.x)
        assertEquals(500, params.y)
    }

    @Test
    fun hideAllRemovesEveryWindowAndStopsTheService() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "one", initialX = 0, initialY = 300))
            OverlaySdk.show(overlays.context, OverlayConfig(id = "two", initialX = 300, initialY = 600))
        }
        val one = overlays.waitForWindow("one")
        val two = overlays.waitForWindow("two")

        overlays.onMain { OverlaySdk.hideAll() }

        overlays.waitUntil("windows removed") { !overlays.isAttached(one) && !overlays.isAttached(two) }
        overlays.waitUntil("service stopped") { !overlays.isServiceRunning() }
        assertEquals(
            setOf(OverlayEvent.Dismissed("one", byUser = false), OverlayEvent.Dismissed("two", byUser = false)),
            overlays.events.filterIsInstance<OverlayEvent.Dismissed>().toSet()
        )
    }

    @Test
    fun inlineContentRendersAndUpdatesItsOwnState() {
        val counter = mutableIntStateOf(0)
        val composedWith = AtomicInteger(-1)
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "inline", initialX = 100, initialY = 400)) {
                val view = LocalView.current
                val value = counter.intValue
                SideEffect { composedWith.set(value) }
                Box(
                    Modifier
                        .size(64.dp)
                        .background(Color.Cyan)
                        .onGloballyPositioned { overlays.hosts["inline"] = view }
                )
            }
        }
        overlays.waitForWindow("inline")
        overlays.waitUntil("first composition") { composedWith.get() == 0 }

        overlays.onMain { counter.intValue = 5 }
        overlays.waitUntil("recomposed with its own state") { composedWith.get() == 5 }
        assertFalse("update() does not apply to inline content", overlays.onMain { OverlaySdk.update("inline", 1) })
    }

    @Test
    fun tappingTheNotificationRunsTheConfiguredIntent() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "notified", initialX = 100, initialY = 300)) }
        overlays.waitForWindow("notified")

        val manager = overlays.context.getSystemService(NotificationManager::class.java)
        var contentIntent: PendingIntent? = null
        overlays.waitUntil("service notification posted") {
            contentIntent = manager.activeNotifications.firstOrNull { it.id == 101 }?.notification?.contentIntent
            contentIntent != null
        }
        assertEquals(tapIntent, contentIntent)
    }
}
