package com.yazan.jetoverlay

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.LocaleManager
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.LocaleList
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayDismissConfig
import com.yazan.jetoverlay.api.OverlayDockConfig
import com.yazan.jetoverlay.api.OverlayEvent
import com.yazan.jetoverlay.api.OverlayPositionConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.overlayAccessibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * Overlays through accessibility services, as TalkBack uses them: the custom actions are read from the accessibility
 * node tree and performed on it. Also the library's own texts, which come from resources.
 */
@RunWith(AndroidJUnit4::class)
class OverlayAccessibilityTest {

    private val rule = OverlayRuleHolder()
    private val overlays: OverlayTestRule get() = rule.current

    private fun px(dp: Int) = (dp * overlays.density).roundToInt()
    private fun string(id: Int) = overlays.context.getString(id)

    private fun show(id: String, x: Int, y: Int) =
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = id, initialX = x, initialY = y)) }

    private fun at(window: View, x: Int, y: Int) =
        overlays.windowParams(window).let { it.x == x && it.y == y }

    private fun dockedLeft(window: View) =
        overlays.rectOnScreen(window).right - overlays.safeArea().left == px(48)

    private fun dockedRight(window: View) =
        overlays.safeArea().right - overlays.rectOnScreen(window).left == px(48)

    private val dismiss get() = string(R.string.jetoverlay_action_dismiss)
    private val moves
        get() = listOf(
            R.string.jetoverlay_action_move_left,
            R.string.jetoverlay_action_move_right,
            R.string.jetoverlay_action_move_up,
            R.string.jetoverlay_action_move_down,
        ).map(::string)

    @Test
    fun aDraggableOverlayCanBeMovedAndDismissedWithActions() = rule.with {
        show("spoken", 100, 700)
        val window = overlays.waitForWindow("spoken")
        assertEquals(listOf(dismiss) + moves, actionLabels())

        perform(string(R.string.jetoverlay_action_move_right))
        overlays.waitUntil("moved right") { at(window, 100 + px(64), 700) }
        perform(string(R.string.jetoverlay_action_move_down))
        overlays.waitUntil("moved down") { at(window, 100 + px(64), 700 + px(64)) }
        overlays.waitUntil("move reported") {
            overlays.events.any { it is OverlayEvent.Moved && it.x == 100 + px(64) && it.y == 700 + px(64) }
        }

        perform(dismiss)
        overlays.waitUntil("dismissed") { !OverlaySdk.isOverlayActive("spoken") }
        assertTrue(overlays.events.contains(OverlayEvent.Dismissed("spoken", byUser = true)))
        overlays.waitUntil("window removed") { !overlays.isAttached(window) }
    }

    @Test
    fun withoutTheDismissTargetThereIsNoDismissAction() = rule.with(
        dismissConfig = OverlayDismissConfig(deleteEnabled = false),
    ) {
        show("kept", 100, 700)
        overlays.waitForWindow("kept")
        assertEquals(moves, actionLabels())
    }

    @Test
    fun anOverlayThatCannotBeDraggedHasNoActions() = rule.with(
        dismissConfig = OverlayDismissConfig(dragEnabled = false),
    ) {
        show("still", 100, 700)
        overlays.waitForWindow("still")
        // Wait until the overlay's content is in the accessibility tree, then check it has no actions.
        overlays.waitUntil("overlay in the accessibility tree") { overlayRoots().isNotEmpty() }
        Thread.sleep(500)
        assertEquals(emptyList<String>(), labelsIn(overlayRoots()))
    }

    @Test
    fun withDockingMovingLeftOrRightGoesToThatEdge() = rule.with(
        positionConfig = OverlayPositionConfig(docking = OverlayDockConfig(peek = 48.dp)),
    ) {
        show("docked", 0, 700)
        val window = overlays.waitForWindow("docked")
        overlays.waitUntil("docked left") { dockedLeft(window) }

        perform(string(R.string.jetoverlay_action_move_right))
        overlays.waitUntil("docked right") { dockedRight(window) }
        perform(string(R.string.jetoverlay_action_move_left))
        overlays.waitUntil("docked left again") { dockedLeft(window) }
    }

    @Test
    fun theNotificationUsesTheLibraryTextsByDefault() = rule.with {
        show("texts", 100, 700)
        overlays.waitForWindow("texts")
        val manager = overlays.context.getSystemService(NotificationManager::class.java)
        var notification: Notification? = null
        overlays.waitUntil("service notification posted") {
            notification = manager.activeNotifications.firstOrNull { it.id == 101 }?.notification
            notification != null
        }
        val extras = notification!!.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        val message = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertEquals(string(R.string.jetoverlay_notification_title), title)
        assertEquals(string(R.string.jetoverlay_notification_message), message)
        assertEquals(string(R.string.jetoverlay_notification_stop), notification!!.actions.single().title.toString())
        val channel = manager.getNotificationChannel(notification!!.channelId)
        assertEquals(string(R.string.jetoverlay_notification_channel), channel.name.toString())
    }

    @Test
    fun theTextsFollowTheAppsLanguage() = rule.with {
        assumeTrue("per-app languages need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val locales = overlays.context.getSystemService(LocaleManager::class.java)
        try {
            setAppLanguage(locales, LocaleList.forLanguageTags("de"))
            show("german", 100, 700)
            overlays.waitForWindow("german")
            assertEquals(
                listOf(
                    "Schließen",
                    "Nach links verschieben",
                    "Nach rechts verschieben",
                    "Nach oben verschieben",
                    "Nach unten verschieben",
                ),
                actionLabels(),
            )
            val manager = overlays.context.getSystemService(NotificationManager::class.java)
            var notification: Notification? = null
            overlays.waitUntil("service notification posted") {
                notification = manager.activeNotifications.firstOrNull { it.id == 101 }?.notification
                notification != null
            }
            assertEquals("Overlay aktiv", notification!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals("Beenden", notification!!.actions.single().title.toString())
        } finally {
            setAppLanguage(locales, LocaleList.getEmptyLocaleList())
        }
    }

    private fun setAppLanguage(manager: LocaleManager, wanted: LocaleList) {
        overlays.onMain { manager.applicationLocales = wanted }
        val language = if (wanted.isEmpty) null else wanted[0].language
        overlays.waitUntil("app language set to ${language ?: "the device's"}") {
            language == null || overlays.context.resources.configuration.locales[0].language == language
        }
    }

    @Test
    fun anOverlayUsersCanTapIsOneStopWithItsClickAndTheOverlaysActions() = rule.with {
        // The test factory draws a clickable box and applies the factory's modifier to it.
        show("tappable", 100, 700)
        overlays.waitForWindow("tappable")
        actionLabels()
        val stops = focusStops(overlayRoots())
        assertEquals("one stop for TalkBack", 1, stops.size)
        val stop = stops.single()
        assertTrue("the stop is the element users tap", stop.isClickable)
        assertEquals(listOf(dismiss) + moves, stop.actionList.mapNotNull { it.label?.toString() })
    }

    @Test
    fun yourOwnActionsAreOfferedWithTheOverlaysActions() = rule.with {
        var opened = 0
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "chat", initialX = 100, initialY = 700)) {
                val open = listOf(CustomAccessibilityAction("Open chat") { opened++; true })
                Box(Modifier.size(64.dp).overlayAccessibility(open).clickable { }) { BasicText("Sam") }
            }
        }
        overlays.waitUntil("overlay in the accessibility tree") { focusStops(overlayRoots()).isNotEmpty() }
        assertEquals(listOf("Open chat", dismiss) + moves, actionLabels())
        assertEquals("one stop for TalkBack", 1, focusStops(overlayRoots()).size)
        perform("Open chat")
        overlays.waitUntil("your action ran") { opened == 1 }
        assertTrue(OverlaySdk.isOverlayActive("chat"))
    }

    @Test
    fun theTextsFollowALanguageChangeWhileTheOverlayIsShowing() = rule.with {
        assumeTrue("per-app languages need Android 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val locales = overlays.context.getSystemService(LocaleManager::class.java)
        show("live", 100, 700)
        overlays.waitForWindow("live")
        assertEquals(listOf(dismiss) + moves, actionLabels())
        try {
            setAppLanguage(locales, LocaleList.forLanguageTags("de"))
            overlays.waitUntil("actions in German") { labelsIn(overlayRoots()).firstOrNull() == "Schließen" }
            overlays.waitUntil("notification in German") { notificationTitle() == "Overlay aktiv" }
        } finally {
            setAppLanguage(locales, LocaleList.getEmptyLocaleList())
        }
        overlays.waitUntil("actions in the device's language again") {
            labelsIn(overlayRoots()) == listOf(dismiss) + moves
        }
        assertTrue(OverlaySdk.isOverlayActive("live"))
    }

    private fun notificationTitle(): String? = overlays.context.getSystemService(NotificationManager::class.java)
        .activeNotifications.firstOrNull { it.id == 101 }
        ?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    // --- The accessibility tree, as an accessibility service sees it ---

    /** The nodes TalkBack stops on: focusable for a screen reader, or focusable at all. */
    private fun focusStops(roots: List<AccessibilityNodeInfo>): List<AccessibilityNodeInfo> {
        val found = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (node.isScreenReaderFocusable || node.isFocusable) found += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        roots.forEach(::visit)
        return found
    }

    /** The roots of this app's overlay windows in the accessibility tree. */
    private fun overlayRoots(): List<AccessibilityNodeInfo> {
        val automation = overlays.instrumentation.uiAutomation
        val info = automation.serviceInfo
        if (info.flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS == 0) {
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = info
        }
        return automation.windows.mapNotNull { it.root }.filter { it.packageName == overlays.context.packageName }
    }

    private fun nodesWithActions(roots: List<AccessibilityNodeInfo>): List<AccessibilityNodeInfo> {
        val found = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (node.actionList.any { it.label != null }) found += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        roots.forEach(::visit)
        return found
    }

    private fun labelsIn(roots: List<AccessibilityNodeInfo>): List<String> =
        nodesWithActions(roots).flatMap { node -> node.actionList.mapNotNull { it.label?.toString() } }

    /** The custom action labels of the overlay on screen, once its content is in the accessibility tree. */
    private fun actionLabels(): List<String> {
        var labels = emptyList<String>()
        overlays.waitUntil("overlay actions in the accessibility tree") {
            labels = labelsIn(overlayRoots())
            labels.isNotEmpty()
        }
        return labels
    }

    private fun perform(label: String) {
        var done = false
        overlays.waitUntil("action '$label' performed") {
            val node = nodesWithActions(overlayRoots())
                .firstOrNull { node -> node.actionList.any { it.label?.toString() == label } }
            val action = node?.actionList?.first { it.label?.toString() == label }
            done = action != null && node.performAction(action.id)
            done
        }
        assertTrue(done)
        assertFalse(label.isEmpty())
    }
}
