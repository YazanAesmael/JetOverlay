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

### 1. Initialize the SDK

Initialize the SDK in your `Application` class. This is where you define your global configuration and the factory that renders your content.

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        
        OverlaySdk.initialize(
            notificationConfig = OverlayNotificationConfig(
                title = "My App Overlay",
                message = "Tap to manage active overlays"
            ),
            // Define how to render content based on an ID
            factory = { modifier, id, payload ->
                MyOverlayContent(modifier, id, payload)
            }
        )
    }
}

// Your Composable Content
@Composable
fun MyOverlayContent(modifier: Modifier, id: String, payload: Any?) {
    Card(
        shape = CircleShape,
        // Apply the SDK-provided modifier to your root layout
        modifier = modifier.size(60.dp),
        elevation = CardDefaults.cardElevation(8.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text("☘️")
        }
    }
}

```

### 2. Request Permissions & Show Overlay

JetOverlay does not request permissions for you. Before showing an overlay, your app must be allowed to **display over other apps** (`SYSTEM_ALERT_WINDOW`). `OverlaySdk.canShow(context)` tells you whether `show()` can display an overlay right now, and `OverlaySdk.permissionIntent(context)` opens the settings screen where the user grants it.

```kotlin
val context = LocalContext.current

Button(onClick = {
    if (OverlaySdk.canShow(context)) {
        OverlaySdk.show(
            context = context,
            config = OverlayConfig(id = "chat_head_1", initialX = 100, initialY = 200)
        )
    } else {
        // Send the user to the "Display over other apps" screen; check canShow() again when they come back
        context.startActivity(OverlaySdk.permissionIntent(context))
    }
}) {
    Text("Show Overlay")
}

```

On Android 13+ also ask for `POST_NOTIFICATIONS`, so the notification that keeps the overlays alive is visible. Overlays work without it, but the user then cannot see the notification or its **Stop** action:

```kotlin
val notificationPermission = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
) { granted -> /* overlays work either way */ }

if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
}
```

Call `show()` while your app is in the foreground. From Android 12, apps may not start a foreground service from the background; JetOverlay then reports the refusal (see [Events](#5-events)) and shows nothing instead of crashing.

To give an overlay that is on screen new data, call `OverlaySdk.update("chat_head_1", newPayload)` (or `show()` again with the same id); your content recomposes in the same window. To remove an overlay, call `OverlaySdk.hide("chat_head_1")`, or `OverlaySdk.hideAll()` to remove every overlay. When the last overlay is hidden, the service and its notification go away. The [`app`](app) module contains a complete working example, including the notification permission flow.

### 3. Inline content (no factory)

If your overlays have little in common, pass each one's content to `show()` directly instead of branching on the id in one factory. The content can keep and observe its own state:

```kotlin
OverlaySdk.show(context, OverlayConfig(id = "timer", initialX = 40, initialY = 300)) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); seconds++ } }
    Text("$seconds s")
}
```

Inline content needs no `initialize()` call (call `initialize()` without a factory to change the notification or dismiss settings). Showing the same id again replaces the content; `update()` does not apply to it. The content lives only in memory: if Android ends your app's process, the overlay is gone, like every overlay.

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
        icon = Icons.Filled.Delete,         // Use your own icon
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

Android requires a persistent notification for foreground services. It is shown while at least one overlay is on screen, and its **Stop** action hides every overlay. Tapping the notification opens your app; pass `contentIntent` to open something else. You can customize the text and channel details. To translate the Stop label, override the string resource `jetoverlay_notification_stop` in your app.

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

`Failed.reason` is one of `PERMISSION_MISSING`, `SERVICE_START_NOT_ALLOWED` (called from the background on Android 12+), `SERVICE_START_FAILED` and `WINDOW_ADD_FAILED`. `Moved` is sent at most about ten times a second during a drag, and once when the overlay comes to rest. `Dismissed.byUser` is `false` for `hide()`, `hideAll()` and when the system stops the service.

**Errors:** a mistake in your code, such as `show()` with a payload before `initialize()` was given a factory, throws `IllegalStateException` where you call it. A failure at run time never throws: the overlay is not added to `activeOverlays`, `OverlayEvent.Failed` is sent, and the reason is logged.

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

---

## 🧑🏻‍💻 Contributing

Contributions are welcome!

1. Fork the Project
2. Create your Feature Branch (`git checkout -b feature/AmazingFeature`)
3. Commit your Changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to the Branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

### Running the tests

The project builds with JDK 21. Please make sure the tests pass before opening a pull request:

```bash
./gradlew check            # JVM unit tests and lint for the library and the demo app (no device needed)
./gradlew connectedCheck   # instrumented tests on a connected device or emulator (API 26+)
./gradlew checkAll         # both of the above
```

The instrumented tests grant the "display over other apps" and notification permissions to their own package through the shell, so the device needs no manual setup. They show and hide real overlays and inject touches, so keep the device unlocked and leave it alone while they run. One test turns the screen to landscape and back; it restores the device's own rotation settings when it ends.

The library's public API is recorded in [`jetoverlay/api/jetoverlay.api`](jetoverlay/api/jetoverlay.api), and `check` fails if it changes. If you changed the API on purpose, run `./gradlew :jetoverlay:apiDump` and commit the new file with your change.

For quick runs of the library alone, use `./gradlew :jetoverlay:testDebugUnitTest` (JVM tests, a few seconds) and `./gradlew :jetoverlay:connectedDebugAndroidTest` (device tests).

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
