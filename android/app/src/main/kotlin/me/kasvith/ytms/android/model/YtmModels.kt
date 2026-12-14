package me.kasvith.ytms.android.model

import java.util.Locale
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
data class Thumbnail(
  val url: String = "",
  val width: Int = 0,
  val height: Int = 0,
)

@Serializable
data class BrowseLink(
  val name: String = "",
  val browseId: String? = null,
)

@Serializable
data class Track(
  val videoId: String = "",
  val title: String = "",
  val artists: List<BrowseLink> = emptyList(),
  val album: BrowseLink? = null,
  val duration: Double? = null,
  val thumbnails: List<Thumbnail> = emptyList(),
  val isExplicit: Boolean = false,
  val isVideo: Boolean = false,
  val setVideoId: String? = null,
  val note: String? = null,
  val plays: String? = null,
) {
  fun bestArtUrl(): String? = thumbnails.lastOrNull()?.url?.takeIf { it.isNotBlank() }

  fun artistLine(): String {
    val names = artists.map { it.name }.filter { it.isNotBlank() }
    return if (names.isNotEmpty()) names.joinToString(", ") else album?.name ?: "YouTube Music"
  }
}

@Serializable
data class AlbumCard(
  val browseId: String = "",
  val title: String = "",
  val subtitle: String = "",
  val artists: List<BrowseLink> = emptyList(),
  val thumbnails: List<Thumbnail> = emptyList(),
  val isExplicit: Boolean = false,
) {
  fun bestArtUrl(): String? = thumbnails.lastOrNull()?.url?.takeIf { it.isNotBlank() }
}

@Serializable
data class PlaylistCard(
  val browseId: String = "",
  val title: String = "",
  val subtitle: String = "",
  val thumbnails: List<Thumbnail> = emptyList(),
  val isEditable: Boolean = false,
) {
  fun bestArtUrl(): String? = thumbnails.lastOrNull()?.url?.takeIf { it.isNotBlank() }
}

@Serializable
data class ArtistCard(
  val browseId: String = "",
  val name: String = "",
  val subtitle: String = "",
  val thumbnails: List<Thumbnail> = emptyList(),
) {
  fun bestArtUrl(): String? = thumbnails.lastOrNull()?.url?.takeIf { it.isNotBlank() }
}

@Serializable
data class BrowseButton(
  val title: String = "",
  val browseId: String = "",
  val params: String? = null,
  val color: Long? = null,
  val icon: String? = null,
)

@Serializable(with = ShelfItemSerializer::class)
sealed interface ShelfItem {
  data class TrackItem(val value: Track) : ShelfItem

  data class AlbumItem(val value: AlbumCard) : ShelfItem

  data class PlaylistItem(val value: PlaylistCard) : ShelfItem

  data class ArtistItem(val value: ArtistCard) : ShelfItem

  data class ButtonItem(val value: BrowseButton) : ShelfItem
}

object ShelfItemSerializer : KSerializer<ShelfItem> {
  override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ShelfItem")

  override fun deserialize(decoder: Decoder): ShelfItem {
    val jsonDecoder = decoder as? JsonDecoder
      ?: error("ShelfItem only supports JSON decoding")
    val obj = jsonDecoder.decodeJsonElement().jsonObject
    val kind = obj["kind"]?.jsonPrimitive?.content ?: ""
    val content = obj["value"] ?: JsonObject(emptyMap())
    return when (kind) {
      "track" -> ShelfItem.TrackItem(jsonDecoder.json.decodeFromJsonElement(Track.serializer(), content))
      "album" -> ShelfItem.AlbumItem(jsonDecoder.json.decodeFromJsonElement(AlbumCard.serializer(), content))
      "playlist" -> ShelfItem.PlaylistItem(jsonDecoder.json.decodeFromJsonElement(PlaylistCard.serializer(), content))
      "artist" -> ShelfItem.ArtistItem(jsonDecoder.json.decodeFromJsonElement(ArtistCard.serializer(), content))
      else -> ShelfItem.ButtonItem(jsonDecoder.json.decodeFromJsonElement(BrowseButton.serializer(), content))
    }
  }

  override fun serialize(encoder: Encoder, value: ShelfItem) {
    val jsonEncoder = encoder as? JsonEncoder
      ?: error("ShelfItem only supports JSON encoding")
    val element =
      when (value) {
        is ShelfItem.TrackItem -> buildJsonObject {
          put("kind", "track")
          put("value", jsonEncoder.json.encodeToJsonElement(Track.serializer(), value.value))
        }
        is ShelfItem.AlbumItem -> buildJsonObject {
          put("kind", "album")
          put("value", jsonEncoder.json.encodeToJsonElement(AlbumCard.serializer(), value.value))
        }
        is ShelfItem.PlaylistItem -> buildJsonObject {
          put("kind", "playlist")
          put("value", jsonEncoder.json.encodeToJsonElement(PlaylistCard.serializer(), value.value))
        }
        is ShelfItem.ArtistItem -> buildJsonObject {
          put("kind", "artist")
          put("value", jsonEncoder.json.encodeToJsonElement(ArtistCard.serializer(), value.value))
        }
        is ShelfItem.ButtonItem -> buildJsonObject {
          put("kind", "button")
          put("value", jsonEncoder.json.encodeToJsonElement(BrowseButton.serializer(), value.value))
        }
      }
    jsonEncoder.encodeJsonElement(element)
  }
}

@Serializable
data class SeeAll(
  val browseId: String = "",
  val params: String? = null,
)

@Serializable
data class Shelf(
  val title: String? = null,
  val items: List<ShelfItem> = emptyList(),
  val seeAll: SeeAll? = null,
)

@Serializable
data class MoodChip(
  val title: String = "",
  val params: String = "",
)

@Serializable
data class HomePage(
  val chips: List<MoodChip> = emptyList(),
  val shelves: List<Shelf> = emptyList(),
  val continuation: String? = null,
)

@Serializable
data class BrowsePage(
  val title: String? = null,
  val shelves: List<Shelf> = emptyList(),
)

@Serializable
data class CollectionPage(
  val title: String = "",
  val subtitle: String = "",
  val artists: List<BrowseLink> = emptyList(),
  val summary: String? = null,
  val thumbnails: List<Thumbnail> = emptyList(),
  val isAlbum: Boolean = false,
  val tracks: List<Track> = emptyList(),
  val continuation: String? = null,
  val description: String? = null,
) {
  fun bestArtUrl(): String? = thumbnails.lastOrNull()?.url?.takeIf { it.isNotBlank() }
}

@Serializable
data class CollectionContinuationPage(
  val tracks: List<Track> = emptyList(),
  val continuation: String? = null,
)

@Serializable
data class ArtistPage(
  val name: String = "",
  val banner: List<Thumbnail> = emptyList(),
  val portrait: List<Thumbnail> = emptyList(),
  val shelves: List<Shelf> = emptyList(),
  val songsPlaylist: String? = null,
  val audience: String? = null,
  val channelId: String? = null,
  val subscribers: String? = null,
  val bio: String? = null,
  val views: String? = null,
  val isChannel: Boolean = false,
) {
  fun bestHeaderUrl(): String? =
    banner.lastOrNull()?.url?.takeIf { it.isNotBlank() }
      ?: portrait.lastOrNull()?.url?.takeIf { it.isNotBlank() }
}

@Serializable
data class SearchResults(
  val topResult: ShelfItem? = null,
  val sections: List<Shelf> = emptyList(),
  val continuation: String? = null,
)

@Serializable
data class SearchSuggestions(
  val queries: List<String> = emptyList(),
  val hits: List<ShelfItem> = emptyList(),
)

@Serializable
data class PlaybackTracking(
  val playbackUrl: String = "",
  val watchtimeUrl: String? = null,
)

@Serializable
data class ResolvedStream(
  val url: String = "",
  val hlsUrl: String? = null,
  val isLive: Boolean = false,
  val isHls: Boolean = false,
  val mimeType: String = "",
  val codecLabel: String = "Opus",
  val bitrate: Long? = null,
  val contentLength: Long? = null,
  val duration: Double? = null,
  val loudnessDb: Double? = null,
  val expiresAt: Long? = null,
  val userAgent: String = "",
  val tracking: PlaybackTracking? = null,
)

@Serializable
data class AccountInfo(
  val name: String = "",
  val handle: String? = null,
  val photo: String? = null,
  val isPremium: Boolean? = null,
)

@Serializable
data class BrandChannel(
  val pageId: String = "",
  val name: String = "",
  val handle: String? = null,
  val photo: String? = null,
)

@Serializable
data class AccountList(
  val accountId: String? = null,
  val channels: List<BrandChannel> = emptyList(),
)

@Serializable
data class AccountBundle(
  val info: AccountInfo = AccountInfo(),
  val accounts: AccountList = AccountList(),
)

@Serializable
data class LibrarySort(
  val title: String = "",
  val token: String = "",
)

@Serializable
data class LibraryPage(
  val items: List<ShelfItem> = emptyList(),
  val sorts: List<LibrarySort> = emptyList(),
  val sort: LibrarySort? = null,
  val continuation: String? = null,
)

@Serializable
data class HistoryItem(
  val track: Track = Track(),
  val feedbackToken: String? = null,
)

@Serializable
data class HistorySection(
  val title: String = "",
  val items: List<HistoryItem> = emptyList(),
)

@Serializable
data class LyricsLine(
  val text: String = "",
  val start: Double? = null,
)

@Serializable
data class Lyrics(
  val lines: List<LyricsLine> = emptyList(),
  val source: String? = null,
  val isSynced: Boolean = false,
)

@Serializable
data class RelatedPage(
  val shelves: List<Shelf> = emptyList(),
  val about: String? = null,
)

@Serializable
data class CommentItem(
  val id: String = "",
  val author: String = "",
  val authorPhoto: String? = null,
  val text: String = "",
  val published: String? = null,
  val likes: String? = null,
  val replyCount: String? = null,
  val isHearted: Boolean = false,
)

@Serializable
data class CommentsPage(
  val count: String? = null,
  val comments: List<CommentItem> = emptyList(),
  val continuation: String? = null,
)

@Serializable
data class WatchNext(
  val lyricsId: String? = null,
  val relatedId: String? = null,
  val commentsToken: String? = null,
  val queue: List<Track> = emptyList(),
)

@Serializable
data class YouTubeLinkTarget(
  val videoId: String? = null,
  val listId: String? = null,
  val startSecs: Double? = null,
)

fun formatSeconds(seconds: Double?): String {
  if (seconds == null || seconds.isNaN() || seconds < 0) return "--:--"
  val total = seconds.toLong()
  val hrs = total / 3600
  val mins = (total % 3600) / 60
  val secs = total % 60
  return if (hrs > 0) {
    String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
  } else {
    String.format(Locale.US, "%d:%02d", mins, secs)
  }
}

fun formatMillis(ms: Long): String {
  if (ms < 0L) return "0:00"
  return formatSeconds(ms / 1000.0)
}
