<div align="center">

# VetroWave

**A modern YouTube Music client for Android crafted with colorless 3D Liquid Glass optics, fluid gesture physics, dynamic album-art theming, and a Rust-powered InnerTube engine.**

<p>
  <a href="https://github.com/joshipriyanshu91-ai/VetroWave/releases"><img src="https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Platform: Android"></a>
  <a href="https://github.com/joshipriyanshu91-ai/VetroWave/blob/main/LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue?style=for-the-badge" alt="License: MIT"></a>
  <a href="https://github.com/joshipriyanshu91-ai/VetroWave/releases"><img src="https://img.shields.io/badge/Release-v1.0.0-F97316?style=for-the-badge&logo=github" alt="Latest Release v1.0.0"></a>
  <img src="https://img.shields.io/badge/Stack-Kotlin%20%C2%B7%20Compose%20%C2%B7%20Rust-7C3AED?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin, Jetpack Compose, Rust">
  <img src="https://img.shields.io/badge/iOS-Coming%20Soon-111827?style=for-the-badge&logo=apple&logoColor=white" alt="iOS Coming Soon">
</p>

</div>

---

## About the Project

**VetroWave** began as an effort to bring a clean, desktop-class YouTube Music experience natively to Android — inspired by [ytms](https://github.com/kasvith/ytms) on macOS and extensively re-engineered from the ground up with **Jetpack Compose**, **Media3 ExoPlayer**, and a compiled **Rust InnerTube + JNI core**.

Every surface, transition, and control was iterated around three design goals:
1. **True Colorless 3D Liquid Glass:** Navigation bars, mini players, buttons, sheets, and lyric capsules stay crystal clear and un-tinted so your album art and aurora backdrops shine right through with double-bevel highlights, convex top meniscus glints, and crisp optical rims.
2. **Fluid, Tactile Motion:** Physics-based morphing crystal droplet lenses (`LiquidGlassMorphPillBar`) react to both single taps and continuous horizontal finger dragging across the bottom dock, header action pill, Now Playing tabs, and `Song / Video` toggle.
3. **Zero Compromise Streaming & Privacy:** High-efficiency Opus/AAC playback, background video pre-buffering for lag-free audio-to-video switching, offline HTTP-range resumable downloads, and hardware-backed `AndroidKeyStore` encryption for Google session cookies.

---

## Liquid Glass & Dynamic UI Showcase

<div align="center">
  <img src="screenshots/demo.gif" alt="VetroWave Liquid Glass Animation Demo" width="320" />
  <br />
  <sub>Interactive 3D Liquid Glass morphing lens, real-time tab transitions, and living aurora backdrops captured live on Android (also available as full HD video in <a href="screenshots/demo.mp4">screenshots/demo.mp4</a>).</sub>
</div>

---

## HD Screenshots Gallery

<table>
  <tr>
    <td align="center" width="25%">
      <img src="screenshots/home.png" alt="Home Screen" width="220" /><br />
      <b>Home</b><br />
      <sub>Minimalist greeting, morphing header capsule, 4-row Quick Picks & floating glass dock</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshots/explore.png" alt="Explore Screen" width="220" /><br />
      <b>Explore</b><br />
      <sub>New releases, charts, moods &amp; genres, trending shelves &amp; sliding pill lens</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshots/library.png" alt="Library Screen" width="220" /><br />
      <b>Library &amp; Offline</b><br />
      <sub>Synced playlists, Liked songs, Albums, Artists, History &amp; resumable Downloads</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshots/search.png" alt="Search Screen" width="220" /><br />
      <b>Search &amp; Voice Lyrics</b><br />
      <sub>Colorless glass cards, category filters, URL resolution &amp; voice/lyrics search</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="screenshots/now-playing.png" alt="Now Playing Screen" width="220" /><br />
      <b>Now Playing</b><br />
      <sub>Sculpted 3D Play/Pause crystal sphere, dynamic colors &amp; Up Next queue sheet</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshots/lyrics.png" alt="Synced Lyrics" width="220" /><br />
      <b>Synced Lyrics</b><br />
      <sub>LRCLib &amp; YouTube Music timed lyrics with tap-to-seek &amp; Resume Sync pill</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshots/video_player.png" alt="Video Playback Mode" width="220" /><br />
      <b>Video Mode &amp; Gear Controls</b><br />
      <sub>Seamless Song-to-Video switch with live Quality &amp; Speed gear selector</sub>
    </td>
    <td align="center" width="25%">
      <img src="screenshots/appearance.png" alt="Appearance & Settings" width="220" /><br />
      <b>Appearance &amp; Themes</b><br />
      <sub>27 Aura/Dark/Light presets, Full-Spectrum Light Color Picker &amp; Glass controls</sub>
    </td>
  </tr>
</table>

---

## Complete Feature Breakdown

### Visuals & 3D Liquid Glass UI
- **iOS 26/27-Style Optical Liquid Glass:** `LiquidGlassContainer` renders colorless translucent glass using convex top meniscus sheen (`Brush.verticalGradient`), bright diagonal light-catching borders, and inner recessed shadow bevels across `Clear`, `Frosted`, and `Solid` modes.
- **Physics Morphing Droplet Pill (`LiquidGlassMorphPillBar`):** Powers the **4-tab bottom navigation bar** (`Home`, `Explore`, `Library`, `Search`), the **top-right 3-action capsule** (`Refresh`, `Appearance`, `Profile`), Now Playing's **4-tab strip** (`Up Next`, `Lyrics`, `Comments`, `Related`), and the **Song / Video** switch. Tap or slide your finger horizontally to lift and expand the crystal droplet with chromatic bottom caustic dispersion and optical icon magnification.
- **Customizable Material Controls:** Live sliders for **Glass Opacity (`0%–100%`)** and **Glass Specular Clarity (`0%–100%`)**, plus switchable **Floating Pill** or **Compact Strip** mini-player bar layouts.
- **Minimal Editorial Home & Glass Queues:** 4-row horizontal `Quick Picks` shelves (`CompactHomeTrackRow`), borderless `"See all ›"` navigation, and unified glass containers with hairline dividers for `Up Next` and search suggestions.

### Dynamic Album-Art & Full-Spectrum Theming
- **Match Song Album Art:** Extracts primary, secondary, and deep base tones from each song's cover art via HSL scoring (`extractPaletteFromArtworkUrl`) to shift the 3-point aurora backdrop smoothly on every track change.
- **27 Curated Theme Presets:**
  - **9 Aura Gradient Themes:** *Ember Spectrum*, *Arctic Horizon*, *Cobalt Cloud*, *Neon Prism*, *Prismatic Mist*, *Indigo Sunset*, *Solar Eclipse*, *Prism Ridges*, *Citrine Ocean*.
  - **Classic Dark & Light Suites:** 11 Dark themes (*VetroWave Classic*, *Golden Gate*, *Deep Navy*, *Violet Dusk*, *Emerald Night*, etc.) and 7 Light themes (*Sakura Pink*, *Pure Frost*, *Sky White*, *Lavender Mist*, *Peach Silk*, *Mint Breeze*, *Rose Quartz*).
- **Full-Spectrum Light & Custom Color Palette (`FullSpectrumColorPicker`):** Pick **any** color across an interactive 2D Saturation × Brightness canvas and 360° Hue bar. Choose **`Auto Light`** to automatically derive balanced primary, secondary, and silky pastel Light backdrop stops from any color, or fine-tune **`Primary`**, **`Secondary`**, and **`Backdrop`** individually.

### Audio, Video & Synced Lyrics Engine
- **Media3 ExoPlayer + Background Service:** Hardware-accelerated Opus, AAC, and HLS playback managed by `PlaybackService` (`MediaSessionService`) with lockscreen/notification controls, Bluetooth/headset media key forwarding, audio focus handling (`USAGE_MEDIA`), and automatic stop + notification dismissal when closing the app from Recents (`onTaskRemoved`).
- **Lag-Free Song ↔ Video Switching:** Caches resolved audio/video stream manifests in memory, prefetches video streams in the background after track start, and pre-buffers video streams via a muted staging `ExoPlayer` backed by a shared **96 MB `SimpleCache`** (`StreamCacheProvider`) so music continues uninterrupted until exact-timestamp handover.
- **Video Settings Gear Menu:** Tap the gear icon on the video viewport (or top toolbar) to adjust **Playback Speed** (`0.5x`, `0.75x`, `1.0x`, `1.25x`, `1.5x`, `1.75x`, `2.0x` with `-` / `+` steppers) and **Video Quality** (`Auto`, `1080p`, `720p`, `480p`, `360p`, or any resolution discovered in the HLS track group).
- **Synced Lyrics (`LRCLib` & YouTube Music):** Auto-scrolling timed lyrics (`Auto`, `LRCLib`, or `YouTube Music` source selector + `Small`, `Medium`, `Large` text sizes) with a luminous glass capsule around the active line, automatic scroll pause on touch with a **`Resume Sync`** pill, and tap-any-line time seeking.
- **Interactive Comments & Related:** Read top YouTube comments with tappable **`Jump MM:SS`** timestamp pills that seek playback directly, browse Related shelves/mixes, and toggle **Autoplay** radio queues.

### Library, Offline Downloads & Smart Search
- **Resumable Offline Downloads (`DownloadRepository`):** Save songs locally as `.webm` (Opus) or `.m4a` (AAC) with full **Pause**, **Resume** (via HTTP `Range` / `206 Partial Content` `.part` files), **Cancel**, **Retry**, and **Delete** controls directly in Now Playing and **Library › Downloads**. Offline files are played automatically without network dependency.
- **Google Account Sync & Security:** In-app WebView Google sign-in persists session cookies encrypted with **Android Keystore (`AES-256-GCM`)** (`AndroidSecureVault`). Supports multi-channel switching, Liked Songs, Playlists, Albums, Artists, sorting (`Recently saved`, `A to Z`, `Z to A`), Playback History (with item removal), Like/Dislike rating, and Channel Subscriptions.
- **Voice & Lyrics Song Search + URL Handling:** Dedicated filters (`All`, `Songs`, `Videos`, `Albums`, `Artists`, `Playlists`, `Podcasts`), live query/entity suggestions, automatic detection of pasted `youtube.com` / `youtu.be` links (including `?t=` timestamp starts), and **Voice & Lyrics Song Search** using Android's `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` paired with YouTube Music song search. *(Note: Voice recognition matches spoken/sung words and lyrics; wordless melody humming requires an external audio-fingerprinting service.)*

---

## Download & Installation

### Option 1: Install the Signed Android APK (Recommended)
1. Head to the **[VetroWave Releases Page](https://github.com/joshipriyanshu91-ai/VetroWave/releases)**.
2. Download the latest **`app-release.apk`** asset.
3. On your Android device (Android 8.0 / API 26 or newer), open the APK and allow **Install unknown apps** if prompted.
4. Launch **VetroWave** and enjoy! *(Optionally sign in via Library › Profile to sync your YouTube Music playlists and Liked songs.)*

### Option 2: Build from Source
> **Prerequisites:** Rust toolchain + Android targets (`aarch64-linux-android`, `armv7-linux-androideabi`), `cargo-ndk`, Android SDK (`compileSdk 36`), NDK, and JDK 17.

1. Build the native Rust JNI libraries (`libytm_android_jni.so`):
   ```powershell
   ./scripts/build-android-rust.ps1 -Release
   ```
2. Build the Android APK via Gradle:
   ```powershell
   cd android
   ./gradlew assembleDebug
   # Or set KEYSTORE_PATH / KEYSTORE_PASSWORD / KEY_ALIAS / KEY_PASSWORD env vars for signed assembleRelease
   ```

---

## Tech Stack & Under the Hood

| Layer | Technologies |
| :--- | :--- |
| **Android UI & Animations** | Kotlin, Jetpack Compose (`Compose BOM`), Material 3, Navigation 3, Coil (`2.7.0`), Custom `Canvas` / `drawWithContent` optical shaders & spring physics (`animateFloatAsState`, `pointerInput`) |
| **Media & Video Playback** | AndroidX Media3 (`1.5.1`) — `ExoPlayer`, `exoPlayer-hls`, `MediaSessionService`, `PlayerView`, `CacheDataSource` + `SimpleCache` (`96 MB` LRU) |
| **Native Protocol Core (Rust)** | `ytm_core` + `ytm_android_jni` (`jni`), `tokio`, `reqwest` (`rustls` + `ring` + `webpki-roots`), `serde` / `serde_json`, `boa_engine` (`0.22`) with bundled `ejs` signature challenge solver |
| **Security & Storage** | Hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) via `AndroidSecureVault`; `SharedPreferences` + JSON index offline storage |
| **Lyrics & Recognition** | InnerTube WatchNext / Browse / Search APIs, `LRCLib` timed lyrics, Android `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` |
| **Desktop Companion (in repo)** | Tauri 2 + Rust (`cpal`, `symphonia`, `rubato`, Windows DPAPI) + React / TypeScript (`crates/ytm_core`, `src-tauri/`) |

---

## Roadmap

- [ ] **VetroWave for iOS** *(Native Swift / SwiftUI & Metal Liquid Glass edition — coming soon)*
- [ ] **Crossfade & Gapless Engine on Android** *(Bringing `ytm_core` Smart Outro Crossfade and equal-power transitions to mobile ExoPlayer)*
- [ ] **Home Screen Widgets & Android Auto** *(Now Playing desktop/lock widgets and in-car MediaBrowser integration)*
- [ ] **Equalizer & Spatial Audio Presets** *(System AudioEffect dynamics integration)*

---

## Credits & License

- Originally inspired by **[kasvith/ytms](https://github.com/kasvith/ytms)** by **Kasun Vithanage** (`ytms`, MIT License), which pioneered the InnerTube architecture, anonymous Opus streaming approach, and bundled `ejs` solver integration.
- **VetroWave for Android** was extensively re-engineered and expanded by **Priyanshu** & **Antigravity** — featuring a native Kotlin/Compose UI, 3D Liquid Glass design language, physics-driven morphing capsules, Full-Spectrum Light Theme palette generator, pre-buffered Video Player + Speed/Quality controls, Voice & Lyrics Song Search, and HTTP-range resumable offline downloads.
- Licensed under the **MIT License** — see [LICENSE](LICENSE) and [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) for full copyright and solver notices.
