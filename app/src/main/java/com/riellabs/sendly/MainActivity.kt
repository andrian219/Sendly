package com.riellabs.sendly

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanOptions
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var root: SkyView
    private var screen = "home"          // home, drop, catch, catchhost, joining, sheet, catching, sending
    private var dyn: LinearLayout? = null // the part of the screen that refreshes with progress
    private var step2 = false
    private val qrCache = HashMap<String, Bitmap>()
    private val shownOffers = HashSet<String>()
    private var afterPick: String = "drop" // what picked files are for: "drop" (share) or "send" (to a phone in catch mode)
    private var afterPerms: (() -> Unit)? = null
    private val listener = { refresh() }
    private var landedShown = false
    private var scroll: ScrollView? = null
    private var dropCardV: View? = null; private var catchCardV: View? = null; private var partyV: View? = null; private var toolsV: View? = null
    private var pcSlot: LinearLayout? = null; private var pcSeen = ""   // DROP for PC: computers on this Wi-Fi, on Home
    private var updSlot: FrameLayout? = null
    private var wasWelcomed = false
    private var shownDark = false
    private var forcedNight: Boolean? = null
    companion object { private var firstRun: Boolean? = null }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (BuildConfig.DEBUG && intent.hasExtra("night")) forcedNight = intent.getBooleanExtra("night", false)   // test hook: preview a theme without touching the phone's setting
        Pal.sync(this)
        window.statusBarColor = Color.TRANSPARENT; window.navigationBarColor = Color.TRANSPARENT
        root = SkyView(this); setContentView(root)
        screen = when (Hub.mode) { "drop" -> "drop"; "catch" -> "catchhost"; "party" -> "home"; "join" -> "joining"; else -> "home" }
        if (firstRun == null) firstRun = !Tour.welcomed(this)   // once per app session: a rebuilt screen is not a "second launch"
        wasWelcomed = firstRun == false
        show(screen)
        handle(intent)
        if (screen == "home") root.postDelayed({ if (screen == "home" && !isFinishing) welcomeOrTip() }, 900)
    }
    /** Day flight / night flight: the phone switched theme while Sendly was open */
    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        if (forcedNight != null) return
        Pal.sync(this)
        if (Pal.dark != shownDark) show(screen)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }
    override fun onResume() {
        super.onResume(); Hub.listen(listener); Lan.start(this); refresh()
        Updater.resume(this)
        if (screen == "home") nudges()
        Updater.check(this, Kit.REPO, false) { r -> updStrip(); if (screen == "home") r?.let { offerUpdate(it) } }
    }
    override fun onPause() { Lan.stopWhenIdle(); Hub.unlisten(listener); super.onPause() }

    // ------------------------------------------------------------------ Sendly sheets
    /** one gentle thing at a time on Home: sorry-note after a crash, friend cheer, invite ask, or a tip ask */
    private fun nudges() {
        if (Crash.unseen(this)) root.post { if (!isFinishing) Kit.crash(this) }
    }
    private fun offerUpdate(r: Updater.Release) = Kit.offerUpdate(this, r) { updStrip() }
    private fun updStrip() {
        val slot = updSlot ?: return
        slot.removeAllViews()
        val r = Updater.available(this) ?: return
        slot.addView(Kit.updateStrip(this, r) { offerUpdate(r) }, FrameLayout.LayoutParams(-1, -2).apply { topMargin = dpi(10) })
    }
    private fun about() = Kit.about(this, onTour = { tour() }, onUpdate = { Kit.checkNow(this) { offerUpdate(it) } }, onShare = { Kit.share(this) }, onLook = { show(screen); Widgets.refresh(this) })
    /** first open: welcome + tour; later: What's new once after an update, or now and then a tip */
    private fun welcomeOrTip() {
        if (!Tour.welcomed(this)) { WhatsNew.mark(this); Tour.welcome(this, "Sendly") { tour() }; return }
        if (WhatsNew.due(this)) { Kit.whatsNew(this); return }
    }
    private fun tour() = Tour.guide(this)

    // ------------------------------------------------------------------ entry points
    private fun handle(i: Intent?) {
        i ?: return
        if (i.getStringExtra("sendly_widget") == "catch") { i.removeExtra("sendly_widget"); if (Hub.mode == "") { show("catch"); scan() }; return }
        val uris = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) { i.action = null; picked(uris, "drop") }
        val testParty = i.hasExtra("party")
        if (BuildConfig.DEBUG && i.getBooleanExtra("testfiles", false)) { i.removeExtra("testfiles"); Thread {   // test hook: files made inside the test copy's own folder
            val dir = java.io.File(getExternalFilesDir(null), "test").apply { mkdirs() }
            val big = java.io.File(dir, "big-test.bin"); if (!big.exists()) big.outputStream().use { o -> val r = java.util.Random(7); val b = ByteArray(1 shl 20); repeat(60) { r.nextBytes(b); o.write(b) } }
            val pic = java.io.File(dir, "sky photo.jpg"); if (!pic.exists()) pic.outputStream().use { o -> Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Pal.sky) }.compress(Bitmap.CompressFormat.JPEG, 90, o) }
            val note = java.io.File(dir, "note.txt"); note.writeText("Sendly test note\n")
            val us = listOf(big, pic, note).map { Uri.fromFile(it) }
            runOnUiThread { if (testParty) root.postDelayed({ picked(us, "party") }, 4000) else picked(us, "drop") } }.start() }
        if (BuildConfig.DEBUG) i.getStringExtra("party")?.let { name -> i.removeExtra("party"); Hub.partyName = name; needPerms { DropService.host(this, "party"); show("party") } }
        if (BuildConfig.DEBUG) i.getStringExtra("join")?.let { i.removeExtra("join"); scanned(it) }   // test hook: skip the camera
    }

    @Deprecated("Activity result") override fun onActivityResult(r: Int, code: Int, data: Intent?) {
        if (Kit.backupResult(this, r, code == RESULT_OK, data?.data) { show("home") }) return
        super.onActivityResult(r, code, data)
        if (code != RESULT_OK || data == null) return
        when (r) {
            12 -> picked(data.clipData?.let { cd -> (0 until cd.itemCount).map { cd.getItemAt(it).uri } } ?: listOfNotNull(data.data), "party")
            10, 11 -> picked((selMedia.keys.toList() + selApps.map { Uri.fromFile(java.io.File(it)) } +
                (data.clipData?.let { cd -> (0 until cd.itemCount).map { cd.getItemAt(it).uri } } ?: listOfNotNull(data.data))).distinct(), afterPick)
            30 -> data.getStringExtra("SCAN_RESULT")?.let { scanned(it) }
            40 -> data.data?.let { u -> try { Saver.setTree(this, u); say("Caught files now land in ${Saver.where(this)}.") } catch (_: Exception) { say("That folder won't let Sendly save there. Try another.") }; about() }
        }
    }

    private fun picked(uris: List<Uri>, forWhat: String) {
        if (uris.isEmpty()) return
        if (forWhat == "send") { sendStarted = true; show("sending"); DropService.running?.sendNow(uris); return }
        if (forWhat.startsWith("pc:")) { val p = Lan.pcs[forWhat.removePrefix("pc:")] ?: return say("That computer went quiet. Is DROP still open on it?")
            Hub.xfers.clear(); landedShown = false; show("sending"); Lan.send(this, p, uris); return }
        if (forWhat == "party") { DropService.running?.partyAdd(uris); return }
        val items = Server(this, {}, {}).describe(uris)
        Hub.items = (Hub.items + items).distinctBy { it.uri }
        needPerms { if (wifiOn()) { DropService.host(this, "drop"); step2 = false; show("drop") } }
    }

    private fun scanned(qr: String) {
        val w = Hub.parseWifi(qr)
        when {
            w == null && qr.startsWith("http://${NetUtil.GO_IP}") -> say("That's step 2, for iPhones. Scan the first code instead.")
            w == null || !w.first.startsWith("DIRECT-") || !w.first.contains("Sendly") -> say("That's not an Sendly code.")
            else -> needPerms { if (wifiOn()) { landedShown = false; errBox?.dismiss(); errBox = null; DropService.join(this, w.first, w.second); show("joining") } }
        }
    }

    private fun pickParty() {
        if (Build.VERSION.SDK_INT < 33) { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "*/*"; putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")); addCategory(Intent.CATEGORY_OPENABLE); putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }, 12); return }
        val i = Intent(MediaStore.ACTION_PICK_IMAGES).putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit())
        try { startActivityForResult(i, 12) } catch (_: Exception) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "*/*"; putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")); addCategory(Intent.CATEGORY_OPENABLE); putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }, 12)
        }
    }

    private fun startParty() {
        val first = NetUtil.deviceName(this).substringBefore(' ').substringBefore('\'').take(14)
        val box = field("Group name", "$first's group").apply { setSelectAllOnFocus(true) }
        ask("Name your group", "Friends see this name. Their photos land in Pictures › Sendly › (this name).",
            Choice("Start", true) {
                Hub.partyName = Saver.clean(box.text.toString().trim().ifBlank { "Party" }).take(40)
                needPerms { if (wifiOn()) { DropService.host(this, "party"); step2 = false; show("party") } }
            }, Choice("Not now"), extra = box, typing = true)
    }

    private var selApps = LinkedHashSet<String>()
    private var selMedia = LinkedHashMap<Uri, Long>()
    private var pickTab = "file"
    private var pickDialog: android.app.Dialog? = null
    private val thumbCache = android.util.LruCache<String, Bitmap>(60)
    private val thumbPool = java.util.concurrent.Executors.newFixedThreadPool(3)
    private fun tr(id: String, en: String) = if (Lang.id(this)) id else en
    private class MItem(val uri: Uri, val id: Long, val name: String, val size: Long, val dur: Long)
    private fun mediaPerm(video: Boolean) = when {
        Build.VERSION.SDK_INT >= 33 -> if (video) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_MEDIA_IMAGES
        else -> Manifest.permission.READ_EXTERNAL_STORAGE
    }
    private fun mediaGranted(video: Boolean): Boolean {
        if (checkSelfPermission(mediaPerm(video)) == PackageManager.PERMISSION_GRANTED) return true
        // Android 14 partial access: user picked some photos/videos; query then returns only those.
        return Build.VERSION.SDK_INT >= 34 && checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED
    }
    private fun mediaList(video: Boolean): List<MItem> {
        val col = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val proj = mutableListOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE)
        if (video && Build.VERSION.SDK_INT >= 29) proj += MediaStore.Video.Media.DURATION
        val out = mutableListOf<MItem>()
        try {
            contentResolver.query(col, proj.toTypedArray(), null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { q ->
                val iId = q.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val iName = q.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val iSize = q.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val iDur = if (video) q.getColumnIndex("duration") else -1
                while (q.moveToNext() && out.size < 240) {
                    val id = q.getLong(iId)
                    out += MItem(android.content.ContentUris.withAppendedId(col, id), id,
                        if (iName >= 0) q.getString(iName) ?: "file" else "file",
                        if (iSize >= 0 && !q.isNull(iSize)) q.getLong(iSize) else 0L,
                        if (iDur >= 0 && !q.isNull(iDur)) q.getLong(iDur) else 0L)
                }
            }
        } catch (_: Exception) {}
        return out
    }
    private fun thumbInto(iv: ImageView, it: MItem, video: Boolean) {
        val key = it.uri.toString(); iv.tag = key
        thumbCache[key]?.let { b -> iv.setImageBitmap(b); return }
        thumbPool.execute {
            val b = try {
                if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(it.uri, android.util.Size(240, 240), null)
                else if (video) @Suppress("DEPRECATION") MediaStore.Video.Thumbnails.getThumbnail(contentResolver, it.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
                else @Suppress("DEPRECATION") MediaStore.Images.Thumbnails.getThumbnail(contentResolver, it.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
            } catch (_: Exception) { null }
            if (b != null) { thumbCache.put(key, b); runOnUiThread { if (iv.tag == key) iv.setImageBitmap(b) } }
        }
    }
    private fun durText(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

    private fun pick(forWhat: String, fresh: Boolean = true) {
        afterPick = forWhat; if (fresh) { selApps.clear(); selMedia.clear() }
        val (d, v) = openSheet(); pickDialog = d
        v.addView(text("Select files", 20f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER }, lp(-1, -2))
        val tabs = row().apply { setPadding(0, dpi(14), 0, dpi(6)) }
        val content = col(0, 0, 0, 0)
        val footer = col(0, 0, 0, 0)
        fun refreshFooter() {
            footer.removeAllViews()
            val n = selApps.size + selMedia.size
            if (n > 0) {
                val total = selApps.sumOf { try { java.io.File(it).length() } catch (_: Exception) { 0L } } + selMedia.values.sum()
                footer.addView(text(tr("$n dipilih · ${mb(total)}", "$n selected · ${mb(total)}"), 13f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(10), 0, 0) })
                footer.addView(sheetBtn("Continue sending", true) {
                    d.dismiss()
                    picked(selMedia.keys.toList() + selApps.map { Uri.fromFile(java.io.File(it)) }, afterPick)
                }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
            }
        }
        fun checkBadge(on: Boolean) = text(if (on) "✓" else "○", 14f, Pal.WHITE, HEAD).apply {
            gravity = Gravity.CENTER; background = round(if (on) Pal.dropCard else 0x66000000, 99f)
        }
        fun fill() {
            content.removeAllViews()
            when (pickTab) {
                "apps" -> {
                    val pm = packageManager
                    val apps = try { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0) } catch (_: Exception) { emptyList() }
                        .mapNotNull { it.activityInfo?.applicationInfo }.distinctBy { it.packageName }
                        .filter { it.packageName != packageName && it.sourceDir != null }
                        .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
                    if (apps.isEmpty()) content.addView(text("No installed apps found.", 14f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(18), 0, dpi(18)) })
                    val list = col(0, 0, 0, 0)
                    for (ai in apps.take(200)) {
                        val label = pm.getApplicationLabel(ai).toString()
                        val size = try { java.io.File(ai.sourceDir).length() } catch (_: Exception) { 0L }
                        val checked = ai.sourceDir in selApps
                        list.addView(row().apply {
                            gravity = Gravity.CENTER_VERTICAL; background = round(if (checked) Pal.paleBlue else Pal.white, 16f, Pal.edge, 1f)
                            setPadding(dpi(14), dpi(12), dpi(14), dpi(12)); isClickable = true
                            addView(text(if (checked) "✓" else "○", 17f, Pal.rust, HEAD).apply { gravity = Gravity.CENTER }, lp(dpi(30), -2))
                            addView(col(0, 0, 0, 0).apply { addView(text(label, 15f, Pal.navy, HEAD)); addView(text("${ai.packageName} · ${mb(size)}", 12f, Pal.ink2)) }, LinearLayout.LayoutParams(0, -2, 1f))
                            setOnClickListener { if (checked) selApps.remove(ai.sourceDir) else selApps.add(ai.sourceDir); fill(); refreshFooter() }
                        }, lp(-1, -2).apply { topMargin = dpi(8) })
                    }
                    content.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, dpi(380)))
                }
                "photo", "video" -> {
                    val video = pickTab == "video"
                    if (!mediaGranted(video)) {
                        content.addView(col(16, 22, 16, 22).apply {
                            gravity = Gravity.CENTER_HORIZONTAL; background = round(Pal.paleBlue, 20f)
                            addView(text(tr("Izinkan akses galeri", "Allow gallery access"), 17f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER })
                            addView(text(tr("Sendly memerlukan izin untuk menampilkan ${if (video) "video" else "foto"} Anda di dalam aplikasi. File hanya dikirim apabila Anda memilihnya.",
                                "Sendly needs permission to show your ${if (video) "videos" else "photos"} inside the app. Files are sent only when you select them."),
                                13f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(6), 0, dpi(14)) })
                            val asked = getSharedPreferences("perm", MODE_PRIVATE).getBoolean("mediaAsked", false)
                            val permanent = asked && !shouldShowRequestPermissionRationale(mediaPerm(video))
                            addView(sheetBtn(if (permanent) tr("Buka Pengaturan", "Open Settings") else tr("Berikan izin", "Grant permission"), true) {
                                d.dismiss()
                                if (permanent) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                                else { getSharedPreferences("perm", MODE_PRIVATE).edit().putBoolean("mediaAsked", true).apply()
                                    requestPermissions(arrayOf(mediaPerm(video)), 41) }
                            }, lin(MATCH, WRAP))
                        }, lp(-1, -2).apply { topMargin = dpi(8) })
                    } else {
                        if (Build.VERSION.SDK_INT >= 34 && checkSelfPermission(mediaPerm(video)) != PackageManager.PERMISSION_GRANTED)
                            content.addView(sheetBtn(tr("Ubah pilihan", "Change selection"), false) {
                                d.dismiss(); requestPermissions(arrayOf("android.permission.READ_MEDIA_VISUAL_USER_SELECTED"), 41)
                            }, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
                        val items = mediaList(video)
                        if (items.isEmpty()) content.addView(text(tr(if (video) "Tidak ada video yang ditemukan." else "Tidak ada foto yang ditemukan.",
                            if (video) "No videos found." else "No photos found."), 14f, Pal.ink2)
                            .apply { gravity = Gravity.CENTER; setPadding(0, dpi(18), 0, dpi(18)) })
                        else if (!video) {
                            val grid = col(0, 0, 0, 0)
                            val cell = (resources.displayMetrics.widthPixels - dpi(48) - dpi(12)) / 3
                            items.chunked(3).forEach { chunk ->
                                val r = row()
                                chunk.forEachIndexed { i, m ->
                                    val on = m.uri in selMedia
                                    val fr = FrameLayout(this).apply {
                                        isClickable = true; contentDescription = m.name
                                        background = round(if (on) Pal.dropCard else Pal.paleBlue, 12f); setPadding(dpi(2), dpi(2), dpi(2), dpi(2))
                                        val iv = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                                        addView(iv, FrameLayout.LayoutParams(-1, -1)); thumbInto(iv, m, false)
                                        val badge = checkBadge(on)
                                        addView(badge, FrameLayout.LayoutParams(dpi(24), dpi(24), Gravity.TOP or Gravity.END).apply { topMargin = dpi(5); marginEnd = dpi(5) })
                                        setOnClickListener {
                                            val now = if (m.uri in selMedia) { selMedia.remove(m.uri); false } else { selMedia[m.uri] = m.size; true }
                                            badge.text = if (now) "✓" else "○"; badge.background = round(if (now) Pal.dropCard else 0x66000000, 99f)
                                            background = round(if (now) Pal.dropCard else Pal.paleBlue, 12f); refreshFooter()
                                        }
                                    }
                                    r.addView(fr, LinearLayout.LayoutParams(cell, cell).apply { if (i > 0) marginStart = dpi(6) })
                                }
                                grid.addView(r, lp(-1, -2).apply { topMargin = dpi(6) })
                            }
                            content.addView(ScrollView(this).apply { addView(grid) }, LinearLayout.LayoutParams(-1, dpi(380)))
                        } else {
                            val list = col(0, 0, 0, 0)
                            for (m in items) {
                                val on = m.uri in selMedia
                                list.addView(row().apply {
                                    gravity = Gravity.CENTER_VERTICAL; background = round(if (on) Pal.paleBlue else Pal.white, 16f, Pal.edge, 1f)
                                    setPadding(dpi(10), dpi(8), dpi(12), dpi(8)); isClickable = true; contentDescription = m.name
                                    val iv = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = round(Pal.paleBlue, 10f) }
                                    addView(iv, lp(dpi(72), dpi(54)).apply { marginEnd = dpi(12) }); thumbInto(iv, m, true)
                                    addView(col(0, 0, 0, 0).apply {
                                        addView(text(m.name, 14f, Pal.navy, MED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE })
                                        addView(text(if (m.dur > 0) "${durText(m.dur)} · ${mb(m.size)}" else mb(m.size), 12f, Pal.ink2))
                                    }, LinearLayout.LayoutParams(0, -2, 1f))
                                    val badge = checkBadge(on); addView(badge, lp(dpi(24), dpi(24)))
                                    setOnClickListener {
                                        val now = if (m.uri in selMedia) { selMedia.remove(m.uri); false } else { selMedia[m.uri] = m.size; true }
                                        badge.text = if (now) "✓" else "○"; badge.background = round(if (now) Pal.dropCard else 0x66000000, 99f)
                                        background = round(if (now) Pal.paleBlue else Pal.white, 16f, Pal.edge, 1f); refreshFooter()
                                    }
                                }, lp(-1, -2).apply { topMargin = dpi(8) })
                            }
                            content.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, dpi(380)))
                        }
                    }
                }
                else -> {
                    content.addView(col(16, 22, 16, 22).apply {
                        gravity = Gravity.CENTER_HORIZONTAL; background = round(Pal.paleBlue, 20f); isClickable = true
                        addView(text("Files", 17f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER })
                        addView(text("Documents, music, APK files, and more", 13f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(4), 0, dpi(12)) })
                        addView(sheetBtn("Select", true) { d.dismiss(); files() }, lin(MATCH, WRAP))
                    }, lp(-1, -2).apply { topMargin = dpi(8) })
                }
            }
            refreshFooter()
        }
        for ((k, word) in listOf("file" to "Files", "photo" to "Photos", "video" to "Videos", "apps" to "Apps")) {
            val on = pickTab == k
            tabs.addView(text(word, 13.5f, if (on) Pal.WHITE else Pal.navy, HEAD).apply {
                gravity = Gravity.CENTER; setPadding(0, dpi(9), 0, dpi(9)); isClickable = true
                background = round(if (on) Pal.dropCard else Pal.paleBlue, 99f)
                setOnClickListener { pickTab = k; d.dismiss(); pick(forWhat, false) }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dpi(6) })
        }
        v.addView(tabs, lp(-1, -2)); v.addView(content, lp(-1, -2)); v.addView(footer, lp(-1, -2))
        fill(); d.show()
    }
    private fun files() = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "*/*"; addCategory(Intent.CATEGORY_OPENABLE); putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }, 11)

    private fun scan() {
        val o = ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(Lang.t(this, "Scan the code on their screen"))
            .setBeepEnabled(false).setOrientationLocked(true).setCaptureActivity(Scan::class.java)
        startActivityForResult(o.createScanIntent(this), 30)
    }

    // ------------------------------------------------------------------ permissions and Wi-Fi
    private fun needPerms(then: () -> Unit) {
        val want = mutableListOf(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT < 29) want += Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT >= 33) want += Manifest.permission.POST_NOTIFICATIONS
        val missing = want.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) { then(); return }
        afterPerms = then; requestPermissions(missing.toTypedArray(), 40)
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        if (r == 41) { pick(afterPick, false); return }
        if (r != 40) return
        val wifiPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION
        if (checkSelfPermission(wifiPerm) == PackageManager.PERMISSION_GRANTED) afterPerms?.invoke()
        else say("Sendly needs \"Nearby devices\" to open its own little network. It never uses your location.")
        afterPerms = null
    }
    private fun wifiOn(): Boolean {
        if (getSystemService(WifiManager::class.java).isWifiEnabled) return true
        ask("Switch Wi-Fi on", "Sendly makes its own network, so Wi-Fi just needs to be on. You don't have to connect to anything.",
            Choice("Open Wi-Fi", true) { try { startActivity(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)) } catch (_: Exception) {} }, Choice("Not now"))
        return false
    }

    // ------------------------------------------------------------------ screens
    private fun show(s: String) {
        screen = s; root.removeAllViews(); dyn = null
        forcedNight?.let { Pal.set(it) } ?: Pal.sync(this); shownDark = Pal.dark
        val partySky = s == "party" || s == "partyguest"
        root.night(partySky); root.retheme()
        @Suppress("DEPRECATION") run {
            val f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                (if (Pal.dark || partySky) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
            if (window.decorView.systemUiVisibility != f) window.decorView.systemUiVisibility = f
        }
        window.apply { if (s == "home" || s == "catch") clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val page = col(22, 0, 22, 28)
        val scroll = ScrollView(this).also { this.scroll = it }.apply { isFillViewport = true; addView(page); setOnApplyWindowInsetsListener { v, ins -> v.setPadding(0, ins.systemWindowInsetTop + dpi(14), 0, ins.systemWindowInsetBottom); ins } }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        scroll.requestApplyInsets()
        when (s) {
            "home" -> home(page)
            "drop" -> { bar(page, "Send"); dyn(page) }
            "catchhost" -> { bar(page, "Receive"); dyn(page) }
            "catch" -> catchMenu(page)
            "party", "partyguest" -> { bar(page, Hub.partyName.ifBlank { "Group send" }, light = true); dyn(page) }
            else -> { bar(page, when (s) { "joining" -> "Receive"; "sending" -> "Send"; else -> "Receive" }); dyn(page) }
        }
        refresh()
    }
    private fun dyn(page: LinearLayout) { dyn = col(0, 0, 0, 0).also { page.addView(it, lp(-1, -2)) } }

    /** Beranda sesuai desain persetujuan: Kirim/Terima, terakhir dikirim, menu bawah. */
    private fun home(page: LinearLayout) {
        val top = row().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(10), 0, 0) }
        top.addView(LogoTile(this), lp(dpi(46), dpi(46)).apply { marginEnd = dpi(12) })
        top.addView(text("Sendly", 26f, Pal.navy, DISPLAY), LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(top)
        updSlot = FrameLayout(this).also { page.addView(it, lp(-1, -2)) }; updStrip()
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        page.addView(text(when { hour < 11 -> "Good morning"; hour < 15 -> "Good afternoon"; hour < 19 -> "Good evening"; else -> "Good night" }, 26f, Pal.navy, HEAD).apply { setPadding(0, dpi(20), 0, 0) })
        page.addView(text("Send files quickly", 14f, Pal.ink2))
        val cards = row().apply { setPadding(0, dpi(18), 0, 0) }
        fun mainCard(title: String, sub: String, icon: String, filled: Boolean, go: () -> Unit) = col(16, 18, 16, 18).apply {
            isClickable = true; isFocusable = true; contentDescription = title
            background = round(if (filled) Pal.dropCard else Pal.white, 22f, if (filled) 0 else Pal.edge, 1f)
            foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000), null, round(Color.BLACK, 22f))
            minimumHeight = dpi(224)
            addView(FrameLayout(context).apply {
                background = round(if (filled) 0x33FFFFFF else Pal.paleBlue, 16f)
                addView(Icon(context, icon, if (filled) Pal.WHITE else Pal.rust, 28), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            }, lp(dpi(52), dpi(52)))
            addView(text(title, 20f, if (filled) Pal.WHITE else Pal.navy, HEAD).apply { setPadding(0, dpi(12), 0, 0) })
            addView(text(sub, 12.5f, if (filled) 0xDDFFFFFF.toInt() else Pal.ink2))
            // Tinggi kartu mengikuti isi: spacer berbobot di sini meregang mengisi sisa
            // tinggi halaman (fillViewport), mendorong Terakhir dikirim dan menu bawah hilang.
            addView(View(context), LinearLayout.LayoutParams(1, dpi(6)))
            addView(text(if (filled) "Start sending" else "Start receiving", 13f, if (filled) Pal.rust else Pal.navy, HEAD).apply {
                gravity = Gravity.CENTER; setPadding(dpi(12), dpi(9), dpi(12), dpi(9))
                background = round(if (filled) Pal.WHITE else Pal.white, 99f, if (filled) 0 else Pal.edge, 1f)
            }, lp(-1, -2).apply { topMargin = dpi(14) })
            setOnClickListener { go() }
        }
        val kirim = mainCard("Send", "Send files to another device", "plane", true) { pick("drop") }
        val terima = mainCard("Receive", "Receive files from another device", "down", false) { show("catch") }
        dropCardV = kirim; catchCardV = terima
        cards.addView(kirim, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dpi(6) })
        cards.addView(terima, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dpi(6) })
        page.addView(cards)
        val rec = Stats.recent(this)
        val headRow = row().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(24), 0, dpi(6)) }
        headRow.addView(text("Recently sent", 16f, Pal.navy, HEAD), LinearLayout.LayoutParams(0, -2, 1f))
        headRow.addView(text("View all", 13f, Pal.rust, MED).apply { isClickable = true; setPadding(dpi(8), dpi(6), 0, dpi(6)); setOnClickListener { history() } })
        page.addView(headRow)
        val sent = (0 until rec.length()).map { rec.getJSONObject(it) }.filter { it.optString("d") == "out" }
        if (sent.isEmpty()) page.addView(col(16, 22, 16, 22).apply {
            gravity = Gravity.CENTER; minimumHeight = dpi(190); background = round(Pal.white, 20f, Pal.edge, 1f)
            addView(FrameLayout(context).apply {
                background = round(Pal.paleBlue, 99f)
                addView(Icon(context, "save", Pal.rust, 32), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            }, lp(dpi(72), dpi(72)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(text("No files yet", 16f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, 0) })
            addView(text("Files you send will appear here.", 13f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(4), 0, 0) })
        }, lp(-1, -2))
        else sent.take(3).forEach { e ->
            page.addView(fileRow(e.optString("l"), mb(e.optLong("b")), null, -1f, if (e.optBoolean("ok", true)) "sent" else "fail"))
        }
        page.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        page.addView(bottomNav("home"), lp(-1, -2).apply { topMargin = dpi(18) })
    }

    private fun bottomNav(active: String): View {
        val nav = row().apply { background = round(Pal.white, 22f, Pal.edge, 1f); setPadding(dpi(6), dpi(8), dpi(6), dpi(8)); weightSum = 3f }
        fun item(key: String, title: String, icon: String, go: () -> Unit) {
            val on = key == active
            nav.addView(col(0, 6, 0, 6).apply {
                gravity = Gravity.CENTER; isClickable = true; contentDescription = title; minimumWidth = 0
                if (on) background = round(Pal.dropCard, 16f)
                addView(Icon(context, icon, if (on) Pal.WHITE else Pal.ink2, 21),
                    lp(dpi(25), dpi(25)).apply { gravity = Gravity.CENTER_HORIZONTAL })
                addView(text(title, 11f, if (on) Pal.WHITE else Pal.ink2, MED).apply {
                    gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER
                    maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dpi(3), 0, 0)
                }, lp(-1, -2))
                setOnClickListener { go() }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dpi(3); marginEnd = dpi(3) })
        }
        item("home", "Home", "home") { show("home") }
        item("history", "History", "clock") { history() }
        item("settings", "Settings", "gear") { about() }
        return nav
    }

    private var histFilter = "all"
    private fun history() {
        val (dlg, box) = openSheet()
        box.addView(label("History", 21f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP))
        val chips = row().apply { setPadding(0, dpi(14), 0, dpi(8)) }
        val listBox = col(0, 0, 0, 0)
        fun fill() {
            listBox.removeAllViews()
            val rec = Stats.recent(this); var shown = 0
            for (i in 0 until rec.length()) {
                val e = rec.getJSONObject(i); val dir = e.optString("d", "in"); val ok = e.optBoolean("ok", true)
                val pass = when (histFilter) { "sent" -> dir == "out"; "received" -> dir == "in"; "failed" -> !ok; else -> true }
                if (!pass) continue; shown++
                listBox.addView(fileRow(e.optString("l"), mb(e.optLong("b")), null, -1f, if (!ok) "fail" else if (dir == "out") "sent" else "received"))
            }
            if (shown == 0) listBox.addView(text("No history yet.", 13.5f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(16), 0, dpi(16)) })
        }
        for ((k, word) in listOf("all" to "All", "sent" to "Sent", "received" to "Received", "failed" to "Failed")) {
            val on = histFilter == k
            chips.addView(text(word, 13f, if (on) Pal.WHITE else Pal.navy, HEAD).apply {
                gravity = Gravity.CENTER; setPadding(0, dpi(8), 0, dpi(8)); isClickable = true
                background = round(if (on) Pal.dropCard else Pal.paleBlue, 99f)
                setOnClickListener { histFilter = k; dlg.dismiss(); history() }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dpi(6) })
        }
        box.addView(chips, lin(MATCH, WRAP)); fill(); box.addView(listBox, lin(MATCH, WRAP))
        box.addView(sheetBtn("Close", true) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        dlg.show()
    }

    private fun catchMenu(page: LinearLayout) {
        bar(page, "Receive")
        page.addView(bigCard("Scan a code", "Point at the code on their screen", "camera", Pal.dropCard, Pal.WHITE, wide = true) { scan() }, lp(-1, -2).apply { topMargin = dpi(10) })
        page.addView(bigCard("Let someone send to me", "Shows a code for iPhones, laptops and phones", "qr", Pal.white, Pal.navy, wide = true) {
            needPerms { if (wifiOn()) { DropService.host(this, "catch"); step2 = false; show("catchhost") } }
        }, lp(-1, -2).apply { topMargin = dpi(12) })
        page.addView(text("Nothing is received without your approval.", 14f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(22), 0, 0) })
    }

    private var errBox: android.app.Dialog? = null   // the last error, closed when a new join starts so it never sits on a good one

    /** redraws the moving parts of the current screen */
    private fun refresh() {
        if (Hub.error.isNotEmpty()) {
            val e = Hub.error; Hub.error = ""
            errBox?.dismiss(); errBox = ask(null, e, Choice("OK", true))
            if (screen != "home" && Hub.mode == "") show("home")
            return
        }
        offers()
        
        val d = dyn ?: return
        if (Hub.mode == "" && screen in listOf("drop", "catchhost", "joining", "party", "partyguest") && Hub.status == "") { show("home"); return }
        if (screen == "joining" && Hub.status == "joined") {
            val info = DropService.joinedInfo
            if (info?.optString("mode") == "party") { Hub.status = ""; show("partyguest"); return }
            if (info?.optString("mode") == "catch" || info?.optJSONArray("files")?.length() == 0) { sendStarted = false; noteMode = false; show("sending"); return }
            show("sheet"); return
        }
        if (screen == "joining" && (Hub.status == "landed" || Hub.status == "partial")) { show("catching"); return }
        d.removeAllViews()
        val active = Hub.xfers.any { it.state == "go" }
        when (screen) {
            "drop", "catchhost" -> hostView(d)
            "party", "partyguest" -> partyView(d, screen == "party")
            "joining" -> waitView(d, Hub.status.ifBlank { "Joining the sender…" })
            "sheet" -> sheetView(d)
            "catching" -> moveView(d, true)
            "sending" -> moveView(d, false)
        }
    }

    private fun hostView(d: LinearLayout) {
        val net = Hub.net
        val catching = screen == "catchhost"
        if (net == null) { waitView(d, Hub.status.ifBlank { "Opening your Sendly network…" }); return }
        val qrCard = card(Pal.white).apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(dpi(20), dpi(20), dpi(20), dpi(18)) }
        val lan = Hub.lanKey
        if (lan != null) sameWifiCard(qrCard, net, lan) else {
            val code = if (step2) net.url else net.wifiQr
            qrCard.addView(ImageView(this).apply { setImageBitmap(qr(code)); background = round(Pal.WHITE, 18f, Pal.orange, 3f); setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
                contentDescription = if (step2) "Code that opens the receive page" else "Code to join the Sendly network" }, lp(dpi(212), dpi(212)))
            qrCard.addView(text(if (step2) "Step 2: open the receive page" else if (catching) "Scan to send to me" else "Scan to receive", 20f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER; setPadding(0, dpi(12), 0, 0) })
            qrCard.addView(text(if (step2) (if (Lang.id(this)) "Atau ketik ${net.url.removePrefix("http://")} pada peramban" else "Or type ${net.url.removePrefix("http://")} in the browser") else if (Lang.id(this)) "Jaringan: ${net.ssid}\nKata sandi: ${net.pass}" else "Network: ${net.ssid}\nPassword: ${net.pass}", 13f, Pal.ink2).apply { gravity = Gravity.CENTER; setTextIsSelectable(true) })
            if (step2) qrCard.addView(text("Phone asks \"stay connected?\" Tap Yes. Browser says \"not secure\"? Tap Continue to site. It's just the phone next to you, no internet involved.", 12f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(6), 0, 0) })
            if (!step2) { val old = Host.oldPhones(this)
                qrCard.addView(text(if (old) "Old-phone mode on: 2.4 GHz, slower but compatible with older phones. Back to 5 GHz ›" else "Friend's phone can't see the network? Try old-phone mode (2.4 GHz) ›", 13f, Pal.rust, MED).apply {
                    gravity = Gravity.CENTER; setPadding(0, dpi(8), 0, 0); isClickable = true
                    setOnClickListener { if (Hub.xfers.any { it.state == "go" }) say("A transfer is in progress. Please make this change after the transfer is complete.") else { Host.setOldPhones(this@MainActivity, !old); DropService.running?.reopen(); refresh() } } }) }
            if (!step2) qrCard.addView(text("Laptop on the same Wi-Fi? Send without switching networks ›", 13f, Pal.rust, MED).apply {
                gravity = Gravity.CENTER; setPadding(0, dpi(8), 0, 0); isClickable = true
                setOnClickListener { when {
                    Hub.xfers.any { it.state == "go" } -> say("A transfer is in progress. Please make this change after the transfer is complete.")
                    DropService.running?.sameWifi(true) != true -> say("Connect this phone to the laptop's Wi-Fi first, then tap this again.")
                    else -> refresh() } } })
            val tips = row().apply { setPadding(0, dpi(14), 0, 0) }
            tips.addView(tip("With Sendly", "Tap Receive, then scan the code.", Pal.paleBlue), LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dpi(5) })
            tips.addView(tip("iPhone or laptop", "Scan with the camera, join, then scan step 2.", Pal.palePeach), LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dpi(5) })
            qrCard.addView(tips, lp(-1, -2))
            qrCard.addView(pill(if (step2) "Back to step 1" else "Show step 2 code (iPhone, laptop)", Pal.navy, Pal.paleBlue) { step2 = !step2; refresh() }, lp(-1, dpi(48)).apply { topMargin = dpi(12) })
        }
        d.addView(qrCard, lp(-1, -2).apply { topMargin = dpi(14) })
        d.addView(speedCard(net), lp(-1, -2).apply { topMargin = dpi(12) })
        if (lan == null && NetUtil.lanIp() != null) {
            val bc = card(Pal.glass).apply { setPadding(dpi(16), dpi(12), dpi(16), dpi(12)) }
            bc.addView(text(if (net.freq >= 4900) "Sendly network frequency: 5 GHz (faster)" else if (net.freq > 0) "Sendly network frequency: 2.4 GHz (slower)" else "Sendly network frequency: not reported by this device", 14f, Pal.navy, MED))
            bc.addView(text("Your home Wi-Fi is still connected to this device, so both networks share the radio and transfer speed may drop. Disconnect from your home Wi-Fi during the transfer for the fastest speed. You may need to reconnect afterwards.", 13f, Pal.ink2).apply { setPadding(0, dpi(6), 0, 0); setLineSpacing(0f, 1.25f) })
            bc.addView(pill("Disconnect from home Wi-Fi", Pal.WHITE, Pal.dropCard) {
                if (Hub.xfers.any { it.state == "go" }) say("A transfer is in progress. Please make this change after the transfer is complete.")
                else try { startActivity(android.content.Intent(android.provider.Settings.Panel.ACTION_WIFI)) } catch (_: Exception) { say("Please open Wi-Fi settings, disconnect from your home Wi-Fi, then return here.") }
            }, lp(-1, dpi(46)).apply { topMargin = dpi(10) })
            d.addView(bc, lp(-1, -2).apply { topMargin = dpi(12) })
        }
        val xs = Hub.xfers.filter { !catching || it.incoming }.reversed()
        val list = card(Pal.glass).apply { setPadding(dpi(16), dpi(12), dpi(16), dpi(6)) }
        if (xs.isEmpty() && !catching) {
            list.addView(text(if (Lang.id(this)) "${Hub.items.size} file siap · ${mb(Hub.items.sumOf { it.size.coerceAtLeast(0) })}" else "${Hub.items.size} ${if (Hub.items.size == 1) "file" else "files"} ready · ${mb(Hub.items.sumOf { it.size.coerceAtLeast(0) })}", 15f, Pal.navy, MED))
            Hub.items.take(4).forEach { list.addView(text("• " + it.name, 13f, Pal.ink2).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }) }
            if (Hub.items.size > 4) list.addView(text("…and ${Hub.items.size - 4} more", 13f, Pal.ink2))
            list.addView(pill("Add more files", Pal.navy, Pal.white) { pick("drop") }, lp(-1, dpi(44)).apply { topMargin = dpi(10); bottomMargin = dpi(8) })
        } else if (xs.isEmpty()) {
            list.addView(text("Nothing yet. When someone sends, you'll be asked first.", 14f, Pal.ink2).apply { setPadding(0, 0, 0, dpi(8)) })
        } else xs.take(30).forEach { list.addView(xRow(it)) }
        d.addView(list, lp(-1, -2).apply { topMargin = dpi(12) })
        d.addView(pill(if (catching) "Stop receiving" else "Stop sending", Pal.white, Pal.rust) { stopHost() }, lp(-1, dpi(52)).apply { topMargin = dpi(16) })
    }

    /** Same Wi-Fi mode: no QR to scan, just a link the laptop types into its browser */
    private fun sameWifiCard(card: LinearLayout, net: Hub.Net, key: String) {
        val link = "${net.ip}:${net.port}/?k=$key"
        card.addView(text("Open on the laptop", 20f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER })
        card.addView(text("On the same Wi-Fi, type this in its browser:", 13f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(6), 0, dpi(10)) })
        card.addView(text(link, 22f, Pal.NAVY, HEAD).apply { gravity = Gravity.CENTER; setTextIsSelectable(true); background = round(Pal.WHITE, 16f, Pal.orange, 2.5f); setPadding(dpi(12), dpi(14), dpi(12), dpi(14)) }, lp(-1, -2))
        card.addView(text("The laptop keeps its internet. Browser says \"not secure\"? It's only this phone, on your own Wi-Fi. Only someone with this exact link gets in.", 12f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(10), 0, 0) })
        card.addView(text("Back to phone-to-phone (scan a code) ›", 13f, Pal.rust, MED).apply {
            gravity = Gravity.CENTER; setPadding(0, dpi(12), 0, dpi(2)); isClickable = true
            setOnClickListener { if (Hub.xfers.any { it.state == "go" }) say("A transfer is in progress. Please make this change after the transfer is complete.") else { DropService.running?.sameWifi(false); refresh() } } })
    }

    // ------------------------------------------------------------------ Party Drop
    private class PicV(val key: String, val id: Int, val from: String, val mime: String, val load: () -> Bitmap?)

    private fun partyView(d: LinearLayout, host: Boolean) {
        val W = Pal.WHITE; val dim = 0xCCFFFFFF.toInt(); val glassD = 0x22FFFFFF
        val info = DropService.joinedInfo
        if (host && Hub.net == null) { partyWait(d, Hub.status.ifBlank { "Opening the group network…" }); return }
        if (!host && info == null) { partyWait(d, "Joining the group…"); return }
        val me = NetUtil.deviceName(this)
        val photos: List<PicV> = if (host) Hub.album.map { p -> PicV("h${p.id}", p.id, p.from, p.mime) { p.uri?.let { u -> Thumbs.local(this, u, p.mime) } } }
            else info!!.optJSONArray("album")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { j -> val id = j.optInt("id"); PicV("g$id", id, j.optString("from").let { f -> if (f == me) "You" else f }, j.optString("mime")) { Catcher.thumb(DropService.running?.joinNet(), id) } } } }.orEmpty()
        val friends = if (host) Hub.friendsIn() else info!!.optInt("friends")
        // stats
        val stats = row()
        fun tile(n: String, l: String) = col(8, 10, 8, 10).apply { background = round(glassD, 16f); gravity = Gravity.CENTER_HORIZONTAL
            addView(text(n, 22f, W, HEAD).apply { gravity = Gravity.CENTER }); addView(text(l, 11f, dim).apply { gravity = Gravity.CENTER }) }
        stats.addView(tile("$friends", if (friends == 1) "friend in" else "friends in"), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dpi(4) })
        stats.addView(tile("${photos.size}", "photos and clips"), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dpi(4); marginEnd = dpi(4) })
        stats.addView(tile("0 MB", "data used"), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dpi(4) })
        d.addView(stats, lp(-1, -2).apply { topMargin = dpi(8) })
        // who added what
        if (photos.isNotEmpty()) {
            val chips = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val cr = row()
            photos.groupingBy { it.from }.eachCount().entries.sortedByDescending { it.value }.forEach { (who, n) ->
                cr.addView(text("$who · $n", 12f, if (who == "You") Pal.NAVY else W, MED).apply { background = round(if (who == "You") W else 0x2EFFFFFF, 99f); setPadding(dpi(11), dpi(6), dpi(11), dpi(6)) }, lp(-2, -2).apply { marginEnd = dpi(6) })
            }
            chips.addView(cr); d.addView(chips, lp(-1, -2).apply { topMargin = dpi(12) })
        }
        // the host shows the join code
        if (host) Hub.net?.let { net ->
            val c = row().apply { gravity = Gravity.CENTER_VERTICAL; background = round(W, 22f); setPadding(dpi(12), dpi(12), dpi(14), dpi(12)) }
            c.addView(ImageView(this).apply { setImageBitmap(qr(if (step2) net.url else net.wifiQr)); contentDescription = "Code to join the group send" }, lp(dpi(112), dpi(112)))
            c.addView(col(12, 0, 0, 0).apply {
                addView(text(if (step2) "Step 2: open the party" else "Friends scan to join", 16f, Pal.NAVY, HEAD))
                addView(text(if (step2) net.url.removePrefix("http://") + "\nStay connected? Yes. Not secure? Continue to site." else "Sendly: Catch › Scan. iPhone: camera, then step 2.\nWi-Fi: ${net.ssid} · ${net.pass}", 12f, Pal.INK2))
                addView(text(if (step2) "Back to step 1" else "Show step 2", 13f, Pal.RUST, MED).apply { setPadding(0, dpi(8), 0, dpi(4)); isClickable = true; setOnClickListener { step2 = !step2; refresh() } })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            d.addView(c, lp(-1, -2).apply { topMargin = dpi(12) })
        }
        // the album
        if (photos.isEmpty()) d.addView(text(if (host) "The album is empty. Add yours, and get friends to scan the code." else "The album is empty. Be the first: tap Add mine.", 14f, dim).apply { gravity = Gravity.CENTER; setPadding(0, dpi(22), 0, dpi(10)) })
        else {
            val shown = photos.asReversed().take(24)
            val grid = android.widget.GridLayout(this).apply { columnCount = 4 }
            val cell = (resources.displayMetrics.widthPixels - dpi(44) - dpi(4) * 3) / 4
            shown.forEachIndexed { i, pv ->
                val last = i == shown.size - 1 && photos.size > shown.size
                val v = FrameLayout(this).apply { background = round(if (pv.mime.startsWith("video")) 0xFF7FA6C9.toInt() else Pal.crate, 6f); clipToOutline = true }
                Thumbs.get(pv.key, pv.load)?.let { b -> v.addView(ImageView(this).apply { setImageBitmap(b); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(-1, -1)) }
                if (last) v.addView(text("+${photos.size - shown.size + 1}", 16f, W, HEAD).apply { gravity = Gravity.CENTER; setBackgroundColor(0x8814324A.toInt()) }, FrameLayout.LayoutParams(-1, -1))
                grid.addView(v, android.widget.GridLayout.LayoutParams().apply { width = cell; height = cell; setMargins(if (i % 4 == 0) 0 else dpi(4), if (i < 4) 0 else dpi(4), 0, 0) })
            }
            d.addView(grid, lp(-1, -2).apply { topMargin = dpi(14) })
        }
        // progress + buttons
        val busy = DropService.running?.partyBusy ?: ""
        val moving = Hub.xfers.filter { it.state == "go" }
        val msg = when {
            busy == "adding" -> "Adding yours… ${Hub.xfers.count { !it.incoming && it.state == "ok" }} done · ${Meter.rate(Meter.now())}"
            busy == "getting" -> "Getting the album… ${Hub.xfers.count { it.incoming && it.state == "ok" }} saved · ${Meter.rate(Meter.now())}"
            host && moving.isNotEmpty() -> "${moving.size} coming in · ${Meter.rate(Meter.now())}"
            Hub.status.startsWith("party:") -> Hub.status.removePrefix("party:")
            else -> ""
        }
        if (msg.isNotEmpty()) d.addView(text(msg, 14f, W, MED).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, 0) })
        val b = row().apply { setPadding(0, dpi(16), 0, 0) }
        b.addView(pill("Add mine", W, 0x2EFFFFFF) { if (busy.isEmpty()) pickParty() }, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginEnd = dpi(6) })
        if (host) b.addView(pill("End party", Pal.NAVY, W) { stopHost() }, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(6) })
        else {
            val left = photos.size - (DropService.running?.gotCount() ?: 0)
            b.addView(pill(if (left > 0) "Get all $left" else "All caught up", Pal.NAVY, W) { if (busy.isEmpty() && left > 0) DropService.running?.partyGetAll() }, LinearLayout.LayoutParams(0, dpi(52), 2f).apply { marginStart = dpi(6) })
        }
        d.addView(b, lp(-1, -2))
        d.addView(text(if (host) "Up to about 8 phones can join at once." else "Photos land in Pictures › Sendly › ${Hub.partyName}", 12f, dim).apply { gravity = Gravity.CENTER; setPadding(0, dpi(12), 0, 0) })
        d.addView(text("No more \"send me the photos\" in the group chat.", 15f, W, MED).apply { gravity = Gravity.CENTER; setPadding(0, dpi(18), 0, 0) })
    }
    private fun partyWait(d: LinearLayout, msg: String) {
        d.addView(ProgressBar(this).apply { isIndeterminate = true }, lp(-1, dpi(36)).apply { topMargin = dpi(40) })
        d.addView(text(msg, 17f, Pal.WHITE, MED).apply { gravity = Gravity.CENTER; setPadding(0, dpi(12), 0, 0) })
        d.addView(pill("Cancel", Pal.NAVY, Pal.WHITE) { DropService.stop(this); Hub.reset(); show("home") }, lp(-1, dpi(50)).apply { topMargin = dpi(28) })
    }

    private fun speedCard(net: Hub.Net?): View {
        val sp = Meter.now(); val after = !Meter.moving && Meter.average > 0   // live while moving, then the batch average
        val xs = Hub.xfers
        val peers = xs.filter { it.state == "go" }.map { it.peer }.distinct().size
        val c = row().apply { gravity = Gravity.CENTER_VERTICAL; background = round(Pal.dropCard, 24f, 0x26FFFFFF, 1f); setPadding(dpi(18), dpi(14), dpi(18), dpi(14)) }
        val left = col(0, 0, 0, 0)
        left.addView(text(Meter.rate(if (after) Meter.average else sp), 27f, Pal.WHITE, DISPLAY))
        val done = xs.sumOf { it.done }; val total = xs.sumOf { it.size.coerceAtLeast(0) }
        left.addView(text(if (xs.isEmpty()) "Waiting for the first transfer" else if (Lang.id(this)) "${if (peers > 0) "$peers aktif · " else if (after) "Kecepatan rata-rata · " else ""}${mb(done)} dari ${mb(total)}" else "${if (peers > 0) "$peers active · " else if (after) "Average speed · " else ""}${mb(done)} of ${mb(total)}", 13f, 0xCCFFFFFF.toInt()))
        c.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        if (net != null) c.addView(text(if (Hub.lanKey != null) "Your Wi-Fi" else if (net.freq >= 4900) "5 GHz" else "2.4 GHz", 12f, Pal.navy, MED).apply { background = round(Pal.white, 99f); setPadding(dpi(10), dpi(5), dpi(10), dpi(5)) })
        return c
    }

    private fun sheetView(d: LinearLayout) {
        val info = DropService.joinedInfo ?: run { show("home"); return }
        val files = info.optJSONArray("files") ?: return
        val n = files.length(); var total = 0L; var kind = ""
        for (i in 0 until n) files.getJSONObject(i).let { total += it.optLong("size").coerceAtLeast(0); val m = it.optString("mime").substringBefore('/'); kind = if (i == 0) m else if (kind == m) m else "mix" }
        val what = when (kind) { "image" -> if (n == 1) "a photo" else "$n photos"; "video" -> if (n == 1) "a video" else "$n videos"; "audio" -> if (n == 1) "a song" else "$n songs"; else -> if (n == 1) "a file" else "$n files" }
        val c = card(Pal.white).apply { setPadding(dpi(22), dpi(22), dpi(22), dpi(22)) }
        c.addView(text("${Hub.peerName} wants to send $what", 22f, Pal.navy, HEAD))
        c.addView(text("${mb(total)} · about ${maxOf(1, (total / (18L * 1048576)).toInt())} s · no data", 14f, Pal.ink2).apply { setPadding(0, dpi(4), 0, 0) })
        val names = col(0, dpi(10), 0, 0)
        for (i in 0 until minOf(n, 5)) names.addView(text("• " + files.getJSONObject(i).optString("name"), 13f, Pal.ink2).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE })
        if (n > 5) names.addView(text("…and ${n - 5} more", 13f, Pal.ink2))
        c.addView(names)
        val b = row().apply { setPadding(0, dpi(18), 0, 0) }
        b.addView(pill("Decline", Pal.navy, Pal.paleBlue) { DropService.stop(this); show("home") }, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginEnd = dpi(6) })
        b.addView(pill("Receive", Pal.white, Pal.navy) { show("catching"); DropService.running?.catchNow() }, LinearLayout.LayoutParams(0, dpi(52), 2f).apply { marginStart = dpi(6) })
        c.addView(b, lp(-1, -2))
        c.addView(text("Nothing is received without your approval.", 12f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(12), 0, 0) })
        d.addView(c, lp(-1, -2))
        if (BuildConfig.DEBUG && intent.getBooleanExtra("autocatch", false)) { intent.removeExtra("autocatch"); d.post { show("catching"); DropService.running?.catchNow() } }
    }

    private fun moveView(d: LinearLayout, incoming: Boolean) {
        val st = Hub.status
        val finished = st == "landed" || st == "partial" || st.startsWith("sent:")
        // a victory roll only when something really landed; "said no thanks" or "didn't answer" gets a shrug instead
        val landed = st == "landed" || st == "partial" || st.startsWith("sent:Received!") || st.startsWith("sent:Note delivered") || Regex("^sent:[1-9]\\d* of ").containsMatchIn(st)
        if (finished && !landedShown) landedShown = true
        val title = when {
            st == "landed" -> "Transfer complete"
            st == "partial" -> "Some files could not be transferred"
            st.startsWith("sent:") -> st.removePrefix("sent:")
            incoming -> "Catching from ${Hub.peerName}"
            else -> st.ifBlank { "Pick what to drop to ${Hub.peerName}" }
        }
        d.addView(text(title, 22f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dpi(12)) })
        if (!finished) {
            val xs = Hub.xfers.filter { it.incoming == incoming }
            val tot = xs.sumOf { it.size.coerceAtLeast(0) }; val doneB = xs.sumOf { it.done }
            val f = if (tot > 0) doneB.toFloat() / tot else 0f
            d.addView(PercentRing(this, f, "${(f * 100).toInt()}%"), lp(dpi(190), dpi(190)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dpi(14) })
        } else if (landed) {
            d.addView(text("✓", 44f, Pal.WHITE, HEAD).apply { gravity = Gravity.CENTER; background = round(Pal.dropCard, 99f); setPadding(0, dpi(18), 0, dpi(18)) },
                lp(dpi(96), dpi(96)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dpi(14) })
        }
        if (!incoming && !finished && !sendStarted && Hub.mode == "join" && st.isEmpty()) {   // a phone that lets others send: files or a note
            d.addView(pill("Pick files", Pal.white, Pal.navy) { pick("send") }, lp(-1, dpi(54)).apply { topMargin = dpi(8) })
            d.addView(pill("✎ Send a note", Pal.navy, Pal.white) { compose(Hub.peerName) { t -> sendStarted = true; noteMode = true; DropService.running?.sendNote(t); refresh() } }, lp(-1, dpi(54)).apply { topMargin = dpi(12) })
            d.addView(text("A link, a number, a shopping list… it pops up on their screen, ready to copy.", 12f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(12), 0, 0) })
            d.addView(pill("Cancel", Pal.navy, Pal.paleBlue) { DropService.stop(this); Hub.reset(); show("home") }, lp(-1, dpi(50)).apply { topMargin = dpi(20) })
            return
        }
        if (noteMode) {
            if (finished) d.addView(pill("Done", Pal.white, Pal.navy) { noteMode = false; Hub.reset(); show("home") }, lp(-1, dpi(52)).apply { topMargin = dpi(16) })
            else d.addView(pill("Stop", Pal.white, Pal.rust) { noteMode = false; DropService.stop(this); Hub.reset(); show("home") }, lp(-1, dpi(52)).apply { topMargin = dpi(16) })
            return
        }
        if (!finished || landed) d.addView(speedCard(null))   // nothing flew: no speed to show
        val list = card(Pal.glass).apply { setPadding(dpi(16), dpi(12), dpi(16), dpi(6)) }
        Hub.xfers.filter { it.incoming == incoming }.take(60).forEach { list.addView(xRow(it)) }
        if (list.childCount > 0) d.addView(list, lp(-1, -2).apply { topMargin = dpi(12) })
        if (finished) {
            val b = row().apply { setPadding(0, dpi(16), 0, 0) }
            val first = Hub.xfers.firstOrNull { it.incoming && it.uri != null }
            if (incoming && first != null) b.addView(pill("Open", Pal.navy, Pal.white) { openReceived(first) }, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginEnd = dpi(6) })
            b.addView(pill("Done", Pal.white, Pal.navy) { Hub.reset(); show("home") }, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(6) })
            d.addView(b, lp(-1, -2))
            if (incoming) d.addView(text("Saved in Pictures, Movies, Music or Download › Sendly", 12f, Pal.ink2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(10), 0, 0) })
        } else d.addView(pill("Stop", Pal.white, Pal.rust) { DropService.stop(this); Hub.reset(); show("home") }, lp(-1, dpi(52)).apply { topMargin = dpi(16) })
    }

    private fun waitView(d: LinearLayout, msg: String) {
        d.addView(ProgressBar(this).apply { isIndeterminate = true }, lp(-1, dpi(36)))
        d.addView(text(msg, 17f, Pal.navy, MED).apply { gravity = Gravity.CENTER; setPadding(0, dpi(12), 0, 0) })
        d.addView(pill("Cancel", Pal.navy, Pal.white) { DropService.stop(this); Hub.reset(); show("home") }, lp(-1, dpi(50)).apply { topMargin = dpi(28) })
    }

    private fun openReceived(x: Hub.Xfer) {
        try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(x.uri, x.mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        catch (_: Exception) { say("Find it in your gallery or Files app, in the Sendly folder.") }
    }

    private fun stopHost() {
        val moving = Hub.xfers.any { it.state == "go" }
        val party = screen == "party"
        fun go() {
            val saved = Hub.album.count { it.from != "You" }; val name = Hub.partyName
            DropService.stop(this); Hub.reset(); Thumbs.clear(); show("home")
            if (party) say(if (saved > 0) "Saved! $saved photos from friends are in Pictures › Sendly › $name" else "Group send finished.")
        }
        if (party && !moving) ask("End the party?", "Friends can't add or get photos after this. Everything they sent stays on your phone.", Choice("Keep partying", true), Choice("End party") { go() })
        else if (!moving) go() else ask("Files are still flying", "Stop anyway?", Choice("Keep going", true), Choice("Stop") { go() })
    }

    @Deprecated("back") override fun onBackPressed() {
        when (screen) {
            "home" -> @Suppress("DEPRECATION") super.onBackPressed()
            "drop", "catchhost", "party" -> stopHost()
            "partyguest" -> ask("Leave the party?", "You keep everything you already got.", Choice("Stay", true), Choice("Leave") { DropService.stop(this); Hub.reset(); show("home") })
            "catch" -> show("home")
            else -> if (Hub.xfers.any { it.state == "go" }) moveTaskToBack(true) else { DropService.stop(this); Hub.reset(); show("home") }
        }
    }

    /** computers running DROP for PC on this Wi-Fi: tap one to send it files */
    private fun pcCards() {
        val slot = pcSlot ?: return
        val pcs = Lan.nearby(); val sig = pcs.joinToString { it.ip + it.name }
        if (sig == pcSeen) return
        pcSeen = sig; slot.removeAllViews()
        if (pcs.isEmpty()) return
        val card = card(Pal.glass).apply { setPadding(dpi(16), dpi(12), dpi(10), dpi(6)); background = round(Pal.glass, 26f, Pal.edge, 1f) }
        card.addView(text("COMPUTERS ON THIS WI-FI", 11f, Pal.ink2, MED).apply { letterSpacing = 0.12f })
        pcs.forEach { p -> card.addView(row().apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(8), 0, dpi(8)); isClickable = true; contentDescription = "Send files to ${p.name}"
            addView(text("💻", 22f, Pal.navy), lp(dpi(40), -2))
            addView(col(0, 0, 0, 0).apply { addView(text(p.name, 16f, Pal.navy, HEAD).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }); addView(text("Tap to send files", 12f, Pal.ink2)) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(FrameLayout(context).apply { addView(Icon(context, "pen", Pal.WHITE, 20), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); contentDescription = "Send a note to ${p.name}"
                background = round(Pal.rust, 99f); isClickable = true; setOnClickListener { compose(p.name) { t -> val q = Lan.pcs[p.ip] ?: return@compose say("That computer went quiet. Is DROP still open on it?")
                    Hub.xfers.clear(); landedShown = false; noteMode = true; show("sending"); Lan.sendNote(this@MainActivity, q, t) } } }, LinearLayout.LayoutParams(dpi(40), dpi(40)).apply { marginEnd = dpi(10) })
            addView(Icon(context, "next", Pal.navy, 18))
            setOnClickListener { pick("pc:" + p.ip) } }) }
        slot.addView(card, lp(-1, -2).apply { topMargin = dpi(12) })
    }

    // someone asks to send to this phone
    private fun offers() {
        val o = Hub.offers.values.firstOrNull { it.state == "wait" && it.id !in shownOffers } ?: return
        shownOffers += o.id
        if (BuildConfig.DEBUG && intent.getBooleanExtra("autoaccept", false)) { o.state = "yes"; Hub.changed(); return }   // test hook
        if (o.text.isNotEmpty()) {
            watchGone(o, ask("${o.from.replaceFirstChar { it.uppercase() }} wants to send you a note", "Nothing is shown without your approval.",
                Choice("Read it", true) { o.state = "yes"; Hub.changed(); showNote(o.from, o.text) },
                Choice("Decline") { o.state = "no"; Hub.changed() }, cancelable = false))
            return
        }
        val names = o.files.take(4).joinToString("\n") { "• " + it.first } + if (o.files.size > 4) "\n…and ${o.files.size - 4} more" else ""
        watchGone(o, ask("${o.from.replaceFirstChar { it.uppercase() }} wants to send ${o.files.size} ${if (o.files.size == 1) "file" else "files"}", "${mb(o.total)} · no data\n\n$names",
            Choice("Receive", true) {
                if (o.lan && Hub.mode == "") { Hub.xfers.clear(); Hub.peerName = o.from; Hub.status = ""; landedShown = false; show("catching") }   // from a computer: watch it land
                o.state = "yes"; Hub.changed() },
            Choice("Decline") { o.state = "no"; Hub.changed() }, cancelable = false))
    }

    /** the sender stopped asking (closed the app, walked off, gave up): close the question instead of leaving a dead yes on screen */
    private fun watchGone(o: Hub.Offer, d: android.app.Dialog) {
        val h = android.os.Handler(mainLooper)
        h.postDelayed(object : Runnable { override fun run() {
            if (!d.isShowing || o.state != "wait") return
            if (System.currentTimeMillis() - o.seen > 15_000) {
                o.state = "gone"; Hub.changed(); d.dismiss()
                getSystemService(android.app.NotificationManager::class.java).cancel(3)
                say("${o.from.replaceFirstChar { it.uppercase() }} stopped waiting, so that question closed.")
                return
            }
            h.postDelayed(this, 2000)
        } }, 2000)
    }

    // ------------------------------------------------------------------ themed sheets (no grey system boxes)
    private class Choice(val label: String, val main: Boolean = false, val go: () -> Unit = {})
    private fun ask(title: String?, msg: String?, vararg cs: Choice, cancelable: Boolean = true, extra: View? = null, typing: Boolean = false): android.app.Dialog {
        val (dlg, box) = openSheet()
        title?.let { box.addView(label(it, 20f, Pal.navy, HEAD).apply { gravity = Gravity.CENTER }, lp(-1, -2)) }
        msg?.let { box.addView(label(it, 15f, Pal.ink2).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f) }, lp(-1, -2).apply { topMargin = dpi(8) }) }
        extra?.let { box.addView(it, lp(-1, -2).apply { topMargin = dpi(14) }) }
        cs.forEach { c -> box.addView(sheetBtn(c.label, c.main) { dlg.dismiss(); c.go() }, lp(-1, -2).apply { topMargin = dpi(12) }) }
        dlg.setCancelable(cancelable)
        if (typing) dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dlg.show(); return dlg
    }
    /** a typing box in the sheet's colours */
    private fun field(hintText: String, start: String = "", lines: Int = 1) = android.widget.EditText(this).apply {
        hint = Lang.t(this@MainActivity, hintText); setText(start); textSize = 16f; setTextColor(Pal.navy); setHintTextColor(Pal.ink2); typeface = MED
        background = round(Pal.paleBlue, 16f); setPadding(dpi(16), dpi(14), dpi(16), dpi(14))
        if (lines > 1) { minLines = lines; maxLines = 8; gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        else setSingleLine()
    }

    // ------------------------------------------------------------------ notes
    private var noteMode = false        // the send screen is carrying a note, not files
    private var sendStarted = false     // files or a note already on their way to a phone that lets others send

    /** write a note (or paste a link) for [to] */
    private fun compose(to: String, go: (String) -> Unit) {
        val box = field("A link, a number, a shopping list…", lines = 3)
        ask("Note for $to", null, Choice("Send", true) { box.text.toString().trim().let { if (it.isNotEmpty()) go(it) else say("Write something first.") } },
            Choice("Cancel"), extra = box, typing = true)
        box.requestFocus()
    }

    /** a note that landed: read it, copy it, open its link */
    private fun showNote(from: String, note: String) {
        val link = Regex("https?://\\S+").find(note)?.value
        val body = label(note, 16f, Pal.navy).apply { setTextIsSelectable(true); setLineSpacing(0f, 1.25f); background = round(Pal.paleBlue, 16f); setPadding(dpi(16), dpi(14), dpi(16), dpi(14)) }
        val cs = listOfNotNull(
            Choice("Copy", true) { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("note", note)); say("Copied.") },
            link?.let { Choice("Open link") { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } catch (_: Exception) { say("No app here opens that link.") } } },
            Choice("Close"))
        ask("✉ Note from ${from.replaceFirstChar { it.uppercase() }}", null, *cs.toTypedArray(), extra = ScrollView(this).apply { addView(body) })
    }

    // ------------------------------------------------------------------ little builders
    private fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h)
    private fun dpi(v: Int) = (this as android.content.Context).dpi(v)
    private fun col(l: Int, t: Int, r: Int, b: Int) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(l), dpi(t), dpi(r), dpi(b)) }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun card(bg: Int) = col(0, 0, 0, 0).apply { background = round(bg, 26f, Pal.edge, 1f) }
    private fun text(s: String, sp: Float, color: Int, tf: android.graphics.Typeface? = null) = TextView(this).apply {
        text = Lang.t(this@MainActivity, s); textSize = sp; setTextColor(color); tf?.let { typeface = it }
    }
    private fun pill(s: String, fg: Int, bg: Int, go: () -> Unit) = Button(this).apply {
        text = Lang.t(this@MainActivity, s); isAllCaps = false; textSize = 15f; setTextColor(fg); typeface = MED; background = round(bg, 99f); stateListAnimator = null
        setOnClickListener { go() }
    }
    private fun tip(h: String, b: String, bg: Int) = col(12, 10, 12, 10).apply {
        background = round(bg, 16f); addView(text(h, 13f, Pal.navy, HEAD)); addView(text(b, 12f, Pal.navy))
    }
    private fun bigCard(title: String, sub: String, icon: String, bg: Int, fg: Int, wide: Boolean = false, go: () -> Unit) = col(18, 20, 16, 20).apply {
        background = round(bg, 26f); isClickable = true; isFocusable = true; contentDescription = "$title. $sub"
        foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000), null, round(Color.BLACK, 26f))
        val plain = bg == Pal.white
        background = round(bg, 26f, if (plain) Pal.edge else 0x26FFFFFF, 1f); elevation = dp(if (Pal.dark) 2f else 7f)
        if (!plain && Pal.dark) outlineSpotShadowColor = 0xFF6F8CFF.toInt()
        addView(FrameLayout(context).apply {   // the icon sits in a little badge
            background = round(if (plain) Pal.palePeach else 0x26FFFFFF, 99f)
            addView(Icon(context, icon, if (plain) Pal.rust else Pal.WHITE, 26), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }, lp(dpi(48), dpi(48)))
        addView(text(title, if (wide) 21f else 25f, fg, DISPLAY).apply { setPadding(0, dpi(10), 0, 0) })
        addView(text(sub, 13f, if (plain) Pal.ink2 else 0xDDFFFFFF.toInt()))
        setOnClickListener { go() }
    }
    private fun bar(page: LinearLayout, title: String, light: Boolean = false) {
        val r = row().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dpi(6)) }
        r.addView(FrameLayout(this).apply {
            background = round(if (light) 0x26FFFFFF else Pal.glass, 99f, if (light) 0 else Pal.edge, 1f); isClickable = true; contentDescription = "Back"
            addView(Icon(context, "back", if (light) Pal.WHITE else Pal.navy, 22), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            @Suppress("DEPRECATION") setOnClickListener { onBackPressed() }
        }, lp(dpi(44), dpi(44)))
        r.addView(col(12, 0, 0, 0).apply {
            addView(text(title, 24f, if (light) Pal.WHITE else Pal.navy, DISPLAY).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            if (light) addView(text("Group send", 12f, 0xCCFFFFFF.toInt()))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(r)
    }
    private fun fileRow(name: String, sub: String, x: Hub.Xfer?, frac: Float, state: String?): View {
        val r = row().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(6), 0, dpi(8)) }
        val (kind, tint) = kindOf(x?.mime, name)
        r.addView(text(kind, 10f, Pal.WHITE, HEAD).apply { gravity = Gravity.CENTER; background = round(tint, 10f); letterSpacing = 0.04f }, lp(dpi(38), dpi(34)).apply { marginEnd = dpi(12) })
        val mid = col(0, 0, 0, 0)
        mid.addView(text(name, 14f, Pal.navy, MED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE })
        if (frac >= 0) {
            val track = FrameLayout(this).apply { background = round(Pal.track, 3f) }
            track.addView(View(this).apply { background = round(if (state == "ok") Pal.greenBar else if (state == "fail") Pal.rust else Pal.orange, 3f) },
                FrameLayout.LayoutParams(0, -1).also { lpp -> track.post { lpp.width = (track.width * frac.coerceIn(0f, 1f)).toInt(); track.getChildAt(0)?.layoutParams = lpp } })
            mid.addView(track, lp(-1, dpi(6)).apply { topMargin = dpi(6) })
        } else mid.addView(text(sub, 12f, Pal.ink2))
        r.addView(mid, LinearLayout.LayoutParams(0, -2, 1f))
        if (state != null) {
            val chip = if (frac < 0) when (state) { "sent", "ok" -> "\u2713 Sent"; "received" -> "\u2713 Received"; "fail" -> "\u2715 Failed"; else -> sub } else sub
            r.addView(text(chip, 12f, if (state in listOf("ok", "sent", "received")) Pal.green else if (state == "fail") Pal.rust else Pal.ink2, MED).apply {
                gravity = Gravity.CENTER; setPadding(dpi(10), dpi(4), dpi(10), dpi(4))
                if (frac < 0) background = round(Pal.paleBlue, 99f)
            }, lp(-2, -2).apply { marginStart = dpi(10) })
        }
        return r
    }
    /** A little coloured chip saying what kind of file it is */
    private fun kindOf(mime: String?, name: String): Pair<String, Int> {
        val m = mime ?: ""; val e = name.substringAfterLast('.', "").lowercase()
        return when {
            m.startsWith("image") || e in setOf("jpg", "jpeg", "png", "webp", "heic", "gif") || name.endsWith(" photos") || name.endsWith(" party photos") -> "PIC" to 0xFF3D8BD9.toInt()
            name.endsWith(" videos") -> "VID" to 0xFFD9541A.toInt()
            name.endsWith(" songs") -> "MP3" to 0xFF8B5CF6.toInt()
            m.startsWith("video") || e in setOf("mp4", "mkv", "mov", "3gp", "webm", "avi") -> "VID" to 0xFFD9541A.toInt()
            m.startsWith("audio") || e in setOf("mp3", "m4a", "aac", "ogg", "wav", "flac", "opus") -> "MP3" to 0xFF8B5CF6.toInt()
            e == "apk" || m == "application/vnd.android.package-archive" -> "APP" to 0xFF2F9E6A.toInt()
            e == "zip" || e == "rar" || e == "7z" -> "ZIP" to 0xFFB97E3C.toInt()
            name.endsWith(" files") -> "ALL" to 0xFF4A6275.toInt()
            e.isNotEmpty() && e.length <= 4 -> e.uppercase() to 0xFF5B6B8C.toInt()
            else -> "FILE" to 0xFF5B6B8C.toInt()
        }
    }
    private fun xRow(x: Hub.Xfer): View {
        val f = if (x.size > 0) x.done.toFloat() / x.size else if (x.state == "ok") 1f else 0f
        val sub = when (x.state) { "ok" -> "Received"; "fail" -> "Failed"; else -> "${(f * 100).toInt()}%" }
        return fileRow(x.name, sub, x, f, x.state)
    }
    private fun qr(s: String) = qrCache.getOrPut(s) {
        val n = 600
        val m = QRCodeWriter().encode(s, BarcodeFormat.QR_CODE, n, n, mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8"))
        val px = IntArray(n * n) { if (m[it % n, it / n]) Pal.NAVY else Pal.WHITE }
        Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }
    /** where view v sits, in overlay o's coordinates */
    private fun rectIn(o: View, v: View): android.graphics.RectF? {
        if (!v.isAttachedToWindow || v.width == 0) return null
        val a = IntArray(2); val b = IntArray(2); v.getLocationInWindow(a); o.getLocationInWindow(b)
        return android.graphics.RectF((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat(), (a[0] - b[0] + v.width).toFloat(), (a[1] - b[1] + v.height).toFloat())
    }
    private fun say(s: String) = Toast.makeText(this, Lang.t(this, s), Toast.LENGTH_LONG).show()


}
