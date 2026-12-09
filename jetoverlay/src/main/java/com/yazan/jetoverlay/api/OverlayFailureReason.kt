package com.yazan.jetoverlay.api

import android.view.WindowManager

/**
 * Why an overlay could not be shown, as reported by [OverlayEvent.Failed]. The overlay is taken out of
 * [OverlaySdk.activeOverlays] and the reason is also logged.
 */
public enum class OverlayFailureReason(internal val description: String) {
    /**
     * The app may not draw over other apps: the user has not granted "Display over other apps". Check with
     * [OverlaySdk.canShow] and send the user to [OverlaySdk.permissionIntent].
     */
    PERMISSION_MISSING("the app is not allowed to display over other apps (SYSTEM_ALERT_WINDOW)"),

    /**
     * Android did not allow the overlay service to start in the foreground, typically because [OverlaySdk.show]
     * was called while the app was in the background (Android 12+). Show overlays while the app is in the
     * foreground, or while one of its overlays is already on screen.
     */
    SERVICE_START_NOT_ALLOWED("Android did not allow the overlay service to start in the foreground"),

    /**
     * The overlay service could not start for another reason, for example because the app's manifest no longer
     * declares what a foreground service needs. The event's message says what is missing.
     */
    SERVICE_START_FAILED("the overlay service could not start"),

    /** The window manager rejected the overlay window. */
    WINDOW_ADD_FAILED("the window manager rejected the overlay window"),

    /**
     * As many overlays as [OverlayLimitConfig.maxOverlays] allows are already showing, and
     * [OverlayLimitConfig.whenFull] is [OverlayLimitBehavior.REJECT].
     */
    LIMIT_REACHED("the most overlays allowed at once are already showing");

    internal companion object {
        /**
         * Maps an exception from starting the service, or from moving it to the foreground, to a reason.
         * `ForegroundServiceStartNotAllowedException` (Android 12+) is an [IllegalStateException].
         */
        fun forServiceStart(error: Throwable): OverlayFailureReason =
            if (error is IllegalStateException) SERVICE_START_NOT_ALLOWED else SERVICE_START_FAILED

        /**
         * Maps an exception from adding an overlay window to a reason. For overlay windows the window manager
         * answers a missing permission with a [WindowManager.BadTokenException].
         */
        fun forWindowAdd(error: Throwable): OverlayFailureReason =
            if (error is WindowManager.BadTokenException) PERMISSION_MISSING else WINDOW_ADD_FAILED
    }
}
