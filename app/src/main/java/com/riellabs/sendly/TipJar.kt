package com.riellabs.sendly
import android.content.Context
object TipJar {
    fun happy(c: Context, strong: Boolean = false) {}
    fun due(c: Context) = false
    fun answered(c: Context, tipped: Boolean) {}
    fun canTip(c: Context) = false
    fun line(c: Context) = "Sendly gratis, tanpa iklan."
}
