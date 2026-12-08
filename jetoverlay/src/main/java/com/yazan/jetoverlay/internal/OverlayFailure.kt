package com.yazan.jetoverlay.internal

import android.view.WindowManager

/**
 * Why an overlay could not be shown. When an overlay fails it is taken out of the active overlays and the reason
 * is logged.
 */
internal enum class OverlayFailure(val description: String) {
    /** The app may not draw over other apps (SYSTEM_ALERT_WINDOW is not granted). */
    PERMISSION_MISSING("the app is not allowed to display over other apps (SYSTEM_ALERT_WINDOW)"),

    /** Android refused to start the foreground service, typically because the app is in the background. */
    SERVICE_START_NOT_ALLOWED("Android did not allow the overlay service to start in the foreground"),

    /** The foreground service could not start for another reason. */
    SERVICE_START_FAILED("the overlay service could not start"),

    /** The window manager rejected the overlay window. */
    WINDOW_ADD_FAILED("the window manager rejected the overlay window");

    companion object {
        /**
         * Maps an exception from starting the service, or from moving it to the foreground, to a reason.
         * `ForegroundServiceStartNotAllowedException` (Android 12+) is an [IllegalStateException].
         */
        fun forServiceStart(error: Throwable): OverlayFailure =
            if (error is IllegalStateException) SERVICE_START_NOT_ALLOWED else SERVICE_START_FAILED

        /**
         * Maps an exception from adding an overlay window to a reason. For overlay windows the window manager
         * answers a missing permission with a [WindowManager.BadTokenException].
         */
        fun forWindowAdd(error: Throwable): OverlayFailure =
            if (error is WindowManager.BadTokenException) PERMISSION_MISSING else WINDOW_ADD_FAILED
    }
}
