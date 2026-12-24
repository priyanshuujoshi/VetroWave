package com.music.bitchord.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.music.bitchord.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class CrashLogEntry(
    val id: String,
    val timestampMs: Long,
    val kind: String,
    val title: String,
    val threadName: String = "",
    val appVersion: String = "",
    val deviceInfo: String = "",
    val batteryInfo: String = "",
    val trace: String = "",
)

/**
 * Persistent on-device crash recorder capturing:
 * 1) Every uncaught JVM/Kotlin exception via [Thread.setDefaultUncaughtExceptionHandler] (before forwarding to OS).
 * 2) Historical native crashes (`SIGSEGV`/`SIGABRT`), JVM crashes, and ANRs on Android 11+ via
 *    [ActivityManager.getHistoricalProcessExitReasons].
 */
object CrashLogStore {
    private const val DIR_NAME = "crash_logs"
    private const val FILE_NAME = "crashes_v1.json"
    private const val MAX_ENTRIES = 25
    private const val MAX_TRACE_CHARS = 6_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var appCtx: Context? = null
    @Volatile
    private var installed = false

    private val _entries = MutableStateFlow<List<CrashLogEntry>>(emptyList())
    val entries: StateFlow<List<CrashLogEntry>> = _entries.asStateFlow()

    fun install(context: Context) {
        val app = context.applicationContext
        appCtx = app
        if (installed) return
        installed = true
        loadPersisted(app)

        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { recordUncaught(app, thread, throwable) }
            prevHandler?.uncaughtException(thread, throwable)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scope.launch { importHistoricalSystemExits(app) }
        }
    }

    private fun storeFile(context: Context): File =
        File(File(context.filesDir, DIR_NAME).apply { mkdirs() }, FILE_NAME)

    private fun loadPersisted(context: Context) {
        synchronized(lock) {
            val f = storeFile(context)
            if (!f.isFile) return
            val loaded = runCatching {
                json.decodeFromString<List<CrashLogEntry>>(f.readText(Charsets.UTF_8))
            }.getOrDefault(emptyList())
            _entries.value = loaded.sortedByDescending { it.timestampMs }.take(MAX_ENTRIES)
        }
    }

    private fun saveLocked(context: Context, list: List<CrashLogEntry>) {
        val trimmed = list.distinctBy { it.id }.sortedByDescending { it.timestampMs }.take(MAX_ENTRIES)
        _entries.value = trimmed
        val f = storeFile(context)
        val tmp = File(f.parentFile, "$FILE_NAME.tmp")
        runCatching {
            tmp.writeText(json.encodeToString(trimmed), Charsets.UTF_8)
            if (f.exists()) f.delete()
            tmp.renameTo(f)
        }
    }

    private fun snapshotBatteryState(context: Context): String = runCatching {
        val st = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = st?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = st?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
        val plugged = st?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val saver = pm?.isPowerSaveMode == true
        "battery=${if (pct >= 0) "$pct%" else "unknown"} charging=$charging powerSaver=$saver"
    }.getOrDefault("battery=unknown")

    private fun recordUncaught(context: Context, thread: Thread, throwable: Throwable) {
        val now = System.currentTimeMillis()
        val stack = throwable.stackTraceToString().take(MAX_TRACE_CHARS)
        val msg = throwable.message?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
        val entry = CrashLogEntry(
            id = "jvm_${now}_${thread.id}",
            timestampMs = now,
            kind = "UNCAUGHT_EXCEPTION",
            title = "${throwable::class.java.simpleName}$msg",
            threadName = thread.name,
            appVersion = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            batteryInfo = snapshotBatteryState(context),
            trace = stack,
        )
        synchronized(lock) {
            saveLocked(context, listOf(entry) + _entries.value)
        }
    }

    private fun importHistoricalSystemExits(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val reasons = runCatching { am.getHistoricalProcessExitReasons(context.packageName, 0, 15) }.getOrNull() ?: return
        val existingIds = _entries.value.mapTo(HashSet()) { it.id }
        val imported = ArrayList<CrashLogEntry>()
        for (info in reasons) {
            val kind = when (info.reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
                ApplicationExitInfo.REASON_CRASH -> "SYSTEM_CRASH"
                ApplicationExitInfo.REASON_ANR -> "ANR"
                else -> continue
            }
            val id = "exit_${info.timestamp}_${info.pid}_${info.reason}"
            if (id in existingIds) continue
            val desc = info.description.orEmpty().trim()
            val traceText = runCatching {
                info.traceInputStream?.bufferedReader(Charsets.UTF_8)?.use { r ->
                    val buf = CharArray(MAX_TRACE_CHARS)
                    val n = r.read(buf)
                    if (n > 0) String(buf, 0, n) else ""
                }.orEmpty()
            }.getOrDefault("")
            val combinedTrace = buildString {
                if (desc.isNotBlank()) appendLine(desc)
                if (traceText.isNotBlank()) append(traceText)
            }.trim().take(MAX_TRACE_CHARS)
            imported += CrashLogEntry(
                id = id,
                timestampMs = info.timestamp,
                kind = kind,
                title = desc.lineSequence().firstOrNull()?.take(140)?.ifBlank { kind } ?: kind,
                threadName = info.processName.orEmpty(),
                appVersion = "system-exit (${BuildConfig.VERSION_NAME})",
                deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                batteryInfo = "status=${info.status} importance=${info.importance}",
                trace = combinedTrace.ifBlank { "No tombstone trace recorded by OS." },
            )
        }
        if (imported.isNotEmpty()) {
            synchronized(lock) {
                saveLocked(context, imported + _entries.value)
            }
        }
    }

    fun clear() {
        val ctx = appCtx ?: return
        synchronized(lock) {
            _entries.value = emptyList()
            runCatching { storeFile(ctx).delete() }
        }
    }

    fun formatEntry(entry: CrashLogEntry): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return buildString {
            appendLine("[${fmt.format(Date(entry.timestampMs))}] ${entry.kind}: ${entry.title}")
            if (entry.appVersion.isNotBlank()) appendLine("App: ${entry.appVersion}")
            if (entry.deviceInfo.isNotBlank()) appendLine("Device: ${entry.deviceInfo}")
            if (entry.batteryInfo.isNotBlank()) appendLine("State: ${entry.batteryInfo}")
            if (entry.threadName.isNotBlank()) appendLine("Thread: ${entry.threadName}")
            if (entry.trace.isNotBlank()) {
                appendLine("--- Trace ---")
                appendLine(entry.trace.trim())
            }
        }.trim()
    }

    fun formatAllForExport(): String {
        val list = _entries.value
        if (list.isEmpty()) return "No crash logs recorded."
        return buildString {
            appendLine("=== VetroWave Crash Logs (${list.size}) ===")
            appendLine()
            list.forEachIndexed { idx, entry ->
                appendLine("--- Crash #${idx + 1} ---")
                appendLine(formatEntry(entry))
                appendLine()
            }
        }.trim()
    }
}
