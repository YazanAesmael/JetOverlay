# Changelog

All notable changes to JetOverlay are listed here. Versions follow the Git tags (no `v` prefix).

## 2.0.0 (not released yet)

### Upgrading from 1.x

Code compiled against 1.2.x keeps working: every public class, method and constructor of 1.2.2 is still there. Some behaviour changed on purpose; check these when you upgrade:

- **Window sizes are real dp.** `OverlayConfig.width` and `height` used to be applied as pixels. Fixed-size windows come out larger on most phones (see Changed).
- **Overlays stay on screen.** An overlay shown or dropped off screen is moved inside the safe area. Set `OverlayPositionConfig(keepOnScreen = false)` for the old freedom (at least 48 dp then stays visible).
- **The drag-to-dismiss zone is in dp** and measured where the target is drawn: a drop dismisses when the overlay's centre is within 88 dp of the target's centre (`catchRadius`).
- **The service is not restarted** by Android after your app's process dies, and stops as soon as no overlay is left.
- **The notification** has a Stop action that hides every overlay, and tapping it opens your app.
- **Dependencies:** the library no longer brings AppCompat, Material Components, Compose Material 3 or the Material icons. Add them to your app if it uses them.
- **From 1.1.x:** `OverlayDismissConfig.enabled` was renamed `deleteEnabled` in 1.2, and `dragEnabled` was added.

### Added
- `OverlaySdk.update(id, payload)` gives an overlay that is on screen a new payload. It returns `false` if no overlay with that id is active.
- The service notification has a **Stop** action that hides every overlay. Its label is the string resource `jetoverlay_notification_stop`, which apps can override.
- Unit tests for the drag-to-dismiss maths, window position clamping and the active-overlay registry.
- Instrumented smoke tests that show and hide real overlays on a device, for the library and the demo app.
- `./gradlew checkAll` runs every test (unit tests and lint, then the instrumented tests on a connected device).
- `jitpack.yml` pins JitPack to JDK 21, the JDK the project is built with.
- Each GitHub release has the demo app attached as an APK (`jetoverlay-demo-<version>.apk`), signed with the demo key. The release workflow runs `./gradlew check` before building it.
- `OverlayPositionConfig`, passed to `OverlaySdk.initialize(positionConfig = ...)`: `keepOnScreen` (default `true`) keeps overlays inside the screen's safe area, and `onRotation` chooses between keeping each overlay's relative place (default) and moving it back to its initial position when the screen rotates or changes size.
- `OverlayDismissConfig.catchRadius`, `feedbackRadius` and `bottomMargin`, in dp, to tune the drag-to-dismiss target.
- `OverlaySdk.events`: `Shown`, `Failed` (with an `OverlayFailureReason`), `Dismissed` (with `byUser`) and `Moved`.
- `OverlaySdk.canShow(context)` and `OverlaySdk.permissionIntent(context)` for the "Display over other apps" permission.
- `OverlaySdk.moveTo(id, x, y, animated)`, `getPosition(id)` and `hideAll()`.
- `OverlaySdk.show(context, config) { content }` shows an overlay with its own content, without a factory. `initialize()` can be called without a factory.
- `OverlayLogger` and `OverlaySdk.logger`, to send the library's log messages elsewhere.
- `OverlayNotificationConfig.contentIntent`, what tapping the notification opens.
- Edge docking: `OverlayPositionConfig(docking = OverlayDockConfig(peek, margin, inLandscape, overshoot))`.
- A magnetic dismiss target (`OverlayDismissConfig.magnetRadius` and `magnetStrength`), a colour for when an overlay is near it (`nearBackgroundColor`), and haptic feedback (`haptics`).
- `OverlayLimitConfig`, passed to `initialize(limitConfig = ...)`: at most `maxOverlays` at once, refusing new ones with `OverlayFailureReason.LIMIT_REACHED` or replacing the oldest.
- `OverlayPositionConfig.rememberPositions` saves each overlay's position on the device, and `OverlaySdk.clearSavedPositions(context, id)` forgets them.
- The public API is recorded in `jetoverlay/api/jetoverlay.api` and checked by `./gradlew check`; the library is built in Kotlin's explicit API mode.
- `./gradlew kotlinStyle` runs ktlint and detekt, and `./gradlew check` includes it; `./gradlew ktlintFormat` fixes what ktlint can.
- **Accessibility:** each draggable overlay has the accessibility actions "Dismiss" (when the dismiss target is enabled) and "Move left", "Move right", "Move up" and "Move down", so TalkBack users can dismiss and move overlays without dragging. With docking, moving left or right goes to that edge. An overlay's content is one accessibility node; buttons inside it stay separately focusable.
- `Modifier.overlayAccessibility(actions)` makes an element the overlay's one stop for TalkBack: it carries the overlay's actions together with your own. The `modifier` given to a content factory includes it, so a factory overlay users can tap is one stop with its click and the overlay's actions; for inline content, apply it to the element users tap.
- Every text the library shows is a string resource (`jetoverlay_*`), with a German translation. Apps can translate or replace any of them in their own resources.
- `OverlayConfig.shadow`: an `OverlayShadow` (shape, blur radius, colour, offset and spread) drawn by the library around the overlay's content, in the content's shape. Overlays have no shadow unless one is set. The window grows by the room the shadow needs, so it is never cut off at the window's edge; a fixed `width` and `height` stay the content's size.
- `OverlayConfig.scrim`: an `OverlayScrim` blocks the screen below the overlays while that overlay is shown, so no touch reaches the app below. Its colour is transparent by default and can dim the screen. The overlays themselves, the status bar and the navigation bar stay usable. Off unless set.

### Changed
- **Behaviour change: `OverlayConfig.width` and `height` are now real dp.** They used to be applied as pixels, so `200.dp` gave a 200 px window (about 76 dp on a 420 dpi phone). Windows with a fixed size now come out larger on most phones; if you tuned the numbers to the old behaviour, divide them by the screen density (for example `76.dp` instead of `200.dp` on a 420 dpi device).
- The overlay service is no longer restarted by Android after the app's process dies. Overlays live in memory and could not be restored anyway; the restarted service only left an empty notification.
- A dragged overlay now stays exactly under the finger. It used to fall behind by the touch slop and by up to a pixel per move.
- **Behaviour change: the drag-to-dismiss zone is now defined in dp** (a drop within 88 dp of the target's centre dismisses; the overlay starts to shrink within 150 dp). It used to be 350 px from a point 150 px above the bottom of the screen, which was too large on low-density screens and in landscape.
- **Behaviour change: overlays stay on screen.** An overlay shown at a position off screen is moved inside the safe area (clear of the system bars and cutouts), and one dropped partly off screen slides back. Set `OverlayPositionConfig(keepOnScreen = false)` to allow resting partly off screen; at least 48 dp then stays visible. While being dragged an overlay may hang over an edge, by the same 48 dp rule. The windows keep `FLAG_LAYOUT_NO_LIMITS`, so dragging over an edge is unchanged.
- When the screen rotates or changes size, each overlay keeps its relative place (an overlay docked to an edge stays docked) and stays on screen, instead of keeping its pixel position and possibly ending up off screen. A drag in progress continues from the overlay's new place.
- The dismiss target sits 40 dp above the navigation bar, centred on the screen, in every orientation.
- Draggable overlays are excluded from the system's edge gestures (Android 10+), so an overlay at a screen edge can be dragged instead of starting a back swipe.
- An animation of an overlay's position stops when the overlay is removed or the service stops.
- Overlay windows are added with a window context for overlays on Android 11+, so their size and density follow the display.
- Library diagnostics go to Logcat under the tag `JetOverlay` instead of `printStackTrace()`.
- `OverlayNotificationConfig`'s `title`, `message` and `channelName` default to empty, which uses the library's string resources: the same English texts as before, now translatable.
- The library no longer adds R8 keep rules to apps. It uses no reflection, and its service is kept through the manifest, so apps' R8 can remove and shorten the parts of the library they do not use.
- **Smaller footprint:** the library no longer depends on AppCompat, Material Components, Compose Material 3 or the Material icon libraries. It now uses only Compose runtime, UI, foundation and animation, Lifecycle and SavedState. An app that used any of the removed libraries without declaring them itself must now add them. The dismiss target's default X is drawn by the library and looks almost the same.
- An overlay that sizes itself to its content stays invisible until it has been laid out and placed with its real size, so it no longer shows for a moment in the wrong place (for example fully on screen before it docks).
- The README is rewritten around a new demo recording. The full configuration guide, permissions and Google Play, and troubleshooting moved to [`docs/`](docs/).
- The demo app is rewritten: chat heads, a live score, a stopwatch, an incoming call with a scrim and a mini player, a blank screen to see overlays over, behaviour switches and an event log.
- Internal refactor: the drag-to-dismiss maths, the active-overlay bookkeeping, the window positions, moving windows, the dismiss target, the gestures and the notification moved out of `OverlayService` into small classes, each with one job.

### Fixed
- Showing an overlay again with the same id now re-renders it with the new payload, as documented. The payload used to be read only once.
- Hiding one overlay and showing another in the same step no longer stops the service under the new overlay.
- After the app's process died, Android restarted the service with nothing to show and its notification stayed forever. The service now stops itself whenever it has no overlays.
- An overlay that cannot appear (overlay permission missing, window rejected, foreground service refused) is no longer reported as active. It is removed from `activeOverlays` and the reason is logged.
- `show()` called from the background on Android 12+ no longer throws `ForegroundServiceStartNotAllowedException` to the caller.
- If the app's manifest lacks what the foreground service needs (for example the `FOREGROUND_SERVICE_SPECIAL_USE` permission was removed), `show()` logs the problem and shows nothing, instead of the app being ended by Android a few seconds later.
- `show()` before `initialize()` now throws `IllegalStateException` at the call site instead of crashing later inside the service.
- With `dragEnabled = false`, touching an overlay no longer shows the dismiss target, and taps reach the content.
- Dropping an overlay on the dismiss target now dismisses it where the target is drawn. The drop used to be compared with a point about 240 px below the visible target on a typical phone (the overlay's window coordinates were compared with screen coordinates), so it often missed.
- Overlay windows now set `FLAG_NOT_TOUCH_MODAL`, so touches outside an overlay always reach the app below.
- Tapping the service notification did nothing. It now opens the app (or `contentIntent`).
- On Android 13+, overlays now follow a language the user chose for the app alone (per-app language), also when it changes while overlays are on screen; the notification is updated too. TalkBack is told the overlay's actions were renamed, so it offers them in the new language.
- With TalkBack, an overlay users can tap was two stops: the tap on the content, and the overlay's actions on an unlabelled stop around it. Actions an app set on its overlay content were not offered at all. Both are offered on one stop now (see `overlayAccessibility` above).
- Right after a rotation, an overlay could be placed from a measurement the system had not caught up with yet, and end up above the screen. Such measurements are now ignored. Overlay windows are added with a window context, which took its language from the device, so the library's texts and `stringResource` in overlay content were in the device's language.
- KDoc now matches the behaviour (the service stops after the last overlay is hidden; `initialize()` may be called again; the default dismiss icon is an X; the default notification icon).
