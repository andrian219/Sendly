package com.riellabs.sendly

// Sendly look: clean white / near-black green, Sendly green accent. Foundation is engine only.
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.widget.FrameLayout


object Pal {
    // Fixed colours: QR codes and anything drawn on a fixed colour
    const val NAVY = 0xFF10231A.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val INK2 = 0xFF4A6355.toInt()
    const val RUST = 0xFF16A34A.toInt()
    const val SKYMID = 0xFFD9F2E2.toInt()
    const val orange = 0xFF22C55E.toInt()
    const val peach = 0xFF86EFAC.toInt()
    const val green = 0xFF1F7A50.toInt()
    const val greenBar = 0xFF2F9E6A.toInt()
    const val crate = 0xFFD9A15B.toInt()
    const val crateLine = 0xFFB97E3C.toInt()

    /** Day flight or night flight: follows the phone's dark theme */
    var dark = false; private set
    // Theme colours. "navy" = ink and strong fills, "white" = cards and sheets (they swap at night)
    var sky = 0; var skyMid = 0; var sunset = 0
    var navy = 0; var ink2 = 0; var white = 0; var rust = 0; var brown = 0
    var track = 0; var paleBlue = 0; var palePeach = 0; var glass = 0
    var dropCard = 0; var edge = 0
    init { set(false) }

    /** the person's pick: "auto" follows the phone, "day" or "night" stays put */
    fun look(c: Context): String = c.getSharedPreferences("look", Context.MODE_PRIVATE).getString("sky", "auto") ?: "auto"
    fun setLook(c: Context, v: String) { c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putString("sky", v).apply() }
    fun phoneNight(c: Context) = (c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    fun sync(c: Context): Boolean { return set(when (look(c)) { "day" -> false; "night" -> true; else -> phoneNight(c) }) }

    /** true when the theme changed */
    fun set(night: Boolean): Boolean {
        val changed = night != dark || navy == 0
        dark = night
        if (!night) {
            sky = 0xFFFFFFFF.toInt(); skyMid = 0xFFF2F7F3.toInt(); sunset = 0xFFEAF7EF.toInt()
            navy = NAVY; ink2 = INK2; white = WHITE; rust = RUST; brown = 0xFF14532D.toInt()
            track = 0xFFDCE9E0.toInt(); paleBlue = 0xFFEFF8F2.toInt(); palePeach = 0xFFE2F5E9.toInt(); glass = 0xD9FFFFFF.toInt()
            dropCard = 0xFF16A34A.toInt(); edge = 0xFFDCE9E0.toInt()
        } else {
            sky = 0xFF0B100D.toInt(); skyMid = 0xFF101713.toInt(); sunset = 0xFF14201A.toInt()
            navy = 0xFFEAF7EF.toInt(); ink2 = 0xFFA9C8B4.toInt(); white = 0xFF16241C.toInt(); rust = 0xFF22C55E.toInt(); brown = 0xFF86EFAC.toInt()
            track = 0xFF24382C.toInt(); paleBlue = 0xFF1C2E24.toInt(); palePeach = 0xFF23402E.toInt(); glass = 0xCC16241C.toInt()
            dropCard = 0xFF16A34A.toInt(); edge = 0x1FFFFFFF
        }
        return changed
    }
}

fun Context.dp(v: Float) = v * resources.displayMetrics.density
fun Context.dpi(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
val HEAD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
/** Display face for the wordmark and big titles (a bundled rounded font when present, else the system black weight) */
var DISPLAY: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
val MED: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

fun Context.round(color: Int, radiusDp: Float, strokeColor: Int = 0, strokeDp: Float = 0f, dashed: Boolean = false) =
    GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radiusDp)
        if (strokeDp > 0) { if (dashed) setStroke(dp(strokeDp).toInt(), strokeColor, dp(7f), dp(5f)) else setStroke(dp(strokeDp).toInt(), strokeColor) }
    }

fun mb(n: Long): String = when {
    n < 0 -> "?"
    n >= 1L shl 30 -> "%.1f GB".format(n / 1073741824.0)
    n >= 1L shl 20 -> "%.0f MB".format(n / 1048576.0)
    else -> "%.0f KB".format((n / 1024.0).coerceAtLeast(1.0))
}

/** Sendly background: plain surface, no illustration. Party screens sit on dark green. */
class SkyView(c: Context, private var night: Boolean = false) : FrameLayout(c) {
    fun night(n: Boolean) { if (n != night) { night = n; retheme() } }
    fun retheme() { setBackgroundColor(if (night) 0xFF0E1A13.toInt() else Pal.sky) }
    init { retheme() }
}

/** Sendly logo: white paper plane with speed trail on a green tile (approved design no. 1). */
class LogoTile(c: Context) : android.view.View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { contentDescription = "Sendly" }
    override fun onDraw(cv: Canvas) {
        val s = minOf(width, height) / 108f
        cv.save(); cv.scale(s, s)
        p.style = Paint.Style.FILL; p.color = 0xFF16A34A.toInt()
        cv.drawRoundRect(0f, 0f, 108f, 108f, 24f, 24f, p)
        fun tri(x1:Float,y1:Float,x2:Float,y2:Float,x3:Float,y3:Float,col:Int){
            p.color=col; cv.drawPath(android.graphics.Path().apply{moveTo(x1,y1);lineTo(x2,y2);lineTo(x3,y3);close()}, p) }
        tri(84f,24f, 28f,50f, 48f,58f, Pal.WHITE)
        tri(84f,24f, 48f,58f, 58f,80f, 0xFFD9F2E2.toInt())
        tri(48f,58f, 52f,70f, 58f,62f, 0xFFA7E8BC.toInt())
        p.style = Paint.Style.STROKE; p.color = Pal.WHITE; p.strokeWidth = 3.5f; p.strokeCap = Paint.Cap.ROUND
        cv.drawLine(20f,66f,36f,60f,p); cv.drawLine(18f,76f,34f,70f,p); cv.drawLine(24f,86f,38f,79f,p)
        cv.restore()
    }
}

/** Sendly wordmark: plain bold ink, follows theme. */
class Wordmark(c: Context, private val word: String = "Sendly", private val sizeSp: Float = 30f) : android.view.View(c) {
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = DISPLAY; textSize = sizeSp * c.resources.displayMetrics.scaledDensity }
    private val pad = c.dp(2f)
    init { contentDescription = word }
    override fun onMeasure(ws: Int, hs: Int) {
        val fm = tp.fontMetrics
        setMeasuredDimension(resolveSize((tp.measureText(word) + pad * 2).toInt(), ws), (fm.descent - fm.ascent + pad * 2).toInt())
    }
    override fun onDraw(cv: Canvas) {
        tp.color = Pal.navy
        cv.drawText(word, pad, -tp.fontMetrics.ascent + pad, tp)
    }
}

/** Lingkaran persen pengiriman sesuai desain persetujuan. */
class PercentRing(c: Context, private val frac: Float, private val label: String) : android.view.View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onMeasure(w: Int, h: Int) { val s = context.dpi(190); setMeasuredDimension(s, s) }
    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) / 2f - context.dp(14f)
        p.style = Paint.Style.STROKE; p.strokeWidth = context.dp(13f); p.strokeCap = Paint.Cap.ROUND
        p.color = Pal.track; cv.drawCircle(cx, cy, r, p)
        p.color = Pal.rust; cv.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * frac.coerceIn(0f, 1f), false, p)
        p.style = Paint.Style.FILL; p.color = Pal.navy; p.typeface = HEAD; p.textAlign = Paint.Align.CENTER
        p.textSize = context.dp(40f); cv.drawText(label, cx, cy + context.dp(8f), p)
        p.textSize = context.dp(12f); p.color = Pal.ink2; cv.drawText(Lang.t(context, "Sending files"), cx, cy + context.dp(30f), p)
    }
}
