package com.music.bitchord.playback.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.music.bitchord.playback.smart.AnalysisLog
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos

/**
 * Lightweight 2-stem ONNX vocal/instrumental separator using MIT-licensed
 * UVR-MDX-NET-KARA (FP16 weights, FP32 I/O: `n_fft=6144`, `hop=1024`, `dim_f=2048`,
 * `dim_t=256`, `compensate=1.035`).
 *
 * Pre-allocates all direct tensor buffers and STFT/OLA arrays for zero-allocation
 * streaming chunk inference with XNNPACK (when built/available) and CPU fallback.
 */
class MdxSeparator(
    private val modelPath: () -> String,
    private val threads: Int,
) {
    /** Separated 44.1 kHz planar stereo chunk (`vocals` + residual `instrumental`). */
    class Stems(
        val vocalsL: FloatArray,
        val vocalsR: FloatArray,
        val instL: FloatArray,
        val instR: FloatArray,
        val sampleCount: Int,
        val millis: Long,
    )

    @Volatile private var session: OrtSession? = null
    @Volatile var usingXnnpack: Boolean = false
        private set

    private val lock = Any()
    private val runLock = Any()

    // Reusable pre-allocated buffers (allocated lazily once when first separating).
    private var directInputBuffer: ByteBuffer? = null
    private var paddedL: FloatArray? = null
    private var paddedR: FloatArray? = null
    private var fftRe: FloatArray? = null
    private var fftIm: FloatArray? = null
    private var olaL: FloatArray? = null
    private var olaR: FloatArray? = null
    private var olaWeight: FloatArray? = null
    private val fftScratch = MdxFft.Scratch()

    private fun ensureScratch() {
        if (directInputBuffer == null) {
            directInputBuffer = ByteBuffer
                .allocateDirect(4 * DIM_F * DIM_T * Float.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
        }
        if (paddedL == null) paddedL = FloatArray(CHUNK_SAMPLES + N_FFT)
        if (paddedR == null) paddedR = FloatArray(CHUNK_SAMPLES + N_FFT)
        if (fftRe == null) fftRe = FloatArray(N_FFT)
        if (fftIm == null) fftIm = FloatArray(N_FFT)
        if (olaL == null) olaL = FloatArray(CHUNK_SAMPLES + N_FFT)
        if (olaR == null) olaR = FloatArray(CHUNK_SAMPLES + N_FFT)
        if (olaWeight == null) olaWeight = FloatArray(CHUNK_SAMPLES + N_FFT)
    }

    private fun session(): OrtSession? {
        session?.let { return it }
        synchronized(lock) {
            session?.let { return it }
            return runCatching {
                val path = File(modelPath()).absolutePath
                openWithXnnpackFallback(path).also { session = it }
            }.onFailure { AnalysisLog.warn("MDX Karaoke model unavailable", it) }.getOrNull()
        }
    }

    private fun openWithXnnpackFallback(path: String): OrtSession {
        return runCatching {
            val opts = buildOptions(useXnnpack = true)
            open(path, opts).also { usingXnnpack = true }
        }.recoverCatching { xnnErr ->
            AnalysisLog.warn("XNNPACK init unavailable, using optimized CPU EP: ${xnnErr.message}")
            usingXnnpack = false
            open(path, buildOptions(useXnnpack = false))
        }.getOrThrow()
    }

    private fun buildOptions(useXnnpack: Boolean): OrtSession.SessionOptions =
        OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setInterOpNumThreads(1)
            setIntraOpNumThreads(threads.coerceIn(1, 4))
            setCPUArenaAllocator(true)
            setMemoryPatternOptimization(true)
            if (useXnnpack) {
                addXnnpack(emptyMap())
            }
        }

    private fun open(path: String, options: OrtSession.SessionOptions): OrtSession =
        OrtEnvironment.getEnvironment().createSession(path, options)

    /** Pre-warms ORT XNNPACK/CPU session in parallel with opening PCM decode. */
    fun warmUp(): Boolean = session() != null

    /** Releases the ONNX session and temporary inference buffers immediately. */
    fun close() {
        synchronized(lock) {
            runCatching { session?.close() }
            session = null
            usingXnnpack = false
            synchronized(runLock) {
                directInputBuffer = null
                paddedL = null
                paddedR = null
                fftRe = null
                fftIm = null
                olaL = null
                olaR = null
                olaWeight = null
            }
        }
    }

    /**
     * Separates up to [CHUNK_SAMPLES] samples of 44.1 kHz stereo PCM into vocals and
     * phase-coherent instrumental (`mix - vocals`). No duplicate shift passes (`shifts = 0`).
     */
    fun separate(left: FloatArray, right: FloatArray, sampleCount: Int = left.size): Stems? {
        require(sampleCount in 1..CHUNK_SAMPLES && left.size >= sampleCount && right.size >= sampleCount)
        val active = session() ?: return null
        val started = System.currentTimeMillis()
        return synchronized(runLock) {
            runCatching {
                ensureScratch()
                val inputBuf = directInputBuffer!!.apply { clear() }
                val spec = inputBuf.asFloatBuffer()
                val padL = paddedL!!
                val padR = paddedR!!
                stftChannel(left, sampleCount, channel = 0, pad = padL, into = spec)
                stftChannel(right, sampleCount, channel = 1, pad = padR, into = spec)

                val shape = longArrayOf(1L, 4L, DIM_F.toLong(), DIM_T.toLong())
                val (vocL, vocR) = OnnxTensor.createTensor(
                    OrtEnvironment.getEnvironment(),
                    inputBuf.asFloatBuffer(),
                    shape,
                ).use { tensor ->
                    active.run(mapOf(active.inputNames.first() to tensor)).use { outputs ->
                        val out = (outputs.get(0) as OnnxTensor).floatBuffer
                        val vl = istftChannel(out, channel = 0, sampleCount = sampleCount, acc = olaL!!, wAcc = olaWeight!!)
                        val vr = istftChannel(out, channel = 1, sampleCount = sampleCount, acc = olaR!!, wAcc = olaWeight!!)
                        vl to vr
                    }
                }

                val instL = FloatArray(sampleCount)
                val instR = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    val vl = vocL[i]
                    val vr = vocR[i]
                    instL[i] = (left[i] - vl).coerceIn(-1f, 1f)
                    instR[i] = (right[i] - vr).coerceIn(-1f, 1f)
                }

                Stems(
                    vocalsL = vocL,
                    vocalsR = vocR,
                    instL = instL,
                    instR = instR,
                    sampleCount = sampleCount,
                    millis = System.currentTimeMillis() - started,
                )
            }.onFailure { AnalysisLog.warn("MDX separation failed", it) }.getOrNull()
        }
    }

    private fun stftChannel(
        samples: FloatArray,
        sampleCount: Int,
        channel: Int,
        pad: FloatArray,
        into: FloatBuffer,
    ) {
        fun sampleAt(idx: Int): Float = if (idx < sampleCount) samples[idx] else 0f
        for (i in 0 until CHUNK_SAMPLES) {
            pad[TRIM + i] = sampleAt(i)
        }
        // Reflect padding at [0..TRIM) and [TRIM + CHUNK_SAMPLES .. CHUNK_SAMPLES + N_FFT)
        for (i in 1..TRIM) {
            pad[TRIM - i] = sampleAt(i)
            pad[TRIM + CHUNK_SAMPLES - 1 + i] = sampleAt(CHUNK_SAMPLES - 1 - i)
        }

        val re = fftRe!!
        val im = fftIm!!
        val realBase = (2 * channel) * DIM_F * DIM_T
        val imagBase = (2 * channel + 1) * DIM_F * DIM_T

        for (frame in 0 until DIM_T) {
            val offset = frame * HOP
            for (t in 0 until N_FFT) {
                re[t] = pad[offset + t] * WINDOW[t]
                im[t] = 0f
            }
            MdxFft.transform(re, im, inverse = false, scratch = fftScratch)
            for (bin in 0 until DIM_F) {
                val dstIdx = bin * DIM_T + frame
                into.put(realBase + dstIdx, re[bin])
                into.put(imagBase + dstIdx, im[bin])
            }
        }
    }

    private fun istftChannel(
        out: FloatBuffer,
        channel: Int,
        sampleCount: Int,
        acc: FloatArray,
        wAcc: FloatArray,
    ): FloatArray {
        acc.fill(0f)
        wAcc.fill(0f)
        val re = fftRe!!
        val im = fftIm!!
        val realBase = (2 * channel) * DIM_F * DIM_T
        val imagBase = (2 * channel + 1) * DIM_F * DIM_T

        for (frame in 0 until DIM_T) {
            re.fill(0f)
            im.fill(0f)
            for (bin in 0 until DIM_F) {
                val srcIdx = bin * DIM_T + frame
                re[bin] = out.get(realBase + srcIdx)
                im[bin] = out.get(imagBase + srcIdx)
            }
            for (k in 1 until N_FFT / 2) {
                re[N_FFT - k] = re[k]
                im[N_FFT - k] = -im[k]
            }
            MdxFft.transform(re, im, inverse = true, scratch = fftScratch)
            val offset = frame * HOP
            for (t in 0 until N_FFT) {
                acc[offset + t] += re[t] * WINDOW[t]
                wAcc[offset + t] += WINDOW_SQ[t]
            }
        }

        val result = FloatArray(sampleCount)
        for (i in 0 until sampleCount) {
            val w = wAcc[TRIM + i]
            val norm = if (w > 1e-8f) acc[TRIM + i] / w else 0f
            result[i] = (norm * COMPENSATE).coerceIn(-1f, 1f)
        }
        return result
    }

    companion object {
        const val RATE = 44_100.0
        const val N_FFT = MdxFft.SIZE // 6144
        const val HOP = 1024
        const val TRIM = N_FFT / 2 // 3072
        const val DIM_F = 3072
        const val DIM_T = 256
        const val CHUNK_SAMPLES = HOP * (DIM_T - 1) // 261_120 samples (~5.921s)
        const val CHUNK_SECONDS = CHUNK_SAMPLES / RATE
        const val OVERLAP_RATIO = 0.25
        const val OVERLAP_SAMPLES = (CHUNK_SAMPLES / 4) // 65_280 samples (~1.480s)
        const val STEP_SAMPLES = CHUNK_SAMPLES - OVERLAP_SAMPLES // 195_840 samples (~4.441s)
        const val STEP_SECONDS = STEP_SAMPLES / RATE
        const val COMPENSATE = 1.035f

        private val WINDOW = FloatArray(N_FFT) { (0.5 - 0.5 * cos(2.0 * PI * it / N_FFT)).toFloat() }
        private val WINDOW_SQ = FloatArray(N_FFT) { WINDOW[it] * WINDOW[it] }
    }
}
