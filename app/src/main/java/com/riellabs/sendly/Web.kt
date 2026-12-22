package com.riellabs.sendly

import android.content.Context
import java.io.*
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

// Terima tanpa aplikasi: server HTTP kecil di HP pengirim, hanya hidup
// selama sesi kirim aktif. Penerima menyambung ke grup Wi-Fi Direct sebagai
// klien wifi biasa (QR wifi), lalu membuka URL berisi token sesi di peramban.
class ServerWeb(private val ctx: Context, private val berkas: List<BerkasKirim>, private val token: String) {
    @Volatile private var jalan = false
    private var server: ServerSocket? = null

    fun mulai() {
        if (jalan) return
        jalan = true
        thread {
            try {
                val s = ServerSocket(8989)
                server = s
                while (jalan) {
                    val klien = try { s.accept() } catch (e: Exception) { break }
                    thread { layani(klien) }
                }
            } catch (e: Exception) { /* port sibuk: sesi aplikasi tetap jalan */ }
        }
    }

    fun berhenti() {
        jalan = false
        try { server?.close() } catch (e: Exception) {}
        server = null
    }

    private fun layani(soket: Socket) {
        try {
            soket.soTimeout = 30000
            val masuk = BufferedReader(InputStreamReader(soket.getInputStream()))
            val baris = masuk.readLine() ?: return
            var rentang: String? = null
            while (true) {
                val h = masuk.readLine() ?: break
                if (h.isEmpty()) break
                if (h.lowercase().startsWith("range:")) rentang = h.substring(6).trim()
            }
            val jalur = baris.split(" ").getOrNull(1) ?: "/"
            val keluar = BufferedOutputStream(soket.getOutputStream())
            val awalan = "/s/$token"
            when {
                jalur == awalan || jalur == "$awalan/" -> kirimHtml(keluar)
                jalur.startsWith("$awalan/f/") -> {
                    val i = jalur.removePrefix("$awalan/f/").substringBefore("?").toIntOrNull()
                    if (i == null || i !in berkas.indices) kirim404(keluar)
                    else kirimBerkas(keluar, berkas[i], rentang)
                }
                else -> kirim404(keluar)
            }
            keluar.flush()
        } catch (e: Exception) { /* klien putus */ } finally {
            try { soket.close() } catch (e: Exception) {}
        }
    }

    private fun kepala(keluar: OutputStream, kode: String, jenis: String, panjang: Long, tambahan: String = "") {
        keluar.write(("HTTP/1.1 $kode\r\nContent-Type: $jenis\r\nContent-Length: $panjang\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n$tambahan\r\n").toByteArray())
    }

    private fun kirim404(keluar: OutputStream) {
        val isi = "Tidak ditemukan. Sesi Sendly mungkin sudah ditutup.".toByteArray()
        kepala(keluar, "404 Not Found", "text/plain; charset=utf-8", isi.size.toLong())
        keluar.write(isi)
    }

    private fun kirimHtml(keluar: OutputStream) {
        val baris = berkas.mapIndexed { i, b ->
            """<li><div><b>${aman(b.nama)}</b><br><small>${formatUkuran(b.ukuran)}</small></div>
               <a href="/s/$token/f/$i" download>Unduh</a></li>"""
        }.joinToString("\n")
        val html = """<!DOCTYPE html><html lang="id"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Sendly</title><style>
body{font-family:sans-serif;background:#0B1410;color:#fff;margin:0;padding:24px}
h1{font-size:28px;margin:0} .logo{display:inline-block;background:#1DB954;color:#fff;
border-radius:12px;padding:6px 12px;font-weight:bold;margin-right:8px}
p{color:#9DB3A8} ul{list-style:none;padding:0}
li{display:flex;justify-content:space-between;align-items:center;gap:12px;
background:#15211A;border-radius:16px;padding:16px;margin:10px 0;word-break:break-all}
small{color:#9DB3A8} a{background:#1DB954;color:#fff;text-decoration:none;
padding:12px 20px;border-radius:12px;font-weight:bold;white-space:nowrap}
</style></head><body>
<h1><span class="logo">➤</span>Sendly</h1>
<p>File dari HP pengirim. Ketuk Unduh, file tersimpan di folder Unduhan HP ini.
Halaman ini hanya hidup selama sesi kirim aktif.</p>
<ul>$baris</ul></body></html>"""
        val isi = html.toByteArray(Charsets.UTF_8)
        kepala(keluar, "200 OK", "text/html; charset=utf-8", isi.size.toLong())
        keluar.write(isi)
    }

    private fun kirimBerkas(keluar: OutputStream, b: BerkasKirim, rentang: String?) {
        val sumber: InputStream = when {
            b.uri != null -> ctx.contentResolver.openInputStream(b.uri) ?: return kirim404(keluar)
            b.jalur != null -> FileInputStream(b.jalur)
            else -> return kirim404(keluar)
        }
        // Dukung Range supaya unduhan peramban yang putus bisa dilanjutkan.
        var mulai = 0L
        if (rentang != null && rentang.startsWith("bytes=")) {
            mulai = rentang.removePrefix("bytes=").substringBefore("-").toLongOrNull() ?: 0L
            if (mulai < 0 || mulai >= b.ukuran) mulai = 0L
        }
        val namaAman = b.nama.replace("\"", "_")
        val tambahan = "Content-Disposition: attachment; filename=\"$namaAman\"\r\n" +
            "Accept-Ranges: bytes\r\n" +
            if (mulai > 0) "Content-Range: bytes $mulai-${b.ukuran - 1}/${b.ukuran}\r\n" else ""
        kepala(keluar, if (mulai > 0) "206 Partial Content" else "200 OK",
            "application/octet-stream", b.ukuran - mulai, tambahan)
        sumber.use { ins ->
            var lewati = mulai
            while (lewati > 0) { val n = ins.skip(lewati); if (n <= 0) break; lewati -= n }
            val buf = ByteArray(65536)
            while (true) {
                val n = ins.read(buf); if (n < 0) break
                keluar.write(buf, 0, n)
            }
        }
    }

    private fun aman(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
