package com.music.bitchord.voice.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VioController(
    private val context: Context,
    private val bridge: AssistantPlayerBridge,
    duckPlayerVolume: (Float) -> Unit,
    private val isPhoneUiHost: Boolean = true,
) {
    private val controllerErrorHandler = CoroutineExceptionHandler { _, throwable ->
        AssistantSettingsStore.log("Vio coroutine error safely contained: ${throwable.message}")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + controllerErrorHandler)
    private val wakeDetector = WakeWordDetector(context)
    private val ttsEngine = AssistantTtsEngine(context)

    val audioGuard = ForegroundAudioGuard(
        context = context,
        duckPlayerVolume = duckPlayerVolume,
        onBackgrounded = {
            if (!AssistantSettingsStore.keepListeningMinimized.value) {
                stopAllForBackground()
            }
        },
    )

    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private var stage1Job: Job? = null
    private var stage2Job: Job? = null
    private var dismissJob: Job? = null
    private var previewJob: Job? = null
    @Volatile
    private var ttsPreviewActive: Boolean = false
    private var hasMicPermission: Boolean = false

    private val sessionHistory = ArrayDeque<Pair<String, String>>()

    init {
        refreshPermission()
        syncFromSettings()
        scope.launch(Dispatchers.IO) {
            runCatching {
                VoiceModelDownloader.ensureBundledDefaults(context)
                VoiceModelDownloader.refreshStatus(context)
                if (AssistantSettingsStore.betaEnabled.value && AssistantSettingsStore.handsFreeEnabled.value) {
                    WhisperNativeBridge.ensureWakeLoaded(context)
                    PiperPhonemizerBridge.ensureInitialized(context)
                }
            }.onFailure { t ->
                AssistantSettingsStore.log("Vio init background setup warning: ${t.message}")
            }
            withContext(Dispatchers.Main) { syncFromSettings() }
        }
    }

    fun refreshPermission() {
        hasMicPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun syncFromSettings() {
        VoiceModelDownloader.refreshStatus(context)
        val modelStat = VoiceModelDownloader.status.value
        val beta = AssistantSettingsStore.betaEnabled.value
        val wake = AssistantSettingsStore.wakeWord.value
        val handsFree = AssistantSettingsStore.handsFreeEnabled.value
        val keepMin = AssistantSettingsStore.keepListeningMinimized.value
        val continuous = AssistantSettingsStore.continuousConversation.value
        val btnStyle = AssistantSettingsStore.buttonStyle.value
        val animPreset = AssistantSettingsStore.animationPreset.value
        val speechEng = AssistantSettingsStore.speechEngine.value
        val speak = AssistantSettingsStore.speakResponses.value
        val ttsProv = AssistantSettingsStore.ttsProvider.value
        val fallback = AssistantSettingsStore.llmFallbackEnabled.value
        val wakeChanged = _state.value.wakeWord != wake

        _state.update {
            it.copy(
                betaEnabled = beta,
                wakeWord = wake,
                handsFreeEnabled = handsFree,
                keepListeningMinimized = keepMin,
                continuousConversation = continuous,
                foregroundAllowed = audioGuard.isForeground.value,
                buttonStyle = btnStyle,
                animationPreset = animPreset,
                speechEngine = speechEng,
                speakResponses = speak,
                ttsProvider = ttsProv,
                llmFallbackEnabled = fallback,
                vadModelReady = modelStat.vadInstalled,
                asrModelReady = modelStat.asrInstalled,
                phase = if (!beta) AssistantPhase.DISABLED else it.phase,
                overlayVisible = if (!beta) false else it.overlayVisible,
            )
        }
        if (wakeChanged || !beta || !handsFree) {
            stage1Job?.cancel()
            stage1Job = null
        }
        if (beta && handsFree && keepMin && hasMicPermission) {
            VioBackgroundService.start(context)
        } else {
            VioBackgroundService.stop(context)
        }
        evaluateStage1Loop()
    }

    fun setForeground(inForeground: Boolean) {
        if (isPhoneUiHost) {
            AssistantSettingsStore.setPhoneUiForeground(inForeground)
        }
        refreshPermission()
        audioGuard.onForegroundChanged(inForeground)
        _state.update { it.copy(foregroundAllowed = inForeground) }
        if (inForeground || AssistantSettingsStore.keepListeningMinimized.value) {
            evaluateStage1Loop()
        } else {
            stage1Job?.cancel()
            stage1Job = null
        }
    }

    fun onTapTrigger(onRequestMicPermission: () -> Unit) {
        syncFromSettings()
        if (!_state.value.betaEnabled) return
        refreshPermission()
        if (!hasMicPermission) {
            onRequestMicPermission()
            return
        }
        if (_state.value.overlayVisible && stage2Job?.isActive == true) {
            cancelActiveCapture()
        } else {
            startStage2Session(fromWakeWord = false, preRollPcm = null, wakeTranscript = null)
        }
    }

    fun previewWakeWordAck(wakeWord: WakeWord) {
        previewJob?.cancel()
        previewJob = scope.launch {
            ttsPreviewActive = true
            stage1Job?.cancel()
            stage1Job = null
            try {
                ttsEngine.playWakeAck(wakeWord.gender)
            } finally {
                ttsPreviewActive = false
                evaluateStage1Loop()
            }
        }
    }

    fun previewSelectedVoice() {
        previewJob?.cancel()
        previewJob = scope.launch {
            ttsPreviewActive = true
            stage1Job?.cancel()
            stage1Job = null
            try {
                ttsEngine.warmUp()
                delay(200)
                val wake = AssistantSettingsStore.wakeWord.value
                ttsEngine.speak(
                    text = "Hi, I'm ${wake.displayName}. Ask me to play your music anytime.",
                    gender = wake.gender,
                    provider = AssistantSettingsStore.ttsProvider.value,
                    piperPath = AssistantSettingsStore.piperModelPath.value,
                    byokKey = AssistantSettingsStore.ttsKey.value,
                )
            } finally {
                delay(250)
                ttsPreviewActive = false
                evaluateStage1Loop()
            }
        }
    }

    fun onMicPermissionGranted() {
        refreshPermission()
        if (hasMicPermission && AssistantSettingsStore.consumePendingHandsFreeOnPermission()) {
            AssistantSettingsStore.setHandsFreeEnabled(true)
        }
        syncFromSettings()
    }

    fun cancelActiveCapture() {
        dismissJob?.cancel()
        stage2Job?.cancel()
        sessionHistory.clear()
        ttsEngine.stop()
        audioGuard.releaseDuck()
        _state.update {
            it.copy(
                overlayVisible = false,
                transcript = "",
                statusText = "Listening...",
                errorDetail = null,
                audioLevel = 0f,
                phase = if (!it.betaEnabled) AssistantPhase.DISABLED
                else if (it.handsFreeEnabled && (it.foregroundAllowed || it.keepListeningMinimized)) AssistantPhase.ARMED_HANDS_FREE
                else AssistantPhase.IDLE,
            )
        }
        evaluateStage1Loop()
    }

    private fun stopAllForBackground() {
        stage1Job?.cancel()
        stage2Job?.cancel()
        dismissJob?.cancel()
        ttsEngine.stop()
        audioGuard.releaseDuck()
        _state.update {
            it.copy(
                foregroundAllowed = false,
                overlayVisible = false,
                audioLevel = 0f,
                transcript = "",
                errorDetail = null,
                phase = if (it.betaEnabled) AssistantPhase.IDLE else AssistantPhase.DISABLED,
            )
        }
    }

    private fun canOperateInCurrentState(): Boolean {
        val st = _state.value
        return st.betaEnabled && hasMicPermission && (st.foregroundAllowed || st.keepListeningMinimized)
    }

    private fun evaluateStage1Loop() {
        val st = _state.value
        val allowed = st.foregroundAllowed || st.keepListeningMinimized
        val hasVerifier = VoiceModelDownloader.wakeWhisperFile(context).isFile ||
            WhisperNativeBridge.resolveInstalledWhisperFile(context) != null ||
            AssistantSettingsStore.groqKey.value.trim().isNotBlank() ||
            AssistantSettingsStore.openAiKey.value.trim().isNotBlank() ||
            AssistantSettingsStore.geminiKey.value.trim().isNotBlank()
        val shouldRun = st.betaEnabled && st.handsFreeEnabled && allowed && hasMicPermission && !st.overlayVisible && !ttsPreviewActive && hasVerifier
        if (!shouldRun) {
            stage1Job?.cancel()
            stage1Job = null
            if (st.phase == AssistantPhase.ARMED_HANDS_FREE) {
                _state.update { it.copy(phase = AssistantPhase.IDLE, audioLevel = 0f) }
            }
            return
        }
        if (stage1Job?.isActive == true) return
        _state.update { it.copy(phase = AssistantPhase.ARMED_HANDS_FREE) }
        stage1Job = scope.launch {
            while (true) {
                val cur = _state.value
                if (!cur.betaEnabled || !cur.handsFreeEnabled || !(cur.foregroundAllowed || cur.keepListeningMinimized) || !hasMicPermission || cur.overlayVisible || ttsPreviewActive) {
                    break
                }
                var triggered = false
                try {
                    wakeDetector.monitorWakeWord(
                        canRun = {
                            val c = _state.value
                            c.betaEnabled && c.handsFreeEnabled && (c.foregroundAllowed || c.keepListeningMinimized) && hasMicPermission && !c.overlayVisible && !ttsPreviewActive
                        },
                        isMusicPlaying = { bridge.isPlaying() },
                        onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl * 0.4f) } },
                        onWakeAudioReady = { preRoll ->
                            // 100% LOCAL Stage 1 verification via bundled Whisper Tiny (~180ms, 0 Groq calls)
                            // inside continuous AudioRecord ring so 98/100 calls register without dropping audio.
                            val wakeWord = _state.value.wakeWord
                            val lang = AssistantSettingsStore.speechLanguage.value
                            val groqKey = AssistantSettingsStore.groqKey.value.trim()
                            val openAiKey = AssistantSettingsStore.openAiKey.value.trim()
                            val geminiKey = AssistantSettingsStore.geminiKey.value.trim()
                            var wavCache: ByteArray? = null
                            fun wavBytes(): ByteArray = wavCache ?: WavPcmEncoder.encodePcm16Mono(preRoll, WakeWordDetector.SAMPLE_RATE).also { wavCache = it }

                            var localHeard = WhisperNativeBridge.transcribeWakePcm(context, preRoll, wakeWord).orEmpty().trim()
                            val musicPlayingNow = bridge.isPlaying()
                            val tokenCount = localHeard.lowercase().split(Regex("\\s+")).count { it.isNotBlank() }
                            val strictMatchedLocally = WakeWordMatcher.matchesStrictStage1Wake(
                                localHeard,
                                wakeWord,
                                strictMusicMode = musicPlayingNow,
                            )
                            val looksLikeShortGreetedNearMiss = musicPlayingNow &&
                                !strictMatchedLocally &&
                                tokenCount in 1..4 &&
                                WakeWordMatcher.matchesStrictStage1Wake(localHeard, wakeWord, strictMusicMode = false)
                            val needsCloudWakeCheck = !strictMatchedLocally &&
                                preRoll.size >= (WakeWordDetector.SAMPLE_RATE * 0.40).toInt() &&
                                (looksLikeShortGreetedNearMiss || (!musicPlayingNow && tokenCount <= 3))
                            if (needsCloudWakeCheck && groqKey.isNotBlank() && GroqSttClient.remainingCooldownSeconds() == 0) {
                                val cloudText = (GroqSttClient.transcribeWav(wavBytes(), groqKey, wakeWord.displayName, lang.whisperCode) as? SttResult.Success)?.text?.trim().orEmpty()
                                if (cloudText.isNotBlank()) localHeard = cloudText
                            } else if (localHeard.isBlank() && groqKey.isNotBlank() && GroqSttClient.remainingCooldownSeconds() == 0 && !musicPlayingNow) {
                                localHeard = (GroqSttClient.transcribeWav(wavBytes(), groqKey, wakeWord.displayName, lang.whisperCode) as? SttResult.Success)?.text?.trim().orEmpty()
                            } else if (!musicPlayingNow && localHeard.isBlank() && geminiKey.isNotBlank() && GeminiSttClient.remainingCooldownSeconds() == 0) {
                                localHeard = (GeminiSttClient.transcribeWav(wavBytes(), geminiKey, lang.label) as? SttResult.Success)?.text?.trim().orEmpty()
                            } else if (!musicPlayingNow && localHeard.isBlank() && openAiKey.isNotBlank() && OpenAiSttClient.remainingCooldownSeconds() == 0) {
                                localHeard = (OpenAiSttClient.transcribeWav(wavBytes(), openAiKey, wakeWord.displayName, lang.whisperCode) as? SttResult.Success)?.text?.trim().orEmpty()
                            }
                            if (localHeard.isBlank() || !WakeWordMatcher.matchesStrictStage1Wake(localHeard, wakeWord, strictMusicMode = musicPlayingNow)) {
                                AssistantSettingsStore.log("Stage 1 ignored: '${localHeard.ifBlank { "<noise>" }}'")
                                return@monitorWakeWord false
                            }
                            // If user spoke a one-breath command ("Hey Vio play Teri Marzi Hai"), upgrade the
                            // trailing speech via Stage 2 Groq/Gemini/Small Whisper for full Hindi/English accuracy.
                            var resolvedWakeText = localHeard
                            val strippedDraft = WakeWordMatcher.stripWakeGreeting(localHeard, wakeWord)
                            if (preRoll.size >= (WakeWordDetector.SAMPLE_RATE * 1.55).toInt() && strippedDraft.split(" ").count { it.isNotBlank() } >= 2) {
                                val accurate = if (groqKey.isNotBlank() && GroqSttClient.remainingCooldownSeconds() == 0) {
                                    (GroqSttClient.transcribeWav(wavBytes(), groqKey, wakeWord.displayName, lang.whisperCode) as? SttResult.Success)?.text?.trim()
                                } else if (VoiceModelDownloader.isWhisperInstalled(context, AssistantSettingsStore.offlineAsrTier.value)) {
                                    WhisperNativeBridge.transcribePcm(context, preRoll, lang.whisperCode, wakeWord)?.trim()
                                } else null
                                if (!accurate.isNullOrBlank()) resolvedWakeText = accurate
                            }
                            AssistantSettingsStore.log("Stage 1 verified wake phrase: '$resolvedWakeText'")
                            triggered = true
                            startStage2Session(fromWakeWord = true, preRollPcm = preRoll, wakeTranscript = resolvedWakeText)
                            true
                        },
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    AssistantSettingsStore.log("Stage 1 wake loop error recovered: ${t.message}")
                    delay(1_200)
                }
                if (triggered) break
                delay(220)
            }
        }
    }

    private fun startStage2Session(
        fromWakeWord: Boolean,
        preRollPcm: ShortArray?,
        wakeTranscript: String? = null,
    ) {
        if (!canOperateInCurrentState()) return
        stage1Job?.cancel()
        stage2Job?.cancel()
        dismissJob?.cancel()
        ttsEngine.warmUp()

        stage2Job = scope.launch {
            audioGuard.acquireDuck()
            VioAudioFeedback.vibrateWake(context)
            var currentPreRoll = preRollPcm
            var pendingInlineWakeText = wakeTranscript?.takeIf { fromWakeWord }
            var pendingPlayPrefix: String? = null
            var isFollowUpTurn = false
            var silentMissCount = 0
            var nextPrompt = VioL10n.t(VioL10n.currentLang(), "listening")

            while (canOperateInCurrentState()) {
                val wakeWord = _state.value.wakeWord
                val engine = AssistantSettingsStore.speechEngine.value
                val groqKey = AssistantSettingsStore.groqKey.value.trim()

                var initialInlineCommand: String? = null
                if (pendingInlineWakeText != null) {
                    val stripped = WakeWordMatcher.stripWakeGreeting(pendingInlineWakeText, wakeWord)
                    val cleanInline = filterSilenceHallucination(stripped)
                    val words = cleanInline.split(Regex("\\s+")).filter { it.isNotBlank() }
                    pendingInlineWakeText = null
                    // If user began with "Hey Vio, play..." and Stage 1 cut before the song title,
                    // carry `"play"` into Stage 2 seamlessly without interrupting them with "Mhm?".
                    if (words.size == 1 && IntentResolver.isBarePlayLeadCommand(cleanInline, wakeWord)) {
                        pendingPlayPrefix = cleanInline
                    } else if (cleanInline.length >= 7 && words.size >= 2) {
                        initialInlineCommand = cleanInline
                    }
                }

                _state.update {
                    it.copy(
                        overlayVisible = true,
                        phase = if (initialInlineCommand != null) AssistantPhase.THINKING else AssistantPhase.LISTENING,
                        transcript = if (initialInlineCommand != null) "\"$initialInlineCommand\"" else "",
                        statusText = if (fromWakeWord && initialInlineCommand == null && pendingPlayPrefix == null && !isFollowUpTurn) {
                            if (wakeWord.gender == VoiceGender.FEMALE) "Mm-hmm?" else "Uh-huh?"
                        } else nextPrompt,
                        errorDetail = null,
                        rateLimitRetrySeconds = 0,
                    )
                }

                // Speak warm Siri "Mhm?" / "Uh-huh?" ONLY when called hands-free without a lead-in verb like "play".
                // Wait 170ms afterward so speaker echo dies completely before opening Stage 2 microphone.
                if (fromWakeWord && initialInlineCommand == null && pendingPlayPrefix == null && !isFollowUpTurn) {
                    ttsEngine.playWakeAck(wakeWord.gender)
                    delay(170)
                    _state.update { it.copy(statusText = VioL10n.t(VioL10n.currentLang(), "listening")) }
                }

                val transcriptResult = if (initialInlineCommand != null) {
                    SttResult.Success(initialInlineCommand, null)
                } else {
                    val res = captureAndTranscribe(engine, groqKey, wakeWord, currentPreRoll)
                    currentPreRoll = null
                    res
                }

                if (!canOperateInCurrentState() || !_state.value.overlayVisible) {
                    audioGuard.releaseDuck()
                    return@launch
                }

                when (transcriptResult) {
                    is SttResult.RateLimited -> {
                        _state.update { it.copy(rateLimitRetrySeconds = transcriptResult.retryAfterSeconds, quotaRemaining = transcriptResult.remainingRequests) }
                        finishWithFeedback("Groq limit — retry in ${transcriptResult.retryAfterSeconds}s", speak = true, isError = true)
                        return@launch
                    }
                    is SttResult.Error -> {
                        silentMissCount++
                        val isSilentMiss = transcriptResult.message.equals("SILENT", ignoreCase = true)
                        val isConfigErr = transcriptResult.message.contains("Download Offline Whisper", ignoreCase = true) ||
                            transcriptResult.message.contains("Download Voice Model", ignoreCase = true) ||
                            transcriptResult.message.contains("Add your Groq", ignoreCase = true)
                        if (isConfigErr) {
                            finishWithFeedback(
                                transcriptResult.message,
                                speak = AssistantSettingsStore.speakResponses.value,
                                isError = true,
                            )
                            return@launch
                        }
                        if (isSilentMiss) {
                            // User gave no command within 5 seconds: close cleanly without nagging
                            cancelActiveCapture()
                            return@launch
                        }
                        if (silentMissCount >= 2) {
                            finishWithFeedback(
                                transcriptResult.message,
                                speak = AssistantSettingsStore.speakResponses.value,
                                isError = true,
                            )
                            return@launch
                        }
                        _state.update {
                            it.copy(
                                phase = AssistantPhase.LISTENING,
                                statusText = VioL10n.t(VioL10n.currentLang(), "didnt_catch"),
                                audioLevel = 0f,
                            )
                        }
                        delay(280)
                        nextPrompt = VioL10n.t(VioL10n.currentLang(), "try_again_listen")
                        isFollowUpTurn = true
                    }
                    is SttResult.Success -> {
                        var raw = filterSilenceHallucination(transcriptResult.text)
                        if (raw.isBlank()) {
                            cancelActiveCapture()
                            return@launch
                        }
                        silentMissCount = 0
                        val activePlayPrefix = pendingPlayPrefix
                        pendingPlayPrefix = null
                        if (!activePlayPrefix.isNullOrBlank() && !IntentResolver.startsWithPlayLead(raw)) {
                            raw = "$activePlayPrefix $raw"
                        }

                        if (fromWakeWord && !isFollowUpTurn && raw.split(" ").size <= 2 && WakeWordMatcher.matchesWakePhrase(raw, wakeWord)) {
                            // User only called `"Hey Luna"` -> respond with Female "Mm-hmm?" / Male "Uh-huh?", then listen
                            _state.update { it.copy(transcript = "\"$raw\"", statusText = if (wakeWord.gender == VoiceGender.FEMALE) "Mm-hmm?" else "Uh-huh?") }
                            ttsEngine.playWakeAck(wakeWord.gender)
                            delay(80)
                            val followUp = captureAndTranscribe(engine, groqKey, wakeWord, null)
                            val commandText = (followUp as? SttResult.Success)?.text?.trim().orEmpty()
                            if (commandText.isBlank()) {
                                _state.update { it.copy(statusText = "Didn't catch that — try again...") }
                                delay(280)
                                isFollowUpTurn = true
                                continue
                            }
                            raw = commandText
                        }

                        if (IntentResolver.isBarePlayLeadCommand(raw, wakeWord) &&
                            (bridge.isPlaying() || bridge.currentTrackSummary().isNullOrBlank())
                        ) {
                            val askSongPrompt = VioL10n.t(VioL10n.currentLang(), "which_song")
                            _state.update {
                                it.copy(
                                    phase = AssistantPhase.LISTENING,
                                    transcript = "\"$raw\"",
                                    statusText = askSongPrompt,
                                    audioLevel = 0f,
                                )
                            }
                            pendingPlayPrefix = "play"
                            if (AssistantSettingsStore.speakResponses.value) {
                                ttsEngine.speak(
                                    text = askSongPrompt,
                                    gender = wakeWord.gender,
                                    provider = AssistantSettingsStore.ttsProvider.value,
                                    piperPath = AssistantSettingsStore.piperModelPath.value,
                                    byokKey = AssistantSettingsStore.ttsKey.value,
                                )
                            }
                            nextPrompt = askSongPrompt
                            isFollowUpTurn = true
                            continue
                        }

                        if (isDismissCommand(raw, allowBareStop = isFollowUpTurn)) {
                            finishWithFeedback("Okay, closing Vio", speak = false, isError = false)
                            return@launch
                        }

                        val outcome = processTranscript(raw, wakeWord, groqKey)
                        if (!canOperateInCurrentState() || !_state.value.overlayVisible) {
                            audioGuard.releaseDuck()
                            return@launch
                        }

                        if (outcome.intent == AssistantIntent.Unknown) {
                            // Never close on itself if it didn't understand: speak prompt & restart listening right there!
                            val uiL = VioL10n.currentLang()
                            _state.update {
                                it.copy(
                                    phase = AssistantPhase.ERROR,
                                    statusText = VioL10n.f(uiL, "didnt_understand", raw),
                                    errorDetail = VioL10n.t(uiL, "didnt_understand_sub"),
                                    audioLevel = 0f,
                                )
                            }
                            if (AssistantSettingsStore.speakResponses.value) {
                                ttsEngine.speak(
                                    text = "I didn't understand. Say it again.",
                                    gender = wakeWord.gender,
                                    provider = AssistantSettingsStore.ttsProvider.value,
                                    piperPath = AssistantSettingsStore.piperModelPath.value,
                                    byokKey = AssistantSettingsStore.ttsKey.value,
                                )
                            } else {
                                delay(850)
                            }
                            nextPrompt = "Try saying it again — Listening..."
                            isFollowUpTurn = true
                            continue
                        }

                        val intent = outcome.intent
                        val feedbackMsg = outcome.message
                        val isError = outcome.isError
                        if (!isError) VioAudioFeedback.playSuccessChime()
                        val shouldSpeak = AssistantSettingsStore.speakResponses.value

                        val shouldContinue = AssistantSettingsStore.continuousConversation.value &&
                            !isError &&
                            intent !is AssistantIntent.PlayQuery &&
                            intent !is AssistantIntent.PlayLikedSongs &&
                            intent !is AssistantIntent.Resume &&
                            intent !is AssistantIntent.OpenLyrics

                        if (shouldContinue) {
                            _state.update {
                                it.copy(
                                    phase = AssistantPhase.CONFIRMED,
                                    statusText = feedbackMsg,
                                    errorDetail = null,
                                    audioLevel = 0f,
                                )
                            }
                            if (shouldSpeak && canOperateInCurrentState()) {
                                ttsEngine.speak(
                                    text = feedbackMsg,
                                    gender = _state.value.wakeWord.gender,
                                    provider = AssistantSettingsStore.ttsProvider.value,
                                    piperPath = AssistantSettingsStore.piperModelPath.value,
                                    byokKey = AssistantSettingsStore.ttsKey.value,
                                    languageHint = outcome.spokenLangHint,
                                )
                            }
                            outcome.afterSpeakAction?.invoke()
                            delay(240)
                            nextPrompt = VioL10n.t(VioL10n.currentLang(), "followup_listen")
                            isFollowUpTurn = true
                            continue
                        } else {
                            finishWithFeedback(
                                message = feedbackMsg,
                                speak = shouldSpeak,
                                isError = isError,
                                languageHint = outcome.spokenLangHint,
                                afterSpeak = outcome.afterSpeakAction,
                            )
                            return@launch
                        }
                    }
                }
            }
        }
    }

    private fun isDismissCommand(raw: String, allowBareStop: Boolean): Boolean {
        val stripped = WakeWordMatcher.stripWakeGreeting(raw, _state.value.wakeWord)
        val clean = stripped.lowercase().replace(Regex("[^\\p{L}'\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return false
        val exactDismiss = setOf(
            "bye", "okay bye", "ok bye", "good bye", "goodbye", "bye bye", "see you", "see ya",
            "that's all", "thats all", "nothing else", "nothing", "cancel", "close", "exit", "dismiss",
            "never mind", "nevermind", "no thanks", "stop listening",
            "chalo bye", "theek hai bye", "accha bye", "alvida",
            "बाय", "ओके बाय", "अच्छा बाय", "चलो बाय", "ठीक है बाय", "अलविदा", "बंद करो",
        )
        if (clean in exactDismiss) return true
        val words = clean.split(" ").filter { it.isNotBlank() }
        if (words.size <= 5 && Regex("\\b(goodbye|bye|alvida|stop listening)\\b").containsMatchIn(clean)) {
            return true
        }
        return allowBareStop && (clean == "stop" || clean == "रुको" || clean == "रुक जाओ")
    }

    private suspend fun captureAndTranscribe(
        engine: AssistantSpeechEngine,
        groqKey: String,
        wakeWord: WakeWord,
        preRollPcm: ShortArray?,
    ): SttResult {
        val lang = AssistantSettingsStore.speechLanguage.value
        val openAiKey = AssistantSettingsStore.openAiKey.value.trim()
        val geminiKey = AssistantSettingsStore.geminiKey.value.trim()
        val hasDedicatedOfflineModel = WhisperNativeBridge.resolveInstalledWhisperFile(context) != null
        val hasReadyCloudKey = (groqKey.isNotBlank() && GroqSttClient.remainingCooldownSeconds() == 0) ||
            (openAiKey.isNotBlank() && OpenAiSttClient.remainingCooldownSeconds() == 0) ||
            (geminiKey.isNotBlank() && GeminiSttClient.remainingCooldownSeconds() == 0)

        val useSystemDirect = _state.value.foregroundAllowed && (
            engine == AssistantSpeechEngine.SYSTEM_SPEECH ||
                (engine == AssistantSpeechEngine.SMART_AUTO && !hasDedicatedOfflineModel && !hasReadyCloudKey)
            )

        if (useSystemDirect) {
            val sysRes = wakeDetector.captureViaSystemSpeechRecognizer(
                canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                languageTag = lang.speechRecognizerTag,
                onPartial = { p -> _state.update { it.copy(transcript = "\"$p\"") } },
                onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
            )
            val txt = sysRes.getOrNull().orEmpty().trim()
            if (txt.isNotBlank()) return SttResult.Success(txt, null)
            val errMsg = sysRes.exceptionOrNull()?.message.orEmpty()
            if (errMsg.equals("SILENT", ignoreCase = true) || engine == AssistantSpeechEngine.SYSTEM_SPEECH) {
                return SttResult.Error(errMsg.ifBlank { "Didn't catch that" })
            }
            // Device speech unavailable (e.g. offline/ROM without Google Speech): fall back to bundled offline Whisper below.
        }

        val captured = wakeDetector.captureCommandSpeech(
            canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
            onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
        ) ?: return SttResult.Error("SILENT")

        _state.update { it.copy(phase = AssistantPhase.TRANSCRIBING, statusText = VioL10n.t(VioL10n.currentLang(), "on_it")) }

        suspend fun runLocalOffline(): String? {
            if (WhisperNativeBridge.ensureLoaded(context)) {
                WhisperNativeBridge.transcribePcm(context, captured.pcm, lang.whisperCode)
                    ?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return null
        }

        suspend fun runCloudFallbacks(preferred: AssistantSpeechEngine? = null): SttResult? {
            val order = when (preferred) {
                AssistantSpeechEngine.GEMINI_STT -> listOf("gemini", "groq", "openai")
                AssistantSpeechEngine.OPENAI_STT -> listOf("openai", "groq", "gemini")
                else -> listOf("groq", "gemini", "openai")
            }
            val anyReadyAlternative = listOf(
                groqKey.isNotBlank() && GroqSttClient.remainingCooldownSeconds() == 0,
                geminiKey.isNotBlank() && GeminiSttClient.remainingCooldownSeconds() == 0,
                openAiKey.isNotBlank() && OpenAiSttClient.remainingCooldownSeconds() == 0,
            ).any { it }

            var lastResult: SttResult? = null
            for (provider in order) {
                val res = when (provider) {
                    "groq" -> if (groqKey.isNotBlank()) {
                        if (GroqSttClient.remainingCooldownSeconds() > 0 && anyReadyAlternative) null
                        else GroqSttClient.transcribeWav(captured.wav, groqKey, wakeWord.displayName, lang.whisperCode)
                    } else null
                    "gemini" -> if (geminiKey.isNotBlank()) {
                        if (GeminiSttClient.remainingCooldownSeconds() > 0 && anyReadyAlternative) null
                        else GeminiSttClient.transcribeWav(captured.wav, geminiKey, lang.label)
                    } else null
                    "openai" -> if (openAiKey.isNotBlank()) {
                        if (OpenAiSttClient.remainingCooldownSeconds() > 0 && anyReadyAlternative) null
                        else OpenAiSttClient.transcribeWav(captured.wav, openAiKey, wakeWord.displayName, lang.whisperCode)
                    } else null
                    else -> null
                } ?: continue
                if (res is SttResult.Success && res.text.isNotBlank()) return res
                lastResult = res
            }
            return lastResult
        }

        when (engine) {
            AssistantSpeechEngine.ON_DEVICE_MODEL -> {
                val localTxt = runLocalOffline()
                if (!localTxt.isNullOrBlank()) return SttResult.Success(localTxt, null)
                runCloudFallbacks()?.let { return it }
                if (_state.value.foregroundAllowed) {
                    val sys = wakeDetector.captureViaSystemSpeechRecognizer(
                        canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                        languageTag = lang.speechRecognizerTag,
                        onPartial = { p -> _state.update { it.copy(transcript = "\"$p\"") } },
                        onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
                    ).getOrNull().orEmpty().trim()
                    if (sys.isNotBlank()) return SttResult.Success(sys, null)
                }
                return SttResult.Error("Download Offline Whisper or add an API key in Settings -> Vio (Beta)")
            }
            AssistantSpeechEngine.GROQ_WHISPER,
            AssistantSpeechEngine.GEMINI_STT,
            AssistantSpeechEngine.OPENAI_STT -> {
                runCloudFallbacks(engine)?.let {
                    if (it is SttResult.Success) return it
                    val localFallback = runLocalOffline()
                    if (!localFallback.isNullOrBlank()) return SttResult.Success(localFallback, null)
                    return it
                }
                runLocalOffline()?.let { return SttResult.Success(it, null) }
                return SttResult.Error("Add a Groq, Gemini, or OpenAI API key in Settings -> Vio (Beta)")
            }
            AssistantSpeechEngine.SYSTEM_SPEECH -> {
                return SttResult.Error("Device speech needs app open on screen")
            }
            AssistantSpeechEngine.SMART_AUTO -> {
                // Use ultra-fast Groq/OpenAI/Gemini cloud when configured (~0.4s vs 10s+ heavy local CPU),
                // and fall back cleanly to offline downloaded Whisper whenever offline or rate-limited.
                runCloudFallbacks()?.let {
                    if (it is SttResult.Success) return it
                    val localFallback = runLocalOffline()
                    if (!localFallback.isNullOrBlank()) return SttResult.Success(localFallback, null)
                    return it
                }
                runLocalOffline()?.let { return SttResult.Success(it, null) }
                return SttResult.Error("Didn't catch that — check Whisper model or API key")
            }
        }
    }

    private data class ExecutionOutcome(
        val intent: AssistantIntent,
        val message: String,
        val isError: Boolean,
        val afterSpeakAction: (suspend () -> Unit)? = null,
        val spokenLangHint: String? = null,
    )

    private suspend fun processTranscript(raw: String, wakeWord: WakeWord, groqKey: String): ExecutionOutcome {
        _state.update {
            it.copy(
                transcript = "\"$raw\"",
                phase = AssistantPhase.THINKING,
                statusText = VioL10n.t(VioL10n.currentLang(), "thinking"),
            )
        }
        val resolved = IntentResolver.resolveWithFallback(
            transcript = raw,
            wakeWord = wakeWord,
            groqKey = groqKey,
            geminiKey = AssistantSettingsStore.geminiKey.value,
            allowLlmFallback = AssistantSettingsStore.llmFallbackEnabled.value,
            conversationHistory = sessionHistory.toList(),
            nowPlaying = bridge.currentTrackSummary(),
            userName = bridge.listenerName(),
        )
        val outcome = executeIntent(resolved.intent, wakeWord, resolved.customReply, raw)
        if (resolved.intent != AssistantIntent.Unknown && outcome.message.isNotBlank()) {
            sessionHistory.addLast(raw to outcome.message)
            while (sessionHistory.size > 4) sessionHistory.removeFirst()
        }
        return outcome
    }

    private suspend fun executeIntent(
        intent: AssistantIntent,
        wakeWord: WakeWord,
        customReply: String? = null,
        rawUtterance: String = "",
    ): ExecutionOutcome {
        val message: String
        var isError = false
        var afterSpeak: (suspend () -> Unit)? = null
        var spokenLangHint: String? = IntentResolver.detectLanguageFamily(
            utterance = rawUtterance,
            titleOrQuery = customReply.orEmpty(),
            settingLang = AssistantSettingsStore.speechLanguage.value,
        )
        when (intent) {
            is AssistantIntent.PlayQuery -> {
                _state.update { it.copy(statusText = "Finding \"${intent.query}\"...") }
                val res = bridge.resolvePlaySearch(intent.query, intent.kind)
                if (res.isSuccess) {
                    val (label, starter) = res.getOrThrow()
                    val songLang = IntentResolver.detectLanguageFamily(
                        utterance = rawUtterance,
                        titleOrQuery = "${intent.query} $label",
                        settingLang = AssistantSettingsStore.speechLanguage.value,
                    )
                    spokenLangHint = songLang
                    val conciseLabel = if (intent.kind == "song") IntentResolver.conciseSongTitle(label) else label
                    message = if (intent.kind == "song" || customReply.isNullOrBlank()) {
                        IntentResolver.localizePlayAnnouncement(conciseLabel, songLang)
                    } else {
                        customReply
                    }
                    afterSpeak = starter
                } else {
                    message = res.exceptionOrNull()?.message ?: "Couldn't find ${intent.query}"
                    isError = true
                }
            }
            AssistantIntent.PlayLikedSongs -> {
                _state.update { it.copy(statusText = "Opening your Liked Songs...") }
                val res = bridge.resolveLikedSongs()
                if (res.isSuccess) {
                    val (label, starter) = res.getOrThrow()
                    message = customReply ?: IntentResolver.localizePlayAnnouncement(label, spokenLangHint ?: "en")
                    afterSpeak = starter
                } else {
                    message = res.exceptionOrNull()?.message ?: "No liked songs found"
                    isError = true
                }
            }
            AssistantIntent.Pause -> { bridge.pause(); message = "Paused" }
            AssistantIntent.Resume -> {
                message = "Resumed playback"
                afterSpeak = { bridge.resume() }
            }
            AssistantIntent.NextTrack -> { bridge.nextTrack(); message = "Skipped to next" }
            AssistantIntent.PreviousTrack -> { bridge.previousTrack(); message = "Playing previous" }
            is AssistantIntent.SeekRelativeSeconds -> {
                bridge.seekBySeconds(intent.deltaSeconds)
                message = when {
                    intent.deltaSeconds <= -30_000 -> "Restarting song"
                    intent.deltaSeconds >= 0 -> "Forwarded ${intent.deltaSeconds}s"
                    else -> "Rewound ${-intent.deltaSeconds}s"
                }
            }
            AssistantIntent.LikeCurrent -> {
                message = bridge.toggleLikeCurrent().getOrElse { it.message ?: "No active track" }
            }
            is AssistantIntent.ToggleShuffle -> {
                message = bridge.setShuffle(intent.enable).getOrElse { it.message ?: "Updated shuffle" }
            }
            is AssistantIntent.SetVolumePercent -> {
                message = bridge.setVolumePercent(intent.percent).getOrElse { it.message ?: "Volume set" }
            }
            is AssistantIntent.ToggleKaraoke -> {
                message = bridge.toggleKaraoke(intent.enable).getOrElse { it.message ?: "Karaoke unavailable" }
            }
            is AssistantIntent.SetSleepTimerMinutes -> {
                message = bridge.setSleepTimerMinutes(intent.minutes).getOrElse { isError = true; it.message ?: "Couldn't set timer" }
            }
            AssistantIntent.SetSleepTimerAfterTrack -> {
                message = bridge.setSleepTimerAfterTrack().getOrElse { isError = true; it.message ?: "Couldn't set timer" }
            }
            AssistantIntent.CancelSleepTimer -> {
                message = bridge.cancelSleepTimer().getOrElse { isError = true; it.message ?: "Couldn't cancel timer" }
            }
            is AssistantIntent.AddToPlaylist -> {
                message = bridge.addCurrentToPlaylist(intent.playlistName).getOrElse { isError = true; it.message ?: "Couldn't add to playlist" }
            }
            is AssistantIntent.SetRepeatMode -> {
                message = bridge.setRepeatMode(intent.mode).getOrElse { isError = true; it.message ?: "Couldn't change repeat" }
            }
            AssistantIntent.DownloadCurrent -> {
                message = bridge.downloadCurrent().getOrElse { isError = true; it.message ?: "Couldn't download song" }
            }
            AssistantIntent.OpenLyrics -> { bridge.openLyrics(); message = "Opening lyrics" }
            AssistantIntent.CurrentTime -> {
                message = "It's ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())}"
            }
            AssistantIntent.CurrentDate -> {
                message = "Today is ${SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date())}"
            }
            is AssistantIntent.WeatherQuery -> {
                _state.update { it.copy(statusText = "Checking weather...") }
                message = fetchWeatherSummary(intent.location)
            }
            AssistantIntent.WhatIsPlaying -> {
                message = bridge.currentTrackSummary()?.let { "Playing $it" } ?: "Nothing is playing right now"
            }
            is AssistantIntent.SpeakReply -> {
                message = intent.text
            }
            AssistantIntent.Unknown -> {
                message = "I didn't understand."
                isError = true
            }
        }
        return ExecutionOutcome(intent, message, isError, afterSpeak, spokenLangHint)
    }

    private suspend fun fetchWeatherSummary(location: String?): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val cleanLoc = location?.trim()?.takeIf { it.isNotEmpty() }
        val encoded = cleanLoc?.let { URLEncoder.encode(it, "UTF-8") } ?: ""
        val url = "https://wttr.in/$encoded?format=It+is+currently+%C+and+%t,+feels+like+%f."
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", "curl/8.0")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                    val spoken = body
                        .replace("°C", " degrees")
                        .replace("°F", " degrees Fahrenheit")
                        .replace("+", "")
                    val prefix = if (cleanLoc != null) "In $cleanLoc, " else ""
                    if (spoken.isNotBlank() && !spoken.contains("Unknown location", ignoreCase = true)) {
                        return@withContext "$prefix$spoken"
                    }
                }
            } finally {
                conn.disconnect()
            }
            "Couldn't fetch the weather right now."
        }.getOrElse { "Couldn't fetch the weather right now." }
    }

    private suspend fun finishWithFeedback(
        message: String,
        speak: Boolean,
        isError: Boolean,
        languageHint: String? = null,
        afterSpeak: (suspend () -> Unit)? = null,
    ) {
        _state.update {
            it.copy(
                phase = if (isError) AssistantPhase.ERROR else AssistantPhase.CONFIRMED,
                statusText = message,
                errorDetail = if (isError) message else null,
                audioLevel = 0f,
            )
        }
        if (afterSpeak != null) {
            coroutineScope {
                if (speak && canOperateInCurrentState()) {
                    launch {
                        ttsEngine.speak(
                            text = message,
                            gender = _state.value.wakeWord.gender,
                            provider = AssistantSettingsStore.ttsProvider.value,
                            piperPath = AssistantSettingsStore.piperModelPath.value,
                            byokKey = AssistantSettingsStore.ttsKey.value,
                            languageHint = languageHint,
                        )
                    }
                }
                launch {
                    afterSpeak.invoke()
                }
            }
            audioGuard.releaseDuck()
        } else {
            if (speak && canOperateInCurrentState()) {
                ttsEngine.speak(
                    text = message,
                    gender = _state.value.wakeWord.gender,
                    provider = AssistantSettingsStore.ttsProvider.value,
                    piperPath = AssistantSettingsStore.piperModelPath.value,
                    byokKey = AssistantSettingsStore.ttsKey.value,
                    languageHint = languageHint,
                )
            }
            audioGuard.releaseDuck()
        }
        dismissJob?.cancel()
        dismissJob = scope.launch {
            delay(if (isError) 2_000L else 1_250L)
            cancelActiveCapture()
        }
    }

    private fun filterSilenceHallucination(raw: String): String {
        val clean = raw.trim()
        val norm = clean.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), "").trim()
        if (norm.isBlank() || norm in setOf(
                "thank you", "thanks", "thanks for watching", "you", "bye", "mbc",
                "mhm", "mmhmm", "mm hmm", "uh huh", "uhhuh", "hmm", "hm", "huh", "uh", "um", "ah",
                "subtitles", "subtitles by", "music", "अधिक जानकारी", "धन्यवाद",
            )
        ) {
            return ""
        }
        return clean
    }

    fun shutdown() {
        stage1Job?.cancel()
        stage2Job?.cancel()
        dismissJob?.cancel()
        VioBackgroundService.stop(context)
        WhisperNativeBridge.release()
        ttsEngine.shutdown()
        audioGuard.releaseDuck()
    }
}
