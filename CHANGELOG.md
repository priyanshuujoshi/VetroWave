# VetroWave Mobile Changelog

All notable changes and feature comparisons moved verbatim from the README.

## What's New in v2.0.9 (Stability Hotfix)

- **Low-Battery, Charging & Native Wake Stability Fixes:**
  - Reference-counted `sherpa-onnx` KWS spotter handles and asynchronous IO shutdown prevent native use-after-free crashes when switching modes or recreating Activities on power/charging transitions.
  - Replaced nested Liquid Glass shader backdrop rendering on the Battery Saver alert with a safe single-host translucent card and moved battery polling off the main thread (and skips false pauses while actively charging).
  - Eliminated ExoPlayer/Media3 wrong-thread access and `songCache` concurrent iteration in Android Auto's car Vio bridge, added JNI array-bounds + exception guards in WebRTC AEC3, null-guarded display refresh-rate updates, and routed `"shayari sunao"` / `"story sunao"` prompts to AI Q&A instead of song search.
- **Persistent Crash Logs (`Settings → Miscellaneous → Crash logs`):**
  - Records uncaught Kotlin/JVM exceptions and Android 11+ system/native crash & ANR exit traces on disk with Copy, Share, and Clear actions.
- **Standalone Feedback Section (`Settings → Feedback`):**
  - Separated Feedback from Vio (Beta) into its own dedicated Settings category and automatically attaches **both** logs (`vio_debug_log.txt` + `vetrowave_crash_logs.txt`) to feedback emails.
- **Artist Signatures Pre-Configured (`Settings → Appearance → Artist signatures`):**
  - Enabled **Artist signatures** by default and pre-populated `https://artistsignature.velixir.run/` as the default Signature API URL.
- **Complete VetroWave Branding:**
  - Updated remaining legacy icons (`wearos` launcher icon & repository `Banner.png`) to VetroWave artwork.

## What's New in v2.0.8

**The Biggest VetroWave Mobile Update Yet** — bringing a built-in car assistant to **Android Auto**, reliable local detection for **all 8 wake words**, **instant pre-cached spoken replies**, **hardware/software Acoustic Echo Cancellation (WebRTC AEC3)** over music, and pause-respecting audio focus.

- **Android Auto Built-In Vio Assistant:**
  - **1-Tap Car Mic Button on Now Playing:** Custom Android Auto session action (`ACTION_VIO_ASK`) triggers Vio right from your car dashboard without saying a wake word.
  - **Screen-Off Hands-Free Drive Wake:** When Android Auto connects and **Hands-Free Wake** is enabled, all `"Hey <WakeWord>"` triggers work even with the phone screen turned off.
  - **Stage-2 Only Bluetooth SCO Protection:** Adds **Car Microphone (`Auto` / `Phone mic` / `Car Bluetooth mic`)** — keeps full stereo A2DP music playback intact, opens Bluetooth HFP SCO only during command capture (with automatic phone-mic fallback), and closes SCO immediately afterward.
  - **Android 14+ Background Safeguard & 2-Choice Spoken Selection:** Never crashes or fails silently when connecting locked; posts a `"Tap to enable Vio for this drive"` notification if needed, and reads up to 2 spoken choices (`"first"` / `"second"`) for unclear matches without requiring phone interaction.
- **All 8 Wake Words Reliable (`Hey Luna`, `Hey Vio`, `Hey Vira`, `Hey Nova`, `Hey Luca`, `Hey Rio`, `Hey Kai`, `Hey Nico`):**
  - Expanded transducer BPE subword decoding and Silero VAD gating so ambient room noise never locks the KWS window or drops real wake calls.
- **Faster Beep-Free Speech Recognition & Full Alternatives (`rawAlts`):**
  - Preserves complete alternative candidates (`rawAlts`) and cuts post-`speech_end` lag while giving slow/multi-word phrases generous settling time (`Play`, `... by <Artist>`), keeping all ringer modes and ring/notification volumes untouched.
- **Instant Pre-Cached Voice Replies & Zero Music Delay:**
  - Pre-caches common responses (`"Resuming"`, `"Resumed playback"`, `"Paused"`, `"Skipped to next"`, `"Playing previous"`, `"Restarting song"`, `"Opening the lyrics"`, `"Playing"`, `"Playing your liked songs"`, `"Shuffle on"`, `"Shuffle off"`) across `en` / `en-in` and executes playback concurrently with speech.
- **KWS-Safe Interrupt While Speaking + Echo-Canceling Diagnostics:**
  - Upgraded **Interrupt While Speaking** from raw VAD thresholding to `"Hey <WakeWord>"` KWS + WebRTC AEC3 gating with startup grace window so Vio never interrupts itself during long replies or music.
- **Strict Title/Artist Matching, Expanded Commands & Manual-Pause Fix:**
  - Accurately splits `"<Song> by <Artist>"` (ignoring accents and leading `"The"`), adds relative seek (`"Skip 10 seconds"`), `"Open the lyrics"`, English track announcements (`"Playing <Title> by <Artist>"`), and prevents external apps/Reels from resuming VetroWave after a manual pause.
- **Siri Animation Studio Fixes (`Expo Siri AI`, `Siri 27 Fluid & Wave`, `iOS 9 Multi-Wave`):**
  - Tuned `Siri 27 Fluid & Wave` orbital metaball bloom across the full pill width and smoothed `iOS 9 Multi-Wave` attenuation curves below the title text with edge tapering.

### Previous (`v2.0.7`)

- **Album & Playlist Background Gradient Toggle (`Settings → Appearance`):** Added an on-by-default toggle switch allowing users—especially in **Light Mode**—to disable the cover-art sampled tint/gradient on album and playlist detail pages and keep crisp theme surfaces cleanly intact.

### Previous (`v2.0.6`)

- **Upgraded Full-Bandwidth Karaoke (`Kim_Vocal_2 FP16`) & Clean Strings:** Upgraded Instant Karaoke to MIT `Kim_Vocal_2` FP16 (`33.4 MB`, full `22.05 kHz` spectrum `DIM_F=3072`), cutting centered strings bleed from `98.8%` down to `0.33%` (`+24.4 dB` instrumental preservation) so muting or lowering Instruments/Strings works cleanly without hollow gaps.
- **Sharper 4-Stem Separation (`Vocals / Drums / Bass / Strings`):** Applied alpha-Wiener contrast (`1.35×`) to SCNet 4-stem separation, deferred benchmark checks past cold chunk-0 warmup (`MIN_STUDIO_RTF = 0.90`), and eliminated post-ready re-buffering via single-session continuous PCM decoding, parallel ORT session pre-warm, and `2.0s` boundary hysteresis.
- **Bluetooth Disconnect Speaker Protection & Voice Liked Songs:** Added on-by-default **Pause when Bluetooth disconnects** toggle (`Settings → Playback`) so disconnecting Bluetooth/wired headphones pauses immediately instead of blasting phone speakers, plus `"Play my liked songs"` / `"Play my downloads"` voice command routing in Android Auto & Assistant.
- **Live Wi-Fi File Transfer Size & Byte Progress:** Dynamically formats every track and batch size in **GB / MB / KB** across Nearby Senders, Staged Files, Received Files, and Web Portal lists, and shows live **bytes transferred / total**, speed (`MB/s`), percentage, batch progress, real-time browser XHR bars, and a **Cancel** control while transferring.
- **Stability & Network Hardening:** Added `CoroutineExceptionHandler` isolation on transfer scopes, guaranteed `HttpURLConnection.disconnect()` cleanup, HTTP status checks, cache metadata fast-lookup in `AudioCache`, and cancellable `64 KB` buffered transfers.

### Previous (`v2.0.5`)

- **Instant Real-Time Karaoke (`< 5s` Startup):** Switched default Karaoke to a lightweight MIT-licensed FP16 2-stem MDX-Net checkpoint (`mdx_kara_fp16.onnx`, `14.87 MB`, downloaded on demand) with ONNX Runtime **ARM64 XNNPACK** acceleration (`ALL_OPT`, `interOp=1`, `intraOp <= 4` performance cores) and pre-allocated direct buffers.
- **Explicit "Studio Quality (Slower)" 4-Stem Toggle:** Kept `scnet_cpu.onnx` (`52.27 MB`, Vocals/Drums/Bass/Instruments) as an explicit Settings toggle with a first-chunk benchmark check (`>= 1.3x` real-time). Devices below `1.3x` automatically use Instant Karaoke instead of blocking for 4–5 minutes.
- **Streaming Partial Decode, 15s Lookahead & Instant Seek:** Decodes only the opening `12s` first and unlocks audio after **1 warmup chunk** (`<= 5s`) while decoding the remainder concurrently. Uncached seeks cancel queued work and recompute from `seekPosition - overlapMargin` in ~1–2s.
- **Symmetric Hann Overlap-Add, 20ms Gain Smoothing & 0s Replay Cache:** Per-sample overlap weight normalization (`weightedSum[i] / weightSum[i]`), phase-coherent residual backing mix inside Media3 `KaraokeProcessor` with 20 ms `vocalGain` smoothing + soft peak limiting into `[-1.0f, 1.0f]`, persistent stem chunk disk cache keyed by `trackId + modelTier` (`0s` replay startup), and `VetroKaraoke` Logcat timing/RTF telemetry.

### Previous (`v2.0.4`)

- Decoupled PCM decode from ONNX inference, freed ~850 MB native memory immediately post-conversion, redesigned Preparing Karaoke gradient capsule progress bar, enabled `android:largeHeap="true"`, and trimmed Liquid Glass shader passes.

---

## Feature Comparison (`v2.0.7 → v2.0.8`)

| Feature Area | Previous (`v2.0.7`) | New (`v2.0.8`) |
| :--- | :--- | :--- |
| **Android Auto Voice Control** | Standard platform `MEDIA_PLAY_FROM_SEARCH` browsing only | Built-in **Vio Car Assistant**: 1-tap **Vio Mic** button, screen-off wake, Stage-2 BT SCO & 2-choice spoken replies |
| **Wake Word Reliability** | Single-phrase preference (`Hey Luna` strongest; quiet noise resets) | All **8 wake words** reliable + Silero VAD ambient noise gating + accurate `music=` AEC3 telemetry |
| **ASR Speed & Interrupts** | `rawAlts` dropped at `1.4–1.9s`; TTS lag & self-interrupts during long answers | Full `rawAlts` + fast settle, pre-cached instant replies & KWS-gated self-interrupt protection |
| **Playback Focus Behavior** | Other apps/Reels pausing could auto-resume manually paused VetroWave | Strict manual-pause lock; external audio focus never auto-resumes a user-paused track |

### Previous (`v2.0.6 → v2.0.7`)

| Feature Area | Previous (`v2.0.6`) | New (`v2.0.7`) |
| :--- | :--- | :--- |
| **Album & Playlist Page Gradient** | Always tinted with cover-art sampled wash | On by default, toggleable off in **Settings → Appearance** for crisp Light Mode pages |

### Previous (`v2.0.5 → v2.0.6`)

| Feature Area | Previous (`v2.0.5`) | New (`v2.0.6`) |
| :--- | :--- | :--- |
| **Wi-Fi Transfer Sizes** | Mixed decimal / raw KB (`KB` hardcoded in Staged & Web Portal) | Dynamic **GB / MB / KB** formatting across App UI + Web Portal |
| **Live Transfer Tracking** | Spinner / "Sending..." only — hidden transferred bytes | Live **`transferred / total`**, progress bar, **`MB/s`**, batch total & Cancel |
| **Network Stability** | Raw `copyTo`, unclosed `HttpURLConnection`, no scope exception guard | **`64 KB` cancellable copy**, `disconnect()` in `finally`, `CoroutineExceptionHandler` |

### Previous (`v2.0.2`)

- Heart (`♥`) Likes everywhere (Now Playing, Quick Actions, Notification, Widget), full Android Auto `MediaLibraryService` + `ACTION_PLAY_FROM_SEARCH` voice routing, AutoPlay end-of-playlist continuation, plus all `v2.0.1` themes & player skins.
