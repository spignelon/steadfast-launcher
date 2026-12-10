package app.steadfast.launcher.model

import kotlinx.serialization.Serializable

/** Identifies one launchable activity for one Android user (personal / work profile). */
@Serializable
data class AppRef(val pkg: String, val cls: String, val user: Long, val label: String) {
    val key: String get() = "$pkg/$cls#$user"
}

/** A point in time recorded with three clocks so the 7-day lock is hard to cheat. */
@Serializable
data class Stamp(val wall: Long, val elapsed: Long, val boot: Int)

@Serializable
data class LimitLock(val changed: Stamp, val emergency: Stamp? = null)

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
    val limit: Int = 8,
    val distractingKeys: Set<String> = emptySet(),
    val lock: LimitLock? = null,
    val schedule: ProfileSchedule? = null,
)

@Serializable
data class AppPrefs(
    val label: String? = null,
    /** 0 = no mindful pause, otherwise seconds of pause before launching. */
    val pauseSeconds: Int = 0,
)

@Serializable enum class ThemePreset { MIDNIGHT, NORD, DRACULA, GRUVBOX, CATPPUCCIN, ROSEPINE, PAPER, SAND, GLASS, MATERIAL_YOU }
@Serializable enum class Background { SOLID, GRADIENT, ANIMATED, WALLPAPER, IMAGE }
@Serializable enum class AppFont { SYSTEM, INTER, SPACE_GROTESK, JETBRAINS_MONO, FRAUNCES, CAVEAT, CUSTOM }
@Serializable enum class ClockStyle { THIN, BOLD_STACK, MONO, ANALOG, WORDS }
@Serializable enum class HAlign { START, CENTER, END }
@Serializable enum class TextCaps { NORMAL, LOWER, UPPER }

@Serializable
data class ThemeSettings(
    val preset: ThemePreset = ThemePreset.MIDNIGHT,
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

@Serializable enum class GestureType { NONE, SEARCH, NOTIFICATIONS, LOCK, SETTINGS, APP }

@Serializable
data class GestureAction(val type: GestureType = GestureType.NONE, val app: AppRef? = null)

/** What each gesture does. Everything defaults to off except the long-press for settings, which is built in. */
@Serializable
data class GestureSettings(
    val swipeUp: GestureAction = GestureAction(),
    val swipeDown: GestureAction = GestureAction(),
    val swipeLeft: GestureAction = GestureAction(),
    val swipeRight: GestureAction = GestureAction(),
    val doubleTap: GestureAction = GestureAction(),
)

@Serializable
data class Settings(
    val version: Int = 1,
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
    val layout: LayoutMode = LayoutMode.SCROLL,
    val cards: List<CardPrefs> = listOf(
        CardPrefs(CardType.TODO, expanded = true),
        CardPrefs(CardType.NOTES, expanded = false),
        CardPrefs(CardType.TIMER, expanded = false),
    ),
) {
    val profile: Profile get() = profiles.firstOrNull { it.id == activeProfile } ?: profiles.first()
}
