package com.yazan.jetoverlay

import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class OverlayPayloadTest {

    @get:Rule
    val overlays = OverlayTestRule()

    @Test
    fun showingTheSameIdAgainRendersTheNewPayloadInTheSameWindow() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "same"), payload = "first") }
        val window = overlays.waitForWindow("same")
        overlays.waitUntil("first payload composed") { overlays.composedPayloads["same"] == "first" }

        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "same"), payload = "second") }

        overlays.waitUntil("second payload composed", timeoutMs = 3_000) { overlays.composedPayloads["same"] == "second" }
        assertSame(window, overlays.hosts.getValue("same").rootView)
        assertTrue(overlays.isAttached(window))
        assertEquals("content must not be recreated", 1, overlays.compositions.get())
        assertEquals(setOf("same"), OverlaySdk.activeOverlays.value.keys)
    }

    @Test
    fun updateRendersTheNewPayloadInTheSameWindow() {
        overlays.onMain { OverlaySdk.show(overlays.context, OverlayConfig(id = "updated"), payload = 1) }
        val window = overlays.waitForWindow("updated")
        overlays.waitUntil("first payload composed") { overlays.composedPayloads["updated"] == 1 }

        assertTrue(overlays.onMain { OverlaySdk.update("updated", 2) })

        overlays.waitUntil("second payload composed", timeoutMs = 3_000) { overlays.composedPayloads["updated"] == 2 }
        assertSame(window, overlays.hosts.getValue("updated").rootView)
        assertEquals("content must not be recreated", 1, overlays.compositions.get())
    }

    @Test
    fun showingTheSameIdAgainWithANewSizeResizesTheWindowButKeepsItsPosition() {
        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "fixed", initialX = 50, initialY = 500, width = 100.dp, height = 100.dp))
        }
        val window = overlays.waitForWindow("fixed")

        overlays.onMain {
            OverlaySdk.show(overlays.context, OverlayConfig(id = "fixed", initialX = 0, initialY = 0, width = 160.dp, height = 80.dp))
        }

        val density = overlays.context.resources.displayMetrics.density
        overlays.waitUntil("window resized") { overlays.onMain { window.width } == (160 * density).roundToInt() }
        assertEquals((80 * density).roundToInt(), overlays.onMain { window.height })
        val params = overlays.windowParams(window)
        assertEquals(50, params.x)
        assertEquals(500, params.y)
        assertEquals(1, overlays.compositions.get())
    }
}
