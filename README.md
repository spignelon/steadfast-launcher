# Steadfast Launcher

A calm, minimalist Android launcher for the apps you actually need. Built from scratch in Kotlin and Jetpack Compose. No ads, no trackers, no accounts.

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="Home screen">
  <img src="docs/screenshots/cards.png" width="23%" alt="Tasks, notes and timer cards">
  <img src="docs/screenshots/settings.png" width="23%" alt="Settings">
  <img src="docs/screenshots/appearance.png" width="23%" alt="Themes and backgrounds">
</p>

> Status: v1.1. Every feature below is built, tested on Android 8.0 and Android 16 emulators, and released as a signed APK on the Releases page.

## Idea

Most minimalist launchers cap your home screen at a fixed number of apps. Steadfast lets *you* choose the number (3–30), or just pick the apps you want with no count, then holds you to it: **adding an app takes 7 days, then 3 more once you confirm**, and raising the limit is locked for 7 days. Removing things is always instant. An office worker might want Teams, Outlook and a few personal apps; a trader might want something else. The limit is yours, and the friction is deliberate.

## Features

Available now:
- Single-screen home with a large clock and date; tap the clock for alarms, tap the date for your calendar app
- Configurable app limit (or no count at all) with a 7-day raise lock, plus an emergency unlock that makes you wait 10 minutes
- **10-day delay for anything that adds access**: a new home app, or a new app behind the clock, calendar, weather or a gesture, waits 7 days, then you confirm, then it waits 3 more. You can cancel any time, or start the 7 days over. Removing an app is instant
- **Arrange home apps** by dragging them into the order you want (Settings > Arrange home apps)
- Phone, search and camera in a bottom bar, and a one-tap **focus mode** that hides apps you marked as distracting
- Fuzzy search over the apps on your home screen only. It is not a way to reach apps you haven't chosen
- 10 themes (Midnight AMOLED, Nord, Dracula, Gruvbox, Catppuccin, Rosé Pine, Paper, Sand, Glass, Material You), custom accent, three clock styles, adjustable app-list typography
- Collapsible **Tasks** (swipe to complete or delete with Undo, due dates) and **Notes** (pin, share, export as Markdown or text), as one scrolling page or as swipeable tabs
- **Stopwatch** with laps, **countdown timer**, and **Pomodoro** (25/5, 50/10, 90/20 or custom) that keep running and alert you even when the app is closed
- **Profiles** (Work, Personal, Trading and more), each with its own apps, limit and hidden-in-focus list. Switch from chips on the home screen, or set a day-and-time schedule that switches for you
- **Mindful pause**: a 5, 10 or 30 second breathing countdown before chosen apps open. Set it per app, with "Not now" always available
- **Focus mode** with a per-profile hidden-apps list and a status line on the home screen; rename any app from its long-press menu
- **Weather and air quality** under the clock, from Open-Meteo (no account or key). Tap it to open your weather app (chosen in settings, or found automatically); touch and hold refreshes. Pick a city or use one-shot approximate location. °C/°F and US/European AQI. Tap the line to open your weather app (chosen in settings, or found automatically); touch and hold refreshes
- **Choose your clock and calendar apps**: the clock opens the app you pick, and so does the date
- **Looks**: ten themes (including Material You and a frosted Glass), five bundled fonts (Inter, Space Grotesk, JetBrains Mono, Fraunces, Caveat) plus your own TTF/OTF, five clock styles (thin, bold stack, mono, analog, words), and backgrounds: solid, gradient, slowly drifting gradient, system wallpaper, or your own picture with blur and dim
- **Gestures**: swipe right opens a quick panel (Steadfast settings, contacts, phone, messages) and swipe left opens the camera. Double tap and swipes up/down are off until you set them, and every gesture can open search, notifications, lock the screen, settings, or an app (delayed like any new app). Touch and hold always opens settings
- **Icon packs**: works with ADW/Nova-style icon packs
- **Backup and restore** to one readable JSON file (settings, tasks and notes) using the system file picker. Restoring can't be used to get around the limit lock or the 10-day delay (apps a backup would add are queued as new requests), and you can restore straight from the welcome screen on a new phone
- **Accessible**: labelled controls for TalkBack, custom actions on tasks (the swipe gestures aren't required), scales cleanly with large system text
- Small and quick: the release APK is about 1.8 MB, with no Google Play Services, analytics or ad libraries
- Works on Android 8.0+ and targets Android 16; no broad `QUERY_ALL_PACKAGES` permission

## Privacy

Everything stays on your device. The only network use is the optional weather line, which sends the city you chose (or your approximate location) to [Open-Meteo](https://open-meteo.com/). There are no accounts, ads or analytics. The lock-screen gesture uses a lock-only device-admin permission that you grant yourself and can remove at any time.

## Build

Requirements: JDK 17, Android SDK (platform 37.1, build-tools 36+).

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

## License

[PolyForm Shield License 1.0.0](LICENSE.md). This is a *source-available* license, not an OSI open-source license. In short: you may read, use, modify and contribute to the code, but you may not use it to offer a product that competes with Steadfast Launcher. Contributions are accepted under the [CLA](CLA.md). Read [LICENSE.md](LICENSE.md) for the binding text.
