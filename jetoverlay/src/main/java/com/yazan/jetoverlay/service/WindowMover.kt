package com.yazan.jetoverlay.service

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.OverlayDefaults
import com.yazan.jetoverlay.internal.PixelPosition
import com.yazan.jetoverlay.internal.PositionClamp
import kotlin.math.roundToInt

/** A direction to move an overlay in, for the accessibility actions. */
internal enum class Nudge { LEFT, RIGHT, UP, DOWN }

/**
 * Moves overlay windows, at once or sliding, and reports where they go: Moved events (throttled while a window
 * moves, every change at rest), and the resting place saved for OverlayPositionConfig.rememberPositions.
 *
 * [isLive] tells whether a window is still on screen and owned by a running service; nothing is done to one that is
 * not, so a slide that outlives its window stops.
 */
internal class WindowMover(
    private val windowManager: () -> WindowManager,
    private val positions: OverlayPositions,
    private val isLive: (OverlayWindow) -> Boolean,
) {

    /** Moves [window] to [position] at once. */
    fun moveTo(window: OverlayWindow, position: PixelPosition) {
        if (position == window.position) return
        window.params.x = position.x
        window.params.y = position.y
        if (window.view.isAttachedToWindow) applyLayout(window, "move")
        // While dragged or sliding, report at most every MOVED_THROTTLE_MS; at rest, every change.
        report(window, force = !window.isMoving)
    }

    /** Puts [window] at [position] and applies its params even if only its size changed, then reports it. */
    fun place(window: OverlayWindow, position: PixelPosition) {
        window.params.x = position.x
        window.params.y = position.y
        applyLayout(window, "place after a display change")
        report(window, force = true)
    }

    /** Moves a window that is at rest back to where the position config allows, without animation. */
    fun keepInPlace(window: OverlayWindow) {
        if (window.isMoving || !isLive(window)) return
        val (width, height) = window.size()
        moveTo(window, positions.resting(window.params.x, window.params.y, width, height))
    }

    /**
     * After a drop that did not dismiss: a docked window slides to its edge; with keepOnScreen, a window left partly
     * off screen slides back in.
     */
    fun settleAfterDrop(window: OverlayWindow) {
        if (!isLive(window)) return
        val (width, height) = window.size()
        val dock = positions.activeDock()
        val target = when {
            dock != null -> positions.resting(window.params.x, window.params.y, width, height)
            OverlaySdk.positionConfig.keepOnScreen ->
                PositionClamp.clamp(window.params.x, window.params.y, width, height, positions.windowArea())
            else -> window.position
        }
        if (target == window.position) report(window, force = true)
        else slideTo(window, target, overshoot = dock?.overshoot == true)
    }

    /**
     * Moves [window] one step in [direction], as the position config allows; with docking, left and right move it to
     * that edge. Returns whether it moves.
     */
    fun nudge(window: OverlayWindow, direction: Nudge): Boolean {
        if (!isLive(window) || window.dragged) return false
        val (width, height) = window.size()
        val area = positions.windowArea()
        val step = (OverlayDefaults.NUDGE_STEP.value * positions.geometry.density).roundToInt()
        val docked = positions.activeDock() != null
        val x = window.params.x
        val y = window.params.y
        val (wantedX, wantedY) = when (direction) {
            Nudge.LEFT -> (if (docked) area.left - width else x - step) to y
            Nudge.RIGHT -> (if (docked) area.right else x + step) to y
            Nudge.UP -> x to y - step
            Nudge.DOWN -> x to y + step
        }
        window.slide?.cancel()
        val target = positions.resting(wantedX, wantedY, width, height)
        if (target == window.position) return false
        slideTo(window, target)
        return true
    }

    /**
     * Slides [window] to [target], reporting where it comes to rest. With [overshoot] it slides a little past the
     * target and settles back, as when docking. The slide stops when the window is removed or the service stops.
     */
    fun slideTo(window: OverlayWindow, target: PixelPosition, overshoot: Boolean = false) {
        window.slide?.cancel()
        if (target == window.position) return
        val fromX = window.params.x
        val fromY = window.params.y
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            if (overshoot) {
                duration = OverlayDefaults.DOCK_DURATION_MS
                interpolator = OvershootInterpolator(OverlayDefaults.DOCK_OVERSHOOT_TENSION)
            } else {
                duration = OverlayDefaults.SNAP_BACK_DURATION_MS
                interpolator = DecelerateInterpolator()
            }
            addUpdateListener { animation ->
                if (!isLive(window)) {
                    animation.cancel()
                    return@addUpdateListener
                }
                val t = animation.animatedValue as Float
                moveTo(
                    window,
                    PixelPosition(
                        x = fromX + ((target.x - fromX) * t).roundToInt(),
                        y = fromY + ((target.y - fromY) * t).roundToInt(),
                    )
                )
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (window.slide === animation) window.slide = null
                    report(window, force = true)
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (window.slide === animation) window.slide = null
                }
            })
        }
        window.slide = animator
        animator.start()
    }

    /**
     * Sends [com.yazan.jetoverlay.api.OverlayEvent.Moved] if the window is somewhere new since the last report, and
     * saves where it rests for OverlayPositionConfig.rememberPositions.
     */
    fun report(window: OverlayWindow, force: Boolean) {
        if (!isLive(window)) return
        val position = window.position
        // Saved even when this place was already reported: a drag often reports its last place while still moving.
        if (force && !window.isMoving) positions.save(window)
        if (position == window.lastReported) return
        val now = SystemClock.uptimeMillis()
        if (!force && now - window.lastReportedAt < MOVED_THROTTLE_MS) return
        window.lastReported = position
        window.lastReportedAt = now
        OverlaySdk.onMoved(window.id, position.x, position.y)
    }

    private fun applyLayout(window: OverlayWindow, what: String) {
        try {
            windowManager().updateViewLayout(window.view, window.params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not $what the window for overlay '${window.id}'", e)
        }
    }

    private companion object {
        /** Moved events while an overlay is dragged or sliding: at most one per this many milliseconds. */
        const val MOVED_THROTTLE_MS = 100L
    }
}
