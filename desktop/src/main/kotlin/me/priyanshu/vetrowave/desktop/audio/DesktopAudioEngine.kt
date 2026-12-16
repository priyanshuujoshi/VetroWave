package me.priyanshu.vetrowave.desktop.audio

import com.music.bitchord.playback.PlaybackPosition
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Desktop PCM playback engine powered by `ffmpeg` -> `javax.sound.sampled.SourceDataLine`
 * at `48 kHz · 16-bit PCM Stereo` with real-time 10-band biquad EQ, `loudnessDb` normalization,
 * smooth seek, pause/resume, crossfade envelope, and output mixer selection.
 */
class DesktopAudioEngine(
    initialVolume: Float = 0.85f,
    initialNormalize: Boolean = true,
    initialCrossfadeSeconds: Int = 0,
    initialEqEnabled: Boolean = false,
    initialEqBandsDb: List<Float> = List(10) { 0f },
    initialOutputDevice: String? = null,
) {
    companion object {
        private const val SAMPLE_RATE = 48_000f
        private const val CHANNELS = 2
        private const val BITS_PER_SAMPLE = 16
        private const val BYTES_PER_FRAME = CHANNELS * (BITS_PER_SAMPLE / 8)
        private const val BYTES_PER_SECOND = 48_000L * BYTES_PER_FRAME
        private val PCM_FORMAT = AudioFormat(SAMPLE_RATE, BITS_PER_SAMPLE, CHANNELS, true, false)

        fun locateFfmpeg(): String? {
            val isWindows = System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)
            val exeName = if (isWindows) "ffmpeg.exe" else "ffmpeg"

            val localAppData = System.getenv("LOCALAPPDATA")
            val userHome = System.getProperty("user.home")
            val candidates = buildList {
                add(exeName)
                add("ffmpeg")
                if (isWindows) {
                    if (!localAppData.isNullOrBlank()) {
                        add("$localAppData\\Microsoft\\WinGet\\Links\\ffmpeg.exe")
                        val packagesDir = File("$localAppData\\Microsoft\\WinGet\\Packages")
                        if (packagesDir.isDirectory) {
                            packagesDir.listFiles()?.forEach { pkg ->
                                if (pkg.name.contains("FFmpeg", ignoreCase = true)) {
                                    pkg.walkTopDown().maxDepth(4).firstOrNull { it.name.equals("ffmpeg.exe", ignoreCase = true) }
                                        ?.let { add(it.absolutePath) }
                                }
                            }
                        }
                    }
                    if (!userHome.isNullOrBlank()) {
                        add("$userHome\\scoop\\shims\\ffmpeg.exe")
                    }
                    add("C:\\ProgramData\\chocolatey\\bin\\ffmpeg.exe")
                    add("C:\\ffmpeg\\bin\\ffmpeg.exe")
                } else {
                    add("/usr/bin/ffmpeg")
                    add("/usr/local/bin/ffmpeg")
                    add("/opt/homebrew/bin/ffmpeg")
                }
            }

            for (candidate in candidates.distinct()) {
                val file = File(candidate)
                if (file.isFile && file.canExecute()) return file.absolutePath
                val resolved = runCatching {
                    val p = ProcessBuilder(candidate, "-version").redirectErrorStream(true).start()
                    val code = p.waitFor()
                    code == 0
                }.getOrDefault(false)
                if (resolved) return candidate
            }
            return null
        }

        fun availableOutputDevices(): List<String> {
            val info = DataLine.Info(SourceDataLine::class.java, PCM_FORMAT)
            return AudioSystem.getMixerInfo()
                .mapNotNull { mixerInfo ->
                    runCatching {
                        val mixer = AudioSystem.getMixer(mixerInfo)
                        if (mixer.isLineSupported(info)) mixerInfo.name else null
                    }.getOrNull()
                }
                .distinct()
        }
    }

    val isPlaying = MutableStateFlow(false)
    val isLoading = MutableStateFlow(false)
    val durationMs = MutableStateFlow(0L)
    val lastError = MutableStateFlow<String?>(null)
    val playbackPosition = PlaybackPosition()

    private val dsp = DesktopPcmDsp(SAMPLE_RATE.toDouble()).apply {
        updateEq(initialEqEnabled, initialEqBandsDb)
    }

    @Volatile private var masterVolume: Float = initialVolume.coerceIn(0f, 1f)
    @Volatile private var normalizeLoudness: Boolean = initialNormalize
    @Volatile private var crossfadeSeconds: Int = initialCrossfadeSeconds.coerceIn(0, 12)
    @Volatile private var selectedMixerName: String? = initialOutputDevice

    @Volatile private var currentUrl: String? = null
    @Volatile private var currentHeaders: Map<String, String> = emptyMap()
    @Volatile private var currentLoudnessDb: Double? = null
    @Volatile private var onTrackCompleted: (() -> Unit)? = null

    private val generation = AtomicInteger(0)
    private val paused = AtomicBoolean(false)
    private val pauseLock = Object()
    private val positionMsAtomic = AtomicLong(0L)

    @Volatile private var activeProcess: Process? = null
    @Volatile private var activeLine: SourceDataLine? = null
    @Volatile private var workerThread: Thread? = null

    fun setOnTrackCompleted(callback: (() -> Unit)?) {
        onTrackCompleted = callback
    }

    fun hasActiveStream(): Boolean = currentUrl != null

    fun restorePausedState(positionMs: Long, knownDurationMs: Long) {
        currentUrl = null
        paused.set(true)
        isLoading.value = false
        isPlaying.value = false
        durationMs.value = knownDurationMs.coerceAtLeast(0L)
        val clamped = if (knownDurationMs > 0L) positionMs.coerceIn(0L, knownDurationMs) else positionMs.coerceAtLeast(0L)
        positionMsAtomic.set(clamped)
        playbackPosition.seeks++
        playbackPosition.report(clamped, isPlaying = false)
    }

    fun setVolume(volume: Float) {
        masterVolume = volume.coerceIn(0f, 1f)
    }

    fun setNormalizeLoudness(enabled: Boolean) {
        normalizeLoudness = enabled
    }

    fun setCrossfadeSeconds(seconds: Int) {
        crossfadeSeconds = seconds.coerceIn(0, 12)
    }

    fun setEq(enabled: Boolean, bandsDb: List<Float>) {
        dsp.updateEq(enabled, bandsDb)
    }

    fun selectOutputDevice(mixerName: String?) {
        selectedMixerName = mixerName
        val url = currentUrl
        if (url != null && (isPlaying.value || isLoading.value || paused.get())) {
            val pos = positionMsAtomic.get()
            startStream(url, currentHeaders, durationMs.value, currentLoudnessDb, pos, autoPlay = !paused.get())
        }
    }

    fun loadAndPlay(
        url: String,
        headers: Map<String, String> = emptyMap(),
        knownDurationMs: Long = 0L,
        loudnessDb: Double? = null,
        startPositionMs: Long = 0L,
    ) {
        currentUrl = url
        currentHeaders = headers
        currentLoudnessDb = loudnessDb
        startStream(url, headers, knownDurationMs, loudnessDb, startPositionMs, autoPlay = true)
    }

    fun pause() {
        if (currentUrl == null) return
        paused.set(true)
        isPlaying.value = false
        playbackPosition.report(positionMsAtomic.get(), isPlaying = false)
        runCatching { activeLine?.stop() }
    }

    fun resume() {
        if (currentUrl == null) return
        paused.set(false)
        synchronized(pauseLock) {
            pauseLock.notifyAll()
        }
        runCatching { activeLine?.start() }
        isPlaying.value = true
        playbackPosition.report(positionMsAtomic.get(), isPlaying = true)
    }

    fun togglePlayPause() {
        if (isPlaying.value) pause() else resume()
    }

    fun seekTo(targetMs: Long) {
        val url = currentUrl ?: return
        val maxMs = durationMs.value
        val clamped = if (maxMs > 0L) targetMs.coerceIn(0L, maxMs) else targetMs.coerceAtLeast(0L)
        playbackPosition.seeks++
        positionMsAtomic.set(clamped)
        val shouldPlay = isPlaying.value || !paused.get()
        playbackPosition.report(clamped, isPlaying = shouldPlay)
        startStream(url, currentHeaders, maxMs, currentLoudnessDb, clamped, autoPlay = shouldPlay)
    }

    fun stop() {
        generation.incrementAndGet()
        currentUrl = null
        paused.set(false)
        synchronized(pauseLock) { pauseLock.notifyAll() }
        destroyActiveResources()
        positionMsAtomic.set(0L)
        durationMs.value = 0L
        isLoading.value = false
        isPlaying.value = false
        playbackPosition.seeks++
        playbackPosition.report(0L, isPlaying = false)
    }

    fun close() {
        onTrackCompleted = null
        stop()
    }

    private fun startStream(
        url: String,
        headers: Map<String, String>,
        knownDurationMs: Long,
        loudnessDb: Double?,
        startPositionMs: Long,
        autoPlay: Boolean,
    ) {
        val gen = generation.incrementAndGet()
        paused.set(!autoPlay)
        synchronized(pauseLock) { pauseLock.notifyAll() }
        destroyActiveResources()

        isLoading.value = true
        isPlaying.value = false
        lastError.value = null
        durationMs.value = knownDurationMs.coerceAtLeast(0L)
        positionMsAtomic.set(startPositionMs.coerceAtLeast(0L))
        playbackPosition.seeks++
        playbackPosition.report(startPositionMs.coerceAtLeast(0L), isPlaying = false)

        workerThread = thread(isDaemon = true, name = "vetrowave-pcm-$gen") {
            val ffmpeg = locateFfmpeg()
            if (ffmpeg == null) {
                if (generation.get() == gen) {
                    lastError.value = "ffmpeg not found on PATH. Install ffmpeg to enable audio playback."
                    isLoading.value = false
                    isPlaying.value = false
                }
                return@thread
            }

            if (knownDurationMs <= 0L) {
                probeDurationMs(ffmpeg, url, headers)?.let { probed ->
                    if (generation.get() == gen && probed > 0L) {
                        durationMs.value = probed
                    }
                }
            }

            val line = runCatching { openOutputLine() }.getOrElse { err ->
                if (generation.get() == gen) {
                    lastError.value = "Audio output unavailable: ${err.message ?: "no line"}"
                    isLoading.value = false
                    isPlaying.value = false
                }
                return@thread
            }
            activeLine = line
            dsp.resetStates()

            val cmd = buildFfmpegCommand(ffmpeg, url, headers, startPositionMs)
            val process = runCatching {
                ProcessBuilder(cmd)
                    .redirectErrorStream(false)
                    .start()
            }.getOrElse { err ->
                runCatching { line.close() }
                if (generation.get() == gen) {
                    lastError.value = "Failed to start audio decoder: ${err.message}"
                    isLoading.value = false
                    isPlaying.value = false
                }
                return@thread
            }
            activeProcess = process

            // Drain stderr asynchronously so ffmpeg never blocks on pipe buffer limits.
            val errBuf = StringBuilder()
            thread(isDaemon = true, name = "vetrowave-ffmpeg-err-$gen") {
                runCatching {
                    process.errorStream.bufferedReader().useLines { lines ->
                        lines.take(8).forEach { lineText ->
                            if (errBuf.length < 600) errBuf.appendLine(lineText)
                        }
                    }
                }
            }

            var bytesWritten = 0L
            var startedPlaying = false
            val buffer = ByteArray(4096)

            try {
                if (autoPlay) line.start()
                val stdout: InputStream = process.inputStream
                while (generation.get() == gen) {
                    while (paused.get() && generation.get() == gen) {
                        isPlaying.value = false
                        synchronized(pauseLock) {
                            pauseLock.wait(250L)
                        }
                    }
                    if (generation.get() != gen) break

                    val read = stdout.read(buffer)
                    if (read == -1) break
                    if (read == 0) continue

                    // Ensure we write whole stereo 16-bit frames (4 bytes/frame).
                    val aligned = read - (read % BYTES_PER_FRAME)
                    if (aligned <= 0) continue

                    if (!startedPlaying) {
                        startedPlaying = true
                        isLoading.value = false
                        isPlaying.value = !paused.get()
                    }

                    val elapsedStreamMs = (bytesWritten * 1_000L) / BYTES_PER_SECOND
                    val totalPosMs = startPositionMs + elapsedStreamMs
                    positionMsAtomic.set(totalPosMs)

                    val fadeEnv = computeFadeEnvelope(
                        elapsedFromStartMs = elapsedStreamMs,
                        totalPosMs = totalPosMs,
                        trackDurationMs = durationMs.value,
                        fadeSeconds = crossfadeSeconds,
                    )

                    dsp.processStereo16Le(
                        pcmBytes = buffer,
                        byteCount = aligned,
                        masterVolume = masterVolume,
                        fadeEnvelope = fadeEnv,
                        normalizeLoudness = normalizeLoudness,
                        trackLoudnessDb = loudnessDb,
                    )

                    line.write(buffer, 0, aligned)
                    bytesWritten += aligned

                    val updatedPosMs = startPositionMs + ((bytesWritten * 1_000L) / BYTES_PER_SECOND)
                    positionMsAtomic.set(updatedPosMs)
                    if (updatedPosMs > durationMs.value && durationMs.value == 0L) {
                        // Keep live duration bounded cleanly while playing streams without metadata duration.
                    }
                    playbackPosition.report(updatedPosMs, isPlaying = !paused.get())
                }

                if (generation.get() == gen) {
                    line.drain()
                    val exitCode = runCatching { process.waitFor() }.getOrDefault(0)
                    isLoading.value = false
                    isPlaying.value = false
                    if (!startedPlaying && exitCode != 0) {
                        val detail = errBuf.toString().trim().lineSequence().lastOrNull().orEmpty()
                        lastError.value = if (detail.isNotBlank()) "Playback error: $detail" else "Stream unavailable (exit $exitCode)"
                    } else if (startedPlaying) {
                        playbackPosition.report(durationMs.value.coerceAtLeast(positionMsAtomic.get()), isPlaying = false)
                        onTrackCompleted?.invoke()
                    }
                }
            } catch (t: Throwable) {
                if (generation.get() == gen) {
                    isLoading.value = false
                    isPlaying.value = false
                    lastError.value = t.message ?: "Playback interrupted"
                }
            } finally {
                runCatching { process.destroyForcibly() }
                runCatching { line.stop() }
                runCatching { line.close() }
                if (activeProcess === process) activeProcess = null
                if (activeLine === line) activeLine = null
            }
        }
    }

    private fun openOutputLine(): SourceDataLine {
        val info = DataLine.Info(SourceDataLine::class.java, PCM_FORMAT)
        val mixerName = selectedMixerName
        if (!mixerName.isNullOrBlank()) {
            val mixerInfo = AudioSystem.getMixerInfo().firstOrNull { it.name == mixerName }
            if (mixerInfo != null) {
                val mixer = AudioSystem.getMixer(mixerInfo)
                if (mixer.isLineSupported(info)) {
                    val line = mixer.getLine(info) as SourceDataLine
                    line.open(PCM_FORMAT, 16_384)
                    return line
                }
            }
        }
        val defaultLine = AudioSystem.getLine(info) as SourceDataLine
        defaultLine.open(PCM_FORMAT, 16_384)
        return defaultLine
    }

    private fun buildFfmpegCommand(
        ffmpegPath: String,
        url: String,
        headers: Map<String, String>,
        startPositionMs: Long,
    ): List<String> = buildList {
        add(ffmpegPath)
        add("-hide_banner")
        add("-loglevel")
        add("error")
        if (url.startsWith("http", ignoreCase = true)) {
            add("-reconnect")
            add("1")
            add("-reconnect_streamed")
            add("1")
            add("-reconnect_delay_max")
            add("3")
            val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
            if (!ua.isNullOrBlank()) {
                add("-user_agent")
                add(ua)
            }
            val otherHeaders = headers.entries
                .filterNot { it.key.equals("User-Agent", ignoreCase = true) }
                .joinToString("") { "${it.key}: ${it.value}\r\n" }
            if (otherHeaders.isNotBlank()) {
                add("-headers")
                add(otherHeaders)
            }
        }
        if (startPositionMs > 250L) {
            add("-ss")
            val sec = startPositionMs / 1000.0
            add("%.3f".format(java.util.Locale.US, sec))
        }
        add("-i")
        add(url)
        add("-vn")
        add("-f")
        add("s16le")
        add("-acodec")
        add("pcm_s16le")
        add("-ar")
        add("48000")
        add("-ac")
        add("2")
        add("pipe:1")
    }

    private fun probeDurationMs(
        ffmpegPath: String,
        url: String,
        headers: Map<String, String>,
    ): Long? {
        val ffFile = File(ffmpegPath)
        val probeCmd = if (ffFile.parentFile != null) {
            val name = if (ffFile.name.endsWith(".exe", ignoreCase = true)) "ffprobe.exe" else "ffprobe"
            val candidate = File(ffFile.parentFile, name)
            if (candidate.isFile) candidate.absolutePath else name
        } else {
            "ffprobe"
        }
        return runCatching {
            val cmd = buildList {
                add(probeCmd)
                add("-v")
                add("error")
                if (url.startsWith("http", ignoreCase = true)) {
                    val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                    if (!ua.isNullOrBlank()) {
                        add("-user_agent")
                        add(ua)
                    }
                    val otherHeaders = headers.entries
                        .filterNot { it.key.equals("User-Agent", ignoreCase = true) }
                        .joinToString("") { "${it.key}: ${it.value}\r\n" }
                    if (otherHeaders.isNotBlank()) {
                        add("-headers")
                        add(otherHeaders)
                    }
                }
                add("-show_entries")
                add("format=duration")
                add("-of")
                add("default=noprint_wrappers=1:nokey=1")
                add(url)
            }
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val text = p.inputStream.bufferedReader().readText().trim()
            p.waitFor()
            val sec = text.toDoubleOrNull() ?: return null
            (sec * 1000.0).roundToLong().takeIf { it > 0L }
        }.getOrNull()
    }

    private fun computeFadeEnvelope(
        elapsedFromStartMs: Long,
        totalPosMs: Long,
        trackDurationMs: Long,
        fadeSeconds: Int,
    ): Float {
        if (fadeSeconds <= 0) return 1f
        val fadeMs = fadeSeconds * 1000.0
        var env = 1.0
        if (elapsedFromStartMs in 0 until fadeSeconds * 1000L) {
            env = min(env, (elapsedFromStartMs.toDouble() / fadeMs).coerceIn(0.0, 1.0))
        }
        if (trackDurationMs > fadeSeconds * 2000L && totalPosMs > trackDurationMs - fadeSeconds * 1000L) {
            val rem = (trackDurationMs - totalPosMs).coerceAtLeast(0L)
            env = min(env, (rem.toDouble() / fadeMs).coerceIn(0.0, 1.0))
        }
        return env.toFloat()
    }

    private fun destroyActiveResources() {
        runCatching { activeProcess?.destroyForcibly() }
        runCatching { activeLine?.stop() }
        runCatching { activeLine?.flush() }
        runCatching { activeLine?.close() }
        activeProcess = null
        activeLine = null
    }
}
