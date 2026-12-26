# 🤖 AGENTS.md — Technical Architecture & Maintenance Manual for AI Coding Agents

> **Audience:** This document is designed for Autonomous AI Coding Agents (such as Google Antigravity, Claude Code, Cursor, Copilot) and senior software engineers who will maintain, extend, or build upon the **FileFlow** codebase.

<p align="center">
  <a href="AGENTS_PT-BR.md"><b>🇧🇷 Versão em Português</b></a> |
  <a href="AGENTS.md"><b>🇺🇸 English Version</b></a>
</p>

---

## 🎯 1. Mission and Project Identity

- **Application Name:** `FileFlow`
- **Application ID / Package:** `com.fileflow.app`
- **Current Version:** `1.1.0` (versionCode: `2`)
- **Target Platform:** Android 6.0 (API 23) up to Android 15 (API 36/37).
- **Core Purpose:** High-speed, local-only peer-to-peer file sharing between Android Smartphones, Android Tablets, Android TV, Google TV, and TV Boxes.
- **Architectural Essence:** 100% offline, zero cloud servers, zero tracking, TLS 1.3/1.2 end-to-end encryption with RSA 2048-bit certificate pinning, manual dependency injection (`AppGraph`), dual UI (Jetpack Compose Mobile + `androidx.tv.material3` Compose TV), and byte-level transfer resumption.

---

## 🏗️ 2. Repository Topology

```text
C:\Projetos\Projetos APKS\FileFlow\
├── app/                                        # Main Android application module
│   ├── build.gradle.kts                        # App dependencies, R8/Proguard config, SDK 37
│   ├── proguard-rules.pro                      # Rules preserving com.fileflow.**, BouncyCastle, Serialization
│   └── src/main/
│       ├── AndroidManifest.xml                 # Dual intent-filter (LAUNCHER & LEANBACK_LAUNCHER), FileProvider
│       ├── kotlin/com/fileflow/app/
│       │   ├── AppGraph.kt                     # Manual DI container, application scope, lifecycle
│       │   ├── AppLog.kt                       # In-memory circular diagnostic logger
│       │   ├── FileFlowApp.kt                  # Android Application subclass
│       │   ├── IncomingController.kt           # Bridge between IncomingServer and UI prompts
│       │   ├── LocaleHelper.kt                 # In-app dynamic multi-language (9 locales)
│       │   ├── MainActivity.kt                 # Single Activity entry point with TvApp/MobileApp branching
│       │   └── ui/
│       │       ├── AppViewModel.kt             # Master Shared ViewModel for Mobile & TV
│       │       ├── FileFlowRoot.kt             # Root composable host
│       │       ├── Format.kt                   # Byte size, speed, and duration string formatters
│       │       ├── ShareReceiverActivity.kt    # Target for Android system "Send To / Share" intent
│       │       ├── common/LanguageDialog.kt    # Dialog for live language switching
│       │       ├── mobile/                     # Mobile phone & tablet UI (Jetpack Compose M3)
│       │       │   ├── ListScreens.kt          # Active transfers & historical transfer logs
│       │       │   ├── MobileApp.kt            # Bottom navigation, scaffold, home dashboard
│       │       │   ├── ReceiveScreen.kt        # QR code & 6-digit PIN display for receiver
│       │       │   ├── SendScreen.kt           # Device discovery list & file picker trigger
│       │       │   └── SettingsScreen.kt       # Device rename, theme selection, trusted peers
│       │       ├── theme/Theme.kt              # Dark, Light, AMOLED theme definitions
│       │       └── tv/TvApp.kt                 # 10-foot D-Pad UI for Android TV / Google TV
│       └── res/                                # XML resources, drawable vectors, TV banner, 9 locale strings
│
├── core/                                       # Multi-module pure & platform subprojects
│   ├── model/                                  # [JVM Module] Domain models & transfer states
│   │   ├── build.gradle.kts
│   │   └── src/main/kotlin/.../model/
│   │       └── Models.kt                       # DeviceInfo, FileMeta, TransferItem, TransferState
│   │
│   ├── protocol/                               # [JVM Module] Binary framing & control messages
│   │   ├── build.gradle.kts
│   │   ├── src/main/kotlin/.../protocol/
│   │   │   ├── ControlMsg.kt                   # Sealed class: Hello, Offer, Begin, End, Verify...
│   │   │   ├── FrameIO.kt                      # [u8 type][u32 length][payload] binary framer
│   │   │   ├── Hashing.kt                      # Streaming SHA-256 calculator & DigestOutputStream
│   │   │   └── Protocol.kt                     # Protocol constants (CHUNK_SIZE = 1MB, MAX_FRAME = 4MB)
│   │   └── src/test/kotlin/.../protocol/
│   │       └── FrameIOTest.kt                  # JVM unit tests for binary framing
│   │
│   ├── pairing/                                # [JVM Module] Cryptographic identity & trust
│   │   ├── build.gradle.kts
│   │   ├── src/main/kotlin/.../pairing/
│   │   │   ├── DeviceIdentity.kt               # PKCS#12 keystore, RSA 2048-bit keypair, self-signed X.509
│   │   │   ├── Pairing.kt                      # QR payload codec (FF1: prefix), 6-digit PIN generator
│   │   │   └── PinningTrustManager.kt          # X509TrustManager enforcing SHA-256 fingerprint match
│   │   └── src/test/kotlin/.../pairing/
│   │       └── PairingTest.kt                  # Key generation, QR encoding/decoding tests
│   │
│   ├── transport/                              # [JVM Module] Sockets, engine & resume logic
│   │   ├── build.gradle.kts
│   │   ├── src/main/kotlin/.../transport/
│   │   │   ├── IncomingServer.kt               # TLS ServerSocket, handshake, chunk receiver loop
│   │   │   ├── OutgoingTransfer.kt             # TLS ClientSocket, offer negotiation, chunk sender
│   │   │   ├── SendSource.kt                   # Byte source abstraction (File / ContentResolver)
│   │   │   ├── SessionSecurity.kt              # SSLContext factory for server & client
│   │   │   ├── Stores.kt                       # Interfaces for TrustedStore and PendingStore
│   │   │   └── TransferEngine.kt               # Queue coordinator, rate statistics, timeout watchdog
│   │   └── src/test/kotlin/.../transport/
│   │       └── TransferEndToEndTest.kt         # Full loopback TLS transfer & resume test on localhost
│   │
│   ├── discovery/                              # [Android Module] Local network peer discovery
│   │   ├── build.gradle.kts
│   │   └── src/main/kotlin/.../discovery/
│   │       ├── BroadcastDiscovery.kt           # UDP broadcast fallback (port 41748) for isolated APs
│   │       ├── DiscoveryDefaults.kt            # TCP port 41747, UDP port 41748, _fileflow._tcp.
│   │       ├── LinkMonitor.kt                  # Android NetworkCapabilities / Wi-Fi monitor
│   │       └── NsdDiscovery.kt                 # Android NsdManager mDNS advertiser & browser
│   │
│   ├── data/                                   # [Android Module] Persistence & database
│   │   ├── build.gradle.kts
│   │   └── src/main/kotlin/.../data/
│   │       ├── AppDb.kt                        # SQLiteOpenHelper (Tables: trusted_devices, pending, history)
│   │       ├── SettingsStore.kt                # Jetpack DataStore Preferences (device name, theme, dir)
│   │       └── Stores.kt                       # Concrete implementations of TrustedStore & PendingStore
│   │
│   └── storage/                                # [Android Module] Storage access & duplicates
│       ├── build.gradle.kts
│       └── src/main/kotlin/.../storage/
│           └── DestinationManager.kt           # SAF Tree URI, MediaStore Downloads, duplicates, space
│
├── gradle/
│   └── libs.versions.toml                      # Central Gradle Version Catalog
├── build.gradle.kts                            # Root build script
├── settings.gradle.kts                         # Subproject declarations
├── gradle.properties                           # JVM memory & AndroidX flags
├── local.properties.example                    # Template for Android SDK path
├── .gitignore                                  # Git ignore definitions
├── LICENSE                                     # MIT License
├── README.md                                   # User documentation (English)
├── README_PT-BR.md                             # User documentation (Portuguese)
├── AGENTS.md                                   # Technical architecture manual (English - this file)
├── AGENTS_PT-BR.md                             # Technical architecture manual (Portuguese)
└── FileFlow-v1.0.1.apk                         # Precompiled distribution APK
```

---

## ⚡ 3. Architectural Highlights for AI Agents

### 1. Zero Heavy DI Frameworks
- **Decision:** Do NOT introduce Dagger, Hilt, or Koin into this project.
- **Rationale:** FileFlow is designed to launch and run instantly on low-end Android TV boxes with as little as 1 GB RAM and sluggish quad-core Cortex-A53 processors.
- **Pattern:** Manual Dependency Injection via [`AppGraph.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/app/src/main/kotlin/com/fileflow/app/AppGraph.kt). All major singletons (`engine`, `destination`, `nsd`, `broadcast`, `trustedStore`, `db`) are instantiated cleanly inside `AppGraph` and accessed via `FileFlowApp.graph`.

### 2. Dual UI Paradigm (Mobile vs Android TV)
- **Branching:** [`MainActivity.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/app/src/main/kotlin/com/fileflow/app/MainActivity.kt) evaluates `AppGraph.isTvDevice()`, which checks `UI_MODE_TYPE_TELEVISION` and system feature `FEATURE_LEANBACK`.
- **Mobile (`ui/mobile/MobileApp.kt`):** Standard Jetpack Compose Material 3 with bottom bar navigation, swipe interactions, modal bottom sheets, system photo picker, and touch tap targets.
- **Android TV (`ui/tv/TvApp.kt`):** Built strictly with `androidx.tv.material3.*`. 
  - *D-Pad Rule:* Every interactive element must support D-Pad focus traversal (Up/Down/Left/Right/Center-OK/Back).
  - *Remote Control Usability:* Focus states must be visually obvious (distinct border / container elevation).
  - *No Touch Assumption:* Never use gestures, pinch-to-zoom, or hidden overflow menus on TV.
  - *TV Media Browser:* TV UI includes a dedicated MediaStore browser categorized into Videos, Photos, Audio, and Downloads, enabling TV-to-Phone transfers without a file manager app.

### 3. Foreground-Only Network Lifecycle (Zero Ghost Drain)
- **Design:** FileFlow does NOT maintain a persistent background service or daemon when the app is closed.
- **Lifecycle:** `AppGraph.startReceiving()` and `stopReceiving()` are called during Activity `onStart()` / `onStop()`. The TLS server and discovery listeners are only alive while the user actively has FileFlow open on screen.

---

## 🔐 4. Cryptographic Security & Pairing Model

### 1. `DeviceIdentity`
- Generates a **2048-bit RSA Keypair** and a **self-signed X.509 certificate** with a 10-year validity window using BouncyCastle (`org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder`).
- Kept secure inside a local PKCS#12 keystore (`identity.p12`) within `context.filesDir/identity/`.
- Computes a public SHA-256 fingerprint:
  $$\text{Fingerprint} = \text{hex}(\text{SHA-256}(\text{Certificate.getEncoded}()))$$

### 2. Trust On First Use (TOFU) & `PinningTrustManager`
- Both client and server sockets validate certificates through [`PinningTrustManager`](file:///C:/Projetos/Projetos%20APKS/FileFlow/core/pairing/src/main/kotlin/com/fileflow/core/pairing/PinningTrustManager.kt).
- When a known peer connects, the manager verifies that its presented certificate SHA-256 matches the stored fingerprint. Any mismatch causes an immediate `CertificateException` and socket closure.
- On first-time connections without a prior fingerprint:
  - **QR Code Flow:** The QR encodes `FF1:<base64url(JSON)>`, which includes the receiver's IP, port, ephemeral token, and certificate fingerprint. The client connects with pinning pre-configured.
  - **6-Digit PIN Flow:** The receiver displays a 6-digit PIN. The client sends `ControlMsg.Hello(pairCode = "...")`. The server verifies this with constant-time equality (`MessageDigest.isEqual`). If valid, the peer fingerprint is permanently saved into `TrustedDeviceStore`.

---

## 📦 5. Binary Framing & Wire Protocol (v1)

### 1. Frame Structure
Communication takes place on TCP port `41747`. Every packet has a 5-byte header:
```text
 0                   1                   2                   3
 0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|  Type (1 Byte)|             Payload Length (4 Bytes BE)       |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                     Payload Data (N Bytes) ...                |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
```
- **`Type 1 (CONTROL)`:** UTF-8 JSON payload representing a subclass of `ControlMsg`.
- **`Type 2 (CHUNK)`:** Pure binary byte array representing part of a file stream (up to $1\text{ MiB} = 1,048,576\text{ bytes}$).

### 2. Protocol State Machine & Control Flow
```mermaid
stateDiagram-v2
    [*] --> Disconnected
    Disconnected --> Handshaking : TLS Connect / Accept
    Handshaking --> HelloSent : Client sends Hello
    HelloSent --> HelloAcknowledged : Server responds HelloAck(ok=true)
    HelloAcknowledged --> Offering : Client sends Offer(files)
    Offering --> Negotiated : Server responds OfferAck(accept, resumes, skips)
    
    state "File Transfer Loop" as TransferLoop {
        Negotiated --> FileBegin : Client sends Begin(fileId, offset)
        FileBegin --> StreamingChunks : Client streams 1 MiB Chunks
        StreamingChunks --> StreamingChunks : Server sends Progress(fileId, confirmed)
        StreamingChunks --> FileEnd : Client sends End(fileId, sha256)
        FileEnd --> Verified : Server validates hash & sends Verify(fileId, ok)
    }
    
    Verified --> Completed : All files verified
    Completed --> Disconnected : Session ends
    
    StreamingChunks --> Paused : User triggers Pause
    Paused --> StreamingChunks : User triggers Resume
    
    StreamingChunks --> Interrupted : Network drop / timeout
    Interrupted --> Negotiated : Reconnect & resume from confirmed offset
```

### 3. Resumption Semantics
1. Files in transit are written to disk with a `.part` extension (e.g. `movie.mp4.part`).
2. The receiver saves confirmed bytes periodically to SQLite via `PendingStore`.
3. If disconnected, upon the next `Offer`, the receiver includes `resumes = mapOf(fileId to confirmedBytes)` in `OfferAck`.
4. The sender opens the stream and skips forward using `Begin(fileId, offset = confirmedBytes)`.
5. Once the sender reaches EOF, it emits `End(sha256 = fullFileHash)`.
6. The receiver hashes the entire assembled file on disk from byte 0 to end. Only if the hash strictly matches does it rename `.part` to the final filename.

---

## 🗄️ 6. Storage Management & Compatibility Layers

Storage operations are centralized in [`DestinationManager.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/core/storage/src/main/kotlin/com/fileflow/core/storage/DestinationManager.kt). It transparently navigates three distinct Android storage eras:

1. **Storage Access Framework (SAF Tree URI):** If the user selects a custom folder via the system directory picker, files are written directly through `DocumentFile`.
2. **Android 10+ (API 29+) MediaStore:** Uses `MediaStore.Downloads.EXTERNAL_CONTENT_URI` with `IS_PENDING = 1` while receiving, clearing `IS_PENDING = 0` upon completion.
3. **Legacy Android (API $\le$ 28):** Writes directly to the public Downloads directory (`Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)`).
4. **App Private Fallback:** `context.getExternalFilesDir(null)/recebidos`.

### Duplicate Collision Resolution
Supported policies (`DuplicatePolicy`):
- `RENAME`: Appends an incremental counter, e.g., `document (1).pdf`.
- `OVERWRITE`: Replaces the existing file.
- `SKIP`: Ignores the incoming file without streaming bytes.
- `ASK`: Displays a prompt to the user before accepting the transfer.

---

## 🧪 7. Automated Testing & Verification

The core modules are 100% JVM-based and can be tested without launching an Android emulator or device:

```bash
# Run all unit and integration tests across all modules
./gradlew test

# Run tests specifically for the transport module (real TLS sockets on localhost)
./gradlew :core:transport:test --info

# Run pairing and QR tests
./gradlew :core:pairing:test
```

### Key Automated Tests
- [`TransferEndToEndTest.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/core/transport/src/test/kotlin/com/fileflow/core/transport/TransferEndToEndTest.kt): Spins up an in-memory `IncomingServer` on `127.0.0.1`, generates TLS identities on the fly, connects an `OutgoingTransfer`, transfers multiple files, asserts SHA-256 matches, artificially drops the socket mid-stream, reconnects, tests resumption from intermediate offsets, and verifies final integrity.

---

## ⚠️ 8. Maintenance Guidelines & Anti-Patterns for AI Agents

> [!IMPORTANT]
> **1. Do not introduce reflection-based libraries**
> Never add GSON, Jackson, or reflection-based DI. Use `kotlinx.serialization` with `@Serializable` for JSON messages.

> [!WARNING]
> **2. Preserve binary frame compatibility**
> If modifying `ControlMsg`, always add optional fields with defaults. Never change existing field names or reorder framing bytes without bumping `Protocol.VERSION`.

> [!CAUTION]
> **3. Compose TV Scoping Rules**
> In `ui/tv/TvApp.kt`, ALWAYS use `androidx.tv.material3.*` components (`Button`, `Card`, `Text`, `Surface`). Do NOT mix standard mobile Material 3 buttons or cards into TV composables, as they break D-Pad remote focus traversal.

> [!TIP]
> **4. State Delegation in Compose**
> Be attentive to `remember { mutableStateOf(...) }` vs `rememberSaveable { mutableStateOf(...) }`. When querying `in` sets, remember whether the variable was declared using `by` or `val`: accessing a raw `MutableState<Set<String>>` requires `.value` (e.g. `id in expandedIds.value`).
