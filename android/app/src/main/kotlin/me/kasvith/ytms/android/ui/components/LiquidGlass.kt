package me.kasvith.ytms.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Explicit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import me.kasvith.ytms.android.model.AlbumCard
import me.kasvith.ytms.android.model.ArtistCard
import me.kasvith.ytms.android.model.BrowseButton
import me.kasvith.ytms.android.model.PlaylistCard
import me.kasvith.ytms.android.model.SeeAll
import me.kasvith.ytms.android.model.Shelf
import me.kasvith.ytms.android.model.ShelfItem
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.model.formatSeconds

object YtmsColors {
  val OceanTop = Color(0xFF0B2759)
  val OceanMid = Color(0xFF071636)
  val OceanLow = Color(0xFF050A17)
  val OceanDeep = Color(0xFF02040A)
  val AccentCrimson = Color(0xFFF43F5E)
  val AccentSky = Color(0xFF38BDF8)
  val GlassTextPrimary = Color(0xFFF8FAFC)
  val GlassTextSecondary = Color(0xB8DBEAFE)
  val GlassTextMuted = Color(0x80CBD5E1)
}

@Composable
fun LiquidGlassBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val vertical =
    Brush.verticalGradient(
      colors =
        listOf(
          YtmsColors.OceanTop,
          YtmsColors.OceanMid,
          YtmsColors.OceanLow,
          YtmsColors.OceanDeep,
        )
    )
  val topLeftGlow =
    Brush.radialGradient(
      colors =
        listOf(
          Color(0x4A38BDF8),
          Color(0x1F2563EB),
          Color.Transparent,
        ),
      center = Offset(180f, 120f),
      radius = 900f,
    )
  val bottomRightGlow =
    Brush.radialGradient(
      colors =
        listOf(
          Color(0x28F43F5E),
          Color(0x148B5CF6),
          Color.Transparent,
        ),
      center = Offset(920f, 1750f),
      radius = 850f,
    )

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(vertical)
        .background(topLeftGlow)
        .background(bottomRightGlow),
    content = content,
  )
}

@Composable
fun LiquidGlassContainer(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(24.dp),
  highlighted: Boolean = false,
  content: @Composable BoxScope.() -> Unit,
) {
  val fill =
    if (highlighted) {
      Brush.linearGradient(
        colors = listOf(Color(0x3DFFFFFF), Color(0x2293C5FD), Color(0x1AF43F5E)),
        start = Offset.Zero,
        end = Offset(700f, 700f),
      )
    } else {
      Brush.linearGradient(
        colors = listOf(Color(0x29FFFFFF), Color(0x12FFFFFF), Color(0x1A60A5FA)),
        start = Offset.Zero,
        end = Offset(700f, 700f),
      )
    }

  val stroke =
    if (highlighted) {
      Brush.linearGradient(colors = listOf(Color(0x8AFFFFFF), Color(0x3D7DD3FC), Color(0x66F43F5E)))
    } else {
      Brush.linearGradient(colors = listOf(Color(0x5CFFFFFF), Color(0x18FFFFFF), Color(0x3893C5FD)))
    }

  Box(
    modifier = modifier.clip(shape).background(fill).border(1.dp, stroke, shape),
    content = content,
  )
}

@Composable
fun GlassPillChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bg =
    if (selected) {
      Brush.linearGradient(colors = listOf(Color(0xE6F43F5E), Color(0xCCFB7185)))
    } else {
      Brush.linearGradient(colors = listOf(Color(0x29FFFFFF), Color(0x12FFFFFF)))
    }
  val border = if (selected) Color(0x99FECDD3) else Color(0x3DFFFFFF)

  Box(
    modifier =
      modifier
        .clip(CircleShape)
        .background(bg)
        .border(1.dp, border, CircleShape)
        .clickable(onClick = onClick)
        .padding(horizontal = 15.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = Color.White,
      fontSize = 13.sp,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      maxLines = 1,
    )
  }
}

@Composable
fun ArtThumb(
  url: String?,
  size: Dp,
  cornerRadius: Dp = 12.dp,
  isCircle: Boolean = false,
  isWide: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val shape: Shape = if (isCircle) CircleShape else RoundedCornerShape(cornerRadius)
  val boxModifier =
    if (isWide) {
      modifier.width(size * 1.55f).height(size)
    } else {
      modifier.size(size)
    }

  Box(
    modifier =
      boxModifier
        .clip(shape)
        .background(Color(0x26FFFFFF))
        .border(0.75.dp, Color(0x33FFFFFF), shape),
    contentAlignment = Alignment.Center,
  ) {
    if (!url.isNullOrBlank()) {
      AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = Icons.Rounded.MusicNote,
        contentDescription = null,
        tint = YtmsColors.GlassTextSecondary,
        modifier = Modifier.size(size * 0.45f),
      )
    }
  }
}

@Composable
fun TrackListRow(
  track: Track,
  index: Int? = null,
  isPlayingNow: Boolean = false,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bgColor = if (isPlayingNow) Color(0x29F43F5E) else Color(0x14FFFFFF)
  val borderColor = if (isPlayingNow) Color(0x66FB7185) else Color(0x22FFFFFF)

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(bgColor)
        .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (index != null) {
      Text(
        text = index.toString(),
        color = if (isPlayingNow) YtmsColors.AccentCrimson else YtmsColors.GlassTextMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.width(22.dp),
      )
    }

    ArtThumb(
      url = track.bestArtUrl(),
      size = 48.dp,
      cornerRadius = 11.dp,
      isWide = track.isVideo,
    )

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Text(
          text = track.title,
          color = if (isPlayingNow) Color(0xFFFECDD3) else Color.White,
          fontSize = 14.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (track.isExplicit) {
          Icon(
            imageVector = Icons.Rounded.Explicit,
            contentDescription = "Explicit",
            tint = YtmsColors.GlassTextMuted,
            modifier = Modifier.size(14.dp),
          )
        }
      }
      Text(
        text = track.artistLine(),
        color = YtmsColors.GlassTextSecondary,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (track.duration != null) {
      Text(
        text = formatSeconds(track.duration),
        color = YtmsColors.GlassTextMuted,
        fontSize = 12.sp,
      )
    }

    Box(
      modifier =
        Modifier
          .size(30.dp)
          .clip(CircleShape)
          .background(if (isPlayingNow) YtmsColors.AccentCrimson else Color(0x1FFFFFFF)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.PlayArrow,
        contentDescription = "Play",
        tint = Color.White,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
fun ShelfView(
  shelf: Shelf,
  playingVideoId: String?,
  onTrackClick: (Track, List<Track>) -> Unit,
  onCollectionClick: (String) -> Unit,
  onArtistClick: (String) -> Unit,
  onBrowseButtonClick: (BrowseButton) -> Unit,
  onSeeAllClick: ((SeeAll) -> Unit)? = null,
) {
  if (shelf.items.isEmpty()) return

  val allTracks = shelf.items.mapNotNull { (it as? ShelfItem.TrackItem)?.value }
  val allButtons = shelf.items.all { it is ShelfItem.ButtonItem }
  val mostlyTracks = allTracks.size >= (shelf.items.size * 2 / 3) && shelf.items.size >= 4

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (!shelf.title.isNullOrBlank() || shelf.seeAll != null) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = shelf.title.orEmpty(),
          color = Color.White,
          fontSize = 20.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (shelf.seeAll != null && onSeeAllClick != null) {
          Box(
            modifier =
              Modifier
                .clip(CircleShape)
                .background(Color(0x22FFFFFF))
                .border(0.75.dp, Color(0x40FFFFFF), CircleShape)
                .clickable { onSeeAllClick(shelf.seeAll) }
                .padding(horizontal = 12.dp, vertical = 5.dp)
          ) {
            Text(
              text = "See all",
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = FontWeight.Medium,
            )
          }
        }
      }
    }

    when {
      allButtons -> {
        LazyRow(
          contentPadding = PaddingValues(horizontal = 20.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(shelf.items) { item ->
            val btn = (item as ShelfItem.ButtonItem).value
            LiquidGlassContainer(
              shape = RoundedCornerShape(18.dp),
              modifier = Modifier.clickable { onBrowseButtonClick(btn) },
            ) {
              Text(
                text = btn.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
              )
            }
          }
        }
      }

      mostlyTracks -> {
        // Quick-picks / Top-songs compact list inside glass padding
        Column(
          modifier = Modifier.padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          allTracks.take(8).forEachIndexed { idx, track ->
            TrackListRow(
              track = track,
              index = idx + 1,
              isPlayingNow = track.videoId == playingVideoId,
              onClick = { onTrackClick(track, allTracks) },
            )
          }
        }
      }

      else -> {
        LazyRow(
          contentPadding = PaddingValues(horizontal = 20.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          items(shelf.items) { item ->
            when (item) {
              is ShelfItem.TrackItem ->
                TrackCardTile(
                  track = item.value,
                  isPlaying = item.value.videoId == playingVideoId,
                  onClick = { onTrackClick(item.value, allTracks.ifEmpty { listOf(item.value) }) },
                )
              is ShelfItem.AlbumItem ->
                AlbumCardTile(item.value) { onCollectionClick(item.value.browseId) }
              is ShelfItem.PlaylistItem ->
                PlaylistCardTile(item.value) { onCollectionClick(item.value.browseId) }
              is ShelfItem.ArtistItem ->
                ArtistCardTile(item.value) { onArtistClick(item.value.browseId) }
              is ShelfItem.ButtonItem ->
                LiquidGlassContainer(
                  shape = RoundedCornerShape(18.dp),
                  modifier = Modifier.clickable { onBrowseButtonClick(item.value) },
                ) {
                  Text(
                    text = item.value.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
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
private fun TrackCardTile(track: Track, isPlaying: Boolean, onClick: () -> Unit) {
  Column(
    modifier = Modifier.width(if (track.isVideo) 200.dp else 148.dp).clickable(onClick = onClick),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(if (track.isVideo) 16f / 9f else 1f)
          .clip(RoundedCornerShape(16.dp))
          .background(Color(0x26FFFFFF))
          .border(
            1.dp,
            if (isPlaying) YtmsColors.AccentCrimson else Color(0x3DFFFFFF),
            RoundedCornerShape(16.dp),
          )
    ) {
      AsyncImage(
        model = track.bestArtUrl(),
        contentDescription = track.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
    Text(
      text = track.title,
      color = if (isPlaying) Color(0xFFFECDD3) else Color.White,
      fontSize = 13.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = track.artistLine(),
      color = YtmsColors.GlassTextSecondary,
      fontSize = 12.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun AlbumCardTile(album: AlbumCard, onClick: () -> Unit) {
  Column(
    modifier = Modifier.width(148.dp).clickable(onClick = onClick),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(148.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(Color(0x26FFFFFF))
          .border(1.dp, Color(0x3DFFFFFF), RoundedCornerShape(16.dp)),
      contentAlignment = Alignment.Center,
    ) {
      val art = album.bestArtUrl()
      if (art != null) {
        AsyncImage(
          model = art,
          contentDescription = album.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Icon(Icons.Rounded.Album, null, tint = YtmsColors.GlassTextSecondary, modifier = Modifier.size(40.dp))
      }
    }
    Text(
      text = album.title,
      color = Color.White,
      fontSize = 13.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = album.subtitle.ifBlank { "Album" },
      color = YtmsColors.GlassTextSecondary,
      fontSize = 12.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PlaylistCardTile(playlist: PlaylistCard, onClick: () -> Unit) {
  Column(
    modifier = Modifier.width(148.dp).clickable(onClick = onClick),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(148.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(Color(0x26FFFFFF))
          .border(1.dp, Color(0x3DFFFFFF), RoundedCornerShape(16.dp)),
      contentAlignment = Alignment.Center,
    ) {
      val art = playlist.bestArtUrl()
      if (art != null) {
        AsyncImage(
          model = art,
          contentDescription = playlist.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = YtmsColors.GlassTextSecondary, modifier = Modifier.size(40.dp))
      }
    }
    Text(
      text = playlist.title,
      color = Color.White,
      fontSize = 13.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = playlist.subtitle.ifBlank { "Playlist" },
      color = YtmsColors.GlassTextSecondary,
      fontSize = 12.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun ArtistCardTile(artist: ArtistCard, onClick: () -> Unit) {
  Column(
    modifier = Modifier.width(136.dp).clickable(onClick = onClick),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(132.dp)
          .clip(CircleShape)
          .background(Color(0x26FFFFFF))
          .border(1.dp, Color(0x40FFFFFF), CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      val art = artist.bestArtUrl()
      if (art != null) {
        AsyncImage(
          model = art,
          contentDescription = artist.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Icon(Icons.Rounded.Person, null, tint = YtmsColors.GlassTextSecondary, modifier = Modifier.size(40.dp))
      }
    }
    Text(
      text = artist.name,
      color = Color.White,
      fontSize = 13.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (artist.subtitle.isNotBlank()) {
      Text(
        text = artist.subtitle,
        color = YtmsColors.GlassTextSecondary,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun LoadingGlassState(message: String = "Loading YouTube Music...", modifier: Modifier = Modifier) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    LiquidGlassContainer(shape = RoundedCornerShape(22.dp)) {
      Column(
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        CircularProgressIndicator(color = YtmsColors.AccentSky, strokeWidth = 2.5.dp)
        Text(text = message, color = Color.White, fontSize = 14.sp)
      }
    }
  }
}

@Composable
fun ErrorGlassState(
  message: String,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    LiquidGlassContainer(shape = RoundedCornerShape(24.dp)) {
      Column(
        modifier = Modifier.padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Could not load page",
          color = Color.White,
          fontSize = 16.sp,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = message,
          color = Color(0xFFFDA4AF),
          fontSize = 13.sp,
        )
        Spacer(modifier = Modifier.height(2.dp))
        GlassPillChip(label = "Retry", selected = true, onClick = onRetry)
      }
    }
  }
}
