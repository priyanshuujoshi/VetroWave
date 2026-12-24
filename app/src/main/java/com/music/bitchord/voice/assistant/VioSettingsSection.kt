package com.music.bitchord.voice.assistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.screens.RowDivider
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsRow
import com.music.bitchord.ui.screens.SettingsSubRow
import kotlinx.coroutines.launch

private enum class VioDialogKind {
    NONE,
    WAKE_NAME,
    CAR_MIC,
    SPOKEN_LANG,
    UNDERSTAND_SPEECH,
    OFFLINE_WHISPER,
    CUSTOM_API_VOICE,
    ANIMATION,
    BUTTON_STYLE,
    API_KEYS,
    FEEDBACK,
}

@Composable
private fun VioSubPageHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = cs.onBackground,
            )
        }
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = cs.onBackground,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun VioSettingsSection(
    onRequestMicPermission: () -> Unit,
    onSettingsMutated: () -> Unit,
    onPreviewWakeWordAck: (WakeWord) -> Unit = {},
    onPreviewVoice: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val betaEnabled by AssistantSettingsStore.betaEnabled.collectAsState()
    val wakeWord by AssistantSettingsStore.wakeWord.collectAsState()
    val handsFree by AssistantSettingsStore.handsFreeEnabled.collectAsState()
    val keepMinimized by AssistantSettingsStore.keepListeningMinimized.collectAsState()
    val continuousConversation by AssistantSettingsStore.continuousConversation.collectAsState()
    val buttonStyle by AssistantSettingsStore.buttonStyle.collectAsState()
    val animPreset by AssistantSettingsStore.animationPreset.collectAsState()
    val speechEngine by AssistantSettingsStore.speechEngine.collectAsState()
    val speechLanguage by AssistantSettingsStore.speechLanguage.collectAsState()
    val offlineTier by AssistantSettingsStore.offlineAsrTier.collectAsState()
    val speakResponses by AssistantSettingsStore.speakResponses.collectAsState()
    val wakeAckEnabled by AssistantSettingsStore.wakeAckEnabled.collectAsState()
    val bargeInEnabled by AssistantSettingsStore.bargeInEnabled.collectAsState()
    val voicePreset by AssistantSettingsStore.voicePreset.collectAsState()
    val voiceGender by AssistantSettingsStore.voiceGender.collectAsState()
    val byokTtsService by AssistantSettingsStore.byokTtsService.collectAsState()
    val openAiVoice by AssistantSettingsStore.openAiVoice.collectAsState()
    val geminiVoice by AssistantSettingsStore.geminiVoice.collectAsState()
    val llmFallback by AssistantSettingsStore.llmFallbackEnabled.collectAsState()
    val groqKey by AssistantSettingsStore.groqKey.collectAsState()
    val geminiKey by AssistantSettingsStore.geminiKey.collectAsState()
    val openAiKey by AssistantSettingsStore.openAiKey.collectAsState()
    val ttsKey by AssistantSettingsStore.ttsKey.collectAsState()
    val voicePace by AssistantSettingsStore.voicePace.collectAsState()
    val onboardingDone by AssistantSettingsStore.onboardingDone.collectAsState()
    val kwsBoostScore by AssistantSettingsStore.kwsBoostScore.collectAsState()
    val kwsThreshold by AssistantSettingsStore.kwsThreshold.collectAsState()
    val autoSleepEnabled by AssistantSettingsStore.autoSleepEnabled.collectAsState()
    val handsFreeAsleep by AssistantSettingsStore.handsFreeAsleep.collectAsState()
    val carConnected by AssistantSettingsStore.carConnected.collectAsState()
    val carMicSource by AssistantSettingsStore.carMicSource.collectAsState()
    val modelStatus by VoiceModelDownloader.status.collectAsState()

    var showSetup by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf(VioDialogKind.NONE) }

    val uiLang = VioL10n.activeLang()
    fun s(key: String) = VioL10n.t(uiLang, key)

    LaunchedEffect(Unit) {
        VoiceModelDownloader.refreshStatus(context)
    }

    DisposableEffect(Unit) {
        onDispose { VioGlassModalHost.clear() }
    }

    if (showSetup) {
        BackHandler { showSetup = false }
    }

    val anyWhisperReady = modelStatus.asrInstalled || OfflineAsrTier.entries.any {
        VoiceModelDownloader.isWhisperInstalled(context, it)
    }
    val whisperReady = VoiceModelDownloader.isWhisperInstalled(context, offlineTier) || anyWhisperReady
    val hasSttApiKey = groqKey.isNotBlank() || openAiKey.isNotBlank() || geminiKey.isNotBlank()
    val configuredKeyCount = listOf(groqKey, geminiKey, openAiKey, ttsKey).count { it.isNotBlank() }

    Column(modifier = modifier.fillMaxWidth()) {
        if (showSetup) {
            VioSubPageHeader(
                title = s("setup"),
                subtitle = s("setup_sub"),
                onBack = { showSetup = false },
            )
            SettingsGroup(topSpacing = 6.dp) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    VioOnboardingDialog(
                        onRequestMicPermission = onRequestMicPermission,
                        onPreviewWakeWordAck = onPreviewWakeWordAck,
                        onPreviewVoice = onPreviewVoice,
                        onCompleted = {
                            onSettingsMutated()
                            showSetup = false
                        },
                        onDismiss = { showSetup = false },
                    )
                }
            }
            return
        }

        // 1) Master Toggle & Setup Wizard
        SettingsGroup(
            header = s("vio_header"),
            footer = if (!betaEnabled) s("vio_master_footer") else VioL10n.f(uiLang, "group_wake_footer", wakeWord.displayName),
            topSpacing = 8.dp,
        ) {
            SettingsSubRow(
                title = s("vio_master"),
                badge = "Beta",
                subtitle = s("vio_master_sub"),
                checked = betaEnabled,
                onCheckedChange = { on ->
                    AssistantSettingsStore.setBetaEnabled(on)
                    onSettingsMutated()
                    if (on && !onboardingDone) {
                        showSetup = true
                    }
                },
            )
            if (betaEnabled) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = s("setup"),
                    subtitle = s("setup_sub"),
                    value = if (onboardingDone) s("calibrated") else s("setup_btn"),
                    onClick = { showSetup = true },
                )
            }
        }

        if (!betaEnabled) return

        // 2) Wake & Listening (Flat & Scannable)
        SettingsGroup(header = s("group_wake")) {
            SettingsRow(
                icon = Icons.Rounded.RecordVoiceOver,
                title = s("wake_name"),
                subtitle = "Call \"Hey ${wakeWord.displayName}\"",
                value = wakeWord.displayName,
                onClick = { activeDialog = VioDialogKind.WAKE_NAME },
            )
            RowDivider()
            SettingsSubRow(
                title = s("hands_free"),
                subtitle = if (handsFree && handsFreeAsleep) {
                    "Asleep after 3m pause · Tap the Vio button or play music to wake"
                } else {
                    VioL10n.f(uiLang, "hands_free_sub", wakeWord.displayName)
                },
                checked = handsFree,
                onCheckedChange = { on ->
                    if (!on) {
                        AssistantSettingsStore.setPendingHandsFreeOnPermission(false)
                        AssistantSettingsStore.setHandsFreeEnabled(false)
                        onSettingsMutated()
                    } else {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasMic) {
                            AssistantSettingsStore.setPendingHandsFreeOnPermission(false)
                            AssistantSettingsStore.setHandsFreeEnabled(true)
                            onSettingsMutated()
                        } else {
                            AssistantSettingsStore.setPendingHandsFreeOnPermission(true)
                            onRequestMicPermission()
                        }
                    }
                },
            )
            if (handsFree) {
                SettingsSubRow(
                    title = s("keep_min"),
                    subtitle = s("keep_min_sub"),
                    checked = keepMinimized,
                    indent = 14.dp,
                    onCheckedChange = { on ->
                        AssistantSettingsStore.setKeepListeningMinimized(on)
                        onSettingsMutated()
                    },
                )
                SettingsSubRow(
                    title = "Auto-Sleep After 3m Pause",
                    subtitle = if (handsFreeAsleep) "Currently asleep (resumes when you play music or tap Vio)" else "Pause wake listening after 3 minutes of inactivity",
                    checked = autoSleepEnabled,
                    indent = 14.dp,
                    onCheckedChange = { on ->
                        AssistantSettingsStore.setAutoSleepEnabled(on)
                        onSettingsMutated()
                    },
                )
            }
            RowDivider()
            SettingsSubRow(
                title = s("wake_ack_toggle"),
                subtitle = s("wake_ack_toggle_sub"),
                checked = wakeAckEnabled,
                onCheckedChange = { on ->
                    AssistantSettingsStore.setWakeAckEnabled(on)
                    onSettingsMutated()
                },
            )
            RowDivider()
            SettingsSubRow(
                title = s("barge_in_toggle"),
                subtitle = s("barge_in_toggle_sub"),
                checked = bargeInEnabled,
                onCheckedChange = { on ->
                    AssistantSettingsStore.setBargeInEnabled(on)
                    onSettingsMutated()
                },
            )
            RowDivider()
            SettingsSubRow(
                title = s("continuous"),
                subtitle = s("continuous_sub"),
                checked = continuousConversation,
                onCheckedChange = { on ->
                    AssistantSettingsStore.setContinuousConversation(on)
                    onSettingsMutated()
                },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.GraphicEq,
                title = "Wake Sensitivity",
                subtitle = "Tune wake-word detection for quiet rooms or loud speaker playback",
                value = when {
                    kwsBoostScore >= 3.18f -> "Loud Music"
                    kwsBoostScore < 2.95f -> "Quiet Room"
                    else -> "Balanced"
                },
                onClick = {
                    // Cycle Balanced (3.10/0.058) -> Loud Music (3.25/0.050) -> Quiet Room (2.70/0.085)
                    when {
                        kwsBoostScore < 2.95f -> {
                            AssistantSettingsStore.setKwsBoostScore(3.10f)
                            AssistantSettingsStore.setKwsThreshold(0.058f)
                        }
                        kwsBoostScore < 3.18f -> {
                            AssistantSettingsStore.setKwsBoostScore(3.25f)
                            AssistantSettingsStore.setKwsThreshold(0.050f)
                        }
                        else -> {
                            AssistantSettingsStore.setKwsBoostScore(2.70f)
                            AssistantSettingsStore.setKwsThreshold(0.085f)
                        }
                    }
                    onSettingsMutated()
                },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Mic,
                title = "Car Microphone",
                subtitle = if (carConnected) "Android Auto connected · ${carMicSource.subtitle}" else carMicSource.subtitle,
                value = carMicSource.label,
                onClick = { activeDialog = VioDialogKind.CAR_MIC },
            )
        }

        // 3) Voice Response (Female / Male Selection, Presets, Preview & Per-Language Tester)
        SettingsGroup(header = s("group_voice")) {
            SettingsSubRow(
                title = s("speak_answers"),
                subtitle = s("speak_answers_sub"),
                checked = speakResponses,
                onCheckedChange = { on ->
                    AssistantSettingsStore.setSpeakResponses(on)
                    onSettingsMutated()
                },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.RecordVoiceOver,
                title = "Voice Gender",
                subtitle = "Used across English, Hindi, Spanish, Portuguese & French (tap to switch)",
                value = voiceGender.label,
                onClick = {
                    val next = if (voiceGender == VoiceGender.FEMALE) VoiceGender.MALE else VoiceGender.FEMALE
                    AssistantSettingsStore.setVoiceGender(next)
                    onSettingsMutated()
                    Toast.makeText(context, "Voice set to ${next.label}", Toast.LENGTH_SHORT).show()
                },
            )
            VioVoicePreset.entries.forEach { preset ->
                RowDivider()
                GlassCheckRow(
                    title = preset.label,
                    subtitle = preset.subtitle,
                    selected = voicePreset == preset,
                    onClick = {
                        AssistantSettingsStore.setVoicePreset(preset)
                        onSettingsMutated()
                    },
                )
            }
            if (voicePreset == VioVoicePreset.CUSTOM_API) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = s("api_voice_service"),
                    subtitle = byokTtsService.label,
                    value = when (byokTtsService) {
                        ByokTtsService.OPENAI -> openAiVoice.ifBlank { "nova" }
                        ByokTtsService.GEMINI -> geminiVoice.ifBlank { "Aoede" }
                        else -> s("optional")
                    },
                    onClick = { activeDialog = VioDialogKind.CUSTOM_API_VOICE },
                )
            }
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.PlayArrow,
                title = s("preview_voice"),
                subtitle = VioL10n.f(uiLang, "preview_voice_sub", wakeWord.displayName, String.format("%.2fx", voicePace)),
                onClick = onPreviewVoice,
            )
            RowDivider()
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Offline Neural Voice Pack (Supertonic 3 int8 · ~139 MB)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "Adds human-like Female (F1–F4) & Male (M1–M4) offline voices across English, Hindi, Spanish, Portuguese, French & 26 more languages. Kept out of APK. Weights use OpenRAIL-M license (ethical use terms; sherpa-onnx engine is Apache-2.0).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    modelStatus.ttsDetail?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (modelStatus.ttsDownloading) {
                        LinearProgressIndicator(
                            progress = { modelStatus.ttsProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !modelStatus.ttsDownloading,
                            onClick = { VoiceModelDownloader.startDownloadSupertonic3(context) },
                        ) {
                            Text(
                                when {
                                    modelStatus.ttsDownloading -> "Downloading..."
                                    modelStatus.supertonicInstalled -> "Downloaded ✓"
                                    else -> "Download (~139 MB)"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (modelStatus.supertonicInstalled && !modelStatus.ttsDownloading) {
                            OutlinedButton(
                                onClick = { VoiceModelDownloader.deleteSupertonic3(context) },
                            ) {
                                Text("Delete Pack", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // 4) Understanding & Languages (Device Speech Default + Optional Whisper)
        SettingsGroup(header = s("group_speech"), footer = s("spoken_lang_sub")) {
            SettingsRow(
                icon = Icons.Rounded.Language,
                title = s("spoken_lang"),
                subtitle = s("spoken_lang_sub"),
                value = speechLanguage.label.substringBefore(" ·"),
                onClick = { activeDialog = VioDialogKind.SPOKEN_LANG },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Mic,
                title = s("understand"),
                subtitle = if (speechEngine == AssistantSpeechEngine.OFFLINE_ONLY && !whisperReady) {
                    "No offline model downloaded — tap Offline Whisper Model below to download"
                } else {
                    speechEngine.subtitle
                },
                value = speechEngine.label,
                onClick = { activeDialog = VioDialogKind.UNDERSTAND_SPEECH },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Download,
                title = s("offline_model"),
                subtitle = modelStatus.whisperDetail ?: if (whisperReady) "${offlineTier.label} ✓" else offlineTier.subtitle,
                value = when {
                    modelStatus.downloading && modelStatus.whisperDetail != null -> "${(modelStatus.progress * 100).toInt()}%"
                    whisperReady -> s("downloaded")
                    else -> offlineTier.approxSizeLabel
                },
                onClick = { activeDialog = VioDialogKind.OFFLINE_WHISPER },
            )
            if (modelStatus.downloading) {
                LinearProgressIndicator(
                    progress = { modelStatus.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .height(4.dp)
                        .clip(CircleShape),
                )
            }
        }

        // 5) Look, API Keys & Diagnostics
        SettingsGroup(header = s("group_keys")) {
            SettingsRow(
                icon = Icons.Rounded.GraphicEq,
                title = s("anim"),
                subtitle = animPreset.subtitle,
                value = animPreset.label.substringBefore(" ("),
                onClick = { activeDialog = VioDialogKind.ANIMATION },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.AutoAwesome,
                title = s("btn_style"),
                subtitle = buttonStyle.subtitle,
                value = buttonStyle.label,
                onClick = { activeDialog = VioDialogKind.BUTTON_STYLE },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Key,
                title = s("api_keys"),
                subtitle = s("api_keys_sub"),
                value = if (configuredKeyCount > 0) VioL10n.f(uiLang, "keys_set", configuredKeyCount) else s("optional"),
                onClick = { activeDialog = VioDialogKind.API_KEYS },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Email,
                title = s("fb_row_title"),
                subtitle = s("fb_row_sub"),
                onClick = { activeDialog = VioDialogKind.FEEDBACK },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.BugReport,
                title = s("copy_log"),
                subtitle = s("copy_log_sub"),
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val logText = AssistantSettingsStore.buildRedactedDebugLog()
                    cm?.setPrimaryClip(ClipData.newPlainText("VetroWave Vio Debug Log", logText))
                    Toast.makeText(context, "Copied redacted Vio log", Toast.LENGTH_SHORT).show()
                },
            )
        }
    }

    // Single-tap Modal Dialogs (No nested sub-page maze)
    when (activeDialog) {
        VioDialogKind.WAKE_NAME -> RadioPickerDialog(
            title = s("dlg_wake_title"),
            items = WakeWord.entries,
            selected = wakeWord,
            labelOf = { it.displayName },
            subtitleOf = { "Call \"Hey ${it.displayName}\"" },
            onSelect = {
                AssistantSettingsStore.setWakeWord(it)
                onSettingsMutated()
            },
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.CAR_MIC -> RadioPickerDialog(
            title = "Car Microphone",
            items = CarMicSource.entries,
            selected = carMicSource,
            labelOf = { it.label },
            subtitleOf = { it.subtitle },
            onSelect = {
                AssistantSettingsStore.setCarMicSource(it)
                onSettingsMutated()
            },
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.SPOKEN_LANG -> RadioPickerDialog(
            title = s("dlg_spoken_lang_title"),
            items = AssistantLanguage.entries,
            selected = speechLanguage,
            labelOf = { it.label },
            onSelect = {
                AssistantSettingsStore.setSpeechLanguage(it)
                onSettingsMutated()
            },
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.UNDERSTAND_SPEECH -> {
            val speechOptions = if (hasSttApiKey) {
                listOf(
                    AssistantSpeechEngine.AUTOMATIC,
                    AssistantSpeechEngine.OFFLINE_ONLY,
                    AssistantSpeechEngine.USE_API_KEY,
                )
            } else {
                listOf(
                    AssistantSpeechEngine.AUTOMATIC,
                    AssistantSpeechEngine.OFFLINE_ONLY,
                )
            }
            RadioPickerDialog(
                title = s("dlg_understand_title"),
                items = speechOptions,
                selected = speechEngine,
                labelOf = { it.label },
                subtitleOf = { it.subtitle },
                onSelect = { chosen ->
                    AssistantSettingsStore.setSpeechEngine(chosen)
                    onSettingsMutated()
                    if (chosen == AssistantSpeechEngine.OFFLINE_ONLY && !whisperReady) {
                        Toast.makeText(context, "Download an offline model to use Offline only", Toast.LENGTH_SHORT).show()
                        activeDialog = VioDialogKind.OFFLINE_WHISPER
                    } else {
                        activeDialog = VioDialogKind.NONE
                    }
                },
                onDismiss = { activeDialog = VioDialogKind.NONE },
                dismissOnSelect = false,
            )
        }

        VioDialogKind.ANIMATION -> RadioPickerDialog(
            title = s("dlg_anim_title"),
            items = AssistantAnimationPreset.entries,
            selected = animPreset,
            labelOf = { it.label },
            subtitleOf = { it.subtitle },
            onSelect = {
                AssistantSettingsStore.setAnimationPreset(it)
                onSettingsMutated()
            },
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.BUTTON_STYLE -> RadioPickerDialog(
            title = s("dlg_btn_style_title"),
            items = AssistantButtonStyle.entries,
            selected = buttonStyle,
            labelOf = { it.label },
            subtitleOf = { it.subtitle },
            onSelect = {
                AssistantSettingsStore.setButtonStyle(it)
                onSettingsMutated()
            },
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.CUSTOM_API_VOICE -> CustomApiVoiceDialog(
            byokTtsService = byokTtsService,
            openAiVoice = openAiVoice,
            geminiVoice = geminiVoice,
            onMutated = onSettingsMutated,
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.OFFLINE_WHISPER -> OfflineWhisperDialog(
            offlineTier = offlineTier,
            modelStatus = modelStatus,
            onMutated = onSettingsMutated,
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.API_KEYS -> VioApiKeysDialog(
            initialGroq = groqKey,
            initialGemini = geminiKey,
            initialOpenAi = openAiKey,
            initialTts = ttsKey,
            initialLlm = llmFallback,
            onMutated = onSettingsMutated,
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.FEEDBACK -> VioFeedbackDialog(
            wakeWord = wakeWord,
            speechEngine = speechEngine,
            onDismiss = { activeDialog = VioDialogKind.NONE },
        )

        VioDialogKind.NONE -> Unit
    }
}

@Composable
private fun CustomApiVoiceDialog(
    byokTtsService: ByokTtsService,
    openAiVoice: String,
    geminiVoice: String,
    onMutated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val lang = VioL10n.activeLang()
    VioThemedDialog(
        title = VioL10n.t(lang, "dlg_byok_service_title"),
        subtitle = VioL10n.t(lang, "dlg_byok_sub"),
        onDismiss = onDismiss,
        actions = {
            TextButton(onClick = onDismiss) {
                Text(VioL10n.t(lang, "done"), fontWeight = FontWeight.W600, color = MaterialTheme.colorScheme.primary)
            }
        },
    ) {
        ByokTtsService.entries.forEachIndexed { idx, svc ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            GlassCheckRow(
                title = svc.label,
                selected = byokTtsService == svc,
                onClick = {
                    AssistantSettingsStore.setByokTtsService(svc)
                    onMutated()
                },
            )
        }
        if (byokTtsService == ByokTtsService.OPENAI || byokTtsService == ByokTtsService.GEMINI) {
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            val isGemini = byokTtsService == ByokTtsService.GEMINI
            val items = if (isGemini) VioVoiceCatalog.geminiVoices else VioVoiceCatalog.openAiVoices
            val current = if (isGemini) geminiVoice.ifBlank { "Aoede" } else openAiVoice.ifBlank { "nova" }
            items.forEach { vn ->
                GlassCheckRow(
                    title = vn.replaceFirstChar { c -> c.uppercase() },
                    selected = vn == current,
                    onClick = {
                        if (isGemini) AssistantSettingsStore.setGeminiVoice(vn)
                        else AssistantSettingsStore.setOpenAiVoice(vn)
                        onMutated()
                    },
                )
            }
        }
    }
}

@Composable
private fun OfflineWhisperDialog(
    offlineTier: OfflineAsrTier,
    modelStatus: ModelDownloadStatus,
    onMutated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val lang = VioL10n.activeLang()
    val tierReady = VoiceModelDownloader.isWhisperInstalled(context, offlineTier)
    VioThemedDialog(
        title = VioL10n.t(lang, "dlg_offline_title"),
        subtitle = VioL10n.t(lang, "dlg_offline_sub"),
        onDismiss = onDismiss,
        actions = {
            if (modelStatus.asrInstalled) {
                TextButton(onClick = {
                    VoiceModelDownloader.deleteModels(context)
                    onMutated()
                }) { Text(VioL10n.t(lang, "remove"), color = cs.error) }
            }
            TextButton(onClick = onDismiss) {
                Text(VioL10n.t(lang, "close"), fontWeight = FontWeight.W600, color = cs.primary)
            }
        },
    ) {
        OfflineAsrTier.entries.forEachIndexed { idx, tier ->
            val ready = VoiceModelDownloader.isWhisperInstalled(context, tier)
            if (idx > 0) HorizontalDivider(color = cs.onSurface.copy(alpha = 0.08f))
            GlassCheckRow(
                title = if (ready) "${tier.label} · ${VioL10n.t(lang, "downloaded")}" else tier.label,
                subtitle = tier.subtitle,
                selected = offlineTier == tier,
                onClick = {
                    AssistantSettingsStore.setOfflineAsrTier(tier)
                    VoiceModelDownloader.refreshStatus(context)
                    WhisperNativeBridge.releaseCommandModel()
                    onMutated()
                },
            )
        }
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Button(
                enabled = !modelStatus.downloading && !tierReady,
                onClick = { VoiceModelDownloader.startDownloadVoicePack(context, offlineTier) },
            ) {
                Text(
                    when {
                        modelStatus.downloading -> "${(modelStatus.progress * 100).toInt()}%"
                        tierReady -> VioL10n.t(lang, "downloaded")
                        else -> VioL10n.f(lang, "download_size", offlineTier.approxSizeLabel)
                    },
                )
            }
        }
        if (modelStatus.downloading) {
            LinearProgressIndicator(
                progress = { modelStatus.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(4.dp)
                    .clip(CircleShape),
            )
        }
        modelStatus.detail?.let { det ->
            Text(
                det,
                style = MaterialTheme.typography.bodySmall,
                color = cs.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun GlassCheckRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                fontWeight = if (selected) FontWeight.W600 else FontWeight.Normal,
                color = cs.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = cs.onSurface.copy(alpha = 0.58f),
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = cs.primary,
            )
        }
    }
}

@Composable
private fun VioThemedDialog(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cs.surface,
            border = BorderStroke(0.75.dp, cs.outline.copy(alpha = 0.45f)),
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = cs.onSurface.copy(alpha = 0.10f), thickness = 0.75.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    content()
                }
                HorizontalDivider(color = cs.onSurface.copy(alpha = 0.10f), thickness = 0.75.dp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    actions()
                }
            }
        }
    }
}

@Composable
private fun <T> RadioPickerDialog(
    title: String,
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    subtitleOf: ((T) -> String)? = null,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    dismissOnSelect: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    val lang = VioL10n.activeLang()
    VioThemedDialog(
        title = title,
        onDismiss = onDismiss,
        actions = {
            TextButton(onClick = onDismiss) {
                Text(VioL10n.t(lang, "done"), fontWeight = FontWeight.W600, color = cs.primary)
            }
        },
    ) {
        items.forEachIndexed { idx, item ->
            if (idx > 0) {
                HorizontalDivider(color = cs.onSurface.copy(alpha = 0.08f), thickness = 0.75.dp)
            }
            GlassCheckRow(
                title = labelOf(item),
                subtitle = subtitleOf?.invoke(item),
                selected = item == selected,
                onClick = {
                    onSelect(item)
                    if (dismissOnSelect) onDismiss()
                },
            )
        }
    }
}

@Composable
private fun VioApiKeysDialog(
    initialGroq: String,
    initialGemini: String,
    initialOpenAi: String,
    initialTts: String,
    initialLlm: Boolean,
    onMutated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var groqDraft by remember(initialGroq) { mutableStateOf(initialGroq) }
    var geminiDraft by remember(initialGemini) { mutableStateOf(initialGemini) }
    var openAiDraft by remember(initialOpenAi) { mutableStateOf(initialOpenAi) }
    var ttsDraft by remember(initialTts) { mutableStateOf(initialTts) }
    var llmOn by remember(initialLlm) { mutableStateOf(initialLlm) }
    var showKeys by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    val visual = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
    val lang = VioL10n.activeLang()

    VioThemedDialog(
        title = VioL10n.t(lang, "api_keys"),
        subtitle = VioL10n.t(lang, "api_keys_sub"),
        onDismiss = onDismiss,
        actions = {
            TextButton(onClick = {
                onMutated()
                onDismiss()
            }) { Text(VioL10n.t(lang, "save"), fontWeight = FontWeight.W600, color = MaterialTheme.colorScheme.primary) }
        },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            OutlinedTextField(
                value = groqDraft,
                onValueChange = {
                    groqDraft = it
                    AssistantSettingsStore.setGroqKey(it)
                },
                label = { Text(VioL10n.t(lang, "groq_key_label")) },
                placeholder = { Text("gsk_...") },
                singleLine = true,
                visualTransformation = visual,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !testing,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        testing = true
                        testResult = VioL10n.t(lang, "testing_groq")
                        scope.launch {
                            testResult = when (val res = GroqSttClient.testApiKey(groqDraft)) {
                                is KeyTestResult.Ok -> res.detail
                                is KeyTestResult.Failed -> res.reason
                            }
                            testing = false
                        }
                    },
                ) { Text(if (testing) VioL10n.t(lang, "testing_groq") else VioL10n.t(lang, "test_groq")) }
                TextButton(onClick = { showKeys = !showKeys }) {
                    Text(if (showKeys) VioL10n.t(lang, "ob_hide") else VioL10n.t(lang, "ob_show"))
                }
            }
            testResult?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            OutlinedTextField(
                value = geminiDraft,
                onValueChange = {
                    geminiDraft = it
                    AssistantSettingsStore.setGeminiKey(it)
                },
                label = { Text(VioL10n.t(lang, "ob_opt_gemini")) },
                placeholder = { Text("AIza...") },
                singleLine = true,
                visualTransformation = visual,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = openAiDraft,
                onValueChange = {
                    openAiDraft = it
                    AssistantSettingsStore.setOpenAiKey(it)
                },
                label = { Text(VioL10n.t(lang, "ob_opt_openai")) },
                placeholder = { Text("sk-...") },
                singleLine = true,
                visualTransformation = visual,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = ttsDraft,
                onValueChange = {
                    ttsDraft = it
                    AssistantSettingsStore.setTtsKey(it)
                },
                label = { Text("${VioL10n.t(lang, "optional")} Fish Audio / ElevenLabs") },
                singleLine = true,
                visualTransformation = visual,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        llmOn = !llmOn
                        AssistantSettingsStore.setLlmFallbackEnabled(llmOn)
                        onMutated()
                    }
                    .padding(vertical = 4.dp),
            ) {
                Text(VioL10n.t(lang, "api_qa_toggle"), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IosSwitch(checked = llmOn, onCheckedChange = {
                    llmOn = it
                    AssistantSettingsStore.setLlmFallbackEnabled(it)
                    onMutated()
                })
            }
        }
    }
}

@Composable
private fun VioFeedbackDialog(
    wakeWord: WakeWord,
    speechEngine: AssistantSpeechEngine,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lang = VioL10n.activeLang()
    var songsInput by remember { mutableStateOf("") }
    var feedbackInput by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    VioThemedDialog(
        title = VioL10n.t(lang, "fb_dlg_title"),
        subtitle = VioL10n.t(lang, "fb_dlg_sub"),
        onDismiss = onDismiss,
        actions = {
            TextButton(onClick = onDismiss) { Text(VioL10n.t(lang, "cancel")) }
            TextButton(onClick = {
                val songsClean = songsInput.trim()
                val notesClean = feedbackInput.trim()
                if (songsClean.isEmpty() && notesClean.isEmpty()) {
                    validationError = VioL10n.t(lang, "fb_empty_err")
                    return@TextButton
                }
                val subject = if (songsClean.isNotEmpty()) {
                    "VetroWave Mobile Feedback — Song Report (${songsClean.take(45)})"
                } else {
                    "VetroWave Mobile Feedback"
                }
                val redactedLog = AssistantSettingsStore.buildRedactedDebugLog()
                val body = buildString {
                    appendLine("=== VetroWave Mobile Feedback ===")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
                    appendLine("Vio Wake Word: Hey ${wakeWord.displayName}")
                    appendLine("Speech Engine: ${speechEngine.label}")
                    appendLine()
                    if (songsClean.isNotEmpty()) {
                        appendLine("[Songs Vio Didn't Play]")
                        appendLine(songsClean)
                        appendLine()
                    }
                    if (notesClean.isNotEmpty()) {
                        appendLine("[Other Feedback / Issues]")
                        appendLine(notesClean)
                        appendLine()
                    }
                    appendLine("[Diagnostics]")
                    appendLine("App Language: $lang")
                    appendLine()
                    appendLine(redactedLog)
                }
                val logUri = runCatching {
                    val sharedDir = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
                    val logFile = java.io.File(sharedDir, "vio_debug_log.txt").apply { writeText(redactedLog) }
                    androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        logFile,
                    )
                }.getOrNull()

                val mailIntent = if (logUri != null) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                        putExtra(Intent.EXTRA_EMAIL, arrayOf("zeusliveff@gmail.com"))
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                        putExtra(Intent.EXTRA_STREAM, logUri)
                        clipData = ClipData.newRawUri("Vio Debug Log", logUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                } else {
                    val mailUri = Uri.parse(
                        "mailto:zeusliveff@gmail.com?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}",
                    )
                    Intent(Intent.ACTION_SENDTO, mailUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                val opened = runCatching {
                    context.startActivity(mailIntent)
                    true
                }.getOrDefault(false) || if (logUri != null) {
                    val fallbackUri = Uri.parse(
                        "mailto:zeusliveff@gmail.com?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}",
                    )
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_SENDTO, fallbackUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }.getOrDefault(false)
                } else false
                if (!opened) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("VetroWave Feedback", "To: zeusliveff@gmail.com\nSubject: $subject\n\n$body"))
                    Toast.makeText(context, "Copied formatted email + debug log for zeusliveff@gmail.com", Toast.LENGTH_LONG).show()
                }
                onDismiss()
            }) {
                Text(VioL10n.t(lang, "fb_send_btn"), fontWeight = FontWeight.W600, color = MaterialTheme.colorScheme.primary)
            }
        },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            OutlinedTextField(
                value = songsInput,
                onValueChange = { songsInput = it; validationError = null },
                label = { Text(VioL10n.t(lang, "fb_songs_label")) },
                placeholder = { Text(VioL10n.t(lang, "fb_songs_hint")) },
                singleLine = false,
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = feedbackInput,
                onValueChange = { feedbackInput = it; validationError = null },
                label = { Text(VioL10n.t(lang, "fb_notes_label")) },
                placeholder = { Text(VioL10n.t(lang, "fb_notes_hint")) },
                singleLine = false,
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "A redacted Vio debug log (vio_debug_log.txt) will be attached automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            validationError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
