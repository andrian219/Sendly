package com.riellabs.sendly

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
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
                override fun onFailure(r: Int) { if (!berhenti) galat(Teks["galatWifi"]) }
            })
        } catch (e: Exception) { galat(Teks["galatWifi"]) }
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
                override fun onFailure(r: Int) { if (!berhenti) galat(Teks["galatSambung"]) }
            })
        } catch (e: Exception) { galat(Teks["galatSambung"]) }
    }

    fun putuskan() {
        berhenti = true
        try { soketServer?.close() } catch (e: Exception) {}
        try { soketKlien?.close() } catch (e: Exception) {}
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
                if (bagian.size < 2 || bagian[0] != "SENDLY1" || bagian[1] != kode) {
                    keluar.write("SALAH\n".toByteArray()); keluar.flush()
                    kabar.galat(Teks["galatKode"]); return@thread
                }
                val lawan = if (bagian.size > 2) bagian[2] else "Sendly"
                keluar.write("OK\n".toByteArray()); keluar.flush()
                kabar.status(Teks["tersambung"])
                val total = berkas.sumOf { it.ukuran }
                var terkirim = 0L
                val mulai = System.currentTimeMillis()
                keluar.write("JUMLAH ${berkas.size}\n".toByteArray())
                val buf = ByteArray(65536)
                for (b in berkas) {
                    if (berhenti) throw IOException("batal")
                    keluar.write("FILE ${b.ukuran} ${b.nama}\n".toByteArray())
                    val sumber: InputStream = when {
                        b.uri != null -> ctx.contentResolver.openInputStream(b.uri) ?: throw IOException(b.nama)
                        b.jalur != null -> FileInputStream(b.jalur)
                        else -> throw IOException(b.nama)
                    }
                    sumber.use { ins ->
                        while (true) {
                            val n = ins.read(buf); if (n < 0) break
                            keluar.write(buf, 0, n); terkirim += n
                            val detik = (System.currentTimeMillis() - mulai) / 1000.0
                            kabar.kemajuan(b.nama, terkirim, total, if (detik > 0) (terkirim / detik).toLong() else 0)
                        }
                    }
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
                    keluar.write("SENDLY1 $kode $namaSaya\n"); keluar.flush()
                    val jawab = bacaBaris(masukMentah) ?: throw IOException("putus")
                    if (jawab == "SALAH") { kabar.galat(Teks["galatKode"]); return@thread }
                    if (jawab != "OK") throw IOException(jawab)
                    kabar.status(Teks["tersambung"])
                    val barisJumlah = bacaBaris(masukMentah) ?: throw IOException("putus")
                    val jumlah = barisJumlah.removePrefix("JUMLAH ").trim().toInt()
                    // total belum diketahui sampai semua header dibaca; kemajuan per berkas
                    var diterimaTotal = 0L
                    val mulai = System.currentTimeMillis()
                    for (i in 0 until jumlah) {
                        if (berhenti) throw IOException("batal")
                        val header = bacaBaris(masukMentah) ?: throw IOException("putus")
                        if (!header.startsWith("FILE ")) throw IOException(header)
                        val sisa = header.removePrefix("FILE ")
                        val sp = sisa.indexOf(' ')
                        val ukuran = sisa.substring(0, sp).toLong()
                        var nama = sisa.substring(sp + 1).replace("/", "_")
                        var tujuan = File(folder, nama)
                        var k = 1
                        while (tujuan.exists()) { tujuan = File(folder, "${nama.substringBeforeLast('.')} ($k).${nama.substringAfterLast('.', "")}"); k++ }
                        folder.mkdirs()
                        FileOutputStream(tujuan).use { fos ->
                            var sisaByte = ukuran
                            val buf = ByteArray(65536)
                            while (sisaByte > 0) {
                                val n = masukMentah.read(buf, 0, minOf(buf.size.toLong(), sisaByte).toInt())
                                if (n < 0) throw IOException("putus di tengah")
                                fos.write(buf, 0, n); sisaByte -= n; diterimaTotal += n
                                val detik = (System.currentTimeMillis() - mulai) / 1000.0
                                kabar.kemajuan(nama, diterimaTotal, -1, if (detik > 0) (diterimaTotal / detik).toLong() else 0)
                            }
                        }
                        kabar.berkasSelesai(nama, ukuran, "terima", ipPemilik)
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
