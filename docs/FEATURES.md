# VidGlass Features & Known Limitations

## Implemented Features

### 1. First-Launch Permission & Single-Scan Flow (Screen 01)
- Scoped Storage compliant permission workflow across Android 8–16+ (`READ_EXTERNAL_STORAGE` on API 26–32, `READ_MEDIA_VIDEO` on API 33, `READ_MEDIA_VIDEO` + `READ_MEDIA_VISUAL_USER_SELECTED` on API 34+).
- Graceful handling of **Full**, **Partial (Selected Photos/Videos)**, and **Denied** video access states.
- Alternative zero-permission entry points: **Choose Videos** (Android Photo Picker / document picker), **Pick Folder** (Storage Access Framework `ACTION_OPEN_DOCUMENT_TREE`), and **Stream Network Link**.
- Strictly **one automatic scan per cold app process launch** once permission is granted; recomposition, navigation, rotation, and warm resume never re-trigger background scans.

### 2. Local Video Library, Categories, Search & Storage Stats (Screen 02)
- Paginated Room + Paging 3 library grid/list toggle with Coil 3 `VideoFrameDecoder` thumbnails (64 MB disk cache + 15% memory cache).
- Live Storage Scan status card showing total videos, indexed storage size, progress bar, and manual **Scan Now** button (deduplicated against in-flight scans).
- Real-time search across titles and folder paths, category filter pills (`All`, `Camera`, `Downloads`, `Movies`, `Screen Recordings`, `WhatsApp`, `Favourites`), and sort sheet (Date, Name, Size, Duration — ascending/descending).
- Multi-select mode for batch Add to Playlist, Favourite, and Private Vault import, plus Video Details sheet and per-item actions.

### 3. Full-Screen Video Player & Smooth Frame-Preview Scrubbing (Screen 03)
- Single `VidGlassPlaybackService` (`MediaSessionService`) + Compose `ContentFrame` playback engine.
- Portrait, immersive landscape fullscreen (system bars hidden and restored reliably on exit), and per-player **Orientation Lock** without locking the rest of the app.
- Play/pause, previous/next queue navigation, `±10s` skip controls, automatic playback position resume, screen-on (`FLAG_KEEP_SCREEN_ON`) during active playback, and **Up Next** quick switch.
- **Smooth Scrub Preview Engine:** Floating thumbnail popup tracks finger position cleanly within screen bounds (adapting portrait vs. landscape aspect ratios), displays target timestamp and `±delta`, decodes hardware-downscaled frames (`<= 240px` `RGB_565`) asynchronously via `MediaMetadataRetriever.getScaledFrameAtTime` with `75 ms` decode pacing, an OOM/error circuit breaker, and a 6 MB RAM + 32 MB disk LRU cache, committing a single accurate seek on release.
- **Viewport Touch Gestures & Tactile Haptics** (both toggleable in Settings): single tap toggles HUD, double-tap left/right skips `±10s` with tactile pulse and animated icon HUD pill, vertical left drag adjusts window brightness (cleaned up on exit) with step ticks, vertical right drag adjusts 0–400% amplifier volume with mechanical milestone detents (`100%`, `200%`, `300%`, `400%`), and buffered stream progress renders behind the seekbar playhead.

### 4. 0–400% In-App Volume Amplifier & 5-Band Equalizer (Screen 04)
- Radial glassmorphic dial & quick presets: **Mute (0%)**, **Normal (100%)**, **Boost (200%)**, **Max Boost (400% / +12.04 dB)**.
- Synchronized bidirectionally with the Player's volume control and persisted in DataStore across restarts.
- Real-time **5-Band Equalizer** (`60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, `14 kHz`) with `Flat`, `Bass`, `Vocal`, `Cinema`, and persisted `Custom` presets.
- Connected DSP toggles: **Super Bass**, **Speech Booster**, and session-scoped Android **Loudness Enhancer** (honestly probed against `AudioEffect.queryEffects()`).
- Clipping soft-knee limiter + persistent safety warning above 150% gain.

### 5. Network & Public Web Video Playback (Screen 05)
- Direct playback of **HTTPS MP4/WebM/MKV**, **HLS (`.m3u8`)**, **DASH (`.mpd`)**, and **RTSP (`rtsp://`)** streams through the same Media3 player.
- **VLC-Style Public Video Link Resolver (`PublicStreamResolver`):** Off-main-thread HTTPS resolver supporting **Dailymotion** (public metadata + strict-TLS `Host`-first master HLS variant selection), **Internet Archive (`archive.org`)**, **Streamable**, **Vimeo** (public player config), **PeerTube** (`/api/v1/videos/{id}`), public unencrypted direct **YouTube** watch formats (when served without anti-bot verification or cipher obfuscation), and **universal HTML5 video pages** (`<video>` / `<source>`, OpenGraph `og:video`, JSON-LD `contentUrl`, embedded `.m3u8`/`.mpd`/`.mp4`, and 1-hop `<iframe>` embeds).
- Live URL validation and source badge (`Detected: DAILYMOTION`, `ARCHIVE.ORG`, `VIMEO`, `STREAMABLE`, `YOUTUBE`, `HLS`, `DASH`, `HTTPS`, `WEB PAGE`), 1-tap **Switch to HTTPS** helper when cleartext `http://` is pasted, clipboard paste button, and upfront rejection of DRM subscription sites or embedded credentials.
- Room-backed **Recent Streams** history with All/Favourites filter, opt-in **Save to Recent Streams** switch, SHA-256 deduplication, and automatic redaction of secret query parameters (`token`, `sig`, `key`, `auth`, `pass`, `sec`, etc.). Saved `WEB` page entries persist only the canonical page URL + resolved title and re-resolve fresh streams on tap; ephemeral CDN tokens and session headers stay in RAM only.
- Adaptive timeline for live streams (`LIVE` badge + disabled scrub bar) and structured, user-friendly network/HTTP/TLS/anti-bot error states with Retry.

### 6. Folders, Playlists & Optional Private Vault (Screen 06)
- **Folders:** Aggregated real storage buckets + SAF user-granted trees with clip count and total size.
- **Playlists:** Create, rename, delete, reorder/remove clips, and play ordered playlists.
- **Private Vault (Optional):** User-created PIN (`PBKDF2WithHmacSHA256`) + optional Android Biometric/Device Credential unlock; imports encrypted copies into app-private `filesDir/vault/<uuid>.vgv` using Android Keystore AES-256-GCM envelope encryption (64 KiB chunks); plays directly from encrypted chunks in memory with **zero plaintext temp files**, **zero disk preview thumbnails**, **PiP disabled**, and automatic background re-locking.

### 7. Playback Tools, Subtitles, PiP & Background Audio (Screen 07)
- Speed presets (`0.25x`–`2.0x`) with optional **Reset Speed per Video**, non-stretching aspect ratio modes (`Fit`, `Fill`, `16:9`, `4:3`, `21:9` via `ContentScale.Crop`) + `Reset to Fit`.
- Real Media3 audio & embedded subtitle track selection (`TrackSelectionOverride`), external `.srt`/`.vtt` subtitle import (`OpenDocument`) with `-1.5s..+1.5s` timing sync, size (`Small`/`Medium`/`Large`), and color (`White`/`Amber`/`Yellow`/`Cyan`) styling.
- Live hardware/software video decoder telemetry (`AnalyticsListener.onVideoDecoderInitialized`), decoder fallback toggle, **Controls Lock**, **Picture-in-Picture** (API 26–30 & API 31+ auto-enter), and **Background Audio** (requests `POST_NOTIFICATIONS` just-in-time on API 33+ only when toggled ON).

### 8. Deep App Settings (Screen 08)
- Persistent DataStore configuration for scanner filters (`Include Hidden Media`, `Skip Clips Under 5 MB`, `Skip Remote Volumes`), formatted `Last scan` timestamp, user-granted SAF folder list with 1-tap permission revocation (`releasePersistableUriPermission`), `DefaultLoadControl` network buffer profiles (`Low 15s`, `Balanced 50s`, `High 120s`), **Player Gesture Controls** & **Haptic Feedback** toggles, live measured cache size with **Clear Cache** confirmation, **Reset Audio** confirmation, and honest `Device Audio Effect Status` readout.

---

## Known Limitations & Platform Boundaries

1. **Scoped Storage Only (No Unrestricted Filesystem Access):** VidGlass intentionally does **not** request `MANAGE_EXTERNAL_STORAGE` or `READ_MEDIA_IMAGES`. It indexes shared videos exposed by Android `MediaStore` plus any folders the user explicitly grants via Storage Access Framework (`Pick Folder`). Private directories belonging to other apps are inaccessible by Android design.
2. **400% Gain Is App-Level Signal Amplification, Not Hardware Volume:** Values above `100%` amplify decoded PCM up to `4.0x` (`+12.04 dB`) inside VidGlass's Media3 DSP path (with soft-knee limiting) and optional session-scoped `LoudnessEnhancer`. System media volume remains under user/OS control, heavily amplified tracks can still compress/distort on phone speakers, and `LoudnessEnhancer` availability varies by OEM audio HAL (when unavailable, VidGlass transparently falls back to its PCM DSP path and reports `PCM Only`).
3. **Cleartext `http://` Disabled by Security Policy:** `network_security_config.xml` sets `cleartextTrafficPermitted="false"`. Unencrypted `http://` URLs are blocked with a 1-tap `Switch to HTTPS` action.
4. **Network Stream Scrub Thumbnails, DRM & Anti-Bot Limits:** Live/unseekable streams disable scrubbing and show a `LIVE` indicator. Seekable remote streams fall back to a time-only scrub bubble if rapid remote frame extraction is unsupported. VidGlass resolves public, DRM-free video streams only — DRM subscription services (Netflix, Prime Video, Disney+, Hulu, Max), paywalled/login-gated videos, CAPTCHA/anti-bot gates (including YouTube `LOGIN_REQUIRED` bot checks or JS-ciphered streams), and encrypted streams are **not bypassed** and report an honest error message.
5. **Private Vault Copies Without Deleting Originals:** Importing a video into Private Vault creates an encrypted copy inside app-private storage without modifying or deleting the original shared-storage file. Users who want the original removed from public gallery storage should delete it manually via their system gallery/files app. Vault items are excluded from Android Backup, PiP, and disk preview caching.
6. **Codec & Hardware Decoder Coverage:** Playback relies on Android's platform MediaCodec hardware/software decoders via Media3. Exotic codecs (e.g., proprietary Dolby Vision profiles or rare legacy containers not supported by the device's MediaCodec stack) depend on OEM decoder support.
7. **Signing Your Own Fork:** No signing keystore or credentials are ever committed to Git. Published GitHub Releases provide a signed production APK (`VidGlass-v1.2.0.apk`); developers cloning the repository can supply their own gitignored `keystore.properties` (or `VIDGLASS_KEYSTORE_*` environment variables) to sign custom builds.
