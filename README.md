English | [Bahasa Indonesia](README.id.md)

<p align="center"><img src="docs/logo.png" width="140" alt="Sendly logo"></p>

<h1 align="center">Sendly</h1>

<p align="center">Send files between Android phones over Wi-Fi Direct.<br>No internet, no ads, no account.</p>

<p align="center">
<img src="https://img.shields.io/badge/license-GPL--3.0-green" alt="GPL-3.0">
<img src="https://img.shields.io/badge/platform-Android%208%2B-brightgreen" alt="Android 8+">
</p>

## About

Sendly is a file-sharing app in the spirit of SHAREit and ShareMe, without the ads. The sender picks files, shows a QR code, the receiver scans it, and the files travel directly between the two phones over Wi-Fi Direct — fast, offline, and private.

## App Screenshots

<p align="center">
  <img src="docs/tampilan-beranda.jpg" alt="Sendly home" width="720">
</p>

<p align="center">
  <em>Home.</em>
</p>

## Features

- Send files, photos, videos, and installed apps (APK)
- QR code connection (the sender opens its own Wi-Fi Direct network)
- Dark, light, and follow-system themes
- Indonesian by default, English available
- Transfer history, speed and time-left display
- Receivers without Sendly can download in a browser over the same Wi-Fi Direct group
- Interrupted transfers resume from the last byte, not from zero
- No ads, no account, no tracking

## Download

APK releases are published on the [Releases page](https://github.com/andrian219/Sendly/releases).

## Building

Kotlin, single module, arm64. Build with Gradle (`gradle assembleDebug`). QR scanning uses ZXing (Apache-2.0).

## Licence

GPL-3.0. See [LICENSE](LICENSE).

## Support

<p align="center"><a href="https://trakteer.id/riel283"><img src="https://trakteer.id/images/mix/navbar-logo.png" width="160" alt="Support on Trakteer"></a></p>

Foundation credit: Sendly is built on [owo-drop](https://github.com/StarScientist7/owo-drop) by StarScientist7 (GPL-3.0), with Android 8-9 support added (legacy Wi-Fi group join) and Sendly's own name, logo, colours, and Indonesian/English UI. The foundation's statistics tracker and self-updater are removed: no tracking.
