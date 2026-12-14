# Testing

Three layers, from fast to realistic. All of them run in CI on every push and pull request.

| Layer | Where | Runs on | What it covers |
|---|---|---|---|
| Unit tests | `app/src/test` | JVM, about 20 s | Policy and data code: the wait before a new app can be added, backup read/merge/restore, profile schedules, search, timers, weather parsing, settings compatibility, theme import |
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

- Nothing reaches the home screen, a shortcut slot or a gesture before its wait (2 days at least) is over, and never without the person accepting it, whatever the
  timings, and moving the wall clock forward inside one boot changes nothing.
- A restore over an existing install can only keep or remove access. The wait for new apps never gets shorter, a request
  already waiting is never replaced, and everything new starts its full wait at the moment of the restore.
- Reading any text, however damaged, returns a result and never throws.

## The app guard and usage timer

The rules are plain Kotlin in `app/src/main/.../guard` so they are tested without a phone:

- `GuardPolicy` (who is chosen, what is closed, the launch pass, hand-offs): `GuardPolicyTest`, and `GuardInvariantsTest` runs
  random event streams to check that only an unchosen, launchable activity is ever closed and a pass is used once.
- `DayWindow` and `UsageDay` (when "today" starts, splitting time across the day start, DST and time zone changes, the clock
  moving back): `DayWindowTest`, `UsageDayTest` and the same invariants on random zones and start times.
- Backup rules for the new settings (a restore can only make the guard stricter): `GuardBackupTest`.
- On a device: `TimerBubbleTest` (drag, edges, readable text colour) and `StayOnTrackTest` (the onboarding switches).

The service itself only runs once the user switches it on in Accessibility settings, so it is checked by hand on an emulator
before a release. With the debug build as the home app and the service on (`adb shell settings put secure
enabled_accessibility_services app.steadfast.launcher.debug/app.steadfast.launcher.guard.GuardService`), the debug build logs
every decision under the tag `SteadfastGuard` (`adb logcat -s SteadfastGuard`):

1. Open an app you didn't choose (`adb shell monkey -p <package> -c android.intent.category.LAUNCHER 1`): it closes within
   about a second and a toast names it. Chosen apps, Settings, the dialer and apps opened from the Steadfast home screen open.
2. With another home app set, nothing is closed.
3. With the timer on for an app: it shows and counts, hides on the home screen and on the lock screen, keeps its place after a
   drag, and starts again at zero when the clock passes the "new day starts at" time (`adb root`, then
   `settings put global auto_time 0` and `date MMDDhhmmYYYY.ss`).

### Bedtime lock

- Rules (`data/BedtimePolicy.kt`, `GuardPolicy.rules`/`mayStay`): `BedtimePolicyTest`, `BedtimeInvariantsTest` (a minute-by-minute
  comparison of what counts as loosening, "no allowed change ever frees a minute of an active bedtime", only essentials and
  extras survive a bedtime and Settings is closed), `BedtimeBackupTest`, `BedtimePageNoteTest`. On a device: `BedtimeScreenTest`.
- By hand on an emulator (debug build as home app, service on, Bedtime on with two extra apps):
  1. `adb root`, `settings put global auto_time 0`, `date 121423572026.00` (23:57). Turning bedtime on now should ask first.
     Switching it off or removing a day should be refused with a toast; an earlier start should be accepted.
  2. With Chrome open, at 00:00 it is closed within a second and the home screen becomes the bedtime list.
  3. Phone, Messages, Contacts, Clock and the two extras open (from the list and with `monkey`); every other app, and Settings,
     is closed with a toast naming the time it opens again. A ringing alarm (set one with the screen off) and `am start -a
     android.intent.action.DIAL` are not closed.
  4. `date 121506592026.40` (06:59): at 07:00 the normal home screen is back and everything opens.

### Safe web

- Logic (all JVM): `safeweb/dns/*Test` (`DomainFilterTest` also checks a real snapshot of the list kept in `src/test/resources`: known adult sites blocked, about 85 popular sites
  not), `HostsParserTest`, `BlocklistTest` (download, size checks, keep-the-old-list, only https GitHub raw), `UpstreamClientTest` (real loopback servers), `SafeWebPolicyTest`, `SafeWebInvariantsTest` (random action sequences: nothing weaker
  without 7 days and a confirmation), `SafeWebBackupTest`, and the "Safe web is down" cases in `GuardPolicyTest`.
- By hand on an emulator (debug build; `adb shell appops set app.steadfast.launcher.debug ACTIVATE_VPN allow` skips the VPN dialog, or
  leave it to see the real one):
  1. Settings > Stay on track > Safe web > Allow the filter (it downloads the list first; the emulator needs internet; the stored list is
     `files/safeweb/list.bin`, delete it to see the "waiting for its list" path). `adb shell ping -c1 <name>`: an adult site gives "unknown host", `wikipedia.org`
     resolves, `www.google.com` resolves to `forcesafesearch.google.com` (Family-friendly) or to itself (Adult sites only),
     `use-application-dns.net` and `dns.google` fail, `ping 8.8.8.8` gets nothing, `nc 1.1.1.1 443` is refused.
  2. `adb shell appops set app.steadfast.launcher.debug ACTIVATE_VPN deny` (another VPN taking over): after about 20 s the home screen
     becomes "Safe web is off", Chrome opened with `monkey` is closed, **Fix it** > Start the filter brings it back.
  3. Private DNS: `settings put global private_dns_mode hostname` and `private_dns_specifier family.adguard-dns.com`. Safe web switches on;
     `dns.google` as the specifier closes the apps after 20 s; back to the right host and it recovers.
  4. The 7 days: request "Turn Safe web off", `adb reboot`, `adb root`, `settings put global auto_time 0`, `date 122220352026.00`
     (a week and a day later): the request is "Ready" and Confirm turns it off.
  5. Strict (the emulator needs no accounts): `adb shell dpm set-device-owner
     app.steadfast.launcher.debug/app.steadfast.launcher.safeweb.SafeWebAdminReceiver`, then "Turn on Strict". `pm uninstall` fails with
     DELETE_FAILED_DEVICE_POLICY_MANAGER, `dumpsys user` lists the `no_*` restrictions, `dumpsys device_policy` shows always-on VPN and the
     uninstall block. Request "Leave Strict", reboot, jump the clock, Confirm: `dpm list-owners` says "no owners" and the filter keeps running.
     Debug builds keep adb (release builds also add DISALLOW_DEBUGGING_FEATURES).
  6. Debug-only shortcuts: `adb shell am broadcast -n app.steadfast.launcher.debug/app.steadfast.launcher.debug.DebugSafeWebReceiver -a
     app.steadfast.launcher.debug.SAFEWEB_START --es level FAMILY` (and `..._STOP`, and `..._RELEASE`, which drops Strict on an emulator without the 7 days).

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

## The wait before a new app can be added

By hand on an emulator (debug build as the home app, `pm grant app.steadfast.launcher.debug android.permission.POST_NOTIFICATIONS`):
1. At setup, step "Your apps", use `+` and `-` for the wait (2 to 30 days). Finish setup, then Settings > Home apps and tick two apps.
2. Each shows "Ready in 2d 23h" and nothing is added. The delay follows the wall clock only after a reboot, so request, `adb reboot`, wait,
   `adb root`, `settings put global auto_time 0`, then `date MMDDhhmmCCYY.ss` to just before and then just after the wait.
3. After the wait: a notification per app ("... is ready to add") with Add and Decline, and Settings shows "Waiting to be added" with the
   same two buttons. The apps are NOT on home until Add is tapped. Add puts the app on home, Decline drops the request, and either one
   removes the notification. In `settings.json` the requests show `notified: true`.
4. Settings > Wait for new apps: "One more day" and "A week more" raise the wait at once; there is no way to shorten it.
