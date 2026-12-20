package com.music.bitchord.voice.assistant

import android.content.Context
import android.media.AudioManager
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.download.Downloads
import com.music.bitchord.playback.SleepTimer
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.QueueShuffle
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.playback.toggleShuffle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Thin Android adapter backing [AssistantPlayerBridge] without changing VetroWave's player core.
 */
class AndroidAssistantBridge(
    private val context: Context,
    private val controllerProvider: () -> Player?,
    private val currentSongProvider: () -> Song?,
    private val signedInProvider: () -> Boolean,
    private val playSongsFrom: (songs: List<Song>, index: Int, source: QueueSource) -> Unit,
    private val toggleLikeSong: (Song) -> Unit,
    private val openLyricsSheet: () -> Unit,
    private val onToggleShuffle: (() -> Unit)? = null,
    private val accountNameProvider: () -> String? = { null },
    private val isPlayingProvider: () -> Boolean = { false },
) : AssistantPlayerBridge {

    override suspend fun playSearch(query: String, kind: String): Result<String> {
        val prepared = resolvePlaySearch(query, kind).getOrElse { return Result.failure(it) }
        prepared.second.invoke()
        return Result.success(prepared.first)
    }

    override suspend fun resolvePlaySearch(query: String, kind: String): Result<Pair<String, suspend () -> Unit>> {
        if (kind == "playlist") {
            resolveUserOrPublicPlaylist(query)?.let { return Result.success(it) }
        }
        if (kind == "artist") {
            resolveArtistSongs(query)?.let { return Result.success(it) }
        }

        val filter = when (kind) {
            "album" -> SearchFilter.ALBUMS
            "playlist" -> SearchFilter.PLAYLISTS
            else -> SearchFilter.SONGS
        }
        val cleanQuery = query.trim().replace(Regex("[\"'`]+"), "")
        val rows = withContext(Dispatchers.IO) {
            val primary = YtMusicRepository.search(cleanQuery, filter).getOrNull().orEmpty()
            val hasDirectTrack = primary.any { it is SearchResult.TopTrack || it is SearchResult.Track }
            when {
                kind != "song" && primary.isNotEmpty() -> primary
                hasDirectTrack -> primary
                else -> {
                    val allRows = YtMusicRepository.search(cleanQuery, SearchFilter.ALL).getOrNull().orEmpty()
                    if (allRows.any { it is SearchResult.TopTrack || it is SearchResult.Track }) allRows
                    else YtMusicRepository.search(cleanQuery, SearchFilter.VIDEOS).getOrNull().orEmpty()
                        .ifEmpty { allRows.ifEmpty { primary } }
                }
            }
        }

        if (kind == "album" || kind == "playlist") {
            val browse = rows.filterIsInstance<SearchResult.Browse>().firstOrNull()?.item
            if (browse != null) {
                val page = withContext(Dispatchers.IO) {
                    YtMusicRepository.browseSongs(browse.browseId).getOrNull()
                }
                val tracks = page?.songs.orEmpty()
                if (tracks.isNotEmpty()) {
                    return Result.success(browse.title to {
                        withContext(Dispatchers.Main) {
                            playSongsFrom(tracks, 0, QueueSource(browse.title, PlaybackSourceType.BROWSE, browse.browseId))
                        }
                    })
                }
            }
        }

        val firstTrack = rows.firstNotNullOfOrNull { row ->
            when (row) {
                is SearchResult.TopTrack -> row.song
                is SearchResult.Track -> row.song
                is SearchResult.Browse -> null
            }
        }

        if (firstTrack != null) {
            val label = IntentResolver.conciseSongTitle(firstTrack.title)
            return Result.success(label to {
                withContext(Dispatchers.Main) {
                    playSongsFrom(
                        listOf(firstTrack),
                        0,
                        QueueSource("Vio Voice", PlaybackSourceType.SEARCH),
                    )
                }
            })
        }

        val browse = rows.filterIsInstance<SearchResult.Browse>().firstOrNull()?.item
            ?: return Result.failure(IllegalStateException("Couldn't find $query"))
        val page = withContext(Dispatchers.IO) {
            YtMusicRepository.browseSongs(browse.browseId).getOrNull()
        }
        val tracks = page?.songs.orEmpty()
        if (tracks.isEmpty()) return Result.failure(IllegalStateException("No tracks inside ${browse.title}"))
        return Result.success(browse.title to {
            withContext(Dispatchers.Main) {
                playSongsFrom(tracks, 0, QueueSource(browse.title, PlaybackSourceType.BROWSE, browse.browseId))
            }
        })
    }

    private suspend fun resolveUserOrPublicPlaylist(query: String): Pair<String, suspend () -> Unit>? {
        val normQuery = query.trim().lowercase().replace("-", " ")
        val offlineMatch = OfflinePlaylists.playlists.value.firstOrNull { pl ->
            val t = pl.title.trim().lowercase().replace("-", " ")
            t == normQuery || t.contains(normQuery) || normQuery.contains(t)
        }
        if (offlineMatch != null && offlineMatch.songs.isNotEmpty()) {
            return offlineMatch.title to {
                withContext(Dispatchers.Main) {
                    playSongsFrom(
                        offlineMatch.songs,
                        0,
                        QueueSource(offlineMatch.title, PlaybackSourceType.BROWSE, offlineMatch.id),
                    )
                }
            }
        }

        if (signedInProvider()) {
            val ytPlaylists = withContext(Dispatchers.IO) {
                YtMusicRepository.userPlaylists().getOrNull().orEmpty()
            }
            val matched = ytPlaylists.firstOrNull { pl ->
                pl.title.trim().lowercase().replace("-", " ") == normQuery
            } ?: ytPlaylists.firstOrNull { pl ->
                val t = pl.title.trim().lowercase().replace("-", " ")
                t.contains(normQuery) || normQuery.contains(t)
            }
            if (matched != null) {
                val tracks = withContext(Dispatchers.IO) {
                    YtMusicRepository.browseSongs(matched.browseId).getOrNull()?.songs?.takeIf { it.isNotEmpty() }
                        ?: YtMusicRepository.browseSongs(matched.playlistId).getOrNull()?.songs.orEmpty()
                }
                if (tracks.isNotEmpty()) {
                    return matched.title to {
                        withContext(Dispatchers.Main) {
                            playSongsFrom(tracks, 0, QueueSource(matched.title, PlaybackSourceType.BROWSE, matched.browseId))
                        }
                    }
                }
            }
        }
        return null
    }

    private suspend fun resolveArtistSongs(query: String): Pair<String, suspend () -> Unit>? = withContext(Dispatchers.IO) {
        val artistRows = YtMusicRepository.search(query, SearchFilter.ARTISTS).getOrNull().orEmpty()
        val artistItem = artistRows.filterIsInstance<SearchResult.Browse>().firstOrNull()?.item
        if (artistItem != null) {
            val page = YtMusicRepository.artistLanding(artistItem.browseId).getOrNull()
            val songs = page?.songs.orEmpty()
            if (songs.isNotEmpty()) {
                val artistLabel = page?.name?.takeIf { it.isNotBlank() } ?: artistItem.title
                return@withContext artistLabel to {
                    withContext(Dispatchers.Main) {
                        playSongsFrom(songs, 0, QueueSource(artistLabel, PlaybackSourceType.BROWSE, artistItem.browseId))
                    }
                }
            }
        }
        val songRows = YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull().orEmpty()
        val artistSongs = songRows.mapNotNull { row ->
            when (row) {
                is SearchResult.TopTrack -> row.song
                is SearchResult.Track -> row.song
                is SearchResult.Browse -> null
            }
        }.filter { it.artist.contains(query, ignoreCase = true) || it.title.contains(query, ignoreCase = true) }
            .ifEmpty {
                songRows.mapNotNull { row -> (row as? SearchResult.TopTrack)?.song ?: (row as? SearchResult.Track)?.song }
            }
        if (artistSongs.isEmpty()) return@withContext null
        val displayArtist = artistSongs.first().artist.ifBlank { query }
        displayArtist to {
            withContext(Dispatchers.Main) {
                playSongsFrom(artistSongs.take(25), 0, QueueSource(displayArtist, PlaybackSourceType.SEARCH))
            }
        }
    }

    override suspend fun resolveLikedSongs(): Result<Pair<String, suspend () -> Unit>> {
        val ytLiked = if (signedInProvider()) {
            withContext(Dispatchers.IO) {
                YtMusicRepository.browseSongs("VLLM").getOrNull()?.songs
                    ?: YtMusicRepository.browseSongs("LM").getOrNull()?.songs
            }.orEmpty()
        } else emptyList()
        val offlineLiked = OfflinePlaylists.playlists.value.firstOrNull { it.isLiked }?.songs.orEmpty()
        val merged = (ytLiked + offlineLiked).distinctBy { it.videoId.ifBlank { it.localUri ?: it.title } }
        if (merged.isEmpty()) {
            return Result.failure(IllegalStateException("Your Liked Songs list is empty"))
        }
        val label = "your liked songs"
        return Result.success(label to {
            withContext(Dispatchers.Main) {
                playSongsFrom(merged, 0, QueueSource("Liked songs", PlaybackSourceType.BROWSE, "VLLM"))
            }
        })
    }

    override suspend fun pause(): Boolean = withContext(Dispatchers.Main) {
        val c = controllerProvider() ?: return@withContext false
        c.pause()
        true
    }

    override suspend fun resume(): Boolean = withContext(Dispatchers.Main) {
        val c = controllerProvider() ?: return@withContext false
        c.play()
        true
    }

    override suspend fun nextTrack(): Boolean = withContext(Dispatchers.Main) {
        val c = controllerProvider() ?: return@withContext false
        c.seekToNextMediaItem()
        true
    }

    override suspend fun previousTrack(): Boolean = withContext(Dispatchers.Main) {
        val c = controllerProvider() ?: return@withContext false
        c.seekToPrevious()
        true
    }

    override suspend fun seekBySeconds(deltaSeconds: Int): Boolean = withContext(Dispatchers.Main) {
        val c = controllerProvider() ?: return@withContext false
        val target = (c.currentPosition + deltaSeconds * 1000L).coerceAtLeast(0L)
        c.seekTo(if (c.duration > 0L) target.coerceAtMost(c.duration) else target)
        true
    }

    override suspend fun toggleLikeCurrent(): Result<String> = withContext(Dispatchers.Main) {
        val s = currentSongProvider() ?: return@withContext Result.failure(IllegalStateException("No song playing"))
        toggleLikeSong(s)
        Result.success("Updated like for ${s.title}")
    }

    override suspend fun setShuffle(enable: Boolean?): Result<String> = withContext(Dispatchers.Main) {
        val c = controllerProvider() ?: return@withContext Result.failure(IllegalStateException("Player unavailable"))
        val current = QueueShuffle.enabled.value
        val target = enable ?: !current
        if (target != current) {
            if (onToggleShuffle != null) onToggleShuffle.invoke() else (c as? MediaController)?.toggleShuffle()
        }
        Result.success(if (target) "Shuffle on" else "Shuffle off")
    }

    override suspend fun setVolumePercent(percent: Int): Result<String> {
        val mgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result.failure(IllegalStateException("AudioManager unavailable"))
        val max = mgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clamped = percent.coerceIn(0, 100)
        val targetIndex = ((clamped / 100f) * max).toInt().coerceIn(0, max)
        mgr.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, AudioManager.FLAG_SHOW_UI)
        return Result.success("Volume $clamped%")
    }

    override suspend fun toggleKaraoke(enable: Boolean?): Result<String> {
        if (!AppSettings.karaokeFeature.value) {
            return Result.failure(IllegalStateException("Enable Karaoke in Settings first"))
        }
        val target = enable ?: !AppSettings.karaokeEnabled.value
        AppSettings.karaokeEnabled.value = target
        return Result.success(if (target) "Karaoke enabled" else "Karaoke disabled")
    }

    override suspend fun setSleepTimerMinutes(minutes: Int): Result<String> {
        val clamped = minutes.coerceIn(1, SleepTimer.MAX_MINUTES)
        SleepTimer.start(clamped)
        return Result.success("Sleep timer set for $clamped minutes")
    }

    override suspend fun setSleepTimerAfterTrack(): Result<String> {
        SleepTimer.startAfterTrack()
        return Result.success("Playback will stop after this song")
    }

    override suspend fun cancelSleepTimer(): Result<String> {
        SleepTimer.cancel()
        return Result.success("Sleep timer cancelled")
    }

    override suspend fun addCurrentToPlaylist(playlistName: String): Result<String> {
        val song = currentSongProvider() ?: return Result.failure(IllegalStateException("No song playing right now"))
        val norm = playlistName.trim().lowercase()
        val offlineMatch = OfflinePlaylists.playlists.value.firstOrNull { pl ->
            !pl.isLiked && (pl.title.trim().lowercase() == norm || pl.title.trim().lowercase().contains(norm))
        }
        if (offlineMatch != null) {
            OfflinePlaylists.add(listOf(offlineMatch.id), listOf(song))
            return Result.success("Added ${song.title} to ${offlineMatch.title}")
        }
        if (signedInProvider()) {
            val ytPlaylists = withContext(Dispatchers.IO) {
                YtMusicRepository.userPlaylists().getOrNull().orEmpty()
            }
            val matched = ytPlaylists.firstOrNull { it.title.trim().equals(playlistName.trim(), ignoreCase = true) }
                ?: ytPlaylists.firstOrNull { it.title.trim().lowercase().contains(norm) }
            if (matched != null) {
                val res = withContext(Dispatchers.IO) {
                    YtMusicRepository.addToPlaylist(matched.playlistId, listOf(song.videoId))
                }
                if (res.isSuccess) return Result.success("Added ${song.title} to ${matched.title}")
                return Result.failure(IllegalStateException("Couldn't add to ${matched.title}"))
            }
        }
        return Result.failure(IllegalStateException("Couldn't find playlist $playlistName"))
    }

    override suspend fun setRepeatMode(mode: String): Result<String> = withContext(Dispatchers.Main) {
        val c = controllerProvider() ?: return@withContext Result.failure(IllegalStateException("Player unavailable"))
        val (target, label) = when (mode.lowercase()) {
            "one" -> Player.REPEAT_MODE_ONE to "Repeating this song"
            "all" -> Player.REPEAT_MODE_ALL to "Repeat all on"
            else -> Player.REPEAT_MODE_OFF to "Repeat off"
        }
        AppSettings.setRepeatMode(target)
        c.repeatMode = target
        Result.success(label)
    }

    override suspend fun downloadCurrent(): Result<String> {
        val song = currentSongProvider() ?: return Result.failure(IllegalStateException("No song playing right now"))
        Downloads.enqueue(context, song)
        return Result.success("Downloading ${song.title}")
    }

    override suspend fun openLyrics(): Boolean = withContext(Dispatchers.Main) {
        if (currentSongProvider() == null) return@withContext false
        openLyricsSheet()
        true
    }

    override fun isPlaying(): Boolean = isPlayingProvider()

    override fun currentTrackSummary(): String? = currentSongProvider()?.let { "${it.title} by ${it.artist}" }

    override fun listenerName(): String? =
        com.music.bitchord.data.listentogether.ListenTogether.nickname().trim().takeIf { it.isNotBlank() }
            ?: accountNameProvider()?.trim()?.takeIf { it.isNotBlank() }
}
