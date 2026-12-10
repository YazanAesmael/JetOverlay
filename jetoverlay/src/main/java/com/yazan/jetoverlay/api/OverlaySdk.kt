// jetoverlay/src/main/java/com/yazan/jetoverlay/api/OverlaySdk.kt

package com.yazan.jetoverlay.api

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import com.yazan.jetoverlay.internal.AndroidOverlayPlatform
import com.yazan.jetoverlay.internal.InlineContent
import com.yazan.jetoverlay.internal.OverflowPolicy
import com.yazan.jetoverlay.internal.OverlayPlatform
import com.yazan.jetoverlay.internal.OverlayRegistry
import com.yazan.jetoverlay.internal.OverlayWindowController
import com.yazan.jetoverlay.internal.PositionStore
import com.yazan.jetoverlay.internal.RegistryChange
import com.yazan.jetoverlay.service.OverlayService
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
 * 2. Check [canShow]; if it is false, send the user to [permissionIntent].
 * 3. Use [show] to display an overlay, and [update] to give it a new payload. Or pass the content directly with
 * the `show` overload that takes a composable.
 * 4. Use [hide] or [hideAll] to remove overlays. When the last overlay is hidden, the service and its notification
 * go away.
 * 5. Collect [events] to learn when overlays appear, fail, move or are dismissed by the user.
 *
 * **Errors:** a mistake in the calling code (such as [show] before [initialize]) throws `IllegalStateException`
 * at the call site. A failure at run time (a missing permission, Android refusing the service) never throws: the
 * overlay is taken out of [activeOverlays], [OverlayEvent.Failed] is sent and the reason is logged.
 *
 * Call these methods from the main thread.
 */
public object OverlaySdk {

    private var contentFactory: OverlayContentFactory? = null

    internal var notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig()

    internal var dismissConfig: OverlayDismissConfig = OverlayDismissConfig()

    internal var positionConfig: OverlayPositionConfig = OverlayPositionConfig()

    internal var limitConfig: OverlayLimitConfig = OverlayLimitConfig()

    private var registry = registryFor(limitConfig)

    private fun registryFor(config: OverlayLimitConfig) = OverlayRegistry<ActiveOverlay>(
        maxOverlays = config.maxOverlays,
        overflowPolicy = when (config.whenFull) {
            OverlayLimitBehavior.REJECT -> OverflowPolicy.REJECT
            OverlayLimitBehavior.REPLACE_OLDEST -> OverflowPolicy.EVICT_OLDEST
        },
    )

    /** Android calls that decide whether an overlay can appear; replaced in tests. */
    internal var platform: OverlayPlatform = AndroidOverlayPlatform

    /**
     * Where the library writes its diagnostics. Defaults to [OverlayLogger.Default], which writes to Logcat with
     * the tag `JetOverlay`. Set your own to forward them elsewhere; messages never contain payload contents.
     */
    @Volatile
    public var logger: OverlayLogger = OverlayLogger.Default

    /** True from the service's creation until it decides to stop; while true, show() does not start it again. */
    @Volatile
    internal var serviceRunning: Boolean = false

    /** The running service's windows, while it runs. */
    internal var windowController: OverlayWindowController? = null

    /** Positions asked for with [moveTo] before the overlay's window existed; the window starts there. */
    internal val pendingPositions = HashMap<String, OverlayPosition>()

    private val _activeOverlays = MutableStateFlow<Map<String, ActiveOverlay>>(emptyMap())

    /**
     * A [StateFlow] that emits a map of all currently active overlays.
     *
     * The keys are the unique overlay IDs, and the values are the [ActiveOverlay] state objects.
     * You can collect this flow to observe which overlays are currently on screen or to build
     * a control panel UI. An overlay that cannot be shown (for example because the overlay permission is
     * missing) is removed from this map again; [OverlayEvent.Failed] says why.
     */
    public val activeOverlays: StateFlow<Map<String, ActiveOverlay>> = _activeOverlays.asStateFlow()

    private val _events = MutableSharedFlow<OverlayEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * What happens to overlays: [OverlayEvent.Shown], [OverlayEvent.Failed], [OverlayEvent.Dismissed] and
     * [OverlayEvent.Moved]. Events are not replayed: collect before calling [show] to see them all. A collector
     * that falls far behind loses the oldest events.
     */
    public val events: SharedFlow<OverlayEvent> = _events.asSharedFlow()

    /**
     * Represents the immutable state of a currently active overlay.
     *
     * @property config The configuration used to start this overlay (ID, initial position, etc.).
     * @property payload Optional arbitrary data passed during [show], useful for passing specific state to your
     * Composable factory. For an overlay shown with inline content, an object of the library's.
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
     * @param positionConfig Keeping overlays on screen, docking, remembered positions, and what happens to overlays
     * when the screen rotates.
     * @param limitConfig How many overlays may be on screen at once.
     * @param factory Renders your overlays. It receives a `Modifier`, the overlay `id` and its current `payload`.
     */
    public fun initialize(
        notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig(),
        dismissConfig: OverlayDismissConfig = OverlayDismissConfig(),
        positionConfig: OverlayPositionConfig = OverlayPositionConfig(),
        limitConfig: OverlayLimitConfig = OverlayLimitConfig(),
        factory: OverlayContentFactory
    ) {
        initialize(notificationConfig, dismissConfig, positionConfig, limitConfig)
        this.contentFactory = factory
    }

    /**
     * Initializes the SDK for apps that pass every overlay's content to `show` directly (the overload of [show]
     * that takes a composable), so no content factory is needed. Inline content can also be shown without
     * calling this at all; then the default configurations apply.
     *
     * @param notificationConfig Configuration for the required foreground service notification.
     * @param dismissConfig Dragging and the drag-to-dismiss target.
     * @param positionConfig Keeping overlays on screen, docking, remembered positions, and what happens to overlays
     * when the screen rotates.
     * @param limitConfig How many overlays may be on screen at once. Overlays already on screen stay, even if there
     * are more of them than a new limit allows; the limit applies to the next [show].
     */
    public fun initialize(
        notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig(),
        dismissConfig: OverlayDismissConfig = OverlayDismissConfig(),
        positionConfig: OverlayPositionConfig = OverlayPositionConfig(),
        limitConfig: OverlayLimitConfig = OverlayLimitConfig(),
    ) {
        this.notificationConfig = notificationConfig
        this.dismissConfig = dismissConfig
        this.positionConfig = positionConfig
        this.limitConfig = limitConfig
        this.registry = registryFor(limitConfig)
    }

    /** The signature of 1.2.x, kept so code compiled against it keeps working. */
    @Deprecated("Kept for binary compatibility with 1.2.x.", level = DeprecationLevel.HIDDEN)
    public fun initialize(
        notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig(),
        dismissConfig: OverlayDismissConfig = OverlayDismissConfig(),
        factory: OverlayContentFactory
    ) {
        initialize(notificationConfig, dismissConfig, OverlayPositionConfig(), OverlayLimitConfig(), factory)
    }

    /** The content factory, or null if [initialize] was not called with one. */
    internal fun contentFactoryOrNull(): OverlayContentFactory? = contentFactory

    private const val NOT_INITIALIZED_MESSAGE =
        "OverlaySdk.initialize() must be called with a content factory before show(). Call it once, for example " +
            "in Application.onCreate(), or pass the overlay's content to show() directly."

    // -------------------------------------------------------------------------------------------------------------
    // Permissions
    // -------------------------------------------------------------------------------------------------------------

    /**
     * Whether [show] can display an overlay right now: the user has granted "Display over other apps", and the
     * app's manifest has what the overlay service needs. When it is false because of the permission, send the
     * user to [permissionIntent].
     *
     * On Android 8.0 and 8.1 the permission cannot be checked reliably right after the user grants it, so there
     * this only checks the manifest; a missing permission is then reported by [OverlayEvent.Failed].
     */
    public fun canShow(context: Context): Boolean =
        platform.canDrawOverlays(context) && platform.foregroundServiceProblem(context) == null

    /**
     * The intent that opens the system's "Display over other apps" screen for this app. Start it from an
     * activity, for example `context.startActivity(OverlaySdk.permissionIntent(context))`, and check [canShow]
     * again when the user comes back.
     */
    public fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    // -------------------------------------------------------------------------------------------------------------
    // Showing and hiding
    // -------------------------------------------------------------------------------------------------------------

    /**
     * Displays a new overlay or updates an existing one.
     *
     * - If the SDK service is not running, this will start the Foreground Service automatically.
     * - If an overlay with the same `config.id` is already showing, it keeps its window and position, its content
     * recomposes with the new `payload`, and a changed `width` or `height` resizes the window.
     * - If the app may not draw over other apps, Android refuses to start the service (for example when
     * called from the background on Android 12+), or the [OverlayLimitConfig] limit is reached, nothing is shown: the
     * overlay does not appear in [activeOverlays], and [OverlayEvent.Failed] says why. With
     * [OverlayLimitBehavior.REPLACE_OLDEST], the oldest overlay makes room instead.
     *
     * @param context Context required to start the Service (e.g., Activity or Application context).
     * @param config Configuration object defining the ID and initial position/size of the overlay.
     * @param payload Optional data to pass to your [OverlayContentFactory]. Defaults to null.
     * @throws IllegalStateException if [initialize] has not been called with a content factory.
     */
    public fun show(context: Context, config: OverlayConfig, payload: Any? = null) {
        checkNotNull(contentFactory) { NOT_INITIALIZED_MESSAGE }
        showEntry(context, ActiveOverlay(config, payload))
    }

    /**
     * Displays an overlay with the given content, without a content factory. Use this when overlays differ a
     * lot, instead of one factory with a branch per id. The content can hold and observe its own state, so it
     * updates itself; calling this again with the same id replaces the content and keeps the window and its
     * position, like [show].
     *
     * The content lives in memory only: if Android ends the app's process, the overlay is gone, as every overlay
     * is. [update] does not apply to inline content.
     *
     * @param context Context required to start the Service (e.g., Activity or Application context).
     * @param config Configuration object defining the ID and initial position/size of the overlay.
     * @param content The overlay's content.
     */
    public fun show(context: Context, config: OverlayConfig, content: @Composable () -> Unit) {
        showEntry(context, ActiveOverlay(config, InlineContent(content)))
    }

    private fun showEntry(context: Context, entry: ActiveOverlay) {
        val id = entry.config.id
        // A new window needs the permission; an overlay that is already showing only gets a new payload.
        if (!isOverlayActive(id) && !platform.canDrawOverlays(context)) {
            reportFailure(id, entry = null, reason = OverlayFailureReason.PERMISSION_MISSING)
            return
        }
        // Starting a service that then cannot enter the foreground makes Android end the app, so check first.
        if (!serviceRunning) {
            platform.foregroundServiceProblem(context)?.let { problem ->
                reportFailure(id, entry = null, reason = OverlayFailureReason.SERVICE_START_FAILED, detail = problem)
                return
            }
        }
        var change: RegistryChange = RegistryChange.NotFound
        _activeOverlays.update { current ->
            registry.show(current, id, entry).also { change = it.change }.state
        }
        when (val applied = change) {
            RegistryChange.Rejected -> {
                reportFailure(id, entry = null, reason = OverlayFailureReason.LIMIT_REACHED,
                    detail = "the limit is ${limitConfig.maxOverlays}")
                return
            }
            is RegistryChange.AddedEvicting -> applied.evictedIds.forEach { evicted ->
                pendingPositions.remove(evicted)
                emit(OverlayEvent.Dismissed(evicted, byUser = false))
            }
            else -> Unit
        }
        // Read after the update: a service that is about to stop checks the overlays again after clearing this flag.
        if (!serviceRunning) startService(context, id, entry)
    }

    /**
     * Gives an overlay that is already showing a new payload; its content recomposes with it.
     *
     * @param id The unique identifier of the overlay to update.
     * @param payload The new payload for your [OverlayContentFactory].
     * @return `true` if the overlay was active and is updated; `false` if no overlay with this id is active, or if
     * it was shown with inline content (show it again with new content instead).
     */
    public fun update(id: String, payload: Any?): Boolean {
        if (_activeOverlays.value[id]?.payload is InlineContent) {
            logger.warn("update('$id') ignored: the overlay was shown with inline content; call show() again instead.")
            return false
        }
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
        removeOverlays(setOf(id), byUser = false)
    }

    /** Removes every overlay. The foreground service then stops and its notification is removed. */
    public fun hideAll() {
        removeOverlays(_activeOverlays.value.keys, byUser = false)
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

    // -------------------------------------------------------------------------------------------------------------
    // Position
    // -------------------------------------------------------------------------------------------------------------

    /**
     * Moves an overlay's window to ([x], [y]), in pixels, in the same coordinates as [OverlayConfig.initialX] and
     * [OverlayConfig.initialY]. The position is kept on screen as [OverlayPositionConfig] says; with docking, the
     * overlay docks to the edge nearer [x]. If the window is not on screen yet, it starts at this position.
     *
     * @param animated Slide to the new position instead of jumping there.
     * @return `true` if the overlay is active, `false` if no overlay with this id is active.
     */
    public fun moveTo(id: String, x: Int, y: Int, animated: Boolean = false): Boolean {
        if (!isOverlayActive(id)) return false
        val controller = windowController
        if (controller == null || !controller.moveTo(id, x, y, animated)) {
            pendingPositions[id] = OverlayPosition(x, y)
        }
        return true
    }

    /**
     * Where the overlay's window is now, in the same coordinates as [OverlayConfig.initialX] and
     * [OverlayConfig.initialY]. Before the window is on screen, the position asked for with [moveTo] or in the
     * config, before it is kept on screen (a position remembered with [OverlayPositionConfig.rememberPositions] is
     * applied when the window is added).
     *
     * @return The position, or null if no overlay with this id is active.
     */
    public fun getPosition(id: String): OverlayPosition? {
        val entry = _activeOverlays.value[id] ?: return null
        return windowController?.position(id)
            ?: pendingPositions[id]
            ?: OverlayPosition(entry.config.initialX, entry.config.initialY)
    }

    /**
     * Forgets the position saved for overlay [id], or every saved position when [id] is null (see
     * [OverlayPositionConfig.rememberPositions]). Overlays on screen stay where they are.
     */
    public fun clearSavedPositions(context: Context, id: String? = null) {
        PositionStore(context).clear(id)
    }

    // -------------------------------------------------------------------------------------------------------------
    // Internal
    // -------------------------------------------------------------------------------------------------------------

    private fun startService(context: Context, id: String, entry: ActiveOverlay) {
        try {
            platform.startOverlayService(context)
        } catch (e: Exception) {
            // For example ForegroundServiceStartNotAllowedException when show() is called from the background.
            reportFailure(id, entry, OverlayFailureReason.forServiceStart(e), e)
        }
    }

    /** Takes [ids] out of the active overlays and sends [OverlayEvent.Dismissed] for each one that was active. */
    private fun removeOverlays(ids: Collection<String>, byUser: Boolean) {
        if (ids.isEmpty()) return
        val targets = ids.toList()
        val removed = mutableListOf<String>()
        _activeOverlays.update { current ->
            removed.clear()
            var state = current
            for (id in targets) {
                val transition = registry.hide(state, id)
                if (transition.change != RegistryChange.NotFound) removed += id
                state = transition.state
            }
            state
        }
        removed.forEach { id ->
            pendingPositions.remove(id)
            emit(OverlayEvent.Dismissed(id, byUser))
        }
    }

    /** The user dropped the overlay on the dismiss target. */
    internal fun dismissByUser(id: String) {
        removeOverlays(setOf(id), byUser = true)
    }

    /** The overlay's window is on screen. */
    internal fun onShown(id: String) {
        emit(OverlayEvent.Shown(id))
    }

    /** The overlay's window moved. */
    internal fun onMoved(id: String, x: Int, y: Int) {
        emit(OverlayEvent.Moved(id, x, y))
    }

    private fun emit(event: OverlayEvent) {
        _events.tryEmit(event)
    }

    /**
     * Takes a failed overlay out of the active overlays, sends [OverlayEvent.Failed] and logs why. [entry] is the
     * state that failed: if the overlay was shown again in the meantime, the newer state is left alone. Pass null
     * when nothing was added.
     */
    internal fun reportFailure(
        id: String,
        entry: ActiveOverlay?,
        reason: OverlayFailureReason,
        cause: Throwable? = null,
        detail: String? = null,
    ) {
        if (entry != null) {
            _activeOverlays.update { current ->
                if (current[id] === entry) registry.hide(current, id).state else current
            }
        }
        if (!isOverlayActive(id)) pendingPositions.remove(id)
        val message = "Overlay '$id' was not shown: ${reason.description}${detail?.let { " ($it)" } ?: ""}."
        logger.error(message, cause)
        emit(OverlayEvent.Failed(id, reason, message))
    }

    /** The notification's Stop action: every overlay goes away, removed by the user. */
    internal fun hideAllOnStop() {
        val stopped = _activeOverlays.value.keys
        removeOverlays(stopped, byUser = true)
        if (stopped.isNotEmpty()) logger.debug("Stop action hid overlays $stopped.")
    }

    /** The service was stopped by something else (for example the system): its windows, and so its overlays, are gone. */
    internal fun onServiceStoppedFromOutside() {
        val lost = _activeOverlays.value.keys
        if (lost.isEmpty()) return
        removeOverlays(lost, byUser = false)
        logger.warn("The overlay service was stopped from outside; removed overlays $lost.")
    }

    /** Puts the SDK back to its uninitialised state so tests do not depend on each other. */
    @VisibleForTesting
    internal fun resetForTesting() {
        contentFactory = null
        notificationConfig = OverlayNotificationConfig()
        dismissConfig = OverlayDismissConfig()
        positionConfig = OverlayPositionConfig()
        limitConfig = OverlayLimitConfig()
        registry = registryFor(limitConfig)
        _activeOverlays.value = emptyMap()
        pendingPositions.clear()
        windowController = null
        platform = AndroidOverlayPlatform
        logger = OverlayLogger.Default
        serviceRunning = false
    }
}
