package com.yazan.jetoverlay.service

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.yazan.jetoverlay.R
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.DismissProximity
import com.yazan.jetoverlay.internal.DragTracker

/**
 * What a user can do to an overlay window: drag it, and drop it on the dismiss target to dismiss it; and the
 * accessibility actions that do the same without dragging.
 */
internal class OverlayGestures(
    private val positions: OverlayPositions,
    private val mover: WindowMover,
    private val target: DismissTarget,
    private val isLive: (OverlayWindow) -> Boolean,
) {

    /**
     * The drag for [window]. The window is excluded from the system's edge gestures (Android 10+), so an overlay at
     * or past an edge, such as a docked one, can be grabbed instead of starting a back swipe.
     */
    fun dragModifier(window: OverlayWindow): Modifier = Modifier.systemGestureExclusion().pointerInput(Unit) {
        val view = window.view
        var drag: DragTracker? = null
        detectDragGestures(
            onDragStart = {
                val wasMoving = window.isMoving
                window.slide?.cancel()
                // A window at rest is exactly where its params say, so this is a good moment to measure.
                if (!wasMoving) positions.measureOrigin(window)
                window.reanchor = false
                drag = DragTracker(window.params.x, window.params.y, view.downRawX, view.downRawY)
                window.dragged = true
                target.setShown(true)
                view.overlayHaptic(HapticMoment.DRAG_START)
            },
            onDragEnd = {
                drag = null
                window.dragged = false
                target.setShown(false)
                if (target.isOver) {
                    view.overlayHaptic(HapticMoment.DISMISSED)
                    OverlaySdk.dismissByUser(window.id)
                } else {
                    window.resetEffects()
                    view.overlayHaptic(HapticMoment.DROPPED)
                    mover.settleAfterDrop(window)
                }
                target.setProximity(DismissProximity.NONE)
            },
            onDragCancel = {
                drag = null
                window.dragged = false
                target.setShown(false)
                window.resetEffects()
                target.setProximity(DismissProximity.NONE)
                mover.settleAfterDrop(window)
            },
        ) { change, _ ->
            change.consume()
            if (window.reanchor) {
                // The screen changed under the finger: continue from the window's new place.
                window.reanchor = false
                drag = DragTracker(window.params.x, window.params.y, view.lastRawX, view.lastRawY)
            }
            val wanted = drag?.positionFor(view.lastRawX, view.lastRawY) ?: return@detectDragGestures
            val (width, height) = window.size()
            // While the finger is down the window may hang over an edge, but never out of reach.
            val position = positions.grabbable(wanted.x, wanted.y, width, height)
            mover.moveTo(window, target.pull(position, width, height))

            val effects = target.feedback(window.params.x, window.params.y, width, height)
            if (effects.proximity != target.proximity) {
                if (effects.isOver) view.overlayHaptic(HapticMoment.OVER_TARGET)
                else if (target.isOver) view.overlayHaptic(HapticMoment.LEFT_TARGET)
                target.setProximity(effects.proximity)
            }
            window.scale = effects.scale
            window.alpha = effects.alpha
        }
    }

    /** A drag of [window] that will never end, because the window is going away: puts the target away. */
    fun abandonDrag(window: OverlayWindow) {
        if (!window.dragged) return
        window.dragged = false
        target.setProximity(DismissProximity.NONE)
        target.setShown(false)
    }

    /**
     * The accessibility actions for [window]: "Dismiss" when the user could dismiss it by dragging it to the target,
     * and a move in each direction when it can be dragged.
     */
    @Composable
    fun accessibilityActions(window: OverlayWindow, dragEnabled: Boolean): List<CustomAccessibilityAction> {
        if (!dragEnabled) return emptyList()
        val dismiss = stringResource(R.string.jetoverlay_action_dismiss)
        val labels = Nudge.entries.associateWith { stringResource(it.label) }
        return remember(window, dismiss, labels) {
            buildList {
                if (OverlaySdk.dismissConfig.deleteEnabled) {
                    add(CustomAccessibilityAction(dismiss) {
                        if (!isLive(window)) return@CustomAccessibilityAction false
                        window.view.overlayHaptic(HapticMoment.DISMISSED)
                        OverlaySdk.dismissByUser(window.id)
                        true
                    })
                }
                Nudge.entries.forEach { nudge ->
                    add(CustomAccessibilityAction(labels.getValue(nudge)) { mover.nudge(window, nudge) })
                }
            }
        }
    }

    @get:StringRes
    private val Nudge.label: Int
        get() = when (this) {
            Nudge.LEFT -> R.string.jetoverlay_action_move_left
            Nudge.RIGHT -> R.string.jetoverlay_action_move_right
            Nudge.UP -> R.string.jetoverlay_action_move_up
            Nudge.DOWN -> R.string.jetoverlay_action_move_down
        }
}
