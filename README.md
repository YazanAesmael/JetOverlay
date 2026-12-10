# JetOverlay 🚀

[![](https://jitpack.io/v/YazanAesmael/JetOverlay.svg)](https://jitpack.io/#YazanAesmael/JetOverlay)
![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)
![API](https://img.shields.io/badge/API-26%2B-brightgreen.svg)

**JetOverlay** is a modern, lightweight Android library built entirely with **Jetpack Compose**. It allows you to easily display floating overlay windows (like Chat Heads or Bubbles) over other apps, managing the complex `WindowManager` and foreground-service lifecycle for you. Granting the required permissions stays in your app's hands (see [Quick Start](#-quick-start)).

## ✨ Features

* **100% Jetpack Compose:** Write your overlay UI using standard Composable functions.
* **Draggable Overlays:** Drag overlays anywhere on screen, with an option to lock them in place.
* **Lifecycle Aware:** Automatically handles `ViewModelStore` and `LifecycleOwner` for your overlays, preventing memory leaks.
* **Drag-to-Dismiss:** Built-in "Trash Can" target to easily close overlays by dragging them to the bottom.
* **Customizable:** Control notification channels, dismiss targets, and overlay configuration with a simple API.
* **Optional extras:** Edge docking, a magnetic dismiss target, haptics, an overlay limit and remembered positions.
* **Observable:** Events for overlays shown, moved, dismissed by the user or failing, and control from code with `moveTo` and `hideAll`.
* **Accessible:** TalkBack users can dismiss and move overlays with accessibility actions, and every text can be translated.
* **Small:** Depends only on Compose (runtime, UI, foundation, animation), Lifecycle and SavedState, and adds no R8 keep rules to your app.
* **Manifest Ready:** The library declares `SYSTEM_ALERT_WINDOW`, the foreground service and `POST_NOTIFICATIONS`. Your app still has to ask the user to grant them (Quick Start shows how).
* **Android 14 Ready:** Compliant with the latest Foreground Service policies.

## 📱 Demo

https://github.com/user-attachments/assets/cf25213e-fc61-42c8-bfa7-6d7de557eb32

## 📦 Installation

Add the repository to your root `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

```

Add the dependency to your app's `build.gradle.kts`:

```kotlin
dependencies {
    implementation("com.github.YazanAesmael:JetOverlay:1.2.2")
}

```

---

## 🚀 Quick Start

### 1. Let your app display over other apps

JetOverlay does not request permissions for you. Before showing an overlay, your app must be allowed to **display over other apps** (`SYSTEM_ALERT_WINDOW`). `OverlaySdk.canShow(context)` tells you whether `show()` can display an overlay right now, and `OverlaySdk.permissionIntent(context)` opens the settings screen where the user grants it.

```kotlin
val context = LocalContext.current

if (!OverlaySdk.canShow(context)) {
    Button(onClick = { context.startActivity(OverlaySdk.permissionIntent(context)) }) {
        Text("Allow display over other apps")
    }
}
```

Check `canShow()` again when the user comes back to your app. On Android 13+ also ask for `POST_NOTIFICATIONS`, so the notification that keeps the overlays alive is visible. Overlays work without it, but the user then cannot see the notification or its **Stop** action:

```kotlin
val notificationPermission = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
) { granted -> /* overlays work either way */ }

if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
}
```

### 2. Show an overlay

Pass the overlay's content to `show()`. No other setup is needed:

```kotlin
OverlaySdk.show(context, OverlayConfig(id = "timer", initialX = 40, initialY = 300)) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); seconds++ } }
    Text("$seconds s", Modifier.background(Color.White, CircleShape).padding(16.dp))
}
```

The user can drag it, and drop it on the trash can at the bottom of the screen to close it. Your code can call `OverlaySdk.hide("timer")`, or `OverlaySdk.hideAll()` to remove every overlay. When the last overlay is gone, the service and its notification go away. Showing the same id again replaces the content.

Call `show()` while your app is in the foreground. From Android 12, apps may not start a foreground service from the background; JetOverlay then reports the refusal (see [Events](#5-events)) and shows nothing instead of crashing. The content lives only in memory: if Android ends your app's process, the overlay is gone, like every overlay.

### 3. Overlays driven by data

When several overlays share one look and differ in their data, give `initialize()` a factory that draws an overlay from its id and payload, usually in your `Application` class. `initialize()` is also where the notification, the dismiss target and the optional features are configured (see [Detailed Customization](#-detailed-customization)).

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OverlaySdk.initialize(
            notificationConfig = OverlayNotificationConfig(title = "Live scores"),
            factory = { modifier, id, payload ->
                ScoreBubble(modifier, payload as Score)
            }
        )
    }
}

// Later, from an activity or screen:
OverlaySdk.show(context, OverlayConfig(id = "match_42", initialX = 0, initialY = 400), payload = score)
OverlaySdk.update("match_42", newScore) // The same window recomposes with the new payload
```

Apply the `modifier` to your content's root. `update()` returns `false` if no overlay with that id is active; it does not apply to overlays shown with inline content. The [`app`](app) module is a complete example with every feature, including the permission flows.

---

## 🎨 Detailed Customization

### 1. Drag-to-Dismiss (Trash Can)

By default, dragging an overlay to the bottom of the screen shows a "Trash Can" icon. You can fully customize this behavior in the `initialize` method.

```kotlin
OverlaySdk.initialize(
    // ... other configs
    dismissConfig = OverlayDismissConfig(
        deleteEnabled = true,               // Set false to hide the trash can / disable drag-to-dismiss
        dragEnabled = true,                 // Set false to lock overlays in place; your content then gets every touch
        icon = Icons.Filled.Delete,         // Any ImageVector; null (the default) draws an X
        iconColor = Color.White,            // Icon tint
        backgroundColor = Color(0x80000000),// Normal background (semi-transparent black)
        activeBackgroundColor = Color.Red,  // Background when hovering (ready to delete)
        size = 60.dp,                       // Size of the target circle (default: 60.dp)
        catchRadius = 88.dp,                // A drop closer than this to the target's centre dismisses
        feedbackRadius = 150.dp,            // Closer than this, the overlay shrinks and fades as a warning
        bottomMargin = 40.dp                // Gap between the target and the navigation bar
    )
)

```

All distances are in dp, so the target is just as easy to hit on every screen and in landscape. The drop is measured against where the target is actually drawn.

### 2. Notifications

Android requires a persistent notification for foreground services. It is shown while at least one overlay is on screen, and its **Stop** action hides every overlay. Tapping the notification opens your app; pass `contentIntent` to open something else. You can customize the text and channel details. Texts you leave out use the library's own, which follow the device language (see [Accessibility and translations](#8-accessibility-and-translations)).

```kotlin
OverlaySdk.initialize(
    notificationConfig = OverlayNotificationConfig(
        channelId = "my_overlay_channel",
        channelName = "Active Floating Widgets",
        title = "Widget Active",
        message = "Drag to move, drag to bottom to close",
        iconResId = R.drawable.ic_my_logo, // Small icon; without it the system info icon is used
        contentIntent = myPendingIntent     // What a tap opens; null (the default) opens your app's launch activity
    ),
    // ...
)

```

### 3. Per-Overlay Configuration

When calling `OverlaySdk.show()`, you can pass specific configurations for that window instance.

```kotlin
OverlaySdk.show(
    context = context,
    payload = VideoData(url = "..."), // Pass data to your Composable
    config = OverlayConfig(
        id = "video_player",          // Unique ID; showing the same ID again updates its payload
        initialX = 50,        // Pixels from the left edge of the overlay area
        initialY = 50,        // Pixels from the top of the overlay area (below the status bar)
        width = 200.dp,       // Optional: fixed window size in dp (omit to fit the content)
        height = 120.dp
    )
)

```

An `initialX` or `initialY` that would put the overlay off screen is corrected (see below), so `initialX = Int.MAX_VALUE` docks it to the right edge.

### 4. Position and Rotation

Overlays are kept inside the screen's safe area: clear of the status bar, the navigation bar and display cutouts. You choose how strictly, and what happens when the screen rotates or changes size (foldables, display size changes).

```kotlin
OverlaySdk.initialize(
    // ...
    positionConfig = OverlayPositionConfig(
        keepOnScreen = true,  // Overlays stay fully on screen; one dropped partly off screen slides back
        onRotation = OverlayRotationBehavior.KEEP_RELATIVE_POSITION // Or RESET_TO_INITIAL
    )
)

```

With `keepOnScreen = false`, an overlay may rest partly off screen, but at least 48 dp of it always stays on screen so it can be grabbed again. `KEEP_RELATIVE_POSITION` keeps each overlay in the same relative place after a rotation: one docked to the right edge stays docked to it. `RESET_TO_INITIAL` moves each overlay back to its `initialX` and `initialY`.

Overlays can also be moved from code. `moveTo` uses the same coordinates as `initialX` and `initialY`, and keeps the overlay on screen as configured above:

```kotlin
OverlaySdk.moveTo("chat_head_1", x = 0, y = 0, animated = true) // false if the overlay is not active
val position = OverlaySdk.getPosition("chat_head_1")            // OverlayPosition(x, y), or null
```

### 5. Events

`OverlaySdk.events` tells you what happens to your overlays. Collect it before calling `show()`; events are not replayed.

```kotlin
lifecycleScope.launch {
    OverlaySdk.events.collect { event ->
        when (event) {
            is OverlayEvent.Shown -> { }                       // The window is on screen
            is OverlayEvent.Failed -> showError(event.reason)  // Nothing was shown; event.message says why
            is OverlayEvent.Dismissed -> if (event.byUser) { } // Dropped on the trash can, or the notification's Stop
            is OverlayEvent.Moved -> savePosition(event.id, event.x, event.y)
        }
    }
}
```

`Failed.reason` is one of `PERMISSION_MISSING`, `SERVICE_START_NOT_ALLOWED` (called from the background on Android 12+), `SERVICE_START_FAILED`, `WINDOW_ADD_FAILED` and `LIMIT_REACHED` (see [Optional features](#7-optional-features)). [Troubleshooting](#-troubleshooting) says what to do about each. `Moved` is sent at most about ten times a second during a drag, and once when the overlay comes to rest. `Dismissed.byUser` is `false` for `hide()`, `hideAll()` and when the system stops the service.

**Errors:** a mistake in your code, such as `show()` without content before `initialize()` was given a factory, throws `IllegalStateException` where you call it. A failure at run time never throws: the overlay is not added to `activeOverlays`, `OverlayEvent.Failed` is sent, and the reason is logged.

### 6. Logging

The library logs to Logcat under the tag `JetOverlay`. To send its messages elsewhere, set your own logger; the messages never contain your payloads.

```kotlin
OverlaySdk.logger = object : OverlayLogger {
    override fun debug(message: String) = Timber.d(message)
    override fun warn(message: String, throwable: Throwable?) = Timber.w(throwable, message)
    override fun error(message: String, throwable: Throwable?) = Timber.e(throwable, message)
}
```

### 7. Optional features

These are all off by default.

**Docking.** Overlays at rest sit against the nearer side edge, like chat heads. After a drop they slide there with a small overshoot. They dock again after a resize, a rotation or `moveTo` (whose `x` picks the side).

```kotlin
positionConfig = OverlayPositionConfig(
    docking = OverlayDockConfig(
        peek = 48.dp,         // Only 48 dp stays on screen; null (the default) keeps the whole overlay visible
        margin = 0.dp,        // Gap to the edge when fully visible
        inLandscape = true,   // Set false to dock only in portrait
        overshoot = true
    )
)
```

At least 48 dp of a docked overlay stays on screen. Draggable overlays are excluded from the system's edge gestures (Android 10+), so a docked overlay can be grabbed at the edge without starting a back swipe.

**Magnet, target colours and haptics.**

```kotlin
dismissConfig = OverlayDismissConfig(
    magnetRadius = 150.dp,                   // Closer than this, the overlay is pulled toward the target
    magnetStrength = 0.6f,                   // 0 = no pull, 1 = lands on the target's centre
    nearBackgroundColor = Color(0xFFFFA000), // Target colour while an overlay is near it
    haptics = true                           // Feedback on drag start, over the target and on drop
)
```

Haptics use the system's touch feedback, so they follow the user's settings and need no permission.

**Overlay limit.**

```kotlin
limitConfig = OverlayLimitConfig(maxOverlays = 3, whenFull = OverlayLimitBehavior.REPLACE_OLDEST)
```

With `REJECT` (the default `whenFull`), a show over the limit sends `OverlayEvent.Failed` with `LIMIT_REACHED`. With `REPLACE_OLDEST`, the oldest overlay is dismissed (`byUser = false`) to make room. Showing an id that is already on screen never counts as a new overlay.

**Remembering positions.** With `OverlayPositionConfig(rememberPositions = true)`, each overlay's position is saved on the device when it comes to rest. An overlay shown again with the same id starts where it was, even after the app restarts, adapted to the current screen and kept on it. `OverlaySdk.clearSavedPositions(context)` forgets them all; pass an id to forget one.

### 8. Accessibility and translations

Every draggable overlay offers accessibility actions that do what the gestures do: **Dismiss** (when the dismiss target is on; sends `Dismissed` with `byUser = true`) and **Move left**, **Move right**, **Move up** and **Move down**. A move goes 64 dp, kept on screen as configured; with docking, left and right move the overlay to that edge. The text inside the overlay is read as its description; add `Modifier.semantics { contentDescription = "..." }` to describe it in your own words.

For TalkBack, each overlay should be one stop that offers everything. `Modifier.overlayAccessibility()` puts the overlay's actions on the element it is applied to, together with your own:

```kotlin
OverlaySdk.show(context, OverlayConfig(id = "chat", initialX = 0, initialY = 600)) {
    val openChat = CustomAccessibilityAction("Open chat") { openChat(); true }
    Box(
        Modifier
            .size(56.dp)
            .semantics { contentDescription = "Chat with Sam, 2 unread" }
            .overlayAccessibility(listOf(openChat)) // Open chat, Dismiss, Move left, ...
            .clickable { openChat() }
    ) { Avatar() }
}
```

* **Content users can tap** (`Card(onClick = ...)`, `Modifier.clickable`): apply `overlayAccessibility()` to that element. Without it, TalkBack offers the tap on the element and the overlay's actions on a separate, unlabelled stop around it.
* **Content from a factory** needs nothing: the `modifier` passed to your factory already includes `overlayAccessibility()`. Apply it to the element users tap; add your own actions with `modifier.overlayAccessibility(actions)`.
* **Your own actions**: pass them to `overlayAccessibility(actions)`. Actions set with `Modifier.semantics { customActions = ... }` inside an overlay are not offered by TalkBack.
* Content that is only text and images needs nothing: the overlay is one stop with its text as the description.

The library's texts and `stringResource` in overlay content follow the app's language, also a language the user picks for the app alone (Android 13+) and a change while overlays are on screen; the notification follows too.

Every text the library shows is a string resource, with English and German built in. To translate one or use your own words, define a string with the same name in your app's resources (for example in `values-fr/strings.xml`):

| Resource | English |
|---|---|
| `jetoverlay_notification_title` | Overlay Active (when `OverlayNotificationConfig.title` is empty) |
| `jetoverlay_notification_message` | Tap to manage active overlays (when `message` is empty) |
| `jetoverlay_notification_channel` | Overlay Service (when `channelName` is empty) |
| `jetoverlay_notification_stop` | Stop |
| `jetoverlay_dismiss_target` | Dismiss overlay |
| `jetoverlay_action_dismiss` | Dismiss |
| `jetoverlay_action_move_left`, `_right`, `_up`, `_down` | Move left, Move right, Move up, Move down |

---

## 🛡️ Permissions and Play Store

The library's manifest adds these to your app:

* `SYSTEM_ALERT_WINDOW`, "Display over other apps". The user grants it in system settings; see [Quick Start](#1-let-your-app-display-over-other-apps).
* `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE`, for the service that owns the overlay windows. It is declared with `android:foregroundServiceType="specialUse"` and the subtype "Floating overlay window management".
* `POST_NOTIFICATIONS`, for the notification Android requires while that service runs. On Android 13+ your app asks for it at run time.

Before you publish on Google Play:

* Apps that target Android 14 or higher declare their foreground service types in Play Console (App content, foreground service permissions). For `specialUse`, describe what your overlays do for the user and why they must stay on screen while other apps are used. Check Google's current policy for what reviewers expect; it changes over time.
* To describe your own use in the manifest, replace the subtype in your app's manifest:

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

* Explain in your app why it asks to display over other apps before sending the user to the settings screen.

Removing any of these permissions with `tools:node="remove"` stops overlays from working: `show()` then sends `OverlayEvent.Failed` with `SERVICE_START_FAILED` and logs what is missing.

The service is not exported, so other apps cannot start or stop it. The notification's Stop action and its default tap action are immutable `PendingIntent`s for components of your own app. The library logs only overlay ids and reasons, never your payloads. With `rememberPositions`, overlay ids and their positions are saved in your app's private storage.

---

## 🧰 Troubleshooting

Collect [`OverlaySdk.events`](#5-events) and watch Logcat for the tag `JetOverlay`; each failure says why nothing was shown.

**The overlay does not appear.**
* `Failed` with `PERMISSION_MISSING`: the user has not allowed "Display over other apps". `OverlaySdk.canShow()` is `false`; send them to `OverlaySdk.permissionIntent()`.
* `Failed` with `SERVICE_START_NOT_ALLOWED`: `show()` was called while your app was in the background (Android 12+). Call it from an activity that is in the foreground, or while another of your overlays is on screen.
* `Failed` with `SERVICE_START_FAILED` and a log line such as `the app's manifest does not declare android.permission.FOREGROUND_SERVICE_SPECIAL_USE` or `OverlayService must keep android:foregroundServiceType="specialUse"`: your app's manifest removed or changed what the library declares. The library checks this before starting the service, because Android ends an app whose foreground service fails to start.
* `Failed` with `LIMIT_REACHED`: an `OverlayLimitConfig` with `REJECT` is full.
* Nothing at all happens: an `IllegalStateException` was thrown where you called `show()`, for example `show()` without content before `initialize()` was given a factory.

**The overlays disappear on their own.**
* Overlays live in your app's process. When Android ends the process, for example to free memory, they are gone and are not restored. Show them again when your app next runs.
* Some phones (several Xiaomi, Huawei, Oppo, Vivo and Samsung models) stop background apps aggressively, even with a foreground service. Users can exempt your app in its battery settings ("No restrictions", "Don't optimise", "Autostart"); [dontkillmyapp.com](https://dontkillmyapp.com) lists the steps per brand.
* When something outside the library stops the service, each overlay sends `Dismissed` with `byUser = false`.

**The notification is not visible.** On Android 13+ the user has not granted `POST_NOTIFICATIONS`. The overlays still work, but the user cannot see the notification or use its Stop action.

**The overlay is hidden on some screens.** Android hides overlays from other apps over some system screens, such as permission dialogs, and apps can ask Android to hide them over their own screens (for example banking apps). They come back when the user leaves those screens.

**Dragging from the very bottom of the screen goes home.** With gesture navigation, Android keeps a strip along the bottom edge for its own gestures, and apps cannot take it over. Grab the overlay a little higher. The left and right edges are not affected: draggable overlays are excluded from the back gesture there.

---

## 🧑🏻‍💻 Contributing

Contributions are welcome. [`CONTRIBUTING.md`](CONTRIBUTING.md) explains how to build the project, run the tests and style checks, and what a pull request needs. [`RELEASING.md`](RELEASING.md) describes how releases are made.

## 🤝 Support & Community

Join the conversation! We want to hear from you.

* **💬 [Discussions](https://github.com/YazanAesmael/JetOverlay/discussions):** Ask questions, share ideas, or show off what you've built.
* **🐛 [Issues](https://github.com/YazanAesmael/JetOverlay/issues):** Report bugs or request specific features.
* **📰 [Medium](https://medium.com/@yazanaesmael/stop-fighting-windowmanager-build-android-floating-windows-with-jetpack-compose-c9ebfaf4afc2):** Build Android Floating Windows with Jetpack Compose.
* **⭐ Star this repo:** It helps the project grow!


---

## 📄 License

Distributed under the Apache License 2.0. See [`LICENSE`](LICENSE) for the full text.

```
Copyright 2026 Yazan Aesmael

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

---
