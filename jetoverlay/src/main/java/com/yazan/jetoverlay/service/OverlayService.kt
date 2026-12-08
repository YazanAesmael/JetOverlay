package com.yazan.jetoverlay.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.internal.DismissFeedback
import com.yazan.jetoverlay.internal.DismissGeometry
import com.yazan.jetoverlay.internal.DismissTargetView
import com.yazan.jetoverlay.internal.OverlayFailure
import com.yazan.jetoverlay.internal.OverlayRegistry
import com.yazan.jetoverlay.internal.OverlayViewWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * The core Service responsible for managing the lifecycle of floating overlay windows.
 */
class OverlayService : Service() {

    private val windowManager by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val activeViews = mutableMapOf<String, OverlayViewWrapper>()

    // The single "Trash Can" view shared by all overlays
    private var dismissView: DismissTargetView? = null

    // Track whether the "Trash Can" is currently in a "Hovered" state
    private var isDismissHovering = false

    // A drop within this distance of the trash can dismisses the overlay; the swallow effect starts at the same distance.
    private val dismissGeometry = DismissGeometry(catchRadius = DISMISS_RADIUS_PX)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        setupDismissView()
        observeOverlays()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    private fun setupDismissView() {
        if (!OverlaySdk.dismissConfig.deleteEnabled) return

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
        val diff = OverlayRegistry.diff(activeViews.keys.toSet(), requestedOverlays)
        diff.removed.forEach { removeOverlay(it) }
        diff.added.forEach { (id, overlayData) -> addOverlay(id, overlayData) }
    }

    private fun addOverlay(id: String, data: OverlaySdk.ActiveOverlay) {
        if (activeViews.containsKey(id)) return
        if (!OverlaySdk.platform.canDrawOverlays(this)) {
            OverlaySdk.reportFailure(id, data, OverlayFailure.PERMISSION_MISSING)
            return
        }

        val viewWrapper = OverlayViewWrapper(this)

        val params = WindowManager.LayoutParams(
            data.config.width.takeIf { it.value > 0 }?.value?.toInt() ?: WindowManager.LayoutParams.WRAP_CONTENT,
            data.config.height.takeIf { it.value > 0 }?.value?.toInt() ?: WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = data.config.initialX
            y = data.config.initialY
        }

        viewWrapper.setContent {
            // State for the "Swallowing" animation
            var scale by remember { mutableFloatStateOf(1f) }
            var alpha by remember { mutableFloatStateOf(1f) }

            val dragModifier = Modifier.pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        dismissView?.visibility = View.VISIBLE
                    },
                    onDragEnd = {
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
                        dismissView?.visibility = View.GONE
                        scale = 1f
                        alpha = 1f
                        isDismissHovering = false
                        dismissView?.setHovering(false)
                    }
                ) { change, dragAmount ->
                    change.consume()
                    if (!OverlaySdk.dismissConfig.dragEnabled) return@detectDragGestures
                    params.x += dragAmount.x.toInt()
                    params.y += dragAmount.y.toInt()

                    if (viewWrapper.isAttachedToWindow) {
                        windowManager.updateViewLayout(viewWrapper, params)
                    }

                    // Check collision and update the "Swallow" effects
                    val effects = checkDismissCollision(params.x, params.y, viewWrapper.width, viewWrapper.height)
                    scale = effects.scale
                    alpha = effects.alpha
                }
            }

            // Wrap content with graphicsLayer to handle the visual swallowing
            val contentFactory = OverlaySdk.getContentFactory()

            androidx.compose.foundation.layout.Box(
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
                    payload = data.payload
                )
            }
        }

        try {
            windowManager.addView(viewWrapper, params)
            viewWrapper.resume()
            activeViews[id] = viewWrapper
        } catch (e: Exception) {
            viewWrapper.destroy()
            OverlaySdk.reportFailure(id, data, OverlayFailure.forWindowAdd(e), e)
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
        activeViews.remove(id)?.let { view ->
            try {
                view.destroy()
                windowManager.removeView(view)
            } catch (e: Exception) {
                OverlaySdk.logger.warn("Could not remove the window for overlay '$id'", e)
            }
        }
        if (activeViews.isEmpty()) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()

        activeViews.keys.toList().forEach { removeOverlay(it) }

        dismissView?.let {
            try {
                it.destroy()
                windowManager.removeView(it)
            } catch (e: Exception) {
                OverlaySdk.logger.warn("Could not remove the dismiss target window", e)
            }
        }
    }

    private fun startForegroundNotification() {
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

        val notification = builder
            .setContentTitle(config.title)
            .setContentText(config.message)
            .setSmallIcon(smallIcon)
            .build()

        try {
            OverlaySdk.platform.startForeground(this, 101, notification)
        } catch (e: Exception) {
            OverlaySdk.logger.error("Could not move the overlay service to the foreground", e)
        }
    }

    private companion object {
        /** Distance in pixels from the trash can centre at which the swallow effect starts and a drop dismisses. */
        const val DISMISS_RADIUS_PX = 350f

        /** Assumed distance in pixels from the bottom of the display to the trash can centre. */
        const val DISMISS_TARGET_OFFSET_FROM_BOTTOM_PX = 150
    }
}
