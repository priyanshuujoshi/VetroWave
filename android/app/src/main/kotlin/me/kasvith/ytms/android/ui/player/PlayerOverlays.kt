package me.kasvith.ytms.android.ui.player

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import me.kasvith.ytms.android.model.BrowseButton
import me.kasvith.ytms.android.model.CommentsPage
import me.kasvith.ytms.android.model.Lyrics
import me.kasvith.ytms.android.model.RelatedPage
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.model.formatMillis
import me.kasvith.ytms.android.model.formatSeconds
import me.kasvith.ytms.android.offline.DownloadEntry
import me.kasvith.ytms.android.offline.DownloadStatus
import me.kasvith.ytms.android.player.PlaybackUiState
import me.kasvith.ytms.android.ui.components.ArtThumb
import me.kasvith.ytms.android.ui.components.GlassPillChip
import me.kasvith.ytms.android.ui.components.LiquidGlassBackdrop
import me.kasvith.ytms.android.ui.components.LiquidGlassContainer
import me.kasvith.ytms.android.ui.components.ShelfView
import me.kasvith.ytms.android.ui.components.TrackListRow
import me.kasvith.ytms.android.ui.theme.LocalVetroTheme
import me.kasvith.ytms.android.ui.theme.PlayerBarStyle

enum class NowPlayingTab(val label: String) {
  UpNext("Up Next"),
  Lyrics("Lyrics"),
  Comments("Comments"),
  Related("Related"),
}

private val COMMENT_TIME_REGEX = Regex("\\b(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})\\b")

private fun parseCommentTimestampMs(raw: String): Long? {
  val parts = raw.split(':').mapNotNull { it.toLongOrNull() }
  val secs =
    when (parts.size) {
      2 -> parts[0] * 60 + parts[1]
      3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
      else -> return null
    }
  return secs * 1000L
}

@Composable
fun FloatingGlassMiniPlayer(
  state: PlaybackUiState,
  isSignedIn: Boolean,
  isLiked: Boolean,
  onToggleLike: () -> Unit,
  onExpand: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSkipNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val track = state.currentTrack ?: return
  val theme = LocalVetroTheme.current
  val compact = theme.settings.resolvedPlayerBarStyle() == PlayerBarStyle.Compact
  val shape = if (compact) RoundedCornerShape(18.dp) else CircleShape

  val progress =
    if (state.isLive) {
      1f
    } else if (state.durationMs > 0L) {
      (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  LiquidGlassContainer(
    shape = shape,
    highlighted = true,
    elevatedDock = true,
    modifier = modifier.fillMaxWidth().clickable(onClick = onExpand),
  ) {
    Column {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(
              start = if (compact) 8.dp else 10.dp,
              end = 6.dp,
              top = if (compact) 6.dp else 8.dp,
              bottom = if (compact) 5.dp else 7.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ArtThumb(
          url = track.bestArtUrl(),
          size = if (compact) 34.dp else 40.dp,
          cornerRadius = if (compact) 10.dp else 20.dp,
          isCircle = !compact,
        )

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            text = track.title,
            color = theme.textPrimary,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (state.isLive) {
              Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFEF4444)))
            }
            Text(
              text = "${track.artistLine()} · ${state.codecLabel}",
              color = theme.textSecondary,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (isSignedIn && !compact) {
          IconButton(onClick = onToggleLike, modifier = Modifier.size(34.dp)) {
            Icon(
              imageVector = Icons.Rounded.ThumbUp,
              contentDescription = if (isLiked) "Unlike" else "Like",
              tint = if (isLiked) theme.palette.primary else theme.textSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        if (state.isResolvingStream || state.isBuffering) {
          CircularProgressIndicator(
            color = theme.textPrimary,
            strokeWidth = 2.dp,
            modifier = Modifier.size(20.dp),
          )
        } else {
          IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(34.dp)) {
            Icon(
              imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (state.isPlaying) "Pause" else "Play",
              tint = theme.textPrimary,
            )
          }
        }

        IconButton(onClick = onSkipNext, modifier = Modifier.size(34.dp)) {
          Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = "Next",
            tint = theme.textPrimary,
          )
        }
      }

      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 12.dp else 24.dp)
            .height(2.dp)
            .clip(CircleShape)
            .background(theme.rowBorder)
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth(progress)
              .height(2.dp)
              .clip(CircleShape)
              .background(if (state.isLive) Color(0xFFEF4444) else theme.palette.primary)
        )
      }
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
fun NowPlayingFullScreen(
  state: PlaybackUiState,
  mediaPlayer: Player?,
  activeTab: NowPlayingTab,
  onSelectTab: (NowPlayingTab) -> Unit,
  lyrics: Lyrics?,
  lyricsLoading: Boolean,
  comments: CommentsPage?,
  commentsLoading: Boolean,
  commentsLoadingMore: Boolean,
  onLoadMoreComments: () -> Unit,
  related: RelatedPage?,
  relatedLoading: Boolean,
  downloadEntry: DownloadEntry?,
  onDownloadOrDelete: () -> Unit,
  onSetVideoMode: (Boolean) -> Unit,
  onToggleAutoplay: (Boolean) -> Unit,
  isSignedIn: Boolean,
  currentRating: String,
  onRate: (String) -> Unit,
  onOpenAppearance: () -> Unit,
  onDismiss: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSetVolume: (Float) -> Unit,
  onSkipNext: () -> Unit,
  onSkipPrevious: () -> Unit,
  onSelectQueueIndex: (Int) -> Unit,
  onPlayRelatedTrack: (Track, List<Track>) -> Unit,
  onOpenCollection: (String) -> Unit,
  onOpenArtist: (String) -> Unit,
  onOpenBrowseButton: (BrowseButton) -> Unit,
) {
  val track = state.currentTrack ?: return
  val theme = LocalVetroTheme.current

  var isDragging by remember { mutableStateOf(false) }
  var dragProgress by remember { mutableFloatStateOf(0f) }

  val liveProgress =
    if (state.durationMs > 0L) {
      (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }
  val sliderValue = if (isDragging) dragProgress else liveProgress
  val shownPositionMs =
    if (isDragging && state.durationMs > 0L) {
      (dragProgress * state.durationMs).toLong()
    } else {
      state.positionMs
    }

  LiquidGlassBackdrop {
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
      // Top Pill Bar: Minimize | Tabs (Up Next, Lyrics, Comments, Related) | Appearance
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(theme.rowBg)
              .border(1.dp, theme.rowBorder, CircleShape)
              .clickable(onClick = onDismiss),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimize", tint = theme.textPrimary)
        }

        LiquidGlassContainer(shape = CircleShape, modifier = Modifier.weight(1f)) {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            NowPlayingTab.entries.forEach { tab ->
              val sel = tab == activeTab
              Box(
                modifier =
                  Modifier
                    .clip(CircleShape)
                    .background(if (sel) theme.palette.primary else Color.Transparent)
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = tab.label,
                  color = if (sel) Color.White else theme.textSecondary,
                  fontSize = 12.sp,
                  fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                  maxLines = 1,
                )
              }
            }
          }
        }

        Box(
          modifier =
            Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(theme.rowBg)
              .border(1.dp, theme.rowBorder, CircleShape)
              .clickable(onClick = onOpenAppearance),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Palette, contentDescription = "Appearance", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
        }
      }

      when (activeTab) {
        NowPlayingTab.UpNext -> {
          LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            // Song / Video Mode toggle + Download + Codec badge
            item {
              Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                LiquidGlassContainer(shape = CircleShape) {
                  Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    ModeSegmentPill(
                      icon = Icons.Rounded.MusicNote,
                      label = "Song",
                      selected = !state.isVideoMode,
                      onClick = { onSetVideoMode(false) },
                    )
                    ModeSegmentPill(
                      icon = Icons.Rounded.OndemandVideo,
                      label = "Video",
                      selected = state.isVideoMode,
                      onClick = { onSetVideoMode(true) },
                    )
                  }
                }

                Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  DownloadPillButton(
                    entry = downloadEntry,
                    onClick = onDownloadOrDelete,
                  )
                  Box(
                    modifier =
                      Modifier
                        .clip(CircleShape)
                        .background(theme.rowBg)
                        .border(0.75.dp, theme.rowBorder, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                  ) {
                    Text(
                      text = if (state.isLive) "LIVE" else state.codecLabel,
                      color = if (state.isLive) Color(0xFFFB7185) else theme.textSecondary,
                      fontSize = 11.sp,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                }
              }
            }

            // Cover Art OR Live ExoPlayer Video PlayerView
            item {
              Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (state.isVideoMode && mediaPlayer != null) {
                  Box(
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black)
                        .border(1.25.dp, theme.rowBorder, RoundedCornerShape(22.dp))
                  ) {
                    AndroidView(
                      factory = { ctx ->
                        PlayerView(ctx).apply {
                          useController = false
                          resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                          layoutParams =
                            ViewGroup.LayoutParams(
                              ViewGroup.LayoutParams.MATCH_PARENT,
                              ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                          player = mediaPlayer
                        }
                      },
                      update = { view ->
                        if (view.player !== mediaPlayer) {
                          view.player = mediaPlayer
                        }
                      },
                      modifier = Modifier.fillMaxSize(),
                    )
                  }
                } else {
                  Box(
                    modifier =
                      Modifier
                        .size(268.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                          Brush.linearGradient(
                            listOf(theme.palette.secondary.copy(alpha = 0.28f), theme.palette.primary.copy(alpha = 0.22f))
                          )
                        )
                        .border(1.25.dp, Color.White.copy(alpha = 0.42f), RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center,
                  ) {
                    AsyncImage(
                      model = track.bestArtUrl(),
                      contentDescription = track.title,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                    )
                  }
                }
              }
            }

            // Track Info + Like / Dislike
            item {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Text(
                    text = track.title,
                    color = theme.textPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = track.artistLine(),
                    color = theme.textSecondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                if (isSignedIn) {
                  val isDisliked = currentRating == "dislike"
                  val isLiked = currentRating == "like"
                  Box(
                    modifier =
                      Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isDisliked) theme.palette.secondary.copy(alpha = 0.28f) else theme.rowBg)
                        .border(0.75.dp, theme.rowBorder, CircleShape)
                        .clickable { onRate(if (isDisliked) "indifferent" else "dislike") },
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(Icons.Rounded.ThumbDown, "Dislike", tint = theme.textPrimary, modifier = Modifier.size(18.dp))
                  }
                  Box(
                    modifier =
                      Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isLiked) theme.palette.primary else theme.rowBg)
                        .border(0.75.dp, if (isLiked) Color.White.copy(alpha = 0.5f) else theme.rowBorder, CircleShape)
                        .clickable { onRate(if (isLiked) "indifferent" else "like") },
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      Icons.Rounded.ThumbUp,
                      "Like",
                      tint = if (isLiked) Color.White else theme.textPrimary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
              if (state.errorMessage != null) {
                Text(
                  text = state.errorMessage,
                  color = Color(0xFFF43F5E),
                  fontSize = 12.sp,
                  modifier = Modifier.padding(top = 6.dp),
                )
              }
            }

            // Progress Slider
            item {
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Slider(
                  value = if (state.isLive) 1f else sliderValue,
                  enabled = !state.isLive && state.durationMs > 0L,
                  onValueChange = { v ->
                    isDragging = true
                    dragProgress = v
                  },
                  onValueChangeFinished = {
                    if (state.durationMs > 0L) {
                      onSeekTo((dragProgress * state.durationMs).toLong())
                    }
                    isDragging = false
                  },
                  colors =
                    SliderDefaults.colors(
                      thumbColor = theme.palette.primary,
                      activeTrackColor = if (state.isLive) Color(0xFFEF4444) else theme.palette.primary,
                      inactiveTrackColor = theme.rowBorder,
                    ),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  if (state.isLive) {
                    Text("LIVE", color = Color(0xFFEF4444), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Streaming", color = theme.textMuted, fontSize = 12.sp)
                  } else {
                    Text(formatMillis(shownPositionMs), color = theme.textMuted, fontSize = 12.sp)
                    Text(formatMillis(state.durationMs), color = theme.textMuted, fontSize = 12.sp)
                  }
                }
              }
            }

            // Transport Controls
            item {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(onClick = onSkipPrevious, modifier = Modifier.size(52.dp)) {
                  Icon(Icons.Rounded.SkipPrevious, "Previous", tint = theme.textPrimary, modifier = Modifier.size(36.dp))
                }

                Box(
                  modifier =
                    Modifier
                      .size(68.dp)
                      .clip(CircleShape)
                      .background(theme.palette.primary)
                      .border(1.25.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                      .clickable(onClick = onTogglePlayPause),
                  contentAlignment = Alignment.Center,
                ) {
                  if (state.isResolvingStream || state.isBuffering) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                  } else {
                    Icon(
                      imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                      contentDescription = if (state.isPlaying) "Pause" else "Play",
                      tint = Color.White,
                      modifier = Modifier.size(38.dp),
                    )
                  }
                }

                IconButton(onClick = onSkipNext, modifier = Modifier.size(52.dp)) {
                  Icon(Icons.Rounded.SkipNext, "Next", tint = theme.textPrimary, modifier = Modifier.size(36.dp))
                }
              }
            }

            // Volume & Autoplay
            item {
              LiquidGlassContainer(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Icon(
                      imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                      contentDescription = "Volume",
                      tint = theme.textSecondary,
                      modifier = Modifier.size(20.dp),
                    )
                    Slider(
                      value = state.volume,
                      onValueChange = onSetVolume,
                      modifier = Modifier.weight(1f),
                      colors =
                        SliderDefaults.colors(
                          thumbColor = theme.palette.secondary,
                          activeTrackColor = theme.palette.secondary,
                          inactiveTrackColor = theme.rowBorder,
                        ),
                    )
                  }
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column {
                      Text("Autoplay", color = theme.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                      Text("Similar music when the queue ends", color = theme.textMuted, fontSize = 11.sp)
                    }
                    Switch(
                      checked = state.autoplay,
                      onCheckedChange = onToggleAutoplay,
                      colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = theme.palette.primary),
                    )
                  }
                }
              }
            }

            if (state.queue.isNotEmpty()) {
              item {
                Text(
                  text = "Up Next (${state.queue.size})",
                  color = theme.textPrimary,
                  fontSize = 17.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(top = 4.dp),
                )
              }
              itemsIndexed(state.queue) { index, queueTrack ->
                TrackListRow(
                  track = queueTrack,
                  index = index + 1,
                  isPlayingNow = index == state.currentIndex,
                  onClick = { onSelectQueueIndex(index) },
                )
              }
            }

            item { Spacer(modifier = Modifier.height(28.dp)) }
          }
        }

        NowPlayingTab.Lyrics -> {
          LyricsTabView(
            trackTitle = track.title,
            artistLine = track.artistLine(),
            artUrl = track.bestArtUrl(),
            positionMs = state.positionMs,
            lyrics = lyrics,
            isLoading = lyricsLoading,
            onSeekTo = onSeekTo,
          )
        }

        NowPlayingTab.Comments -> {
          CommentsTabView(
            commentsPage = comments,
            isLoading = commentsLoading,
            isLoadingMore = commentsLoadingMore,
            onSeekTo = onSeekTo,
            onLoadMore = onLoadMoreComments,
          )
        }

        NowPlayingTab.Related -> {
          RelatedTabView(
            relatedPage = related,
            isLoading = relatedLoading,
            playingVideoId = track.videoId,
            onTrackClick = onPlayRelatedTrack,
            onCollectionClick = { id ->
              onDismiss()
              onOpenCollection(id)
            },
            onArtistClick = { id ->
              onDismiss()
              onOpenArtist(id)
            },
            onBrowseButtonClick = { btn ->
              onDismiss()
              onOpenBrowseButton(btn)
            },
          )
        }
      }
    }
  }
}

@Composable
private fun ModeSegmentPill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  Row(
    modifier =
      Modifier
        .clip(CircleShape)
        .background(if (selected) theme.palette.primary else Color.Transparent)
        .clickable(onClick = onClick)
        .padding(horizontal = 11.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = if (selected) Color.White else theme.textSecondary,
      modifier = Modifier.size(15.dp),
    )
    Text(
      text = label,
      color = if (selected) Color.White else theme.textSecondary,
      fontSize = 12.sp,
      fontWeight = FontWeight.SemiBold,
    )
  }
}

@Composable
private fun DownloadPillButton(
  entry: DownloadEntry?,
  onClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  val status = entry?.status
  Row(
    modifier =
      Modifier
        .clip(CircleShape)
        .background(
          when (status) {
            DownloadStatus.Completed -> Color(0x334ADE80)
            DownloadStatus.Downloading -> theme.palette.secondary.copy(alpha = 0.25f)
            else -> theme.rowBg
          }
        )
        .border(
          0.75.dp,
          if (status == DownloadStatus.Completed) Color(0x804ADE80) else theme.rowBorder,
          CircleShape,
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    when (status) {
      DownloadStatus.Downloading -> {
        CircularProgressIndicator(
          progress = { entry.progress },
          color = theme.palette.secondary,
          strokeWidth = 2.dp,
          modifier = Modifier.size(14.dp),
        )
        Text("${(entry.progress * 100).toInt()}%", color = theme.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
      }
      DownloadStatus.Completed -> {
        Icon(Icons.Rounded.CheckCircle, contentDescription = "Downloaded", tint = Color(0xFF4ADE80), modifier = Modifier.size(15.dp))
        Text("Saved", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
      }
      else -> {
        Icon(Icons.Rounded.Download, contentDescription = "Download", tint = theme.textPrimary, modifier = Modifier.size(15.dp))
        Text("Save", color = theme.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun LyricsTabView(
  trackTitle: String,
  artistLine: String,
  artUrl: String?,
  positionMs: Long,
  lyrics: Lyrics?,
  isLoading: Boolean,
  onSeekTo: (Long) -> Unit,
) {
  val theme = LocalVetroTheme.current
  val sizeSpec = theme.settings.resolvedLyricsTextSize()
  val listState = rememberLazyListState()
  var autoScrollPaused by remember { mutableStateOf(false) }

  val posSecs = positionMs / 1000.0
  val activeIndex =
    remember(lyrics, posSecs) {
      if (lyrics == null || !lyrics.isSynced) {
        -1
      } else {
        var found = -1
        lyrics.lines.forEachIndexed { idx, line ->
          val st = line.start
          if (st != null && st <= posSecs + 0.15) {
            found = idx
          }
        }
        found
      }
    }

  LaunchedEffect(listState.isScrollInProgress) {
    if (listState.isScrollInProgress) {
      autoScrollPaused = true
    } else if (autoScrollPaused) {
      delay(4000L)
      autoScrollPaused = false
    }
  }

  LaunchedEffect(activeIndex, autoScrollPaused) {
    if (!autoScrollPaused && activeIndex >= 0 && lyrics != null && activeIndex < lyrics.lines.size) {
      val target = (activeIndex - 2).coerceAtLeast(0)
      listState.animateScrollToItem(target)
    }
  }

  Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
    LiquidGlassContainer(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        ArtThumb(url = artUrl, size = 38.dp, cornerRadius = 10.dp)
        Column(modifier = Modifier.weight(1f)) {
          Text(trackTitle, color = theme.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
          val src = lyrics?.source ?: "Lyrics"
          Text("$artistLine · $src", color = theme.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (autoScrollPaused && activeIndex >= 0) {
          GlassPillChip(
            label = "Resume Sync",
            selected = true,
            onClick = { autoScrollPaused = false },
          )
        }
      }
    }

    if (isLoading && lyrics == null) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = theme.palette.secondary)
      }
    } else if (lyrics == null || lyrics.lines.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
          text = "No lyrics available for this song.",
          color = theme.textSecondary,
          fontSize = 15.sp,
          textAlign = TextAlign.Center,
        )
      }
    } else {
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 72.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        itemsIndexed(lyrics.lines) { idx, line ->
          val isCurrent = idx == activeIndex
          val isPast = activeIndex >= 0 && idx < activeIndex
          val startSec = line.start
          val textColor =
            when {
              isCurrent -> theme.textPrimary
              isPast -> theme.textMuted
              lyrics.isSynced -> theme.textSecondary
              else -> theme.textPrimary
            }

          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isCurrent) theme.palette.primary.copy(alpha = 0.18f) else Color.Transparent)
                .then(
                  if (startSec != null) {
                    Modifier.clickable {
                      autoScrollPaused = false
                      onSeekTo((startSec * 1000.0).toLong())
                    }
                  } else {
                    Modifier
                  }
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = line.text.ifBlank { "···" },
              color = textColor,
              fontSize = if (isCurrent) (sizeSpec.fontSp + 3).sp else sizeSpec.fontSp.sp,
              lineHeight = if (isCurrent) (sizeSpec.lineHeightSp + 4).sp else sizeSpec.lineHeightSp.sp,
              fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
            )
            if (line.start != null && (isCurrent || autoScrollPaused)) {
              Text(
                text = formatSeconds(line.start),
                color = theme.palette.secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CommentsTabView(
  commentsPage: CommentsPage?,
  isLoading: Boolean,
  isLoadingMore: Boolean,
  onSeekTo: (Long) -> Unit,
  onLoadMore: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  if (isLoading && commentsPage == null) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      CircularProgressIndicator(color = theme.palette.secondary)
    }
    return
  }
  val page = commentsPage
  if (page == null || page.comments.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      Text(text = "No comments available for this track.", color = theme.textSecondary, fontSize = 15.sp)
    }
    return
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
    contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (!page.count.isNullOrBlank()) {
      item {
        Text(
          text = "Comments (${page.count})",
          color = theme.textPrimary,
          fontSize = 16.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
      }
    }

    items(page.comments) { comment ->
      LiquidGlassContainer(shape = RoundedCornerShape(18.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ArtThumb(url = comment.authorPhoto, size = 32.dp, cornerRadius = 16.dp, isCircle = true)
            Column(modifier = Modifier.weight(1f)) {
              Text(comment.author, color = theme.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              comment.published?.let {
                Text(it, color = theme.textMuted, fontSize = 11.sp)
              }
            }
            if (comment.isHearted) {
              Icon(Icons.Rounded.Favorite, contentDescription = "Hearted", tint = Color(0xFFF43F5E), modifier = Modifier.size(16.dp))
            }
          }

          Text(text = comment.text, color = theme.textSecondary, fontSize = 13.sp, lineHeight = 19.sp)

          val timestamps = remember(comment.text) {
            COMMENT_TIME_REGEX.findAll(comment.text).map { it.value }.distinct().toList()
          }
          if (timestamps.isNotEmpty()) {
            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              timestamps.forEach { ts ->
                val ms = parseCommentTimestampMs(ts)
                if (ms != null) {
                  Box(
                    modifier =
                      Modifier
                        .clip(CircleShape)
                        .background(theme.palette.secondary.copy(alpha = 0.22f))
                        .border(0.75.dp, theme.palette.secondary.copy(alpha = 0.55f), CircleShape)
                        .clickable { onSeekTo(ms) }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                  ) {
                    Text(text = "Jump $ts", color = theme.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                  }
                }
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            comment.likes?.let { Text("♥ $it", color = theme.textMuted, fontSize = 11.sp) }
            comment.replyCount?.let { Text("$it replies", color = theme.textMuted, fontSize = 11.sp) }
          }
        }
      }
    }

    if (page.continuation != null) {
      item {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
          GlassPillChip(
            label = if (isLoadingMore) "Loading..." else "Load more comments",
            selected = false,
            onClick = { if (!isLoadingMore) onLoadMore() },
          )
        }
      }
    }
  }
}

@Composable
private fun RelatedTabView(
  relatedPage: RelatedPage?,
  isLoading: Boolean,
  playingVideoId: String?,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onBrowseButtonClick: (BrowseButton) -> Unit,
) {
  val theme = LocalVetroTheme.current
  if (isLoading && relatedPage == null) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      CircularProgressIndicator(color = theme.palette.secondary)
    }
    return
  }
  val page = relatedPage
  if (page == null || (page.shelves.isEmpty() && page.about.isNullOrBlank())) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      Text(text = "No related music found for this track.", color = theme.textSecondary, fontSize = 15.sp)
    }
    return
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    items(page.shelves) { shelf ->
      ShelfView(
        shelf = shelf,
        playingVideoId = playingVideoId,
        onTrackClick = onTrackClick,
        onCollectionClick = onCollectionClick,
        onArtistClick = onArtistClick,
        onBrowseButtonClick = onBrowseButtonClick,
      )
    }

    if (!page.about.isNullOrBlank()) {
      item {
        LiquidGlassContainer(
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("About", color = theme.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(page.about, color = theme.textSecondary, fontSize = 13.sp, lineHeight = 19.sp)
          }
        }
      }
    }
  }
}
