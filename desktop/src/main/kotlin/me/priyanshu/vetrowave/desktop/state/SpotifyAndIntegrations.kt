package me.priyanshu.vetrowave.desktop.state

import com.music.bitchord.data.Http
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.listentogether.ApiError
import com.music.bitchord.data.listentogether.JoinRequest
import com.music.bitchord.data.listentogether.PartyActivity
import com.music.bitchord.data.listentogether.PartyMember
import com.music.bitchord.data.listentogether.PartyMembership
import com.music.bitchord.data.listentogether.PartyPlayback
import com.music.bitchord.data.listentogether.PartyQueue
import com.music.bitchord.data.listentogether.PartySnapshot
import com.music.bitchord.data.listentogether.PartyTrack
import com.music.bitchord.data.listentogether.ServerClock
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.spotify.SpotifyImportTrack
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyPlaylist
import com.my.kizzy.rpc.KizzyRPC
import com.my.kizzy.rpc.RpcImage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

@Serializable
data class PersistedImportedTrack(
    val videoId: String,
    val title: String,
    val artist: String = "",
    val albumName: String? = null,
    val durationText: String? = null,
    val thumbnailUrl: String? = null,
) {
    fun toSong(): Song = Song(
        videoId = videoId,
        title = title,
        artist = artist,
        albumName = albumName,
        durationText = durationText,
        thumbnailUrl = thumbnailUrl,
    )

    companion object {
        fun from(song: Song): PersistedImportedTrack = PersistedImportedTrack(
            videoId = song.videoId,
            title = song.title,
            artist = song.artist,
            albumName = song.albumName,
            durationText = song.durationText,
            thumbnailUrl = song.thumbnailUrl,
        )
    }
}

@Serializable
data class PersistedImportedPlaylist(
    val id: String,
    val title: String,
    val sourceLabel: String,
    val thumbnailUrl: String? = null,
    val tracks: List<PersistedImportedTrack> = emptyList(),
) {
    val songs: List<Song> get() = tracks.map { it.toSong() }
}

@Serializable
data class PersistedIntegrations(
    val spotifySpdcCookie: String = "",
    val spotifyBearerToken: String = "",
    val spotifyClientToken: String = "",
    val listenBrainzEnabled: Boolean = false,
    val listenBrainzToken: String = "",
    val listenBrainzPrimaryOnly: Boolean = false,
    val lastfmEnabled: Boolean = false,
    val lastfmUsername: String = "",
    val discordRpcEnabled: Boolean = false,
    val discordToken: String = "",
    val listenTogetherServerUrl: String = "",
    val listenTogetherNickname: String = "",
    val importedPlaylists: List<PersistedImportedPlaylist> = emptyList(),
)

object DesktopIntegrationsStore {
    private val file = File(DesktopSettings.homeDir, "desktop-integrations.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private var data: PersistedIntegrations = runCatching {
        if (file.isFile) json.decodeFromString<PersistedIntegrations>(file.readText())
        else PersistedIntegrations()
    }.getOrDefault(PersistedIntegrations())

    val spotifyConnected = MutableStateFlow(data.spotifySpdcCookie.isNotBlank() || data.spotifyBearerToken.isNotBlank())
    val spotifyBearerToken = MutableStateFlow(data.spotifyBearerToken)
    val spotifyClientToken = MutableStateFlow(data.spotifyClientToken)
    val listenBrainzEnabled = MutableStateFlow(data.listenBrainzEnabled)
    val listenBrainzToken = MutableStateFlow(data.listenBrainzToken)
    val listenBrainzPrimaryOnly = MutableStateFlow(data.listenBrainzPrimaryOnly)
    val lastfmEnabled = MutableStateFlow(data.lastfmEnabled)
    val lastfmUsername = MutableStateFlow(data.lastfmUsername)
    val discordRpcEnabled = MutableStateFlow(data.discordRpcEnabled)
    val discordToken = MutableStateFlow(data.discordToken)
    val listenTogetherServerUrl = MutableStateFlow(data.listenTogetherServerUrl)
    val listenTogetherNickname = MutableStateFlow(data.listenTogetherNickname)
    val importedPlaylists = MutableStateFlow(data.importedPlaylists)

    init {
        SpotifyLibrary.auth = SpotifyLibrary.Auth {
            val bearer = data.spotifyBearerToken.takeIf { it.isNotBlank() }
                ?: refreshSpotifyBearerFromSpdc(data.spotifySpdcCookie)
                ?: return@Auth null
            SpotifyLibrary.Tokens(
                bearer = bearer,
                clientToken = data.spotifyClientToken.takeIf { it.isNotBlank() },
            )
        }
    }

    @Synchronized
    private fun save(transform: (PersistedIntegrations) -> PersistedIntegrations) {
        data = transform(data)
        runCatching { file.writeText(json.encodeToString(data)) }
    }

    fun setSpotifyCredentials(spdc: String, bearer: String, clientToken: String) = save {
        val cleanSpdc = spdc.trim()
        val cleanBearer = bearer.trim()
        val cleanClient = clientToken.trim()
        spotifyBearerToken.value = cleanBearer
        spotifyClientToken.value = cleanClient
        spotifyConnected.value = cleanSpdc.isNotBlank() || cleanBearer.isNotBlank()
        it.copy(
            spotifySpdcCookie = cleanSpdc,
            spotifyBearerToken = cleanBearer,
            spotifyClientToken = cleanClient,
        )
    }

    fun disconnectSpotify() = save {
        spotifyBearerToken.value = ""
        spotifyClientToken.value = ""
        spotifyConnected.value = false
        it.copy(spotifySpdcCookie = "", spotifyBearerToken = "", spotifyClientToken = "")
    }

    fun setListenBrainz(enabled: Boolean, token: String, primaryOnly: Boolean = listenBrainzPrimaryOnly.value) = save {
        val cleanTok = token.trim()
        listenBrainzEnabled.value = enabled && cleanTok.isNotBlank()
        listenBrainzToken.value = cleanTok
        listenBrainzPrimaryOnly.value = primaryOnly
        it.copy(
            listenBrainzEnabled = listenBrainzEnabled.value,
            listenBrainzToken = cleanTok,
            listenBrainzPrimaryOnly = primaryOnly,
        )
    }

    fun setLastfm(enabled: Boolean, username: String) = save {
        lastfmEnabled.value = enabled && username.isNotBlank()
        lastfmUsername.value = username.trim()
        it.copy(lastfmEnabled = lastfmEnabled.value, lastfmUsername = lastfmUsername.value)
    }

    fun setDiscord(enabled: Boolean, token: String) = save {
        discordRpcEnabled.value = enabled && token.isNotBlank()
        discordToken.value = token.trim()
        it.copy(discordRpcEnabled = discordRpcEnabled.value, discordToken = discordToken.value)
    }

    fun setListenTogetherConfig(serverUrl: String, nickname: String) = save {
        listenTogetherServerUrl.value = serverUrl.trim()
        listenTogetherNickname.value = nickname.trim()
        it.copy(listenTogetherServerUrl = listenTogetherServerUrl.value, listenTogetherNickname = listenTogetherNickname.value)
    }

    fun saveImportedPlaylist(playlist: PersistedImportedPlaylist) = save {
        val updated = (listOf(playlist) + it.importedPlaylists.filterNot { p -> p.id == playlist.id }).take(40)
        importedPlaylists.value = updated
        it.copy(importedPlaylists = updated)
    }

    fun deleteImportedPlaylist(id: String) = save {
        val updated = it.importedPlaylists.filterNot { p -> p.id == id }
        importedPlaylists.value = updated
        it.copy(importedPlaylists = updated)
    }

    private fun refreshSpotifyBearerFromSpdc(spdc: String): String? {
        if (spdc.isBlank()) return null
        return runCatching {
            val req = Request.Builder()
                .url("https://open.spotify.com/get_access_token?reason=transport&productType=web_player")
                .header("Cookie", "sp_dc=$spdc")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
                .build()
            Http.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body.string()
                val token = json.parseToJsonElement(body).jsonObject["accessToken"]?.jsonPrimitive?.content
                if (!token.isNullOrBlank()) {
                    setSpotifyCredentials(spdc, token, data.spotifyClientToken)
                }
                token
            }
        }.getOrNull()
    }
}

/**
 * Interactive Spotify Web Player sign-in helper for Windows Desktop via Chrome/Edge/Brave CDP.
 * Launches `--app=https://accounts.spotify.com/login?...` and harvests `sp_dc` + live web-player
 * accessToken once Spotify opens `open.spotify.com`.
 */
object DesktopSpotifyAuth {
    private const val SPOTIFY_LOGIN_URL =
        "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
    private val json = Json { ignoreUnknownKeys = true }
    private val http = java.net.http.HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build()

    sealed interface AuthResult {
        data class Success(val spdc: String, val bearer: String) : AuthResult
        data object Cancelled : AuthResult
        data class Failed(val reason: String) : AuthResult
    }

    suspend fun connectSpotify(
        profileParentDir: File,
        onStatus: (String) -> Unit,
    ): AuthResult = withContext(Dispatchers.IO) {
        val browser = GoogleDesktopAuth.locateBrowserExecutable()
            ?: return@withContext AuthResult.Failed("No Chrome, Edge, or Brave found on this PC.")
        val port = runCatching { ServerSocket(0).use { it.localPort } }.getOrElse {
            return@withContext AuthResult.Failed("Could not allocate local auth port.")
        }
        val profileDir = File(profileParentDir, "spotify-auth-$port").apply { mkdirs() }
        val cmd = listOf(
            browser,
            "--app=$SPOTIFY_LOGIN_URL",
            "--user-data-dir=${profileDir.absolutePath}",
            "--remote-debugging-port=$port",
            "--remote-allow-origins=*",
            "--window-size=520,760",
            "--new-window",
            "--no-first-run",
            "--no-default-browser-check",
        )
        val process = runCatching {
            ProcessBuilder(cmd).redirectErrorStream(true).start()
        }.getOrElse { err ->
            runCatching { profileDir.deleteRecursively() }
            return@withContext AuthResult.Failed("Failed to launch Spotify login: ${err.message}")
        }

        onStatus("Complete Spotify Sign-In in the opened window...")
        try {
            val deadlineMs = System.currentTimeMillis() + 5 * 60_000L
            while (coroutineContext.isActive && System.currentTimeMillis() < deadlineMs) {
                if (!process.isAlive) {
                    return@withContext AuthResult.Cancelled
                }
                val spdc = runCatching { pollSpdcCookie(port) }.getOrNull()
                if (!spdc.isNullOrBlank()) {
                    onStatus("Fetching Spotify web session token...")
                    val bearer = fetchBearerInBrowser(port).orEmpty()
                    runCatching { closeCdp(port) }
                    delay(180L)
                    runCatching { process.destroyForcibly() }
                    return@withContext AuthResult.Success(spdc = spdc, bearer = bearer)
                }
                delay(700L)
            }
            runCatching { process.destroyForcibly() }
            AuthResult.Failed("Spotify Sign-In timed out.")
        } finally {
            if (process.isAlive) runCatching { process.destroyForcibly() }
            runCatching { profileDir.deleteRecursively() }
        }
    }

    private fun pollSpdcCookie(port: Int): String? {
        val req = HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:$port/json")).timeout(Duration.ofSeconds(2)).GET().build()
        val resp = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (resp.statusCode() != 200) return null
        val page = json.parseToJsonElement(resp.body()).jsonArray.firstOrNull {
            val obj = it.jsonObject
            obj["type"]?.jsonPrimitive?.content == "page" && obj["url"]?.jsonPrimitive?.content.orEmpty().startsWith("https://open.spotify.com")
        }?.jsonObject ?: return null
        val wsUrl = page["webSocketDebuggerUrl"]?.jsonPrimitive?.content ?: return null
        val reply = cdp(wsUrl, """{"id":1,"method":"Network.getAllCookies"}""") ?: return null
        val cookies = json.parseToJsonElement(reply).jsonObject["result"]?.jsonObject?.get("cookies")?.jsonArray ?: return null
        for (el in cookies) {
            val o = el.jsonObject
            if (o["domain"]?.jsonPrimitive?.content.orEmpty().contains("spotify.com") &&
                o["name"]?.jsonPrimitive?.content == "sp_dc"
            ) {
                val valStr = o["value"]?.jsonPrimitive?.content.orEmpty()
                if (valStr.isNotBlank()) return valStr
            }
        }
        return null
    }

    private fun fetchBearerInBrowser(port: Int): String? {
        val req = HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:$port/json")).timeout(Duration.ofSeconds(2)).GET().build()
        val resp = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (resp.statusCode() != 200) return null
        val page = json.parseToJsonElement(resp.body()).jsonArray.firstOrNull {
            val obj = it.jsonObject
            obj["type"]?.jsonPrimitive?.content == "page" && obj["webSocketDebuggerUrl"]?.jsonPrimitive?.content?.isNotBlank() == true
        }?.jsonObject ?: return null
        val wsUrl = page["webSocketDebuggerUrl"]?.jsonPrimitive?.content ?: return null
        val js = """fetch('/get_access_token?reason=transport&productType=web_player',{credentials:'include'}).then(r=>r.json()).then(d=>d.accessToken||'').catch(()=>'')"""
        val payload = """{"id":3,"method":"Runtime.evaluate","params":{"expression":${Json.encodeToString(js)},"awaitPromise":true,"returnByValue":true}}"""
        val reply = cdp(wsUrl, payload) ?: return null
        return runCatching {
            json.parseToJsonElement(reply).jsonObject["result"]?.jsonObject?.get("result")?.jsonObject?.get("value")?.jsonPrimitive?.content
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun closeCdp(port: Int) {
        val req = HttpRequest.newBuilder().uri(URI.create("http://127.0.0.1:$port/json/version")).timeout(Duration.ofSeconds(1)).GET().build()
        val resp = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (resp.statusCode() != 200) return
        val wsUrl = json.parseToJsonElement(resp.body()).jsonObject["webSocketDebuggerUrl"]?.jsonPrimitive?.content ?: return
        cdp(wsUrl, """{"id":2,"method":"Browser.close"}""")
    }

    private fun cdp(wsUrl: String, payload: String): String? {
        val future = CompletableFuture<String?>()
        val buf = StringBuilder()
        val ws = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(2)).buildAsync(
            URI.create(wsUrl),
            object : WebSocket.Listener {
                override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                    buf.append(data)
                    if (last) future.complete(buf.toString()) else webSocket.request(1)
                    return null
                }
                override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*>? = null
                override fun onError(webSocket: WebSocket, error: Throwable) { future.complete(null) }
            },
        ).get(2, TimeUnit.SECONDS)
        return try {
            ws.sendText(payload, true).get(2, TimeUnit.SECONDS)
            ws.request(1)
            future.get(4, TimeUnit.SECONDS)
        } finally {
            runCatching { ws.sendClose(WebSocket.NORMAL_CLOSURE, "done") }
        }
    }
}

/**
 * Multi-platform playlist link importer (Spotify, YouTube Music, YouTube, Apple Music).
 */
object DesktopPlaylistImporter {
    data class ImportedPlaylistResult(
        val title: String,
        val sourceLabel: String,
        val songs: List<Song>,
        val unmatchedCount: Int,
        val directYoutubeBrowseId: String? = null,
    )

    suspend fun importFromLink(
        rawLink: String,
        languageHint: String? = null,
        onStatus: (String) -> Unit,
    ): ImportedPlaylistResult = withContext(Dispatchers.IO) {
        val link = rawLink.trim()
        if (link.isBlank()) error("Paste a playlist URL first.")

        // 1. Spotify playlist URL or spotify:playlist:...
        val spotifyId = SpotifyImporter.extractPlaylistId(link)
        if (spotifyId != null) {
            onStatus("Fetching Spotify playlist tracks...")
            val (title, tracks) = SpotifyImporter.fetchPlaylistTracks(spotifyId)
            onStatus("Matching ${tracks.size} Spotify songs on YouTube Music...")
            val (songs, unmatched) = SpotifyImporter.resolveToSongs(tracks, languageHint) { done, total ->
                onStatus("Matching $done / $total songs...")
            }
            if (songs.isEmpty()) error("No playable tracks matched from \"$title\".")
            return@withContext ImportedPlaylistResult(
                title = title,
                sourceLabel = "Spotify Import",
                songs = songs,
                unmatchedCount = unmatched.size,
            )
        }

        val uri = runCatching { URI(link) }.getOrNull() ?: error("Unsupported or invalid playlist link.")
        val host = uri.host?.lowercase().orEmpty()

        // 2. YouTube / YouTube Music playlist URL (?list=...)
        if (host.contains("youtube.com") || host.contains("youtu.be")) {
            val listParam = uri.rawQuery.orEmpty().split('&')
                .firstOrNull { it.startsWith("list=") }
                ?.substringAfter("list=")
                ?.substringBefore('&')
                ?.trim()
                .orEmpty()
            if (listParam.isNotBlank()) {
                onStatus("Loading YouTube playlist...")
                val browseId = if (listParam.startsWith("VL")) listParam else "VL$listParam"
                val page = YtMusicRepository.browseSongs(browseId).getOrThrow()
                if (page.songs.isEmpty()) error("Playlist is empty or private.")
                return@withContext ImportedPlaylistResult(
                    title = page.header?.title?.ifBlank { "YouTube Playlist" } ?: "YouTube Playlist",
                    sourceLabel = "YouTube Import",
                    songs = page.songs,
                    unmatchedCount = 0,
                    directYoutubeBrowseId = browseId,
                )
            }
        }

        // 3. Apple Music playlist link (https://music.apple.com/.../playlist/...)
        if (host.contains("music.apple.com")) {
            onStatus("Fetching Apple Music playlist...")
            val req = Request.Builder()
                .url(link)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36")
                .build()
            val html = Http.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Apple Music returned HTTP ${resp.code}")
                resp.body.string()
            }
            val doc = Jsoup.parse(html)
            val title = doc.selectFirst("meta[property=og:title]")?.attr("content")
                ?.substringBefore(" - Apple Music")
                ?.trim()
                ?.ifBlank { null }
                ?: doc.title().substringBefore(" - Apple Music").ifBlank { "Apple Music Playlist" }

            val extracted = mutableListOf<SpotifyImportTrack>()
            // Parse server-rendered song rows / metadata descriptions
            doc.select("[data-testid=track-title], .songs-list-row__song-name").forEach { el ->
                val row = el.closest(".songs-list-row") ?: el.parent()?.parent()
                val tName = el.text().trim()
                val artist = row?.selectFirst(".songs-list-row__by-line, [data-testid=track-artist]")?.text()?.trim().orEmpty()
                if (tName.isNotBlank()) extracted += SpotifyImportTrack(tName, artist)
            }
            // Fallback JSON-LD / schema.org MusicPlaylist
            if (extracted.isEmpty()) {
                val relaxedJson = Json { ignoreUnknownKeys = true }
                doc.select("script[type=application/ld+json]").forEach { script ->
                    runCatching {
                        val obj = relaxedJson.parseToJsonElement(script.data()).jsonObject
                        obj["track"]?.jsonArray?.forEach { tEl ->
                            val tObj = tEl.jsonObject
                            val tName = tObj["name"]?.jsonPrimitive?.content.orEmpty()
                            val aName = tObj["byArtist"]?.jsonArray?.joinToString(", ") {
                                it.jsonObject["name"]?.jsonPrimitive?.content.orEmpty()
                            } ?: ""
                            if (tName.isNotBlank()) extracted += SpotifyImportTrack(tName, aName)
                        }
                    }
                }
            }
            if (extracted.isEmpty()) error("Could not read public tracks from that Apple Music link.")
            onStatus("Matching ${extracted.size} Apple Music tracks...")
            val (songs, unmatched) = SpotifyImporter.resolveToSongs(extracted.take(120), languageHint) { done, total ->
                onStatus("Matching $done / $total songs...")
            }
            if (songs.isEmpty()) error("No matching tracks found on YouTube Music.")
            return@withContext ImportedPlaylistResult(
                title = title,
                sourceLabel = "Apple Music Import",
                songs = songs,
                unmatchedCount = unmatched.size,
            )
        }

        error("Supported links: Spotify playlist URLs, YouTube Music playlists, and Apple Music playlists.")
    }
}

/**
 * Listen Together real-time party client for VetroWave Desktop.
 * Speaks the identical HTTP + WebSocket protocol with BitChord & VetroWave mobile devices.
 */
object DesktopListenTogether {
    const val DEFAULT_SERVER = "https://bitchord-listen-together.onrender.com"

    enum class Connection { OFFLINE, CONNECTING, LIVE }
    enum class ServerHealth { UNKNOWN, CHECKING, ONLINE, OFFLINE }

    data class State(
        val code: String? = null,
        val you: PartyMember? = null,
        val members: List<PartyMember> = emptyList(),
        val maxMembers: Int = 5,
        val hostOnlyControl: Boolean = false,
        val playback: PartyPlayback = PartyPlayback(),
        val queue: PartyQueue = PartyQueue(),
        val connection: Connection = Connection.OFFLINE,
        val clockSynced: Boolean = false,
        val roundTripMs: Long = 0L,
        val error: String? = null,
    ) {
        val inParty: Boolean get() = code != null
        val controlsLocked: Boolean get() = inParty && hostOnlyControl && you?.isHost != true
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val clock = ServerClock { System.nanoTime() / 1_000_000L }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val http = HttpClient(OkHttp) {
        engine {
            preconfigured = Http.transportClient.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout)
        install(WebSockets)
        expectSuccess = false
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _activity = MutableStateFlow<List<PartyActivity>>(emptyList())
    val activity: StateFlow<List<PartyActivity>> = _activity.asStateFlow()

    private val _serverHealth = MutableStateFlow(ServerHealth.UNKNOWN)
    val serverHealth: StateFlow<ServerHealth> = _serverHealth.asStateFlow()

    @Volatile private var token: String? = null
    @Volatile private var activeBase: String? = null
    @Volatile private var session: DefaultClientWebSocketSession? = null
    private var socketJob: Job? = null

    private fun serverBase(): String =
        DesktopIntegrationsStore.listenTogetherServerUrl.value
            .trim()
            .trimEnd('/')
            .ifBlank { DEFAULT_SERVER }

    private fun devicePseudonym(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("vetrowave-desktop-$raw".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun probeHealth() {
        scope.launch {
            _serverHealth.value = ServerHealth.CHECKING
            val ok = runCatching {
                val resp = http.get("${serverBase()}/healthz")
                resp.status.isSuccess()
            }.getOrDefault(false)
            _serverHealth.value = if (ok) ServerHealth.ONLINE else ServerHealth.OFFLINE
        }
    }

    suspend fun createParty(displayName: String, avatarUrl: String?, maxMembers: Int = 5): Result<String> =
        mutex.withLock {
            runCatching {
                val base = serverBase()
                val name = displayName.trim().ifBlank { "VetroWave Desktop" }
                val userId = devicePseudonym(name)
                val deviceId = devicePseudonym(System.getProperty("user.name").orEmpty() + "-pc")
                val bodyJson = json.encodeToString(
                    JoinRequest.serializer(),
                    JoinRequest(userId, deviceId, name, avatarUrl, maxMembers, DesktopSettings.autoplay.value),
                )
                val resp = http.post("$base/api/parties") {
                    contentType(ContentType.Application.Json)
                    setBody(bodyJson)
                }
                val raw = resp.bodyAsText()
                if (!resp.status.isSuccess()) {
                    val err = runCatching { json.decodeFromString(ApiError.serializer(), raw).message }.getOrNull()
                    error(err?.ifBlank { null } ?: "Server refused (${resp.status.value})")
                }
                val membership = json.decodeFromString(PartyMembership.serializer(), raw)
                activeBase = base
                token = membership.token
                clock.reset()
                _state.value = State(
                    code = membership.code,
                    you = membership.you,
                    members = membership.party.members,
                    maxMembers = membership.party.maxMembers,
                    hostOnlyControl = membership.party.hostOnlyControl,
                    playback = membership.party.playback,
                    queue = membership.party.queue,
                    connection = Connection.CONNECTING,
                )
                connectSocket()
                membership.code
            }.onFailure { err ->
                _state.update { it.copy(error = err.message ?: "Failed to create party") }
            }
        }

    suspend fun joinParty(code: String, displayName: String, avatarUrl: String?): Result<String> =
        mutex.withLock {
            runCatching {
                val cleaned = code.filter { it.isLetterOrDigit() }.uppercase()
                if (cleaned.length != 6) error("Enter a 6-character party code.")
                val base = serverBase()
                val name = displayName.trim().ifBlank { "VetroWave Desktop" }
                val userId = devicePseudonym(name)
                val deviceId = devicePseudonym(System.getProperty("user.name").orEmpty() + "-pc")
                val bodyJson = json.encodeToString(
                    JoinRequest.serializer(),
                    JoinRequest(userId, deviceId, name, avatarUrl),
                )
                val resp = http.post("$base/api/parties/$cleaned/join") {
                    contentType(ContentType.Application.Json)
                    setBody(bodyJson)
                }
                val raw = resp.bodyAsText()
                if (!resp.status.isSuccess()) {
                    val err = runCatching { json.decodeFromString(ApiError.serializer(), raw).message }.getOrNull()
                    error(err?.ifBlank { null } ?: "Could not join ($cleaned)")
                }
                val membership = json.decodeFromString(PartyMembership.serializer(), raw)
                activeBase = base
                token = membership.token
                clock.reset()
                _state.value = State(
                    code = membership.code,
                    you = membership.you,
                    members = membership.party.members,
                    maxMembers = membership.party.maxMembers,
                    hostOnlyControl = membership.party.hostOnlyControl,
                    playback = membership.party.playback,
                    queue = membership.party.queue,
                    connection = Connection.CONNECTING,
                )
                connectSocket()
                membership.code
            }.onFailure { err ->
                _state.update { it.copy(error = err.message ?: "Failed to join party") }
            }
        }

    suspend fun leaveParty() = mutex.withLock {
        val c = _state.value.code
        val t = token
        val base = activeBase ?: serverBase()
        socketJob?.cancel()
        socketJob = null
        session = null
        token = null
        activeBase = null
        clock.reset()
        _state.value = State()
        _activity.value = emptyList()
        if (!c.isNullOrBlank() && !t.isNullOrBlank()) {
            scope.launch {
                runCatching {
                    http.post("$base/api/parties/$c/leave") { header("Authorization", "Bearer $t") }
                }
            }
        }
    }

    fun play(positionMs: Long? = null) = control("play") { positionMs?.let { put("positionMs", it) } }
    fun pause(positionMs: Long? = null) = control("pause") { positionMs?.let { put("positionMs", it) } }
    fun seek(positionMs: Long) = control("seek") { put("positionMs", positionMs) }
    fun next() = control("next") {}
    fun previous() = control("previous") {}
    fun setHostOnlyControl(enabled: Boolean) = control("setHostOnlyControl") { put("enabled", enabled) }
    fun setTrack(song: Song, positionMs: Long = 0L, isPlaying: Boolean = true) = control("setTrack") {
        val pt = PartyTrack(
            videoId = song.videoId,
            title = song.title,
            artist = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            durationMs = song.durationMillis().takeIf { it > 0L },
        )
        put("track", json.encodeToJsonElement(PartyTrack.serializer(), pt))
        put("positionMs", positionMs)
        put("isPlaying", isPlaying)
    }

    fun partyPositionMs(): Long? {
        val pb = _state.value.playback
        val track = pb.track ?: return null
        if (!pb.isPlaying) return pb.positionMs
        val serverNow = clock.serverNowMs() ?: return pb.effectivePositionMs
        val elapsed = (serverNow - pb.anchorMs).coerceAtLeast(0L)
        val pos = pb.positionMs + elapsed
        val dur = track.durationMs
        return if (dur != null) minOf(pos, dur) else pos
    }

    private fun control(action: String, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
        val frame = buildJsonObject {
            put("type", "control")
            put("action", action)
            body()
        }
        val live = session ?: return
        scope.launch { runCatching { live.send(Frame.Text(frame.toString())) } }
    }

    private fun connectSocket() {
        socketJob?.cancel()
        socketJob = scope.launch {
            var backoffMs = 1_000L
            while (coroutineContext.isActive) {
                val code = _state.value.code ?: return@launch
                val t = token ?: return@launch
                val httpUrl = activeBase ?: serverBase()
                val wsUrl = httpUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
                try {
                    _state.update { it.copy(connection = Connection.CONNECTING) }
                    http.webSocket(
                        urlString = "$wsUrl/ws/parties/$code",
                        request = { header("Authorization", "Bearer $t") },
                    ) {
                        session = this
                        backoffMs = 1_000L
                        _state.update { it.copy(connection = Connection.LIVE, error = null) }
                        launch {
                            repeat(4) {
                                sendPing(this@webSocket)
                                delay(300L)
                            }
                            while (isActive) {
                                delay(10_000L)
                                sendPing(this@webSocket)
                            }
                        }
                        for (frame in incoming) {
                            if (frame is Frame.Text) handleFrame(frame.readText())
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Retry with jitter
                } finally {
                    session = null
                }
                if (!coroutineContext.isActive || _state.value.code == null) return@launch
                _state.update { it.copy(connection = Connection.CONNECTING, clockSynced = false) }
                clock.reset()
                delay(backoffMs / 2 + Random.nextLong(backoffMs + 1))
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private suspend fun sendPing(ws: DefaultClientWebSocketSession) {
        val frame = buildJsonObject {
            put("type", "ping")
            put("clientMs", clock.nowMs())
        }
        runCatching { ws.send(Frame.Text(frame.toString())) }
    }

    private fun handleFrame(raw: String) {
        val received = clock.nowMs()
        val frame = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        when (frame["type"]?.jsonPrimitive?.content) {
            "welcome" -> {
                val party = frame["party"]?.let { runCatching { json.decodeFromJsonElement(PartySnapshot.serializer(), it) }.getOrNull() } ?: return
                val you = frame["you"]?.let { runCatching { json.decodeFromJsonElement(PartyMember.serializer(), it) }.getOrNull() }
                _state.update {
                    it.copy(
                        code = party.code,
                        you = you ?: it.you,
                        members = party.members,
                        maxMembers = party.maxMembers,
                        hostOnlyControl = party.hostOnlyControl,
                        playback = party.playback,
                        queue = party.queue,
                        connection = Connection.LIVE,
                        error = null,
                    )
                }
            }
            "pong" -> {
                val sent = frame["clientMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: return
                val srv = frame["serverMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: return
                clock.record(sent, srv, received)
                _state.update { it.copy(clockSynced = clock.synced, roundTripMs = clock.roundTripMs) }
            }
            "state" -> {
                val pb = frame["playback"]?.let { runCatching { json.decodeFromJsonElement(PartyPlayback.serializer(), it) }.getOrNull() } ?: return
                if (pb.seq < _state.value.playback.seq) return
                _state.update { it.copy(playback = pb) }
                if (pb.queueSeq != _state.value.queue.seq) {
                    val live = session ?: return
                    scope.launch { runCatching { live.send(Frame.Text("""{"type":"syncQueue"}""")) } }
                }
            }
            "queue" -> {
                val q = frame["queue"]?.let { runCatching { json.decodeFromJsonElement(PartyQueue.serializer(), it) }.getOrNull() } ?: return
                if (q.seq < _state.value.queue.seq) return
                _state.update { it.copy(queue = q) }
            }
            "members" -> {
                val list = frame["members"]?.let {
                    runCatching { json.decodeFromJsonElement(ListSerializer(PartyMember.serializer()), it) }.getOrNull()
                } ?: return
                val maxM = frame["maxMembers"]?.jsonPrimitive?.content?.toIntOrNull() ?: _state.value.maxMembers
                val hostOnly = frame["hostOnlyControl"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: _state.value.hostOnlyControl
                _state.update { curr ->
                    curr.copy(
                        members = list,
                        maxMembers = maxM,
                        hostOnlyControl = hostOnly,
                        you = curr.you?.let { m -> list.firstOrNull { it.memberId == m.memberId } } ?: curr.you,
                    )
                }
            }
            "activity" -> {
                val act = frame["action"]?.jsonPrimitive?.content ?: return
                val by = frame["by"]?.jsonPrimitive?.content ?: return
                val detail = frame["detail"]?.jsonPrimitive?.content.orEmpty()
                _activity.update { (listOf(PartyActivity(act, by, received, detail)) + it).take(50) }
            }
            "error" -> {
                val msg = frame["message"]?.jsonPrimitive?.content
                _state.update { it.copy(error = msg) }
            }
            "bye" -> {
                scope.launch { leaveParty() }
            }
        }
    }
}

/**
 * ListenBrainz & Discord Rich Presence desktop dispatchers using `:shared`'s `KizzyRPC` and `Http.client`.
 */
object DesktopScrobbleAndPresence {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private var rpc: KizzyRPC? = null
    private var lastTrackKey: String? = null

    fun submitListenBrainz(song: Song, nowPlaying: Boolean) {
        if (!DesktopIntegrationsStore.listenBrainzEnabled.value) return
        val token = DesktopIntegrationsStore.listenBrainzToken.value.trim()
        if (token.isBlank()) return
        val artist = if (DesktopIntegrationsStore.listenBrainzPrimaryOnly.value) {
            song.artist.split(',', '&', ';').firstOrNull()?.trim().orEmpty().ifBlank { song.artist }
        } else {
            song.artist
        }
        val payload = buildJsonObject {
            put("listen_type", if (nowPlaying) "playing_now" else "single")
            put(
                "payload",
                kotlinx.serialization.json.buildJsonArray {
                    add(
                        buildJsonObject {
                            if (!nowPlaying) put("listened_at", System.currentTimeMillis() / 1000L)
                            put(
                                "track_metadata",
                                buildJsonObject {
                                    put("artist_name", artist)
                                    put("track_name", song.title)
                                    song.albumName?.takeIf { it.isNotBlank() }?.let { put("release_name", it) }
                                },
                            )
                        },
                    )
                },
            )
        }
        val req = Request.Builder()
            .url("https://api.listenbrainz.org/1/submit-listens")
            .header("Authorization", "Token $token")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        runCatching { Http.client.newCall(req).execute().close() }
    }

    suspend fun updateDiscordPresence(song: Song?, isPlaying: Boolean) = withContext(Dispatchers.IO) {
        if (!DesktopIntegrationsStore.discordRpcEnabled.value) {
            rpc?.closeRPC()
            rpc = null
            lastTrackKey = null
            return@withContext
        }
        val token = DesktopIntegrationsStore.discordToken.value.trim()
        if (token.isBlank()) return@withContext
        if (song == null || !isPlaying) {
            lastTrackKey = null
            return@withContext
        }
        val key = "${song.videoId}:$isPlaying"
        if (lastTrackKey == key) return@withContext
        lastTrackKey = key
        runCatching {
            val client = rpc ?: KizzyRPC(token).also { rpc = it }
            val dur = song.durationMillis()
            val now = System.currentTimeMillis()
            client.setActivity(
                name = "VetroWave",
                state = song.artist,
                details = song.title,
                largeImage = song.thumbnailUrl?.let { RpcImage.ExternalImage(it) },
                smallImage = null,
                startTime = if (dur > 0L) now else null,
                endTime = if (dur > 0L) now + dur else null,
                type = KizzyRPC.Type.LISTENING,
            )
        }
    }
}
