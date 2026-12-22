package com.riellabs.sendly
import android.content.Context
/** Sendly language: Indonesian by default, English optional. Foundation strings are English;
 *  this dictionary translates the visible UI when Indonesian is chosen. */
object Lang {
    fun get(c: Context): String = c.getSharedPreferences("lang", Context.MODE_PRIVATE).getString("lang", "id") ?: "id"
    fun set(c: Context, v: String) = c.getSharedPreferences("lang", Context.MODE_PRIVATE).edit().putString("lang", v).apply()
    fun id(c: Context) = get(c) == "id"
    fun t(c: Context, s: String): String {
        if (!id(c)) return s
        D[s]?.let { return it }
        var out = s
        for ((k, v) in PREFIX) if (out.startsWith(k)) { out = v + out.removePrefix(k); break }
        return out
    }
    private val PREFIX = listOf(
        "Opening your drop network" to "Membuka jaringan Sendly",
        "Opening the party network" to "Membuka jaringan rame-rame",
        "Joining the drop" to "Menyambung ke pengirim",
        "Joining the party" to "Menyambung ke rame-rame",
        "Getting ready" to "Menyiapkan",
        "Version " to "Versi ",
        "Network: " to "Jaringan: ",
        "Password: " to "Kata sandi: ",
        "Or type " to "Atau ketik ",
        "Saved in " to "Tersimpan di ",
        "from " to "dari ",
    )
    private val D = mapOf(
        "Drop" to "Kirim", "Catch" to "Terima", "Drop zone" to "Kirim", "Party Drop" to "Kirim Rame-rame",
        "Send files" to "Kirim file", "Receive files" to "Terima file",
        "Everyone's pics, one album, no data" to "Foto semua orang, satu album, tanpa data",
        "LANDED RECENTLY" to "BARU SAJA DITERIMA",
        "Scan a drop" to "Pindai kode pengirim", "Point at the code on their screen" to "Arahkan ke kode di layar pengirim",
        "Let someone send to me" to "Biarkan orang mengirim ke saya",
        "Shows a code for iPhones, laptops and phones" to "Menampilkan kode untuk iPhone, laptop, dan HP",
        "Nothing lands without your yes." to "Tidak ada yang masuk tanpa izinmu.",
        "What are you dropping?" to "Mau kirim apa?",
        "Photos & videos" to "Foto & video", "From your gallery" to "Dari galeri",
        "Files" to "File", "Documents, music, APKs, anything" to "Dokumen, musik, APK, apa saja",
        "Scan the code on their screen" to "Pindai kode di layar pengirim",
        "Scan to catch" to "Pindai untuk menerima", "Scan to send to me" to "Pindai untuk mengirim ke saya",
        "Step 2: open the drop" to "Langkah 2: buka halaman terima",
        "Back to step 1" to "Kembali ke langkah 1",
        "Show step 2 code (iPhone, laptop)" to "Tampilkan kode langkah 2 (iPhone, laptop)",
        "Has Sendly" to "Punya Sendly", "Tap Catch, scan, done." to "Ketuk Terima, pindai, selesai.",
        "iPhone or laptop" to "iPhone atau laptop", "Scan with the camera, join, then scan step 2." to "Pindai dengan kamera, sambung, lalu pindai langkah 2.",
        "Add more" to "Tambah lagi", "Stop dropping" to "Berhenti mengirim", "Stop catching" to "Berhenti menerima",
        "Nothing yet. When someone sends, you'll be asked first." to "Belum ada. Kalau ada yang mengirim, kamu ditanya dulu.",
        "Open on the laptop" to "Buka di laptop",
        "On the same Wi-Fi, type this in its browser:" to "Di Wi-Fi yang sama, ketik ini di perambannya:",
        "Back to phone-to-phone (scan a code) ›" to "Kembali ke HP-ke-HP (pindai kode) ›",
        "Laptop on the same Wi-Fi? Send without switching networks ›" to "Laptop di Wi-Fi yang sama? Kirim tanpa ganti jaringan ›",
        "Files are flying. Switch when they land." to "File sedang dikirim. Ganti sesudah selesai.",
        "Connect this phone to the laptop's Wi-Fi first, then tap this again." to "Sambungkan HP ini ke Wi-Fi laptop dulu, lalu ketuk lagi.",
        "Friend's phone can't see the network? Try old-phone mode (2.4 GHz) ›" to "HP teman tidak melihat jaringan? Coba mode HP lama (2,4 GHz) ›",
        "Old-phone mode on: 2.4 GHz, slower but grandpa-friendly. Back to 5 GHz ›" to "Mode HP lama nyala: 2,4 GHz, lebih lambat tapi ramah HP lama. Kembali ke 5 GHz ›",
        "Sky" to "Tema", "Phone's" to "Sistem", "Day" to "Terang", "Night" to "Gelap",
        "Save to" to "Simpan ke", "Change ›" to "Ubah ›", "Reset" to "Atur ulang",
        "Photos and videos go to the gallery" to "Foto dan video masuk galeri",
        "Support & feedback ♥" to "Dukungan & masukan ♥",
        "Update" to "Pembaruan", "Backup" to "Cadangan", "Tour" to "Tur", "Share" to "Bagikan",
        "Part of" to "Bagian dari", "Source" to "Sumber",
        "The OWO apps, free and with no ads" to "Riel Labs, gratis tanpa iklan",
        "Send photos, videos and whole folders phone to phone, or to any iPhone or laptop with a browser. Its own Wi-Fi network does the flying: no internet, no data, no cloud." to
            "Kirim foto, video, dan folder utuh dari HP ke HP, atau ke iPhone/laptop lewat peramban. Jaringan Wi-Fi sendiri yang bekerja: tanpa internet, tanpa data, tanpa cloud.",
        "OK" to "OK", "Cancel" to "Batal", "Later" to "Nanti", "Not now" to "Tidak sekarang",
        "Name your party" to "Namai rame-ramenya", "Party name" to "Nama rame-rame", "Start the party" to "Mulai",
        "Switch Wi-Fi on" to "Nyalakan Wi-Fi",
        "Sendly makes its own network, so Wi-Fi just needs to be on. You don't have to connect to anything." to
            "Sendly membuat jaringannya sendiri, jadi Wi-Fi cukup menyala. Tidak perlu tersambung ke apa pun.",
        "That's not an Sendly code." to "Itu bukan kode Sendly.",
        "That's step 2, for iPhones. Scan the first code instead." to "Itu langkah 2 untuk iPhone. Pindai kode pertama.",
        "Installed apps" to "Aplikasi terpasang",
        "Send an app's APK to another phone" to "Kirim APK aplikasi ke HP lain",
        "No installed apps found." to "Tidak ada aplikasi terpasang ditemukan.",
        "Share Sendly with a friend" to "Bagikan Sendly ke teman",
        "About, updates and support" to "Tentang dan pengaturan",
        "Back up & restore" to "Cadangkan & pulihkan", "Back up now" to "Cadangkan sekarang",
        "Restore from a file" to "Pulihkan dari file", "Restore this backup?" to "Pulihkan cadangan ini?",
        "Restore it" to "Pulihkan", "Backed up ✓ Keep that file safe." to "Tercadangkan ✓ Simpan file itu baik-baik.",
        "Restored ✓ Welcome back!" to "Terpulihkan ✓ Selamat datang kembali!",
        "You're up to date" to "Sudah versi terbaru",
    )
}
