package com.yazan.jetoverlay

import android.content.Context
import com.yazan.jetoverlay.api.OverlaySdk

/** What the demo screen and the blank screen can do to every overlay on screen. */
object DemoActions {
    private var scatterRound = 0

    /**
     * Spreads the overlays down the screen, alternating sides, animated with [OverlaySdk.moveTo]. Each press swaps the
     * sides. `Int.MAX_VALUE` is corrected to the right edge, as every position is kept on screen.
     */
    fun scatter(context: Context) {
        val ids = OverlaySdk.activeOverlays.value.keys
        val top = context.px(24)
        val bottom = (context.resources.displayMetrics.heightPixels * 0.55f).toInt()
        val sorted = ids.sorted()
        sorted.forEachIndexed { index, id ->
            val x = if ((index + scatterRound) % 2 == 0) 0 else Int.MAX_VALUE
            val y = top + (bottom - top) * index / (sorted.size - 1).coerceAtLeast(1)
            OverlaySdk.moveTo(id, x, y, animated = true)
        }
        scatterRound++
    }

    /** Hides every overlay, and stops the live score from updating. */
    fun hideAll() {
        LiveScore.hide()
        OverlaySdk.hideAll()
    }
}
