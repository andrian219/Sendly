package com.riellabs.sendly
// Sendly: updater fondasi menunjuk repo owo-drop — dimatikan. Rilis Sendly lewat GitHub Riel.
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
object Updater {
    data class Release(val version: String, val notes: String, val url: String, val size: Long)
    fun current(c: Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0" } catch (_: Exception) { "0" }
    fun online(c: Context): Boolean = try {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } != null
    } catch (_: Exception) { false }
    fun metered(c: Context) = try { c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered } catch (_: Exception) { true }
    fun check(c: Context, repo: String, force: Boolean, done: (Release?) -> Unit) = done(null)
    fun available(c: Context): Release? = null
    fun ready(c: Context, r: Release) = false
    fun later(c: Context, r: Release) {}
    fun start(a: Activity, r: Release, status: (String) -> Unit) {}
    fun resume(a: Activity) {}
}
class UpdateReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {} }
