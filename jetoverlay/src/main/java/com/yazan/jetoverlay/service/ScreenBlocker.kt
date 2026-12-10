package com.yazan.jetoverlay.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import com.yazan.jetoverlay.api.OverlayScrim
import com.yazan.jetoverlay.api.OverlaySdk

/**
 * The full-screen layer that blocks the screen below the overlays while an overlay with an [OverlayScrim] is shown.
 *
 * Its window is added once, before the dismiss target and every overlay, so it always lies below them (windows of
 * the same type are stacked in the order they are added). While no overlay needs it, it is INVISIBLE and not
 * touchable: Android 12+ lets touches pass through an invisible window, so the app below gets them as usual.
 */
// The window manager throws several unrelated runtime exceptions; none of them may crash the app.
@Suppress("TooGenericExceptionCaught")
internal class ScreenBlocker(private val context: Context, private val windowManager: () -> WindowManager) {
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null

    /** The scrim shown, or null while the screen below is not blocked. */
    var scrim: OverlayScrim? = null
        private set

    @SuppressLint("ClickableViewAccessibility") // It takes touches only to keep them from the app below.
    fun attach() {
        if (view != null) return
        val view = View(context).apply {
            visibility = View.INVISIBLE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setOnTouchListener { _, _ -> true }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { title = WINDOW_TITLE }
        try {
            windowManager().addView(view, params)
            this.view = view
            this.params = params
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not add the window that blocks the screen below the overlays", e)
        }
    }

    fun detach() {
        val view = view ?: return
        try {
            windowManager().removeViewImmediate(view)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not remove the window that blocks the screen below the overlays", e)
        }
        this.view = null
        params = null
        scrim = null
    }

    /** Blocks the screen with [scrim], or lets touches through again when it is null. */
    fun show(scrim: OverlayScrim?) {
        if (scrim == this.scrim) return
        val view = view ?: return
        val params = params ?: return
        this.scrim = scrim
        view.setBackgroundColor(scrim?.color?.toArgb() ?: 0)
        view.visibility = if (scrim != null) View.VISIBLE else View.INVISIBLE
        params.flags = if (scrim != null) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        try {
            windowManager().updateViewLayout(view, params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not update the window that blocks the screen below the overlays", e)
        }
    }

    companion object {
        /** The window's title, as `dumpsys window` shows it. */
        const val WINDOW_TITLE = "JetOverlay scrim"
    }
}
