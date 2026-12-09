package com.yazan.jetoverlay

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayDismissConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayDragDisabledTest {

    @get:Rule
    val overlays = OverlayTestRule(dismissConfig = OverlayDismissConfig(dragEnabled = false))

    @Test
    fun tapsReachTheContentAndATouchDoesNotMoveItOrShowTheDismissTarget() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "locked", initialX = 100, initialY = 900)) }
        val window = overlays.waitForWindow("locked")
        val start = overlays.windowParams(window)
        val (x, y) = overlays.centreOnScreen(window)

        overlays.tap(x, y)
        overlays.waitUntil("tap delivered to the content") { overlays.taps["locked"]?.get() == 1 }

        val release = overlays.pressAndMove(x, y, x + 200f, y + 300f)
        SystemClock.sleep(300)
        val dismissTargetShown = overlays.dismissTargetVisible()
        val moved = overlays.windowParams(window)
        release()

        assertFalse("the dismiss target must stay hidden", dismissTargetShown)
        assertEquals(start.x, moved.x)
        assertEquals(start.y, moved.y)
    }
}
