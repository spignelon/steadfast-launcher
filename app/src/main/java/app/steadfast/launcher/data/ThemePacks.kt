package app.steadfast.launcher.data

import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.ClockStyle
import app.steadfast.launcher.model.HAlign
import app.steadfast.launcher.model.PackRestore
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.TextCaps
import app.steadfast.launcher.model.ThemePreset

/**
 * Switching to an imported theme, in one go or colours-only, and back. Pure functions so they can be unit-tested.
 * The choices a full switch overwrites are remembered once so [restorePrevious] can put them back.
 */
object ThemePacks {
    fun canRestore(s: Settings): Boolean = s.theme.packRestore != null

    private fun saved(s: Settings): PackRestore = s.theme.packRestore ?: PackRestore(
        background = s.theme.background, font = s.theme.font, accentOverride = s.theme.accentOverride,
        clockStyle = s.home.clockStyle, caps = s.home.caps, listWeight = s.home.listWeight,
        listSizeSp = s.home.listSizeSp, align = s.home.align,
    )

    /** Only the colours, shapes, frames and label styles of [spec]. Nothing is remembered; nothing else changes. */
    fun applyColours(s: Settings, spec: ThemeSpec): Settings =
        s.copy(theme = s.theme.copy(customTheme = spec.id, accentOverride = null))

    /** Everything: background, theme font, clock, accent and the app list look, as far as the theme provides them. */
    fun applyEverything(s: Settings, spec: ThemeSpec): Settings {
        val h = spec.home
        val caps = when (h.caps?.lowercase()) { "upper" -> TextCaps.UPPER; "lower" -> TextCaps.LOWER; "normal" -> TextCaps.NORMAL; else -> null }
        val align = when (h.align?.lowercase()) { "center" -> HAlign.CENTER; "end" -> HAlign.END; "start" -> HAlign.START; else -> null }
        return s.copy(
            theme = s.theme.copy(
                customTheme = spec.id, background = Background.THEME, accentOverride = null, packRestore = saved(s),
                font = if (spec.fonts.body != null) AppFont.THEME else s.theme.font,
            ),
            home = s.home.copy(
                clockStyle = ClockStyle.THEME,
                caps = caps ?: s.home.caps,
                listWeight = h.weight?.coerceIn(100, 900) ?: s.home.listWeight,
                listSizeSp = h.sizeSp?.coerceIn(18, 44) ?: s.home.listSizeSp,
                align = align ?: s.home.align,
            ),
        )
    }

    /**
     * Goes back to a built-in theme. The look from before the imported theme stays saved, so the person can still be
     * asked whether to bring it back ([restorePrevious]) or keep what they have ([forgetPrevious]).
     */
    fun switchToBuiltIn(s: Settings, preset: ThemePreset): Settings =
        withoutThemeParts(s.copy(theme = s.theme.copy(preset = preset, customTheme = null)))

    /** The imported theme is gone (removed): back to the built-in look, restoring the previous one if it was saved. */
    fun themeRemoved(s: Settings): Settings = restorePrevious(withoutThemeParts(s.copy(theme = s.theme.copy(customTheme = null))))

    /** Puts back what [applyEverything] replaced. Does nothing if nothing was saved. */
    fun restorePrevious(s: Settings): Settings {
        val r = s.theme.packRestore ?: return s
        return s.copy(
            theme = s.theme.copy(
                background = r.background.takeUnless { it == Background.IMAGE && !s.theme.hasImage || it == Background.THEME } ?: Background.GRADIENT,
                font = r.font.takeUnless { it == AppFont.CUSTOM && s.theme.customFontName.isEmpty() || it == AppFont.THEME } ?: AppFont.SYSTEM,
                accentOverride = r.accentOverride, packRestore = null,
            ),
            home = s.home.copy(
                clockStyle = r.clockStyle.takeUnless { it == ClockStyle.THEME } ?: ClockStyle.THIN,
                caps = r.caps, listWeight = r.listWeight, listSizeSp = r.listSizeSp, align = r.align,
            ),
        )
    }

    /** Settings that name a theme part must not outlive the theme: they fall back to the plain defaults. */
    fun withoutThemeParts(s: Settings): Settings = s.copy(
        theme = s.theme.copy(
            background = if (s.theme.background == Background.THEME) Background.GRADIENT else s.theme.background,
            font = if (s.theme.font == AppFont.THEME) AppFont.SYSTEM else s.theme.font,
        ),
        home = s.home.copy(clockStyle = if (s.home.clockStyle == ClockStyle.THEME) ClockStyle.THIN else s.home.clockStyle),
    )

    /** Keeps the current look and drops the saved one. */
    fun forgetPrevious(s: Settings): Settings = s.copy(theme = s.theme.copy(packRestore = null))
}
