package app.steadfast.launcher.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Typography
import app.steadfast.launcher.R
import app.steadfast.launcher.model.AppFont
import java.io.File

/** The font used across the app, for the few places (text fields) that don't inherit it from Material. */
val LocalAppFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

object Fonts {
    val names = mapOf(
        AppFont.SYSTEM to "System",
        AppFont.INTER to "Inter",
        AppFont.SPACE_GROTESK to "Space Grotesk",
        AppFont.JETBRAINS_MONO to "JetBrains Mono",
        AppFont.FRAUNCES to "Fraunces",
        AppFont.CAVEAT to "Caveat",
        AppFont.THEME to "Theme font",
        AppFont.CUSTOM to "Your font",
    )

    const val CUSTOM_FILE = "custom_font.ttf"
    fun customFile(context: Context) = File(context.filesDir, CUSTOM_FILE)

    private val weights = listOf(100, 200, 300, 400, 500, 600, 700, 800, 900)

    /** All bundled fonts are variable, so each weight is the same file with a different axis value. */
    private fun variable(res: Int): FontFamily = FontFamily(
        weights.map { w -> Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) },
    )

    /** A font file from an imported theme. A variable font follows the weight; a static one is used as is. */
    fun fromFile(file: File?): FontFamily? = file?.let { f ->
        runCatching { FontFamily(weights.map { w -> Font(f, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) }) }.getOrNull()
    }

    private val bundled = HashMap<AppFont, FontFamily>()

    fun family(font: AppFont, context: Context): FontFamily = when (font) {
        AppFont.SYSTEM -> FontFamily.Default
        AppFont.THEME -> FontFamily.Default // the real family comes from the theme in SteadfastTheme
        AppFont.CUSTOM -> customFile(context).takeIf { it.exists() }?.let { file ->
            runCatching { FontFamily(Font(file, FontWeight.Normal)) }.getOrNull()
        } ?: FontFamily.Default
        else -> bundled.getOrPut(font) {
            variable(
                when (font) {
                    AppFont.INTER -> R.font.inter
                    AppFont.SPACE_GROTESK -> R.font.spacegrotesk
                    AppFont.JETBRAINS_MONO -> R.font.jetbrainsmono
                    AppFont.FRAUNCES -> R.font.fraunces
                    else -> R.font.caveat
                },
            )
        }
    }

    /** True when [file] is a font Android can actually load. */
    fun isUsable(file: File): Boolean = runCatching { Typeface.createFromFile(file) != null && file.length() in 1..8_000_000 }.getOrDefault(false)

    fun typography(family: FontFamily): Typography {
        val b = Typography()
        fun TextStyle.f() = copy(fontFamily = family)
        return Typography(
            displayLarge = b.displayLarge.f(), displayMedium = b.displayMedium.f(), displaySmall = b.displaySmall.f(),
            headlineLarge = b.headlineLarge.f(), headlineMedium = b.headlineMedium.f(), headlineSmall = b.headlineSmall.f(),
            titleLarge = b.titleLarge.f(), titleMedium = b.titleMedium.f(), titleSmall = b.titleSmall.f(),
            bodyLarge = b.bodyLarge.f(), bodyMedium = b.bodyMedium.f(), bodySmall = b.bodySmall.f(),
            labelLarge = b.labelLarge.f(), labelMedium = b.labelMedium.f(), labelSmall = b.labelSmall.f(),
        )
    }
}
