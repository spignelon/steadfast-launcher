package app.steadfast.launcher.data.themes

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The theme.json inside an importable theme .zip. Every key is optional except `id` and `name`, and unknown
 * keys or values are ignored, so a theme written for a newer version still loads. the Theme guide on the wiki documents each key.
 */
@Serializable
data class ThemeSpec(
    val format: Int = 1,
    val id: String = "",
    val name: String = "",
    val author: String = "",
    val version: String = "",
    val description: String = "",
    val colors: ThemeColors = ThemeColors(),
    val shape: ThemeShape = ThemeShape(),
    val panel: FrameSpec = FrameSpec(),
    val button: FrameSpec = FrameSpec(),
    val fonts: ThemeFonts = ThemeFonts(),
    val type: ThemeType = ThemeType(),
    val background: ThemeBackground = ThemeBackground(),
    val logo: ThemeLogo = ThemeLogo(),
    val clock: ThemeClock = ThemeClock(),
    val effects: ThemeEffects = ThemeEffects(),
    val pause: ThemePause = ThemePause(),
    /** Icon name -> PNG path. Names: see the Theme guide on the wiki. */
    val icons: Map<String, String> = emptyMap(),
    /** Paint the icon pictures in the text colour (true) or draw them as they are (false). */
    val iconTint: Boolean = true,
    val home: ThemeHome = ThemeHome(),
    val texts: ThemeTexts = ThemeTexts(),
) {
    companion object {
        const val FORMAT = 1
        val ID = Regex("[a-z0-9][a-z0-9-]{0,39}")

        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
            allowTrailingComma = true
            allowComments = true
        }

        fun parse(text: String): ThemeSpec = json.decodeFromString(serializer(), text)
    }

    /** Every file path the theme refers to, so the importer can check they exist. */
    fun referencedFiles(): List<String> = buildList {
        listOfNotNull(fonts.body, fonts.display, fonts.clock, background.image, background.pagesImage, logo.image,
            effects.particles?.image, pause.image, pause.background, panel.image, panel.imageActive, button.image, button.imageActive)
            .forEach { add(it) }
        addAll(icons.values)
    }
}

@Serializable
data class ThemeColors(
    val background: String = "#000000",
    val backgroundEnd: String? = null,
    val surface: String? = null,
    val text: String = "#F2F2F5",
    val textDim: String? = null,
    val accent: String = "#FFB454",
    val onAccent: String? = null,
    /** Second and third highlight colours: labels, glitch edges, ticks. */
    val secondary: String? = null,
    val tertiary: String? = null,
    val danger: String? = null,
    val dark: Boolean = true,
)

@Serializable enum class Corners {
    @SerialName("round") ROUND, @SerialName("cut") CUT, @SerialName("cut4") CUT4, @SerialName("sharp") SHARP,
}
@Serializable enum class ButtonShape {
    @SerialName("pill") PILL, @SerialName("cut") CUT, @SerialName("square") SQUARE, @SerialName("round") ROUND,
}
@Serializable enum class DotShape {
    @SerialName("circle") CIRCLE, @SerialName("square") SQUARE, @SerialName("octagon") OCTAGON,
}

@Serializable
data class ThemeShape(
    /** Panels, cards, fields: rounded, cut at two opposite corners, cut at all four, or square. */
    val corners: Corners = Corners.ROUND,
    /** Multiplies the built-in corner radius (1 = normal). */
    val radius: Float = 1f,
    val buttons: ButtonShape = ButtonShape.PILL,
    /** Round icon buttons, colour swatches and dots. */
    val dots: DotShape = DotShape.CIRCLE,
)

@Serializable enum class FrameStyle {
    @SerialName("none") NONE, @SerialName("line") LINE, @SerialName("double") DOUBLE, @SerialName("ticks") TICKS,
    @SerialName("glow") GLOW, @SerialName("bevel") BEVEL, @SerialName("image") IMAGE,
}

/** How panels (cards, sheets, fields) or buttons are drawn. Colours are hex or a role name (accent, secondary, text ...). */
@Serializable
data class FrameSpec(
    val style: FrameStyle = FrameStyle.NONE,
    /** Replaces the surface colour (alpha allowed, e.g. "#CC0B1014"). */
    val fill: String? = null,
    val border: String? = null,
    val borderWidth: Float = 1f,
    /** Second colour: the lower-left tick, the dark edge of a bevel. */
    val accent: String? = null,
    val glow: String? = null,
    val glowRadius: Float = 10f,
    val tick: Float = 20f,
    /** 9-slice picture. [slice] is left, top, right, bottom in picture pixels; [scale] is dp per picture pixel. */
    val image: String? = null,
    /** Picture for the pressed or selected state of a button. */
    val imageActive: String? = null,
    val slice: List<Int> = listOf(8, 8, 8, 8),
    val scale: Float = 1f,
    val pixelated: Boolean = false,
    /** Label colour on 9-slice buttons. */
    val textColor: String? = null,
    /** Shadow under the label (the game-GUI look). */
    val textShadow: Boolean = false,
    /** Extra padding inside an image frame, in dp, so text clears the border. */
    val inset: Float = 0f,
)

@Serializable
data class ThemeFonts(
    /** Used for all text when "Theme font" is chosen. .ttf or .otf, inside the zip. */
    val body: String? = null,
    /** Titles, labels and buttons. */
    val display: String? = null,
    val clock: String? = null,
)

@Serializable enum class TitleEffect {
    @SerialName("none") NONE, @SerialName("glitch") GLITCH, @SerialName("glow") GLOW, @SerialName("shadow") SHADOW,
}
@Serializable enum class TitleRule {
    @SerialName("none") NONE, @SerialName("line") LINE, @SerialName("bar") BAR, @SerialName("notch") NOTCH,
}

@Serializable
data class ThemeType(
    val labelCaps: Boolean = false,
    val labelPrefix: String = "",
    val labelSuffix: String = "",
    val labelColor: String? = null,
    val titleCaps: Boolean = false,
    val titleColor: String? = null,
    val titleEffect: TitleEffect = TitleEffect.NONE,
    val titleRule: TitleRule = TitleRule.NONE,
    val titleWeight: Int = 300,
    val titleSize: Int = 34,
    val letterSpacing: Float = 0f,
    val buttonCaps: Boolean = false,
    val buttonSpacing: Float = 0f,
    val buttonWeight: Int = 500,
    /** Card titles use the title colour and caps. */
    val cardTitleColor: String? = null,
)

@Serializable enum class Overlay {
    @SerialName("none") NONE, @SerialName("scanlines") SCANLINES, @SerialName("grain") GRAIN,
    @SerialName("vignette") VIGNETTE, @SerialName("dots") DOTS, @SerialName("grid") GRID,
}

@Serializable
data class ThemeBackground(
    /** Home wallpaper. The picture is cropped to fill the screen around [focusX]/[focusY]. */
    val image: String? = null,
    /** Behind settings pages; falls back to the home picture, dimmed more. */
    val pagesImage: String? = null,
    val dim: Float = 0.25f,
    val pagesDim: Float = 0.78f,
    val blur: Float = 0f,
    val pagesBlur: Float = 0.5f,
    val focusX: Float = 0.5f,
    val focusY: Float = 0.5f,
    val overlay: Overlay = Overlay.NONE,
    val overlayAlpha: Float = 0.06f,
    val overlayColor: String? = null,
    /** Fade the picture towards the background colour at the bottom, so the app list stays readable. */
    val fadeBottom: Float = 0f,
    val fadeTop: Float = 0f,
)

@Serializable enum class LogoPlace {
    @SerialName("top") TOP, @SerialName("watermark") WATERMARK, @SerialName("none") NONE,
}

@Serializable
data class ThemeLogo(
    val image: String? = null,
    val placement: LogoPlace = LogoPlace.TOP,
    /** Width in dp. */
    val size: Float = 150f,
    val opacity: Float = 1f,
    val align: String = "start",
    val showInSettings: Boolean = true,
    val showOnPause: Boolean = false,
    /** Watermark position: fraction of the screen height from the top. */
    val y: Float = 0.5f,
)

@Serializable enum class ClockKind {
    @SerialName("thin") THIN, @SerialName("bold") BOLD, @SerialName("mono") MONO,
    @SerialName("analog") ANALOG, @SerialName("words") WORDS, @SerialName("hud") HUD,
}

@Serializable
data class ThemeClock(
    val style: ClockKind = ClockKind.THIN,
    val color: String? = null,
    val glow: Float = 0f,
    val glowColor: String? = null,
    val glitch: Boolean = false,
    val label: String? = null,
    val dateFormat: String? = null,
    val dateColor: String? = null,
    val size: Int = 0,
)

@Serializable enum class Direction {
    @SerialName("down") DOWN, @SerialName("up") UP, @SerialName("drift") DRIFT,
}

@Serializable
data class ParticleSpec(
    val image: String? = null,
    val count: Int = 14,
    val speed: Float = 1f,
    val direction: Direction = Direction.DOWN,
    val minSize: Float = 12f,
    val maxSize: Float = 28f,
    /** Degrees per second, signed. */
    val spin: Float = 0f,
    val opacity: Float = 0.8f,
    /** Side-to-side drift in dp. */
    val sway: Float = 18f,
)

@Serializable
data class ThemeEffects(val particles: ParticleSpec? = null)

@Serializable enum class PauseMotion {
    @SerialName("none") NONE, @SerialName("rotate") ROTATE, @SerialName("pulse") PULSE, @SerialName("breathe") BREATHE,
}
@Serializable enum class RingShape {
    @SerialName("circle") CIRCLE, @SerialName("octagon") OCTAGON, @SerialName("square") SQUARE, @SerialName("none") NONE,
}

@Serializable
data class ThemePause(
    val image: String? = null,
    val motion: PauseMotion = PauseMotion.ROTATE,
    /** Picture size in dp. */
    val imageSize: Float = 170f,
    val rings: RingShape = RingShape.CIRCLE,
    val ringColor: String? = null,
    val background: String? = null,
    val backgroundDim: Float = 0.6f,
    /** Seconds for one turn when [motion] is rotate. */
    val spinSeconds: Float = 24f,
)

@Serializable
data class ThemeHome(
    val caps: String? = null,
    val weight: Int? = null,
    val sizeSp: Int? = null,
    val align: String? = null,
)

@Serializable
data class ThemeTexts(
    val settingsLink: String? = null,
    val breatheIn: String? = null,
    val breatheOut: String? = null,
    val stillWant: String? = null,
    val pauseTitle: String? = null,
    val pauseTag: String? = null,
    val searchHint: String? = null,
)
