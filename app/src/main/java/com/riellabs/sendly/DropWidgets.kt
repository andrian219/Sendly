package com.riellabs.sendly

import android.content.Context
import android.graphics.*

/** Sendly widgets: plain green/white card, logo plane, no illustration. */
private fun Canvas.card(w: Float, h: Float) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Pal.white }
    drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), 22f, 22f, p)
}
private fun Canvas.logo(x: Float, y: Float, s: Float) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = 0xFF16A34A.toInt(); drawRoundRect(RectF(x, y, x + 54 * s, y + 54 * s), 13 * s, 13 * s, p)
    fun tri(x1:Float,y1:Float,x2:Float,y2:Float,x3:Float,y3:Float,col:Int){
        p.color=col; drawPath(Path().apply{moveTo(x+x1*s,y+y1*s);lineTo(x+x2*s,y+y2*s);lineTo(x+x3*s,y+y3*s);close()}, p) }
    tri(42f,12f, 14f,25f, 24f,29f, Pal.WHITE)
    tri(42f,12f, 24f,29f, 29f,40f, 0xFFD9F2E2.toInt())
    p.style = Paint.Style.STROKE; p.color = Pal.WHITE; p.strokeWidth = 2f * s; p.strokeCap = Paint.Cap.ROUND
    drawLine(x+10*s,y+33*s,x+18*s,y+30*s,p); drawLine(x+9*s,y+38*s,x+17*s,y+35*s,p)
}

class CatchWidget : SendlyWidget() {
    override fun tap(c: Context) = Widgets.open(c, "catch")
    override fun paint(c: Context, cv: Canvas, w: Float, h: Float) {
        cv.card(w, h)
        val small = h < 70f
        cv.logo(14f, if (small) h / 2 - 16f else 16f, if (small) 0.6f else 0.85f)
        val tx = if (small) 56f else 76f
        if (small) cv.text(Lang.t(c, "Receive"), tx, h / 2 + 6f, 17f, Pal.navy, HEAD, max = w - tx - 8f)
        else {
            cv.text(Lang.t(c, "Receive"), tx, 38f, 20f, Pal.navy, HEAD, max = w - tx - 10f)
            cv.text(Lang.t(c, "Scan the sender's code"), tx, 56f, 12f, Pal.ink2, MED, max = w - tx - 10f)
            if (h > 120f) cv.text(Lang.t(c, "No internet · No ads"), w / 2, h - 16f, 12f, Pal.rust, HEAD, Paint.Align.CENTER, max = w - 20f)
        }
    }
}

class SavedWidget : SendlyWidget() {
    override fun paint(c: Context, cv: Canvas, w: Float, h: Float) {
        cv.card(w, h)
        val moved = Stats.total(c)
        val small = h < 70f
        cv.logo(w - (if (small) 46f else 60f), if (small) h / 2 - 16f else 14f, if (small) 0.6f else 0.85f)
        val big = if (moved <= 0) "0 MB" else mb(moved)
        if (small) {
            cv.text(big, 14f, h / 2 + 2f, 18f, Pal.navy, HEAD, max = w - 70f)
            cv.text(Lang.t(c, "sent, zero data"), 14f, h / 2 + 17f, 10.5f, Pal.ink2, MED, max = w - 70f)
        } else {
            cv.text(big, 14f, 52f, 26f, Pal.navy, HEAD, max = w - 28f)
            cv.text(Lang.t(c, "sent with zero data"), 14f, 70f, 12f, Pal.ink2, MED, max = w - 28f)
            if (h > 120f) cv.text(Lang.t(c, "No internet · No ads"), w / 2, h - 16f, 11.5f, Pal.rust, HEAD, Paint.Align.CENTER, max = w - 20f)
        }
    }
}
