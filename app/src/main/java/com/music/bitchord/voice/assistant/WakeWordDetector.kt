package com.music.bitchord.voice.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

object WavPcmEncoder {
    fun encodePcm16Mono(pcmSamples: ShortArray, sampleRate: Int = 16_000): ByteArray {
        val dataSize = pcmSamples.size * 2
        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        out.write(header.array())
        val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcmSamples) pcmBuf.putShort(s)
        out.write(pcmBuf.array())
        return out.toByteArray()
    }
}

data class CapturedSpeech(
    val pcm: ShortArray,
    val wav: ByteArray,
)

data class OnboardingVoiceSample(
    val meanRms: Float,
    val ambientRms: Float,
    val pcm: ShortArray,
    val wav: ByteArray,
)

/**
 * Circular ring buffer keeping the last ~1.8s of 16 kHz audio so wake triggers
 * preserve `"Hey Vio"` + the command cleanly without clipping early syllables.
 */
private class PcmRingBuffer(capacitySamples: Int) {
    private val buf = ShortArray(capacitySamples)
    private var writePos = 0
    private var filled = 0

    fun write(src: ShortArray, count: Int) {
        for (i in 0 until count) {
            buf[writePos] = src[i]
            writePos = (writePos + 1) % buf.size
            if (filled < buf.size) filled++
        }
    }

    fun snapshot(): ShortArray {
        val out = ShortArray(filled)
        val start = (writePos - filled + buf.size) % buf.size
        for (i in 0 until filled) {
            out[i] = buf[(start + i) % buf.size]
        }
        return out
    }
}

/**
 * Captures mic audio cleanly for Stage 1 (Silero VAD ONNX when downloaded or adaptive speech detector)
 * and Stage 2 adaptive-gain PCM capture + Android live SpeechRecognizer support.
 */
class WakeWordDetector(private val context: Context) {
    companion object {
        const val SAMPLE_RATE = 16_000
        private const val VAD_FRAME = 512 // Required by Silero VAD v5 at 16 kHz (~32 ms)
    }

    @SuppressLint("MissingPermission")
    suspend fun monitorWakeWord(
        canRun: () -> Boolean,
        isMusicPlaying: () -> Boolean = { false },
        onLevel: (Float) -> Unit,
        onWakeAudioReady: suspend (preRollPcm: ShortArray) -> Boolean,
    ) = withContext(Dispatchers.IO) {
        VoiceModelDownloader.ensureBundledDefaults(context)
        val useSilero = SileroVadEngine.ensureLoaded(context)
        SileroVadEngine.resetState()
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(VAD_FRAME * 8)

        val record = openVoiceAudioRecord(minBuf) ?: return@withContext
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return@withContext
        }

        val aec = runCatching {
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            else null
        }.getOrNull()
        val ns = runCatching {
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            else null
        }.getOrNull()

        val candidates = Channel<ShortArray>(capacity = 2, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        val triggered = java.util.concurrent.atomic.AtomicBoolean(false)

        try {
            coroutineScope {
                val verifierJob = launch(Dispatchers.IO) {
                    try {
                        for (chunk in candidates) {
                            if (!canRun() || triggered.get()) break
                            val maxAbs = chunk.maxOfOrNull { kotlin.math.abs(it.toInt()) } ?: 1
                            val normalized = if (maxAbs in 70..8_500) {
                                val gain = (14_000f / maxAbs.toFloat()).coerceAtMost(8.0f)
                                ShortArray(chunk.size) { i ->
                                    (chunk[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                }
                            } else {
                                chunk
                            }
                            if (onWakeAudioReady(normalized)) {
                                triggered.set(true)
                                break
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        AssistantSettingsStore.log("Wake verifier guard recovered: ${t.message}")
                    }
                }

                val frame = ShortArray(VAD_FRAME)
                val ring = PcmRingBuffer((SAMPLE_RATE * 0.35).toInt()) // 350ms pre-roll before voice start
                val phrase = ArrayList<Short>(SAMPLE_RATE * 2)
                var inPhrase = false
                var ambientRms = 90.0
                var speechFrames = 0
                var quietFrames = 0
                var lastUiEmitMs = 0L
                var lastUiWasZero = true
                var lastVerifierDispatchMs = 0L
                var consecutiveMusicRejects = 0

                record.startRecording()
                while (coroutineContext.isActive && canRun() && !triggered.get()) {
                    val read = record.read(frame, 0, frame.size)
                    if (read <= 0) {
                        delay(12)
                        continue
                    }
                    val rms = computeRms(frame, read)
                    val now = System.currentTimeMillis()
                    val playingMusic = isMusicPlaying()
                    val calibrated = AssistantSettingsStore.calibratedRmsFloor.value
                    val baseFloor = if (calibrated > 120f) (calibrated * 0.14).coerceIn(48.0, 110.0) else 50.0
                    val minFloor = if (playingMusic) maxOf(baseFloor * 1.25, 85.0) else baseFloor
                    val energyGate = maxOf(ambientRms * (if (playingMusic) 1.38 else 1.30), minFloor)

                    if (!inPhrase && rms < energyGate) {
                        ambientRms = (ambientRms * 0.94 + rms * 0.06).coerceIn(35.0, if (playingMusic) 195.0 else 185.0)
                    }

                    val isVoice = if (rms <= energyGate) {
                        if (!lastUiWasZero && now - lastUiEmitMs > 240L) {
                            onLevel(0f)
                            lastUiEmitMs = now
                            lastUiWasZero = true
                        }
                        if (!inPhrase && speechFrames > 0) SileroVadEngine.resetState()
                        false
                    } else {
                        if (now - lastUiEmitMs > 220L) {
                            onLevel((rms / 2000.0).toFloat().coerceIn(0f, 1f))
                            lastUiEmitMs = now
                            lastUiWasZero = false
                        }
                        val sileroProb = if (useSilero && read == VAD_FRAME) SileroVadEngine.inferProbability(frame) else null
                        if (sileroProb != null) {
                            val reqProb = if (playingMusic) 0.34f else 0.28f
                            sileroProb >= reqProb && rms > minFloor
                        } else {
                            rms > maxOf(ambientRms * (if (playingMusic) 1.50 else 1.45), minFloor)
                        }
                    }

                    if (!inPhrase) {
                        ring.write(frame, read)
                        if (isVoice) {
                            speechFrames++
                            if (speechFrames >= 2) {
                                inPhrase = true
                                quietFrames = 0
                                phrase.clear()
                                val pre = ring.snapshot()
                                for (s in pre) phrase.add(s)
                            }
                        } else {
                            speechFrames = 0
                        }
                    } else {
                        for (i in 0 until read) phrase.add(frame[i])
                        if (isVoice) {
                            speechFrames++
                            quietFrames = 0
                        } else {
                            quietFrames++
                        }
                        val enoughSilenceTail = quietFrames >= 4 && speechFrames >= 3
                        val maxWindowSamples = if (playingMusic) (SAMPLE_RATE * 1.10).toInt() else (SAMPLE_RATE * 1.00).toInt()
                        val reachedMaxLength = phrase.size >= maxWindowSamples
                        if (enoughSilenceTail || reachedMaxLength) {
                            val cooldownMs = if (playingMusic && consecutiveMusicRejects >= 3) 200L else 0L
                            val canDispatch = !playingMusic || (now - lastVerifierDispatchMs) >= cooldownMs
                            // Never drop audio during continuous music playback: dispatch sliding windows
                            // with a 0.38s overlap tail so a "Hey Vio" call over vocals is never missed or split.
                            if (canDispatch && phrase.size >= (SAMPLE_RATE * 0.30).toInt() && speechFrames >= 3) {
                                lastVerifierDispatchMs = now
                                if (playingMusic) consecutiveMusicRejects++ else consecutiveMusicRejects = 0
                                candidates.trySend(phrase.toShortArray())
                            }
                            if (playingMusic && reachedMaxLength && !enoughSilenceTail) {
                                val keepSamples = (SAMPLE_RATE * 0.38).toInt().coerceAtMost(phrase.size)
                                val tail = ArrayList<Short>(keepSamples)
                                for (k in (phrase.size - keepSamples) until phrase.size) tail.add(phrase[k])
                                phrase.clear()
                                phrase.addAll(tail)
                                quietFrames = 0
                                speechFrames = 3
                            } else {
                                inPhrase = false
                                speechFrames = 0
                                quietFrames = 0
                                phrase.clear()
                                SileroVadEngine.resetState()
                            }
                        }
                    }
                }
                candidates.close()
                verifierJob.join()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Wake mic listener recovered cleanly: ${t.message}")
        } finally {
            candidates.close()
            runCatching { aec?.release() }
            runCatching { ns?.release() }
            runCatching { record.stop() }
            runCatching { record.release() }
            onLevel(0f)
        }
    }

    /**
     * Stage 2 adaptive-gain capture: never rejects normal speaking voices at arm's length,
     * applies automatic gain normalization if quiet, and closes mic as soon as user stops speaking.
     */
    @SuppressLint("MissingPermission")
    suspend fun captureCommandSpeech(
        canRun: () -> Boolean,
        maxDurationMs: Long = 7_500L,
        noSpeechTimeoutMs: Long = 5_000L,
        silenceTailMs: Long = 620L,
        onLevel: (Float) -> Unit,
    ): CapturedSpeech? = withContext(Dispatchers.IO) {
        val useSilero = SileroVadEngine.ensureLoaded(context)
        SileroVadEngine.resetState()
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(VAD_FRAME * 6)

        val record = openVoiceAudioRecord(minBuf) ?: return@withContext null

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return@withContext null
        }

        val aec = runCatching {
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            else null
        }.getOrNull()
        val ns = runCatching {
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            else null
        }.getOrNull()

        val frame = ShortArray(VAD_FRAME)
        val collected = ArrayList<Short>(SAMPLE_RATE * 5)
        val startMs = System.currentTimeMillis()
        var lastSpeechMs = startMs
        var heardSpeech = false
        var voicedFrames = 0
        var ambientRms = 100.0
        var peakRms = 0.0

        try {
            record.startRecording()
            while (coroutineContext.isActive && canRun()) {
                val now = System.currentTimeMillis()
                if (!heardSpeech && (now - startMs) >= noSpeechTimeoutMs) break
                if (now - startMs >= maxDurationMs) break
                val read = record.read(frame, 0, frame.size)
                if (read <= 0) {
                    delay(10)
                    continue
                }
                for (i in 0 until read) collected.add(frame[i])
                val rms = computeRms(frame, read)
                if (rms > peakRms) peakRms = rms
                val level = (rms / 2400.0).toFloat().coerceIn(0f, 1f)
                onLevel(level)

                val sileroProb = if (useSilero && read == VAD_FRAME) SileroVadEngine.inferProbability(frame) else null
                val speaking = if (sileroProb != null) {
                    sileroProb >= 0.48f && rms > maxOf(ambientRms * 1.4, 90.0)
                } else {
                    if (!heardSpeech && rms < ambientRms * 1.5 && (now - startMs) < 300L) {
                        ambientRms = ambientRms * 0.85 + rms * 0.15
                    }
                    rms > maxOf(ambientRms * 1.85, 130.0)
                }

                if (speaking) {
                    voicedFrames++
                    if (voicedFrames >= 3) heardSpeech = true
                    lastSpeechMs = now
                } else if (heardSpeech && (now - lastSpeechMs) >= silenceTailMs && (now - startMs) >= 650L) {
                    break
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Stage 2 mic capture recovered: ${t.message}")
            return@withContext null
        } finally {
            runCatching { aec?.release() }
            runCatching { ns?.release() }
            runCatching { record.stop() }
            runCatching { record.release() }
            onLevel(0f)
        }

        // Ignore silent room / residual wake-ack echo so Vio never replies before the user speaks
        if (!canRun() || collected.size < SAMPLE_RATE / 3 || !heardSpeech || voicedFrames < 6 || peakRms < 140.0) {
            return@withContext null
        }

        // Boost quiet mic capture toward comfortable speech level before Whisper / Cloud inference
        val pcmArr = collected.toShortArray()
        val maxAbs = pcmArr.maxOfOrNull { kotlin.math.abs(it.toInt()) } ?: 1
        val normalized = if (maxAbs in 80..9_500) {
            val gain = (16_000f / maxAbs.toFloat()).coerceAtMost(10.0f)
            ShortArray(pcmArr.size) { i ->
                (pcmArr[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        } else {
            pcmArr
        }
        CapturedSpeech(normalized, WavPcmEncoder.encodePcm16Mono(normalized, SAMPLE_RATE))
    }

    /**
     * Built-in Android [SpeechRecognizer] session providing real-time partial transcripts
     * and high accuracy for English/Indian accents without requiring cloud keys or model packs.
     */
    suspend fun captureViaSystemSpeechRecognizer(
        canRun: () -> Boolean,
        languageTag: String = "auto",
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
    ): Result<String> = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return@withContext Result.failure(IllegalStateException("System speech recognizer unavailable on this ROM"))
        }
        val deferred = CompletableDeferred<Result<String>>()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        val effectiveLang = if (languageTag == "auto" || languageTag.isBlank()) Locale.getDefault().toLanguageTag() else languageTag
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLang)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 580L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 450L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 750L)
        }
        var lastPartial = ""
        var speechStarted = false
        val listenStartMs = System.currentTimeMillis()
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {
                speechStarted = true
            }
            override fun onRmsChanged(rmsdB: Float) {
                onLevel(((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f))
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onLevel(0.1f) }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) {
                    speechStarted = true
                    lastPartial = text
                    onPartial(text)
                }
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() } ?: lastPartial
                if (!deferred.isCompleted) deferred.complete(Result.success(text.trim()))
            }
            override fun onError(error: Int) {
                if (!deferred.isCompleted) {
                    if (lastPartial.isNotBlank()) {
                        deferred.complete(Result.success(lastPartial.trim()))
                    } else if (!speechStarted && (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)) {
                        deferred.complete(Result.failure(IllegalStateException("SILENT")))
                    } else {
                        deferred.complete(Result.failure(IllegalStateException("Speech error $error")))
                    }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        recognizer.startListening(intent)
        val result = withTimeoutOrNull(8_500L) {
            while (!deferred.isCompleted && canRun()) {
                if (!speechStarted && System.currentTimeMillis() - listenStartMs >= 5_000L) {
                    return@withTimeoutOrNull Result.failure<String>(IllegalStateException("SILENT"))
                }
                delay(60)
            }
            if (deferred.isCompleted) deferred.await()
            else Result.failure(IllegalStateException("Cancelled"))
        } ?: Result.failure(IllegalStateException(if (speechStarted) "Listening timed out" else "SILENT"))

        runCatching { recognizer.cancel() }
        runCatching { recognizer.destroy() }
        onLevel(0f)
        result
    }

    /**
     * Records a full spoken calibration phrase (waits up to 10s with a 1.45s end-of-speech pause tail
     * so multi-word sentences with natural pauses are never cut off early), returning speaker RMS,
     * room noise baseline, and normalized audio for real accent/wake-alias adaptation.
     */
    @SuppressLint("MissingPermission")
    suspend fun measureOnboardingVoiceSample(
        onProgress: (Float) -> Unit = {},
        onLevel: (Float) -> Unit,
        expectedWordCount: Int = 6,
        silenceTailMs: Long = 1_150L,
    ): OnboardingVoiceSample? = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(VAD_FRAME * 6)
        val record = openVoiceAudioRecord(minBuf) ?: return@withContext null
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return@withContext null
        }

        val frame = ShortArray(VAD_FRAME)
        val preRoll = PcmRingBuffer(SAMPLE_RATE / 2)
        val collected = ArrayList<Short>(SAMPLE_RATE * 6)
        val voicedRms = ArrayList<Double>()
        val useSilero = SileroVadEngine.ensureLoaded(context)
        SileroVadEngine.resetState()
        var ambientRms = 110.0
        var peakRms = 0.0
        var heardStart = 0L
        var lastVoicedMs = 0L
        var spokenUnits = 0f
        val targetUnits = (expectedWordCount * 6.5f).coerceIn(22f, 58f)
        val minRequiredVoicedFrames = (expectedWordCount * 3).coerceIn(12, 24)
        val startMs = System.currentTimeMillis()
        val deadline = startMs + 11_000L

        try {
            record.startRecording()
            while (coroutineContext.isActive && System.currentTimeMillis() < deadline) {
                val read = record.read(frame, 0, frame.size)
                if (read <= 0) {
                    delay(10)
                    continue
                }
                val now = System.currentTimeMillis()
                val rms = computeRms(frame, read)
                if (rms > peakRms) peakRms = rms
                onLevel((rms / 2_400.0).toFloat().coerceIn(0f, 1f))
                if (heardStart == 0L) {
                    preRoll.write(frame, read)
                    if (rms < ambientRms * 1.45 && (now - startMs) < 450L) {
                        ambientRms = ambientRms * 0.85 + rms * 0.15
                    }
                } else {
                    for (i in 0 until read) {
                        collected.add(frame[i])
                    }
                }

                val voiceThreshold = maxOf(ambientRms * 2.0, 170.0)
                val isHumanVoice = if (rms > voiceThreshold) {
                    val sileroProb = if (useSilero && read == VAD_FRAME) SileroVadEngine.inferProbability(frame) else null
                    sileroProb == null || sileroProb >= 0.42f
                } else {
                    false
                }
                if (isHumanVoice) {
                    voicedRms += rms
                    if (heardStart == 0L && voicedRms.size >= 3) {
                        heardStart = now
                        preRoll.snapshot().forEach { collected.add(it) }
                    }
                    lastVoicedMs = now
                    // Advance lyric glow strictly from actual spoken frames; freezes immediately when holding silent.
                    spokenUnits += 1f
                    onProgress((spokenUnits / targetUnits).coerceIn(0.05f, 0.96f))
                }
                if (heardStart > 0L && voicedRms.size >= minRequiredVoicedFrames && (now - lastVoicedMs) >= silenceTailMs) {
                    onProgress(1f)
                    break
                }
            }
            if (voicedRms.size >= minRequiredVoicedFrames && peakRms >= 185.0) onProgress(1f)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Onboarding mic capture recovered: ${t.message}")
            return@withContext null
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
            onLevel(0f)
        }
        if (heardStart == 0L || peakRms < 185.0 || voicedRms.size < minRequiredVoicedFrames || collected.size < SAMPLE_RATE / 2) {
            return@withContext null
        }

        val pcmArr = collected.toShortArray()
        val maxAbs = pcmArr.maxOfOrNull { kotlin.math.abs(it.toInt()) } ?: 1
        val normalized = if (maxAbs in 80..9_500) {
            val gain = (16_000f / maxAbs.toFloat()).coerceAtMost(10.0f)
            ShortArray(pcmArr.size) { i ->
                (pcmArr[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        } else {
            pcmArr
        }
        OnboardingVoiceSample(
            meanRms = voicedRms.average().toFloat(),
            ambientRms = ambientRms.toFloat(),
            pcm = normalized,
            wav = WavPcmEncoder.encodePcm16Mono(normalized, SAMPLE_RATE),
        )
    }

    @SuppressLint("MissingPermission")
    private fun openVoiceAudioRecord(minBuf: Int): AudioRecord? {
        for (src in intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
        )) {
            val rec = runCatching {
                AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) return rec
            runCatching { rec?.release() }
        }
        return null
    }

    private fun computeRms(samples: ShortArray, count: Int): Double {
        var sumSq = 0.0
        for (i in 0 until count) {
            val v = samples[i].toDouble()
            sumSq += v * v
        }
        return sqrt(sumSq / count.coerceAtLeast(1))
    }
}
