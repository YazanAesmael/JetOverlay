# Changelog

All notable changes to JetOverlay are listed here. Versions follow the Git tags (no `v` prefix).

## Unreleased

### Added
- `OverlaySdk.update(id, payload)` gives an overlay that is on screen a new payload. It returns `false` if no overlay with that id is active.
- The service notification has a **Stop** action that hides every overlay. Its label is the string resource `jetoverlay_notification_stop`, which apps can override.
- Unit tests for the drag-to-dismiss maths, window position clamping and the active-overlay registry.
- Instrumented smoke tests that show and hide real overlays on a device, for the library and the demo app.
- `./gradlew checkAll` runs every test (unit tests and lint, then the instrumented tests on a connected device).
- `jitpack.yml` pins JitPack to JDK 21, the JDK the project is built with.

### Changed
- **Behaviour change: `OverlayConfig.width` and `height` are now real dp.** They used to be applied as pixels, so `200.dp` gave a 200 px window (about 76 dp on a 420 dpi phone). Windows with a fixed size now come out larger on most phones; if you tuned the numbers to the old behaviour, divide them by the screen density (for example `76.dp` instead of `200.dp` on a 420 dpi device).
- The overlay service is no longer restarted by Android after the app's process dies. Overlays live in memory and could not be restored anyway; the restarted service only left an empty notification.
- A dragged overlay now stays exactly under the finger. It used to fall behind by the touch slop and by up to a pixel per move.
- Library diagnostics go to Logcat under the tag `JetOverlay` instead of `printStackTrace()`.
- Internal refactor: the drag-to-dismiss maths and the active-overlay bookkeeping moved out of `OverlayService` into small classes so they can be tested.

### Fixed
- Showing an overlay again with the same id now re-renders it with the new payload, as documented. The payload used to be read only once.
- Hiding one overlay and showing another in the same step no longer stops the service under the new overlay.
- After the app's process died, Android restarted the service with nothing to show and its notification stayed forever. The service now stops itself whenever it has no overlays.
- An overlay that cannot appear (overlay permission missing, window rejected, foreground service refused) is no longer reported as active. It is removed from `activeOverlays` and the reason is logged.
- `show()` called from the background on Android 12+ no longer throws `ForegroundServiceStartNotAllowedException` to the caller.
- If the app's manifest lacks what the foreground service needs (for example the `FOREGROUND_SERVICE_SPECIAL_USE` permission was removed), `show()` logs the problem and shows nothing, instead of the app being ended by Android a few seconds later.
- `show()` before `initialize()` now throws `IllegalStateException` at the call site instead of crashing later inside the service.
- With `dragEnabled = false`, touching an overlay no longer shows the dismiss target, and taps reach the content.
- KDoc now matches the behaviour (the service stops after the last overlay is hidden; `initialize()` may be called again; the default dismiss icon is an X; the default notification icon).
