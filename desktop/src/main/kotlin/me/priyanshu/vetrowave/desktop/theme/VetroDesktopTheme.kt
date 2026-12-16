package me.priyanshu.vetrowave.desktop.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.settings.GlassStyle
import com.music.bitchord.data.settings.VetroThemePreset
import com.music.bitchord.ui.theme.ArtworkPalette
import kotlinx.coroutines.delay
import me.priyanshu.vetrowave.desktop.state.DesktopAppFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class VetroThemeFamily(val label: String) {
    BASICS("Basics"),
    AURA("Aura"),
    BLUE_TEAL("Blue & Teal"),
    WARM_RED("Red & Warm"),
    PURPLE("Purple"),
}

@Immutable
data class VetroThemeSpec(
    val preset: VetroThemePreset,
    val title: String,
    val preferDark: Boolean,
    val accentDark: Color,
    val accentLight: Color,
    val secondaryGlow: Color,
    val tertiaryGlow: Color,
    val lightBackground: Color,
    val darkBackground: Color = Color.Black,
    val isAura: Boolean = false,
    val family: VetroThemeFamily = VetroThemeFamily.AURA,
)

val LocalVetroThemeSpec = staticCompositionLocalOf { DESKTOP_VETRO_THEMES.first() }
val LocalDesktopGlassStyle = staticCompositionLocalOf { GlassStyle.CLEAR }
val LocalDesktopLiquidGlass = staticCompositionLocalOf { true }
val LocalDesktopProgressiveBlur = staticCompositionLocalOf { true }

val DESKTOP_VETRO_THEMES: List<VetroThemeSpec> = listOf(
    // ---- Basics (Normal Dark, Classic Grey, Basic Light + AMOLED Dark & AMOLED White) ----
    VetroThemeSpec(VetroThemePreset.NORMAL_DARK, "Normal Dark", true, Color(0xFFFFFFFF), Color(0xFF111111), Color(0xFF27272A), Color(0xFF18181B), Color(0xFFFFFFFF), darkBackground = Color(0xFF161618), family = VetroThemeFamily.BASICS),
    VetroThemeSpec(VetroThemePreset.CLASSIC_GREY, "Slate Grey", true, Color(0xFFE4E4E7), Color(0xFF27272A), Color(0xFF3F3F46), Color(0xFF2E3036), Color(0xFFF1F2F4), darkBackground = Color(0xFF232428), family = VetroThemeFamily.BASICS),
    VetroThemeSpec(VetroThemePreset.PURE_FROST, "Basic Light", false, Color(0xFF18181B), Color(0xFF111827), Color(0xFFD4D4D8), Color(0xFFE4E4E7), Color(0xFFF5F5F7), darkBackground = Color(0xFF1C1C1E), family = VetroThemeFamily.BASICS),
    VetroThemeSpec(VetroThemePreset.AMOLED_PITCH, "AMOLED Dark", true, Color(0xFFFFFFFF), Color(0xFF111111), Color(0xFF18181B), Color(0xFF000000), Color(0xFFFFFFFF), darkBackground = Color.Black, family = VetroThemeFamily.BASICS),
    VetroThemeSpec(VetroThemePreset.AMOLED_WHITE, "AMOLED White", false, Color(0xFF000000), Color(0xFF000000), Color(0xFFE5E7EB), Color(0xFFF4F4F5), Color(0xFFFFFFFF), darkBackground = Color.Black, family = VetroThemeFamily.BASICS),
    // ---- Aura Gradients ----
    VetroThemeSpec(VetroThemePreset.EMBER_SPECTRUM, "Ember Spectrum", true, Color(0xFFF97316), Color(0xFFD95309), Color(0xFF4F46E5), Color(0xFFDC2626), Color(0xFFFFF8F4), darkBackground = Color(0xFF1B0B08), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.ARCTIC_HORIZON, "Arctic Horizon", true, Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF5EEAD4), Color(0xFF1D4ED8), Color(0xFFF3FAFF), darkBackground = Color(0xFF071626), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.COBALT_CLOUD, "Cobalt Cloud", false, Color(0xFF60A5FA), Color(0xFF0044E5), Color(0xFF60A5FA), Color(0xFF2563EB), Color(0xFFEFF5FF), darkBackground = Color(0xFF0B1633), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.NEON_PRISM, "Neon Prism", true, Color(0xFF8B5CF6), Color(0xFF6D28D9), Color(0xFF84CC16), Color(0xFF6D28D9), Color(0xFFF6F5FF), darkBackground = Color(0xFF120B24), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.PRISMATIC_MIST, "Prismatic Mist", true, Color(0xFFEA580C), Color(0xFFEA580C), Color(0xFF64B596), Color(0xFF2563EB), Color(0xFFFFF6F2), darkBackground = Color(0xFF171014), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.INDIGO_SUNSET, "Indigo Sunset", true, Color(0xFFFB923C), Color(0xFFEA580C), Color(0xFF818CF8), Color(0xFFA855F7), Color(0xFFFFF8F2), darkBackground = Color(0xFF1A0F1D), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.SOLAR_ECLIPSE, "Solar Eclipse", true, Color(0xFFF97316), Color(0xFFD97706), Color(0xFFFACC15), Color(0xFF7E22CE), Color(0xFFFFFAF0), darkBackground = Color(0xFF1B1106), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.PRISM_RIDGES, "Prism Ridges", true, Color(0xFFEF4444), Color(0xFFDC2626), Color(0xFF3B82F6), Color(0xFFF59E0B), Color(0xFFFFF4F4), darkBackground = Color(0xFF1C0C10), isAura = true, family = VetroThemeFamily.AURA),
    VetroThemeSpec(VetroThemePreset.CITRINE_OCEAN, "Citrine Ocean", true, Color(0xFFFACC15), Color(0xFF0284C7), Color(0xFF0EA5E9), Color(0xFF10B981), Color(0xFFF3FAFF), darkBackground = Color(0xFF071A19), isAura = true, family = VetroThemeFamily.AURA),
    // ---- Blues & Teals ----
    VetroThemeSpec(VetroThemePreset.SKY_PORCELAIN, "Sky Porcelain", false, Color(0xFF60A5FA), Color(0xFF2563EB), Color(0xFF60A5FA), Color(0xFFBFDBFE), Color(0xFFF2F8FF), darkBackground = Color(0xFF0B1829), family = VetroThemeFamily.BLUE_TEAL),
    VetroThemeSpec(VetroThemePreset.COBALT_SKY, "Cobalt Sky", true, Color(0xFF3B82F6), Color(0xFF2563EB), Color(0xFF60A5FA), Color(0xFF0B2454), Color(0xFFF2F7FF), darkBackground = Color(0xFF08142E), family = VetroThemeFamily.BLUE_TEAL),
    VetroThemeSpec(VetroThemePreset.DEEP_NAVY, "Deep Navy", true, Color(0xFF2563EB), Color(0xFF1D4ED8), Color(0xFF93C5FD), Color(0xFF071638), Color(0xFFF0F6FF), darkBackground = Color(0xFF061026), family = VetroThemeFamily.BLUE_TEAL),
    VetroThemeSpec(VetroThemePreset.OCEAN_SLATE, "Ocean Slate", true, Color(0xFF0EA5E9), Color(0xFF0284C7), Color(0xFF7DD3FC), Color(0xFF0E293D), Color(0xFFF0F9FF), darkBackground = Color(0xFF071926), family = VetroThemeFamily.BLUE_TEAL),
    VetroThemeSpec(VetroThemePreset.PACIFIC_TEAL, "Pacific Teal", true, Color(0xFF14B8A6), Color(0xFF0D9488), Color(0xFF5EEAD4), Color(0xFF0B2C33), Color(0xFFF0FDFB), darkBackground = Color(0xFF051A1C), family = VetroThemeFamily.BLUE_TEAL),
    VetroThemeSpec(VetroThemePreset.EMERALD_NIGHT, "Emerald Night", true, Color(0xFF10B981), Color(0xFF059669), Color(0xFF6EE7B7), Color(0xFF0F766E), Color(0xFFF2FBF7), darkBackground = Color(0xFF051C14), family = VetroThemeFamily.BLUE_TEAL),
    VetroThemeSpec(VetroThemePreset.MINT_BREEZE, "Mint Breeze", false, Color(0xFF34D399), Color(0xFF059669), Color(0xFF34D399), Color(0xFF38BDF8), Color(0xFFF2FBF7), darkBackground = Color(0xFF071B15), family = VetroThemeFamily.BLUE_TEAL),
    // ---- Red, Pink & Warm ----
    VetroThemeSpec(VetroThemePreset.VETROWAVE_CLASSIC, "VetroWave Classic", true, Color(0xFFFF453A), Color(0xFFE11D48), Color(0xFF38BDF8), Color(0xFF0D2244), Color(0xFFF4F8FF), darkBackground = Color(0xFF1B0A10), family = VetroThemeFamily.WARM_RED),
    VetroThemeSpec(VetroThemePreset.GOLDEN_GATE, "Golden Gate", true, Color(0xFFFF453A), Color(0xFFDC2626), Color(0xFF38BDF8), Color(0xFF12213D), Color(0xFFFFF5F5), darkBackground = Color(0xFF1C0C08), family = VetroThemeFamily.WARM_RED),
    VetroThemeSpec(VetroThemePreset.CRIMSON_VELVET, "Crimson Velvet", true, Color(0xFFF43F5E), Color(0xFFE11D48), Color(0xFFFDA4AF), Color(0xFF9F1239), Color(0xFFFFF4F7), darkBackground = Color(0xFF1F070E), family = VetroThemeFamily.WARM_RED),
    VetroThemeSpec(VetroThemePreset.ROSE_QUARTZ, "Rose Quartz", false, Color(0xFFFB7185), Color(0xFFE11D48), Color(0xFFFB7185), Color(0xFFFECDD3), Color(0xFFFFF4F6), darkBackground = Color(0xFF1E0B10), family = VetroThemeFamily.WARM_RED),
    VetroThemeSpec(VetroThemePreset.SAKURA_ROSE, "Sakura Rose", false, Color(0xFFF472B6), Color(0xFFDB2777), Color(0xFFF472B6), Color(0xFFFBCFE8), Color(0xFFFFF0F6), darkBackground = Color(0xFF1E0A16), family = VetroThemeFamily.WARM_RED),
    VetroThemeSpec(VetroThemePreset.PEACH_SILK, "Peach Silk", false, Color(0xFFFB923C), Color(0xFFEA580C), Color(0xFFFB923C), Color(0xFFFED7AA), Color(0xFFFFF7F0), darkBackground = Color(0xFF1D0F07), family = VetroThemeFamily.WARM_RED),
    // ---- Purples ----
    VetroThemeSpec(VetroThemePreset.VIOLET_DUSK, "Violet Dusk", true, Color(0xFFA855F7), Color(0xFF7C3AED), Color(0xFFC4B5FD), Color(0xFF4F46E5), Color(0xFFF8F5FF), darkBackground = Color(0xFF150924), family = VetroThemeFamily.PURPLE),
    VetroThemeSpec(VetroThemePreset.LAVENDER_MIST, "Lavender Mist", false, Color(0xFFC084FC), Color(0xFF7C3AED), Color(0xFFC084FC), Color(0xFFDDD6FE), Color(0xFFF8F5FF), darkBackground = Color(0xFF160B22), family = VetroThemeFamily.PURPLE),
)

fun VetroThemePreset.desktopSpec(): VetroThemeSpec =
    DESKTOP_VETRO_THEMES.firstOrNull { it.preset == this } ?: DESKTOP_VETRO_THEMES.first()

/** Pure-Kotlin HSL color stop derivation for Light custom palettes (no Android dependencies). */
fun generateDesktopLightThemeStops(pickedArgb: Long): Triple<Long, Long, Long> {
    val raw = pickedArgb.toInt()
    val r = ((raw ushr 16) and 0xFF) / 255f
    val g = ((raw ushr 8) and 0xFF) / 255f
    val b = (raw and 0xFF) / 255f
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val l = (maxC + minC) / 2f
    val d = maxC - minC
    val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
    val h = when {
        d == 0f -> 0f
        maxC == r -> 60f * (((g - b) / d) % 6f)
        maxC == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }.let { if (it < 0f) it + 360f else it }

    val sat = max(0.55f, s)
    val pArgb = hslToArgb(h, min(0.92f, sat), min(0.52f, max(0.38f, l)))
    val sArgb = hslToArgb((h + 28f) % 360f, min(0.88f, max(0.52f, sat * 0.9f)), 0.64f)
    val bArgb = hslToArgb(h, min(0.82f, max(0.42f, sat * 0.85f)), 0.92f)
    return Triple(pArgb, sArgb, bArgb)
}

private fun hslToArgb(h: Float, s: Float, l: Float): Long {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val ri = ((r1 + m) * 255f).toInt().coerceIn(0, 255)
    val gi = ((g1 + m) * 255f).toInt().coerceIn(0, 255)
    val bi = ((b1 + m) * 255f).toInt().coerceIn(0, 255)
    return (0xFFL shl 24) or (ri.toLong() shl 16) or (gi.toLong() shl 8) or bi.toLong()
}

fun resolveDesktopThemeSpec(
    preset: VetroThemePreset,
    darkTheme: Boolean,
    customIsDark: Boolean,
    customPrimaryArgb: Long,
    customSecondaryArgb: Long,
    customBackdropArgb: Long,
    followAlbumArt: Boolean,
    albumPalette: ArtworkPalette?,
): VetroThemeSpec {
    val base = if (preset == VetroThemePreset.CUSTOM) {
        val primary = Color(customPrimaryArgb.toInt())
        val secondary = Color(customSecondaryArgb.toInt())
        val backdrop = Color(customBackdropArgb.toInt())
        VetroThemeSpec(
            preset = VetroThemePreset.CUSTOM,
            title = "Custom Palette",
            preferDark = customIsDark,
            accentDark = primary,
            accentLight = primary,
            secondaryGlow = secondary,
            tertiaryGlow = backdrop,
            lightBackground = lerp(Color.White, backdrop, 0.35f),
            darkBackground = lerp(Color.Black, backdrop, 0.28f),
            isAura = true,
        )
    } else {
        preset.desktopSpec()
    }
    if (followAlbumArt && albumPalette != null) {
        val dynamicAccent = albumPalette.accent
        val dynamicGlow = lerp(albumPalette.wash, albumPalette.accent, 0.35f)
        val dynamicBg = if (darkTheme) lerp(Color.Black, albumPalette.background, 0.55f) else lerp(Color.White, albumPalette.wash, 0.45f)
        return base.copy(
            accentDark = dynamicAccent,
            accentLight = dynamicAccent,
            secondaryGlow = dynamicGlow,
            tertiaryGlow = albumPalette.wash,
            lightBackground = if (darkTheme) base.lightBackground else dynamicBg,
            darkBackground = if (darkTheme) dynamicBg else base.darkBackground,
        )
    }
    return base
}

val DesktopSFProDisplay = FontFamily(
    Font("fonts/sf_pro_display_regular.otf", FontWeight.W400),
    Font("fonts/sf_pro_display_regular.otf", FontWeight.W500),
    Font("fonts/sf_pro_display_medium.otf", FontWeight.W600),
    Font("fonts/sf_pro_display_semibold.otf", FontWeight.W700),
    Font("fonts/sf_pro_display_bold.otf", FontWeight.W800),
)

val DesktopSFProDisplayLegacy = FontFamily(
    Font("fonts/sf_pro_display_regular.otf", FontWeight.W400),
    Font("fonts/sf_pro_display_medium.otf", FontWeight.W500),
    Font("fonts/sf_pro_display_semibold.otf", FontWeight.W600),
    Font("fonts/sf_pro_display_bold.otf", FontWeight.W700),
    Font("fonts/sf_pro_display_heavy.otf", FontWeight.W800),
)

private fun Typography.withDesktopFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

private val PhoneMatchedDesktopTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.W400, fontSize = 12.5.sp, letterSpacing = 0.25.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.W600, fontSize = 14.sp, letterSpacing = 0.15.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withDesktopFamily(DesktopSFProDisplay)

private val PhoneLegacyDesktopTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.W400, fontSize = 12.5.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.W600, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withDesktopFamily(DesktopSFProDisplayLegacy)

@Composable
fun VetroDesktopTheme(
    darkTheme: Boolean,
    spec: VetroThemeSpec,
    glassStyle: GlassStyle,
    accentColorArgb: Long = 0xFF0A84FFL,
    appFont: DesktopAppFont = DesktopAppFont.SF_PRO,
    liquidGlass: Boolean = true,
    progressiveBlur: Boolean = true,
    content: @Composable () -> Unit,
) {
    val resolvedPrimary = when {
        accentColorArgb != 0L -> Color(accentColorArgb.toInt())
        darkTheme -> spec.accentDark
        else -> spec.accentLight
    }
    val scheme = if (darkTheme) {
        val bg = if (spec.preset == VetroThemePreset.AMOLED_PITCH) Color.Black else spec.darkBackground
        // Neutral obsidian / slate grey surfaces so every theme & glass style stays crisp and faithful.
        val surface = when (spec.preset) {
            VetroThemePreset.AMOLED_PITCH -> Color(0xFF0A0A0C)
            VetroThemePreset.CLASSIC_GREY -> Color(0xFF2C2D32)
            else -> Color(0xFF161619)
        }
        val surfaceVariant = when (spec.preset) {
            VetroThemePreset.CLASSIC_GREY -> Color(0xFF383A40)
            else -> Color(0xFF222226)
        }
        darkColorScheme(
            primary = resolvedPrimary,
            onPrimary = if (resolvedPrimary.red > 0.85f && resolvedPrimary.green > 0.85f && resolvedPrimary.blue > 0.85f) Color.Black else Color.White,
            secondary = spec.secondaryGlow,
            background = bg,
            onBackground = Color.White,
            surface = surface,
            onSurface = Color.White,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = Color(0xFFA8A8B0),
            outline = Color.White.copy(alpha = 0.055f),
        )
    } else {
        val bg = spec.lightBackground
        // Neutral frosted white/alabaster surfaces for crisp glass contrast.
        val surface = Color(0xFFFCFDFF)
        val surfaceVariant = Color(0xFFEEF1F7)
        lightColorScheme(
            primary = resolvedPrimary,
            onPrimary = Color.White,
            secondary = spec.secondaryGlow,
            background = bg,
            onBackground = Color(0xFF0E0E12),
            surface = surface,
            onSurface = Color(0xFF0E0E12),
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = Color(0xFF565864),
            outline = Color.Black.copy(alpha = 0.065f),
        )
    }

    val effectiveGlassStyle = if (liquidGlass) glassStyle else GlassStyle.SOLID
    val typography = when (appFont) {
        DesktopAppFont.SF_PRO -> PhoneMatchedDesktopTypography
        DesktopAppFont.LEGACY -> PhoneLegacyDesktopTypography
    }

    CompositionLocalProvider(
        LocalVetroThemeSpec provides spec,
        LocalDesktopGlassStyle provides effectiveGlassStyle,
        LocalDesktopLiquidGlass provides liquidGlass,
        LocalDesktopProgressiveBlur provides progressiveBlur,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            content = content,
        )
    }
}

/** Smoothly drifting ambient VetroWave Aura Gradient backdrop behind translucent chrome (draw-phase only, zero recomposition). */
@Composable
fun VetroAnimatedBackdrop(
    spec: VetroThemeSpec,
    darkTheme: Boolean,
    reduceMotion: Boolean,
    disableBlendEffects: Boolean = false,
    paused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val phaseState = remember { mutableFloatStateOf(0f) }
    val isBasicFlat = spec.preset == VetroThemePreset.AMOLED_PITCH ||
        spec.preset == VetroThemePreset.AMOLED_WHITE ||
        spec.preset == VetroThemePreset.NORMAL_DARK ||
        spec.preset == VetroThemePreset.CLASSIC_GREY ||
        spec.preset == VetroThemePreset.PURE_FROST

    LaunchedEffect(reduceMotion, paused, isBasicFlat, disableBlendEffects) {
        if (reduceMotion || paused || isBasicFlat || disableBlendEffects) return@LaunchedEffect
        while (true) {
            delay(48L)
            phaseState.floatValue = (phaseState.floatValue + 0.006f) % (2f * PI.toFloat())
        }
    }

    val base = MaterialTheme.colorScheme.background
    val a1 = if (darkTheme) spec.accentDark else spec.accentLight
    val a2 = spec.secondaryGlow
    val a3 = spec.tertiaryGlow
    val alphaPeak = when {
        isBasicFlat -> 0f
        disableBlendEffects -> 0.06f
        darkTheme -> if (spec.isAura) 0.34f else 0.24f
        else -> if (spec.isAura) 0.28f else 0.20f
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(color = base)
            if (alphaPeak <= 0.001f) return@Canvas
            val p = phaseState.floatValue
            val w = size.width
            val h = size.height
            val cx1 = w * (0.22f + 0.10f * cos(p))
            val cy1 = h * (0.20f + 0.08f * sin(p * 0.8f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(a2.copy(alpha = alphaPeak), Color.Transparent),
                    center = Offset(cx1, cy1),
                    radius = w * 0.56f,
                ),
                center = Offset(cx1, cy1),
                radius = w * 0.56f,
            )

            val cx2 = w * (0.82f + 0.08f * sin(p * 0.7f))
            val cy2 = h * (0.35f + 0.10f * cos(p * 0.6f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(a1.copy(alpha = alphaPeak * 0.9f), Color.Transparent),
                    center = Offset(cx2, cy2),
                    radius = w * 0.52f,
                ),
                center = Offset(cx2, cy2),
                radius = w * 0.52f,
            )

            val cx3 = w * (0.50f + 0.12f * cos(p * 0.5f + 1.4f))
            val cy3 = h * (0.85f + 0.08f * sin(p * 0.5f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(a3.copy(alpha = alphaPeak * 0.75f), Color.Transparent),
                    center = Offset(cx3, cy3),
                    radius = w * 0.52f,
                ),
                center = Offset(cx3, cy3),
                radius = w * 0.52f,
            )
        }
    }
}
