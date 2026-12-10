# Configuration

Everything JetOverlay can be set up to do. The [README](../README.md) has the quick start; this page has every option.

- [Showing overlays](#showing-overlays)
- [Per-overlay options](#per-overlay-options)
- [Shadows and the scrim](#shadows-and-the-scrim)
- [The dismiss target](#the-dismiss-target)
- [The notification](#the-notification)
- [Positions and rotation](#positions-and-rotation)
- [Docking, magnet, haptics, limit and remembered positions](#docking-magnet-haptics-limit-and-remembered-positions)
- [Events and errors](#events-and-errors)
- [Logging](#logging)
- [Accessibility and translations](#accessibility-and-translations)

## Showing overlays

There are two ways to give an overlay its content.

**Inline content.** Pass a Composable to `show()`. No other setup is needed:

```kotlin
OverlaySdk.show(context, OverlayConfig(id = "timer", initialX = 40, initialY = 300)) {
    Timer()
}
```

**A factory and a payload.** When several overlays share one look and differ in their data, give `initialize()` a factory that draws an overlay from its id and payload. Do this once, usually in your `Application` class:

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OverlaySdk.initialize(
            notificationConfig = OverlayNotificationConfig(title = "Live scores"),
            factory = { modifier, id, payload -> ScoreBubble(modifier, payload as Score) },
        )
    }
}

// Later, from an activity or screen:
OverlaySdk.show(context, OverlayConfig(id = "match_42", initialX = 0, initialY = 400), payload = score)
OverlaySdk.update("match_42", newScore) // The same window recomposes with the new payload
```

Apply the `modifier` to your content's root. `update()` returns `false` if no overlay with that id is active; it doesn't apply to overlays shown with inline content. Showing an id that's already on screen replaces its content or payload, and keeps the overlay where it is.

`initialize()` is also where the notification, the dismiss target, positions and the overlay limit are configured. All of them are optional.

Call `show()` while your app is in the foreground. From Android 12, apps may not start a foreground service from the background; JetOverlay then reports the refusal (see [Events and errors](#events-and-errors)) and shows nothing, instead of crashing. Overlays live in your app's process: if Android ends the process, they're gone.

`OverlaySdk.hide(id)` removes one overlay and `OverlaySdk.hideAll()` removes all of them. When the last overlay is gone, the service and its notification go away. `OverlaySdk.activeOverlays` is a `StateFlow` of the overlays on screen, and `OverlaySdk.isOverlayActive(id)` checks one.

## Per-overlay options

```kotlin
OverlaySdk.show(
    context = context,
    payload = VideoData(url = "..."),
    config = OverlayConfig(
        id = "video_player",  // Unique id; showing the same id again updates it
        initialX = 50,        // Pixels from the left edge of the overlay area
        initialY = 50,        // Pixels from the top of the overlay area (below the status bar)
        width = 240.dp,       // Optional fixed size in dp; leave both out to fit the content
        height = 136.dp,
        shadow = null,        // See below
        scrim = null,         // See below
    ),
)
```

An `initialX` or `initialY` that would put the overlay off screen is corrected (see [Positions and rotation](#positions-and-rotation)), so `initialX = Int.MAX_VALUE` places it at the right edge.

A window that fits its content is at most about 320 dp wide, because Android measures such windows with its preferred dialog width. Give a wider overlay a fixed `width`.

## Shadows and the scrim

**Shadows.** An overlay window is only as big as its content, so a shadow drawn by the content itself is cut off at the window's edge and looks like a box. Let the library draw it instead:

```kotlin
OverlayConfig(
    id = "chat",
    shadow = OverlayShadow(
        shape = CircleShape,                     // The overlay's shape (default: rounded, 16 dp)
        radius = 14.dp,                          // Blur (default: 12 dp)
        color = Color.Black.copy(alpha = 0.35f), // Default: black at 30 %
        offset = DpOffset(0.dp, 4.dp),           // Default: 4 dp down
        spread = 0.dp,                           // Grows (or, negative, shrinks) the shadow
    ),
)
```

The shadow is drawn around the content, in the content's shape. The window grows by the room the shadow needs on every side (blur + spread + offset), so the shadow fades out before the window's edge. A fixed `width` and `height` stay the content's size. Positions, keep-on-screen and docking apply to the larger window, so the content sits that room away from the screen's edge. Overlays have no shadow unless you set one, and showing an overlay again with a different shadow updates it.

**The scrim.** An overlay with a scrim blocks the screen below the overlays while it's shown:

```kotlin
OverlayConfig(id = "call", scrim = OverlayScrim(color = Color.Black.copy(alpha = 0.5f)))
```

A layer covers the whole screen below every overlay and takes all touches, so the app below gets none. Its colour is transparent by default, which only blocks touches; a translucent colour dims the screen too. The overlays, including ones shown later, still take touches. The status bar, the navigation bar and their gestures stay usable, so the user can always go home or back, or tap Stop in the notification. The layer goes away with the last overlay that has a scrim; while several are shown, the most recent one's colour is used. Use it for an overlay the user should deal with first, like an incoming call.

## The dismiss target

Dragging an overlay shows a target at the bottom of the screen; dropping the overlay on it dismisses the overlay.

```kotlin
OverlaySdk.initialize(
    dismissConfig = OverlayDismissConfig(
        deleteEnabled = true,                // false: no target, overlays can't be dismissed by dragging
        dragEnabled = true,                  // false: overlays are locked in place and your content gets every touch
        icon = Icons.Filled.Delete,          // Any ImageVector; null (the default) draws an X
        iconColor = Color.White,
        backgroundColor = Color(0x80000000), // Normal background
        activeBackgroundColor = Color.Red,   // While the overlay is over the target
        size = 60.dp,                        // The target circle
        catchRadius = 88.dp,                 // A drop closer than this to the target's centre dismisses
        feedbackRadius = 150.dp,             // Closer than this, the overlay shrinks and fades as a warning
        bottomMargin = 40.dp,                // Gap between the target and the navigation bar
    ),
    // ...
)
```

All distances are in dp, so the target is just as easy to hit on every screen and in landscape. The drop is measured against where the target is actually drawn. The magnet, the colour while an overlay is near and haptics are described [below](#docking-magnet-haptics-limit-and-remembered-positions).

## The notification

Android requires a notification while a foreground service runs. It's shown while at least one overlay is on screen, and its **Stop** action hides every overlay. Tapping it opens your app.

```kotlin
OverlaySdk.initialize(
    notificationConfig = OverlayNotificationConfig(
        channelId = "my_overlay_channel",
        channelName = "Floating widgets",
        title = "Widget active",
        message = "Drag to move, drag to the bottom to close",
        iconResId = R.drawable.ic_my_logo, // Small icon; without it the system info icon is used
        contentIntent = myPendingIntent,    // What a tap opens; null (the default) opens your app's launch activity
    ),
    // ...
)
```

Texts you leave out use the library's own, which follow the app's language (see [Accessibility and translations](#accessibility-and-translations)).

## Positions and rotation

Overlays are kept inside the screen's safe area, clear of the status bar, the navigation bar and display cutouts. You choose how strictly, and what happens when the screen rotates or changes size (foldables, display size changes):

```kotlin
OverlaySdk.initialize(
    positionConfig = OverlayPositionConfig(
        keepOnScreen = true, // Overlays stay fully on screen; one dropped partly off screen slides back
        onRotation = OverlayRotationBehavior.KEEP_RELATIVE_POSITION, // Or RESET_TO_INITIAL
    ),
    // ...
)
```

With `keepOnScreen = false`, an overlay may rest partly off screen, but at least 48 dp of it always stays on screen so it can be grabbed again. `KEEP_RELATIVE_POSITION` keeps each overlay in the same relative place after a rotation; one at the right edge stays at it. `RESET_TO_INITIAL` moves each overlay back to its `initialX` and `initialY`.

Overlays can be moved from code. `moveTo` uses the same coordinates as `initialX` and `initialY`, and keeps the overlay on screen as configured:

```kotlin
OverlaySdk.moveTo("chat_head_1", x = 0, y = 0, animated = true) // false if the overlay is not active
val position = OverlaySdk.getPosition("chat_head_1")            // OverlayPosition(x, y), or null
```

## Docking, magnet, haptics, limit and remembered positions

These are all off by default.

**Docking.** Overlays at rest sit against the nearer side edge, like chat heads. After a drop they slide there with a small overshoot. They dock again after a resize, a rotation or `moveTo` (whose `x` picks the side).

```kotlin
positionConfig = OverlayPositionConfig(
    docking = OverlayDockConfig(
        peek = 48.dp,        // Only 48 dp stays on screen; null (the default) keeps the whole overlay visible
        margin = 0.dp,       // Gap to the edge when fully visible
        inLandscape = true,  // false: dock only in portrait
        overshoot = true,
    ),
)
```

At least 48 dp of a docked overlay stays on screen. Draggable overlays are excluded from the system's edge gestures (Android 10+), so a docked overlay can be grabbed at the edge without starting a back swipe.

**Magnet, target colours and haptics.**

```kotlin
dismissConfig = OverlayDismissConfig(
    magnetRadius = 150.dp,                   // Closer than this, the overlay is pulled toward the target
    magnetStrength = 0.6f,                   // 0 = no pull, 1 = lands on the target's centre
    nearBackgroundColor = Color(0xFFFFA000), // Target colour while an overlay is near it
    haptics = true,                          // Feedback on drag start, over the target and on drop
)
```

Haptics use the system's touch feedback, so they follow the user's settings and need no permission.

**Overlay limit.**

```kotlin
limitConfig = OverlayLimitConfig(maxOverlays = 3, whenFull = OverlayLimitBehavior.REPLACE_OLDEST)
```

With `REJECT` (the default `whenFull`), a show over the limit sends `OverlayEvent.Failed` with `LIMIT_REACHED`. With `REPLACE_OLDEST`, the oldest overlay is dismissed (`byUser = false`) to make room. Showing an id that's already on screen never counts as a new overlay.

**Remembering positions.** With `OverlayPositionConfig(rememberPositions = true)`, each overlay's position is saved on the device when it comes to rest. An overlay shown again with the same id starts where it was, even after the app restarts, adapted to the current screen and kept on it. `OverlaySdk.clearSavedPositions(context)` forgets them all; pass an id to forget one.

## Events and errors

`OverlaySdk.events` tells you what happens to your overlays. Collect it before calling `show()`; events are not replayed.

```kotlin
lifecycleScope.launch {
    OverlaySdk.events.collect { event ->
        when (event) {
            is OverlayEvent.Shown -> { }                       // The window is on screen
            is OverlayEvent.Failed -> showError(event.reason)  // Nothing was shown; event.message says why
            is OverlayEvent.Dismissed -> if (event.byUser) { } // Dropped on the target, or the notification's Stop
            is OverlayEvent.Moved -> savePosition(event.id, event.x, event.y)
        }
    }
}
```

`Failed.reason` is one of `PERMISSION_MISSING`, `SERVICE_START_NOT_ALLOWED` (called from the background on Android 12+), `SERVICE_START_FAILED`, `WINDOW_ADD_FAILED` and `LIMIT_REACHED`. [Troubleshooting](troubleshooting.md) says what to do about each. `Moved` is sent at most about ten times a second during a drag, and once when the overlay comes to rest. `Dismissed.byUser` is `false` for `hide()`, `hideAll()` and when the system stops the service.

A mistake in your code, such as `show()` without content before `initialize()` was given a factory, throws `IllegalStateException` where you call it. A failure at run time never throws: the overlay isn't added to `activeOverlays`, `OverlayEvent.Failed` is sent, and the reason is logged.

## Logging

The library logs to Logcat under the tag `JetOverlay`. To send its messages elsewhere, set your own logger. The messages never contain your payloads.

```kotlin
OverlaySdk.logger = object : OverlayLogger {
    override fun debug(message: String) = Timber.d(message)
    override fun warn(message: String, throwable: Throwable?) = Timber.w(throwable, message)
    override fun error(message: String, throwable: Throwable?) = Timber.e(throwable, message)
}
```

## Accessibility and translations

Every draggable overlay offers accessibility actions that do what the gestures do: **Dismiss** (when the dismiss target is on; it sends `Dismissed` with `byUser = true`) and **Move left**, **Move right**, **Move up** and **Move down**. A move goes 64 dp and is kept on screen as configured; with docking, left and right move the overlay to that edge. The text inside the overlay is read as its description; add `Modifier.semantics { contentDescription = "..." }` to describe it in your own words.

For TalkBack, each overlay should be one stop that offers everything. `Modifier.overlayAccessibility()` puts the overlay's actions on the element it's applied to, together with your own:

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

- **Content users can tap** (`Card(onClick = ...)`, `Modifier.clickable`): apply `overlayAccessibility()` to that element. Without it, TalkBack offers the tap on the element and the overlay's actions on a separate, unlabelled stop around it.
- **Content from a factory** needs nothing: the `modifier` passed to your factory already includes `overlayAccessibility()`. Apply it to the element users tap; add your own actions with `modifier.overlayAccessibility(actions)`.
- **Your own actions:** pass them to `overlayAccessibility(actions)`. Actions set with `Modifier.semantics { customActions = ... }` inside an overlay aren't offered by TalkBack.
- **Content that's only text and images** needs nothing: the overlay is one stop with its text as the description.

The library's texts and `stringResource` in overlay content follow the app's language. That includes a language the user picks for your app alone (Android 13+), and a change while overlays are on screen. The notification follows too.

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
