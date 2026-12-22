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
    fun buatGrupSendly(siap: (String, String) -> Unit, galat: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) { buatGrup(galat); return }
        val ab = "abcdefghjkmnpqrstuvwxyz"
        val ssid = "DIRECT-" + ab.random() + ab.random() + "-Sendly"
        val sandi = (1..10).map { "abcdefghjkmnpqrstuvwxyz23456789".random() }.joinToString("")
        val penangan = android.os.Handler(Looper.getMainLooper())
        fun periksaInfo(sisa: Int) {
            if (berhenti) return
            try {
                man.requestGroupInfo(kanal) { g ->
                    val ipP2p = try {
                        java.net.NetworkInterface.getNetworkInterfaces().toList()
                            .filter { it.isUp && it.name.startsWith("p2p") }
                            .flatMap { it.inetAddresses.toList() }
                            .firstOrNull { it is java.net.Inet4Address }?.hostAddress
                    } catch (e: Exception) { null }
                    if (g != null && ipP2p != null) siap(g.networkName ?: ssid, g.passphrase ?: sandi)
                    else if (sisa > 0) penangan.postDelayed({ periksaInfo(sisa - 1) }, 600)
                    else galat(Teks["galatWifi"])
                }
            } catch (e: Exception) { galat(Teks["galatWifi"]) }
        }
        fun buat(band: Int, sisaCoba: Int) {
            if (berhenti) return
            try {
                val cfg = WifiP2pConfig.Builder().setNetworkName(ssid)
                    .setPassphrase(sandi).setGroupOperatingBand(band).build()
                man.createGroup(kanal, cfg, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() { penangan.postDelayed({ periksaInfo(8) }, 700) }
                    override fun onFailure(r: Int) {
                        if (berhenti) return
                        when {
                            band != WifiP2pConfig.GROUP_OWNER_BAND_AUTO ->
                                buat(WifiP2pConfig.GROUP_OWNER_BAND_AUTO, 2)
                            sisaCoba > 0 -> {
                                try { man.removeGroup(kanal, null) } catch (e: Exception) {}
                                penangan.postDelayed({ buat(band, sisaCoba - 1) }, 1500)
                            }
                            else -> galat(Teks["galatWifi"] + " ($r)")
                        }
                    }
                })
            } catch (e: Exception) { galat(Teks["galatWifi"]) }
        }
        try { man.removeGroup(kanal, null) } catch (e: Exception) {}
        penangan.postDelayed({ buat(WifiP2pConfig.GROUP_OWNER_BAND_2GHZ, 1) }, 600)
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
    // Kandidat alamat pengirim dari gateway jaringan grup yang benar-benar
    // tersambung (DHCP/rute), bukan asumsi buta 192.168.49.1 saja.
    private fun intKeIp(v: Int): String =
        "${v and 0xff}.${(v shr 8) and 0xff}.${(v shr 16) and 0xff}.${(v shr 24) and 0xff}"

    // Android 8-9: wifi grup tanpa internet sering kalah rute dari data
    // seluler; ikat proses ke jaringan wifi supaya soket tidak nyasar.
    private fun ikatJaringanWifi(): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            val jaringan = cm.allNetworks.firstOrNull { n ->
                @Suppress("DEPRECATION") val info = cm.getNetworkInfo(n)
                info != null && info.type == ConnectivityManager.TYPE_WIFI && info.isConnected
            }
            if (jaringan != null && Build.VERSION.SDK_INT >= 23) cm.bindProcessToNetwork(jaringan) else false
        } catch (e: Exception) { false }
    }

    fun sambungWifiGrup(ssid: String, sandi: String, status: (String) -> Unit,
                        sukses: (List<String>) -> Unit, galat: (String) -> Unit) {
        status(Teks["menyambungGrup"].format(ssid))
        if (Build.VERSION.SDK_INT >= 29) {
            sambungP2pDulu(ssid, sandi, status, sukses, galat)
        } else {
            sambungWifiLama(ssid, sandi, status, sukses, galat)
        }
    }

    @SuppressLint("MissingPermission")
    private fun sambungP2pDulu(ssid: String, sandi: String, status: (String) -> Unit,
                               sukses: (List<String>) -> Unit, galat: (String) -> Unit) {
        val penangan = android.os.Handler(Looper.getMainLooper())
        var selesai = false
        fun cadangan() {
            if (selesai || berhenti) return
            try { man.cancelConnect(kanal, null); man.removeGroup(kanal, null) } catch (e: Exception) {}
            penangan.postDelayed({ if (!selesai && !berhenti) sambungWifiBiasa(ssid, sandi, status, sukses, galat) }, 1500)
        }
        try {
            val cfg = WifiP2pConfig.Builder().setNetworkName(ssid).setPassphrase(sandi).build()
            try { man.cancelConnect(kanal, null); man.removeGroup(kanal, null) } catch (e: Exception) {}
            penangan.postDelayed({
                if (berhenti) return@postDelayed
                man.connect(kanal, cfg, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {}
                    override fun onFailure(r: Int) { cadangan() }
                })
                val mulai = System.currentTimeMillis()
                fun uji() {
                    if (selesai || berhenti) return
                    thread {
                        val sampai = try {
                            Socket().use { it.connect(InetSocketAddress("192.168.49.1", 8988), 1500); true }
                        } catch (e: Exception) { false }
                        penangan.post {
                            when {
                                sampai && !selesai -> { selesai = true; sukses(listOf("192.168.49.1")) }
                                System.currentTimeMillis() - mulai > 16000 -> cadangan()
                                else -> penangan.postDelayed({ uji() }, 900)
                            }
                        }
                    }
                }
                penangan.postDelayed({ uji() }, 1500)
            }, 500)
        } catch (e: Exception) { cadangan() }
    }

    private fun sambungWifiBiasa(ssid: String, sandi: String, status: (String) -> Unit,
                                 sukses: (List<String>) -> Unit, galat: (String) -> Unit) {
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
                        val kandidat = mutableListOf<String>()
                        try {
                            cm.getLinkProperties(jaringan)?.routes?.forEach { r ->
                                r.gateway?.hostAddress?.let { if (it != "0.0.0.0") kandidat.add(it) }
                            }
                        } catch (e: Exception) {}
                        kandidat.add("192.168.49.1")
                        sukses(kandidat.distinct())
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
    }

    // Penerima Android 8-9: pola SHAREthem (Apache-2.0) — WifiConfiguration,
    // gateway dari DHCP, ikat proses ke wifi grup.
    private fun sambungWifiLama(ssid: String, sandi: String, status: (String) -> Unit,
                                sukses: (List<String>) -> Unit, galat: (String) -> Unit) {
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
                        val info = wm.connectionInfo
                        val kini = info?.ssid?.trim('"')
                        // SSID cocok saja belum cukup: tunggu DHCP memberi IP,
                        // lalu ikat proses ke wifi grup (bukan data seluler).
                        if (kini == ssid && info != null && info.ipAddress != 0) {
                            ikatJaringanWifi()
                            @Suppress("DEPRECATION") val dhcp = wm.dhcpInfo
                            val kandidat = mutableListOf<String>()
                            if (dhcp != null) {
                                if (dhcp.gateway != 0) kandidat.add(intKeIp(dhcp.gateway))
                                if (dhcp.serverAddress != 0) kandidat.add(intKeIp(dhcp.serverAddress))
                            }
                            kandidat.add("192.168.49.1")
                            status(Teks["wifiTersambung"].format(intKeIp(info.ipAddress),
                                kandidat.first()))
                            sukses(kandidat.distinct()); return@thread
                        }
                        Thread.sleep(500)
                    }
                    if (!berhenti) galat(Teks["tidakDitemukan"])
                } catch (e: Exception) { if (!berhenti) galat(Teks["galatGrup"] + " (${e.message})") }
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
    fun layaniPengiriman(berkas: List<BerkasKirim>, kode: String, kabar: KabarTransfer,
                         kabarAwal: (String) -> Unit = {}) {
        thread {
            try {
                val server = ServerSocket(8988)
                soketServer = server
                server.soTimeout = 180000
                kabarAwal(Teks["menunggu"])
                // Terima koneksi berulang: koneksi nyasar/kode salah tidak
                // mematikan server, penerima yang benar masih bisa masuk.
                var soket: Socket? = null
                var bagian: List<String> = emptyList()
                var keluarAwal: BufferedOutputStream? = null
                while (soket == null && !berhenti) {
                    val calon = server.accept()
                    kabarAwal(Teks["penerimaMenghubungi"].format(
                        calon.inetAddress?.hostAddress ?: "?"))
                    try {
                        calon.soTimeout = 10000
                        val masukCalon = BufferedReader(InputStreamReader(calon.getInputStream()))
                        val keluarCalon = BufferedOutputStream(calon.getOutputStream())
                        val salam = masukCalon.readLine() ?: throw IOException("putus")
                        val b = salam.split(" ", limit = 3)
                        if (b.size < 2 || (b[0] != "SENDLY1" && b[0] != "SENDLY2") || b[1] != kode) {
                            keluarCalon.write("SALAH\n".toByteArray()); keluarCalon.flush()
                            kabarAwal(Teks["galatKode"] + " " + Teks["menunggu"])
                            calon.close(); continue
                        }
                        soket = calon; bagian = b; keluarAwal = keluarCalon
                    } catch (e: Exception) {
                        try { calon.close() } catch (e2: Exception) {}
                        if (!berhenti) kabarAwal(Teks["menunggu"])
                    }
                }
                val soketAktif = soket ?: return@thread
                soketAktif.soTimeout = 30000
                soketKlien = soketAktif
                val keluar = keluarAwal!!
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
                    val jawab = bacaBaris(soketAktif.getInputStream()) ?: throw IOException("putus")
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
    fun terimaBerkas(ipPemilik: String, kode: String, folder: File, kabar: KabarTransfer) =
        terimaBerkas(listOf(ipPemilik), kode, folder, kabar)

    fun terimaBerkas(kandidatIp: List<String>, kode: String, folder: File, kabar: KabarTransfer) {
        thread {
            val kandidat = kandidatIp.distinct().ifEmpty { listOf("192.168.49.1") }
            var percobaan = 0
            val maksPercobaan = kandidat.size * 3
            var tahap = "menghubungi pengirim"
            var galatTerakhir = ""
            while (percobaan < maksPercobaan && !berhenti) {
                val ipPemilik = kandidat[percobaan % kandidat.size]
                try {
                    tahap = "menghubungi pengirim"
                    kabar.status(Teks["menghubungiPengirim"].format(ipPemilik, percobaan + 1, maksPercobaan))
                    val soket = Socket()
                    soket.connect(InetSocketAddress(ipPemilik, 8988), 10000)
                    soket.soTimeout = 10000
                    soketKlien = soket
                    tahap = "jabat tangan"
                    kabar.status(Teks["jabatTangan"].format(ipPemilik))
                    val keluar = BufferedWriter(OutputStreamWriter(soket.getOutputStream()))
                    val masukMentah = BufferedInputStream(soket.getInputStream())
                    keluar.write("SENDLY2 $kode $namaSaya\n"); keluar.flush()
                    val jawab = bacaBaris(masukMentah) ?: throw IOException("putus")
                    if (jawab == "SALAH") { kabar.galat(Teks["galatKode"]); return@thread }
                    if (jawab != "OK") throw IOException(jawab)
                    soket.soTimeout = 30000
                    tahap = "menerima data"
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
                    galatTerakhir = "$ipPemilik: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
                    percobaan++
                    if (percobaan >= maksPercobaan || berhenti) {
                        if (!berhenti) kabar.galat(Teks["galatSambung"] + "\n" +
                            Teks["diagnostik"].format(tahap, kandidat.joinToString(", "), galatTerakhir))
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
