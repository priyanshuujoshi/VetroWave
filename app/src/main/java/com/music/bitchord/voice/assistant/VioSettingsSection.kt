package com.music.bitchord.voice.assistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.screens.RowDivider
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsRow
import com.music.bitchord.ui.screens.SettingsSubRow
import kotlinx.coroutines.launch

private enum class VioPickerDialog {
    NONE,
    ONBOARDING,
    WAKE_WORD,
    LANGUAGE,
    SPEECH_ENGINE,
    OFFLINE_MODEL,
    TTS_PROVIDER,
    VOICE_CHOICE,
    BYOK_VOICE_PRESET,
    ANIMATION,
    BUTTON_STYLE,
    API_KEYS,
    FEEDBACK,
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
    val scope = rememberCoroutineScope()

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
    val ttsProvider by AssistantSettingsStore.ttsProvider.collectAsState()
    val freeCloudVoice by AssistantSettingsStore.freeCloudVoice.collectAsState()
    val byokTtsService by AssistantSettingsStore.byokTtsService.collectAsState()
    val piperVoice by AssistantSettingsStore.piperVoice.collectAsState()
    val piperVoicesByLang by AssistantSettingsStore.piperVoicesByLang.collectAsState()
    val openAiVoice by AssistantSettingsStore.openAiVoice.collectAsState()
    val geminiVoice by AssistantSettingsStore.geminiVoice.collectAsState()
    val llmFallback by AssistantSettingsStore.llmFallbackEnabled.collectAsState()
    val groqKey by AssistantSettingsStore.groqKey.collectAsState()
    val geminiKey by AssistantSettingsStore.geminiKey.collectAsState()
    val openAiKey by AssistantSettingsStore.openAiKey.collectAsState()
    val ttsKey by AssistantSettingsStore.ttsKey.collectAsState()
    val voicePace by AssistantSettingsStore.voicePace.collectAsState()
    val onboardingDone by AssistantSettingsStore.onboardingDone.collectAsState()
    val modelStatus by VoiceModelDownloader.status.collectAsState()

    var activeDialog by remember { mutableStateOf(VioPickerDialog.NONE) }
    val uiLang = VioL10n.activeLang()
    fun s(key: String) = VioL10n.t(uiLang, key)

    Column(modifier = modifier.fillMaxWidth()) {
        // Group 1: Master Beta Switch matching VetroWave native Settings look
        SettingsGroup(
            header = s("vio_header"),
            footer = if (!betaEnabled) s("vio_master_footer") else null,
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
                        activeDialog = VioPickerDialog.ONBOARDING
                    }
                },
            )
        }

        if (!betaEnabled) return

        val whisperReady = VoiceModelDownloader.isWhisperInstalled(context, offlineTier)
        val canHandsFreeVerify = true

        // Group 2: Wake Word & Conversation
        SettingsGroup(
            header = s("group_wake"),
            footer = "Wake calling (${wakeWord.displayName}) runs 100% locally via bundled Silero VAD & Whisper Tiny — zero cloud wait.",
        ) {
            SettingsRow(
                icon = Icons.Rounded.AutoAwesome,
                title = s("setup"),
                subtitle = s("setup_sub"),
                value = if (onboardingDone) s("calibrated") else s("setup_btn"),
                onClick = { activeDialog = VioPickerDialog.ONBOARDING },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.RecordVoiceOver,
                title = s("wake_name"),
                subtitle = "\"Hey ${wakeWord.displayName}\", \"Hi ${wakeWord.displayName}\", or \"${wakeWord.displayName}\"",
                value = "${wakeWord.displayName} (${wakeWord.gender.name.lowercase().replaceFirstChar { it.uppercase() }})",
                onClick = { activeDialog = VioPickerDialog.WAKE_WORD },
            )
            RowDivider()
            SettingsSubRow(
                title = s("hands_free"),
                subtitle = if (canHandsFreeVerify) {
                    "Verifies \"${wakeWord.displayName}\" locally before opening"
                } else {
                    "Requires Whisper model or Groq key to filter room noise"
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
            }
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
        }

        // Group 3: Multilingual Speech & Offline Models
        SettingsGroup(
            header = s("group_speech"),
            footer = "Local wake calling & Silero VAD are preloaded in the app. Optionally download Whisper Small Q5 (~181 MB) for offline Hindi/multilingual commands without internet.",
        ) {
            SettingsRow(
                icon = Icons.Rounded.Language,
                title = s("spoken_lang"),
                subtitle = s("spoken_lang_sub"),
                value = speechLanguage.label.substringBefore(" ·"),
                onClick = { activeDialog = VioPickerDialog.LANGUAGE },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Mic,
                title = s("understand"),
                subtitle = speechEngine.subtitle,
                value = speechEngine.label.substringBefore(" ("),
                onClick = { activeDialog = VioPickerDialog.SPEECH_ENGINE },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Download,
                title = s("offline_model"),
                subtitle = modelStatus.whisperDetail ?: if (whisperReady) {
                    "${offlineTier.label} ready offline ✓"
                } else {
                    offlineTier.subtitle
                },
                value = when {
                    modelStatus.downloading && modelStatus.whisperDetail != null -> "${(modelStatus.progress * 100).toInt()}%"
                    whisperReady -> s("ready")
                    else -> offlineTier.approxSizeLabel
                },
                onClick = { activeDialog = VioPickerDialog.OFFLINE_MODEL },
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

        // Group 4: Voice Output
        val currentVoiceLabel = when (ttsProvider) {
            AssistantTtsProvider.FREE_NEURAL -> freeCloudVoice.ifBlank {
                "Auto (${VioVoiceCatalog.defaultFreeCloudForGender(wakeWord.gender)})"
            }
            AssistantTtsProvider.PIPER_LOCAL -> {
                val genderAssigned = AssistantSettingsStore.activePiperByLanguageForGender(wakeWord.gender)
                val activeEnId = genderAssigned["en"]
                    ?: VoiceModelDownloader.findInstalledPiperForLanguage(context, "en", wakeWord.gender)
                val baseName = activeEnId?.let { id ->
                    PiperVoiceCatalog.findById(id)?.displayName?.substringBefore(" (")
                        ?: PiperVoiceOption.fromId(id, wakeWord.gender).label.substringBefore(" (")
                } ?: "${if (wakeWord.gender == VoiceGender.FEMALE) s("female") else s("male")} (${s("download")})"
                val extraLangs = genderAssigned.keys.filter { it != "en" }.map { it.uppercase() }
                if (extraLangs.isEmpty()) baseName else "$baseName + ${extraLangs.joinToString(",")}"
            }
            AssistantTtsProvider.SYSTEM -> "${if (wakeWord.gender == VoiceGender.FEMALE) s("female") else s("male")} (${s("android_label")})"
            AssistantTtsProvider.BYOK_VOICE -> byokTtsService.label
        }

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
                title = s("voice_engine"),
                value = ttsProvider.label.substringBefore(" ("),
                onClick = { activeDialog = VioPickerDialog.TTS_PROVIDER },
            )
            if (ttsProvider != AssistantTtsProvider.SYSTEM) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = when (ttsProvider) {
                        AssistantTtsProvider.BYOK_VOICE -> s("api_voice_service")
                        AssistantTtsProvider.PIPER_LOCAL -> s("piper_catalog_label")
                        else -> s("voice")
                    },
                    value = currentVoiceLabel,
                    onClick = { activeDialog = VioPickerDialog.VOICE_CHOICE },
                )
            }
            if (ttsProvider == AssistantTtsProvider.BYOK_VOICE &&
                (byokTtsService == ByokTtsService.OPENAI || byokTtsService == ByokTtsService.GEMINI)
            ) {
                RowDivider()
                val presetVal = if (byokTtsService == ByokTtsService.GEMINI) {
                    geminiVoice.ifBlank { VioVoiceCatalog.defaultGeminiForGender(wakeWord.gender) }
                } else {
                    openAiVoice.ifBlank { VioVoiceCatalog.defaultOpenAiForGender(wakeWord.gender) }
                }
                SettingsRow(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = if (byokTtsService == ByokTtsService.GEMINI) s("gemini_voice") else s("openai_voice"),
                    value = presetVal,
                    onClick = { activeDialog = VioPickerDialog.BYOK_VOICE_PRESET },
                )
            }
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.PlayArrow,
                title = s("preview_voice"),
                subtitle = VioL10n.f(uiLang, "preview_voice_sub", wakeWord.displayName, String.format("%.2fx", voicePace)),
                onClick = onPreviewVoice,
            )
        }

        // Group 5: Appearance & API Keys
        val configuredKeyCount = listOf(groqKey, geminiKey, openAiKey, ttsKey).count { it.isNotBlank() }
        SettingsGroup(header = s("group_keys")) {
            SettingsRow(
                icon = Icons.Rounded.AutoAwesome,
                title = s("anim"),
                subtitle = animPreset.subtitle,
                value = animPreset.label.substringBefore(" ("),
                onClick = { activeDialog = VioPickerDialog.ANIMATION },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.GraphicEq,
                title = s("btn_style"),
                value = buttonStyle.label,
                onClick = { activeDialog = VioPickerDialog.BUTTON_STYLE },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Key,
                title = s("api_keys"),
                subtitle = s("api_keys_sub"),
                value = if (configuredKeyCount > 0) VioL10n.f(uiLang, "keys_set", configuredKeyCount) else s("optional"),
                onClick = { activeDialog = VioPickerDialog.API_KEYS },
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

        // Group 6: Feedback & Unplayed Song Reports (pre-formatted email -> zeusliveff@gmail.com)
        SettingsGroup(header = s("group_feedback")) {
            SettingsRow(
                icon = Icons.Rounded.Email,
                title = s("fb_row_title"),
                subtitle = s("fb_row_sub"),
                onClick = { activeDialog = VioPickerDialog.FEEDBACK },
            )
        }
    }

    // ---- VetroWave In-Window Clear Glass Modal Host matching Customize Home ----
    DisposableEffect(Unit) {
        onDispose { VioGlassModalHost.clear() }
    }

    LaunchedEffect(activeDialog) {
        if (activeDialog == VioPickerDialog.NONE) {
            VioGlassModalHost.clear()
        } else {
            val capturedKind = activeDialog
            VioGlassModalHost.show(onDismiss = { activeDialog = VioPickerDialog.NONE }) {
                val dlgLang = VioL10n.activeLang()
                fun sf(key: String) = VioL10n.t(dlgLang, key)
                val curWake by AssistantSettingsStore.wakeWord.collectAsState()
                val curLang by AssistantSettingsStore.speechLanguage.collectAsState()
                val curEngine by AssistantSettingsStore.speechEngine.collectAsState()
                val curOfflineTier by AssistantSettingsStore.offlineAsrTier.collectAsState()
                val curTtsProv by AssistantSettingsStore.ttsProvider.collectAsState()
                val curFreeCloud by AssistantSettingsStore.freeCloudVoice.collectAsState()
                val curPiperVoice by AssistantSettingsStore.piperVoice.collectAsState()
                val curPiperByLang by AssistantSettingsStore.piperVoicesByLang.collectAsState()
                val curByokTts by AssistantSettingsStore.byokTtsService.collectAsState()
                val curAnim by AssistantSettingsStore.animationPreset.collectAsState()
                val curOpenAiVoice by AssistantSettingsStore.openAiVoice.collectAsState()
                val curGeminiVoice by AssistantSettingsStore.geminiVoice.collectAsState()
                val curBtnStyle by AssistantSettingsStore.buttonStyle.collectAsState()
                val curStatus by VoiceModelDownloader.status.collectAsState()
                val curGroq by AssistantSettingsStore.groqKey.collectAsState()
                val curGemini by AssistantSettingsStore.geminiKey.collectAsState()
                val curOpenAi by AssistantSettingsStore.openAiKey.collectAsState()
                val curTtsKey by AssistantSettingsStore.ttsKey.collectAsState()
                val curLlm by AssistantSettingsStore.llmFallbackEnabled.collectAsState()

                val dismissModal = {
                    VioGlassModalHost.clear()
                    activeDialog = VioPickerDialog.NONE
                }

                when (capturedKind) {
                    VioPickerDialog.NONE -> Unit
                    VioPickerDialog.ONBOARDING -> {
                        VioOnboardingDialog(
                            onRequestMicPermission = onRequestMicPermission,
                            onPreviewWakeWordAck = onPreviewWakeWordAck,
                            onPreviewVoice = onPreviewVoice,
                            onCompleted = {
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.WAKE_WORD -> {
                        RadioPickerDialog(
                            title = sf("dlg_wake_title"),
                            items = WakeWord.entries,
                            selected = curWake,
                            labelOf = { "${it.displayName} (${if (it.gender == VoiceGender.FEMALE) sf("gender_female_ack") else sf("gender_male_ack")})" },
                            onSelect = {
                                AssistantSettingsStore.setWakeWord(it)
                                onPreviewWakeWordAck(it)
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.LANGUAGE -> {
                        RadioPickerDialog(
                            title = sf("dlg_spoken_lang_title"),
                            items = AssistantLanguage.entries,
                            selected = curLang,
                            labelOf = { it.label },
                            onSelect = {
                                AssistantSettingsStore.setSpeechLanguage(it)
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.SPEECH_ENGINE -> {
                        RadioPickerDialog(
                            title = sf("dlg_understand_title"),
                            items = AssistantSpeechEngine.entries,
                            selected = curEngine,
                            labelOf = { it.label },
                            subtitleOf = { it.subtitle },
                            onSelect = {
                                AssistantSettingsStore.setSpeechEngine(it)
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.OFFLINE_MODEL -> {
                        val cs = MaterialTheme.colorScheme
                        VioThemedDialog(
                            title = sf("dlg_offline_title"),
                            subtitle = sf("dlg_offline_sub"),
                            onDismiss = dismissModal,
                            actions = {
                                if (curStatus.asrInstalled || curStatus.vadInstalled) {
                                    TextButton(onClick = {
                                        VoiceModelDownloader.deleteModels(context)
                                        onSettingsMutated()
                                        dismissModal()
                                    }) { Text(sf("remove"), color = cs.error) }
                                }
                                TextButton(onClick = dismissModal) { Text(sf("close")) }
                                val dialogWhisperReady = VoiceModelDownloader.isWhisperInstalled(context, curOfflineTier)
                                TextButton(
                                    enabled = !curStatus.downloading,
                                    onClick = {
                                        scope.launch {
                                            VoiceModelDownloader.downloadVoicePack(context, curOfflineTier)
                                            onSettingsMutated()
                                        }
                                        dismissModal()
                                    },
                                ) {
                                    Text(
                                        if (dialogWhisperReady) sf("redownload") else VioL10n.f(VioL10n.activeLang(), "download_size", curOfflineTier.approxSizeLabel),
                                        fontWeight = FontWeight.W600,
                                        color = cs.primary,
                                    )
                                }
                            },
                        ) {
                            OfflineAsrTier.entries.forEachIndexed { idx, tier ->
                                val ready = VoiceModelDownloader.isWhisperInstalled(context, tier)
                                val selected = curOfflineTier == tier
                                if (idx > 0) {
                                    HorizontalDivider(color = cs.onSurface.copy(alpha = 0.08f), thickness = 0.75.dp)
                                }
                                GlassCheckRow(
                                    title = if (ready) "${tier.label} ✓" else tier.label,
                                    subtitle = tier.subtitle,
                                    selected = selected,
                                    onClick = {
                                        AssistantSettingsStore.setOfflineAsrTier(tier)
                                        VoiceModelDownloader.refreshStatus(context)
                                        WhisperNativeBridge.releaseCommandModel()
                                        onSettingsMutated()
                                    },
                                )
                            }
                        }
                    }
                    VioPickerDialog.TTS_PROVIDER -> {
                        RadioPickerDialog(
                            title = sf("dlg_voice_engine_title"),
                            items = AssistantTtsProvider.entries,
                            selected = curTtsProv,
                            labelOf = { it.label },
                            onSelect = {
                                AssistantSettingsStore.setTtsProvider(it)
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.VOICE_CHOICE -> {
                        when (curTtsProv) {
                            AssistantTtsProvider.FREE_NEURAL -> {
                                val options = listOf("") + VioVoiceCatalog.freeCloudVoices.map { it.id }
                                val dialogLang = VioL10n.activeLang()
                                RadioPickerDialog(
                                    title = VioL10n.t(dialogLang, "dlg_free_cloud_title"),
                                    items = options,
                                    selected = curFreeCloud,
                                    labelOf = { id ->
                                        if (id.isBlank()) VioL10n.f(dialogLang, "auto_paired_voice", curWake.displayName, VioVoiceCatalog.defaultFreeCloudForGender(curWake.gender))
                                        else VioVoiceCatalog.freeCloudVoices.first { it.id == id }.label
                                    },
                                    onSelect = { id ->
                                        AssistantSettingsStore.setFreeCloudVoice(id)
                                        onSettingsMutated()
                                        dismissModal()
                                    },
                                    onDismiss = dismissModal,
                                )
                            }
                            AssistantTtsProvider.PIPER_LOCAL -> {
                                val genderAssigned = remember(curPiperByLang, curWake.gender) {
                                    AssistantSettingsStore.activePiperByLanguageForGender(curWake.gender)
                                }
                                val activeEnId = genderAssigned["en"]
                                    ?: VoiceModelDownloader.findInstalledPiperForLanguage(context, "en", curWake.gender)
                                    ?: ""
                                PiperVoiceCatalogModal(
                                    activeVoiceId = activeEnId,
                                    assignedByLang = genderAssigned,
                                    installedIds = curStatus.installedPiperIds,
                                    downloading = curStatus.downloading,
                                    downloadProgress = curStatus.progress,
                                    downloadDetail = curStatus.piperDetail,
                                    onSelectInstalled = { voice ->
                                        AssistantSettingsStore.setPiperVoiceForLanguage(voice.languageFamily, voice.id)
                                        onSettingsMutated()
                                        onPreviewVoice()
                                    },
                                    onDownloadAndSelect = { voice ->
                                        AssistantSettingsStore.setPiperVoiceForLanguage(voice.languageFamily, voice.id)
                                        onSettingsMutated()
                                        scope.launch {
                                            VoiceModelDownloader.downloadCatalogPiperVoice(context, voice)
                                            onSettingsMutated()
                                        }
                                    },
                                    onDelete = { voice ->
                                        AssistantSettingsStore.clearPiperVoiceById(voice.id)
                                        VoiceModelDownloader.deletePiperVoice(context, voice.id)
                                        onSettingsMutated()
                                    },
                                    onDismiss = dismissModal,
                                )
                            }
                            AssistantTtsProvider.BYOK_VOICE -> {
                                RadioPickerDialog(
                                    title = sf("dlg_byok_service_title"),
                                    items = ByokTtsService.entries,
                                    selected = curByokTts,
                                    labelOf = { it.label },
                                    subtitleOf = { sf("dlg_byok_sub") },
                                    onSelect = {
                                        AssistantSettingsStore.setByokTtsService(it)
                                        onSettingsMutated()
                                        dismissModal()
                                    },
                                    onDismiss = dismissModal,
                                )
                            }
                            AssistantTtsProvider.SYSTEM -> dismissModal()
                        }
                    }
                    VioPickerDialog.BYOK_VOICE_PRESET -> {
                        val isGemini = curByokTts == ByokTtsService.GEMINI
                        val items = if (isGemini) VioVoiceCatalog.geminiVoices else VioVoiceCatalog.openAiVoices
                        val current = if (isGemini) {
                            curGeminiVoice.ifBlank { VioVoiceCatalog.defaultGeminiForGender(curWake.gender) }
                        } else {
                            curOpenAiVoice.ifBlank { VioVoiceCatalog.defaultOpenAiForGender(curWake.gender) }
                        }
                        RadioPickerDialog(
                            title = if (isGemini) sf("gemini_voices") else sf("openai_voices"),
                            items = items,
                            selected = current,
                            labelOf = { it.replaceFirstChar { c -> c.uppercase() } },
                            onSelect = { chosen ->
                                if (isGemini) AssistantSettingsStore.setGeminiVoice(chosen)
                                else AssistantSettingsStore.setOpenAiVoice(chosen)
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.ANIMATION -> {
                        RadioPickerDialog(
                            title = sf("dlg_anim_title"),
                            items = AssistantAnimationPreset.entries,
                            selected = curAnim,
                            labelOf = { it.label },
                            subtitleOf = { it.subtitle },
                            onSelect = {
                                AssistantSettingsStore.setAnimationPreset(it)
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.BUTTON_STYLE -> {
                        RadioPickerDialog(
                            title = sf("dlg_btn_style_title"),
                            items = AssistantButtonStyle.entries,
                            selected = curBtnStyle,
                            labelOf = { it.label },
                            subtitleOf = { it.subtitle },
                            onSelect = {
                                AssistantSettingsStore.setButtonStyle(it)
                                onSettingsMutated()
                                dismissModal()
                            },
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.API_KEYS -> {
                        VioApiKeysDialog(
                            initialGroq = curGroq,
                            initialGemini = curGemini,
                            initialOpenAi = curOpenAi,
                            initialTts = curTtsKey,
                            initialLlm = curLlm,
                            onMutated = onSettingsMutated,
                            onDismiss = dismissModal,
                        )
                    }
                    VioPickerDialog.FEEDBACK -> {
                        VioFeedbackDialog(
                            wakeWord = curWake,
                            speechEngine = curEngine,
                            onDismiss = dismissModal,
                        )
                    }
                }
            }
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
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
    val hairline = cs.onSurface.copy(alpha = 0.10f)
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                color = cs.onSurface,
                textAlign = TextAlign.Center,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                    color = cs.onSurface.copy(alpha = 0.60f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        HorizontalDivider(color = hairline, thickness = 0.75.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            content()
        }
        HorizontalDivider(color = hairline, thickness = 0.75.dp)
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

@Composable
private fun <T> RadioPickerDialog(
    title: String,
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    subtitleOf: ((T) -> String)? = null,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    VioThemedDialog(
        title = title,
        onDismiss = onDismiss,
        actions = {
            val lang = VioL10n.activeLang()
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
                onClick = { onSelect(item) },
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
            TextButton(onClick = { showKeys = !showKeys }) { Text(if (showKeys) VioL10n.t(lang, "ob_hide") else VioL10n.t(lang, "ob_show")) }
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
private fun PiperVoiceCatalogModal(
    activeVoiceId: String,
    assignedByLang: Map<String, String>,
    installedIds: Set<String>,
    downloading: Boolean,
    downloadProgress: Float,
    downloadDetail: String?,
    onSelectInstalled: (PiperCatalogVoice) -> Unit,
    onDownloadAndSelect: (PiperCatalogVoice) -> Unit,
    onDelete: (PiperCatalogVoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val hairline = cs.onSurface.copy(alpha = 0.10f)

    val allVoices by PiperVoiceCatalog.voices.collectAsState()
    val catalogLoading by PiperVoiceCatalog.loading.collectAsState()
    val catalogError by PiperVoiceCatalog.error.collectAsState()

    val previewEngine = remember(context.applicationContext) { AssistantTtsEngine(context.applicationContext) }
    DisposableEffect(previewEngine) {
        onDispose { previewEngine.shutdown() }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("all") }
    var previewingId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        PiperVoiceCatalog.ensureLoaded(context)
    }

    val lang = VioL10n.activeLang()
    val filterChips = listOf(
        "all" to VioL10n.f(lang, "all_count", allVoices.size),
        "female" to VioL10n.t(lang, "female"),
        "male" to VioL10n.t(lang, "male"),
        "installed" to VioL10n.f(lang, "installed_count", installedIds.size),
        "hi" to "हिन्दी",
        "ur" to "اردو",
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "pt" to "Português",
        "ar" to "العربية",
        "ru" to "Русский",
    )

    val filtered = remember(allVoices, installedIds, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        allVoices.filter { v ->
            val passFilter = when (selectedFilter) {
                "all" -> true
                "female" -> v.isFemaleHint
                "male" -> !v.isFemaleHint
                "installed" -> v.id in installedIds
                else -> v.languageFamily.equals(selectedFilter, ignoreCase = true)
            }
            val passSearch = q.isEmpty() ||
                v.displayName.lowercase().contains(q) ||
                v.languageLabel.lowercase().contains(q) ||
                v.genderLabel.lowercase().contains(q) ||
                v.languageCode.lowercase().contains(q) ||
                v.id.lowercase().contains(q)
            passFilter && passSearch
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                VioL10n.f(lang, "piper_title", allVoices.size),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                color = cs.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                VioL10n.t(lang, "piper_sub"),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = cs.onSurface.copy(alpha = 0.62f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(VioL10n.t(lang, "piper_search")) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(filterChips) { (key, label) ->
                    val sel = selectedFilter == key
                    Surface(
                        shape = CircleShape,
                        color = if (sel) cs.primary.copy(alpha = 0.18f) else cs.onSurface.copy(alpha = 0.06f),
                        border = BorderStroke(1.dp, if (sel) cs.primary else hairline),
                        modifier = Modifier.clickable { selectedFilter = key },
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) cs.primary else cs.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (downloading) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { downloadProgress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                )
                downloadDetail?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = cs.primary, modifier = Modifier.padding(top = 4.dp))
                }
            } else if (catalogLoading) {
                Spacer(Modifier.height(6.dp))
                Text(VioL10n.t(lang, "syncing_catalog"), style = MaterialTheme.typography.labelSmall, color = cs.primary)
            } else if (catalogError != null) {
                Spacer(Modifier.height(6.dp))
                Text(VioL10n.f(lang, "offline_catalog", catalogError ?: ""), style = MaterialTheme.typography.labelSmall, color = cs.onSurface.copy(alpha = 0.55f))
            }
        }
        HorizontalDivider(color = hairline, thickness = 0.75.dp)

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 310.dp),
        ) {
            items(filtered, key = { it.id }) { voice ->
                val isInstalled = voice.id in installedIds
                val assignedInSlot = assignedByLang[voice.languageFamily.lowercase()]?.equals(voice.id, ignoreCase = true) == true
                val isSelected = voice.id.equals(activeVoiceId, ignoreCase = true) || assignedInSlot
                val isPreviewing = previewingId == voice.id
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (isInstalled) {
                                onSelectInstalled(voice)
                            } else if (!downloading) {
                                onDownloadAndSelect(voice)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    IconButton(
                        onClick = {
                            if (isPreviewing) {
                                previewEngine.stop()
                                previewingId = null
                            } else {
                                previewingId = voice.id
                                scope.launch {
                                    previewEngine.previewCatalogVoice(voice)
                                    if (previewingId == voice.id) previewingId = null
                                }
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (isPreviewing) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                            contentDescription = VioL10n.t(lang, "preview"),
                            tint = cs.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            voice.displayName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = cs.onSurface,
                        )
                        val statusTag = when {
                            voice.id == PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID && isInstalled -> VioL10n.t(lang, "preloaded_en")
                            assignedInSlot -> VioL10n.f(lang, "active_lang", voice.languageFamily.uppercase())
                            isInstalled -> VioL10n.t(lang, "downloaded_check")
                            else -> voice.sizeMbLabel
                        }
                        val genderLocalized = if (voice.isFemaleHint) VioL10n.t(lang, "female") else VioL10n.t(lang, "male")
                        Text(
                            "${voice.languageLabel} • $genderLocalized • $statusTag",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = if (isInstalled) cs.primary else cs.onSurface.copy(alpha = 0.58f),
                        )
                    }
                    if (isSelected) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    } else if (!isInstalled) {
                        Icon(Icons.Rounded.Download, contentDescription = VioL10n.t(lang, "download"), tint = cs.onSurface.copy(alpha = 0.55f), modifier = Modifier.size(18.dp))
                    }
                    if (isInstalled && voice.id != PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID) {
                        IconButton(onClick = { onDelete(voice) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = VioL10n.t(lang, "remove"), tint = cs.onSurface.copy(alpha = 0.50f), modifier = Modifier.size(17.dp))
                        }
                    }
                }
                HorizontalDivider(color = cs.onSurface.copy(alpha = 0.06f), thickness = 0.5.dp)
            }
        }
        HorizontalDivider(color = hairline, thickness = 0.75.dp)
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            TextButton(onClick = onDismiss) {
                Text(VioL10n.t(lang, "done"), fontWeight = FontWeight.W600, color = cs.primary)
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
                val body = buildString {
                    appendLine("=== VetroWave Mobile Feedback ===")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
                    appendLine("Vio Wake Word: ${wakeWord.displayName} (${wakeWord.gender.name.lowercase()})")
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
                }
                val mailUri = Uri.parse(
                    "mailto:zeusliveff@gmail.com?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}",
                )
                val emailIntent = Intent(Intent.ACTION_SENDTO, mailUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val opened = runCatching {
                    context.startActivity(emailIntent)
                    true
                }.getOrDefault(false)
                if (!opened) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("VetroWave Feedback", "To: zeusliveff@gmail.com\nSubject: $subject\n\n$body"))
                    Toast.makeText(context, "Copied formatted email for zeusliveff@gmail.com", Toast.LENGTH_LONG).show()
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
            validationError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
