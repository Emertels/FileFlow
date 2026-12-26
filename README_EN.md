# ⚡ FileFlow

<p align="center">
  <img src="app/src/main/res/drawable-nodpi/tv_banner.png" alt="FileFlow Banner" width="480" style="border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.5);" />
</p>

<p align="center">
  <b>High-speed, peer-to-peer direct file transfers between Android Phones, Tablets, Android TV, and Google TV.</b><br>
  <i>100% Local Network • Zero Internet Required • End-to-End TLS Encryption • No Cloud • No Ads</i>
</p>

<p align="center">
  <a href="README.md"><b>🇧🇷 Português (Brasil)</b></a> |
  <a href="README_EN.md"><b>🇺🇸 English</b></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%206.0%2B%20(API%2023--36)-3DDC84?logo=android&logoColor=white" alt="Platform" />
  <img src="https://img.shields.io/badge/Kotlin-2.2.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Compose%20TV-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Security-TLS%20with%20Cert%20Pinning-green" alt="Security" />
  <img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="License" />
</p>

---

## 🌟 Overview

**FileFlow** is a modern, open-source Android file transfer utility designed to seamlessly exchange files between **smartphones, tablets, Android TV, and Google TV** devices over your local Wi-Fi network without requiring internet access or third-party servers.

Inspired by the workflow of *Send Files to TV*, FileFlow rebuilds the experience from the ground up:
- **Unified Reactive Architecture:** Written in modern Kotlin with Jetpack Compose for Mobile and `androidx.tv.material3` for Android TV.
- **True D-Pad Remote Navigation:** Intuitive 10-foot user interface tailored for TV remotes (Up/Down/Left/Right/OK/Back) with high contrast, focus highlights, and giant QR codes.
- **Fast & Resumable:** Streams 1 MiB binary chunks with SHA-256 integrity verification and automatic byte-level resume after connection drops.
- **Local-First Security:** Encrypted peer-to-peer communication via TLS with per-device self-signed 2048-bit RSA certificates and fingerprint pinning.
- **Zero Privacy Invasions:** No tracking, no telemetry, no analytics, no external servers, and no background drain when idle.

---

## 🚀 Key Features

| Feature | Details |
|---|---|
| 📱 **Dual UI (Mobile & TV)** | Fluid touch interface for mobile; dedicated 10-foot D-pad layout for Android TV / Google TV. |
| ⚡ **Offline & High Speed** | Saturates local Wi-Fi speeds; transfers directly from device to device without internet. |
| 🔒 **End-to-End TLS Security** | TLS 1.3/1.2 encryption; certificate pinning via QR code or 6-digit numeric pairing PIN. |
| 🔄 **Resumable Transfers** | Interrupted downloads resume from confirmed byte offsets (`.part` staging) with full SHA-256 checks. |
| 📡 **Dual Discovery Engine** | Combines Android Network Service Discovery (mDNS / NSD) with fallback UDP subnet broadcasts. |
| 📂 **Smart Storage Access** | Handles Storage Access Framework (SAF), MediaStore Downloads (Android 10+), and public storage. |
| 📦 **Direct APK Installer** | Safely triggers system package installer directly from transfer cards (showing size, date, and time). |
| 🗂️ **Category Filters** | Organizes transfers by category (Apps, Videos, Images, Audio, Documents, Other) on both Mobile and TV. |
| 🌐 **Multi-Language (9 Locales)** | Portuguese (BR - default), English, Spanish, French, German, Italian, Russian, Chinese, Japanese. |
| 🎨 **Theme Customization** | Adaptive Dark Mode, Light Mode, and AMOLED Pure Black. |
| 🛡️ **Zero Background Drain** | Active network listener binds strictly to the foreground Activity lifecycle (`onStart`/`onStop`). |

---

## 🏗️ Architecture & Modular Structure

FileFlow is architected as a clean, highly modular Gradle project. Pure business logic, protocols, and cryptographic transport are isolated into standalone JVM modules to ensure maximum testability, rapid build times, and low memory footprint on modest TV hardware:

```
FileFlow/
├── app/                  # Android Application module (Compose UI, Compose TV, AppGraph, ViewModels)
├── core/
│   ├── model/            # [JVM] Domain models (TransferItem, FileMeta, DeviceInfo, Progress)
│   ├── protocol/         # [JVM] Binary framing engine, JSON control messages, SHA-256 hashing
│   ├── pairing/          # [JVM] Device TLS identity, RSA 2048 keypair, QR codec, PinningTrustManager
│   ├── transport/        # [JVM] TLS Server/Client sockets, transfer queues, chunk streaming, resume
│   ├── discovery/        # [Android] NSD (mDNS) advertiser/browser, UDP broadcast fallback, LinkMonitor
│   ├── data/             # [Android] SQLite persistence (History, Trusted Peers, Pending State), DataStore
│   └── storage/          # [Android] SAF provider, MediaStore writer, duplicate resolvers, space checks
└── gradle/               # Version catalog (libs.versions.toml)
```

### Module Responsibilities

| Module | Type | Purpose |
|---|---|---|
| **`:core:model`** | Pure Kotlin (JVM) | Common data structures, state enums (`TransferState`), metadata, progress snapshots. |
| **`:core:protocol`** | Pure Kotlin (JVM) | Framing format `[u8 type][u32 length][payload]`, control messages (`Hello`, `Offer`, `Begin`, `End`), SHA-256 streaming digest. |
| **`:core:pairing`** | Pure Kotlin (JVM) | PKCS#12 keystore manager, self-signed X.509 generation (BouncyCastle), QR payload (`FF1:` prefix), constant-time PIN matcher. |
| **`:core:transport`** | Pure Kotlin (JVM) | `TransferEngine`, `IncomingServer`, `OutgoingTransfer`, multi-item destination queues, rate statistics, timeout watchers. |
| **`:core:discovery`** | Android Library | Android `NsdManager` lifecycle, UDP broadcast sender/receiver (port 41748), Wi-Fi connection listener. |
| **`:core:data`** | Android Library | `AppDb` (`SQLiteOpenHelper`), trusted devices repository, pending partial transfer tracking, `SettingsStore` (`DataStore Preferences`). |
| **`:core:storage`** | Android Library | `DestinationManager`, SAF Tree URI management, fallback storage, duplicate collision policies (`ASK`, `RENAME`, `OVERWRITE`, `SKIP`). |
| **`:app`** | Android App | Dependency container (`AppGraph`), `AppViewModel`, Jetpack Compose mobile screens, Compose TV screens, `ShareReceiverActivity`. |

---

## 📡 Protocol Specification (v1)

Communication between peers occurs over a TLS-secured socket (default TCP port `41747`):

```
Sender (Mobile / TV)                              Receiver (TV / Mobile)
       |                                                    |
       |--------------- TLS Handshake --------------------->| (Mutual X.509 Pinning / TOFU)
       |                                                    |
       |=== Frame: Hello(protocolVersion, DeviceInfo) =====>|
       |<== Frame: HelloAck(ok, reason, DeviceInfo) ========|
       |                                                    |
       |=== Frame: Offer(transferId, List<FileMeta>) ======>|
       |                                                    | [Receiver displays prompt or auto-accepts]
       |<== Frame: OfferAck(accept, resumes, skips) ========| (Provides confirmed byte offsets)
       |                                                    |
   [Loop per accepted file]                                 |
       |=== Frame: Begin(fileId, offset) ==================>| [TargetStream opens at byte offset]
       |=== Frame: Chunk(1 MiB binary payload) ============>|
       |=== Frame: Chunk(1 MiB binary payload) ============>|
       |<== Frame: Progress(fileId, confirmedBytes) ========| (Acknowledged every ~1 MiB)
       |=== Frame: End(fileId, sha256Hex) =================>|
       |<== Frame: Verify(fileId, ok, savedName) ===========| [Receiver validates full disk SHA-256]
       |                                                    |
```

### Wire Frame Format
Every message on the wire adheres to an efficient 5-byte header framing:
```
+---------------+------------------------+---------------------------------------+
|  Type (1 B)   |   Length (4 B, Big-E)  |            Payload (N bytes)          |
+---------------+------------------------+---------------------------------------+
| 0x01: CONTROL | JSON string (UTF-8)    | ControlMsg (Hello, Offer, Verify, etc)|
| 0x02: CHUNK   | Raw binary chunk       | Up to 1 MiB file content payload      |
+---------------+------------------------+---------------------------------------+
```

---

## 🔒 Security & Privacy Architecture

- **Independent Cryptographic Identity:** On first launch, each device automatically generates a unique 2048-bit RSA keypair and a 10-year self-signed X.509 certificate saved to an encrypted PKCS#12 keystore in internal storage.
- **Trust On First Use (TOFU) & Pinning:**
  - **QR Code Pairing:** The QR contains the receiver's IP, port, ephemeral pairing token, and public key SHA-256 fingerprint. The connecting sender pins the certificate before sending payload data.
  - **PIN Code Pairing:** A cryptographically random 6-digit PIN matched using constant-time evaluation (`MessageDigest.isEqual`) to prevent side-channel timing attacks.
  - **Revocable Trust:** Approved peers can be permanently trusted, renamed, favorited, or revoked at any time from the Settings screen.
- **Data Isolation:** Absolutely no outbound telemetry, crash analytics, or analytics beacons. FileFlow requires no internet permissions to function.

---

## 📲 Download (Releases)

The official compiled APK is available in the **[Releases](https://github.com/Emertels/FileFlow/releases)** tab of the repository.

---

## 🗺️ Roadmap & Future Enhancements

- [x] High-speed local peer-to-peer file transfer
- [x] Jetpack Compose Mobile & Compose TV dual interfaces
- [x] Dual mDNS / UDP broadcast discovery
- [x] TLS encryption with certificate pinning and QR / PIN pairing
- [x] Transfer pause, resume, and SHA-256 integrity validation
- [x] 9-language dynamic localization
- [ ] Directory transfer with recursive folder hierarchy preservation
- [ ] Local web interface (transfer files from PC/Mac browser to Android TV via HTTP)
- [ ] Parallel socket multiplexing for multi-gigabit Wi-Fi 6/7 links

---

## 👨‍💻 About the Author & Official Links

Developed and maintained by **Emerson Teles** (known in the community as **Emertels**).

Technology, computing, electronics, gaming, advanced system maintenance enthusiast, and technical software translator/localizer for Brazilian Portuguese (PT-BR). Developer focused on practical utilities, productivity tools, smart automation, and system fixes for the community.

### 🌐 Connect with me & Official Communities

<div align="left">

[![GitHub](https://img.shields.io/badge/GitHub-Emertels-181717?style=for-the-badge&logo=github&logoColor=white)](https://github.com/emertels)
[![Website](https://img.shields.io/badge/Website-Emerson_Teles-0070F3?style=for-the-badge&logo=googlechrome&logoColor=white)](https://emertels.github.io)
[![Discord](https://img.shields.io/badge/Discord-Emertels%20Server-5865F2?style=for-the-badge&logo=discord&logoColor=white)](https://emertels.github.io/discord)
[![X / Twitter](https://img.shields.io/badge/X_Twitter-@emertels-000000?style=for-the-badge&logo=x&logoColor=white)](https://x.com/emertels)
[![YouTube](https://img.shields.io/badge/YouTube-Emerson_Teles-FF0000?style=for-the-badge&logo=youtube&logoColor=white)](https://www.youtube.com/@emersonteles2379)
[![Telegram](https://img.shields.io/badge/Telegram-Aplicativos%20Mods-2CA5E0?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/apksmodsandroid)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support%20Project-FF5E5B?style=for-the-badge&logo=kofi&logoColor=white)](https://ko-fi.com/emertels)

</div>
