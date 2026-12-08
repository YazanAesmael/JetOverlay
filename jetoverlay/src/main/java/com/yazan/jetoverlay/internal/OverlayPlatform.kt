package com.yazan.jetoverlay.internal

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Settings
import com.yazan.jetoverlay.service.OverlayService

/**
 * The Android calls that decide whether an overlay can appear, behind one seam so tests can replace them.
 */
internal interface OverlayPlatform {
    /** Whether the app may add overlay windows. */
    fun canDrawOverlays(context: Context): Boolean

    /** Starts [OverlayService] as a foreground service. May throw, for example when Android does not allow it. */
    fun startOverlayService(context: Context)

    /** Moves [service] to the foreground with [notification]. May throw, for example when Android does not allow it. */
    fun startForeground(service: Service, notificationId: Int, notification: Notification)
}

internal object AndroidOverlayPlatform : OverlayPlatform {

    override fun canDrawOverlays(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Settings.canDrawOverlays(context)
        } else {
            // On Android 8.0 and 8.1, canDrawOverlays can keep returning false for a while after the user grants the
            // permission. Let the window manager decide there: a rejected window is reported as a failure.
            true
        }

    override fun startOverlayService(context: Context) {
        // minSdk is 26, so startForegroundService is always available.
        context.startForegroundService(Intent(context, OverlayService::class.java))
    }

    override fun startForeground(service: Service, notificationId: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            service.startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            service.startForeground(notificationId, notification)
        }
    }
}
