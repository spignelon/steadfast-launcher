package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.ClockStyle
import app.steadfast.launcher.model.PackRestore
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.TextCaps
import app.steadfast.launcher.model.ThemePreset

/** Switching to the Cyberpunk look in one go, and back. Pure functions so they can be unit-tested. */
object ThemePacks {
    /** True if [s] has a previous look saved that a theme pack could put back. */
    fun canRestore(s: Settings): Boolean = s.theme.packRestore != null

    /**
     * The whole look: theme, neon-grid background, Rajdhani, the theme's own yellow, the HUD clock and an
     * upper-case list. The choices it overwrites are remembered (once) so [restorePrevious] can undo it.
     */
    fun applyCyberpunk(s: Settings): Settings {
        val t = s.theme
        val saved = t.packRestore ?: PackRestore(
            background = t.background, font = t.font, accentOverride = t.accentOverride,
            clockStyle = s.home.clockStyle, caps = s.home.caps, listWeight = s.home.listWeight,
        )
        return s.copy(
            theme = t.copy(
                preset = ThemePreset.CYBERPUNK, background = Background.CYBER, font = AppFont.RAJDHANI,
                accentOverride = null, packRestore = saved,
            ),
            home = s.home.copy(clockStyle = ClockStyle.CYBER, caps = TextCaps.UPPER, listWeight = 500),
        )
    }

    /** Puts back what [applyCyberpunk] replaced. Does nothing if nothing was saved. */
    fun restorePrevious(s: Settings): Settings {
        val r = s.theme.packRestore ?: return s
        return s.copy(
            theme = s.theme.copy(
                background = r.background.takeUnless { it == Background.IMAGE && !s.theme.hasImage } ?: Background.GRADIENT,
                font = r.font.takeUnless { it == AppFont.CUSTOM && s.theme.customFontName.isEmpty() } ?: AppFont.SYSTEM,
                accentOverride = r.accentOverride, packRestore = null,
            ),
            home = s.home.copy(clockStyle = r.clockStyle, caps = r.caps, listWeight = r.listWeight),
        )
    }

    /** Keeps the current look and drops the saved one. */
    fun forgetPrevious(s: Settings): Settings = s.copy(theme = s.theme.copy(packRestore = null))
}
