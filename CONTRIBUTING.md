# Contributing

Pull requests and issues are welcome.

1. **Read the license.** Steadfast Launcher is licensed under [PolyForm Shield 1.0.0](LICENSE.md). You may use, modify and contribute, but you may not use the code to build a product that competes with Steadfast Launcher.
2. **Accept the [CLA](CLA.md).** Opening a pull request means You agree to it. Please tick the box in the PR template.
3. **Keep it minimal.** The app is deliberately small and calm. A good change removes friction or fixes a bug. Features that add noise, ads, tracking or accounts will not be merged.
4. **Before you push:** `./gradlew testDebugUnitTest lintDebug assembleDebug` must pass. CI also runs the UI tests on emulators.
5. **Fix a bug, add a test.** A bug fix should come with a test that fails without it. See [the Testing page on the wiki](https://github.com/spignelon/steadfast-launcher/wiki/Testing).

## Building

Requirements: JDK 17 and the Android SDK (platform 37.1, build-tools 36+).

```bash
./gradlew assembleDebug      # debug APK in app/build/outputs/apk/debug
./gradlew testDebugUnitTest  # JVM unit and property tests
./gradlew connectedDebugAndroidTest  # Compose UI and storage tests, needs an emulator
./gradlew lintDebug          # Android lint
```

## Code style

Kotlin official style. Compose UI lives in `app/src/main/java/app/steadfast/launcher/ui`, data and policy code in `data/`, and models in `model/`. Pure logic (limits, timers, search) gets unit tests.
