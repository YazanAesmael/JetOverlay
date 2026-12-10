package com.yazan.jetoverlay.service

import android.content.Context
import android.os.SystemClock
import com.yazan.jetoverlay.api.OverlayDockConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.OverlayDefaults
import com.yazan.jetoverlay.internal.OverlayPlacement
import com.yazan.jetoverlay.internal.PixelArea
import com.yazan.jetoverlay.internal.PixelPoint
import com.yazan.jetoverlay.internal.PixelPosition
import com.yazan.jetoverlay.internal.PositionStore
import com.yazan.jetoverlay.internal.SavedPosition
import com.yazan.jetoverlay.internal.ScreenGeometry

/**
 * Where overlay windows may be: the display as they see it, where window coordinates are on screen, and the rules of
 * [com.yazan.jetoverlay.api.OverlayPositionConfig] (keeping on screen, docking, remembered positions).
 *
 * Window coordinates are turned into screen coordinates with the origin measured from a laid-out window that is at
 * rest; until one is measured, and right after a display change, the origin is estimated from the system bars.
 */
internal class OverlayPositions(private val context: Context) {

    /** The display as overlay windows see it; set before any other call, and on every display change. */
    lateinit var geometry: ScreenGeometry
        private set

    /** Where window coordinate (0, 0) is on screen, measured from a laid-out overlay window; null until measured. */
    private var measuredOrigin: PixelPosition? = null

    /** Until this time (uptime millis) windows may still report where they were before a display change. */
    private var settlesAt = 0L

    private val store by lazy { PositionStore(context) }

    val origin: PixelPosition get() = measuredOrigin ?: OverlayPlacement.estimatedOrigin(geometry)

    /** How much of a window stays reachable while it is dragged past an edge. */
    val minGrabbable: Int get() = geometry.px(OverlayDefaults.MIN_GRABBABLE.value)

    fun px(dp: Float): Int = geometry.px(dp)

    /** Starts with [display]. */
    fun start(display: ScreenGeometry) {
        geometry = display
        measuredOrigin = null
    }

    /**
     * The display changed to [display]. The origin is estimated again, and not measured for [settleMs]: a rotation
     * is often followed by an inset change a moment later, and a window can report its old place until then.
     */
    fun displayChanged(display: ScreenGeometry, settleMs: Long) {
        geometry = display
        measuredOrigin = null
        settlesAt = SystemClock.uptimeMillis() + settleMs
    }

    /** Measures where window coordinate (0, 0) is on screen, from a window that is laid out and at rest. */
    fun measureOrigin(window: OverlayWindow) {
        if (window.isMoving || !window.view.isAttachedToWindow || window.view.width == 0) return
        if (SystemClock.uptimeMillis() < settlesAt) return
        val location = IntArray(2)
        window.view.getLocationOnScreen(location)
        val measured = PixelPosition(location[0] - window.params.x, location[1] - window.params.y)
        // A window measured before the system applied its last move gives a wrong origin; keep the previous one.
        if (!OverlayPlacement.isPlausibleOrigin(measured, geometry)) {
            OverlaySdk.logger.debug("Ignored an origin measured before the window was in place: $measured")
            return
        }
        measuredOrigin = measured
    }

    /** Where a window's top-left corner may go, in window coordinates. */
    fun windowArea(): PixelArea = OverlayPlacement.windowArea(geometry.safe, origin)

    /** The centre on screen of a window at ([x], [y]) of this size. */
    fun centreOnScreen(x: Int, y: Int, width: Int, height: Int): PixelPoint =
        OverlayPlacement.centreOnScreen(x, y, width, height, origin)

    /** The docking config, while docking applies: it may be turned off in landscape. */
    fun activeDock(): OverlayDockConfig? {
        val dock = OverlaySdk.positionConfig.docking ?: return null
        val landscape = geometry.screen.width > geometry.screen.height
        return dock.takeIf { it.inLandscape || !landscape }
    }

    /**
     * Where a window of this size that is not being dragged may be, given that it is asked to be at ([x], [y]):
     * docked to the nearer side edge when docking applies, otherwise kept on screen as the position config says.
     */
    fun resting(x: Int, y: Int, width: Int, height: Int): PixelPosition {
        val config = OverlaySdk.positionConfig
        val dock = activeDock()
            ?: return OverlayPlacement.constrain(x, y, width, height, windowArea(), config.keepOnScreen, minGrabbable)
        return OverlayPlacement.dock(
            x, y, width, height, windowArea(),
            peek = dock.peek?.value?.takeIf { it.isFinite() }?.let { geometry.px(it) },
            margin = dock.margin.value.takeIf { it.isFinite() }?.let { geometry.px(it) } ?: 0,
            keepOnScreen = config.keepOnScreen,
            minVisible = minGrabbable,
        )
    }

    /** Where a dragged window at ([x], [y]) may be: past an edge, but never out of reach. */
    fun grabbable(x: Int, y: Int, width: Int, height: Int): PixelPosition =
        OverlayPlacement.keepGrabbable(x, y, width, height, windowArea(), minGrabbable)

    /**
     * The position saved for [id] with OverlayPositionConfig.rememberPositions, mapped to the current screen if it
     * was saved on a screen of another size or rotation; null when there is none or remembering is off.
     */
    fun remembered(id: String, width: Int, height: Int): PixelPosition? {
        if (!OverlaySdk.positionConfig.rememberPositions) return null
        val saved = store.load(id) ?: return null
        val area = windowArea()
        if (saved.area == area) return saved.position
        return OverlayPlacement.proportional(saved.position.x, saved.position.y, width, height, saved.area, area)
    }

    /** Saves where [window] rests, when OverlayPositionConfig.rememberPositions is on and the place is new. */
    fun save(window: OverlayWindow) {
        if (!OverlaySdk.positionConfig.rememberPositions) return
        val saved = SavedPosition(window.position, windowArea())
        if (saved == window.lastSaved) return
        window.lastSaved = saved
        store.save(window.id, saved)
    }
}
