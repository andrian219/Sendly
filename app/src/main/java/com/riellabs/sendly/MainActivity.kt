package com.riellabs.sendly

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import kotlin.concurrent.thread
import kotlin.random.Random

class MainActivity : Activity() {
    // Palet: hijau Sendly sama di gelap/terang, latar mengikuti tema.
    private var gelap = true
    private val hijau = Color.parseColor("#1DB954")
    private val latar get() = if (gelap) Color.parseColor("#0B1410") else Color.WHITE
    private val kartu get() = if (gelap) Color.parseColor("#15211A") else Color.parseColor("#F2F5F3")
    private val teksWarna get() = if (gelap) Color.WHITE else Color.parseColor("#14201A")
    private val redup get() = if (gelap) Color.parseColor("#9DB3A8") else Color.parseColor("#5A6B62")

    private var mesin: Mesin? = null
    private val terpilih = mutableListOf<BerkasKirim>()
    private var kodeKirim = ""
    private var namaP2pSaya = ""
    private var pindai: PandangPindai? = null
    private var layarKembali: () -> Unit = { layarBeranda() }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Teks.bahasa = Pref.bahasa(this)
        terapkanTema()
        layarBeranda()
    }

    override fun onDestroy() { mesin?.putuskan(); pindai?.berhenti(); super.onDestroy() }

    private fun terapkanTema() {
        gelap = when (Pref.tema(this)) {
            "gelap" -> true
            "terang" -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        window.statusBarColor = latar
    }

    // ---------- pembantu tampilan ----------
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun kolom(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(latar)
        setPadding(dp(20), dp(16), dp(20), dp(20))
    }
    private fun gulir(isi: View): ScrollView = ScrollView(this).apply {
        setBackgroundColor(latar); addView(isi)
    }
    private fun label(teks: String, ukuran: Float = 16f, tebal: Boolean = false, warna: Int = teksWarna): TextView =
        TextView(this).apply {
            text = teks; textSize = ukuran; setTextColor(warna)
            if (tebal) setTypeface(typeface, Typeface.BOLD)
        }
    private fun tombol(teks: String, utama: Boolean, klik: () -> Unit): Button = Button(this).apply {
        text = teks; textSize = 17f; isAllCaps = false
        setTextColor(if (utama) Color.WHITE else teksWarna)
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            if (utama) setColor(hijau) else { setColor(kartu); setStroke(dp(1), redup) }
        }
        minHeight = dp(56)
        setOnClickListener { klik() }
    }
    private fun jarak(tinggi: Int = 14): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(tinggi))
    }
    private fun kepala(judul: String, kembali: (() -> Unit)? = null): LinearLayout {
        val baris = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (kembali != null) baris.addView(label("‹  ", 26f, true).apply { setOnClickListener { kembali() } })
        baris.addView(label(judul, 22f, true))
        return baris
    }
    private fun logoKecil(ukuran: Int = 44): ImageView = ImageView(this).apply {
        setImageResource(R.drawable.ic_launcher)
        layoutParams = LinearLayout.LayoutParams(dp(ukuran), dp(ukuran))
    }

    private fun izinDiperlukan(): Array<String> {
        val daftar = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33) daftar.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        else daftar.add(Manifest.permission.ACCESS_FINE_LOCATION)
        return daftar.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
    }
    private fun mintaIzin(lanjut: () -> Unit) {
        val kurang = izinDiperlukan()
        if (kurang.isEmpty()) { lanjut(); return }
        AlertDialog.Builder(this)
            .setTitle(Teks["izinJudul"]).setMessage(Teks["izinIsi"])
            .setPositiveButton(Teks["beriIzin"]) { _, _ ->
                izinLanjut = lanjut
                requestPermissions(kurang, 11)
            }
            .setNegativeButton(Teks["batal"], null).show()
    }
    private var izinLanjut: (() -> Unit)? = null
    override fun onRequestPermissionsResult(kode: Int, izin: Array<out String>, hasil: IntArray) {
        super.onRequestPermissionsResult(kode, izin, hasil)
        if (kode == 11 && izinDiperlukan().isEmpty()) izinLanjut?.invoke()
        else if (kode == 11) Toast.makeText(this, Teks["izinIsi"], Toast.LENGTH_LONG).show()
        if (kode == 12) { if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) layarPindai() }
    }

    // ---------- Beranda ----------
    private fun layarBeranda() {
        mesin?.putuskan(); mesin = null; pindai?.berhenti()
        val akar = kolom()
        val atas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        atas.addView(logoKecil())
        atas.addView(label("  Sendly", 28f, true))
        akar.addView(atas)
        akar.addView(jarak(6))
        akar.addView(label(Teks["slogan"], 15f, false, redup))
        akar.addView(jarak(24))
        akar.addView(tombol("↑  " + Teks["kirim"], true) { mintaIzin { layarPilihFile() } })
        akar.addView(label(Teks["kirimSub"], 13f, false, redup).apply { gravity = Gravity.CENTER })
        akar.addView(jarak(14))
        akar.addView(tombol("↓  " + Teks["terima"], false) { mintaIzin { layarTerima() } })
        akar.addView(label(Teks["terimaSub"], 13f, false, redup).apply { gravity = Gravity.CENTER })
        akar.addView(jarak(22))
        val fitur = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (f in listOf(Teks["tanpaInternet"], Teks["tanpaIklan"], Teks["cepatAman"])) {
            fitur.addView(label("● $f", 13f, false, hijau).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                gravity = Gravity.CENTER
            })
        }
        akar.addView(fitur)
        akar.addView(jarak(22))
        bacaSesiBelum().forEach { akar.addView(barisSesiBelum(it)) }
        akar.addView(label(Teks["terakhir"], 18f, true))
        akar.addView(jarak(8))
        val riwayat = bacaRiwayat().take(4)
        if (riwayat.isEmpty()) akar.addView(label(Teks["belumAda"], 14f, false, redup))
        else riwayat.forEach { akar.addView(barisRiwayat(it)) }
        akar.addView(jarak(24))
        val bawah = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bawah.addView(tombol(Teks["riwayat"], false) { layarRiwayat() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        bawah.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(12), 1) })
        bawah.addView(tombol(Teks["pengaturan"], false) { layarPengaturan() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        akar.addView(bawah)
        setContentView(gulir(akar))
    }

    data class EntriRiwayat(val nama: String, val ukuran: Long, val arah: String, val lawan: String, val waktu: Long)
    private fun bacaRiwayat(): List<EntriRiwayat> {
        val mentah = Pref.buka(this).getString("riwayat", "") ?: ""
        return mentah.lines().filter { it.isNotBlank() }.mapNotNull {
            val p = it.split("\t"); if (p.size < 5) null
            else EntriRiwayat(p[0], p[1].toLongOrNull() ?: 0, p[2], p[3], p[4].toLongOrNull() ?: 0)
        }.reversed()
    }
    private fun catatRiwayat(e: EntriRiwayat) {
        val lama = Pref.buka(this).getString("riwayat", "") ?: ""
        val baru = (lama.lines().filter { it.isNotBlank() }.takeLast(99) +
            "${e.nama}\t${e.ukuran}\t${e.arah}\t${e.lawan}\t${e.waktu}").joinToString("\n")
        Pref.buka(this).edit().putString("riwayat", baru).apply()
    }
    private fun barisRiwayat(e: EntriRiwayat): View {
        val baris = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        baris.addView(label(if (e.arah == "kirim") "↑ " else "↓ ", 16f, true, hijau))
        val tengah = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tengah.addView(label(e.nama, 15f))
        tengah.addView(label("${formatUkuran(e.ukuran)} • ${if (e.arah == "kirim") Teks["ke"] else Teks["dari"]} ${e.lawan}", 12f, false, redup))
        baris.addView(tengah)
        return baris
    }
    // Sesi yang putus di tengah: dicatat saat transfer mulai, dihapus saat
    // selesai semua. Tombol Lanjutkan membuka ulang sesi yang sama; byte
    // yang sudah terkirim tidak diulang (offset .part di penerima).
    data class SesiBelum(val arah: String, val jumlah: Int, val waktu: Long)
    private fun bacaSesiBelum(): List<SesiBelum> =
        (Pref.buka(this).getString("sesiBelum", "") ?: "").lines().filter { it.isNotBlank() }.mapNotNull {
            val q = it.split("\t"); if (q.size < 3) null
            else SesiBelum(q[0], q[1].toIntOrNull() ?: 0, q[2].toLongOrNull() ?: 0)
        }.reversed()
    private fun catatSesiBelum(arah: String, jumlah: Int) {
        val lama = bacaSesiBelum().reversed()
        val baru = (lama + SesiBelum(arah, jumlah, System.currentTimeMillis())).takeLast(10)
        Pref.buka(this).edit().putString("sesiBelum",
            baru.joinToString("\n") { "${it.arah}\t${it.jumlah}\t${it.waktu}" }).apply()
        if (arah == "kirim") simpanPilihanKirim()
    }
    private fun hapusSesiBelum(arah: String) {
        val sisa = bacaSesiBelum().reversed().filter { it.arah != arah }
        Pref.buka(this).edit().putString("sesiBelum",
            sisa.joinToString("\n") { "${it.arah}\t${it.jumlah}\t${it.waktu}" }).apply()
    }
    private fun simpanPilihanKirim() {
        Pref.buka(this).edit().putString("pilihanKirim", terpilih.joinToString("\n") {
            "${it.nama}\t${it.ukuran}\t${it.uri?.toString() ?: ""}\t${it.jalur ?: ""}"
        }).apply()
    }
    private fun pulihkanPilihanKirim(): Boolean {
        val mentah = Pref.buka(this).getString("pilihanKirim", "") ?: ""
        val daftar = mentah.lines().filter { it.isNotBlank() }.mapNotNull {
            val q = it.split("\t"); if (q.size < 4) null else BerkasKirim(
                q[0], q[1].toLongOrNull() ?: 0,
                uri = q[2].ifBlank { null }?.let { u -> Uri.parse(u) },
                jalur = q[3].ifBlank { null })
        }
        if (daftar.isEmpty()) return false
        terpilih.clear(); terpilih.addAll(daftar); return true
    }
    private fun barisSesiBelum(e: SesiBelum): View {
        val baris = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val tengah = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        tengah.addView(label("⚠ " + Teks["belumSelesai"], 15f, true, Color.parseColor("#E8A33D")))
        tengah.addView(label(
            (if (e.arah == "kirim") Teks["mengirim"] else Teks["menerima"]) + " • " +
                Teks["nFile"].format(e.jumlah), 12f, false, redup))
        baris.addView(tengah)
        baris.addView(tombol(Teks["lanjutkan"], true) {
            mintaIzin {
                if (e.arah == "kirim") {
                    if (pulihkanPilihanKirim()) layarQrKirim()
                    else Toast.makeText(this, Teks["pilihDulu"], Toast.LENGTH_SHORT).show()
                } else layarTerima()
            }
        }.apply { textSize = 14f; minHeight = dp(46) })
        return baris
    }

    private fun layarRiwayat() {
        val akar = kolom()
        akar.addView(kepala(Teks["riwayat"]) { layarBeranda() })
        akar.addView(jarak())
        bacaSesiBelum().forEach { akar.addView(barisSesiBelum(it)) }
        val daftar = bacaRiwayat()
        if (daftar.isEmpty()) akar.addView(label(Teks["belumAda"], 14f, false, redup))
        else daftar.forEach { akar.addView(barisRiwayat(it)) }
        akar.addView(jarak(20))
        if (daftar.isNotEmpty()) akar.addView(tombol(Teks["hapusRiwayat"], false) {
            Pref.buka(this).edit().remove("riwayat").apply(); layarRiwayat()
        })
        setContentView(gulir(akar))
    }

    // ---------- Pilih file ----------
    private var tabAktif = 0
    private fun layarPilihFile() {
        val akar = kolom()
        akar.addView(kepala(Teks["pilihFile"]) { layarBeranda() })
        akar.addView(jarak(10))
        val tabBaris = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val namaTab = listOf(Teks["tabFile"], Teks["tabFoto"], Teks["tabVideo"], Teks["tabAplikasi"])
        namaTab.forEachIndexed { i, nama ->
            tabBaris.addView(tombol(nama, i == tabAktif) { tabAktif = i; layarPilihFile() }.apply {
                textSize = 14f; minHeight = dp(44)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        akar.addView(tabBaris)
        akar.addView(jarak(10))
        val daftar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        akar.addView(daftar)
        daftar.addView(label(Teks["memuat"], 14f, false, redup))
        val tombolKirim = tombol(Teks["kirimN"].format(terpilih.size), true) {
            if (terpilih.isEmpty()) Toast.makeText(this, Teks["pilihDulu"], Toast.LENGTH_SHORT).show()
            else layarQrKirim()
        }
        akar.addView(jarak(10))
        if (tabAktif == 0) {
            akar.addView(tombol(Teks["tambahFile"], false) {
                val niat = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "*/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                startActivityForResult(niat, 21)
            })
            akar.addView(jarak(8))
        }
        akar.addView(tombolKirim)
        setContentView(gulir(akar))
        thread {
            val berkas = when (tabAktif) {
                1 -> muatMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                2 -> muatMedia(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                3 -> muatAplikasi()
                else -> muatMedia(MediaStore.Files.getContentUri("external"))
            }
            runOnUiThread {
                daftar.removeAllViews()
                if (berkas.isEmpty()) daftar.addView(label(Teks["kosong"], 14f, false, redup))
                berkas.take(300).forEach { b ->
                    val baris = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(6), 0, dp(6))
                    }
                    val centang = CheckBox(this).apply {
                        isChecked = terpilih.any { it.nama == b.nama && it.ukuran == b.ukuran }
                        setOnCheckedChangeListener { _, ya ->
                            if (ya) { if (terpilih.none { it.nama == b.nama && it.ukuran == b.ukuran }) terpilih.add(b) }
                            else terpilih.removeAll { it.nama == b.nama && it.ukuran == b.ukuran }
                            tombolKirim.text = Teks["kirimN"].format(terpilih.size)
                        }
                    }
                    baris.addView(centang)
                    val tengah = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    tengah.addView(label(b.nama, 15f))
                    tengah.addView(label(formatUkuran(b.ukuran), 12f, false, redup))
                    baris.addView(tengah)
                    baris.setOnClickListener { centang.isChecked = !centang.isChecked }
                    daftar.addView(baris)
                }
            }
        }
    }

    private fun muatMedia(uriKoleksi: Uri): List<BerkasKirim> {
        val hasil = mutableListOf<BerkasKirim>()
        try {
            val kolom = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE)
            val kursor: Cursor? = contentResolver.query(uriKoleksi, kolom, null, null,
                MediaStore.MediaColumns.DATE_MODIFIED + " DESC")
            kursor?.use {
                while (it.moveToNext()) {
                    val nama = it.getString(1) ?: continue
                    val ukuran = it.getLong(2); if (ukuran <= 0) continue
                    val uri = Uri.withAppendedPath(uriKoleksi, it.getLong(0).toString())
                    hasil.add(BerkasKirim(nama, ukuran, uri = uri))
                }
            }
        } catch (e: Exception) { /* koleksi tidak tersedia */ }
        return hasil
    }

    private fun muatAplikasi(): List<BerkasKirim> {
        val hasil = mutableListOf<BerkasKirim>()
        try {
            for (app in packageManager.getInstalledApplications(PackageManager.GET_META_DATA)) {
                if (app.flags and ApplicationInfo.FLAG_SYSTEM != 0) continue
                val f = File(app.sourceDir)
                val nama = packageManager.getApplicationLabel(app).toString() + ".apk"
                hasil.add(BerkasKirim(nama, f.length(), jalur = app.sourceDir))
            }
        } catch (e: Exception) { /* abaikan */ }
        return hasil.sortedBy { it.nama.lowercase() }
    }

    override fun onActivityResult(kode: Int, hasil: Int, data: Intent?) {
        super.onActivityResult(kode, hasil, data)
        if (kode == 21 && hasil == RESULT_OK && data != null) {
            val uris = mutableListOf<Uri>()
            data.clipData?.let { for (i in 0 until it.itemCount) uris.add(it.getItemAt(i).uri) }
            data.data?.let { uris.add(it) }
            for (uri in uris) {
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: Exception) { /* tidak semua penyedia mengizinkan */ }
                var nama = "berkas"; var ukuran = 0L
                contentResolver.query(uri, null, null, null, null)?.use {
                    if (it.moveToFirst()) {
                        val iNama = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val iUkuran = it.getColumnIndex(OpenableColumns.SIZE)
                        if (iNama >= 0) nama = it.getString(iNama) ?: nama
                        if (iUkuran >= 0) ukuran = it.getLong(iUkuran)
                    }
                }
                if (terpilih.none { it.uri == uri }) terpilih.add(BerkasKirim(nama, ukuran, uri = uri))
            }
            layarPilihFile()
        }
    }

    // ---------- QR kirim ----------
    private var tabQr = 0
    private fun layarQrKirim() {
        kodeKirim = String.format("%06d", Random.nextInt(1000000))
        val tokenWeb = (1..16).map { "abcdefghjkmnpqrstuvwxyz23456789".random() }.joinToString("")
        val m = Mesin(this); mesin = m
        val akar = kolom()
        akar.addView(kepala(Teks["qrKirim"]) { m.putuskan(); layarPilihFile() })
        akar.addView(jarak(10))
        val tabBaris = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(Teks["tabAplikasiQr"], Teks["tabTanpaAplikasi"]).forEachIndexed { i, nama ->
            tabBaris.addView(tombol(nama, i == tabQr) { tabQr = i; gambarUlangQr?.invoke() }.apply {
                textSize = 14f; minHeight = dp(46)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        akar.addView(tabBaris)
        akar.addView(jarak(12))
        val petunjuk = label("", 15f, false, redup).apply { gravity = Gravity.CENTER }
        akar.addView(petunjuk)
        akar.addView(jarak(12))
        val gambarQr = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(280), dp(280)).apply { gravity = Gravity.CENTER_HORIZONTAL }
            setBackgroundColor(Color.WHITE); setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        akar.addView(gambarQr)
        akar.addView(jarak(14))
        val kodeView = label(kodeKirim.chunked(3).joinToString(" "), 34f, true).apply { gravity = Gravity.CENTER }
        akar.addView(kodeView)
        val alamatView = label("", 15f, true, hijau).apply { gravity = Gravity.CENTER }
        akar.addView(alamatView)
        val atauKode = label(Teks["atauKode"], 13f, false, redup).apply { gravity = Gravity.CENTER }
        akar.addView(atauKode)
        akar.addView(jarak(14))
        val status = label(Teks["menunggu"], 15f, false, hijau).apply { gravity = Gravity.CENTER }
        akar.addView(status)
        akar.addView(jarak(20))
        akar.addView(tombol(Teks["batalkan"], false) { m.putuskan(); layarBeranda() })
        setContentView(gulir(akar))

        var isiQrAplikasi = ""
        var isiQrWifi = ""
        fun gambarUlang() {
            if (tabQr == 0) {
                petunjuk.text = Teks["tunjukkan"]
                kodeView.visibility = View.VISIBLE; atauKode.visibility = View.VISIBLE
                alamatView.visibility = View.GONE
                if (isiQrAplikasi.isNotEmpty()) gambarQr.setImageBitmap(Qr.buatBitmap(isiQrAplikasi))
            } else {
                petunjuk.text = Teks["tanpaAplikasiPetunjuk"]
                kodeView.visibility = View.GONE; atauKode.visibility = View.GONE
                alamatView.visibility = View.VISIBLE
                alamatView.text = "http://192.168.49.1:8989/s/$tokenWeb/"
                if (isiQrWifi.isNotEmpty()) gambarQr.setImageBitmap(Qr.buatBitmap(isiQrWifi))
            }
            // segarkan warna tab
            for (i in 0 until tabBaris.childCount) {
                val b = tabBaris.getChildAt(i) as Button
                b.setTextColor(if (i == tabQr) Color.WHITE else teksWarna)
                b.background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    if (i == tabQr) setColor(hijau) else { setColor(kartu); setStroke(dp(1), redup) }
                }
            }
        }
        gambarUlangQr = { gambarUlang() }
        gambarUlang()

        if (!m.wifiMenyala()) { status.text = Teks["wifiMati"]; status.setTextColor(Color.RED); return }
        if (!lokasiMenyala()) { status.text = Teks["lokasiMati"]; status.setTextColor(Color.RED) }
        status.text = Teks["menungguGrup"]
        m.dengarkan()
        if (Build.VERSION.SDK_INT >= 29) {
            // Pola owo-drop: grup bernama sendiri band 2,4 GHz, QR hanya
            // tampil sesudah grup + antarmuka p2p benar-benar siap.
            m.buatGrupSendly(
                siap = { ssid, sandi ->
                    isiQrWifi = "WIFI:S:$ssid;T:WPA;P:$sandi;;"
                    isiQrAplikasi = "SENDLY2|" + Uri.encode(ssid) + "|" + Uri.encode(sandi) + "|" + kodeKirim
                    runOnUiThread { status.text = Teks["menunggu"]; gambarUlang() }
                },
                galat = { pesan -> runOnUiThread { status.text = pesan; status.setTextColor(Color.RED) } })
        } else {
            m.buatGrup { pesan -> runOnUiThread { status.text = pesan; status.setTextColor(Color.RED) } }
        }
        // Nama wifi + kata sandi grup baru ada sesudah grup terbentuk.
        thread {
            if (Build.VERSION.SDK_INT >= 29) return@thread
            repeat(30) {
                if (mesin !== m) return@thread
                m.infoGrup { ssid, sandi ->
                    if (ssid.isNotEmpty() && sandi.isNotEmpty()) {
                        isiQrWifi = "WIFI:S:$ssid;T:WPA;P:$sandi;;"
                        isiQrAplikasi = "SENDLY2|" + Uri.encode(ssid) + "|" + Uri.encode(sandi) + "|" + kodeKirim
                        runOnUiThread {
                            if (status.text == Teks["menungguGrup"]) status.text = Teks["menunggu"]
                            gambarUlang()
                        }
                    }
                }
                if (isiQrWifi.isNotEmpty()) return@thread
                Thread.sleep(1000)
            }
            if (mesin === m && isiQrWifi.isEmpty()) runOnUiThread {
                status.text = Teks["galatWifi"]; status.setTextColor(Color.RED)
            }
        }
        m.mulaiWeb(terpilih.toList(), tokenWeb)
        catatSesiBelum("kirim", terpilih.size)
        val kabar = kabarTransfer(status, arahKirim = true)
        m.layaniPengiriman(terpilih.toList(), kodeKirim, kabar) { pesan ->
            runOnUiThread { status.setTextColor(hijau); status.text = pesan }
        }
    }
    private var gambarUlangQr: (() -> Unit)? = null

    // ---------- Terima: pindai / kode manual ----------
    private fun layarTerima() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 12)
            layarKodeManual()
            return
        }
        layarPindai()
    }

    private fun layarPindai() {
        val akar = kolom()
        akar.addView(kepala(Teks["pindai"]) { pindai?.berhenti(); layarBeranda() })
        akar.addView(label(Teks["arahkan"], 14f, false, redup))
        akar.addView(jarak(12))
        pindai = PandangPindai(this) { hasil ->
            pindai?.berhenti()
            val p = hasil.split("|")
            if (p.size == 4 && p[0] == "SENDLY2") sambungKeGrup(Uri.decode(p[1]), Uri.decode(p[2]), p[3])
            else if (p.size == 3 && p[0] == "SENDLY1") sambungKePengirim(p[1], p[2])
            else { Toast.makeText(this, Teks["galatKode"], Toast.LENGTH_SHORT).show(); layarKodeManual() }
        }
        akar.addView(pindai, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360)))
        akar.addView(jarak(16))
        akar.addView(tombol(Teks["kodeManual"], false) { pindai?.berhenti(); layarKodeManual() })
        setContentView(gulir(akar))
    }

    private fun layarKodeManual() {
        val m = Mesin(this); mesin = m
        val akar = kolom()
        akar.addView(kepala(Teks["terima"]) { m.putuskan(); layarBeranda() })
        akar.addView(jarak(8))
        akar.addView(label(Teks["ketukSambung"], 14f, false, redup))
        val masukanKode = EditText(this).apply {
            hint = "123 456"; textSize = 24f; gravity = Gravity.CENTER
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(teksWarna)
        }
        akar.addView(jarak(10)); akar.addView(masukanKode)
        val status = label(Teks["mencari"], 14f, false, hijau)
        akar.addView(jarak(10)); akar.addView(status)
        val daftar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        akar.addView(jarak(8)); akar.addView(daftar)
        val area = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        akar.addView(jarak(8)); akar.addView(area)
        setContentView(gulir(akar))
        val masalah = masalahSiapCari(m)
        if (masalah != null) {
            status.text = masalah; status.setTextColor(Color.RED)
            tombolMasalah(area, masalah) { layarKodeManual() }
            return
        }
        var berhentiCari = false
        m.saatPeers = { peers ->
            runOnUiThread {
                if (berhentiCari) return@runOnUiThread
                daftar.removeAllViews()
                peers.forEach { peer ->
                    daftar.addView(tombol(peer.deviceName ?: peer.deviceAddress, false) {
                        val kode = masukanKode.text.toString().replace(" ", "")
                        if (kode.length != 6) {
                            Toast.makeText(this, Teks["kodeManual"], Toast.LENGTH_SHORT).show()
                        } else {
                            berhentiCari = true
                            status.setTextColor(hijau)
                            status.text = Teks["ditemukan"].format(peer.deviceName ?: peer.deviceAddress)
                            var sudahTerima = false
                            m.saatTersambung = { ip ->
                                if (!sudahTerima && mesin === m) {
                                    sudahTerima = true
                                    runOnUiThread { status.text = Teks["tersambung"]; mulaiTerima(ip, kode) }
                                }
                            }
                            m.sambungKe(peer) { pesan -> runOnUiThread {
                                status.text = pesan; status.setTextColor(Color.RED)
                                tombolMasalah(area, pesan) { layarKodeManual() }
                            } }
                        }
                    })
                    daftar.addView(jarak(8))
                }
            }
        }
        m.dengarkan()
        m.mintaPeers()
        val penangan = Handler(Looper.getMainLooper())
        val mulai = System.currentTimeMillis()
        var gagalDitampil = false
        fun putaranCari() {
            if (mesin !== m || berhentiCari) return
            if ((System.currentTimeMillis() - mulai) / 1000 >= BATAS_CARI_DETIK) {
                if (daftar.childCount == 0) {
                    status.text = Teks["tidakDitemukan"]; status.setTextColor(Color.RED)
                    tombolMasalah(area, Teks["tidakDitemukan"]) { layarKodeManual() }
                }
                return
            }
            m.cariPerangkat { pesan -> runOnUiThread {
                if (!gagalDitampil && !berhentiCari) {
                    gagalDitampil = true
                    status.text = pesan; status.setTextColor(Color.RED)
                    tombolMasalah(area, pesan) { layarKodeManual() }
                }
            } }
            m.mintaPeers()
            penangan.postDelayed({ putaranCari() }, 5000)
        }
        putaranCari()
    }

    // Android < 13: discoverPeers hanya menemukan peer bila izin lokasi
    // diberikan DAN layanan lokasi menyala. Tanpa cek ini penerima diam
    // selamanya di "Mencari..." (bug uji Riel, penerima Android 8).
    private fun lokasiMenyala(): Boolean {
        if (Build.VERSION.SDK_INT >= 33) return true
        return try {
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (e: Exception) { true }
    }
    private fun masalahSiapCari(m: Mesin): String? = when {
        !m.wifiMenyala() -> Teks["wifiMati"]
        izinDiperlukan().isNotEmpty() -> Teks["izinKurang"]
        !lokasiMenyala() -> Teks["lokasiMati"]
        else -> null
    }
    private fun tombolMasalah(area: LinearLayout, masalah: String, cobaLagi: () -> Unit) {
        area.removeAllViews()
        if (masalah == Teks["izinKurang"]) {
            area.addView(tombol(Teks["beriIzin"], true) { mintaIzin { cobaLagi() } })
            area.addView(jarak(10))
        }
        if (masalah == Teks["lokasiMati"]) {
            area.addView(tombol(Teks["bukaPengaturanLokasi"], true) {
                try { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                catch (e: Exception) { /* pengaturan tidak tersedia */ }
            })
            area.addView(jarak(10))
        }
        area.addView(tombol(Teks["cobaLagi"], false) { cobaLagi() })
        area.addView(jarak(10))
        area.addView(tombol(Teks["kodeManual"], false) { mesin?.putuskan(); layarKodeManual() })
    }

    private fun sambungKePengirim(namaLawan: String, kode: String) {
        val m = Mesin(this); mesin = m
        val akar = kolom()
        akar.addView(kepala(Teks["terima"]) { m.putuskan(); layarBeranda() })
        val status = label(Teks["mencari"], 15f, false, hijau)
        akar.addView(jarak(16)); akar.addView(status)
        val area = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        akar.addView(jarak(16)); akar.addView(area)
        setContentView(gulir(akar))
        val masalah = masalahSiapCari(m)
        if (masalah != null) {
            status.text = masalah; status.setTextColor(Color.RED)
            tombolMasalah(area, masalah) { sambungKePengirim(namaLawan, kode) }
            return
        }
        var sudahSambung = false
        var sudahTerima = false
        var gagal = false
        val mulai = System.currentTimeMillis()
        val penangan = Handler(Looper.getMainLooper())
        fun detik() = ((System.currentTimeMillis() - mulai) / 1000).toInt()
        fun tampilGagal(pesan: String) {
            if (gagal || sudahTerima || mesin !== m) return
            gagal = true
            status.text = pesan; status.setTextColor(Color.RED)
            tombolMasalah(area, pesan) { sambungKePengirim(namaLawan, kode) }
        }
        m.saatTersambung = { ip ->
            if (!sudahTerima && mesin === m) {
                sudahTerima = true
                runOnUiThread { status.text = Teks["tersambung"]; mulaiTerima(ip, kode) }
            }
        }
        m.saatPeers = { peers ->
            if (!sudahSambung && !gagal && mesin === m) {
                val i = pilihPeer(peers.map { it.deviceName ?: "" }, namaLawan, detik())
                if (i >= 0) {
                    sudahSambung = true
                    val target = peers[i]
                    runOnUiThread {
                        status.setTextColor(hijau)
                        status.text = Teks["ditemukan"].format(target.deviceName ?: namaLawan)
                    }
                    m.sambungKe(target) { pesan ->
                        sudahSambung = false
                        runOnUiThread { tampilGagal(pesan) }
                    }
                }
            }
        }
        m.dengarkan()
        m.mintaPeers()
        // discoverPeers sekali jalan dan berhenti sendiri; ulangi berkala,
        // beri batas 30 detik lalu tampilkan jalan keluar, jangan diam.
        fun putaranCari() {
            if (mesin !== m || sudahSambung || sudahTerima || gagal) return
            if (detik() >= BATAS_CARI_DETIK) { tampilGagal(Teks["tidakDitemukan"]); return }
            m.cariPerangkat { pesan -> runOnUiThread { tampilGagal(pesan) } }
            m.mintaPeers()
            penangan.postDelayed({ putaranCari() }, 5000)
        }
        putaranCari()
    }


    private fun sambungKeGrup(ssid: String, sandi: String, kode: String) {
        val m = Mesin(this); mesin = m
        val akar = kolom()
        akar.addView(kepala(Teks["terima"]) { m.putuskan(); layarBeranda() })
        val status = label(Teks["menyambungGrup"].format(ssid), 15f, false, hijau)
        akar.addView(jarak(16)); akar.addView(status)
        val area = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        akar.addView(jarak(16)); akar.addView(area)
        setContentView(gulir(akar))
        val masalah = masalahSiapCari(m)
        if (masalah != null) {
            status.text = masalah; status.setTextColor(Color.RED)
            tombolMasalah(area, masalah) { sambungKeGrup(ssid, sandi, kode) }
            return
        }
        var sudahTerima = false
        m.sambungWifiGrup(ssid, sandi,
            status = { pesan -> runOnUiThread { status.setTextColor(hijau); status.text = pesan } },
            sukses = { kandidat ->
                if (!sudahTerima && mesin === m) {
                    sudahTerima = true
                    runOnUiThread {
                        status.text = Teks["menghubungiPengirim"].format(kandidat.first(), 1, kandidat.size * 3)
                        mulaiTerima(kandidat, kode)
                    }
                }
            },
            galat = { pesan -> runOnUiThread {
                status.text = pesan; status.setTextColor(Color.RED)
                tombolMasalah(area, pesan) { sambungKeGrup(ssid, sandi, kode) }
            } })
    }

    private fun mulaiTerima(ip: String, kode: String) = mulaiTerima(listOf(ip), kode)

    private fun mulaiTerima(kandidat: List<String>, kode: String) {
        val m = mesin ?: return
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Sendly")
        val akar = kolom()
        akar.addView(kepala(Teks["menerima"]) { m.putuskan(); layarBeranda() })
        val status = label(Teks["menghubungiPengirim"].format(kandidat.first(), 1, kandidat.size * 3), 15f, false, hijau)
        akar.addView(jarak(14)); akar.addView(status)
        setContentView(gulir(akar))
        catatSesiBelum("terima", 0)
        m.terimaBerkas(kandidat, kode, folder, kabarTransfer(status, arahKirim = false))
    }

    // ---------- Kemajuan + selesai (dipakai kirim & terima) ----------
    private fun kabarTransfer(statusAwal: TextView, arahKirim: Boolean): KabarTransfer {
        var persenView: TextView? = null
        var bilah: ProgressBar? = null
        var detail: TextView? = null
        var antrean: LinearLayout? = null
        var layarSudah = false
        fun tampilkanLayarKemajuan() {
            if (layarSudah) return; layarSudah = true
            val akar = kolom()
            akar.addView(kepala(if (arahKirim) Teks["mengirim"] else Teks["menerima"]))
            persenView = label("0%", 44f, true).apply { gravity = Gravity.CENTER }
            akar.addView(jarak(18)); akar.addView(persenView)
            bilah = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; progressTintList = android.content.res.ColorStateList.valueOf(hijau)
            }
            akar.addView(jarak(10)); akar.addView(bilah)
            detail = label("", 14f, false, redup).apply { gravity = Gravity.CENTER }
            akar.addView(jarak(10)); akar.addView(detail)
            akar.addView(jarak(16))
            akar.addView(label(Teks["antrean"], 17f, true))
            antrean = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            akar.addView(antrean)
            akar.addView(jarak(20))
            akar.addView(tombol(Teks["batal"], false) { mesin?.putuskan(); layarBeranda() })
            setContentView(gulir(akar))
        }
        return object : KabarTransfer {
            override fun status(pesan: String) = runOnUiThread {
                tampilkanLayarKemajuan(); detail?.text = pesan
            }
            override fun kemajuan(namaBerkas: String, terkirimTotal: Long, totalSemua: Long, kecepatanBps: Long) =
                runOnUiThread {
                    tampilkanLayarKemajuan()
                    if (totalSemua > 0) {
                        val persen = (terkirimTotal * 100 / totalSemua).toInt()
                        persenView?.text = "$persen%"
                        bilah?.progress = persen
                        val sisa = if (kecepatanBps > 0) (totalSemua - terkirimTotal) / kecepatanBps else 0
                        detail?.text = "$namaBerkas\n${formatUkuran(terkirimTotal)} / ${formatUkuran(totalSemua)} • " +
                            "${formatUkuran(kecepatanBps)}/s • ${Teks["sisaWaktu"]} ${sisa}s"
                    } else {
                        persenView?.text = formatUkuran(terkirimTotal)
                        bilah?.isIndeterminate = true
                        detail?.text = "$namaBerkas\n${formatUkuran(kecepatanBps)}/s"
                    }
                }
            override fun berkasSelesai(nama: String, ukuran: Long, arah: String, lawan: String) = runOnUiThread {
                catatRiwayat(EntriRiwayat(nama, ukuran, arah, lawan, System.currentTimeMillis()))
                antrean?.addView(label("✓ $nama (${formatUkuran(ukuran)})", 14f, false, hijau))
            }
            override fun selesaiSemua(jumlah: Int) = runOnUiThread {
                hapusSesiBelum(if (arahKirim) "kirim" else "terima")
                mesin?.putuskan(); mesin = null
                val akar = kolom()
                akar.addView(jarak(30))
                akar.addView(label("✓", 64f, true, hijau).apply { gravity = Gravity.CENTER })
                akar.addView(label(Teks["selesai"], 26f, true).apply { gravity = Gravity.CENTER })
                akar.addView(label(
                    if (arahKirim) Teks["terkirim"].format(jumlah) else Teks["diterima"].format(jumlah),
                    16f, false, redup).apply { gravity = Gravity.CENTER })
                if (!arahKirim) akar.addView(label("Download/Sendly", 13f, false, redup).apply { gravity = Gravity.CENTER })
                akar.addView(jarak(26))
                akar.addView(tombol(Teks["selesai"], true) { terpilih.clear(); layarBeranda() })
                akar.addView(jarak(10))
                akar.addView(tombol(Teks["kirimLain"], false) { terpilih.clear(); layarPilihFile() })
                setContentView(gulir(akar))
            }
            override fun galat(pesan: String) = runOnUiThread {
                mesin?.putuskan(); mesin = null
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(pesan)
                    .setPositiveButton(Teks["cobaLagi"]) { _, _ -> layarBeranda() }
                    .setCancelable(false).show()
            }
        }
    }

    // ---------- Pengaturan ----------
    private fun layarPengaturan() {
        val akar = kolom()
        akar.addView(kepala(Teks["pengaturan"]) { layarBeranda() })
        akar.addView(jarak(14))
        akar.addView(label(Teks["tema"], 17f, true))
        val temaBaris = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("gelap" to Teks["gelap"], "terang" to Teks["terang"], "sistem" to Teks["sistem"]).forEach { (nilai, nama) ->
            temaBaris.addView(tombol(nama, Pref.tema(this) == nilai) {
                Pref.buka(this).edit().putString("tema", nilai).apply()
                terapkanTema(); layarPengaturan()
            }.apply {
                textSize = 14f; minHeight = dp(46)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        akar.addView(jarak(6)); akar.addView(temaBaris)
        akar.addView(jarak(18))
        akar.addView(label(Teks["bahasa"], 17f, true))
        val bahasaBaris = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("id" to "Bahasa Indonesia", "en" to "English").forEach { (nilai, nama) ->
            bahasaBaris.addView(tombol(nama, Pref.bahasa(this) == nilai) {
                Pref.buka(this).edit().putString("bahasa", nilai).apply()
                Teks.bahasa = nilai; layarPengaturan()
            }.apply {
                textSize = 14f; minHeight = dp(46)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        akar.addView(jarak(6)); akar.addView(bahasaBaris)
        akar.addView(jarak(18))
        akar.addView(label(Teks["namaPerangkat"], 17f, true))
        val masukanNama = EditText(this).apply {
            setText(Pref.nama(this@MainActivity)); setTextColor(teksWarna); textSize = 16f
        }
        akar.addView(masukanNama)
        akar.addView(tombol(Teks["simpan"], false) {
            Pref.buka(this).edit().putString("nama", masukanNama.text.toString().ifBlank { android.os.Build.MODEL }).apply()
            Toast.makeText(this, Teks["selesai"], Toast.LENGTH_SHORT).show()
        })
        akar.addView(jarak(18))
        akar.addView(label(Teks["folderSimpan"], 17f, true))
        akar.addView(label("Download/Sendly", 14f, false, redup))
        akar.addView(jarak(18))
        akar.addView(label(Teks["tentang"], 17f, true))
        akar.addView(label(Teks["tentangIsi"], 14f, false, redup))
        setContentView(gulir(akar))
    }
}
