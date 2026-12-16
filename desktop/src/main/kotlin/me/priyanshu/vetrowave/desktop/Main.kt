package me.priyanshu.vetrowave.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.VetroThemePreset
import me.priyanshu.vetrowave.desktop.state.DesktopThemeMode
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.LocalPullToRefreshEnabled
import com.music.bitchord.ui.player.LocalNowPlayingPaneBridge
import com.music.bitchord.ui.player.NowPlayingPaneBridge
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.PlayerBack
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.screens.ExploreScreen
import com.music.bitchord.ui.screens.HomeScreen
import com.music.bitchord.ui.screens.LibraryGridPage
import com.music.bitchord.ui.screens.LibraryScreen
import com.music.bitchord.ui.screens.MoodGenrePlaylistsScreen
import com.music.bitchord.ui.theme.rememberArtworkPalette
import me.priyanshu.vetrowave.desktop.state.DesktopAppController
import me.priyanshu.vetrowave.desktop.state.DesktopAppUiHost
import me.priyanshu.vetrowave.desktop.state.DesktopLibrarySection
import me.priyanshu.vetrowave.desktop.state.DesktopRoute
import me.priyanshu.vetrowave.desktop.state.DesktopSettings
import me.priyanshu.vetrowave.desktop.state.DesktopSubPage
import me.priyanshu.vetrowave.desktop.state.MainRightDrawer
import me.priyanshu.vetrowave.desktop.theme.VetroAnimatedBackdrop
import me.priyanshu.vetrowave.desktop.theme.VetroDesktopTheme
import me.priyanshu.vetrowave.desktop.theme.resolveDesktopThemeSpec
import me.priyanshu.vetrowave.desktop.ui.DesktopAppleHomeContent
import me.priyanshu.vetrowave.desktop.ui.DesktopAppleSearchContent
import me.priyanshu.vetrowave.desktop.ui.DesktopDetailView
import me.priyanshu.vetrowave.desktop.ui.DesktopLibrarySectionView
import me.priyanshu.vetrowave.desktop.ui.DesktopLogoAssets
import me.priyanshu.vetrowave.desktop.ui.DesktopMainSideDrawer
import me.priyanshu.vetrowave.desktop.ui.DesktopMiniPlayerWindow
import me.priyanshu.vetrowave.desktop.ui.DesktopModals
import me.priyanshu.vetrowave.desktop.ui.DesktopRadioScreen
import me.priyanshu.vetrowave.desktop.ui.DesktopSettingsScreen
import me.priyanshu.vetrowave.desktop.ui.DesktopSidebar
import me.priyanshu.vetrowave.desktop.ui.DesktopTopPlayerBar
import me.priyanshu.vetrowave.desktop.ui.VetroLaunchSplashScreen
import me.priyanshu.vetrowave.desktop.ui.VetroOnboardingFlow
import me.priyanshu.vetrowave.desktop.ui.WindowsFullscreenHelper
import me.priyanshu.vetrowave.desktop.ui.WindowsTaskbarControls
import me.priyanshu.vetrowave.desktop.ui.glassContainerColor
import me.priyanshu.vetrowave.desktop.ui.glassSpecularBorder

fun main() {
    AppUi.install(DesktopAppUiHost())
    val controller = DesktopAppController()
    PlayerPlatform.install(controller.playerHost)
    controller.initialize()

    application {
        val logo by DesktopSettings.desktopLogo.collectAsState()
        val windowState = rememberWindowState(placement = WindowPlacement.Maximized, width = 1200.dp, height = 740.dp)
        val windowIcon = remember(logo) {
            runCatching { BitmapPainter(DesktopLogoAssets.bitmapFor(logo)) }.getOrNull()
        }
        val composeWindowRef = remember { arrayOfNulls<androidx.compose.ui.awt.ComposeWindow>(1) }
        var fullscreenMode by remember { mutableStateOf(false) }
        var fullscreenMonitorBounds by remember { mutableStateOf(java.awt.Rectangle(0, 0, 1536, 864)) }

        fun applyFullscreen(enable: Boolean) {
            if (enable) {
                val bounds = runCatching {
                    composeWindowRef[0]?.graphicsConfiguration?.bounds
                        ?: java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
                }.getOrNull()
                if (bounds != null && bounds.width > 0 && bounds.height > 0) {
                    fullscreenMonitorBounds = bounds
                }
                fullscreenMode = true
            } else {
                fullscreenMode = false
                windowState.placement = WindowPlacement.Maximized
                composeWindowRef[0]?.let { win ->
                    javax.swing.SwingUtilities.invokeLater {
                        win.extendedState = java.awt.Frame.MAXIMIZED_BOTH
                        win.toFront()
                        win.requestFocus()
                        win.requestFocusInWindow()
                    }
                }
            }
        }

        DisposableEffect(Unit) {
            onDispose { controller.shutdown() }
        }

        Window(
            onCloseRequest = {
                controller.shutdown()
                exitApplication()
            },
            state = windowState,
            title = "VetroWave",
            icon = windowIcon,
            onPreviewKeyEvent = { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when {
                        event.key == Key.F11 || event.key == Key.F10 -> {
                            val currentlyFs = fullscreenMode || (windowState.placement == WindowPlacement.Fullscreen)
                            applyFullscreen(!currentlyFs)
                            true
                        }
                        event.key == Key.Escape -> {
                            when {
                                fullscreenMode || (windowState.placement == WindowPlacement.Fullscreen) -> {
                                    applyFullscreen(false)
                                    true
                                }
                                PlayerBack.dispatch() -> true
                                controller.nowPlayingOpen.value -> {
                                    controller.nowPlayingOpen.value = false
                                    true
                                }
                                controller.subPage.value != null -> {
                                    controller.goBack()
                                    true
                                }
                                controller.canGoBack.value -> {
                                    controller.goBack()
                                }
                                else -> false
                            }
                        }
                        event.isCtrlPressed && event.isShiftPressed && event.key == Key.M -> {
                            controller.toggleMiniPlayer()
                            true
                        }
                        event.isCtrlPressed && event.isShiftPressed && event.key == Key.F -> {
                            if (controller.currentSong.value != null) {
                                controller.nowPlayingOpen.value = true
                                val currentlyFs = fullscreenMode || (windowState.placement == WindowPlacement.Fullscreen)
                                applyFullscreen(!currentlyFs)
                            }
                            true
                        }
                        event.isCtrlPressed && event.isShiftPressed && event.key == Key.E -> {
                            controller.nowPlayingOpen.value = false
                            controller.openSettingsCategory("PLAYBACK")
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Comma -> {
                            controller.nowPlayingOpen.value = false
                            controller.navigate(DesktopRoute.SETTINGS)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.L -> {
                            controller.nowPlayingOpen.value = false
                            controller.navigate(DesktopRoute.LIBRARY)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.G -> {
                            if (controller.currentSong.value != null) controller.nowPlayingOpen.value = true
                            true
                        }
                        event.key == Key.F1 -> {
                            controller.nowPlayingOpen.value = false
                            controller.openSettingsCategory("UPDATES")
                            true
                        }
                        event.isCtrlPressed && event.key == Key.K -> {
                            controller.triggerSearchFocus()
                            true
                        }
                        event.isCtrlPressed && event.key == Key.P -> {
                            controller.togglePlayPause()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        ) {
            composeWindowRef[0] = this.window
            val isPlaying by controller.audioEngine.isPlaying.collectAsState()
            val taskbarSong by controller.currentSong.collectAsState()
            val taskbarLikeMap by controller.likeStatusMap.collectAsState()
            val taskbarEnabled by DesktopSettings.taskbarControlsEnabled.collectAsState()
            val taskbarLiked = taskbarSong?.let { taskbarLikeMap[it.videoId] == LikeStatus.LIKE } == true
            val taskbar = remember(this.window) {
                WindowsTaskbarControls(
                    awtWindow = this.window,
                    onToggleLike = controller::toggleLikeCurrent,
                    onPrevious = controller::previousTrack,
                    onPlayPause = controller::togglePlayPause,
                    onNext = controller::nextTrack,
                )
            }
            DisposableEffect(taskbar, taskbarEnabled) {
                if (taskbarEnabled) taskbar.install()
                onDispose { taskbar.dispose() }
            }
            LaunchedEffect(isPlaying, taskbarLiked, taskbarSong?.videoId, taskbarEnabled) {
                if (taskbarEnabled) {
                    taskbar.updateState(
                        isPlaying = isPlaying,
                        isLiked = taskbarLiked,
                        hasSong = taskbarSong != null,
                    )
                }
            }

            VetroWaveDesktopRoot(
                controller = controller,
                isFullscreen = fullscreenMode || (windowState.placement == WindowPlacement.Fullscreen),
                onToggleFullscreen = { enable -> applyFullscreen(enable) },
                onSyncDarkTitleBar = { dark ->
                    WindowsFullscreenHelper.setImmersiveDarkTitleBar(this.window, dark)
                },
            )
        }

        if (fullscreenMode) {
            DesktopFullscreenPlayerWindow(
                controller = controller,
                windowIcon = windowIcon,
                bounds = fullscreenMonitorBounds,
                onToggleFullscreen = { enable -> applyFullscreen(enable) },
            )
        }

        DesktopMiniPlayerWindow(
            controller = controller,
            windowIcon = windowIcon,
            onFocusMainWindow = {
                composeWindowRef[0]?.let { win ->
                    win.extendedState = java.awt.Frame.NORMAL
                    win.isVisible = true
                    win.toFront()
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VetroWaveDesktopRoot(
    controller: DesktopAppController,
    isFullscreen: Boolean,
    onToggleFullscreen: (Boolean) -> Unit,
    onSyncDarkTitleBar: (Boolean) -> Unit = {},
) {
    val onboardingComplete by DesktopSettings.onboardingComplete.collectAsState()
    val themeMode by DesktopSettings.themeMode.collectAsState()
    val preset by DesktopSettings.vetroThemePreset.collectAsState()
    val glassStyle by DesktopSettings.glassStyle.collectAsState()
    val logo by DesktopSettings.desktopLogo.collectAsState()
    val appFont by DesktopSettings.appFont.collectAsState()
    val accentArgb by DesktopSettings.accentColorArgb.collectAsState()
    val liquidGlass by DesktopSettings.liquidGlass.collectAsState()
    val progressiveBlur by DesktopSettings.progressiveBlur.collectAsState()
    val followArt by DesktopSettings.followAlbumArt.collectAsState()
    val customIsDark by DesktopSettings.customThemeIsDark.collectAsState()
    val customPrimary by DesktopSettings.customPrimaryArgb.collectAsState()
    val customSecondary by DesktopSettings.customSecondaryArgb.collectAsState()
    val customBackdrop by DesktopSettings.customBackdropArgb.collectAsState()
    val reduceAnimation by DesktopSettings.reduceAnimation.collectAsState()
    val disableBlendEffects by DesktopSettings.disableBlendEffects.collectAsState()

    val currentSong by controller.currentSong.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        DesktopThemeMode.DARK -> true
        DesktopThemeMode.LIGHT -> false
        DesktopThemeMode.SYSTEM -> systemDark
    }
    LaunchedEffect(darkTheme) {
        onSyncDarkTitleBar(darkTheme)
    }

    val artPalette = rememberArtworkPalette(
        imageUrl = currentSong?.thumbnailUrl?.artworkAt(CARD_ART_PX),
        dark = darkTheme,
        artPx = CARD_ART_PX,
    )

    val themeSpec = resolveDesktopThemeSpec(
        preset = preset,
        darkTheme = darkTheme,
        customIsDark = customIsDark,
        customPrimaryArgb = customPrimary,
        customSecondaryArgb = customSecondary,
        customBackdropArgb = customBackdrop,
        followAlbumArt = followArt,
        albumPalette = if (currentSong != null) artPalette else null,
    )

    val startupReady by controller.startupReady.collectAsState()
    val toast by controller.toastMessage.collectAsState()
    val nowPlayingOpen by controller.nowPlayingOpen.collectAsState()

    CompositionLocalProvider(LocalPullToRefreshEnabled provides false) {
        VetroDesktopTheme(
            darkTheme = darkTheme,
            spec = themeSpec,
            glassStyle = glassStyle,
            accentColorArgb = accentArgb,
            appFont = appFont,
            liquidGlass = liquidGlass,
            progressiveBlur = progressiveBlur,
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!startupReady) {
                        VetroLaunchSplashScreen(
                            logo = logo,
                            hasRestoredTrack = currentSong != null,
                        )
                    } else if (!onboardingComplete) {
                        VetroOnboardingFlow(logo = logo, controller = controller) { name ->
                            DesktopSettings.setUserName(name)
                            DesktopSettings.setOnboardingComplete(true)
                        }
                    } else {
                        VetroAnimatedBackdrop(
                            spec = themeSpec,
                            darkTheme = darkTheme,
                            reduceMotion = reduceAnimation,
                            disableBlendEffects = disableBlendEffects,
                            paused = nowPlayingOpen,
                        )

                        MainDesktopWorkspace(
                            controller = controller,
                            overlayCovering = nowPlayingOpen,
                            onOpenBasicWindowedPreview = {
                                if (controller.currentSong.value != null) {
                                    controller.openBasicPreviewDirect()
                                }
                            },
                            onEnterFullscreenPlayer = {
                                if (controller.currentSong.value != null) {
                                    controller.openBasicPreviewDirect()
                                    onToggleFullscreen(true)
                                }
                            },
                            onEnterFullscreenLyrics = {
                                if (controller.currentSong.value != null) {
                                    controller.openLyricsDirect()
                                    onToggleFullscreen(true)
                                }
                            },
                        )

                        if (!isFullscreen) {
                            NowPlayingOverlay(
                                controller = controller,
                                isFullscreen = false,
                                onToggleFullscreen = onToggleFullscreen,
                            )
                        }
                    }

                    DesktopModals(controller = controller)

                    if (toast != null) {
                        Surface(
                            color = glassContainerColor(0.88f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = glassSpecularBorder(),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 18.dp),
                        ) {
                            Text(
                                text = toast!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainDesktopWorkspace(
    controller: DesktopAppController,
    overlayCovering: Boolean = false,
    onOpenBasicWindowedPreview: () -> Unit = {},
    onEnterFullscreenPlayer: () -> Unit = {},
    onEnterFullscreenLyrics: () -> Unit = {},
) {
    val activeRoute by controller.route.collectAsState()
    val librarySection by controller.librarySection.collectAsState()
    val subPage by controller.subPage.collectAsState()
    val canGoBack by controller.canGoBack.collectAsState()
    val logo by DesktopSettings.desktopLogo.collectAsState()
    val account by controller.account.collectAsState()
    val signedIn by controller.signedIn.collectAsState()

    val currentSong by controller.currentSong.collectAsState()
    val isPlaying by controller.audioEngine.isPlaying.collectAsState()

    val exploreState by controller.exploreState.collectAsState()
    val exploreRefreshing by controller.exploreRefreshing.collectAsState()
    val moodShelvesState by controller.moodShelvesState.collectAsState()

    val libraryState by controller.libraryState.collectAsState()
    val libraryRefreshing by controller.libraryRefreshing.collectAsState()

    val detailState by controller.detailState.collectAsState()
    val detailLoadingMore by controller.detailLoadingMore.collectAsState()

    val exploreListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val moodListState = rememberLazyListState()
    val shelfGridState = rememberLazyGridState()

    val explorePull = rememberPullToRefreshState()
    val libraryPull = rememberPullToRefreshState()

    val rightDrawer by controller.mainRightDrawer.collectAsState()
    val userName by DesktopSettings.userName.collectAsState()
    val listenerDisplay = userName.ifBlank { account?.name.orEmpty() }.ifBlank { null }

    Row(modifier = Modifier.fillMaxSize()) {
        DesktopSidebar(
            controller = controller,
            activeRoute = activeRoute,
            activeLibrarySection = librarySection,
            hasSubPage = subPage != null,
            canGoBack = canGoBack,
            logo = logo,
            accountName = listenerDisplay,
            signedIn = signedIn,
            onToggleFullscreenPlayer = onEnterFullscreenPlayer,
        )

        // Boxless flush Apple Music Desktop right workspace over VetroWave glass canvas
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(glassContainerColor(0.24f)),
        ) {
            DesktopTopPlayerBar(
                controller = controller,
                overlayCovering = overlayCovering,
                onOpenBasicWindowedPreview = onOpenBasicWindowedPreview,
                onOpenFullScreenPlayer = onEnterFullscreenPlayer,
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                when (val sub = subPage) {
                    is DesktopSubPage.Detail -> {
                        DesktopDetailView(
                            state = detailState,
                            loadingMore = detailLoadingMore,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            onBack = { controller.goBack() },
                            onRetry = {
                                controller.openBrowseDetail(sub.browseId, sub.seedTitle, sub.seedSubtitle, sub.seedArt, sub.seedType)
                            },
                            onLoadMore = controller::loadMoreDetailSongs,
                            onPlayAll = { tracks, idx -> controller.playQueue(tracks, idx) },
                            onShufflePlay = { tracks ->
                                DesktopSettings.setShuffleEnabled(true)
                                controller.playQueue(tracks.shuffled(), 0)
                            },
                            onSongMenu = { song -> controller.openSongMenu(song) },
                            onToggleSave = controller::toggleSaveDetailRelease,
                            onToggleSubscribe = controller::toggleSubscribeArtist,
                            onOpenBrowseItem = { item -> controller.openShelfItem(item) },
                        )
                    }

                    is DesktopSubPage.MoodCategory -> {
                        Column(Modifier.fillMaxSize()) {
                            MoodGenrePlaylistsScreen(
                                title = sub.genre.title,
                                state = moodShelvesState,
                                listState = moodListState,
                                onItemClick = { item -> controller.openShelfItem(item) },
                                onRetry = { controller.openMoodGenre(sub.genre) },
                                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                            )
                        }
                    }

                    is DesktopSubPage.ExpandedShelf -> {
                        LibraryGridPage(
                            shelf = sub.shelf,
                            gridState = shelfGridState,
                            onItemClick = { item -> controller.openShelfItem(item) },
                            onItemLongPress = { item -> controller.openShelfItem(item) },
                            contentPadding = PaddingValues(top = 18.dp, bottom = 24.dp),
                        )
                    }

                    null -> when (activeRoute) {
                        DesktopRoute.HOME -> DesktopAppleHomeContent(controller = controller)

                        DesktopRoute.EXPLORE -> ExploreScreen(
                            state = exploreState,
                            listState = exploreListState,
                            onCategoryClick = controller::openMoodGenre,
                            onRetry = controller::loadExplore,
                            refreshing = exploreRefreshing,
                            onRefresh = controller::loadExplore,
                            pullState = explorePull,
                            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                            showTitle = true,
                        )

                        DesktopRoute.RADIO -> DesktopRadioScreen(controller = controller)

                        DesktopRoute.SEARCH -> DesktopAppleSearchContent(controller = controller)

                        DesktopRoute.LIBRARY -> {
                            if (librarySection == DesktopLibrarySection.ALL) {
                                LibraryScreen(
                                    signedIn = signedIn,
                                    state = libraryState,
                                    listState = libraryListState,
                                    onShelfItemClick = { item -> controller.openShelfItem(item) },
                                    onShelfItemLongPress = { item -> controller.openShelfItem(item) },
                                    onNewPlaylist = { controller.createPlaylistDialogOpen.value = true },
                                    onShowAll = { shelf -> controller.subPage.value = DesktopSubPage.ExpandedShelf(shelf) },
                                    replay = {},
                                    onSignIn = { controller.signInDialogOpen.value = true },
                                    onRetry = controller::loadLibrary,
                                    refreshing = libraryRefreshing,
                                    onRefresh = controller::loadLibrary,
                                    pullState = libraryPull,
                                    contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                                    links = emptyList(),
                                    deviceItems = emptyList(),
                                    showTitle = true,
                                )
                            } else {
                                DesktopLibrarySectionView(controller = controller, section = librarySection)
                            }
                        }

                        DesktopRoute.SETTINGS -> DesktopSettingsScreen(controller)
                    }
                }
                }

                AnimatedVisibility(
                    visible = rightDrawer != MainRightDrawer.NONE && currentSong != null,
                    enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
                ) {
                    DesktopMainSideDrawer(
                        controller = controller,
                        drawer = rightDrawer,
                        onOpenFullScreenLyrics = onEnterFullscreenLyrics,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NowPlayingOverlay(
    controller: DesktopAppController,
    isFullscreen: Boolean,
    onToggleFullscreen: (Boolean) -> Unit,
) {
    val open by controller.nowPlayingOpen.collectAsState()
    val song by controller.currentSong.collectAsState()
    val activeSong = song ?: return

    LaunchedEffect(open) {
        if (!open && isFullscreen) {
            onToggleFullscreen(false)
        }
    }

    val isPlaying by controller.audioEngine.isPlaying.collectAsState()
    val isLoading by controller.audioEngine.isLoading.collectAsState()
    val durationMs by controller.audioEngine.durationMs.collectAsState()
    val switching by controller.audioVersionSwitching.collectAsState()
    val queue by controller.queue.collectAsState()
    val queueIdx by controller.queueIndex.collectAsState()
    val repeatMode by controller.repeatMode.collectAsState()
    val shuffleEnabled by controller.shuffleEnabled.collectAsState()
    val autoplayEnabled by controller.autoplayEnabled.collectAsState()
    val signedIn by controller.signedIn.collectAsState()
    val account by controller.account.collectAsState()
    val userName by DesktopSettings.userName.collectAsState()
    val likeMap by controller.likeStatusMap.collectAsState()
    val lyrics by controller.lyricsLines.collectAsState()
    val lyricsSource by controller.lyricsSource.collectAsState()
    val lyricsStates by controller.lyricsProviderStates.collectAsState()
    val lyricsUnavailable by controller.lyricsUnavailable.collectAsState()
    val lyricsOffsetOpen by controller.lyricsOffsetOpen.collectAsState()
    val lyricsFocusRequest by controller.nowPlayingLyricsFocusRequest.collectAsState()
    val mainFocusRequest by controller.nowPlayingMainFocusRequest.collectAsState()

    var lyricsOpenNow by remember { mutableStateOf(false) }
    var paneNonce by remember { mutableIntStateOf(0) }
    val paneBridge = remember {
        NowPlayingPaneBridge(onLyricsOpenChanged = { lyricsOpenNow = it })
    }
    LaunchedEffect(lyricsFocusRequest, open) {
        if (lyricsFocusRequest > 0 && open) {
            paneNonce++
            paneBridge.lyricsFocusRequest = lyricsFocusRequest
            paneBridge.paneSelectionRequest = paneNonce to "LYRICS"
        }
    }
    LaunchedEffect(mainFocusRequest) {
        if (mainFocusRequest > 0) {
            paneNonce++
            paneBridge.paneSelectionRequest = paneNonce to "MAIN"
        }
    }
    LaunchedEffect(isFullscreen) {
        paneBridge.isFullscreen = isFullscreen
    }

    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var hoverTop by remember { mutableStateOf(false) }
    var hoverBottomLeft by remember { mutableStateOf(false) }
    var introRevealTop by remember { mutableStateOf(false) }
    LaunchedEffect(open, isFullscreen) {
        if (open) {
            introRevealTop = true
            kotlinx.coroutines.delay(2400L)
            introRevealTop = false
        } else {
            introRevealTop = false
        }
    }
    val density = LocalDensity.current

    AnimatedVisibility(
        visible = open,
        enter = scaleIn(initialScale = 0.96f) + slideInVertically(initialOffsetY = { it / 8 }) + fadeIn(),
        exit = scaleOut(targetScale = 0.96f) + slideOutVertically(targetOffsetY = { it / 8 }) + fadeOut(),
    ) {
        CompositionLocalProvider(LocalNowPlayingPaneBridge provides paneBridge) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { overlaySize = it }
                    .onPointerEvent(PointerEventType.Move, pass = PointerEventPass.Initial) { event ->
                        val pos = event.changes.firstOrNull()?.position
                        if (pos != null && overlaySize.width > 0 && overlaySize.height > 0) {
                            val topZonePx = with(density) { 120.dp.toPx() }
                            val blWidthPx = with(density) { 420.dp.toPx() }
                            val blTopPx = overlaySize.height - with(density) { 120.dp.toPx() }
                            hoverTop = pos.y <= topZonePx
                            hoverBottomLeft = pos.x <= blWidthPx && pos.y >= blTopPx
                        }
                    }
                    .onPointerEvent(PointerEventType.Exit, pass = PointerEventPass.Initial) {
                        hoverTop = false
                        hoverBottomLeft = false
                    },
            ) {
                NowPlayingScreen(
                    song = activeSong,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    position = controller.audioEngine.playbackPosition,
                    durationMs = durationMs,
                    audioVersionSwitching = switching,
                    qualityUpgraded = false,
                    queue = queue,
                    queueIndex = queueIdx.coerceAtLeast(0),
                    hasPrevious = queue.isNotEmpty(),
                    hasNext = queue.isNotEmpty(),
                    repeatMode = repeatMode,
                    shuffleEnabled = shuffleEnabled,
                    autoplayEnabled = autoplayEnabled,
                    signedIn = signedIn,
                    accountName = account?.name ?: userName.ifBlank { null },
                    likeStatus = likeMap[activeSong.videoId] ?: LikeStatus.INDIFFERENT,
                    onToggleLike = { controller.toggleLike(activeSong) },
                    onPlayPause = controller::togglePlayPause,
                    onNext = controller::nextTrack,
                    onPrevious = controller::previousTrack,
                    previousRestarts = { controller.audioEngine.playbackPosition.positionMs > 4_000L },
                    currentPlaybackSong = { controller.currentSong.value },
                    onBlockedControl = {},
                    onSeek = controller::seekTo,
                    onSeekFraction = controller::seekFraction,
                    onToggleShuffle = controller::toggleShuffle,
                    onCycleRepeat = controller::cycleRepeat,
                    onToggleAutoplay = controller::toggleAutoplay,
                    onJumpTo = controller::jumpToQueueIndex,
                    onRemoveFromQueue = controller::removeFromQueue,
                    onMoveInQueue = controller::moveInQueue,
                    onClearQueue = controller::clearQueue,
                    onQueueSongMenu = { _, s -> controller.openSongMenu(s) },
                    onQueueAddAllToPlaylist = { list ->
                        list.firstOrNull()?.let { controller.songForPlaylistPicker.value = it }
                    },
                    onOpenMenu = { controller.openSongMenu(activeSong) },
                    onOpenAlbum = controller::openAlbum,
                    onOpenArtist = controller::openArtist,
                    onOpenPlaybackSource = { controller.nowPlayingOpen.value = false },
                    onListenTogether = {
                        if (isFullscreen) onToggleFullscreen(false)
                        controller.nowPlayingOpen.value = false
                        controller.openSettingsCategory("LISTEN_TOGETHER")
                    },
                    lyrics = lyrics,
                    lyricsSource = lyricsSource,
                    lyricsProviderStates = lyricsStates,
                    onSelectLyricsProvider = controller::selectLyricsProvider,
                    lyricsUnavailable = lyricsUnavailable,
                    lyricsOffsetOpen = lyricsOffsetOpen,
                    onDismissLyricsOffset = { controller.lyricsOffsetOpen.value = false },
                    windowWidth = maxWidth,
                    windowHeight = maxHeight,
                    menuOpen = { controller.songMenuTarget.value != null },
                )

                // Top bar (back dropdown, fullscreen, close): hidden cleanly until the cursor hovers near the top edge.
                val topControlsAlpha by animateFloatAsState(
                    targetValue = if (hoverTop) 1f else 0f,
                    animationSpec = tween(200),
                    label = "overlayTopControlsAlpha",
                )
                if (topControlsAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .zIndex(10f)
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .alpha(topControlsAlpha),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassOverlayIconButton(
                                icon = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Back",
                                onClick = {
                                    if (isFullscreen) onToggleFullscreen(false)
                                    controller.nowPlayingOpen.value = false
                                },
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlassOverlayIconButton(
                                    icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = if (isFullscreen) "Exit Full Screen" else "Full Screen",
                                    onClick = {
                                        onToggleFullscreen(!isFullscreen)
                                    },
                                )
                                GlassOverlayIconButton(
                                    icon = Icons.Rounded.Close,
                                    contentDescription = "Close Player Preview",
                                    onClick = {
                                        if (isFullscreen) onToggleFullscreen(false)
                                        controller.nowPlayingOpen.value = false
                                    },
                                )
                            }
                        }
                    }
                }

                // Bottom-left hover pills: ONLY shown when hovering bottom-left on the Lyrics page.
                AnimatedVisibility(
                    visible = lyricsOpenNow && hoverBottomLeft,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = 20.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassOverlayActionButton(
                            icon = Icons.Rounded.MusicNote,
                            label = "Current Playing",
                            onClick = {
                                paneNonce++
                                paneBridge.paneSelectionRequest = paneNonce to "MAIN"
                            },
                        )
                        GlassOverlayActionButton(
                            icon = Icons.Rounded.Lyrics,
                            label = "Lyrics",
                            onClick = {
                                paneNonce++
                                paneBridge.paneSelectionRequest = paneNonce to "LYRICS"
                            },
                        )
                        GlassOverlayActionButton(
                            icon = Icons.AutoMirrored.Rounded.QueueMusic,
                            label = "Queue",
                            onClick = {
                                paneNonce++
                                paneBridge.paneSelectionRequest = paneNonce to "QUEUE"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassOverlayIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        color = Color(0xFF14161D).copy(alpha = 0.54f),
        contentColor = Color.White,
        shape = CircleShape,
        border = BorderStroke(
            0.75.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f),
                ),
            ),
        ),
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun GlassOverlayActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        color = Color(0xFF14161D).copy(alpha = 0.58f),
        contentColor = Color.White,
        shape = CircleShape,
        border = BorderStroke(
            1.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f),
                ),
            ),
        ),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
        }
    }
}

@Composable
private fun DesktopFullscreenPlayerWindow(
    controller: DesktopAppController,
    windowIcon: BitmapPainter?,
    bounds: java.awt.Rectangle,
    onToggleFullscreen: (Boolean) -> Unit,
) {
    val fsState = rememberWindowState(
        placement = WindowPlacement.Floating,
        position = WindowPosition(bounds.x.dp, bounds.y.dp),
        size = DpSize(bounds.width.coerceAtLeast(960).dp, bounds.height.coerceAtLeast(600).dp),
    )
    Window(
        onCloseRequest = { onToggleFullscreen(false) },
        state = fsState,
        title = "VetroWave",
        icon = windowIcon,
        undecorated = true,
        resizable = false,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown) {
                when {
                    event.key == Key.Escape || event.key == Key.F11 || event.key == Key.F10 -> {
                        onToggleFullscreen(false)
                        true
                    }
                    event.isCtrlPressed && event.isShiftPressed && event.key == Key.F -> {
                        onToggleFullscreen(false)
                        true
                    }
                    event.key == Key.Spacebar -> {
                        controller.togglePlayPause()
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        },
    ) {
        LaunchedEffect(Unit) {
            javax.swing.SwingUtilities.invokeLater {
                this@Window.window.toFront()
                this@Window.window.requestFocus()
                this@Window.window.requestFocusInWindow()
            }
        }
        val themeMode by DesktopSettings.themeMode.collectAsState()
        val preset by DesktopSettings.vetroThemePreset.collectAsState()
        val glassStyle by DesktopSettings.glassStyle.collectAsState()
        val appFont by DesktopSettings.appFont.collectAsState()
        val accentArgb by DesktopSettings.accentColorArgb.collectAsState()
        val liquidGlass by DesktopSettings.liquidGlass.collectAsState()
        val progressiveBlur by DesktopSettings.progressiveBlur.collectAsState()
        val followArt by DesktopSettings.followAlbumArt.collectAsState()
        val customIsDark by DesktopSettings.customThemeIsDark.collectAsState()
        val customPrimary by DesktopSettings.customPrimaryArgb.collectAsState()
        val customSecondary by DesktopSettings.customSecondaryArgb.collectAsState()
        val customBackdrop by DesktopSettings.customBackdropArgb.collectAsState()
        val currentSong by controller.currentSong.collectAsState()
        val systemDark = isSystemInDarkTheme()
        val darkTheme = when (themeMode) {
            DesktopThemeMode.DARK -> true
            DesktopThemeMode.LIGHT -> false
            DesktopThemeMode.SYSTEM -> systemDark
        }
        val artPalette = rememberArtworkPalette(
            imageUrl = currentSong?.thumbnailUrl?.artworkAt(CARD_ART_PX),
            dark = darkTheme,
            artPx = CARD_ART_PX,
        )
        val themeSpec = resolveDesktopThemeSpec(
            preset = preset,
            darkTheme = darkTheme,
            customIsDark = customIsDark,
            customPrimaryArgb = customPrimary,
            customSecondaryArgb = customSecondary,
            customBackdropArgb = customBackdrop,
            followAlbumArt = followArt,
            albumPalette = if (currentSong != null) artPalette else null,
        )
        VetroDesktopTheme(
            darkTheme = darkTheme,
            spec = themeSpec,
            glassStyle = glassStyle,
            accentColorArgb = accentArgb,
            appFont = appFont,
            liquidGlass = liquidGlass,
            progressiveBlur = progressiveBlur,
        ) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NowPlayingOverlay(
                        controller = controller,
                        isFullscreen = true,
                        onToggleFullscreen = onToggleFullscreen,
                    )
                    DesktopModals(controller = controller)
                }
            }
        }
    }
}
