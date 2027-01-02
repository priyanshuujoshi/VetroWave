# Android Auto & Built-In Vio Assistant

**Android Auto now has its own built-in Vio Voice Assistant in VetroWave** alongside full Jetpack Media3 `MediaLibraryService` browsing — giving you a dedicated hands-free in-car experience without depending on Gemini or `"Hey Google"` third-party app restrictions.

<div align="center">
    <sub><strong>Watch the walkthrough:</strong> <a href="../assets/android-auto-vio-guide.mp4">Android Auto Built-In Vio Setup &amp; Showcase Video</a></sub>
</div>

### How to Make It Work (2-Minute Setup)

1. **Enable Sideloaded Builds Once in Android Auto:**
   - Open phone **Settings → Connected devices → Android Auto** (or **Apps → Android Auto → Configure in Android Auto**).
   - Scroll down, tap **Version** **10 times**, and accept **Developer mode**.
   - Tap **`⋮` → Developer settings**, turn **ON** **Unknown sources**, and restart Android Auto.
2. **Configure Vio for Your Car (`Settings → Vio (Beta)`):**
   - Enable **Hands-Free Wake** so `"Hey Luna"` (or any of the 8 wake words) stays ready in **Car Mode** even with the phone screen off.
   - Choose **Car Microphone**: **`Auto` (Recommended)**, **`Phone mic`**, or **`Car Bluetooth mic`**.
   - On **Android 14+**, if Android Auto connects while the app is minimized, tap the **`"Tap to enable Vio for this drive"`** phone notification once to arm the microphone.

### How Built-In Vio Works While Driving

- **1-Tap Vio Car Mic Button:** Tap the dedicated **Vio** mic icon directly on Android Auto's **Now Playing** screen to issue any command immediately with zero wake word.
- **Stage-2 Only Bluetooth SCO Audio:** Music streams in full-quality A2DP stereo until you wake Vio or tap the Car Mic. Bluetooth HFP SCO opens **only** during command capture (falling back to the phone mic automatically if SCO fails) and closes right afterward so full music quality returns immediately.
- **Zero-Touch Driving Safety:** Unclear song matches speak at most **2 choices** through your car speakers and accept **`"first"`** or **`"second"`** by voice — no reaching for your phone screen.
- **Complete Voice Command Control:** Works with **play song / artist / playlist**, **liked songs / downloads**, **add to queue**, **pause / play**, **next / previous**, **restart**, **skip/back 10s**, **repeat**, **volume %**, **open lyrics**, and **sleep timers**.

### Car Browse Tabs & End-of-Playlist Behaviour

- **4 Car Browse Tabs:** **Quick picks**, **Recents**, **Liked** (includes Shuffle), and **Library** (**Playlists**, **Explore**, **Downloads**, **Local Music**, and **Listen Together** when active).
- **Skipping the Last Song:** **AutoPlay ON (default)** queues related radio tracks; **Repeat All ON** wraps cleanly back to track 1; **Both OFF** stops cleanly at the end of the queue.
- **Platform Note (`"Hey Google"` vs. Built-In Vio):** Standard Android Auto voice queries still route via `MEDIA_PLAY_FROM_SEARCH` when VetroWave is active, while Gemini on the phone restricts third-party `"on VetroWave"` app routing — VetroWave's **built-in Vio Car Mic & Car Mode wake** bypass those limitations directly.

### Testing Without a Car (Desktop Head Unit / DHU)

You can run Android Auto directly on Windows/macOS/Linux over USB using Google's official **Desktop Head Unit (DHU)**:

1. Install **Android Auto Desktop Head Unit Emulator** from Android Studio → **SDK Manager → SDK Tools**.
2. Enable **Unknown sources** + tap **`⋮` → Start head unit server** inside Android Auto Developer settings on your phone (with USB Debugging enabled).
3. Run:
   ```powershell
   adb forward tcp:5277 tcp:5277
   desktop-head-unit.exe
   ```

---

← [Back to README](../README.md) · [Vio Assistant Guide](VIO_ASSISTANT.md)
