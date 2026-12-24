package com.music.bitchord.voice.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.music.bitchord.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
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

data class RecognizerBenchmarkResult(
    val backendName: String,
    val useOnDeviceRecognizer: Boolean,
    val audioSourceAttached: Boolean,
    val transcript: String,
    val alternatives: List<String>,
    val error: String?,
    val readyMs: Long,
    val speechEndMs: Long,
    val totalMs: Long,
    val capturedPcm: ShortArray?,
    val capturedWav: ByteArray?,
)

class WakeAudioHandoff(
    val record: AudioRecord,
    val srcName: String,
    val aec: AcousticEchoCanceler?,
    val ns: NoiseSuppressor?,
    val aec3Session: VioAec3Engine.Session?,
    val postWakePcm: ShortArray,
) : AutoCloseable {
    /** True when the speaker is already mid-word right after saying "Hey <Name>" (one-breath command). */
    fun hasTrailingSpeech(): Boolean {
        if (postWakePcm.size < 1_200) return false
        val sliceLen = minOf(2_400, postWakePcm.size)
        val tail = postWakePcm.copyOfRange(postWakePcm.size - sliceLen, postWakePcm.size)
        val metrics = AcousticSpeechGate.analyze(tail, tail.size)
        return metrics.rms >= 260.0 && !AcousticSpeechGate.isImpulsiveOrNonSpeech(metrics, metrics.rms)
    }

    override fun close() {
        runCatching { aec3Session?.close() }
        runCatching { aec?.release() }
        runCatching { ns?.release() }
        runCatching { record.stop() }
        runCatching { record.release() }
    }
}

data class SpeechCaptureOutcome(
    val text: String?,
    val alternatives: List<String>,
    val error: String?,
    val speechDetectedByVad: Boolean,
    val capturedPcm: ShortArray?,
)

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
 * Hardware AEC (`VOICE_COMMUNICATION` + `AcousticEchoCanceler` + `NoiseSuppressor`) audio capture
 * driving:
 * - Stage 1: Apache-2.0 `sherpa-onnx` [SherpaKwsEngine] gated by MIT [SileroVadEngine] (~7 MB RAM, <2% CPU)
 * - Stage 2: Instant (<300ms) native Android [SpeechRecognizer] with `en-IN` + `hi-IN` hints & partial execution,
 *   or adaptive PCM capture for optional manual Whisper/Cloud engines.
 */
class WakeWordDetector(private val context: Context) {
    companion object {
        const val SAMPLE_RATE = 16_000
        private const val VAD_FRAME = 512 // 32ms @ 16kHz required by Silero VAD v5
        private const val AEC3_FRAME_BLOCK = 480 // 30ms = 3 x 160-sample (10ms) WebRTC AEC3 blocks
    }

    internal fun saveDebugFailedWav(prefix: String, pcm: ShortArray) {
        if (!BuildConfig.DEBUG && !AssistantSettingsStore.debugRecordFailedAudio.value) return
        if (pcm.size < SAMPLE_RATE / 4) return
        runCatching {
            val dir = File(context.filesDir, "vio_debug_recordings").apply { mkdirs() }
            val existing = dir.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
            if (existing.size >= 20) {
                existing.take(existing.size - 19).forEach { it.delete() }
            }
            val file = File(dir, "${prefix}_${System.currentTimeMillis()}.wav")
            file.writeBytes(WavPcmEncoder.encodePcm16Mono(pcm, SAMPLE_RATE))
            AssistantSettingsStore.log("DEBUG_WAV saved=${file.name} bytes=${file.length()} durMs=${(pcm.size * 1000L) / SAMPLE_RATE}")
        }
    }

    /**
     * Stage 1 hands-free listener using ONE persistent [AudioRecord]:
     * - Runs WebRTC AEC3 ([VioAec3Engine]) using speaker output reference ([VioPlaybackRefBuffer]) when music plays.
     * - Feeds `sherpa-onnx` KWS continuously with soft sliding-window overlap during speaker music so vocals/accompaniment
     *   never drop `"Hey <Name>"`, while staying VAD-gated in quiet rooms for near-zero battery/false wakes.
     * - On wake detection, transfers the live [WakeAudioHandoff] directly to Stage 2 with zero reopen gap.
     */
    @SuppressLint("MissingPermission")
    suspend fun monitorWakeWord(
        canRun: () -> Boolean,
        isMusicPlaying: () -> Boolean = { false },
        isTtsSpeaking: () -> Boolean = { false },
        wakeWord: WakeWord = AssistantSettingsStore.wakeWord.value,
        onLevel: (Float) -> Unit,
        onKwsWakeMatched: suspend (wakePhrase: String, handoff: WakeAudioHandoff?) -> Boolean,
    ) = withContext(Dispatchers.IO) {
        VoiceModelDownloader.ensureBundledDefaults(context)
        val useSilero = SileroVadEngine.ensureLoaded(context)
        SileroVadEngine.resetState()
        val initialMusic = isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
        var activeStrictMusic = initialMusic
        var kwsSession = SherpaKwsEngine.openSession(
            context = context,
            wakeWord = wakeWord,
            strictMusicMode = activeStrictMusic,
            calibratedRmsFloor = AssistantSettingsStore.calibratedRmsFloor.value,
        ) ?: run {
            delay(450)
            return@withContext
        }
        var rawMusicKwsSession: SherpaKwsEngine.KwsSession? =
            if (initialMusic) SherpaKwsEngine.openExtraStream(wakeWord) else null

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(VAD_FRAME * 8)

        val stage1OpenStart = System.currentTimeMillis()
        // Use clean wideband VOICE_RECOGNITION + software WebRTC AEC3 (avoid VoIP double-talk gating & double-AEC blackouts)
        val opened = openVoiceAudioRecordWithSource(minBuf, preferVoiceCommunication = false) ?: run {
            AssistantSettingsStore.log("STAGE1 wake mic rejected: AudioRecord init returned null")
            kwsSession.close()
            delay(450)
            return@withContext
        }
        val record = opened.first
        val srcName = opened.second
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            AssistantSettingsStore.log("STAGE1 wake mic rejected: state=${record.state} src=$srcName")
            record.release()
            kwsSession.close()
            delay(450)
            return@withContext
        }

        val aec3Session = VioAec3Engine.openSession()
        val aec = if (aec3Session == null) {
            runCatching {
                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()
        } else null
        val ns = if (aec3Session == null) {
            runCatching {
                if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()
        } else null

        val frame = ShortArray(AEC3_FRAME_BLOCK) // 480 samples (30ms = 3x 10ms AEC3 frames)
        val sileroSliding = PcmRingBuffer(VAD_FRAME)
        val ring = PcmRingBuffer((SAMPLE_RATE * 0.65).toInt())
        val rawMusicRing = PcmRingBuffer((SAMPLE_RATE * 0.65).toInt())
        val postWakeTail = PcmRingBuffer((SAMPLE_RATE * 0.45).toInt())
        val debugRawRing = PcmRingBuffer(SAMPLE_RATE * 3)
        var ambientRms = 32.0
        var prevRms = 32.0
        var voicedStreak = 0
        var quietFrames = 0
        var feedingKws = false
        var lastUiEmitMs = 0L
        var lastUiZero = true
        var consecutiveReadErrors = 0
        var agcGain = 1.0f
        var burstFrames = 0
        var burstPeakRms = 0.0
        var burstMaxVad = 0f
        var burstStartMs = 0L
        var continuousFrames = 0
        var erleAcc = 0.0
        var erleSamples = 0
        var rawRmsAcc = 0.0
        var cleanRmsAcc = 0.0
        var rejectImpulsive = 0
        var rejectSileroLow = 0
        var rejectRmsLow = 0
        var lastRejectSummaryMs = System.currentTimeMillis()
        var handoffTransferred = false
        var playingMusic = initialMusic
        var nonMusicStreak = 0
        var lastMusicVoicedFrame = -100

        try {
            if (!coroutineContext.isActive || !canRun()) {
                return@withContext
            }
            runCatching { record.startRecording() }.onFailure { err ->
                AssistantSettingsStore.log("STAGE1 wake mic start blocked/failed: ${err.message}")
                return@withContext
            }
            val openDtMs = System.currentTimeMillis() - stage1OpenStart
            AssistantSettingsStore.log(
                "STAGE1 [mic_ready] wake=Hey ${wakeWord.displayName} src=$srcName aec=${aec?.enabled == true} aec3=${aec3Session != null} ns=${ns?.enabled == true} silero=$useSilero music=$initialMusic openMs=$openDtMs"
            )
            while (coroutineContext.isActive && canRun()) {
                val read = record.read(frame, 0, frame.size)
                if (read <= 0) {
                    consecutiveReadErrors++
                    if (consecutiveReadErrors >= 10) {
                        AssistantSettingsStore.log("Stage 1 AudioRecord error ($read); restarting mic session")
                        break
                    }
                    delay(12)
                    continue
                }
                consecutiveReadErrors = 0
                if (isTtsSpeaking()) {
                    if (feedingKws) {
                        kwsSession.reset()
                        feedingKws = false
                    }
                    voicedStreak = 0
                    quietFrames = 0
                    delay(16)
                    continue
                }

                debugRawRing.write(frame, read)
                val rawRmsBeforeAec = computeRms(frame, read)
                val rawFrameCopy = frame.copyOf(read)
                val rawMusicNow = isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
                if (rawMusicNow) {
                    nonMusicStreak = 0
                    if (!playingMusic) {
                        playingMusic = true
                        if (!activeStrictMusic) {
                            kwsSession.close()
                            rawMusicKwsSession?.close()
                            rawMusicKwsSession = null
                            SherpaKwsEngine.openSession(
                                context = context,
                                wakeWord = wakeWord,
                                strictMusicMode = true,
                                calibratedRmsFloor = AssistantSettingsStore.calibratedRmsFloor.value,
                            )?.let { upgraded ->
                                kwsSession = upgraded
                                activeStrictMusic = true
                            }
                        } else {
                            kwsSession.reset()
                        }
                        if (rawMusicKwsSession == null) {
                            rawMusicKwsSession = SherpaKwsEngine.openExtraStream(wakeWord)
                        } else {
                            rawMusicKwsSession?.reset()
                        }
                        val overlapSwitch = ring.snapshot()
                        if (overlapSwitch.isNotEmpty()) kwsSession.feed(overlapSwitch, overlapSwitch.size)
                        val rawOverlapSwitch = rawMusicRing.snapshot()
                        if (rawOverlapSwitch.isNotEmpty()) rawMusicKwsSession?.feed(rawOverlapSwitch, rawOverlapSwitch.size)
                        feedingKws = false
                        burstFrames = 0
                        continuousFrames = 0
                        lastMusicVoicedFrame = -100
                    }
                } else if (playingMusic) {
                    nonMusicStreak++
                    // Hysteresis (~360ms) prevents transient buffer gaps from resetting KWS mid-"Hey Luna"
                    if (nonMusicStreak >= 12) {
                        playingMusic = false
                        nonMusicStreak = 0
                        kwsSession.reset()
                        rawMusicKwsSession?.reset()
                        val overlapSwitch = ring.snapshot()
                        if (overlapSwitch.isNotEmpty()) kwsSession.feed(overlapSwitch, overlapSwitch.size)
                        feedingKws = false
                        burstFrames = 0
                        continuousFrames = 0
                    }
                }

                // Apply software WebRTC AEC3 ONLY when HW AEC is inactive (never double-AEC erase voice to rms=0)
                if (playingMusic && aec?.enabled != true && aec3Session != null && read == AEC3_FRAME_BLOCK) {
                    val erleDb = aec3Session.processInPlaceIfMusic(frame, read)
                    if (erleDb != 0f) {
                        erleAcc += erleDb
                        erleSamples++
                    }
                }

                val now = System.currentTimeMillis()
                val metrics = AcousticSpeechGate.analyze(frame, read)
                val rms = metrics.rms
                if (playingMusic) {
                    rawRmsAcc += rawRmsBeforeAec
                    cleanRmsAcc += rms
                }

                val calibrated = AssistantSettingsStore.calibratedRmsFloor.value
                val baseFloor = if (calibrated > 120f) (calibrated * 0.08).coerceIn(18.0, 48.0) else 20.0
                val minFloor = if (playingMusic) maxOf(baseFloor * 1.25, 36.0) else baseFloor
                val energyGate = maxOf(ambientRms * (if (playingMusic) 1.25 else 1.22), minFloor)

                val impulsive = AcousticSpeechGate.isImpulsiveOrNonSpeech(metrics, prevRms)
                prevRms = rms

                // Peak-safe AGC preserving Mel contours; smoother decay in music so percussion doesn't crush "Hey"
                val desiredGain = if (metrics.peakAbs in 32..7_500) {
                    (9_500f / metrics.peakAbs.toFloat()).coerceIn(1f, if (playingMusic) 4.4f else 3.6f)
                } else 1f
                agcGain = if (desiredGain < agcGain) {
                    if (playingMusic) agcGain * 0.80f + desiredGain * 0.20f else agcGain * 0.35f + desiredGain * 0.65f
                } else {
                    val attackUp = if (playingMusic) 0.18f else 0.06f
                    agcGain * (1f - attackUp) + desiredGain * attackUp
                }
                val maxSafeGain = if (metrics.peakAbs > 0) (24_000f / metrics.peakAbs.toFloat()).coerceAtLeast(1f) else 1f
                val appliedGain = minOf(agcGain, maxSafeGain)
                val boostedFrame = if (appliedGain > 1.08f) {
                    ShortArray(read) { i ->
                        (frame[i] * appliedGain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                } else frame

                sileroSliding.write(boostedFrame, read)
                val sileroWin = sileroSliding.snapshot()
                val sileroProb = if (!impulsive && useSilero && sileroWin.size == VAD_FRAME && (rms >= 12.0 || feedingKws || playingMusic)) {
                    SileroVadEngine.inferProbability(sileroWin)
                } else null
                if (!feedingKws && (rms < energyGate || (sileroProb != null && sileroProb < 0.14f && rms < 180.0))) {
                    ambientRms = (ambientRms * 0.94 + rms * 0.06).coerceIn(12.0, if (playingMusic) 95.0 else 72.0)
                }
                val vadMinProb = if (playingMusic) 0.28f else 0.24f
                val isVoice = !impulsive && if (useSilero && sileroProb != null) {
                    (sileroProb >= vadMinProb && rms >= 12.0) || rms > maxOf(energyGate * 2.4, 180.0)
                } else {
                    rms > energyGate
                }

                if (!isVoice && !playingMusic) {
                    if (!lastUiZero && now - lastUiEmitMs > 240L) {
                        onLevel(0f)
                        lastUiEmitMs = now
                        lastUiZero = true
                    }
                } else if (now - lastUiEmitMs > 200L) {
                    onLevel((rms / 1500.0).toFloat().coerceIn(0.05f, 1f))
                    lastUiEmitMs = now
                    lastUiZero = false
                }

                ring.write(boostedFrame, read)
                rawMusicRing.write(rawFrameCopy, read)
                postWakeTail.write(frame, read)

                if (playingMusic) {
                    // Dual-stream KWS during speaker music: AEC3-cleaned + raw linear audio in parallel
                    // so aggressive AEC3 suppression during loud choruses never deafens "Hey Luna"
                    continuousFrames++
                    if (rms > burstPeakRms) burstPeakRms = rms
                    if (sileroProb != null) {
                        if (sileroProb > burstMaxVad) burstMaxVad = sileroProb
                        if (sileroProb >= 0.24f) lastMusicVoicedFrame = continuousFrames
                    }
                    val aecHit = kwsSession.feed(boostedFrame, read)
                    val rawHit = if (aecHit == null) {
                        val rawStream = rawMusicKwsSession ?: SherpaKwsEngine.openExtraStream(wakeWord)?.also { rawMusicKwsSession = it }
                        rawStream?.feed(rawFrameCopy, read)
                    } else null
                    val hit = aecHit ?: rawHit
                    val hitPath = if (aecHit != null) "continuousMusicAec3" else "continuousMusicRaw"
                    if (hit != null) {
                        val avgErle = if (erleSamples > 0) erleAcc / erleSamples else 0.0
                        val avgRaw = if (erleSamples > 0) rawRmsAcc / erleSamples else rawRmsBeforeAec
                        val avgClean = if (erleSamples > 0) cleanRmsAcc / erleSamples else rms
                        val handoff = WakeAudioHandoff(
                            record = record,
                            srcName = srcName,
                            aec = aec,
                            ns = ns,
                            aec3Session = aec3Session,
                            postWakePcm = postWakeTail.snapshot(),
                        )
                        if (onKwsWakeMatched(hit, handoff)) {
                            handoffTransferred = true
                            AssistantSettingsStore.logPhase0(
                                "wake_detected",
                                "phrase='$hit' path=$hitPath rms=${rms.toInt()} rawRms=${avgRaw.toInt()} cleanRms=${avgClean.toInt()} aec3Erle=${String.format(Locale.US, "%.1f", avgErle)}dB vad=${sileroProb?.let { String.format(Locale.US, "%.2f", it) } ?: "na"} music=${isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()}",
                            )
                            break
                        } else {
                            handoff.close()
                            AssistantSettingsStore.log("STAGE1 wake rejected: reason=callback_declined phrase='$hit'")
                        }
                    }
                    // Every ~7.8s (260 frames), soft-reset transducer only when silent >= 420ms so "Hey Luna" is never sliced
                    val activeSpeechHold = (continuousFrames - lastMusicVoicedFrame) < 14 && continuousFrames < 320
                    if (continuousFrames >= 260 && !activeSpeechHold) {
                        val avgErle = if (erleSamples > 0) erleAcc / erleSamples else 0.0
                        val avgRaw = if (erleSamples > 0) rawRmsAcc / erleSamples else rawRmsBeforeAec
                        val avgClean = if (erleSamples > 0) cleanRmsAcc / erleSamples else rms
                        if (burstPeakRms >= 350.0) {
                            AssistantSettingsStore.log(
                                "STAGE1 music_window: frames=$continuousFrames rawRms=${avgRaw.toInt()} cleanRms=${avgClean.toInt()} aec3Erle=${String.format(Locale.US, "%.1f", avgErle)}dB maxVad=${String.format(Locale.US, "%.2f", burstMaxVad)}"
                            )
                            saveDebugFailedWav("failed_wake_music", debugRawRing.snapshot())
                        }
                        kwsSession.reset()
                        rawMusicKwsSession?.reset()
                        val overlap = ring.snapshot()
                        if (overlap.isNotEmpty()) kwsSession.feed(overlap, overlap.size)
                        val rawOverlap = rawMusicRing.snapshot()
                        if (rawOverlap.isNotEmpty()) rawMusicKwsSession?.feed(rawOverlap, rawOverlap.size)
                        continuousFrames = 0
                        burstPeakRms = 0.0
                        burstMaxVad = 0f
                        erleAcc = 0.0
                        erleSamples = 0
                        rawRmsAcc = 0.0
                        cleanRmsAcc = 0.0
                    }
                } else if (!feedingKws) {
                    if (isVoice) {
                        voicedStreak++
                        if (voicedStreak >= 1) {
                            feedingKws = true
                            quietFrames = 0
                            burstFrames = 0
                            burstPeakRms = rms
                            burstMaxVad = sileroProb ?: 0f
                            burstStartMs = now
                            val pre = ring.snapshot()
                            if (pre.isNotEmpty()) {
                                val preHit = kwsSession.feed(pre, pre.size)
                                if (preHit != null) {
                                    val handoff = WakeAudioHandoff(
                                        record = record,
                                        srcName = srcName,
                                        aec = aec,
                                        ns = ns,
                                        aec3Session = aec3Session,
                                        postWakePcm = postWakeTail.snapshot(),
                                    )
                                    if (onKwsWakeMatched(preHit, handoff)) {
                                        handoffTransferred = true
                                        val liveMusicNow = playingMusic || isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
                                        AssistantSettingsStore.logPhase0(
                                            "wake_detected",
                                            "phrase='$preHit' path=preRoll rms=${rms.toInt()} vad=${sileroProb?.let { String.format(Locale.US, "%.2f", it) } ?: "na"} music=$liveMusicNow ringFrames=${pre.size}",
                                        )
                                        break
                                    } else {
                                        handoff.close()
                                        AssistantSettingsStore.log("STAGE1 wake rejected: reason=callback_declined phrase='$preHit'")
                                    }
                                }
                            }
                        }
                    } else {
                        voicedStreak = 0
                        if (rms > minFloor * 1.5) {
                            when {
                                impulsive -> rejectImpulsive++
                                sileroProb != null && sileroProb < vadMinProb -> rejectSileroLow++
                                else -> rejectRmsLow++
                            }
                            if (now - lastRejectSummaryMs >= 6_000L && (rejectImpulsive + rejectSileroLow + rejectRmsLow) > 0) {
                                val liveMusicReject = playingMusic || isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
                                AssistantSettingsStore.log(
                                    "STAGE1 wake rejected: impulsive=$rejectImpulsive sileroLow=$rejectSileroLow rmsLow=$rejectRmsLow lastRms=${rms.toInt()} gate=${energyGate.toInt()} lastVad=${sileroProb?.let { String.format(Locale.US, "%.2f", it) } ?: "na"} music=$liveMusicReject"
                                )
                                rejectImpulsive = 0
                                rejectSileroLow = 0
                                rejectRmsLow = 0
                                lastRejectSummaryMs = now
                            }
                        }
                    }
                } else {
                    burstFrames++
                    if (rms > burstPeakRms) burstPeakRms = rms
                    if (sileroProb != null && sileroProb > burstMaxVad) burstMaxVad = sileroProb
                    val hit = kwsSession.feed(boostedFrame, read)
                    if (hit != null) {
                        val handoff = WakeAudioHandoff(
                            record = record,
                            srcName = srcName,
                            aec = aec,
                            ns = ns,
                            aec3Session = aec3Session,
                            postWakePcm = postWakeTail.snapshot(),
                        )
                        if (onKwsWakeMatched(hit, handoff)) {
                            handoffTransferred = true
                            val liveMusicStream = playingMusic || isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
                            AssistantSettingsStore.logPhase0(
                                "wake_detected",
                                "phrase='$hit' path=stream frames=$burstFrames peakRms=${burstPeakRms.toInt()} maxVad=${String.format(Locale.US, "%.2f", burstMaxVad)} durMs=${now - burstStartMs} music=$liveMusicStream",
                            )
                            break
                        } else {
                            handoff.close()
                            AssistantSettingsStore.log("STAGE1 wake rejected: reason=callback_declined phrase='$hit'")
                        }
                    }
                    if (isVoice) {
                        quietFrames = 0
                    } else {
                        quietFrames++
                    }
                    val holdForSpeech = (sileroProb != null && sileroProb >= 0.30f) && burstFrames < 155
                    if (quietFrames >= 34 || (burstFrames >= 110 && !holdForSpeech)) {
                        val reasonTag = if (burstFrames >= 110) "kws_window_reset" else "kws_no_match"
                        if (burstFrames >= 14) {
                            val liveMusic = playingMusic || isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
                            AssistantSettingsStore.log(
                                "STAGE1 wake rejected: reason=$reasonTag frames=$burstFrames peakRms=${burstPeakRms.toInt()} maxVad=${String.format(Locale.US, "%.2f", burstMaxVad)} durMs=${now - burstStartMs} music=$liveMusic"
                            )
                            if (burstPeakRms >= 400.0 && quietFrames >= 34) {
                                saveDebugFailedWav("failed_wake_quiet", debugRawRing.snapshot())
                            }
                        }
                        kwsSession.reset()
                        SileroVadEngine.resetState()
                        if (burstFrames >= 110) {
                            // Keep feeding with 0.65s sliding overlap when voice is continuous
                            val overlapQuiet = ring.snapshot()
                            if (overlapQuiet.isNotEmpty()) kwsSession.feed(overlapQuiet, overlapQuiet.size)
                            burstFrames = 0
                            burstStartMs = now
                            burstPeakRms = rms
                            burstMaxVad = sileroProb ?: 0f
                        } else {
                            feedingKws = false
                            voicedStreak = 0
                        }
                        quietFrames = 0
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Stage 1 KWS recovered: ${t.message}")
        } finally {
            kwsSession.close()
            rawMusicKwsSession?.close()
            if (!handoffTransferred) {
                runCatching { aec3Session?.close() }
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching { record.stop() }
                runCatching { record.release() }
            }
            onLevel(0f)
        }
    }

    /**
     * Stage 2 PCM capture with optional continuous [WakeAudioHandoff] ring buffer so `"Hey Luna <cmd>"`
     * in one breath is never clipped in Automatic (API Key), Offline only, or API key modes.
     */
    @SuppressLint("MissingPermission")
    suspend fun captureCommandSpeech(
        canRun: () -> Boolean,
        maxDurationMs: Long = 14_500L,
        noSpeechTimeoutMs: Long = 7_500L,
        silenceTailMs: Long = 1_500L,
        handoff: WakeAudioHandoff? = null,
        preferredInputDevice: AudioDeviceInfo? = null,
        onLevel: (Float) -> Unit,
    ): CapturedSpeech? = withContext(Dispatchers.IO) {
        VoiceModelDownloader.ensureBundledDefaults(context)
        val useSilero = SileroVadEngine.ensureLoaded(context)
        SileroVadEngine.resetState()

        val record: AudioRecord
        val pcmSrcName: String
        val aec: AcousticEchoCanceler?
        val ns: NoiseSuppressor?
        val ownedAec3: VioAec3Engine.Session?
        val initialPreRoll: ShortArray

        if (handoff != null && preferredInputDevice == null) {
            record = handoff.record
            pcmSrcName = handoff.srcName
            aec = handoff.aec
            ns = handoff.ns
            ownedAec3 = handoff.aec3Session
            initialPreRoll = handoff.postWakePcm
        } else {
            initialPreRoll = handoff?.postWakePcm ?: ShortArray(0)
            handoff?.close()
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(VAD_FRAME * 8)

            val openedPcm = openVoiceAudioRecordWithSource(
                minBuf = minBuf,
                preferVoiceCommunication = preferredInputDevice != null,
                preferredInputDevice = preferredInputDevice,
            ) ?: run {
                AssistantSettingsStore.logPhase0("mic_ready", "stage=2 engine=PcmRecord failed=null_record")
                return@withContext null
            }
            record = openedPcm.first
            pcmSrcName = openedPcm.second
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                AssistantSettingsStore.logPhase0("mic_ready", "stage=2 engine=PcmRecord failed=state_${record.state}")
                record.release()
                return@withContext null
            }
            aec = runCatching {
                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()
            ns = runCatching {
                if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()
            ownedAec3 = if (preferredInputDevice == null) VioAec3Engine.openSession() else null
        }

        val frame = ShortArray(VAD_FRAME)
        val collected = ArrayList<Short>(SAMPLE_RATE * 6)
        if (initialPreRoll.isNotEmpty()) {
            for (s in initialPreRoll) collected.add(s)
        }
        val startMs = System.currentTimeMillis()
        var firstSpeechMs = 0L
        var lastSpeechMs = startMs
        var heardSpeech = false
        var voicedFrames = 0
        var ambientRms = 90.0
        var peakRms = 0.0

        try {
            if (handoff == null || preferredInputDevice != null) {
                runCatching { record.startRecording() }.onFailure { err ->
                    AssistantSettingsStore.log("MIC_START_BLOCKED stage=2 engine=PcmRecord src=$pcmSrcName err=${err.message}")
                    return@withContext null
                }
            }
            AssistantSettingsStore.logPhase0(
                "mic_ready",
                "stage=2 engine=PcmRecord handoff=${handoff != null} preRoll=${handoff?.postWakePcm?.size ?: 0} src=$pcmSrcName aec=${aec?.enabled == true} aec3=${ownedAec3 != null} ns=${ns?.enabled == true} openMs=${System.currentTimeMillis() - startMs}",
            )
            while (coroutineContext.isActive && canRun()) {
                val now = System.currentTimeMillis()
                if (!heardSpeech && (now - startMs) >= noSpeechTimeoutMs) break
                if (heardSpeech && (now - firstSpeechMs) >= 6_800L) break
                if (now - startMs >= maxDurationMs) break
                val read = record.read(frame, 0, frame.size)
                if (read <= 0) {
                    delay(10)
                    continue
                }
                for (i in 0 until read) collected.add(frame[i])
                val rms = computeRms(frame, read)
                if (rms > peakRms) peakRms = rms
                onLevel((rms / 2400.0).toFloat().coerceIn(0f, 1f))

                val sileroProb = if (useSilero && read == VAD_FRAME) SileroVadEngine.inferProbability(frame) else null
                val speakingThreshold = maxOf(ambientRms * 1.60, peakRms * 0.24, 105.0)
                val speaking = if (sileroProb != null) {
                    sileroProb >= 0.45f && rms > speakingThreshold
                } else {
                    if (!heardSpeech && rms < ambientRms * 1.5 && (now - startMs) < 350L) {
                        ambientRms = (ambientRms * 0.85 + rms * 0.15).coerceIn(45.0, 240.0)
                    }
                    rms > maxOf(ambientRms * 1.80, peakRms * 0.25, 125.0)
                }

                if (speaking) {
                    voicedFrames++
                    if (voicedFrames >= 3 && !heardSpeech) {
                        heardSpeech = true
                        firstSpeechMs = now
                    }
                    lastSpeechMs = now
                } else if (heardSpeech) {
                    if ((now - lastSpeechMs) >= silenceTailMs && (now - startMs) >= 850L) {
                        break
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AssistantSettingsStore.log("Stage 2 mic capture recovered: ${t.message}")
            return@withContext null
        } finally {
            runCatching { ownedAec3?.close() }
            runCatching { aec?.release() }
            runCatching { ns?.release() }
            runCatching { record.stop() }
            runCatching { record.release() }
            onLevel(0f)
        }

        val endMs = System.currentTimeMillis()
        AssistantSettingsStore.logPhase0(
            "speech_end",
            "stage=2 engine=PcmRecord heard=$heardSpeech voicedFrames=$voicedFrames peakRms=${peakRms.toInt()} durMs=${endMs - startMs}",
        )
        if (!canRun() || collected.size < SAMPLE_RATE / 4 || !heardSpeech || voicedFrames < 4 || peakRms < 120.0) {
            AssistantSettingsStore.logPhase0(
                "transcript_reject",
                "engine=PcmRecord samples=${collected.size} heard=$heardSpeech voicedFrames=$voicedFrames peakRms=${peakRms.toInt()}",
            )
            return@withContext null
        }

        val pcmArr = collected.toShortArray()
        val maxAbs = pcmArr.maxOfOrNull { abs(it.toInt()) } ?: 1
        val normalized = if (maxAbs in 80..9_500) {
            val gain = (16_000f / maxAbs.toFloat()).coerceAtMost(10.0f)
            ShortArray(pcmArr.size) { i ->
                (pcmArr[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        } else pcmArr
        CapturedSpeech(pcm = normalized, wav = WavPcmEncoder.encodePcm16Mono(normalized, SAMPLE_RATE))
    }

    /**
     * Phase 1 + Phase 2 unified Stage 2 recognizer fed from ONE persistent [AudioRecord]
     * (either handed off seamlessly from [monitorWakeWord] via [WakeAudioHandoff] or opened once):
     * - Streams 16 kHz mono PCM via `EXTRA_AUDIO_SOURCE` (API 33+) with zero volume/ringer mutation.
     * - Passes Android 13+ `EXTRA_BIASING_STRINGS` and Android 14+ `EXTRA_ENABLE_LANGUAGE_SWITCH`.
     * - Waits >= 7.5s before speech starts; after speech ends, uses our own Silero VAD (`~1.5s` silence)
     *   rather than recognizer `onEndOfSpeech`, seamlessly stitching segments across pauses!
     * - Captures full utterance PCM for Whisper `auto` second pass and debug failed-clip saving.
     */
    @SuppressLint("MissingPermission")
    suspend fun captureViaSystemSpeechRecognizer(
        canRun: () -> Boolean,
        languageTag: String = "auto",
        noSpeechTimeoutMs: Long = 7_500L,
        useOnDeviceRecognizer: Boolean = false,
        biasingStrings: List<String> = emptyList(),
        handoff: WakeAudioHandoff? = null,
        preferredInputDevice: AudioDeviceInfo? = null,
        isTtsSpeaking: () -> Boolean = { false },
        onBargeInStopAck: () -> Unit = {},
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
    ): SpeechCaptureOutcome = coroutineScope {
        val preferPipe = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (!preferPipe) {
            handoff?.close()
            val single = runSingleSystemSpeechSessionInternal(
                canRun = canRun,
                languageTag = languageTag,
                useOnDeviceRecognizer = useOnDeviceRecognizer,
                useExtraAudioSource = false,
                noSpeechTimeoutMs = noSpeechTimeoutMs.coerceAtLeast(7_500L),
                biasingStrings = biasingStrings,
                externalStreamBridge = null,
                captureAudioForCompare = false,
                onPartial = onPartial,
                onLevel = onLevel,
            )
            return@coroutineScope SpeechCaptureOutcome(
                text = single.transcript,
                alternatives = single.alternatives,
                error = single.error,
                speechDetectedByVad = single.speechDetected,
                capturedPcm = single.capturedPcm,
            )
        }

        // Own or inherit ONE continuous AudioRecord + AEC3 + Silero VAD across all segments in this turn
        SileroVadEngine.ensureLoaded(context)
        SileroVadEngine.resetState()
        val effectiveHandoff = if (handoff != null && preferredInputDevice != null) {
            // Switch from Stage 1 phone mic to Stage 2 Car Bluetooth SCO mic cleanly
            val postTail = handoff.postWakePcm
            handoff.close()
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(VAD_FRAME * 8)
            val o = openVoiceAudioRecordWithSource(
                minBuf = minBuf,
                preferVoiceCommunication = true,
                preferredInputDevice = preferredInputDevice,
            )
            if (o != null && o.first.state == AudioRecord.STATE_INITIALIZED) {
                val rec = o.first
                val a = runCatching { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } else null }.getOrNull()
                val n = runCatching { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } else null }.getOrNull()
                val started = runCatching { rec.startRecording(); true }.getOrDefault(false)
                if (started) {
                    WakeAudioHandoff(rec, o.second, a, n, null, postTail)
                } else {
                    runCatching { a?.release(); n?.release(); rec.release() }
                    null
                }
            } else {
                runCatching { o?.first?.release() }
                null
            }
        } else handoff

        val ownOpened = if (effectiveHandoff == null) {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(VAD_FRAME * 8)
            val o = openVoiceAudioRecordWithSource(
                minBuf = minBuf,
                preferVoiceCommunication = preferredInputDevice != null,
                preferredInputDevice = preferredInputDevice,
            )
            if (o != null && o.first.state == AudioRecord.STATE_INITIALIZED) {
                val rec = o.first
                val a3 = if (preferredInputDevice == null) VioAec3Engine.openSession() else null
                val a = if (a3 == null) {
                    runCatching { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } else null }.getOrNull()
                } else null
                val n = if (a3 == null) {
                    runCatching { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } else null }.getOrNull()
                } else null
                val started = runCatching { rec.startRecording(); true }.getOrElse { err ->
                    AssistantSettingsStore.log("MIC_START_BLOCKED stage=2 src=${o.second} err=${err.message}")
                    false
                }
                if (started) {
                    WakeAudioHandoff(rec, o.second, a, n, a3, ShortArray(0))
                } else {
                    runCatching { a3?.close(); a?.release(); n?.release(); rec.release() }
                    null
                }
            } else {
                runCatching { o?.first?.release() }
                null
            }
        } else effectiveHandoff

        if (ownOpened == null) {
            val fallback = runSingleSystemSpeechSessionInternal(
                canRun = canRun,
                languageTag = languageTag,
                useOnDeviceRecognizer = false,
                useExtraAudioSource = false,
                noSpeechTimeoutMs = noSpeechTimeoutMs.coerceAtLeast(7_500L),
                biasingStrings = biasingStrings,
                externalStreamBridge = null,
                captureAudioForCompare = false,
                onPartial = onPartial,
                onLevel = onLevel,
            )
            return@coroutineScope SpeechCaptureOutcome(
                text = fallback.transcript,
                alternatives = fallback.alternatives,
                error = fallback.error,
                speechDetectedByVad = fallback.speechDetected,
                capturedPcm = fallback.capturedPcm,
            )
        }

        val turnStartMs = System.currentTimeMillis()
        val readerRunning = AtomicBoolean(true)
        val vadSpeechStarted = AtomicBoolean(false)
        val vadTotalVoicedFrames = java.util.concurrent.atomic.AtomicInteger(0)
        val vadFirstSpeechMs = AtomicLong(0L)
        val lastVadSpeechMs = AtomicLong(0L)
        val activePipeRef = AtomicReference<OutputStream?>(null)
        val utterancePcm = ArrayList<Short>(SAMPLE_RATE * 10)
        // Only carry trailing PCM when user kept speaking past "Hey <Name>" (avoid feeding "..na" to trigger err=7)
        val continuousOneBreath = ownOpened.hasTrailingSpeech()
        val pendingPostWake = if (continuousOneBreath) {
            val full = ownOpened.postWakePcm
            if (full.size > 5_120) full.copyOfRange(full.size - 5_120, full.size) else full
        } else ShortArray(0)
        val bridge = ExternalPcmPipeBridge(
            micSrcName = ownOpened.srcName,
            aecEnabled = ownOpened.aec?.enabled == true,
            vadSpeechStarted = vadSpeechStarted,
            lastVadSpeechMs = lastVadSpeechMs,
            activePipeOutRef = activePipeRef,
            initialPreRollPcm = pendingPostWake,
        )

        val readerJob = launch(Dispatchers.IO) {
            val chunk = ShortArray(AEC3_FRAME_BLOCK)
            val vadWindow = PcmRingBuffer(VAD_FRAME)
            val byteBuf = ByteArray(AEC3_FRAME_BLOCK * 2)
            var voicedStreak = 0
            var ambientNoiseRms = 110.0
            var lastLvlMs = 0L
            var ackCooldownUntilMs = 0L
            val maxSamples = SAMPLE_RATE * 18
            try {
                if (pendingPostWake.isNotEmpty()) {
                    synchronized(utterancePcm) {
                        for (s in pendingPostWake) utterancePcm.add(s)
                    }
                    vadSpeechStarted.set(true)
                    vadTotalVoicedFrames.addAndGet(4)
                    lastVadSpeechMs.set(turnStartMs)
                }
                while (isActive && readerRunning.get() && canRun()) {
                    val read = ownOpened.record.read(chunk, 0, chunk.size)
                    if (read <= 0) {
                        delay(6)
                        continue
                    }
                    val playingMusicNow = VioPlaybackRefBuffer.isRenderingAudio()
                    if (playingMusicNow && ownOpened.aec?.enabled != true) {
                        ownOpened.aec3Session?.processInPlaceIfMusic(chunk, read)
                    }
                    val rawAckNow = isTtsSpeaking()
                    val now = System.currentTimeMillis()
                    if (rawAckNow) {
                        ackCooldownUntilMs = now + 150L
                    }
                    val ackSpeakingNow = rawAckNow || now < ackCooldownUntilMs
                    val vadPre = vadWindow.run { write(chunk, read); snapshot() }
                    val vadProb = if (vadPre.size == VAD_FRAME && computeRms(chunk, read) >= 28.0) {
                        SileroVadEngine.inferProbability(vadPre)
                    } else null
                    val rms = computeRms(chunk, read)
                    val bargeThrough = ackSpeakingNow && rawAckNow && vadProb != null && vadProb >= 0.80f && rms >= 680.0 && voicedStreak >= 1
                    if (bargeThrough) {
                        ackCooldownUntilMs = 0L
                        onBargeInStopAck()
                    }
                    val mutePipeForAck = ackSpeakingNow && !bargeThrough
                    synchronized(utterancePcm) {
                        if (!mutePipeForAck) {
                            val rem = maxSamples - utterancePcm.size
                            val take = minOf(read, rem)
                            for (i in 0 until take) utterancePcm.add(chunk[i])
                        }
                    }
                    val reqRms = maxOf(105.0, ambientNoiseRms * 1.45)
                    val speaking = if (playingMusicNow && vadPre.size == VAD_FRAME) {
                        (vadProb != null && vadProb >= 0.48f && rms >= reqRms) || rms > maxOf(1_050.0, ambientNoiseRms * 3.0)
                    } else {
                        (vadProb != null && vadProb >= 0.50f && rms >= reqRms) || rms > maxOf(340.0, ambientNoiseRms * 2.15)
                    }
                    if (!speaking && rms < 250.0) {
                        ambientNoiseRms = (ambientNoiseRms * 0.94 + rms * 0.06).coerceIn(55.0, 220.0)
                    }
                    if (speaking && !mutePipeForAck) {
                        voicedStreak++
                        vadTotalVoicedFrames.incrementAndGet()
                        val minStreak = if (playingMusicNow) 3 else 2
                        if (voicedStreak >= minStreak) {
                            if (vadSpeechStarted.compareAndSet(false, true)) {
                                vadFirstSpeechMs.compareAndSet(0L, now)
                            }
                            lastVadSpeechMs.set(now)
                        }
                    } else {
                        voicedStreak = 0
                    }
                    if (now - lastLvlMs >= 65L) {
                        lastLvlMs = now
                        onLevel((rms / 2200.0).toFloat().coerceIn(0.05f, 1f))
                    }
                    val out = activePipeRef.get()
                    if (out != null) {
                        // Stream true digital silence during ack window so "Mm-hmm?" speaker bleed never causes err=7
                        val pipeScale = if (mutePipeForAck) 0f else 1f
                        for (i in 0 until read) {
                            val s = (chunk[i] * pipeScale).toInt()
                            byteBuf[i * 2] = (s and 0xFF).toByte()
                            byteBuf[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                        }
                        try {
                            out.write(byteBuf, 0, read * 2)
                        } catch (_: Throwable) {
                            activePipeRef.compareAndSet(out, null)
                        }
                    }
                }
            } finally {
                runCatching { activePipeRef.getAndSet(null)?.close() }
            }
        }

        val initialWaitMs = noSpeechTimeoutMs.coerceAtLeast(7_500L)
        val segmentTexts = ArrayList<String>()
        val segmentAlts = ArrayList<String>()
        var lastError: String? = null
        var anyRecSpeech = false
        var tryWithPipe = true
        var segmentCount = 0

        try {
            while (canRun() && segmentCount < 4) {
                val now = System.currentTimeMillis()
                val elapsed = now - turnStartMs
                if (elapsed >= 16_500L) break

                if (segmentCount > 0) {
                    delay(160) // Give Android SpeechRecognizer binder clean teardown before continuation
                }
                val spokeSoFar = vadSpeechStarted.get() || anyRecSpeech || segmentTexts.isNotEmpty()
                val remainingPreSpeech = (initialWaitMs - elapsed).coerceAtLeast(1_500L)
                val segTimeout = if (!spokeSoFar) remainingPreSpeech else 4_000L

                val prefixDisplay = segmentTexts.joinToString(" ").trim()
                val res = runSingleSystemSpeechSessionInternal(
                    canRun = canRun,
                    languageTag = languageTag,
                    useOnDeviceRecognizer = useOnDeviceRecognizer,
                    useExtraAudioSource = tryWithPipe,
                    noSpeechTimeoutMs = segTimeout,
                    biasingStrings = biasingStrings,
                    externalStreamBridge = if (tryWithPipe) bridge else null,
                    captureAudioForCompare = false,
                    accumulatedPrefix = prefixDisplay,
                    onPartial = { p ->
                        val merged = listOf(prefixDisplay, p).filter { it.isNotBlank() }.joinToString(" ").trim()
                        onPartial(merged)
                    },
                    onLevel = onLevel,
                )
                segmentCount++
                if (res.speechDetected) anyRecSpeech = true
                if (res.error?.startsWith("AUDIO_SOURCE_REJECTED") == true && tryWithPipe && !useOnDeviceRecognizer) {
                    AssistantSettingsStore.log("STAGE2 [audio_source_fallback] backend=Default reason=${res.error}")
                    tryWithPipe = false
                    continue
                }
                if (!res.transcript.isNullOrBlank()) {
                    segmentTexts += res.transcript
                    segmentAlts += res.alternatives
                    if (res.instantActionTriggered) break
                }
                if (res.error != null) lastError = res.error

                val afterNow = System.currentTimeMillis()
                val totalSpoke = vadSpeechStarted.get() || anyRecSpeech || segmentTexts.isNotEmpty()
                if (!totalSpoke) {
                    // Wait at least 7.5s for user to begin speaking even if recognizer timed out early!
                    if (afterNow - turnStartMs < initialWaitMs && canRun()) {
                        AssistantSettingsStore.log("STAGE2 pre-speech pause continue (elapsed=${afterNow - turnStartMs}ms < ${initialWaitMs}ms)")
                        continue
                    } else {
                        break
                    }
                }
                // Only stitch a continuation segment when the command is bare `"play"` OR real VAD speech
                // was active right up to recognizer completion (ignoring 1-2s STT decode latency after user stopped).
                val currentMerged = segmentTexts.joinToString(" ").trim()
                val endsBarePlay = currentMerged.isNotEmpty() &&
                    IntentResolver.isBarePlayLeadCommand(currentMerged, AssistantSettingsStore.wakeWord.value)
                val resolvedActionNow = if (currentMerged.isNotEmpty() && !endsBarePlay) {
                    IntentResolver.parseCommandOnly(currentMerged, AssistantSettingsStore.wakeWord.value)
                } else AssistantIntent.Unknown
                val isCompleteNonPlayAction = resolvedActionNow != AssistantIntent.Unknown &&
                    resolvedActionNow !is AssistantIntent.PlayQuery &&
                    resolvedActionNow !is AssistantIntent.AddToQueue &&
                    resolvedActionNow !is AssistantIntent.PlayNext
                val vadAgoMs = if (lastVadSpeechMs.get() > 0L) (afterNow - lastVadSpeechMs.get()) else Long.MAX_VALUE
                val vadRecentlyActive = vadAgoMs < 650L
                val shouldContinueSegment = when {
                    isCompleteNonPlayAction -> false
                    endsBarePlay && segmentCount < 2 -> vadAgoMs < 1_400L
                    segmentTexts.isNotEmpty() -> vadRecentlyActive && segmentCount < 2
                    else -> lastVadSpeechMs.get() > 0L && vadAgoMs < 1_400L && segmentCount < 2
                }
                if (shouldContinueSegment && canRun() && (afterNow - turnStartMs) < 14_500L) {
                    AssistantSettingsStore.log(
                        "STAGE2 VAD pause continue (vadAgo=${if (lastVadSpeechMs.get() > 0L) afterNow - lastVadSpeechMs.get() else -1L}ms, barePlay=$endsBarePlay, partial='$currentMerged')",
                    )
                    continue
                }
                break
            }
        } finally {
            withContext(NonCancellable) {
                readerRunning.set(false)
                runCatching { activePipeRef.getAndSet(null)?.close() }
                runCatching { readerJob.cancel() }
                ownOpened.close()
                onLevel(0f)
            }
        }

        val fullPcm = synchronized(utterancePcm) {
            if (utterancePcm.isEmpty()) null else utterancePcm.toShortArray()
        }
        val combinedText = segmentTexts.joinToString(" ").trim().takeIf { it.isNotBlank() }
        val combinedAlts = buildList {
            if (!combinedText.isNullOrBlank()) add(combinedText)
            if (segmentTexts.size == 1) {
                addAll(segmentAlts)
            } else if (segmentTexts.size >= 2) {
                val basePrefix = segmentTexts.dropLast(1).joinToString(" ").trim()
                segmentAlts.forEach { tailAlt ->
                    val merged = "$basePrefix $tailAlt".trim()
                    if (merged.isNotBlank()) add(merged)
                }
            }
        }.distinct()

        val spoke = anyRecSpeech || (vadSpeechStarted.get() && vadTotalVoicedFrames.get() >= 8)
        val finalError = when {
            combinedText != null -> null
            lastError == "Cancelled" -> "Cancelled"
            spoke -> {
                if (fullPcm != null) saveDebugFailedWav("failed_cmd_err7", fullPcm)
                "NO_MATCH_AFTER_SPEECH"
            }
            else -> lastError ?: "SILENT"
        }
        return@coroutineScope SpeechCaptureOutcome(
            text = combinedText,
            alternatives = combinedAlts,
            error = finalError,
            speechDetectedByVad = spoke,
            capturedPcm = fullPcm,
        )
    }

    private class ExternalPcmPipeBridge(
        val micSrcName: String,
        val aecEnabled: Boolean,
        val vadSpeechStarted: AtomicBoolean,
        val lastVadSpeechMs: AtomicLong,
        val activePipeOutRef: AtomicReference<OutputStream?>,
        val initialPreRollPcm: ShortArray,
    ) {
        var preRollSent = false
    }

    suspend fun runRecognizerBenchmarkAttempt(
        useOnDeviceRecognizer: Boolean,
        languageTag: String = "auto",
        noSpeechTimeoutMs: Long = 8_500L,
        biasingStrings: List<String> = emptyList(),
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
    ): RecognizerBenchmarkResult {
        val preferPipe = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val session = runSingleSystemSpeechSessionInternal(
            canRun = { true },
            languageTag = languageTag,
            useOnDeviceRecognizer = useOnDeviceRecognizer,
            useExtraAudioSource = preferPipe,
            noSpeechTimeoutMs = noSpeechTimeoutMs,
            biasingStrings = biasingStrings,
            externalStreamBridge = null,
            captureAudioForCompare = true,
            onPartial = onPartial,
            onLevel = onLevel,
        )
        val pcm = session.capturedPcm
        val wav = if (pcm != null && pcm.isNotEmpty()) WavPcmEncoder.encodePcm16Mono(pcm, SAMPLE_RATE) else null
        return RecognizerBenchmarkResult(
            backendName = session.backendName,
            useOnDeviceRecognizer = useOnDeviceRecognizer,
            audioSourceAttached = session.audioSourceAttached,
            transcript = session.transcript.orEmpty(),
            alternatives = session.alternatives,
            error = session.error,
            readyMs = session.micReadyMs,
            speechEndMs = session.speechEndMs,
            totalMs = session.totalMs,
            capturedPcm = pcm,
            capturedWav = wav,
        )
    }

    private data class InternalSpeechSessionResult(
        val backendName: String,
        val audioSourceAttached: Boolean,
        val transcript: String?,
        val alternatives: List<String>,
        val error: String?,
        val micReadyMs: Long,
        val speechEndMs: Long,
        val totalMs: Long,
        val capturedPcm: ShortArray?,
        val speechDetected: Boolean = false,
        val instantActionTriggered: Boolean = false,
    )

    @SuppressLint("MissingPermission")
    private suspend fun runSingleSystemSpeechSessionInternal(
        canRun: () -> Boolean,
        languageTag: String,
        useOnDeviceRecognizer: Boolean,
        useExtraAudioSource: Boolean,
        noSpeechTimeoutMs: Long,
        biasingStrings: List<String> = emptyList(),
        externalStreamBridge: ExternalPcmPipeBridge? = null,
        captureAudioForCompare: Boolean,
        accumulatedPrefix: String = "",
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
    ): InternalSpeechSessionResult = withContext(Dispatchers.Main) {
        val backendName = if (useOnDeviceRecognizer) "OnDeviceSpeech" else "DefaultSpeech"
        val t0 = System.currentTimeMillis()
        if (useOnDeviceRecognizer) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                return@withContext InternalSpeechSessionResult(
                    backendName = backendName,
                    audioSourceAttached = false,
                    transcript = null,
                    alternatives = emptyList(),
                    error = "On-device SpeechRecognizer unavailable on this device",
                    micReadyMs = -1L,
                    speechEndMs = -1L,
                    totalMs = System.currentTimeMillis() - t0,
                    capturedPcm = null,
                )
            }
        } else if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return@withContext InternalSpeechSessionResult(
                backendName = backendName,
                audioSourceAttached = false,
                transcript = null,
                alternatives = emptyList(),
                error = "Device Speech Recognition unavailable on this ROM",
                micReadyMs = -1L,
                speechEndMs = -1L,
                totalMs = System.currentTimeMillis() - t0,
                capturedPcm = null,
            )
        }

        val deferred = CompletableDeferred<Pair<String?, List<String>>>()
        var sessionError: String? = null
        var instantTriggered = false
        val recognizer = if (useOnDeviceRecognizer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }

        var ownAudioRecord: AudioRecord? = null
        var ownAec: AcousticEchoCanceler? = null
        var ownNs: NoiseSuppressor? = null
        var readFd: ParcelFileDescriptor? = null
        var writeFd: ParcelFileDescriptor? = null
        var feederJob: Job? = null
        val stopOwnFeeding = AtomicBoolean(false)
        val capturedSamples = if (captureAudioForCompare) ArrayList<Short>(SAMPLE_RATE * 6) else null
        var pipeAttached = false
        var micSrcName = externalStreamBridge?.micSrcName ?: "recognizer_internal"
        var hasHwAec = externalStreamBridge?.aecEnabled == true

        var externalPipeOwnedByStream = false
        if (useExtraAudioSource && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (externalStreamBridge != null) {
                val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
                if (pipe != null) {
                    readFd = pipe[0]
                    writeFd = pipe[1]
                    val out = runCatching { ParcelFileDescriptor.AutoCloseOutputStream(writeFd) }.getOrNull()
                    if (out != null) {
                        externalPipeOwnedByStream = true
                        if (!externalStreamBridge.preRollSent && externalStreamBridge.initialPreRollPcm.isNotEmpty()) {
                            externalStreamBridge.preRollSent = true
                            val pre = externalStreamBridge.initialPreRollPcm
                            CoroutineScope(Dispatchers.IO).launch {
                                val b = ByteArray(pre.size * 2)
                                for (i in pre.indices) {
                                    val s = pre[i].toInt()
                                    b[i * 2] = (s and 0xFF).toByte()
                                    b[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                                }
                                runCatching { out.write(b) }
                            }
                        }
                        externalStreamBridge.activePipeOutRef.set(out)
                        pipeAttached = true
                    } else {
                        runCatching { readFd?.close() }
                        runCatching { writeFd?.close() }
                        readFd = null
                        writeFd = null
                    }
                }
            } else {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(VAD_FRAME * 8)
                val opened = openVoiceAudioRecordWithSource(minBuf, preferVoiceCommunication = false)
                if (opened != null && opened.first.state == AudioRecord.STATE_INITIALIZED) {
                    val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
                    if (pipe != null) {
                        ownAudioRecord = opened.first
                        micSrcName = opened.second
                        readFd = pipe[0]
                        writeFd = pipe[1]
                        ownAec = runCatching {
                            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(opened.first.audioSessionId)?.apply { enabled = true } else null
                        }.getOrNull()
                        hasHwAec = ownAec?.enabled == true
                        ownNs = runCatching {
                            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(opened.first.audioSessionId)?.apply { enabled = true } else null
                        }.getOrNull()
                        pipeAttached = true
                    } else {
                        runCatching { opened.first.release() }
                    }
                } else {
                    runCatching { opened?.first?.release() }
                }
            }
        }

        fun closeWritePipeExplicitly() {
            if (externalStreamBridge != null) {
                runCatching { externalStreamBridge.activePipeOutRef.getAndSet(null)?.close() }
                if (!externalPipeOwnedByStream) {
                    runCatching { writeFd?.close() }
                }
                writeFd = null
            } else {
                stopOwnFeeding.set(true)
                runCatching { writeFd?.close() }
                writeFd = null
            }
        }

        fun stopRecognizerQuietly(forceStop: Boolean = !pipeAttached) {
            closeWritePipeExplicitly()
            if (forceStop) {
                runCatching { recognizer.stopListening() }
            }
        }

        // In Auto mode: STOP forcing en-IN — use device locale + multi-language switching + biasing hints!
        val isAuto = languageTag == "auto" || languageTag.isBlank()
        val effectiveLang = if (isAuto) {
            Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
        } else {
            languageTag
        }
        val langSwitchActive = isAuto && Build.VERSION.SDK_INT >= 34 && AssistantSettingsStore.languageSwitchEnabled.value

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLang)
            if (isAuto) {
                putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayListOf("en-US", "hi-IN", "es-ES", "pt-BR", "fr-FR", "en-IN"))
                if (langSwitchActive) {
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    putStringArrayListExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                        arrayListOf("en-US", "hi-IN", "es-ES", "pt-BR", "fr-FR"),
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                putExtra(RecognizerIntent.EXTRA_ENABLE_BIASING_DEVICE_CONTEXT, true)
                if (biasingStrings.isNotEmpty()) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(biasingStrings.take(75)))
                }
            }
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 950L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L)
            if (pipeAttached && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && readFd != null) {
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readFd)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
            }
        }

        var lastPartial = ""
        var lastPartialAlts: List<String> = emptyList()
        var speechStarted = false
        val lastPartialAtMs = AtomicLong(0L)
        val listenStartMs = System.currentTimeMillis()
        val wakeWord = AssistantSettingsStore.wakeWord.value

        fun isInstantPartialAction(partialText: String): Boolean {
            if (accumulatedPrefix.isNotBlank()) return false
            val cleaned = WakeWordMatcher.stripWakeGreeting(partialText, wakeWord).trim().lowercase()
            if (cleaned.isEmpty()) return false
            if (cleaned in setOf(
                    "pause", "pause music", "pause song", "stop", "stop music",
                    "resume", "continue", "next", "next song", "skip", "skip song",
                    "play next", "play the next", "play next song", "play the next song",
                    "previous", "previous song", "last song", "go back", "back",
                    "play previous", "play previous song", "play the previous song",
                    "restart", "restart song", "restart this song", "replay", "replay this song",
                    "play this song again", "play song again", "play it again", "play the song again", "play from start",
                    "mute", "mute volume", "volume up", "louder", "volume down", "quieter",
                    "turn up the volume", "turn down the volume", "like this song", "full volume", "max volume", "half volume",
                    "unmute", "shuffle on", "shuffle off", "repeat on", "repeat off", "repeat one", "repeat all",
                    "convert to video", "convert to audio", "video mode", "audio mode", "start radio", "open lyrics", "download this",
                    "अगला गाना", "पिछला गाना", "रुको", "रोको",
                )
            ) return true
            if (IntentResolver.startsWithPlayLead(cleaned) || IntentResolver.isBarePlayLeadCommand(cleaned, wakeWord)) {
                return false
            }
            val parsed = IntentResolver.parseCommandOnly(cleaned, wakeWord)
            return parsed == AssistantIntent.Pause ||
                parsed == AssistantIntent.Resume ||
                parsed == AssistantIntent.NextTrack ||
                parsed == AssistantIntent.PreviousTrack ||
                parsed == AssistantIntent.LikeCurrent ||
                parsed == AssistantIntent.UnmuteVolume ||
                parsed == AssistantIntent.StartRadio ||
                parsed == AssistantIntent.OpenLyrics ||
                parsed is AssistantIntent.ToggleVideoMode ||
                parsed is AssistantIntent.ToggleShuffle ||
                parsed is AssistantIntent.SetRepeatMode ||
                parsed is AssistantIntent.SetVolumePercent ||
                parsed is AssistantIntent.AdjustVolumePercent ||
                (parsed is AssistantIntent.SeekRelativeSeconds && parsed.deltaSeconds <= -30_000)
        }

        var readyAtMs = 0L
        var readyLatencyMs = -1L
        var speechBeginMs = 0L
        var speechEndAtMs = 0L
        var speechEndLatencyMs = -1L
        var speechEndLogged = false

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                val now = System.currentTimeMillis()
                readyAtMs = now
                readyLatencyMs = now - listenStartMs
                AssistantSettingsStore.logPhase0(
                    "mic_ready",
                    "stage=2 engine=$backendName audioSrc=$pipeAttached src=$micSrcName aec=$hasHwAec lang=$effectiveLang langSwitch=$langSwitchActive biasCount=${biasingStrings.size} readyMs=$readyLatencyMs",
                )
            }
            override fun onBeginningOfSpeech() {
                speechStarted = true
                if (speechBeginMs == 0L) speechBeginMs = System.currentTimeMillis()
            }
            override fun onRmsChanged(rmsdB: Float) {
                if (externalStreamBridge == null) {
                    onLevel(((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f))
                }
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                val now = System.currentTimeMillis()
                speechEndAtMs = now
                speechEndLatencyMs = now - listenStartMs
                if (!speechEndLogged) {
                    speechEndLogged = true
                    AssistantSettingsStore.logPhase0(
                        "speech_end",
                        "engine=$backendName audioSrc=$pipeAttached src=onEndOfSpeech speechMs=${if (speechBeginMs > 0L) now - speechBeginMs else -1L} sinceReadyMs=${if (readyAtMs > 0L) now - readyAtMs else -1L}",
                    )
                }
                // DO NOT close writeFd here — closing inside onEndOfSpeech aborts onResults(alts) on EXTRA_AUDIO_SOURCE!
                onLevel(0.1f)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val pAlts = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.filter { it.isNotBlank() }.orEmpty()
                val text = pAlts.firstOrNull().orEmpty()
                if (text.isNotBlank()) {
                    speechStarted = true
                    if (speechBeginMs == 0L) speechBeginMs = System.currentTimeMillis()
                    lastPartialAlts = pAlts
                    if (text != lastPartial) {
                        lastPartial = text
                        lastPartialAtMs.set(System.currentTimeMillis())
                        onPartial(text)

                        val stripped = WakeWordMatcher.stripWakeGreeting(text, wakeWord).trim()
                        if (!captureAudioForCompare && isInstantPartialAction(text) && !deferred.isCompleted) {
                            val now = System.currentTimeMillis()
                            speechEndLatencyMs = now - listenStartMs
                            instantTriggered = true
                            if (!speechEndLogged) {
                                speechEndLogged = true
                                AssistantSettingsStore.logPhase0("speech_end", "engine=$backendName src=instant_partial")
                            }
                            AssistantSettingsStore.logPhase0(
                                "transcript",
                                "engine=$backendName mode=instant_partial alts=[${pAlts.joinToString { "'$it'" }}]",
                            )
                            stopRecognizerQuietly(forceStop = true)
                            deferred.complete(text.trim() to pAlts)
                        } else if (IntentResolver.startsWithPlayLead(stripped)) {
                            val afterPlay = stripped.replaceFirst(
                                Regex("^(?:play|paly|plai|bajao|chalao|sunao|lagao|प्ले|बजाओ|चलाओ|सुनाओ)\\s+", RegexOption.IGNORE_CASE),
                                "",
                            ).trim()
                            if (afterPlay.length >= 3) {
                                SpeculativeTrackPrefetcher.onPartialPlayQuery(afterPlay)
                            }
                        }
                    }
                }
            }
            override fun onResults(results: Bundle?) {
                val now = System.currentTimeMillis()
                val rawAlts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.filter { it.isNotBlank() }.orEmpty()
                val bestAlts = if (rawAlts.size >= lastPartialAlts.size) rawAlts else (rawAlts + lastPartialAlts).distinct()
                val mergedAlts = bestAlts.ifEmpty { lastPartialAlts }
                val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                val formattedRaw = rawAlts.mapIndexed { idx, cand ->
                    val sc = scores?.getOrNull(idx)
                    if (sc != null) "'$cand'(${String.format(Locale.US, "%.2f", sc)})" else "'$cand'"
                }.joinToString(", ")
                val formattedMerged = mergedAlts.joinToString(", ") { "'$it'" }
                if (!speechEndLogged) {
                    speechEndLogged = true
                    speechEndLatencyMs = now - listenStartMs
                    AssistantSettingsStore.logPhase0("speech_end", "engine=$backendName src=onResults")
                }
                AssistantSettingsStore.logPhase0(
                    "transcript",
                    "engine=$backendName audioSrc=$pipeAttached rawAlts=[$formattedRaw] partialAlts=[${lastPartialAlts.joinToString { "'$it'" }}] merged=[$formattedMerged] bundleKeys=${results?.keySet()?.joinToString(",")}",
                )
                val text = mergedAlts.firstOrNull()?.takeIf { it.isNotBlank() } ?: lastPartial
                if (!deferred.isCompleted) deferred.complete(text.trim().takeIf { it.isNotEmpty() } to mergedAlts)
            }
            override fun onError(error: Int) {
                if (!deferred.isCompleted) {
                    val elapsedMs = System.currentTimeMillis() - listenStartMs
                    val reasonCode = when {
                        lastPartial.isNotBlank() -> "USE_PARTIAL"
                        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE || error == 13 ->
                            "MISSING_OFFLINE_LANGUAGE($effectiveLang)"
                        error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == 12 ->
                            "LANGUAGE_NOT_SUPPORTED($effectiveLang)"
                        error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                            (error == SpeechRecognizer.ERROR_SERVER && !useOnDeviceRecognizer) ->
                            "NETWORK_UNAVAILABLE($error)"
                        pipeAttached && elapsedMs < 900L && (
                            error == SpeechRecognizer.ERROR_AUDIO ||
                                error == SpeechRecognizer.ERROR_CLIENT
                            ) -> "AUDIO_SOURCE_REJECTED($error)"
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT -> "RETRY_BUSY"
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH -> "SILENT"
                        else -> "Speech error $error"
                    }
                    AssistantSettingsStore.logPhase0(
                        "transcript_reject",
                        "engine=$backendName audioSrc=$pipeAttached err=$error action=$reasonCode elapsedMs=$elapsedMs lastPartial='$lastPartial'",
                    )
                    if (lastPartial.isNotBlank()) {
                        deferred.complete(lastPartial.trim() to lastPartialAlts.ifEmpty { listOf(lastPartial.trim()) })
                    } else {
                        sessionError = reasonCode
                        deferred.complete(null to emptyList())
                    }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        if (externalStreamBridge == null && pipeAttached && ownAudioRecord != null && writeFd != null) {
            val rec = ownAudioRecord
            val outFd = writeFd
            val maxTeeSamples = SAMPLE_RATE * 15
            runCatching { rec.startRecording() }
            feederJob = CoroutineScope(Dispatchers.IO).launch {
                val pcmOut = runCatching { ParcelFileDescriptor.AutoCloseOutputStream(outFd) }.getOrNull()
                val frame = ShortArray(VAD_FRAME)
                val byteBuf = ByteArray(VAD_FRAME * 2)
                var lastLvlEmit = 0L
                try {
                    while (isActive && !stopOwnFeeding.get()) {
                        val read = rec.read(frame, 0, frame.size)
                        if (read <= 0) {
                            delay(6)
                            continue
                        }
                        if (capturedSamples != null && capturedSamples.size < maxTeeSamples) {
                            synchronized(capturedSamples) {
                                val remaining = maxTeeSamples - capturedSamples.size
                                val count = minOf(read, remaining)
                                for (i in 0 until count) capturedSamples.add(frame[i])
                            }
                        }
                        val rms = computeRms(frame, read)
                        val now = System.currentTimeMillis()
                        if (now - lastLvlEmit >= 65L) {
                            lastLvlEmit = now
                            onLevel((rms / 2200.0).toFloat().coerceIn(0.05f, 1f))
                        }
                        if (pcmOut != null) {
                            for (i in 0 until read) {
                                val s = frame[i].toInt()
                                byteBuf[i * 2] = (s and 0xFF).toByte()
                                byteBuf[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                            }
                            try {
                                pcmOut.write(byteBuf, 0, read * 2)
                            } catch (_: Throwable) {
                                break
                            }
                        }
                    }
                } finally {
                    runCatching { pcmOut?.flush() }
                    runCatching { pcmOut?.close() }
                }
            }
        }

        recognizer.startListening(intent)
        val finalPair: Pair<String?, List<String>> = try {
            var stopRequestedAtMs = 0L
            withTimeoutOrNull(14_000L) {
                while (!deferred.isCompleted && canRun()) {
                    val now = System.currentTimeMillis()
                    val vadSpoke = externalStreamBridge?.vadSpeechStarted?.get() == true
                    val spoke = speechStarted || vadSpoke
                    if (!spoke && now - listenStartMs >= noSpeechTimeoutMs) {
                        sessionError = "SILENT"
                        return@withTimeoutOrNull (null to emptyList())
                    }
                    val partialText = lastPartial.trim()
                    val vadLastMs = externalStreamBridge?.lastVadSpeechMs?.get() ?: 0L
                    // Do NOT include speechEndAtMs here — resetting activity on onEndOfSpeech added 800-1900ms delay!
                    val lastActivityAt = maxOf(lastPartialAtMs.get(), vadLastMs)
                    val vadSilenceMs = if (vadLastMs > 0L) now - vadLastMs else if (speechEndAtMs > 0L) now - speechEndAtMs else 0L
                    if (stopRequestedAtMs == 0L) {
                        if (partialText.isNotEmpty() && lastActivityAt > 0L) {
                            val combinedSoFar = listOf(accumulatedPrefix, partialText).filter { it.isNotBlank() }.joinToString(" ").trim()
                            val stripped = WakeWordMatcher.stripWakeGreeting(combinedSoFar, wakeWord).trim()
                            val playBare = IntentResolver.isBarePlayLeadCommand(stripped, wakeWord) ||
                                Regex("\\b(?:by|from|featuring|feat|ft|the)$", RegexOption.IGNORE_CASE).containsMatchIn(stripped)
                            val settleWaitMs = when {
                                isInstantPartialAction(partialText) -> 160L
                                playBare -> 1_350L
                                speechEndLogged && (!vadSpoke || vadSilenceMs >= 260L) -> 240L
                                else -> 820L
                            }
                            if (now - lastActivityAt >= settleWaitMs) {
                                stopRequestedAtMs = now
                                speechEndLatencyMs = now - listenStartMs
                                if (!speechEndLogged) {
                                    speechEndLogged = true
                                    AssistantSettingsStore.logPhase0(
                                        "speech_end",
                                        "engine=$backendName src=vad_settle_${settleWaitMs}ms speechMs=${if (speechBeginMs > 0L) now - speechBeginMs else -1L}",
                                    )
                                }
                                // Send pipe EOF cleanly (without calling stopListening() on EXTRA_AUDIO_SOURCE)
                                // so Google SpeechRecognizer emits full onResults(rawAlts) rapidly.
                                stopRecognizerQuietly(forceStop = !pipeAttached)
                                onLevel(0.05f)
                            }
                        } else if (spoke && pipeAttached && ((vadSpoke && vadLastMs > 0L && vadSilenceMs >= 1_500L) || (speechEndAtMs > 0L && now - speechEndAtMs >= 320L && (!vadSpoke || vadSilenceMs >= 320L)))) {
                            // Close pipe EOF after Silero VAD silence even if Google hasn't emitted partial results yet
                            stopRequestedAtMs = now
                            speechEndLatencyMs = now - listenStartMs
                            if (!speechEndLogged) {
                                speechEndLogged = true
                                AssistantSettingsStore.logPhase0(
                                    "speech_end",
                                    "engine=$backendName src=vad_eof_flush speechMs=${if (speechBeginMs > 0L) now - speechBeginMs else -1L}",
                                )
                            }
                            stopRecognizerQuietly(forceStop = false)
                            onLevel(0.05f)
                        }
                    } else {
                        val stopElapsed = now - stopRequestedAtMs
                        val waitForResultsMs = if (pipeAttached) 1_150L else 850L
                        if (partialText.isNotEmpty() && stopElapsed >= waitForResultsMs && !deferred.isCompleted) {
                            deferred.complete(partialText to lastPartialAlts.ifEmpty { listOf(partialText) })
                        } else if (partialText.isEmpty() && stopElapsed >= 1_550L && !deferred.isCompleted) {
                            sessionError = "NO_MATCH_AFTER_SPEECH"
                            deferred.complete(null to emptyList())
                        }
                    }
                    delay(45)
                }
                if (deferred.isCompleted) deferred.await()
                else {
                    sessionError = "Cancelled"
                    null to emptyList()
                }
            } ?: if (lastPartial.isNotBlank()) {
                lastPartial.trim() to lastPartialAlts.ifEmpty { listOf(lastPartial.trim()) }
            } else {
                sessionError = if (speechStarted || externalStreamBridge?.vadSpeechStarted?.get() == true) "Listening timed out" else "SILENT"
                null to emptyList()
            }
        } finally {
            withContext(NonCancellable) {
                closeWritePipeExplicitly()
                runCatching { feederJob?.cancel() }
                runCatching { ownAec?.release() }
                runCatching { ownNs?.release() }
                runCatching { ownAudioRecord?.stop() }
                runCatching { ownAudioRecord?.release() }
                runCatching { recognizer.cancel() }
                runCatching { recognizer.destroy() }
                runCatching { readFd?.close() }
                if (externalStreamBridge == null) onLevel(0f)
            }
        }

        val capturedPcmArr = if (capturedSamples != null) {
            synchronized(capturedSamples) {
                if (capturedSamples.isEmpty()) null else capturedSamples.toShortArray()
            }
        } else null

        InternalSpeechSessionResult(
            backendName = backendName,
            audioSourceAttached = pipeAttached,
            transcript = finalPair.first,
            alternatives = finalPair.second,
            error = sessionError,
            micReadyMs = readyLatencyMs,
            speechEndMs = speechEndLatencyMs,
            totalMs = System.currentTimeMillis() - listenStartMs,
            capturedPcm = capturedPcmArr,
            speechDetected = speechStarted || (externalStreamBridge?.vadSpeechStarted?.get() == true),
            instantActionTriggered = instantTriggered,
        )
    }

    data class CalibrationCaptureResult(
        val heardText: String,
        val meanRms: Float,
        val spokenDurationMs: Long,
        val sample: OnboardingVoiceSample?,
    )

    suspend fun captureCalibrationUtterance(
        expectedWordCount: Int,
        languageTag: String,
        onProgress: (Float) -> Unit,
        onLevel: (Float) -> Unit,
    ): CalibrationCaptureResult? = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return@withContext null

        val deferred = CompletableDeferred<String>()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        val effectiveLang = if (languageTag == "auto" || languageTag.isBlank()) "en-IN" else languageTag
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLang)
            putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayListOf("hi-IN", "en-US"))
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_750L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1_200L)
        }

        var lastPartial = ""
        var firstSpeechAtMs = 0L
        val lastPartialAtMs = AtomicLong(0L)
        val startMs = System.currentTimeMillis()
        val dbSamples = ArrayList<Float>()
        val minExpectedWords = (expectedWordCount - 1).coerceAtLeast(3)
        val minSpeakMs = (expectedWordCount * 220L).coerceIn(1_150L, 1_900L)

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {
                if (firstSpeechAtMs == 0L) firstSpeechAtMs = System.currentTimeMillis()
            }
            override fun onRmsChanged(rmsdB: Float) {
                val lvl = ((rmsdB + 2f) / 12f).coerceIn(0.06f, 1f)
                onLevel(lvl)
                if (rmsdB >= 1.5f) dbSamples += rmsdB
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onLevel(0.08f) }
            override fun onPartialResults(partialResults: Bundle?) {
                val txt = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                if (txt.isNotBlank()) {
                    if (firstSpeechAtMs == 0L) firstSpeechAtMs = System.currentTimeMillis()
                    if (txt != lastPartial) {
                        lastPartial = txt
                        lastPartialAtMs.set(System.currentTimeMillis())
                        val words = txt.split(Regex("\\s+")).count { it.isNotBlank() }
                        val prog = (words.toFloat() / expectedWordCount.coerceAtLeast(3).toFloat()).coerceIn(0.12f, 0.94f)
                        onProgress(prog)
                    }
                }
            }
            override fun onResults(results: Bundle?) {
                val txt = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                    ?.takeIf { it.isNotBlank() } ?: lastPartial
                if (!deferred.isCompleted) deferred.complete(txt)
            }
            override fun onError(error: Int) {
                if (!deferred.isCompleted) deferred.complete(lastPartial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        recognizer.startListening(intent)
        val heard = try {
            var stopRequestedAtMs = 0L
            withTimeoutOrNull(11_500L) {
                while (!deferred.isCompleted) {
                    val now = System.currentTimeMillis()
                    if (firstSpeechAtMs == 0L && now - startMs >= 8_500L) break
                    val pAt = lastPartialAtMs.get()
                    if (lastPartial.isNotBlank() && pAt > 0L) {
                        val words = lastPartial.split(Regex("\\s+")).count { it.isNotBlank() }
                        val elapsedSpoken = if (firstSpeechAtMs > 0L) now - firstSpeechAtMs else 0L
                        val readyToStop = (words >= minExpectedWords && elapsedSpoken >= minSpeakMs && (now - pAt) >= 1_150L) ||
                            (words >= 2 && elapsedSpoken >= minSpeakMs && (now - pAt) >= 1_850L)
                        if (stopRequestedAtMs == 0L && readyToStop) {
                            stopRequestedAtMs = now
                            runCatching { recognizer.stopListening() }
                        } else if (stopRequestedAtMs > 0L && now - stopRequestedAtMs >= 500L && !deferred.isCompleted) {
                            deferred.complete(lastPartial)
                        }
                    }
                    delay(45)
                }
                if (deferred.isCompleted) deferred.await() else lastPartial
            } ?: lastPartial
        } finally {
            withContext(NonCancellable) {
                runCatching { recognizer.cancel() }
                runCatching { recognizer.destroy() }
                onLevel(0f)
            }
        }

        val cleanHeard = heard.trim()
        if (cleanHeard.isBlank()) return@withContext null
        onProgress(1f)
        val avgDb = if (dbSamples.isNotEmpty()) dbSamples.average().toFloat() else 4.5f
        val estRms = ((avgDb + 4f) * 32f).coerceIn(110f, 380f)
        val dur = if (firstSpeechAtMs > 0L) (System.currentTimeMillis() - firstSpeechAtMs).coerceAtLeast(300L) else 1_400L
        CalibrationCaptureResult(
            heardText = cleanHeard,
            meanRms = estRms,
            spokenDurationMs = dur,
            sample = null,
        )
    }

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
        val openedPcm = openVoiceAudioRecordWithSource(minBuf) ?: run {
            AssistantSettingsStore.logPhase0("mic_ready", "stage=2 engine=PcmRecord failed=null_record")
            return@withContext null
        }
        val record = openedPcm.first
        val pcmSrcName = openedPcm.second
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            AssistantSettingsStore.logPhase0("mic_ready", "stage=2 engine=PcmRecord failed=state_${record.state}")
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
        val targetUnits = (expectedWordCount * 9.5f).coerceIn(34f, 75f)
        val minRequiredVoicedFrames = (expectedWordCount * 5).coerceIn(22, 34)
        val minSpeakDurationMs = (expectedWordCount * 240L).coerceIn(1_350L, 2_100L)
        val startMs = System.currentTimeMillis()
        val deadline = startMs + 12_500L

        try {
            record.startRecording()
            while (coroutineContext.isActive && System.currentTimeMillis() < deadline) {
                val read = record.read(frame, 0, frame.size)
                if (read <= 0) {
                    delay(10)
                    continue
                }
                val now = System.currentTimeMillis()
                val metrics = AcousticSpeechGate.analyze(frame, read)
                val rms = metrics.rms
                if (rms > peakRms) peakRms = rms
                onLevel((rms / 1_400.0).toFloat().coerceIn(0f, 1f))
                if (heardStart == 0L) {
                    preRoll.write(frame, read)
                    if (rms < ambientRms * 1.45 && (now - startMs) < 450L) {
                        ambientRms = (ambientRms * 0.85 + rms * 0.15).coerceIn(14.0, 95.0)
                    }
                } else {
                    for (i in 0 until read) collected.add(frame[i])
                }

                val voiceThreshold = maxOf(ambientRms * 1.45, 34.0)
                val boosted = if (metrics.peakAbs in 16..6_500) {
                    val g = (12_000f / metrics.peakAbs.toFloat()).coerceIn(1f, 12.0f)
                    ShortArray(read) { i ->
                        (frame[i] * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                } else frame
                val sileroProb = if (useSilero && read == VAD_FRAME && rms >= 12.0) SileroVadEngine.inferProbability(boosted) else null
                val isHumanVoice = (sileroProb != null && sileroProb >= 0.25f && rms >= 14.0) || rms > voiceThreshold * 1.35

                if (isHumanVoice) {
                    voicedRms += rms
                    if (heardStart == 0L && voicedRms.size >= 3) {
                        heardStart = now
                        preRoll.snapshot().forEach { collected.add(it) }
                    }
                    lastVoicedMs = now
                    spokenUnits += 1f
                    onProgress((spokenUnits / targetUnits).coerceIn(0.05f, 0.96f))
                }
                if (heardStart > 0L &&
                    voicedRms.size >= minRequiredVoicedFrames &&
                    (now - heardStart) >= minSpeakDurationMs &&
                    (now - lastVoicedMs) >= silenceTailMs
                ) {
                    onProgress(1f)
                    break
                }
            }
            if (voicedRms.size >= minRequiredVoicedFrames && peakRms >= 130.0) onProgress(1f)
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
        if (heardStart == 0L || peakRms < 32.0 || voicedRms.size < minRequiredVoicedFrames || collected.size < SAMPLE_RATE / 3) {
            return@withContext null
        }

        val pcmArr = collected.toShortArray()
        val maxAbs = pcmArr.maxOfOrNull { abs(it.toInt()) } ?: 1
        val normalized = if (maxAbs in 80..9_500) {
            val gain = (16_000f / maxAbs.toFloat()).coerceAtMost(10.0f)
            ShortArray(pcmArr.size) { i ->
                (pcmArr[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        } else pcmArr
        OnboardingVoiceSample(
            meanRms = voicedRms.average().toFloat(),
            ambientRms = ambientRms.toFloat(),
            pcm = normalized,
            wav = WavPcmEncoder.encodePcm16Mono(normalized, SAMPLE_RATE),
        )
    }

    fun isInternetAvailable(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)

    suspend fun triggerOfflineLanguageDownload(languageTag: String): String {
        val targetLang = languageTag.ifBlank { "en-IN" }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            withContext(Dispatchers.Main) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            return "Opened device Voice Input settings — download $targetLang offline pack there"
        }
        val dlIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, targetLang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, targetLang)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val done = CompletableDeferred<String>()
            withContext(Dispatchers.Main) {
                val sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                runCatching {
                    sr.triggerModelDownload(
                        dlIntent,
                        java.util.concurrent.Executors.newSingleThreadExecutor(),
                        object : ModelDownloadListener {
                            override fun onProgress(completedPercent: Int) {
                                AssistantSettingsStore.log("OFFLINE_LANG_DL lang=$targetLang progress=$completedPercent%")
                            }
                            override fun onSuccess() {
                                AssistantSettingsStore.log("OFFLINE_LANG_DL lang=$targetLang success=true")
                                runCatching { sr.destroy() }
                                done.complete("Downloaded offline $targetLang language pack ✓ — tap Test On-Device now")
                            }
                            override fun onScheduled() {
                                AssistantSettingsStore.log("OFFLINE_LANG_DL lang=$targetLang scheduled=true")
                                runCatching { sr.destroy() }
                                done.complete("Offline $targetLang download started in background — wait a moment then test again")
                            }
                            override fun onError(error: Int) {
                                AssistantSettingsStore.log("OFFLINE_LANG_DL lang=$targetLang error=$error")
                                runCatching { sr.destroy() }
                                done.complete("Offline language download returned error $error — try Voice Input settings")
                            }
                        },
                    )
                }.onFailure { t ->
                    runCatching { sr.destroy() }
                    done.complete("Could not trigger download automatically (${t.message})")
                }
            }
            return withTimeoutOrNull(25_000L) { done.await() }
                ?: "Offline $targetLang download still running in background — tap Test On-Device after a moment"
        } else {
            return withContext(Dispatchers.Main) {
                val sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                val ok = runCatching {
                    sr.triggerModelDownload(dlIntent)
                    true
                }.getOrDefault(false)
                delay(400)
                runCatching { sr.destroy() }
                if (ok) {
                    "Requested offline $targetLang download — wait a moment then tap Test On-Device"
                } else {
                    "Could not trigger $targetLang download on this ROM"
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openVoiceAudioRecord(minBuf: Int, preferVoiceCommunication: Boolean = true): AudioRecord? =
        openVoiceAudioRecordWithSource(minBuf, preferVoiceCommunication)?.first

    @SuppressLint("MissingPermission")
    private fun openVoiceAudioRecordWithSource(
        minBuf: Int,
        preferVoiceCommunication: Boolean = true,
        preferredInputDevice: AudioDeviceInfo? = null,
    ): Pair<AudioRecord, String>? {
        val sources = if (preferVoiceCommunication) {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
                MediaRecorder.AudioSource.MIC to "MIC",
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
                MediaRecorder.AudioSource.MIC to "MIC",
                MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
            )
        }
        for ((src, name) in sources) {
            val rec = runCatching {
                AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                var routedTag = name
                if (preferredInputDevice != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val routed = runCatching { rec.setPreferredDevice(preferredInputDevice) }.getOrDefault(false)
                    if (routed) routedTag = "BT_SCO:$name"
                }
                return rec to routedTag
            }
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

    /**
     * KWS-gated, AEC3-protected barge-in detector when "Interrupt While Speaking" is ON.
     * Requires the active wake phrase (`"Hey <WakeWord>"`) rather than raw VAD energy so Vio's own
     * TTS output (e.g., long stories/shayari) or background songs never self-trigger an interruption.
     */
    @SuppressLint("MissingPermission")
    suspend fun waitForBargeInSpeech(
        canRun: () -> Boolean,
        isMusicPlaying: () -> Boolean = { false },
    ): Boolean = withContext(Dispatchers.IO) {
        VoiceModelDownloader.ensureBundledDefaults(context)
        val wakeWord = AssistantSettingsStore.wakeWord.value
        val strictMusic = isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
        val kwsSession = SherpaKwsEngine.openSession(
            context = context,
            wakeWord = wakeWord,
            strictMusicMode = strictMusic,
            calibratedRmsFloor = AssistantSettingsStore.calibratedRmsFloor.value,
        ) ?: return@withContext false

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(AEC3_FRAME_BLOCK * 6)
        val opened = openVoiceAudioRecordWithSource(minBuf, preferVoiceCommunication = false) ?: run {
            kwsSession.close()
            return@withContext false
        }
        val record = opened.first
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            kwsSession.close()
            return@withContext false
        }
        val aec3Session = VioAec3Engine.openSession()
        val aec = if (aec3Session == null) {
            runCatching {
                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()
        } else null
        val ns = if (aec3Session == null) {
            runCatching {
                if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()
        } else null

        val frame = ShortArray(AEC3_FRAME_BLOCK)
        val startMs = System.currentTimeMillis()
        var prevRms = 120.0

        try {
            record.startRecording()
            while (coroutineContext.isActive && canRun()) {
                val read = record.read(frame, 0, frame.size)
                if (read <= 0) {
                    delay(12)
                    continue
                }
                val now = System.currentTimeMillis()
                val playingMusic = isMusicPlaying() || VioPlaybackRefBuffer.isRenderingAudio()
                if (playingMusic && aec?.enabled != true && aec3Session != null && read == AEC3_FRAME_BLOCK) {
                    aec3Session.processInPlaceIfMusic(frame, read)
                }
                val metrics = AcousticSpeechGate.analyze(frame, read)
                val impulsive = AcousticSpeechGate.isImpulsiveOrNonSpeech(metrics, prevRms)
                prevRms = metrics.rms
                // Skip initial 280ms speaker startup transient, and never feed impulsive knocks/bangs
                if (now - startMs < 280L || impulsive) continue
                // Require reasonable vocal energy so faint distant speech/echo doesn't false-trigger KWS
                val minVocalRms = if (playingMusic) 220.0 else 160.0
                if (metrics.rms < minVocalRms) continue
                if (kwsSession.feed(frame, read) != null) {
                    AssistantSettingsStore.log("BARGE_IN confirmed by KWS wake phrase='Hey ${wakeWord.displayName}' music=$playingMusic")
                    return@withContext true
                }
            }
        } catch (_: Throwable) {
            return@withContext false
        } finally {
            runCatching { kwsSession.close() }
            runCatching { aec3Session?.close() }
            runCatching { aec?.release() }
            runCatching { ns?.release() }
            runCatching { record.stop() }
            runCatching { record.release() }
        }
        false
    }
}
