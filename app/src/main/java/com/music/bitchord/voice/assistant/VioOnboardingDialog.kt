package com.music.bitchord.voice.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * VetroWave Clear Glass 4-step Siri-inspired onboarding content (hosted inside [VioGlassModalOverlay]):
 * 0) Meet Vio (Beta)
 * 1) Wake Name (plays Female "Mhm?" / Male "Uh-huh?" preview live) & Voice Pace
 * 2) API Key & Speech Understanding setup (Groq/OpenAI/Gemini key or Offline Whisper download)
 * 3) Teach Vio Your Voice (one-tap 5-phrase mic calibration with VetroWave lyrics highlight)
 */
@Composable
fun VioOnboardingDialog(
    onRequestMicPermission: () -> Unit,
    onPreviewWakeWordAck: (WakeWord) -> Unit,
    onPreviewVoice: () -> Unit,
    onCompleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wakeWord by AssistantSettingsStore.wakeWord.collectAsState()
    val speechLang by AssistantSettingsStore.speechLanguage.collectAsState()
    val voicePace by AssistantSettingsStore.voicePace.collectAsState()
    val ttsProvider by AssistantSettingsStore.ttsProvider.collectAsState()
    val groqKey by AssistantSettingsStore.groqKey.collectAsState()
    val geminiKey by AssistantSettingsStore.geminiKey.collectAsState()
    val openAiKey by AssistantSettingsStore.openAiKey.collectAsState()
    val offlineTier by AssistantSettingsStore.offlineAsrTier.collectAsState()
    val modelStatus by VoiceModelDownloader.status.collectAsState()

    val uiLang = VioL10n.activeLang()
    fun s(key: String) = VioL10n.t(uiLang, key)
    fun sf(key: String, vararg args: Any?) = VioL10n.f(uiLang, key, *args)

    var step by remember { mutableIntStateOf(0) } // 0: welcome, 1: voice & name, 2: API key / speech, 3: train 5 phrases, 4: done
    var liveLevel by remember { mutableFloatStateOf(0f) }
    var speakProgress by remember { mutableFloatStateOf(0f) }
    var trainingIndex by remember { mutableIntStateOf(0) }
    var listeningSample by remember { mutableStateOf(false) }
    var sampleStatus by remember(uiLang) { mutableStateOf(VioL10n.t(uiLang, "ob_idle_hint")) }
    val recordedSamples = remember { mutableStateListOf<Float>() }
    val detector = remember(context.applicationContext) { WakeWordDetector(context.applicationContext) }

    var groqDraft by remember(groqKey) { mutableStateOf(groqKey) }
    var geminiDraft by remember(geminiKey) { mutableStateOf(geminiKey) }
    var openAiDraft by remember(openAiKey) { mutableStateOf(openAiKey) }
    var showKeys by remember { mutableStateOf(false) }
    var showMoreKeys by remember { mutableStateOf(false) }
    var testingKey by remember { mutableStateOf(false) }
    var testKeyStatus by remember { mutableStateOf<String?>(null) }

    val trainingPhrases = remember(uiLang, wakeWord) {
        VioL10n.calibrationPhrases(uiLang, wakeWord.displayName)
    }

    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.5f
    val hairline = cs.onSurface.copy(alpha = 0.10f)
    val glassChipBg = cs.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                (0..4).forEach { dot ->
                    Box(
                        modifier = Modifier
                            .height(5.dp)
                            .width(if (dot == step) 20.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (dot <= step) cs.primary else cs.onSurface.copy(alpha = 0.22f),
                            ),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(62.dp),
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val r = size.minDimension / 2f
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                Color(0xFFFF4D8D).copy(alpha = 0.90f),
                                Color(0xFFA855F7).copy(alpha = 0.72f),
                                Color(0xFF67E8F9).copy(alpha = 0.26f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width / 2f, size.height / 2f),
                            radius = r,
                        ),
                    )
                }
                Icon(
                    imageVector = when (step) {
                        2 -> Icons.Rounded.Key
                        4 -> Icons.Rounded.CheckCircle
                        else -> Icons.Rounded.AutoAwesome
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(27.dp),
                )
            }
            Spacer(Modifier.height(12.dp))

            when (step) {
                0 -> {
                    Text(
                        s("ob_welcome_title"),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.W600),
                        color = cs.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        s("ob_welcome_sub"),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
                        color = cs.onSurface.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                    )
                }

                1 -> {
                    Text(
                        s("ob_wake_title"),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                        color = cs.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        s("ob_wake_sub"),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurface.copy(alpha = 0.62f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        WakeWord.entries.forEach { w ->
                            val selected = wakeWord == w
                            val tag = if (w.gender == VoiceGender.FEMALE) s("female") else s("male")
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) cs.primary.copy(alpha = 0.16f) else glassChipBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) cs.primary else hairline,
                                ),
                                modifier = Modifier.clickable {
                                    AssistantSettingsStore.setWakeWord(w)
                                    onPreviewWakeWordAck(w)
                                },
                            ) {
                                Text(
                                    "${w.displayName} · $tag",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) cs.primary else cs.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        listOf(
                            AssistantTtsProvider.FREE_NEURAL to s("ob_prov_cloud"),
                            AssistantTtsProvider.PIPER_LOCAL to s("ob_prov_piper"),
                            AssistantTtsProvider.SYSTEM to s("ob_prov_sys"),
                        ).forEach { (prov, label) ->
                            val sel = ttsProvider == prov
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) cs.primary.copy(alpha = 0.16f) else glassChipBg,
                                border = BorderStroke(1.dp, if (sel) cs.primary else hairline),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { AssistantSettingsStore.setTtsProvider(prov) },
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (sel) cs.primary else cs.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        sf("ob_pace", String.format("%.2fx", voicePace)),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurface.copy(alpha = 0.7f),
                    )
                    Slider(
                        value = voicePace,
                        onValueChange = { AssistantSettingsStore.setVoicePace(it) },
                        valueRange = 0.85f..1.25f,
                        colors = SliderDefaults.colors(thumbColor = cs.primary, activeTrackColor = cs.primary),
                    )
                    OutlinedButton(
                        onClick = onPreviewVoice,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(sf("ob_test_voice", wakeWord.displayName), color = cs.onSurface)
                    }
                }

                2 -> {
                    Text(
                        s("ob_keys_title"),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                        color = cs.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        s("ob_keys_sub"),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurface.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))

                    val vis = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
                    OutlinedTextField(
                        value = groqDraft,
                        onValueChange = {
                            groqDraft = it
                            AssistantSettingsStore.setGroqKey(it)
                        },
                        label = { Text(s("ob_groq_label")) },
                        placeholder = { Text("gsk_...") },
                        singleLine = true,
                        visualTransformation = vis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            enabled = !testingKey && groqDraft.isNotBlank(),
                            onClick = {
                                testingKey = true
                                testKeyStatus = s("ob_testing")
                                scope.launch {
                                    testKeyStatus = when (val r = GroqSttClient.testApiKey(groqDraft)) {
                                        is KeyTestResult.Ok -> s("ob_verified")
                                        is KeyTestResult.Failed -> r.reason
                                    }
                                    testingKey = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, hairline),
                        ) {
                            Text(if (testingKey) s("ob_testing") else s("ob_test_key"), color = cs.onSurface)
                        }
                        TextButton(onClick = { showKeys = !showKeys }) {
                            Text(if (showKeys) s("ob_hide") else s("ob_show"))
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { showMoreKeys = !showMoreKeys }) {
                            Text(if (showMoreKeys) s("ob_less") else s("ob_more_keys"))
                        }
                    }
                    testKeyStatus?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (it == s("ob_verified")) cs.primary else cs.error,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (showMoreKeys) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = geminiDraft,
                            onValueChange = {
                                geminiDraft = it
                                AssistantSettingsStore.setGeminiKey(it)
                            },
                            label = { Text(s("ob_opt_gemini")) },
                            placeholder = { Text("AIza...") },
                            singleLine = true,
                            visualTransformation = vis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = openAiDraft,
                            onValueChange = {
                                openAiDraft = it
                                AssistantSettingsStore.setOpenAiKey(it)
                            },
                            label = { Text(s("ob_opt_openai")) },
                            placeholder = { Text("sk-...") },
                            singleLine = true,
                            visualTransformation = vis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    val whisperReady = VoiceModelDownloader.isWhisperInstalled(context, offlineTier)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = glassChipBg,
                        border = BorderStroke(1.dp, hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        sf("ob_offline_whisper", offlineTier.approxSizeLabel),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurface,
                                    )
                                    Text(
                                        if (whisperReady) s("ob_whisper_ready") else s("ob_whisper_opt"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurface.copy(alpha = 0.65f),
                                    )
                                }
                                OutlinedButton(
                                    enabled = !modelStatus.downloading,
                                    onClick = {
                                        scope.launch { VoiceModelDownloader.downloadVoicePack(context, offlineTier) }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, hairline),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (whisperReady) s("ready") else s("ob_get"))
                                }
                            }
                            if (modelStatus.downloading) {
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { modelStatus.progress },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                                )
                            }
                        }
                    }
                }

                3 -> {
                    val learnedNow = AssistantSettingsStore.learnedAliasesFor(wakeWord)
                    val totalPhrases = trainingPhrases.size
                    val btnContainer = cs.primary
                    val btnContent = if (btnContainer.luminance() > 0.55f) Color(0xFF111116) else Color.White
                    Text(
                        sf("ob_teach_title", wakeWord.displayName, (trainingIndex + 1).coerceAtMost(totalPhrases), totalPhrases),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.W600),
                        color = cs.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    OnboardingLyricPhrase(
                        sayLabel = s("ob_say"),
                        phrase = trainingPhrases.getOrElse(trainingIndex) { trainingPhrases.last() },
                        progress = speakProgress,
                        listening = listeningSample,
                        darkSurface = isDark,
                    )
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (listeningSample) ((trainingIndex + liveLevel.coerceIn(0.08f, 1f)) / totalPhrases.toFloat()).coerceIn(0.05f, 1f)
                            else trainingIndex / totalPhrases.toFloat()
                        },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        sampleStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurface.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                    )
                    if (learnedNow.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Trained voice matches: ${learnedNow.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        enabled = !listeningSample,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = btnContainer,
                            contentColor = btnContent,
                            disabledContainerColor = btnContainer.copy(alpha = 0.55f),
                            disabledContentColor = btnContent.copy(alpha = 0.85f),
                        ),
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!hasMic) {
                                onRequestMicPermission()
                                sampleStatus = s("ob_grant_mic")
                                return@Button
                            }
                            listeningSample = true
                            scope.launch {
                                try {
                                    var idx = trainingIndex.coerceIn(0, trainingPhrases.lastIndex)
                                    var retries = 0
                                    while (idx < trainingPhrases.size && step == 3) {
                                        trainingIndex = idx
                                        speakProgress = 0.04f
                                        sampleStatus = sf("ob_speak_prompt", idx + 1, totalPhrases)
                                        val curPhrase = trainingPhrases[idx]
                                        val wordCount = curPhrase.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(4)
                                        val sample = detector.measureOnboardingVoiceSample(
                                            onProgress = { prog -> speakProgress = prog },
                                            onLevel = { lvl -> liveLevel = lvl },
                                            expectedWordCount = wordCount,
                                        )
                                        if (sample != null && sample.meanRms > 105f) {
                                            retries = 0
                                            speakProgress = 1f
                                            recordedSamples += sample.meanRms
                                            sampleStatus = sf("ob_adapting", wakeWord.displayName, idx + 1, totalPhrases)

                                            val lang = AssistantSettingsStore.speechLanguage.value
                                            val gk = AssistantSettingsStore.groqKey.value.trim()
                                            val gem = AssistantSettingsStore.geminiKey.value.trim()
                                            val oai = AssistantSettingsStore.openAiKey.value.trim()
                                            var heard = ""
                                            if (WhisperNativeBridge.ensureLoaded(context)) {
                                                heard = WhisperNativeBridge.transcribePcm(context, sample.pcm, lang.whisperCode, wakeWord).orEmpty().trim()
                                            }
                                            if (heard.isBlank() && gk.isNotBlank() && GroqSttClient.remainingCooldownSeconds() == 0) {
                                                heard = (GroqSttClient.transcribeWav(sample.wav, gk, wakeWord.displayName, lang.whisperCode) as? SttResult.Success)?.text?.trim().orEmpty()
                                            }
                                            if (heard.isBlank() && gem.isNotBlank() && GeminiSttClient.remainingCooldownSeconds() == 0) {
                                                heard = (GeminiSttClient.transcribeWav(sample.wav, gem, lang.label) as? SttResult.Success)?.text?.trim().orEmpty()
                                            }
                                            if (heard.isBlank() && oai.isNotBlank() && OpenAiSttClient.remainingCooldownSeconds() == 0) {
                                                heard = (OpenAiSttClient.transcribeWav(sample.wav, oai, wakeWord.displayName, lang.whisperCode) as? SttResult.Success)?.text?.trim().orEmpty()
                                            }
                                            val cleanHeardNorm = heard.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), "").trim()
                                            val hallucinationOnly = cleanHeardNorm in setOf("", "thank you", "thanks", "you", "bye", "mbc", "music")
                                            if (hallucinationOnly) {
                                                retries += 1
                                                speakProgress = 0f
                                                if (retries <= 1) {
                                                    sampleStatus = sf("ob_didnt_hear", idx + 1, totalPhrases)
                                                    delay(480)
                                                } else {
                                                    sampleStatus = s("ob_nothing_spoken")
                                                    break
                                                }
                                                continue
                                            }
                                            WakeWordMatcher.extractLearnedAliases(heard, wakeWord).also { aliases ->
                                                AssistantSettingsStore.addLearnedAliases(wakeWord, aliases)
                                            }

                                            if (idx >= trainingPhrases.lastIndex) {
                                                val calibrated = recordedSamples.average().toFloat()
                                                AssistantSettingsStore.setCalibratedRmsFloor(calibrated)
                                                AssistantSettingsStore.setOnboardingDone(true)
                                                sampleStatus = s("ob_cal_done")
                                                delay(450)
                                                step = 4
                                                break
                                            } else {
                                                sampleStatus = sf("ob_next_phrase", heard, idx + 2, totalPhrases)
                                                delay(450)
                                                idx += 1
                                                trainingIndex = idx
                                                speakProgress = 0f
                                            }
                                        } else {
                                            retries += 1
                                            speakProgress = 0f
                                            if (retries <= 1) {
                                                sampleStatus = sf("ob_didnt_hear", idx + 1, totalPhrases)
                                                delay(480)
                                            } else {
                                                sampleStatus = s("ob_nothing_spoken")
                                                break
                                            }
                                        }
                                    }
                                } finally {
                                    listeningSample = false
                                    liveLevel = 0f
                                }
                            }
                        },
                    ) {
                        Icon(
                            Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = btnContent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                listeningSample -> sf("ob_auto_listening", trainingIndex + 1, totalPhrases)
                                trainingIndex > 0 -> sf("ob_resume_cal", trainingIndex + 1, totalPhrases)
                                else -> s("ob_start_cal")
                            },
                            color = btnContent,
                            fontWeight = FontWeight.W600,
                        )
                    }
                }

                else -> {
                    Text(
                        sf("ob_ready_title", wakeWord.displayName),
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.W600),
                        color = cs.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        sf("ob_ready_sub", wakeWord.displayName),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
                        color = cs.onSurface.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Apple-style bottom divider & glass action row matching Customize Home
        HorizontalDivider(color = hairline, thickness = 0.75.dp)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            if (step in 1..2) {
                TextButton(onClick = { step -= 1 }) { Text(s("back"), color = cs.onSurface.copy(alpha = 0.75f)) }
            } else if (step == 0 || step == 3) {
                TextButton(onClick = onDismiss) { Text(s("cancel"), color = cs.onSurface.copy(alpha = 0.75f)) }
            }
            Spacer(Modifier.weight(1f))
            when (step) {
                0, 1, 2 -> TextButton(
                    onClick = {
                        if (step == 2) onRequestMicPermission()
                        step += 1
                    },
                ) { Text(s("continue_btn"), fontWeight = FontWeight.W600, color = cs.primary) }
                3 -> TextButton(onClick = {
                    AssistantSettingsStore.setOnboardingDone(true)
                    step = 4
                }) { Text(s("skip"), fontWeight = FontWeight.Medium, color = cs.primary) }
                else -> TextButton(
                    onClick = {
                        AssistantSettingsStore.setOnboardingDone(true)
                        onCompleted()
                    },
                ) { Text(s("done"), fontWeight = FontWeight.W600, color = cs.primary) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingLyricPhrase(
    sayLabel: String = "Say",
    phrase: String,
    progress: Float,
    listening: Boolean,
    darkSurface: Boolean,
) {
    val cleanPhrase = phrase.trim().trim('"', '“', '”')
    val words = remember(cleanPhrase) {
        val raw = cleanPhrase.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (raw.isEmpty()) emptyList()
        else raw.mapIndexed { i, w ->
            val withOpen = if (i == 0) "“$w" else w
            if (i == raw.lastIndex) "$withOpen”" else withOpen
        }
    }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val glowColor = if (darkSurface) Color.White else MaterialTheme.colorScheme.onSurface
    val haloColor = if (darkSurface) Color.White.copy(alpha = 0.65f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (darkSurface) 0.06f else 0.04f))
            .border(0.75.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = sayLabel,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = glowColor,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            words.forEachIndexed { index, word ->
                val wordStart = index.toFloat() / words.size.coerceAtLeast(1)
                val isSpoken = listening && clampedProgress > wordStart + 0.02f
                val targetBlur = if (isSpoken) 0.dp else 1.2.dp
                val blurDp by animateDpAsState(targetValue = targetBlur, label = "lyricWordBlur")
                val targetAlpha = if (isSpoken) 1f else if (listening) 0.44f else 0.58f
                val wordAlpha by animateFloatAsState(targetValue = targetAlpha, label = "lyricWordAlpha")
                val targetScale = if (isSpoken) 1.04f else 0.98f
                val wordScale by animateFloatAsState(targetValue = targetScale, label = "lyricWordScale")

                val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.1.dp) {
                    Modifier.blur(blurDp)
                } else {
                    Modifier
                }
                Text(
                    text = word,
                    style = TextStyle(
                        fontSize = 18.sp,
                        fontWeight = if (isSpoken) FontWeight.Bold else FontWeight.SemiBold,
                        color = glowColor,
                        shadow = if (isSpoken) {
                            Shadow(
                                color = haloColor,
                                offset = Offset.Zero,
                                blurRadius = 18f,
                            )
                        } else {
                            null
                        },
                    ),
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = wordScale
                            scaleY = wordScale
                        }
                        .alpha(wordAlpha)
                        .then(blurModifier),
                )
            }
        }
    }
}
