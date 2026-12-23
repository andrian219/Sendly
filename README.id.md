[English](README.md) | Bahasa Indonesia

<p align="center"><img src="docs/logo.png" width="140" alt="Logo Sendly"></p>

<h1 align="center">Sendly</h1>

<p align="center">Kirim file antar HP Android lewat Wi-Fi Direct.<br>Tanpa internet, tanpa iklan, tanpa akun.</p>

<p align="center">
<img src="https://img.shields.io/badge/license-GPL--3.0-green" alt="GPL-3.0">
<img src="https://img.shields.io/badge/platform-Android%208%2B-brightgreen" alt="Android 8+">
</p>

## Tentang

Sendly adalah aplikasi kirim file seperti SHAREit dan ShareMe, tanpa iklan. Pengirim memilih file, menampilkan kode QR, penerima memindainya, dan file berpindah langsung antar kedua HP lewat Wi-Fi Direct — cepat, luring, dan privat.

## Tampilan Aplikasi

<p align="center">
  <img src="docs/tampilan-beranda.jpg" alt="Beranda Sendly" width="720">
</p>

<p align="center">
  <em>Beranda.</em>
</p>

## Fitur

- Kirim file, foto, video, dan aplikasi terpasang (APK)
- Sambungan kode QR (pengirim membuka jaringan Wi-Fi Direct sendiri)
- Tema gelap, terang, dan ikuti sistem
- Bahasa Indonesia bawaan, Inggris tersedia
- Riwayat kiriman, tampilan kecepatan dan sisa waktu
- Penerima tanpa Sendly bisa mengunduh lewat peramban di grup Wi-Fi Direct yang sama
- Kiriman yang putus dilanjutkan dari byte terakhir, bukan dari nol
- Tanpa iklan, tanpa akun, tanpa pelacakan

## Unduh

Rilis APK diterbitkan di [halaman Releases](https://github.com/andrian219/Sendly/releases).

## Membangun

Kotlin, satu modul, arm64. Bangun dengan Gradle (`gradle assembleDebug`). Pemindaian QR memakai ZXing (Apache-2.0).

## Lisensi

GPL-3.0. Lihat [LICENSE](LICENSE).

## Dukung

<p align="center"><a href="https://trakteer.id/riel283"><img src="https://trakteer.id/images/mix/navbar-logo.png" width="160" alt="Dukung di Trakteer"></a></p>

Kredit fondasi: Sendly dibangun di atas [owo-drop](https://github.com/StarScientist7/owo-drop) karya StarScientist7 (GPL-3.0), ditambah dukungan Android 8-9 (sambung grup Wi-Fi cara lama) serta nama, logo, warna, dan UI Indonesia/Inggris khas Sendly. Pelacak statistik dan updater fondasi dicabut: tanpa pelacakan.
