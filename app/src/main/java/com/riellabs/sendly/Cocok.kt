package com.riellabs.sendly

// Pencocokan peer penerima -> pengirim. Nama P2P lawan sering beda format
// dari nama di QR (nama model vs nama Wi-Fi Direct), jadi cocokkan longgar:
// persis, saling mengandung, atau berawalan Sendly. Murni string supaya
// bisa diuji tanpa Android.
const val BATAS_CARI_DETIK = 30
const val CADANGAN_SATU_PEER_DETIK = 10

fun normalNama(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

fun cocokPeer(namaPeer: String, namaTarget: String): Boolean {
    val p = normalNama(namaPeer)
    val t = normalNama(namaTarget)
    if (p.isEmpty() || t.isEmpty()) return false
    return p == t || p.contains(t) || t.contains(p) || p.startsWith("sendly")
}

// Indeks peer yang disambung, -1 bila belum ada. Persis didahulukan, lalu
// longgar; sesudah CADANGAN_SATU_PEER_DETIK, satu-satunya peer yang terlihat
// dicoba (kode 6 angka tetap menjaga dari salah sambung).
fun pilihPeer(namaPeers: List<String>, namaTarget: String, detikBerlalu: Int): Int {
    val t = normalNama(namaTarget)
    val persis = namaPeers.indexOfFirst { normalNama(it) == t && t.isNotEmpty() }
    if (persis >= 0) return persis
    val longgar = namaPeers.indexOfFirst { cocokPeer(it, namaTarget) }
    if (longgar >= 0) return longgar
    if (detikBerlalu >= CADANGAN_SATU_PEER_DETIK && namaPeers.size == 1) return 0
    return -1
}
