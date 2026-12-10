# JetOverlay

[![JitPack](https://jitpack.io/v/YazanAesmael/JetOverlay.svg)](https://jitpack.io/#YazanAesmael/JetOverlay)
![API 26+](https://img.shields.io/badge/API-26%2B-brightgreen.svg)
![Jetpack Compose](https://img.shields.io/badge/Jetpack-Compose-4285F4.svg)
![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)

**Floating windows for Android, written in Jetpack Compose.** Chat heads, live scores, timers, mini players, call screens: anything you can draw in a Composable can float over other apps. JetOverlay takes care of the `WindowManager`, the foreground service, dragging and dismissing, lifecycles and configuration changes, so you only write the UI.

<p align="center">
  <img src="docs/demo.gif" width="300" alt="The JetOverlay demo: chat heads, a live score, a stopwatch and a mini player floating over a blank screen, dragged, docked, dismissed and scattered, then an incoming call that dims the screen.">
</p>

## Highlights

- **Just Compose.** Pass a Composable to `show()`. State, `ViewModel`s, `remember` and animations work as usual.
- **Drag, dock, dismiss.** Overlays can be dragged and dropped on a dismiss target. Optionally, they snap to the screen edge and the target pulls them in like a magnet, with haptics.
- **Shadows and a scrim.** Each overlay can have a shadow in its own shape. A scrim dims the screen below an overlay and blocks touches to it.
- **Updated live.** `update(id, payload)` recomposes the same window with new data.
- **In your control.** Overlays can be moved from code, and positions can be remembered between launches. You can cap the number of overlays and collect events for everything that happens.
- **Safe by default.** Overlays stay clear of the status bar, the navigation bar and cutouts, and keep their place across rotations and foldables. If something fails, you get an event and a log line instead of a crash.
- **Accessible.** TalkBack can move and dismiss overlays, and every text the library shows can be translated.
- **Small.** It depends only on Compose, Lifecycle and SavedState, and adds no R8 rules to your app.

## Installation

Add JitPack to your `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

Then add the dependency to your app's `build.gradle.kts`:

```kotlin
dependencies {
    implementation("com.github.YazanAesmael:JetOverlay:2.0.0")
}
```

JetOverlay needs `minSdk` 26 and your app's Compose setup. Upgrading from 1.x? Code built against 1.2.x keeps compiling, but some behaviour changed. The [changelog](CHANGELOG.md) lists what to check.

## Quick start

**1. Ask for the permission.** Overlays need the user to allow "Display over other apps". JetOverlay tells you whether it's granted and opens the right settings screen:

```kotlin
val context = LocalContext.current
if (!OverlaySdk.canShow(context)) {
    Button(onClick = { context.startActivity(OverlaySdk.permissionIntent(context)) }) {
        Text("Allow display over other apps")
    }
}
```

On Android 13+, also ask for `POST_NOTIFICATIONS`, so the user can see the overlay's notification and its Stop button. See [Permissions](docs/permissions.md).

**2. Show an overlay.** Call `show()` from your app while it's in the foreground:

```kotlin
OverlaySdk.show(context, OverlayConfig(id = "timer", initialX = 0, initialY = 400)) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); seconds++ } }
    Text("$seconds s", Modifier.background(Color.White, CircleShape).padding(16.dp))
}
```

**3. Hide it.** Users can drag it to the target at the bottom of the screen. From code, call `OverlaySdk.hide("timer")`, or `OverlaySdk.hideAll()` for every overlay. Once the last overlay is gone, the service and its notification stop.

## A tour

### Overlays drawn from data

When many overlays share one look, register a factory once, usually in your `Application`. Then show them with a payload, and update it while they're on screen:

```kotlin
OverlaySdk.initialize(
    notificationConfig = OverlayNotificationConfig(title = "Live scores"),
    factory = { modifier, id, payload -> ScoreCard(modifier, payload as Score) },
)

OverlaySdk.show(context, OverlayConfig(id = "match_42"), payload = score)
OverlaySdk.update("match_42", newScore) // The same window recomposes
```

### Size, shadow and scrim

```kotlin
OverlayConfig(
    id = "call",
    initialX = 0,
    initialY = 400,
    width = 320.dp, // Optional fixed size; leave it out to fit the content
    shadow = OverlayShadow(shape = RoundedCornerShape(28.dp), radius = 14.dp),
    scrim = OverlayScrim(color = Color.Black.copy(alpha = 0.5f)),
)
```

- **Shadow:** drawn by the library in the overlay's shape. The window grows to make room for it, so it's never cut off at the window's edge.
- **Scrim:** while this overlay is on screen, the screen below it is dimmed and gets no touches. The overlays themselves, the status bar and the navigation bar keep working.

Both are off unless you set them.

### Dragging, docking and dismissing

```kotlin
OverlaySdk.initialize(
    dismissConfig = OverlayDismissConfig(magnetRadius = 150.dp, haptics = true),
    positionConfig = OverlayPositionConfig(docking = OverlayDockConfig(), rememberPositions = true),
    limitConfig = OverlayLimitConfig(maxOverlays = 3, whenFull = OverlayLimitBehavior.REPLACE_OLDEST),
    factory = { modifier, id, payload -> ChatHead(modifier, payload as Contact) },
)
```

Docking snaps overlays to the nearer edge, the magnet pulls them onto the dismiss target, and remembered positions survive app restarts. You can also turn dragging off, or change the target's look and size.

### Control and events

```kotlin
OverlaySdk.moveTo("chat_sam", x = 0, y = 600, animated = true)

OverlaySdk.events.collect { event ->
    when (event) {
        is OverlayEvent.Shown -> { }
        is OverlayEvent.Moved -> savePosition(event.id, event.x, event.y)
        is OverlayEvent.Dismissed -> if (event.byUser) markClosed(event.id)
        is OverlayEvent.Failed -> showError(event.reason) // For example PERMISSION_MISSING
    }
}
```

`OverlaySdk.activeOverlays` is a `StateFlow` of what's on screen.

### Accessibility

Each overlay offers Dismiss and Move actions to TalkBack. Apply `Modifier.overlayAccessibility()` to the element users tap, so the overlay stays one TalkBack stop with all its actions. Content from a factory already gets this through its `modifier`. The library's texts follow your app's language, and you can replace any of them.

**The full guide** to every option is in [docs/configuration.md](docs/configuration.md).

## Try the demo

The [`app`](app) module is the demo shown above, and every feature is in it. Install it from the [latest release](https://github.com/YazanAesmael/JetOverlay/releases/latest) (`jetoverlay-demo-<version>.apk`), or build it yourself:

```bash
./gradlew :app:installDebug
```

## Documentation

- [Configuration](docs/configuration.md): every option for the notification, the dismiss target, positions, docking, shadows, the scrim, limits, events, logging, accessibility and translations.
- [Permissions and Google Play](docs/permissions.md): what the library declares, and what to tell Play Console.
- [Troubleshooting](docs/troubleshooting.md): what to do when an overlay doesn't appear or goes away.
- [Changelog](CHANGELOG.md): what changed in each version, and how to upgrade from 1.x.

## Contributing

Contributions are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains how to build the project, run the tests and the style checks, and what a pull request needs. [RELEASING.md](RELEASING.md) describes how releases are made.

Questions and ideas go to [Discussions](https://github.com/YazanAesmael/JetOverlay/discussions), and bugs to [Issues](https://github.com/YazanAesmael/JetOverlay/issues). For the background story, read [Stop fighting WindowManager](https://medium.com/@yazanaesmael/stop-fighting-windowmanager-build-android-floating-windows-with-jetpack-compose-c9ebfaf4afc2) on Medium.

## License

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
