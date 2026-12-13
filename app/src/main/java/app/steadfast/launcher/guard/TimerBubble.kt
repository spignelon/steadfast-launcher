package app.steadfast.launcher.guard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.graphics.ColorUtils

/**
 * The small floating clock. A plain view in its own window (an accessibility overlay, so it needs no "display over other
 * apps" permission). Drag it anywhere. Its place is kept as fractions of the free space, so it survives rotation.
 */
class TimerBubble(
    private val context: Context,
    private val windowType: Int,
    private val onMoved: (x: Float, y: Float) -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density
    private val background = GradientDrawable().apply { cornerRadius = 14 * density }
    val view: TextView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fontFeatureSettings = "tnum" // equal-width digits so the pill doesn't jiggle every second
        gravity = Gravity.CENTER
        includeFontPadding = false
        setPadding((11 * density).toInt(), (5 * density).toInt(), (11 * density).toInt(), (5 * density).toInt())
        background = this@TimerBubble.background
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    var shown = false
        private set
    private var fx = 1f
    private var fy = 0.25f
    private var dragging = false

    init { attachDrag() }

    /** A little air between the pill and the screen edge, so it never looks cut off. */
    private val margin = (6 * density).toInt()

    /** Free space the pill can move in: the screen less the pill itself and the margin. */
    private fun room(): Pair<Int, Int> {
        val (w, h) = screen()
        return (w - view.width - 2 * margin).coerceAtLeast(0) to (h - view.height - 2 * margin).coerceAtLeast(0)
    }

    @Suppress("DEPRECATION")
    private fun screen(): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.let { it.width() to it.height() }
        else context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    /** Colour of the pill; the text switches between black and white to stay readable. */
    private var color: Long? = null

    fun setColor(argb: Long) {
        if (color == argb) return
        color = argb
        val c = argb.toInt()
        background.setColor(c)
        val lightPill = ColorUtils.calculateLuminance(c or 0xFF000000.toInt()) > 0.5
        // A thin edge keeps a dark pill visible on a dark app and a light one on a light app.
        background.setStroke(maxOf(1, density.toInt()), if (lightPill) 0x33000000 else 0x40FFFFFF)
        view.setTextColor(if (lightPill) 0xFF111111.toInt() else 0xFFFFFFFF.toInt())
    }

    fun setText(text: String) { if (view.text.toString() != text) view.text = text }

    fun setPosition(x: Float, y: Float) {
        if (dragging) return
        val nx = x.coerceIn(0f, 1f); val ny = y.coerceIn(0f, 1f)
        if (nx == fx && ny == fy && placed) return
        fx = nx; fy = ny
        apply()
    }

    /** True once the pill has been put at its place since it was last shown. */
    private var placed = false

    private fun apply() {
        if (!shown) return
        val (rw, rh) = room()
        params.x = margin + (fx * rw).toInt()
        params.y = margin + (fy * rh).toInt()
        runCatching { wm.updateViewLayout(view, params) }
        placed = true
    }

    fun show() {
        if (shown) return
        params.x = 0; params.y = 0
        val ok = runCatching { wm.addView(view, params) }.isSuccess
        shown = ok
        // The pill has no size until it has been laid out once, so place it afterwards.
        if (ok) view.post { apply() }
    }

    fun hide() {
        if (!shown) return
        shown = false
        placed = false
        dragging = false
        runCatching { wm.removeView(view) }
    }

    /** The screen changed shape: put the pill back in the same relative place. */
    fun relayout() { if (shown) view.post { apply() } }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag() {
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val (rw, rh) = room()
                    params.x = (startX + (e.rawX - downX).toInt()).coerceIn(margin, margin + rw)
                    params.y = (startY + (e.rawY - downY).toInt()).coerceIn(margin, margin + rh)
                    runCatching { wm.updateViewLayout(v, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    val (rw, rh) = room()
                    fx = if (rw > 0) (params.x - margin).toFloat() / rw else 1f
                    fy = if (rh > 0) (params.y - margin).toFloat() / rh else 0f
                    onMoved(fx, fy)
                    true
                }
                else -> false
            }
        }
    }
}
