# Changelog

All notable changes to JetOverlay are listed here. Versions follow the Git tags (no `v` prefix).

## Unreleased

### Added
- Unit tests for the drag-to-dismiss maths, window position clamping and the active-overlay registry.
- Instrumented smoke tests that show and hide real overlays on a device, for the library and the demo app.
- `./gradlew checkAll` runs every test (unit tests and lint, then the instrumented tests on a connected device).
- `jitpack.yml` pins JitPack to JDK 21, the JDK the project is built with.

### Changed
- Internal refactor only: the drag-to-dismiss maths and the active-overlay bookkeeping moved out of `OverlayService` into small classes so they can be tested. No change in behaviour.
