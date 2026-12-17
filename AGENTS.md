# VidGlass — Permanent Project Rules (`AGENTS.md`)

## Product Identity & Stack
- **Product Name:** VidGlass — native Android glassmorphic video player.
- **Platform & Stack:** Native Android using **Kotlin**, **Jetpack Compose + Material 3** (customized to the VidGlass dark-glass design system), **AndroidX Media3/ExoPlayer**, **Room**, **DataStore**, **Paging 3**, and **Coroutines/Flow**.
- **Target & Minimum SDK:** `compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`.

## Architectural Rules
- Keep architecture modular, clean, and maintainable with strict separation across:
  - `core/` (design system, navigation, formatters/dispatchers)
  - `domain/` (pure models, repository interfaces, use cases)
  - `data/` (Room database, DataStore preferences, MediaStore & SAF scanners, repositories)
  - `playback/` (`MediaSessionService`, `PlaybackController`, custom PCM `VidGlassAudioProcessor`, `AudioEffectController`, subtitles, scrubbing `FrameExtractor`)
  - `security/` (Android Keystore AES-256-GCM Private Vault & biometric lock)
  - `feature/` (screens and ViewModels)
- **Main Thread Safety:** Never perform blocking I/O, MediaStore queries, SAF traversal, thumbnail/frame extraction, crypto, or network requests on the main thread.
- **Single Playback Engine:** Never instantiate multiple playback engines because of Compose recomposition or navigation. Own a single active `ExoPlayer` inside `VidGlassPlaybackService` (`MediaSessionService`) and bind UI screens via an app-scoped `PlaybackController` / `MediaController`.
- **Lifecycle Hygiene:** Always collect UI state lifecycle-aware (`collectAsStateWithLifecycle`) and deterministically release players, audio effects, surfaces, cursors, extractors, and coroutine scopes.

## UI, Design System & Honesty Rules
- Every screen must share the unified VidGlass design system tokens (`VidGlassTheme`, charcoal/obsidian surfaces, warm amber/copper glow, translucent glass panels, subtle borders, legible real-device typography, ≥48dp touch targets, edge-to-edge insets).
- **Zero Fake Controls:** Every visible button, toggle, badge, or list entry must be connected to real implemented behavior or display an explicit, honest disabled/unavailable state. Never leave decorative non-functional controls, fake scan counts, or pre-seeded fake stream URLs.
- **Explicit States:** Every screen must cleanly handle loading, empty, permission-denied, partial-permission, unsupported-file, network-error, and failure states.

## Dependencies & APIs
- Never invent API methods or guess dependency versions. Verify against official Android/Jetpack documentation before adopting APIs.
- Pin all `androidx.media3:*` modules to the **exact same stable version** (`1.11.1`) via `gradle/libs.versions.toml`.
- Keep the dependency list lean; prefer manual DI (`AppContainer`) over heavy code-gen DI frameworks unless genuinely justified.

## Permissions, Storage & Single-Scan Policy
- **Scoped Storage Strictness:** Never request `MANAGE_EXTERNAL_STORAGE`. Never attempt to bypass Scoped Storage or read `Android/data`, `Android/obb`, or private folders belonging to other apps.
- Request only permissions needed for implemented video features (`READ_MEDIA_VIDEO` + `READ_MEDIA_VISUAL_USER_SELECTED` on API 34+, `READ_MEDIA_VIDEO` on API 33, `READ_EXTERNAL_STORAGE` with `maxSdkVersion="32"` on API 26–32). Do not request `READ_MEDIA_IMAGES`. Request `POST_NOTIFICATIONS` only just-in-time when the user activates Background Audio.
- Support optional extra folders strictly through Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) with persisted URI read grants.
- **Single Scan Per Cold Process Launch:** Automatic scanning runs **at most once per cold app process launch** after video access is granted, enforced by the process-scoped `MediaScanCoordinator`. Never repeat automatic scans on Compose recomposition, tab switches, navigation, activity `onResume`, returning from another app, or device rotation.
- Provide a separate explicit user-triggered **Scan Storage Now** action (guarded against concurrent duplicate scans).

## 0%–400% Audio Amplification Policy
- Treat **0%–400%** strictly as **app-level digital audio gain** (`0%` mute, `100%` unity / `0 dB`, `400%` = `4.0×` linear gain / `~+12.04 dB` with soft-knee clipping protection and smooth gain ramping), never as a hardware/system volume override.
- Report platform audio-effect (`LoudnessEnhancer`) availability/failures honestly—never display an active state if an effect failed to initialize.

## Verification & Quality Gates
- Write JVM unit tests for core business logic (scan coordinator single-flight guard, gain math & DSP limiter, URL validation, category/sort logic, vault crypto).
- Run `./gradlew assembleDebug testDebugUnitTest` after each major stage and resolve all compile/test errors.
- Never claim a stage or feature is complete unless implemented and verified by actual command output or emulator inspection.
