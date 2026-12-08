package com.yazan.jetoverlay

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayPermissionTest {

    @get:Rule
    val overlays = OverlayTestRule()

    @Test
    fun showWithoutTheOverlayPermissionIsNotReportedActiveAndIsLogged() {
        overlays.allowOverlays(false)

        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "denied")) }
        SystemClock.sleep(1_000) // give a started service the chance to try (and fail) to add the window

        assertFalse("must not be reported active", OverlaySdk.isOverlayActive("denied"))
        assertTrue(overlays.logged.toString(), overlays.logged.any { it.startsWith("E") && "denied" in it })
        overlays.waitUntil("no service left running", timeoutMs = 5_000) { !overlays.isServiceRunning() }
    }
}
