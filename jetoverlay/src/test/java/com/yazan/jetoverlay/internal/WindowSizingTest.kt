package com.yazan.jetoverlay.internal

import android.view.WindowManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlayShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class WindowSizingTest {

    @Test
    fun dpAreMultipliedByTheDensity() {
        assertEquals(525, WindowSizing.dimension(200.dp, density = 2.625f))
        assertEquals(315, WindowSizing.dimension(120.dp, density = 2.625f))
        assertEquals(200, WindowSizing.dimension(200.dp, density = 1f))
        assertEquals(600, WindowSizing.dimension(200.dp, density = 3f))
    }

    @Test
    fun pixelsAreRoundedToTheNearestWholePixel() {
        assertEquals(3, WindowSizing.pixels(1f, density = 2.625f)) // 2.625
        assertEquals(26, WindowSizing.pixels(10f, density = 2.625f)) // 26.25
        assertEquals(27, WindowSizing.pixels(10.2f, density = 2.625f)) // 26.775
    }

    @Test
    fun aTinyPositiveSizeIsAtLeastOnePixel() {
        assertEquals(1, WindowSizing.pixels(0.1f, density = 1f))
    }

    @Test
    fun unusableSizesWrapTheContent() {
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, WindowSizing.dimension(Dp.Unspecified, density = 2.625f))
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, WindowSizing.dimension(Dp.Infinity, density = 2.625f))
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, WindowSizing.dimension(0.dp, density = 2.625f))
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, WindowSizing.dimension((-5).dp, density = 2.625f))
        assertNull(WindowSizing.pixels(Float.NaN, density = 2.625f))
    }

    @Test
    fun withoutAShadowThereIsNoRoom() {
        assertEquals(0.dp, WindowSizing.room(null))
        assertEquals(263, WindowSizing.dimension(100.dp, 2.625f, shadow = null))
    }

    @Test
    fun theRoomFitsTheBlurTheSpreadAndTheLargerOffset() {
        val shadow = OverlayShadow(radius = 12.dp, spread = 2.dp, offset = DpOffset(3.dp, (-6).dp))
        assertEquals(20.dp, WindowSizing.room(shadow))
        // A negative spread shrinks the shadow, so it needs no extra room.
        assertEquals(12.dp, WindowSizing.room(OverlayShadow(radius = 12.dp, spread = (-4).dp, offset = DpOffset.Zero)))
    }

    @Test
    fun aFixedSizeIsTheContentAndTheWindowAddsTheRoomOnBothSides() {
        val shadow = OverlayShadow(radius = 10.dp, offset = DpOffset(0.dp, 4.dp)) // 14 dp of room
        assertEquals(100 + 2 * 14, WindowSizing.dimension(100.dp, 1f, shadow))
        assertEquals(263 + 2 * 37, WindowSizing.dimension(100.dp, 2.625f, shadow))
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, WindowSizing.dimension(Dp.Unspecified, 2f, shadow))
    }

    @Test
    fun aShadowRejectsSizesItCannotDraw() {
        assertThrows(IllegalArgumentException::class.java) { OverlayShadow(radius = (-1).dp) }
        assertThrows(IllegalArgumentException::class.java) { OverlayShadow(radius = Dp.Unspecified) }
        assertThrows(IllegalArgumentException::class.java) { OverlayShadow(spread = Dp.Infinity) }
        assertThrows(IllegalArgumentException::class.java) { OverlayShadow(offset = DpOffset(Dp.Unspecified, 0.dp)) }
    }
}
