<p align="center">
  <img src="docs/assets/banner-hero.jpg" alt="VidGlass — Glassmorphic Native Android Video Player" width="100%" />
</p>

<h1 align="center">VidGlass</h1>

<p align="center">
  <strong>A native glassmorphic Android video player built with Kotlin, Jetpack Compose, and AndroidX Media3 / ExoPlayer.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026–36)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.3.21" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Media3%20%2F%20ExoPlayer-1.11.1-F97316?style=for-the-badge" alt="Media3 1.11.1" />
  <img src="https://img.shields.io/badge/Unit%20Tests-66%2F66%20Passing-22C55E?style=for-the-badge&logo=junit5&logoColor=white" alt="66/66 Unit Tests Passing" />
  <img src="https://img.shields.io/badge/Android%20Lint-0%20Errors-22C55E?style=for-the-badge" alt="0 Lint Errors" />
</p>

<p align="center">
  <a href="https://github.com/TASIN8787/VidGlass/releases/latest"><strong>⬇ Download VidGlass v1.2.0 APK (Android 8.0+)</strong></a>
  &nbsp;•&nbsp;
  <a href="#live-8-screen-showcase">Screenshots</a>
  &nbsp;•&nbsp;
  <a href="docs/FEATURES.md">Features & Limitations</a>
  &nbsp;•&nbsp;
  <a href="docs/ARCHITECTURE.md">Architecture</a>
  &nbsp;•&nbsp;
  <a href="docs/TESTING.md">QA & Testing</a>
</p>

---

**VidGlass** pairs an obsidian-charcoal and warm-amber glassmorphic interface across eight dedicated screens with a single lifecycle-managed **AndroidX Media3** playback engine, Scoped Storage media indexing (strictly one automatic scan per cold launch), responsive video-frame scrub previews, a real **0–400% in-app audio amplifier + 5-band equalizer**, network streaming for both direct streams (**HTTPS / HLS / DASH / RTSP**) and public web video links (**Dailymotion, Archive.org, Streamable, Vimeo, PeerTube, HTML5 video pages**), and an optional **AES-256-GCM Keystore-backed Private Vault**.

<p align="center">
  <img src="docs/assets/feature-showcase-banner.jpg" alt="VidGlass Core Features: Live Scrub Previews, 400% Audio Boost, Network Streams, Private Vault" width="100%" />
</p>

---

## Download & Install on Android Devices

Grab the latest signed production release from [**GitHub Releases (v1.2.0)**](https://github.com/TASIN8787/VidGlass/releases/latest):

| APK Artifact | Package ID | Size | Build Type | Notes |
|---|---|---:|---|---|
| **`VidGlass-v1.2.0.apk`** | `com.vidglass.app` | `3.74 MB` | **Production Release (Signed, R8-minified, non-debuggable)** | **Recommended for all Android 8.0+ devices.** Enable *Install unknown apps* and tap to install. *(If you previously installed an older `v1.0.x`/`v1.1.0` debug-test build, you can uninstall the older test build after installing `v1.2.0`.)* |

---

## Live 8-Screen Showcase

All screens below were captured directly from the live VidGlass build running on Android 16 (`Pixel 9` AVD):

<p align="center">
  <img src="docs/assets/screens-showcase.jpg" alt="VidGlass Live 8-Screen Android Showcase" width="100%" />
</p>

### Individual Live Screenshots

| 01 • Welcome & Permissions | 02 • Local Videos & Scan | 03 • Video Player | 04 • 400% Audio Amplifier |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-welcome-onboarding.png" alt="Welcome and Scoped Storage Permissions" width="210" /> | <img src="docs/screenshots/02-local-videos-library.png" alt="Local Videos Library and Now Playing Dock" width="210" /> | <img src="docs/screenshots/03-video-player-portrait.png" alt="Media3 Video Player Portrait" width="210" /> | <img src="docs/screenshots/04-volume-amplifier-400.png" alt="400% Volume Amplifier and 5-Band EQ" width="210" /> |

| 05 • Direct Network Stream | 06 • Folders & Private Vault | 07 • Playback Tools & PiP | 08 • Deep App Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/05-network-stream.png" alt="Network Stream URL Input and History" width="210" /> | <img src="docs/screenshots/06-folders-library-vault.png" alt="Folders, Playlists and Private Vault" width="210" /> | <img src="docs/screenshots/07-playback-tools.png" alt="Playback Tools, Speed, Aspect, Subtitles, PiP" width="210" /> | <img src="docs/screenshots/08-app-settings.png" alt="Deep Settings and Scanner Configuration" width="210" /> |

### Playback Highlights (Live Scrub Previews, HLS Subtitles & Immersive Landscape)

| Live Scrub Frame Preview | Live Apple HLS + Subtitles | Immersive Landscape Fullscreen |
| :---: | :---: | :---: |
| <img src="docs/screenshots/03c-scrub-frame-preview.png" alt="Live Video-Frame Scrubbing Preview Popup" width="220" /> | <img src="docs/screenshots/05b-hls-live-subtitles.png" alt="Live HLS Stream with Embedded Subtitles" width="220" /> | <img src="docs/screenshots/03b-video-player-landscape.png" alt="Immersive Fullscreen Landscape Playback" width="380" /> |

---

## Core Highlights

- **Tactile Haptics & Spring Micro-Interactions:** Native SDK-aware Android haptics (`VidGlassHaptics` with watch-crown detents at `0% / 100% / 200% / 300% / 400%` volume, `0 dB` EQ center notch, `0.0s` subtitle sync, directional switch clicks, and double-tap skip pulses, toggleable in Settings), GPU-only spring press scaling, active slider thumb halos, buffered stream progress track, and animated gesture HUD pills.
- **Marathon Multi-Hour Smoothness:** Production R8-minified release build (`3.74 MB`, ~`54 MB` PSS), isolated `PlaybackProgressState` (zero full-tree recompositions during fullscreen viewing), `250 ms` debounced DataStore DSP writes, cached GPU glow shaders (`drawWithCache`), 100-item Binder-safe queue windowing, automatic `MediaController` reconnect after long idle pauses, `320×200` Coil video thumbnails, and aggressive `onTrimMemory` cache trimming.
- **Scoped Storage Compliant & Single-Scan Per Launch:** Requests only video permissions (`READ_MEDIA_VIDEO` + `READ_MEDIA_VISUAL_USER_SELECTED` on Android 14+, `READ_EXTERNAL_STORAGE` with `maxSdkVersion="32"` on Android 8–12) plus optional SAF **Pick Folder** — never `MANAGE_EXTERNAL_STORAGE`. Runs strictly **one automatic scan per cold app process launch**.
- **Single Media3 Engine (`MediaSessionService`):** One `ExoPlayer` instance survives recomposition, navigation, orientation changes, and Picture-in-Picture with `±10s` skips, playback resume, non-stretching aspect modes, hardware/software decoder telemetry, and viewport touch gestures.
- **Responsive Scrub Preview Engine:** Hardware-downscaled `MediaMetadataRetriever.getScaledFrameAtTime` (`OPTION_CLOSEST_SYNC`, `<= 240px` `RGB_565`) with a 6 MB RAM + 32 MB disk LRU cache (disabled on Private Vault), `75 ms` decode pacing, OOM/error circuit breaker, and aspect-adaptive vertical/landscape preview cards.
- **Real 0–400% App-Level Volume Amplifier & 5-Band EQ:** Custom Media3 `BaseAudioProcessor` (`VidGlassAudioProcessor`) applying smooth 20 ms gain ramps up to `4.0×` (`+12.04 dB`), `tanh` soft-knee clipping protection, 5-band RBJ biquad EQ (`60 Hz`–`14 kHz`), Super Bass, Speech Booster, and session-scoped Android `LoudnessEnhancer`.
- **Network & Public Web Video Streaming:** Plays both direct media links (**HTTPS MP4/WebM/MKV**, **HLS `.m3u8`**, **DASH `.mpd`**, **RTSP**) and public, DRM-free video pages (**Dailymotion, Internet Archive, Streamable, Vimeo public, PeerTube, and universal HTML5 `<video>` / OpenGraph `og:video` / JSON-LD / 1-hop `<iframe>` pages**) via an off-main-thread `PublicStreamResolver`. Enforces HTTPS-only resolution (`cleartextTrafficPermitted="false"`), keeps ephemeral CDN tokens & cookies in RAM only (persisting canonical URLs), and never bypasses DRM, paywalls, logins, or anti-bot gates.
- **AES-256-GCM Private Vault:** Optional PIN + Biometric encrypted container (`filesDir/vault/<uuid>.vgv`) backed by Android Keystore. Decrypts 64 KiB chunks directly into ExoPlayer memory with **zero plaintext temp files**, **PiP disabled**, and automatic background locking.

---

## Tech Stack & Requirements

| Tool / SDK | Verified Version |
|---|---|
| JDK / Android Studio JBR | Java 17 |
| Gradle Wrapper / AGP | `9.5.0` / `9.3.3` |
| Kotlin / KSP | `2.3.21` / `2.3.6` |
| `compileSdk` / `targetSdk` / `minSdk` | `37` / `36` / `26` (Android 8.0+) |
| AndroidX Media3 (unified) | `1.11.1` (ExoPlayer, HLS, DASH, RTSP, Session, UI Compose, Inspector, FrameExtractor) |
| Room / Paging 3 / DataStore / Coil 3 | `2.8.5` (schema v4) / `3.5.3` / `1.3.0` / `3.6.0` |

---

## Build, Test & Run Locally

Ensure `JAVA_HOME` points to JDK 17 (e.g., Android Studio's JBR) and `ANDROID_HOME` points to an Android SDK with Platform 36/37 installed.

### Windows (PowerShell)
```powershell
$env:JAVA_HOME = "$env:LOCALAPPDATA\Programs\Android\android-studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

# Run all 66 JVM unit tests across 15 suites
.\gradlew.bat testDebugUnitTest --console=plain

# Run Android Lint static analysis (0 errors)
.\gradlew.bat lintDebug --console=plain

# Build Debug APK (com.vidglass.app.debug)
.\gradlew.bat assembleDebug --console=plain

# Install Debug APK directly onto connected Android device/emulator
.\gradlew.bat installDebug --console=plain

# Build Production Release APK (signed automatically if gitignored keystore.properties is present)
.\gradlew.bat assembleRelease --console=plain
```

### macOS / Linux
```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --console=plain
```

---

## Creating a Signed Release Build

No signing keystore or credentials are stored in this repository. To sign your own release build for physical distribution or Play Console upload:

1. **Generate a release keystore** (store safely outside Git):
   ```bash
   keytool -genkeypair -v -keystore vidglass-release.jks -alias vidglass \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. **Sign via Gradle `signingConfigs`** using a gitignored `keystore.properties` (or environment variables), **or** sign `VidGlass-v1.0.0-release-unsigned.apk` directly:
   ```bash
   apksigner sign --ks vidglass-release.jks --out VidGlass-v1.0.0-release-signed.apk \
     app/build/outputs/apk/release/app-release-unsigned.apk
   apksigner verify --print-certs VidGlass-v1.0.0-release-signed.apk
   ```

---

## Documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Clean package architecture, playback/DSP/scrub/vault pipelines, Room v4 schema, and security invariants.
- [docs/FEATURES.md](docs/FEATURES.md) — Complete feature inventory and honest Android platform limitations.
- [docs/TESTING.md](docs/TESTING.md) — Automated unit tests (66/66), Android Lint results, live emulator QA verification, and physical-device test checklist.
