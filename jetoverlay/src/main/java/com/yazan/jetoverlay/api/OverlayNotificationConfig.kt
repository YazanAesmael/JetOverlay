// jetoverlay/src/main/java/com/yazan/jetoverlay/api/OverlayNotificationConfig.kt

package com.yazan.jetoverlay.api

import android.app.PendingIntent
import androidx.annotation.DrawableRes

/**
 * Configuration for the Foreground Service Notification.
 *
 * Android requires a persistent notification for any service running in the foreground.
 * This class allows you to customize the appearance of that notification to match your app's branding.
 * The notification is shown while at least one overlay is on screen and has a Stop action that hides every overlay.
 *
 * Texts left empty (the default) use the library's strings, which follow the device language: "Overlay Active",
 * "Tap to manage active overlays" and "Overlay Service" in English. Apps can translate or replace them by defining
 * `jetoverlay_notification_title`, `jetoverlay_notification_message` and `jetoverlay_notification_channel` in their
 * own resources.
 *
 * @property title The title text of the notification (e.g., "Live Scores"). Empty uses the library's default.
 * @property message The body text of the notification (e.g., "Overlays are running"). Empty uses the library's default.
 * @property iconResId The resource ID for the small notification icon. If null, the system's information icon
 * (`android.R.drawable.ic_dialog_info`) is used, so set your own.
 * @property channelId The unique ID for the notification channel. Defaults to "overlay_service_channel".
 * @property channelName The user-visible name of the channel in System Settings. Empty uses the library's default.
 * @property contentIntent What tapping the notification does. If null (the default), it opens your app's launch
 * activity, where the user can manage the overlays. Create it with `PendingIntent.FLAG_IMMUTABLE`.
 */
public data class OverlayNotificationConfig(
    val title: String = "",
    val message: String = "",
    @DrawableRes val iconResId: Int? = null,
    val channelId: String = "overlay_service_channel",
    val channelName: String = "",
    val contentIntent: PendingIntent? = null,
) {
    /** The constructor of 1.2.x, kept so code compiled against it keeps working. */
    @Deprecated("Kept for binary compatibility with 1.2.x.", level = DeprecationLevel.HIDDEN)
    public constructor(
        title: String = "",
        message: String = "",
        @DrawableRes iconResId: Int? = null,
        channelId: String = "overlay_service_channel",
        channelName: String = "",
    ) : this(title, message, iconResId, channelId, channelName, contentIntent = null)

    /** The copy() of 1.2.x, kept so code compiled against it keeps working. */
    @Deprecated("Kept for binary compatibility with 1.2.x.", level = DeprecationLevel.HIDDEN)
    public fun copy(
        title: String = this.title,
        message: String = this.message,
        @DrawableRes iconResId: Int? = this.iconResId,
        channelId: String = this.channelId,
        channelName: String = this.channelName,
    ): OverlayNotificationConfig = copy(title, message, iconResId, channelId, channelName, contentIntent = contentIntent)
}
