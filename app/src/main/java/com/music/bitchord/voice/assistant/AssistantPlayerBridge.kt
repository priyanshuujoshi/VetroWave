package com.music.bitchord.voice.assistant

/**
 * Structured Phase 2 search resolution ensuring weak matches (`< 0.60`) never auto-play randomly.
 */
sealed interface PlayResolution {
    data class Match(
        val label: String,
        val score: Float,
        val explain: String,
        val startPlayback: suspend () -> Unit,
    ) : PlayResolution

    data class NeedsChoice(
        val query: String,
        val candidates: List<Pair<AssistantSongChoice, suspend () -> Unit>>,
        val bestScore: Float,
        val explain: String,
    ) : PlayResolution

    data class Failed(
        val message: String,
        val timedOut: Boolean = false,
        val explain: String = "",
    ) : PlayResolution
}

/**
 * Thin decoupling boundary between Vio (Beta) and VetroWave's playback/search core.
 * Isolated inside `voice/assistant/` so playback internals stay untouched.
 */
interface AssistantPlayerBridge {
    suspend fun resolvePlaySearch(query: String, kind: String = "song"): Result<Pair<String, suspend () -> Unit>>
    suspend fun resolvePlayAlternatives(
        queries: List<String>,
        kind: String = "song",
        strictTitleAndArtist: Boolean = false,
    ): PlayResolution {
        val q = queries.firstOrNull().orEmpty()
        val res = resolvePlaySearch(q, kind)
        return res.fold(
            onSuccess = { (label, starter) -> PlayResolution.Match(label, 1f, "legacy", starter) },
            onFailure = { PlayResolution.Failed(it.message ?: "Couldn't find $q") },
        )
    }
    fun knownLibraryArtists(): List<String> = emptyList()
    fun getBiasingStrings(maxCount: Int = 75): List<String> = emptyList()
    suspend fun resolveLikedSongs(): Result<Pair<String, suspend () -> Unit>>
    suspend fun playSearch(query: String, kind: String = "song"): Result<String>
    suspend fun pause(): Boolean
    suspend fun resume(): Boolean
    suspend fun nextTrack(): Boolean
    suspend fun previousTrack(): Boolean
    suspend fun seekBySeconds(deltaSeconds: Int): Boolean
    suspend fun toggleLikeCurrent(): Result<String>
    suspend fun setShuffle(enable: Boolean?): Result<String>
    suspend fun setVolumePercent(percent: Int): Result<String>
    suspend fun adjustVolumeBy(deltaPercent: Int): Result<String>
    suspend fun toggleKaraoke(enable: Boolean?): Result<String>
    suspend fun setSleepTimerMinutes(minutes: Int): Result<String>
    suspend fun setSleepTimerAfterTrack(): Result<String>
    suspend fun cancelSleepTimer(): Result<String>
    suspend fun addCurrentToPlaylist(playlistName: String): Result<String>
    suspend fun setRepeatMode(mode: String): Result<String>
    suspend fun addToQueueAlternatives(queries: List<String>): PlayResolution =
        PlayResolution.Failed("Queue unavailable")
    suspend fun playNextAlternatives(queries: List<String>): PlayResolution =
        PlayResolution.Failed("Play next unavailable")
    suspend fun addCurrentToQueue(): Result<String> =
        Result.failure(IllegalStateException("Queue unavailable"))
    suspend fun toggleVideoMode(enable: Boolean? = null): Result<String> =
        Result.failure(IllegalStateException("Video mode unavailable"))
    suspend fun startRadio(): Result<String> =
        Result.failure(IllegalStateException("Radio unavailable"))
    suspend fun unmuteVolume(): Result<String> = setVolumePercent(50)
    suspend fun downloadCurrent(): Result<String>
    suspend fun openLyrics(): Boolean
    fun isPlaying(): Boolean = false
    fun isSpeakerAudioActive(): Boolean = isPlaying()
    fun currentTrackSummary(): String?
    fun listenerName(): String? = null
}
