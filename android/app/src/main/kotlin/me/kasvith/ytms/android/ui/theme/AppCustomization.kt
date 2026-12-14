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
  val tertiary: Color = secondary,
)

data class ThemePreset(
  val id: String,
  val name: String,
  val description: String,
  val palette: ThemePalette,
  val isAura: Boolean = false,
)

val THEME_PRESETS: List<ThemePreset> =
  listOf(
    // Curated Aura Gradient combinations from user palette
    ThemePreset(
      id = "aurora-ember",
      name = "Ember Spectrum",
      description = "Obsidian black pierced by ember orange, cobalt indigo & crimson horizon",
      palette =
        ThemePalette(
          primary = Color(0xFFF97316),
          secondary = Color(0xFF4F46E5),
          deep = Color(0xFF060405),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFF528B6F),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "arctic-horizon",
      name = "Arctic Horizon",
      description = "Midnight black melting into royal sapphire & seafoam aurora mint",
      palette =
        ThemePalette(
          primary = Color(0xFF0EA5E9),
          secondary = Color(0xFF5EEAD4),
          deep = Color(0xFF040914),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFF1D4ED8),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "cobalt-cloud",
      name = "Cobalt Cloud",
      description = "Electric royal blue swirling across bright icy morning mist",
      palette =
        ThemePalette(
          primary = Color(0xFF0044E5),
          secondary = Color(0xFF60A5FA),
          deep = Color(0xFFDBEAFE),
          mode = ThemeMode.Light,
          tertiary = Color(0xFF2563EB),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "neon-prism",
      name = "Neon Prism",
      description = "Chartreuse lime & electric purple glowing out of dark twilight",
      palette =
        ThemePalette(
          primary = Color(0xFF8B5CF6),
          secondary = Color(0xFF84CC16),
          deep = Color(0xFF0D0E18),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFF6D28D9),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "prismatic-mist",
      name = "Prismatic Mist",
      description = "Muted sage-teal, rust amber & twilight cobalt blend",
      palette =
        ThemePalette(
          primary = Color(0xFFEA580C),
          secondary = Color(0xFF64B596),
          deep = Color(0xFF0B0E17),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFF2563EB),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "indigo-sunset",
      name = "Indigo Sunset",
      description = "Deep cobalt blue through orchid violet into warm peach amber",
      palette =
        ThemePalette(
          primary = Color(0xFFFB923C),
          secondary = Color(0xFF818CF8),
          deep = Color(0xFF0A1445),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFFA855F7),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "solar-eclipse",
      name = "Solar Eclipse",
      description = "Obsidian sky igniting into violet, tangerine & sunlit gold",
      palette =
        ThemePalette(
          primary = Color(0xFFF97316),
          secondary = Color(0xFFFACC15),
          deep = Color(0xFF140724),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFF7E22CE),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "prism-ridges",
      name = "Prism Ridges",
      description = "Ultramarine wave ridges fading through emerald into fiery crimson gold",
      palette =
        ThemePalette(
          primary = Color(0xFFDC2626),
          secondary = Color(0xFF0044FF),
          deep = Color(0xFF080D1F),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFFF59E0B),
        ),
      isAura = true,
    ),
    ThemePreset(
      id = "citrine-ocean",
      name = "Citrine Ocean",
      description = "Sunlit gold cresting over emerald teal & deep cerulean night",
      palette =
        ThemePalette(
          primary = Color(0xFFFACC15),
          secondary = Color(0xFF0284C7),
          deep = Color(0xFF061626),
          mode = ThemeMode.Dark,
          tertiary = Color(0xFF10B981),
        ),
      isAura = true,
    ),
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
      id = "peach-silk",
      name = "Peach Silk",
      description = "Warm coral apricot glow fading into pearl cream glass",
      palette = ThemePalette(Color(0xFFEA580C), Color(0xFFFB923C), Color(0xFFFED7AA), ThemeMode.Light, Color(0xFFF472B6)),
    ),
    ThemePreset(
      id = "mint-breeze",
      name = "Mint Breeze",
      description = "Fresh seafoam aquamarine swirling across crystal white",
      palette = ThemePalette(Color(0xFF059669), Color(0xFF34D399), Color(0xFFA7F3D0), ThemeMode.Light, Color(0xFF38BDF8)),
    ),
    ThemePreset(
      id = "rose-quartz",
      name = "Rose Quartz",
      description = "Champagne rose & orchid silk blending cleanly to alabaster",
      palette = ThemePalette(Color(0xFFE11D48), Color(0xFFFB7185), Color(0xFFFECDD3), ThemeMode.Light, Color(0xFFC084FC)),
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
  val presetId: String = "aurora-ember",
  val followAlbumArt: Boolean = false,
  val customPrimaryArgb: Long = 0xFFFF3B30,
  val customSecondaryArgb: Long = 0xFF38BDF8,
  val customDeepArgb: Long = 0xFF0D2244,
  val customModeIsDark: Boolean = true,
  val glassMode: String = "clear",
  val glassClarity: Int = 88, // 0..100
  val glassOpacity: Int = 20, // 0..100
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
          fillTop = (0.07f + opacity * 0.14f).coerceIn(0.05f, 0.22f)
          fillBottom = (0.02f + opacity * 0.06f).coerceIn(0.01f, 0.10f)
          borderAlpha = (0.34f + clarity * 0.36f).coerceIn(0.28f, 0.72f)
        }
        GlassMode.Frosted -> {
          fillTop = (0.12f + opacity * 0.28f).coerceIn(0.10f, 0.42f)
          fillBottom = (0.05f + opacity * 0.16f).coerceIn(0.04f, 0.24f)
          borderAlpha = (0.26f + clarity * 0.32f).coerceIn(0.22f, 0.60f)
        }
      }

      val surfaceTint =
        if (mode == GlassMode.Off) {
          if (isDark) Color(0xFF13161E) else Color(0xFFFFFFFF)
        } else {
          Color.White
        }

      // Keep glass docks strictly neutral (never tinted with theme colors)
      val dockBaseColor =
        when {
          mode == GlassMode.Off && isDark -> Color(0xFF10131A).copy(alpha = 0.97f)
          mode == GlassMode.Off && !isDark -> Color(0xFFF8FAFC).copy(alpha = 0.97f)
          mode == GlassMode.Clear && isDark ->
            Color.Black.copy(alpha = (0.24f + opacity * 0.14f).coerceIn(0.20f, 0.40f))
          mode == GlassMode.Clear && !isDark ->
            Color.White.copy(alpha = (0.22f + opacity * 0.16f).coerceIn(0.18f, 0.42f))
          isDark -> Color.Black.copy(alpha = (0.42f + opacity * 0.18f).coerceIn(0.38f, 0.64f))
          else -> Color.White.copy(alpha = (0.44f + opacity * 0.22f).coerceIn(0.40f, 0.68f))
        }

      val textPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
      val textSecondary = if (isDark) Color(0xD9E2E8F0) else Color(0xD9334155)
      val textMuted = if (isDark) Color(0x9E94A3B8) else Color(0xA664748B)

      val rowBg =
        when {
          mode == GlassMode.Off && isDark -> Color(0xFF14161D)
          mode == GlassMode.Off && !isDark -> Color(0xFFF8FAFC)
          mode == GlassMode.Clear && isDark ->
            Color.White.copy(alpha = (0.04f + opacity * 0.08f).coerceIn(0.03f, 0.14f))
          mode == GlassMode.Clear && !isDark ->
            Color.White.copy(alpha = (0.24f + opacity * 0.18f).coerceIn(0.20f, 0.46f))
          isDark -> Color.Black.copy(alpha = (0.26f + opacity * 0.20f).coerceIn(0.22f, 0.50f))
          else -> Color.White.copy(alpha = (0.44f + opacity * 0.24f).coerceIn(0.40f, 0.72f))
        }

      val rowBorder =
        if (isDark) Color.White.copy(alpha = borderAlpha * 0.42f)
        else Color.White.copy(alpha = 0.62f)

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
            blendColor(palette.deep, Color.White, 0.08f),
            blendColor(palette.deep, blendColor(palette.secondary, Color.White, 0.62f), 0.55f),
            blendColor(palette.primary, Color(0xFFFAFBFD), 0.84f),
            Color(0xFFFDFEFF),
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
 * Given any user-picked ARGB color, derives a cohesive Light Theme palette:
 * crisp primary accent, luminous shifted secondary highlight, and silky pastel backdrop stop.
 */
fun generateLightThemeStopsFromColor(pickedArgb: Long): Triple<Long, Long, Long> {
  val r = ((pickedArgb.toInt()) ushr 16) and 0xFF
  val g = ((pickedArgb.toInt()) ushr 8) and 0xFF
  val b = (pickedArgb.toInt()) and 0xFF
  val hsl = FloatArray(3)
  ColorUtils.RGBToHSL(r, g, b, hsl)
  val hue = hsl[0]
  val sat = max(0.55f, hsl[1])

  val primaryColor = ColorUtils.HSLToColor(floatArrayOf(hue, min(0.92f, sat), min(0.52f, max(0.38f, hsl[2]))))
  val secondaryColor = ColorUtils.HSLToColor(floatArrayOf((hue + 28f) % 360f, min(0.88f, max(0.52f, sat * 0.9f)), 0.64f))
  val backdropColor = ColorUtils.HSLToColor(floatArrayOf(hue, min(0.82f, max(0.42f, sat * 0.85f)), 0.86f))

  return Triple(
    primaryColor.toLong() and 0xFFFFFFFFL,
    secondaryColor.toLong() and 0xFFFFFFFFL,
    backdropColor.toLong() and 0xFFFFFFFFL,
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
