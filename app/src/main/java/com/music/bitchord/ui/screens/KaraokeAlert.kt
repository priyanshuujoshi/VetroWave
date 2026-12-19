package com.music.bitchord.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MicExternalOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.ConfirmationAlert
import com.music.bitchord.ui.components.IosMenuShape
import com.music.bitchord.ui.components.LocalAppBackdrop
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.iosMenuColors
import com.music.bitchord.ui.components.iosMenuPanel
import com.music.bitchord.ui.player.KaraokeStatus
import com.music.bitchord.ui.player.additiveChrome
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Settings' question before Karaoke (beta) goes on: Automix stops, the phone may run hot,
 * and a slower phone may not manage it. Raised from Settings, drawn at the app's root where
 * the frosted alerts are; an object rather than state in the root composable, which is as
 * large as the JVM lets a method be.
 */
object KaraokeAlert {
    var asking by mutableStateOf(false)
    var inPlayerSheet by mutableStateOf(false)
    var dismissedWhileConverting by mutableStateOf(false)
    var wasPreparing by mutableStateOf(false)
    var showConvertedBanner by mutableStateOf(false)
}

@Composable
fun KaraokeAlertHost(hazeState: HazeState) {
    if (!KaraokeAlert.inPlayerSheet) {
        KaraokeConversionPopupHost(hazeState = hazeState, backdrop = LocalAppBackdrop.current)
    }
    if (!KaraokeAlert.asking) return
    ConfirmationAlert(
        hazeState = hazeState,
        title = stringResource(R.string.karaoke_enable_title),
        description = stringResource(R.string.karaoke_enable_warning),
        confirmLabel = stringResource(R.string.karaoke_enable),
        onConfirm = {
            KaraokeAlert.asking = false
            AppSettings.setKaraokeFeature(true)
        },
        onDismiss = { KaraokeAlert.asking = false },
    )
}

@Composable
fun PlayerKaraokeConversionSlot(
    hazeState: HazeState,
    backdrop: Backdrop?,
) {
    androidx.compose.runtime.DisposableEffect(Unit) {
        KaraokeAlert.inPlayerSheet = true
        onDispose { KaraokeAlert.inPlayerSheet = false }
    }
    KaraokeConversionPopupHost(hazeState = hazeState, backdrop = backdrop)
}

@Composable
fun KaraokeConversionPopupHost(
    hazeState: HazeState,
    backdrop: Backdrop? = null,
) {
    val karaokeOn by AppSettings.karaokeEnabled.collectAsStateWithLifecycle()
    val status by AppSettings.karaokeStatus.collectAsStateWithLifecycle()
    val progress by AppSettings.karaokeProgress.collectAsStateWithLifecycle()
    val plain by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()

    LaunchedEffect(karaokeOn, status) {
        if (!karaokeOn) {
            KaraokeAlert.dismissedWhileConverting = false
            KaraokeAlert.wasPreparing = false
            KaraokeAlert.showConvertedBanner = false
        } else if (status == KaraokeStatus.Preparing) {
            KaraokeAlert.wasPreparing = true
            KaraokeAlert.showConvertedBanner = false
        } else if (status == KaraokeStatus.Singing && KaraokeAlert.wasPreparing) {
            KaraokeAlert.wasPreparing = false
            KaraokeAlert.dismissedWhileConverting = false
            KaraokeAlert.showConvertedBanner = true
            delay(3_500L)
            KaraokeAlert.showConvertedBanner = false
        } else if (status == KaraokeStatus.Failed || status == KaraokeStatus.NotOnThisOutput) {
            KaraokeAlert.wasPreparing = false
        }
    }

    val convertingVisible = karaokeOn && status == KaraokeStatus.Preparing && !KaraokeAlert.dismissedWhileConverting
    val visible = convertingVisible || KaraokeAlert.showConvertedBanner

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
        ) {
            val menuColors = iosMenuColors()
            val pct = (progress.coerceIn(0f, 1f) * 100f).roundToInt()

            Box(
                modifier = Modifier
                    .widthIn(max = 390.dp)
                    .fillMaxWidth()
                    .iosMenuPanel(
                        colors = menuColors,
                        translucent = true,
                        backdrop = backdrop,
                        hazeState = hazeState,
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (menuColors.dark && !plain) {
                                Modifier.additiveChrome(true)
                            } else {
                                Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(menuColors.pressed),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (convertingVisible) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = menuColors.label,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = menuColors.label,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (convertingVisible) {
                                    "Preparing karaoke..."
                                } else {
                                    "Karaoke ready"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                ),
                                color = menuColors.label,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (convertingVisible) {
                                    if (pct > 0) "Buffering stems ($pct%) — unlocking playback" else "Preparing Instant Karaoke — unlocking in seconds"
                                } else {
                                    "Adjust vocals & backing mix live"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = menuColors.secondaryLabel,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (convertingVisible) KaraokeAlert.dismissedWhileConverting = true
                                    KaraokeAlert.showConvertedBanner = false
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (convertingVisible) Icons.Rounded.Close else Icons.Rounded.MicExternalOn,
                                contentDescription = null,
                                tint = menuColors.secondaryLabel,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    if (convertingVisible) {
                        Spacer(Modifier.height(10.dp))
                        val animatedProgress by animateFloatAsState(
                            targetValue = progress.coerceIn(0.02f, 1f),
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                            label = "karaoke_progress_fill",
                        )
                        val accent = MaterialTheme.colorScheme.primary
                        val trackTint = menuColors.separator.copy(alpha = if (menuColors.dark) 0.55f else 0.70f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(trackTint),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedProgress)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                accent.copy(alpha = 0.88f),
                                                menuColors.label,
                                            ),
                                        ),
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}
