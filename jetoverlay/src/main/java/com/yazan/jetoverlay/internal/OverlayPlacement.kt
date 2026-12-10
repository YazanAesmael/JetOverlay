package com.yazan.jetoverlay.internal

import kotlin.math.max
import kotlin.math.roundToInt

/** A point in pixels, as floats (for centres). */
internal data class PixelPoint(val x: Float, val y: Float)

/**
 * The display as the overlay windows see it, in screen pixels.
 *
 * @property screen The whole display in its current rotation.
 * @property safe The part of [screen] not covered by the status bar, the navigation bar or a display cutout.
 * Overlays are kept inside it, so they never sit where a system bar or the gesture area would take the touch.
 * @property density Pixels per dp.
 */
internal data class ScreenGeometry(val screen: PixelArea, val safe: PixelArea, val density: Float) {
    fun px(dp: Float): Int = (dp * density).roundToInt()
}

/**
 * Pure maths for where overlay windows may go. Free of Android and Compose types so it can be unit tested on the JVM.
 *
 * Two coordinate spaces are involved:
 * - **Screen space**: pixels from the top-left corner of the display, as `View.getLocationOnScreen` reports them.
 * - **Window space**: the `x` and `y` of an overlay window's layout params. Android places window space's origin
 *   somewhere on screen (below the status bar on most phones), so `screen = window + origin`.
 */
internal object OverlayPlacement {

    /** The area, in window space, that corresponds to [safeArea] in screen space, for windows whose origin is [origin]. */
    fun windowArea(safeArea: PixelArea, origin: PixelPosition): PixelArea = PixelArea(
        left = safeArea.left - origin.x,
        top = safeArea.top - origin.y,
        right = safeArea.right - origin.x,
        bottom = safeArea.bottom - origin.y,
    )

    /**
     * Keeps at least [minVisible] pixels of the window (or all of it, if it is smaller) inside [area] on each axis,
     * so it can always be grabbed again. Used while dragging, when the window may hang over an edge.
     */
    fun keepGrabbable(x: Int, y: Int, width: Int, height: Int, area: PixelArea, minVisible: Int): PixelPosition =
        PixelPosition(
            x = keepGrabbableAxis(x, width, area.left, area.right, minVisible),
            y = keepGrabbableAxis(y, height, area.top, area.bottom, minVisible),
        )

    fun keepGrabbableAxis(position: Int, size: Int, areaStart: Int, areaEnd: Int, minVisible: Int): Int {
        val safeSize = size.coerceAtLeast(0)
        val safeEnd = areaEnd.coerceAtLeast(areaStart)
        val visible = minVisible.coerceAtLeast(0).coerceAtMost(safeSize).coerceAtMost(safeEnd - areaStart)
        val min = areaStart - (safeSize - visible)
        val max = safeEnd - visible
        // visible <= size and visible <= area, so min <= max.
        return position.coerceIn(min, max)
    }

    /**
     * Keeps a window where it can be used: fully inside [area] (or covering it, when the window is larger) when
     * [keepOnScreen] is true, otherwise at least [minVisible] pixels on screen on each axis.
     */
    fun constrain(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        area: PixelArea,
        keepOnScreen: Boolean,
        minVisible: Int,
    ): PixelPosition =
        if (keepOnScreen) PositionClamp.clamp(x, y, width, height, area)
        else keepGrabbable(x, y, width, height, area, minVisible)

    /**
     * Where a window goes when the area it lives in changes, for example after a rotation: it keeps the same
     * fraction of the distance it can travel on each axis, so a window docked to an edge stays docked to it and one
     * in the middle stays in the middle. The result is not clamped; pass it through [constrain].
     */
    fun proportional(x: Int, y: Int, width: Int, height: Int, from: PixelArea, to: PixelArea): PixelPosition =
        PixelPosition(
            x = proportionalAxis(x, width, from.left, from.width, to.left, to.width),
            y = proportionalAxis(y, height, from.top, from.height, to.top, to.height),
        )

    private fun proportionalAxis(position: Int, size: Int, fromStart: Int, fromSize: Int, toStart: Int, toSize: Int): Int {
        val safeSize = size.coerceAtLeast(0)
        val fromTravel = fromSize - safeSize
        val fraction = if (fromTravel > 0) ((position - fromStart).toFloat() / fromTravel).coerceIn(0f, 1f) else 0.5f
        return (toStart + fraction * (toSize - safeSize)).roundToInt()
    }

    /** The centre of a window at ([x], [y]) in window space, in screen space. */
    fun centreOnScreen(x: Int, y: Int, width: Int, height: Int, origin: PixelPosition): PixelPoint =
        PixelPoint(origin.x + x + width.coerceAtLeast(0) / 2f, origin.y + y + height.coerceAtLeast(0) / 2f)

    /**
     * Where the dismiss target's centre is expected before its window has been laid out: horizontally centred, its
     * bottom [bottomMargin] pixels above the bottom of the safe area.
     */
    fun estimatedTargetCentre(geometry: ScreenGeometry, bottomMargin: Int, targetSize: Int): PixelPoint =
        PixelPoint(
            x = geometry.screen.left + geometry.screen.width / 2f,
            y = geometry.safe.bottom - bottomMargin - targetSize / 2f,
        )

    /**
     * Where window space's origin is expected to lie on screen before a window has been measured: Android keeps
     * overlay windows clear of the system bars and the cutout by default, so the origin is the safe area's top-left
     * corner. The service replaces this with the measured origin as soon as a window is laid out.
     */
    fun estimatedOrigin(geometry: ScreenGeometry): PixelPosition = PixelPosition(geometry.safe.left, geometry.safe.top)

    /**
     * Whether a measured [origin] can be right: window space starts at the screen's top-left corner or, clear of the
     * system bars and the cutout, at the safe area's, never further in. A window measured before the system has
     * applied its last move reports its old place, which gives an origin outside this range.
     */
    fun isPlausibleOrigin(origin: PixelPosition, geometry: ScreenGeometry): Boolean =
        origin.x in geometry.screen.left..geometry.safe.left && origin.y in geometry.screen.top..geometry.safe.top

    /**
     * Where a window rests when docking is on: against the side edge of [area] nearer its centre. With [peek], all but
     * [peek] pixels of it hide past that edge ([peek] is raised to [minVisible], so it can always be grabbed again);
     * otherwise it is fully inside, [margin] pixels from the edge. Vertically the usual rules apply (see [constrain]).
     */
    fun dock(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        area: PixelArea,
        peek: Int?,
        margin: Int,
        keepOnScreen: Boolean,
        minVisible: Int,
    ): PixelPosition {
        val safeWidth = width.coerceAtLeast(0)
        val left = x + safeWidth / 2f < area.left + area.width / 2f
        val visible = peek?.coerceAtLeast(minVisible)
        val dockX = if (visible != null && visible < safeWidth) {
            if (left) area.left - (safeWidth - visible) else area.right - visible
        } else {
            val inset = margin.coerceAtLeast(0)
            if (left) area.left + inset else area.right - safeWidth - inset
        }
        return PixelPosition(dockX, constrain(x, y, width, height, area, keepOnScreen, minVisible).y)
    }

    /**
     * Pulls the [centre] of a dragged overlay toward the dismiss target's [target] centre when it is closer than
     * [radius]: by [strength] times how far inside the radius it is (0 at the edge, 1 at the centre). The pulled
     * distance always grows with the real distance, so the overlay never jumps. [strength] is clamped to 0 to 1.
     */
    fun magnet(centre: PixelPoint, target: PixelPoint, radius: Float, strength: Float): PixelPoint {
        val pull = strength.coerceIn(0f, 1f)
        if (!(radius > 0f) || pull == 0f) return centre
        val dx = target.x - centre.x
        val dy = target.y - centre.y
        val distance = kotlin.math.hypot(dx, dy)
        if (!(distance < radius)) return centre
        val factor = pull * (1f - distance / radius)
        return PixelPoint(centre.x + dx * factor, centre.y + dy * factor)
    }

    /**
     * The drag-to-dismiss geometry in pixels for radii given in dp. A feedback radius below the catch radius is
     * raised to it. A radius that is not a finite number (such as `Dp.Unspecified`) falls back to the default.
     */
    fun dismissGeometry(catchRadiusDp: Float, feedbackRadiusDp: Float, density: Float): DismissGeometry {
        val catchDp = catchRadiusDp.takeIf { it.isFinite() } ?: OverlayDefaults.CATCH_RADIUS.value
        val feedbackDp = feedbackRadiusDp.takeIf { it.isFinite() } ?: OverlayDefaults.FEEDBACK_RADIUS.value
        val catch = (catchDp * density).coerceAtLeast(0f)
        val feedback = max(catch, feedbackDp * density)
        return DismissGeometry(catchRadius = catch, pullRadius = feedback)
    }
}
