package me.kasvith.ytms.android.ui

import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kasvith.ytms.android.auth.AndroidSecureVault
import me.kasvith.ytms.android.auth.GoogleSignInDialog
import me.kasvith.ytms.android.bridge.NativeCore
import me.kasvith.ytms.android.model.AccountBundle
import me.kasvith.ytms.android.model.ArtistPage
import me.kasvith.ytms.android.model.BrowseButton
import me.kasvith.ytms.android.model.BrowsePage
import me.kasvith.ytms.android.model.CollectionPage
import me.kasvith.ytms.android.model.CommentsPage
import me.kasvith.ytms.android.model.HistorySection
import me.kasvith.ytms.android.model.HomePage
import me.kasvith.ytms.android.model.LibraryPage
import me.kasvith.ytms.android.model.LibrarySort
import me.kasvith.ytms.android.model.Lyrics
import me.kasvith.ytms.android.model.MoodChip
import me.kasvith.ytms.android.model.RelatedPage
import me.kasvith.ytms.android.model.SearchResults
import me.kasvith.ytms.android.model.SearchSuggestions
import me.kasvith.ytms.android.model.SeeAll
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.model.YouTubeLinkTarget
import me.kasvith.ytms.android.offline.DownloadRepository
import me.kasvith.ytms.android.offline.DownloadStatus
import me.kasvith.ytms.android.player.PlayerController
import me.kasvith.ytms.android.ui.components.LiquidGlassBackdrop
import me.kasvith.ytms.android.ui.components.LiquidGlassContainer
import me.kasvith.ytms.android.ui.player.FloatingGlassMiniPlayer
import me.kasvith.ytms.android.ui.player.NowPlayingFullScreen
import me.kasvith.ytms.android.ui.player.NowPlayingTab
import me.kasvith.ytms.android.ui.screens.AccountSheetDialog
import me.kasvith.ytms.android.ui.screens.AppearanceSettingsDialog
import me.kasvith.ytms.android.ui.screens.ArtistDetailScreen
import me.kasvith.ytms.android.ui.screens.BrowseDetailScreen
import me.kasvith.ytms.android.ui.screens.CollectionDetailScreen
import me.kasvith.ytms.android.ui.screens.ExploreFeedScreen
import me.kasvith.ytms.android.ui.screens.HomeFeedScreen
import me.kasvith.ytms.android.ui.screens.LibraryScreen
import me.kasvith.ytms.android.ui.screens.LibraryTabSection
import me.kasvith.ytms.android.ui.screens.SearchFeedScreen
import me.kasvith.ytms.android.ui.theme.AppCustomSettings
import me.kasvith.ytms.android.ui.theme.AppSettingsStore
import me.kasvith.ytms.android.ui.theme.LocalVetroTheme
import me.kasvith.ytms.android.ui.theme.ResolvedThemeVisuals
import me.kasvith.ytms.android.ui.theme.ThemePalette
import me.kasvith.ytms.android.ui.theme.extractPaletteFromArtworkUrl

enum class TopTab(val label: String, val icon: ImageVector) {
  Home("Home", Icons.Rounded.Home),
  Explore("Explore", Icons.Rounded.Explore),
  Library("Library", Icons.Rounded.LibraryMusic),
  Search("Search", Icons.Rounded.Search),
}

sealed interface DetailRoute {
  data class Collection(val browseId: String) : DetailRoute

  data class Artist(val browseId: String) : DetailRoute

  data class Browse(val browseId: String, val params: String?, val title: String) : DetailRoute
}

@Composable
fun YtmsApp(onThemeDarkChanged: (Boolean) -> Unit = {}) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val player = remember(context) { PlayerController.get(context) }
  val playbackState by player.state.collectAsStateWithLifecycle()
  val mediaPlayer by player.mediaPlayerFlow.collectAsStateWithLifecycle()
  val downloadsMap by DownloadRepository.entries.collectAsStateWithLifecycle()

  // Appearance & Customizations
  var customSettings by remember { mutableStateOf(AppSettingsStore.load(context)) }
  var albumPalette by remember { mutableStateOf<ThemePalette?>(null) }
  var showAppearanceDialog by remember { mutableStateOf(false) }

  val themeVisuals = remember(customSettings, albumPalette) {
    ResolvedThemeVisuals.build(customSettings, albumPalette)
  }

  LaunchedEffect(themeVisuals.isDark) {
    onThemeDarkChanged(themeVisuals.isDark)
  }

  LaunchedEffect(customSettings.autoplay, customSettings.preferOpus) {
    player.setPreferences(customSettings.autoplay, customSettings.preferOpus)
  }

  val playingArtUrl = playbackState.currentTrack?.bestArtUrl()
  LaunchedEffect(playingArtUrl, customSettings.followAlbumArt, customSettings.presetId) {
    val wantsAlbum = customSettings.followAlbumArt || customSettings.presetId == "album-art"
    if (!wantsAlbum || playingArtUrl.isNullOrBlank()) {
      if (playingArtUrl.isNullOrBlank()) albumPalette = null
    } else {
      albumPalette = extractPaletteFromArtworkUrl(context, playingArtUrl)
    }
  }

  fun updateSettings(next: AppCustomSettings) {
    customSettings = next
    AppSettingsStore.save(context, next)
  }

  var activeTab by remember { mutableStateOf(TopTab.Home) }
  val backStack = remember { mutableStateListOf<DetailRoute>() }
  var nowPlayingExpanded by remember { mutableStateOf(false) }
  var nowPlayingTab by remember { mutableStateOf(NowPlayingTab.UpNext) }

  // Auth & Vault state
  var accountBundle by remember { mutableStateOf<AccountBundle?>(null) }
  var activePageId by remember { mutableStateOf<String?>(null) }
  var isAuthBusy by remember { mutableStateOf(false) }
  var authError by remember { mutableStateOf<String?>(null) }
  var showSignInDialog by remember { mutableStateOf(false) }
  var showAccountSheet by remember { mutableStateOf(false) }

  // Now Playing extra tabs state
  var lyricsData by remember { mutableStateOf<Lyrics?>(null) }
  var lyricsLoading by remember { mutableStateOf(false) }
  var commentsData by remember { mutableStateOf<CommentsPage?>(null) }
  var commentsLoading by remember { mutableStateOf(false) }
  var commentsLoadingMore by remember { mutableStateOf(false) }
  var relatedData by remember { mutableStateOf<RelatedPage?>(null) }
  var relatedLoading by remember { mutableStateOf(false) }

  // Home state
  var homePage by remember { mutableStateOf<HomePage?>(null) }
  var homeChip by remember { mutableStateOf<MoodChip?>(null) }
  var homeLoading by remember { mutableStateOf(true) }
  var homeLoadingMore by remember { mutableStateOf(false) }
  var homeError by remember { mutableStateOf<String?>(null) }

  // Explore state
  var explorePage by remember { mutableStateOf<BrowsePage?>(null) }
  var exploreLoading by remember { mutableStateOf(false) }
  var exploreError by remember { mutableStateOf<String?>(null) }

  // Library state
  var librarySection by remember { mutableStateOf(LibraryTabSection.Liked) }
  var likedSongs by remember { mutableStateOf<List<Track>?>(null) }
  var libraryPages by remember { mutableStateOf<Map<LibraryTabSection, LibraryPage>>(emptyMap()) }
  var historySections by remember { mutableStateOf<List<HistorySection>?>(null) }
  var libraryLoading by remember { mutableStateOf(false) }
  var libraryLoadingMore by remember { mutableStateOf(false) }
  var libraryError by remember { mutableStateOf<String?>(null) }

  // Ratings & subscriptions cache
  val trackRatings = remember { mutableStateMapOf<String, String>() }
  val subscribedChannels = remember { mutableStateMapOf<String, Boolean>() }

  // Search state
  var searchQuery by remember { mutableStateOf("") }
  var searchFilter by remember { mutableStateOf("") }
  var searchResults by remember { mutableStateOf<SearchResults?>(null) }
  var searchSuggestions by remember { mutableStateOf<SearchSuggestions?>(null) }
  var detectedLink by remember { mutableStateOf<YouTubeLinkTarget?>(null) }
  var searchLoading by remember { mutableStateOf(false) }
  var searchLoadingMore by remember { mutableStateOf(false) }
  var searchError by remember { mutableStateOf<String?>(null) }
  var suggestJob by remember { mutableStateOf<Job?>(null) }

  // Detail route state
  var detailReloadTick by remember { mutableIntStateOf(0) }
  var collectionDetail by remember { mutableStateOf<CollectionPage?>(null) }
  var artistDetail by remember { mutableStateOf<ArtistPage?>(null) }
  var browseDetail by remember { mutableStateOf<BrowsePage?>(null) }
  var detailLoading by remember { mutableStateOf(false) }
  var detailLoadingMore by remember { mutableStateOf(false) }
  var detailError by remember { mutableStateOf<String?>(null) }

  val isSignedIn = accountBundle != null

  fun loadHome(chip: MoodChip?) {
    scope.launch {
      homeLoading = true
      homeError = null
      NativeCore.ensureInitialized(context)
      NativeCore.getHome(chip).onSuccess {
        homePage = it
        homeChip = chip
        NativeCore.syncRotatedCookies(context)
      }.onFailure {
        homeError = it.message ?: "Failed to load Home"
      }
      homeLoading = false
    }
  }

  fun loadExplore() {
    scope.launch {
      exploreLoading = true
      exploreError = null
      NativeCore.ensureInitialized(context)
      NativeCore.getExplore().onSuccess {
        explorePage = it
      }.onFailure {
        exploreError = it.message ?: "Failed to load Explore"
      }
      exploreLoading = false
    }
  }

  fun loadLibrarySection(sec: LibraryTabSection, sort: LibrarySort? = null) {
    if (sec == LibraryTabSection.Downloads) return
    if (!isSignedIn && accountBundle == null) return
    scope.launch {
      libraryLoading = true
      libraryError = null
      when (sec) {
        LibraryTabSection.Liked ->
          NativeCore.getLikedSongs().onSuccess { tracks ->
            likedSongs = tracks
            tracks.forEach { trackRatings[it.videoId] = "like" }
          }.onFailure {
            libraryError = it.message ?: "Failed to load Liked Songs"
          }
        LibraryTabSection.History ->
          NativeCore.getHistory().onSuccess { sections ->
            historySections = sections
          }.onFailure {
            libraryError = it.message ?: "Failed to load History"
          }
        LibraryTabSection.Playlists,
        LibraryTabSection.Albums,
        LibraryTabSection.Artists ->
          NativeCore.getLibrary(sec.coreSection, sort = sort).onSuccess { page ->
            libraryPages = libraryPages + (sec to page)
          }.onFailure {
            libraryError = it.message ?: "Failed to load ${sec.label}"
          }
        LibraryTabSection.Downloads -> Unit
      }
      NativeCore.syncRotatedCookies(context)
      libraryLoading = false
    }
  }

  fun clearUserCachedLibrary() {
    likedSongs = null
    libraryPages = emptyMap()
    historySections = null
    trackRatings.clear()
    subscribedChannels.clear()
    libraryError = null
  }

  fun applySignedInCookies(cookies: String, authUser: Int = 0, pageId: String? = null) {
    scope.launch {
      isAuthBusy = true
      authError = null
      NativeCore.ensureInitialized(context)
      NativeCore.setSession(context, cookies, authUser, pageId).onSuccess { bundle ->
        accountBundle = bundle
        activePageId = pageId ?: bundle.accounts.channels.firstOrNull()?.pageId
        showSignInDialog = false
        clearUserCachedLibrary()
        loadHome(homeChip)
        if (activeTab == TopTab.Library) {
          loadLibrarySection(librarySection)
        }
      }.onFailure { err ->
        authError = err.message ?: "Sign-in session could not be verified"
      }
      isAuthBusy = false
    }
  }

  fun switchChannel(pageId: String?) {
    scope.launch {
      val stored = AndroidSecureVault.loadSession(context) ?: return@launch
      isAuthBusy = true
      authError = null
      NativeCore.setSession(context, stored.cookies, stored.authUser, pageId).onSuccess { bundle ->
        accountBundle = bundle
        activePageId = pageId
        clearUserCachedLibrary()
        loadHome(null)
        loadLibrarySection(librarySection)
      }.onFailure { err ->
        authError = err.message ?: "Channel switch failed"
      }
      isAuthBusy = false
    }
  }

  fun performSignOut() {
    scope.launch {
      isAuthBusy = true
      NativeCore.signOut(context)
      runCatching { CookieManager.getInstance().removeAllCookies(null) }
      accountBundle = null
      activePageId = null
      authError = null
      clearUserCachedLibrary()
      showAccountSheet = false
      loadHome(null)
      isAuthBusy = false
    }
  }

  fun runSearch(query: String, filter: String = searchFilter) {
    val q = query.trim()
    if (q.isEmpty()) return
    scope.launch {
      searchLoading = true
      searchError = null
      NativeCore.ensureInitialized(context)
      NativeCore.getSearch(q, filter).onSuccess {
        searchResults = it
      }.onFailure {
        searchError = it.message ?: "Search failed"
      }
      searchLoading = false
    }
  }

  fun openYouTubeLink(target: YouTubeLinkTarget) {
    val videoId = target.videoId
    if (videoId != null) {
      scope.launch {
        NativeCore.getLinkTrack(videoId).onSuccess { track ->
          val startMs = ((target.startSecs ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
          player.playTrack(track, startPositionMs = startMs, loadWatchNext = true)
        }
      }
    } else if (target.listId != null) {
      val listBrowseId =
        if (target.listId.startsWith("VL") || target.listId.startsWith("OLAK") || target.listId.startsWith("MPRE")) {
          target.listId
        } else {
          "VL${target.listId}"
        }
      backStack.add(DetailRoute.Collection(listBrowseId))
    }
  }

  LaunchedEffect(Unit) {
    DownloadRepository.ensureLoaded(context)
    NativeCore.ensureInitialized(context)
    val saved = AndroidSecureVault.loadSession(context)
    if (saved != null) {
      NativeCore.setSession(context, saved.cookies, saved.authUser, saved.pageId)
        .onSuccess { bundle ->
          accountBundle = bundle
          activePageId = saved.pageId
        }
        .onFailure {
          AndroidSecureVault.clearSession(context)
        }
    }
    loadHome(null)
    loadExplore()
  }

  LaunchedEffect(activeTab, librarySection, isSignedIn) {
    if (activeTab == TopTab.Library && isSignedIn && librarySection != LibraryTabSection.Downloads) {
      val needsLoad =
        when (librarySection) {
          LibraryTabSection.Liked -> likedSongs == null
          LibraryTabSection.History -> historySections == null
          else -> !libraryPages.containsKey(librarySection)
        }
      if (needsLoad && !libraryLoading) {
        loadLibrarySection(librarySection)
      }
    }
  }

  // Load Lyrics / Comments / Related whenever current track or WatchNext IDs update
  val playingTrack = playbackState.currentTrack
  LaunchedEffect(playingTrack?.videoId, playbackState.lyricsBrowseId, customSettings.lyricsSource) {
    val track = playingTrack ?: run {
      lyricsData = null
      return@LaunchedEffect
    }
    lyricsData = null
    lyricsLoading = true
    NativeCore.getLyrics(
      browseId = playbackState.lyricsBrowseId,
      title = track.title,
      artist = track.artistLine(),
      album = track.album?.name,
      durationSecs = track.duration,
      source = customSettings.lyricsSource,
    ).onSuccess { lyricsData = it }
    lyricsLoading = false
  }

  LaunchedEffect(playingTrack?.videoId, playbackState.commentsToken) {
    val token = playbackState.commentsToken
    if (playingTrack == null || token.isNullOrBlank()) {
      commentsData = null
      return@LaunchedEffect
    }
    commentsData = null
    commentsLoading = true
    NativeCore.getComments(token).onSuccess { commentsData = it }
    commentsLoading = false
  }

  LaunchedEffect(playingTrack?.videoId, playbackState.relatedBrowseId) {
    val relId = playbackState.relatedBrowseId
    if (playingTrack == null || relId.isNullOrBlank()) {
      relatedData = null
      return@LaunchedEffect
    }
    relatedData = null
    relatedLoading = true
    NativeCore.getRelated(relId).onSuccess { relatedData = it }
    relatedLoading = false
  }

  val topDetail = backStack.lastOrNull()
  LaunchedEffect(topDetail, detailReloadTick) {
    val route = topDetail ?: return@LaunchedEffect
    detailLoading = true
    detailError = null
    collectionDetail = null
    artistDetail = null
    browseDetail = null
    NativeCore.ensureInitialized(context)
    when (route) {
      is DetailRoute.Collection ->
        NativeCore.getCollection(route.browseId)
          .onSuccess { collectionDetail = it }
          .onFailure { detailError = it.message ?: "Could not load album or playlist" }
      is DetailRoute.Artist ->
        NativeCore.getArtist(route.browseId)
          .onSuccess { artistDetail = it }
          .onFailure { detailError = it.message ?: "Could not load artist" }
      is DetailRoute.Browse ->
        NativeCore.getBrowse(route.browseId, route.params)
          .onSuccess { browseDetail = it }
          .onFailure { detailError = it.message ?: "Could not load page" }
    }
    detailLoading = false
  }

  BackHandler(enabled = showAppearanceDialog || showAccountSheet || nowPlayingExpanded || backStack.isNotEmpty() || activeTab != TopTab.Home) {
    when {
      showAppearanceDialog -> showAppearanceDialog = false
      showAccountSheet -> showAccountSheet = false
      nowPlayingExpanded -> nowPlayingExpanded = false
      backStack.isNotEmpty() -> backStack.removeAt(backStack.lastIndex)
      activeTab != TopTab.Home -> activeTab = TopTab.Home
    }
  }

  val playTrackHandler: (Track, List<Track>) -> Unit = { track, ctxQueue ->
    player.playTrack(track, queueContext = ctxQueue, loadWatchNext = ctxQueue.size <= 1)
  }
  val openCollection: (String) -> Unit = { id -> backStack.add(DetailRoute.Collection(id)) }
  val openArtist: (String) -> Unit = { id -> backStack.add(DetailRoute.Artist(id)) }
  val openBrowseButton: (BrowseButton) -> Unit = { btn ->
    backStack.add(DetailRoute.Browse(btn.browseId, btn.params, btn.title))
  }
  val openSeeAll: (SeeAll) -> Unit = { seeAll ->
    backStack.add(DetailRoute.Browse(seeAll.browseId, seeAll.params, "More"))
  }

  val rateCurrentTrack: (String, String) -> Unit = { videoId, rating ->
    val previous = trackRatings[videoId] ?: "indifferent"
    trackRatings[videoId] = rating
    scope.launch {
      NativeCore.rate(videoId, rating).onFailure {
        trackRatings[videoId] = previous
      }.onSuccess {
        if (librarySection == LibraryTabSection.Liked) {
          likedSongs = null
        }
      }
    }
  }

  val bottomPadding = if (playbackState.currentTrack != null) 182.dp else 108.dp

  CompositionLocalProvider(LocalVetroTheme provides themeVisuals) {
    LiquidGlassBackdrop {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
      ) {
        val currentRoute = backStack.lastOrNull()
        if (currentRoute != null) {
          when (currentRoute) {
            is DetailRoute.Collection ->
              CollectionDetailScreen(
                page = collectionDetail,
                isLoading = detailLoading,
                isLoadingMore = detailLoadingMore,
                error = detailError,
                bottomOverlayPadding = bottomPadding,
                playingVideoId = playbackState.currentTrack?.videoId,
                onBack = { backStack.removeAt(backStack.lastIndex) },
                onRetry = { detailReloadTick++ },
                onLoadMore = {
                  val token = collectionDetail?.continuation ?: return@CollectionDetailScreen
                  scope.launch {
                    detailLoadingMore = true
                    NativeCore.getCollectionContinuation(token).onSuccess { more ->
                      collectionDetail =
                        collectionDetail?.copy(
                          tracks = collectionDetail!!.tracks + more.tracks,
                          continuation = more.continuation,
                        )
                    }
                    detailLoadingMore = false
                  }
                },
                onPlayTrack = playTrackHandler,
                onArtistClick = openArtist,
              )

            is DetailRoute.Artist ->
              ArtistDetailScreen(
                page = artistDetail,
                isLoading = detailLoading,
                error = detailError,
                bottomOverlayPadding = bottomPadding,
                playingVideoId = playbackState.currentTrack?.videoId,
                isSignedIn = isSignedIn,
                isSubscribed = artistDetail?.channelId?.let { subscribedChannels[it] } ?: false,
                onToggleSubscribe = { channelId, subscribe ->
                  val prev = subscribedChannels[channelId] ?: false
                  subscribedChannels[channelId] = subscribe
                  scope.launch {
                    NativeCore.subscribe(channelId, subscribe).onFailure {
                      subscribedChannels[channelId] = prev
                    }
                  }
                },
                onBack = { backStack.removeAt(backStack.lastIndex) },
                onRetry = { detailReloadTick++ },
                onTrackClick = playTrackHandler,
                onCollectionClick = openCollection,
                onArtistClick = openArtist,
                onBrowseButtonClick = openBrowseButton,
                onSeeAllClick = openSeeAll,
              )

            is DetailRoute.Browse ->
              BrowseDetailScreen(
                page = browseDetail,
                fallbackTitle = currentRoute.title,
                isLoading = detailLoading,
                error = detailError,
                bottomOverlayPadding = bottomPadding,
                playingVideoId = playbackState.currentTrack?.videoId,
                onBack = { backStack.removeAt(backStack.lastIndex) },
                onRetry = { detailReloadTick++ },
                onTrackClick = playTrackHandler,
                onCollectionClick = openCollection,
                onArtistClick = openArtist,
                onBrowseButtonClick = openBrowseButton,
                onSeeAllClick = openSeeAll,
              )
          }
        } else {
          when (activeTab) {
            TopTab.Home ->
              HomeFeedScreen(
                page = homePage,
                selectedChip = homeChip,
                isLoading = homeLoading,
                isLoadingMore = homeLoadingMore,
                error = homeError,
                bottomOverlayPadding = bottomPadding,
                playingVideoId = playbackState.currentTrack?.videoId,
                isSignedIn = isSignedIn,
                accountPhotoUrl = accountBundle?.info?.photo,
                onOpenAccountSheet = { showAccountSheet = true },
                onOpenAppearance = { showAppearanceDialog = true },
                onSelectChip = { chip -> loadHome(chip) },
                onRefresh = { loadHome(homeChip) },
                onLoadMore = {
                  val token = homePage?.continuation ?: return@HomeFeedScreen
                  scope.launch {
                    homeLoadingMore = true
                    NativeCore.getHome(continuation = token).onSuccess { more ->
                      homePage =
                        homePage?.copy(
                          shelves = homePage!!.shelves + more.shelves,
                          continuation = more.continuation,
                        )
                    }
                    homeLoadingMore = false
                  }
                },
                onTrackClick = playTrackHandler,
                onCollectionClick = openCollection,
                onArtistClick = openArtist,
                onBrowseButtonClick = openBrowseButton,
                onSeeAllClick = openSeeAll,
              )

            TopTab.Explore ->
              ExploreFeedScreen(
                page = explorePage,
                isLoading = exploreLoading,
                error = exploreError,
                bottomOverlayPadding = bottomPadding,
                playingVideoId = playbackState.currentTrack?.videoId,
                isSignedIn = isSignedIn,
                accountPhotoUrl = accountBundle?.info?.photo,
                onOpenAccountSheet = { showAccountSheet = true },
                onOpenAppearance = { showAppearanceDialog = true },
                onRefresh = { loadExplore() },
                onTrackClick = playTrackHandler,
                onCollectionClick = openCollection,
                onArtistClick = openArtist,
                onBrowseButtonClick = openBrowseButton,
                onSeeAllClick = openSeeAll,
              )

            TopTab.Library ->
              LibraryScreen(
                isSignedIn = isSignedIn,
                account = accountBundle,
                section = librarySection,
                likedSongs = likedSongs,
                libraryPage = libraryPages[librarySection],
                historySections = historySections,
                downloads = downloadsMap.values.sortedByDescending { it.downloadedAtMs },
                isLoading = libraryLoading,
                isLoadingMore = libraryLoadingMore,
                error = libraryError,
                bottomOverlayPadding = bottomPadding,
                playingVideoId = playbackState.currentTrack?.videoId,
                onSelectSection = { librarySection = it },
                onSelectSort = { sort -> loadLibrarySection(librarySection, sort) },
                onLoadMoreLibrary = {
                  val page = libraryPages[librarySection] ?: return@LibraryScreen
                  val token = page.continuation ?: return@LibraryScreen
                  scope.launch {
                    libraryLoadingMore = true
                    NativeCore.getLibrary(librarySection.coreSection, continuation = token).onSuccess { more ->
                      libraryPages =
                        libraryPages +
                          (librarySection to
                            page.copy(
                              items = page.items + more.items,
                              continuation = more.continuation,
                            ))
                    }
                    libraryLoadingMore = false
                  }
                },
                onRefresh = { loadLibrarySection(librarySection) },
                onSignInClick = { showSignInDialog = true },
                onOpenAccountSheet = { showAccountSheet = true },
                onOpenAppearance = { showAppearanceDialog = true },
                onTrackClick = playTrackHandler,
                onCollectionClick = openCollection,
                onArtistClick = openArtist,
                onRemoveHistoryItem = { token ->
                  scope.launch {
                    NativeCore.removeHistoryItem(token).onSuccess {
                      historySections =
                        historySections?.mapNotNull { sec ->
                          val filtered = sec.items.filterNot { it.feedbackToken == token }
                          if (filtered.isEmpty()) null else sec.copy(items = filtered)
                        }
                    }
                  }
                },
                onPauseDownload = { videoId -> DownloadRepository.pauseDownload(context, videoId) },
                onResumeDownload = { videoId -> DownloadRepository.resumeDownload(context, videoId) },
                onCancelDownload = { videoId -> DownloadRepository.cancelDownload(context, videoId) },
                onDeleteDownload = { videoId ->
                  scope.launch { DownloadRepository.removeDownload(context, videoId) }
                },
              )

            TopTab.Search ->
              SearchFeedScreen(
                query = searchQuery,
                selectedFilter = searchFilter,
                results = searchResults,
                suggestions = searchSuggestions,
                detectedLink = detectedLink,
                isLoading = searchLoading,
                isLoadingMore = searchLoadingMore,
                error = searchError,
                bottomOverlayPadding = bottomPadding,
                playingVideoId = playbackState.currentTrack?.videoId,
                onQueryChange = { newText ->
                  searchQuery = newText
                  if (newText.isBlank()) {
                    searchResults = null
                    searchSuggestions = null
                    detectedLink = null
                    searchError = null
                  } else {
                    searchResults = null
                    suggestJob?.cancel()
                    suggestJob =
                      scope.launch {
                        detectedLink = NativeCore.parseUrl(newText)
                        delay(220L)
                        NativeCore.getSearchSuggestions(newText).onSuccess {
                          if (searchQuery == newText) searchSuggestions = it
                        }
                      }
                  }
                },
                onSelectFilter = { f ->
                  searchFilter = f
                  if (searchQuery.isNotBlank()) runSearch(searchQuery, f)
                },
                onSubmitSearch = { submitted ->
                  searchQuery = submitted
                  runSearch(submitted, searchFilter)
                },
                onOpenLink = { target -> openYouTubeLink(target) },
                onLoadMore = {
                  val token = searchResults?.continuation ?: return@SearchFeedScreen
                  scope.launch {
                    searchLoadingMore = true
                    NativeCore.getSearch(searchQuery, searchFilter, token).onSuccess { more ->
                      searchResults =
                        searchResults?.copy(
                          sections = searchResults!!.sections + more.sections,
                          continuation = more.continuation,
                        )
                    }
                    searchLoadingMore = false
                  }
                },
                onTrackClick = playTrackHandler,
                onCollectionClick = openCollection,
                onArtistClick = openArtist,
                onBrowseButtonClick = openBrowseButton,
              )
          }
        }

        // Floating Liquid Glass dock (Mini Player + Bottom Navigation Bar) with legibility fade scrim
        Column(
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .fillMaxWidth()
              .background(
                Brush.verticalGradient(
                  colors =
                    listOf(
                      Color.Transparent,
                      themeVisuals.backdropStops.last().copy(alpha = 0.42f),
                      themeVisuals.backdropStops.last().copy(alpha = 0.72f),
                    )
                )
              )
              .windowInsetsPadding(WindowInsets.navigationBars)
              .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (playbackState.errorMessage != null) {
            LiquidGlassContainer(
              shape = CircleShape,
              elevatedDock = true,
              modifier = Modifier.fillMaxWidth().clickable { player.clearError() },
            ) {
              Text(
                text = playbackState.errorMessage ?: "",
                color = Color(0xFFF43F5E),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
            }
          }

          val currentTrack = playbackState.currentTrack
          if (currentTrack != null) {
            val rating = trackRatings[currentTrack.videoId] ?: "indifferent"
            FloatingGlassMiniPlayer(
              state = playbackState,
              isSignedIn = isSignedIn,
              isLiked = rating == "like",
              onToggleLike = {
                rateCurrentTrack(
                  currentTrack.videoId,
                  if (rating == "like") "indifferent" else "like",
                )
              },
              onExpand = { nowPlayingExpanded = true },
              onTogglePlayPause = { player.togglePlayPause() },
              onSkipNext = { player.skipNext() },
            )
          }

          FloatingGlassNavBar(
            activeTab = activeTab,
            onSelectTab = { tab ->
              backStack.clear()
              activeTab = tab
            },
          )
        }
      }

      val currentTrack = playbackState.currentTrack
      AnimatedVisibility(
        visible = nowPlayingExpanded && currentTrack != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
      ) {
        if (currentTrack != null) {
          val rating = trackRatings[currentTrack.videoId] ?: "indifferent"
          val dlEntry = downloadsMap[currentTrack.videoId]
          NowPlayingFullScreen(
            state = playbackState,
            mediaPlayer = mediaPlayer,
            activeTab = nowPlayingTab,
            onSelectTab = { nowPlayingTab = it },
            lyrics = lyricsData,
            lyricsLoading = lyricsLoading,
            comments = commentsData,
            commentsLoading = commentsLoading,
            commentsLoadingMore = commentsLoadingMore,
            onLoadMoreComments = {
              val tok = commentsData?.continuation ?: return@NowPlayingFullScreen
              scope.launch {
                commentsLoadingMore = true
                NativeCore.getComments(tok).onSuccess { more ->
                  commentsData =
                    commentsData?.copy(
                      comments = commentsData!!.comments + more.comments,
                      continuation = more.continuation,
                    )
                }
                commentsLoadingMore = false
              }
            },
            related = relatedData,
            relatedLoading = relatedLoading,
            downloadEntry = dlEntry,
            onStartDownload = {
              DownloadRepository.startDownload(context, currentTrack, customSettings.preferOpus)
            },
            onPauseDownload = {
              DownloadRepository.pauseDownload(context, currentTrack.videoId)
            },
            onResumeDownload = {
              DownloadRepository.resumeDownload(context, currentTrack.videoId)
            },
            onCancelDownload = {
              DownloadRepository.cancelDownload(context, currentTrack.videoId)
            },
            onDeleteDownload = {
              scope.launch { DownloadRepository.removeDownload(context, currentTrack.videoId) }
            },
            onSetVideoMode = { player.setVideoMode(it) },
            onSetPlaybackSpeed = { player.setPlaybackSpeed(it) },
            onSetVideoQuality = { player.setVideoQuality(it) },
            onToggleAutoplay = { enabled ->
              updateSettings(customSettings.copy(autoplay = enabled))
            },
            isSignedIn = isSignedIn,
            currentRating = rating,
            onRate = { newRating -> rateCurrentTrack(currentTrack.videoId, newRating) },
            onOpenAppearance = { showAppearanceDialog = true },
            onDismiss = { nowPlayingExpanded = false },
            onTogglePlayPause = { player.togglePlayPause() },
            onSeekTo = { player.seekTo(it) },
            onSetVolume = { player.setVolume(it) },
            onSkipNext = { player.skipNext() },
            onSkipPrevious = { player.skipPrevious() },
            onSelectQueueIndex = { player.playQueueIndex(it) },
            onPlayRelatedTrack = playTrackHandler,
            onOpenCollection = openCollection,
            onOpenArtist = openArtist,
            onOpenBrowseButton = openBrowseButton,
          )
        }
      }

      if (showAccountSheet) {
        AccountSheetDialog(
          isSignedIn = isSignedIn,
          account = accountBundle,
          activePageId = activePageId,
          isBusy = isAuthBusy,
          authError = authError,
          onDismiss = { showAccountSheet = false },
          onOpenAppearance = { showAppearanceDialog = true },
          onSignInClick = {
            showAccountSheet = false
            showSignInDialog = true
          },
          onSwitchChannel = { pageId -> switchChannel(pageId) },
          onSignOutClick = { performSignOut() },
        )
      }

      if (showAppearanceDialog) {
        AppearanceSettingsDialog(
          settings = customSettings,
          onUpdate = { updateSettings(it) },
          onDismiss = { showAppearanceDialog = false },
        )
      }

      if (showSignInDialog) {
        GoogleSignInDialog(
          onDismiss = { showSignInDialog = false },
          onCookiesCaptured = { cookies -> applySignedInCookies(cookies) },
        )
      }
    }
  }
}

@Composable
private fun FloatingGlassNavBar(
  activeTab: TopTab,
  onSelectTab: (TopTab) -> Unit,
) {
  val theme = LocalVetroTheme.current
  LiquidGlassContainer(shape = CircleShape, highlighted = false, elevatedDock = true) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TopTab.entries.forEach { tab ->
        val selected = tab == activeTab
        val pillBrush =
          if (selected) {
            Brush.linearGradient(
              listOf(
                Color.White.copy(alpha = if (theme.isDark) 0.20f else 0.54f),
                Color.White.copy(alpha = if (theme.isDark) 0.06f else 0.24f),
              )
            )
          } else {
            Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
          }

        Column(
          modifier =
            Modifier
              .weight(1f)
              .clip(CircleShape)
              .background(pillBrush)
              .then(
                if (selected) {
                  Modifier.border(0.9.dp, Color.White.copy(alpha = if (theme.isDark) 0.48f else 0.78f), CircleShape)
                } else {
                  Modifier
                }
              )
              .clickable { onSelectTab(tab) }
              .padding(vertical = 7.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = if (selected) theme.textPrimary else theme.textSecondary,
            modifier = Modifier.size(19.dp),
          )
          Text(
            text = tab.label,
            color = if (selected) theme.textPrimary else theme.textSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
          )
        }
      }
    }
  }
}
