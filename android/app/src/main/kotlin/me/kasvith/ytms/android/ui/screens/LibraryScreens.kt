package me.kasvith.ytms.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.util.Locale
import me.kasvith.ytms.android.model.AccountBundle
import me.kasvith.ytms.android.model.HistorySection
import me.kasvith.ytms.android.model.LibraryPage
import me.kasvith.ytms.android.model.LibrarySort
import me.kasvith.ytms.android.model.ShelfItem
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.offline.DownloadEntry
import me.kasvith.ytms.android.offline.DownloadStatus
import me.kasvith.ytms.android.ui.components.ArtThumb
import me.kasvith.ytms.android.ui.components.ErrorGlassState
import me.kasvith.ytms.android.ui.components.GlassPillChip
import me.kasvith.ytms.android.ui.components.LiquidGlassBackdrop
import me.kasvith.ytms.android.ui.components.LiquidGlassContainer
import me.kasvith.ytms.android.ui.components.LoadingGlassState
import me.kasvith.ytms.android.ui.components.TrackListRow
import me.kasvith.ytms.android.ui.components.VetroWaveMark
import me.kasvith.ytms.android.ui.theme.LocalVetroTheme

enum class LibraryTabSection(val label: String, val coreSection: String) {
  Liked("Liked", "liked"),
  Playlists("Playlists", "playlists"),
  Albums("Albums", "albums"),
  Artists("Artists", "artists"),
  History("History", "history"),
  Downloads("Downloads", "downloads"),
}

@Composable
fun LibraryScreen(
  isSignedIn: Boolean,
  account: AccountBundle?,
  section: LibraryTabSection,
  likedSongs: List<Track>?,
  libraryPage: LibraryPage?,
  historySections: List<HistorySection>?,
  downloads: List<DownloadEntry>,
  isLoading: Boolean,
  isLoadingMore: Boolean,
  error: String?,
  bottomOverlayPadding: Dp,
  playingVideoId: String?,
  onSelectSection: (LibraryTabSection) -> Unit,
  onSelectSort: (LibrarySort) -> Unit,
  onLoadMoreLibrary: () -> Unit,
  onRefresh: () -> Unit,
  onSignInClick: () -> Unit,
  onOpenAccountSheet: () -> Unit,
  onOpenAppearance: () -> Unit,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onRemoveHistoryItem: (String) -> Unit,
  onPauseDownload: (String) -> Unit,
  onResumeDownload: (String) -> Unit,
  onCancelDownload: (String) -> Unit,
  onDeleteDownload: (String) -> Unit,
) {
  val theme = LocalVetroTheme.current

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (isSignedIn) account?.info?.name?.ifBlank { "Library" } ?: "Library" else "Library",
          color = theme.textPrimary,
          fontSize = 28.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val badgeText =
          if (isSignedIn) {
            buildString {
              append(account?.info?.handle ?: "Signed in")
              if (account?.info?.isPremium == true) append(" · Premium")
            }
          } else {
            "${downloads.count { it.status == DownloadStatus.Completed }} offline downloads"
          }
        Text(text = badgeText, color = theme.textSecondary, fontSize = 12.sp)
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (isSignedIn && section != LibraryTabSection.Downloads) {
          Box(
            modifier =
              Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(theme.rowBg)
                .border(1.dp, theme.rowBorder, CircleShape)
                .clickable(onClick = onRefresh),
            contentAlignment = Alignment.Center,
          ) {
            if (isLoading) {
              CircularProgressIndicator(color = theme.textPrimary, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            } else {
              Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
            }
          }
        }
        Box(
          modifier =
            Modifier
              .size(38.dp)
              .clip(CircleShape)
              .background(theme.rowBg)
              .border(1.dp, theme.rowBorder, CircleShape)
              .clickable(onClick = onOpenAppearance),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Palette, contentDescription = "Appearance", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
        }
        AccountAvatarPill(photoUrl = account?.info?.photo, isSignedIn = isSignedIn, onClick = onOpenAccountSheet)
      }
    }

    LazyRow(
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(LibraryTabSection.entries) { tab ->
        GlassPillChip(
          label = tab.label,
          selected = tab == section,
          onClick = { onSelectSection(tab) },
        )
      }
    }

    if (!isSignedIn && section != LibraryTabSection.Downloads) {
      Box(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
      ) {
        LiquidGlassContainer(shape = RoundedCornerShape(28.dp), highlighted = true) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier =
                Modifier
                  .size(58.dp)
                  .clip(CircleShape)
                  .background(
                    Brush.linearGradient(
                      listOf(theme.palette.secondary.copy(alpha = 0.35f), theme.palette.primary.copy(alpha = 0.35f))
                    )
                  )
                  .border(1.dp, theme.rowBorder, CircleShape),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Lock, contentDescription = null, tint = theme.textPrimary, modifier = Modifier.size(26.dp))
            }
            Text(
              text = "Your VetroWave Library",
              color = theme.textPrimary,
              fontSize = 21.sp,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Sign in with Google to sync Liked songs, Playlists, saved Albums, Artists, and History (encrypted with Android Keystore). Or switch to Downloads for offline tracks.",
              color = theme.textSecondary,
              fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              GlassPillChip(label = "Sign in with Google", selected = true, onClick = onSignInClick)
              GlassPillChip(
                label = "Downloads (${downloads.count { it.status == DownloadStatus.Completed }})",
                selected = false,
                onClick = { onSelectSection(LibraryTabSection.Downloads) },
              )
            }
          }
        }
      }
      return
    }

    val hasContent =
      when (section) {
        LibraryTabSection.Liked -> likedSongs != null
        LibraryTabSection.History -> historySections != null
        LibraryTabSection.Downloads -> true
        else -> libraryPage != null
      }

    if (isLoading && !hasContent) {
      LoadingGlassState("Loading ${section.label}...")
      return
    }
    if (error != null && !hasContent) {
      ErrorGlassState(error, onRetry = onRefresh)
      return
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(top = 8.dp, bottom = bottomOverlayPadding),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      when (section) {
        LibraryTabSection.Liked -> {
          val tracks = likedSongs.orEmpty()
          item {
            LiquidGlassContainer(
              shape = RoundedCornerShape(22.dp),
              highlighted = true,
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(theme.palette.primary, Color(0xFF9333EA)))),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color.White)
                  }
                  Column {
                    Text("Liked Songs", color = theme.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${tracks.size} songs", color = theme.textSecondary, fontSize = 12.sp)
                  }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  if (tracks.isNotEmpty()) {
                    Box(
                      modifier =
                        Modifier
                          .size(38.dp)
                          .clip(CircleShape)
                          .background(theme.palette.primary)
                          .clickable { onTrackClick(tracks.first(), tracks) },
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(Icons.Rounded.PlayArrow, contentDescription = "Play all", tint = Color.White)
                    }
                    Box(
                      modifier =
                        Modifier
                          .size(38.dp)
                          .clip(CircleShape)
                          .background(theme.rowBg)
                          .border(0.75.dp, theme.rowBorder, CircleShape)
                          .clickable {
                            val s = tracks.shuffled()
                            onTrackClick(s.first(), s)
                          },
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
                    }
                  }
                }
              }
            }
          }

          itemsIndexed(tracks) { idx, track ->
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
              TrackListRow(
                track = track,
                index = idx + 1,
                isPlayingNow = track.videoId == playingVideoId,
                onClick = { onTrackClick(track, tracks) },
              )
            }
          }
        }

        LibraryTabSection.Downloads -> {
          val completed = downloads.filter { it.status == DownloadStatus.Completed }
          val active = downloads.filter { it.status != DownloadStatus.Completed }
          val totalMb = completed.sumOf { it.fileSizeBytes } / (1024.0 * 1024.0)
          item {
            LiquidGlassContainer(
              shape = RoundedCornerShape(22.dp),
              highlighted = true,
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(theme.palette.secondary, theme.palette.primary))),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(Icons.Rounded.DownloadDone, contentDescription = null, tint = Color.White)
                  }
                  Column {
                    Text("Offline Downloads", color = theme.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                      String.format(Locale.US, "%d saved · %.1f MB", completed.size, totalMb),
                      color = theme.textSecondary,
                      fontSize = 12.sp,
                    )
                  }
                }
                if (completed.isNotEmpty()) {
                  val queue = completed.map { it.track }
                  Box(
                    modifier =
                      Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(theme.palette.primary)
                        .clickable { onTrackClick(queue.first(), queue) },
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play offline", tint = Color.White)
                  }
                }
              }
            }
          }

          if (completed.isEmpty() && active.isEmpty()) {
            item {
              Text(
                text = "Tap Save in Now Playing to download any song for offline playback.",
                color = theme.textSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(24.dp),
              )
            }
          } else {
            items(active) { item ->
              LiquidGlassContainer(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
              ) {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    ArtThumb(url = item.track.bestArtUrl(), size = 44.dp, cornerRadius = 10.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Text(
                        text = item.track.title,
                        color = theme.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      val statusLabel =
                        when (item.status) {
                          DownloadStatus.Downloading -> "Downloading · ${(item.progress * 100).toInt()}%"
                          DownloadStatus.Paused -> "Paused · ${(item.progress * 100).toInt()}%"
                          DownloadStatus.Failed -> item.error ?: "Download failed"
                          DownloadStatus.Completed -> "Saved"
                        }
                      Text(
                        text = statusLabel,
                        color = if (item.status == DownloadStatus.Failed) Color(0xFFFCA5A5) else theme.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    when (item.status) {
                      DownloadStatus.Downloading -> {
                        IconButton(onClick = { onPauseDownload(item.track.videoId) }, modifier = Modifier.size(34.dp)) {
                          Icon(Icons.Rounded.Pause, contentDescription = "Pause download", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onCancelDownload(item.track.videoId) }, modifier = Modifier.size(34.dp)) {
                          Icon(Icons.Rounded.Close, contentDescription = "Cancel download", tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                        }
                      }
                      DownloadStatus.Paused -> {
                        IconButton(onClick = { onResumeDownload(item.track.videoId) }, modifier = Modifier.size(34.dp)) {
                          Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onCancelDownload(item.track.videoId) }, modifier = Modifier.size(34.dp)) {
                          Icon(Icons.Rounded.Close, contentDescription = "Cancel download", tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                        }
                      }
                      DownloadStatus.Failed -> {
                        IconButton(onClick = { onResumeDownload(item.track.videoId) }, modifier = Modifier.size(34.dp)) {
                          Icon(Icons.Rounded.Refresh, contentDescription = "Retry download", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onCancelDownload(item.track.videoId) }, modifier = Modifier.size(34.dp)) {
                          Icon(Icons.Rounded.Close, contentDescription = "Remove failed download", tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                        }
                      }
                      DownloadStatus.Completed -> Unit
                    }
                  }
                  if (item.status == DownloadStatus.Downloading || item.status == DownloadStatus.Paused) {
                    LinearProgressIndicator(
                      progress = { item.progress },
                      modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                      color = if (item.status == DownloadStatus.Paused) theme.textMuted else theme.palette.primary,
                      trackColor = theme.rowBorder,
                    )
                  }
                }
              }
            }
            val queueTracks = completed.map { it.track }
            itemsIndexed(completed) { idx, entry ->
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Box(modifier = Modifier.weight(1f)) {
                  TrackListRow(
                    track = entry.track,
                    index = idx + 1,
                    isPlayingNow = entry.track.videoId == playingVideoId,
                    onClick = { onTrackClick(entry.track, queueTracks) },
                  )
                }
                IconButton(
                  onClick = { onDeleteDownload(entry.track.videoId) },
                  modifier = Modifier.size(36.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete download",
                    tint = theme.textMuted,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }

        LibraryTabSection.History -> {
          val sections = historySections.orEmpty()
          if (sections.isEmpty()) {
            item {
              Text(
                text = "No playback history yet.",
                color = theme.textSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(24.dp),
              )
            }
          } else {
            sections.forEach { hSec ->
              item {
                Text(
                  text = hSec.title,
                  color = theme.textPrimary,
                  fontSize = 18.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
              }
              val secTracks = hSec.items.map { it.track }
              items(hSec.items) { entry ->
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Box(modifier = Modifier.weight(1f)) {
                    TrackListRow(
                      track = entry.track,
                      isPlayingNow = entry.track.videoId == playingVideoId,
                      onClick = { onTrackClick(entry.track, secTracks) },
                    )
                  }
                  if (!entry.feedbackToken.isNullOrBlank()) {
                    IconButton(
                      onClick = { onRemoveHistoryItem(entry.feedbackToken) },
                      modifier = Modifier.size(36.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove from history",
                        tint = theme.textMuted,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        LibraryTabSection.Playlists,
        LibraryTabSection.Albums,
        LibraryTabSection.Artists -> {
          val page = libraryPage
          if (page != null && page.sorts.isNotEmpty()) {
            item {
              LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                items(page.sorts) { sort ->
                  GlassPillChip(
                    label = sort.title,
                    selected = sort.token == page.sort?.token,
                    onClick = { onSelectSort(sort) },
                  )
                }
              }
            }
          }

          val itemsList = page?.items.orEmpty()
          val allTracks = itemsList.mapNotNull { (it as? ShelfItem.TrackItem)?.value }
          items(itemsList) { item ->
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
              when (item) {
                is ShelfItem.PlaylistItem ->
                  LibraryEntityRow(
                    title = item.value.title,
                    subtitle = item.value.subtitle.ifBlank { "Playlist" },
                    artUrl = item.value.bestArtUrl(),
                    isCircle = false,
                    onClick = { onCollectionClick(item.value.browseId) },
                  )
                is ShelfItem.AlbumItem ->
                  LibraryEntityRow(
                    title = item.value.title,
                    subtitle = item.value.subtitle.ifBlank { "Album" },
                    artUrl = item.value.bestArtUrl(),
                    isCircle = false,
                    onClick = { onCollectionClick(item.value.browseId) },
                  )
                is ShelfItem.ArtistItem ->
                  LibraryEntityRow(
                    title = item.value.name,
                    subtitle = item.value.subtitle.ifBlank { "Artist" },
                    artUrl = item.value.bestArtUrl(),
                    isCircle = true,
                    onClick = { onArtistClick(item.value.browseId) },
                  )
                is ShelfItem.TrackItem ->
                  TrackListRow(
                    track = item.value,
                    isPlayingNow = item.value.videoId == playingVideoId,
                    onClick = { onTrackClick(item.value, allTracks.ifEmpty { listOf(item.value) }) },
                  )
                is ShelfItem.ButtonItem -> Unit
              }
            }
          }

          if (page?.continuation != null) {
            item {
              Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                GlassPillChip(
                  label = if (isLoadingMore) "Loading..." else "Load more",
                  selected = false,
                  onClick = { if (!isLoadingMore) onLoadMoreLibrary() },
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
fun AccountAvatarPill(
  photoUrl: String?,
  isSignedIn: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val theme = LocalVetroTheme.current
  Box(
    modifier =
      modifier
        .size(38.dp)
        .clip(CircleShape)
        .background(if (isSignedIn) theme.palette.secondary.copy(alpha = 0.25f) else theme.rowBg)
        .border(1.dp, if (isSignedIn) theme.palette.secondary.copy(alpha = 0.7f) else theme.rowBorder, CircleShape)
        .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    if (!photoUrl.isNullOrBlank()) {
      AsyncImage(
        model = photoUrl,
        contentDescription = "Account",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = Icons.Rounded.AccountCircle,
        contentDescription = "Account",
        tint = theme.textPrimary,
        modifier = Modifier.size(22.dp),
      )
    }
  }
}

@Composable
fun AccountSheetDialog(
  isSignedIn: Boolean,
  account: AccountBundle?,
  activePageId: String?,
  isBusy: Boolean,
  authError: String?,
  onDismiss: () -> Unit,
  onOpenAppearance: () -> Unit,
  onSignInClick: () -> Unit,
  onSwitchChannel: (String?) -> Unit,
  onSignOutClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    LiquidGlassBackdrop {
      LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              VetroWaveMark(size = 26.dp)
              Text(
                text = "VetroWave",
                color = theme.textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
              )
            }
            IconButton(onClick = onDismiss) {
              Icon(Icons.Rounded.Close, contentDescription = "Close", tint = theme.textPrimary)
            }
          }
        }

        if (authError != null) {
          item {
            LiquidGlassContainer(shape = RoundedCornerShape(16.dp), highlighted = true) {
              Text(
                text = authError,
                color = Color(0xFFF43F5E),
                fontSize = 13.sp,
                modifier = Modifier.padding(14.dp),
              )
            }
          }
        }

        if (!isSignedIn || account == null) {
          item {
            LiquidGlassContainer(shape = RoundedCornerShape(24.dp), highlighted = true) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Text(
                  text = "Signed out (Anonymous Opus Mode)",
                  color = theme.textPrimary,
                  fontSize = 17.sp,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "You can browse and stream music without signing in. Sign in with Google to sync playlists, liked songs, subscriptions, and history. Your session is encrypted via Android Keystore.",
                  color = theme.textSecondary,
                  fontSize = 13.sp,
                )
                GlassPillChip(
                  label = if (isBusy) "Signing in..." else "Sign in with Google",
                  selected = true,
                  onClick = { if (!isBusy) onSignInClick() },
                )
              }
            }
          }
        } else {
          item {
            LiquidGlassContainer(shape = RoundedCornerShape(24.dp), highlighted = true) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                  ArtThumb(url = account.info.photo, size = 56.dp, cornerRadius = 28.dp, isCircle = true)
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = account.info.name.ifBlank { "Google Account" },
                      color = theme.textPrimary,
                      fontSize = 18.sp,
                      fontWeight = FontWeight.Bold,
                    )
                    account.info.handle?.let {
                      Text(text = it, color = theme.textSecondary, fontSize = 13.sp)
                    }
                    Text(
                      text = if (account.info.isPremium == true) "YouTube Music Premium · Keystore Encrypted" else "YouTube Music · Keystore Encrypted",
                      color = theme.palette.secondary,
                      fontSize = 12.sp,
                    )
                  }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  GlassPillChip(label = "Sign out", selected = false, onClick = onSignOutClick)
                }
              }
            }
          }

          val channels = account.accounts.channels
          if (channels.isNotEmpty()) {
            item {
              Text(
                text = "Channels & Profiles",
                color = theme.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
              )
            }
            items(channels) { channel ->
              val isCurrent = channel.pageId == activePageId
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isCurrent) theme.palette.secondary.copy(alpha = 0.2f) else theme.rowBg)
                    .border(
                      0.75.dp,
                      if (isCurrent) theme.palette.secondary else theme.rowBorder,
                      RoundedCornerShape(16.dp),
                    )
                    .clickable(enabled = !isBusy) { onSwitchChannel(channel.pageId) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                ArtThumb(url = channel.photo, size = 44.dp, cornerRadius = 22.dp, isCircle = true)
                Column(modifier = Modifier.weight(1f)) {
                  Text(text = channel.name, color = theme.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                  channel.handle?.let {
                    Text(text = it, color = theme.textSecondary, fontSize = 12.sp)
                  }
                }
                if (isCurrent) {
                  Icon(Icons.Rounded.Check, contentDescription = "Active", tint = theme.palette.secondary)
                }
              }
            }
          }
        }

        item {
          LiquidGlassContainer(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAppearance),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = theme.palette.primary)
                Column {
                  Text("Appearance & Themes", color = theme.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                  Text("27 Dark & Light Aura themes, full color palette, Glass style, Lyrics", color = theme.textSecondary, fontSize = 12.sp)
                }
              }
            }
          }
        }

        item {
          LiquidGlassContainer(shape = RoundedCornerShape(20.dp)) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "About VetroWave",
                color = theme.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Built by Priyanshu & Antigravity. Native Jetpack Compose, Media3, and Rust Core (MIT & third-party open-source notices included in source).",
                color = theme.textSecondary,
                fontSize = 12.sp,
              )
            }
          }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
      }
    }
  }
}

@Composable
private fun LibraryEntityRow(
  title: String,
  subtitle: String,
  artUrl: String?,
  isCircle: Boolean,
  onClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(theme.rowBg)
        .border(0.75.dp, theme.rowBorder, RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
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
