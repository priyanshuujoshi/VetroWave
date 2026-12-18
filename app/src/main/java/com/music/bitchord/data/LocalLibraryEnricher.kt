package com.music.bitchord.data

import android.content.Context
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.lyrics.toLrc
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.download.MediaTagger
import java.io.File
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * Cleans up local library tracks by fetching missing synced `.lrc` sidecars
 * and caching missing cover artwork locally via iTunes metadata search.
 */
object LocalLibraryEnricher {
    private const val TAG = "VetroWaveEnricher"

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    suspend fun enrichAll(context: Context): Int = withContext(Dispatchers.IO) {
        if (!_running.compareAndSet(false, true)) return@withContext 0
        var updated = 0
        try {
            if (!LocalMediaRepository.hasStoragePermission(context)) return@withContext 0
            val tracks = LocalMediaRepository.getLocalMusic(context)
            val lrcDir = File(context.filesDir, "enriched-lrc").apply { mkdirs() }
            val sources = AppSettings.lyricsSources.value
            val order = AppSettings.lyricsSourceOrder.value
            for (song in tracks) {
                val safeKey = song.videoId.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(80)
                val lrcFile = File(lrcDir, "$safeKey.lrc")
                var touched = false
                if (!lrcFile.exists() && song.title.isNotBlank()) {
                    val result = runCatching {
                        LyricsRepository.lyrics(
                            videoId = song.videoId,
                            title = song.title,
                            artist = song.artist,
                            durationMs = song.durationMillis(),
                            album = song.albumName,
                            sources = sources,
                            order = order,
                        )
                    }.getOrNull()
                    val text = result?.lines?.toLrc().orEmpty()
                    if (text.isNotBlank()) {
                        runCatching { lrcFile.writeText(text) }
                        touched = true
                    }
                }
                if (song.thumbnailUrl.isNullOrBlank() && song.title.isNotBlank()) {
                    val artUrl = fetchItunesArtUrl(song.title, song.artist)
                    if (artUrl != null && MediaTagger.cacheArtwork(context, artUrl) != null) {
                        touched = true
                    }
                }
                if (touched) updated++
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Local library enrichment failed: ${e.message}")
        } finally {
            _running.value = false
        }
        updated
    }

    private fun fetchItunesArtUrl(title: String, artist: String): String? = runCatching {
        val term = URLEncoder.encode("$artist $title".trim(), "UTF-8")
        val req = Request.Builder()
            .url("https://itunes.apple.com/search?term=$term&entity=song&limit=1")
            .build()
        Http.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@runCatching null
            val body = res.body?.string().orEmpty()
            val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching null
            if (arr.length() == 0) return@runCatching null
            arr.getJSONObject(0)
                .optString("artworkUrl100")
                .takeIf { it.isNotBlank() }
                ?.replace("100x100bb", "600x600bb")
        }
    }.getOrNull()
}
