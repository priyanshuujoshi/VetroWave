package com.music.bitchord.voice.assistant

/**
 * Thin decoupling boundary between Vio (Beta) and VetroWave's playback/search core.
 * Isolated inside `voice/assistant/` so playback internals stay untouched.
 */
interface AssistantPlayerBridge {
    suspend fun resolvePlaySearch(query: String, kind: String = "song"): Result<Pair<String, suspend () -> Unit>>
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
    suspend fun toggleKaraoke(enable: Boolean?): Result<String>
    suspend fun setSleepTimerMinutes(minutes: Int): Result<String>
    suspend fun setSleepTimerAfterTrack(): Result<String>
    suspend fun cancelSleepTimer(): Result<String>
    suspend fun addCurrentToPlaylist(playlistName: String): Result<String>
    suspend fun setRepeatMode(mode: String): Result<String>
    suspend fun downloadCurrent(): Result<String>
    suspend fun openLyrics(): Boolean
    fun isPlaying(): Boolean = false
    fun currentTrackSummary(): String?
    fun listenerName(): String? = null
}
