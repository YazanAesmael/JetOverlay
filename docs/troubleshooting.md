# Troubleshooting

Collect [`OverlaySdk.events`](configuration.md#events-and-errors) and watch Logcat for the tag `JetOverlay`. Each failure says why nothing was shown.

## The overlay doesn't appear

- **`Failed` with `PERMISSION_MISSING`:** the user hasn't allowed "Display over other apps". `OverlaySdk.canShow()` is `false`; send them to `OverlaySdk.permissionIntent()`.
- **`Failed` with `SERVICE_START_NOT_ALLOWED`:** `show()` was called while your app was in the background (Android 12+). Call it from an activity that's in the foreground, or while another of your overlays is on screen.
- **`Failed` with `SERVICE_START_FAILED`** and a log line such as `the app's manifest does not declare android.permission.FOREGROUND_SERVICE_SPECIAL_USE` or `OverlayService must keep android:foregroundServiceType="specialUse"`: your app's manifest removed or changed what the library declares (see [Permissions](permissions.md)). The library checks this before starting the service, because Android ends an app whose foreground service fails to start.
- **`Failed` with `LIMIT_REACHED`:** an `OverlayLimitConfig` with `REJECT` is full.
- **Nothing at all happens:** an `IllegalStateException` was thrown where you called `show()`, for example `show()` without content before `initialize()` was given a factory.

## The overlays disappear on their own

- Overlays live in your app's process. When Android ends the process, for example to free memory, they're gone and aren't restored. Show them again when your app next runs.
- Some phones (several Xiaomi, Huawei, Oppo, Vivo and Samsung models) stop background apps aggressively, even with a foreground service. Users can exempt your app in its battery settings ("No restrictions", "Don't optimise", "Autostart"); [dontkillmyapp.com](https://dontkillmyapp.com) lists the steps per brand.
- When something outside the library stops the service, each overlay sends `Dismissed` with `byUser = false`.

## Other problems

**The notification isn't visible.** On Android 13+ the user hasn't granted `POST_NOTIFICATIONS`. The overlays still work, but the user can't see the notification or use its Stop action.

**The overlay is hidden on some screens.** Android hides overlays from other apps over some system screens, such as permission dialogs. Apps can also ask Android to hide them over their own screens (banking apps, for example). They come back when the user leaves those screens.

**Dragging from the very bottom of the screen goes home.** With gesture navigation, Android keeps a strip along the bottom edge for its own gestures, and apps can't take it over. Grab the overlay a little higher. The left and right edges aren't affected, because draggable overlays are excluded from the back gesture there.

**A wide overlay is cut down to about 320 dp.** A window that fits its content is measured with Android's preferred dialog width, which is about 320 dp on most phones. Give the overlay a fixed `width` in its `OverlayConfig`.

**A shadow looks like a box.** The window ends where its content ends, so a shadow drawn by the content (for example `Modifier.shadow`) is cut off at the window's edge. Set `OverlayConfig.shadow` instead; the library makes room for it (see [Shadows and the scrim](configuration.md#shadows-and-the-scrim)).
