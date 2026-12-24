package com.music.bitchord.voice.assistant

import android.content.Context
import android.media.AudioManager
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.download.Downloads
import com.music.bitchord.playback.QueueShuffle
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.playback.SleepTimer
import com.music.bitchord.playback.toggleShuffle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Thin Android adapter backing [AssistantPlayerBridge] with:
 * - <50ms Local Cache First fuzzy search across downloads, local files, & offline playlists
 * - Speculative Pre-Fetch consumption (<200ms playback when pre-resolved during speech)
 * - Fast-path single-search remote resolution scored via [FuzzySongMatcher]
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
    private val addToQueueSong: ((Song) -> Unit)? = null,
    private val playNextSong: ((Song) -> Unit)? = null,
    private val onStartRadioForSong: ((Song) -> Unit)? = null,
    private val onToggleVideoVersion: (suspend (Song, enableVideo: Boolean) -> Unit)? = null,
    private val extraLibrarySongsProvider: () -> List<Song> = { emptyList() },
) : AssistantPlayerBridge {

    @Volatile
    private var cachedLocalPool: List<Song> = emptyList()
    @Volatile
    private var localPoolLoadedAtMs: Long = 0L
    @Volatile
    private var cachedBiasingStrings: List<String> = emptyList()
    @Volatile
    private var biasingCachedAtMs: Long = 0L

    override fun getBiasingStrings(maxCount: Int): List<String> {
        val now = System.currentTimeMillis()
        if (cachedBiasingStrings.isNotEmpty() && now - biasingCachedAtMs < 45_000L) {
            return cachedBiasingStrings.take(maxCount)
        }
        val collected = LinkedHashSet<String>()
        // Current song & queue context first
        currentSongProvider()?.let { cur ->
            if (cur.title.isNotBlank()) collected += IntentResolver.conciseSongTitle(cur.title)
            if (cur.artist.isNotBlank()) collected += cur.artist
        }
        // Only inspect MediaController on Main thread (Player/MediaController throws on background threads)
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            controllerProvider()?.let { p ->
                val cnt = runCatching { p.mediaItemCount }.getOrDefault(0).coerceAtMost(20)
                for (i in 0 until cnt) {
                    val meta = runCatching { p.getMediaItemAt(i).mediaMetadata }.getOrNull() ?: continue
                    meta.title?.toString()?.takeIf { it.isNotBlank() }?.let { collected += IntentResolver.conciseSongTitle(it) }
                    meta.artist?.toString()?.takeIf { it.isNotBlank() }?.let { collected += it }
                }
            }
        }
        // Offline playlists & already-cached library songs + artists + learned user corrections
        OfflinePlaylists.playlists.value.forEach { pl ->
            if (pl.title.isNotBlank()) collected += pl.title
            pl.songs.take(25).forEach { s ->
                if (s.title.isNotBlank()) collected += IntentResolver.conciseSongTitle(s.title)
                if (s.artist.isNotBlank()) collected += s.artist
            }
        }
        cachedLocalPool.take(40).forEach { s ->
            if (s.title.isNotBlank()) collected += IntentResolver.conciseSongTitle(s.title)
            if (s.artist.isNotBlank()) collected += s.artist
        }
        AssistantSettingsStore.learnedSongCorrections.value.values.forEach { label ->
            if (label.isNotBlank()) collected += label
        }
        val list = collected.filter { it.length in 2..64 }.take(maxCount)
        cachedBiasingStrings = list
        biasingCachedAtMs = now
        return list
    }

    private suspend fun getLocalSongPool(): List<Song> {
        val now = System.currentTimeMillis()
        val extraSongs = runCatching { extraLibrarySongsProvider() }.getOrDefault(emptyList())
        val curSong = currentSongProvider()
        if (cachedLocalPool.isNotEmpty() && now - localPoolLoadedAtMs < 30_000L) {
            return if (extraSongs.isEmpty() && curSong == null) cachedLocalPool
            else (listOfNotNull(curSong) + extraSongs + cachedLocalPool)
                .distinctBy { it.videoId.ifBlank { it.localUri ?: it.title } }
        }
        return withContext(Dispatchers.IO) {
            val playlistSongs = OfflinePlaylists.playlists.value.flatMap { it.songs }
            val downloaded = runCatching { Downloads.getDownloadedSongs(context) }.getOrDefault(emptyList())
            val localDevice = if (LocalMediaRepository.hasStoragePermission(context)) {
                runCatching { LocalMediaRepository.getLocalMusic(context) }.getOrDefault(emptyList())
            } else emptyList()
            val merged = (listOfNotNull(curSong) + extraSongs + downloaded + localDevice + playlistSongs)
                .distinctBy { it.videoId.ifBlank { it.localUri ?: it.title } }
            cachedLocalPool = merged
            localPoolLoadedAtMs = System.currentTimeMillis()
            merged
        }
    }

    override suspend fun playSearch(query: String, kind: String): Result<String> {
        val prepared = resolvePlaySearch(query, kind).getOrElse { return Result.failure(it) }
        prepared.second.invoke()
        return Result.success(prepared.first)
    }

    override suspend fun resolvePlaySearch(query: String, kind: String): Result<Pair<String, suspend () -> Unit>> {
        return when (val res = resolvePlayAlternatives(listOf(query), kind)) {
            is PlayResolution.Match -> Result.success(res.label to res.startPlayback)
            is PlayResolution.NeedsChoice -> Result.failure(IllegalStateException("Low confidence match (${"%.2f".format(Locale.US, res.bestScore)}) for $query"))
            is PlayResolution.Failed -> Result.failure(IllegalStateException(res.message))
        }
    }

    override fun knownLibraryArtists(): List<String> =
        cachedLocalPool.map { it.artist }.filter { it.isNotBlank() }.distinct()

    override suspend fun resolvePlayAlternatives(
        queries: List<String>,
        kind: String,
        strictTitleAndArtist: Boolean,
    ): PlayResolution {
        val searchStartMs = System.currentTimeMillis()
        val rawQueries = queries.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val primaryRaw = rawQueries.firstOrNull().orEmpty()
        if (primaryRaw.isBlank()) {
            return PlayResolution.Failed("Say a song name to play", explain = "empty_query")
        }

        if (kind == "playlist") {
            for (q in rawQueries) {
                resolveUserOrPublicPlaylist(q)?.let { hit ->
                    val explain = "mode=PLAYLIST_CACHE query='$q' match='${hit.first}'"
                    AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
                    return PlayResolution.Match(hit.first, 0.95f, explain, hit.second)
                }
            }
        }
        if (kind == "artist") {
            for (q in rawQueries) {
                resolveArtistSongs(q)?.let { hit ->
                    val explain = "mode=ARTIST query='$q' match='${hit.first}'"
                    AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
                    return PlayResolution.Match(hit.first, 0.95f, explain, hit.second)
                }
            }
        }

        val cleanQueries = rawQueries.map { q ->
            q.replace(Regex("[\"'`]+"), "")
                .replace(Regex("^(?:by|of|from)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
        }.filter { it.isNotBlank() }.distinct()
        val cleanPrimary = cleanQueries.firstOrNull() ?: primaryRaw
        val learnedBoost = cleanQueries.firstNotNullOfOrNull { AssistantSettingsStore.findLearnedSongCorrection(it) }

        if (kind == "song") {
            // 1) Local Cache First (<50ms, 0 network calls) across ALL alternatives
            val localPool = getLocalSongPool()
            if (localPool.isNotEmpty()) {
                var bestLocal: FuzzySongMatcher.ScoredCandidate? = null
                var bestLocalQ = cleanPrimary
                for (q in cleanQueries) {
                    val scored = FuzzySongMatcher.scoreCandidates(localPool, q, learnedBoost)
                    val top = scored.firstOrNull()
                    if (top != null && (bestLocal == null || top.score > bestLocal.score)) {
                        bestLocal = top
                        bestLocalQ = q
                    }
                }
                if (bestLocal != null && (!strictTitleAndArtist && bestLocal.score >= 0.85f ||
                        strictTitleAndArtist && bestLocal.titleScore >= 0.58f && bestLocal.artistScore >= 0.58f && bestLocal.score >= 0.65f)
                ) {
                    val song = bestLocal.song
                    val label = IntentResolver.formatSongWithArtist(song.title, song.artist)
                    val explain = "mode=LOCAL_CACHE query='$bestLocalQ' match='$label' score=${"%.2f".format(Locale.US, bestLocal.score)} (${bestLocal.reason}) pool=${localPool.size}"
                    AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
                    return PlayResolution.Match(label, bestLocal.score, explain) {
                        withContext(Dispatchers.Main) {
                            playSongsFrom(listOf(song), 0, QueueSource("Vio Offline", PlaybackSourceType.SEARCH))
                        }
                    }
                }
            }

            // 2) Speculative Pre-Fetched Track during speech (<200ms), only if strong match (>= 0.65)
            if (!strictTitleAndArtist) for (q in cleanQueries) {
                SpeculativeTrackPrefetcher.consumeIfFresh(q)?.let { pre ->
                    val preScore = FuzzySongMatcher.scoreCandidate(q, pre)
                    if (preScore.score >= FuzzySongMatcher.MIN_AUTO_PLAY_SCORE) {
                        val label = IntentResolver.formatSongWithArtist(pre.title, pre.artist)
                        val explain = "mode=SPECULATIVE_PREFETCH query='$q' match='$label' score=${"%.2f".format(Locale.US, preScore.score)} (${preScore.reason})"
                        AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
                        return PlayResolution.Match(label, preScore.score, explain) {
                            withContext(Dispatchers.Main) {
                                playSongsFrom(listOf(pre), 0, QueueSource("Vio Voice", PlaybackSourceType.SEARCH))
                            }
                        }
                    }
                }
            }
        }

        // 3) Remote search capped at 4s per attempt, retry once, then fail clearly
        val filter = when (kind) {
            "album" -> SearchFilter.ALBUMS
            "playlist" -> SearchFilter.PLAYLISTS
            else -> SearchFilter.SONGS
        }
        val parsedHint = FuzzySongMatcher.parseTitleAndArtist(cleanPrimary)
        val searchStrings = buildList {
            addAll(cleanQueries.take(2))
            if (parsedHint.artistPart.isNotBlank()) {
                add("${parsedHint.titlePart} ${parsedHint.artistPart}")
            }
            if (!learnedBoost.isNullOrBlank()) {
                add(learnedBoost)
            }
        }.distinct().take(3)

        val attemptResult = searchWith4sRetry(searchStrings, filter, kind)
        val rows = attemptResult.rows
        val timedOutAll = attemptResult.timedOutAll

        if (kind == "album" || kind == "playlist") {
            val browses = rows.filterIsInstance<SearchResult.Browse>()
                .map { it.item }
                .sortedByDescending { FuzzySongMatcher.similarity(cleanPrimary, it.title, it.subtitle.orEmpty()) }
                .take(3)
            for (browse in browses) {
                val tracks = withTimeoutOrNull(4_000L) {
                    withContext(Dispatchers.IO) {
                        YtMusicRepository.browseSongs(browse.browseId).getOrNull()?.songs.orEmpty()
                    }
                }.orEmpty()
                if (tracks.isNotEmpty()) {
                    val explain = "mode=REMOTE_BROWSE query='$cleanPrimary' match='${browse.title}' tracks=${tracks.size}"
                    AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
                    return PlayResolution.Match(browse.title, 0.85f, explain) {
                        withContext(Dispatchers.Main) {
                            playSongsFrom(tracks, 0, QueueSource(browse.title, PlaybackSourceType.BROWSE, browse.browseId))
                        }
                    }
                }
            }
        }

        val candidates = rows.mapNotNull { row ->
            when (row) {
                is SearchResult.TopTrack -> row.song
                is SearchResult.Track -> row.song
                is SearchResult.Browse -> null
            }
        }.distinctBy { it.videoId.ifBlank { "${it.title}|${it.artist}" } }.take(12)

        if (candidates.isEmpty()) {
            val msg = if (timedOutAll) "Song search timed out" else "Couldn't find $cleanPrimary"
            val explain = "mode=${if (timedOutAll) "TIMEOUT_AFTER_RETRY" else "NO_CANDIDATES"} searched=$searchStrings dtMs=${System.currentTimeMillis() - searchStartMs}"
            AssistantSettingsStore.logPhase0("search_result", explain)
            return PlayResolution.Failed(msg, timedOut = timedOutAll, explain = explain)
        }

        // Score all candidates across ALL transcript alternatives + local pool blend, picking the strongest explainable match
        val allScored = cleanQueries.flatMap { q ->
            FuzzySongMatcher.scoreCandidates(candidates, q, learnedBoost)
        }.groupBy { it.song.videoId.ifBlank { "${it.song.title}|${it.song.artist}" } }
            .values
            .map { group -> group.maxBy { it.score } }
            .sortedByDescending { it.score }

        val top3 = allScored.take(3)
        val candSummary = top3.joinToString("; ") { sc ->
            "'${sc.song.title} - ${sc.song.artist}'(${"%.2f".format(Locale.US, sc.score)} ${sc.reason})"
        }
        val best = top3.first()

        val strongEnough = if (strictTitleAndArtist) {
            best.titleScore >= 0.58f && best.artistScore >= 0.58f && best.score >= 0.62f
        } else {
            best.score >= FuzzySongMatcher.MIN_AUTO_PLAY_SCORE
        }

        if (strongEnough) {
            val song = best.song
            val label = IntentResolver.formatSongWithArtist(song.title, song.artist)
            val explain = "mode=REMOTE_YT searched=$searchStrings match='$label' score=${"%.2f".format(Locale.US, best.score)} strict=$strictTitleAndArtist decision=AUTO_PLAY top3=[$candSummary]"
            AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
            return PlayResolution.Match(label, best.score, explain) {
                withContext(Dispatchers.Main) {
                    playSongsFrom(listOf(song), 0, QueueSource("Vio Voice", PlaybackSourceType.SEARCH))
                }
            }
        }

        if (strictTitleAndArtist) {
            val explain = "mode=REMOTE_YT searched=$searchStrings best=${"%.2f".format(Locale.US, best.score)} strict=true decision=REJECTED_NON_SONG top3=[$candSummary]"
            AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
            return PlayResolution.Failed("Didn't match a real song and artist", explain = explain)
        }

        // Confidence < 0.60: NEVER auto-play a weak/random track! Return top 3 choices for disambiguation.
        val choicePairs = top3.map { sc ->
            val song = sc.song
            val choice = AssistantSongChoice(
                title = song.title,
                artist = song.artist,
                score = sc.score,
                reason = sc.reason,
                songId = song.videoId,
            )
            val starter: suspend () -> Unit = {
                withContext(Dispatchers.Main) {
                    playSongsFrom(listOf(song), 0, QueueSource("Vio Voice", PlaybackSourceType.SEARCH))
                }
            }
            choice to starter
        }
        val explain = "mode=REMOTE_YT searched=$searchStrings best=${"%.2f".format(Locale.US, best.score)} decision=NEEDS_CHOICE_BELOW_0.60 top3=[$candSummary]"
        AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
        return PlayResolution.NeedsChoice(
            query = cleanPrimary,
            candidates = choicePairs,
            bestScore = best.score,
            explain = explain,
        )
    }

    internal data class SearchBatchOutcome(
        val rows: List<SearchResult>,
        val timedOutAll: Boolean,
        val attemptsUsed: Int,
    )

    private suspend fun searchWith4sRetry(
        searchStrings: List<String>,
        filter: SearchFilter,
        kind: String,
    ): SearchBatchOutcome = executeSearchWithTimeoutAndRetry(timeoutMs = 4_500L, maxRetries = 1) { attemptIdx ->
        withContext(Dispatchers.IO) {
            val primaryQuery = searchStrings.firstOrNull().orEmpty()
            val fallbackQuery = searchStrings.getOrNull(1) ?: primaryQuery
            if (attemptIdx == 0) {
                val primary = YtMusicRepository.search(primaryQuery, filter).getOrNull().orEmpty()
                if (primary.isNotEmpty()) primary
                else if (kind == "song") YtMusicRepository.search(primaryQuery, SearchFilter.ALL).getOrNull().orEmpty()
                else emptyList()
            } else {
                val retryFilter = if (kind == "song") SearchFilter.ALL else filter
                YtMusicRepository.search(fallbackQuery, retryFilter).getOrNull().orEmpty()
            }
        }
    }

    companion object {
        /**
         * Testable 4-second bounded search runner with 1 retry.
         */
        internal suspend fun executeSearchWithTimeoutAndRetry(
            timeoutMs: Long = 4_000L,
            maxRetries: Int = 1,
            block: suspend (attemptIdx: Int) -> List<SearchResult>,
        ): SearchBatchOutcome {
            var timedOutAll = true
            var attempts = 0
            for (attempt in 0..maxRetries) {
                attempts++
                val res = withTimeoutOrNull(timeoutMs) { block(attempt) }
                if (res != null) {
                    timedOutAll = false
                    if (res.isNotEmpty()) {
                        return SearchBatchOutcome(res, timedOutAll = false, attemptsUsed = attempts)
                    }
                }
            }
            return SearchBatchOutcome(emptyList(), timedOutAll = timedOutAll, attemptsUsed = attempts)
        }
    }

    private suspend fun resolveUserOrPublicPlaylist(query: String): Pair<String, suspend () -> Unit>? {
        val cleanQ = query
            .replace(Regex("^(?:my|the)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+playlist$", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifEmpty { query }
        val playlists = OfflinePlaylists.playlists.value
        val offlineMatch = playlists.maxByOrNull { pl ->
            FuzzySongMatcher.similarity(cleanQ, pl.title)
        }?.takeIf { FuzzySongMatcher.similarity(cleanQ, it.title) >= 0.60f }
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
            val ytPlaylists = withTimeoutOrNull(4_500L) {
                withContext(Dispatchers.IO) {
                    YtMusicRepository.userPlaylists().getOrNull().orEmpty()
                }
            }.orEmpty()
            val matched = ytPlaylists.maxByOrNull { FuzzySongMatcher.similarity(cleanQ, it.title) }
                ?.takeIf { FuzzySongMatcher.similarity(cleanQ, it.title) >= 0.60f }
            if (matched != null) {
                val tracks = withTimeoutOrNull(4_500L) {
                    withContext(Dispatchers.IO) {
                        YtMusicRepository.browseSongs(matched.browseId).getOrNull()?.songs?.takeIf { it.isNotEmpty() }
                            ?: YtMusicRepository.browseSongs(matched.playlistId).getOrNull()?.songs.orEmpty()
                    }
                }.orEmpty()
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

    override suspend fun adjustVolumeBy(deltaPercent: Int): Result<String> {
        val mgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result.failure(IllegalStateException("AudioManager unavailable"))
        val max = mgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = mgr.getStreamVolume(AudioManager.STREAM_MUSIC)
        val curPct = ((cur.toFloat() / max.toFloat()) * 100f).toInt()
        val targetPct = (curPct + deltaPercent).coerceIn(0, 100)
        val targetIndex = ((targetPct / 100f) * max).toInt().coerceIn(0, max)
            .let { idx ->
                when {
                    deltaPercent > 0 && idx == cur && cur < max -> cur + 1
                    deltaPercent < 0 && idx == cur && cur > 0 -> cur - 1
                    else -> idx
                }
            }
        mgr.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, AudioManager.FLAG_SHOW_UI)
        val finalPct = ((targetIndex.toFloat() / max.toFloat()) * 100f).toInt()
        return Result.success("Volume $finalPct%")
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
        val playlists = OfflinePlaylists.playlists.value.filter { !it.isLiked }
        val offlineMatch = playlists.maxByOrNull { FuzzySongMatcher.similarity(playlistName, it.title) }
            ?.takeIf { FuzzySongMatcher.similarity(playlistName, it.title) >= 0.65f }
        if (offlineMatch != null) {
            OfflinePlaylists.add(listOf(offlineMatch.id), listOf(song))
            return Result.success("Added ${song.title} to ${offlineMatch.title}")
        }
        if (signedInProvider()) {
            val ytPlaylists = withContext(Dispatchers.IO) {
                YtMusicRepository.userPlaylists().getOrNull().orEmpty()
            }
            val matched = ytPlaylists.maxByOrNull { FuzzySongMatcher.similarity(playlistName, it.title) }
                ?.takeIf { FuzzySongMatcher.similarity(playlistName, it.title) >= 0.65f }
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

    private suspend fun resolveSongActionAlternatives(
        queries: List<String>,
        modeTag: String,
        action: (Song) -> Unit,
    ): PlayResolution {
        val searchStartMs = System.currentTimeMillis()
        val cleanQueries = queries.map { it.trim().replace(Regex("[\"'`]+"), "") }
            .filter { it.isNotBlank() }
            .distinct()
        val cleanPrimary = cleanQueries.firstOrNull().orEmpty()
        if (cleanPrimary.isBlank()) {
            return PlayResolution.Failed("Say a song name", explain = "empty_query")
        }
        val learnedBoost = cleanQueries.firstNotNullOfOrNull { AssistantSettingsStore.findLearnedSongCorrection(it) }
        val localPool = getLocalSongPool()
        if (localPool.isNotEmpty()) {
            var bestLocal: FuzzySongMatcher.ScoredCandidate? = null
            for (q in cleanQueries) {
                val top = FuzzySongMatcher.scoreCandidates(localPool, q, learnedBoost).firstOrNull()
                if (top != null && (bestLocal == null || top.score > bestLocal.score)) {
                    bestLocal = top
                }
            }
            if (bestLocal != null && bestLocal.score >= 0.82f) {
                val song = bestLocal.song
                val label = IntentResolver.formatSongWithArtist(song.title, song.artist)
                val explain = "mode=${modeTag}_LOCAL query='$cleanPrimary' match='$label' score=${"%.2f".format(Locale.US, bestLocal.score)}"
                AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
                return PlayResolution.Match(label, bestLocal.score, explain) {
                    withContext(Dispatchers.Main) { action(song) }
                }
            }
        }
        val parsedHint = FuzzySongMatcher.parseTitleAndArtist(cleanPrimary)
        val searchStrings = buildList {
            add(cleanPrimary)
            if (parsedHint.artistPart.isNotBlank()) add("${parsedHint.titlePart} ${parsedHint.artistPart}")
            if (!learnedBoost.isNullOrBlank()) add(learnedBoost)
        }.distinct().take(2)
        val attempt = searchWith4sRetry(searchStrings, SearchFilter.SONGS, "song")
        val candidates = attempt.rows.mapNotNull { row ->
            (row as? SearchResult.TopTrack)?.song ?: (row as? SearchResult.Track)?.song
        }.distinctBy { it.videoId.ifBlank { "${it.title}|${it.artist}" } }.take(12)
        if (candidates.isEmpty()) {
            val msg = if (attempt.timedOutAll) "Song search timed out" else "Couldn't find $cleanPrimary"
            return PlayResolution.Failed(msg, timedOut = attempt.timedOutAll, explain = "no_candidates")
        }
        val scored = cleanQueries.flatMap { q -> FuzzySongMatcher.scoreCandidates(candidates, q, learnedBoost) }
            .groupBy { it.song.videoId.ifBlank { "${it.song.title}|${it.song.artist}" } }
            .values
            .map { it.maxBy { sc -> sc.score } }
            .sortedByDescending { it.score }
        val top3 = scored.take(3)
        val best = top3.first()
        if (best.score >= FuzzySongMatcher.MIN_AUTO_PLAY_SCORE) {
            val song = best.song
            val label = IntentResolver.formatSongWithArtist(song.title, song.artist)
            val explain = "mode=${modeTag}_YT query='$cleanPrimary' match='$label' score=${"%.2f".format(Locale.US, best.score)}"
            AssistantSettingsStore.logPhase0("search_result", "$explain dtMs=${System.currentTimeMillis() - searchStartMs}")
            return PlayResolution.Match(label, best.score, explain) {
                withContext(Dispatchers.Main) { action(song) }
            }
        }
        val choicePairs = top3.map { sc ->
            val song = sc.song
            val ch = AssistantSongChoice(song.title, song.artist, sc.score, sc.reason, song.videoId)
            val runner: suspend () -> Unit = { withContext(Dispatchers.Main) { action(song) } }
            ch to runner
        }
        return PlayResolution.NeedsChoice(cleanPrimary, choicePairs, best.score, "${modeTag}_needs_choice")
    }

    override suspend fun addToQueueAlternatives(queries: List<String>): PlayResolution {
        val enqueuer = addToQueueSong ?: return PlayResolution.Failed("Queue unavailable")
        return resolveSongActionAlternatives(queries, "ADD_TO_QUEUE", enqueuer)
    }

    override suspend fun playNextAlternatives(queries: List<String>): PlayResolution {
        val nextAdder = playNextSong ?: return PlayResolution.Failed("Play next unavailable")
        return resolveSongActionAlternatives(queries, "PLAY_NEXT", nextAdder)
    }

    override suspend fun addCurrentToQueue(): Result<String> = withContext(Dispatchers.Main) {
        val enqueuer = addToQueueSong ?: return@withContext Result.failure(IllegalStateException("Queue unavailable"))
        val cur = currentSongProvider() ?: return@withContext Result.failure(IllegalStateException("No song playing right now"))
        enqueuer(cur)
        Result.success("Added ${cur.title} to queue")
    }

    override suspend fun toggleVideoMode(enable: Boolean?): Result<String> = withContext(Dispatchers.Main) {
        val toggler = onToggleVideoVersion ?: return@withContext Result.failure(IllegalStateException("Video mode unavailable"))
        val cur = currentSongProvider() ?: return@withContext Result.failure(IllegalStateException("No song playing right now"))
        val wantVideo = enable ?: !cur.isVideo
        if (wantVideo == cur.isVideo) {
            return@withContext Result.success(if (wantVideo) "Already in video mode" else "Already in audio mode")
        }
        toggler(cur, wantVideo)
        Result.success(if (wantVideo) "Switched to video" else "Switched to audio")
    }

    override suspend fun startRadio(): Result<String> = withContext(Dispatchers.Main) {
        val radioStarter = onStartRadioForSong ?: return@withContext Result.failure(IllegalStateException("Radio unavailable"))
        val cur = currentSongProvider() ?: return@withContext Result.failure(IllegalStateException("No song playing right now"))
        radioStarter(cur)
        Result.success("Starting radio for ${cur.title}")
    }

    override suspend fun unmuteVolume(): Result<String> {
        val mgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result.failure(IllegalStateException("AudioManager unavailable"))
        val max = mgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = mgr.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (cur == 0) {
            val targetIdx = (max * 0.45f).toInt().coerceIn(1, max)
            mgr.setStreamVolume(AudioManager.STREAM_MUSIC, targetIdx, AudioManager.FLAG_SHOW_UI)
            val pct = ((targetIdx.toFloat() / max.toFloat()) * 100f).toInt()
            return Result.success("Volume $pct%")
        }
        val curPct = ((cur.toFloat() / max.toFloat()) * 100f).toInt()
        return Result.success("Sound unmuted ($curPct%)")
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

    override fun isSpeakerAudioActive(): Boolean {
        if (isPlayingProvider()) return true
        val am = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
        return am?.isMusicActive == true
    }

    override fun currentTrackSummary(): String? = currentSongProvider()?.let { "${it.title} by ${it.artist}" }

    override fun listenerName(): String? =
        com.music.bitchord.data.listentogether.ListenTogether.nickname().trim().takeIf { it.isNotBlank() }
            ?: accountNameProvider()?.trim()?.takeIf { it.isNotBlank() }
}
