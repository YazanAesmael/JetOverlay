package com.yazan.jetoverlay

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.service.OverlayService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shows real overlay windows on a device. The test grants the overlay and notification permissions to its own
 * package through the shell, so it needs no manual setup.
 */
@RunWith(AndroidJUnit4::class)
class OverlaySmokeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    /** The Compose host view of each overlay, by overlay id, set once its content has been laid out. */
    private val hosts = ConcurrentHashMap<String, View>()

    /** How many times overlay content has entered the composition. */
    private val compositions = AtomicInteger()

    @Before
    fun setUp() {
        val pkg = context.packageName
        shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        }
        waitUntil("overlay permission granted") { Settings.canDrawOverlays(context) }

        OverlaySdk.initialize(factory = { modifier, id, _ ->
            val view = LocalView.current
            DisposableEffect(Unit) {
                compositions.incrementAndGet()
                onDispose { }
            }
            Box(
                modifier
                    .size(64.dp)
                    .background(Color.Magenta)
                    .onGloballyPositioned { hosts[id] = view }
            )
        })
    }

    @After
    fun tearDown() {
        OverlaySdk.activeOverlays.value.keys.forEach { OverlaySdk.hide(it) }
        waitUntil("service stopped after the test") { !isServiceRunning() }
    }

    @Test
    fun showAddsAnOverlayWindowAndHideRemovesItAndStopsTheService() {
        onMain { OverlaySdk.show(context, OverlayConfig(id = "smoke", initialX = 40, initialY = 400)) }

        val window = waitForWindow("smoke")
        assertTrue(OverlaySdk.isOverlayActive("smoke"))
        val params = window.layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
        assertEquals(40, params.x)
        assertEquals(400, params.y)
        assertTrue("service should be running", isServiceRunning())

        onMain { OverlaySdk.hide("smoke") }

        waitUntil("overlay window removed") { !onMain { window.isAttachedToWindow } }
        waitUntil("service stopped") { !isServiceRunning() }
        assertFalse(OverlaySdk.isOverlayActive("smoke"))
    }

    @Test
    fun showingTheSameIdAgainKeepsASingleWindow() {
        onMain { OverlaySdk.show(context, OverlayConfig(id = "same"), payload = 1) }
        val window = waitForWindow("same")

        onMain { OverlaySdk.show(context, OverlayConfig(id = "same"), payload = 2) }
        instrumentation.waitForIdleSync()

        assertSame(window, hosts.getValue("same").rootView)
        assertTrue(onMain { window.isAttachedToWindow })
        assertEquals(1, compositions.get())
        assertEquals(setOf("same"), OverlaySdk.activeOverlays.value.keys)
    }

    @Test
    fun serviceKeepsRunningUntilTheLastOverlayIsHidden() {
        onMain {
            OverlaySdk.show(context, OverlayConfig(id = "first", initialX = 0, initialY = 300))
            OverlaySdk.show(context, OverlayConfig(id = "second", initialX = 200, initialY = 600))
        }
        val first = waitForWindow("first")
        val second = waitForWindow("second")

        onMain { OverlaySdk.hide("first") }
        waitUntil("first window removed") { !onMain { first.isAttachedToWindow } }
        assertTrue(onMain { second.isAttachedToWindow })
        assertTrue("service should still be running", isServiceRunning())

        onMain { OverlaySdk.hide("second") }
        waitUntil("second window removed") { !onMain { second.isAttachedToWindow } }
        waitUntil("service stopped") { !isServiceRunning() }
    }

    /** Waits until the overlay's content is laid out in an attached window, and returns that window's root view. */
    private fun waitForWindow(id: String): View {
        waitUntil("overlay '$id' laid out") { hosts[id] != null }
        val root = hosts.getValue(id).rootView
        waitUntil("overlay '$id' attached") { onMain { root.isAttachedToWindow } }
        return root
    }

    @Suppress("DEPRECATION") // Still returns the caller's own services, which is all this needs.
    private fun isServiceRunning(): Boolean {
        val manager = context.getSystemService(ActivityManager::class.java)
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.packageName == context.packageName && it.service.className == OverlayService::class.java.name
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use { fd ->
            ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
        }
    }

    private fun waitUntil(what: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("Timed out waiting for: $what")
            Thread.sleep(50)
        }
    }
}
