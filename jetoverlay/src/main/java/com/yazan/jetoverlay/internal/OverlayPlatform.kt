package com.yazan.jetoverlay.internal

import android.Manifest
import android.app.Notification
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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

    /**
     * Why [OverlayService] could not enter the foreground in this app, or null if it can. Android ends an app whose
     * service is started with `startForegroundService` and then cannot call `startForeground`, so this is checked
     * before starting it.
     */
    fun foregroundServiceProblem(context: Context): String?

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

    override fun foregroundServiceProblem(context: Context): String? = findForegroundServiceProblem(context)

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

/** The permissions `startForeground` needs on this Android version, for a special-use foreground service. */
internal fun foregroundServicePermissions(): List<String> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(Manifest.permission.FOREGROUND_SERVICE)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) add(Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE)
}

/**
 * Checks the merged manifest for what [service] needs to enter the foreground: the [permissions] (an app can remove
 * the library's with `tools:node="remove"`) and, on Android 14+, the `specialUse` service type.
 */
internal fun findForegroundServiceProblem(
    context: Context,
    service: ComponentName = ComponentName(context, OverlayService::class.java),
    permissions: List<String> = foregroundServicePermissions(),
): String? {
    val missing = permissions.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    if (missing.isNotEmpty()) return "the app's manifest does not declare ${missing.joinToString()}"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val type = try {
            context.packageManager.getServiceInfo(service, PackageManager.ComponentInfoFlags.of(0)).foregroundServiceType
        } catch (e: PackageManager.NameNotFoundException) {
            return "${service.className} is not declared in the app's manifest"
        }
        if (type and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE == 0) {
            return "${service.className} must keep android:foregroundServiceType=\"specialUse\""
        }
    }
    return null
}
