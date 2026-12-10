package com.yazan.jetoverlay

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayDismissConfig
import com.yazan.jetoverlay.api.OverlayDockConfig
import com.yazan.jetoverlay.api.OverlayEvent
import com.yazan.jetoverlay.api.OverlayPositionConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "spoken", initialX = 100, initialY = 700)) }
        val window = overlays.waitForWindow("spoken")
        assertEquals(listOf(dismiss) + moves, actionLabels())

        perform(string(R.string.jetoverlay_action_move_right))
        overlays.waitUntil("moved right") { overlays.windowParams(window).let { it.x == 100 + px(64) && it.y == 700 } }
        perform(string(R.string.jetoverlay_action_move_down))
        overlays.waitUntil("moved down") { overlays.windowParams(window).let { it.x == 100 + px(64) && it.y == 700 + px(64) } }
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
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "kept", initialX = 100, initialY = 700)) }
        overlays.waitForWindow("kept")
        assertEquals(moves, actionLabels())
    }

    @Test
    fun anOverlayThatCannotBeDraggedHasNoActions() = rule.with(
        dismissConfig = OverlayDismissConfig(dragEnabled = false),
    ) {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "still", initialX = 100, initialY = 700)) }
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
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "docked", initialX = 0, initialY = 700)) }
        val window = overlays.waitForWindow("docked")
        overlays.waitUntil("docked left") { overlays.rectOnScreen(window).right - overlays.safeArea().left == px(48) }

        perform(string(R.string.jetoverlay_action_move_right))
        overlays.waitUntil("docked right") { overlays.safeArea().right - overlays.rectOnScreen(window).left == px(48) }
        perform(string(R.string.jetoverlay_action_move_left))
        overlays.waitUntil("docked left again") { overlays.rectOnScreen(window).right - overlays.safeArea().left == px(48) }
    }

    @Test
    fun theNotificationUsesTheLibraryTextsByDefault() = rule.with {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "texts", initialX = 100, initialY = 700)) }
        overlays.waitForWindow("texts")
        val manager = overlays.context.getSystemService(NotificationManager::class.java)
        var notification: Notification? = null
        overlays.waitUntil("service notification posted") {
            notification = manager.activeNotifications.firstOrNull { it.id == 101 }?.notification
            notification != null
        }
        val extras = notification!!.extras
        assertEquals(string(R.string.jetoverlay_notification_title), extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(string(R.string.jetoverlay_notification_message), extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(string(R.string.jetoverlay_notification_stop), notification!!.actions.single().title.toString())
        val channel = manager.getNotificationChannel(notification!!.channelId)
        assertEquals(string(R.string.jetoverlay_notification_channel), channel.name.toString())
    }

    // --- The accessibility tree, as an accessibility service sees it ---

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
            val node = nodesWithActions(overlayRoots()).firstOrNull { node -> node.actionList.any { it.label?.toString() == label } }
            val action = node?.actionList?.first { it.label?.toString() == label }
            done = action != null && node.performAction(action.id)
            done
        }
        assertTrue(done)
        assertFalse(label.isEmpty())
    }
}
