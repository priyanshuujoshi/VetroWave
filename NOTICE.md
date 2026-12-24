# VetroWave Mobile — License & Attribution Notice

VetroWave Mobile is licensed under the **GNU General Public License v3.0 (GPL-3.0)** (see `LICENSE`).

## Upstream Credits & Derivative Disclosure
- **BitChord (<https://github.com/kushagrasinghx/BitChord>):** Created by **Kushagra Singh** and contributors under the **GNU General Public License v3.0 (GPL-3.0)**. Provides the core Android audio/playback engine, offline downloads, Equalizer, Automix, Replay, and Jetpack Compose player foundation upon which **VetroWave Mobile** is built.
- **Apple Music Synced Lyrics & Multi-Provider Timing Credits:**
  - **[`binimum/am-lyrics`](https://github.com/binimum/am-lyrics)** (`@uimaxbai/am-lyrics` by **binimum / uimaxbai**, `MPL-2.0`) & **BiniLyrics** (`lyrics-api.binimum.org`) — Apple Music TTML word/syllable-synced lyrics architecture, ISRC recording index, wipe easing, and blur-depth motion-lyrics inspiration.
  - **[`boidushya/better-lyrics`](https://github.com/boidushya/better-lyrics)** (**BetterLyrics** by **Boidushya**) — Keyless Apple Music TTML word timings (`lyrics-api.boidu.dev`), Unison, & Portato karaoke timings.
  - **[`lrc.red`](https://lrc.red)** — ISRC-indexed Apple Music syllable-synced TTML lyrics.
  - **LyricsPlus**, **LRCLIB**, **KuGou**, and **YouTube Music** — Multi-provider community synced lyrics & fallback catalogues.
- **Liquid Glass Chrome:** Floating bottom bar & backdrop lens shaders reference **Echo-Music** (`EchoMusicApp/Echo-Music`, GPL-3.0) and open-source Compose backdrop libraries credited in `LICENSE` / Gradle dependencies.
- **WebRTC AEC3 (`Enaium/webrtc-aec3`, BSD-3-Clause):** Copyright (c) 2011, The WebRTC project authors (<https://github.com/Enaium/webrtc-aec3>). Provides software Acoustic Echo Cancellation 3 (`libvio_aec3_jni.so`) using speaker playback reference frames.
- **sherpa-onnx (`k2-fsa/sherpa-onnx`, Apache-2.0) & Silero VAD (`snakers4/silero-vad`, MIT) & whisper.cpp (`ggerganov/whisper.cpp`, MIT) & eSpeak-NG (`espeak-ng/espeak-ng`, GPL-3.0):** Open-source speech recognition, streaming Zipformer Keyword Spotting (`KeywordSpotter` for all 8 `"Hey <Name>"` triggers), Silero VAD v5 gating, and optional offline `OfflineTts` runtime (`Kokoro-82M` Apache-2.0, `Piper` MIT, or optional user-downloaded `Supertone/supertonic-3` int8 ONNX weights under OpenRAIL-M — never bundled inside the APK).
- **Vio Siri Animations & Fluid Glass Shaders:**
  - **[`rit3zh/expo-siri-ai-animations`](https://github.com/rit3zh/expo-siri-ai-animations)** (**MIT License**) — Spectral ribbon wave, bottom luminosity bloom (`Waves.h` / `Glow.h` / `Island.metal`), and smooth-minimum (`smin`) orbital metaball shaders (`Dots.h`) adapted for Android AGSL.
  - **[`WillSuo-Github/Siri27SiriAnimation`](https://github.com/WillSuo-Github/Siri27SiriAnimation)** (**MIT License**) — Dual **Wave** and 6-metaball **Fluid Dots** orbital behavior (`Siri27` style).
  - **[`neeldedkawala/ios-siri-animation`](https://github.com/neeldedkawala/ios-siri-animation)** (**MIT License**) — Liquid glass squircle-to-capsule morphing and specular rim lighting concepts.

## Disclaimer & Non-Affiliation
VetroWave Mobile is an independent open-source project and has **no connection, affiliation, endorsement, or sponsorship** with **Google LLC** (**YouTube / YouTube Music / Google Drive**), **Apple Inc.** (**Apple Music**), **Spotify AB**, **Dolby Laboratories**, **Last.fm**, **Discord Inc.**, **Genius**, or any other technology companies or services referenced or supported by this application. All trademarks, logos, and media belong to their respective owners.

## Maintainer Contact (VetroWave)
- GitHub: <https://github.com/priyanshuujoshi/VetroWave>
- Email: <mailto:zeusliveff@gmail.com>
- Reddit: <https://www.reddit.com/user/zeusliveff/>
- Discord: <https://discord.com/users/998245249530990633>
- X: <https://x.com/Priyanshu210808>
