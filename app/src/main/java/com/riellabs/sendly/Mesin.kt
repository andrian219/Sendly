package com.riellabs.sendly

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Looper
import java.io.*
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

private data class RencanaTerima(val nama: String, val ukuran: Long, val sebagian: File, val offset: Long)

data class BerkasKirim(val nama: String, val ukuran: Long, val uri: Uri? = null, val jalur: String? = null)

interface KabarTransfer {
    fun status(pesan: String)
    fun kemajuan(namaBerkas: String, terkirimTotal: Long, totalSemua: Long, kecepatanBps: Long)
    fun berkasSelesai(nama: String, ukuran: Long, arah: String, lawan: String)
    fun selesaiSemua(jumlah: Int)
    fun galat(pesan: String)
}

// Mesin Wi-Fi Direct + soket TCP. Pengirim jadi group owner (192.168.49.1),
// penerima menyambung dan membuktikan kode 6 angka sebelum data mengalir.
class Mesin(private val ctx: Context) {
    private val man = ctx.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private val kanal = man.initialize(ctx, Looper.getMainLooper(), null)
    private var penerimaSiaran: BroadcastReceiver? = null
    @Volatile var berhenti = false
    private var soketServer: ServerSocket? = null
    private var soketKlien: Socket? = null
    private var serverWeb: ServerWeb? = null
    private var panggilanJaringan: ConnectivityManager.NetworkCallback? = null
    private var idJaringanLama = -1

    var namaSaya: String = Pref.nama(ctx)
    var saatPeers: ((List<WifiP2pDevice>) -> Unit)? = null
    var saatTersambung: ((String) -> Unit)? = null  // alamat IP group owner
    var saatGalat: ((String) -> Unit)? = null

    fun wifiMenyala(): Boolean {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        return wm.isWifiEnabled
    }

    @SuppressLint("MissingPermission")
    fun namaPerangkatSaya(cb: (String) -> Unit) {
        try {
            man.requestDeviceInfo(kanal) { d -> cb(d?.deviceName ?: namaSaya) }
        } catch (e: Exception) { cb(namaSaya) }
    }

    fun dengarkan() {
        berhentiDengar()
        val saring = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        penerimaSiaran = object : BroadcastReceiver() {
            @SuppressLint("MissingPermission")
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION ->
                        try { man.requestPeers(kanal) { p -> saatPeers?.invoke(p.deviceList.toList()) } } catch (e: Exception) {}
                    WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION ->
                        try {
                            man.requestConnectionInfo(kanal) { info ->
                                if (info != null && info.groupFormed) {
                                    val ip = info.groupOwnerAddress?.hostAddress ?: "192.168.49.1"
                                    saatTersambung?.invoke(ip)
                                }
                            }
                        } catch (e: Exception) {}
                }
            }
        }
        ctx.registerReceiver(penerimaSiaran, saring)
    }

    fun berhentiDengar() {
        penerimaSiaran?.let { try { ctx.unregisterReceiver(it) } catch (e: Exception) {} }
        penerimaSiaran = null
    }

    @SuppressLint("MissingPermission")
    fun buatGrup(galat: (String) -> Unit) {
        try {
            man.createGroup(kanal, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {}
                override fun onFailure(r: Int) {
                    // Grup lama mungkin masih ada: hapus lalu coba sekali lagi.
                    man.removeGroup(kanal, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() = buatGrupSekali(galat)
                        override fun onFailure(r2: Int) = buatGrupSekali(galat)
                    })
                }
            })
        } catch (e: Exception) { galat(Teks["galatWifi"]) }
    }

    @SuppressLint("MissingPermission")
    private fun buatGrupSekali(galat: (String) -> Unit) {
        try {
            man.createGroup(kanal, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {}
                override fun onFailure(r: Int) { if (!berhenti) galat(Teks["galatWifi"]) }
            })
        } catch (e: Exception) { galat(Teks["galatWifi"]) }
    }

    @SuppressLint("MissingPermission")
    fun cariPerangkat(galat: (String) -> Unit) {
        try {
            man.discoverPeers(kanal, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {}
                override fun onFailure(r: Int) {
                    // BUSY (2) = pencarian sebelumnya masih jalan, bukan galat.
                    if (!berhenti && r != WifiP2pManager.BUSY) galat(Teks["galatCari"] + " ($r)")
                }
            })
        } catch (e: Exception) { galat(Teks["galatCari"]) }
    }

    // Minta daftar peer yang sudah diketahui sekarang juga, jangan menunggu
    // siaran PEERS_CHANGED yang di sebagian HP tidak pernah datang.
    @SuppressLint("MissingPermission")
    fun mintaPeers() {
        try { man.requestPeers(kanal) { p -> saatPeers?.invoke(p.deviceList.toList()) } }
        catch (e: Exception) { /* daftar kosong; pencarian berkala menyusul */ }
    }

    @SuppressLint("MissingPermission")
    fun sambungKe(perangkat: WifiP2pDevice, galat: (String) -> Unit) {
        val cfg = WifiP2pConfig().apply {
            deviceAddress = perangkat.deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0
        }
        try {
            man.connect(kanal, cfg, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {}
                override fun onFailure(r: Int) { if (!berhenti) galat(Teks["galatSambung"] + " ($r)") }
            })
        } catch (e: Exception) { galat(Teks["galatSambung"]) }
    }

    // Info grup untuk penerima tanpa aplikasi: nama wifi + kata sandi grup.
    @SuppressLint("MissingPermission")
    fun infoGrup(cb: (String, String) -> Unit) {
        try {
            man.requestGroupInfo(kanal) { g ->
                if (g != null) cb(g.networkName ?: "", g.passphrase ?: "")
            }
        } catch (e: Exception) { /* grup belum terbentuk */ }
    }


    // Pola owo-drop/SHAREthem: penerima menyambung LANGSUNG ke grup Wi-Fi
    // Direct pengirim memakai SSID + kata sandi dari QR, tanpa discoverPeers
    // dan tanpa pencocokan nama peer (yang macet di uji Android 8 Riel).
    // Android 10+: WifiNetworkSpecifier. Android 8-9: WifiConfiguration.
    fun sambungWifiGrup(ssid: String, sandi: String, status: (String) -> Unit,
                        sukses: () -> Unit, galat: (String) -> Unit) {
        status(Teks["menyambungGrup"].format(ssid))
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val penentu = WifiNetworkSpecifier.Builder()
                    .setSsid(ssid).setWpa2Passphrase(sandi).build()
                val minta = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(penentu).build()
                val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                var selesai = false
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(jaringan: Network) {
                        if (selesai || berhenti) return
                        selesai = true
                        try { cm.bindProcessToNetwork(jaringan) } catch (e: Exception) {}
                        sukses()
                    }
                    override fun onUnavailable() {
                        if (selesai || berhenti) return
                        selesai = true
                        galat(Teks["galatGrup"])
                    }
                }
                panggilanJaringan = cb
                cm.requestNetwork(minta, cb, 30000)
            } catch (e: Exception) { galat(Teks["galatGrup"] + " (${e.message})") }
        } else {
            thread {
                try {
                    @Suppress("DEPRECATION")
                    val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    @Suppress("DEPRECATION")
                    wm.configuredNetworks?.filter { it.SSID == "\"$ssid\"" }
                        ?.forEach { @Suppress("DEPRECATION") wm.removeNetwork(it.networkId) }
                    val cfg = WifiConfiguration().apply {
                        SSID = "\"$ssid\""
                        preSharedKey = "\"$sandi\""
                    }
                    @Suppress("DEPRECATION") val id = wm.addNetwork(cfg)
                    if (id < 0) { galat(Teks["galatGrup"]); return@thread }
                    idJaringanLama = id
                    @Suppress("DEPRECATION") wm.disconnect()
                    @Suppress("DEPRECATION") wm.enableNetwork(id, true)
                    @Suppress("DEPRECATION") wm.reconnect()
                    val batas = System.currentTimeMillis() + 30000
                    while (System.currentTimeMillis() < batas && !berhenti) {
                        @Suppress("DEPRECATION")
                        val kini = wm.connectionInfo?.ssid?.trim('"')
                        if (kini == ssid) { sukses(); return@thread }
                        Thread.sleep(500)
                    }
                    if (!berhenti) galat(Teks["tidakDitemukan"])
                } catch (e: Exception) { if (!berhenti) galat(Teks["galatGrup"] + " (${e.message})") }
            }
        }
    }

    fun mulaiWeb(berkas: List<BerkasKirim>, token: String) {
        serverWeb?.berhenti()
        serverWeb = ServerWeb(ctx, berkas, token).also { it.mulai() }
    }

    fun putuskan() {
        berhenti = true
        serverWeb?.berhenti(); serverWeb = null
        try { soketServer?.close() } catch (e: Exception) {}
        try { soketKlien?.close() } catch (e: Exception) {}
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            panggilanJaringan?.let { cm.unregisterNetworkCallback(it) }
            if (Build.VERSION.SDK_INT >= 23) cm.bindProcessToNetwork(null)
        } catch (e: Exception) {}
        panggilanJaringan = null
        if (idJaringanLama >= 0) {
            try {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                @Suppress("DEPRECATION") wm.removeNetwork(idJaringanLama)
            } catch (e: Exception) {}
            idJaringanLama = -1
        }
        try { man.removeGroup(kanal, null) } catch (e: Exception) {}
        try { man.cancelConnect(kanal, null) } catch (e: Exception) {}
        berhentiDengar()
    }

    // ---- Pengirim: tunggu penerima, periksa kode, kirim berkas ----
    fun layaniPengiriman(berkas: List<BerkasKirim>, kode: String, kabar: KabarTransfer) {
        thread {
            try {
                val server = ServerSocket(8988)
                soketServer = server
                server.soTimeout = 180000
                val soket = server.accept()
                soketKlien = soket
                val masuk = BufferedReader(InputStreamReader(soket.getInputStream()))
                val keluar = BufferedOutputStream(soket.getOutputStream())
                val salam = masuk.readLine() ?: throw IOException("putus")
                val bagian = salam.split(" ", limit = 3)
                if (bagian.size < 2 || (bagian[0] != "SENDLY1" && bagian[0] != "SENDLY2") || bagian[1] != kode) {
                    keluar.write("SALAH\n".toByteArray()); keluar.flush()
                    kabar.galat(Teks["galatKode"]); return@thread
                }
                val lawan = if (bagian.size > 2) bagian[2] else "Sendly"
                keluar.write("OK\n".toByteArray()); keluar.flush()
                kabar.status(Teks["tersambung"])
                val total = berkas.sumOf { it.ukuran }
                var terkirim = 0L
                val mulai = System.currentTimeMillis()
                // Protokol 2: manifes dulu, penerima membalas offset lanjut per
                // berkas (byte yang sudah ia punya dari sesi putus), pengirim
                // melompati byte itu. Protokol 1 (1.00) tetap dilayani apa adanya.
                var offset = List(berkas.size) { 0L }
                keluar.write("JUMLAH ${berkas.size}\n".toByteArray())
                if (bagian[0] == "SENDLY2") {
                    for (b in berkas) keluar.write("FILE ${b.ukuran} ${b.nama}\n".toByteArray())
                    keluar.flush()
                    val jawab = bacaBaris(soket.getInputStream()) ?: throw IOException("putus")
                    if (jawab.startsWith("LANJUT ")) {
                        val daftar = jawab.removePrefix("LANJUT ").split(",").map { it.toLongOrNull() ?: 0L }
                        offset = berkas.mapIndexed { i, b ->
                            (daftar.getOrElse(i) { 0L }).coerceIn(0L, b.ukuran)
                        }
                        terkirim = offset.sum()
                    }
                }
                val buf = ByteArray(65536)
                for ((i, b) in berkas.withIndex()) {
                    if (berhenti) throw IOException("batal")
                    if (bagian[0] == "SENDLY1") keluar.write("FILE ${b.ukuran} ${b.nama}\n".toByteArray())
                    else keluar.write("DATA $i ${offset[i]}\n".toByteArray())
                    val sumber: InputStream = when {
                        b.uri != null -> ctx.contentResolver.openInputStream(b.uri) ?: throw IOException(b.nama)
                        b.jalur != null -> FileInputStream(b.jalur)
                        else -> throw IOException(b.nama)
                    }
                    sumber.use { ins ->
                        var lewati = offset[i]
                        while (lewati > 0) { val n = ins.skip(lewati); if (n <= 0) break; lewati -= n }
                        while (true) {
                            val n = ins.read(buf); if (n < 0) break
                            keluar.write(buf, 0, n); terkirim += n
                            val detik = (System.currentTimeMillis() - mulai) / 1000.0
                            kabar.kemajuan(b.nama, terkirim, total, if (detik > 0) (terkirim / detik).toLong() else 0)
                        }
                    }
                    keluar.flush()
                    kabar.berkasSelesai(b.nama, b.ukuran, "kirim", lawan)
                }
                keluar.write("SELESAI\n".toByteArray()); keluar.flush()
                kabar.selesaiSemua(berkas.size)
            } catch (e: Exception) {
                if (!berhenti) kabar.galat(Teks["galatSambung"] + " (${e.message})")
            }
        }
    }

    // ---- Penerima: sambung ke group owner, kirim kode, terima berkas ----
    // Berkas ditulis ke <nama>.part + <nama>.part.meta (ukuran asli). Bila
    // putus, .part tertinggal; sambung ulang mengirim offset .part sebagai
    // LANJUT dan pengirim melanjutkan dari byte terakhir, bukan dari nol.
    fun terimaBerkas(ipPemilik: String, kode: String, folder: File, kabar: KabarTransfer) {
        thread {
            var percobaan = 0
            while (percobaan < 20 && !berhenti) {
                try {
                    val soket = Socket()
                    soket.connect(InetSocketAddress(ipPemilik, 8988), 3000)
                    soketKlien = soket
                    val keluar = BufferedWriter(OutputStreamWriter(soket.getOutputStream()))
                    val masukMentah = BufferedInputStream(soket.getInputStream())
                    keluar.write("SENDLY2 $kode $namaSaya\n"); keluar.flush()
                    val jawab = bacaBaris(masukMentah) ?: throw IOException("putus")
                    if (jawab == "SALAH") { kabar.galat(Teks["galatKode"]); return@thread }
                    if (jawab != "OK") throw IOException(jawab)
                    kabar.status(Teks["tersambung"])
                    val barisJumlah = bacaBaris(masukMentah) ?: throw IOException("putus")
                    val jumlah = barisJumlah.removePrefix("JUMLAH ").trim().toInt()
                    folder.mkdirs()
                    val rencana = mutableListOf<RencanaTerima>()
                    for (i in 0 until jumlah) {
                        val header = bacaBaris(masukMentah) ?: throw IOException("putus")
                        if (!header.startsWith("FILE ")) throw IOException(header)
                        val sisa = header.removePrefix("FILE ")
                        val sp = sisa.indexOf(' ')
                        val ukuran = sisa.substring(0, sp).toLong()
                        val nama = sisa.substring(sp + 1).replace("/", "_")
                        val sebagian = File(folder, "$nama.part")
                        val meta = File(folder, "$nama.part.meta")
                        val cocok = sebagian.exists() && meta.exists() &&
                            meta.readText().trim().toLongOrNull() == ukuran &&
                            sebagian.length() in 0..ukuran
                        if (!cocok) { sebagian.delete(); meta.writeText(ukuran.toString()) }
                        rencana.add(RencanaTerima(nama, ukuran, sebagian, if (cocok) sebagian.length() else 0L))
                    }
                    keluar.write("LANJUT " + rencana.joinToString(",") { it.offset.toString() } + "\n")
                    keluar.flush()
                    val total = rencana.sumOf { it.ukuran }
                    var diterimaTotal = rencana.sumOf { it.offset }
                    val mulai = System.currentTimeMillis()
                    for ((i, r) in rencana.withIndex()) {
                        if (berhenti) throw IOException("batal")
                        val header = bacaBaris(masukMentah) ?: throw IOException("putus")
                        if (!header.startsWith("DATA $i ")) throw IOException(header)
                        FileOutputStream(r.sebagian, true).use { fos ->
                            var sisaByte = r.ukuran - r.offset
                            val buf = ByteArray(65536)
                            while (sisaByte > 0) {
                                val n = masukMentah.read(buf, 0, minOf(buf.size.toLong(), sisaByte).toInt())
                                if (n < 0) throw IOException("putus di tengah")
                                fos.write(buf, 0, n); sisaByte -= n; diterimaTotal += n
                                val detik = (System.currentTimeMillis() - mulai) / 1000.0
                                kabar.kemajuan(r.nama, diterimaTotal, total,
                                    if (detik > 0) (diterimaTotal / detik).toLong() else 0)
                            }
                            fos.flush()
                        }
                        var tujuan = File(folder, r.nama)
                        var k = 1
                        while (tujuan.exists()) {
                            tujuan = File(folder, "${r.nama.substringBeforeLast('.')} ($k).${r.nama.substringAfterLast('.', "")}")
                            k++
                        }
                        if (!r.sebagian.renameTo(tujuan)) {
                            r.sebagian.copyTo(tujuan, overwrite = true); r.sebagian.delete()
                        }
                        File(folder, "${r.nama}.part.meta").delete()
                        kabar.berkasSelesai(r.nama, r.ukuran, "terima", ipPemilik)
                    }
                    kabar.selesaiSemua(jumlah)
                    return@thread
                } catch (e: Exception) {
                    percobaan++
                    if (percobaan >= 20 || berhenti) {
                        if (!berhenti) kabar.galat(Teks["galatSambung"] + " (${e.message})")
                        return@thread
                    }
                    Thread.sleep(1000)
                }
            }
        }
    }

    private fun bacaBaris(ins: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = ins.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
    }
}
