package me.priyanshu.vetrowave.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.player.SyncedLyricsPanel
import com.music.bitchord.ui.player.sharedPlayerNextPainter
import com.music.bitchord.ui.player.sharedPlayerPausePainter
import com.music.bitchord.ui.player.sharedPlayerPlayPainter
import com.music.bitchord.ui.player.sharedPlayerPreviousPainter
import com.music.bitchord.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.delay
import me.priyanshu.vetrowave.desktop.state.DesktopAppController
import me.priyanshu.vetrowave.desktop.state.DesktopSettings
import me.priyanshu.vetrowave.desktop.state.DesktopThemeMode
import me.priyanshu.vetrowave.desktop.state.MiniPlayerDrawer
import me.priyanshu.vetrowave.desktop.theme.VetroDesktopTheme
import me.priyanshu.vetrowave.desktop.theme.resolveDesktopThemeSpec

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ApplicationScope.DesktopMiniPlayerWindow(
    controller: DesktopAppController,
    windowIcon: Painter?,
    onFocusMainWindow: () -> Unit,
) {
    val open by controller.miniPlayerOpen.collectAsState()
    val currentSong by controller.currentSong.collectAsState()
    val activeSong = currentSong
    if (!open || activeSong == null) return

    val drawer by controller.miniPlayerDrawer.collectAsState()
    val alwaysOnTop by DesktopSettings.miniPlayerAlwaysOnTop.collectAsState()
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

    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        DesktopThemeMode.DARK -> true
        DesktopThemeMode.LIGHT -> false
        DesktopThemeMode.SYSTEM -> systemDark
    }

    val expanded = drawer != MiniPlayerDrawer.NONE
    val targetHeight = if (expanded) 564.dp else 152.dp
    val miniState = rememberWindowState(
        size = DpSize(400.dp, targetHeight),
        position = WindowPosition.Aligned(Alignment.BottomEnd),
    )

    LaunchedEffect(drawer) {
        miniState.size = DpSize(miniState.size.width, targetHeight)
    }

    Window(
        onCloseRequest = { controller.miniPlayerOpen.value = false },
        state = miniState,
        title = "VetroWave Mini Player",
        icon = windowIcon,
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = alwaysOnTop,
    ) {
        val artPalette = rememberArtworkPalette(
            imageUrl = activeSong.thumbnailUrl.artworkAt(CARD_ART_PX),
            dark = true,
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
            albumPalette = artPalette,
        )

        VetroDesktopTheme(
            darkTheme = true,
            spec = themeSpec,
            glassStyle = glassStyle,
            accentColorArgb = accentArgb,
            appFont = appFont,
            liquidGlass = liquidGlass,
            progressiveBlur = progressiveBlur,
        ) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                val isPlaying by controller.audioEngine.isPlaying.collectAsState()
                val isLoading by controller.audioEngine.isLoading.collectAsState()
                val durationMs by controller.audioEngine.durationMs.collectAsState()
                val volume by controller.playerHost.volume.level.collectAsState()
                val autoplay by controller.autoplayEnabled.collectAsState()
                val preferMusicOnly by controller.preferMusicOnly.collectAsState()
                val likeMap by controller.likeStatusMap.collectAsState()
                val isLiked = likeMap[activeSong.videoId] == LikeStatus.LIKE
                val queue by controller.queue.collectAsState()
                val queueIdx by controller.queueIndex.collectAsState()
                val playHistory by controller.playHistory.collectAsState()
                val lyricsLines by controller.lyricsLines.collectAsState()
                val lyricsUnavailable by controller.lyricsUnavailable.collectAsState()

                val posState = controller.audioEngine.playbackPosition
                var posMs by remember(activeSong.videoId) { mutableLongStateOf(posState.positionMs) }
                var scrubFrac by remember(activeSong.videoId) { mutableStateOf<Float?>(null) }
                LaunchedEffect(activeSong.videoId, isPlaying) {
                    while (true) {
                        if (scrubFrac == null) posMs = posState.positionMs
                        delay(200L)
                    }
                }
                val displayedPosMs = scrubFrac?.let { (it * durationMs).toLong() } ?: posMs
                val progress = scrubFrac
                    ?: if (durationMs > 0L) (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                val remainingMs = (durationMs - displayedPosMs).coerceAtLeast(0L)

                var showVolumePopover by remember { mutableStateOf(false) }
                var showMoreMenu by remember { mutableStateOf(false) }
                var queueTab by remember { mutableIntStateOf(0) } // 0 = Playing Next, 1 = History
                var savedVolumeBeforeMute by remember { mutableFloatStateOf(volume.coerceAtLeast(0.4f)) }

                val tintTop by animateColorAsState(artPalette.accent.copy(alpha = 0.55f), tween(600))
                val tintBottom by animateColorAsState(artPalette.wash.copy(alpha = 0.72f), tween(600))

                Surface(
                    color = Color(0xFF1A1C24).copy(alpha = 0.90f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    shadowElevation = 24.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        tintTop,
                                        Color(0xFF14161D).copy(alpha = 0.76f),
                                        tintBottom,
                                    ),
                                ),
                            ),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Top Draggable Strip + Header (Album Art, Title, Artist — Album, Expand & Close)
                            WindowDraggableArea(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AsyncImage(
                                        model = activeSong.thumbnailUrl.artworkAt(200),
                                        contentDescription = activeSong.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(if (expanded) 48.dp else 58.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(Color.White.copy(alpha = 0.12f))
                                            .clickable {
                                                onFocusMainWindow()
                                                controller.nowPlayingOpen.value = true
                                                controller.miniPlayerOpen.value = false
                                            },
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = activeSong.title,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val sub = listOfNotNull(
                                            activeSong.artist.takeIf { it.isNotBlank() },
                                            activeSong.albumName?.takeIf { it.isNotBlank() },
                                        ).joinToString(" — ")
                                        Text(
                                            text = sub.ifBlank { "VetroWave" },
                                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                            color = Color.White.copy(alpha = 0.72f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.align(Alignment.Top),
                                    ) {
                                        IconButton(
                                            onClick = {
                                                onFocusMainWindow()
                                                controller.nowPlayingOpen.value = true
                                                controller.miniPlayerOpen.value = false
                                            },
                                            modifier = Modifier.size(26.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.OpenInFull,
                                                contentDescription = "Expand to Full Player",
                                                tint = Color.White.copy(alpha = 0.76f),
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = { controller.miniPlayerOpen.value = false },
                                            modifier = Modifier.size(26.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Close Mini Player",
                                                tint = Color.White.copy(alpha = 0.76f),
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            // Middle Expanded Drawer: Queue (Playing Next | History) OR Synced Lyrics
                            if (drawer == MiniPlayerDrawer.QUEUE) {
                                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    // Segmented toggle: Playing Next | History
                                    Surface(
                                        color = Color.White.copy(alpha = 0.10f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 6.dp),
                                    ) {
                                        Row(modifier = Modifier.padding(3.dp)) {
                                            listOf("Playing Next", "History").forEachIndexed { idx, label ->
                                                val active = queueTab == idx
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(7.dp))
                                                        .background(
                                                            if (active) Color.Black.copy(alpha = 0.55f) else Color.Transparent,
                                                        )
                                                        .clickable { queueTab = idx }
                                                        .padding(vertical = 6.dp),
                                                ) {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                                        ),
                                                        color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = if (queueTab == 0) "Playing Next" else "History",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = {
                                                    if (queueTab == 0) controller.clearUpcomingQueue() else controller.clearPlayHistory()
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = "Clear",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            if (queueTab == 0) {
                                                IconButton(onClick = { controller.toggleAutoplay() }, modifier = Modifier.size(28.dp)) {
                                                    Icon(
                                                        Icons.Rounded.AllInclusive,
                                                        contentDescription = "Autoplay",
                                                        tint = if (autoplay) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.55f),
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val itemsToShow: List<Pair<Int, Song>> = if (queueTab == 0) {
                                        queue.mapIndexedNotNull { idx, s -> if (idx > queueIdx) idx to s else null }
                                    } else {
                                        playHistory.mapIndexed { idx, s -> idx to s }
                                    }

                                    if (itemsToShow.isEmpty()) {
                                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            Text(
                                                text = if (queueTab == 0) "End of upcoming queue." else "No playback history yet.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.62f),
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            itemsIndexed(itemsToShow, key = { i, pair -> "${queueTab}_${pair.second.videoId}_$i" }) { _, (origIdx, itemSong) ->
                                                MiniQueueRow(song = itemSong) {
                                                    if (queueTab == 0) controller.jumpToQueueIndex(origIdx)
                                                    else controller.playSong(itemSong)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (drawer == MiniPlayerDrawer.LYRICS) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp),
                                ) {
                                    val lines = lyricsLines
                                    when {
                                        lines == null && !lyricsUnavailable -> {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                modifier = Modifier.align(Alignment.Center).size(24.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                        lines.isNullOrEmpty() -> {
                                            Text(
                                                text = "Lyrics unavailable for this track.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White.copy(alpha = 0.72f),
                                                modifier = Modifier.align(Alignment.Center),
                                            )
                                        }
                                        else -> {
                                            SyncedLyricsPanel(
                                                lines = lines,
                                                trackKey = activeSong.videoId,
                                                position = controller.audioEngine.playbackPosition,
                                                looking = false,
                                                isPlaying = isPlaying,
                                                onSeekToLine = controller::seekTo,
                                                centerFocus = true,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }

                            // Footer: Elapsed / Scrub Bar / -Remaining + Bottom Transport Bar
                            var barWidthPx by remember { mutableIntStateOf(1) }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(14.dp)
                                        .onPointerEvent(PointerEventType.Press) { event ->
                                            val x = event.changes.firstOrNull()?.position?.x ?: return@onPointerEvent
                                            scrubFrac = (x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                        }
                                        .onPointerEvent(PointerEventType.Move) { event ->
                                            if (scrubFrac != null) {
                                                val x = event.changes.firstOrNull()?.position?.x ?: return@onPointerEvent
                                                scrubFrac = (x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                            }
                                        }
                                        .onPointerEvent(PointerEventType.Release) {
                                            val target = scrubFrac
                                            scrubFrac = null
                                            if (target != null && durationMs > 0L) {
                                                controller.seekTo((target * durationMs).toLong())
                                            }
                                        },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.22f)),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(progress)
                                                .height(4.dp)
                                                .background(Color.White.copy(alpha = 0.92f)),
                                        )
                                    }
                                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                                        val density = androidx.compose.ui.platform.LocalDensity.current
                                        LaunchedEffect(maxWidth) {
                                            barWidthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(1) }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = formatTimeMs(displayedPosMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.70f),
                                    )
                                    Text(
                                        text = "-${formatTimeMs(remainingMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.70f),
                                    )
                                }

                                if (showVolumePopover) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            if (volume <= 0.01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.78f),
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Slider(
                                            value = volume,
                                            onValueChange = { controller.playerHost.volume.set(it) },
                                            colors = SliderDefaults.colors(
                                                thumbColor = Color.White,
                                                activeTrackColor = Color.White,
                                                inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                                            ),
                                            modifier = Modifier.weight(1f).height(22.dp),
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    // Left: Volume + ⋯ More Menu
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        IconButton(
                                            onClick = { showVolumePopover = !showVolumePopover },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                if (volume <= 0.01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = "Volume",
                                                tint = if (showVolumePopover) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Box {
                                            IconButton(
                                                onClick = { showMoreMenu = true },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.MoreHoriz,
                                                    contentDescription = "More actions",
                                                    tint = Color.White.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = showMoreMenu,
                                                onDismissRequest = { showMoreMenu = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(if (isLiked) "Remove from Liked Songs" else "Like Song") },
                                                    leadingIcon = {
                                                        Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = null)
                                                    },
                                                    onClick = {
                                                        controller.toggleLike(activeSong)
                                                        showMoreMenu = false
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(if (preferMusicOnly) "Convert to video" else "Convert to audio") },
                                                    leadingIcon = {
                                                        Icon(if (preferMusicOnly) Icons.Rounded.Videocam else Icons.Rounded.MusicNote, contentDescription = null)
                                                    },
                                                    onClick = {
                                                        controller.togglePreferAudioVideo()
                                                        showMoreMenu = false
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Add to Playlist") },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                                                    onClick = {
                                                        showMoreMenu = false
                                                        onFocusMainWindow()
                                                        controller.songForPlaylistPicker.value = activeSong
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(if (volume > 0.01f) "Mute Audio" else "Unmute Audio") },
                                                    leadingIcon = {
                                                        Icon(
                                                            if (volume > 0.01f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                            contentDescription = null,
                                                        )
                                                    },
                                                    onClick = {
                                                        if (volume > 0.01f) {
                                                            savedVolumeBeforeMute = volume
                                                            controller.playerHost.volume.set(0f)
                                                        } else {
                                                            controller.playerHost.volume.set(savedVolumeBeforeMute.coerceAtLeast(0.4f))
                                                        }
                                                        showMoreMenu = false
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    // Center: Previous, Play/Pause, Next (identical to full-screen preview)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        IconButton(onClick = controller::previousTrack, modifier = Modifier.size(34.dp)) {
                                            Icon(
                                                painter = sharedPlayerPreviousPainter(),
                                                contentDescription = "Previous",
                                                tint = Color.White,
                                                modifier = Modifier.size(21.dp),
                                            )
                                        }
                                        IconButton(onClick = controller::togglePlayPause, modifier = Modifier.size(38.dp)) {
                                            if (isLoading) {
                                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(
                                                    painter = if (isPlaying) sharedPlayerPausePainter() else sharedPlayerPlayPainter(),
                                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(25.dp),
                                                )
                                            }
                                        }
                                        IconButton(onClick = controller::nextTrack, modifier = Modifier.size(34.dp)) {
                                            Icon(
                                                painter = sharedPlayerNextPainter(),
                                                contentDescription = "Next",
                                                tint = Color.White,
                                                modifier = Modifier.size(21.dp),
                                            )
                                        }
                                    }

                                    // Right: Lyrics Toggle, Queue Toggle
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (drawer == MiniPlayerDrawer.LYRICS) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                                                .clickable {
                                                    controller.miniPlayerDrawer.value =
                                                        if (drawer == MiniPlayerDrawer.LYRICS) MiniPlayerDrawer.NONE else MiniPlayerDrawer.LYRICS
                                                },
                                        ) {
                                            Icon(AppleLyricsQuoteIcon, contentDescription = "Lyrics", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (drawer == MiniPlayerDrawer.QUEUE) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                                                .clickable {
                                                    controller.miniPlayerDrawer.value =
                                                        if (drawer == MiniPlayerDrawer.QUEUE) MiniPlayerDrawer.NONE else MiniPlayerDrawer.QUEUE
                                                },
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniQueueRow(song: Song, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AsyncImage(
            model = song.thumbnailUrl.artworkAt(100),
            contentDescription = song.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White.copy(alpha = 0.12f)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!song.durationText.isNullOrBlank()) {
            Text(
                text = song.durationText.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.62f),
            )
        }
    }
}
