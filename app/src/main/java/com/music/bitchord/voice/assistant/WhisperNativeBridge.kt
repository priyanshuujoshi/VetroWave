package com.music.bitchord.voice.assistant

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Kotlin JNI bridge to MIT-licensed `whisper.cpp` (`libvio_whisper.so`).
 * Holds two mutex-serialized independent handles so background model downloads or
 * concurrent wake/command calls can never race or use-after-free native contexts:
 * 1) `wakeHandle`: preloaded `ggml-tiny-q5_1.bin` (~32 MB) for 100% local wake calling
 * 2) `nativeHandle`: optional `ggml-small-q5_1.bin` / `ggml-base-q5_1.bin` for offline Stage 2
 */
object WhisperNativeBridge {
    private val libraryLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("vio_whisper")
            true
        }.getOrElse {
            AssistantSettingsStore.log("libvio_whisper unavailable in this runtime: ${it.message}")
            false
        }
    }

    private val wakeMutex = Mutex()
    @Volatile
    private var wakeHandle: Long = 0L
    @Volatile
    private var wakeModelPath: String? = null

    private val cmdMutex = Mutex()
    @Volatile
    private var nativeHandle: Long = 0L
    @Volatile
    private var loadedModelPath: String? = null

    private external fun nativeInit(modelPath: String): Long
    private external fun nativeTranscribe(
        handle: Long,
        samples: FloatArray,
        language: String,
        initialPrompt: String,
        nThreads: Int,
    ): ByteArray
    private external fun nativeFree(handle: Long)

    private fun isLowMemoryDevice(context: Context): Boolean = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        am.isLowRamDevice || mi.totalMem < 3_600_000_000L
    }.getOrDefault(false)

    private fun optimalThreads(context: Context): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        return if (isLowMemoryDevice(context)) cores.coerceIn(2, 4) else cores.coerceIn(4, 6)
    }

    suspend fun ensureWakeLoaded(context: Context): Boolean = withContext(Dispatchers.IO) {
        wakeMutex.withLock { ensureWakeLoadedLocked(context) }
    }

    private fun ensureWakeLoadedLocked(context: Context): Boolean {
        if (!libraryLoaded) return false
        VoiceModelDownloader.ensureBundledDefaults(context)
        val wakeFile = VoiceModelDownloader.wakeWhisperFile(context)
            .takeIf { it.isFile && it.length() >= 28_000_000L }
            ?: resolveInstalledWhisperFile(context)
            ?: return false
        val path = wakeFile.absolutePath
        if (wakeHandle != 0L && wakeModelPath == path) return true
        if (wakeHandle != 0L) {
            runCatching { nativeFree(wakeHandle) }
            wakeHandle = 0L
            wakeModelPath = null
        }
        val handle = runCatching { nativeInit(path) }.getOrDefault(0L)
        if (handle == 0L) {
            AssistantSettingsStore.log("Wake Whisper nativeInit failed for ${wakeFile.name}")
            return false
        }
        wakeHandle = handle
        wakeModelPath = path
        AssistantSettingsStore.log("Loaded local wake Whisper model: ${wakeFile.name}")
        return true
    }

    suspend fun ensureLoaded(context: Context): Boolean = withContext(Dispatchers.IO) {
        cmdMutex.withLock { ensureLoadedLocked(context) }
    }

    private fun ensureLoadedLocked(context: Context): Boolean {
        if (!libraryLoaded) return false
        VoiceModelDownloader.ensureBundledDefaults(context)
        val targetFile = resolveInstalledWhisperFile(context)
            ?: VoiceModelDownloader.wakeWhisperFile(context).takeIf { it.isFile && it.length() >= 28_000_000L }
            ?: return false
        val targetPath = targetFile.absolutePath
        if (nativeHandle != 0L && loadedModelPath == targetPath) return true
        if (nativeHandle != 0L) {
            runCatching { nativeFree(nativeHandle) }
            nativeHandle = 0L
            loadedModelPath = null
        }
        val handle = runCatching { nativeInit(targetPath) }.getOrDefault(0L)
        if (handle == 0L) {
            AssistantSettingsStore.log("Whisper nativeInit failed for ${targetFile.name}")
            return false
        }
        nativeHandle = handle
        loadedModelPath = targetPath
        AssistantSettingsStore.log("Loaded multilingual Whisper model: ${targetFile.name}")
        return true
    }

    fun resolveInstalledWhisperFile(context: Context): File? {
        val preferredTier = AssistantSettingsStore.offlineAsrTier.value
        if (preferredTier.isWhisperGgml) {
            val f = VoiceModelDownloader.whisperModelFile(context, preferredTier)
            if (VoiceModelDownloader.isWhisperInstalled(context, preferredTier)) return f
        }
        return OfflineAsrTier.entries
            .filter { it.isWhisperGgml }
            .firstOrNull { VoiceModelDownloader.isWhisperInstalled(context, it) }
            ?.let { VoiceModelDownloader.whisperModelFile(context, it) }
    }

    /**
     * Ultra-fast 100% local wake verification using bundled `ggml-tiny-q5_1` with `"en"` language lock
     * so short 1-second `"Hey Vio"` bursts never hallucinate Arabic/Russian tokens.
     */
    suspend fun transcribeWakePcm(
        context: Context,
        samples: ShortArray,
        wakeWord: WakeWord = AssistantSettingsStore.wakeWord.value,
    ): String? = withContext(Dispatchers.IO) {
        if (samples.isEmpty()) return@withContext null
        val raw = wakeMutex.withLock {
            if (!ensureWakeLoadedLocked(context)) return@withLock ""
            val handle = wakeHandle
            if (handle == 0L) return@withLock ""
            val floats = FloatArray(samples.size) { i -> samples[i] / 32768f }
            val threads = optimalThreads(context)
            // Keep wake prompt empty so Whisper Tiny never hallucinates "Hey Luna"/"Hey Vio" during casual conversation.
            val rawPrompt = ""
            runCatching {
                val bytes = nativeTranscribe(handle, floats, "en", rawPrompt, threads)
                String(bytes, Charsets.UTF_8).replace('\uFFFD', ' ').trim()
            }.getOrNull().orEmpty()
        }
        if (raw.isBlank() || raw.contains('♪') || (raw.startsWith("[") && raw.endsWith("]")) || (raw.startsWith("(") && raw.endsWith(")"))) {
            return@withContext null
        }
        raw
    }

    /**
     * Sub-300ms fast local command transcription using the already-resident Tiny wake handle
     * for transport controls (`pause`, `next`, `previous`, `resume`, `like`, `volume`, timers).
     */
    suspend fun transcribeFastCommandPcm(
        context: Context,
        samples: ShortArray,
        languageCode: String,
        wakeWord: WakeWord = AssistantSettingsStore.wakeWord.value,
    ): String? = withContext(Dispatchers.IO) {
        if (samples.isEmpty()) return@withContext null
        val raw = wakeMutex.withLock {
            if (!ensureWakeLoadedLocked(context)) return@withLock ""
            val handle = wakeHandle
            if (handle == 0L) return@withLock ""
            val floats = FloatArray(samples.size) { i -> samples[i] / 32768f }
            val threads = optimalThreads(context)
            val prompt = "Hey ${wakeWord.displayName}, pause, play, resume, next song, skip, previous song, like this song, shuffle, repeat, sleep timer, stop."
            runCatching {
                val bytes = nativeTranscribe(handle, floats, languageCode.ifBlank { "auto" }, prompt, threads)
                String(bytes, Charsets.UTF_8).replace('\uFFFD', ' ').trim()
            }.getOrNull().orEmpty()
        }
        if (raw.isBlank() || raw.contains('♪') || (raw.startsWith("[") && raw.endsWith("]")) || (raw.startsWith("(") && raw.endsWith(")"))) {
            return@withContext null
        }
        raw
    }

    suspend fun transcribePcm(
        context: Context,
        samples: ShortArray,
        languageCode: String,
        wakeWord: WakeWord = AssistantSettingsStore.wakeWord.value,
    ): String? = withContext(Dispatchers.IO) {
        if (samples.isEmpty()) return@withContext null
        val lowRam = isLowMemoryDevice(context)
        cmdMutex.withLock {
            if (!ensureLoadedLocked(context)) return@withLock null
            val handle = nativeHandle
            if (handle == 0L) return@withLock null
            val floats = FloatArray(samples.size) { i -> samples[i] / 32768f }
            val threads = optimalThreads(context).coerceAtMost(4)
            val prompt = ""
            runCatching {
                val bytes = nativeTranscribe(handle, floats, languageCode.ifBlank { "auto" }, prompt, threads)
                String(bytes, Charsets.UTF_8).replace('\uFFFD', ' ').trim()
            }.getOrElse {
                AssistantSettingsStore.log("Whisper nativeTranscribe error: ${it.message}")
                null
            }.also {
                if (lowRam && nativeHandle != 0L && loadedModelPath?.contains("tiny") == false) {
                    runCatching { nativeFree(nativeHandle) }
                    nativeHandle = 0L
                    loadedModelPath = null
                }
            }
        }
    }

    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun releaseCommandLocked() {
        if (libraryLoaded && nativeHandle != 0L) {
            runCatching { nativeFree(nativeHandle) }
        }
        nativeHandle = 0L
        loadedModelPath = null
    }

    private fun releaseWakeLocked() {
        if (libraryLoaded && wakeHandle != 0L) {
            runCatching { nativeFree(wakeHandle) }
        }
        wakeHandle = 0L
        wakeModelPath = null
    }

    fun releaseCommandModel() {
        if (cmdMutex.tryLock()) {
            try {
                releaseCommandLocked()
            } finally {
                cmdMutex.unlock()
            }
        } else {
            bridgeScope.launch {
                cmdMutex.withLock { releaseCommandLocked() }
            }
        }
    }

    fun release() {
        releaseCommandModel()
        if (wakeMutex.tryLock()) {
            try {
                releaseWakeLocked()
            } finally {
                wakeMutex.unlock()
            }
        } else {
            bridgeScope.launch {
                wakeMutex.withLock { releaseWakeLocked() }
            }
        }
    }
}
