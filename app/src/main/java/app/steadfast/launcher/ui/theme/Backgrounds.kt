package app.steadfast.launcher.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Stores a chosen picture inside the app (downsized) so no storage permission is ever needed. */
object BackgroundImages {
    private const val FILE = "background.jpg"
    private const val MAX_EDGE = 2200

    fun file(context: Context) = File(context.filesDir, FILE)

    fun save(context: Context, uri: Uri): Boolean = runCatching {
        val bmp: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_EDGE) decoder.setTargetSampleSize((longest / MAX_EDGE) + 1)
                decoder.isMutableRequired = false
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val opts = BitmapFactory.Options().apply { inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / MAX_EDGE) + 1 }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return false
        }
        val out = file(context)
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        true
    }.getOrDefault(false)

    suspend fun load(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        file(context).takeIf { it.exists() }?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
    }

    fun delete(context: Context) { file(context).delete() }
}

/** Draws whichever background the theme asks for. The wallpaper shows through for WALLPAPER and glass themes. */
@Composable
fun SteadfastBackground(theme: ThemeSettings, p: Palette, style: Background) {
    when (style) {
        Background.SOLID -> Box(Modifier.fillMaxSize().background(p.bg))
        Background.GRADIENT -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg, p.bgEnd))))
        Background.ANIMATED -> AnimatedGradient(p)
        Background.WALLPAPER -> Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = theme.wallpaperDim)))
        Background.IMAGE -> PictureBackground(theme, p)
        Background.CYBER -> CyberBackground(p)
    }
}

/**
 * "Neon grid": near-black with a teal-black fade, a hot-pink glow on the horizon, a faint cyan floor grid
 * in perspective and fine scanlines. Drawn once and cached, so it costs nothing while idle.
 */
@Composable
private fun CyberBackground(p: Palette) {
    Box(Modifier.fillMaxSize().cyberBackdrop(p))
}

/** The neon-grid backdrop as a modifier, so full-screen pages can wear it too. */
fun Modifier.cyberBackdrop(p: Palette, gridAlpha: Float = 0.26f): Modifier = this.background(p.bg).drawWithCache {
    val cyan = Color(0xFF00F0FF)
    val pink = Color(0xFFFF2A6D)
    val w = size.width
    val h = size.height
    val horizon = h * 0.64f
    val sky = Brush.verticalGradient(listOf(p.bg, Color(0xFF04141A)), startY = 0f, endY = horizon)
    val glow = Brush.radialGradient(
        listOf(pink.copy(alpha = if (gridAlpha < 0.2f) 0.2f else 0.34f), pink.copy(alpha = 0.0f)),
        center = Offset(w / 2f, horizon), radius = w * 0.75f,
    )
    val hair = 1.dp.toPx()
    onDrawBehind {
        drawRect(sky, size = androidx.compose.ui.geometry.Size(w, horizon))
        // horizon glow, squashed so it hugs the line
        scale(1f, 0.38f, pivot = Offset(w / 2f, horizon)) { drawRect(glow, size = size) }
        drawLine(pink.copy(alpha = 0.75f), Offset(0f, horizon), Offset(w, horizon), strokeWidth = hair * 1.5f)
        // floor grid: rays from the vanishing point, rows closing up towards the horizon
        for (i in -12..12) {
            drawLine(cyan.copy(alpha = gridAlpha), Offset(w / 2f, horizon), Offset(w / 2f + i * w * 0.2f, h), strokeWidth = hair)
        }
        for (i in 1..9) {
            val t = i / 9f
            val y = horizon + (h - horizon) * t * t
            drawLine(cyan.copy(alpha = gridAlpha * (0.35f + 0.65f * t)), Offset(0f, y), Offset(w, y), strokeWidth = hair)
        }
        // scanlines
        val step = 4.dp.toPx()
        var y = 0f
        while (y < h) {
            drawRect(Color.White.copy(alpha = 0.035f), Offset(0f, y), androidx.compose.ui.geometry.Size(w, hair))
            y += step
        }
    }
}

/** Page background: the neon grid in Cyberpunk, the plain colour (or dark glass fallback) elsewhere. */
@Composable
fun Modifier.pageBackground(p: Palette, glassFallback: Color = Color(0xFF101015)): Modifier =
    if (LocalLook.current.grid) cyberBackdrop(p, gridAlpha = 0.11f) else background(if (p.glass) glassFallback else p.bg)

@Composable
private fun AnimatedGradient(p: Palette) {
    val t = rememberInfiniteTransition(label = "bg")
    // A very slow drift: cheap to draw, and Compose stops the clock while the app is in the background.
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart), label = "angle")
    val glow = lerp(p.bg, p.accent, if (p.dark) 0.22f else 0.16f)
    Box(
        Modifier.fillMaxSize().background(p.bg).drawBehind {
            val a = Math.toRadians(angle.toDouble())
            val d = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * (size.maxDimension * 0.6f)
            drawRect(Brush.linearGradient(listOf(glow, p.bg, p.bgEnd), start = center + d, end = center - d))
        },
    )
}

@Composable
private fun PictureBackground(theme: ThemeSettings, p: Palette) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, theme.assetRev, theme.hasImage) {
        value = if (theme.hasImage) BackgroundImages.load(context) else null
    }
    val bmp = bitmap
    if (bmp == null) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg, p.bgEnd))))
        return
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Image(
            bmp.asImageBitmap(), null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().then(
                if (theme.imageBlur > 0.01f && Build.VERSION.SDK_INT >= 31) Modifier.blur((theme.imageBlur * 24).dp) else Modifier,
            ),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = theme.wallpaperDim)))
    }
}
