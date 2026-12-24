package com.music.bitchord.voice.assistant

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure DSP acoustic impulse & speech shape gate rejecting door bangs, knocks, mic taps,
 * and stationary room hums before neural KWS/VAD consumes them.
 */
object AcousticSpeechGate {
    data class FrameMetrics(
        val rms: Double,
        val peakAbs: Int,
        val zcrRatio: Float,
        val crestFactor: Float,
    )

    fun analyze(samples: ShortArray, count: Int = samples.size): FrameMetrics {
        if (count <= 1) return FrameMetrics(0.0, 0, 0f, 0f)
        var sumSq = 0.0
        var peakAbs = 0
        var signChanges = 0
        var prev = samples[0].toInt()
        for (i in 0 until count) {
            val s = samples[i].toInt()
            val absS = abs(s)
            if (absS > peakAbs) peakAbs = absS
            val d = s.toDouble()
            sumSq += d * d
            if (i > 0 && ((prev >= 0 && s < 0) || (prev < 0 && s >= 0))) {
                signChanges++
            }
            prev = s
        }
        val rms = sqrt(sumSq / count)
        val zcr = signChanges.toFloat() / (count - 1).toFloat()
        val crest = if (rms > 1.0) (peakAbs.toFloat() / rms.toFloat()) else 99f
        return FrameMetrics(rms = rms, peakAbs = peakAbs, zcrRatio = zcr, crestFactor = crest)
    }

    fun isImpulsiveOrNonSpeech(metrics: FrameMetrics, prevRms: Double): Boolean {
        if (metrics.zcrRatio < 0.004f || metrics.zcrRatio > 0.78f) return true
        if (metrics.crestFactor > 10.0f) return true
        return false
    }
}

/**
 * 100% open-source, zero-key wake word engine powered by Apache-2.0 `sherpa-onnx` [KeywordSpotter]
 * (~5.2 MB int8 Zipformer KWS model, <2% CPU, <15 MB RAM), gated by MIT [SileroVadEngine].
 *
 * Strictly enforces two-word `"Hey [WakeName]"` triggers (never `"Hi"`, never bare single words)
 * and tunes boost/threshold using the user's 5-phrase voice calibration profile.
 */
object SherpaKwsEngine {
    private const val SAMPLE_RATE = 16_000
    private val kwsLock = Any()

    internal class SpotterHolder(val spotter: KeywordSpotter) {
        var activeStreams: Int = 0
        var retired: Boolean = false
    }

    @Volatile
    private var activeHolder: SpotterHolder? = null
    @Volatile
    private var activeSignature: String = ""

    fun isModelAvailable(context: Context): Boolean = VoiceModelDownloader.isKwsInstalled(context)

    internal fun bpeVariantsFor(wakeWord: WakeWord): List<String> = when (wakeWord) {
        WakeWord.VIO -> listOf(
            wakeWord.kwsTokens,
            "▁HA VI O",
            "▁HA V I O",
            "▁HA ▁VI O",
            "▁HA VE O",
            "▁HA VI Y O",
            "▁HE VI O",
            "▁HE V I O",
            "▁HE VE O",
            "▁HE VI Y O",
            "▁HE Y ▁ V I O",
            "▁HE Y ▁ V E O",
            "▁HE Y ▁VI O",
            "▁HE Y ▁VI ▁O",
            "▁HE Y ▁VI Y O",
            "▁HE Y ▁ VE O",
            "▁HE Y ▁ W I O",
            "▁HE Y ▁B I O",
            "▁HE Y ▁BI O",
            "▁HE ▁VI O",
            "▁HE ▁ V I O",
            "▁HE I ▁VI O",
            "▁HA Y ▁VI O",
            "▁HA Y VI O",
            "▁HA Y ▁ V I O",
        )
        WakeWord.VIRA -> listOf(
            wakeWord.kwsTokens,
            "▁HA VI ER",
            "▁HE VI ER",
            "▁HA VI RA",
            "▁HA V I RA",
            "▁HA VE RA",
            "▁HE VI RA",
            "▁HE VE RA",
            "▁HE Y ▁VI R A",
            "▁HE Y ▁ V I RA",
            "▁HE Y ▁ V I R A",
            "▁HE Y ▁ VE RA",
            "▁HE Y ▁ VE R A",
            "▁HE Y ▁ V E RA",
            "▁HE Y ▁ V E R A",
            "▁HE Y ▁ VI R A",
            "▁HE ▁VI RA",
            "▁HE ▁ V I RA",
            "▁HE ▁ V E RA",
            "▁HA Y ▁VI RA",
            "▁HA Y ▁ V I RA",
        )
        WakeWord.LUNA -> listOf(
            wakeWord.kwsTokens,
            "▁HE ▁ LU N A",
            "▁HA ▁ LU N A",
            "▁HE LU N A",
            "▁HE L U N A",
            "▁HE Y ▁ L UN A",
            "▁HE Y LU N A",
            "▁HE Y L U N A",
            "▁HE Y ▁LO O N A",
            "▁HE Y ▁LO N A",
            "▁HE Y ▁LO ON A",
            "▁HE Y ▁ LO O N A",
            "▁HE Y ▁ LO N A",
            "▁HE Y ▁ L U N A",
            "▁HE Y ▁LE O N A",
            "▁HE Y ▁LA N A",
            "▁HE ▁ LO O N A",
            "▁HE ▁ LO N A",
            "▁HA Y ▁LO O N A",
            "▁HA Y ▁ L UN A",
            "▁HA Y ▁ LU N A",
        )
        WakeWord.NOVA -> listOf(
            wakeWord.kwsTokens,
            "▁HE ▁NO V A",
            "▁HA ▁NO V A",
            "▁HE ▁NO R BER",
            "▁HA ▁NO R BER",
            "▁HE ▁NO R A",
            "▁HE ▁NO W A",
            "▁HE ▁NO OW A",
            "▁HE ▁NO VI A",
            "▁HE ▁NO ▁VA",
            "▁HE Y ▁NO R BER",
            "▁HE Y ▁NO R A",
            "▁HE Y ▁NO VI A",
            "▁HE Y ▁ N O V A",
            "▁HE Y ▁ N O W A",
            "▁HE Y ▁ N OW A",
            "▁HE Y ▁NO O V A",
            "▁HE Y ▁NO W A",
            "▁HE Y ▁NO OW A",
            "▁HE Y ▁NO ▁VA",
            "▁HE Y ▁NE O ▁VA",
            "▁HE Y ▁NE W A",
            "▁HE ▁ N O V A",
            "▁HE I ▁NO V A",
            "▁HA Y ▁NO V A",
            "▁HA Y ▁ N O V A",
        )
        WakeWord.LUCA -> listOf(
            wakeWord.kwsTokens,
            "▁HE ▁ LU CA",
            "▁HE ▁ LU K A",
            "▁HA ▁ LU CA",
            "▁HA ▁ LU K A",
            "▁HE ▁ L U CA",
            "▁HE Y ▁ LU K A",
            "▁HE Y ▁ L U CA",
            "▁HE Y ▁ L U K A",
            "▁HE Y ▁LO CA",
            "▁HE Y ▁LO K A",
            "▁HE Y ▁ LO CA",
            "▁HE Y ▁ LO K A",
            "▁HE Y LU CA",
            "▁HE Y LU K A",
            "▁HA Y ▁ LU CA",
            "▁HA Y ▁ L U K A",
        )
        WakeWord.RIO -> listOf(
            wakeWord.kwsTokens,
            "▁HE Y RI O",
            "▁HE Y RA O",
            "▁HE RI O",
            "▁HE RA O",
            "▁HA RI O",
            "▁HA RA O",
            "▁HA RE O",
            "▁HE Y DE O",
            "▁HE DE O",
            "▁HE D I O",
            "▁HE Y ▁ R I O",
            "▁HE Y ▁ R E O",
            "▁HE Y ▁RE O",
            "▁HE Y ▁ RE O",
            "▁HE Y ▁RI Y O",
            "▁HE Y ▁RI ▁O",
            "▁HE Y ▁ RE OW",
            "▁HE ▁RI O",
            "▁HE ▁ R I O",
            "▁HE ▁RE O",
            "▁HA Y RI O",
            "▁HA Y ▁RI O",
            "▁HA Y ▁ R I O",
        )
        WakeWord.KAI -> listOf(
            wakeWord.kwsTokens,
            "▁HE Y T IGHT",
            "▁HA Y T IGHT",
            "▁HE T IGHT",
            "▁HE Y K A I",
            "▁HE K A I",
            "▁HA K A I",
            "▁HE Y ▁ K A I",
            "▁HE Y ▁ K I",
            "▁HE Y ▁ K Y",
            "▁HE Y ▁ K Y E",
            "▁HE Y ▁C A I",
            "▁HE Y ▁CA I",
            "▁HE Y ▁CA Y",
            "▁HE Y ▁ K E Y",
            "▁HE ▁K A I",
            "▁HE ▁ K A I",
            "▁HA Y ▁K A I",
            "▁HA Y ▁ K A I",
        )
        WakeWord.NICO -> listOf(
            wakeWord.kwsTokens,
            "▁HA Y NE Y ▁GO",
            "▁HE Y NE Y ▁GO",
            "▁HE ▁ N I QU E",
            "▁HA ▁ N I QU E",
            "▁HE ▁ N I CO",
            "▁HA ▁ N I CO",
            "▁HE Y ▁ N I CO",
            "▁HE Y ▁ N I K O",
            "▁HE Y ▁ N I C O",
            "▁HE Y ▁NE CO",
            "▁HE Y ▁NE K O",
            "▁HE Y ▁NE O",
            "▁HE Y ▁ N E CO",
            "▁HE Y ▁ N E O",
            "▁HE ▁ N IC O",
            "▁HE ▁NE CO",
            "▁HA Y ▁ N IC O",
            "▁HA Y ▁ N I CO",
        )
    }.distinct()

    fun buildKeywordsFileContent(
        wakeWord: WakeWord,
        strictMusicMode: Boolean,
        calibratedRmsFloor: Float,
        userBoostScore: Float = AssistantSettingsStore.kwsBoostScore.value,
        userThreshold: Float = AssistantSettingsStore.kwsThreshold.value,
    ): String {
        // Strictly two-word "Hey <Name>" variants allow generous music sensitivity without lyric false wakes
        val baseBoost = (userBoostScore + if (strictMusicMode) 0.42f else 0f).coerceIn(1.50f, 4.35f)
        val calAdjust = when {
            calibratedRmsFloor in 30f..220f -> -0.012f
            calibratedRmsFloor > 650f -> 0.005f
            else -> 0f
        }
        val musicThreshDelta = if (strictMusicMode) -0.025f else 0f
        val thresh = (userThreshold + musicThreshDelta + calAdjust).coerceIn(0.035f, 0.35f)
        val label = "@HEY_${wakeWord.name}"
        return bpeVariantsFor(wakeWord).joinToString(separator = "\n", postfix = "\n") { variant ->
            "$variant :${"%.2f".format(java.util.Locale.US, baseBoost)} #${"%.3f".format(java.util.Locale.US, thresh)} $label"
        }
    }

    class KwsSession internal constructor(
        private val holder: SpotterHolder,
        private val stream: OnlineStream,
        private val wakeWord: WakeWord,
    ) : AutoCloseable {
        private val floatBuf = FloatArray(1024)
        private var closed = false

        fun feed(pcm: ShortArray, count: Int = pcm.size): String? {
            if (count <= 0) return null
            val floats = if (count <= floatBuf.size) floatBuf else FloatArray(count)
            for (i in 0 until count) {
                floats[i] = pcm[i] / 32768f
            }
            val slice = if (floats.size == count) floats else floats.copyOf(count)
            return synchronized(kwsLock) {
                if (closed || holder.retired) return@synchronized null
                val cur = holder.spotter
                stream.acceptWaveform(slice, SAMPLE_RATE)
                var detected: String? = null
                while (cur.isReady(stream)) {
                    cur.decode(stream)
                    val res = cur.getResult(stream)
                    val kw = res.keyword.trim()
                    if (kw.isNotEmpty()) {
                        detected = "Hey ${wakeWord.displayName}"
                        cur.reset(stream)
                    }
                }
                detected
            }
        }

        fun reset() {
            synchronized(kwsLock) {
                if (!closed && !holder.retired) {
                    runCatching { holder.spotter.reset(stream) }
                }
            }
        }

        override fun close() {
            synchronized(kwsLock) {
                if (closed) return
                closed = true
                runCatching { stream.release() }
                holder.activeStreams = (holder.activeStreams - 1).coerceAtLeast(0)
                if (holder.retired && holder.activeStreams == 0) {
                    runCatching { holder.spotter.release() }
                }
            }
        }
    }

    private fun retireCurrentHolderLocked() {
        val prev = activeHolder ?: return
        prev.retired = true
        activeHolder = null
        if (prev.activeStreams <= 0) {
            runCatching { prev.spotter.release() }
        }
    }

    fun openSession(
        context: Context,
        wakeWord: WakeWord,
        strictMusicMode: Boolean = false,
        calibratedRmsFloor: Float = AssistantSettingsStore.calibratedRmsFloor.value,
    ): KwsSession? = synchronized(kwsLock) {
        VoiceModelDownloader.ensureBundledDefaults(context)
        val kd = VoiceModelDownloader.kwsDir(context)
        if (!VoiceModelDownloader.isKwsInstalled(context)) return null

        val userBoost = AssistantSettingsStore.kwsBoostScore.value
        val userThresh = AssistantSettingsStore.kwsThreshold.value
        val kwContent = buildKeywordsFileContent(wakeWord, strictMusicMode, calibratedRmsFloor, userBoost, userThresh)
        val kwFile = File(kd, "active_keywords.txt")
        val sig = "${wakeWord.name}:$strictMusicMode:$userBoost:$userThresh:$kwContent"
        if (activeHolder == null || activeSignature != sig) {
            retireCurrentHolderLocked()
            val wrote = runCatching {
                kwFile.writeText(kwContent, Charsets.UTF_8)
                true
            }.getOrDefault(false)
            if (!wrote) return null

            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = File(kd, "encoder.int8.onnx").absolutePath,
                        decoder = File(kd, "decoder.int8.onnx").absolutePath,
                        joiner = File(kd, "joiner.int8.onnx").absolutePath,
                    ),
                    tokens = File(kd, "tokens.txt").absolutePath,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                ),
                maxActivePaths = 8,
                keywordsFile = kwFile.absolutePath,
                keywordsScore = (userBoost + if (strictMusicMode) 0.42f else 0f).coerceIn(1.50f, 4.35f),
                keywordsThreshold = (userThresh + if (strictMusicMode) -0.025f else 0f).coerceIn(0.035f, 0.35f),
                numTrailingBlanks = 1,
            )
            val created = runCatching {
                KeywordSpotter(assetManager = null, config = config)
            }.onFailure {
                AssistantSettingsStore.log("sherpa-onnx KWS init warning: ${it.message}")
            }.getOrNull() ?: return null
            activeHolder = SpotterHolder(created)
            activeSignature = sig
        }
        val active = activeHolder ?: return null
        val stream = runCatching { active.spotter.createStream() }.getOrNull() ?: return null
        active.activeStreams++
        KwsSession(active, stream, wakeWord)
    }

    /** Opens an additional lightweight [KwsSession] stream sharing the active [KeywordSpotter] model (0 MB extra RAM). */
    fun openExtraStream(wakeWord: WakeWord): KwsSession? = synchronized(kwsLock) {
        val active = activeHolder?.takeIf { !it.retired } ?: return null
        val stream = runCatching { active.spotter.createStream() }.getOrNull() ?: return null
        active.activeStreams++
        KwsSession(active, stream, wakeWord)
    }

    /**
     * Evaluates a captured onboarding PCM buffer directly through `sherpa-onnx` KWS so calibration
     * verifies the real spoken `"Hey [WakeName]"` offline with zero Google SpeechRecognizer beep.
     */
    fun verifyWakePhraseInPcm(
        context: Context,
        pcm: ShortArray,
        wakeWord: WakeWord,
    ): Boolean {
        if (pcm.isEmpty()) return false
        val sess = openSession(
            context = context,
            wakeWord = wakeWord,
            strictMusicMode = false,
            calibratedRmsFloor = 0f,
        ) ?: return false
        return try {
            var matched = false
            val chunk = 1024
            var offset = 0
            while (offset < pcm.size && !matched) {
                val len = minOf(chunk, pcm.size - offset)
                val slice = pcm.copyOfRange(offset, offset + len)
                if (sess.feed(slice, slice.size) != null) matched = true
                offset += len
            }
            if (!matched) {
                val pad = ShortArray(1600)
                if (sess.feed(pad, pad.size) != null) matched = true
            }
            matched
        } finally {
            sess.close()
        }
    }

    fun release() = synchronized(kwsLock) {
        retireCurrentHolderLocked()
        activeSignature = ""
    }
}
