package com.yazan.jetoverlay.internal

import android.view.WindowManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
