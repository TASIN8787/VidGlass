# VidGlass Testing & Verification Report

## 1. Automated JVM Unit Tests

Command executed:
```powershell
.\gradlew.bat testDebugUnitTest --console=plain
```

**Result:** **66 / 66 passed** (`0` failures, `0` errors, `0` skipped).

| Test Suite | Tests | Coverage |
|---|---:|---|
| `AppFoundationModelsTest` | 3 | Domain models, formatting helpers, default states |
| `Stage2PlaybackAndFilterTest` | 5 | Category filtering, search matching, sorting, playback state contracts |
| `VideoPermissionManagerTest` | 3 | Scoped Storage permission matrix across API 26–32, API 33, API 34+ |
| `MediaScanCoordinatorTest` | 5 | Single automatic scan per process, concurrency deduplication, manual scan |
| `MediaScannerLogicTest` | 4 | Folder bucketing, category inference, `<5 MB` & hidden-media filters |
| `VaultCryptoEngineTest` | 5 | `VGV1` chunked AES-256-GCM encryption, random-access seek reads, tamper rejection |
| `VaultSecurityPolicyTest` | 4 | PBKDF2 PIN hashing, lockout backoff, auto-lock lifecycle policy |
| `ScrubQuantizerTest` | 4 | Adaptive bucket intervals (500ms–5s), clamp bounds, cache-key generation |
| `VidGlassAudioProcessorTest` | 8 | 0–400% gain math, `tanh` soft-knee clipping ceiling, 20ms ramp, 5-band RBJ EQ, Super Bass & Speech Booster frequency response |
| `ValidateStreamUrlUseCaseTest` | 10 | Direct HTTPS/HLS/DASH/RTSP & public web video detection (Dailymotion, Archive.org, YouTube, generic pages), DRM site & cleartext HTTP rejection, credential blocking, secret query stripping |
| `PublicStreamResolverTest` | 3 | Dailymotion metadata & best-bandwidth HLS variant selection, Internet Archive / Vimeo / Streamable / PeerTube / HTML5 `<video>` / OpenGraph / JSON-LD extraction, YouTube `LOGIN_REQUIRED` & cipher honesty |
| `PlaybackErrorMapperTest` | 2 | HTTP 401/403/404/410/5xx, DNS, timeout, TLS mapping with zero URL leakage |
| `PlaybackPolicyAndErrorTest` | 6 | Resume threshold policy, seek bounds, 90°/270° rotation dimension normalization, portrait vs. landscape fullscreen orientation policy, playback error formatting |
| `ExternalSubtitleParserTest` | 3 | `.srt` & `.vtt` cue parsing, overlapping/malformed block resilience, delay offset |
| `BufferProfileConfigTest` | 1 | `DefaultLoadControl` Low / Balanced / High buffer profile mapping |

---

## 2. Static Analysis & Build Verification

Commands executed:
```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleRelease --console=plain
```

| Check | Status | Details |
|---|---|---|
| Kotlin Debug & Release Compile | **PASS** | 0 errors, 0 compiler warnings |
| Android Lint (`lintDebug`) | **PASS** | **0 errors**, 22 informational warnings (newer dependency version notices & KTX `.toUri()` hints) |
| Release Vital Lint (`lintVitalRelease`) | **PASS** | 0 fatal/vital issues |
| R8 Minification & Signed Release Build (`assembleRelease`) | **PASS** | `app-release.apk` = **3.74 MB** (`3,916,993 bytes`), v2+v3 4096-bit RSA verified via `apksigner`, `debuggable = false` |
| Manifest & `aapt2 dump badging` Audit | **PASS** | `com.vidglass.app` v1.2.0 (`versionCode=4`), `targetSdk=36`, non-debuggable, zero `MANAGE_EXTERNAL_STORAGE`, zero `READ_MEDIA_IMAGES`, `VidGlassPlaybackService` `exported="false"` |
| Production Fake-Data Check | **PASS** | Zero preview/sample/stub repositories in `app/src/main` |

---

## 3. Emulator Verification Matrix (`Pixel_9_API_36`, Android 16 / API 36)

All live runtime checks below were executed on the `Pixel_9_API_36` AVD with real local H.264 MP4 files (`Movies/`, `Camera/`, `Download/`), live public HTTPS/HLS test streams, and verified via screenshots + `adb logcat` + `dumpsys`:

| Area | Verification Case | Result | Evidence / Measured Outcome |
|---|---|---|---|
| **Permissions & Onboarding** | Revoke `READ_MEDIA_VIDEO` and cold launch | **PASS** | Renders Welcome / Permission screen cleanly; 0 crashes |
| **Single-Scan Invariant** | Cold launch -> 4-tab nav -> playback -> rotation -> background -> warm resume | **PASS** | Logcat `VidGlassScan`: strictly 1 pass (`autoRuns=1, manualRuns=0`) |
| **Manual Scan** | Tap **Scan Now** after initial launch | **PASS** | Executes deduplicated manual pass (`autoRuns=1, manualRuns=1`) |
| **Local Library & Thumbnails** | Cold launch with real local MP4s + persisted `<5 MB` filter | **PASS** | Coil `VideoFrameDecoder` renders real video frames; `<5 MB` filter applied on first cold pass (`4 -> 2` clips) |
| **Private Vault** | Setup PIN -> import encrypted `.vgv` -> unlock -> live playback -> background auto-lock | **PASS** | Plays directly from AES-256-GCM chunks; 0 plaintext temp files on disk |
| **Scrub Frame Preview** | Drag timeline across paused & playing MP4 | **PASS** | Floating popup renders decoded video frame + `±delta` over untouched paused surface; commits accurate seek on release |
| **0–400% Amplifier & EQ** | Dial `0% -> 100% -> 400%`, Custom EQ, Loudness Enhancer, cold restart | **PASS** | `LoudnessEnhancer attached to session=193 enabled=true gainMb=350`; persists `400% • Custom EQ` across cold restart; synced with Player |
| **Direct & Public Web Streams** | Cleartext HTTP blocked; DNS error + Retry; HTTPS MP4; Apple HLS (`master.m3u8`); **Dailymotion (`dailymotion.com/video/xby9nze`)** including vertical fullscreen; **Internet Archive (`archive.org/details/BigBuckBunny_124`)** | **PASS** | Both Dailymotion (720p vertical HLS) & Archive.org (Big Buck Bunny MP4) resolved off-main-thread and played live decoded frames smoothly; Room v4 persists canonical URLs only; **0 secret token/cookie leaks** in `logcat` or `vidglass.db` |
| **Playback Tools, Subtitles & PiP** | 1.50x speed, 16:9 crop, embedded HLS subtitles (Large Yellow), PiP (`mode=pinned`), Controls Lock, PiP restore | **PASS** | Subtitles render in Player and inside floating Android PiP window; seamless restore at `02:26 / 10:00` |
| **Settings & Gestures** | Clear Cache (`42 KB -> 0 B`), vertical right drag volume HUD (`333% • +10.4 dB`), SAF management | **PASS** | Cache cleared without touching `/sdcard/Movies/*.mp4`; Settings persisted across cold launch |
| **Production R8 Release & Marathon Stability** | Install signed `VidGlass-v1.2.0.apk` (`com.vidglass.app`), cold launch, Library, Settings (`Haptic Feedback` + `v1.2.0`), live Dailymotion HLS, 373% Radial Dial, Playback Tools | **PASS** | Cold start `1.37s`; **`TOTAL PSS: 53.7 MB`**, `Java Heap: 17.3 MB`, `Native Heap: 16.5 MB`, `Activities: 1`, `ViewRootImpl: 1`; **0 crashes** under full R8 minification |
| **Launcher Icon & Branding** | Pixel App Drawer inspection after `installDebug` | **PASS** | Custom obsidian charcoal + frosted amber glass play adaptive icon rendered cleanly |

---

## 4. Recommended Physical-Device Test Checklist

Before publishing a signed release build, verify on at least two physical Android devices (e.g., Android 10–12 API 29–31 and Android 14–16 API 34–36):

1. **Android 14+ Partial Photo/Video Access:** Select `"Select photos and videos"` in the system permission dialog, choose 2 clips, confirm only those 2 clips appear, and test adding an extra folder via **Pick Folder** (SAF).
2. **Real Speaker / Bluetooth / Wired Headset Audio:** Test `0%`, `100%`, `200%`, and `400%` gain plus `Super Bass`, `Speech Booster`, and `Loudness Enhancer` across device speakers and Bluetooth audio (confirm smooth volume ramp with no clicks and clean Bluetooth disconnect pause via `setHandleAudioBecomingNoisy(true)`).
3. **High-Resolution Local Video (4K 60fps / HDR10):** Verify hardware MediaCodec decoder selection in Playback Tools, smooth scrub preview frame extraction without playback stutter, and thermal/memory stability.
4. **Biometric Private Vault Unlock:** Test fingerprint / face / device PIN prompt on hardware with enrolled biometrics and confirm instant lock when switching apps.
5. **Signed Release Smoke Test:** Sign `app-release-unsigned.apk` with your release keystore, install on device, and verify Navigation routes, Room migrations, Media3 streaming, and Private Vault decryption work identically under R8 minification.
