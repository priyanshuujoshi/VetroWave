package me.priyanshu.vetrowave.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.menuAnchor
import com.music.bitchord.ui.player.sharedPlayerPlayPainter
import me.priyanshu.vetrowave.desktop.state.DesktopAppController
import me.priyanshu.vetrowave.desktop.state.DesktopSettings

private val PosterGradients = listOf(
    listOf(Color(0xFF1F7A8C), Color(0xFF3E4EB8), Color(0xFF1A2552)),
    listOf(Color(0xFF3E8E24), Color(0xFF1B5E20), Color(0xFF0E2F16)),
    listOf(Color(0xFF0D99FF), Color(0xFF0077E6), Color(0xFF034488)),
    listOf(Color(0xFF0B6FA4), Color(0xFF1A3A70), Color(0xFF111C38)),
    listOf(Color(0xFFC6285A), Color(0xFF7B1FA2), Color(0xFF2E1248)),
    listOf(Color(0xFFD97706), Color(0xFFB45309), Color(0xFF451A03)),
)

@Composable
fun DesktopAppleHomeContent(
    controller: DesktopAppController,
) {
    val homeState by controller.homeState.collectAsState()
    val refreshing by controller.homeRefreshing.collectAsState()
    val loadingMore by controller.homeLoadingMore.collectAsState()
    val chips by controller.homeChips.collectAsState()
    val selectedChip by controller.selectedHomeChip.collectAsState()
    val signedIn by controller.signedIn.collectAsState()
    val account by controller.account.collectAsState()
    val bannerDismissed by DesktopSettings.signInBannerDismissed.collectAsState()
    val userName by DesktopSettings.userName.collectAsState()
    val logo by DesktopSettings.desktopLogo.collectAsState()
    val listenerDisplay = userName.ifBlank { account?.name.orEmpty() }.ifBlank { null }

    val listState = rememberLazyListState()

    Column(modifier = Modifier.fillMaxSize()) {
        DesktopHomeHeader(
            greetingPeriod = controller.greetingPeriod(),
            userName = listenerDisplay,
            signedIn = signedIn,
            bannerDismissed = bannerDismissed,
            onOpenSignIn = { controller.signInDialogOpen.value = true },
            onDismissBanner = { DesktopSettings.dismissSignInBanner() },
            trailing = {
                IconButton(
                    onClick = { controller.loadHome(reset = false) },
                    enabled = !refreshing,
                    modifier = Modifier.size(34.dp),
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Refresh Home",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            },
        )

        if (chips.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chips.forEach { chip ->
                    val isSelected = selectedChip?.params == chip.params
                    Surface(
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else glassContainerColor(0.30f),
                        shape = RoundedCornerShape(9.dp),
                        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else glassSpecularBorder(),
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { controller.selectHomeChip(if (isSelected) null else chip) },
                    ) {
                        Text(
                            text = chip.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        when (val state = homeState) {
            UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            is UiState.Error -> MessageState(state.message, actionLabel = "Retry", onAction = { controller.loadHome(reset = true) })

            is UiState.Success -> {
                val shelves = state.data
                LaunchedEffect(listState, shelves.size, loadingMore) {
                    snapshotFlow {
                        val info = listState.layoutInfo
                        (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
                    }.collect { (last, total) ->
                        if (!loadingMore && total > 0 && last >= total - 2) controller.loadMoreHome()
                    }
                }

                if (shelves.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No recommendations available yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    val songCandidateItems = shelves
                        .flatMap { it.items }
                        .filter { it.videoId != null && it.browseId == null && !it.isVideo }
                        .distinctBy { it.videoId }

                    val featuredShelf = shelves.firstOrNull { !it.isSongShelf() } ?: shelves.firstOrNull()
                    val remainingShelves = shelves.filter { it !== featuredShelf }
                    val hasExplicitSongShelf = remainingShelves.any { it.isSongShelf() }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(26.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (featuredShelf != null && featuredShelf.items.isNotEmpty()) {
                            item(key = "featured_top_picks") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    HomeShelfHeading(
                                        title = if (featuredShelf.title.isNotBlank()) featuredShelf.title else "Top Picks for You",
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 28.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        items(featuredShelf.items.take(12), key = { it.videoId ?: it.browseId ?: it.title }) { item ->
                                            val idx = featuredShelf.items.indexOf(item).coerceAtLeast(0)
                                            AppleMusicPosterCard(
                                                item = item,
                                                gradientColors = PosterGradients[idx % PosterGradients.size],
                                                logo = logo,
                                                onClick = { controller.openShelfItem(item, featuredShelf.title) },
                                                onMore = item.videoId?.let { vid ->
                                                    {
                                                        controller.openSongMenu(
                                                            Song(
                                                                videoId = vid,
                                                                title = item.title,
                                                                artist = item.subtitle,
                                                                thumbnailUrl = item.thumbnailUrl,
                                                                isVideo = item.isVideo,
                                                            ),
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!hasExplicitSongShelf && songCandidateItems.size >= 4) {
                            item(key = "home_balanced_quick_picks_grid") {
                                AppleSongGridShelf(
                                    title = "Quick Picks & Songs",
                                    items = songCandidateItems.take(24),
                                    onItemClick = { item -> controller.openShelfItem(item, "Quick Picks & Songs") },
                                    onSongMore = { item ->
                                        item.videoId?.let { vid ->
                                            controller.openSongMenu(
                                                Song(
                                                    videoId = vid,
                                                    title = item.title,
                                                    artist = item.subtitle,
                                                    thumbnailUrl = item.thumbnailUrl,
                                                    isVideo = item.isVideo,
                                                ),
                                            )
                                        }
                                    },
                                    onAddToPlaylist = { item ->
                                        item.videoId?.let { vid ->
                                            controller.songForPlaylistPicker.value = Song(
                                                videoId = vid,
                                                title = item.title,
                                                artist = item.subtitle,
                                                thumbnailUrl = item.thumbnailUrl,
                                                isVideo = item.isVideo,
                                            )
                                        }
                                    },
                                )
                            }
                        }

                        remainingShelves.forEachIndexed { sIdx, shelf ->
                            if (shelf.items.isEmpty()) return@forEachIndexed
                            item(key = "home_shelf_${sIdx}_${shelf.title}") {
                                if (shelf.isSongShelf()) {
                                    AppleSongGridShelf(
                                        title = shelf.title.ifBlank { "Recommended Songs" },
                                        items = shelf.items,
                                        onItemClick = { item -> controller.openShelfItem(item, shelf.title) },
                                        onSongMore = { item ->
                                            item.videoId?.let { vid ->
                                                controller.openSongMenu(
                                                    Song(
                                                        videoId = vid,
                                                        title = item.title,
                                                        artist = item.subtitle,
                                                        thumbnailUrl = item.thumbnailUrl,
                                                        isVideo = item.isVideo,
                                                    ),
                                                )
                                            }
                                        },
                                        onAddToPlaylist = { item ->
                                            item.videoId?.let { vid ->
                                                controller.songForPlaylistPicker.value = Song(
                                                    videoId = vid,
                                                    title = item.title,
                                                    artist = item.subtitle,
                                                    thumbnailUrl = item.thumbnailUrl,
                                                    isVideo = item.isVideo,
                                                )
                                            }
                                        },
                                    )
                                } else {
                                    // If a shelf mixes individual songs + playlists, surface songs in a compact grid as well
                                    val shelfSongs = shelf.items.filter { it.videoId != null && it.browseId == null && !it.isVideo }
                                    val shelfCollections = shelf.items.filterNot { it.videoId != null && it.browseId == null && !it.isVideo }
                                    if (shelfSongs.size >= 4 && shelfCollections.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                                            AppleSongGridShelf(
                                                title = shelf.title,
                                                items = shelfSongs,
                                                onItemClick = { item -> controller.openShelfItem(item, shelf.title) },
                                                onSongMore = { item ->
                                                    item.videoId?.let { vid ->
                                                        controller.openSongMenu(
                                                            Song(
                                                                videoId = vid,
                                                                title = item.title,
                                                                artist = item.subtitle,
                                                                thumbnailUrl = item.thumbnailUrl,
                                                                isVideo = item.isVideo,
                                                            ),
                                                        )
                                                    }
                                                },
                                                onAddToPlaylist = { item ->
                                                    item.videoId?.let { vid ->
                                                        controller.songForPlaylistPicker.value = Song(
                                                            videoId = vid,
                                                            title = item.title,
                                                            artist = item.subtitle,
                                                            thumbnailUrl = item.thumbnailUrl,
                                                            isVideo = item.isVideo,
                                                        )
                                                    }
                                                },
                                            )
                                            DesktopShelfCarousel(
                                                shelf = shelf.copy(title = "${shelf.title} Collections", items = shelfCollections),
                                                onItemClick = { item -> controller.openShelfItem(item, shelf.title) },
                                                onSongMore = { item ->
                                                    item.videoId?.let { vid ->
                                                        controller.openSongMenu(
                                                            Song(
                                                                videoId = vid,
                                                                title = item.title,
                                                                artist = item.subtitle,
                                                                thumbnailUrl = item.thumbnailUrl,
                                                                isVideo = item.isVideo,
                                                            ),
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    } else {
                                        DesktopShelfCarousel(
                                            shelf = shelf,
                                            onItemClick = { item -> controller.openShelfItem(item, shelf.title) },
                                            onSongMore = { item ->
                                                item.videoId?.let { vid ->
                                                    controller.openSongMenu(
                                                        Song(
                                                            videoId = vid,
                                                            title = item.title,
                                                            artist = item.subtitle,
                                                            thumbnailUrl = item.thumbnailUrl,
                                                            isVideo = item.isVideo,
                                                        ),
                                                    )
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (loadingMore) {
                            item(key = "home_loading_more") {
                                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun HomeShelf.isSongShelf(): Boolean {
    if (items.isEmpty()) return false
    val songCount = items.count { it.videoId != null && it.browseId == null && !it.isVideo }
    return songCount * 2 >= items.size
}

@Composable
private fun AppleSongGridShelf(
    title: String,
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onSongMore: (ShelfItem) -> Unit,
    onAddToPlaylist: (ShelfItem) -> Unit,
) {
    if (items.isEmpty()) return
    val columns = remember(items) { items.chunked(4) }
    val dark = MaterialTheme.colorScheme.background.let { (it.red + it.green + it.blue) / 3f < 0.5f }
    val rowDividerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.048f else 0.06f)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeShelfHeading(title = title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(columns) { colItems ->
                Column(modifier = Modifier.width(340.dp)) {
                    colItems.forEachIndexed { idx, item ->
                        val interaction = remember { MutableInteractionSource() }
                        val hovered by interaction.collectIsHoveredAsState()
                        val hoverBg by animateColorAsState(
                            targetValue = if (hovered) {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.06f else 0.04f)
                            } else {
                                Color.Transparent
                            },
                            animationSpec = tween(120),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(hoverBg)
                                .clickable(interactionSource = interaction, indication = null) { onItemClick(item) }
                                .padding(horizontal = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!item.thumbnailUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = item.thumbnailUrl.artworkAt(120),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                if (hovered) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.45f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = sharedPlayerPlayPainter(),
                                            contentDescription = "Play",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.subtitle.isNotBlank()) {
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (hovered && item.videoId != null) {
                                IconButton(
                                    onClick = { onAddToPlaylist(item) },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = "Add to playlist",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onSongMore(item) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.MoreHoriz,
                                    contentDescription = "More",
                                    tint = if (hovered) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (idx < colItems.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = rowDividerColor,
                                modifier = Modifier.padding(start = 60.dp, end = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeShelfHeading(title: String) {
    Row(
        modifier = Modifier.padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun AppleMusicPosterCard(
    item: ShelfItem,
    gradientColors: List<Color>,
    logo: me.priyanshu.vetrowave.desktop.state.DesktopLogo,
    onClick: () -> Unit,
    onMore: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = if (hovered) 1.02f else 1f

    Box(
        modifier = Modifier
            .width(216.dp)
            .height(294.dp)
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(gradientColors))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        // Subtle background cover wash
        if (!item.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(420),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.24f,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Clean background-free VetroWave V symbol in top-right corner
        VetroWaveSymbolV(
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .size(18.dp),
        )

        // Centered clean artwork emblem
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 34.dp)
                .size(142.dp)
                .clip(if (item.browseId?.startsWith("UC") == true) CircleShape else RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(360),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (hovered) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }

        // Bottom readable scrim + caption & title
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.52f), Color.Black.copy(alpha = 0.78f)),
                    ),
                )
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onMore != null && hovered) {
                    IconButton(onClick = onMore, modifier = Modifier.size(28.dp).menuAnchor()) {
                        Icon(
                            Icons.Rounded.MoreHoriz,
                            contentDescription = "More",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopShelfCarousel(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onSongMore: (ShelfItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HomeShelfHeading(title = shelf.title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(shelf.items, key = { it.videoId ?: it.browseId ?: it.title }) { item ->
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                val isCircle = item.browseId?.startsWith("UC") == true
                val cardWidth = if (item.isVideo) 220.dp else 164.dp
                val artHeight = if (item.isVideo) 124.dp else 164.dp

                Column(
                    modifier = Modifier
                        .width(cardWidth)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(interactionSource = interaction, indication = null) { onItemClick(item) },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(cardWidth)
                            .height(artHeight)
                            .clip(if (isCircle) CircleShape else RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl.artworkAt(360),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (hovered) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.28f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(10.dp)
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                                if (item.videoId != null) {
                                    IconButton(
                                        onClick = { onSongMore(item) },
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp)
                                            .size(30.dp)
                                            .menuAnchor(),
                                    ) {
                                        Icon(Icons.Rounded.MoreHoriz, contentDescription = "More", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private data class OnAirStationSpec(
    val id: String,
    val badgeTitle: String,
    val subTitle: String,
    val accent: Color,
    val bgBrush: List<Color>,
    val stacked: Boolean = false,
)

private val ON_AIR_STATIONS = listOf(
    OnAirStationSpec(
        id = "vetro_1",
        badgeTitle = "1",
        subTitle = "Global Top Hits & New Music",
        accent = Color(0xFFFF2445),
        bgBrush = listOf(Color(0xFFFFFFFF), Color(0xFFF3F4F8)),
    ),
    OnAirStationSpec(
        id = "vetro_hits",
        badgeTitle = "HITS\nHITS\nHITS",
        subTitle = "Chart-Topping Anthems Mix",
        accent = Color(0xFF1D6BFF),
        bgBrush = listOf(Color(0xFFF7FAFF), Color(0xFFEAF2FF)),
        stacked = true,
    ),
    OnAirStationSpec(
        id = "vetro_indie",
        badgeTitle = "INDIE",
        subTitle = "Fresh Indie, Alternative & Folk",
        accent = Color(0xFFD97706),
        bgBrush = listOf(Color(0xFFFFFBF2), Color(0xFFFEF3C7)),
    ),
    OnAirStationSpec(
        id = "vetro_desi",
        badgeTitle = "DESI\nUNO",
        subTitle = "Bollywood, Punjabi & South Asian Hits",
        accent = Color(0xFFDB2777),
        bgBrush = listOf(Color(0xFFFFF7FB), Color(0xFFFCE7F3)),
        stacked = true,
    ),
    OnAirStationSpec(
        id = "vetro_club",
        badgeTitle = "club",
        subTitle = "24/7 Dance, Electronic & Club Mixes",
        accent = Color(0xFF18181B),
        bgBrush = listOf(Color(0xFFFFFFFF), Color(0xFFECECF1)),
    ),
    OnAirStationSpec(
        id = "vetro_chill",
        badgeTitle = "Chill",
        subTitle = "Ambient, Acoustic & Lo-Fi Calm",
        accent = Color(0xFF0EA5E9),
        bgBrush = listOf(Color(0xFFF5FBFF), Color(0xFFE0F2FE)),
    ),
)

private data class GenreRadioStationSpec(
    val title: String,
    val description: String,
    val colors: List<Color>,
)

private val TOP_GENRE_STATIONS = listOf(
    GenreRadioStationSpec("Hip-Hop", "VetroWave Hip-Hop", listOf(Color(0xFF2858C8), Color(0xFF0E296B))),
    GenreRadioStationSpec("Pop", "VetroWave Pop", listOf(Color(0xFFEA4C89), Color(0xFFA4174E))),
    GenreRadioStationSpec("Classic Rock", "VetroWave Rock", listOf(Color(0xFFCF5C28), Color(0xFF7B280D))),
    GenreRadioStationSpec("Smooth Jazz", "VetroWave Jazz", listOf(Color(0xFF3A739C), Color(0xFF183850))),
    GenreRadioStationSpec("Alternative", "VetroWave Alt", listOf(Color(0xFF939B1D), Color(0xFF474E0A))),
    GenreRadioStationSpec("Dance", "VetroWave Dance", listOf(Color(0xFF009B72), Color(0xFF004F3A))),
    GenreRadioStationSpec("Lo-Fi", "Study & Late Night Beats", listOf(Color(0xFF543E8E), Color(0xFF26184C))),
    GenreRadioStationSpec("K-Pop", "VetroWave K-Pop", listOf(Color(0xFFB52B92), Color(0xFF5A104B))),
)

@Composable
fun DesktopRadioScreen(
    controller: DesktopAppController,
) {
    val homeState by controller.homeState.collectAsState()
    val exploreState by controller.exploreState.collectAsState()
    val libraryState by controller.libraryState.collectAsState()
    val dark = MaterialTheme.colorScheme.background.let { (it.red + it.green + it.blue) / 3f < 0.5f }
    val rowDividerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.048f else 0.06f)

    val homeItems = remember(homeState) {
        (homeState as? UiState.Success)?.data.orEmpty().flatMap { it.items }
    }
    val lib = (libraryState as? UiState.Success)?.data
    val episodes = remember(homeItems, lib) {
        val candidates = homeItems.filter { it.videoId != null || !it.browseId.isNullOrBlank() }
        candidates.take(15)
    }
    val artistTakeovers = remember(homeItems, lib) {
        val artists = homeItems.filter { it.browseId?.startsWith("UC") == true }
        val pool = if (artists.size >= 6) artists else homeItems.filter { !it.thumbnailUrl.isNullOrBlank() }
        pool.take(12)
    }
    val hostedSessions = remember(homeItems) {
        homeItems.filter { !it.thumbnailUrl.isNullOrBlank() && it.browseId?.startsWith("UC") != true }.drop(4).take(10)
            .ifEmpty { homeItems.take(8) }
    }
    val exploreGenres = remember(exploreState) {
        val loaded = (exploreState as? UiState.Success)?.data.orEmpty().flatMap { it.items }.distinctBy { it.title }
        loaded.take(24)
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 18.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // 1. Page Heading
        item(key = "radio_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Radio",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                IconButton(
                    onClick = {
                        controller.loadHome(reset = false)
                        controller.loadExplore()
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Radio", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // 2. On Air Now (6 crisp brand station cards matching Apple Music Radio)
        item(key = "radio_on_air") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeShelfHeading(title = "On Air Now")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(ON_AIR_STATIONS, key = { it.id }) { st ->
                        val songHint = remember(homeItems, st.id) {
                            when (st.id) {
                                "vetro_1" -> homeItems.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                                "vetro_hits" -> homeItems.drop(2).firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                                "vetro_indie" -> homeItems.drop(4).firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                                "vetro_desi" -> homeItems.drop(6).firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                                "vetro_club" -> homeItems.drop(8).firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                                else -> homeItems.drop(10).firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                            }
                        }
                        Column(
                            modifier = Modifier.width(214.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                        Surface(
                            color = Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(126.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    controller.openRadioStationDetail(
                                        title = "${st.badgeTitle.replace("\n", " ")} Radio",
                                        query = st.subTitle,
                                        subtitle = st.subTitle,
                                        artworkUrl = songHint?.thumbnailUrl,
                                    )
                                },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Brush.verticalGradient(st.bgBrush))
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    text = st.badgeTitle,
                                    color = st.accent,
                                    fontSize = when {
                                        st.badgeTitle == "1" -> 54.sp
                                        st.stacked -> 24.sp
                                        else -> 32.sp
                                    },
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.align(Alignment.CenterStart),
                                )
                                Row(
                                    modifier = Modifier.align(Alignment.BottomStart),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    VetroWaveSymbolV(
                                        tint = Color(0xFF1A1B20),
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "radio",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                        color = Color(0xFF1A1B20),
                                    )
                                }
                            }
                        }
                        Text(
                            text = songHint?.title?.let { "Playing: $it" } ?: st.subTitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        }
                    }
                }
            }
        }

        // 3. Latest Radio Episodes (3-column x 3-row episode grid with indented hairline dividers)
        if (episodes.isNotEmpty()) {
            item(key = "radio_latest_episodes") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeShelfHeading(title = "Latest Radio Episodes")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        items(episodes.chunked(3)) { colItems ->
                            Column(modifier = Modifier.width(356.dp)) {
                                colItems.forEachIndexed { idx, item ->
                                    val eyebrow = when {
                                        idx == 0 -> "VETROWAVE SESSION"
                                        idx == 1 -> "LIVE MIX"
                                        else -> "FEATURED SHOW"
                                    }
                                    RadioEpisodeGridRow(
                                        eyebrow = eyebrow,
                                        title = item.title,
                                        subtitle = item.subtitle.ifBlank { "Curated continuous mix on VetroWave Radio" },
                                        thumbnailUrl = item.thumbnailUrl,
                                        showDivider = idx < colItems.lastIndex,
                                        dividerColor = rowDividerColor,
                                        onClick = {
                                            if (!item.videoId.isNullOrBlank()) {
                                                controller.startRadioStation(
                                                    Song(
                                                        videoId = item.videoId!!,
                                                        title = item.title,
                                                        artist = item.subtitle,
                                                        thumbnailUrl = item.thumbnailUrl,
                                                        isVideo = item.isVideo,
                                                    ),
                                                    item.title,
                                                )
                                            } else {
                                                controller.openShelfItem(item, "Latest Radio Episodes")
                                            }
                                        },
                                        onMore = {
                                            item.videoId?.let { vid ->
                                                controller.openSongMenu(
                                                    Song(
                                                        videoId = vid,
                                                        title = item.title,
                                                        artist = item.subtitle,
                                                        thumbnailUrl = item.thumbnailUrl,
                                                        isVideo = item.isVideo,
                                                    ),
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Artists Take the Mic (3-column x 3-row artist radio takeover strip)
        if (artistTakeovers.isNotEmpty()) {
            item(key = "radio_artist_takeovers") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeShelfHeading(title = "Artists Take the Mic")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        items(artistTakeovers.chunked(3)) { colItems ->
                            Column(modifier = Modifier.width(356.dp)) {
                                colItems.forEachIndexed { idx, item ->
                                    RadioEpisodeGridRow(
                                        eyebrow = "RADIO TAKEOVER",
                                        title = item.title,
                                        subtitle = item.subtitle.ifBlank { "Artist-curated tracks & inspirations on VetroWave" },
                                        thumbnailUrl = item.thumbnailUrl,
                                        showDivider = idx < colItems.lastIndex,
                                        dividerColor = rowDividerColor,
                                        onClick = {
                                            if (!item.videoId.isNullOrBlank()) {
                                                controller.startRadioStation(
                                                    Song(
                                                        videoId = item.videoId!!,
                                                        title = item.title,
                                                        artist = item.subtitle,
                                                        thumbnailUrl = item.thumbnailUrl,
                                                        isVideo = item.isVideo,
                                                    ),
                                                    "${item.title} Radio",
                                                )
                                            } else {
                                                controller.startRadioStation(null, item.title)
                                            }
                                        },
                                        onMore = {
                                            item.videoId?.let { vid ->
                                                controller.openSongMenu(
                                                    Song(
                                                        videoId = vid,
                                                        title = item.title,
                                                        artist = item.subtitle,
                                                        thumbnailUrl = item.thumbnailUrl,
                                                        isVideo = item.isVideo,
                                                    ),
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. VetroWave Music Sessions / Shows Hosted by Artists
        if (hostedSessions.isNotEmpty()) {
            item(key = "radio_sessions") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeShelfHeading(title = "VetroWave Sessions")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(hostedSessions, key = { "sess_${it.browseId ?: it.videoId ?: it.title}" }) { item ->
                            Column(
                                modifier = Modifier
                                    .width(182.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { controller.openShelfItem(item, "VetroWave Sessions") },
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(182.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl.artworkAt(420),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                                                ),
                                            ),
                                    )
                                    Row(
                                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        VetroWaveSymbolV(tint = Color.White, modifier = Modifier.size(12.dp))
                                        Text("Sessions", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                                    }
                                    Text(
                                        text = "${item.title}\nSessions",
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                                    )
                                }
                                Column {
                                    Text(item.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.subtitle.ifBlank { "Live Studio Session" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Top Stations (Square bold genre gradient stations)
        item(key = "radio_top_stations") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeShelfHeading(title = "Top Stations")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(TOP_GENRE_STATIONS, key = { it.title }) { st ->
                        val genreCover = remember(exploreGenres, st.title) {
                            exploreGenres.firstOrNull { it.title.contains(st.title.split(" ").first(), ignoreCase = true) }?.thumbnailUrl
                        }
                        Column(
                            modifier = Modifier
                                .width(182.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    controller.openRadioStationDetail(
                                        title = "${st.title} Station",
                                        query = st.title,
                                        subtitle = st.description,
                                        artworkUrl = genreCover,
                                    )
                                },
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(182.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Brush.verticalGradient(st.colors)),
                            ) {
                                if (!genreCover.isNullOrBlank()) {
                                    AsyncImage(
                                        model = genreCover.artworkAt(400),
                                        contentDescription = st.title,
                                        contentScale = ContentScale.Crop,
                                        alpha = 0.28f,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Row(
                                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    VetroWaveSymbolV(tint = Color.White, modifier = Modifier.size(12.dp))
                                    Text("radio", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.90f))
                                }
                                Text(
                                    text = st.title,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 2,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                                )
                            }
                            Column {
                                Text("${st.title} Station", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                                Text(st.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 7. More to Explore (3-column text + chevron grid with subtle hairline dividers)
        item(key = "radio_more_explore") {
            val fallbackGenres = remember {
                listOf(
                    "Acoustic", "Dance", "Latin",
                    "African", "Electronic", "Metal",
                    "Alternative & Indie", "Feel Good", "Pop",
                    "Bollywood", "Hip-Hop", "R&B",
                    "Classical", "Jazz", "Rock",
                    "Country", "Kids & Family", "Workout",
                ).map { MoodGenre(title = it, browseId = "FEmusic_moods_and_genres", params = it, stripeColor = 0L) }
            }
            val gridGenres = if (exploreGenres.isNotEmpty()) exploreGenres else fallbackGenres
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "More to Explore",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                gridGenres.chunked(3).forEach { rowGenres ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        rowGenres.forEach { genre ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (genre.browseId == "FEmusic_moods_and_genres") {
                                            controller.startRadioStation(null, genre.title)
                                        } else {
                                            controller.openMoodGenre(genre)
                                        }
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = genre.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = rowDividerColor)
                            }
                        }
                        repeat(3 - rowGenres.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioEpisodeGridRow(
    eyebrow: String,
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    showDivider: Boolean,
    dividerColor: Color,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (hovered) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f) else Color.Transparent)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (!thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbnailUrl.artworkAt(220),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (hovered) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painter = sharedPlayerPlayPainter(), contentDescription = "Play", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onMore, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f), modifier = Modifier.size(16.dp))
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = dividerColor,
                modifier = Modifier.padding(start = 88.dp, end = 6.dp),
            )
        }
    }
}
