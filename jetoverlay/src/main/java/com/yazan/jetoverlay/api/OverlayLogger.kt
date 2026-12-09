package com.yazan.jetoverlay.api

import android.util.Log

/**
 * Where the library writes its diagnostics. Set your own with [OverlaySdk.logger], for example to forward them to
 * your crash reporter.
 *
 * Messages carry overlay ids and failure reasons only, never payload contents. Failures are also delivered as
 * [OverlayEvent.Failed], which is the better place to react to them in code.
 */
public interface OverlayLogger {
    /** Routine information, such as which overlays the notification's Stop action hid. */
    public fun debug(message: String)

    /** Something unexpected that the library recovered from. */
    public fun warn(message: String, throwable: Throwable? = null)

    /** An overlay could not be shown, or another operation failed. */
    public fun error(message: String, throwable: Throwable? = null)

    public companion object {
        /**
         * The default logger: `android.util.Log` with the tag `JetOverlay`. Warnings and errors are always written;
         * debug messages only when the tag is loggable at DEBUG (`adb shell setprop log.tag.JetOverlay DEBUG`).
         */
        public val Default: OverlayLogger get() = AndroidLogger
    }
}

/** The default [OverlayLogger]. */
internal object AndroidLogger : OverlayLogger {
    const val TAG = "JetOverlay"

    override fun debug(message: String) {
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, message)
    }

    override fun warn(message: String, throwable: Throwable?) {
        Log.w(TAG, message, throwable)
    }

    override fun error(message: String, throwable: Throwable?) {
        Log.e(TAG, message, throwable)
    }
}
