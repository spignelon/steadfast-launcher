# Testing

Three layers, from fast to realistic. All of them run in CI on every push and pull request.

| Layer | Where | Runs on | What it covers |
|---|---|---|---|
| Unit tests | `app/src/test` | JVM, about 20 s | Policy and data code: the 7 + 3 day rule, the app limit lock, backup read/merge/restore, profile schedules, search, timers, weather parsing, settings compatibility, theme import |
| Property tests | `app/src/test` (`*InvariantsTest`) | JVM | The same rules on hundreds of random inputs: random clocks and clock jumps, random settings pairs, awkward text, damaged files |
| Instrumented tests | `app/src/androidTest` | Emulator (API 26 and 34 in CI) | Compose UI behaviour, the storage layer on a real file system, and that the app starts and survives recreation |

## Running them

```bash
./gradlew testDebugUnitTest                         # unit and property tests
./gradlew createDebugUnitTestCoverageReport         # coverage: app/build/reports/coverage/test/debug/index.html
./gradlew connectedDebugAndroidTest                 # needs a running emulator or device
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.steadfast.launcher.ui.TouchBlockingTest
```

`connectedDebugAndroidTest` installs the debug app and removes it afterwards, which also wipes its data on that device.
Use an emulator, not your own phone.

## Property tests

`Gen` (in `app/src/test/.../data/Gen.kt`) builds random settings from a seed. Every failure message starts with
`seed N`, so a failing case is reproduced by running that one seed. The important invariants:

- Nothing reaches the home screen, a shortcut slot or a gesture before 7 days plus the confirmation plus 3 days, whatever the
  timings, and moving the wall clock forward inside one boot changes nothing.
- A restore over an existing install can only keep or remove access. No limit rises, "no count" is never switched on, a request
  already waiting is never replaced, and everything new starts its full wait at the moment of the restore.
- Reading any text, however damaged, returns a result and never throws.

## What is not covered

Coverage from the unit tests is high for the logic packages (`data`, `model`, `timer`) and near zero for the Compose screens,
because screens need a device. The instrumented tests cover the pieces that have broken before (touch handling over a
page, text layout in wide fonts, buttons at large text sizes, the storage layer, start-up) rather than every screen. Launching
other apps, pinned-shortcut hand-off from a browser and the default-home-app role depend on the system and are checked by hand
on an emulator before a release (see the release checklist in the notes below).

## Adding a test for a bug

Every bug fixed should come with a test that fails without the fix. Pick the lowest layer that can show it:

1. Logic bug: a unit test, or a new invariant in a property test.
2. Layout or touch bug: a Compose test in `app/src/androidTest/.../ui` (`createComposeRule`, wrap in
   `SteadfastTheme(ThemeSettings())` when the code reads the palette).
3. Needs the real app: put it in `LaunchSmokeTest`.

Before a release, in addition to CI: build the signed APK, install it on an emulator, finish onboarding, open an app and a
shortcut, and press Home from inside a page.
