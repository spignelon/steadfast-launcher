# Steadfast Launcher

A calm, minimalist Android launcher for the apps you actually need. Built from scratch in Kotlin and Jetpack Compose. No ads, no trackers, no accounts.

> Status: early development (v0.5). See the roadmap below.

## Idea

Most minimalist launchers cap your home screen at a fixed number of apps. Steadfast lets *you* choose the number (3–30), then holds you to it: you can swap apps freely, but **raising the limit is locked for 7 days**. An office worker might want Teams, Outlook and a few personal apps; a trader might want something else. The limit is yours, and the friction is deliberate.

## Features

Available now:
- Single-screen home with a large clock and date; tap the clock for alarms, tap the date for your calendar app
- Configurable app limit with a 7-day raise lock, plus an emergency unlock that makes you wait 10 minutes
- Phone, search and camera in a bottom bar, and a one-tap **focus mode** that hides apps you marked as distracting
- Fuzzy search across every installed app, including work-profile apps
- 10 themes (Midnight AMOLED, Nord, Dracula, Gruvbox, Catppuccin, Rosé Pine, Paper, Sand, Glass, Material You), custom accent, three clock styles, adjustable app-list typography
- Collapsible **Tasks** (swipe to complete or delete with Undo, due dates) and **Notes** (pin, share, export as Markdown or text), as one scrolling page or as swipeable tabs
- **Stopwatch** with laps, **countdown timer**, and **Pomodoro** (25/5, 50/10, 90/20 or custom) that keep running and alert you even when the app is closed
- **Profiles** (Work, Personal, Trading and more), each with its own apps, limit and hidden-in-focus list. Switch from chips on the home screen, or set a day-and-time schedule that switches for you
- **Mindful pause**: a 5, 10 or 30 second breathing countdown before chosen apps open. Set it per app, with "Not now" always available
- **Focus mode** with a per-profile hidden-apps list and a status line on the home screen; rename any app from its long-press menu
- **Weather and air quality** under the clock, from Open-Meteo (no account or key). Pick a city or use one-shot approximate location. °C/°F and US/European AQI
- **Choose your clock and calendar apps**: the clock opens the app you pick, and so does the date
- **Looks**: ten themes (including Material You and a frosted Glass), five bundled fonts (Inter, Space Grotesk, JetBrains Mono, Fraunces, Caveat) plus your own TTF/OTF, five clock styles (thin, bold stack, mono, analog, words), and backgrounds: solid, gradient, slowly drifting gradient, system wallpaper, or your own picture with blur and dim
- **Gestures** (all optional): double tap, swipe up, down, left and right can each open search, pull down notifications, lock the screen, open settings, or launch an app. Touch and hold always opens settings
- **Icon packs**: works with ADW/Nova-style icon packs
- Works on Android 8.0+ and targets Android 16; no broad `QUERY_ALL_PACKAGES` permission

Planned (see milestones): JSON backup and restore, performance and accessibility polish.

## Build

Requirements: JDK 17, Android SDK (platform 37.1, build-tools 36+).

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

## License

[PolyForm Shield License 1.0.0](LICENSE.md). This is a *source-available* license, not an OSI open-source license. In short: you may read, use, modify and contribute to the code, but you may not use it to offer a product that competes with Steadfast Launcher. Contributions are accepted under the [CLA](CLA.md). Read [LICENSE.md](LICENSE.md) for the binding text.
