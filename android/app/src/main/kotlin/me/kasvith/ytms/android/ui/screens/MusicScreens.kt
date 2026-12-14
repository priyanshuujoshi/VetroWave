package me.kasvith.ytms.android.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.util.Calendar
import me.kasvith.ytms.android.model.ArtistPage
import me.kasvith.ytms.android.model.BrowseButton
import me.kasvith.ytms.android.model.BrowsePage
import me.kasvith.ytms.android.model.CollectionPage
import me.kasvith.ytms.android.model.HomePage
import me.kasvith.ytms.android.model.MoodChip
import me.kasvith.ytms.android.model.SearchResults
import me.kasvith.ytms.android.model.SearchSuggestions
import me.kasvith.ytms.android.model.SeeAll
import me.kasvith.ytms.android.model.ShelfItem
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.model.YouTubeLinkTarget
import me.kasvith.ytms.android.ui.components.ArtThumb
import me.kasvith.ytms.android.ui.components.ErrorGlassState
import me.kasvith.ytms.android.ui.components.GlassPillChip
import me.kasvith.ytms.android.ui.components.LiquidGlassContainer
import me.kasvith.ytms.android.ui.components.LiquidGlassMorphPillBar
import me.kasvith.ytms.android.ui.components.LoadingGlassState
import me.kasvith.ytms.android.ui.components.ShelfView
import me.kasvith.ytms.android.ui.components.TrackListRow
import me.kasvith.ytms.android.ui.theme.LocalVetroTheme
import me.kasvith.ytms.android.ui.theme.blendColor

private fun greetingForHour(): String {
  val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
  return when {
    hour < 12 -> "Good morning"
    hour < 17 -> "Good afternoon"
    else -> "Good evening"
  }
}

@Composable
private fun HeaderActionIcons(
  isLoading: Boolean,
  isSignedIn: Boolean,
  accountPhotoUrl: String?,
  onRefresh: () -> Unit,
  onOpenAppearance: () -> Unit,
  onOpenAccountSheet: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  var activeActionIdx by remember { mutableIntStateOf(2) }
  LiquidGlassMorphPillBar(
    itemCount = 3,
    selectedIndex = activeActionIdx,
    onSelectIndex = { idx ->
      activeActionIdx = idx
      when (idx) {
        0 -> onRefresh()
        1 -> onOpenAppearance()
        else -> onOpenAccountSheet()
      }
    },
    elevatedDock = false,
    horizontalPadding = 4.dp,
    verticalPadding = 3.dp,
    modifier = Modifier.width(126.dp),
  ) { idx, proximity, lift ->
    val scale = 1f + 0.14f * proximity * lift
    Box(
      modifier =
        Modifier
          .weight(1f)
          .clip(CircleShape)
          .padding(vertical = 5.dp)
          .graphicsLayer {
            scaleX = scale
            scaleY = scale
          },
      contentAlignment = Alignment.Center,
    ) {
      when (idx) {
        0 ->
          if (isLoading) {
            CircularProgressIndicator(color = theme.textPrimary, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
          } else {
            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
          }
        1 -> Icon(Icons.Rounded.Palette, contentDescription = "Appearance", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
        else ->
          if (isSignedIn && !accountPhotoUrl.isNullOrBlank()) {
            AsyncImage(
              model = accountPhotoUrl,
              contentDescription = "Account",
              contentScale = ContentScale.Crop,
              modifier = Modifier.size(22.dp).clip(CircleShape),
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.AccountCircle,
              contentDescription = "Account",
              tint = if (isSignedIn) theme.palette.secondary else theme.textPrimary,
              modifier = Modifier.size(20.dp),
            )
          }
      }
    }
  }
}

@Composable
fun HomeFeedScreen(
  page: HomePage?,
  selectedChip: MoodChip?,
  isLoading: Boolean,
  isLoadingMore: Boolean,
  error: String?,
  bottomOverlayPadding: Dp,
  playingVideoId: String?,
  isSignedIn: Boolean,
  accountPhotoUrl: String?,
  onOpenAccountSheet: () -> Unit,
  onOpenAppearance: () -> Unit,
  onSelectChip: (MoodChip?) -> Unit,
  onRefresh: () -> Unit,
  onLoadMore: () -> Unit,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onBrowseButtonClick: (BrowseButton) -> Unit,
  onSeeAllClick: (SeeAll) -> Unit,
) {
  if (isLoading && page == null) {
    LoadingGlassState("Loading Home...")
    return
  }
  if (error != null && page == null) {
    ErrorGlassState(error, onRetry = onRefresh)
    return
  }

  val theme = LocalVetroTheme.current
  val greeting = remember { greetingForHour() }
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 10.dp, bottom = bottomOverlayPadding),
    verticalArrangement = Arrangement.spacedBy(26.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            text = greeting,
            color = theme.textMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
          )
          Text(
            text = "Home",
            color = theme.textPrimary,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp,
          )
        }

        HeaderActionIcons(
          isLoading = isLoading,
          isSignedIn = isSignedIn,
          accountPhotoUrl = accountPhotoUrl,
          onRefresh = onRefresh,
          onOpenAppearance = onOpenAppearance,
          onOpenAccountSheet = onOpenAccountSheet,
        )
      }
    }

    val chips = page?.chips.orEmpty()
    if (chips.isNotEmpty()) {
      item {
        LazyRow(
          contentPadding = PaddingValues(horizontal = 20.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(chips) { chip ->
            val isSelected = selectedChip?.params == chip.params
            GlassPillChip(
              label = chip.title,
              selected = isSelected,
              onClick = { onSelectChip(if (isSelected) null else chip) },
            )
          }
        }
      }
    }

    items(page?.shelves.orEmpty()) { shelf ->
      ShelfView(
        shelf = shelf,
        playingVideoId = playingVideoId,
        onTrackClick = onTrackClick,
        onCollectionClick = onCollectionClick,
        onArtistClick = onArtistClick,
        onBrowseButtonClick = onBrowseButtonClick,
        onSeeAllClick = onSeeAllClick,
      )
    }

    if (page?.continuation != null) {
      item {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
          GlassPillChip(
            label = if (isLoadingMore) "Loading..." else "Load more",
            selected = false,
            onClick = { if (!isLoadingMore) onLoadMore() },
          )
        }
      }
    }
  }
}

@Composable
fun ExploreFeedScreen(
  page: BrowsePage?,
  isLoading: Boolean,
  error: String?,
  bottomOverlayPadding: Dp,
  playingVideoId: String?,
  isSignedIn: Boolean,
  accountPhotoUrl: String?,
  onOpenAccountSheet: () -> Unit,
  onOpenAppearance: () -> Unit,
  onRefresh: () -> Unit,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onBrowseButtonClick: (BrowseButton) -> Unit,
  onSeeAllClick: (SeeAll) -> Unit,
) {
  if (isLoading && page == null) {
    LoadingGlassState("Loading Explore...")
    return
  }
  if (error != null && page == null) {
    ErrorGlassState(error, onRetry = onRefresh)
    return
  }
  val theme = LocalVetroTheme.current

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 8.dp, bottom = bottomOverlayPadding),
    verticalArrangement = Arrangement.spacedBy(20.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = page?.title ?: "Explore",
          color = theme.textPrimary,
          fontSize = 30.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = (-0.5).sp,
        )
        HeaderActionIcons(
          isLoading = isLoading,
          isSignedIn = isSignedIn,
          accountPhotoUrl = accountPhotoUrl,
          onRefresh = onRefresh,
          onOpenAppearance = onOpenAppearance,
          onOpenAccountSheet = onOpenAccountSheet,
        )
      }
    }

    items(page?.shelves.orEmpty()) { shelf ->
      ShelfView(
        shelf = shelf,
        playingVideoId = playingVideoId,
        onTrackClick = onTrackClick,
        onCollectionClick = onCollectionClick,
        onArtistClick = onArtistClick,
        onBrowseButtonClick = onBrowseButtonClick,
        onSeeAllClick = onSeeAllClick,
      )
    }
  }
}

private val searchFilters =
  listOf(
    "" to "All",
    "songs" to "Songs",
    "videos" to "Videos",
    "albums" to "Albums",
    "artists" to "Artists",
    "playlists" to "Playlists",
    "podcasts" to "Podcasts",
  )

@Composable
fun SearchFeedScreen(
  query: String,
  selectedFilter: String,
  results: SearchResults?,
  suggestions: SearchSuggestions?,
  detectedLink: YouTubeLinkTarget?,
  isLoading: Boolean,
  isLoadingMore: Boolean,
  error: String?,
  bottomOverlayPadding: Dp,
  playingVideoId: String?,
  onQueryChange: (String) -> Unit,
  onSelectFilter: (String) -> Unit,
  onSubmitSearch: (String) -> Unit,
  onOpenLink: (YouTubeLinkTarget) -> Unit,
  onLoadMore: () -> Unit,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onBrowseButtonClick: (BrowseButton) -> Unit,
) {
  val theme = LocalVetroTheme.current
  val context = LocalContext.current
  var voiceSearchError by remember { mutableStateOf<String?>(null) }

  val speechLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        val spoken =
          result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
        if (!spoken.isNullOrBlank()) {
          voiceSearchError = null
          onSelectFilter("songs")
          onQueryChange(spoken)
          onSubmitSearch(spoken)
        }
      }
    }

  fun launchVoiceSongSearch() {
    val intent =
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak or sing lyrics, song title, or artist")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
      }
    if (intent.resolveActivity(context.packageManager) != null) {
      voiceSearchError = null
      runCatching { speechLauncher.launch(intent) }.onFailure { err ->
        voiceSearchError = err.message ?: "Unable to launch voice song search."
      }
    } else {
      voiceSearchError = "Google Speech recognition is unavailable on this device. Type remembered lyrics above."
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Search",
        color = theme.textPrimary,
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
      )

      LiquidGlassContainer(shape = CircleShape, highlighted = false) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = theme.textSecondary,
            modifier = Modifier.size(20.dp),
          )
          Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
              Text(
                text = "Songs, artists, albums, or YouTube link",
                color = theme.textMuted,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            BasicTextField(
              value = query,
              onValueChange = onQueryChange,
              singleLine = true,
              textStyle = TextStyle(color = theme.textPrimary, fontSize = 14.sp),
              cursorBrush = SolidColor(theme.textPrimary),
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
              keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(query) }),
              modifier = Modifier.fillMaxWidth(),
            )
          }
          if (query.isNotEmpty()) {
            Icon(
              imageVector = Icons.Rounded.Clear,
              contentDescription = "Clear",
              tint = theme.textSecondary,
              modifier = Modifier.size(20.dp).clickable { onQueryChange("") },
            )
          }
          LiquidGlassContainer(
            shape = CircleShape,
            modifier = Modifier.size(30.dp).clickable { launchVoiceSongSearch() },
          ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = "Voice & Lyrics Song Search",
                tint = theme.textPrimary,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }

      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(searchFilters) { (key, label) ->
          GlassPillChip(
            label = label,
            selected = selectedFilter == key,
            onClick = { onSelectFilter(key) },
          )
        }
      }
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(top = 4.dp, bottom = bottomOverlayPadding),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (detectedLink != null) {
        item {
          LiquidGlassContainer(
            shape = RoundedCornerShape(18.dp),
            highlighted = true,
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clickable { onOpenLink(detectedLink) },
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Rounded.Link, contentDescription = null, tint = theme.palette.secondary)
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    when {
                      detectedLink.videoId != null -> "Play YouTube Track"
                      detectedLink.listId != null -> "Open YouTube Playlist / Album"
                      else -> "Open YouTube Link"
                    },
                  color = theme.textPrimary,
                  fontSize = 14.sp,
                  fontWeight = FontWeight.SemiBold,
                )
                val ts = detectedLink.startSecs?.let { " · starts at ${it.toInt()}s" } ?: ""
                Text(
                  text = (detectedLink.videoId ?: detectedLink.listId.orEmpty()) + ts,
                  color = theme.textSecondary,
                  fontSize = 12.sp,
                )
              }
              Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = theme.textPrimary)
            }
          }
        }
      }

      if (isLoading && results == null) {
        item {
          Box(
            modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = theme.palette.secondary)
          }
        }
      } else if (error != null && results == null) {
        item {
          ErrorGlassState(error, onRetry = { onSubmitSearch(query) })
        }
      } else if (results != null) {
        val top = results.topResult
        if (top != null) {
          item {
            Column(
              modifier = Modifier.padding(horizontal = 20.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "Top result",
                color = theme.textPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
              )
              TopResultCard(
                item = top,
                isPlayingNow = (top as? ShelfItem.TrackItem)?.value?.videoId == playingVideoId,
                onTrackClick = { onTrackClick(it, listOf(it)) },
                onCollectionClick = onCollectionClick,
                onArtistClick = onArtistClick,
              )
            }
          }
        }

        items(results.sections) { section ->
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!section.title.isNullOrBlank()) {
              Text(
                text = section.title,
                color = theme.textPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp),
              )
            }
            val sectionTracks = section.items.mapNotNull { (it as? ShelfItem.TrackItem)?.value }
            Column(
              modifier = Modifier.padding(horizontal = 16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              section.items.forEach { item ->
                when (item) {
                  is ShelfItem.TrackItem ->
                    TrackListRow(
                      track = item.value,
                      isPlayingNow = item.value.videoId == playingVideoId,
                      onClick = { onTrackClick(item.value, sectionTracks.ifEmpty { listOf(item.value) }) },
                    )
                  is ShelfItem.AlbumItem ->
                    EntityRowCard(
                      title = item.value.title,
                      subtitle = item.value.subtitle.ifBlank { "Album" },
                      artUrl = item.value.bestArtUrl(),
                      isCircle = false,
                      onClick = { onCollectionClick(item.value.browseId) },
                    )
                  is ShelfItem.PlaylistItem ->
                    EntityRowCard(
                      title = item.value.title,
                      subtitle = item.value.subtitle.ifBlank { "Playlist" },
                      artUrl = item.value.bestArtUrl(),
                      isCircle = false,
                      onClick = { onCollectionClick(item.value.browseId) },
                    )
                  is ShelfItem.ArtistItem ->
                    EntityRowCard(
                      title = item.value.name,
                      subtitle = item.value.subtitle.ifBlank { "Artist" },
                      artUrl = item.value.bestArtUrl(),
                      isCircle = true,
                      onClick = { onArtistClick(item.value.browseId) },
                    )
                  is ShelfItem.ButtonItem ->
                    GlassPillChip(
                      label = item.value.title,
                      selected = false,
                      onClick = { onBrowseButtonClick(item.value) },
                    )
                }
              }
            }
          }
        }

        if (results.continuation != null) {
          item {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
              GlassPillChip(
                label = if (isLoadingMore) "Loading..." else "Load more results",
                selected = false,
                onClick = { if (!isLoadingMore) onLoadMore() },
              )
            }
          }
        }
      } else if (suggestions != null && query.isNotBlank()) {
        items(suggestions.hits) { hit ->
          Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            when (hit) {
              is ShelfItem.TrackItem ->
                TrackListRow(
                  track = hit.value,
                  isPlayingNow = hit.value.videoId == playingVideoId,
                  onClick = { onTrackClick(hit.value, listOf(hit.value)) },
                )
              is ShelfItem.AlbumItem ->
                EntityRowCard(
                  title = hit.value.title,
                  subtitle = hit.value.subtitle.ifBlank { "Album" },
                  artUrl = hit.value.bestArtUrl(),
                  isCircle = false,
                  onClick = { onCollectionClick(hit.value.browseId) },
                )
              is ShelfItem.PlaylistItem ->
                EntityRowCard(
                  title = hit.value.title,
                  subtitle = hit.value.subtitle.ifBlank { "Playlist" },
                  artUrl = hit.value.bestArtUrl(),
                  isCircle = false,
                  onClick = { onCollectionClick(hit.value.browseId) },
                )
              is ShelfItem.ArtistItem ->
                EntityRowCard(
                  title = hit.value.name,
                  subtitle = hit.value.subtitle.ifBlank { "Artist" },
                  artUrl = hit.value.bestArtUrl(),
                  isCircle = true,
                  onClick = { onArtistClick(hit.value.browseId) },
                )
              is ShelfItem.ButtonItem -> Unit
            }
          }
        }

        if (suggestions.queries.isNotEmpty()) {
          item {
            LiquidGlassContainer(
              shape = RoundedCornerShape(22.dp),
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                suggestions.queries.forEachIndexed { idx, suggestion ->
                  Row(
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .clickable { onSubmitSearch(suggestion) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Search,
                      contentDescription = null,
                      tint = theme.textMuted,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text = suggestion,
                      color = theme.textPrimary,
                      fontSize = 14.sp,
                      modifier = Modifier.weight(1f),
                    )
                    Icon(
                      imageVector = Icons.Rounded.NorthWest,
                      contentDescription = null,
                      tint = theme.textMuted,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                  if (idx < suggestions.queries.lastIndex) {
                    HorizontalDivider(
                      modifier = Modifier.padding(horizontal = 14.dp),
                      thickness = 0.5.dp,
                      color = Color.White.copy(alpha = if (theme.isDark) 0.10f else 0.36f),
                    )
                  }
                }
              }
            }
          }
        }
      } else {
        item {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            LiquidGlassContainer(
              shape = RoundedCornerShape(22.dp),
              highlighted = true,
              modifier = Modifier.fillMaxWidth().clickable { launchVoiceSongSearch() },
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
              ) {
                LiquidGlassContainer(
                  shape = CircleShape,
                  highlighted = true,
                  modifier = Modifier.size(48.dp),
                ) {
                  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Rounded.Mic,
                      contentDescription = "Song Search",
                      tint = theme.textPrimary,
                      modifier = Modifier.size(22.dp),
                    )
                  }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = "Song Search · Voice & Lyrics",
                    color = theme.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = "Tap to speak or sing a line of lyrics, title, or artist via Google Voice & YouTube Music.",
                    color = theme.textSecondary,
                    fontSize = 12.sp,
                  )
                }
              }
            }
            if (voiceSearchError != null) {
              Text(
                text = voiceSearchError ?: "",
                color = Color(0xFFFCA5A5),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
              )
            }
            LiquidGlassContainer(
              shape = RoundedCornerShape(22.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = "Search YouTube Music",
                  color = theme.textPrimary,
                  fontSize = 16.sp,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "Search any song, remembered lyrics, artist, album, podcast, or paste a youtube.com / youtu.be link directly.",
                  color = theme.textSecondary,
                  fontSize = 13.sp,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TopResultCard(
  item: ShelfItem,
  isPlayingNow: Boolean,
  onTrackClick: (Track) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
) {
  when (item) {
    is ShelfItem.TrackItem ->
      TrackListRow(track = item.value, isPlayingNow = isPlayingNow, onClick = { onTrackClick(item.value) })
    is ShelfItem.AlbumItem ->
      EntityRowCard(
        title = item.value.title,
        subtitle = item.value.subtitle.ifBlank { "Album" },
        artUrl = item.value.bestArtUrl(),
        isCircle = false,
        onClick = { onCollectionClick(item.value.browseId) },
      )
    is ShelfItem.PlaylistItem ->
      EntityRowCard(
        title = item.value.title,
        subtitle = item.value.subtitle.ifBlank { "Playlist" },
        artUrl = item.value.bestArtUrl(),
        isCircle = false,
        onClick = { onCollectionClick(item.value.browseId) },
      )
    is ShelfItem.ArtistItem ->
      EntityRowCard(
        title = item.value.name,
        subtitle = item.value.subtitle.ifBlank { "Artist" },
        artUrl = item.value.bestArtUrl(),
        isCircle = true,
        onClick = { onArtistClick(item.value.browseId) },
      )
    is ShelfItem.ButtonItem -> Unit
  }
}

@Composable
private fun EntityRowCard(
  title: String,
  subtitle: String,
  artUrl: String?,
  isCircle: Boolean,
  onClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  LiquidGlassContainer(
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      ArtThumb(url = artUrl, size = 50.dp, cornerRadius = 12.dp, isCircle = isCircle)
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          color = theme.textPrimary,
          fontSize = 14.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          color = theme.textSecondary,
          fontSize = 12.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
fun CollectionDetailScreen(
  page: CollectionPage?,
  isLoading: Boolean,
  isLoadingMore: Boolean,
  error: String?,
  bottomOverlayPadding: Dp,
  playingVideoId: String?,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onLoadMore: () -> Unit,
  onPlayTrack: (Track, List<Track>) -> Unit,
  onArtistClick: (String) -> Unit,
) {
  if (isLoading && page == null) {
    LoadingGlassState("Loading collection...")
    return
  }
  if (error != null && page == null) {
    ErrorGlassState(error, onRetry = onRetry)
    return
  }
  val col = page ?: return
  val theme = LocalVetroTheme.current

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 6.dp, bottom = bottomOverlayPadding),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = theme.textPrimary)
        }
        Text(
          text = if (col.isAlbum) "Album" else "Playlist",
          color = theme.textSecondary,
          fontSize = 14.sp,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }

    item {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(196.dp)
              .clip(RoundedCornerShape(24.dp))
              .background(theme.rowBg)
              .border(1.dp, theme.rowBorder, RoundedCornerShape(24.dp)),
          contentAlignment = Alignment.Center,
        ) {
          val art = col.bestArtUrl()
          if (art != null) {
            AsyncImage(
              model = art,
              contentDescription = col.title,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Icon(
              imageVector = if (col.isAlbum) Icons.Rounded.Album else Icons.AutoMirrored.Rounded.QueueMusic,
              contentDescription = null,
              tint = theme.textSecondary,
              modifier = Modifier.size(56.dp),
            )
          }
        }

        Text(
          text = col.title,
          color = theme.textPrimary,
          fontSize = 24.sp,
          fontWeight = FontWeight.Bold,
        )

        if (col.artists.isNotEmpty()) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            col.artists.forEach { link ->
              Text(
                text = link.name,
                color = theme.palette.secondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                  if (link.browseId != null) {
                    Modifier.clickable { onArtistClick(link.browseId) }
                  } else {
                    Modifier
                  },
              )
            }
          }
        }

        val meta = listOfNotNull(col.subtitle.takeIf { it.isNotBlank() }, col.summary).joinToString(" · ")
        if (meta.isNotBlank()) {
          Text(text = meta, color = theme.textSecondary, fontSize = 12.sp)
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.padding(top = 4.dp),
        ) {
          ActionGlassPill(
            icon = Icons.Rounded.PlayArrow,
            label = "Play all",
            primary = true,
            enabled = col.tracks.isNotEmpty(),
            onClick = { col.tracks.firstOrNull()?.let { onPlayTrack(it, col.tracks) } },
          )
          ActionGlassPill(
            icon = Icons.Rounded.Shuffle,
            label = "Shuffle",
            primary = false,
            enabled = col.tracks.isNotEmpty(),
            onClick = {
              val shuffled = col.tracks.shuffled()
              shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
            },
          )
        }
      }
    }

    itemsIndexed(col.tracks) { index, track ->
      Box(modifier = Modifier.padding(horizontal = 16.dp)) {
        TrackListRow(
          track = track,
          index = index + 1,
          isPlayingNow = track.videoId == playingVideoId,
          onClick = { onPlayTrack(track, col.tracks) },
        )
      }
    }

    if (col.continuation != null) {
      item {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
          GlassPillChip(
            label = if (isLoadingMore) "Loading..." else "Load more tracks",
            selected = false,
            onClick = { if (!isLoadingMore) onLoadMore() },
          )
        }
      }
    }
  }
}

@Composable
fun ArtistDetailScreen(
  page: ArtistPage?,
  isLoading: Boolean,
  error: String?,
  bottomOverlayPadding: Dp,
  playingVideoId: String?,
  isSignedIn: Boolean,
  isSubscribed: Boolean,
  onToggleSubscribe: (String, Boolean) -> Unit,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onBrowseButtonClick: (BrowseButton) -> Unit,
  onSeeAllClick: (SeeAll) -> Unit,
) {
  if (isLoading && page == null) {
    LoadingGlassState("Loading artist...")
    return
  }
  if (error != null && page == null) {
    ErrorGlassState(error, onRetry = onRetry)
    return
  }
  val artist = page ?: return
  val theme = LocalVetroTheme.current

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 6.dp, bottom = bottomOverlayPadding),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    item {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = theme.textPrimary)
          }
          Text(
            text = if (artist.isChannel) "Channel" else "Artist",
            color = theme.textSecondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }

        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier =
              Modifier
                .size(144.dp)
                .clip(CircleShape)
                .background(theme.rowBg)
                .border(1.25.dp, theme.rowBorder, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            val header = artist.bestHeaderUrl()
            if (header != null) {
              AsyncImage(
                model = header,
                contentDescription = artist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            } else {
              Icon(Icons.Rounded.Person, null, tint = theme.textSecondary, modifier = Modifier.size(54.dp))
            }
          }

          Text(
            text = artist.name,
            color = theme.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
          )

          val subLine = listOfNotNull(artist.audience, artist.subscribers, artist.views).joinToString(" · ")
          if (subLine.isNotBlank()) {
            Text(text = subLine, color = theme.textSecondary, fontSize = 13.sp)
          }

          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (artist.songsPlaylist != null) {
              ActionGlassPill(
                icon = Icons.Rounded.PlayArrow,
                label = "All Songs",
                primary = true,
                enabled = true,
                onClick = { onCollectionClick(artist.songsPlaylist) },
              )
            }
            if (isSignedIn && artist.channelId != null) {
              GlassPillChip(
                label = if (isSubscribed) "Subscribed" else "Subscribe",
                selected = !isSubscribed,
                onClick = { onToggleSubscribe(artist.channelId, !isSubscribed) },
              )
            }
          }
        }
      }
    }

    items(artist.shelves) { shelf ->
      ShelfView(
        shelf = shelf,
        playingVideoId = playingVideoId,
        onTrackClick = onTrackClick,
        onCollectionClick = onCollectionClick,
        onArtistClick = onArtistClick,
        onBrowseButtonClick = onBrowseButtonClick,
        onSeeAllClick = onSeeAllClick,
      )
    }
  }
}

@Composable
fun BrowseDetailScreen(
  page: BrowsePage?,
  fallbackTitle: String,
  isLoading: Boolean,
  error: String?,
  bottomOverlayPadding: Dp,
  playingVideoId: String?,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onBrowseButtonClick: (BrowseButton) -> Unit,
  onSeeAllClick: (SeeAll) -> Unit,
) {
  if (isLoading && page == null) {
    LoadingGlassState("Loading $fallbackTitle...")
    return
  }
  if (error != null && page == null) {
    ErrorGlassState(error, onRetry = onRetry)
    return
  }
  val theme = LocalVetroTheme.current

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 6.dp, bottom = bottomOverlayPadding),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = theme.textPrimary)
        }
        Text(
          text = page?.title ?: fallbackTitle,
          color = theme.textPrimary,
          fontSize = 22.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    items(page?.shelves.orEmpty()) { shelf ->
      ShelfView(
        shelf = shelf,
        playingVideoId = playingVideoId,
        onTrackClick = onTrackClick,
        onCollectionClick = onCollectionClick,
        onArtistClick = onArtistClick,
        onBrowseButtonClick = onBrowseButtonClick,
        onSeeAllClick = onSeeAllClick,
      )
    }
  }
}

@Composable
private fun ActionGlassPill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  primary: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  val bg =
    if (primary) {
      Brush.linearGradient(listOf(theme.palette.primary, blendColor(theme.palette.primary, Color.White, 0.2f)))
    } else {
      Brush.linearGradient(listOf(theme.surfaceTint.copy(alpha = theme.glassFillTopAlpha), theme.rowBg))
    }
  val textColor = if (primary) Color.White else theme.textPrimary
  Row(
    modifier =
      Modifier
        .clip(CircleShape)
        .background(bg)
        .border(1.dp, if (primary) Color.White.copy(alpha = 0.5f) else theme.rowBorder, CircleShape)
        .clickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Icon(imageVector = icon, contentDescription = null, tint = textColor, modifier = Modifier.size(18.dp))
    Text(text = label, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
  }
}
