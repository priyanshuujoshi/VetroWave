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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

              Text(text = "Light", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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

              // Custom palette option
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                GlassPillChip(
                  label = "Custom Colors",
                  selected = settings.presetId == "custom" && !settings.followAlbumArt,
                  onClick = { onUpdate(settings.copy(presetId = "custom", followAlbumArt = false)) },
                )
                if (settings.presetId == "custom") {
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPillChip(
                      label = "Dark",
                      selected = settings.customModeIsDark,
                      onClick = { onUpdate(settings.copy(customModeIsDark = true, customDeepArgb = 0xFF0D2244L)) },
                    )
                    GlassPillChip(
                      label = "Light",
                      selected = !settings.customModeIsDark,
                      onClick = { onUpdate(settings.copy(customModeIsDark = false, customDeepArgb = 0xFFDBE4F0L)) },
                    )
                  }
                }
              }

              if (settings.presetId == "custom") {
                ColorSwatchRow(
                  label = "Primary",
                  swatches = CUSTOM_ACCENT_SWATCHES,
                  selectedArgb = settings.customPrimaryArgb,
                  onSelect = { onUpdate(settings.copy(customPrimaryArgb = it)) },
                )
                ColorSwatchRow(
                  label = "Secondary",
                  swatches = CUSTOM_ACCENT_SWATCHES,
                  selectedArgb = settings.customSecondaryArgb,
                  onSelect = { onUpdate(settings.copy(customSecondaryArgb = it)) },
                )
                ColorSwatchRow(
                  label = "Backdrop",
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
