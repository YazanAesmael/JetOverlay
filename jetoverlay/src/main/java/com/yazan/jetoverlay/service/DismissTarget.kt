package com.yazan.jetoverlay.service

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.DismissFeedback
import com.yazan.jetoverlay.internal.DismissGeometry
import com.yazan.jetoverlay.internal.DismissProximity
import com.yazan.jetoverlay.internal.DismissTargetView
import com.yazan.jetoverlay.internal.OverlayPlacement
import com.yazan.jetoverlay.internal.PixelPoint
import com.yazan.jetoverlay.internal.PixelPosition

/**
 * The dismiss target ("trash can") shared by all overlays: its window, how close the dragged overlay is to it, and
 * the magnet that pulls an overlay toward it.
 *
 * Every comparison happens in screen pixels: the target's centre is read from its own window, so what the user sees
 * and what counts as a drop agree.
 */
internal class DismissTarget(
    private val context: Context,
    private val windowManager: () -> WindowManager,
    private val positions: OverlayPositions,
) {
    private var view: DismissTargetView? = null
    private var params: WindowManager.LayoutParams? = null
    private lateinit var rule: DismissGeometry

    /** How close the dragged overlay is to the target. */
    var proximity: DismissProximity = DismissProximity.NONE
        private set

    /** True while the dragged overlay is over the target, where a drop dismisses it. */
    val isOver: Boolean get() = proximity == DismissProximity.OVER

    /** Reads the config and the display again; call on start and after every display change. */
    fun refresh() {
        val config = OverlaySdk.dismissConfig
        rule = OverlayPlacement.dismissGeometry(config.catchRadius.value, config.feedbackRadius.value, positions.geometry.density)
        val view = view ?: return
        val params = params ?: return
        val margin = positions.px(config.bottomMargin.value)
        if (params.y == margin) return
        params.y = margin
        update(view, params, "move")
    }

    /** Adds the target's window, hidden, when the config has dragging and dismissal on. */
    fun attach() {
        val config = OverlaySdk.dismissConfig
        if (!config.deleteEnabled || !config.dragEnabled || view != null) return

        // INVISIBLE rather than GONE: the window keeps its size and place, so its position on screen is known
        // before the first drag. While hidden it is also not touchable, so it never takes a touch meant for the
        // app below (see setShown).
        val view = DismissTargetView(context).apply { visibility = View.INVISIBLE }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = positions.px(config.bottomMargin.value)
        }

        try {
            windowManager().addView(view, params)
            view.resume()
            this.view = view
            this.params = params
        } catch (e: Exception) {
            view.destroy()
            OverlaySdk.logger.warn("Could not add the dismiss target window", e)
        }
    }

    /** Removes the target's window. */
    fun detach() {
        val view = view ?: return
        try {
            windowManager().removeViewImmediate(view)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not remove the window for the dismiss target", e)
        }
        view.destroy()
        this.view = null
        params = null
    }

    /**
     * Shows or hides the target. A hidden target is also made not touchable. The flag is cleared while it is shown,
     * because Android 12+ draws an overlay window that lets touches through at no more than 80 % opacity, and the
     * target should look exactly as configured. The drag's own touches belong to the overlay window, so the shown
     * target does not interrupt them.
     */
    fun setShown(shown: Boolean) {
        val view = view ?: return
        val params = params ?: return
        view.visibility = if (shown) View.VISIBLE else View.INVISIBLE
        val flags = if (shown) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (flags == params.flags) return
        params.flags = flags
        update(view, params, "update")
    }

    /** Sets how close the dragged overlay is, and the target's look with it. */
    fun setProximity(value: DismissProximity) {
        proximity = value
        view?.setProximity(value)
    }

    /**
     * How close a window at ([x], [y]) of this size is to the target, with the shrink-and-fade effect the overlay
     * shows for it.
     */
    fun feedback(x: Int, y: Int, width: Int, height: Int): DismissFeedback {
        if (view == null) return DismissFeedback.None
        val overlay = positions.centreOnScreen(x, y, width, height)
        val target = centre()
        return rule.evaluate(
            overlayCenterX = overlay.x,
            overlayCenterY = overlay.y,
            targetCenterX = target.x,
            targetCenterY = target.y,
        )
    }

    /**
     * With a magnet radius set, pulls a dragged window at [position] toward the target (see [OverlayPlacement.magnet]);
     * it stays within reach of the finger's rules.
     */
    fun pull(position: PixelPosition, width: Int, height: Int): PixelPosition {
        val config = OverlaySdk.dismissConfig
        val radius = config.magnetRadius.value.takeIf { it.isFinite() && it > 0f } ?: return position
        if (view == null) return position
        val centre = positions.centreOnScreen(position.x, position.y, width, height)
        val pulled = OverlayPlacement.magnet(centre, centre(), radius * positions.geometry.density, config.magnetStrength)
        if (pulled == centre) return position
        return positions.grabbable(
            position.x + Math.round(pulled.x - centre.x),
            position.y + Math.round(pulled.y - centre.y),
            width, height,
        )
    }

    /** The target's centre on screen: measured from its window, or estimated before it is laid out. */
    private fun centre(): PixelPoint {
        val view = view
        if (view != null && view.isAttachedToWindow && view.width > 0 && view.height > 0) {
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            return PixelPoint(location[0] + view.width / 2f, location[1] + view.height / 2f)
        }
        val config = OverlaySdk.dismissConfig
        return OverlayPlacement.estimatedTargetCentre(
            positions.geometry,
            bottomMargin = positions.px(config.bottomMargin.value),
            targetSize = positions.px(config.size.value),
        )
    }

    private fun update(view: View, params: WindowManager.LayoutParams, what: String) {
        try {
            windowManager().updateViewLayout(view, params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not $what the dismiss target window", e)
        }
    }
}
