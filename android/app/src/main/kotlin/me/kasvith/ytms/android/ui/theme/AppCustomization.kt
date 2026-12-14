package me.kasvith.ytms.android.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class ThemeMode { Dark, Light }

enum class GlassMode(val label: String) {
  Frosted("Frosted"),
  Clear("Clear"),
  Off("Solid"),
}

enum class LyricsSourcePref(val label: String, val coreValue: String) {
  Auto("Auto", "auto"),
  LrcLib("LRCLib", "lrclib"),
  YouTubeMusic("YouTube Music", "ytm"),
}

enum class LyricsTextSize(val label: String, val fontSp: Int, val lineHeightSp: Int) {
  Small("Small", 18, 25),
  Medium("Medium", 22, 30),
  Large("Large", 27, 36),
}

enum class PlayerBarStyle(val label: String) {
  Floating("Floating Pill"),
  Compact("Compact Strip"),
}

data class ThemePalette(
  val primary: Color,
  val secondary: Color,
  val deep: Color,
  val mode: ThemeMode,
)

data class ThemePreset(
  val id: String,
  val name: String,
  val description: String,
  val palette: ThemePalette,
)

val THEME_PRESETS: List<ThemePreset> =
  listOf(
    ThemePreset(
      id = "vetrowave-classic",
      name = "VetroWave Classic",
      description = "Soft sky glow fading through deep navy to obsidian black",
      palette = ThemePalette(Color(0xFFFF3B30), Color(0xFF38BDF8), Color(0xFF0D2244), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "cobalt-sky",
      name = "Cobalt Sky",
      description = "Light sky blue blending into deep sapphire & charcoal",
      palette = ThemePalette(Color(0xFF3B82F6), Color(0xFF60A5FA), Color(0xFF0B2454), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "deep-midnight",
      name = "Deep Navy",
      description = "Ice azure fading smoothly into midnight navy & black",
      palette = ThemePalette(Color(0xFF2563EB), Color(0xFF93C5FD), Color(0xFF071638), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "ocean-sapphire",
      name = "Ocean Slate",
      description = "Cool arctic blue through stormy slate into obsidian",
      palette = ThemePalette(Color(0xFF0EA5E9), Color(0xFF7DD3FC), Color(0xFF0E293D), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "golden-gate",
      name = "Golden Gate",
      description = "Coral horizon blending through bay indigo & charcoal",
      palette = ThemePalette(Color(0xFFFF453A), Color(0xFF38BDF8), Color(0xFF12213D), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "pacific-teal",
      name = "Pacific Teal",
      description = "Seafoam cyan fading through deep pine & black",
      palette = ThemePalette(Color(0xFF14B8A6), Color(0xFF5EEAD4), Color(0xFF0B2C33), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "violet-dusk",
      name = "Violet Dusk",
      description = "Orchid twilight melting into deep plum & charcoal",
      palette = ThemePalette(Color(0xFFA855F7), Color(0xFFC4B5FD), Color(0xFF1E133B), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "crimson-velvet",
      name = "Crimson Velvet",
      description = "Ruby glow through deep wine & studio black",
      palette = ThemePalette(Color(0xFFF43F5E), Color(0xFFFDA4AF), Color(0xFF361121), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "emerald-night",
      name = "Emerald Night",
      description = "Soft mint blending into forest slate & pure black",
      palette = ThemePalette(Color(0xFF10B981), Color(0xFF6EE7B7), Color(0xFF0B2B22), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "obsidian",
      name = "Obsidian Studio",
      description = "Mist silver through gunmetal slate to pure black",
      palette = ThemePalette(Color(0xFFFF3B30), Color(0xFF94A3B8), Color(0xFF1A202C), ThemeMode.Dark),
    ),
    ThemePreset(
      id = "sakura-rose",
      name = "Sakura Pink",
      description = "Light rose-blossom petal blending cleanly to pearl",
      palette = ThemePalette(Color(0xFFDB2777), Color(0xFFF472B6), Color(0xFFFBCFE8), ThemeMode.Light),
    ),
    ThemePreset(
      id = "frost-white",
      name = "Pure Frost",
      description = "Clean glacier mist & cool silver frost glass",
      palette = ThemePalette(Color(0xFFFF3B30), Color(0xFF94A3B8), Color(0xFFDBE4F0), ThemeMode.Light),
    ),
    ThemePreset(
      id = "sky-porcelain",
      name = "Sky White",
      description = "Airy morning cerulean fading into soft cloud",
      palette = ThemePalette(Color(0xFF2563EB), Color(0xFF60A5FA), Color(0xFFBFDBFE), ThemeMode.Light),
    ),
    ThemePreset(
      id = "lavender-mist",
      name = "Lavender Mist",
      description = "Pastel lilac & soft iris melting into pearl",
      palette = ThemePalette(Color(0xFF7C3AED), Color(0xFFC084FC), Color(0xFFDDD6FE), ThemeMode.Light),
    ),
    ThemePreset(
      id = "album-art",
      name = "Album Art",
      description = "Living colors blended smoothly from current song",
      palette = ThemePalette(Color(0xFFFF3B30), Color(0xFF38BDF8), Color(0xFF0D2244), ThemeMode.Dark),
    ),
  )

@Serializable
data class AppCustomSettings(
  val presetId: String = "vetrowave-classic",
  val followAlbumArt: Boolean = false,
  val customPrimaryArgb: Long = 0xFFFF3B30,
  val customSecondaryArgb: Long = 0xFF38BDF8,
  val customDeepArgb: Long = 0xFF0D2244,
  val customModeIsDark: Boolean = true,
  val glassMode: String = "frosted",
  val glassClarity: Int = 88, // 0..100
  val glassOpacity: Int = 28, // 0..100
  val playerBarStyle: String = "floating",
  val lyricsSource: String = "auto",
  val lyricsTextSize: String = "medium",
  val autoplay: Boolean = true,
  val preferOpus: Boolean = true,
) {
  fun resolvedGlassMode(): GlassMode =
    when (glassMode.lowercase()) {
      "clear" -> GlassMode.Clear
      "off" -> GlassMode.Off
      else -> GlassMode.Frosted
    }

  fun resolvedPlayerBarStyle(): PlayerBarStyle =
    if (playerBarStyle.lowercase() == "compact") PlayerBarStyle.Compact else PlayerBarStyle.Floating

  fun resolvedLyricsSource(): LyricsSourcePref =
    when (lyricsSource.lowercase()) {
      "lrclib" -> LyricsSourcePref.LrcLib
      "ytm" -> LyricsSourcePref.YouTubeMusic
      else -> LyricsSourcePref.Auto
    }

  fun resolvedLyricsTextSize(): LyricsTextSize =
    when (lyricsTextSize.lowercase()) {
      "small" -> LyricsTextSize.Small
      "large" -> LyricsTextSize.Large
      else -> LyricsTextSize.Medium
    }

  fun basePalette(albumPalette: ThemePalette?): ThemePalette {
    if ((followAlbumArt || presetId == "album-art") && albumPalette != null) {
      return albumPalette
    }
    if (presetId == "custom") {
      return ThemePalette(
        primary = Color(customPrimaryArgb.toInt()),
        secondary = Color(customSecondaryArgb.toInt()),
        deep = Color(customDeepArgb.toInt()),
        mode = if (customModeIsDark) ThemeMode.Dark else ThemeMode.Light,
      )
    }
    return THEME_PRESETS.firstOrNull { it.id == presetId }?.palette ?: THEME_PRESETS.first().palette
  }
}

data class ResolvedThemeVisuals(
  val settings: AppCustomSettings,
  val palette: ThemePalette,
  val isDark: Boolean,
  val glassMode: GlassMode,
  val glassFillTopAlpha: Float,
  val glassFillBottomAlpha: Float,
  val glassBorderAlpha: Float,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val surfaceTint: Color,
  val dockBaseColor: Color,
  val rowBg: Color,
  val rowBorder: Color,
  val backdropStops: List<Color>,
) {
  companion object {
    fun build(settings: AppCustomSettings, albumPalette: ThemePalette?): ResolvedThemeVisuals {
      val palette = settings.basePalette(albumPalette)
      val isDark = palette.mode == ThemeMode.Dark
      val mode = settings.resolvedGlassMode()
      val opacity = (settings.glassOpacity.coerceIn(0, 100)) / 100f
      val clarity = (settings.glassClarity.coerceIn(0, 100)) / 100f

      val fillTop: Float
      val fillBottom: Float
      val borderAlpha: Float
      when (mode) {
        GlassMode.Off -> {
          fillTop = 0.96f
          fillBottom = 0.94f
          borderAlpha = if (isDark) 0.16f else 0.14f
        }
        GlassMode.Clear -> {
          fillTop = (0.10f + opacity * 0.22f).coerceIn(0.08f, 0.34f)
          fillBottom = (0.05f + opacity * 0.12f).coerceIn(0.04f, 0.22f)
          borderAlpha = (0.28f + clarity * 0.34f).coerceIn(0.24f, 0.65f)
        }
        GlassMode.Frosted -> {
          fillTop = (0.14f + opacity * 0.42f).coerceIn(0.14f, 0.62f)
          fillBottom = (0.09f + opacity * 0.28f).coerceIn(0.08f, 0.44f)
          borderAlpha = (0.22f + clarity * 0.30f).coerceIn(0.20f, 0.55f)
        }
      }

      val surfaceTint =
        if (mode == GlassMode.Off) {
          if (isDark) Color(0xFF131926) else Color(0xFFFFFFFF)
        } else {
          Color.White
        }

      val dockAlpha =
        when (mode) {
          GlassMode.Off -> 0.98f
          GlassMode.Clear -> (0.76f + opacity * 0.16f).coerceIn(0.74f, 0.92f)
          GlassMode.Frosted -> (0.84f + opacity * 0.12f).coerceIn(0.82f, 0.96f)
        }
      val dockBaseColor =
        if (isDark) {
          blendColor(Color(0xFF070B16), palette.deep, 0.35f).copy(alpha = dockAlpha)
        } else {
          blendColor(Color(0xFFF8FAFC), palette.deep, 0.22f).copy(alpha = dockAlpha)
        }

      val textPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
      val textSecondary = if (isDark) Color(0xD9E2E8F0) else Color(0xD9334155)
      val textMuted = if (isDark) Color(0x9E94A3B8) else Color(0xA664748B)

      val rowBg =
        when {
          mode == GlassMode.Off && isDark -> Color(0xFF171E2E)
          mode == GlassMode.Off && !isDark -> Color(0xFFF8FAFC)
          isDark -> Color(0xFF0C1426).copy(alpha = (0.48f + opacity * 0.28f).coerceIn(0.45f, 0.78f))
          else -> Color.White.copy(alpha = (0.58f + opacity * 0.28f).coerceIn(0.55f, 0.88f))
        }

      val rowBorder =
        if (isDark) Color.White.copy(alpha = borderAlpha * 0.42f)
        else Color(0xFF94A3B8).copy(alpha = 0.28f)

      val stops =
        if (isDark) {
          listOf(
            palette.deep,
            blendColor(palette.deep, Color(0xFF040711), 0.55f),
            Color(0xFF03050C),
            Color(0xFF010205),
          )
        } else {
          listOf(
            palette.deep,
            blendColor(palette.deep, Color(0xFFF8FAFC), 0.52f),
            Color(0xFFF1F5F9),
            Color(0xFFF8FAFC),
          )
        }

      return ResolvedThemeVisuals(
        settings = settings,
        palette = palette,
        isDark = isDark,
        glassMode = mode,
        glassFillTopAlpha = fillTop,
        glassFillBottomAlpha = fillBottom,
        glassBorderAlpha = borderAlpha,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        surfaceTint = surfaceTint,
        dockBaseColor = dockBaseColor,
        rowBg = rowBg,
        rowBorder = rowBorder,
        backdropStops = stops,
      )
    }
  }
}

val LocalVetroTheme =
  compositionLocalOf {
    ResolvedThemeVisuals.build(AppCustomSettings(), null)
  }

object AppSettingsStore {
  private const val PREFS_NAME = "vetrowave_appearance_v1"
  private const val KEY_JSON = "settings_json"
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  fun load(context: Context): AppCustomSettings {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(KEY_JSON, null) ?: return AppCustomSettings()
    return runCatching { json.decodeFromString(AppCustomSettings.serializer(), raw) }
      .getOrDefault(AppCustomSettings())
  }

  fun save(context: Context, settings: AppCustomSettings) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
      .putString(KEY_JSON, json.encodeToString(AppCustomSettings.serializer(), settings))
      .apply()
  }
}

fun blendColor(a: Color, b: Color, ratio: Float): Color {
  val t = ratio.coerceIn(0f, 1f)
  return Color(
    red = a.red * (1f - t) + b.red * t,
    green = a.green * (1f - t) + b.green * t,
    blue = a.blue * (1f - t) + b.blue * t,
    alpha = a.alpha * (1f - t) + b.alpha * t,
  )
}

/**
 * Extracts vibrant primary, secondary, and deep base colors directly from album art
 * matching the PC `extractPaletteFromDataUrl` living-artwork palette logic.
 */
suspend fun extractPaletteFromArtworkUrl(context: Context, artworkUrl: String): ThemePalette? =
  withContext(Dispatchers.Default) {
    if (artworkUrl.isBlank()) return@withContext null
    val loader = ImageLoader(context.applicationContext)
    val request =
      ImageRequest.Builder(context.applicationContext)
        .data(artworkUrl)
        .size(64, 64)
        .allowHardware(false)
        .build()
    val result = loader.execute(request) as? SuccessResult ?: return@withContext null
    val bitmap: Bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null

    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var count = 0L
    var bestSat = -1f
    var vibrantArgb = 0xFF38BDF8.toInt()
    val hsl = FloatArray(3)

    val stepX = max(1, bitmap.width / 24)
    val stepY = max(1, bitmap.height / 24)
    for (y in 0 until bitmap.height step stepY) {
      for (x in 0 until bitmap.width step stepX) {
        val px = bitmap.getPixel(x, y)
        val a = (px ushr 24) and 0xFF
        if (a < 180) continue
        val r = (px ushr 16) and 0xFF
        val g = (px ushr 8) and 0xFF
        val b = px and 0xFF
        sumR += r
        sumG += g
        sumB += b
        count++
        ColorUtils.RGBToHSL(r, g, b, hsl)
        val sat = hsl[1]
        val lum = hsl[2]
        val score = sat * (1f - kotlin.math.abs(lum - 0.5f) * 1.15f)
        if (score > bestSat && lum in 0.16f..0.84f) {
          bestSat = score
          vibrantArgb = px
        }
      }
    }
    if (count == 0L) return@withContext null

    val avgR = (sumR / count).toInt()
    val avgG = (sumG / count).toInt()
    val avgB = (sumB / count).toInt()

    ColorUtils.RGBToHSL((vibrantArgb ushr 16) and 0xFF, (vibrantArgb ushr 8) and 0xFF, vibrantArgb and 0xFF, hsl)
    val primaryHsl = floatArrayOf(hsl[0], max(0.68f, hsl[1]), 0.56f)
    val secondaryHsl = floatArrayOf((hsl[0] + 38f) % 360f, max(0.58f, hsl[1]), 0.64f)

    ColorUtils.RGBToHSL(avgR, avgG, avgB, hsl)
    val deepHsl = floatArrayOf(hsl[0], min(0.65f, max(0.32f, hsl[1])), 0.15f)

    ThemePalette(
      primary = Color(ColorUtils.HSLToColor(primaryHsl)),
      secondary = Color(ColorUtils.HSLToColor(secondaryHsl)),
      deep = Color(ColorUtils.HSLToColor(deepHsl)),
      mode = ThemeMode.Dark,
    )
  }
