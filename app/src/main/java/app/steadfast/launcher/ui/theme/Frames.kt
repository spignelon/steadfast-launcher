package app.steadfast.launcher.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.steadfast.launcher.data.themes.FrameStyle
import kotlin.math.roundToInt

/** A card, sheet or field surface: the theme's panel frame around [fill] (the normal surface colour). */
@Composable
fun Modifier.panelFrame(shape: Shape, fill: Color, opaque: Boolean = false): Modifier =
    framed(LocalLook.current.panel, null, shape, fill, opaque)

/**
 * A button surface. [fill] is its normal background, [active] means filled or selected (the pressed picture of
 * a 9-slice button). The theme decides the rest.
 */
@Composable
fun Modifier.buttonFrame(shape: Shape, fill: Color, active: Boolean = false): Modifier {
    val f = LocalLook.current.button
    return framed(f, if (active) f.imageActive ?: f.image else f.image, shape, fill)
}

/** The frame, picture and text colours for a label that sits on a button of this theme. */
@Composable
fun buttonTextColor(default: Color): Color = LocalLook.current.button.takeIf { it.isImage }?.textColor ?: default

private fun Modifier.framed(f: ResolvedFrame, img: ImageBitmap?, shape: Shape, fill: Color, opaque: Boolean = false): Modifier {
    if (f.style == FrameStyle.NONE) return this.clip(shape).background(fill)
    val image = f.style == FrameStyle.IMAGE && img != null
    val s = if (image) RectangleShape else shape
    var m: Modifier = this
    if (f.style == FrameStyle.GLOW) m = m.glowBehind(f.glow, f.glowRadius.value, s)
    m = if (image) m.drawBehind { nineSlice(img!!, f) }.padding(f.inset)
    else m.clip(s).background((f.fill ?: fill).let { if (opaque && it.alpha < 0.97f) it.copy(alpha = 0.97f) else it })
    return when (f.style) {
        FrameStyle.LINE, FrameStyle.GLOW -> m.border(f.borderWidth, f.border, s)
        FrameStyle.DOUBLE -> m.border(f.borderWidth, f.border, s).drawWithContent {
            drawContent()
            val inset = 4.dp.toPx() + f.borderWidth.toPx()
            val outline = s.createOutline(size, layoutDirection, this)
            val sx = (size.width - 2 * inset) / size.width
            val sy = (size.height - 2 * inset) / size.height
            translate(inset, inset) { scale(sx, sy, pivot = Offset.Zero) { drawOutline(outline, f.border.copy(alpha = 0.6f * f.border.alpha), style = Stroke(f.borderWidth.toPx())) } }
        }
        FrameStyle.TICKS -> m.border(f.borderWidth, f.border.copy(alpha = 0.4f * f.border.alpha), s).drawWithContent {
            drawContent()
            val t = f.tick.toPx()
            val w = 2.5.dp.toPx()
            drawLine(f.border, Offset(size.width - t, w / 2), Offset(size.width, w / 2), strokeWidth = w)
            drawLine(f.accent, Offset(0f, size.height - w / 2), Offset(t, size.height - w / 2), strokeWidth = w)
        }
        FrameStyle.BEVEL -> m.drawWithContent {
            drawContent()
            val w = f.borderWidth.toPx().coerceAtLeast(1f) * 2f
            // light edge top and left, dark edge bottom and right: the raised-block look
            drawRect(f.border, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, w))
            drawRect(f.border, Offset.Zero, androidx.compose.ui.geometry.Size(w, size.height))
            drawRect(f.accent, Offset(0f, size.height - w), androidx.compose.ui.geometry.Size(size.width, w))
            drawRect(f.accent, Offset(size.width - w, 0f), androidx.compose.ui.geometry.Size(w, size.height))
        }
        else -> m
    }
}

/** A soft outer glow: a few widening, fading strokes around the outline, drawn under the surface. */
private fun Modifier.glowBehind(color: Color, radiusDp: Float, shape: Shape): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val steps = 6
    val r = radiusDp.dp.toPx()
    for (i in steps downTo 1) {
        drawOutline(outline, color.copy(alpha = 0.20f * (1f - (i - 1f) / steps)), style = Stroke(r * 2f * i / steps))
    }
}

/** Draws [img] stretched over the whole area with its corners and edges kept crisp (a 9-slice). */
private fun DrawScope.nineSlice(img: ImageBitmap, f: ResolvedFrame) {
    val (l, t, r, b) = f.slice
    val sc = f.scale * density
    val w = size.width
    val h = size.height
    val iw = img.width
    val ih = img.height
    val dl = minOf(l * sc, w / 2f)
    val dr = minOf(r * sc, w / 2f)
    val dt = minOf(t * sc, h / 2f)
    val db = minOf(b * sc, h / 2f)
    val q = if (f.pixelated) FilterQuality.None else FilterQuality.Medium
    fun part(sx: Int, sy: Int, sw: Int, sh: Int, dx: Float, dy: Float, dw: Float, dh: Float) {
        if (sw <= 0 || sh <= 0 || dw < 0.5f || dh < 0.5f) return
        val x0 = dx.roundToInt(); val y0 = dy.roundToInt()
        drawImage(img, IntOffset(sx, sy), IntSize(sw, sh), IntOffset(x0, y0), IntSize((dx + dw).roundToInt() - x0, (dy + dh).roundToInt() - y0), filterQuality = q)
    }
    val mw = iw - l - r
    val mh = ih - t - b
    part(0, 0, l, t, 0f, 0f, dl, dt)
    part(l, 0, mw, t, dl, 0f, w - dl - dr, dt)
    part(iw - r, 0, r, t, w - dr, 0f, dr, dt)
    part(0, t, l, mh, 0f, dt, dl, h - dt - db)
    part(l, t, mw, mh, dl, dt, w - dl - dr, h - dt - db)
    part(iw - r, t, r, mh, w - dr, dt, dr, h - dt - db)
    part(0, ih - b, l, b, 0f, h - db, dl, db)
    part(l, ih - b, mw, b, dl, h - db, w - dl - dr, db)
    part(iw - r, ih - b, r, b, w - dr, h - db, dr, db)
}
