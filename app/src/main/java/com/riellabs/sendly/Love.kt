package com.riellabs.sendly
// Sendly: fondasi owo-drop punya pelacak statistik (Love) — DIMATIKAN total di Sendly.
// Tidak ada data yang dikirim ke mana pun. Stub ini menjaga panggilan lama tetap kompilasi.
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
object Love {
    class Reply(val id: String, val message: String, val quote: String)
    @Volatile var onReply: ((Reply) -> Unit)? = null
    const val WHY = "Sendly tidak menghitung atau mengirim statistik apa pun."
    fun friends(c: Context) = 0
    fun brought(c: Context) = 0
    fun myCode(c: Context): String? = null
    fun canThankFriend(c: Context) = false
    fun askedInvite(c: Context) {}
    fun redeem(c: Context, code: String, done: (String?) -> Unit) = done(null)
    fun keepsakeTitle(tier: Int) = "Sendly"
    fun keepsakeLine(tier: Int, n: Int) = ""
    fun ladderLine(c: Context) = ""
    fun newKeepsake(c: Context) = 0
    fun newFriends(c: Context) = 0
    fun shouldAskInvite(c: Context) = false
    fun shareNudge(c: Context): String? = null
    fun saved(c: Context) {}
    fun resume(c: Context) {}
    fun pause(c: Context) {}
    fun replyRead(c: Context, id: String) {}
    fun feedback(c: Context, m: String, reach: String, done: (Boolean) -> Unit) = done(false)
    fun schedule(c: Context) {}
    fun backgroundSend(c: Context) = false
    fun shareRow(c: Context, mk: (CharSequence, Float, Int) -> TextView, ink: Int, dim: Int, accent: Int, track: Int,
                 ask: ((() -> Unit) -> Unit)? = null): View = LinearLayout(c)
}
class LoveJob : JobService() {
    override fun onStartJob(p: JobParameters?): Boolean = false
    override fun onStopJob(p: JobParameters?): Boolean = false
}
