# Contributing to JetOverlay

Thank you for helping. This page explains how to build the project, run its checks, and what a pull request needs.

## Building

- JDK 21 and the Android SDK (compile SDK 36). Android Studio's bundled JDK works.
- The project has two modules: `jetoverlay`, the library, and `app`, a demo that uses every feature.

## Checks

```bash
./gradlew check            # Unit tests, Android lint, ktlint, detekt and the public API check. No device needed.
./gradlew connectedCheck   # Instrumented tests on a connected device or emulator (API 26+).
./gradlew checkAll         # Both of the above.
```

Faster runs while you work:

```bash
./gradlew :jetoverlay:testDebugUnitTest          # Library unit tests, a few seconds
./gradlew :jetoverlay:connectedDebugAndroidTest  # Library device tests
./gradlew kotlinStyle                            # ktlint and detekt only
./gradlew ktlintFormat                           # Fix what ktlint can fix
```

The instrumented tests grant the "display over other apps" and notification permissions to their own package through the shell, so the device needs no manual setup. They show and hide real overlays and inject touches, so keep the device unlocked and leave it alone while they run. One test turns the screen to landscape and back, and puts the device's own rotation settings back when it ends. The demo app's tests uninstall the demo afterwards.

## Style

Formatting follows [`.editorconfig`](.editorconfig) and is checked by ktlint; detekt looks for common problems. Findings that existed when these tools were added are listed in `config/ktlint/baseline.xml` and `config/detekt/baseline.xml`. New code must pass without adding to them. If you fix something listed there, remove its line.

## Public API

The library's public API is recorded in [`jetoverlay/api/jetoverlay.api`](jetoverlay/api/jetoverlay.api), and `check` fails when it changes. If you changed the API on purpose, run `./gradlew :jetoverlay:apiDump` and commit the new file with your change, so reviewers see the change.

Code compiled against an earlier release must keep working:

- Do not remove or change a public signature. Add a new one and deprecate the old one with `@Deprecated(ReplaceWith(...))`.
- Adding a parameter to a public `data class` changes its constructor and `copy`. Keep the old ones as overloads with `@Deprecated(level = DeprecationLevel.HIDDEN)`, as `OverlayDismissConfig` and `OverlayNotificationConfig` do.
- The library is built in Kotlin's explicit API mode: every public declaration states its visibility.

## Pull requests

- One change per pull request, with a description of the problem, what changed, and how you tested it.
- `./gradlew check` passes. If you changed anything that runs on a device (windows, touches, the service), `./gradlew connectedCheck` passes too; say which device and Android version you used.
- New behaviour comes with tests: unit tests for logic, instrumented tests for what needs a real window.
- Add a line to [`CHANGELOG.md`](CHANGELOG.md) under the newest heading. Mark behaviour changes clearly.
- Update the README when you change what users of the library do or see.
- Errors follow one rule: a mistake in the calling code throws `IllegalStateException` where it is made; a failure at run time never throws, sends `OverlayEvent.Failed` and is logged.

Releases are described in [`RELEASING.md`](RELEASING.md).
