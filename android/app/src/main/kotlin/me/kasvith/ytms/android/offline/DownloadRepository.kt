package me.kasvith.ytms.android.offline

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import me.kasvith.ytms.android.bridge.NativeCore
import me.kasvith.ytms.android.model.Track

@Serializable
data class DownloadedTrackRecord(
  val track: Track,
  val fileName: String,
  val codecLabel: String,
  val fileSizeBytes: Long,
  val downloadedAtMs: Long,
  val status: String = "completed",
  val progress: Float = 1f,
  val preferOpus: Boolean = true,
)

enum class DownloadStatus {
  Downloading,
  Paused,
  Completed,
  Failed,
}

data class DownloadEntry(
  val track: Track,
  val status: DownloadStatus,
  val progress: Float = 0f,
  val filePath: String? = null,
  val codecLabel: String = "Opus",
  val fileSizeBytes: Long = 0L,
  val downloadedAtMs: Long = 0L,
  val preferOpus: Boolean = true,
  val error: String? = null,
)

object DownloadRepository {
  private const val DIR_NAME = "downloads"
  private const val INDEX_FILE = "index.json"

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
  private val _entries = MutableStateFlow<Map<String, DownloadEntry>>(emptyMap())
  val entries: StateFlow<Map<String, DownloadEntry>> = _entries.asStateFlow()

  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val pausedIds = ConcurrentHashMap.newKeySet<String>()
  private val canceledIds = ConcurrentHashMap.newKeySet<String>()

  @Volatile private var loaded = false

  private fun downloadsDir(context: Context): File =
    File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

  private fun indexFile(context: Context): File = File(downloadsDir(context), INDEX_FILE)

  fun ensureLoaded(context: Context) {
    if (loaded) return
    synchronized(this) {
      if (loaded) return
      val dir = downloadsDir(context)
      val file = indexFile(context)
      val map = linkedMapOf<String, DownloadEntry>()
      if (file.exists()) {
        val records =
          runCatching {
            json.decodeFromString(ListSerializer(DownloadedTrackRecord.serializer()), file.readText())
          }.getOrDefault(emptyList())
        records.forEach { rec ->
          val target = File(dir, rec.fileName)
          if (rec.status == "paused") {
            map[rec.track.videoId] =
              DownloadEntry(
                track = rec.track,
                status = DownloadStatus.Paused,
                progress = rec.progress.coerceIn(0f, 0.99f),
                filePath = if (target.exists()) target.absolutePath else null,
                codecLabel = rec.codecLabel,
                fileSizeBytes = rec.fileSizeBytes,
                downloadedAtMs = rec.downloadedAtMs,
                preferOpus = rec.preferOpus,
              )
          } else if (target.exists() && target.length() > 0L) {
            map[rec.track.videoId] =
              DownloadEntry(
                track = rec.track,
                status = DownloadStatus.Completed,
                progress = 1f,
                filePath = target.absolutePath,
                codecLabel = rec.codecLabel,
                fileSizeBytes = target.length(),
                downloadedAtMs = rec.downloadedAtMs,
                preferOpus = rec.preferOpus,
              )
          }
        }
      }
      _entries.value = map
      loaded = true
    }
  }

  private fun persistIndex(context: Context) {
    val records =
      _entries.value.values
        .filter { (it.status == DownloadStatus.Completed || it.status == DownloadStatus.Paused) && it.filePath != null }
        .sortedByDescending { it.downloadedAtMs }
        .map {
          DownloadedTrackRecord(
            track = it.track,
            fileName = File(it.filePath!!).name,
            codecLabel = it.codecLabel,
            fileSizeBytes = it.fileSizeBytes,
            downloadedAtMs = it.downloadedAtMs,
            status = if (it.status == DownloadStatus.Paused) "paused" else "completed",
            progress = if (it.status == DownloadStatus.Paused) it.progress else 1f,
            preferOpus = it.preferOpus,
          )
        }
    indexFile(context).writeText(json.encodeToString(ListSerializer(DownloadedTrackRecord.serializer()), records))
  }

  fun localFileFor(context: Context, videoId: String): Pair<File, DownloadEntry>? {
    ensureLoaded(context)
    val entry = _entries.value[videoId] ?: return null
    if (entry.status != DownloadStatus.Completed) return null
    val path = entry.filePath ?: return null
    val file = File(path)
    return if (file.exists() && file.length() > 0L) file to entry else null
  }

  fun startDownload(context: Context, track: Track, preferOpus: Boolean) {
    val appCtx = context.applicationContext
    ensureLoaded(appCtx)
    val existing = _entries.value[track.videoId]
    if (existing?.status == DownloadStatus.Downloading) return

    pausedIds.remove(track.videoId)
    canceledIds.remove(track.videoId)
    activeJobs.remove(track.videoId)?.cancel()

    val resumeProgress = if (existing?.status == DownloadStatus.Paused) existing.progress else 0f
    _entries.update {
      it +
        (track.videoId to
          DownloadEntry(
            track = track,
            status = DownloadStatus.Downloading,
            progress = resumeProgress,
            filePath = existing?.filePath,
            codecLabel = existing?.codecLabel ?: if (preferOpus) "Opus" else "AAC",
            fileSizeBytes = existing?.fileSizeBytes ?: 0L,
            downloadedAtMs = existing?.downloadedAtMs ?: System.currentTimeMillis(),
            preferOpus = preferOpus,
          ))
    }

    val job =
      scope.launch {
        try {
          NativeCore.ensureInitialized(appCtx)
          val stream = NativeCore.getStream(track.videoId, preferOpus = preferOpus).getOrThrow()
          if (stream.isHls || stream.isLive) {
            error("Live or HLS-only streams cannot be downloaded offline directly.")
          }
          val ext =
            when {
              stream.mimeType.contains("webm", ignoreCase = true) || stream.codecLabel.equals("Opus", true) -> "webm"
              else -> "m4a"
            }
          val dir = downloadsDir(appCtx)
          val partFile = File(dir, "${track.videoId}.$ext.part")
          val finalFile = File(dir, "${track.videoId}.$ext")

          _entries.update { curr ->
            val old = curr[track.videoId] ?: return@update curr
            curr +
              (track.videoId to
                old.copy(
                  filePath = partFile.absolutePath,
                  codecLabel = stream.codecLabel,
                  fileSizeBytes = stream.contentLength ?: old.fileSizeBytes,
                ))
          }

          downloadUrlToFile(
            rawUrl = stream.url,
            userAgent = stream.userAgent,
            expectedLength = stream.contentLength,
            dest = partFile,
            shouldStop = { !coroutineContext.let { ctx -> kotlinx.coroutines.Job().let { false } } && (pausedIds.contains(track.videoId) || canceledIds.contains(track.videoId)) },
            onProgress = { pct, totalLen ->
              ensureActive()
              _entries.update { curr ->
                val old = curr[track.videoId] ?: return@update curr
                if (old.status != DownloadStatus.Downloading) return@update curr
                curr +
                  (track.videoId to
                    old.copy(
                      progress = pct,
                      fileSizeBytes = if (totalLen > 0L) totalLen else old.fileSizeBytes,
                    ))
              }
            },
          )

          if (pausedIds.contains(track.videoId)) {
            markPaused(appCtx, track.videoId)
            return@launch
          }
          if (canceledIds.contains(track.videoId)) {
            cleanupPartFiles(appCtx, track.videoId)
            return@launch
          }

          if (finalFile.exists()) finalFile.delete()
          if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
          }

          val completed =
            DownloadEntry(
              track = track,
              status = DownloadStatus.Completed,
              progress = 1f,
              filePath = finalFile.absolutePath,
              codecLabel = stream.codecLabel,
              fileSizeBytes = finalFile.length(),
              downloadedAtMs = System.currentTimeMillis(),
              preferOpus = preferOpus,
            )
          _entries.update { it + (track.videoId to completed) }
          persistIndex(appCtx)
        } catch (_: CancellationException) {
          if (pausedIds.contains(track.videoId)) {
            markPaused(appCtx, track.videoId)
          } else if (canceledIds.contains(track.videoId)) {
            cleanupPartFiles(appCtx, track.videoId)
          }
        } catch (t: Throwable) {
          if (pausedIds.contains(track.videoId)) {
            markPaused(appCtx, track.videoId)
          } else if (canceledIds.contains(track.videoId)) {
            cleanupPartFiles(appCtx, track.videoId)
          } else {
            _entries.update {
              it +
                (track.videoId to
                  DownloadEntry(
                    track = track,
                    status = DownloadStatus.Failed,
                    progress = _entries.value[track.videoId]?.progress ?: 0f,
                    preferOpus = preferOpus,
                    error = t.message ?: "Download failed",
                  ))
            }
          }
        } finally {
          activeJobs.remove(track.videoId)
        }
      }
    activeJobs[track.videoId] = job
  }

  fun pauseDownload(context: Context, videoId: String) {
    val appCtx = context.applicationContext
    ensureLoaded(appCtx)
    if (_entries.value[videoId]?.status != DownloadStatus.Downloading) return
    pausedIds.add(videoId)
    canceledIds.remove(videoId)
    activeJobs[videoId]?.cancel()
    markPaused(appCtx, videoId)
  }

  fun resumeDownload(context: Context, videoId: String) {
    val appCtx = context.applicationContext
    ensureLoaded(appCtx)
    val entry = _entries.value[videoId] ?: return
    if (entry.status != DownloadStatus.Paused && entry.status != DownloadStatus.Failed) return
    startDownload(appCtx, entry.track, entry.preferOpus)
  }

  fun cancelDownload(context: Context, videoId: String) {
    val appCtx = context.applicationContext
    ensureLoaded(appCtx)
    pausedIds.remove(videoId)
    canceledIds.add(videoId)
    activeJobs.remove(videoId)?.cancel()
    scope.launch {
      cleanupPartFiles(appCtx, videoId)
      persistIndex(appCtx)
    }
  }

  private fun markPaused(appCtx: Context, videoId: String) {
    _entries.update { curr ->
      val old = curr[videoId] ?: return@update curr
      curr + (videoId to old.copy(status = DownloadStatus.Paused, error = null))
    }
    runCatching { persistIndex(appCtx) }
  }

  private fun cleanupPartFiles(appCtx: Context, videoId: String) {
    val dir = downloadsDir(appCtx)
    listOf("webm", "m4a").forEach { ext ->
      runCatching { File(dir, "$videoId.$ext.part").delete() }
    }
    val existing = _entries.value[videoId]
    if (existing?.status != DownloadStatus.Completed) {
      existing?.filePath?.let { runCatching { File(it).delete() } }
      _entries.update { it - videoId }
    }
  }

  suspend fun removeDownload(context: Context, videoId: String) {
    val appCtx = context.applicationContext
    pausedIds.remove(videoId)
    canceledIds.add(videoId)
    activeJobs.remove(videoId)?.cancel()
    withContext(Dispatchers.IO) {
      ensureLoaded(appCtx)
      val existing = _entries.value[videoId]
      existing?.filePath?.let { runCatching { File(it).delete() } }
      cleanupPartFiles(appCtx, videoId)
      _entries.update { it - videoId }
      persistIndex(appCtx)
    }
  }

  private fun downloadUrlToFile(
    rawUrl: String,
    userAgent: String,
    expectedLength: Long?,
    dest: File,
    shouldStop: () -> Boolean,
    onProgress: (Float, Long) -> Unit,
  ) {
    val existingBytes = if (dest.exists() && dest.length() > 0L) dest.length() else 0L
    val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
      connectTimeout = 15_000
      readTimeout = 25_000
      if (userAgent.isNotBlank()) setRequestProperty("User-Agent", userAgent)
      if (existingBytes > 0L) {
        setRequestProperty("Range", "bytes=$existingBytes-")
      }
    }
    try {
      conn.connect()
      val code = conn.responseCode
      if (code !in 200..299 && code != 206) {
        throw IllegalStateException("Download HTTP $code")
      }
      val appendMode = code == 206 && existingBytes > 0L
      val baseWritten = if (appendMode) existingBytes else 0L
      val remainingLen = conn.contentLengthLong.takeIf { it > 0L }
      val total =
        when {
          appendMode && remainingLen != null -> baseWritten + remainingLen
          !appendMode && remainingLen != null -> remainingLen
          else -> expectedLength ?: 0L
        }
      val buf = ByteArray(16 * 1024)
      var written = baseWritten
      conn.inputStream.use { input ->
        FileOutputStream(dest, appendMode).use { output ->
          while (true) {
            if (shouldStop()) {
              throw CancellationException("Download paused or canceled")
            }
            val read = input.read(buf)
            if (read <= 0) break
            output.write(buf, 0, read)
            written += read
            if (total > 0L) {
              onProgress((written.toFloat() / total.toFloat()).coerceIn(0f, 1f), total)
            }
          }
        }
      }
    } finally {
      conn.disconnect()
    }
  }
}
