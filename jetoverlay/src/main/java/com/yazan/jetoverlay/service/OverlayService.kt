package com.yazan.jetoverlay.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.view.doOnPreDraw
import com.yazan.jetoverlay.R
import com.yazan.jetoverlay.api.OverlayRotationBehavior
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.DismissFeedback
import com.yazan.jetoverlay.internal.DismissGeometry
import com.yazan.jetoverlay.internal.DismissTargetView
import com.yazan.jetoverlay.internal.DragTracker
import com.yazan.jetoverlay.internal.InlineContent
import com.yazan.jetoverlay.internal.OverlayDefaults
import com.yazan.jetoverlay.internal.OverlayDisplay
import com.yazan.jetoverlay.api.OverlayFailureReason
import com.yazan.jetoverlay.api.OverlayPosition
import com.yazan.jetoverlay.internal.OverlayPlacement
import com.yazan.jetoverlay.internal.OverlayRegistry
import com.yazan.jetoverlay.internal.OverlayViewWrapper
import com.yazan.jetoverlay.internal.OverlayWindowController
import com.yazan.jetoverlay.internal.PixelArea
import com.yazan.jetoverlay.internal.PixelPoint
import com.yazan.jetoverlay.internal.PixelPosition
import com.yazan.jetoverlay.internal.PositionClamp
import com.yazan.jetoverlay.internal.ScreenGeometry
import com.yazan.jetoverlay.internal.WindowSizing
import com.yazan.jetoverlay.internal.checkMainThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * The foreground service that owns the overlay windows.
 *
 * [OverlaySdk.show] starts it. It adds, updates and removes windows to match [OverlaySdk.activeOverlays] and stops
 * itself, removing its notification, as soon as no overlay is left. The notification's Stop action hides every
 * overlay. Overlays cannot outlive the app's process, so the service is not restarted after the process dies.
 *
 * Geometry: every comparison between an overlay and the dismiss target happens in screen pixels. The target's
 * position is read from its own window, and window coordinates are turned into screen coordinates with the origin
 * measured from a laid-out overlay window, so what the user sees and what counts as a drop always agree. Overlays
 * are kept inside the display's safe area (see [com.yazan.jetoverlay.api.OverlayPositionConfig]).
 */
public class OverlayService : Service() {

    private val display by lazy { OverlayDisplay(this) }
    private val windowManager: WindowManager get() = display.windowManager
    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windows = LinkedHashMap<String, OverlayWindow>()

    /** The newest start request. A stop is only accepted for it, so a start that is still queued is never lost. */
    private var lastStartId = 0
    private var inForeground = false
    private var observing = false
    private var stopped = false
    private var stopCheckPosted = false
    private var displayChangePosted = false

    // The single "Trash Can" view shared by all overlays
    private var dismissView: DismissTargetView? = null
    private var dismissParams: WindowManager.LayoutParams? = null

    // Track whether the "Trash Can" is currently in a "Hovered" state
    private var isDismissHovering = false

    /** The overlay being dragged, if any. */
    private var draggingId: String? = null

    /** The display as overlay windows see it; refreshed when it rotates or changes size or density. */
    private lateinit var geometry: ScreenGeometry

    /** Where window coordinate (0, 0) is on screen, measured from a laid-out overlay window; null until measured. */
    private var measuredOrigin: PixelPosition? = null

    private lateinit var dismissGeometry: DismissGeometry

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        OverlaySdk.serviceRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        checkMainThread()
        lastStartId = startId
        if (stopped) return START_NOT_STICKY

        if (intent?.action == ACTION_STOP) {
            // Sent with startService (the notification's Stop action), so no startForeground is owed for it.
            OverlaySdk.hideAllOnStop()
            stopAndTearDown()
            return START_NOT_STICKY
        }

        // Every start request has to be answered with startForeground, or Android stops the app.
        if (!enterForeground()) return START_NOT_STICKY

        if (!observing) {
            observing = true
            refreshGeometry()
            display.startListening(mainHandler) { scheduleDisplayChange() }
            OverlaySdk.windowController = controller
            setupDismissView()
            observeOverlays()
        }
        // Started with nothing to show, for example re-created after the process died: stop again.
        if (isIdle()) scheduleStopCheck()
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Density and size changes arrive here; rotations also arrive through the display listener.
        if (observing && !stopped) scheduleDisplayChange()
    }

    // ---------------------------------------------------------------------------------------------------------
    // Geometry
    // ---------------------------------------------------------------------------------------------------------

    private fun refreshGeometry() {
        geometry = display.geometry()
        val config = OverlaySdk.dismissConfig
        dismissGeometry = OverlayPlacement.dismissGeometry(config.catchRadius.value, config.feedbackRadius.value, geometry.density)
    }

    private val origin: PixelPosition get() = measuredOrigin ?: OverlayPlacement.estimatedOrigin(geometry)

    /** Where a window's top-left corner may go, in window coordinates. */
    private fun windowArea(): PixelArea = OverlayPlacement.windowArea(geometry.safe, origin)

    private val minGrabbable: Int get() = geometry.px(OverlayDefaults.MIN_GRABBABLE.value)

    /** Measures where window coordinate (0, 0) is on screen, from a window that is not moving. */
    private fun measureOrigin(window: OverlayWindow) {
        if (window.isMoving || !window.view.isAttachedToWindow || window.view.width == 0) return
        val location = IntArray(2)
        window.view.getLocationOnScreen(location)
        measuredOrigin = PixelPosition(location[0] - window.params.x, location[1] - window.params.y)
    }

    /** The size the window has, or will have when it is laid out, in pixels. */
    private fun sizeOf(window: OverlayWindow): Pair<Int, Int> {
        val width = window.view.width.takeIf { it > 0 } ?: window.params.width.coerceAtLeast(0)
        val height = window.view.height.takeIf { it > 0 } ?: window.params.height.coerceAtLeast(0)
        return width to height
    }

    /** Moves a window that is at rest back to where the position config allows, without animation. */
    private fun keepInPlace(window: OverlayWindow) {
        if (window.isMoving || stopped) return
        val (width, height) = sizeOf(window)
        val target = OverlayPlacement.constrain(
            window.params.x, window.params.y, width, height, windowArea(),
            OverlaySdk.positionConfig.keepOnScreen, minGrabbable,
        )
        moveTo(window, target)
    }

    private fun moveTo(window: OverlayWindow, position: PixelPosition) {
        if (position.x == window.params.x && position.y == window.params.y) return
        window.params.x = position.x
        window.params.y = position.y
        if (window.view.isAttachedToWindow) {
            try {
                windowManager.updateViewLayout(window.view, window.params)
            } catch (e: Exception) {
                OverlaySdk.logger.warn("Could not move the window for overlay '${window.id}'", e)
            }
        }
        // While dragged or sliding, report at most every MOVED_THROTTLE_MS; at rest, every change.
        reportMove(window, force = !window.isMoving)
    }

    /** Sends [com.yazan.jetoverlay.api.OverlayEvent.Moved] if the window is somewhere new since the last report. */
    private fun reportMove(window: OverlayWindow, force: Boolean) {
        if (windows[window.id] !== window) return
        val position = PixelPosition(window.params.x, window.params.y)
        if (position == window.lastReported) return
        val now = SystemClock.uptimeMillis()
        if (!force && now - window.lastReportedAt < MOVED_THROTTLE_MS) return
        window.lastReported = position
        window.lastReportedAt = now
        OverlaySdk.onMoved(window.id, position.x, position.y)
    }

    /** [OverlaySdk.moveTo] and [OverlaySdk.getPosition], for windows of this service. */
    private val controller = object : OverlayWindowController {
        override fun moveTo(id: String, x: Int, y: Int, animated: Boolean): Boolean {
            val window = windows[id] ?: return false
            if (stopped) return false
            window.snapBack?.cancel()
            val (width, height) = sizeOf(window)
            val target = OverlayPlacement.constrain(
                x, y, width, height, windowArea(), OverlaySdk.positionConfig.keepOnScreen, minGrabbable,
            )
            // A finger that is down keeps dragging from the window's new place.
            if (draggingId == id) window.reanchor = true
            if (animated) animateTo(window, target) else moveTo(window, target)
            return true
        }

        override fun position(id: String): OverlayPosition? =
            windows[id]?.let { OverlayPosition(it.params.x, it.params.y) }
    }

    private fun scheduleDisplayChange() {
        if (displayChangePosted || stopped) return
        displayChangePosted = true
        mainHandler.post {
            displayChangePosted = false
            onDisplayChanged()
        }
    }

    /**
     * The display rotated or changed size or density: move every overlay to its place in the new screen, resize
     * windows that have a fixed size in dp, and move the dismiss target.
     */
    private fun onDisplayChanged() {
        if (stopped) return
        val oldArea = windowArea()
        val oldDensity = geometry.density
        val newGeometry = display.geometry()
        if (newGeometry == geometry) return
        geometry = newGeometry
        refreshGeometry()
        // The origin moves with the system bars; estimate it until a window has been laid out again.
        measuredOrigin = null
        val newArea = windowArea()
        val config = OverlaySdk.positionConfig

        windows.values.forEach { window ->
            window.snapBack?.cancel()
            // A finger that is down keeps dragging from where the window is now, not from where it was.
            window.reanchor = true
            if (geometry.density != oldDensity) {
                window.params.width = WindowSizing.dimension(window.entry.config.width, geometry.density)
                window.params.height = WindowSizing.dimension(window.entry.config.height, geometry.density)
            }
            val (width, height) = sizeOf(window)
            val wanted = when (config.onRotation) {
                OverlayRotationBehavior.KEEP_RELATIVE_POSITION ->
                    OverlayPlacement.proportional(window.params.x, window.params.y, width, height, oldArea, newArea)
                OverlayRotationBehavior.RESET_TO_INITIAL ->
                    PixelPosition(window.entry.config.initialX, window.entry.config.initialY)
            }
            val target = OverlayPlacement.constrain(wanted.x, wanted.y, width, height, newArea, config.keepOnScreen, minGrabbable)
            window.params.x = target.x
            window.params.y = target.y
            try {
                windowManager.updateViewLayout(window.view, window.params)
            } catch (e: Exception) {
                OverlaySdk.logger.warn("Could not move the window for overlay '${window.id}' after a display change", e)
            }
            reportMove(window, force = true)
        }
        updateDismissTargetPosition()

        // Once the windows are laid out in the new orientation, measure the real origin and correct the estimate.
        windows.values.firstOrNull { !it.isMoving }?.view?.doOnPreDraw {
            windows.values.firstOrNull { !it.isMoving }?.let { measureOrigin(it) }
            windows.values.forEach { keepInPlace(it) }
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Dismiss target
    // ---------------------------------------------------------------------------------------------------------

    private fun setupDismissView() {
        // The target is only ever shown while dragging.
        if (!OverlaySdk.dismissConfig.deleteEnabled || !OverlaySdk.dismissConfig.dragEnabled) return

        // INVISIBLE rather than GONE: the window keeps its size and place, so its position on screen is known
        // before the first drag. While hidden it is also not touchable, so it never takes a touch meant for the
        // app below (see setDismissTargetShown).
        val view = DismissTargetView(display.context).apply { visibility = View.INVISIBLE }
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
            y = geometry.px(OverlaySdk.dismissConfig.bottomMargin.value)
        }

        try {
            windowManager.addView(view, params)
            view.resume()
            dismissView = view
            dismissParams = params
        } catch (e: Exception) {
            view.destroy()
            OverlaySdk.logger.warn("Could not add the dismiss target window", e)
        }
    }

    private fun updateDismissTargetPosition() {
        val view = dismissView ?: return
        val params = dismissParams ?: return
        val margin = geometry.px(OverlaySdk.dismissConfig.bottomMargin.value)
        if (params.y == margin) return
        params.y = margin
        try {
            windowManager.updateViewLayout(view, params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not move the dismiss target window", e)
        }
    }

    /** The dismiss target's centre on screen: measured from its window, or estimated before it is laid out. */
    private fun dismissTargetCentre(): PixelPoint {
        val view = dismissView
        if (view != null && view.isAttachedToWindow && view.width > 0 && view.height > 0) {
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            return PixelPoint(location[0] + view.width / 2f, location[1] + view.height / 2f)
        }
        val config = OverlaySdk.dismissConfig
        return OverlayPlacement.estimatedTargetCentre(
            geometry,
            bottomMargin = geometry.px(config.bottomMargin.value),
            targetSize = geometry.px(config.size.value),
        )
    }

    /**
     * Shows or hides the dismiss target. A hidden target is also made not touchable. The flag is cleared while it
     * is shown, because Android 12+ draws an overlay window that lets touches through at no more than 80 % opacity,
     * and the target should look exactly as configured. The drag's own touches belong to the overlay window, so the
     * shown target does not interrupt them.
     */
    private fun setDismissTargetShown(shown: Boolean) {
        val view = dismissView ?: return
        val params = dismissParams ?: return
        view.visibility = if (shown) View.VISIBLE else View.INVISIBLE
        val flags = if (shown) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (flags == params.flags) return
        params.flags = flags
        try {
            windowManager.updateViewLayout(view, params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not update the dismiss target window", e)
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Overlays
    // ---------------------------------------------------------------------------------------------------------

    private fun observeOverlays() {
        OverlaySdk.activeOverlays.onEach { overlayMap ->
            synchronizeViews(overlayMap)
        }.launchIn(serviceScope)
    }

    private fun synchronizeViews(requestedOverlays: Map<String, OverlaySdk.ActiveOverlay>) {
        checkMainThread()
        if (stopped) return
        val diff = OverlayRegistry.diff(windows.mapValues { it.value.entry }, requestedOverlays)
        diff.removed.forEach { removeOverlay(it) }
        diff.updated.forEach { (id, overlayData) -> updateOverlay(id, overlayData) }
        diff.added.forEach { (id, overlayData) -> addOverlay(id, overlayData) }

        // Decide about stopping only once the whole change is applied and the current main-thread work is done,
        // so that hide(a) followed by show(b) never stops the service under b.
        if (isIdle()) scheduleStopCheck()
    }

    private fun addOverlay(id: String, data: OverlaySdk.ActiveOverlay) {
        if (windows.containsKey(id)) return
        if (!OverlaySdk.platform.canDrawOverlays(this)) {
            OverlaySdk.reportFailure(id, data, OverlayFailureReason.PERMISSION_MISSING)
            return
        }

        val viewWrapper = OverlayViewWrapper(display.context)
        val density = geometry.density

        val params = WindowManager.LayoutParams(
            WindowSizing.dimension(data.config.width, density),
            WindowSizing.dimension(data.config.height, density),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Not focusable, so the app below keeps the keyboard; not touch-modal, so touches outside the overlay
            // reach the app below; no layout limits, so the window can hang over an edge while it is dragged.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val window = OverlayWindow(id, viewWrapper, params, data)
        // Place it where the position config allows. A window that sizes itself to its content has no size yet;
        // it is checked again once it is laid out.
        val (width, height) = sizeOf(window)
        val wanted = OverlaySdk.pendingPositions.remove(id) ?: OverlayPosition(data.config.initialX, data.config.initialY)
        val start = OverlayPlacement.constrain(
            wanted.x, wanted.y, width, height, windowArea(),
            OverlaySdk.positionConfig.keepOnScreen, minGrabbable,
        )
        params.x = start.x
        params.y = start.y
        window.lastReported = start

        val contentFactory = OverlaySdk.contentFactoryOrNull()
        val dragEnabled = OverlaySdk.dismissConfig.dragEnabled

        viewWrapper.setContent {
            // State for the "Swallowing" animation
            var scale by remember { mutableFloatStateOf(1f) }
            var alpha by remember { mutableFloatStateOf(1f) }

            // Without dragging, the content gets every touch untouched.
            val dragModifier = if (!dragEnabled) Modifier else Modifier.pointerInput(Unit) {
                var drag: DragTracker? = null
                detectDragGestures(
                    onDragStart = {
                        val wasMoving = window.isMoving
                        window.snapBack?.cancel()
                        // A window at rest is exactly where its params say, so this is a good moment to measure.
                        if (!wasMoving) measureOrigin(window)
                        window.reanchor = false
                        drag = DragTracker(params.x, params.y, viewWrapper.downRawX, viewWrapper.downRawY)
                        draggingId = id
                        setDismissTargetShown(true)
                    },
                    onDragEnd = {
                        drag = null
                        draggingId = null
                        setDismissTargetShown(false)

                        if (isDismissHovering) {
                            OverlaySdk.dismissByUser(id)
                        } else {
                            // Reset animation if not dismissed
                            scale = 1f
                            alpha = 1f
                            settleAfterDrop(window)
                        }

                        isDismissHovering = false
                        dismissView?.setHovering(false)
                    },
                    onDragCancel = {
                        drag = null
                        draggingId = null
                        setDismissTargetShown(false)
                        scale = 1f
                        alpha = 1f
                        isDismissHovering = false
                        dismissView?.setHovering(false)
                        settleAfterDrop(window)
                    }
                ) { change, _ ->
                    change.consume()
                    if (window.reanchor) {
                        // The screen changed under the finger: continue from the window's new place.
                        window.reanchor = false
                        drag = DragTracker(params.x, params.y, viewWrapper.lastRawX, viewWrapper.lastRawY)
                    }
                    val wanted = drag?.positionFor(viewWrapper.lastRawX, viewWrapper.lastRawY) ?: return@detectDragGestures
                    val (width, height) = sizeOf(window)
                    // While the finger is down the window may hang over an edge, but never out of reach.
                    val position = OverlayPlacement.keepGrabbable(wanted.x, wanted.y, width, height, windowArea(), minGrabbable)
                    moveTo(window, position)

                    // Check collision and update the "Swallow" effects
                    val effects = checkDismissCollision(params.x, params.y, width, height)
                    scale = effects.scale
                    alpha = effects.alpha
                }
            }

            Box(
                modifier = dragModifier
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
            ) {
                // Read from state, so showing the id again or update() recomposes with the new payload.
                when (val payload = window.entry.payload) {
                    is InlineContent -> payload.content()
                    else -> checkNotNull(contentFactory) { "No content factory for overlay '$id'" }.Content(
                        modifier = Modifier, // Drag is handled by the parent Box
                        id = id,
                        payload = payload
                    )
                }
            }
        }

        // When the window is first laid out, and whenever its size changes (new payload, new size), measure the
        // origin and make sure it is still where the position config allows.
        viewWrapper.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val resized = right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop
            // Moving a window from inside its own layout pass is not reliably applied; do it right after.
            if (resized) mainHandler.post {
                if (windows[id] === window) {
                    measureOrigin(window)
                    keepInPlace(window)
                }
            }
        }

        try {
            windowManager.addView(viewWrapper, params)
            viewWrapper.resume()
            windows[id] = window
            OverlaySdk.onShown(id)
        } catch (e: Exception) {
            viewWrapper.destroy()
            OverlaySdk.reportFailure(id, data, OverlayFailureReason.forWindowAdd(e), e)
        }
    }

    /**
     * After a drop that did not dismiss: with keepOnScreen, a window left partly off screen slides back in.
     */
    private fun settleAfterDrop(window: OverlayWindow) {
        if (stopped || windows[window.id] !== window) return
        if (!OverlaySdk.positionConfig.keepOnScreen) {
            reportMove(window, force = true)
            return
        }
        val (width, height) = sizeOf(window)
        val target = PositionClamp.clamp(window.params.x, window.params.y, width, height, windowArea())
        if (target.x == window.params.x && target.y == window.params.y) {
            reportMove(window, force = true)
            return
        }
        animateTo(window, target)
    }

    /** Slides [window] to [target], reporting where it comes to rest. */
    private fun animateTo(window: OverlayWindow, target: PixelPosition) {
        window.snapBack?.cancel()
        if (target.x == window.params.x && target.y == window.params.y) return
        val fromX = window.params.x
        val fromY = window.params.y
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = OverlayDefaults.SNAP_BACK_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                if (windows[window.id] !== window) return@addUpdateListener
                val t = animation.animatedValue as Float
                moveTo(
                    window,
                    PixelPosition(
                        x = fromX + Math.round((target.x - fromX) * t),
                        y = fromY + Math.round((target.y - fromY) * t),
                    )
                )
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (window.snapBack === animation) window.snapBack = null
                    reportMove(window, force = true)
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    if (window.snapBack === animation) window.snapBack = null
                }
            })
        }
        window.snapBack = animator
        animator.start()
    }

    /**
     * Shows the new state of an overlay that is already on screen: the content recomposes with the new payload and
     * the window takes a new size. The window keeps its position; initialX and initialY only place a new window.
     */
    private fun updateOverlay(id: String, data: OverlaySdk.ActiveOverlay) {
        val window = windows[id] ?: return
        val previous = window.entry.config
        window.entry = data
        if (previous.width == data.config.width && previous.height == data.config.height) return

        val density = geometry.density
        window.params.width = WindowSizing.dimension(data.config.width, density)
        window.params.height = WindowSizing.dimension(data.config.height, density)
        try {
            windowManager.updateViewLayout(window.view, window.params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not resize the window for overlay '$id'", e)
        }
        // The layout listener keeps the resized window on screen once its new size is known.
    }

    /**
     * Checks the distance between the dragged overlay's centre and the dismiss target's centre, both on screen,
     * updates the target's hover state, and returns the "Swallow" effects (scale and alpha) for the overlay.
     */
    private fun checkDismissCollision(x: Int, y: Int, w: Int, h: Int): DismissFeedback {
        val target = dismissView ?: return DismissFeedback.None

        val overlayCentre = OverlayPlacement.centreOnScreen(x, y, w, h, origin)
        val targetCentre = dismissTargetCentre()

        val feedback = dismissGeometry.evaluate(
            overlayCenterX = overlayCentre.x,
            overlayCenterY = overlayCentre.y,
            targetCenterX = targetCentre.x,
            targetCenterY = targetCentre.y
        )

        // Trigger or reset the Trash Can animation
        if (feedback.isOver != isDismissHovering) {
            isDismissHovering = feedback.isOver
            target.setHovering(feedback.isOver)
        }

        return feedback
    }

    private fun removeOverlay(id: String) {
        checkMainThread()
        val window = windows.remove(id) ?: return
        window.snapBack?.cancel()
        if (draggingId == id) {
            // Hidden while being dragged: the drag will never end, so put the dismiss target away now.
            draggingId = null
            isDismissHovering = false
            dismissView?.setHovering(false)
            setDismissTargetShown(false)
        }
        // Detach synchronously so the composition is disposed before the lifecycle and ViewModels are torn down.
        removeWindow(window.view, "overlay '$id'")
        window.view.destroy()
    }

    private fun removeWindow(view: OverlayViewWrapper, what: String) {
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not remove the window for $what", e)
        }
    }

    private fun removeAllWindows() {
        windows.keys.toList().forEach { removeOverlay(it) }
        dismissView?.let {
            removeWindow(it, "the dismiss target")
            it.destroy()
        }
        dismissView = null
        dismissParams = null
    }

    private fun isIdle(): Boolean = windows.isEmpty() && OverlaySdk.activeOverlays.value.isEmpty()

    private fun scheduleStopCheck() {
        if (stopCheckPosted || stopped) return
        stopCheckPosted = true
        mainHandler.post {
            stopCheckPosted = false
            stopIfIdle()
        }
    }

    private fun stopIfIdle() {
        if (stopped || !isIdle()) return
        // Tell show() the service is going away before looking one last time: a show() racing with this stop
        // either sees the flag and starts a new service, or its overlay is seen here and the service stays.
        OverlaySdk.serviceRunning = false
        if (!isIdle()) {
            OverlaySdk.serviceRunning = true
            return
        }
        stopAndTearDown()
    }

    private fun stopAndTearDown() {
        OverlaySdk.serviceRunning = false
        if (stopSelfResult(lastStartId)) {
            stopped = true
            tearDown()
        } else {
            // A newer start request is already queued; onStartCommand handles it.
            OverlaySdk.serviceRunning = true
        }
    }

    private fun tearDown() {
        if (OverlaySdk.windowController === controller) OverlaySdk.windowController = null
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        if (observing) display.stopListening()
        removeAllWindows()
    }

    override fun onDestroy() {
        checkMainThread()
        val stoppedFromOutside = !stopped
        stopped = true
        tearDown()
        OverlaySdk.serviceRunning = false
        if (stoppedFromOutside) {
            // Stopped by something other than this class: the windows are gone, so the overlays are too.
            OverlaySdk.onServiceStoppedFromOutside()
        }
        super.onDestroy()
    }

    /**
     * Moves the service to the foreground. On failure, rolls back every overlay, logs why, and stops. A service
     * started with startForegroundService that stops without entering the foreground makes Android end the app,
     * so this is a last resort: show() checks the manifest before starting the service.
     */
    private fun enterForeground(): Boolean {
        try {
            OverlaySdk.platform.startForeground(this, OverlayDefaults.NOTIFICATION_ID, notification)
            inForeground = true
            return true
        } catch (e: Exception) {
            if (inForeground) {
                // A repeated call failed, but the service is already in the foreground: keep going.
                OverlaySdk.logger.warn("Repeated startForeground failed; the overlay service stays in the foreground", e)
                return true
            }
            val reason = OverlayFailureReason.forServiceStart(e)
            OverlaySdk.activeOverlays.value.forEach { (id, entry) -> OverlaySdk.reportFailure(id, entry, reason, e) }
            stopAndTearDown()
            return false
        }
    }

    private val notification: Notification by lazy { buildNotification() }

    private fun buildNotification(): Notification {
        val config = OverlaySdk.notificationConfig
        val manager = getSystemService(NotificationManager::class.java)

        val channel = NotificationChannel(
            config.channelId,
            config.channelName,
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)

        val smallIcon = config.iconResId ?: android.R.drawable.ic_dialog_info
        val builder =
            Notification.Builder(this, config.channelId)

        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopAction = Notification.Action.Builder(null, getString(R.string.jetoverlay_notification_stop), stopIntent).build()

        // Tapping opens what the app configured, or else the app itself.
        val contentIntent = config.contentIntent ?: packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            PendingIntent.getActivity(
                this,
                0,
                launch,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        contentIntent?.let { builder.setContentIntent(it) }

        return builder
            .setContentTitle(config.title)
            .setContentText(config.message)
            .setSmallIcon(smallIcon)
            .addAction(stopAction)
            .build()
    }

    /** One overlay window. [entry] is Compose state: the content reads its payload and recomposes when it changes. */
    private inner class OverlayWindow(
        val id: String,
        val view: OverlayViewWrapper,
        val params: WindowManager.LayoutParams,
        entry: OverlaySdk.ActiveOverlay,
    ) {
        var entry: OverlaySdk.ActiveOverlay by mutableStateOf(entry)

        /** The slide back into view after a drop, while it runs. */
        var snapBack: ValueAnimator? = null

        /** Set when the screen changed during a drag: the next move restarts the drag from the window's new place. */
        var reanchor: Boolean = false

        /** The position last sent as a Moved event, and when. */
        var lastReported: PixelPosition? = null
        var lastReportedAt: Long = 0L

        /** True while the window is dragged or sliding, when its params run ahead of where it is drawn. */
        val isMoving: Boolean get() = draggingId == id || snapBack != null
    }

    internal companion object {
        /** Hides every overlay and stops the service; sent by the notification's Stop action. */
        const val ACTION_STOP = "com.yazan.jetoverlay.action.STOP"

        /** Moved events while an overlay is dragged or sliding: at most one per this many milliseconds. */
        private const val MOVED_THROTTLE_MS = 100L
    }
}
