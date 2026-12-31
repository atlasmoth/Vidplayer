<p align="center">
  <img src="docs/media/hero-banner.png" alt="Vidplayer — Cinema-grade Android video player with on-device EmbeddingGemma 2 visual search and offline AI voice packs" width="100%" />
</p>

<h1 align="center">Vidplayer</h1>

<p align="center">
  <strong>A flagship, multi-module Android video player with Material 3 Expressive UI, Media3 (ExoPlayer 3), on-device multimodal visual search, and 100% offline speech &amp; AI voice dubbing.</strong>
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-FFB784?style=for-the-badge" alt="Apache 2.0 License" /></a>
  <img src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.5.0" />
  <img src="https://img.shields.io/badge/Material%203-Expressive-CBBFFF?style=for-the-badge&logo=materialdesign&logoColor=141218" alt="Material 3 Expressive" />
  <img src="https://img.shields.io/badge/Media3-1.11.1-3DDC84?style=for-the-badge&logo=android&logoColor=141218" alt="Media3 1.11.1" />
  <img src="https://img.shields.io/badge/On--Device%20AI-EmbeddingGemma%202%20%2B%20Sherpa--ONNX-FFB784?style=for-the-badge" alt="On-Device AI" />
</p>

Built for candybar phones, foldables (including Tabletop/Flex mode), and wide tablets using **Navigation 3**, **ObjectBox HNSW**, **LiteRT-LM**, **Sherpa-ONNX**, **Koin**, **Room**, **Ktor 3**, **WorkManager**, and **Coil 3**.

## Visual Tour

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/media/library-grid.png" alt="Adaptive Material 3 Expressive Library Grid" width="100%" />
    </td>
    <td width="50%" align="center">
      <img src="docs/media/theater-queue.png" alt="Theater Mode with OLED Ambient Glow and Docked Expressive Queue Sidebar" width="100%" />
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/media/ai-hub.png" alt="Smart Visual Search Hub powered by LiteRT-LM EmbeddingGemma 2 and ObjectBox HNSW" width="100%" />
    </td>
    <td width="50%" align="center">
      <img src="docs/media/offline-speech.png" alt="Offline AI Subtitles via Moonshine STT and Live AI Subtitle Dubbing via Gradium Pocket TTS & Kokoro" width="100%" />
    </td>
  </tr>
</table>

## Highlights

### On-Device AI — Visual Search, Speech & Voice Packs (100% Offline)
- **Multimodal Scene & Photo Search (`LiteRT-LM` + `EmbeddingGemma 2`)**: Describe any scene in natural language, pick a photo, tap **Find similar scenes** from a paused video frame, or use Android's **Open with / Share image → Vidplayer** to jump straight to matching timestamps across your entire library. Exact text matches rank strictly ahead of semantic-only hits, and long-press or S Pen hover previews start directly at the matched timestamp.
- **Native C++ HNSW Vector Index (`ObjectBox 5.4.2`)**: Millisecond cosine-similarity graph search over 512-dimensional Matryoshka vectors keyed by **3-point partial SHA-256 content fingerprints** (so identical videos imported across multiple sources share embeddings with zero duplicate indexing) with strict Locked Vault isolation and ref-counted pruning.
- **Two-Stage Thermal-Aware Background Indexing**:
  - **Stage 1 (Fast Pass)**: Batched OpenCL GPU inference over cached disk thumbnails + titles makes large libraries searchable in minutes.
  - **Stage 2 (Pipelined Deep Scenes)**: Multi-threaded keyframe decoding piped into batched GPU inference, with `PowerManager` thermal throttling/cooldown, charging-only option, playback yield, interactive search priority, and **zero-touch incremental auto-indexing** when new videos sync.
  - Both model download and indexing run as chained long-running foreground **WorkManager** jobs (`FOREGROUND_SERVICE_DATA_SYNC`) with live progress notifications and HTTP `Range` resume.
- **Live Smart Collections**: Pin any natural-language prompt (e.g., *"night city drives"*, *"concerts"*) into a self-updating AI collection backed by instant ObjectBox HNSW queries.
- **Exact SHA-256 Duplicate Finder**: Detects 100% byte-identical duplicate video files via file size + 3-point partial SHA-256 with canonical physical-path deduplication so overlapping folders never flag a single file as a duplicate of itself.
- **Automatic AI Visual Scene Chapters**: Automatically detects visual scene transitions from indexed keyframes to populate scrubber chapter ticks on videos without embedded chapters.
- **Offline Auto-Subtitles & Spoken-Word Quote Search (`Moonshine Tiny EN`, 28 MB)**: Transcribe any video offline into synced `.srt` subtitles and automatically embed spoken segments into ObjectBox HNSW so searching a spoken quote jumps to the exact second it was said.
- **Offline AI Subtitle Dubbing & Voice Packs (`Gradium / Kyutai Pocket TTS` + `Kokoro Studio`)**:
  - Live subtitle dubbing with automatic original-audio ducking.
  - Downloadable **Gradium / Kyutai Pocket TTS (93 MB)** with bundled voices and **zero-shot voice cloning** from any 10-second audio/video clip.
  - Downloadable **Kokoro Studio (98 MB)** with 11 natural US & UK male/female narrators.

### Library & Sources
- **Unified Add Folder & All Files Access**: Requests All Files Access (`MANAGE_EXTERNAL_STORAGE`) on **Add folder** and opens an Expressive folder browser for internal storage, Downloads, Movies, DCIM, SD cards, and USB OTG drives (with a system SAF picker fallback), plus **SMB2/SMB3 NAS shares**, **WebDAV servers**, and companion **Vids LAN servers**.
- **Adaptive Grid, List & Detailed List**: Switch views via an Expressive connected toggle group with custom scrollbars, scroll-to-top FABs, Navigation 3 shared-element transitions into the player, visible-first 4× parallel WebP thumbnails, and S Pen / mouse hover or long-press muted live previews (jumping straight to matched timestamps during semantic search).
- **History, Folders, Favorites, Playlists & AppFunctions**: Unified History tab with **All / In Progress** filter chips and one-click clear for search and watch history, conditional Folders tab (auto-hidden when a source has no subfolders), cross-folder playlists, **Jetpack AppFunctions (`1.0.0`)** with Locked Vault protection, and Material 3 Home Screen Widget.
- **Media Inspector, Biometric Vault & Vidplayer Link**: Inspect HDR/codec/bitrate/audio tracks; lock sources behind Fingerprint/Face/PIN with `FLAG_SECURE`; built-in Wi-Fi upload server (`:8765`), JSON backup/restore, and **Vidplayer Link** two-way LAN & Tailscale remote library browsing, remote AI search, playback handoff, and remote control with Vidplayer for macOS.

### Video Player
- **Theater & Fullscreen Modes**: OLED ambient cinema glow in Theater mode, foldable Tabletop split layout, system PiP, Android Live Updates playback notification, and a draggable in-app floating mini player with zero-rebuffer handoff.
- **Expressive Queue Sidebar**: Docked on tablets/foldables and modal on phones, auto-anchored at the active video with search, Locate button, scrollbar, scroll-to-top FAB, and live row previews.
- **Gestures & Pro Scrubbing**: Left vertical brightness scrub, right vertical volume scrub, horizontal seek scrub, double-tap seek/play-pause, **Hold-for-2× Speed**, **Pinch-to-Zoom (`1.0×–4.0×`) & Pan**, and a **5-frame Netflix-style filmstrip scrubber** (touch and S Pen hover).
- **Audio, Subtitles & Power Tools**: Multi-track audio & subtitle switching, online subtitle search, subtitle styling & delay, **Audio Boost (`100%–200%`)**, **Audio Sync Offset**, **5/10-Band EQ + Night Mode DRC**, **Skip Silence**, **Side-by-Side Dual Video**, **A-B Loop**, **MKV/MP4 + AI Scene Chapters**, **Scene Bookmarks**, **Frame Stepping & Lossless PNG Capture**, **Rotation/Mirror**, **GPU Color Controls**, **Per-Folder Profiles**, **Sleep Timer**, **Background Audio**, **Quick MP4 Clip Export (`media3-transformer`)**, and **Google Cast (`media3-cast`)**.

## Module Structure

```text
Vidplayer/
├── app/                     # Application entry, MainActivity (video/image intents), Mini Player, Home Widget
├── build-logic/             # Gradle convention plugins
├── thirdparty/sherpa-onnx/  # Local AAR wrapper for Sherpa-ONNX 2.0.4 (Moonshine STT, Pocket TTS, Kokoro TTS)
├── core/
│   ├── model/               # Pure Kotlin domain models, preferences, vector & speech models
│   ├── designsystem/        # Material 3 Expressive Warm Obsidian theme, adaptive metrics, shared components
│   ├── navigation/          # Navigation 3 Navigator & deep-link matchers
│   ├── data/                # Room DB, ObjectBox HNSW entity, DataStore, SAF/FS/SMB/WebDAV/Vids LAN, Wi-Fi server
│   ├── player/              # ExoPlayer factory, Filmstrip/SeekPreview/AmbientGlow/Chapters/EQ/ClipExport/Cast
│   └── search/              # ObjectBox VectorIndexStore, LiteRT-LM EmbeddingGemma 2, Sherpa-ONNX STT/TTS & AI Dubbing
└── feature/
    ├── library/{api,impl}   # Adaptive library, Smart Collections, Recently Watched sidebar, AI Hub sheet
    ├── player/{api,impl}    # Player screen, gestures, queue sidebar, Tools/Tracks/AI Dub/Cast sheets
    └── sources/{api,impl}   # Sources management, SMB/WebDAV/Vidplayer Link sync, Wi-Fi transfer, Exact Duplicate Finder
```

## Tech Stack
- **Language & Build**: Kotlin `2.5.0`, AGP `9.5.3`, Gradle `9.6.0`, `compileSdk 37.2`, `minSdk 26`
- **UI**: Jetpack Compose + Material 3 Expressive (`compose-bom-alpha`), Adaptive Window Size Classes & Posture
- **Media**: AndroidX Media3 `1.11.1` (`exoplayer`, `ui-compose`, `session`, `transformer`, `effect`, `cast`, `inspector`)
- **On-Device AI & Vector Search**: LiteRT-LM `0.20.1` (`EmbeddingGemma 2 440M`), ObjectBox `5.4.2` (`@HnswIndex`), Sherpa-ONNX `2.0.4` (`Moonshine STT`, `Gradium/Kyutai Pocket TTS`, `Kokoro TTS`)
- **Navigation**: Navigation 3 (`1.3.0-alpha06`) with type-safe `NavKey` deep linking
- **DI & Persistence**: Koin `4.2.2`, Room `2.8.5`, DataStore `1.3.0`, WorkManager `2.12.0`
- **Networking & Images**: Ktor `3.6.2`, OkHttp `5.3.0`, SMBJ `0.13.0`, Coil `3.7.0`

## Building

### Prerequisites
Download the prebuilt `sherpa-onnx-2.0.4.aar` into `thirdparty/sherpa-onnx/` (gitignored):
```bash
mkdir -p thirdparty/sherpa-onnx
curl -L "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar" \
  -o thirdparty/sherpa-onnx/sherpa-onnx-2.0.4.aar
```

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

## License

Licensed under the [Apache License 2.0](LICENSE).
