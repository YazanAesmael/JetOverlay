package com.yazan.jetoverlay.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.yazan.jetoverlay.R
import com.yazan.jetoverlay.api.OverlayNotificationConfig

/** The overlay service's notification, as [OverlayNotificationConfig] describes it. */
internal object OverlayNotification {

    /**
     * Creates the channel and builds the notification. Empty texts in [config] use the library's string resources.
     * The Stop action and the default tap target are immutable PendingIntents for explicit components of this app.
     */
    fun build(context: Context, config: OverlayNotificationConfig): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channelName = config.channelName.ifEmpty { context.getString(R.string.jetoverlay_notification_channel) }
        manager.createNotificationChannel(
            NotificationChannel(config.channelId, channelName, NotificationManager.IMPORTANCE_LOW)
        )

        val stopIntent = PendingIntent.getService(
            context,
            0,
            Intent(context, OverlayService::class.java).setAction(OverlayService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopAction = Notification.Action.Builder(
            null,
            context.getString(R.string.jetoverlay_notification_stop),
            stopIntent,
        ).build()

        val builder = Notification.Builder(context, config.channelId)
        // Tapping opens what the app configured, or else the app itself.
        val contentIntent = config.contentIntent
            ?: context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                PendingIntent.getActivity(
                    context,
                    0,
                    launch,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            }
        contentIntent?.let { builder.setContentIntent(it) }

        return builder
            .setContentTitle(config.title.ifEmpty { context.getString(R.string.jetoverlay_notification_title) })
            .setContentText(config.message.ifEmpty { context.getString(R.string.jetoverlay_notification_message) })
            .setSmallIcon(config.iconResId ?: android.R.drawable.ic_dialog_info)
            .addAction(stopAction)
            .build()
    }
}
