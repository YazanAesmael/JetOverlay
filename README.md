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

JetOverlay does not request permissions for you. Before showing an overlay, your app must be allowed to **display over other apps** (`SYSTEM_ALERT_WINDOW`). Without it, `show()` does not add the overlay: it never appears in `OverlaySdk.activeOverlays`, and the reason is logged under the tag `JetOverlay`. On Android 13+ you should also request `POST_NOTIFICATIONS`, so the foreground service notification is visible.

Call `show()` while your app is in the foreground. From Android 12, apps may not start a foreground service from the background; JetOverlay then logs the refusal and shows nothing instead of crashing. Calling `show()` before `initialize()` throws an `IllegalStateException`.

```kotlin
val context = LocalContext.current

Button(onClick = {
    if (Settings.canDrawOverlays(context)) {
        // Permission granted, show the overlay
        OverlaySdk.show(
            context = context,
            config = OverlayConfig(id = "chat_head_1", initialX = 100, initialY = 200)
        )
    } else {
        // Send the user to the "Display over other apps" settings screen
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                "package:${context.packageName}".toUri()
            )
        )
    }
}) {
    Text("Show Overlay")
}

```

To give an overlay that is on screen new data, call `OverlaySdk.update("chat_head_1", newPayload)` (or `show()` again with the same id); your content recomposes in the same window. To remove an overlay, call `OverlaySdk.hide("chat_head_1")`. When the last overlay is hidden, the service and its notification go away. The [`app`](app) module contains a complete working example, including the notification permission flow.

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

Android requires a persistent notification for foreground services. It is shown while at least one overlay is on screen, and its **Stop** action hides every overlay. You can customize the text and channel details. To translate the Stop label, override the string resource `jetoverlay_notification_stop` in your app.

```kotlin
OverlaySdk.initialize(
    notificationConfig = OverlayNotificationConfig(
        channelId = "my_overlay_channel",
        channelName = "Active Floating Widgets",
        title = "Widget Active",
        message = "Drag to move, drag to bottom to close",
        iconResId = R.drawable.ic_my_logo // Small icon; without it the system info icon is used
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
