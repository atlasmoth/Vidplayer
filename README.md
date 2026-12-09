# Vidplayer

A modern, multi-module Android video player built in Kotlin with **Material 3 Expressive**, **Media3 (ExoPlayer 3)**, **Navigation 3**, **Koin**, **Room**, **Ktor 3**, **WorkManager**, and **Coil 3**. Designed for candybar phones, foldables (including Tabletop/Flex mode), and wide tablets.

## Highlights

### Library & Sources
- **Multi-Source Media Catalog**: Browse internal storage, **Downloads**, SD cards, USB OTG drives (SAF + direct filesystem), **SMB2/SMB3 NAS shares**, **WebDAV servers**, and companion **Vids LAN servers**.
- **Adaptive Grid & Fast Thumbnails**: Single-pass hardware-scaled WebP thumbnails with visible-first priority, 4x parallel generation, batched Room writes, and automatic retries.
- **Instant Live Previews**: Long-press or hover with an **S Pen / mouse** to trigger debounced muted live previews with horizontal hover scrubbing.
- **Continue Watching, Subfolders, Favorites & Playlists**: Switch between `All`, `Folders` (nested tree with breadcrumbs), `Favorites`, and custom cross-folder `Playlists`, plus a **Continue Watching** shelf and Material 3 **Home Screen Widget**.
- **Media Inspector & File Actions**: Inspect resolution, codec (HEVC/AV1/H.264/VP9), HDR10/HLG/Dolby Vision, FPS, bitrate, and audio tracks; Favorite, Playlist, Share, Rename, or Delete directly.
- **Biometric Folder Vault**: Lock any source behind Fingerprint/Face/PIN with automatic `FLAG_SECURE` privacy shielding.
- **Wi-Fi File Transfer, Storage Analyzer & JSON Backup**: Built-in LAN web upload server (`http://<device-ip>:8765`), duplicate/large-file/broken-entry cleaner, and portable JSON backup/restore.

### Video Player
- **Theater & Fullscreen Modes**: Ambient cinema glow synced to video colors in Theater mode, foldable Tabletop split layout, system PiP, Android Live Updates playback notification, and a **YouTube-style draggable in-app floating mini player** with zero-rebuffer handoff.
- **Expressive Queue Sidebar**: Docked on tablets/foldables and modal on phones, auto-anchored at the active video with search, Locate button, and hover/long-press row previews.
- **Gestures & Pro Scrubbing**: Left vertical brightness scrub, right vertical volume scrub, horizontal seek scrub, double-tap seek/play-pause, **Hold-for-2x Speed**, **Pinch-to-Zoom (`1.0x–4.0x`) & Pan**, and a **5-frame Netflix-style filmstrip scrubber** (works with touch and S Pen hover).
- **Audio & Subtitles**: Multi-track audio switching, embedded/sidecar/external/online subtitle search & styling (size, background opacity, vertical height, delay), **Audio Boost (`100%–200%`)**, live **Audio Sync Offset (`±50ms`)**, **5/10-Band Equalizer + Night Mode DRC**, **Skip Silence**, and preferred languages.
- **Power Tools**: **Side-by-Side Dual Video** comparison mode, **A-B Loop**, **MKV/MP4 Chapters**, **Scene Bookmarks**, **Frame-by-Frame Stepping & Lossless PNG Capture**, **Manual Rotation & Mirror Flip**, **GPU Picture/Color Controls**, **Per-Folder Playback Profiles**, **Sleep Timer**, **Background Audio**, **Quick MP4 Clip Export (`media3-transformer`)**, and **Google Cast (`media3-cast`)** with automatic LAN HTTP Range streaming for local/USB files.

## Module Structure

```text
Vidplayer/
├── app/                     # Application entry, MainActivity, Floating Mini Player, Home Widget
├── build-logic/             # Gradle convention plugins
├── core/
│   ├── model/               # Pure Kotlin domain models & preferences
│   ├── designsystem/        # Material 3 Expressive theme, adaptive/tabletop metrics, shared UI
│   ├── navigation/          # Navigation 3 Navigator & deep-link matchers
│   ├── data/                # Room DB, DataStore, SAF/FS/SMB/WebDAV scanners, Wi-Fi server, Backup, WorkManager
│   └── player/              # ExoPlayer factory, Filmstrip/SeekPreview/AmbientGlow/Chapters/EQ/ClipExport/Cast
└── feature/
    ├── library/{api,impl}   # Adaptive library grid, Continue Watching, Folders, Playlists, Media Info
    ├── player/{api,impl}    # Player screen, gestures, queue sidebar, Tools/Tracks/Cast sheets
    └── sources/{api,impl}   # Sources management, SMB/WebDAV/Vids dialogs, Wi-Fi transfer, Storage Analyzer, Settings
```

## Tech Stack
- **Language & Build**: Kotlin `2.5.0`, AGP `9.5.3`, Gradle `9.6.0`, `compileSdk 37.2`, `minSdk 26`
- **UI**: Jetpack Compose + Material 3 Expressive (`compose-bom-alpha`), Adaptive Window Size Classes & Posture
- **Media**: AndroidX Media3 `1.11.1` (`exoplayer`, `ui-compose`, `session`, `transformer`, `effect`, `cast`, `inspector`)
- **Navigation**: Navigation 3 (`1.3.0-alpha06`) with type-safe `NavKey` deep linking
- **DI & Persistence**: Koin `4.2.2`, Room `2.8.5`, DataStore `1.3.0`, WorkManager `2.12.0`
- **Networking & Images**: Ktor `3.6.2`, OkHttp `5.3.0`, SMBJ `0.13.0`, Coil `3.7.0`

## Building

### Debug APK
```bash
./gradlew :app:assembleDebug
```

### Signed Release AAB
Create a local `keystore.properties` in the repo root (gitignored):
```properties
storeFile=vidplayer-release.jks
storePassword=your-store-password
keyAlias=vidplayer
keyPassword=your-key-password
```
Then build the bundle:
```bash
./gradlew :app:bundleRelease
```
