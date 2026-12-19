package com.music.bitchord.playback.karaoke

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.music.bitchord.BuildConfig
import com.music.bitchord.playback.smart.AutomixModels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether this phone can run Karaoke: the stem separator ([StemSeparator]) works a 7.8 s
 * segment of a song ahead of the playhead in ~0.85 GB, and has to stay ahead of playback.
 * A flagship does that with room to spare; a mid-range phone usually can't keep up, and a
 * phone with little memory would have the app killed under it.
 *
 * Two steps. A phone short of memory or cores is turned away at once ([mayRun]), before
 * its user downloads a model it can't use. Any other phone is timed on the first full
 * window it works out ([record]): one that prepares song faster than [MIN_SPEED] times
 * real time passes, a slower one is told Karaoke needs a faster phone and its model is
 * deleted. The verdict is kept until the app is updated, since a new version may run the
 * model faster.
 */
object KaraokeDevice {
    enum class Verdict { Unknown, Capable, TooSlow }

    private val _verdict = MutableStateFlow(Verdict.Unknown)
    val verdict: StateFlow<Verdict> = _verdict.asStateFlow()

    /** Karaoke is out of reach here: too little memory or too few cores, or timed too slow. */
    private val _unsupported = MutableStateFlow(false)
    val unsupported: StateFlow<Boolean> = _unsupported.asStateFlow()

    /** True when benchmarked Studio 4-stem SCNet throughput was below 1.3x real-time. */
    private val _studioBelowRealtime = MutableStateFlow(false)
    val studioBelowRealtime: StateFlow<Boolean> = _studioBelowRealtime.asStateFlow()

    /** Whether this phone may try Karaoke at all; settles at [install], false until then. */
    @Volatile var mayRun = false
        private set

    private var prefs: SharedPreferences? = null
    @Volatile private var warmedUp = false
    @Volatile private var consecutiveSlow = 0

    fun install(context: Context) {
        val manager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }
        mayRun = manager != null &&
            !manager.isLowRamDevice &&
            memory.totalMem >= MIN_MEMORY_BYTES &&
            Runtime.getRuntime().availableProcessors() >= MIN_CORES &&
            Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        warmedUp = false
        consecutiveSlow = 0
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
        // Timed again when the app, the model, or the timing policy changes.
        val timedHere = stored.getInt(KEY_VERSION, -1) == BuildConfig.VERSION_CODE &&
            stored.getInt(KEY_POLICY_REV, 0) == POLICY_REV &&
            stored.getString(KEY_MODEL, null) == AutomixModels.STEMS.fileName
        _verdict.value = if (timedHere) {
            Verdict.entries.getOrNull(stored.getInt(KEY_VERDICT, 0)) ?: Verdict.Unknown
        } else {
            Verdict.Unknown
        }
        _studioBelowRealtime.value = timedHere && stored.getBoolean(KEY_STUDIO_BELOW_RT, false)
        _unsupported.value = !mayRun || _verdict.value == Verdict.TooSlow
        Log.i(TAG, "memory ${memory.totalMem / 1_000_000} MB, ${Runtime.getRuntime().availableProcessors()} cores " +
            "(${performanceCoreCount()} perf): may run $mayRun, verdict ${_verdict.value}")
    }

    /**
     * Benchmarks the Studio 4-stem SCNet warmup chunk against the 1.3x real-time floor.
     * Returns true if capable of Studio mode cleanly; false marks [studioBelowRealtime].
     */
    fun recordStudioBenchmark(audioSeconds: Double, millis: Long): Boolean {
        val computeSec = millis.coerceAtLeast(1L) / 1000.0
        val rtf = audioSeconds / computeSec
        val ok = rtf >= MIN_STUDIO_RTF
        _studioBelowRealtime.value = !ok
        prefs?.edit()
            ?.putBoolean(KEY_STUDIO_BELOW_RT, !ok)
            ?.putInt(KEY_VERSION, BuildConfig.VERSION_CODE)
            ?.putInt(KEY_POLICY_REV, POLICY_REV)
            ?.putString(KEY_MODEL, AutomixModels.STEMS.fileName)
            ?.apply()
        Log.i("VetroKaraoke", "studio_warmup audio=${"%.2f".format(audioSeconds)}s compute=${"%.2f".format(computeSec)}s rtf=${"%.2f".format(rtf)}x capable=$ok")
        return ok
    }

    /** Counts ARM big/prime performance cores by inspecting max cpufreq sysfs frequencies (2..4). */
    fun performanceCoreCount(): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val freqs = runCatching {
            java.io.File("/sys/devices/system/cpu").listFiles { f ->
                f.isDirectory && f.name.matches(Regex("cpu\\d+"))
            }?.mapNotNull { cpuDir ->
                java.io.File(cpuDir, "cpufreq/cpuinfo_max_freq")
                    .takeIf { it.canRead() }
                    ?.readText()
                    ?.trim()
                    ?.toLongOrNull()
            }.orEmpty()
        }.getOrDefault(emptyList())
        if (freqs.isEmpty()) return minOf(4, (cores / 2).coerceAtLeast(2))
        val maxFreq = freqs.maxOrNull() ?: return minOf(4, (cores / 2).coerceAtLeast(2))
        val perf = freqs.count { it >= (maxFreq * 75L) / 100L }
        return perf.coerceIn(2, 4)
    }

    /**
     * Times warm inference windows: skips the very first window (ONNX session creation and JIT
     * warmup), marks Capable as soon as a warm window hits [MIN_SPEED], and only marks TooSlow
     * after two consecutive warm windows fall behind.
     */
    fun record(audioSeconds: Double, millis: Long): Verdict {
        if (_verdict.value != Verdict.Unknown) return _verdict.value
        val speed = audioSeconds * 1000.0 / millis.coerceAtLeast(1)
        if (!warmedUp) {
            warmedUp = true
            Log.i(TAG, "warmup separated ${"%.1f".format(audioSeconds)} s in $millis ms (${"%.2f".format(speed)}x)")
            if (speed >= MIN_SPEED) {
                consecutiveSlow = 0
            } else {
                return Verdict.Unknown
            }
        }
        val verdict = when {
            speed >= MIN_SPEED -> {
                consecutiveSlow = 0
                Verdict.Capable
            }
            ++consecutiveSlow >= CONSECUTIVE_SLOW_TO_FAIL -> Verdict.TooSlow
            else -> {
                Log.i(TAG, "slow window $consecutiveSlow/$CONSECUTIVE_SLOW_TO_FAIL (${"%.2f".format(speed)}x), rechecking")
                return Verdict.Unknown
            }
        }
        Log.i(TAG, "separated ${"%.1f".format(audioSeconds)} s in $millis ms (${"%.2f".format(speed)}x): $verdict")
        _verdict.value = verdict
        _unsupported.value = verdict == Verdict.TooSlow
        prefs?.edit()
            ?.putInt(KEY_VERDICT, verdict.ordinal)
            ?.putInt(KEY_VERSION, BuildConfig.VERSION_CODE)
            ?.putInt(KEY_POLICY_REV, POLICY_REV)
            ?.putString(KEY_MODEL, AutomixModels.STEMS.fileName)
            ?.apply()
        return verdict
    }

    private const val TAG = "KaraokeDevice"
    private const val PREFS = "karaoke_device"
    private const val KEY_VERDICT = "verdict"
    private const val KEY_VERSION = "version"
    private const val KEY_POLICY_REV = "policy_rev"
    private const val KEY_MODEL = "model"
    private const val POLICY_REV = 7
    private const val KEY_STUDIO_BELOW_RT = "studio_below_rt"
    private const val CONSECUTIVE_SLOW_TO_FAIL = 5

    /** Usable RAM floor covering 4 GB / 6 GB / 8 GB Android devices after kernel carveouts. */
    private const val MIN_MEMORY_BYTES = 2_800_000_000L
    private const val MIN_CORES = 4
    const val MIN_STUDIO_RTF = 0.90

    /**
     * Background full-song stem conversion / streaming wait threshold.
     */
    private const val MIN_SPEED = 0.08
}
