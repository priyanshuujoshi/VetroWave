package com.music.bitchord.voice.assistant

import android.graphics.RuntimeShader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.settings.GlassStyle
import com.music.bitchord.ui.components.LocalLiquidGlassEnabled
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.liquidGlass
import com.music.bitchord.ui.components.optimizedHazeEffect
import com.music.bitchord.ui.theme.LocalVetroGlassStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

private val SiriPink = Color(0xFFFF4D8D)
private val SiriRose = Color(0xFFF43F5E)
private val SiriMagenta = Color(0xFFD946EF)
private val SiriViolet = Color(0xFFA855F7)
private val SiriCyan = Color(0xFF67E8F9)

/**
 * Ported from MIT `rit3zh/expo-siri-ai-animations` (`Waves.h` + `Glow.h` + `Island.metal`):
 * volumetric inverse-distance spectral ribbons + traveling bottom-edge luminosity bloom.
 */
private const val EXPO_SIRI_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iAmp;

float3 waveHue(int s) {
    if (s == 0) return float3(1.0, 0.22, 0.45);
    if (s == 1) return float3(0.95, 0.52, 0.16);
    if (s == 2) return float3(0.18, 0.86, 1.0);
    return float3(0.55, 0.36, 1.0);
}

float glowLobe(float x, float c, float w) {
    float d = (x - c) / w;
    return exp(-d * d);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0));
    float2 p = float2((uv.x * 2.0 - 1.0) * (iResolution.x / max(iResolution.y, 1.0)) * 0.42, (0.64 - uv.y) * 1.45);

    float low  = clamp(0.45 + 0.45 * sin(iTime * 0.8) * sin(iTime * 0.37 + 1.0), 0.0, 1.0);
    float mid  = clamp(0.40 + 0.40 * sin(iTime * 1.7 + 2.0) * sin(iTime * 0.53), 0.0, 1.0);
    float high = clamp(0.30 + 0.30 * sin(iTime * 2.9 + 4.0) * sin(iTime * 0.71 + 2.0), 0.0, 1.0);

    float drift = mod(iTime, 62.83) * 2.4;
    float env = cos(1.5707 * min(abs(0.85 * p.x), 1.0));
    env = env * env;

    float a1 = (0.24 + 0.06 * low) * iAmp;
    float a2 = a1 + (mid * 0.05 + high * 0.06) * iAmp;
    float abSpan = (2.5 + mid * 0.8 + high * 0.5) * mix(0.15, 1.0, iAmp);

    float th = 0.032;
    float inten = 0.012 * (2.0 + low * 1.5);
    float soft = 0.026 + mid * 0.005;
    float yMain = a1 * env * sin(p.x * 1.2 + drift);
    float bandAmt = 2.6 * inten;

    float3 num = float3(0.0);
    float3 den = float3(0.0);
    for (int s = 0; s < 4; s++) {
        float3 hue = waveHue(s);
        den += hue;
        float ab = mix(-abSpan, abSpan, float(s) / 3.0);
        float yL = a2 * env * sin(p.x + drift + ab);
        float d = abs(p.y - yL);
        float line = inten / (sqrt(d * d + soft * soft) + th);
        float lo = min(yMain, yL);
        float hi = max(yMain, yL);
        float dB = max(0.0, max(p.y - hi, lo - p.y));
        float band = bandAmt / (dB + 0.075);
        num += hue * (line + band);
    }
    float3 plasma = clamp(num / max(den, float3(0.001)) * 0.55, 0.0, 1.0);

    // Bottom edge glow lobes reflected along lower glass rim (Glow.h)
    float xN = uv.x * 2.0 - 1.0;
    float3 rimLight = float3(0.70, 0.42, 1.0) * 0.14;
    rimLight += float3(1.0, 0.36, 0.52) * glowLobe(xN, 0.55 * sin(iTime * 0.45), 0.44);
    rimLight += float3(0.22, 0.72, 1.0) * glowLobe(xN, 0.60 * sin(iTime * 0.33 + 2.1), 0.48);
    rimLight += float3(0.95, 0.85, 1.0) * 0.65 * glowLobe(xN, 0.50 * sin(iTime * 0.52 + 4.2), 0.32);

    float bottomBand = smoothstep(0.18, 1.0, uv.y);
    float bottomRim = exp(-abs(1.0 - uv.y) * 18.0);
    float3 col = plasma * smoothstep(0.0, 0.38, uv.y) + rimLight * (bottomRim * 0.85 + bottomBand * 0.28) * iAmp;
    float alpha = clamp(max(max(col.r, col.g), col.b) * 0.92, 0.0, 0.88);
    return half4(half3(col * alpha), half(alpha));
}
"""

/**
 * Ported & adapted from MIT `rit3zh/expo-siri-ai-animations` (`Dots.h`) & MIT `WillSuo-Github/Siri27SiriAnimation`:
 * SDF smooth-minimum (`smin`) liquid metaball orbs orbiting across the full capsule with chromatic dispersion & rim glow.
 */
private const val SIRI_27_DOTS_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iAmp;

float smin(float a, float b, float k) {
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}

float3 hue2rgb(float h) {
    h = fract(h);
    return clamp(float3(abs(h * 6.0 - 3.0) - 1.0, 2.0 - abs(h * 6.0 - 2.0), 2.0 - abs(h * 6.0 - 4.0)), 0.0, 1.0);
}

half4 main(float2 fragCoord) {
    float2 res = max(iResolution, float2(1.0));
    float2 uv01 = fragCoord / res;
    float aspect = res.x / res.y;
    float2 uv = float2((uv01.x - 0.5) * aspect, uv01.y - 0.56);

    float3 total3 = float3(100.0);
    float3 colAcc = float3(0.0);
    float wAcc = 0.0001;
    float t = iTime * 1.45;
    float spreadX = (0.48 * aspect) * (0.76 + 0.28 * iAmp);
    float spreadY = 0.30 * (0.78 + 0.28 * iAmp);

    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        float ang = fi / 6.0 * 6.28318 + t * (0.85 + 0.14 * sin(fi * 1.7));
        float px = cos(ang) * spreadX * (0.72 + 0.28 * sin(t * 1.2 + fi * 1.9));
        float py = sin(ang * 1.3 + t * 0.45) * spreadY;
        float2 pos = float2(px, py);
        float2 dir = normalize(pos + float2(0.0001));
        float r = 0.16 + 0.05 * iAmp * sin(t * 2.1 + fi);

        float dR = length(uv - 0.016 * dir - pos) - r;
        float dG = length(uv - pos) - r;
        float dB = length(uv + 0.016 * dir - pos) - r;
        total3 = float3(smin(total3.r, dR, 0.18), smin(total3.g, dG, 0.18), smin(total3.b, dB, 0.18));

        float3 hue = mix(float3(0.95, 0.32, 0.85), hue2rgb(fract(fi / 6.0 + t * 0.09)), 0.78);
        float w = exp(-max(dG, -0.05) * 6.5);
        colAcc += w * hue;
        wAcc += w;
    }

    float3 field = 0.036 / max(abs(total3) + 0.026, float3(0.012));
    float3 softHalo = exp(-max(total3, float3(0.0)) * 5.2) * 0.55;
    float core = smoothstep(0.05, -0.04, total3.g);
    float3 rgb = mix(colAcc / wAcc, float3(1.0), core * 0.32) * (field + softHalo);

    // Subtle bottom fluid wave sheen (Siri27 Wave + Fluid Dots)
    float wave = 0.5 + 0.5 * sin(uv.x * 3.4 - t * 2.2);
    float rim = exp(-abs(1.0 - uv01.y) * 14.0) * (0.45 + 0.55 * wave) * iAmp;
    rgb += float3(0.45, 0.72, 1.0) * rim * 0.65;

    rgb = clamp(rgb, 0.0, 1.0);
    float alpha = clamp(max(max(rgb.r, rgb.g), rgb.b) * 0.92, 0.0, 0.86);
    return half4(half3(rgb * alpha), half(alpha));
}
"""

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun Modifier.vioMatchedGlassSurface(
    shape: androidx.compose.foundation.shape.CornerBasedShape,
    hazeState: HazeState?,
    reduceBlur: Boolean,
    inPlayerSheet: Boolean = false,
): Modifier {
    val liquid = LocalLiquidGlassEnabled.current && isGlassSupported()
    val glassStyle = LocalVetroGlassStyle.current
    val isDark = inPlayerSheet || MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val borderCol = if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.72f)
    if (reduceBlur || glassStyle == GlassStyle.SOLID) {
        return this.shadow(12.dp, shape)
            .clip(shape)
            .background(if (inPlayerSheet) Color(0xFF141820) else MaterialTheme.colorScheme.surface)
            .border(0.75.dp, borderCol, shape)
    }
    return when (glassStyle) {
        GlassStyle.CLEAR -> when {
            // Inside NowPlaying ModalBottomSheet, use playerMenuHaze instead of LocalAppBackdrop
            // so the card blurs the player sheet itself rather than Home thumbnails behind the sheet.
            inPlayerSheet && hazeState != null -> this.clip(shape)
                .optimizedHazeEffect(
                    state = hazeState,
                    style = HazeMaterials.ultraThin(Color.Transparent),
                )
                .border(0.75.dp, borderCol, shape)
            liquid -> this.liquidGlass(shape = shape)
            hazeState != null -> this.clip(shape)
                .optimizedHazeEffect(
                    state = hazeState,
                    style = HazeMaterials.ultraThin(Color.Transparent),
                )
                .border(0.75.dp, borderCol, shape)
            else -> this.clip(shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.22f))
                .border(0.75.dp, borderCol, shape)
        }
        GlassStyle.FROSTED -> when {
            hazeState != null -> this.clip(shape)
                .optimizedHazeEffect(
                    state = hazeState,
                    style = HazeMaterials.thin(if (inPlayerSheet) Color(0xFF141820) else MaterialTheme.colorScheme.surface),
                )
                .border(0.75.dp, borderCol, shape)
            liquid -> this.liquidGlass(shape = shape)
            else -> this.shadow(12.dp, shape)
                .clip(shape)
                .background((if (inPlayerSheet) Color(0xFF141820) else MaterialTheme.colorScheme.surface).copy(alpha = 0.56f))
                .border(0.75.dp, borderCol, shape)
        }
        GlassStyle.SOLID -> this.shadow(12.dp, shape)
            .clip(shape)
            .background(if (inPlayerSheet) Color(0xFF141820) else MaterialTheme.colorScheme.surface)
            .border(0.75.dp, borderCol, shape)
    }
}

/**
 * Jewel-like liquid-glass orb trigger placed in FrostedTopBar beside TopBarAccountButton.
 * Hidden completely when Beta is off.
 */
@Composable
fun VioTopBarButton(
    state: AssistantUiState,
    reduceMotion: Boolean,
    hazeState: HazeState?,
    reduceBlur: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.betaEnabled) return

    val handsFreeActive = state.handsFreeEnabled && (state.foregroundAllowed || state.keepListeningMinimized)
    val ringAlpha by animateFloatAsState(
        targetValue = if (state.overlayVisible) 0.95f else if (handsFreeActive) 0.64f else 0.30f,
        animationSpec = tween(260),
        label = "vioRingAlpha",
    )
    // Battery optimization: only run infinite GPU orbital animation while Vio is actively open
    val phaseVal = if (!state.overlayVisible || reduceMotion) {
        0.8f
    } else {
        val infinite = rememberInfiniteTransition(label = "vioButtonTime")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3_200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "vioButtonPhase",
        )
        p
    }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(40.dp)
            .vioMatchedGlassSurface(shape = CircleShape, hazeState = hazeState, reduceBlur = reduceBlur)
            .border(
                width = if (handsFreeActive || state.overlayVisible) 1.4.dp else 0.9.dp,
                brush = Brush.sweepGradient(
                    listOf(
                        SiriCyan.copy(alpha = ringAlpha),
                        SiriPink.copy(alpha = ringAlpha),
                        SiriViolet.copy(alpha = ringAlpha),
                        SiriRose.copy(alpha = ringAlpha),
                        SiriCyan.copy(alpha = ringAlpha),
                    ),
                ),
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
    ) {
        if (state.micMuted) {
            Icon(
                Icons.Rounded.MicOff,
                contentDescription = "${state.wakeWord.displayName} muted",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            return@Box
        }
        if (state.handsFreeEnabled && state.wakeAsleep && !state.micMuted && !state.overlayVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f))
                    .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape),
            )
        }
        when (state.buttonStyle) {
            AssistantButtonStyle.EXPO_ORB -> {
                Canvas(modifier = Modifier.size(32.dp)) {
                    val c = Offset(size.width * 0.5f, size.height * 0.5f)
                    val orbX = c.x + cos(phaseVal) * size.minDimension * 0.14f
                    val orbY = c.y + sin(phaseVal * 1.2f) * size.minDimension * 0.14f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                SiriPink.copy(alpha = if (state.overlayVisible) 0.60f else 0.36f),
                                SiriViolet.copy(alpha = if (state.overlayVisible) 0.44f else 0.24f),
                                SiriCyan.copy(alpha = if (state.overlayVisible) 0.24f else 0.12f),
                                Color.Transparent,
                            ),
                            center = Offset(orbX, orbY),
                            radius = size.minDimension * 0.56f,
                        ),
                        center = c,
                        radius = size.minDimension * 0.48f,
                    )
                    val barHeights = floatArrayOf(0.28f, 0.56f, 0.40f, 0.22f)
                    val spacing = size.width * 0.14f
                    val startX = c.x - ((barHeights.size - 1) * spacing) * 0.5f
                    val barColor = if (isDark) Color.White else Color(0xFF2B1B3D)
                    for (i in barHeights.indices) {
                        val pulse = 0.72f + 0.28f * sin(phaseVal * 2f + i * 1.15f) * if (state.overlayVisible) 1.35f else 0.75f
                        val h = size.height * barHeights[i] * pulse
                        val x = startX + i * spacing
                        drawLine(
                            color = barColor.copy(alpha = 0.92f),
                            start = Offset(x, c.y - h * 0.5f),
                            end = Offset(x, c.y + h * 0.5f),
                            strokeWidth = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            AssistantButtonStyle.FLUID_DOTS -> {
                Canvas(modifier = Modifier.size(28.dp)) {
                    drawFluidDotsOrb(phaseVal, if (state.overlayVisible) 1f else 0.55f, isDark)
                }
            }
            AssistantButtonStyle.WAVE -> {
                Canvas(modifier = Modifier.size(28.dp)) {
                    drawMiniSiriWave(phaseVal, if (state.overlayVisible) 0.85f else 0.36f)
                }
            }
        }
    }
}

/**
 * Clean translucent Dynamic Liquid-Glass bottom capsule with real AGSL GPU shader animations
 * (`expo-siri-ai-animations` plasma wave & `Dots.h` SDF metaballs, plus `iOS 9` multi-wave)
 * without any side-screen border glow clutter.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun VioBottomOverlay(
    state: AssistantUiState,
    reduceMotion: Boolean,
    hazeState: HazeState?,
    reduceBlur: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    inPlayerSheet: Boolean = false,
    onSelectSongChoice: (AssistantSongChoice) -> Unit = {},
    onDownloadOfflineModel: () -> Unit = {},
    onDismissBatterySaverPopup: () -> Unit = {},
) {
    if (!state.betaEnabled) return

    val batteryMsg = state.batterySaverPopupMessage
    if (batteryMsg != null && !inPlayerSheet) {
        val isDarkPopup = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val popupShape = RoundedCornerShape(24.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Surface(
                shape = popupShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 6.dp,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDarkPopup) 0.16f else 0.10f), popupShape),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = "Battery Saver Active",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = batteryMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = onDismissBatterySaverPopup,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Got it", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    AnimatedVisibility(
        visible = state.overlayVisible,
        enter = fadeIn(tween(220)) +
            slideInVertically(animationSpec = spring(dampingRatio = 0.76f, stiffness = 360f), initialOffsetY = { it / 2 }) +
            scaleIn(initialScale = 0.94f, animationSpec = tween(220)),
        exit = fadeOut(tween(180)) +
            slideOutVertically(animationSpec = tween(200), targetOffsetY = { it / 2 }) +
            scaleOut(targetScale = 0.94f, animationSpec = tween(180)),
        modifier = modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 520.dp)
            .fillMaxWidth(),
    ) {
        val infinite = rememberInfiniteTransition(label = "vioBottomAnim")
        val animPhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (20.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (reduceMotion) 18_000 else 16_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "vioWavePhase",
        )

        val livePhase = if (reduceMotion) 1.2f else animPhase
        val morphWave by animateFloatAsState(
            targetValue = if (state.phase == AssistantPhase.LISTENING || state.phase == AssistantPhase.THINKING) 1f else 0.55f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 240f),
            label = "vioMorphWave",
        )
        val isDark = inPlayerSheet || MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val sheetShape = RoundedCornerShape(30.dp)

        val expoShader = remember {
            if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(EXPO_SIRI_AGSL) }.getOrNull() else null
        }
        val dotsShader = remember {
            if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(SIRI_27_DOTS_AGSL) }.getOrNull() else null
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .vioMatchedGlassSurface(shape = sheetShape, hazeState = hazeState, reduceBlur = reduceBlur, inPlayerSheet = inPlayerSheet),
        ) {
            // Layer 1: Full-capsule GPU shader background integrated directly inside the frosted island
            Canvas(modifier = Modifier.matchParentSize()) {
                val energy = (0.48f + state.audioLevel * 0.85f) * morphWave
                when (state.animationPreset) {
                    AssistantAnimationPreset.EXPO_SIRI -> {
                        if (Build.VERSION.SDK_INT >= 33 && expoShader != null) {
                            expoShader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                            expoShader.setFloatUniform("iTime", livePhase)
                            expoShader.setFloatUniform("iAmp", energy.coerceIn(0.35f, 1.35f))
                            drawRect(brush = ShaderBrush(expoShader))
                        } else {
                            drawExpoBottomGlassFill(livePhase, energy, isDark)
                        }
                    }
                    AssistantAnimationPreset.SIRI_27 -> {
                        if (Build.VERSION.SDK_INT >= 33 && dotsShader != null) {
                            dotsShader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                            dotsShader.setFloatUniform("iTime", livePhase)
                            dotsShader.setFloatUniform("iAmp", energy.coerceIn(0.35f, 1.35f))
                            drawRect(brush = ShaderBrush(dotsShader))
                        } else {
                            drawFluidDotsOrb(livePhase, energy, isDark, 0.95f)
                        }
                    }
                    AssistantAnimationPreset.IOS9_WAVE -> {
                        drawIos9AttenuatedWave(livePhase, energy, isDark)
                    }
                }
            }

            // Layer 2: Crisp readable content over the frosted shader island
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.16f else 0.08f),
                        shape = CircleShape,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "${state.wakeWord.displayName} · Beta",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                            .clickable(onClick = onDismiss),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = VioL10n.f(VioL10n.activeLang(), "close_btn", state.wakeWord.displayName),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = state.statusText,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    color = if (state.phase == AssistantPhase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (state.transcript.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = state.transcript,
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (state.songChoices.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        state.songChoices.take(3).forEach { choice ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                    .clickable { onSelectSongChoice(choice) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = choice.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = choice.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${(choice.score * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                if (state.needsOfflineModelDownload) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onDownloadOfflineModel,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Download Offline Model", fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = if (state.handsFreeEnabled && state.wakeAsleep) {
                        "Hands-free asleep (paused 3m) · Play music or tap Vio to wake"
                    } else {
                        VioL10n.f(VioL10n.activeLang(), "overlay_footer", state.wakeWord.displayName)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun DrawScope.drawExpoBottomGlassFill(
    timeRad: Float,
    energy: Float,
    isDark: Boolean,
) {
    val w = size.width
    val h = size.height
    val baseAlpha = (if (isDark) 0.34f else 0.28f) * energy.coerceIn(0.25f, 1.3f)
    val c1x = w * (0.5f + 0.26f * sin(timeRad * 0.45f))
    val c2x = w * (0.5f + 0.30f * sin(timeRad * 0.33f + 2.1f))
    val c3x = w * (0.5f + 0.22f * sin(timeRad * 0.52f + 4.2f))

    drawCircle(
        brush = Brush.radialGradient(listOf(SiriPink.copy(alpha = baseAlpha), Color.Transparent), Offset(c1x, h * 0.92f), w * 0.48f),
        center = Offset(c1x, h * 0.92f),
        radius = w * 0.48f,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(SiriCyan.copy(alpha = baseAlpha * 0.9f), Color.Transparent), Offset(c2x, h * 0.94f), w * 0.44f),
        center = Offset(c2x, h * 0.94f),
        radius = w * 0.44f,
    )
    drawCircle(
        brush = Brush.radialGradient(listOf(SiriViolet.copy(alpha = baseAlpha * 0.95f), Color.Transparent), Offset(c3x, h * 0.88f), w * 0.40f),
        center = Offset(c3x, h * 0.88f),
        radius = w * 0.40f,
    )
    drawLine(
        brush = Brush.horizontalGradient(
            listOf(Color.Transparent, SiriCyan.copy(alpha = 0.65f * energy), SiriPink.copy(alpha = 0.72f * energy), SiriViolet.copy(alpha = 0.65f * energy), Color.Transparent),
        ),
        start = Offset(w * 0.08f, h - 1.5.dp.toPx()),
        end = Offset(w * 0.92f, h - 1.5.dp.toPx()),
        strokeWidth = 2.5.dp.toPx(),
        cap = StrokeCap.Round,
    )
}

internal fun DrawScope.drawIos9AttenuatedWave(timeRad: Float, energy: Float, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val midY = h * 0.70f
    val colors = listOf(SiriCyan, SiriPink, SiriViolet, SiriRose)
    val steps = 96
    colors.forEachIndexed { idx, col ->
        val path = Path()
        val amp = h * 0.22f * energy.coerceIn(0.45f, 1.35f) * (0.76f + 0.24f * sin(timeRad * 1.25f + idx * 0.9f))
        val freqShift = idx * 1.05f
        val dirSign = if (idx % 2 == 0) 1f else -1f
        for (s in 0..steps) {
            val u = s.toFloat() / steps
            val xNorm = (u * 2f - 1f) * 2.6f
            val bell = (4f / (4f + xNorm * xNorm)).pow(3.4f)
            val edgeTaper = sin(u * PI).toFloat().pow(1.4f)
            val att = bell * edgeTaper
            val wave = sin(xNorm * 2.15f + timeRad * (2.2f + idx * 0.30f) + freqShift)
            val y = midY + dirSign * wave * amp * att
            if (s == 0) path.moveTo(u * w, y) else path.lineTo(u * w, y)
        }
        drawPath(
            path = path,
            color = col.copy(alpha = (if (isDark) 0.28f else 0.24f)),
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
            path = path,
            color = col.copy(alpha = if (isDark) 0.86f else 0.82f),
            style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

internal fun DrawScope.drawFluidDotsOrb(
    timeRad: Float,
    activity: Float,
    isDarkTint: Boolean,
    alphaScale: Float = 1f,
) {
    if (alphaScale <= 0.02f) return
    val cx = size.width * 0.5f
    val cy = size.height * 0.55f
    val baseRadius = size.minDimension * 0.26f * (0.85f + 0.2f * activity)
    val palette = listOf(SiriPink, SiriCyan, SiriViolet, SiriRose, SiriMagenta, Color(0xFF818CF8))

    for (i in 0 until 6) {
        val fi = i.toFloat()
        val angle = (fi / 6f) * (2.0 * PI).toFloat() + timeRad * 0.72f
        val orbitMod = 1f + 0.22f * sin(timeRad * 1.4f + fi * 1.1f) * activity
        val radial = baseRadius * orbitMod * (if (i % 2 == 0) 0.92f else 0.78f)
        val dotPos = Offset(cx + cos(angle) * radial, cy + sin(angle) * radial)
        val dotR = size.minDimension * (0.11f + 0.03f * sin(timeRad * 1.8f + fi))
        val dotCol = palette[i % palette.size]

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = (if (isDarkTint) 0.85f else 0.72f) * alphaScale),
                    dotCol.copy(alpha = 0.78f * alphaScale),
                    dotCol.copy(alpha = 0.0f),
                ),
                center = dotPos,
                radius = dotR * 1.8f,
            ),
            center = dotPos,
            radius = dotR * 1.8f,
        )
    }
}

internal fun DrawScope.drawMiniSiriWave(timeRad: Float, amplitude: Float) {
    val w = size.width
    val h = size.height
    val midY = h * 0.5f
    val colors = listOf(SiriViolet, SiriPink, SiriCyan)
    colors.forEachIndexed { idx, color ->
        val p = Path()
        val steps = 24
        val phaseShift = idx * 0.9f
        for (s in 0..steps) {
            val t = s.toFloat() / steps
            val x = t * w
            val env = sin(t * PI).toFloat().pow(1.4f)
            val y = midY + sin(t * 2.4f * PI.toFloat() + timeRad * 2.2f + phaseShift) * (h * 0.36f * amplitude * env)
            if (s == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(
            path = p,
            color = color.copy(alpha = 0.88f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

/**
 * Coordinates in-window Clear Glass modal dialogs for Vio (Onboarding, Voice Pickers, Model Downloads, API Keys)
 * inside MainActivity's root Box so every dialog blurs the live app screen using VetroWave's exact
 * HomeLayoutDialog / AlertScaffold Haze glass style.
 */
object VioGlassModalHost {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
    var onDismissCallback by mutableStateOf<(() -> Unit)?>(null)

    fun show(onDismiss: () -> Unit, body: @Composable () -> Unit) {
        onDismissCallback = onDismiss
        content = body
    }

    fun dismiss() {
        val cb = onDismissCallback
        content = null
        onDismissCallback = null
        cb?.invoke()
    }

    fun clear() {
        content = null
        onDismissCallback = null
    }
}

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun VioGlassModalOverlay(
    hazeState: HazeState,
    reduceBlur: Boolean,
    modifier: Modifier = Modifier,
) {
    val activeBody = VioGlassModalHost.content ?: return
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(22.dp)
    val glassBorder = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.14f else 0.08f)

    BackHandler { VioGlassModalHost.dismiss() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = { VioGlassModalHost.dismiss() },
            )
            .padding(horizontal = 20.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
    Column(
            modifier = Modifier
                .widthIn(min = 280.dp, max = 356.dp)
                .fillMaxWidth(0.90f)
                .clip(shape)
                .then(
                    if (reduceBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(MaterialTheme.colorScheme.surface),
                        )
                    },
                )
                .border(0.75.dp, glassBorder, shape)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                ),
        ) {
            activeBody()
        }
    }
}
