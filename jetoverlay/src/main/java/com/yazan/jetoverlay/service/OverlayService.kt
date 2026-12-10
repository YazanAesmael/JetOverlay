package com.yazan.jetoverlay.service

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.yazan.jetoverlay.api.LocalOverlayAccessibility
import com.yazan.jetoverlay.api.OverlayAccessibilityScope
import com.yazan.jetoverlay.api.OverlayFailureReason
import com.yazan.jetoverlay.api.OverlayPosition
import com.yazan.jetoverlay.api.OverlayRotationBehavior
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.overlayAccessibility
import com.yazan.jetoverlay.internal.InAppLanguage
import com.yazan.jetoverlay.internal.InlineContent
import com.yazan.jetoverlay.internal.OverlayDefaults
import com.yazan.jetoverlay.internal.OverlayDisplay
import com.yazan.jetoverlay.internal.OverlayLanguage
import com.yazan.jetoverlay.internal.OverlayPlacement
import com.yazan.jetoverlay.internal.OverlayRegistry
import com.yazan.jetoverlay.internal.OverlayViewWrapper
import com.yazan.jetoverlay.internal.OverlayWindowController
import com.yazan.jetoverlay.internal.PixelPosition
import com.yazan.jetoverlay.internal.WindowSizing
import com.yazan.jetoverlay.internal.checkMainThread
import com.yazan.jetoverlay.internal.overlayShadow
import com.yazan.jetoverlay.internal.reportAccessibilityContentChanged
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
 * The work is shared with small collaborators: [OverlayPositions] (where windows may be), [WindowMover] (moving
 * windows and reporting it), [DismissTarget] (the trash can), [OverlayGestures] (drag and accessibility actions)
 * and [OverlayNotification]. Overlays are kept inside the display's safe area (see
 * [com.yazan.jetoverlay.api.OverlayPositionConfig]).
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

    private val positions by lazy { OverlayPositions(this) }
    private val mover by lazy { WindowMover({ windowManager }, positions, ::isLive) }
    private val target by lazy { DismissTarget(display.context, { windowManager }, positions) }
    private val blocker by lazy { ScreenBlocker(display.context) { windowManager } }
    private val gestures by lazy { OverlayGestures(positions, mover, target, ::isLive) }

    /** Measures the origin and re-places the windows once the display has settled after a change. */
    private val afterDisplaySettled = Runnable {
        if (stopped) return@Runnable
        // A late change (for example insets that arrive after the rotation) that no callback reported.
        if (display.geometry() != positions.geometry) {
            onDisplayChanged()
            return@Runnable
        }
        windows.values.firstOrNull { !it.isMoving }?.let { positions.measureOrigin(it) }
        windows.values.forEach { mover.keepInPlace(it) }
    }

    /** Whether [window] is still on screen and owned by this running service. */
    private fun isLive(window: OverlayWindow): Boolean = !stopped && windows[window.id] === window

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        OverlaySdk.serviceRunning = true
        OverlayLanguage.update(this)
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
            positions.start(display.geometry())
            target.refresh()
            display.startListening(mainHandler) { scheduleDisplayChange() }
            OverlaySdk.windowController = controller
            // The blocker first: it must lie below the dismiss target and every overlay.
            blocker.attach()
            target.attach()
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
        // A new app language: the overlays recompose through InAppLanguage; the notification is built again.
        if (OverlayLanguage.update(this) && inForeground && !stopped) {
            notification = OverlayNotification.build(this, OverlaySdk.notificationConfig)
            enterForeground()
        }
    }

    /** [OverlaySdk.moveTo] and [OverlaySdk.getPosition], for windows of this service. */
    private val controller = object : OverlayWindowController {
        override fun moveTo(id: String, x: Int, y: Int, animated: Boolean): Boolean {
            val window = windows[id] ?: return false
            if (stopped) return false
            window.slide?.cancel()
            val (width, height) = window.size()
            val position = positions.resting(x, y, width, height)
            // A finger that is down keeps dragging from the window's new place.
            if (window.dragged) window.reanchor = true
            if (animated) mover.slideTo(window, position) else mover.moveTo(window, position)
            return true
        }

        override fun position(id: String): OverlayPosition? =
            windows[id]?.let { OverlayPosition(it.params.x, it.params.y) }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Display changes
    // ---------------------------------------------------------------------------------------------------------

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
        val oldArea = positions.windowArea()
        val oldDensity = positions.geometry.density
        val newGeometry = display.geometry()
        if (newGeometry == positions.geometry) return
        // Right after a change, a window can still report where it was before it (a rotation is often followed by
        // an inset change a moment later), so the origin is estimated until the display has settled; then it is
        // measured, a change no callback reported is caught, and the windows are corrected.
        positions.displayChanged(newGeometry, DISPLAY_SETTLE_MS)
        target.refresh()
        val newArea = positions.windowArea()
        val config = OverlaySdk.positionConfig
        val density = newGeometry.density

        windows.values.forEach { window ->
            window.slide?.cancel()
            // A finger that is down keeps dragging from where the window is now, not from where it was.
            window.reanchor = true
            if (density != oldDensity) {
                val entry = window.entry.config
                window.params.width = WindowSizing.dimension(entry.width, density, entry.shadow)
                window.params.height = WindowSizing.dimension(entry.height, density, entry.shadow)
            }
            val (width, height) = window.size()
            val wanted = when (config.onRotation) {
                OverlayRotationBehavior.KEEP_RELATIVE_POSITION ->
                    OverlayPlacement.proportional(window.params.x, window.params.y, width, height, oldArea, newArea)
                OverlayRotationBehavior.RESET_TO_INITIAL ->
                    PixelPosition(window.entry.config.initialX, window.entry.config.initialY)
            }
            mover.place(window, positions.resting(wanted.x, wanted.y, width, height))
        }

        mainHandler.removeCallbacks(afterDisplaySettled)
        mainHandler.postDelayed(afterDisplaySettled, DISPLAY_SETTLE_MS)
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
        val density = positions.geometry.density

        val params = WindowManager.LayoutParams(
            WindowSizing.dimension(data.config.width, density, data.config.shadow),
            WindowSizing.dimension(data.config.height, density, data.config.shadow),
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
        // Place it where the position config allows. A window that sizes itself to its content has no size yet: it
        // stays invisible until it is laid out and placed with its real size, so it never shows in the wrong place.
        val (width, height) = window.size()
        val wanted = OverlaySdk.pendingPositions.remove(id)?.let { PixelPosition(it.x, it.y) }
            ?: positions.remembered(id, width, height)
            ?: PixelPosition(data.config.initialX, data.config.initialY)
        val start = positions.resting(wanted.x, wanted.y, width, height)
        params.x = start.x
        params.y = start.y
        window.lastReported = start
        if (width == 0 || height == 0) viewWrapper.visibility = View.INVISIBLE

        val contentFactory = OverlaySdk.contentFactoryOrNull()
        val dragEnabled = OverlaySdk.dismissConfig.dragEnabled

        viewWrapper.setContent {
            InAppLanguage {
                // Actions that do what the gestures do, so users of TalkBack and other services can dismiss or move
                // the overlay without dragging. They are on one node around the content, unless an element of the
                // content carries them with overlayAccessibility() (the factory's modifier does), which keeps an
                // overlay users can tap to one stop.
                val actions = gestures.accessibilityActions(window, dragEnabled)
                val accessibility = remember { OverlayAccessibilityScope() }
                val view = LocalView.current
                SideEffect {
                    val relabelled = accessibility.overlayActions.map { it.label } != actions.map { it.label }
                    accessibility.overlayActions = actions
                    // Compose does not report new action labels (a new language); accessibility services such as
                    // TalkBack keep the old ones cached until the window says its content changed.
                    if (relabelled) view.post { view.reportAccessibilityContentChanged() }
                }
                val ownNode = if (accessibility.claimed) {
                    Modifier
                } else {
                    Modifier.semantics(mergeDescendants = true) { if (actions.isNotEmpty()) customActions = actions }
                }
                // A window with a fixed size passes its size on (min constraints), so the shadow takes the size of
                // the content area; otherwise the window wraps the content and the shadow's room.
                Box(
                    modifier = (if (dragEnabled) gestures.dragModifier(window) else Modifier)
                        .then(ownNode)
                        .graphicsLayer {
                            scaleX = window.scale
                            scaleY = window.scale
                            alpha = window.alpha
                        },
                    propagateMinConstraints = true,
                ) {
                    Box(Modifier.overlayShadow(window.entry.config.shadow)) {
                        CompositionLocalProvider(LocalOverlayAccessibility provides accessibility) {
                            // Read from state, so showing the id again or update() recomposes with the new payload.
                            when (val payload = window.entry.payload) {
                                is InlineContent -> payload.content()
                                else -> checkNotNull(contentFactory) { "No content factory for overlay '$id'" }.Content(
                                    modifier = Modifier.overlayAccessibility(), // Drag is handled by the parent Box
                                    id = id,
                                    payload = payload
                                )
                            }
                        }
                    }
                }
            }
        }

        // When the window is first laid out, and whenever its size changes (new payload, new size), measure the
        // origin and make sure it is still where the position config allows.
        viewWrapper.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val resized = right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop
            // Moving a window from inside its own layout pass is not reliably applied; do it right after.
            if (resized) mainHandler.post {
                if (isLive(window)) {
                    positions.measureOrigin(window)
                    mover.keepInPlace(window)
                    viewWrapper.visibility = View.VISIBLE
                }
            }
        }

        try {
            windowManager.addView(viewWrapper, params)
            viewWrapper.resume()
            windows[id] = window
            updateBlocker()
            OverlaySdk.onShown(id)
        } catch (e: Exception) {
            viewWrapper.destroy()
            OverlaySdk.reportFailure(id, data, OverlayFailureReason.forWindowAdd(e), e)
        }
    }

    /**
     * Shows the new state of an overlay that is already on screen: the content recomposes with the new payload and
     * the window takes a new size. The window keeps its position; initialX and initialY only place a new window.
     */
    private fun updateOverlay(id: String, data: OverlaySdk.ActiveOverlay) {
        val window = windows[id] ?: return
        val previous = window.entry.config
        window.entry = data
        val config = data.config
        if (previous.scrim != config.scrim) updateBlocker()
        val sameSize = previous.width == config.width && previous.height == config.height
        if (sameSize && previous.shadow == config.shadow) return

        val density = positions.geometry.density
        window.params.width = WindowSizing.dimension(config.width, density, config.shadow)
        window.params.height = WindowSizing.dimension(config.height, density, config.shadow)
        try {
            windowManager.updateViewLayout(window.view, window.params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not resize the window for overlay '$id'", e)
        }
        // The layout listener keeps the resized window on screen once its new size is known.
    }

    private fun removeOverlay(id: String) {
        checkMainThread()
        val window = windows.remove(id) ?: return
        window.slide?.cancel()
        // Hidden while being dragged: the drag will never end.
        gestures.abandonDrag(window)
        // Detach synchronously so the composition is disposed before the lifecycle and ViewModels are torn down.
        try {
            windowManager.removeViewImmediate(window.view)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not remove the window for overlay '$id'", e)
        }
        window.view.destroy()
        updateBlocker()
    }

    /** Blocks the screen below the overlays while one of them has a scrim, with the latest shown one's colour. */
    private fun updateBlocker() {
        blocker.show(windows.values.lastOrNull { it.entry.config.scrim != null }?.entry?.config?.scrim)
    }

    private fun removeAllWindows() {
        windows.keys.toList().forEach { removeOverlay(it) }
        target.detach()
        blocker.detach()
    }

    // ---------------------------------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------------------------------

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
        if (observing) {
            display.stopListening()
            removeAllWindows()
        }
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
            OverlaySdk.platform.startForeground(this, OverlayDefaults.NOTIFICATION_ID, checkNotNull(notification))
            inForeground = true
            return true
        } catch (e: Exception) {
            if (inForeground) {
                // A repeated call failed, but the service is already in the foreground: keep going.
                OverlaySdk.logger.warn(
                    "Repeated startForeground failed; the overlay service stays in the foreground",
                    e,
                )
                return true
            }
            val reason = OverlayFailureReason.forServiceStart(e)
            OverlaySdk.activeOverlays.value.forEach { (id, entry) -> OverlaySdk.reportFailure(id, entry, reason, e) }
            stopAndTearDown()
            return false
        }
    }

    private var notification: Notification? = null
        get() = field ?: OverlayNotification.build(this, OverlaySdk.notificationConfig).also { field = it }

    internal companion object {
        /** Hides every overlay and stops the service; sent by the notification's Stop action. */
        const val ACTION_STOP = "com.yazan.jetoverlay.action.STOP"

        /** How long after a display change windows may still report their old place. */
        private const val DISPLAY_SETTLE_MS = 300L
    }
}
