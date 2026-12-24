package com.music.bitchord.voice.assistant

import android.content.Context
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Manages bundled + optional MIT/Apache-2.0 models:
 * 1) Bundled Silero VAD v5 (`silero_vad.onnx`, ~2.2 MB)
 * 2) Bundled sherpa-onnx KWS Zipformer (`encoder/decoder/joiner int8 + tokens.txt`, ~5.2 MB)
 * 3) Optional user-downloaded Whisper Small Q5 / Base Q5 for offline ASR (never auto-loaded)
 */
object VoiceModelDownloader {
    private const val SILERO_URL = "https://huggingface.co/onnx-community/silero-vad/resolve/main/onnx/model.onnx"
    private const val SUPERTONIC3_REPO = "csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
    internal val supertonic3Files = listOf(
        "duration_predictor.int8.onnx" to 3_700_147L,
        "text_encoder.int8.onnx" to 36_416_150L,
        "vector_estimator.int8.onnx" to 78_400_833L,
        "vocoder.int8.onnx" to 25_991_073L,
        "tts.json" to 8_253L,
        "unicode_indexer.bin" to 262_144L,
        "voice.bin" to 517_168L,
    )

    private val _status = MutableStateFlow(ModelDownloadStatus())
    val status: StateFlow<ModelDownloadStatus> = _status.asStateFlow()
    private val downloaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var bundledProvisioned: Boolean = false

    fun startDownloadVoicePack(context: Context, tier: OfflineAsrTier = AssistantSettingsStore.offlineAsrTier.value) {
        val appCtx = context.applicationContext
        downloaderScope.launch { downloadVoicePack(appCtx, tier) }
    }

    fun startDownloadSupertonic3(context: Context) {
        val appCtx = context.applicationContext
        downloaderScope.launch { downloadSupertonic3(appCtx) }
    }

    fun modelDir(context: Context): File = File(context.filesDir, "vio_models").apply { mkdirs() }
    fun kwsDir(context: Context): File = File(modelDir(context), "kws").apply { mkdirs() }
    fun vadFile(context: Context): File = File(modelDir(context), "silero_vad.onnx")
    fun wakeWhisperFile(context: Context): File = File(modelDir(context), "ggml-tiny-q5_1.bin")

    fun whisperModelFile(context: Context, tier: OfflineAsrTier): File =
        File(modelDir(context), tier.ggmlFilename)

    private fun minValidBytes(tier: OfflineAsrTier): Long = when (tier) {
        OfflineAsrTier.WHISPER_SMALL_Q5 -> 140_000_000L
        OfflineAsrTier.WHISPER_BASE_Q5 -> 45_000_000L
    }

    private fun hasGgmlHeader(file: File): Boolean = runCatching {
        java.io.FileInputStream(file).use { fis ->
            val hdr = ByteArray(4)
            if (fis.read(hdr) != 4) return false
            val magic = (hdr[0].toInt() and 0xFF) or
                ((hdr[1].toInt() and 0xFF) shl 8) or
                ((hdr[2].toInt() and 0xFF) shl 16) or
                ((hdr[3].toInt() and 0xFF) shl 24)
            // whisper.cpp GGML/GGUF magic headers
            magic == 0x67676d6c || magic == 0x6c6d6767 || magic == 0x67676a74 || magic == 0x67676d66 || magic == 0x46554747
        }
    }.getOrDefault(false)

    fun isWhisperInstalled(context: Context, tier: OfflineAsrTier): Boolean =
        whisperModelFile(context, tier).let { f ->
            f.isFile && f.length() >= minValidBytes(tier) && hasGgmlHeader(f)
        }

    fun isAnyWhisperInstalled(context: Context): Boolean =
        OfflineAsrTier.entries.any { isWhisperInstalled(context, it) }

    fun describeModelsForLog(context: Context): String {
        val dir = modelDir(context)
        val entries = dir.listFiles()?.joinToString(", ") { "${it.name}:${it.length()}B" } ?: "empty"
        return "dir=vio_models [$entries]"
    }

    fun isKwsInstalled(context: Context): Boolean {
        val kd = kwsDir(context)
        return File(kd, "encoder.int8.onnx").let { it.isFile && it.length() > 2_000_000L } &&
            File(kd, "decoder.int8.onnx").let { it.isFile && it.length() > 100_000L } &&
            File(kd, "joiner.int8.onnx").let { it.isFile && it.length() > 50_000L } &&
            File(kd, "tokens.txt").let { it.isFile && it.length() > 1_000L }
    }

    @Synchronized
    fun ensureBundledDefaults(context: Context) {
        if (bundledProvisioned) return
        val dir = modelDir(context)
        val kd = kwsDir(context)
        val stampFile = File(kd, "bundled_v4.stamp")
        val refreshAll = !stampFile.isFile
        val assets = context.applicationContext.assets
        val bundledFiles = listOf(
            Triple("vio/silero_vad.vbin", vadFile(context), 1_500_000L),
            Triple("vio/kws/encoder.int8.vbin", File(kd, "encoder.int8.onnx"), 2_000_000L),
            Triple("vio/kws/decoder.int8.vbin", File(kd, "decoder.int8.onnx"), 100_000L),
            Triple("vio/kws/joiner.int8.vbin", File(kd, "joiner.int8.onnx"), 50_000L),
            Triple("vio/kws/tokens.txt", File(kd, "tokens.txt"), 1_000L),
        )
        var allWritten = true
        for ((assetPath, dest, minBytes) in bundledFiles) {
            if (!refreshAll && dest.isFile && dest.length() >= minBytes) continue
            val tmp = File(dest.parentFile ?: dir, "${dest.name}.part")
            val ok = runCatching {
                assets.open(assetPath).use { inp ->
                    FileOutputStream(tmp).use { out -> inp.copyTo(out, 64 * 1024) }
                }
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
            }.getOrDefault(false)
            if (!ok) {
                allWritten = false
                if (tmp.exists()) runCatching { tmp.delete() }
            }
        }
        val kwsReady = isKwsInstalled(context)
        val vadReady = vadFile(context).let { it.isFile && it.length() >= 1_500_000L }
        if (allWritten && kwsReady && vadReady) {
            runCatching { stampFile.writeText("v4") }
        }
        bundledProvisioned = vadReady && kwsReady
    }

    /**
     * Removes legacy bloated assets from app storage (113 MB Piper/eSpeak/Vosk bundles & 1.6GB Whisper Turbo)
     * so total disk and RAM stay minimal.
     */
    fun cleanupOversizedModels(context: Context) {
        val dir = modelDir(context)
        listOf(
            "ggml-large-v3-turbo.bin",
            "ggml-large-v3-turbo.bin.part",
            "ggml-large-v3-turbo-q5_0.bin",
            "ggml-large-v3-turbo-q5_0.bin.part",
            "ggml-base.bin",
            "ggml-tiny-q5_1.bin",
            "en_US-hfc_female-medium.onnx",
            "en_US-hfc_female-medium.onnx.json",
        ).forEach { name ->
            runCatching { File(dir, name).takeIf { it.exists() }?.delete() }
        }
        runCatching { File(dir, "espeak-ng-data").deleteRecursively() }
        runCatching { File(dir, "vosk").deleteRecursively() }
        dir.listFiles()?.filter { it.name.startsWith("moonshine_") }?.forEach {
            runCatching { it.delete() }
        }
    }

    fun refreshStatus(context: Context) {
        ensureBundledDefaults(context)
        cleanupOversizedModels(context)
        val vadOk = vadFile(context).let { it.isFile && it.length() > 500_000L }
        val kwsOk = isKwsInstalled(context)
        val asrOk = OfflineAsrTier.entries.any { isWhisperInstalled(context, it) }
        val supOk = SherpaTtsEngine.isSupertonicInstalled(context)
        val kokoroOk = SherpaTtsEngine.isKokoroInstalled(context)
        AssistantSettingsStore.setWhisperInventorySummary(describeModelsForLog(context))
        _status.value = _status.value.copy(
            vadInstalled = vadOk,
            kwsInstalled = kwsOk,
            asrInstalled = asrOk,
            supertonicInstalled = supOk,
            kokoroInstalled = kokoroOk,
        )
    }

    suspend fun downloadSupertonic3(context: Context) = withContext(Dispatchers.IO) {
        if (_status.value.ttsDownloading) return@withContext
        SherpaTtsEngine.release()
        val dir = SherpaTtsEngine.supertonicDir(context).apply { mkdirs() }
        val totalBytes = supertonic3Files.sumOf { it.second }.coerceAtLeast(1L)
        _status.value = _status.value.copy(
            ttsDownloading = true,
            ttsProgress = 0f,
            ttsDetail = "Connecting to HuggingFace (Supertonic 3 int8, ~139 MB)...",
        )
        try {
            var completedBytes = 0L
            for ((fileName, expectedBytes) in supertonic3Files) {
                val dest = File(dir, fileName)
                if (dest.isFile && dest.length() == expectedBytes) {
                    completedBytes += expectedBytes
                    _status.value = _status.value.copy(
                        ttsDownloading = true,
                        ttsProgress = (completedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f),
                    )
                    continue
                }
                val url = "https://huggingface.co/$SUPERTONIC3_REPO/resolve/main/$fileName"
                downloadFile(url, dest) { frac ->
                    val curBytes = completedBytes + (expectedBytes * frac).toLong()
                    val overall = (curBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    val pct = (overall * 100f).toInt()
                    _status.value = _status.value.copy(
                        ttsDownloading = true,
                        ttsProgress = overall,
                        ttsDetail = "Downloading $fileName ($pct% overall)",
                    )
                }
                completedBytes += expectedBytes
            }
            AssistantSettingsStore.log("Downloaded Supertonic 3 int8 offline TTS pack (OpenRAIL-M weights)")
            _status.value = _status.value.copy(
                ttsDownloading = false,
                ttsProgress = 1f,
                supertonicInstalled = SherpaTtsEngine.isSupertonicInstalled(context),
                ttsDetail = "Supertonic 3 int8 ready offline (31 languages, Female & Male)",
            )
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Supertonic 3 TTS download error: ${t.message}")
            _status.value = _status.value.copy(
                ttsDownloading = false,
                ttsDetail = "Voice pack download paused/failed: ${t.message ?: "network error"}",
            )
        } finally {
            refreshStatus(context)
        }
    }

    fun deleteSupertonic3(context: Context) {
        SherpaTtsEngine.release()
        runCatching { SherpaTtsEngine.supertonicDir(context).deleteRecursively() }
        _status.value = _status.value.copy(
            supertonicInstalled = false,
            ttsProgress = 0f,
            ttsDetail = "Removed Supertonic 3 offline voice pack",
        )
        refreshStatus(context)
    }

    suspend fun downloadVoicePack(
        context: Context,
        tier: OfflineAsrTier = AssistantSettingsStore.offlineAsrTier.value,
    ) = withContext(Dispatchers.IO) {
        if (_status.value.downloading) return@withContext
        WhisperNativeBridge.releaseCommandModel()
        _status.value = _status.value.copy(
            downloading = true,
            progress = 0f,
            detail = "Connecting to HuggingFace (${tier.label})...",
            whisperDetail = "Downloading ${tier.label}...",
        )
        val hfUrl = "https://huggingface.co/${tier.repo}/resolve/main/${tier.ggmlFilename}"
        val downloads = buildList {
            if (!vadFile(context).let { it.isFile && it.length() >= 1_500_000L }) {
                add(SILERO_URL to vadFile(context))
            }
            add(hfUrl to whisperModelFile(context, tier))
        }
        try {
            downloads.forEachIndexed { idx, (url, target) ->
                val label = target.name
                val baseFrac = idx.toFloat() / downloads.size
                val spanFrac = 1f / downloads.size
                downloadFile(url, target) { frac ->
                    val pct = (frac * 100).toInt()
                    _status.value = _status.value.copy(
                        downloading = true,
                        progress = (baseFrac + frac * spanFrac).coerceIn(0f, 1f),
                        detail = "Downloading $label ($pct%)",
                        whisperDetail = "Downloading $label ($pct%)",
                    )
                }
            }
            AssistantSettingsStore.log("Downloaded offline ${tier.label}")
            _status.value = _status.value.copy(
                downloading = false,
                progress = 1f,
                detail = "${tier.label} ready offline",
                whisperDetail = "${tier.label} ready offline",
            )
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Whisper download error: ${t.message}")
            val err = "Download failed: ${t.message ?: "network error"}"
            _status.value = _status.value.copy(downloading = false, detail = err, whisperDetail = err)
        } finally {
            refreshStatus(context)
        }
    }

    fun deleteModels(context: Context) {
        WhisperNativeBridge.release()
        cleanupOversizedModels(context)
        OfflineAsrTier.entries.forEach { t ->
            runCatching { whisperModelFile(context, t).delete() }
        }
        _status.value = _status.value.copy(detail = "Removed optional Whisper models", whisperDetail = null)
        refreshStatus(context)
    }

    private fun downloadFile(urlStr: String, dest: File, onProgress: (Float) -> Unit) {
        val part = File(dest.parentFile, "${dest.name}.part")
        var existingBytes = if (part.isFile) part.length().coerceAtLeast(0L) else 0L
        var currentUrl = urlStr
        var conn: HttpURLConnection? = null
        var succeeded = false
        try {
            var code = 0
            repeat(6) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 45_000
                    setRequestProperty("User-Agent", "VetroWave-Vio/2.0.7")
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }
                code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    check(!loc.isNullOrBlank()) { "Redirect missing location for ${dest.name}" }
                    currentUrl = URL(URL(currentUrl), loc).toString()
                } else {
                    conn = c
                    return@repeat
                }
            }
            val activeConn = conn ?: error("Too many redirects for ${dest.name}")
            if (code == 416 && existingBytes > 0L) {
                activeConn.disconnect()
                part.delete()
                existingBytes = 0L
                val freshConn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 45_000
                    setRequestProperty("User-Agent", "VetroWave-Vio/2.0.7")
                }
                conn = freshConn
                code = freshConn.responseCode
            }
            val finalConn = conn ?: error("Connection unavailable for ${dest.name}")
            check(code in 200..299) { "HTTP $code for ${dest.name}" }
            val append = (code == 206 && existingBytes > 0L)
            if (!append) existingBytes = 0L
            val chunkLen = finalConn.contentLengthLong
            val totalExpected = if (chunkLen > 0L) existingBytes + chunkLen else -1L
            var downloaded = existingBytes
            finalConn.inputStream.use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        if (totalExpected > 0L) {
                            onProgress((downloaded.toFloat() / totalExpected.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    out.flush()
                }
            }
            if (totalExpected > 0L && downloaded < totalExpected) {
                error("Incomplete transfer ($downloaded / $totalExpected bytes) — tap Download to resume")
            }
            if (dest.exists()) dest.delete()
            check(part.renameTo(dest)) { "Could not save ${dest.name}" }
            succeeded = true
        } finally {
            if (succeeded && part.exists()) runCatching { part.delete() }
            conn?.disconnect()
        }
    }
}

/**
 * Silero VAD v5 pure-Kotlin ONNX Runtime wrapper (MIT).
 * Processes 512-sample chunks at 16 kHz and returns speech probability in [0, 1].
 */
object SileroVadEngine {
    private val vadLock = Any()
    @Volatile
    private var vad: Vad? = null
    private val floatBuf = FloatArray(512)

    fun ensureLoaded(context: Context): Boolean = synchronized(vadLock) {
        if (vad != null) return true
        VoiceModelDownloader.ensureBundledDefaults(context)
        val file = VoiceModelDownloader.vadFile(context)
        if (!file.isFile || file.length() < 500_000L) return false
        return runCatching {
            val sCfg = SileroVadModelConfig(
                model = file.absolutePath,
                threshold = 0.25f,
                minSilenceDuration = 0.30f,
                minSpeechDuration = 0.08f,
                windowSize = 512,
                maxSpeechDuration = 5.0f,
            )
            val vCfg = VadModelConfig(
                sileroVadModelConfig = sCfg,
                sampleRate = 16_000,
                numThreads = 1,
                provider = "cpu",
                debug = false,
            )
            vad = Vad(assetManager = null, config = vCfg)
            AssistantSettingsStore.log("Loaded Silero VAD v5 via sherpa-onnx (~2.2 MB)")
            true
        }.getOrElse { t ->
            AssistantSettingsStore.log("Silero VAD load warning: ${t.message}")
            false
        }
    }

    fun resetState() = synchronized(vadLock) {
        runCatching { vad?.reset() }
    }

    fun inferProbability(pcm512: ShortArray): Float = synchronized(vadLock) {
        val v = vad ?: return 0f
        if (pcm512.size != 512) return 0f
        for (i in 0 until 512) {
            floatBuf[i] = pcm512[i] / 32768f
        }
        return runCatching { v.compute(floatBuf).coerceIn(0f, 1f) }.getOrDefault(0f)
    }

    fun release() = synchronized(vadLock) {
        runCatching { vad?.release() }
        vad = null
    }
}
