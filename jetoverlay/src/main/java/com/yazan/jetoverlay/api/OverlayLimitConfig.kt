package com.yazan.jetoverlay.api

/**
 * How many overlays may be on screen at once. Showing an id that is already on screen never counts as a new overlay.
 *
 * @property maxOverlays The most overlays at once. At least 1; the default has no limit.
 * @property whenFull What [OverlaySdk.show] does with a new overlay when [maxOverlays] are already showing.
 * @throws IllegalArgumentException if [maxOverlays] is less than 1.
 */
public data class OverlayLimitConfig(
    val maxOverlays: Int = Int.MAX_VALUE,
    val whenFull: OverlayLimitBehavior = OverlayLimitBehavior.REJECT,
) {
    init {
        require(maxOverlays >= 1) { "maxOverlays must be at least 1, was $maxOverlays" }
    }
}

/** What happens to a new overlay when the limit is reached (see [OverlayLimitConfig.whenFull]). */
public enum class OverlayLimitBehavior {
    /** The new overlay is not shown, and [OverlayEvent.Failed] is sent with [OverlayFailureReason.LIMIT_REACHED]. */
    REJECT,

    /**
     * The oldest overlay is hidden to make room, with [OverlayEvent.Dismissed] (`byUser = false`), and the new one is
     * shown.
     */
    REPLACE_OLDEST,
}
