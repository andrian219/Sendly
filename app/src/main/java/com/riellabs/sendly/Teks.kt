package com.riellabs.sendly

import android.content.Context
import android.content.SharedPreferences

// Teks dua bahasa: Indonesia bawaan, Inggris pilihan (pengaturan).
object Teks {
    var bahasa: String = "id"
    private val id = mapOf(
        "slogan" to "Kirim file tanpa internet, tanpa iklan.",
        "kirim" to "Kirim", "terima" to "Terima",
        "kirimSub" to "Pilih file, tampilkan QR", "terimaSub" to "Pindai QR pengirim",
        "riwayat" to "Riwayat", "pengaturan" to "Pengaturan",
        "terakhir" to "Terakhir", "belumAda" to "Belum ada kiriman.",
        "pilihFile" to "Pilih file", "dipilih" to "dipilih",
        "tabFile" to "File", "tabFoto" to "Foto", "tabVideo" to "Video", "tabAplikasi" to "Aplikasi",
        "kirimN" to "Kirim %d file", "tambahFile" to "Tambah dari penyimpanan",
        "qrKirim" to "QR kirim", "tunjukkan" to "Tunjukkan kode ini ke penerima",
        "menunggu" to "Menunggu penerima…", "batalkan" to "Batalkan", "batal" to "Batal",
        "atauKode" to "Atau sebutkan kode ini ke penerima:",
        "pindai" to "Pindai", "arahkan" to "Arahkan ke QR pengirim",
        "kodeManual" to "Masukkan kode 6 angka", "sambung" to "Sambung",
        "mencari" to "Mencari perangkat Sendly di sekitar…",
        "mengirim" to "Mengirim", "menerima" to "Menerima",
        "selesai" to "Selesai", "terkirim" to "%d file terkirim", "diterima" to "%d file diterima",
        "kirimLain" to "Kirim file lain", "antrean" to "Antrean",
        "kecepatan" to "Kecepatan", "sisaWaktu" to "Sisa waktu",
        "tema" to "Tema", "gelap" to "Gelap", "terang" to "Terang", "sistem" to "Ikuti sistem",
        "bahasa" to "Bahasa", "namaPerangkat" to "Nama perangkat",
        "folderSimpan" to "Folder simpan", "tentang" to "Tentang Sendly",
        "tentangIsi" to "Sendly 1.03 — kirim file antar HP lewat Wi-Fi Direct, tanpa internet, tanpa iklan, tanpa akun. Penerima tanpa aplikasi bisa unduh lewat peramban, kiriman putus bisa dilanjutkan. Buatan Riel Labs. Sistem sambungan diadaptasi dari owo-drop (GPL-3.0) dan pola SHAREthem (Apache-2.0).",
        "izinJudul" to "Izin yang dibutuhkan",
        "izinIsi" to "Wi-Fi Direct butuh izin perangkat terdekat (di Android lama: lokasi) supaya HP bisa menemukan HP lawan. Kamera hanya untuk memindai QR. Sendly tidak melacak lokasi dan tidak mengirim data ke internet.",
        "beriIzin" to "Beri izin", "cobaLagi" to "Coba lagi",
        "galatWifi" to "Wi-Fi Direct tidak bisa dimulai. Pastikan Wi-Fi menyala, lalu coba lagi.",
        "galatSambung" to "Gagal menyambung ke perangkat lawan. Dekatkan kedua HP, pastikan aplikasi Sendly terbuka di keduanya, lalu coba lagi.",
        "galatKode" to "Kode salah. Periksa kode 6 angka di HP pengirim.",
        "tersambung" to "Tersambung, mulai mengirim…",
        "dari" to "dari", "ke" to "ke",
        "tanpaInternet" to "Tanpa internet", "tanpaIklan" to "Tanpa iklan", "cepatAman" to "Cepat & aman",
        "simpan" to "Simpan", "kosong" to "Tidak ada berkas di sini.",
        "memuat" to "Memuat…", "hapusRiwayat" to "Hapus riwayat",
        "pilihDulu" to "Centang dulu file yang mau dikirim.",
        "perangkatLawan" to "Perangkat lawan", "ketukSambung" to "Ketuk untuk menyambung, lalu masukkan kode dari HP pengirim.",
        "wifiMati" to "Wi-Fi mati. Nyalakan Wi-Fi dulu, Sendly tidak butuh internet.",
        "tabAplikasiQr" to "Aplikasi Sendly", "tabTanpaAplikasi" to "Tanpa aplikasi",
        "tanpaAplikasiPetunjuk" to "Penerima memindai QR ini dengan kamera HP-nya untuk menyambung wifi, lalu membuka alamat di bawah di peramban.",
        "belumSelesai" to "Kiriman belum selesai", "lanjutkan" to "Lanjutkan",
        "nFile" to "%d file",
        "lokasiMati" to "Layanan lokasi HP ini mati. Android lama mewajibkan lokasi menyala supaya Wi-Fi Direct bisa menemukan HP lawan. Sendly tidak melacak lokasimu.",
        "bukaPengaturanLokasi" to "Buka pengaturan lokasi",
        "izinKurang" to "Izin perangkat terdekat/lokasi belum diberikan, jadi HP lawan tidak bisa ditemukan.",
        "ditemukan" to "Ditemukan: %s. Menyambung…",
        "tidakDitemukan" to "Pengirim tidak ditemukan dalam 30 detik. Pastikan layar QR masih terbuka di HP pengirim, Wi-Fi dan lokasi menyala di kedua HP, lalu coba lagi atau pakai kode manual.",
        "galatCari" to "Pencarian perangkat gagal dimulai. Pastikan Wi-Fi dan lokasi menyala, lalu coba lagi.",
        "menyambungGrup" to "Menyambung ke jaringan pengirim %s…",
        "galatGrup" to "Gagal menyambung ke jaringan pengirim. Pastikan layar QR masih terbuka di HP pengirim dan kedua HP berdekatan, lalu coba lagi.",
        "menungguGrup" to "Menyiapkan jaringan Sendly…",
        "wifiTersambung" to "Wi-Fi tersambung (IP HP ini %s, pengirim %s). Menghubungi pengirim…",
        "menghubungiPengirim" to "Menghubungi pengirim %s (percobaan %d dari %d)…",
        "jabatTangan" to "Terhubung ke %s, jabat tangan…",
        "penerimaMenghubungi" to "Penerima menghubungi dari %s…",
        "diagnostik" to "Diagnostik: gagal di tahap %s. Alamat dicoba: %s. Galat terakhir: %s",
    )
    private val en = mapOf(
        "slogan" to "Send files without internet, without ads.",
        "kirim" to "Send", "terima" to "Receive",
        "kirimSub" to "Pick files, show the QR", "terimaSub" to "Scan the sender QR",
        "riwayat" to "History", "pengaturan" to "Settings",
        "terakhir" to "Recent", "belumAda" to "No transfers yet.",
        "pilihFile" to "Pick files", "dipilih" to "selected",
        "tabFile" to "Files", "tabFoto" to "Photos", "tabVideo" to "Videos", "tabAplikasi" to "Apps",
        "kirimN" to "Send %d files", "tambahFile" to "Add from storage",
        "qrKirim" to "Send QR", "tunjukkan" to "Show this code to the receiver",
        "menunggu" to "Waiting for receiver…", "batalkan" to "Cancel", "batal" to "Cancel",
        "atauKode" to "Or tell the receiver this code:",
        "pindai" to "Scan", "arahkan" to "Point at the sender QR",
        "kodeManual" to "Enter the 6-digit code", "sambung" to "Connect",
        "mencari" to "Looking for Sendly devices nearby…",
        "mengirim" to "Sending", "menerima" to "Receiving",
        "selesai" to "Done", "terkirim" to "%d files sent", "diterima" to "%d files received",
        "kirimLain" to "Send more files", "antrean" to "Queue",
        "kecepatan" to "Speed", "sisaWaktu" to "Time left",
        "tema" to "Theme", "gelap" to "Dark", "terang" to "Light", "sistem" to "Follow system",
        "bahasa" to "Language", "namaPerangkat" to "Device name",
        "folderSimpan" to "Save folder", "tentang" to "About Sendly",
        "tentangIsi" to "Sendly 1.03 — send files between phones over Wi-Fi Direct, no internet, no ads, no account. Receivers without the app can download in a browser, and interrupted transfers resume. Made by Riel Labs. Connection system adapted from owo-drop (GPL-3.0) and the SHAREthem pattern (Apache-2.0).",
        "izinJudul" to "Permissions needed",
        "izinIsi" to "Wi-Fi Direct needs the nearby-devices permission (location on older Android) so phones can find each other. Camera is only for scanning QR. Sendly does not track location or send data to the internet.",
        "beriIzin" to "Grant permission", "cobaLagi" to "Try again",
        "galatWifi" to "Wi-Fi Direct could not start. Make sure Wi-Fi is on, then try again.",
        "galatSambung" to "Could not connect to the other device. Bring the phones closer, keep Sendly open on both, then try again.",
        "galatKode" to "Wrong code. Check the 6-digit code on the sender phone.",
        "tersambung" to "Connected, starting transfer…",
        "dari" to "from", "ke" to "to",
        "tanpaInternet" to "No internet", "tanpaIklan" to "No ads", "cepatAman" to "Fast & safe",
        "simpan" to "Save", "kosong" to "Nothing here.",
        "memuat" to "Loading…", "hapusRiwayat" to "Clear history",
        "pilihDulu" to "Select the files to send first.",
        "perangkatLawan" to "Other device", "ketukSambung" to "Tap to connect, then enter the code from the sender phone.",
        "wifiMati" to "Wi-Fi is off. Turn Wi-Fi on first; Sendly needs no internet.",
        "tabAplikasiQr" to "Sendly app", "tabTanpaAplikasi" to "Without the app",
        "tanpaAplikasiPetunjuk" to "The receiver scans this QR with their phone camera to join the Wi-Fi, then opens the address below in a browser.",
        "belumSelesai" to "Transfer not finished", "lanjutkan" to "Resume",
        "nFile" to "%d files",
        "lokasiMati" to "This phone's location service is off. Older Android requires location on for Wi-Fi Direct to find the other phone. Sendly does not track your location.",
        "bukaPengaturanLokasi" to "Open location settings",
        "izinKurang" to "The nearby-devices/location permission is not granted yet, so the other phone cannot be found.",
        "ditemukan" to "Found: %s. Connecting…",
        "tidakDitemukan" to "Sender not found within 30 seconds. Keep the QR screen open on the sender phone, turn Wi-Fi and location on on both phones, then try again or use the manual code.",
        "galatCari" to "Device search could not start. Make sure Wi-Fi and location are on, then try again.",
        "menyambungGrup" to "Joining the sender network %s…",
        "galatGrup" to "Could not join the sender network. Keep the QR screen open on the sender phone and the phones close together, then try again.",
        "menungguGrup" to "Preparing the Sendly network…",
        "wifiTersambung" to "Wi-Fi connected (this phone %s, sender %s). Contacting the sender…",
        "menghubungiPengirim" to "Contacting sender %s (attempt %d of %d)…",
        "jabatTangan" to "Connected to %s, handshaking…",
        "penerimaMenghubungi" to "Receiver connecting from %s…",
        "diagnostik" to "Diagnostics: failed at stage %s. Addresses tried: %s. Last error: %s",
    )
    operator fun get(k: String): String = (if (bahasa == "en") en else id)[k] ?: id[k] ?: k
}

object Pref {
    fun buka(c: Context): SharedPreferences = c.getSharedPreferences("sendly", Context.MODE_PRIVATE)
    fun tema(c: Context) = buka(c).getString("tema", "sistem") ?: "sistem"
    fun bahasa(c: Context) = buka(c).getString("bahasa", "id") ?: "id"
    fun nama(c: Context) = buka(c).getString("nama", android.os.Build.MODEL) ?: android.os.Build.MODEL
}

fun formatUkuran(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format("%.0f KB", b / 1024.0)
    b < 1024L * 1024 * 1024 -> String.format("%.1f MB", b / 1048576.0)
    else -> String.format("%.2f GB", b / 1073741824.0)
}
