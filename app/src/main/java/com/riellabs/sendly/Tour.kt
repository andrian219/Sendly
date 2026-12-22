package com.riellabs.sendly

// Sendly welcome + guide. Own design: logo tile, Indonesian by default, no mascot, no tour spotlight.
import android.app.Activity
import android.content.Context
import android.view.Gravity

object Tour {
    private fun p(c: Context) = c.getSharedPreferences("tour", Context.MODE_PRIVATE)
    fun welcomed(c: Context) = p(c).getBoolean("welcomed", false)
    fun used(c: Context, id: String) { p(c).edit().putBoolean("used_$id", true).apply() }

    /** first open: Sendly welcome, once */
    fun welcome(a: Activity, app: String, onTour: () -> Unit) {
        val (dlg, box) = a.openSheet()
        box.addView(LogoTile(a), lin(a.dpi(84), a.dpi(84)))
        box.addView(a.label("Welcome to Sendly", 22f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER },
            lin(MATCH, WRAP).apply { topMargin = a.dpi(14) })
        box.addView(a.label("Send files without internet and without ads. Pick files, show the code, the other phone scans it.",
            15f, Pal.ink2, MED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f) },
            lin(MATCH, WRAP).apply { topMargin = a.dpi(10) })
        box.addView(a.sheetBtn("See the guide", true) { dlg.dismiss(); onTour() }, lin(MATCH, WRAP).apply { topMargin = a.dpi(22) })
        box.addView(a.quiet("Start") { dlg.dismiss() }, lin(MATCH, WRAP))
        dlg.setOnDismissListener { p(a).edit().putBoolean("welcomed", true).apply() }
        dlg.show()
    }

    /** guide: four short steps, replayable from Settings */
    fun guide(a: Activity) {
        val (dlg, box) = a.openSheet()
        box.addView(LogoTile(a), lin(a.dpi(64), a.dpi(64)))
        box.addView(a.label("How Sendly works", 21f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER },
            lin(MATCH, WRAP).apply { topMargin = a.dpi(12) })
        for ((t, b) in listOf(
            "Send" to "Pick photos, videos, files or an installed app. Sendly opens its own Wi-Fi and shows a code.",
            "Receive" to "Tap Receive and scan the sender's code. Nothing lands without your yes.",
            "No app on the other phone" to "They scan with the camera, join the Wi-Fi, then download from the browser page.",
            "Group send" to "Everyone adds their photos to one album and gets everyone else's.")) {
            box.addView(a.label(t, 16f, Pal.rust, HEAD), lin(MATCH, WRAP).apply { topMargin = a.dpi(16) })
            box.addView(a.label(b, 14.5f, Pal.navy).apply { setLineSpacing(0f, 1.3f) }, lin(MATCH, WRAP).apply { topMargin = a.dpi(3) })
        }
        box.addView(a.sheetBtn("Got it", true) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = a.dpi(22) })
        dlg.show()
    }
}
