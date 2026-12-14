package me.kasvith.ytms.android.bridge

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.kasvith.ytms.android.auth.AndroidSecureVault
import me.kasvith.ytms.android.model.AccountBundle
import me.kasvith.ytms.android.model.ArtistPage
import me.kasvith.ytms.android.model.BrowsePage
import me.kasvith.ytms.android.model.CollectionContinuationPage
import me.kasvith.ytms.android.model.CollectionPage
import me.kasvith.ytms.android.model.CommentsPage
import me.kasvith.ytms.android.model.HistorySection
import me.kasvith.ytms.android.model.HomePage
import me.kasvith.ytms.android.model.LibraryPage
import me.kasvith.ytms.android.model.LibrarySort
import me.kasvith.ytms.android.model.Lyrics
import me.kasvith.ytms.android.model.MoodChip
import me.kasvith.ytms.android.model.PlaybackTracking
import me.kasvith.ytms.android.model.PlaylistCard
import me.kasvith.ytms.android.model.RelatedPage
import me.kasvith.ytms.android.model.ResolvedStream
import me.kasvith.ytms.android.model.SearchResults
import me.kasvith.ytms.android.model.SearchSuggestions
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.model.WatchNext
import me.kasvith.ytms.android.model.YouTubeLinkTarget

@Serializable
data class CoreInfoData(
  val crateName: String = "",
  val version: String = "",
  val arch: String = "",
  val os: String = "",
)

data class CoreInfoResult(
  val ok: Boolean,
  val crateName: String = "",
  val version: String = "",
  val arch: String = "",
  val os: String = "",
  val appDataDir: String = "",
  val error: String? = null,
)

/**
 * JNI gateway to the Rust `ytm_core` library (`libytm_android_jni.so`).
 *
 * Cookies and session headers are never logged anywhere in this bridge.
 */
object NativeCore {
  @Volatile private var libraryLoaded = false
  @Volatile private var initialized = false

  internal val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }

  private fun ensureLibraryLoaded() {
    if (!libraryLoaded) {
      synchronized(this) {
        if (!libraryLoaded) {
          System.loadLibrary("ytm_android_jni")
          libraryLoaded = true
        }
      }
    }
  }

  private external fun init(appDataDir: String): String
  private external fun coreInfo(): String
  private external fun takeRotatedCookies(): String
  private external fun setSession(cookies: String, authUser: Int, pageId: String): String
  private external fun signOut(): String
  private external fun accountInfo(): String
  private external fun likedSongs(): String
  private external fun library(section: String, sortTitle: String, sortToken: String, continuation: String): String
  private external fun playlists(): String
  private external fun history(): String
  private external fun removeFromHistory(feedbackToken: String): String
  private external fun rateTrack(videoId: String, rating: String): String
  private external fun subscribeChannel(channelId: String, subscribed: Boolean): String
  private external fun reportPlayback(playbackUrl: String, watchtimeUrl: String, playedSecs: Double): String
  private external fun home(chipTitle: String, chipParams: String, continuation: String): String
  private external fun browse(browseId: String, params: String): String
  private external fun collection(browseId: String, continuation: String): String
  private external fun artist(browseId: String): String
  private external fun search(query: String, filter: String, continuation: String): String
  private external fun searchSuggestions(query: String): String
  private external fun parseYouTubeUrl(rawUrl: String): String
  private external fun resolveLinkTrack(videoId: String): String
  private external fun resolveStream(videoId: String, preferOpus: Boolean): String
  private external fun resolveVideoStream(videoId: String): String
  private external fun watchNext(videoId: String): String
  private external fun lyrics(
    browseId: String,
    title: String,
    artist: String,
    album: String,
    durationSecs: Double,
    source: String,
  ): String
  private external fun related(browseId: String): String
  private external fun comments(token: String): String

  fun ensureInitializedSync(context: Context): CoreInfoResult {
    return try {
      ensureLibraryLoaded()
      val dir = context.applicationContext.filesDir.absolutePath
      if (!initialized) {
        decodeEnvelope<JsonObject>(init(dir))
        initialized = true
      }
      val info = decodeEnvelope<CoreInfoData>(coreInfo())
      CoreInfoResult(
        ok = true,
        crateName = info.crateName,
        version = info.version,
        arch = info.arch,
        os = info.os,
        appDataDir = dir,
      )
    } catch (t: Throwable) {
      CoreInfoResult(ok = false, error = t.message ?: t::class.java.simpleName)
    }
  }

  suspend fun ensureInitialized(context: Context): CoreInfoResult =
    withContext(Dispatchers.IO) { ensureInitializedSync(context) }

  suspend fun setSession(
    context: Context,
    cookies: String,
    authUser: Int = 0,
    pageId: String? = null,
  ): Result<AccountBundle> =
    callNative {
      val bundle = decodeEnvelope<AccountBundle>(setSession(cookies, authUser, pageId.orEmpty()))
      AndroidSecureVault.saveSession(context, cookies, authUser, pageId, bundle)
      bundle
    }

  suspend fun signOut(context: Context): Result<Unit> =
    callNative {
      decodeEnvelope<JsonObject>(signOut())
      AndroidSecureVault.clearSession(context)
    }

  suspend fun getAccountInfo(): Result<AccountBundle> =
    callNative {
      decodeEnvelope(accountInfo())
    }

  suspend fun syncRotatedCookies(context: Context) {
    withContext(Dispatchers.IO) {
      runCatching {
        ensureLibraryLoaded()
        val updated = decodeNullableEnvelope<String>(takeRotatedCookies())
        if (!updated.isNullOrBlank()) {
          AndroidSecureVault.updateCookies(context, updated)
        }
      }
    }
  }

  suspend fun getLikedSongs(): Result<List<Track>> =
    callNative {
      decodeEnvelope(likedSongs())
    }

  suspend fun getLibrary(
    section: String,
    sort: LibrarySort? = null,
    continuation: String? = null,
  ): Result<LibraryPage> =
    callNative {
      decodeEnvelope(
        library(
          section,
          sort?.title.orEmpty(),
          sort?.token.orEmpty(),
          continuation.orEmpty(),
        )
      )
    }

  suspend fun getPlaylists(): Result<List<PlaylistCard>> =
    callNative {
      decodeEnvelope(playlists())
    }

  suspend fun getHistory(): Result<List<HistorySection>> =
    callNative {
      decodeEnvelope(history())
    }

  suspend fun removeHistoryItem(feedbackToken: String): Result<Unit> =
    callNative {
      decodeEnvelope<JsonObject>(removeFromHistory(feedbackToken))
    }

  suspend fun rate(videoId: String, rating: String): Result<Unit> =
    callNative {
      decodeEnvelope<JsonObject>(rateTrack(videoId, rating))
    }

  suspend fun subscribe(channelId: String, subscribed: Boolean): Result<Unit> =
    callNative {
      decodeEnvelope<JsonObject>(subscribeChannel(channelId, subscribed))
    }

  suspend fun reportPlayback(tracking: PlaybackTracking, playedSecs: Double): Result<Unit> =
    callNative {
      decodeEnvelope<JsonObject>(
        reportPlayback(tracking.playbackUrl, tracking.watchtimeUrl.orEmpty(), playedSecs)
      )
    }

  suspend fun getHome(chip: MoodChip? = null, continuation: String? = null): Result<HomePage> =
    callNative {
      decodeEnvelope(home(chip?.title.orEmpty(), chip?.params.orEmpty(), continuation.orEmpty()))
    }

  suspend fun getExplore(): Result<BrowsePage> = getBrowse("FEmusic_explore", null)

  suspend fun getBrowse(browseId: String, params: String? = null): Result<BrowsePage> =
    callNative {
      decodeEnvelope(browse(browseId, params.orEmpty()))
    }

  suspend fun getCollection(browseId: String): Result<CollectionPage> =
    callNative {
      decodeEnvelope(collection(browseId, ""))
    }

  suspend fun getCollectionContinuation(token: String): Result<CollectionContinuationPage> =
    callNative {
      decodeEnvelope(collection("", token))
    }

  suspend fun getArtist(browseId: String): Result<ArtistPage> =
    callNative {
      decodeEnvelope(artist(browseId))
    }

  suspend fun getSearch(
    query: String,
    filter: String = "",
    continuation: String? = null,
  ): Result<SearchResults> =
    callNative {
      decodeEnvelope(search(query, filter, continuation.orEmpty()))
    }

  suspend fun getSearchSuggestions(query: String): Result<SearchSuggestions> =
    callNative {
      decodeEnvelope(searchSuggestions(query))
    }

  suspend fun parseUrl(raw: String): YouTubeLinkTarget? =
    withContext(Dispatchers.IO) {
      runCatching {
        ensureLibraryLoaded()
        decodeNullableEnvelope<YouTubeLinkTarget>(parseYouTubeUrl(raw))
      }.getOrNull()
    }

  suspend fun getLinkTrack(videoId: String): Result<Track> =
    callNative {
      decodeEnvelope(resolveLinkTrack(videoId))
    }

  suspend fun getStream(videoId: String, preferOpus: Boolean = true): Result<ResolvedStream> =
    callNative {
      decodeEnvelope(resolveStream(videoId, preferOpus))
    }

  suspend fun getVideoStream(videoId: String): Result<ResolvedStream> =
    callNative {
      decodeEnvelope(resolveVideoStream(videoId))
    }

  suspend fun getWatchNext(videoId: String): Result<WatchNext> =
    callNative {
      decodeEnvelope(watchNext(videoId))
    }

  suspend fun getLyrics(
    browseId: String?,
    title: String,
    artist: String,
    album: String?,
    durationSecs: Double?,
    source: String,
  ): Result<Lyrics?> =
    withContext(Dispatchers.IO) {
      runCatching {
        ensureLibraryLoaded()
        decodeNullableEnvelope<Lyrics>(
          lyrics(
            browseId.orEmpty(),
            title,
            artist,
            album.orEmpty(),
            durationSecs ?: 0.0,
            source,
          )
        )
      }
    }

  suspend fun getRelated(browseId: String): Result<RelatedPage> =
    callNative {
      decodeEnvelope(related(browseId))
    }

  suspend fun getComments(token: String): Result<CommentsPage> =
    callNative {
      decodeEnvelope(comments(token))
    }

  private suspend inline fun <T> callNative(crossinline block: () -> T): Result<T> =
    withContext(Dispatchers.IO) {
      runCatching {
        ensureLibraryLoaded()
        block()
      }
    }

  internal inline fun <reified T> decodeEnvelope(raw: String): T {
    val root = json.parseToJsonElement(raw).jsonObject
    val ok = root["ok"]?.jsonPrimitive?.booleanOrNull == true
    if (!ok) {
      val message = root["error"]?.jsonPrimitive?.content ?: "Native core request failed"
      throw IllegalStateException(message)
    }
    val data = root["data"] ?: throw IllegalStateException("Missing payload from native core")
    return json.decodeFromJsonElement(data)
  }

  internal inline fun <reified T> decodeNullableEnvelope(raw: String): T? {
    val root = json.parseToJsonElement(raw).jsonObject
    val ok = root["ok"]?.jsonPrimitive?.booleanOrNull == true
    if (!ok) return null
    val data = root["data"] ?: return null
    if (data.toString() == "null") return null
    return json.decodeFromJsonElement(data)
  }
}
