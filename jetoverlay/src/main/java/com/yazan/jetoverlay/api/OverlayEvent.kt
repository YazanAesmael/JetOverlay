package com.yazan.jetoverlay.api

/**
 * Something that happened to an overlay, delivered by [OverlaySdk.events].
 *
 * Errors follow one convention: a mistake in the calling code (such as [OverlaySdk.show] before
 * [OverlaySdk.initialize]) throws `IllegalStateException` at the call site, while a failure at run time (a missing
 * permission, Android refusing the service) is delivered as [Failed] and logged, and never throws.
 */
public sealed interface OverlayEvent {
    /** The id of the overlay this event is about. */
    public val id: String

    /** The overlay's window is on screen. Sent once per window, not when an overlay that is showing is updated. */
    public data class Shown(override val id: String) : OverlayEvent

    /**
     * The overlay could not be shown and is no longer in [OverlaySdk.activeOverlays].
     *
     * @property reason Why, as a value to react to.
     * @property message A human-readable explanation, as logged.
     */
    public data class Failed(
        override val id: String,
        val reason: OverlayFailureReason,
        val message: String,
    ) : OverlayEvent

    /**
     * The overlay left the screen and [OverlaySdk.activeOverlays].
     *
     * @property byUser True when the user removed it: dropped it on the dismiss target, or tapped Stop in the
     * notification. False when the app hid it ([OverlaySdk.hide], [OverlaySdk.hideAll]) or Android stopped the
     * service.
     */
    public data class Dismissed(override val id: String, val byUser: Boolean) : OverlayEvent

    /**
     * The overlay's window moved: dragged by the user, moved with [OverlaySdk.moveTo], or put back on screen
     * after a rotation. While a drag is in progress this is sent at most about ten times a second, and once more
     * when the overlay comes to rest.
     *
     * @property x The window's left edge, in pixels, in the same coordinates as [OverlayConfig.initialX].
     * @property y The window's top edge, in pixels, in the same coordinates as [OverlayConfig.initialY].
     */
    public data class Moved(override val id: String, val x: Int, val y: Int) : OverlayEvent
}

/**
 * Where an overlay's window is, in pixels, in the same coordinates as [OverlayConfig.initialX] and
 * [OverlayConfig.initialY]. Returned by [OverlaySdk.getPosition].
 */
public data class OverlayPosition(val x: Int, val y: Int)
