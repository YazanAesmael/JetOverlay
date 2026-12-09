package com.yazan.jetoverlay.internal

import android.util.Log

/**
 * Where the library writes its diagnostics.
 *
 * Messages carry overlay ids and failure reasons only, never payload contents.
 */
internal interface OverlayLogger {
    fun debug(message: String)
    fun warn(message: String, throwable: Throwable? = null)
    fun error(message: String, throwable: Throwable? = null)
}

/**
 * Default logger: `android.util.Log` with the tag [TAG]. Debug messages are written only when the tag is loggable
 * at DEBUG (`adb shell setprop log.tag.JetOverlay DEBUG`), so they stay quiet in apps by default.
 */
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
