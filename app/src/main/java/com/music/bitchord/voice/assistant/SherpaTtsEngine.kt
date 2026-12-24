package com.music.bitchord.voice.assistant

import android.content.Context
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

/**
 * 100% open-source runtime powered by Apache-2.0 `sherpa-onnx` [OfflineTts].
 *
 * Looks for user-downloaded optional packs under `filesDir/vio_models/tts/`:
 * 1) `supertonic3/` (`csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11`, OpenRAIL-M weights,
 *    31 languages incl. EN/HI/ES/PT/FR with Female F1–F5 & Male M1–M5 styles, optional user download)
 * 2) `kokoro/` (Apache-2.0 Kokoro-82M int8 multi-lang)
 * 3) `piper/<lang>/` (MIT / CC0 / CC-BY Piper VITS voices)
 *
 * Zero TTS weights are bundled in the APK so APK size stays well below the 100 MB target.
 */
object SherpaTtsEngine {
    data class SynthPcm(
        val pcm16: ByteArray,
        val sampleRate: Int,
        val backendLabel: String,
    )

    private val ttsLock = Any()

    @Volatile
    private var activeTts: OfflineTts? = null

    @Volatile
    private var activeSignature: String = ""

    private val supertonicSupportedLangs = setOf(
        "en", "ko", "ja", "ar", "bg", "cs", "da", "de", "el", "es", "et", "fi", "fr",
        "hi", "hr", "hu", "id", "it", "lt", "lv", "nl", "pl", "pt", "ro", "ru", "sk",
        "sl", "sv", "tr", "uk", "vi",
    )

    fun ttsRootDir(context: Context): File =
        File(VoiceModelDownloader.modelDir(context), "tts").apply { mkdirs() }

    fun supertonicDir(context: Context): File = File(ttsRootDir(context), "supertonic3")

    fun kokoroDir(context: Context): File = File(ttsRootDir(context), "kokoro")

    fun piperDir(context: Context, langFamily: String): File =
        File(ttsRootDir(context), "piper/${langFamily.lowercase().substringBefore('-')}")

    fun isSupertonicInstalled(context: Context): Boolean {
        val dir = supertonicDir(context)
        return File(dir, "duration_predictor.int8.onnx").let { it.isFile && it.length() > 1_000_000L } &&
            File(dir, "text_encoder.int8.onnx").let { it.isFile && it.length() > 15_000_000L } &&
            File(dir, "vector_estimator.int8.onnx").let { it.isFile && it.length() > 30_000_000L } &&
            File(dir, "vocoder.int8.onnx").let { it.isFile && it.length() > 10_000_000L } &&
            File(dir, "tts.json").let { it.isFile && it.length() > 500L } &&
            File(dir, "unicode_indexer.bin").let { it.isFile && it.length() > 10_000L } &&
            File(dir, "voice.bin").let { it.isFile && it.length() > 50_000L }
    }

    fun isKokoroInstalled(context: Context): Boolean {
        val dir = kokoroDir(context)
        val model = File(dir, "model.int8.onnx").takeIf { it.isFile && it.length() > 30_000_000L }
            ?: File(dir, "model.onnx").takeIf { it.isFile && it.length() > 30_000_000L }
            ?: return false
        return model.isFile &&
            File(dir, "voices.bin").let { it.isFile && it.length() > 50_000L } &&
            File(dir, "tokens.txt").let { it.isFile && it.length() > 100L }
    }

    fun isPiperInstalledFor(context: Context, langFamily: String): Boolean {
        val dir = piperDir(context, langFamily)
        if (!dir.isDirectory) return false
        val hasOnnx = dir.listFiles()?.any { it.isFile && it.name.endsWith(".onnx") && it.length() > 5_000_000L } == true
        val hasTokens = File(dir, "tokens.txt").let { it.isFile && it.length() > 50L }
        return hasOnnx && hasTokens
    }

    fun describeInstalledPacks(context: Context): String {
        val sup = if (isSupertonicInstalled(context)) "supertonic3-int8(OpenRAIL-M)" else "supertonic3:none"
        val kokoro = if (isKokoroInstalled(context)) "kokoro-int8(Apache-2.0)" else "kokoro:none"
        val piperLangs = listOf("en", "hi", "es", "pt", "fr").filter { isPiperInstalledFor(context, it) }
        return "$sup · $kokoro · piper=${if (piperLangs.isEmpty()) "none" else piperLangs.joinToString(",")}"
    }

    internal fun resolveSupertonicSpeakerId(gender: VoiceGender, preset: VioVoicePreset): Int =
        if (gender == VoiceGender.FEMALE) {
            when (preset) {
                VioVoicePreset.LUNA -> 0 // F1
                VioVoicePreset.VIRA -> 1 // F2
                VioVoicePreset.NOVA -> 2 // F3
                VioVoicePreset.ARIA -> 3 // F4
                VioVoicePreset.CUSTOM_API -> 0
            }
        } else {
            when (preset) {
                VioVoicePreset.LUNA -> 5 // M1
                VioVoicePreset.VIRA -> 6 // M2
                VioVoicePreset.NOVA -> 7 // M3
                VioVoicePreset.ARIA -> 8 // M4
                VioVoicePreset.CUSTOM_API -> 5
            }
        }

    private fun resolveKokoroSpeakerId(langFamily: String, gender: VoiceGender, preset: VioVoicePreset): Int? {
        val base = langFamily.lowercase().substringBefore('-')
        // Kokoro v1.0 multi-lang French only provides ff_siwis (Female); return null for French Male rather than substituting.
        return when (base) {
            "en" -> if (gender == VoiceGender.MALE) {
                when (preset) {
                    VioVoicePreset.VIRA -> 10
                    else -> 9
                }
            } else {
                when (preset) {
                    VioVoicePreset.VIRA -> 1
                    VioVoicePreset.NOVA -> 2
                    else -> 0
                }
            }
            "hi" -> if (gender == VoiceGender.MALE) 2 else 0
            "es" -> if (gender == VoiceGender.MALE) 1 else 0
            "pt" -> if (gender == VoiceGender.MALE) 1 else 0
            "fr" -> if (gender == VoiceGender.MALE) null else 0
            else -> if (gender == VoiceGender.MALE) 1 else 0
        }
    }

    fun synthesize(
        context: Context,
        text: String,
        langFamily: String,
        gender: VoiceGender,
        preset: VioVoicePreset,
        speed: Float,
    ): SynthPcm? {
        if (text.isBlank()) return null
        val normalizedLang = langFamily.lowercase().substringBefore('-')
        // 1) Supertonic 3 int8 (if user chose to download it): 31 languages with distinct F1–F5 & M1–M5 styles
        if (normalizedLang in supertonicSupportedLangs && isSupertonicInstalled(context)) {
            val sid = resolveSupertonicSpeakerId(gender, preset)
            val supPcm = runSupertonic(context, text, normalizedLang, sid, speed)
            if (supPcm != null) return supPcm
        }
        // 2) Kokoro-82M int8 (Apache-2.0) when downloaded and gender is supported for that language
        if (isKokoroInstalled(context)) {
            val sid = resolveKokoroSpeakerId(normalizedLang, gender, preset)
            if (sid != null) {
                val kokoroPcm = runKokoro(context, text, normalizedLang, sid, speed)
                if (kokoroPcm != null) return kokoroPcm
            }
        }
        // 3) Per-language Piper VITS (MIT) when downloaded
        if (isPiperInstalledFor(context, normalizedLang)) {
            val piperPcm = runPiperVits(context, text, normalizedLang, gender, speed)
            if (piperPcm != null) return piperPcm
        }
        return null
    }

    private fun runSupertonic(
        context: Context,
        text: String,
        lang: String,
        sid: Int,
        speed: Float,
    ): SynthPcm? = synchronized(ttsLock) {
        val dir = supertonicDir(context)
        val sig = "supertonic3:${dir.absolutePath}"
        val tts = ensureEngine(sig) {
            OfflineTts(
                null,
                OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        supertonic = OfflineTtsSupertonicModelConfig(
                            durationPredictor = File(dir, "duration_predictor.int8.onnx").absolutePath,
                            textEncoder = File(dir, "text_encoder.int8.onnx").absolutePath,
                            vectorEstimator = File(dir, "vector_estimator.int8.onnx").absolutePath,
                            vocoder = File(dir, "vocoder.int8.onnx").absolutePath,
                            ttsJson = File(dir, "tts.json").absolutePath,
                            unicodeIndexer = File(dir, "unicode_indexer.bin").absolutePath,
                            voiceStyle = File(dir, "voice.bin").absolutePath,
                        ),
                        numThreads = 2,
                        debug = false,
                        provider = "cpu",
                    ),
                    maxNumSentences = 1,
                ),
            )
        } ?: return@synchronized null

        val safeSid = sid.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
        val genCfg = GenerationConfig(
            silenceScale = 0.2f,
            speed = speed.coerceIn(0.75f, 1.45f),
            sid = safeSid,
            numSteps = 5,
            extra = mapOf("lang" to lang),
        )
        val audio = runCatching { tts.generateWithConfig(text, genCfg) }.getOrNull()
            ?: return@synchronized null
        val samples = audio.samples
        if (samples.isEmpty() || audio.sampleRate <= 0) return@synchronized null
        return@synchronized SynthPcm(
            pcm16 = floatToPcm16(samples),
            sampleRate = audio.sampleRate,
            backendLabel = "Supertonic-3 int8 (sid=$safeSid, lang=$lang)",
        )
    }

    private fun runKokoro(
        context: Context,
        text: String,
        lang: String,
        sid: Int,
        speed: Float,
    ): SynthPcm? = synchronized(ttsLock) {
        val dir = kokoroDir(context)
        val modelFile = File(dir, "model.int8.onnx").takeIf { it.isFile } ?: File(dir, "model.onnx")
        val voicesFile = File(dir, "voices.bin")
        val tokensFile = File(dir, "tokens.txt")
        val espeakData = File(dir, "espeak-ng-data").takeIf { it.isDirectory }?.absolutePath.orEmpty()
        val lexiconFiles = dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("lexicon") && it.name.endsWith(".txt") }
            ?.joinToString(",") { it.absolutePath }
            .orEmpty()
        val sig = "kokoro:${dir.absolutePath}:$lang"
        val tts = ensureEngine(sig) {
            OfflineTts(
                null,
                OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        kokoro = OfflineTtsKokoroModelConfig(
                            model = modelFile.absolutePath,
                            voices = voicesFile.absolutePath,
                            tokens = tokensFile.absolutePath,
                            dataDir = espeakData,
                            lexicon = lexiconFiles,
                            lang = lang,
                            lengthScale = 1.0f,
                        ),
                        numThreads = 2,
                        debug = false,
                        provider = "cpu",
                    ),
                    maxNumSentences = 1,
                ),
            )
        } ?: return@synchronized null

        val safeSid = sid.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
        val audio = runCatching { tts.generate(text, safeSid, speed.coerceIn(0.75f, 1.45f)) }.getOrNull()
            ?: return@synchronized null
        val samples = audio.samples
        if (samples.isEmpty() || audio.sampleRate <= 0) return@synchronized null
        return@synchronized SynthPcm(
            pcm16 = floatToPcm16(samples),
            sampleRate = audio.sampleRate,
            backendLabel = "Kokoro-82M (Apache-2.0)",
        )
    }

    private fun runPiperVits(
        context: Context,
        text: String,
        lang: String,
        gender: VoiceGender,
        speed: Float,
    ): SynthPcm? = synchronized(ttsLock) {
        val dir = piperDir(context, lang)
        val candidates = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".onnx") }.orEmpty()
        val picked = when (gender) {
            VoiceGender.FEMALE -> candidates.firstOrNull { !it.name.contains("male", ignoreCase = true) || it.name.contains("female", ignoreCase = true) }
            VoiceGender.MALE -> candidates.firstOrNull { it.name.contains("male", ignoreCase = true) && !it.name.contains("female", ignoreCase = true) }
        } ?: candidates.firstOrNull() ?: return@synchronized null

        val tokensFile = File(dir, "tokens.txt")
        val espeakData = File(dir, "espeak-ng-data").takeIf { it.isDirectory }?.absolutePath.orEmpty()
        val sig = "piper:${picked.absolutePath}"
        val tts = ensureEngine(sig) {
            OfflineTts(
                null,
                OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = picked.absolutePath,
                            tokens = tokensFile.absolutePath,
                            dataDir = espeakData,
                            noiseScale = 0.667f,
                            noiseScaleW = 0.8f,
                            lengthScale = 1.0f,
                        ),
                        numThreads = 2,
                        debug = false,
                        provider = "cpu",
                    ),
                    maxNumSentences = 1,
                ),
            )
        } ?: return@synchronized null

        val audio = runCatching { tts.generate(text, 0, speed.coerceIn(0.75f, 1.45f)) }.getOrNull()
            ?: return@synchronized null
        val samples = audio.samples
        if (samples.isEmpty() || audio.sampleRate <= 0) return@synchronized null
        return@synchronized SynthPcm(
            pcm16 = floatToPcm16(samples),
            sampleRate = audio.sampleRate,
            backendLabel = "Piper VITS (${picked.nameWithoutExtension})",
        )
    }

    private fun ensureEngine(signature: String, factory: () -> OfflineTts): OfflineTts? {
        if (activeTts != null && activeSignature == signature) return activeTts
        runCatching { activeTts?.release() }
        activeTts = null
        activeSignature = ""
        val created = runCatching(factory).getOrNull() ?: return null
        activeTts = created
        activeSignature = signature
        return created
    }

    private fun floatToPcm16(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = (samples[i].coerceIn(-1f, 1f) * 32767f).toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return out
    }

    fun release() {
        synchronized(ttsLock) {
            runCatching { activeTts?.release() }
            activeTts = null
            activeSignature = ""
        }
    }
}
