package com.yazan.jetoverlay

import android.app.ActivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the demo's control panel on a device. Permissions are granted through the shell before the activity
 * starts, so the panel shows the shape grid straight away.
 */
@RunWith(AndroidJUnit4::class)
class ControlPanelOverlayTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @After
    fun tearDown() {
        OverlaySdk.activeOverlays.value.keys.forEach { OverlaySdk.hide(it) }
        waitUntil("service stopped after the test") { !isServiceRunning() }
    }

    @Test
    fun tappingAShapeShowsItsOverlayAndTappingAgainHidesIt() {
        compose.onNodeWithText("Red Circle").performClick()

        compose.waitUntil(TIMEOUT_MS) { OverlaySdk.isOverlayActive("circle_red") }
        waitUntil("service running") { isServiceRunning() }

        compose.onNodeWithText("Red Circle").performClick()

        compose.waitUntil(TIMEOUT_MS) { !OverlaySdk.isOverlayActive("circle_red") }
        waitUntil("service stopped") { !isServiceRunning() }
    }

    @Test
    fun everyShapeCanBeShownAtTheSameTime() {
        options.forEach { compose.onNodeWithText(it.name).performClick() }

        compose.waitUntil(TIMEOUT_MS) { OverlaySdk.activeOverlays.value.size == options.size }
        assertEquals(options.map { it.id }.toSet(), OverlaySdk.activeOverlays.value.keys)
        assertTrue(isServiceRunning())
    }

    companion object {
        private const val TIMEOUT_MS = 5_000L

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
        }

        @Suppress("DEPRECATION") // Still returns the caller's own services, which is all this needs.
        private fun isServiceRunning(): Boolean {
            val context = instrumentation.targetContext
            val manager = context.getSystemService(ActivityManager::class.java)
            return manager.getRunningServices(Int.MAX_VALUE).any {
                it.service.packageName == context.packageName && it.service.className.endsWith(".OverlayService")
            }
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
}
