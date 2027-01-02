<div align="center">
  <img src="assets/banner.jpg" alt="VetroWave banner" width="100%" />

  <h1>VetroWave Mobile</h1>
  <p>A liquid glass music player for Android, with YouTube Music and hi-res local playback.</p>

  <p>
    <a href="https://github.com/priyanshuujoshi/VetroWave/releases/latest"><img src="https://img.shields.io/github/v/release/priyanshuujoshi/VetroWave?style=for-the-badge&labelColor=0d1117" alt="Latest release badge" /></a>
    <a href="https://github.com/priyanshuujoshi/VetroWave/releases"><img src="https://img.shields.io/github/downloads/priyanshuujoshi/VetroWave/total?style=for-the-badge&labelColor=0d1117" alt="Total downloads badge" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/priyanshuujoshi/VetroWave?style=for-the-badge&labelColor=0d1117" alt="GPL-3.0 license badge" /></a>
    <a href="https://vetrowave-presence.pages.dev/api/stats/live"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fvetrowave-presence.pages.dev%2Fapi%2Fstats%2Flive%3Fformat%3Djson&query=%24.total&style=for-the-badge&label=LISTENING%20NOW&labelColor=0d1117&color=10b981" alt="Listening now badge" /></a>
  </p>

  <p>
    <a href="https://vetrowave.pages.dev"><img src="https://img.shields.io/badge/Website-vetrowave.pages.dev-38bdf8?style=for-the-badge&logo=googlechrome&logoColor=white" alt="VetroWave website" /></a>
    <a href="https://github.com/priyanshuujoshi/VetroWave/releases/latest"><img src="https://img.shields.io/badge/Download%20for%20Android-v2.1.2-10b981?style=for-the-badge&logo=android&logoColor=white" alt="Download for Android" /></a>
    <a href="https://github.com/priyanshuujoshi/VetroWave-Desktop"><img src="https://img.shields.io/badge/Companion-VetroWave%20Desktop-0ea5e9?style=for-the-badge&logo=windows&logoColor=white" alt="VetroWave Desktop companion" /></a>
    <a href="#support"><img src="https://img.shields.io/badge/Sponsor-Support%20VetroWave-ec4899?style=for-the-badge&logo=githubsponsors&logoColor=white" alt="Support VetroWave" /></a>
  </p>

  <p>
    <a href="#features">Features</a> &nbsp;·&nbsp;
    <a href="#see-it-in-action">Demos</a> &nbsp;·&nbsp;
    <a href="#screenshots">Screenshots</a> &nbsp;·&nbsp;
    <a href="#installation">Install</a> &nbsp;·&nbsp;
    <a href="#vio-and-android-auto">Vio &amp; Android Auto</a> &nbsp;·&nbsp;
    <a href="CHANGELOG.md">Changelog</a>
  </p>
</div>

---

## Features

- **Immersive lyrics** — Full-screen lyrics stage with ambient artwork glow and a built-in clock.
- **Synced lyrics** — Word-by-word and line-by-line lyrics from 11 active providers (13 built-in), with translation and romanization.
- **Lock screen player** — Full-screen artwork, depth clock, playback controls, and live lyrics right over your lock screen.
- **Liquid glass** — Clear, frosted, and solid glass styles with live refraction, including the iOS 27 glass option.
- **30 themes and custom colours** — Curated dark, light, AMOLED, and pastel presets plus your own custom colour palette.
- **Player styles** — Switch between Plain, Immersive, Vinyl, and Vinyl Legacy now-playing layouts.
- **Karaoke** — On-device vocal and instrument separation so you can sing along or dial the mix.
- **Vio voice assistant with Android Auto** — Hands-free wake words, spoken replies, and a built-in car mic button for driving.

---

## See it in action

<table align="center">
  <tr>
    <td align="center" width="33%"><img src="assets/demo-immersive-lyrics.gif" alt="Immersive lyrics demo on Brooklyn Baby" width="240" /><br /><sub><strong>Immersive Lyrics</strong></sub></td>
    <td align="center" width="33%"><img src="assets/demo-lock-screen.gif" alt="Lock screen player demo on Brooklyn Baby" width="240" /><br /><sub><strong>Lock Screen Player</strong></sub></td>
    <td align="center" width="33%"><img src="assets/demo-liquid-glass.gif" alt="Liquid glass Home scrolling demo" width="240" /><br /><sub><strong>Liquid Glass</strong></sub></td>
  </tr>
</table>

---

## Screenshots

<table align="center">
  <tr>
    <td align="center" width="25%"><img src="screenshots/home.png" alt="Home screen with liquid glass dock" height="360" /><br /><sub>Home</sub></td>
    <td align="center" width="25%"><img src="screenshots/now-playing.png" alt="Immersive now playing screen" height="360" /><br /><sub>Now Playing</sub></td>
    <td align="center" width="25%"><img src="screenshots/lyrics-synced.png" alt="Word-by-word synced lyrics" height="360" /><br /><sub>Synced Lyrics</sub></td>
    <td align="center" width="25%"><img src="screenshots/immersive-lyrics.png" alt="Immersive lyrics full-screen stage" height="360" /><br /><sub>Immersive Lyrics</sub></td>
  </tr>
  <tr>
    <td align="center" width="25%"><img src="screenshots/lock-screen.png" alt="Full-screen lock screen player" height="360" /><br /><sub>Lock Screen Player</sub></td>
    <td align="center" width="25%"><img src="screenshots/onboarding.png" alt="Welcome onboarding screen" height="360" /><br /><sub>Onboarding</sub></td>
    <td align="center" width="25%"><img src="screenshots/settings.png" alt="Settings screen" height="360" /><br /><sub>Settings</sub></td>
    <td align="center" width="25%"><img src="screenshots/player-menu.png" alt="Liquid glass song actions menu" height="360" /><br /><sub>Quick Menu</sub></td>
  </tr>
</table>

---

## Installation

1. Click **Download for Android** above or visit the [VetroWave releases page](https://github.com/priyanshuujoshi/VetroWave/releases/latest).
2. Choose the APK that matches your device (`arm64-v8a` for most modern phones, or the universal APK for any Android 8.0+ device).
3. Install the APK. You can check, download, and install future updates directly inside **Settings → Updates**.

---

## Vio and Android Auto

Vio works out of the box with no API key required. Pick from 8 local wake words, choose automatic or offline-only listening, and optionally add a free Groq key for faster transcription and smart Q&A. On Android Auto, use the built-in Vio mic button or hands-free wake words while keeping stereo music playback intact.

<p align="center">
  <img src="assets/v2.0.8-assistant-showcase.gif" alt="Vio voice assistant live animations" width="90%" />
</p>

- [Vio Voice Assistant setup guide](docs/VIO_ASSISTANT.md)
- [Android Auto setup guide](docs/ANDROID_AUTO.md)

---

## Support

If **VetroWave Mobile** improves your daily listening, consider supporting ongoing development:

<div align="center">
  <p>
    <a href="https://github.com/sponsors/priyanshuujoshi">
      <img src="https://img.shields.io/badge/GitHub%20Sponsors-priyanshuujoshi-ea4aaa?style=for-the-badge&logo=githubsponsors&logoColor=white" alt="GitHub Sponsors" />
    </a>
  </p>
  <sub>Supports international cards &amp; PayPal via GitHub Sponsors, or click the <strong>Sponsor</strong> button at the top of this repository.</sub>
  <br /><br />
  <img src="assets/support-upi-qr.png" alt="Priyanshu Joshi Google Pay QR Code" width="220" />
  <br /><br />
  <strong>Google Pay / UPI ID:</strong> <code>priyanshujoshi1521@okhdfcbank</code>
</div>

## Contact

- Email: [zeusliveff@gmail.com](mailto:zeusliveff@gmail.com)
- Reddit: [u/zeusliveff](https://www.reddit.com/user/zeusliveff/)
- Discord: [Connect on Discord](https://discord.com/users/998245249530990633)
- X: [@Priyanshu210808](https://x.com/Priyanshu210808)

## Credits

VetroWave Mobile is free software licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [`LICENSE`](LICENSE) and [`NOTICE.md`](NOTICE.md). Huge thanks to the creators whose open-source work makes this app possible:

- **Core Music Player Foundation — [BitChord](https://github.com/kushagrasinghx/BitChord) (`GPL-3.0`):** Created by **Kushagra Singh** and contributors. Powers the core YouTube Music streaming engine, Media3 ExoPlayer & USB-DAC bit-perfect pipeline, offline downloads, Equalizer, Automix, Replay analytics, Listen Together, and Wear OS / Android Auto integration upon which VetroWave Mobile's Liquid Glass skin and custom theme engine are built.
- **Lyrics & Providers:** [`binimum/am-lyrics`](https://github.com/binimum/am-lyrics) (`MPL-2.0`) & **BiniLyrics**, [`boidushya/better-lyrics`](https://github.com/boidushya/better-lyrics), [`lrc.red`](https://lrc.red), **LyricsPlus**, **LRCLIB**, **KuGou**, **YouTube Music / Captions**, and **Genius**.
- **Vio Animations & Shaders:** [`rit3zh/expo-siri-ai-animations`](https://github.com/rit3zh/expo-siri-ai-animations) (`MIT`), [`WillSuo-Github/Siri27SiriAnimation`](https://github.com/WillSuo-Github/Siri27SiriAnimation) (`MIT`), and [`neeldedkawala/ios-siri-animation`](https://github.com/neeldedkawala/ios-siri-animation) (`MIT`).
- **Voice & Audio Processing:** [`k2-fsa/sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx) (`Apache-2.0`), [`snakers4/silero-vad`](https://github.com/snakers4/silero-vad) (`MIT`), [`Enaium/webrtc-aec3`](https://github.com/Enaium/webrtc-aec3) (`BSD-3-Clause`), [`ggerganov/whisper.cpp`](https://github.com/ggerganov/whisper.cpp) (`MIT`), and [`espeak-ng/espeak-ng`](https://github.com/espeak-ng/espeak-ng) (`GPL-3.0`).
- **Liquid Glass & UI Optics:** Built on **Echo-Music** (`EchoMusicApp/Echo-Music`, `GPL-3.0`) and Compose backdrop shaders, extended with VetroWave's Clear Glass specular pill rims, theme engine, custom colour palette, and spinning Vinyl studio.

## Disclaimer

> [!IMPORTANT]
> **VetroWave Mobile** is a completely independent, community-built open-source media player. It has **no connection, affiliation, partnership, sponsorship, or endorsement** with **Google LLC**, **YouTube / YouTube Music**, **Apple Inc. / Apple Music**, **Spotify AB**, **Dolby Laboratories**, **Last.fm**, **ListenBrainz**, **Discord Inc.**, **Genius**, or any other technology company, streaming service, or platform referenced, compatible with, or integrated inside this project.
>
> All product names, logos, trademarks, album artwork, audio streams, and lyrics remain the exclusive property of their respective owners and are accessed solely on the client side using publicly accessible endpoints or user-authorized sessions.
