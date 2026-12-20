package com.music.bitchord.voice.assistant

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.zip.ZipInputStream

/**
 * Manages bundled + downloadable MIT/GPL-3.0 on-device models:
 * 1) Bundled Silero VAD v5 (`silero_vad.onnx`, ~2.2 MB)
 * 2) Bundled Whisper Tiny Q5 (`ggml-tiny-q5_1.bin`, ~32 MB) for instant 100% local wake calling
 * 3) Bundled eSpeak-NG phonemizer data + Best Female Piper Voice (`en_US-hfc_female-medium`)
 * 4) Optional full 187+ official `rhasspy/piper-voices` catalog + Whisper Small/Base offline packs
 */
object VoiceModelDownloader {
    private const val SILERO_URL = "https://huggingface.co/onnx-community/silero-vad/resolve/main/onnx/model.onnx"
    private const val PIPER_HF_BASE = "https://huggingface.co/rhasspy/piper-voices/resolve/main/"

    private val _status = MutableStateFlow(ModelDownloadStatus())
    val status: StateFlow<ModelDownloadStatus> = _status.asStateFlow()
    @Volatile
    private var bundledProvisioned: Boolean = false

    fun modelDir(context: Context): File = File(context.applicationContext.filesDir, "vio_models").apply { mkdirs() }
    fun espeakDataDir(context: Context): File = File(modelDir(context), "espeak-ng-data").apply { mkdirs() }
    fun vadFile(context: Context): File = File(modelDir(context), "silero_vad.onnx")
    fun wakeWhisperFile(context: Context): File = File(modelDir(context), "ggml-tiny-q5_1.bin")
    fun whisperModelFile(context: Context, tier: OfflineAsrTier): File =
        File(modelDir(context), tier.ggmlFilename)
    fun isWhisperInstalled(context: Context, tier: OfflineAsrTier): Boolean =
        whisperModelFile(context, tier).let { it.isFile && it.length() > 40_000_000L }
    fun piperModelFile(context: Context, id: String): File =
        File(modelDir(context), "$id.onnx")
    fun piperConfigFile(context: Context, id: String): File =
        File(modelDir(context), "$id.onnx.json")
    fun piperModelFile(context: Context, option: PiperVoiceOption): File =
        piperModelFile(context, option.id)
    fun piperConfigFile(context: Context, option: PiperVoiceOption): File =
        piperConfigFile(context, option.id)
    fun piperModelFile(context: Context, gender: VoiceGender): File =
        piperModelFile(context, defaultPiperIdForGender(gender))
    fun piperConfigFile(context: Context, gender: VoiceGender): File =
        piperConfigFile(context, defaultPiperIdForGender(gender))

    fun defaultPiperIdForGender(gender: VoiceGender): String =
        if (gender == VoiceGender.FEMALE) PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID else PiperVoiceCatalog.PRELOADED_DEFAULT_MALE_ID

    fun isPiperIdInstalled(context: Context, id: String): Boolean =
        piperModelFile(context, id).let { it.isFile && it.length() > 500_000L } &&
            piperConfigFile(context, id).let { it.isFile && it.length() > 100L }

    fun isPiperInstalled(context: Context, option: PiperVoiceOption): Boolean =
        isPiperIdInstalled(context, option.id)

    /**
     * Unpacks preloaded APK assets (`silero_vad`, `ggml-tiny-q5_1`, `en_US-hfc_female-medium`,
     * and `espeak-ng-data`) idempotently on first launch so wake calling and natural female Piper TTS
     * work offline out-of-the-box with zero manual setup.
     */
    @Synchronized
    fun ensureBundledDefaults(context: Context) {
        if (bundledProvisioned) return
        val dir = modelDir(context)
        val assets = context.applicationContext.assets
        val bundledFiles = listOf(
            Triple("vio/silero_vad.vbin", vadFile(context), 1_500_000L),
            Triple("vio/ggml-tiny-q5_1.vbin", wakeWhisperFile(context), 28_000_000L),
            Triple("vio/en_US-hfc_female-medium.vbin", piperModelFile(context, PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID), 50_000_000L),
            Triple("vio/en_US-hfc_female-medium.vbin.json", piperConfigFile(context, PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID), 1_000L),
        )
        for ((assetPath, dest, minBytes) in bundledFiles) {
            if (dest.isFile && dest.length() >= minBytes) continue
            val tmp = File(dir, "${dest.name}.part")
            val ok = runCatching {
                assets.open(assetPath).use { inp ->
                    FileOutputStream(tmp).use { out -> inp.copyTo(out, 64 * 1024) }
                }
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
            }.getOrDefault(false)
            if (!ok && tmp.exists()) runCatching { tmp.delete() }
        }

        val edDir = espeakDataDir(context)
        if (!File(edDir, "phondata").isFile) {
            runCatching {
                assets.open("vio/espeak-ng-data.zip").use { rawIn ->
                    ZipInputStream(rawIn).use { zis ->
                        var entry = zis.nextEntry
                        val canonicalRoot = edDir.canonicalPath + File.separator
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val outFile = File(edDir, entry.name)
                                if (outFile.canonicalPath.startsWith(canonicalRoot)) {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { zos -> zis.copyTo(zos) }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            }
        }
        bundledProvisioned = File(edDir, "phondata").isFile &&
            vadFile(context).isFile &&
            wakeWhisperFile(context).isFile
    }

    /**
     * Automatically cleans up legacy oversized phone-crashing models (1.6 GB / 574 MB Turbo weights)
     * or unused English-only Moonshine files so Snapdragon/mobile devices never hit native OOM.
     */
    fun cleanupOversizedModels(context: Context) {
        val dir = modelDir(context)
        listOf(
            "ggml-large-v3-turbo.bin",
            "ggml-large-v3-turbo.bin.part",
            "ggml-large-v3-turbo-q5_0.bin",
            "ggml-large-v3-turbo-q5_0.bin.part",
            "ggml-base.bin",
        ).forEach { name ->
            runCatching { File(dir, name).takeIf { it.exists() }?.delete() }
        }
        dir.listFiles()?.filter { it.name.startsWith("moonshine_") }?.forEach {
            runCatching { it.delete() }
        }
    }

    fun installedPiperVoiceIds(context: Context): Set<String> {
        val dir = modelDir(context)
        return dir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.name.endsWith(".onnx") && it.length() > 500_000L }
            ?.map { it.name.removeSuffix(".onnx") }
            ?.filter { id -> piperConfigFile(context, id).let { cfg -> cfg.isFile && cfg.length() > 100L } }
            ?.toSet()
            .orEmpty()
    }

    fun findInstalledPiperForLanguage(
        context: Context,
        familyPrefix: String,
        preferredGender: VoiceGender? = null,
    ): String? {
        val matches = installedPiperVoiceIds(context)
            .filter { it.startsWith("${familyPrefix}_", ignoreCase = true) }
        if (matches.isEmpty()) return null
        if (preferredGender == null) return matches.first()
        val wantFemale = preferredGender == VoiceGender.FEMALE
        return matches.firstOrNull { PiperVoiceCatalog.isVoiceFemale(it) == wantFemale }
    }

    fun refreshStatus(context: Context) {
        ensureBundledDefaults(context)
        cleanupOversizedModels(context)
        val vadOk = vadFile(context).let { it.isFile && it.length() > 500_000L }
        val asrOk = OfflineAsrTier.entries.any { isWhisperInstalled(context, it) }
        val installedPipers = installedPiperVoiceIds(context)
        val piperF = installedPipers.any { id ->
            PiperVoiceCatalog.findById(id)?.isFemaleHint == true || id.contains("female", ignoreCase = true) || id == PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID
        }
        val piperM = installedPipers.any { id ->
            PiperVoiceCatalog.findById(id)?.isFemaleHint == false && !id.contains("female", ignoreCase = true)
        }
        _status.value = _status.value.copy(
            vadInstalled = vadOk,
            asrInstalled = asrOk,
            piperFemaleInstalled = piperF,
            piperMaleInstalled = piperM,
            installedPiperIds = installedPipers,
        )
    }

    suspend fun downloadPiperVoice(context: Context, gender: VoiceGender) {
        val id = defaultPiperIdForGender(gender)
        val cat = PiperVoiceCatalog.findById(id)
        if (cat != null) {
            downloadCatalogPiperVoice(context, cat)
        } else {
            downloadPiperVoice(context, PiperVoiceOption.defaultForGender(gender))
        }
    }

    suspend fun downloadDefaultPiperPair(context: Context) = withContext(Dispatchers.IO) {
        ensureBundledDefaults(context)
        val ryan = PiperVoiceCatalog.findById(PiperVoiceCatalog.PRELOADED_DEFAULT_MALE_ID)
        if (ryan != null && !isPiperIdInstalled(context, ryan.id)) {
            downloadCatalogPiperVoice(context, ryan)
        }
    }

    suspend fun downloadPiperVoice(context: Context, option: PiperVoiceOption) = withContext(Dispatchers.IO) {
        downloadPiperPair(context, option.id, "Piper ${option.label}", option.repoPath, "${option.repoPath}.json")
    }

    suspend fun downloadCatalogPiperVoice(context: Context, voice: PiperCatalogVoice) = withContext(Dispatchers.IO) {
        downloadPiperPair(context, voice.id, "Piper ${voice.displayName}", voice.onnxRepoPath, voice.jsonRepoPath)
    }

    private suspend fun downloadPiperPair(
        context: Context,
        id: String,
        label: String,
        onnxRepoPath: String,
        jsonRepoPath: String,
    ) {
        if (_status.value.downloading) return
        _status.value = _status.value.copy(
            downloading = true,
            progress = 0f,
            detail = "Connecting for $label...",
            piperDetail = "Downloading $label...",
        )
        val onnxUrl = "$PIPER_HF_BASE$onnxRepoPath"
        val cfgUrl = "$PIPER_HF_BASE$jsonRepoPath"
        val pair = listOf(cfgUrl to piperConfigFile(context, id), onnxUrl to piperModelFile(context, id))
        try {
            pair.forEachIndexed { idx, (url, target) ->
                val base = idx.toFloat() / pair.size
                val span = 1f / pair.size
                downloadFile(url, target) { frac ->
                    _status.value = _status.value.copy(
                        downloading = true,
                        progress = (base + frac * span).coerceIn(0f, 1f),
                        detail = "Downloading $label (${(frac * 100).toInt()}%)",
                        piperDetail = "Downloading $label (${(frac * 100).toInt()}%)",
                    )
                }
            }
            _status.value = _status.value.copy(
                downloading = false,
                progress = 1f,
                detail = "$label ready offline",
                piperDetail = "$label ready offline",
            )
        } catch (t: Throwable) {
            val err = "Download failed: ${t.message ?: "error"}"
            _status.value = _status.value.copy(downloading = false, detail = err, piperDetail = err)
        } finally {
            refreshStatus(context)
        }
    }

    fun deletePiperVoice(context: Context, id: String) {
        PiperOnnxSynthesizer.release()
        runCatching { piperModelFile(context, id).delete() }
        runCatching { piperConfigFile(context, id).delete() }
        refreshStatus(context)
    }

    suspend fun downloadVoicePack(context: Context, tier: OfflineAsrTier = AssistantSettingsStore.offlineAsrTier.value) = withContext(Dispatchers.IO) {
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
            AssistantSettingsStore.log("Downloaded offline Silero VAD + ${tier.label}")
            _status.value = _status.value.copy(
                downloading = false,
                progress = 1f,
                detail = "${tier.label} ready offline",
                whisperDetail = "${tier.label} ready offline",
            )
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Voice pack download error: ${t.message}")
            val err = "Download failed: ${t.message ?: "network error"}"
            _status.value = _status.value.copy(downloading = false, detail = err, whisperDetail = err)
        } finally {
            refreshStatus(context)
        }
    }

    fun deleteModels(context: Context) {
        SileroVadEngine.release()
        WhisperNativeBridge.release()
        PiperOnnxSynthesizer.release()
        cleanupOversizedModels(context)
        runCatching { vadFile(context).delete() }
        OfflineAsrTier.entries.forEach { t ->
            runCatching { whisperModelFile(context, t).delete() }
        }
        PiperVoiceOption.entries.forEach { opt ->
            runCatching { piperModelFile(context, opt).delete() }
            runCatching { piperConfigFile(context, opt).delete() }
        }
        _status.value = ModelDownloadStatus(detail = "Removed downloaded models")
        refreshStatus(context)
    }

    private fun downloadFile(urlStr: String, dest: File, onProgress: (Float) -> Unit) {
        val part = File(dest.parentFile, "${dest.name}.part")
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 45_000
            setRequestProperty("User-Agent", "VetroWave-Vio/1.0")
        }
        try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code for ${dest.name}" }
            val total = conn.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(part).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            if (dest.exists()) dest.delete()
            check(part.renameTo(dest)) { "Could not save ${dest.name}" }
        } finally {
            if (part.exists()) runCatching { part.delete() }
            conn.disconnect()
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
    private var session: OrtSession? = null
    private var state = FloatArray(2 * 1 * 128)
    private val reusableFloats = FloatArray(512)
    private val reusableSr = longArrayOf(16_000L)

    fun resetState() {
        synchronized(vadLock) {
            state.fill(0f)
        }
    }

    fun ensureLoaded(context: Context): Boolean = synchronized(vadLock) {
        if (session != null) return@synchronized true
        val file = VoiceModelDownloader.vadFile(context)
        if (!file.isFile || file.length() < 500_000L) return@synchronized false
        runCatching {
            val env = OrtEnvironment.getEnvironment()
            OrtSession.SessionOptions().use { opts ->
                opts.setIntraOpNumThreads(1)
                opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                session = env.createSession(file.absolutePath, opts)
            }
            state.fill(0f)
            true
        }.getOrElse {
            AssistantSettingsStore.log("Silero VAD load failed: ${it.message}")
            false
        }
    }

    fun inferProbability(pcm512: ShortArray, offset: Int = 0): Float? = synchronized(vadLock) {
        val sess = session ?: return@synchronized null
        if (pcm512.size - offset < 512) return@synchronized null
        var inTensor: OnnxTensor? = null
        var srTensor: OnnxTensor? = null
        var stateTensor: OnnxTensor? = null
        runCatching {
            val env = OrtEnvironment.getEnvironment()
            for (i in 0 until 512) {
                reusableFloats[i] = pcm512[offset + i] / 32768f
            }
            inTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(reusableFloats), longArrayOf(1L, 512L))
            srTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(reusableSr), longArrayOf())
            stateTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(state), longArrayOf(2L, 1L, 128L))
            val inputs = mapOf("input" to inTensor!!, "sr" to srTensor!!, "state" to stateTensor!!)
            sess.run(inputs).use { results ->
                val probArr = (results[0].value as? Array<*>)?.firstOrNull() as? FloatArray
                val prob = probArr?.firstOrNull() ?: 0f
                val nextState = results[1].value
                flattenFloatsInto(nextState, state)
                prob
            }
        }.getOrNull().also {
            runCatching { inTensor?.close() }
            runCatching { srTensor?.close() }
            runCatching { stateTensor?.close() }
        }
    }

    private fun flattenFloatsInto(value: Any?, target: FloatArray) {
        var idx = 0
        fun visit(v: Any?) {
            when (v) {
                is FloatArray -> {
                    val count = minOf(v.size, target.size - idx)
                    if (count > 0) {
                        System.arraycopy(v, 0, target, idx, count)
                        idx += count
                    }
                }
                is Array<*> -> v.forEach(::visit)
            }
        }
        visit(value)
    }

    fun release() {
        synchronized(vadLock) {
            runCatching { session?.close() }
            session = null
        }
    }
}

