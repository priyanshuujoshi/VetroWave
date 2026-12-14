package me.kasvith.ytms.android.offline

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
)

enum class DownloadStatus {
  Downloading,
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
  val error: String? = null,
)

object DownloadRepository {
  private const val DIR_NAME = "downloads"
  private const val INDEX_FILE = "index.json"

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
  private val _entries = MutableStateFlow<Map<String, DownloadEntry>>(emptyMap())
  val entries: StateFlow<Map<String, DownloadEntry>> = _entries.asStateFlow()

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
          if (target.exists() && target.length() > 0L) {
            map[rec.track.videoId] =
              DownloadEntry(
                track = rec.track,
                status = DownloadStatus.Completed,
                progress = 1f,
                filePath = target.absolutePath,
                codecLabel = rec.codecLabel,
                fileSizeBytes = target.length(),
                downloadedAtMs = rec.downloadedAtMs,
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
        .filter { it.status == DownloadStatus.Completed && it.filePath != null }
        .sortedByDescending { it.downloadedAtMs }
        .map {
          DownloadedTrackRecord(
            track = it.track,
            fileName = File(it.filePath!!).name,
            codecLabel = it.codecLabel,
            fileSizeBytes = it.fileSizeBytes,
            downloadedAtMs = it.downloadedAtMs,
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

    _entries.update {
      it +
        (track.videoId to
          DownloadEntry(
            track = track,
            status = DownloadStatus.Downloading,
            progress = 0f,
          ))
    }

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

        downloadUrlToFile(stream.url, stream.userAgent, stream.contentLength, partFile) { pct ->
          _entries.update { curr ->
            val old = curr[track.videoId] ?: return@update curr
            curr + (track.videoId to old.copy(progress = pct))
          }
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
          )
        _entries.update { it + (track.videoId to completed) }
        persistIndex(appCtx)
      } catch (t: Throwable) {
        _entries.update {
          it +
            (track.videoId to
              DownloadEntry(
                track = track,
                status = DownloadStatus.Failed,
                error = t.message ?: "Download failed",
              ))
        }
      }
    }
  }

  suspend fun removeDownload(context: Context, videoId: String) {
    val appCtx = context.applicationContext
    withContext(Dispatchers.IO) {
      ensureLoaded(appCtx)
      val existing = _entries.value[videoId]
      existing?.filePath?.let { runCatching { File(it).delete() } }
      _entries.update { it - videoId }
      persistIndex(appCtx)
    }
  }

  private fun downloadUrlToFile(
    rawUrl: String,
    userAgent: String,
    expectedLength: Long?,
    dest: File,
    onProgress: (Float) -> Unit,
  ) {
    val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
      connectTimeout = 15_000
      readTimeout = 25_000
      if (userAgent.isNotBlank()) setRequestProperty("User-Agent", userAgent)
    }
    try {
      conn.connect()
      if (conn.responseCode !in 200..299) {
        throw IllegalStateException("Download HTTP ${conn.responseCode}")
      }
      val total = conn.contentLengthLong.takeIf { it > 0L } ?: expectedLength ?: 0L
      val buf = ByteArray(16 * 1024)
      var written = 0L
      conn.inputStream.use { input ->
        FileOutputStream(dest).use { output ->
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            output.write(buf, 0, read)
            written += read
            if (total > 0L) {
              onProgress((written.toFloat() / total.toFloat()).coerceIn(0f, 1f))
            }
          }
        }
      }
    } finally {
      conn.disconnect()
    }
  }
}
