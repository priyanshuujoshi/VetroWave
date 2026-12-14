package me.kasvith.ytms.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.roundToInt
import me.kasvith.ytms.android.model.AlbumCard
import me.kasvith.ytms.android.model.ArtistCard
import me.kasvith.ytms.android.model.BrowseButton
import me.kasvith.ytms.android.model.PlaylistCard
import me.kasvith.ytms.android.model.SeeAll
import me.kasvith.ytms.android.model.Shelf
import me.kasvith.ytms.android.model.ShelfItem
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.model.formatSeconds
import me.kasvith.ytms.android.ui.theme.GlassMode
import me.kasvith.ytms.android.ui.theme.LocalVetroTheme
import me.kasvith.ytms.android.ui.theme.blendColor

object YtmsColors {
  val AccentCrimson: Color
    @Composable get() = LocalVetroTheme.current.palette.primary

  val AccentSky: Color
    @Composable get() = LocalVetroTheme.current.palette.secondary

  val GlassTextPrimary: Color
    @Composable get() = LocalVetroTheme.current.textPrimary

  val GlassTextSecondary: Color
    @Composable get() = LocalVetroTheme.current.textSecondary

  val GlassTextMuted: Color
    @Composable get() = LocalVetroTheme.current.textMuted
}

@Composable
fun VetroWaveMark(size: Dp = 24.dp, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier.size(size)) {
    val w = this.size.width
    val h = this.size.height

    val leftPath =
      Path().apply {
        moveTo(w * 0.18f, h * 0.24f)
        lineTo(w * 0.50f, h * 0.78f)
      }
    drawPath(
      path = leftPath,
      brush = Brush.linearGradient(listOf(Color(0xFF818CF8), Color(0xFF4F46E5), Color(0xFF6EE7B7))),
      style = Stroke(width = w * 0.16f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    val rightPath =
      Path().apply {
        moveTo(w * 0.82f, h * 0.24f)
        lineTo(w * 0.50f, h * 0.78f)
      }
    drawPath(
      path = rightPath,
      brush = Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316), Color(0xFFDC2626))),
      style = Stroke(width = w * 0.16f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    drawCircle(
      color = Color(0xFFFDBA74),
      radius = w * 0.09f,
      center = Offset(w * 0.50f, h * 0.27f),
    )
  }
}

@Composable
fun LiquidGlassBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val theme = LocalVetroTheme.current
  val stop0 by animateColorAsState(theme.backdropStops[0], tween(480), label = "stop0")
  val stop1 by animateColorAsState(theme.backdropStops[1], tween(480), label = "stop1")
  val stop2 by animateColorAsState(theme.backdropStops[2], tween(480), label = "stop2")
  val stop3 by animateColorAsState(theme.backdropStops[3], tween(480), label = "stop3")
  val primary by animateColorAsState(theme.palette.primary, tween(480), label = "primary")
  val secondary by animateColorAsState(theme.palette.secondary, tween(480), label = "secondary")
  val tertiary by animateColorAsState(theme.palette.tertiary, tween(480), label = "tertiary")

  val vertical = Brush.verticalGradient(colors = listOf(stop0, stop1, stop2, stop3))
  val topRightBloom =
    Brush.radialGradient(
      colors =
        listOf(
          primary.copy(alpha = if (theme.isDark) 0.34f else 0.40f),
          primary.copy(alpha = if (theme.isDark) 0.09f else 0.14f),
          Color.Transparent,
        ),
      center = Offset(940f, 140f),
      radius = 880f,
    )
  val midLeftBloom =
    Brush.radialGradient(
      colors =
        listOf(
          secondary.copy(alpha = if (theme.isDark) 0.32f else 0.44f),
          tertiary.copy(alpha = if (theme.isDark) 0.14f else 0.20f),
          Color.Transparent,
        ),
      center = Offset(160f, 820f),
      radius = 920f,
    )
  val bottomHorizonBloom =
    Brush.radialGradient(
      colors =
        listOf(
          primary.copy(alpha = if (theme.isDark) 0.28f else 0.28f),
          tertiary.copy(alpha = if (theme.isDark) 0.10f else 0.14f),
          Color.Transparent,
        ),
      center = Offset(580f, 1860f),
      radius = 960f,
    )

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(vertical)
        .background(topRightBloom)
        .background(midLeftBloom)
        .background(bottomHorizonBloom),
    content = content,
  )
}

@Composable
fun LiquidGlassContainer(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(24.dp),
  highlighted: Boolean = false,
  elevatedDock: Boolean = false,
  content: @Composable BoxScope.() -> Unit,
) {
  val theme = LocalVetroTheme.current
  val topAlpha = theme.glassFillTopAlpha
  val botAlpha = theme.glassFillBottomAlpha
  val strokeAlpha = theme.glassBorderAlpha
  val tintBase = theme.surfaceTint

  val fill =
    if (theme.glassMode == GlassMode.Off) {
      Brush.linearGradient(colors = listOf(tintBase, blendColor(tintBase, Color(0xFF0B0D13), 0.18f)))
    } else if (highlighted) {
      Brush.linearGradient(
        colors =
          listOf(
            Color.White.copy(alpha = topAlpha),
            Color.White.copy(alpha = topAlpha * 0.35f),
            Color.White.copy(alpha = botAlpha),
          ),
        start = Offset.Zero,
        end = Offset(700f, 700f),
      )
    } else {
      Brush.linearGradient(
        colors =
          listOf(
            Color.White.copy(alpha = topAlpha * 0.88f),
            Color.White.copy(alpha = botAlpha * 0.45f),
            Color.White.copy(alpha = topAlpha * 0.30f),
          ),
        start = Offset.Zero,
        end = Offset(700f, 700f),
      )
    }

  val stroke =
    if (theme.glassMode == GlassMode.Off) {
      Brush.linearGradient(listOf(theme.rowBorder, theme.rowBorder))
    } else if (highlighted) {
      Brush.linearGradient(
        colors =
          listOf(
            Color.White.copy(alpha = (strokeAlpha * 1.25f).coerceAtMost(0.92f)),
            Color.White.copy(alpha = strokeAlpha * 0.20f),
            Color.White.copy(alpha = strokeAlpha * 0.78f),
          )
      )
    } else {
      Brush.linearGradient(
        colors =
          listOf(
            Color.White.copy(alpha = (strokeAlpha * 0.98f).coerceAtMost(0.86f)),
            Color.White.copy(alpha = strokeAlpha * 0.16f),
            Color.White.copy(alpha = strokeAlpha * 0.62f),
          )
      )
    }

  val isCircular = shape == CircleShape

  Box(
    modifier =
      modifier
        .clip(shape)
        .then(if (elevatedDock) Modifier.background(theme.dockBaseColor) else Modifier)
        .background(fill)
        .then(
          if (theme.glassMode != GlassMode.Off) {
            Modifier.drawWithContent {
              drawContent()
              // iOS 26/27 convex meniscus optical specular sheen + crisp inner lens rim (colorless)
              val w = size.width
              val h = size.height
              val r = if (isCircular) minOf(w, h) * 0.5f else 24.dp.toPx().coerceAtMost(minOf(w, h) * 0.5f)
              val meniscusBrush =
                Brush.verticalGradient(
                  colors =
                    listOf(
                      Color.White.copy(alpha = (topAlpha * 0.85f).coerceAtMost(0.24f)),
                      Color.Transparent,
                    ),
                  startY = 0f,
                  endY = h * 0.42f,
                )
              drawRoundRect(
                brush = meniscusBrush,
                topLeft = Offset(1f, 1f),
                size = Size((w - 2f).coerceAtLeast(0f), (h * 0.44f).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(r, r),
              )
              val innerShadowBrush =
                Brush.linearGradient(
                  colors =
                    listOf(
                      Color.White.copy(alpha = (strokeAlpha * 0.24f).coerceAtMost(0.22f)),
                      Color.Transparent,
                      Color.Black.copy(alpha = if (theme.isDark) 0.24f else 0.06f),
                    ),
                  start = Offset.Zero,
                  end = Offset(w, h),
                )
              drawRoundRect(
                brush = innerShadowBrush,
                topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                size = Size((w - 4.dp.toPx()).coerceAtLeast(0f), (h - 4.dp.toPx()).coerceAtLeast(0f)),
                cornerRadius = CornerRadius((r - 2.dp.toPx()).coerceAtLeast(0f), (r - 2.dp.toPx()).coerceAtLeast(0f)),
                style = Stroke(width = 1.dp.toPx()),
              )
            }
          } else {
            Modifier
          }
        )
        .border(1.1.dp, stroke, shape),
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
  val theme = LocalVetroTheme.current
  val bg =
    if (selected) {
      Brush.linearGradient(
        colors =
          listOf(
            Color.White.copy(alpha = if (theme.isDark) 0.25f else 0.78f),
            Color.White.copy(alpha = if (theme.isDark) 0.12f else 0.46f),
          )
      )
    } else {
      Brush.linearGradient(
        colors =
          listOf(
            Color.White.copy(alpha = if (theme.isDark) theme.glassFillTopAlpha * 0.72f else 0.36f),
            Color.White.copy(alpha = if (theme.isDark) theme.glassFillBottomAlpha * 0.55f else 0.16f),
          )
      )
    }
  val border =
    if (selected) Color.White.copy(alpha = if (theme.isDark) 0.62f else 0.90f)
    else theme.rowBorder
  val labelColor = theme.textPrimary

  Box(
    modifier =
      modifier
        .clip(CircleShape)
        .background(bg)
        .border(if (selected) 1.dp else 0.75.dp, border, CircleShape)
        .clickable(onClick = onClick)
        .padding(horizontal = 15.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = labelColor,
      fontSize = 13.sp,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      maxLines = 1,
    )
  }
}

/**
 * Floating iOS 26/27 Liquid Glass pill capsule with a physics-driven morphing crystal droplet lens.
 * At rest, the indicator sits cleanly inside the bar; on tap or horizontal drag, the lens lifts and
 * expands beyond the bar edge with pure transparent refraction and chromatic caustic rim sheen.
 */
@Composable
fun LiquidGlassMorphPillBar(
  itemCount: Int,
  selectedIndex: Int,
  onSelectIndex: (Int) -> Unit,
  modifier: Modifier = Modifier,
  elevatedDock: Boolean = true,
  horizontalPadding: Dp = 6.dp,
  verticalPadding: Dp = 5.dp,
  itemContent: @Composable RowScope.(index: Int, lensProximity: Float, lift: Float) -> Unit,
) {
  val theme = LocalVetroTheme.current
  val maxIdx = (itemCount - 1).coerceAtLeast(0)
  var barSize by remember { mutableStateOf(IntSize.Zero) }
  var dragPos by remember { mutableStateOf<Float?>(null) }

  val targetPos = dragPos ?: selectedIndex.toFloat().coerceIn(0f, maxIdx.toFloat())
  val animatedPos by animateFloatAsState(
    targetValue = targetPos,
    animationSpec =
      if (dragPos != null) snap()
      else spring(dampingRatio = 0.72f, stiffness = 340f),
    label = "lensPos",
  )

  val isMoving = dragPos != null || abs(animatedPos - selectedIndex.toFloat()) > 0.025f
  val lift by animateFloatAsState(
    targetValue = if (isMoving) 1f else 0f,
    animationSpec =
      if (isMoving) tween(120)
      else spring(dampingRatio = 0.76f, stiffness = 300f),
    label = "lensLift",
  )

  fun positionToIndexFloat(xPx: Float): Float {
    val w = barSize.width.toFloat().coerceAtLeast(1f)
    val usable = (w - 24f).coerceAtLeast(1f)
    val norm = ((xPx - 12f) / usable).coerceIn(0f, 1f)
    return (norm * itemCount - 0.5f).coerceIn(0f, maxIdx.toFloat())
  }

  Box(
    modifier =
      modifier
        .onSizeChanged { barSize = it }
        .pointerInput(itemCount) {
          detectHorizontalDragGestures(
            onDragStart = { offset -> dragPos = positionToIndexFloat(offset.x) },
            onDragCancel = { dragPos = null },
            onDragEnd = {
              val snapped = (dragPos ?: selectedIndex.toFloat()).roundToInt().coerceIn(0, maxIdx)
              dragPos = null
              onSelectIndex(snapped)
            },
            onHorizontalDrag = { change, _ ->
              change.consume()
              dragPos = positionToIndexFloat(change.position.x)
            },
          )
        }
        .pointerInput(itemCount) {
          detectTapGestures { offset ->
            val tapped = positionToIndexFloat(offset.x).roundToInt().coerceIn(0, maxIdx)
            onSelectIndex(tapped)
          }
        }
  ) {
    // Base colorless Liquid Glass capsule
    LiquidGlassContainer(
      shape = CircleShape,
      highlighted = false,
      elevatedDock = elevatedDock,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = verticalPadding),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        for (idx in 0 until itemCount) {
          val proximity = (1f - abs(animatedPos - idx.toFloat())).coerceIn(0f, 1f)
          itemContent(idx, proximity, lift)
        }
      }
    }

    // Morphing 3D crystal lens drawn unclipped so it expands cleanly above & below during glide
    if (barSize.width > 0 && barSize.height > 0) {
      Canvas(modifier = Modifier.matchParentSize()) {
        val hPadPx = horizontalPadding.toPx()
        val vPadPx = verticalPadding.toPx()
        val innerW = (size.width - hPadPx * 2f).coerceAtLeast(1f)
        val slotW = innerW / itemCount.toFloat()

        val baseW = (slotW - 2.dp.toPx()).coerceAtLeast(24f)
        val baseH = (size.height - vPadPx * 2f).coerceAtLeast(20f)
        val lensW = baseW + 10.dp.toPx() * lift
        val lensH = baseH + 12.dp.toPx() * lift

        val centerX = hPadPx + slotW * (animatedPos + 0.5f)
        val left = (centerX - lensW * 0.5f).coerceIn(-4.dp.toPx(), size.width - lensW + 4.dp.toPx())
        val top = (size.height - lensH) * 0.5f
        val radius = CornerRadius(lensH * 0.5f, lensH * 0.5f)

        // Subtle shadow halo when droplet lifts over the bar
        if (lift > 0.02f) {
          drawRoundRect(
            brush =
              Brush.verticalGradient(
                colors =
                  listOf(
                    Color.Black.copy(alpha = 0.04f * lift),
                    Color.Black.copy(alpha = 0.28f * lift),
                  ),
                startY = top,
                endY = top + lensH + 6.dp.toPx(),
              ),
            topLeft = Offset(left, top + 2.dp.toPx()),
            size = Size(lensW, lensH + 3.dp.toPx()),
            cornerRadius = radius,
          )
        }

        // Settled frosted interior vs lifted hyper-clear optical droplet body
        val restTopAlpha = if (theme.isDark) 0.20f else 0.58f
        val restBotAlpha = if (theme.isDark) 0.08f else 0.28f
        val topFill = restTopAlpha * (1f - lift * 0.72f)
        val botFill = restBotAlpha * (1f - lift * 0.78f)

        drawRoundRect(
          brush =
            Brush.verticalGradient(
              colors =
                listOf(
                  Color.White.copy(alpha = topFill),
                  Color.White.copy(alpha = 0.02f),
                  Color.White.copy(alpha = botFill),
                ),
              startY = top,
              endY = top + lensH,
            ),
          topLeft = Offset(left, top),
          size = Size(lensW, lensH),
          cornerRadius = radius,
        )

        // Specular top meniscus reflection arc (strengthens when lifted)
        val rimTopAlpha = if (theme.isDark) (0.36f + 0.54f * lift) else (0.72f + 0.26f * lift)
        val rimBotAlpha = if (theme.isDark) (0.16f + 0.42f * lift) else (0.35f + 0.35f * lift)
        drawRoundRect(
          brush =
            Brush.verticalGradient(
              colors =
                listOf(
                  Color.White.copy(alpha = rimTopAlpha),
                  Color.White.copy(alpha = 0.08f),
                  Color.White.copy(alpha = rimBotAlpha),
                ),
              startY = top,
              endY = top + lensH,
            ),
          topLeft = Offset(left, top),
          size = Size(lensW, lensH),
          cornerRadius = radius,
          style = Stroke(width = (1.0f + 0.65f * lift).dp.toPx()),
        )

        // Delicate chromatic optical caustic sheen along bottom curve during glide (mirrors iOS crystal rim)
        if (lift > 0.05f) {
          drawRoundRect(
            brush =
              Brush.horizontalGradient(
                colors =
                  listOf(
                    Color.Transparent,
                    Color(0xFF93C5FD).copy(alpha = 0.48f * lift),
                    Color(0xFFFBCFE8).copy(alpha = 0.42f * lift),
                    Color(0xFFFDE68A).copy(alpha = 0.46f * lift),
                    Color.Transparent,
                  ),
                startX = left,
                endX = left + lensW,
              ),
            topLeft = Offset(left + 1.dp.toPx(), top + lensH - 2.dp.toPx()),
            size = Size((lensW - 2.dp.toPx()).coerceAtLeast(0f), 2.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
          )
        }
      }
    }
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
  val theme = LocalVetroTheme.current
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
        .background(theme.rowBg)
        .border(0.75.dp, theme.rowBorder, shape),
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
        tint = theme.textSecondary,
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
  inGlassSheet: Boolean = false,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val theme = LocalVetroTheme.current
  val bgBrush =
    if (isPlayingNow) {
      Brush.linearGradient(
        listOf(
          Color.White.copy(alpha = if (theme.isDark) 0.19f else 0.68f),
          Color.White.copy(alpha = if (theme.isDark) 0.08f else 0.40f),
        )
      )
    } else if (inGlassSheet) {
      Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
    } else {
      Brush.linearGradient(
        listOf(
          Color.White.copy(alpha = if (theme.isDark) 0.08f else 0.42f),
          Color.White.copy(alpha = if (theme.isDark) 0.03f else 0.20f),
        )
      )
    }
  val borderColor =
    if (isPlayingNow) Color.White.copy(alpha = if (theme.isDark) 0.62f else 0.92f)
    else if (inGlassSheet) Color.Transparent
    else Color.White.copy(alpha = if (theme.isDark) 0.18f else 0.55f)

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(bgBrush)
        .then(
          if (isPlayingNow || !inGlassSheet) {
            Modifier.border(if (isPlayingNow) 1.dp else 0.75.dp, borderColor, RoundedCornerShape(16.dp))
          } else {
            Modifier
          }
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (index != null) {
      Text(
        text = if (isPlayingNow) "▶" else index.toString(),
        color = if (isPlayingNow) theme.textPrimary else theme.textMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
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
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = track.title,
          color = theme.textPrimary,
          fontSize = 14.sp,
          fontWeight = if (isPlayingNow) FontWeight.Bold else FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (isPlayingNow) {
          Box(
            modifier =
              Modifier
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (theme.isDark) 0.22f else 0.75f))
                .border(0.75.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                .padding(horizontal = 6.dp, vertical = 1.dp)
          ) {
            Text("PLAYING", color = theme.textPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
          }
        }
        if (track.isExplicit) {
          Icon(
            imageVector = Icons.Rounded.Explicit,
            contentDescription = "Explicit",
            tint = theme.textMuted,
            modifier = Modifier.size(14.dp),
          )
        }
      }
      Text(
        text = track.artistLine(),
        color = theme.textSecondary,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (track.duration != null) {
      Text(
        text = formatSeconds(track.duration),
        color = theme.textMuted,
        fontSize = 12.sp,
      )
    }

    Box(
      modifier =
        Modifier
          .size(30.dp)
          .clip(CircleShape)
          .background(
            Color.White.copy(
              alpha =
                if (isPlayingNow) (if (theme.isDark) 0.24f else 0.75f)
                else (if (theme.isDark) 0.10f else 0.42f)
            )
          )
          .border(0.75.dp, Color.White.copy(alpha = if (isPlayingNow) 0.65f else 0.28f), CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.PlayArrow,
        contentDescription = "Play",
        tint = theme.textPrimary,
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
  val theme = LocalVetroTheme.current

  val allTracks = shelf.items.mapNotNull { (it as? ShelfItem.TrackItem)?.value }
  val allButtons = shelf.items.all { it is ShelfItem.ButtonItem }
  val mostlyTracks = allTracks.size >= (shelf.items.size * 2 / 3) && shelf.items.size >= 4

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (!shelf.title.isNullOrBlank() || shelf.seeAll != null) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = shelf.title.orEmpty(),
          color = theme.textPrimary,
          fontSize = 21.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = (-0.3).sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (shelf.seeAll != null && onSeeAllClick != null) {
          Text(
            text = "See all ›",
            color = theme.textSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier =
              Modifier
                .clip(CircleShape)
                .clickable { onSeeAllClick(shelf.seeAll) }
                .padding(horizontal = 8.dp, vertical = 4.dp),
          )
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
              shape = CircleShape,
              modifier = Modifier.clickable { onBrowseButtonClick(btn) },
            ) {
              Text(
                text = btn.title,
                color = theme.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
              )
            }
          }
        }
      }

      mostlyTracks -> {
        val columns = allTracks.take(20).chunked(4)
        LazyRow(
          contentPadding = PaddingValues(horizontal = 20.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          items(columns) { columnTracks ->
            Column(
              modifier = Modifier.width(292.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              columnTracks.forEach { track ->
                CompactHomeTrackRow(
                  track = track,
                  isPlayingNow = track.videoId == playingVideoId,
                  onClick = { onTrackClick(track, allTracks) },
                )
              }
            }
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
                    color = theme.textPrimary,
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
private fun CompactHomeTrackRow(
  track: Track,
  isPlayingNow: Boolean,
  onClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .then(
          if (isPlayingNow) {
            Modifier.background(Color.White.copy(alpha = if (theme.isDark) 0.11f else 0.42f))
              .border(0.75.dp, Color.White.copy(alpha = if (theme.isDark) 0.28f else 0.72f), RoundedCornerShape(14.dp))
          } else {
            Modifier
          }
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    ArtThumb(
      url = track.bestArtUrl(),
      size = 50.dp,
      cornerRadius = 11.dp,
      isWide = track.isVideo,
    )
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = track.title,
        color = if (isPlayingNow) theme.palette.primary else theme.textPrimary,
        fontSize = 14.sp,
        fontWeight = if (isPlayingNow) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = track.artistLine(),
        color = theme.textMuted,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (isPlayingNow) {
      Box(
        modifier =
          Modifier
            .padding(end = 6.dp)
            .size(7.dp)
            .clip(CircleShape)
            .background(theme.palette.primary)
      )
    }
  }
}

@Composable
private fun TrackCardTile(track: Track, isPlaying: Boolean, onClick: () -> Unit) {
  val theme = LocalVetroTheme.current
  Column(
    modifier = Modifier.width(if (track.isVideo) 216.dp else 156.dp).clickable(onClick = onClick),
    verticalArrangement = Arrangement.spacedBy(7.dp),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(if (track.isVideo) 16f / 9f else 1f)
          .clip(RoundedCornerShape(18.dp))
          .background(theme.rowBg)
          .border(
            if (isPlaying) 1.25.dp else 0.6.dp,
            if (isPlaying) theme.palette.primary else theme.rowBorder,
            RoundedCornerShape(18.dp),
          )
    ) {
      AsyncImage(
        model = track.bestArtUrl(),
        contentDescription = track.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(
        text = track.title,
        color = if (isPlaying) theme.palette.primary else theme.textPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = track.artistLine(),
        color = theme.textMuted,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun AlbumCardTile(album: AlbumCard, onClick: () -> Unit) {
  val theme = LocalVetroTheme.current
  Column(
    modifier = Modifier.width(156.dp).clickable(onClick = onClick),
    verticalArrangement = Arrangement.spacedBy(7.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(156.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(theme.rowBg)
          .border(0.6.dp, theme.rowBorder, RoundedCornerShape(18.dp)),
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
        Icon(Icons.Rounded.Album, null, tint = theme.textSecondary, modifier = Modifier.size(40.dp))
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(
        text = album.title,
        color = theme.textPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = album.subtitle.ifBlank { "Album" },
        color = theme.textMuted,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PlaylistCardTile(playlist: PlaylistCard, onClick: () -> Unit) {
  val theme = LocalVetroTheme.current
  Column(
    modifier = Modifier.width(156.dp).clickable(onClick = onClick),
    verticalArrangement = Arrangement.spacedBy(7.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(156.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(theme.rowBg)
          .border(0.6.dp, theme.rowBorder, RoundedCornerShape(18.dp)),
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
        Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = theme.textSecondary, modifier = Modifier.size(40.dp))
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(
        text = playlist.title,
        color = theme.textPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = playlist.subtitle.ifBlank { "Playlist" },
        color = theme.textMuted,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ArtistCardTile(artist: ArtistCard, onClick: () -> Unit) {
  val theme = LocalVetroTheme.current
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
          .background(theme.rowBg)
          .border(1.dp, theme.rowBorder, CircleShape),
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
        Icon(Icons.Rounded.Person, null, tint = theme.textSecondary, modifier = Modifier.size(40.dp))
      }
    }
    Text(
      text = artist.name,
      color = theme.textPrimary,
      fontSize = 13.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (artist.subtitle.isNotBlank()) {
      Text(
        text = artist.subtitle,
        color = theme.textSecondary,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun LoadingGlassState(message: String = "Loading...", modifier: Modifier = Modifier) {
  val theme = LocalVetroTheme.current
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    LiquidGlassContainer(shape = RoundedCornerShape(22.dp)) {
      Column(
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        CircularProgressIndicator(color = theme.palette.secondary, strokeWidth = 2.5.dp)
        Text(text = message, color = theme.textPrimary, fontSize = 14.sp)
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
  val theme = LocalVetroTheme.current
  Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    LiquidGlassContainer(shape = RoundedCornerShape(24.dp)) {
      Column(
        modifier = Modifier.padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Could not load page",
          color = theme.textPrimary,
          fontSize = 16.sp,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = message,
          color = Color(0xFFF43F5E),
          fontSize = 13.sp,
        )
        Spacer(modifier = Modifier.height(2.dp))
        GlassPillChip(label = "Retry", selected = true, onClick = onRetry)
      }
    }
  }
}
