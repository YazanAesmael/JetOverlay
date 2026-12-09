// jetoverlay/src/main/java/com/yazan/jetoverlay/api/OverlaySdk.kt

package com.yazan.jetoverlay.api

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.yazan.jetoverlay.internal.AndroidLogger
import com.yazan.jetoverlay.internal.AndroidOverlayPlatform
import com.yazan.jetoverlay.internal.OverlayFailure
import com.yazan.jetoverlay.internal.OverlayLogger
import com.yazan.jetoverlay.internal.OverlayPlatform
import com.yazan.jetoverlay.internal.OverlayRegistry
import com.yazan.jetoverlay.internal.RegistryChange
import com.yazan.jetoverlay.service.OverlayService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The main entry point for the JetOverlay SDK.
 *
 * This singleton object manages the lifecycle, configuration, and state of all floating overlays.
 * It acts as the bridge between your application code and the underlying [OverlayService].
 *
 * **Usage:**
 * 1. Call [initialize] in your `Application.onCreate()`.
 * 2. Use [show] to display an overlay, and [update] to give it a new payload.
 * 3. Use [hide] to remove it. When the last overlay is hidden, the service and its notification go away.
 *
 * Call these methods from the main thread.
 */
public object OverlaySdk {

    private var contentFactory: OverlayContentFactory? = null

    internal var notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig()

    internal var dismissConfig: OverlayDismissConfig = OverlayDismissConfig()

    internal var positionConfig: OverlayPositionConfig = OverlayPositionConfig()

    private val registry = OverlayRegistry<ActiveOverlay>()

    /** Android calls that decide whether an overlay can appear; replaced in tests. */
    internal var platform: OverlayPlatform = AndroidOverlayPlatform

    /** Where the library writes diagnostics; replaced in tests. */
    internal var logger: OverlayLogger = AndroidLogger

    /** True from the service's creation until it decides to stop; while true, show() does not start it again. */
    @Volatile
    internal var serviceRunning: Boolean = false

    private val _activeOverlays = MutableStateFlow<Map<String, ActiveOverlay>>(emptyMap())

    /**
     * A [StateFlow] that emits a map of all currently active overlays.
     *
     * The keys are the unique overlay IDs, and the values are the [ActiveOverlay] state objects.
     * You can collect this flow to observe which overlays are currently on screen or to build
     * a control panel UI. An overlay that cannot be shown (for example because the overlay permission is
     * missing) is removed from this map again, and the reason is logged under the tag `JetOverlay`.
     */
    public val activeOverlays: StateFlow<Map<String, ActiveOverlay>> = _activeOverlays.asStateFlow()

    /**
     * Represents the immutable state of a currently active overlay.
     *
     * @property config The configuration used to start this overlay (ID, initial position, etc.).
     * @property payload Optional arbitrary data passed during [show], useful for passing specific state to your Composable factory.
     */
    public data class ActiveOverlay(
        val config: OverlayConfig,
        val payload: Any?
    )

    /**
     * Initializes the JetOverlay SDK.
     *
     * Call this once, for example in `Application.onCreate()`, before calling [show]. It sets the notification
     * shown while overlays are on screen, the dismiss behaviour, where overlays may go on screen, and the content
     * factory that renders overlays. Calling it again replaces these settings; windows that are already on screen
     * keep the factory and drag setting they were created with.
     *
     * @param notificationConfig Configuration for the required foreground service notification.
     * @param dismissConfig Dragging and the drag-to-dismiss target.
     * @param positionConfig Keeping overlays on screen, and what happens to them when the screen rotates.
     * @param factory Renders your overlays. It receives a `Modifier`, the overlay `id` and its current `payload`.
     */
    public fun initialize(
        notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig(),
        dismissConfig: OverlayDismissConfig = OverlayDismissConfig(),
        positionConfig: OverlayPositionConfig = OverlayPositionConfig(),
        factory: OverlayContentFactory
    ) {
        this.notificationConfig = notificationConfig
        this.dismissConfig = dismissConfig
        this.positionConfig = positionConfig
        this.contentFactory = factory
    }

    /** The signature of 1.2.x, kept so code compiled against it keeps working. */
    @Deprecated("Kept for binary compatibility with 1.2.x.", level = DeprecationLevel.HIDDEN)
    public fun initialize(
        notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig(),
        dismissConfig: OverlayDismissConfig = OverlayDismissConfig(),
        factory: OverlayContentFactory
    ) {
        initialize(notificationConfig, dismissConfig, OverlayPositionConfig(), factory)
    }

    /**
     * Internal method to retrieve the configured content factory.
     * Used by the [OverlayService] to render content.
     *
     * @throws IllegalStateException if [initialize] has not been called.
     */
    internal fun getContentFactory(): OverlayContentFactory {
        return contentFactory ?: throw IllegalStateException(NOT_INITIALIZED_MESSAGE)
    }

    private const val NOT_INITIALIZED_MESSAGE =
        "OverlaySdk.initialize() must be called before show(). Call it once, for example in Application.onCreate()."

    /**
     * Displays a new overlay or updates an existing one.
     *
     * - If the SDK service is not running, this will start the Foreground Service automatically.
     * - If an overlay with the same `config.id` is already showing, it keeps its window and position, its content
     * recomposes with the new `payload`, and a changed `width` or `height` resizes the window.
     * - If the app may not draw over other apps, or Android refuses to start the service (for example when
     * called from the background on Android 12+), nothing is shown and the reason is logged; the overlay does not
     * appear in [activeOverlays].
     *
     * @param context Context required to start the Service (e.g., Activity or Application context).
     * @param config Configuration object defining the ID and initial position/size of the overlay.
     * @param payload Optional data to pass to your [OverlayContentFactory]. Defaults to null.
     * @throws IllegalStateException if [initialize] has not been called.
     */
    public fun show(context: Context, config: OverlayConfig, payload: Any? = null) {
        checkNotNull(contentFactory) { NOT_INITIALIZED_MESSAGE }
        val id = config.id
        // A new window needs the permission; an overlay that is already showing only gets a new payload.
        if (!isOverlayActive(id) && !platform.canDrawOverlays(context)) {
            reportFailure(id, entry = null, reason = OverlayFailure.PERMISSION_MISSING)
            return
        }
        // Starting a service that then cannot enter the foreground makes Android end the app, so check first.
        if (!serviceRunning) {
            platform.foregroundServiceProblem(context)?.let { problem ->
                reportFailure(id, entry = null, reason = OverlayFailure.SERVICE_START_FAILED, detail = problem)
                return
            }
        }
        val entry = ActiveOverlay(config, payload)
        _activeOverlays.update { current ->
            registry.show(current, id, entry).state
        }
        // Read after the update: a service that is about to stop checks the overlays again after clearing this flag.
        if (!serviceRunning) startService(context, id, entry)
    }

    /**
     * Gives an overlay that is already showing a new payload; its content recomposes with it.
     *
     * @param id The unique identifier of the overlay to update.
     * @param payload The new payload for your [OverlayContentFactory].
     * @return `true` if the overlay was active and is updated, `false` if no overlay with this id is active.
     */
    public fun update(id: String, payload: Any?): Boolean {
        var found = false
        _activeOverlays.update { current ->
            val transition = registry.update(current, id) { it.copy(payload = payload) }
            found = transition.change != RegistryChange.NotFound
            transition.state
        }
        return found
    }

    /**
     * Removes the overlay with the specified ID from the screen.
     *
     * When the last overlay is hidden, the foreground service stops and its notification is removed.
     * Hiding an id that is not active does nothing.
     *
     * @param id The unique identifier of the overlay to remove.
     */
    public fun hide(id: String) {
        _activeOverlays.update { current ->
            registry.hide(current, id).state
        }
    }

    /**
     * Checks if an overlay with the given ID is currently active.
     *
     * An overlay is active from the [show] call until it is hidden, dismissed or fails to appear. Its window is
     * added shortly after [show] returns.
     *
     * @param id The unique identifier to check.
     * @return `true` if the overlay is in [activeOverlays], `false` otherwise.
     */
    public fun isOverlayActive(id: String): Boolean = _activeOverlays.value.containsKey(id)

    private fun startService(context: Context, id: String, entry: ActiveOverlay) {
        try {
            platform.startOverlayService(context)
        } catch (e: Exception) {
            // For example ForegroundServiceStartNotAllowedException when show() is called from the background.
            reportFailure(id, entry, OverlayFailure.forServiceStart(e), e)
        }
    }

    /**
     * Takes a failed overlay out of the active overlays and logs why. [entry] is the state that failed: if the
     * overlay was shown again in the meantime, the newer state is left alone. Pass null when nothing was added.
     */
    internal fun reportFailure(
        id: String,
        entry: ActiveOverlay?,
        reason: OverlayFailure,
        cause: Throwable? = null,
        detail: String? = null,
    ) {
        if (entry != null) {
            _activeOverlays.update { current ->
                if (current[id] === entry) registry.hide(current, id).state else current
            }
        }
        logger.error("Overlay '$id' was not shown: ${reason.description}${detail?.let { " ($it)" } ?: ""}.", cause)
    }

    /** The notification's Stop action: every overlay goes away. */
    internal fun hideAllOnStop() {
        val stopped = _activeOverlays.value.keys
        _activeOverlays.value = emptyMap()
        if (stopped.isNotEmpty()) logger.debug("Stop action hid overlays $stopped.")
    }

    /** The service was stopped by something else (for example the system): its windows, and so its overlays, are gone. */
    internal fun onServiceStoppedFromOutside() {
        val lost = _activeOverlays.value.keys
        if (lost.isEmpty()) return
        _activeOverlays.value = emptyMap()
        logger.warn("The overlay service was stopped from outside; removed overlays $lost.")
    }

    /** Puts the SDK back to its uninitialised state so tests do not depend on each other. */
    @VisibleForTesting
    internal fun resetForTesting() {
        contentFactory = null
        notificationConfig = OverlayNotificationConfig()
        dismissConfig = OverlayDismissConfig()
        positionConfig = OverlayPositionConfig()
        _activeOverlays.value = emptyMap()
        platform = AndroidOverlayPlatform
        logger = AndroidLogger
        serviceRunning = false
    }
}