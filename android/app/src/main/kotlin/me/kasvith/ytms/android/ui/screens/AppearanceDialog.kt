package me.kasvith.ytms.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.kasvith.ytms.android.ui.components.GlassPillChip
import me.kasvith.ytms.android.ui.components.LiquidGlassBackdrop
import me.kasvith.ytms.android.ui.components.LiquidGlassContainer
import me.kasvith.ytms.android.ui.theme.AppCustomSettings
import me.kasvith.ytms.android.ui.theme.GlassMode
import me.kasvith.ytms.android.ui.theme.LocalVetroTheme
import me.kasvith.ytms.android.ui.theme.LyricsSourcePref
import me.kasvith.ytms.android.ui.theme.LyricsTextSize
import me.kasvith.ytms.android.ui.theme.PlayerBarStyle
import me.kasvith.ytms.android.ui.theme.THEME_PRESETS
import me.kasvith.ytms.android.ui.theme.ThemeMode
import me.kasvith.ytms.android.ui.theme.ThemePreset
import me.kasvith.ytms.android.ui.theme.generateLightThemeStopsFromColor

private enum class CustomColorTarget(val label: String) {
  AutoLight("Auto Light"),
  Primary("Primary"),
  Secondary("Secondary"),
  Backdrop("Backdrop"),
}

private val CUSTOM_ACCENT_SWATCHES =
  listOf(
    0xFFFF3B30L,
    0xFFF43F5EL,
    0xFF38BDF8L,
    0xFF3B82F6L,
    0xFF14B8A6L,
    0xFFA855F7L,
    0xFF10B981L,
    0xFFF59E0BL,
    0xFFEC4899L,
  )

private val CUSTOM_BASE_DARK_SWATCHES =
  listOf(
    0xFF0D2244L,
    0xFF071638L,
    0xFF12213DL,
    0xFF1E133BL,
    0xFF361121L,
    0xFF0B2C33L,
    0xFF1A202CL,
  )

private val CUSTOM_BASE_LIGHT_SWATCHES =
  listOf(
    0xFFDBE4F0L,
    0xFFBFDBFEL,
    0xFFFBCFE8L,
    0xFFDDD6FEL,
    0xFFD1FAE5L,
  )

@Composable
fun AppearanceSettingsDialog(
  settings: AppCustomSettings,
  onUpdate: (AppCustomSettings) -> Unit,
  onDismiss: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  var colorTarget by remember { mutableStateOf(CustomColorTarget.AutoLight) }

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
              Icon(Icons.Rounded.Palette, contentDescription = null, tint = theme.palette.primary)
              Text(
                text = "Appearance & Settings",
                color = theme.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
              )
            }
            IconButton(onClick = onDismiss) {
              Icon(Icons.Rounded.Close, contentDescription = "Close", tint = theme.textPrimary)
            }
          }
        }

        // Dynamic Album Art + Theme Mode section
        item {
          LiquidGlassContainer(shape = RoundedCornerShape(24.dp), highlighted = true) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  modifier = Modifier.weight(1f),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = theme.palette.secondary)
                  Column {
                    Text(
                      text = "Match Song Album Art",
                      color = theme.textPrimary,
                      fontSize = 15.sp,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = "Shift backdrop & glass tint with currently playing cover",
                      color = theme.textSecondary,
                      fontSize = 12.sp,
                    )
                  }
                }
                Switch(
                  checked = settings.followAlbumArt || settings.presetId == "album-art",
                  onCheckedChange = { checked ->
                    onUpdate(
                      settings.copy(
                        followAlbumArt = checked,
                        presetId = if (!checked && settings.presetId == "album-art") "vetrowave-classic" else settings.presetId,
                      )
                    )
                  },
                  colors =
                    SwitchDefaults.colors(
                      checkedThumbColor = Color.White,
                      checkedTrackColor = theme.palette.primary,
                    ),
                )
              }

              Text(
                text = "Aura Gradient Themes",
                color = theme.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
              )

              val auraPresets = THEME_PRESETS.filter { it.isAura }
              val darkPresets = THEME_PRESETS.filter { !it.isAura && it.palette.mode == ThemeMode.Dark }
              val lightPresets = THEME_PRESETS.filter { !it.isAura && it.palette.mode == ThemeMode.Light }

              LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
              ) {
                items(auraPresets) { preset ->
                  PresetSwatchCard(
                    preset = preset,
                    selected = settings.presetId == preset.id && !settings.followAlbumArt,
                    onClick = {
                      onUpdate(settings.copy(presetId = preset.id, followAlbumArt = false))
                    },
                  )
                }
              }

              Text(text = "Classic Dark", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
              ) {
                items(darkPresets) { preset ->
                  PresetSwatchCard(
                    preset = preset,
                    selected = settings.presetId == preset.id && !settings.followAlbumArt,
                    onClick = {
                      onUpdate(
                        settings.copy(
                          presetId = preset.id,
                          followAlbumArt = preset.id == "album-art",
                        )
                      )
                    },
                  )
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(text = "Light", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                  text = "Pick Custom Light Color ›",
                  color = theme.palette.primary,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.SemiBold,
                  modifier =
                    Modifier
                      .clip(CircleShape)
                      .clickable {
                        colorTarget = CustomColorTarget.AutoLight
                        onUpdate(settings.copy(presetId = "custom", followAlbumArt = false, customModeIsDark = false))
                      }
                      .padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
              LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
              ) {
                items(lightPresets) { preset ->
                  PresetSwatchCard(
                    preset = preset,
                    selected = settings.presetId == preset.id && !settings.followAlbumArt,
                    onClick = {
                      onUpdate(settings.copy(presetId = preset.id, followAlbumArt = false))
                    },
                  )
                }
              }

              // Custom palette option + full-spectrum interactive color picker
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                GlassPillChip(
                  label = "Custom Color Palette",
                  selected = settings.presetId == "custom" && !settings.followAlbumArt,
                  onClick = { onUpdate(settings.copy(presetId = "custom", followAlbumArt = false)) },
                )
                if (settings.presetId == "custom") {
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPillChip(
                      label = "Dark",
                      selected = settings.customModeIsDark,
                      onClick = {
                        if (colorTarget == CustomColorTarget.AutoLight) colorTarget = CustomColorTarget.Primary
                        onUpdate(settings.copy(customModeIsDark = true, customDeepArgb = 0xFF0D2244L))
                      },
                    )
                    GlassPillChip(
                      label = "Light",
                      selected = !settings.customModeIsDark,
                      onClick = {
                        colorTarget = CustomColorTarget.AutoLight
                        val (p, s, d) = generateLightThemeStopsFromColor(settings.customPrimaryArgb)
                        onUpdate(
                          settings.copy(
                            customModeIsDark = false,
                            customPrimaryArgb = p,
                            customSecondaryArgb = s,
                            customDeepArgb = d,
                          )
                        )
                      },
                    )
                  }
                }
              }

              if (settings.presetId == "custom") {
                val activeArgb =
                  when (colorTarget) {
                    CustomColorTarget.AutoLight, CustomColorTarget.Primary -> settings.customPrimaryArgb
                    CustomColorTarget.Secondary -> settings.customSecondaryArgb
                    CustomColorTarget.Backdrop -> settings.customDeepArgb
                  }

                FullSpectrumColorPicker(
                  selectedArgb = activeArgb,
                  target = colorTarget,
                  isDarkCustom = settings.customModeIsDark,
                  onSelectTarget = { newTarget ->
                    colorTarget = newTarget
                    if (newTarget == CustomColorTarget.AutoLight && settings.customModeIsDark) {
                      onUpdate(settings.copy(customModeIsDark = false))
                    }
                  },
                  onColorPicked = { argb ->
                    when (colorTarget) {
                      CustomColorTarget.AutoLight -> {
                        val (p, s, d) = generateLightThemeStopsFromColor(argb)
                        onUpdate(
                          settings.copy(
                            presetId = "custom",
                            followAlbumArt = false,
                            customModeIsDark = false,
                            customPrimaryArgb = p,
                            customSecondaryArgb = s,
                            customDeepArgb = d,
                          )
                        )
                      }
                      CustomColorTarget.Primary -> onUpdate(settings.copy(customPrimaryArgb = argb))
                      CustomColorTarget.Secondary -> onUpdate(settings.copy(customSecondaryArgb = argb))
                      CustomColorTarget.Backdrop -> onUpdate(settings.copy(customDeepArgb = argb))
                    }
                  },
                )

                ColorSwatchRow(
                  label = "Quick Primary Swatches",
                  swatches = CUSTOM_ACCENT_SWATCHES,
                  selectedArgb = settings.customPrimaryArgb,
                  onSelect = { argb ->
                    if (!settings.customModeIsDark && colorTarget == CustomColorTarget.AutoLight) {
                      val (p, s, d) = generateLightThemeStopsFromColor(argb)
                      onUpdate(settings.copy(customPrimaryArgb = p, customSecondaryArgb = s, customDeepArgb = d))
                    } else {
                      onUpdate(settings.copy(customPrimaryArgb = argb))
                    }
                  },
                )
                ColorSwatchRow(
                  label = if (settings.customModeIsDark) "Quick Dark Backdrops" else "Quick Light Backdrops",
                  swatches = if (settings.customModeIsDark) CUSTOM_BASE_DARK_SWATCHES else CUSTOM_BASE_LIGHT_SWATCHES,
                  selectedArgb = settings.customDeepArgb,
                  onSelect = { onUpdate(settings.copy(customDeepArgb = it)) },
                )
              }
            }
          }
        }

        // Liquid Glass surface controls (Frosted / Clear / Solid + Clarity + Opacity)
        item {
          LiquidGlassContainer(shape = RoundedCornerShape(24.dp)) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = "Liquid Glass Material",
                color = theme.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
              )

              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassMode.entries.forEach { mode ->
                  GlassPillChip(
                    label = mode.label,
                    selected = settings.resolvedGlassMode() == mode,
                    onClick = { onUpdate(settings.copy(glassMode = mode.name.lowercase())) },
                    modifier = Modifier.weight(1f),
                  )
                }
              }

              Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text("Glass Opacity", color = theme.textSecondary, fontSize = 13.sp)
                  Text("${settings.glassOpacity}%", color = theme.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                  value = settings.glassOpacity.toFloat(),
                  onValueChange = { onUpdate(settings.copy(glassOpacity = it.toInt())) },
                  valueRange = 0f..100f,
                  enabled = settings.resolvedGlassMode() != GlassMode.Off,
                  colors = SliderDefaults.colors(thumbColor = theme.palette.primary, activeTrackColor = theme.palette.primary),
                )
              }

              Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text("Glass Specular Clarity", color = theme.textSecondary, fontSize = 13.sp)
                  Text("${settings.glassClarity}%", color = theme.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                  value = settings.glassClarity.toFloat(),
                  onValueChange = { onUpdate(settings.copy(glassClarity = it.toInt())) },
                  valueRange = 0f..100f,
                  enabled = settings.resolvedGlassMode() != GlassMode.Off,
                  colors = SliderDefaults.colors(thumbColor = theme.palette.secondary, activeTrackColor = theme.palette.secondary),
                )
              }

              Text(text = "Mini Player Bar Style", color = theme.textSecondary, fontSize = 13.sp)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayerBarStyle.entries.forEach { barStyle ->
                  GlassPillChip(
                    label = barStyle.label,
                    selected = settings.resolvedPlayerBarStyle() == barStyle,
                    onClick = { onUpdate(settings.copy(playerBarStyle = barStyle.name.lowercase())) },
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }
          }
        }

        // Playback & Lyrics settings
        item {
          LiquidGlassContainer(shape = RoundedCornerShape(24.dp)) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = "Playback & Synced Lyrics",
                color = theme.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Autoplay Radio", color = theme.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                  Text("Queue similar songs automatically when song ends", color = theme.textSecondary, fontSize = 12.sp)
                }
                Switch(
                  checked = settings.autoplay,
                  onCheckedChange = { onUpdate(settings.copy(autoplay = it)) },
                  colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = theme.palette.primary),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Prefer Opus Stream", color = theme.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                  Text("Use Opus where available, else AAC/HLS", color = theme.textSecondary, fontSize = 12.sp)
                }
                Switch(
                  checked = settings.preferOpus,
                  onCheckedChange = { onUpdate(settings.copy(preferOpus = it)) },
                  colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = theme.palette.primary),
                )
              }

              Text(text = "Lyrics Source", color = theme.textSecondary, fontSize = 13.sp)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LyricsSourcePref.entries.forEach { src ->
                  GlassPillChip(
                    label = src.label,
                    selected = settings.resolvedLyricsSource() == src,
                    onClick = { onUpdate(settings.copy(lyricsSource = src.coreValue)) },
                    modifier = Modifier.weight(1f),
                  )
                }
              }

              Text(text = "Lyrics Text Size", color = theme.textSecondary, fontSize = 13.sp)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LyricsTextSize.entries.forEach { sz ->
                  GlassPillChip(
                    label = sz.label,
                    selected = settings.resolvedLyricsTextSize() == sz,
                    onClick = { onUpdate(settings.copy(lyricsTextSize = sz.name.lowercase())) },
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }
          }
        }

        item {
          Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GlassPillChip(
              label = "Reset to Defaults",
              selected = false,
              onClick = { onUpdate(AppCustomSettings()) },
            )
          }
          Spacer(modifier = Modifier.height(24.dp))
        }
      }
    }
  }
}

@Composable
private fun PresetSwatchCard(
  preset: ThemePreset,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val theme = LocalVetroTheme.current
  val shape = RoundedCornerShape(16.dp)
  val borderColor = if (selected) theme.palette.primary else theme.rowBorder
  val swatchBrush =
    Brush.linearGradient(
      colors = listOf(preset.palette.deep, preset.palette.secondary, preset.palette.tertiary, preset.palette.primary)
    )

  Column(
    modifier =
      Modifier
        .width(122.dp)
        .clip(shape)
        .background(theme.rowBg)
        .border(if (selected) 1.5.dp else 0.75.dp, borderColor, shape)
        .clickable(onClick = onClick)
        .padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(34.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(swatchBrush)
    )
    Text(
      text = preset.name,
      color = theme.textPrimary,
      fontSize = 12.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun FullSpectrumColorPicker(
  selectedArgb: Long,
  target: CustomColorTarget,
  isDarkCustom: Boolean,
  onSelectTarget: (CustomColorTarget) -> Unit,
  onColorPicked: (Long) -> Unit,
) {
  val theme = LocalVetroTheme.current
  val initialHsv = remember(selectedArgb) {
    FloatArray(3).also {
      android.graphics.Color.colorToHSV(selectedArgb.toInt(), it)
    }
  }
  var hue by remember { mutableFloatStateOf(initialHsv[0]) }
  var sat by remember { mutableFloatStateOf(initialHsv[1].coerceAtLeast(0.08f)) }
  var value by remember { mutableFloatStateOf(initialHsv[2].coerceAtLeast(0.18f)) }

  LaunchedEffect(selectedArgb, target) {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(selectedArgb.toInt(), hsv)
    if (hsv[1] > 0.02f) hue = hsv[0]
    sat = hsv[1]
    value = hsv[2]
  }

  val emitPicked: (Float, Float, Float) -> Unit = { h, s, v ->
    val argbInt = android.graphics.Color.HSVToColor(floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))
    onColorPicked(argbInt.toLong() and 0xFFFFFFFFL)
  }

  val previewArgbInt = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
  val hexLabel = String.format("#%06X", previewArgbInt and 0xFFFFFF)

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .background(theme.rowBg)
        .border(0.75.dp, theme.rowBorder, RoundedCornerShape(18.dp))
        .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (isDarkCustom) "Full Spectrum Color Palette" else "Light Theme Color Palette",
        color = theme.textPrimary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(18.dp)
              .clip(CircleShape)
              .background(Color(previewArgbInt))
              .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
        )
        Text(
          text = hexLabel,
          color = theme.textSecondary,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }

    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      val targets =
        if (isDarkCustom) listOf(CustomColorTarget.Primary, CustomColorTarget.Secondary, CustomColorTarget.Backdrop)
        else CustomColorTarget.entries
      items(targets) { itemTarget ->
        GlassPillChip(
          label = itemTarget.label,
          selected = target == itemTarget,
          onClick = { onSelectTarget(itemTarget) },
        )
      }
    }

    val pureHueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    // 2D Saturation (X) x Brightness (Y) Canvas
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(138.dp)
          .clip(RoundedCornerShape(14.dp))
          .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
          .pointerInput(hue) {
            detectTapGestures { offset ->
              val newS = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
              val newV = (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f)
              sat = newS
              value = newV
              emitPicked(hue, newS, newV)
            }
          }
          .pointerInput(hue) {
            detectDragGestures { change, _ ->
              change.consume()
              val newS = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
              val newV = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
              sat = newS
              value = newV
              emitPicked(hue, newS, newV)
            }
          }
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
          brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor))
        )
        drawRect(
          brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black))
        )
        val cx = sat * size.width
        val cy = (1f - value) * size.height
        drawCircle(
          color = Color.White,
          radius = 9.dp.toPx(),
          center = Offset(cx, cy),
          style = Stroke(width = 2.5.dp.toPx()),
        )
        drawCircle(
          color = Color.Black.copy(alpha = 0.55f),
          radius = 11.dp.toPx(),
          center = Offset(cx, cy),
          style = Stroke(width = 1.dp.toPx()),
        )
      }
    }

    // Full 360-degree Hue Spectrum Bar
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(24.dp)
          .clip(CircleShape)
          .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
          .pointerInput(sat, value) {
            detectTapGestures { offset ->
              val newH = ((offset.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f
              hue = newH
              emitPicked(newH, sat, value)
            }
          }
          .pointerInput(sat, value) {
            detectDragGestures { change, _ ->
              change.consume()
              val newH = ((change.position.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f
              hue = newH
              emitPicked(newH, sat, value)
            }
          }
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
          brush =
            Brush.horizontalGradient(
              colors =
                listOf(
                  Color(0xFFFF0000),
                  Color(0xFFFFFF00),
                  Color(0xFF00FF00),
                  Color(0xFF00FFFF),
                  Color(0xFF0000FF),
                  Color(0xFFFF00FF),
                  Color(0xFFFF0000),
                )
            )
        )
        val thumbX = (hue / 360f).coerceIn(0f, 1f) * size.width
        drawCircle(
          color = Color.White,
          radius = 9.dp.toPx(),
          center = Offset(thumbX.coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), size.height * 0.5f),
          style = Stroke(width = 2.5.dp.toPx()),
        )
      }
    }
  }
}

@Composable
private fun ColorSwatchRow(
  label: String,
  swatches: List<Long>,
  selectedArgb: Long,
  onSelect: (Long) -> Unit,
) {
  val theme = LocalVetroTheme.current
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(text = label, color = theme.textSecondary, fontSize = 12.sp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(swatches) { argb ->
        val isSel = argb == selectedArgb
        Box(
          modifier =
            Modifier
              .size(30.dp)
              .clip(CircleShape)
              .background(Color(argb.toInt()))
              .border(if (isSel) 2.5.dp else 1.dp, if (isSel) Color.White else Color(0x44FFFFFF), CircleShape)
              .clickable { onSelect(argb) }
        )
      }
    }
  }
}
