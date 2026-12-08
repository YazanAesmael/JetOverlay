package com.yazan.jetoverlay.internal

import android.view.WindowManager
import androidx.compose.ui.unit.Dp
import kotlin.math.max
import kotlin.math.roundToInt

/** Converts the [Dp] sizes of an overlay config into window sizes in pixels. */
internal object WindowSizing {

    /** The window dimension for [size]: its pixel size at [density], or WRAP_CONTENT when it is not a usable size. */
    fun dimension(size: Dp, density: Float): Int = pixels(size.value, density) ?: WindowManager.LayoutParams.WRAP_CONTENT

    /**
     * [dp] in pixels at [density], rounded like Compose's `roundToPx` and never less than one pixel. Null for
     * unspecified ([Dp.Unspecified] is NaN), infinite, zero or negative sizes.
     */
    fun pixels(dp: Float, density: Float): Int? =
        if (dp.isFinite() && dp > 0f) max(1, (dp * density).roundToInt()) else null
}
