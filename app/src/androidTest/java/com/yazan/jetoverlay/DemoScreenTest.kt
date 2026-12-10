package com.yazan.jetoverlay

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the demo screen on a device. Permissions are granted through the shell before the activity starts, so the
 * demos can be shown straight away.
 *
 * The controls are found and clicked through the accessibility tree, not Compose's test APIs: those wait until every
 * composition in the process is idle, and the stopwatch, the player and the live score animate for as long as they
 * are on screen.
 */
@RunWith(AndroidJUnit4::class)
class DemoScreenTest {

    @get:Rule
    val activity = ActivityScenarioRule(MainActivity::class.java)

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { DemoActions.hideAll() }
        waitUntil("service stopped after the test") { !isServiceRunning() }
    }

    @Test
    fun theChatHeadsAreShownAndHiddenTogether() {
        click("toggle_chat_heads")
        waitUntil("chat heads shown") { ChatHeads.ids.all(OverlaySdk::isOverlayActive) }
        waitUntil("service running") { isServiceRunning() }

        instrumentation.runOnMainSync { ChatHeads.newMessage() }
        val first = OverlaySdk.activeOverlays.value.getValue(ChatHeads.ids.first()).payload as Contact
        assertEquals(3, first.unread)

        click("toggle_chat_heads")
        waitUntil("chat heads hidden") { ChatHeads.ids.none(OverlaySdk::isOverlayActive) }
        waitUntil("service stopped") { !isServiceRunning() }
    }

    @Test
    fun everyDemoCanBeOnScreenAtOnceAndHideAllRemovesThem() {
        listOf("chat_heads", "live_score", "stopwatch", "mini_player").forEach { click("toggle_$it") }
        val all = ChatHeads.ids + listOf(LiveScore.ID, InlineOverlays.STOPWATCH_ID, InlineOverlays.PLAYER_ID)
        waitUntil("every demo shown") { OverlaySdk.activeOverlays.value.keys == all.toSet() }

        // The score card moves on: update() replaces its payload.
        waitUntil("the match kicked off") {
            (OverlaySdk.activeOverlays.value[LiveScore.ID]?.payload as? Match)?.minute?.let { it > 0 } == true
        }

        click("hide_all")
        waitUntil("every demo hidden") { OverlaySdk.activeOverlays.value.isEmpty() }
        waitUntil("service stopped") { !isServiceRunning() }
    }

    @Test
    fun theIncomingCallHasAScrimAndGoesAwayWhenAnswered() {
        click("toggle_incoming_call")
        waitUntil("call shown") { OverlaySdk.isOverlayActive(IncomingCall.ID) }
        assertEquals(true, OverlaySdk.activeOverlays.value.getValue(IncomingCall.ID).config.scrim != null)

        clickNode("Answer") { root -> root.matching { it.contentDescription?.toString() == "Answer" } }
        waitUntil("call answered") { !OverlaySdk.isOverlayActive(IncomingCall.ID) }
    }

    /** Scrolls the demo list until the control tagged [tag] is on screen, then clicks it. */
    private fun click(tag: String) = clickNode(tag) { root -> root.withId(tag) }

    private fun clickNode(what: String, find: (AccessibilityNodeInfo) -> List<AccessibilityNodeInfo>) {
        val deadline = System.currentTimeMillis() + FIND_TIMEOUT_MS
        while (true) {
            val node = windowRoots().firstNotNullOfOrNull { root -> find(root).firstOrNull { it.isVisibleToUser } }
            if (node != null) {
                val target = generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node
                check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "could not click $what" }
                instrumentation.waitForIdleSync()
                return
            }
            check(System.currentTimeMillis() < deadline) { "$what not found" }
            scrollTheList()
            Thread.sleep(200)
        }
    }

    private fun scrollTheList() {
        val list = windowRoots().firstNotNullOfOrNull { it.withId("demo_list").firstOrNull() } ?: return
        list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    /** The nodes in this tree whose test tag is [tag]. */
    private fun AccessibilityNodeInfo.withId(tag: String) = matching { it.viewIdResourceName == tag }

    /**
     * The nodes in this tree that pass [test]. Compose's nodes are virtual, which the framework's searches by id and
     * by text do not look into.
     */
    private fun AccessibilityNodeInfo.matching(test: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        val found = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque(listOf(this))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (test(node)) found += node
            for (index in 0 until node.childCount) node.getChild(index)?.let(queue::addLast)
        }
        return found
    }

    /** The activity's window and, for controls inside overlays, the overlay windows. */
    private fun windowRoots(): List<AccessibilityNodeInfo> {
        val automation = instrumentation.uiAutomation
        return automation.windows.mapNotNull { it.root } + listOfNotNull(automation.rootInActiveWindow)
    }

    companion object {
        private const val TIMEOUT_MS = 5_000L

        /** Finding a control may take several scrolls of the list. */
        private const val FIND_TIMEOUT_MS = 10_000L

        private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

        @JvmStatic
        @BeforeClass
        fun grantPermissions() {
            val context = instrumentation.targetContext
            shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
            }
            waitUntil("overlay permission granted") { Settings.canDrawOverlays(context) }
            // Report test tags as view ids, and the overlay windows as well as the activity's.
            val automation = instrumentation.uiAutomation
            automation.serviceInfo = automation.serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
        }

        @Suppress("DEPRECATION") // Still returns the caller's own services, which is all this needs.
        private fun isServiceRunning(): Boolean {
            val context = instrumentation.targetContext
            val manager = context.getSystemService(ActivityManager::class.java)
            return manager.getRunningServices(Int.MAX_VALUE).any {
                it.service.packageName == context.packageName && it.service.className.endsWith(".OverlayService")
            }
        }

        private fun waitUntil(what: String, condition: () -> Boolean) {
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            while (!condition()) {
                check(System.currentTimeMillis() < deadline) { "Timed out waiting for: $what" }
                Thread.sleep(50)
            }
        }

        private fun shell(command: String) {
            val output = instrumentation.uiAutomation.executeShellCommand(command)
            ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
        }
    }
}
