# Steadfast Launcher

**Your phone, on your terms.**

A minimalist Android launcher built for focus.

[Website](https://steadfast.ujjawalsaini.com) · [Download](../../releases/latest) · [Wiki](https://github.com/spignelon/steadfast-launcher/wiki) · [Privacy](https://steadfast.ujjawalsaini.com/privacy)

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/spignelon/steadfast-launcher"><img src="docs/badge_obtainium.png" alt="Get it on Obtainium" height="48"></a>
<a href="#install-from-f-droid"><img src="docs/badge_fdroid.png" alt="Get it on F-Droid" height="71"></a>

Steadfast shows only the apps you choose, puts a **mindful breathing pause** in front of the ones that pull you in, and hides your distractions with a one-tap **focus mode**. Tasks, notes, a timer and Pomodoro live on the home screen, so you rarely need to open anything else. No ads, no trackers, no accounts.

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="Home screen">
  <img src="docs/screenshots/cards.png" width="23%" alt="Tasks, notes and timer cards">
  <img src="docs/screenshots/settings.png" width="23%" alt="Settings">
  <img src="docs/screenshots/appearance.png" width="23%" alt="Themes and backgrounds">
</p>

<p align="center">
  Kotlin · Jetpack Compose · Android 8.0+ · about 2 MB · no Google Play Services
</p>

New here? The [Getting started](https://github.com/spignelon/steadfast-launcher/wiki/Getting-started) and [Usage guide](https://github.com/spignelon/steadfast-launcher/wiki/Usage-guide) pages on the wiki walk through setup and every feature.

## Install from F-Droid

Steadfast has its own F-Droid repository. In F-Droid, add a repository, then scan this code or paste the address:

<img src="docs/fdroid-qr.png" alt="QR code of the F-Droid repository address" width="220">

```
https://fdroid.ujjawalsaini.com/fdroid/repo?fingerprint=480B2F98C3E21DAE79925CE7D3271B26B9A2DC50C6D9E6E2DEE7D3425ADFEE2E
```

The stable release is offered by default. Turn on beta updates for Steadfast in F-Droid to get the nightly builds.

## Mindful pause

Long-press an app on your home screen and pick a 5, 10 or 30 second pause. From then on, opening it shows a slow breathing circle and a countdown. The app can only be opened once the countdown ends, and **Not now** is always one tap away.

## Staying on track

To keep your home screen the way you chose it, changes that add access are slowed down, while removing is instant.

On setup you **pick the apps you want**, as many or as few as you like, and choose how long a new app has to wait (2 days or more). After that, the launcher shows those apps and nothing else.

| You want to… | What happens |
| --- | --- |
| **Remove** an app, or go back to a system default | Instant |
| **Add** an app to home | Waits **2 days** at least (you pick the wait at setup and can add a day at a time later, never take one off). When it is over you get a notification, and you **add** the app or **decline** it. Nothing is added by itself |
| **Change** the clock, calendar, weather or a gesture app | Same wait (48 hours or more), so Instagram can't become your "calendar" |
| Change your mind while waiting | **Cancel** any time |

Search only finds apps already in one of your groups, and a backup restore can't be used to sneak apps in: anything it would add becomes a normal waiting request.

## App guard, daily limits, usage timer, bedtime and morning lock (optional)

Extras that need Android's Accessibility permission, which you switch on yourself (Settings > Stay on track, or during setup). All of them are off until you choose them.

- **App guard** closes any app that isn't one of yours the moment it opens, wherever it was opened from: the Play Store's Open button, an assistant, a notification or the recent apps. The apps in your groups (focus mode hiding included), your clock, calendar, weather and gesture apps are allowed, so is the phone's own camera, and so is anything you open from Steadfast itself. Settings, the phone, keyboards and file pickers are never closed. It is strict by default; an optional switch lets one of your apps open a sign-in or payment page of another app.
- **Daily limits** close an app once you have used it for the time you set that day (20 minutes of Instagram, 40 of YouTube), and close it again every time you open it until the next day starts. A new or lower limit is instant; a longer limit, or removing one, only takes effect after a wait you choose (1 to 7 days, never less than a day), so a limit that is used up can't be lifted the same day. Settings > Stay on track > Daily limits.
- **Floating timer** is a small clock that floats over the apps you pick and counts how long you used that app today. Drag it anywhere, change its colour, and choose when a new day starts (for example 4:00 am if you sleep at 3).

- **Bedtime lock** closes everything except the phone, messages, contacts, your clock (so an alarm still works) and the camera, plus up to two apps you choose (a payment app, a cab), from a time you set until morning. Steadfast's home becomes one short list of those apps. Settings is closed too, and there is no way to end it early: from an hour before it starts until it ends you can only make it stricter (more days, an earlier start, a later end, fewer apps). Calls and emergency numbers always work. A swipe still opens the camera, and tasks and notes are below the list (from 1.4.6 beta 3; Cards & layout switches them off).

- **Morning lock** (new, in the 1.4.6 beta) keeps the first hours of your day from disappearing into a feed. Give each kind of day its own time (9:00 to 11:00 on weekdays, noon on weekends; 6 hours at most). Until it ends only the phone, messages, contacts, your clock, the camera and up to five apps you pick from your home screen open, with your tasks and notes below the list. A second group, such as Work, can join at a set time. There is no way to end it early, and from 12 hours before it starts you can only make it stricter, so it can't be switched off the night before. It never overlaps bedtime: it starts when bedtime has ended, or later.

The service only learns which app is showing (that a window opened or changed), so it knows which app is in front. It cannot read your screen, your messages or what you type, and nothing leaves your phone. On Android 13 and later, an app installed from a file has to be allowed under "restricted settings" first (App info, three dots); Steadfast explains this when you turn it on. The rules keep working if you make another launcher your home app: **Keep these rules in other launchers** is on by default and comes back on whenever you switch a rule on. Switching it, or App guard, off takes the same wait as your daily limits (1 day at least); you can cancel while it waits. Switching off the Accessibility permission or uninstalling Steadfast still ends them.

## Safe web (optional)

Hides adult websites on the whole phone, and is slow to turn off. Choose **Family-friendly** (adult sites blocked, plus safe search and YouTube Restricted) or **Adult sites only**, and how it runs: a small DNS filter built into Steadfast (not a real VPN, it only sees site names), Private DNS if you need your own VPN, or **Strict** for power users (two adb commands let Android itself refuse the ways around it). Turning it off, or anything that weakens it, waits 7 days and then asks you to confirm. If it stops working, apps other than the essentials stay closed until it is back. You can send the lookups the filter lets through to Cloudflare, Quad9, AdGuard or your own DNS-over-TLS provider instead of your network's DNS. Details and limits: [the Safe web wiki page](https://github.com/spignelon/steadfast-launcher/wiki/Safe-web). The filter downloads its list of adult sites from [StevenBlack/hosts](https://github.com/StevenBlack/hosts) on GitHub when you set it up (MIT, with two CC BY 4.0 sources) and refreshes it weekly; the DNS code uses [dnsjava](https://github.com/dnsjava/dnsjava) (BSD-3-Clause), see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Features

**Home**
- A large clock and date. Tap the clock for alarms and the date for your calendar, or pick other apps (after the delay)
- Phone, search and camera in a bottom bar, and a one-tap **focus mode** that hides the apps you marked as distracting
- **Arrange** your apps by dragging them into order (Settings > Arrange apps, any group)
- **Groups** such as Work, Personal or Trading, each with its own apps and focus list (new in the 1.4.6 beta: search finds apps from all of them). Switch with chips on the home screen, or by a day-and-time schedule
- **Mindful pause**: an optional 5, 10 or 30 second breathing countdown before chosen apps open
- Rename any app from its long-press menu
- **App guard**, a **floating usage timer**, a **bedtime lock** and a **morning lock** (optional, Accessibility permission): close apps you didn't choose, see today's time on the apps you pick, and keep only what you need open at night and after waking
- **Web apps and shortcuts**: add a site from your browser ("Add to Home screen" or "Install app") while Steadfast is your home app and it offers to keep it in Choose your apps. It then follows the same rules as any other app

**Gestures**
- Swipe right: a quick panel with Steadfast settings, contacts, phone and messages
- Swipe left: the camera
- Double tap and swipe up/down are off until you set them. Each gesture can open search, notifications, the lock screen, settings or an app
- Touch and hold an empty spot always opens settings

**Weather**
- Temperature and air quality under the clock from [Open-Meteo](https://open-meteo.com/) (no account or key). Pick a city or use one-shot approximate location, in °C or °F with US or European AQI. Setup offers it as an optional step with a plain note about the outside service; skipping leaves it off
- Tap the line to open your weather app (chosen in settings, or found automatically). Touch and hold refreshes

**Tasks, notes and timers**
- **Tasks** with due dates, swipe to complete or delete, and Undo
- **Notes** you can pin, share, or export as Markdown or text
- **Stopwatch** with laps, a **countdown timer**, and **Pomodoro** (25/5, 50/10, 90/20 or custom) that keep running and alert you when the app is closed
- Show them as one scrolling page or as swipeable tabs

**Looks**
- 22 themes: **Material You** (the default: colours from your phone's wallpaper; Ocean's colours below Android 12), Ocean, Indigo, Cyan Night, Aurora, Ember and Neon Rose (deep coloured backgrounds with one bright accent), the minimal set (Mono Black, Graphite, Ink & Sage, Paper White, Fog and Bone) and Midnight AMOLED, Nord, Dracula, Gruvbox, Catppuccin, Rosé Pine, Paper, Sand and Glass, and a custom accent. Setup has a "Choose a look" step: swipe through them, turn round app icons on or off, or import a theme `.zip`; all of it can be changed later in Settings > Appearance
- 5 bundled fonts (Inter, Space Grotesk, JetBrains Mono, Fraunces, Caveat) or your own TTF/OTF
- **Custom themes**: import a `.zip` to restyle every screen (colours, shapes, frames, fonts, wallpaper, logo, clock, pause screen, particles). [Make your own](https://github.com/spignelon/steadfast-launcher/wiki/Theme-guide) with a plain `theme.json` and a folder of pictures; an [example theme](docs/theme-example/aurora) is included
- 6 clock styles: thin, bold stack, mono, analog, words and HUD (more from a theme)
- Backgrounds: solid, gradient, slowly drifting gradient, system wallpaper, or your own picture with blur and dim
- Works with ADW/Nova-style icon packs

**Your data**
- **Backup and restore** everything in one `.zip` with the system file picker: settings, tasks, notes, your background picture, imported font and imported themes. Restore from the welcome screen after reinstalling or on a new phone, and Steadfast lists the Android permissions to switch back on. Older `.json` backups still restore
- **Accessible**: labelled controls for TalkBack, custom actions where gestures are used, and layouts that scale with large system text

## Custom themes

Settings > Appearance > **Import .zip** loads a theme from a file. A theme is a folder with a `theme.json` and optional pictures and fonts, so it is data only and cannot run code. Importing is safe-guarded (no paths outside the theme, size limits, pictures and fonts only) and nothing needs a storage permission.

Read the [theme guide](https://github.com/spignelon/steadfast-launcher/wiki/Theme-guide) for every option, then zip [`docs/theme-example/aurora`](docs/theme-example/aurora) as a starting point. Imported themes are included in backups. Only share a theme if you have the right to every picture and font in it.

## Install

Download the signed APK from the [Releases](../../releases) page, open it on your phone, and set Steadfast as your default home app when it asks. Requires Android 8.0 or newer.

To get updates automatically, add Steadfast to [Obtainium](https://github.com/ImranR98/Obtainium):

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/spignelon/steadfast-launcher"><img src="docs/badge_obtainium.png" alt="Get it on Obtainium" height="48"></a>

Or, in Obtainium choose Add App and paste `https://github.com/spignelon/steadfast-launcher`.

## Privacy

Everything stays on your device. The only network use is the optional weather line, which sends the city you chose (or your approximate location) to Open-Meteo, and, if you turn on the Safe web filter, downloading its list of adult sites from GitHub (`raw.githubusercontent.com`, about once a week; GitHub sees your IP address like any download). There are no accounts, ads or analytics, and the app doesn't need the broad `QUERY_ALL_PACKAGES` permission. The lock-screen gesture uses a lock-only device-admin permission that you grant yourself and can remove at any time. The optional Safe web filter looks only at site names, on the phone, and your network's DNS server, or the DNS provider you choose (Cloudflare, Quad9, AdGuard or your own, over encrypted DNS, or a family Private DNS provider with the Private DNS method), answers the lookups it lets through. The optional app guard and usage timer use the Accessibility permission only to learn which app is in front: they cannot read the screen, and the time you spend in apps is stored only on your phone.

Weather data by [Open-Meteo.com](https://open-meteo.com/), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

## Build

You need JDK 17 and the Android SDK (platform 37.1, build-tools 36 or newer).

```bash
./gradlew assembleDebug                  # debug APK
./gradlew testDebugUnitTest lintDebug    # tests and lint
./gradlew connectedDebugAndroidTest       # UI and storage tests (needs an emulator)
```

See [the Testing page on the wiki](https://github.com/spignelon/steadfast-launcher/wiki/Testing) for how the unit, property and instrumented tests fit together.

## Contributing

Bug reports and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) first. Contributions are accepted under the [CLA](CLA.md).

## License

[PolyForm Shield License 1.0.0](LICENSE.md). This is a *source-available* license, not an OSI open-source license. In short: you may read, use, modify and contribute to the code, but you may not use it to offer a product that competes with Steadfast Launcher. [LICENSE.md](LICENSE.md) has the binding text.
