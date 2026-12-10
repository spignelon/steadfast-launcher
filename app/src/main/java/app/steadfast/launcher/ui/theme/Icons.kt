package app.steadfast.launcher.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Minimal 24x24 line icons as SVG path data (stroke style, Tabler-like). No icon library needed. */
object SIcons {
    const val Phone = "M5 4h4l2 5l-2.5 1.5a11 11 0 0 0 5 5l1.5 -2.5l5 2v4a2 2 0 0 1 -2 2a16 16 0 0 1 -15 -15a2 2 0 0 1 2 -2"
    const val Camera = "M5 7h1a2 2 0 0 0 2 -2a1 1 0 0 1 1 -1h6a1 1 0 0 1 1 1a2 2 0 0 0 2 2h1a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-9a2 2 0 0 1 2 -2 M9 13a3 3 0 1 0 6 0a3 3 0 0 0 -6 0"
    const val Search = "M3 10a7 7 0 1 0 14 0a7 7 0 1 0 -14 0 M21 21l-6 -6"
    const val Moon = "M12 3c.132 0 .263 0 .393 0a7.5 7.5 0 0 0 7.92 12.446a9 9 0 1 1 -8.313 -12.454z"
    const val Plus = "M12 5v14 M5 12h14"
    const val Check = "M5 12l5 5l10 -10"
    const val Close = "M18 6l-12 12 M6 6l12 12"
    const val Back = "M15 6l-6 6l6 6"
    const val Chevron = "M9 6l6 6l-6 6"
    const val ChevronDown = "M6 9l6 6l6 -6"
    const val Trash = "M4 7h16 M10 11v6 M14 11v6 M5 7l1 12a2 2 0 0 0 2 2h8a2 2 0 0 0 2 -2l1 -12 M9 7v-3a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v3"
    const val Edit = "M4 20h4l10.5 -10.5a2.828 2.828 0 1 0 -4 -4l-10.5 10.5v4 M13.5 6.5l4 4"
    const val Sliders = "M4 6h8 M16 6h4 M14 6a2 2 0 1 0 -4 0a2 2 0 0 0 4 0 M4 12h2 M10 12h10 M8 12a2 2 0 1 0 -4 0a2 2 0 0 0 4 0 M4 18h11 M19 18h1 M17 18a2 2 0 1 0 -4 0a2 2 0 0 0 4 0"
    const val Info = "M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0 M12 9h.01 M11 12h1v4h1"
    const val Eye = "M10 12a2 2 0 1 0 4 0a2 2 0 0 0 -4 0 M21 12c-2.4 4 -5.4 6 -9 6c-3.6 0 -6.6 -2 -9 -6c2.4 -4 5.4 -6 9 -6c3.6 0 6.6 2 9 6"
    const val Palette = "M12 21a9 9 0 0 1 0 -18c4.97 0 9 3.582 9 8c0 1.06 -.474 2.078 -1.318 2.828c-.844 .75 -1.989 1.172 -3.182 1.172h-2.5a2 2 0 0 0 -1 3.75a1.3 1.3 0 0 1 -1 2.25 M8.5 10.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0 M12.5 7.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0 M16.5 10.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0"
    const val Home = "M5 12l-2 0l9 -9l9 9l-2 0 M5 12v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2v-7 M9 21v-6a2 2 0 0 1 2 -2h2a2 2 0 0 1 2 2v6"
    const val Lock = "M5 13a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6 M8 11v-4a4 4 0 1 1 8 0v4"
    const val Clock = "M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0 M12 7v5l3 3"
    const val Pin = "M15 4.5l-4 4l-4 1.5l-1.5 1.5l7 7l1.5 -1.5l1.5 -4l4 -4 M9 15l-4.5 4.5 M14.5 4l5.5 5.5"
    const val Share = "M6 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M12 6a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M12 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M8.7 10.7l6.6 -3.4 M8.7 13.3l6.6 3.4"
    const val Download = "M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2 -2v-2 M7 11l5 5l5 -5 M12 4v12"
    const val Play = "M7 4v16l13 -8z"
    const val Pause = "M6 5h4v14h-4z M14 5h4v14h-4z"
    const val Reset = "M19.95 11a8 8 0 1 0 -.5 4m.5 5v-5h-5"
    const val Flag = "M5 5v16 M5 5h10l-1.5 4l1.5 4h-10"
    const val Skip = "M5 4v16l10 -8z M19 5v14"
    const val Drag = "M5 8h14 M5 12h14 M5 16h14"
    const val Contacts = "M8 7a4 4 0 1 0 8 0a4 4 0 0 0 -8 0 M6 21v-2a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4v2"
    const val Message = "M8 9h8 M8 13h6 M18 4a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3h-5l-5 3v-3h-2a3 3 0 0 1 -3 -3v-8a3 3 0 0 1 3 -3h12"
    const val Calendar = "M4 7a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-12 M16 3v4 M8 3v4 M4 11h16"
}

/** The names a theme's `icons` map can replace. */
val SIconNames: Map<String, String> = mapOf(
    SIcons.Phone to "phone", SIcons.Camera to "camera", SIcons.Search to "search", SIcons.Moon to "focus", SIcons.Plus to "plus",
    SIcons.Check to "check", SIcons.Close to "close", SIcons.Back to "back", SIcons.Chevron to "chevron", SIcons.ChevronDown to "chevron-down",
    SIcons.Trash to "trash", SIcons.Edit to "edit", SIcons.Sliders to "settings", SIcons.Info to "info", SIcons.Eye to "eye",
    SIcons.Palette to "palette", SIcons.Home to "home", SIcons.Lock to "lock", SIcons.Clock to "clock", SIcons.Pin to "pin",
    SIcons.Share to "share", SIcons.Download to "download", SIcons.Play to "play", SIcons.Pause to "pause", SIcons.Reset to "reset",
    SIcons.Flag to "flag", SIcons.Skip to "skip", SIcons.Drag to "drag", SIcons.Contacts to "contacts", SIcons.Message to "message",
    SIcons.Calendar to "calendar",
)

@Composable
fun SIcon(
    path: String,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    strokeWidth: Float = 1.75f,
    /** Spoken by screen readers. Leave null when the icon sits next to text that already says it. */
    description: String? = null,
) {
    val look = LocalLook.current
    val squareish = look.squareish
    val a11y = if (description != null) modifier.semantics { contentDescription = description } else modifier
    val custom = SIconNames[path]?.let { look.images["icon:$it"] }
    if (custom != null) {
        Image(custom, null, a11y.size(size), colorFilter = if (look.spec?.iconTint != false) ColorFilter.tint(tint) else null)
        return
    }
    val parsed = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(a11y.size(size)) {
        val scale = this.size.minDimension / 24f
        withTransform({ scale(scale, scale, pivot = Offset.Zero) }) {
            drawPath(parsed, tint, style = Stroke(width = strokeWidth, cap = if (squareish) StrokeCap.Square else StrokeCap.Round, join = if (squareish) StrokeJoin.Miter else StrokeJoin.Round))
        }
    }
}
