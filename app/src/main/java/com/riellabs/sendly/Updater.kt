package com.riellabs.sendly
// Pembaruan: hanya rilis resmi GitHub andrian219/Sendly.
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import org.json.JSONObject
import java.net.URL
object Updater {
    data class Release(val version: String, val notes: String, val url: String, val size: Long)
    fun auto(c: Context) = c.getSharedPreferences("upd", Context.MODE_PRIVATE).getBoolean("auto", true)
    fun setAuto(c: Context, v: Boolean) = c.getSharedPreferences("upd", Context.MODE_PRIVATE).edit().putBoolean("auto", v).apply()
    fun current(c: Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0" } catch (_: Exception) { "0" }
    fun online(c: Context): Boolean = try { c.getSystemService(ConnectivityManager::class.java).activeNetwork != null } catch (_: Exception) { false }
    fun metered(c: Context) = try { c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered } catch (_: Exception) { true }
    private fun newer(a: String, b: String): Boolean { // a > b, format x.yy
        fun parts(v: String) = v.trim().removePrefix("v").split(".").map { it.filter { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) { val d = (x.getOrElse(i){0}) - (y.getOrElse(i){0}); if (d != 0) return d > 0 }
        return false
    }
    fun check(c: Context, repo: String, force: Boolean, done: (Release?) -> Unit) {
        if (!force && !auto(c)) { done(null); return }
        Thread {
            val r = try {
                val conn = URL("https://api.github.com/repos/andrian219/Sendly/releases/latest").openConnection()
                conn.setRequestProperty("Accept", "application/vnd.github+json"); conn.connectTimeout = 8000; conn.readTimeout = 8000
                val j = JSONObject(conn.getInputStream().bufferedReader().readText())
                if (j.optBoolean("prerelease") || j.optBoolean("draft")) null else {
                    val tag = j.optString("tag_name").removePrefix("v")
                    val assets = j.optJSONArray("assets"); var url = ""; var size = 0L
                    if (assets != null) for (i in 0 until assets.length()) { val a = assets.getJSONObject(i)
                        if (a.optString("name").endsWith(".apk")) { url = a.optString("browser_download_url"); size = a.optLong("size"); break } }
                    if (tag.isNotBlank() && url.isNotBlank() && newer(tag, current(c)))
                        Release(tag, j.optString("body"), url, size).also {
                            c.getSharedPreferences("upd", Context.MODE_PRIVATE).edit().putString("ver", it.version).putString("url", it.url).putLong("size", it.size).apply() }
                    else null
                }
            } catch (_: Exception) { null }
            (c as? Activity)?.runOnUiThread { done(r) } ?: done(r)
        }.start()
    }
    fun available(c: Context): Release? {
        val p = c.getSharedPreferences("upd", Context.MODE_PRIVATE)
        val v = p.getString("ver", "") ?: ""; val u = p.getString("url", "") ?: ""
        return if (v.isNotBlank() && u.isNotBlank() && newer(v, current(c)) && p.getString("later", "") != v) Release(v, "", u, p.getLong("size", 0)) else null
    }
    fun ready(c: Context, r: Release) = false
    fun later(c: Context, r: Release) { c.getSharedPreferences("upd", Context.MODE_PRIVATE).edit().putString("later", r.version).apply() }
    fun start(a: Activity, r: Release, status: (String) -> Unit) {
        status(Lang.t(a, "Opening the official download page."))
        try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url))) } catch (_: Exception) { status(Lang.t(a, "The download page could not be opened.")) }
    }
    fun resume(a: Activity) {}
}
class UpdateReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {} }
