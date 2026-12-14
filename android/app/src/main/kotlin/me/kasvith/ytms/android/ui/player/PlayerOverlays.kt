package me.kasvith.ytms.android.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import coil.compose.AsyncImage
import me.kasvith.ytms.android.model.formatMillis
import me.kasvith.ytms.android.player.PlaybackUiState
import me.kasvith.ytms.android.ui.components.ArtThumb
import me.kasvith.ytms.android.ui.components.LiquidGlassBackdrop
import me.kasvith.ytms.android.ui.components.LiquidGlassContainer
import me.kasvith.ytms.android.ui.components.TrackListRow
import me.kasvith.ytms.android.ui.components.YtmsColors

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
  val progress =
    if (state.isLive) {
      1f
    } else if (state.durationMs > 0L) {
      (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  LiquidGlassContainer(
    shape = CircleShape,
    highlighted = true,
    modifier = modifier.fillMaxWidth().clickable(onClick = onExpand),
  ) {
    Column {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ArtThumb(url = track.bestArtUrl(), size = 40.dp, cornerRadius = 20.dp, isCircle = true)

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            text = track.title,
            color = Color.White,
            fontSize = 13.sp,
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
              color = YtmsColors.GlassTextSecondary,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (isSignedIn) {
          IconButton(onClick = onToggleLike, modifier = Modifier.size(34.dp)) {
            Icon(
              imageVector = Icons.Rounded.ThumbUp,
              contentDescription = if (isLiked) "Unlike" else "Like",
              tint = if (isLiked) YtmsColors.AccentCrimson else YtmsColors.GlassTextSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        if (state.isResolvingStream || state.isBuffering) {
          CircularProgressIndicator(
            color = Color.White,
            strokeWidth = 2.dp,
            modifier = Modifier.size(20.dp),
          )
        } else {
          IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
            Icon(
              imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (state.isPlaying) "Pause" else "Play",
              tint = Color.White,
            )
          }
        }

        IconButton(onClick = onSkipNext, modifier = Modifier.size(36.dp)) {
          Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = "Next",
            tint = Color.White,
          )
        }
      }

      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(2.dp)
            .clip(CircleShape)
            .background(Color(0x29FFFFFF))
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth(progress)
              .height(2.dp)
              .clip(CircleShape)
              .background(if (state.isLive) Color(0xFFEF4444) else Color.White)
        )
      }
    }
  }
}

@Composable
fun NowPlayingFullScreen(
  state: PlaybackUiState,
  isSignedIn: Boolean,
  currentRating: String,
  onRate: (String) -> Unit,
  onDismiss: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSetVolume: (Float) -> Unit,
  onSkipNext: () -> Unit,
  onSkipPrevious: () -> Unit,
  onSelectQueueIndex: (Int) -> Unit,
) {
  val track = state.currentTrack ?: return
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
          Box(
            modifier =
              Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(0x26FFFFFF))
                .border(1.dp, Color(0x40FFFFFF), CircleShape)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.KeyboardArrowDown,
              contentDescription = "Minimize",
              tint = Color.White,
            )
          }

          Box(
            modifier =
              Modifier
                .clip(CircleShape)
                .background(Color(0x24FFFFFF))
                .border(1.dp, Color(0x40FFFFFF), CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp)
          ) {
            Text(
              text = if (state.isLive) "LIVE · ${state.codecLabel}" else "Up Next · ${state.codecLabel}",
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isSignedIn) {
              val isDisliked = currentRating == "dislike"
              val isLiked = currentRating == "like"
              Box(
                modifier =
                  Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (isDisliked) Color(0x40FFFFFF) else Color(0x20FFFFFF))
                    .clickable { onRate(if (isDisliked) "indifferent" else "dislike") },
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.ThumbDown,
                  contentDescription = "Dislike",
                  tint = if (isDisliked) Color.White else YtmsColors.GlassTextSecondary,
                  modifier = Modifier.size(17.dp),
                )
              }
              Box(
                modifier =
                  Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (isLiked) Color(0x4DF43F5E) else Color(0x20FFFFFF))
                    .border(
                      1.dp,
                      if (isLiked) Color(0x80FB7185) else Color(0x33FFFFFF),
                      CircleShape,
                    )
                    .clickable { onRate(if (isLiked) "indifferent" else "like") },
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.ThumbUp,
                  contentDescription = "Like",
                  tint = if (isLiked) Color(0xFFFECDD3) else Color.White,
                  modifier = Modifier.size(17.dp),
                )
              }
            }
          }
        }
      }

      item {
        Box(
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier =
              Modifier
                .size(276.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                  Brush.linearGradient(listOf(Color(0x3DFFFFFF), Color(0x1E38BDF8)))
                )
                .border(1.25.dp, Color(0x66FFFFFF), RoundedCornerShape(28.dp)),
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

      item {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = track.title,
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = track.artistLine(),
            color = YtmsColors.GlassTextSecondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (state.errorMessage != null) {
            Text(
              text = state.errorMessage,
              color = Color(0xFFFDA4AF),
              fontSize = 12.sp,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(top = 4.dp),
            )
          }
        }
      }

      item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                thumbColor = Color.White,
                activeTrackColor = if (state.isLive) Color(0xFFEF4444) else Color.White,
                inactiveTrackColor = Color(0x33FFFFFF),
              ),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            if (state.isLive) {
              Text(
                text = "LIVE",
                color = Color(0xFFFB7185),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
              )
              Text(text = "Streaming", color = YtmsColors.GlassTextMuted, fontSize = 12.sp)
            } else {
              Text(text = formatMillis(shownPositionMs), color = YtmsColors.GlassTextMuted, fontSize = 12.sp)
              Text(text = formatMillis(state.durationMs), color = YtmsColors.GlassTextMuted, fontSize = 12.sp)
            }
          }
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onSkipPrevious, modifier = Modifier.size(52.dp)) {
            Icon(
              imageVector = Icons.Rounded.SkipPrevious,
              contentDescription = "Previous",
              tint = Color.White,
              modifier = Modifier.size(36.dp),
            )
          }

          Box(
            modifier =
              Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(Color(0x3DFFFFFF))
                .border(1.dp, Color(0x73FFFFFF), CircleShape)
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
            Icon(
              imageVector = Icons.Rounded.SkipNext,
              contentDescription = "Next",
              tint = Color.White,
              modifier = Modifier.size(36.dp),
            )
          }
        }
      }

      item {
        LiquidGlassContainer(shape = RoundedCornerShape(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
              contentDescription = "Volume",
              tint = YtmsColors.GlassTextSecondary,
              modifier = Modifier.size(20.dp),
            )
            Slider(
              value = state.volume,
              onValueChange = onSetVolume,
              modifier = Modifier.weight(1f),
              colors =
                SliderDefaults.colors(
                  thumbColor = Color.White,
                  activeTrackColor = Color.White,
                  inactiveTrackColor = Color(0x33FFFFFF),
                ),
            )
          }
        }
      }

      if (state.queue.isNotEmpty()) {
        item {
          Text(
            text = "Up Next (${state.queue.size})",
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp),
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
}
