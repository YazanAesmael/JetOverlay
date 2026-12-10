# Permissions and Google Play

## What the library declares

The library's manifest adds these to your app:

- **`SYSTEM_ALERT_WINDOW`**, "Display over other apps." The user grants it in system settings. `OverlaySdk.canShow(context)` tells you whether it's granted, and `OverlaySdk.permissionIntent(context)` opens the screen where the user grants it. Check `canShow()` again when the user comes back to your app.
- **`FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE`**, for the service that owns the overlay windows. It's declared with `android:foregroundServiceType="specialUse"` and the subtype "Floating overlay window management".
- **`POST_NOTIFICATIONS`**, for the notification Android requires while that service runs. On Android 13+ your app asks for it at run time:

  ```kotlin
  val notificationPermission = rememberLauncherForActivityResult(
      ActivityResultContracts.RequestPermission()
  ) { granted -> /* overlays work either way */ }

  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
  }
  ```

  Overlays work without it, but the user then can't see the notification or its **Stop** action.

JetOverlay never asks for permissions itself; that stays in your app's hands.

## Before you publish on Google Play

- Apps that target Android 14 or higher declare their foreground service types in Play Console (App content, foreground service permissions). For `specialUse`, describe what your overlays do for the user and why they must stay on screen while other apps are used. Check Google's current policy for what reviewers expect; it changes over time.
- To describe your own use in the manifest, replace the subtype in your app's manifest:

  ```xml
  <service
      android:name="com.yazan.jetoverlay.service.OverlayService"
      android:foregroundServiceType="specialUse"
      tools:node="merge">
      <property
          android:name="android.content.pm.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
          android:value="Live score bubbles shown over other apps"
          tools:replace="android:value" />
  </service>
  ```

- Explain in your app why it asks to display over other apps before you send the user to the settings screen.

Removing any of these permissions with `tools:node="remove"` stops overlays from working: `show()` then sends `OverlayEvent.Failed` with `SERVICE_START_FAILED` and logs what's missing.

## Privacy and security

- **The service:** it isn't exported, so other apps can't start or stop it.
- **The notification:** its Stop action and its default tap action are immutable `PendingIntent`s for components of your own app.
- **Logs:** the library logs only overlay ids and reasons, never your payloads.
- **Saved positions:** with `rememberPositions`, overlay ids and their positions are saved in your app's private storage.
