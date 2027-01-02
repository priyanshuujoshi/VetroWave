# Vio Voice Assistant Setup

<div align="center">
  <img src="../assets/v2.0.8-assistant-showcase.gif" alt="Vio Voice Assistant live animations showcase" width="100%" />
</div>

## Vio Assistant Setup & Groq API Key

Vio works out of the box with **zero API keys required**:
- Choose **Automatic** (uses your optional API key if configured, otherwise beep-free system speech recognition with automatic offline fallback) or **Offline only** (100% local `sherpa-onnx` + `Silero VAD` + optional downloaded `whisper.cpp`).
- Pick any of **8 local wake words** (`Hey Luna`, `Hey Vio`, `Hey Vira`, `Hey Nova`, `Hey Luca`, `Hey Rio`, `Hey Kai`, `Hey Nico`) and **3 live Liquid Glass animations** (`Expo Siri AI`, `Siri 27 Fluid & Wave`, `iOS 9 Multi-Wave`) under **Settings → Vio (Beta)**.

### How to Set Up a Free Groq API Key (Optional — Takes 30 Seconds)

Adding a free **Groq** key unlocks ultra-fast multilingual cloud Whisper transcription (`whisper-large-v3-turbo`) and Smart Q&A responses while keeping your key **AES-256 encrypted locally on device**:

1. Open **[`console.groq.com/keys`](https://console.groq.com/keys)** and sign in free (no credit card needed).
2. Click **`+ Create API Key`**, name it **`VetroWave`**, and click **Submit**.
3. Tap **Copy** on the generated **`gsk_...`** key.
4. Open **VetroWave → Settings → Vio (Beta) → API Keys & Smart Q&A**, paste your key, and tap **Test Key** (`Verified ✓`).

> [!TIP]
> **Step-by-Step Setup Video Guide:** Watch [`../assets/groq-api-key-guide.mp4`](../assets/groq-api-key-guide.mp4) for a quick 4-step walkthrough of creating and verifying your free Groq key inside VetroWave.

<div align="center">
  **[Watch: Groq API Key Setup Guide (MP4)](../assets/groq-api-key-guide.mp4)**
</div>

---

← [Back to README](../README.md) · [Android Auto Guide](ANDROID_AUTO.md)
