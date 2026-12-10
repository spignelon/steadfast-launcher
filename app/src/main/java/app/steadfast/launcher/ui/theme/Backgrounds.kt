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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.data.themes.Overlay
import kotlin.math.roundToInt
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
        Background.THEME -> ThemeBackgroundLayer(p)
    }
}

/** The wallpaper, colours and overlay of the imported theme that is in use. */
@Composable
private fun ThemeBackgroundLayer(p: Palette) {
    val look = LocalLook.current
    val spec = look.spec ?: return Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg, p.bgEnd))))
    val bg = spec.background
    val img = look.images["wallpaper"]
    val fade by androidx.compose.animation.core.animateFloatAsState(if (img != null) 1f else 0f, tween(450), label = "wallfade")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg, p.bgEnd)))) {
        if (img != null) {
            Canvas(
                Modifier.fillMaxSize().graphicsLayer { alpha = fade }.then(
                    if (bg.blur > 0.01f && Build.VERSION.SDK_INT >= 31) Modifier.blur((bg.blur * 24).dp) else Modifier,
                ),
            ) { drawCover(img, bg.focusX, bg.focusY) }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = bg.dim.coerceIn(0f, 0.9f))))
        }
        if (bg.fadeBottom > 0f || bg.fadeTop > 0f) {
            Box(Modifier.fillMaxSize().drawBehind {
                if (bg.fadeBottom > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.bg.copy(alpha = bg.fadeBottom.coerceIn(0f, 1f))), startY = size.height * 0.45f, endY = size.height))
                if (bg.fadeTop > 0f) drawRect(Brush.verticalGradient(listOf(p.bg.copy(alpha = bg.fadeTop.coerceIn(0f, 1f)), Color.Transparent), startY = 0f, endY = size.height * 0.3f))
            })
        }
        OverlayLayer(look)
    }
}

/** Fills the area with [img], cropped to cover, keeping the point ([fx], [fy]) of the picture in view. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCover(img: ImageBitmap, fx: Float, fy: Float) {
    val w = size.width
    val h = size.height
    val scale = maxOf(w / img.width, h / img.height)
    val srcW = (w / scale).roundToInt().coerceIn(1, img.width)
    val srcH = (h / scale).roundToInt().coerceIn(1, img.height)
    val sx = ((img.width - srcW) * fx.coerceIn(0f, 1f)).roundToInt()
    val sy = ((img.height - srcH) * fy.coerceIn(0f, 1f)).roundToInt()
    drawImage(img, IntOffset(sx, sy), IntSize(srcW, srcH), IntOffset.Zero, IntSize(w.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.Medium)
}

/** Scanlines, grain, vignette, dots or grid over a background, as the theme asks. Drawn once and cached. */
@Composable
fun OverlayLayer(look: Look) {
    val spec = look.spec ?: return
    val o = spec.background
    if (o.overlay == Overlay.NONE) return
    val p = LocalPalette.current
    val color = parseColor(o.overlayColor) ?: if (o.overlay == Overlay.VIGNETTE) Color.Black else if (p.dark) Color.White else Color.Black
    val a = o.overlayAlpha.coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val h = size.height
        val hair = 1.dp.toPx()
        val points: List<Offset>? = when (o.overlay) {
            Overlay.GRAIN -> {
                val r = kotlin.random.Random(7)
                List(2600) { Offset(r.nextFloat() * w, r.nextFloat() * h) }
            }
            Overlay.DOTS -> {
                val step = 16.dp.toPx()
                buildList { var y = step / 2; while (y < h) { var x = step / 2; while (x < w) { add(Offset(x, y)); x += step }; y += step } }
            }
            else -> null
        }
        val vignette = Brush.radialGradient(listOf(Color.Transparent, color.copy(alpha = a * 8f)), center = Offset(w / 2f, h / 2f), radius = maxOf(w, h) * 0.75f)
        onDrawBehind {
            when (o.overlay) {
                Overlay.SCANLINES -> { var y = 0f; while (y < h) { drawRect(color.copy(alpha = a), Offset(0f, y), androidx.compose.ui.geometry.Size(w, hair)); y += 4.dp.toPx() } }
                Overlay.GRAIN -> drawPoints(points!!, PointMode.Points, color.copy(alpha = a * 3f), strokeWidth = 1.4.dp.toPx())
                Overlay.DOTS -> drawPoints(points!!, PointMode.Points, color.copy(alpha = a * 2f), strokeWidth = 1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                Overlay.VIGNETTE -> drawRect(vignette)
                Overlay.GRID -> {
                    val step = 36.dp.toPx()
                    var x = 0f; while (x < w) { drawLine(color.copy(alpha = a), Offset(x, 0f), Offset(x, h), hair); x += step }
                    var y = 0f; while (y < h) { drawLine(color.copy(alpha = a), Offset(0f, y), Offset(w, y), hair); y += step }
                }
                Overlay.NONE -> {}
            }
        }
    })
}

/**
 * Behind full-screen pages: the theme's settings picture (or the home picture, softened) while the theme's scene
 * is on, otherwise the plain colour (or a dark fallback on glass).
 */
@Composable
fun Modifier.pageBackground(p: Palette, glassFallback: Color = Color(0xFF101015)): Modifier {
    val look = LocalLook.current
    val spec = look.spec
    if (look.scene && spec != null) {
        val img = look.images["pagesbg"]
        val dim = spec.background.pagesDim.coerceIn(0f, 0.95f)
        return this.background(Brush.verticalGradient(listOf(p.bg, p.bgEnd))).drawBehind {
            if (img != null) {
                drawCover(img, spec.background.focusX, spec.background.focusY)
                drawRect(Color.Black.copy(alpha = dim))
            }
        }
    }
    return background(if (p.glass) glassFallback else p.bg)
}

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
