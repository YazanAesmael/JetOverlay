package com.yazan.jetoverlay.internal

import android.view.WindowManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlayShadow
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Converts the [Dp] sizes of an overlay config into window sizes in pixels. */
internal object WindowSizing {

    /**
     * The window dimension for content of [size] with [shadow]: the content's pixel size at [density] plus the
     * shadow's room on both sides, or WRAP_CONTENT when [size] is not a usable size (the content then sizes the
     * window, room included).
     */
    fun dimension(size: Dp, density: Float, shadow: OverlayShadow? = null): Int {
        val content = pixels(size.value, density) ?: return WindowManager.LayoutParams.WRAP_CONTENT
        return content + 2 * (room(shadow).value * density).roundToInt()
    }

    /**
     * The space kept around the content on every side, so the whole [shadow] fits inside the window: its blur, its
     * spread and its offset in either direction (the same on every side, so the content stays at the window's centre).
     */
    fun room(shadow: OverlayShadow?): Dp {
        if (shadow == null) return 0.dp
        val offset = maxOf(abs(shadow.offset.x.value), abs(shadow.offset.y.value))
        return (shadow.radius.value + shadow.spread.value.coerceAtLeast(0f) + offset).dp
    }

    /**
     * [dp] in pixels at [density], rounded like Compose's `roundToPx` and never less than one pixel. Null for
     * unspecified ([Dp.Unspecified] is NaN), infinite, zero or negative sizes.
     */
    fun pixels(dp: Float, density: Float): Int? =
        if (dp.isFinite() && dp > 0f) max(1, (dp * density).roundToInt()) else null
}
