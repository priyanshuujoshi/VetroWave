package com.music.bitchord.data

import android.content.Context
import com.music.bitchord.R
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.RankedSong
import com.music.bitchord.data.stats.ReplayPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Generates dynamic, zero-overlap Smart Playlists from on-device listening
 * statistics and favorited tracks without duplicating the static History or
 * Liked Songs playlists.
 */
object SmartPlaylists {

    const val ID_MOST_PLAYED_MONTH = "local:smart:most_played_month"
    const val ID_FORGOTTEN_FAVORITES = "local:smart:forgotten_favorites"
    const val ID_HEAVY_ROTATION = "local:smart:heavy_rotation"

    fun isSmartPlaylist(browseId: String): Boolean = browseId.startsWith("local:smart:")

    fun titleFor(context: Context, browseId: String): String = when (browseId) {
        ID_MOST_PLAYED_MONTH -> context.getString(R.string.smart_most_played_month)
        ID_FORGOTTEN_FAVORITES -> context.getString(R.string.smart_forgotten_favorites)
        ID_HEAVY_ROTATION -> context.getString(R.string.smart_heavy_rotation)
        else -> context.getString(R.string.smart_playlists)
    }

    suspend fun cards(context: Context): List<ShelfItem> = withContext(Dispatchers.IO) {
        val month = ListeningStats.summary(ReplayPeriod.THIS_MONTH)
        val all = ListeningStats.summary(ReplayPeriod.ALL_TIME)
        val items = mutableListOf<ShelfItem>()

        if (month.songs.isNotEmpty()) {
            val cover = month.songs.firstNotNullOfOrNull { it.song.thumbnailUrl?.takeIf(String::isNotBlank) }
            items += ShelfItem(
                title = context.getString(R.string.smart_most_played_month),
                subtitle = context.getString(R.string.smart_playlists),
                thumbnailUrl = cover,
                videoId = null,
                browseId = ID_MOST_PLAYED_MONTH,
            )
        }
        val forgotten = forgottenFavorites(context)
        if (forgotten.isNotEmpty()) {
            items += ShelfItem(
                title = context.getString(R.string.smart_forgotten_favorites),
                subtitle = context.getString(R.string.smart_playlists),
                thumbnailUrl = forgotten.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                videoId = null,
                browseId = ID_FORGOTTEN_FAVORITES,
            )
        }
        if (all.songs.size >= 3) {
            items += ShelfItem(
                title = context.getString(R.string.smart_heavy_rotation),
                subtitle = context.getString(R.string.smart_playlists),
                thumbnailUrl = all.songs.firstNotNullOfOrNull { it.song.thumbnailUrl?.takeIf(String::isNotBlank) },
                videoId = null,
                browseId = ID_HEAVY_ROTATION,
            )
        }
        items
    }

    suspend fun songsFor(context: Context, browseId: String): List<Song> = withContext(Dispatchers.IO) {
        when (browseId) {
            ID_MOST_PLAYED_MONTH -> ListeningStats.summary(ReplayPeriod.THIS_MONTH).songs.take(50).map { it.song }
            ID_HEAVY_ROTATION -> ListeningStats.summary(ReplayPeriod.ALL_TIME).songs
                .sortedWith(compareByDescending<RankedSong> { it.plays }.thenByDescending { it.ms })
                .take(50)
                .map { it.song }
            ID_FORGOTTEN_FAVORITES -> forgottenFavorites(context)
            else -> emptyList()
        }
    }

    private suspend fun forgottenFavorites(context: Context): List<Song> {
        val monthPlayedIds = ListeningStats.summary(ReplayPeriod.THIS_MONTH).songs.map { it.song.videoId }.toSet()
        val offlineLiked = OfflinePlaylists.playlists.value.firstOrNull { it.isLiked }?.songs.orEmpty()
        val historyLiked = ListeningStats.summary(ReplayPeriod.ALL_TIME).songs
            .filter { LikeState.overrides.value[it.song.videoId] == LikeStatus.LIKE }
            .map { it.song }
        val pool = (offlineLiked + historyLiked).distinctBy { it.videoId }
        return pool.filter { it.videoId !in monthPlayedIds }.take(50).ifEmpty {
            if (LocalMediaRepository.hasStoragePermission(context)) {
                LocalMediaRepository.getLocalMusic(context).filter { it.videoId !in monthPlayedIds }.take(25)
            } else emptyList()
        }
    }
}
