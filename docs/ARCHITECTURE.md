# VidGlass Architecture

This document describes the module layout, major subsystems, data flows, and threading/security invariants of VidGlass.

---

## 1. Package Structure

```text
app/src/main/kotlin/com/vidglass/app/
├── MainActivity.kt                  # Single-activity Compose host, edge-to-edge, PiP lifecycle hooks
├── VidGlassApplication.kt           # AppContainer owner, Coil 3 VideoFrameDecoder factory, debug StrictMode
├── di/
│   └── AppContainer.kt              # Manual dependency graph (no reflection DI overhead)
├── core/
│   ├── designsystem/                # VidGlassTheme, GlassCard, GlassPill, AmberGlowBackground, typography/tokens
│   ├── media/                       # ThumbnailCacheManager (Coil 64 MB disk + scrub preview cache control)
│   ├── navigation/                  # Type-safe @Serializable routes + VidGlassNavHost + bottom glass dock
│   └── util/                        # DispatcherProvider, FormattingUtils
├── domain/
│   ├── model/                       # VideoItem, ActivePlaybackState, AudioDspState, PlaybackToolsState, VaultUiState, etc.
│   ├── repository/                  # MediaLibraryRepository, PlaybackSessionGateway, SettingsGateway, StreamHistoryRepository
│   └── usecase/                     # ValidateStreamUrlUseCase (HTTPS/RTSP validation + secret query redaction)
├── data/
│   ├── local/
│   │   ├── db/                      # VidGlassDatabase (Room v4), DAOs, Entities, Migrations (1->2->3->4)
│   │   └── prefs/                   # SettingsDataStore (DataStore Preferences)
│   ├── repository/                  # RoomMediaLibraryRepository, RoomStreamHistoryRepository, DataStoreSettingsGateway
│   ├── scanner/                     # VideoPermissionManager, MediaScanCoordinator, MediaStoreScanner, SafTreeScanner, DeviceStorageStatsProvider
│   └── vault/                       # VaultKeyProvider (Android Keystore), VaultCryptoEngine (VGV1 AES-256-GCM), VaultPinHasher, PrivateVaultRepository
├── playback/
│   ├── VidGlassPlaybackService.kt   # Sole MediaSessionService hosting the single ExoPlayer instance
│   ├── Media3PlaybackController.kt  # MediaController client, tracks, subtitles, resume checkpoints, orientation/fullscreen state
│   ├── VidGlassRoutingDataSource.kt # Routes content://, https://, rtsp://, and vidglass-vault://
│   ├── VaultDataSource.kt           # Streaming chunked AES-256-GCM Media3 DataSource (zero plaintext temp files)
│   ├── BufferProfileConfig.kt       # DefaultLoadControl builder (Low 15s / Balanced 50s / High 120s)
│   ├── PlaybackErrorMapper.kt       # Structured user-facing network & decoder error mapper (zero URL logging)
│   ├── PictureInPictureHelper.kt    # API 26–30 & API 31+ PiP parameter builder (blocked for Private Vault)
│   ├── audio/                       # AudioDspMath, VidGlassAudioProcessor, AudioEffectController, AudioDspEngine
│   ├── scrub/                       # ScrubQuantizer, ScrubPreviewCache, ScrubPreviewEngine
│   └── subtitle/                    # ExternalSubtitleParser (.srt / .vtt cue parser with delay offset)
└── feature/
    ├── VidGlassAppViewModel.kt      # Coordinates UI flows, scan triggers, playback, vault, stream & settings actions
    ├── onboarding/                  # Screen 01: Welcome, permission explanation, Pick Videos, Pick Folder
    ├── home/                        # Screen 02: Local Videos library (Paging 3), search, sort, categories, multi-select
    ├── player/                      # Screen 03: Portrait/Landscape/PiP video player, scrub popup, gestures, subtitles
    ├── audio/                       # Screen 04: 0–400% radial amplifier dial, 5-band EQ, DSP toggles
    ├── stream/                      # Screen 05: Direct network URL input, protocol detection, Recent Streams
    ├── library/                     # Screen 06: Folders, Playlists & Private Vault tabs
    ├── tools/                       # Screen 07: Playback Tools (speed, aspect, tracks, subtitles, decoder, PiP, lock)
    └── settings/                    # Screen 08: Scanner filters, SAF management, buffer profile, cache, privacy
```

---

## 2. Core Data & Control Flows

### 2.1 Permission & Single-Scan Per Cold Launch
```text
MainActivity.onResume / Permission Result
        │
        ▼
VideoPermissionManager (API 26–32 READ_EXTERNAL_STORAGE | API 33 READ_MEDIA_VIDEO | API 34+ + VISUAL_USER_SELECTED)
        │
        ▼
MediaScanCoordinator (process-scoped Mutex + AtomicBoolean hasCompletedAutomaticScan)
        ├── Already scanned this process? ──► No-op (recomposition, navigation, rotation, warm resume never re-scan)
        └── First cold-launch grant / explicit "Scan Now" ──► Dispatchers.IO
                 ├── Reads persisted filters from SettingsDataStore.preferencesFlow.first()
                 ├── MediaStoreScanner (MediaStore.Video.Media, paginated cursor, volume-safe)
                 ├── SafTreeScanner (user-granted DocumentFile trees with persisted URI permissions)
                 ├── Batch upsert + prune stale rows in Room VideoDao
                 └── Updates StorageStats + lastScanTimestampMs
```

### 2.2 Single Media3 Playback Architecture
- **One `ExoPlayer` per process:** Owned exclusively by `VidGlassPlaybackService` (`MediaSessionService`), bound asynchronously by `Media3PlaybackController` via `MediaController.Builder`. Survives Compose recomposition, tab switching, orientation changes, and PiP transitions.
- **Custom Routing DataSource:** `VidGlassRoutingDataSource` inspects URI scheme:
  - `vidglass-vault://` -> `VaultDataSource` (decrypts 64 KiB AES-256-GCM chunks directly into player buffers; fails closed if vault locks).
  - `https://` / `http://` -> `DefaultHttpDataSource` (`15s` connect/read timeouts, cross-protocol redirects; cleartext HTTP blocked at both validator and `network_security_config.xml`).
  - `content://` / `file://` -> `DefaultDataSource` (MediaStore & SAF documents).
  - `rtsp://` -> handled directly by `media3-exoplayer-rtsp`.
- **Resume Persistence:** `Media3PlaybackController` writes playback position checkpoints to `VideoDao` on pause, seek, track switch, and release (clearing resume position once within the final 5% of duration).

### 2.3 Video-Frame Scrub Preview Pipeline
```text
Timeline Drag (Main Thread)
   │ ScrubQuantizer (adaptive 500ms–5s bucket by duration)
   ▼
ScrubPreviewCache L1 (12 MB RAM LruCache, RGB_565) ──► Instant hit (0 ms)
   │ Miss
   ▼
Channel.CONFLATED (non-starving latest-request worker on dedicated HandlerThread)
   ├── L2 Disk Cache (40 MB LRU in cacheDir/scrub_previews; DISABLED for Private Vault)
   └── Media3 FrameExtractor (CLOSEST_SYNC, API 34+ SDR flag) -> MediaMetadataRetriever fallback
```

### 2.4 0–400% App-Level Audio DSP & EQ Pipeline
```text
ExoPlayer Decoded PCM (PCM_16BIT / PCM_FLOAT)
        │
        ▼
VidGlassAudioProcessor (Media3 BaseAudioProcessor, lock-free @Volatile state snapshot)
   ├── 20 ms linear gain ramp (prevents clicks/pops on slider drag)
   ├── 5-Band RBJ Peaking/Shelf Biquad EQ (60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz)
   ├── Super Bass (30 Hz HPF + 85 Hz +4.5 dB shelf) & Speech Booster (110 Hz HPF + 2.2 kHz +4.0 dB peak)
   ├── Linear gain multiplier: 0% = 0.0x, 100% = 1.0x, 400% = 4.0x (+12.04 dB)
   └── C1-smooth tanh soft-knee limiter (clamps output within [-0.995, +0.995] to tame digital clipping)
        │
        ▼
Android AudioTrack (session-scoped audioSessionId)
   └── AudioEffectController attaches LoudnessEnhancer (+350 mB) when enabled & supported by device framework
```

### 2.5 Room Database Schema (Version 4)
| Table | Purpose |
|---|---|
| `videos` | Indexed MediaStore & SAF videos (metadata, category, favourite flag, last playback position, last played time) |
| `playlists` / `playlist_items` | User-created playlists with ordered foreign-key video references |
| `vault_items` | Encrypted Private Vault manifest (`encryptedTitleBlob`, `.vgv` filename, duration/size; zero plaintext titles) |
| `stream_history` | Direct stream history deduplicated by SHA-256 of sanitized URL (sensitive query params stripped before storage) |

### 2.6 Threading & Security Invariants
- Zero main-thread disk I/O or database queries (verified with debug `StrictMode` ThreadPolicy + VmPolicy = 0 violations).
- All `filesDir` and `cacheDir` paths resolved lazily off the Main thread.
- `backup_rules.xml` and `data_extraction_rules.xml` exclude `files/vault/` and `databases/vidglass.db` from Android cloud/device backup.
- Zero raw stream URLs, query tokens, PINs, or vault filenames written to `Logcat`.
