package app.steadfast.launcher.model

import kotlinx.serialization.Serializable

/** Identifies one launchable activity for one Android user (personal / work profile). */
@Serializable
data class AppRef(val pkg: String, val cls: String, val user: Long, val label: String) {
    val key: String get() = "$pkg/$cls#$user"

    /**
     * A pinned shortcut (a web app added from a browser, "Add to Home screen") is not an installed app. It is stored as an
     * AppRef whose [cls] is "shortcut:<id>" and [pkg] is the app that owns it, so every feature that keys by [key]
     * (home list, the wait for new apps, pause, rename, backup) treats it like any other entry.
     */
    val isShortcut: Boolean get() = cls.startsWith(SHORTCUT_PREFIX)
    val shortcutId: String get() = cls.removePrefix(SHORTCUT_PREFIX)

    companion object {
        const val SHORTCUT_PREFIX = "shortcut:"
        fun shortcut(pkg: String, id: String, user: Long, label: String) = AppRef(pkg, SHORTCUT_PREFIX + id, user, label)
    }
}

/** A point in time recorded with three clocks so the wait for new apps is hard to cheat. */
@Serializable
data class Stamp(val wall: Long, val elapsed: Long, val boot: Int)

/** When a profile switches itself on. [days] is a bitmask, bit 0 = Monday ... bit 6 = Sunday. Minutes are since local midnight. */
@Serializable
data class ProfileSchedule(
    val days: Int = WEEKDAYS,
    val startMin: Int = 9 * 60,
    val endMin: Int = 17 * 60,
) {
    companion object {
        const val WEEKDAYS = 0b0011111
        const val ALL_DAYS = 0b1111111
    }
}

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val apps: List<AppRef> = emptyList(),
    val distractingKeys: Set<String> = emptySet(),
    val schedule: ProfileSchedule? = null,
)

@Serializable
data class AppPrefs(
    val label: String? = null,
    /** 0 = no mindful pause, otherwise seconds of pause before launching. */
    val pauseSeconds: Int = 0,
)

/** Order here is the order of the tiles in Appearance and of the pages in setup. New installs start on MATERIAL_YOU (Ocean's colours below Android 12); saved settings keep what they had. */
@Serializable enum class ThemePreset { MATERIAL_YOU, OCEAN, INDIGO, CYAN_NIGHT, AURORA, EMBER, NEON_ROSE, MONO_BLACK, GRAPHITE, INK_SAGE, PAPER_WHITE, FOG, BONE, MIDNIGHT, NORD, DRACULA, GRUVBOX, CATPPUCCIN, ROSEPINE, PAPER, SAND, GLASS }
/** THEME = the picture, colours and overlay of the imported theme that is in use. */
@Serializable enum class Background { SOLID, GRADIENT, ANIMATED, WALLPAPER, IMAGE, THEME }
@Serializable enum class AppFont { SYSTEM, INTER, SPACE_GROTESK, JETBRAINS_MONO, FRAUNCES, CAVEAT, CUSTOM, THEME }
@Serializable enum class ClockStyle { THIN, BOLD_STACK, MONO, ANALOG, WORDS, HUD, THEME }
@Serializable enum class HAlign { START, CENTER, END }
@Serializable enum class TextCaps { NORMAL, LOWER, UPPER }

@Serializable
data class ThemeSettings(
    val preset: ThemePreset = ThemePreset.MATERIAL_YOU,
    val background: Background = Background.GRADIENT,
    /** Optional ARGB accent override. */
    val accentOverride: Long? = null,
    val wallpaperDim: Float = 0.35f,
    val font: AppFont = AppFont.SYSTEM,
    /** Display name of the imported font file, if any. */
    val customFontName: String = "",
    /** True once the user has chosen a picture (kept in app storage). */
    val hasImage: Boolean = false,
    val imageBlur: Float = 0f,
    /** Bumped each time the picture or font file changes so caches reload. */
    val assetRev: Int = 0,
    /** Id of the imported theme (a .zip the user added) that is in use; null = one of the built-in presets above. */
    val customTheme: String? = null,
    /** What the look was before an imported theme switched several things at once, so it can be put back. */
    val packRestore: PackRestore? = null,
)

/** The appearance choices a theme pack overwrites, kept so the user can go back. */
@Serializable
data class PackRestore(
    val background: Background = Background.GRADIENT,
    val font: AppFont = AppFont.SYSTEM,
    val accentOverride: Long? = null,
    val clockStyle: ClockStyle = ClockStyle.THIN,
    val caps: TextCaps = TextCaps.NORMAL,
    val listWeight: Int = 300,
    val listSizeSp: Int = 30,
    val align: HAlign = HAlign.START,
)

@Serializable
data class HomeSettings(
    val clockStyle: ClockStyle = ClockStyle.THIN,
    /** null = follow the system 12/24h setting. */
    val use24h: Boolean? = null,
    val showSeconds: Boolean = false,
    val align: HAlign = HAlign.START,
    val listSizeSp: Int = 30,
    val listWeight: Int = 300,
    val listSpacingDp: Int = 10,
    val caps: TextCaps = TextCaps.NORMAL,
    val showIcons: Boolean = false,
    val focusFade: Boolean = true,
    val haptics: Boolean = true,
    val showDate: Boolean = true,
    /** Package of the chosen ADW/Nova-style icon pack, or null for the apps' own icons. */
    val iconPack: String? = null,
)

@Serializable enum class GestureType { NONE, SEARCH, NOTIFICATIONS, LOCK, SETTINGS, APP, QUICK_PANEL, CAMERA }

@Serializable
data class GestureAction(val type: GestureType = GestureType.NONE, val app: AppRef? = null)

/** What each gesture does. Swipe right opens the quick panel and swipe left the camera; the rest are off. The long-press for settings is built in. */
@Serializable
data class GestureSettings(
    val swipeUp: GestureAction = GestureAction(),
    val swipeDown: GestureAction = GestureAction(),
    val swipeLeft: GestureAction = GestureAction(GestureType.CAMERA),
    val swipeRight: GestureAction = GestureAction(GestureType.QUICK_PANEL),
    val doubleTap: GestureAction = GestureAction(),
)

/** Where an app can be assigned that gives it a way onto the screen. Each one is behind the wait before an app can be added. */
@Serializable enum class Slot { HOME, CLOCK, CALENDAR, WEATHER, SWIPE_UP, SWIPE_DOWN, SWIPE_LEFT, SWIPE_RIGHT, DOUBLE_TAP }

/**
 * A request to give [app] access via [slot]. [waitHours] after [requestedAt] (the wait that was set when it was asked for) it is
 * ready: the person is told and then adds it or declines it. Nothing is added by itself. It can be cancelled at any time.
 */
@Serializable
data class PendingApp(
    val id: String,
    val slot: Slot,
    val app: AppRef,
    /** The profile it is for when [slot] is HOME. */
    val profileId: String? = null,
    val requestedAt: Stamp,
    val waitHours: Int = 48,
    /** The person has been told (notification) that the wait is over. */
    val notified: Boolean = false,
)

/**
 * The optional accessibility features. Both need the one accessibility permission, and both are off until chosen.
 * [closeOthers]: close any app that isn't one of yours the moment it opens. [allowHandoffs]: let an app of yours open a
 * screen of another app (a sign-in page, a payment) instead of closing it. [timer]/[timerPkgs]: a small floating clock on
 * the apps you pick, showing how long you used that app today. The timer sits at ([timerX], [timerY]) as fractions of the
 * screen, and "today" starts at [dayStartMin] minutes after midnight.
 */
@Serializable
data class GuardSettings(
    val closeOthers: Boolean = false,
    val allowHandoffs: Boolean = false,
    val timer: Boolean = false,
    val timerPkgs: Set<String> = emptySet(),
    val timerColor: Long = DEFAULT_TIMER_COLOR,
    val timerX: Float = 1f,
    val timerY: Float = 0.25f,
    val dayStartMin: Int = 0,
    /** Apps that are closed, and can't be opened again until tomorrow, once they have been used this long today. */
    val limits: List<AppLimit> = emptyList(),
    /** Requests to loosen a limit (raise it or remove it), each waiting for [limitWaitHours] before it takes effect. */
    val pendingLimits: List<PendingLimit> = emptyList(),
    /** How long a request to loosen a limit waits: 24 hours at least, longer in whole days. See LimitPolicy. */
    val limitWaitHours: Int = 24,
    /** Keep the rules (guard, limits, bedtime) working when another launcher is the home app. See HomeRulePolicy. */
    val keepElsewhere: Boolean = true,
    /** Requests to switch a rule off, each waiting before it takes effect. */
    val pendingOff: List<PendingOff> = emptyList(),
) {
    /** True when the accessibility service has anything to do. */
    val any: Boolean get() = closeOthers || timer || limits.isNotEmpty()

    companion object { const val DEFAULT_TIMER_COLOR = 0xE61E1E22L }
}

/** The two switches that only turn off after a wait. */
enum class GuardRule { KEEP_ELSEWHERE, CLOSE_OTHERS }

/** A request to switch [rule] off. [waitHours] is fixed when it is made. */
@Serializable
data class PendingOff(val rule: GuardRule, val requestedAt: Stamp, val waitHours: Int = 24)

/** A daily time limit for one app: [minutes] in front per day (the day starts at [GuardSettings.dayStartMin]). */
@Serializable
data class AppLimit(val pkg: String, val minutes: Int)

/** A request to loosen the limit of [pkg]: [minutes] is the new, larger limit, or 0 to remove it. [waitHours] is fixed when it is made. */
@Serializable
data class PendingLimit(val id: String, val pkg: String, val minutes: Int, val requestedAt: Stamp, val waitHours: Int = 24)

/**
 * The bedtime lock. While [schedule] is open (and [enabled]) only the phone, messages, contacts, the clock and up to
 * [MAX_EXTRA] [extraApps] of your choice can be opened, and Steadfast's home becomes a single short list of them.
 * There is no way out during bedtime; see BedtimePolicy for what may be changed and when.
 */
@Serializable
data class BedtimeSettings(
    val enabled: Boolean = false,
    val schedule: ProfileSchedule = ProfileSchedule(days = ProfileSchedule.ALL_DAYS, startMin = 0, endMin = 7 * 60),
    val extraApps: List<AppRef> = emptyList(),
) {
    companion object { const val MAX_EXTRA = 2 }
}

/**
 * The morning lock. While one of [windows] is open (and [enabled]) only the phone, messages, contacts, the clock and up to
 * [MAX_APPS] [apps] can be opened. From [workFromMin] the home apps of the profile [workProfileId] join them, until that window
 * ends. Each day belongs to at most one window. It never overlaps bedtime; see MorningPolicy for the rules.
 */
@Serializable
data class MorningSettings(
    val enabled: Boolean = false,
    val windows: List<ProfileSchedule> = listOf(ProfileSchedule(days = ProfileSchedule.WEEKDAYS, startMin = 9 * 60, endMin = 11 * 60)),
    val apps: List<AppRef> = emptyList(),
    val workProfileId: String? = null,
    val workFromMin: Int = 10 * 60,
) {
    companion object {
        const val MAX_WINDOWS = 3
        const val MAX_APPS = 5
        const val MAX_LENGTH_MIN = 6 * 60
    }
}

@Serializable enum class SafeWebLevel { FAMILY, ADULT_ONLY }
@Serializable enum class SafeWebMethod { LOCAL_VPN, PRIVATE_DNS }

/** Where the local filter sends the name lookups it lets through: the network's own DNS (plain), or a provider over encrypted DNS (DNS-over-TLS). */
@Serializable enum class DnsProvider { NETWORK, CLOUDFLARE, QUAD9, ADGUARD, CUSTOM }

/** A request to loosen Safe web. It takes effect only after the 7 day wait and the user's confirmation. See SafeWebPolicy. */
@Serializable enum class SafeWebChange { OFF, LEVEL_ADULT_ONLY, METHOD_PRIVATE_DNS, LEAVE_STRICT }

@Serializable
data class PendingSafeWeb(val id: String, val kind: SafeWebChange, val requestedAt: Stamp, val readyNoticed: Boolean = false)

/**
 * Safe web: adult sites are blocked for every app on the phone.
 *  - [level] FAMILY also forces SafeSearch and YouTube Restricted; ADULT_ONLY only blocks the adult sites.
 *  - [method] LOCAL_VPN filters inside the phone with a DNS-only VPN; PRIVATE_DNS relies on a family DNS host set in Android's settings.
 *  - [strict] means the stronger adb setup is in use (device owner), so it must be left on purpose before it can go.
 * [enabled] only becomes true once the chosen method is really working. Switching it off, or anything weaker (a lower level, the
 * other method, leaving strict), waits 7 days; see SafeWebPolicy.
 */
@Serializable
data class SafeWebSettings(
    val enabled: Boolean = false,
    val level: SafeWebLevel = SafeWebLevel.FAMILY,
    val method: SafeWebMethod = SafeWebMethod.LOCAL_VPN,
    val strict: Boolean = false,
    val pending: List<PendingSafeWeb> = emptyList(),
    /** Only used by the local filter. Changing it never weakens the blocking, so it needs no wait. */
    val dns: DnsProvider = DnsProvider.NETWORK,
    /** The host name of the provider when [dns] is CUSTOM. */
    val dnsHost: String = "",
)

@Serializable
data class Settings(
    /** Tasks and notes below the list on the bedtime, morning lock and Safe web screens. */
    val lockCards: Boolean = true,
    /** 2 = quick panel / camera swipe defaults and the delayed-add model. See SettingsMigration. */
    val version: Int = CURRENT_VERSION,
    val onboarded: Boolean = false,
    val profiles: List<Profile> = listOf(Profile(id = "personal", name = "Personal")),
    val activeProfile: String = "personal",
    val focusMode: Boolean = false,
    /** The profile the schedule last chose (null = no scheduled window was active). Lets manual switches stick until the schedule changes its mind. */
    val scheduleApplied: String? = null,
    val appPrefs: Map<String, AppPrefs> = emptyMap(),
    val theme: ThemeSettings = ThemeSettings(),
    val home: HomeSettings = HomeSettings(),
    val weather: WeatherSettings = WeatherSettings(),
    val gestures: GestureSettings = GestureSettings(),
    val clockApp: AppRef? = null,
    val calendarApp: AppRef? = null,
    /** The app opened by tapping the weather line; null = the first installed app that looks like a weather app. */
    val weatherApp: AppRef? = null,
    /** Apps waiting out the wait before they get a slot. */
    val pending: List<PendingApp> = emptyList(),
    /** How long a new app waits before it can be added: a whole number of days from 2 (48 hours) to 30. It can be raised, never lowered. */
    val addWaitHours: Int = 48,
    val layout: LayoutMode = LayoutMode.SCROLL,
    val guard: GuardSettings = GuardSettings(),
    val bedtime: BedtimeSettings = BedtimeSettings(),
    val morning: MorningSettings = MorningSettings(),
    val safeWeb: SafeWebSettings = SafeWebSettings(),
    val cards: List<CardPrefs> = listOf(
        CardPrefs(CardType.TODO, expanded = true),
        CardPrefs(CardType.NOTES, expanded = false),
        CardPrefs(CardType.TIMER, expanded = false),
    ),
) {
    val profile: Profile get() = profiles.firstOrNull { it.id == activeProfile } ?: profiles.first()

    companion object { const val CURRENT_VERSION = 2 }
}
