package com.yazan.jetoverlay.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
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
import com.yazan.jetoverlay.R
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.DismissFeedback
import com.yazan.jetoverlay.internal.DismissGeometry
import com.yazan.jetoverlay.internal.DismissTargetView
import com.yazan.jetoverlay.internal.DragTracker
import com.yazan.jetoverlay.internal.OverlayFailure
import com.yazan.jetoverlay.internal.OverlayRegistry
import com.yazan.jetoverlay.internal.OverlayViewWrapper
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
 */
class OverlayService : Service() {

    private val windowManager by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windows = LinkedHashMap<String, OverlayWindow>()

    /** The newest start request. A stop is only accepted for it, so a start that is still queued is never lost. */
    private var lastStartId = 0
    private var inForeground = false
    private var observing = false
    private var stopped = false
    private var stopCheckPosted = false

    // The single "Trash Can" view shared by all overlays
    private var dismissView: DismissTargetView? = null

    // Track whether the "Trash Can" is currently in a "Hovered" state
    private var isDismissHovering = false

    /** The overlay being dragged, if any. */
    private var draggingId: String? = null

    // A drop within this distance of the trash can dismisses the overlay; the swallow effect starts at the same distance.
    private val dismissGeometry = DismissGeometry(catchRadius = DISMISS_RADIUS_PX)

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
            setupDismissView()
            observeOverlays()
        }
        // Started with nothing to show, for example re-created after the process died: stop again.
        if (isIdle()) scheduleStopCheck()
        return START_NOT_STICKY
    }

    private fun setupDismissView() {
        // The target is only ever shown while dragging.
        if (!OverlaySdk.dismissConfig.deleteEnabled || !OverlaySdk.dismissConfig.dragEnabled) return

        dismissView = DismissTargetView(this).apply {
            visibility = View.GONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 100 // Margin from bottom
        }

        try {
            windowManager.addView(dismissView, params)
            dismissView?.resume()
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not add the dismiss target window", e)
        }
    }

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
            OverlaySdk.reportFailure(id, data, OverlayFailure.PERMISSION_MISSING)
            return
        }

        val viewWrapper = OverlayViewWrapper(this)
        val density = resources.displayMetrics.density

        val params = WindowManager.LayoutParams(
            WindowSizing.dimension(data.config.width, density),
            WindowSizing.dimension(data.config.height, density),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = data.config.initialX
            y = data.config.initialY
        }

        val window = OverlayWindow(viewWrapper, params, data)
        val contentFactory = OverlaySdk.getContentFactory()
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
                        drag = DragTracker(params.x, params.y, viewWrapper.downRawX, viewWrapper.downRawY)
                        draggingId = id
                        dismissView?.visibility = View.VISIBLE
                    },
                    onDragEnd = {
                        drag = null
                        draggingId = null
                        dismissView?.visibility = View.GONE

                        if (isDismissHovering) {
                            OverlaySdk.hide(id)
                        } else {
                            // Reset animation if not dismissed
                            scale = 1f
                            alpha = 1f
                        }

                        isDismissHovering = false
                        dismissView?.setHovering(false)
                    },
                    onDragCancel = {
                        drag = null
                        draggingId = null
                        dismissView?.visibility = View.GONE
                        scale = 1f
                        alpha = 1f
                        isDismissHovering = false
                        dismissView?.setHovering(false)
                    }
                ) { change, _ ->
                    change.consume()
                    val position = drag?.positionFor(viewWrapper.lastRawX, viewWrapper.lastRawY) ?: return@detectDragGestures
                    if (position.x != params.x || position.y != params.y) {
                        params.x = position.x
                        params.y = position.y
                        if (viewWrapper.isAttachedToWindow) {
                            windowManager.updateViewLayout(viewWrapper, params)
                        }
                    }

                    // Check collision and update the "Swallow" effects
                    val effects = checkDismissCollision(params.x, params.y, viewWrapper.width, viewWrapper.height)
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
                contentFactory.Content(
                    modifier = Modifier, // Drag is handled by the parent Box
                    id = id,
                    // Read from state, so showing the id again or update() recomposes with the new payload.
                    payload = window.entry.payload
                )
            }
        }

        try {
            windowManager.addView(viewWrapper, params)
            viewWrapper.resume()
            windows[id] = window
        } catch (e: Exception) {
            viewWrapper.destroy()
            OverlaySdk.reportFailure(id, data, OverlayFailure.forWindowAdd(e), e)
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
        if (previous.width == data.config.width && previous.height == data.config.height) return

        val density = resources.displayMetrics.density
        window.params.width = WindowSizing.dimension(data.config.width, density)
        window.params.height = WindowSizing.dimension(data.config.height, density)
        try {
            windowManager.updateViewLayout(window.view, window.params)
        } catch (e: Exception) {
            OverlaySdk.logger.warn("Could not resize the window for overlay '$id'", e)
        }
    }

    /**
     * Checks the distance to the trash can, updates its hover state, and returns the "Swallow" effects
     * (scale and alpha) for the dragged overlay.
     */
    private fun checkDismissCollision(x: Int, y: Int, w: Int, h: Int): DismissFeedback {
        val target = dismissView ?: return DismissFeedback.None

        val metrics = resources.displayMetrics

        val overlayCenterX = x + (w / 2)
        val overlayCenterY = y + (h / 2)

        // Target is approx at bottom center
        val targetCenterX = metrics.widthPixels / 2
        val targetCenterY = metrics.heightPixels - DISMISS_TARGET_OFFSET_FROM_BOTTOM_PX

        val feedback = dismissGeometry.evaluate(
            overlayCenterX = overlayCenterX.toFloat(),
            overlayCenterY = overlayCenterY.toFloat(),
            targetCenterX = targetCenterX.toFloat(),
            targetCenterY = targetCenterY.toFloat()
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
        if (draggingId == id) {
            // Hidden while being dragged: the drag will never end, so put the dismiss target away now.
            draggingId = null
            isDismissHovering = false
            dismissView?.setHovering(false)
            dismissView?.visibility = View.GONE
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
            serviceScope.cancel()
            mainHandler.removeCallbacksAndMessages(null)
            removeAllWindows()
        } else {
            // A newer start request is already queued; onStartCommand handles it.
            OverlaySdk.serviceRunning = true
        }
    }

    override fun onDestroy() {
        checkMainThread()
        val stoppedFromOutside = !stopped
        stopped = true
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        removeAllWindows()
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
            OverlaySdk.platform.startForeground(this, NOTIFICATION_ID, notification)
            inForeground = true
            return true
        } catch (e: Exception) {
            if (inForeground) {
                // A repeated call failed, but the service is already in the foreground: keep going.
                OverlaySdk.logger.warn("Repeated startForeground failed; the overlay service stays in the foreground", e)
                return true
            }
            val reason = OverlayFailure.forServiceStart(e)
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

        return builder
            .setContentTitle(config.title)
            .setContentText(config.message)
            .setSmallIcon(smallIcon)
            .addAction(stopAction)
            .build()
    }

    /** One overlay window. [entry] is Compose state: the content reads its payload and recomposes when it changes. */
    private class OverlayWindow(
        val view: OverlayViewWrapper,
        val params: WindowManager.LayoutParams,
        entry: OverlaySdk.ActiveOverlay,
    ) {
        var entry: OverlaySdk.ActiveOverlay by mutableStateOf(entry)
    }

    internal companion object {
        /** Hides every overlay and stops the service; sent by the notification's Stop action. */
        const val ACTION_STOP = "com.yazan.jetoverlay.action.STOP"

        private const val NOTIFICATION_ID = 101

        /** Distance in pixels from the trash can centre at which the swallow effect starts and a drop dismisses. */
        private const val DISMISS_RADIUS_PX = 350f

        /** Assumed distance in pixels from the bottom of the display to the trash can centre. */
        private const val DISMISS_TARGET_OFFSET_FROM_BOTTOM_PX = 150
    }
}
