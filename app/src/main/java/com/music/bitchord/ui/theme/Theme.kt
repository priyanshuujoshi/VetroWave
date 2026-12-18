package com.music.bitchord.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppFont
import com.music.bitchord.data.settings.GlassStyle
import com.music.bitchord.data.settings.VetroThemePreset

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

private val DarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0D0D0F),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF2C2C2E),
)

private val LightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color(0xFFF7F7F9),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0xFFE5E5EA),
)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_regular, FontWeight.W500),
    Font(R.font.sf_pro_display_medium, FontWeight.W600),
    Font(R.font.sf_pro_display_semibold, FontWeight.W700),
    Font(R.font.sf_pro_display_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val BitChordTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

/**
 * Vazirmatn for Persian UI, where SF Pro Display lacks Arabic-script glyphs.
 * Letter spacing stays at 0 so cursive Persian letters stay joined cleanly.
 */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.W400),
    Font(R.font.vazirmatn_medium, FontWeight.W500),
    Font(R.font.vazirmatn_semibold, FontWeight.W600),
    Font(R.font.vazirmatn_bold, FontWeight.W700),
    Font(R.font.vazirmatn_extrabold, FontWeight.W800),
)

private val VazirmatnTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(Vazirmatn)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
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
    val hasAura: Boolean = true,
)

val VETRO_THEME_SPECS: List<VetroThemeSpec> = listOf(
    // ---- Aura Gradient Themes ----
    VetroThemeSpec(
        preset = VetroThemePreset.EMBER_SPECTRUM,
        title = "Ember Spectrum",
        preferDark = true,
        accentDark = Color(0xFFF97316),
        accentLight = Color(0xFFD95309),
        secondaryGlow = Color(0xFF4F46E5),
        tertiaryGlow = Color(0xFFDC2626),
        lightBackground = Color(0xFFFFF8F4),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.ARCTIC_HORIZON,
        title = "Arctic Horizon",
        preferDark = true,
        accentDark = Color(0xFF38BDF8),
        accentLight = Color(0xFF0284C7),
        secondaryGlow = Color(0xFF5EEAD4),
        tertiaryGlow = Color(0xFF1D4ED8),
        lightBackground = Color(0xFFF3FAFF),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.COBALT_CLOUD,
        title = "Cobalt Cloud",
        preferDark = false,
        accentDark = Color(0xFF60A5FA),
        accentLight = Color(0xFF0044E5),
        secondaryGlow = Color(0xFF60A5FA),
        tertiaryGlow = Color(0xFF2563EB),
        lightBackground = Color(0xFFEFF5FF),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.NEON_PRISM,
        title = "Neon Prism",
        preferDark = true,
        accentDark = Color(0xFF8B5CF6),
        accentLight = Color(0xFF6D28D9),
        secondaryGlow = Color(0xFF84CC16),
        tertiaryGlow = Color(0xFF6D28D9),
        lightBackground = Color(0xFFF6F5FF),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.PRISMATIC_MIST,
        title = "Prismatic Mist",
        preferDark = true,
        accentDark = Color(0xFFEA580C),
        accentLight = Color(0xFFEA580C),
        secondaryGlow = Color(0xFF64B596),
        tertiaryGlow = Color(0xFF2563EB),
        lightBackground = Color(0xFFFFF6F2),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.INDIGO_SUNSET,
        title = "Indigo Sunset",
        preferDark = true,
        accentDark = Color(0xFFFB923C),
        accentLight = Color(0xFFEA580C),
        secondaryGlow = Color(0xFF818CF8),
        tertiaryGlow = Color(0xFFA855F7),
        lightBackground = Color(0xFFFFF8F2),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.SOLAR_ECLIPSE,
        title = "Solar Eclipse",
        preferDark = true,
        accentDark = Color(0xFFF97316),
        accentLight = Color(0xFFD97706),
        secondaryGlow = Color(0xFFFACC15),
        tertiaryGlow = Color(0xFF7E22CE),
        lightBackground = Color(0xFFFFFAF0),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.PRISM_RIDGES,
        title = "Prism Ridges",
        preferDark = true,
        accentDark = Color(0xFFEF4444),
        accentLight = Color(0xFFDC2626),
        secondaryGlow = Color(0xFF3B82F6),
        tertiaryGlow = Color(0xFFF59E0B),
        lightBackground = Color(0xFFFFF4F4),
        isAura = true,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.CITRINE_OCEAN,
        title = "Citrine Ocean",
        preferDark = true,
        accentDark = Color(0xFFFACC15),
        accentLight = Color(0xFF0284C7),
        secondaryGlow = Color(0xFF0EA5E9),
        tertiaryGlow = Color(0xFF10B981),
        lightBackground = Color(0xFFF3FAFF),
        isAura = true,
    ),
    // ---- Classic Dark Themes ----
    VetroThemeSpec(
        preset = VetroThemePreset.VETROWAVE_CLASSIC,
        title = "VetroWave Classic",
        preferDark = true,
        accentDark = Color(0xFFFF453A),
        accentLight = Color(0xFFE11D48),
        secondaryGlow = Color(0xFF38BDF8),
        tertiaryGlow = Color(0xFF0D2244),
        lightBackground = Color(0xFFF4F8FF),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.COBALT_SKY,
        title = "Cobalt Sky",
        preferDark = true,
        accentDark = Color(0xFF3B82F6),
        accentLight = Color(0xFF2563EB),
        secondaryGlow = Color(0xFF60A5FA),
        tertiaryGlow = Color(0xFF0B2454),
        lightBackground = Color(0xFFF2F7FF),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.DEEP_NAVY,
        title = "Deep Navy",
        preferDark = true,
        accentDark = Color(0xFF2563EB),
        accentLight = Color(0xFF1D4ED8),
        secondaryGlow = Color(0xFF93C5FD),
        tertiaryGlow = Color(0xFF071638),
        lightBackground = Color(0xFFF0F6FF),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.OCEAN_SLATE,
        title = "Ocean Slate",
        preferDark = true,
        accentDark = Color(0xFF0EA5E9),
        accentLight = Color(0xFF0284C7),
        secondaryGlow = Color(0xFF7DD3FC),
        tertiaryGlow = Color(0xFF0E293D),
        lightBackground = Color(0xFFF0F9FF),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.GOLDEN_GATE,
        title = "Golden Gate",
        preferDark = true,
        accentDark = Color(0xFFFF453A),
        accentLight = Color(0xFFDC2626),
        secondaryGlow = Color(0xFF38BDF8),
        tertiaryGlow = Color(0xFF12213D),
        lightBackground = Color(0xFFFFF5F5),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.PACIFIC_TEAL,
        title = "Pacific Teal",
        preferDark = true,
        accentDark = Color(0xFF14B8A6),
        accentLight = Color(0xFF0D9488),
        secondaryGlow = Color(0xFF5EEAD4),
        tertiaryGlow = Color(0xFF0B2C33),
        lightBackground = Color(0xFFF0FDFB),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.VIOLET_DUSK,
        title = "Violet Dusk",
        preferDark = true,
        accentDark = Color(0xFFA855F7),
        accentLight = Color(0xFF7C3AED),
        secondaryGlow = Color(0xFFC4B5FD),
        tertiaryGlow = Color(0xFF4F46E5),
        lightBackground = Color(0xFFF8F5FF),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.CRIMSON_VELVET,
        title = "Crimson Velvet",
        preferDark = true,
        accentDark = Color(0xFFF43F5E),
        accentLight = Color(0xFFE11D48),
        secondaryGlow = Color(0xFFFDA4AF),
        tertiaryGlow = Color(0xFF9F1239),
        lightBackground = Color(0xFFFFF4F7),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.EMERALD_NIGHT,
        title = "Emerald Night",
        preferDark = true,
        accentDark = Color(0xFF10B981),
        accentLight = Color(0xFF059669),
        secondaryGlow = Color(0xFF6EE7B7),
        tertiaryGlow = Color(0xFF0F766E),
        lightBackground = Color(0xFFF2FBF7),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.OBSIDIAN_STUDIO,
        title = "Obsidian Studio",
        preferDark = true,
        accentDark = Color(0xFFFF3B30),
        accentLight = Color(0xFFE11D48),
        secondaryGlow = Color(0xFF94A3B8),
        tertiaryGlow = Color(0xFF1A202C),
        lightBackground = Color(0xFFF8FAFC),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.NORMAL_DARK,
        title = "Basic Dark",
        preferDark = true,
        accentDark = Color(0xFFF5F5F5),
        accentLight = Color(0xFF111827),
        secondaryGlow = Color(0xFF64748B),
        tertiaryGlow = Color(0xFF1F2937),
        lightBackground = Color(0xFFF5F5F5),
        darkBackground = Color(0xFF121214),
        hasAura = false,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.CLASSIC_GREY,
        title = "Slate Grey",
        preferDark = true,
        accentDark = Color(0xFFE5E7EB),
        accentLight = Color(0xFFCBD5E1),
        secondaryGlow = Color(0xFF94A3B8),
        tertiaryGlow = Color(0xFF334155),
        lightBackground = Color(0xFFF3F4F6),
        darkBackground = Color(0xFF1E1F24),
        hasAura = false,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.AMOLED_PITCH,
        title = "AMOLED Dark",
        preferDark = true,
        accentDark = Color.White,
        accentLight = Color(0xFF111827),
        secondaryGlow = Color(0xFF334155),
        tertiaryGlow = Color(0xFF0F172A),
        lightBackground = Color.White,
        darkBackground = Color.Black,
        hasAura = false,
    ),
    // ---- Light Themes ----
    VetroThemeSpec(
        preset = VetroThemePreset.PURE_FROST,
        title = "Basic Light",
        preferDark = false,
        accentDark = Color.White,
        accentLight = Color(0xFF111827),
        secondaryGlow = Color(0xFF94A3B8),
        tertiaryGlow = Color(0xFFCBD5E1),
        lightBackground = Color.White,
        darkBackground = Color.Black,
        hasAura = false,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.AMOLED_WHITE,
        title = "AMOLED White",
        preferDark = false,
        accentDark = Color(0xFF111111),
        accentLight = Color(0xFF0A0A0A),
        secondaryGlow = Color(0xFFE5E7EB),
        tertiaryGlow = Color(0xFFF3F4F6),
        lightBackground = Color(0xFFFFFFFF),
        darkBackground = Color.Black,
        hasAura = false,
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.SAKURA_ROSE,
        title = "Sakura Pink",
        preferDark = false,
        accentDark = Color(0xFFF472B6),
        accentLight = Color(0xFFDB2777),
        secondaryGlow = Color(0xFFF472B6),
        tertiaryGlow = Color(0xFFFBCFE8),
        lightBackground = Color(0xFFFFF5F8),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.SKY_PORCELAIN,
        title = "Sky White",
        preferDark = false,
        accentDark = Color(0xFF60A5FA),
        accentLight = Color(0xFF2563EB),
        secondaryGlow = Color(0xFF60A5FA),
        tertiaryGlow = Color(0xFFBFDBFE),
        lightBackground = Color(0xFFF2F8FF),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.LAVENDER_MIST,
        title = "Lavender Mist",
        preferDark = false,
        accentDark = Color(0xFFC084FC),
        accentLight = Color(0xFF7C3AED),
        secondaryGlow = Color(0xFFC084FC),
        tertiaryGlow = Color(0xFFDDD6FE),
        lightBackground = Color(0xFFF8F5FF),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.PEACH_SILK,
        title = "Peach Silk",
        preferDark = false,
        accentDark = Color(0xFFFB923C),
        accentLight = Color(0xFFEA580C),
        secondaryGlow = Color(0xFFFB923C),
        tertiaryGlow = Color(0xFFFED7AA),
        lightBackground = Color(0xFFFFF7F0),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.MINT_BREEZE,
        title = "Mint Breeze",
        preferDark = false,
        accentDark = Color(0xFF34D399),
        accentLight = Color(0xFF059669),
        secondaryGlow = Color(0xFF34D399),
        tertiaryGlow = Color(0xFF38BDF8),
        lightBackground = Color(0xFFF2FBF7),
    ),
    VetroThemeSpec(
        preset = VetroThemePreset.ROSE_QUARTZ,
        title = "Rose Quartz",
        preferDark = false,
        accentDark = Color(0xFFFB7185),
        accentLight = Color(0xFFE11D48),
        secondaryGlow = Color(0xFFFB7185),
        tertiaryGlow = Color(0xFFFECDD3),
        lightBackground = Color(0xFFFFF4F6),
    ),
)

fun VetroThemePreset.spec(): VetroThemeSpec =
    VETRO_THEME_SPECS.firstOrNull { it.preset == this } ?: VETRO_THEME_SPECS.first()

/** Derives a cohesive Light theme primary, secondary highlight, and pastel backdrop stop from any color. */
fun generateLightThemeStops(pickedArgb: Long): Triple<Long, Long, Long> {
    val raw = pickedArgb.toInt()
    val r = (raw ushr 16) and 0xFF
    val g = (raw ushr 8) and 0xFF
    val b = raw and 0xFF
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.RGBToHSL(r, g, b, hsl)
    val hue = hsl[0]
    val sat = kotlin.math.max(0.55f, hsl[1])

    val primaryColor = androidx.core.graphics.ColorUtils.HSLToColor(
        floatArrayOf(hue, kotlin.math.min(0.92f, sat), kotlin.math.min(0.52f, kotlin.math.max(0.38f, hsl[2]))),
    )
    val secondaryColor = androidx.core.graphics.ColorUtils.HSLToColor(
        floatArrayOf((hue + 28f) % 360f, kotlin.math.min(0.88f, kotlin.math.max(0.52f, sat * 0.9f)), 0.64f),
    )
    val backdropColor = androidx.core.graphics.ColorUtils.HSLToColor(
        floatArrayOf(hue, kotlin.math.min(0.82f, kotlin.math.max(0.42f, sat * 0.85f)), 0.92f),
    )
    return Triple(
        primaryColor.toLong() and 0xFFFFFFFFL,
        secondaryColor.toLong() and 0xFFFFFFFFL,
        backdropColor.toLong() and 0xFFFFFFFFL,
    )
}

/** Resolves the effective theme palette considering custom colors and Follow Album Art mode. */
fun resolveVetroThemeSpec(
    preset: VetroThemePreset,
    darkTheme: Boolean,
    customIsDark: Boolean = true,
    customPrimaryArgb: Long = 0xFFF97316L,
    customSecondaryArgb: Long = 0xFF4F46E5L,
    customBackdropArgb: Long = 0xFF0D2244L,
    followAlbumArt: Boolean = false,
    albumPalette: ArtworkPalette? = null,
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
            hasAura = true,
        )
    } else {
        preset.spec()
    }
    if (followAlbumArt && albumPalette != null) {
        val dynamicAccent = albumPalette.accent
        val dynamicGlow = lerp(albumPalette.wash, albumPalette.accent, 0.35f)
        val dynamicBackdrop = if (darkTheme) {
            lerp(Color.Black, albumPalette.background, 0.55f)
        } else {
            lerp(Color.White, albumPalette.wash, 0.45f)
        }
        return base.copy(
            accentDark = dynamicAccent,
            accentLight = dynamicAccent,
            secondaryGlow = dynamicGlow,
            tertiaryGlow = albumPalette.background,
            lightBackground = dynamicBackdrop,
            darkBackground = dynamicBackdrop,
            hasAura = true,
        )
    }
    return base
}

val LocalVetroThemeSpec = staticCompositionLocalOf { VETRO_THEME_SPECS.first() }
val LocalVetroGlassStyle = staticCompositionLocalOf { GlassStyle.FROSTED }

@Composable
fun BitChordTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    preset: VetroThemePreset = VetroThemePreset.EMBER_SPECTRUM,
    glassStyle: GlassStyle = GlassStyle.FROSTED,
    customIsDark: Boolean = true,
    customPrimaryArgb: Long = 0xFFF97316L,
    customSecondaryArgb: Long = 0xFF4F46E5L,
    customBackdropArgb: Long = 0xFF0D2244L,
    followAlbumArt: Boolean = false,
    albumPalette: ArtworkPalette? = null,
    content: @Composable () -> Unit,
) {
    val spec = resolveVetroThemeSpec(
        preset = preset,
        darkTheme = darkTheme,
        customIsDark = customIsDark,
        customPrimaryArgb = customPrimaryArgb,
        customSecondaryArgb = customSecondaryArgb,
        customBackdropArgb = customBackdropArgb,
        followAlbumArt = followAlbumArt,
        albumPalette = albumPalette,
    )
    val scheme = if (darkTheme) {
        val accent = spec.accentDark
        val tintedSurface = lerp(Color(0xFF09090D), spec.secondaryGlow, 0.06f)
        val tintedVariant = lerp(Color(0xFF14141A), accent, 0.08f)
        val tintedOutline = lerp(Color(0xFF282832), accent, 0.14f)
        darkColorScheme(
            primary = accent,
            onPrimary = if (accent == Color.White) Color.Black else Color.White,
            secondary = spec.secondaryGlow,
            background = spec.darkBackground,
            onBackground = Color.White,
            surface = tintedSurface,
            onSurface = Color.White,
            surfaceVariant = tintedVariant,
            onSurfaceVariant = Color(0xFFA1A1AA),
            outline = tintedOutline,
        )
    } else {
        val accent = spec.accentLight
        val tintedSurface = lerp(Color(0xFFF6F7FA), spec.lightBackground, 0.55f)
        val tintedVariant = lerp(Color(0xFFEEF0F6), accent, 0.06f)
        val tintedOutline = lerp(Color(0xFFE2E4EC), accent, 0.14f)
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = spec.secondaryGlow,
            background = spec.lightBackground,
            onBackground = Color(0xFF0E1015),
            surface = tintedSurface,
            onSurface = Color(0xFF0E1015),
            surfaceVariant = tintedVariant,
            onSurfaceVariant = Color(0xFF5F6470),
            outline = tintedOutline,
        )
    }
    val isPersian = LocalConfiguration.current.locales.get(0)?.language == "fa"
    CompositionLocalProvider(
        LocalVetroThemeSpec provides spec,
        LocalVetroGlassStyle provides glassStyle,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = when {
                isPersian -> VazirmatnTypography
                font == AppFont.DEFAULT -> BitChordTypography
                else -> LegacyTypography
            },
            content = content,
        )
    }
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

