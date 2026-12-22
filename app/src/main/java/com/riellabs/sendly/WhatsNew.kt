package com.riellabs.sendly
import android.content.Context
object WhatsNew {
    val ITEMS: List<Pair<String, String>> = emptyList()
    @Volatile var shownNow = false
    fun mark(c: Context) {}
    fun due(c: Context) = false
}
