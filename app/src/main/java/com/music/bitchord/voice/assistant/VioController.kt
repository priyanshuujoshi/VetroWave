package com.music.bitchord.voice.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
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
import java.util.concurrent.atomic.AtomicLong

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
    private val carScoManager = CarBluetoothScoManager(context)

    val audioGuard = ForegroundAudioGuard(
        context = context,
        duckPlayerVolume = duckPlayerVolume,
        onBackgrounded = {
            if (!AssistantSettingsStore.keepListeningMinimized.value && !AssistantSettingsStore.carConnected.value) {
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
    private var idleSleepJob: Job? = null
    private var stage1DelayedRestartJob: Job? = null
    @Volatile
    private var lastSyncedBoost: Float = AssistantSettingsStore.kwsBoostScore.value
    @Volatile
    private var lastSyncedThreshold: Float = AssistantSettingsStore.kwsThreshold.value
    @Volatile
    private var ttsPreviewActive: Boolean = false
    @Volatile
    private var ttsSpeakingLockout: Boolean = false
    @Volatile
    private var wakeSleepingDueToPause: Boolean = false
    @Volatile
    private var stage2TransitionPending: Boolean = false
    private val lastWakeActivityMs = AtomicLong(System.currentTimeMillis())
    @Volatile
    private var lastObservedPlayingState: Boolean? = null
    @Volatile
    private var lastObservedTrackSummary: String? = null
    @Volatile
    private var pendingWakeHandoff: WakeAudioHandoff? = null
    @Volatile
    private var pendingChoiceStarters: Map<AssistantSongChoice, suspend () -> Unit> = emptyMap()
    @Volatile
    private var pendingChoiceRawQuery: String = ""
    private var hasMicPermission: Boolean = false
    @Volatile
    private var requestLocationPermission: (() -> Unit)? = null
    @Volatile
    private var askedLocationOnce = false
    @Volatile
    private var shownBatterySaverPopupForSession = false

    fun setLocationRequester(requester: (() -> Unit)?) {
        requestLocationPermission = requester
    }

    fun onLocationPermissionGranted() {
        askedLocationOnce = true
    }

    fun dismissBatterySaverPopup() {
        _state.update { it.copy(batterySaverPopupMessage = null) }
    }

    companion object {
        private val activeControllerCount = java.util.concurrent.atomic.AtomicInteger(0)
    }

    private data class BatteryStatus(
        val pct: Int,
        val isCharging: Boolean,
        val batterySaverOn: Boolean,
    ) {
        val pausedByBattery: Boolean get() = batterySaverOn || (pct in 1..20 && !isCharging)
    }

    private fun readBatteryStatus(): BatteryStatus {
        val powerMgr = runCatching { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
        val batterySaver = powerMgr?.isPowerSaveMode == true
        var isCharging = false
        val intentPct = runCatching {
            val st = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = st?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = st?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = st?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val plugged = st?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            isCharging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
        }.getOrDefault(-1)
        if (intentPct in 0..100) return BatteryStatus(intentPct, isCharging, batterySaver)
        val bm = runCatching { context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager }.getOrNull()
        val cap = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 }.getOrDefault(-1)
        val pct = if (cap in 0..100) cap else -1
        return BatteryStatus(pct, isCharging, batterySaver)
    }

    private fun checkAndNotifyBatterySaverState(bat: BatteryStatus) {
        val st = _state.value
        if (!isPhoneUiHost) return
        val pausedByBattery = bat.pausedByBattery
        if (!st.betaEnabled || !st.handsFreeEnabled || st.micMuted || !st.foregroundAllowed) {
            if (!pausedByBattery) shownBatterySaverPopupForSession = false
            return
        }
        if (pausedByBattery) {
            if (!shownBatterySaverPopupForSession) {
                shownBatterySaverPopupForSession = true
                val msg = if ((bat.pct in 1..20 && !bat.isCharging) || (bat.batterySaverOn && bat.pct in 1..20)) {
                    "Now hands-free feature will not work, your battery percentage is below 20%"
                } else if (bat.pct in 21..100) {
                    "Now hands-free feature will not work, your battery percentage is below 20% or Battery Saver is on (currently ${bat.pct}%)."
                } else {
                    "Now hands-free feature will not work, your battery percentage is below 20%"
                }
                AssistantSettingsStore.log("BATTERY_SAVER_PAUSE batterySaver=${bat.batterySaverOn} pct=${bat.pct} charging=${bat.isCharging}")
                _state.update { it.copy(batterySaverPopupMessage = msg) }
            }
        } else {
            shownBatterySaverPopupForSession = false
            if (st.batterySaverPopupMessage != null) {
                _state.update { it.copy(batterySaverPopupMessage = null) }
            }
        }
    }

    private val sessionHistory = ArrayDeque<Pair<String, String>>()

    init {
        activeControllerCount.incrementAndGet()
        refreshPermission()
        syncFromSettings()
        scope.launch(Dispatchers.IO) {
            runCatching {
                VoiceModelDownloader.ensureBundledDefaults(context)
                VoiceModelDownloader.refreshStatus(context)
                if (AssistantSettingsStore.betaEnabled.value) {
                    ttsEngine.warmUp()
                }
            }.onFailure { t ->
                AssistantSettingsStore.log("Vio init background setup warning: ${t.message}")
            }
            withContext(Dispatchers.Main) { syncFromSettings() }
        }
        scope.launch {
            AssistantSettingsStore.calibrationActive.collect { active ->
                if (active) {
                    stage1Job?.cancel()
                    stage1Job = null
                } else {
                    evaluateStage1Loop()
                }
            }
        }
        // Smart 3-minute paused auto-sleep & Battery Saver monitor (battery IPC off Main thread)
        idleSleepJob = scope.launch {
            var lastSleepCheckPlaying: Boolean? = null
            var lastSleepCheckTrack: String? = null
            while (true) {
                delay(5_000L)
                val st = _state.value
                if (!st.betaEnabled || !st.handsFreeEnabled || st.micMuted) {
                    lastWakeActivityMs.set(System.currentTimeMillis())
                    wakeSleepingDueToPause = false
                    AssistantSettingsStore.setHandsFreeAsleep(false)
                    if (st.wakeAsleep) _state.update { it.copy(wakeAsleep = false) }
                    continue
                }
                val bat = withContext(Dispatchers.IO) { readBatteryStatus() }
                checkAndNotifyBatterySaverState(bat)
                if (bat.pausedByBattery) {
                    if (stage1Job?.isActive == true) {
                        stage1Job?.cancel()
                        stage1Job = null
                        _state.update { it.copy(phase = AssistantPhase.IDLE, audioLevel = 0f) }
                    }
                    continue
                }
                val autoSleepOn = AssistantSettingsStore.autoSleepEnabled.value
                val playingNow = bridge.isPlaying()
                val curTrack = bridge.currentTrackSummary()
                if (playingNow != lastSleepCheckPlaying || curTrack != lastSleepCheckTrack) {
                    lastSleepCheckPlaying = playingNow
                    lastSleepCheckTrack = curTrack
                    resetPauseSleepTimer("playback_changed")
                }
                if (!autoSleepOn) {
                    lastWakeActivityMs.set(System.currentTimeMillis())
                    if (wakeSleepingDueToPause) {
                        wakeSleepingDueToPause = false
                        AssistantSettingsStore.setHandsFreeAsleep(false)
                        _state.update { it.copy(wakeAsleep = false) }
                        evaluateStage1Loop()
                    }
                    continue
                }
                if (playingNow || st.overlayVisible || !st.foregroundAllowed) {
                    lastWakeActivityMs.set(System.currentTimeMillis())
                    if (wakeSleepingDueToPause && playingNow) {
                        wakeSleepingDueToPause = false
                        AssistantSettingsStore.setHandsFreeAsleep(false)
                        _state.update { it.copy(wakeAsleep = false) }
                        evaluateStage1Loop()
                    }
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastWakeActivityMs.get() >= 180_000L) {
                        if (!wakeSleepingDueToPause) {
                            wakeSleepingDueToPause = true
                            AssistantSettingsStore.setHandsFreeAsleep(true)
                            stage1Job?.cancel()
                            stage1Job = null
                            _state.update { it.copy(phase = AssistantPhase.IDLE, audioLevel = 0f, wakeAsleep = true) }
                            AssistantSettingsStore.log("Auto-slept hands-free wake after 3m pause inactivity")
                        }
                    } else if (stage1Job == null && !wakeSleepingDueToPause) {
                        evaluateStage1Loop()
                    }
                }
            }
        }
    }

    fun resetPauseSleepTimer(reason: String = "activity") {
        lastWakeActivityMs.set(System.currentTimeMillis())
        if (wakeSleepingDueToPause) {
            wakeSleepingDueToPause = false
            AssistantSettingsStore.setHandsFreeAsleep(false)
            _state.update { it.copy(wakeAsleep = false) }
            AssistantSettingsStore.log("Hands-free woke ($reason)")
            evaluateStage1Loop()
        }
    }

    fun onPlaybackActivityChanged(playingNow: Boolean, trackKey: String?) {
        if (playingNow != lastObservedPlayingState || trackKey != lastObservedTrackSummary) {
            lastObservedPlayingState = playingNow
            lastObservedTrackSummary = trackKey
            resetPauseSleepTimer("playback_changed")
        }
    }

    fun downloadOfflineWhisperNow() {
        VoiceModelDownloader.startDownloadVoicePack(context)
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
        val micMuted = AssistantSettingsStore.micMuted.value
        val keepMin = AssistantSettingsStore.keepListeningMinimized.value
        val continuous = AssistantSettingsStore.continuousConversation.value
        val btnStyle = AssistantSettingsStore.buttonStyle.value
        val animPreset = AssistantSettingsStore.animationPreset.value
        val speechEng = AssistantSettingsStore.speechEngine.value
        val speak = AssistantSettingsStore.speakResponses.value
        val preset = AssistantSettingsStore.voicePreset.value
        val fallback = AssistantSettingsStore.llmFallbackEnabled.value
        val wakeChanged = _state.value.wakeWord != wake
        val newBoost = AssistantSettingsStore.kwsBoostScore.value
        val newThresh = AssistantSettingsStore.kwsThreshold.value
        val sensitivityChanged = (newBoost != lastSyncedBoost) || (newThresh != lastSyncedThreshold)
        lastSyncedBoost = newBoost
        lastSyncedThreshold = newThresh

        // Unload optional heavy Whisper RAM if user switched to API-key-only mode
        if (speechEng == AssistantSpeechEngine.USE_API_KEY) {
            WhisperNativeBridge.release()
        }
        if (!AssistantSettingsStore.autoSleepEnabled.value && wakeSleepingDueToPause) {
            wakeSleepingDueToPause = false
            AssistantSettingsStore.setHandsFreeAsleep(false)
        }

        _state.update {
            it.copy(
                betaEnabled = beta,
                wakeWord = wake,
                handsFreeEnabled = handsFree,
                micMuted = micMuted,
                keepListeningMinimized = keepMin,
                continuousConversation = continuous,
                foregroundAllowed = audioGuard.isForeground.value,
                carConnected = AssistantSettingsStore.carConnected.value,
                carMicSource = AssistantSettingsStore.carMicSource.value,
                buttonStyle = btnStyle,
                animationPreset = animPreset,
                speechEngine = speechEng,
                speakResponses = speak,
                voicePreset = preset,
                llmFallbackEnabled = fallback,
                vadModelReady = modelStat.vadInstalled,
                asrModelReady = modelStat.asrInstalled,
                wakeAsleep = wakeSleepingDueToPause,
                phase = if (!beta) AssistantPhase.DISABLED else if (micMuted) AssistantPhase.IDLE else it.phase,
                overlayVisible = if (!beta || micMuted) false else it.overlayVisible,
            )
        }
        if (wakeChanged || sensitivityChanged || !beta || !handsFree || micMuted) {
            stage1Job?.cancel()
            stage1Job = null
        }
        ttsEngine.invalidatePhraseCacheAndPrecache()
        if (beta) ttsEngine.warmUp()
        if (micMuted) {
            stage2Job?.cancel()
            stage2Job = null
            ttsEngine.stop()
            audioGuard.releaseDuck()
        }
        val carNow = AssistantSettingsStore.carConnected.value
        val allowCarBg = carNow && (AssistantSettingsStore.phoneUiForeground.value || !isPhoneUiHost)
        if (beta && handsFree && hasMicPermission && !micMuted && (keepMin || allowCarBg)) {
            val outcome = VioBackgroundService.start(context, forCarDrive = carNow)
            if (carNow && outcome == VioBackgroundService.StartOutcome.BLOCKED_BG_FGS) {
                VioBackgroundService.showCarEnableNotification(context)
            }
        } else if (!keepMin && !carNow) {
            VioBackgroundService.stop(context)
        }
        evaluateStage1Loop()
    }

    fun toggleMicMute(): Boolean {
        val next = !AssistantSettingsStore.micMuted.value
        AssistantSettingsStore.setMicMuted(next)
        syncFromSettings()
        return next
    }

    fun setForeground(inForeground: Boolean) {
        if (isPhoneUiHost) {
            AssistantSettingsStore.setPhoneUiForeground(inForeground)
        }
        refreshPermission()
        audioGuard.onForegroundChanged(inForeground)
        _state.update { it.copy(foregroundAllowed = inForeground) }
        if (inForeground || AssistantSettingsStore.keepListeningMinimized.value) {
            resetPauseSleepTimer("foreground_return")
            evaluateStage1Loop()
        } else {
            stage1Job?.cancel()
            stage1Job = null
        }
    }

    fun onTapTrigger(onRequestMicPermission: () -> Unit) {
        syncFromSettings()
        if (!_state.value.betaEnabled || _state.value.micMuted) return
        resetPauseSleepTimer("tap_trigger")
        refreshPermission()
        if (!hasMicPermission) {
            onRequestMicPermission()
            return
        }
        if (_state.value.overlayVisible && stage2Job?.isActive == true) {
            cancelActiveCapture()
        } else {
            startStage2Session(fromWakeWord = false, wakePhrase = null)
        }
    }

    fun previewWakeWordAck(wakeWord: WakeWord) {
        previewJob?.cancel()
        previewJob = scope.launch {
            ttsPreviewActive = true
            stage1Job?.cancel()
            stage1Job = null
            try {
                ttsEngine.playWakeAck(AssistantSettingsStore.voiceGender.value)
            } finally {
                ttsPreviewActive = false
                evaluateStage1Loop()
            }
        }
    }

    fun previewSelectedVoice(preset: VioVoicePreset = AssistantSettingsStore.voicePreset.value) {
        previewJob?.cancel()
        previewJob = scope.launch {
            ttsPreviewActive = true
            stage1Job?.cancel()
            stage1Job = null
            try {
                ttsEngine.warmUp()
                delay(120)
                ttsEngine.previewPreset(preset, AssistantSettingsStore.wakeWord.value, AssistantSettingsStore.voiceGender.value)
            } finally {
                delay(150)
                ttsPreviewActive = false
                evaluateStage1Loop()
            }
        }
    }

    fun previewLanguageSample(lang: AssistantLanguage, gender: VoiceGender) {
        previewJob?.cancel()
        previewJob = scope.launch {
            ttsPreviewActive = true
            stage1Job?.cancel()
            stage1Job = null
            try {
                ttsEngine.warmUp()
                delay(120)
                ttsEngine.previewPreset(
                    preset = AssistantSettingsStore.voicePreset.value,
                    wakeWord = AssistantSettingsStore.wakeWord.value,
                    gender = gender,
                    overrideLanguage = lang,
                )
            } finally {
                delay(150)
                ttsPreviewActive = false
                evaluateStage1Loop()
            }
        }
    }

    suspend fun probeInstalledVoices(): List<AssistantTtsEngine.VerifiedVoiceProbe> =
        ttsEngine.probeSystemVoices()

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
        stage2TransitionPending = false
        pendingWakeHandoff?.close()
        pendingWakeHandoff = null
        pendingChoiceStarters = emptyMap()
        pendingChoiceRawQuery = ""
        SpeculativeTrackPrefetcher.clear()
        sessionHistory.clear()
        ttsSpeakingLockout = false
        ttsEngine.stop()
        audioGuard.releaseDuck()
        _state.update {
            it.copy(
                overlayVisible = false,
                transcript = "",
                statusText = "Listening...",
                errorDetail = null,
                audioLevel = 0f,
                songChoices = emptyList(),
                needsOfflineModelDownload = false,
                phase = if (!it.betaEnabled) AssistantPhase.DISABLED
                else if (it.handsFreeEnabled && (it.foregroundAllowed || it.keepListeningMinimized)) AssistantPhase.ARMED_HANDS_FREE
                else AssistantPhase.IDLE,
            )
        }
        stage1DelayedRestartJob?.cancel()
        stage1DelayedRestartJob = scope.launch {
            delay(260)
            evaluateStage1Loop()
        }
    }

    fun selectDisambiguatedSong(choice: AssistantSongChoice) {
        resetPauseSleepTimer("song_choice")
        val starter = pendingChoiceStarters[choice] ?: return
        val origQ = pendingChoiceRawQuery
        pendingChoiceStarters = emptyMap()
        pendingChoiceRawQuery = ""
        dismissJob?.cancel()
        if (origQ.isNotBlank()) {
            AssistantSettingsStore.recordLearnedSongCorrection(origQ, "${choice.title} by ${choice.artist}")
        }
        val label = IntentResolver.formatSongWithArtist(choice.title, choice.artist)
        val msg = IntentResolver.localizePlayAnnouncement(label, VioL10n.currentLang())
        _state.update {
            it.copy(
                phase = AssistantPhase.CONFIRMED,
                statusText = msg,
                songChoices = emptyList(),
                errorDetail = null,
            )
        }
        scope.launch {
            starter.invoke()
            VioAudioFeedback.playSuccessChime()
            delay(900)
            cancelActiveCapture()
        }
    }

    private fun stopAllForBackground() {
        stage1Job?.cancel()
        stage2Job?.cancel()
        dismissJob?.cancel()
        SpeculativeTrackPrefetcher.clear()
        ttsSpeakingLockout = false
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
        return st.betaEnabled && !st.micMuted && !AssistantSettingsStore.calibrationActive.value &&
            hasMicPermission && (st.foregroundAllowed || st.keepListeningMinimized || AssistantSettingsStore.carConnected.value)
    }

    private fun evaluateStage1Loop() {
        val st = _state.value
        val allowed = st.foregroundAllowed || st.keepListeningMinimized || AssistantSettingsStore.carConnected.value
        val bat = readBatteryStatus()
        val blockedByBattery = bat.pausedByBattery
        if (st.betaEnabled && st.handsFreeEnabled && !st.micMuted && st.foregroundAllowed) {
            checkAndNotifyBatterySaverState(bat)
        }
        val hasKws = SherpaKwsEngine.isModelAvailable(context)
        val shouldRun = st.betaEnabled && !st.micMuted && !AssistantSettingsStore.calibrationActive.value &&
            !stage2TransitionPending &&
            st.handsFreeEnabled && allowed && hasMicPermission && !st.overlayVisible &&
            !ttsPreviewActive && !wakeSleepingDueToPause && !blockedByBattery && hasKws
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
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (!cur.betaEnabled || !cur.handsFreeEnabled || !(cur.foregroundAllowed || cur.keepListeningMinimized || AssistantSettingsStore.carConnected.value) ||
                    !hasMicPermission || cur.overlayVisible || ttsPreviewActive || wakeSleepingDueToPause ||
                    stage2TransitionPending || pm?.isPowerSaveMode == true
                ) {
                    break
                }
                var triggered = false
                var matchedWakePhrase: String? = null
                try {
                    val activeWake = _state.value.wakeWord
                    wakeDetector.monitorWakeWord(
                        canRun = {
                            val c = _state.value
                            c.betaEnabled && !c.micMuted && !AssistantSettingsStore.calibrationActive.value &&
                                !stage2TransitionPending &&
                                c.handsFreeEnabled && (c.foregroundAllowed || c.keepListeningMinimized || AssistantSettingsStore.carConnected.value) &&
                                hasMicPermission && !c.overlayVisible && !ttsPreviewActive && !wakeSleepingDueToPause
                        },
                        isMusicPlaying = { bridge.isSpeakerAudioActive() },
                        isTtsSpeaking = { ttsSpeakingLockout },
                        wakeWord = activeWake,
                        onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl * 0.4f) } },
                        onKwsWakeMatched = { wakePhrase, handoff ->
                            stage2TransitionPending = true
                            pendingWakeHandoff?.close()
                            pendingWakeHandoff = handoff
                            AssistantSettingsStore.beginTraceTurn("wake:$wakePhrase")
                            matchedWakePhrase = wakePhrase
                            triggered = true
                            true
                        },
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    AssistantSettingsStore.log("Stage 1 KWS loop recovered: ${t.message}")
                    delay(900)
                }
                if (triggered) {
                    stage1Job = null
                    startStage2Session(fromWakeWord = true, wakePhrase = matchedWakePhrase)
                    break
                }
                delay(240)
            }
        }
    }

    private fun readRingerModeLabel(): String = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        when (am?.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> "NORMAL"
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            else -> "UNKNOWN"
        }
    }.getOrDefault("UNKNOWN")

    private data class CaptureBundle(
        val stt: SttResult,
        val alternatives: List<String> = emptyList(),
        val capturedPcm: ShortArray? = null,
    )

    private fun startStage2Session(
        fromWakeWord: Boolean,
        wakePhrase: String? = null,
    ) {
        if (!canOperateInCurrentState()) {
            stage2TransitionPending = false
            pendingWakeHandoff?.close()
            pendingWakeHandoff = null
            return
        }
        stage2TransitionPending = true
        resetPauseSleepTimer("stage2_start")
        if (!fromWakeWord) {
            AssistantSettingsStore.beginTraceTurn("tap")
        }
        val ringerBefore = readRingerModeLabel()
        var ringerDuring = ringerBefore
        stage1DelayedRestartJob?.cancel()
        stage1DelayedRestartJob = null
        stage1Job?.cancel()
        stage1Job = null
        stage2Job?.cancel()
        dismissJob?.cancel()
        pendingChoiceStarters = emptyMap()
        pendingChoiceRawQuery = ""
        SpeculativeTrackPrefetcher.clear()
        ttsEngine.warmUp()

        stage2Job = scope.launch {
            var handoffToDismiss = false
            val wasPlayingBeforeTurn = bridge.isPlaying()
            var pausedForScoTurn = false
            var restorePlaybackNeeded = false
            try {
                audioGuard.acquireDuck(0.06f)
                VioAudioFeedback.vibrateWake(context)
                var pendingPlayPrefix: String? = null
                var isFollowUpTurn = false
                var silentMissCount = 0
                var nextPrompt = VioL10n.t(VioL10n.currentLang(), "listening")

                while (canOperateInCurrentState()) {
                val wakeWord = _state.value.wakeWord
                val engine = AssistantSettingsStore.speechEngine.value
                val groqKey = AssistantSettingsStore.groqKey.value.trim()
                val isCarMode = !isPhoneUiHost || AssistantSettingsStore.carConnected.value

                _state.update {
                    it.copy(
                        overlayVisible = true,
                        phase = AssistantPhase.LISTENING,
                        transcript = "",
                        songChoices = emptyList(),
                        needsOfflineModelDownload = false,
                        statusText = when {
                            fromWakeWord && pendingPlayPrefix == null && !isFollowUpTurn && AssistantSettingsStore.wakeAckEnabled.value ->
                                if (wakeWord.gender == VoiceGender.FEMALE) "Mm-hmm?" else "Uh-huh?"
                            else -> nextPrompt
                        },
                        errorDetail = null,
                        rateLimitRetrySeconds = 0,
                    )
                }

                val activeHandoff = pendingWakeHandoff
                pendingWakeHandoff = null
                val userAlreadySpeakingCmd = activeHandoff?.hasTrailingSpeech() == true
                // Concurrent short ack only when user paused after calling wake word (never collide over one-breath commands)
                if (fromWakeWord && pendingPlayPrefix == null && !isFollowUpTurn && !userAlreadySpeakingCmd && AssistantSettingsStore.wakeAckEnabled.value) {
                    launch {
                        ttsSpeakingLockout = true
                        runCatching { ttsEngine.playWakeAck(AssistantSettingsStore.voiceGender.value) }
                        ttsSpeakingLockout = false
                    }
                }
                // Open Bluetooth SCO ONLY after wake word or Vio mic button tap (never during Stage 1 wake loop)
                val scoSession = carScoManager.acquireForCommand(
                    preference = AssistantSettingsStore.carMicSource.value,
                    carConnected = isCarMode,
                    onPausedForSco = {
                        if (bridge.isPlaying()) {
                            bridge.pause()
                            pausedForScoTurn = true
                            restorePlaybackNeeded = true
                        }
                    },
                )
                if (scoSession.scoActive && !userAlreadySpeakingCmd) {
                    ttsEngine.stop()
                    ttsSpeakingLockout = false
                }
                val noSpeechMs = 7_500L
                val bundle = try {
                    captureAndTranscribeWithAudio(
                        engine = engine,
                        groqKey = groqKey,
                        wakeWord = wakeWord,
                        expectSongTitle = pendingPlayPrefix != null,
                        noSpeechTimeoutMs = noSpeechMs,
                        handoff = activeHandoff,
                        preferredInputDevice = scoSession.inputDevice,
                    )
                } finally {
                    // Close SCO right after command capture so A2DP car stereo quality returns before reply/playback
                    if (scoSession.scoActive) {
                        carScoManager.releaseAfterCommand()
                    }
                }
                val transcriptResult = bundle.stt
                ringerDuring = readRingerModeLabel()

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
                        if (transcriptResult.message == "OFFLINE_MODEL_MISSING") {
                            handoffToDismiss = true
                            val msg = "No offline speech model downloaded"
                            _state.update {
                                it.copy(
                                    overlayVisible = true,
                                    phase = AssistantPhase.ERROR,
                                    statusText = msg,
                                    errorDetail = "Tap Download Offline Model below to use Offline only",
                                    needsOfflineModelDownload = true,
                                    audioLevel = 0f,
                                )
                            }
                            if (AssistantSettingsStore.speakResponses.value && canOperateInCurrentState()) {
                                launch { speakGuarded("No offline speech model downloaded. Tap download to get it.", VioL10n.currentLang()) }
                            }
                            audioGuard.releaseDuck()
                            dismissJob?.cancel()
                            dismissJob = scope.launch {
                                delay(14_000L)
                                cancelActiveCapture()
                            }
                            return@launch
                        }
                        val isNoMatchAfterSpeech = transcriptResult.message == "NO_MATCH_AFTER_SPEECH"
                        val isSilentMiss = transcriptResult.message.equals("SILENT", ignoreCase = true)
                        val isConfigErr = transcriptResult.message.contains("Download", ignoreCase = true) ||
                            transcriptResult.message.contains("API key", ignoreCase = true)
                        if (isConfigErr) {
                            finishWithFeedback(
                                message = transcriptResult.message,
                                speak = AssistantSettingsStore.speakResponses.value,
                                isError = true,
                                intentLabel = "ConfigError",
                                pauseRequested = false,
                                wasPlayingBeforeTurn = wasPlayingBeforeTurn,
                                pausedForTurn = pausedForScoTurn,
                            )
                            return@launch
                        }
                        if (isSilentMiss || (!isNoMatchAfterSpeech && silentMissCount >= 1) || silentMissCount >= 2) {
                            cancelActiveCapture()
                            return@launch
                        }
                        silentMissCount++
                        val didntCatch = VioL10n.t(VioL10n.currentLang(), "didnt_catch")
                        val listeningStr = VioL10n.t(VioL10n.currentLang(), "listening")
                        _state.update {
                            it.copy(
                                phase = AssistantPhase.LISTENING,
                                statusText = if (isNoMatchAfterSpeech) "$didntCatch · $listeningStr" else listeningStr,
                                audioLevel = 0f,
                            )
                        }
                        if (silentMissCount >= 2 && isNoMatchAfterSpeech && AssistantSettingsStore.speakResponses.value) {
                            speakGuarded(text = didntCatch, languageHint = VioL10n.currentLang())
                        } else {
                            delay(120)
                        }
                        nextPrompt = listeningStr
                        isFollowUpTurn = true
                    }
                    is SttResult.Success -> {
                        var raw = filterSilenceHallucination(transcriptResult.text)
                        if (raw.isBlank()) {
                            cancelActiveCapture()
                            return@launch
                        }
                        silentMissCount = 0

                        // Accept spoken "first" / "second" (or song title) when awaiting disambiguation
                        if (pendingChoiceStarters.isNotEmpty()) {
                            val entries = pendingChoiceStarters.entries.toList()
                            val spokenIdx = IntentResolver.parseSpokenChoiceIndex(raw, wakeWord, entries.size)
                                ?: entries.indices.maxByOrNull { idx ->
                                    FuzzySongMatcher.similarity(raw, entries[idx].key.title, entries[idx].key.artist)
                                }?.takeIf { idx ->
                                    FuzzySongMatcher.similarity(raw, entries[idx].key.title, entries[idx].key.artist) >= 0.68f
                                }
                            if (spokenIdx != null && spokenIdx in entries.indices) {
                                val chosenEntry = entries[spokenIdx]
                                val choice = chosenEntry.key
                                val starter = chosenEntry.value
                                val origQ = pendingChoiceRawQuery
                                pendingChoiceStarters = emptyMap()
                                pendingChoiceRawQuery = ""
                                if (origQ.isNotBlank()) {
                                    AssistantSettingsStore.recordLearnedSongCorrection(origQ, "${choice.title} by ${choice.artist}")
                                }
                                val label = IntentResolver.formatSongWithArtist(choice.title, choice.artist)
                                val msg = IntentResolver.localizePlayAnnouncement(label, VioL10n.currentLang())
                                restorePlaybackNeeded = false
                                handoffToDismiss = true
                                finishWithFeedback(
                                    message = msg,
                                    speak = AssistantSettingsStore.speakResponses.value,
                                    isError = false,
                                    languageHint = if (VioL10n.currentLang() == "en") "en-in" else null,
                                    afterSpeak = starter,
                                    intentLabel = "SpokenChoice(${spokenIdx + 1})",
                                    pauseRequested = false,
                                    wasPlayingBeforeTurn = wasPlayingBeforeTurn,
                                    pausedForTurn = pausedForScoTurn,
                                )
                                return@launch
                            }
                            // Driver spoke a completely different command — clear choices and process normally
                            pendingChoiceStarters = emptyMap()
                            pendingChoiceRawQuery = ""
                        }

                        val activePlayPrefix = pendingPlayPrefix
                        pendingPlayPrefix = null
                        val alts = if (!activePlayPrefix.isNullOrBlank()) {
                            if (!IntentResolver.startsWithPlayLead(raw) && !IntentResolver.isBarePlayLeadCommand(raw, wakeWord)) {
                                raw = "$activePlayPrefix $raw"
                            }
                            bundle.alternatives.map { alt ->
                                if (!IntentResolver.startsWithPlayLead(alt)) "$activePlayPrefix $alt" else alt
                            }.ifEmpty { listOf(raw) }
                        } else {
                            bundle.alternatives.ifEmpty { listOf(raw) }
                        }

                        // If user only said "Hey Luna", keep listening for command
                        if (fromWakeWord && !isFollowUpTurn && raw.split(" ").size <= 2 && WakeWordMatcher.matchesWakePhrase(raw, wakeWord)) {
                            _state.update { it.copy(transcript = "\"$raw\"", statusText = nextPrompt) }
                            isFollowUpTurn = true
                            continue
                        }

                        // Bare `"play"`: if a paused song is loaded, resume it; otherwise ask `"Which song?"` and wait
                        if (IntentResolver.isBarePlayLeadCommand(raw, wakeWord)) {
                            val hasPausedTrack = !wasPlayingBeforeTurn && !bridge.currentTrackSummary().isNullOrBlank()
                            if (hasPausedTrack) {
                                val resumeOutcome = processTranscript("resume", wakeWord, groqKey, listOf("resume"), bundle.capturedPcm)
                                restorePlaybackNeeded = false
                                handoffToDismiss = true
                                finishWithFeedback(
                                    message = resumeOutcome.message,
                                    speak = AssistantSettingsStore.speakResponses.value,
                                    isError = resumeOutcome.isError,
                                    languageHint = resumeOutcome.spokenLangHint,
                                    afterSpeak = resumeOutcome.afterSpeakAction,
                                    intentLabel = "Resume",
                                    pauseRequested = false,
                                    wasPlayingBeforeTurn = true,
                                    pausedForTurn = false,
                                )
                                return@launch
                            }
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
                                speakGuarded(text = askSongPrompt)
                            }
                            nextPrompt = askSongPrompt
                            isFollowUpTurn = true
                            continue
                        }

                        if (isDismissCommand(raw, allowBareStop = isFollowUpTurn)) {
                            finishWithFeedback(
                                message = VioL10n.f(VioL10n.currentLang(), "closing_vio", wakeWord.displayName),
                                speak = false,
                                isError = false,
                                intentLabel = "Dismiss",
                                pauseRequested = false,
                                wasPlayingBeforeTurn = wasPlayingBeforeTurn,
                                pausedForTurn = pausedForScoTurn,
                            )
                            return@launch
                        }

                        val outcome = processTranscript(raw, wakeWord, groqKey, alts, bundle.capturedPcm)
                        if (!canOperateInCurrentState() || !_state.value.overlayVisible) {
                            if (pausedForScoTurn && wasPlayingBeforeTurn) bridge.resume()
                            restorePlaybackNeeded = false
                            audioGuard.releaseDuck()
                            return@launch
                        }

                        if (outcome.choiceStarters.isNotEmpty()) {
                            val top2 = outcome.choiceStarters.entries.take(2)
                            val limitedMap = LinkedHashMap<AssistantSongChoice, suspend () -> Unit>()
                            top2.forEach { (k, v) -> limitedMap[k] = v }
                            pendingChoiceStarters = limitedMap
                            pendingChoiceRawQuery = outcome.rawSearchQuery.ifBlank { raw }
                            val c0 = top2[0].key
                            val c1 = top2.getOrNull(1)?.key
                            val spokenChoices = if (c1 != null) {
                                "Did you mean first, ${IntentResolver.formatSongWithArtist(c0.title, c0.artist)}, or second, ${IntentResolver.formatSongWithArtist(c1.title, c1.artist)}?"
                            } else {
                                "Did you mean ${IntentResolver.formatSongWithArtist(c0.title, c0.artist)}?"
                            }
                            if (isCarMode) {
                                // Driving safety: never require tapping the phone screen — speak at most 2 choices and listen for "first" / "second"
                                _state.update {
                                    it.copy(
                                        phase = AssistantPhase.LISTENING,
                                        statusText = "Say \"first\" or \"second\"",
                                        songChoices = emptyList(),
                                        audioLevel = 0f,
                                    )
                                }
                                if (AssistantSettingsStore.speakResponses.value) {
                                    speakGuarded(spokenChoices, VioL10n.currentLang())
                                }
                                nextPrompt = "Say \"first\" or \"second\""
                                isFollowUpTurn = true
                                continue
                            } else {
                                handoffToDismiss = true
                                _state.update {
                                    it.copy(
                                        phase = AssistantPhase.ERROR,
                                        statusText = "Which one?",
                                        songChoices = top2.map { e -> e.key },
                                        audioLevel = 0f,
                                    )
                                }
                                if (AssistantSettingsStore.speakResponses.value) {
                                    launch { speakGuarded(spokenChoices, VioL10n.currentLang()) }
                                }
                                audioGuard.releaseDuck()
                                dismissJob?.cancel()
                                dismissJob = scope.launch {
                                    delay(12_000L)
                                    cancelActiveCapture()
                                }
                                return@launch
                            }
                        }

                        if (outcome.intent == AssistantIntent.Unknown) {
                            AssistantSettingsStore.logPhase0(
                                "action_done",
                                "intent=Unknown rejected=true raw='$raw'",
                            )
                            AssistantSettingsStore.log("COMMAND_RESULT intent=Unknown err=true raw='$raw'")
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
                                speakWithBargeIn(text = VioL10n.t(uiL, "didnt_understand_tts"), languageHint = uiL)
                            } else {
                                delay(750)
                            }
                            nextPrompt = VioL10n.t(uiL, "try_again_listen")
                            isFollowUpTurn = true
                            continue
                        }

                        val intent = outcome.intent
                        val feedbackMsg = outcome.message
                        val isError = outcome.isError
                        if (!isError) VioAudioFeedback.playSuccessChime()
                        val isSimpleAction = !isError && isSimpleConfirmationIntent(intent)
                        val shouldSpeak = AssistantSettingsStore.speakResponses.value && (!isSimpleAction || isError)
                        val isPauseCmd = intent == AssistantIntent.Pause
                        if (isPauseCmd) restorePlaybackNeeded = false

                        val isConversationalTurn = intent is AssistantIntent.SpeakReply ||
                            intent is AssistantIntent.CurrentTime ||
                            intent is AssistantIntent.CurrentDate ||
                            intent is AssistantIntent.WeatherQuery ||
                            intent is AssistantIntent.WhatIsPlaying

                        val shouldContinue = AssistantSettingsStore.continuousConversation.value &&
                            !isError &&
                            isConversationalTurn

                        if (shouldContinue) {
                            AssistantSettingsStore.log("COMMAND_RESULT intent=${intent::class.simpleName} err=false msg='$feedbackMsg'")
                            _state.update {
                                it.copy(
                                    phase = AssistantPhase.CONFIRMED,
                                    statusText = feedbackMsg,
                                    errorDetail = null,
                                    audioLevel = 0f,
                                )
                            }
                            if (shouldSpeak && canOperateInCurrentState()) {
                                val interrupted = speakWithBargeIn(text = feedbackMsg, languageHint = outcome.spokenLangHint)
                                outcome.afterSpeakAction?.invoke()
                                if (interrupted) {
                                    VioAudioFeedback.vibrateWake(context)
                                    nextPrompt = VioL10n.t(VioL10n.currentLang(), "listening")
                                    isFollowUpTurn = true
                                    continue
                                }
                            } else {
                                outcome.afterSpeakAction?.invoke()
                            }
                            delay(200)
                            nextPrompt = VioL10n.t(VioL10n.currentLang(), "followup_listen")
                            isFollowUpTurn = true
                            continue
                        } else {
                            handoffToDismiss = true
                            restorePlaybackNeeded = false
                            finishWithFeedback(
                                message = feedbackMsg,
                                speak = shouldSpeak,
                                isError = isError,
                                languageHint = outcome.spokenLangHint,
                                afterSpeak = outcome.afterSpeakAction,
                                intentLabel = intent::class.simpleName ?: "Command",
                                pauseRequested = isPauseCmd,
                                wasPlayingBeforeTurn = wasPlayingBeforeTurn,
                                pausedForTurn = pausedForScoTurn,
                            )
                            return@launch
                        }
                    }
                }
            }
            } finally {
                stage2TransitionPending = false
                pendingWakeHandoff?.close()
                pendingWakeHandoff = null
                ttsSpeakingLockout = false
                runCatching { carScoManager.releaseAfterCommand() }
                if (restorePlaybackNeeded && wasPlayingBeforeTurn && !bridge.isPlaying()) {
                    runCatching { bridge.resume() }
                }
                audioGuard.releaseDuck()
                val ringerAfter = readRingerModeLabel()
                AssistantSettingsStore.log(
                    "RINGER_CHECK before=$ringerBefore during=$ringerDuring after=$ringerAfter preserved=${ringerBefore == ringerDuring && ringerBefore == ringerAfter}",
                )
                if (!handoffToDismiss) {
                    _state.update {
                        it.copy(
                            overlayVisible = false,
                            audioLevel = 0f,
                            phase = if (!it.betaEnabled) AssistantPhase.DISABLED
                            else if (it.handsFreeEnabled && (it.foregroundAllowed || it.keepListeningMinimized || AssistantSettingsStore.carConnected.value)) AssistantPhase.ARMED_HANDS_FREE
                            else AssistantPhase.IDLE,
                        )
                    }
                    evaluateStage1Loop()
                }
            }
        }
    }

    private suspend fun speakGuarded(text: String, languageHint: String? = null) {
        AssistantSettingsStore.logPhase0(
            "tts_start",
            "preset=${AssistantSettingsStore.voicePreset.value.name} lang=${languageHint ?: "auto"} chars=${text.length}",
        )
        ttsSpeakingLockout = true
        try {
            ttsEngine.speak(
                text = text,
                gender = AssistantSettingsStore.voiceGender.value,
                preset = AssistantSettingsStore.voicePreset.value,
                byokKey = AssistantSettingsStore.ttsKey.value,
                languageHint = languageHint,
            )
        } finally {
            ttsSpeakingLockout = false
        }
    }

    private suspend fun speakWithBargeIn(
        text: String,
        languageHint: String? = null,
    ): Boolean {
        if (!AssistantSettingsStore.bargeInEnabled.value || !hasMicPermission) {
            speakGuarded(text, languageHint)
            return false
        }
        var interrupted = false
        coroutineScope {
            val ttsJob = launch { speakGuarded(text, languageHint) }
            val bargeJob = launch {
                if (wakeDetector.waitForBargeInSpeech(
                        canRun = { ttsJob.isActive && canOperateInCurrentState() && _state.value.overlayVisible },
                        isMusicPlaying = { bridge.isSpeakerAudioActive() },
                    )
                ) {
                    interrupted = true
                    ttsEngine.stop()
                    ttsSpeakingLockout = false
                    ttsJob.cancel()
                }
            }
            ttsJob.join()
            bargeJob.cancel()
        }
        return interrupted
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

    private suspend fun captureAndTranscribeWithAudio(
        engine: AssistantSpeechEngine,
        groqKey: String,
        wakeWord: WakeWord,
        expectSongTitle: Boolean = false,
        noSpeechTimeoutMs: Long = 7_500L,
        handoff: WakeAudioHandoff? = null,
        preferredInputDevice: AudioDeviceInfo? = null,
    ): CaptureBundle {
        val lang = AssistantSettingsStore.speechLanguage.value
        val appUiLang = VioL10n.currentLang()
        val effectiveSpeechTag = if (lang == AssistantLanguage.AUTO) "auto" else lang.speechRecognizerTag
        val effectiveWhisperCode = if (lang == AssistantLanguage.AUTO && appUiLang != "en") appUiLang else lang.whisperCode
        val effectiveLangLabel = if (lang == AssistantLanguage.AUTO && appUiLang != "en") appUiLang else lang.label

        val openAiKey = AssistantSettingsStore.openAiKey.value.trim()
        val geminiKey = AssistantSettingsStore.geminiKey.value.trim()
        val hasAnyKey = groqKey.isNotBlank() || openAiKey.isNotBlank() || geminiKey.isNotBlank()
        val whisperReady = VoiceModelDownloader.isAnyWhisperInstalled(context)
        val hasNet = wakeDetector.isInternetAvailable()

        suspend fun runCloudPreferred(wav: ByteArray): SttResult? {
            val order = listOf("groq", "openai", "gemini")
            var last: SttResult? = null
            for (provider in order) {
                val res = when (provider) {
                    "groq" -> if (groqKey.isNotBlank()) GroqSttClient.transcribeWav(wav, groqKey, wakeWord.displayName, effectiveWhisperCode) else null
                    "openai" -> if (openAiKey.isNotBlank()) OpenAiSttClient.transcribeWav(wav, openAiKey, wakeWord.displayName, effectiveWhisperCode) else null
                    "gemini" -> if (geminiKey.isNotBlank()) GeminiSttClient.transcribeWav(wav, geminiKey, effectiveLangLabel) else null
                    else -> null
                } ?: continue
                if (res is SttResult.Success && res.text.isNotBlank()) return res
                last = res
            }
            return last
        }

        // 1) OFFLINE ONLY: never sends audio or text to any server; never falls back to DefaultSpeech
        if (engine == AssistantSpeechEngine.OFFLINE_ONLY) {
            if (!whisperReady || !WhisperNativeBridge.ensureLoaded(context)) {
                handoff?.close()
                AssistantSettingsStore.logPhase0(
                    "transcript_reject",
                    "engine=OFFLINE_ONLY reason=offline_model_missing ${VoiceModelDownloader.describeModelsForLog(context)}",
                )
                return CaptureBundle(SttResult.Error("OFFLINE_MODEL_MISSING"))
            }
            val captured = wakeDetector.captureCommandSpeech(
                canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                silenceTailMs = 1_500L,
                noSpeechTimeoutMs = noSpeechTimeoutMs.coerceAtLeast(7_500L),
                handoff = handoff,
                preferredInputDevice = preferredInputDevice,
                onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
            ) ?: return CaptureBundle(SttResult.Error("SILENT"))
            _state.update { it.copy(phase = AssistantPhase.TRANSCRIBING, statusText = VioL10n.t(VioL10n.currentLang(), "on_it")) }
            val wTxt = WhisperNativeBridge.transcribePcm(context, captured.pcm, effectiveWhisperCode, wakeWord)
                ?.trim().orEmpty()
            if (wTxt.isNotBlank()) {
                AssistantSettingsStore.logPhase0("transcript", "engine=OFFLINE_ONLY alts=['$wTxt']")
                return CaptureBundle(SttResult.Success(wTxt, null), listOf(wTxt), captured.pcm)
            }
            AssistantSettingsStore.logPhase0("transcript_reject", "engine=OFFLINE_ONLY reason=NO_MATCH_AFTER_SPEECH")
            return CaptureBundle(SttResult.Error("NO_MATCH_AFTER_SPEECH"), capturedPcm = captured.pcm)
        }

        // 2) USE MY API KEY (preferring Groq) OR AUTOMATIC when API key + internet are ready
        if (engine == AssistantSpeechEngine.USE_API_KEY || (engine == AssistantSpeechEngine.AUTOMATIC && hasAnyKey && hasNet)) {
            if (engine == AssistantSpeechEngine.USE_API_KEY && !hasAnyKey) {
                handoff?.close()
                AssistantSettingsStore.logPhase0("transcript_reject", "engine=USE_API_KEY reason=no_api_key")
                return CaptureBundle(SttResult.Error("Please add an API key in Settings -> Vio (Beta)"))
            }
            val captured = wakeDetector.captureCommandSpeech(
                canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                silenceTailMs = 1_500L,
                noSpeechTimeoutMs = noSpeechTimeoutMs.coerceAtLeast(7_500L),
                handoff = handoff,
                preferredInputDevice = preferredInputDevice,
                onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
            ) ?: return CaptureBundle(SttResult.Error("SILENT"))
            _state.update { it.copy(phase = AssistantPhase.TRANSCRIBING, statusText = VioL10n.t(VioL10n.currentLang(), "on_it")) }
            val cloud = runCloudPreferred(captured.wav)
            if (cloud is SttResult.Success && cloud.text.isNotBlank()) {
                AssistantSettingsStore.logPhase0("transcript", "engine=API_KEY(${engine.name}) alts=['${cloud.text}']")
                return CaptureBundle(cloud, listOf(cloud.text), captured.pcm)
            }
            AssistantSettingsStore.logPhase0("transcript_reject", "engine=${engine.name} cloud=$cloud")
            if (engine == AssistantSpeechEngine.AUTOMATIC && whisperReady && WhisperNativeBridge.ensureLoaded(context)) {
                val wTxt = WhisperNativeBridge.transcribePcm(context, captured.pcm, effectiveWhisperCode, wakeWord)
                    ?.trim().orEmpty()
                if (wTxt.isNotBlank()) {
                    AssistantSettingsStore.logPhase0("transcript", "engine=AUTO_FALLBACK_WHISPER alts=['$wTxt']")
                    return CaptureBundle(SttResult.Success(wTxt, null), listOf(wTxt), captured.pcm)
                }
            }
            return CaptureBundle(cloud ?: SttResult.Error("Didn't catch that"), capturedPcm = captured.pcm)
        }

        // 3) AUTOMATIC without API key:
        //    Online -> Default recognizer (EXTRA_AUDIO_SOURCE, beep-free); fallback internally to On-Device or downloaded Whisper.
        //    No internet -> Internal fallback to On-Device recognizer or downloaded Whisper directly.
        if (hasNet) {
            val outcome = wakeDetector.captureViaSystemSpeechRecognizer(
                canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                languageTag = effectiveSpeechTag,
                noSpeechTimeoutMs = noSpeechTimeoutMs,
                useOnDeviceRecognizer = false,
                biasingStrings = bridge.getBiasingStrings(75),
                handoff = handoff,
                preferredInputDevice = preferredInputDevice,
                isTtsSpeaking = { ttsSpeakingLockout },
                onBargeInStopAck = {
                    ttsEngine.stop()
                    ttsSpeakingLockout = false
                },
                onPartial = { p -> _state.update { it.copy(transcript = "\"$p\"") } },
                onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
            )
            val txt = outcome.text?.trim().orEmpty()
            if (txt.isNotBlank()) {
                return CaptureBundle(
                    stt = SttResult.Success(txt, null),
                    alternatives = outcome.alternatives,
                    capturedPcm = outcome.capturedPcm,
                )
            }
            if (outcome.speechDetectedByVad && outcome.capturedPcm != null &&
                whisperReady && WhisperNativeBridge.ensureLoaded(context)
            ) {
                val wTxt = WhisperNativeBridge.transcribePcm(context, outcome.capturedPcm, "auto", wakeWord)
                    ?.trim().orEmpty()
                if (wTxt.isNotBlank()) {
                    AssistantSettingsStore.logPhase0("transcript", "engine=WHISPER_RECOVERY_AUTO text='$wTxt'")
                    return CaptureBundle(SttResult.Success(wTxt, null), listOf(wTxt), outcome.capturedPcm)
                }
            }
            if (outcome.error?.startsWith("NETWORK_UNAVAILABLE") == true) {
                // Silent internal retry via On-Device recognizer if network dropped mid-turn
                val offOutcome = wakeDetector.captureViaSystemSpeechRecognizer(
                    canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                    languageTag = effectiveSpeechTag,
                    noSpeechTimeoutMs = 5_500L,
                    useOnDeviceRecognizer = true,
                    biasingStrings = bridge.getBiasingStrings(75),
                    handoff = null,
                    onPartial = { p -> _state.update { it.copy(transcript = "\"$p\"") } },
                    onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
                )
                val offTxt = offOutcome.text?.trim().orEmpty()
                if (offTxt.isNotBlank()) {
                    return CaptureBundle(SttResult.Success(offTxt, null), offOutcome.alternatives, offOutcome.capturedPcm)
                }
            }
            val errMsg = outcome.error.orEmpty().ifBlank { "Didn't catch that" }
            return CaptureBundle(SttResult.Error(errMsg), capturedPcm = outcome.capturedPcm)
        } else {
            // No internet: try downloaded Whisper or Android On-Device recognizer internally (never a menu item)
            if (whisperReady && WhisperNativeBridge.ensureLoaded(context)) {
                val captured = wakeDetector.captureCommandSpeech(
                    canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                    silenceTailMs = 1_500L,
                    noSpeechTimeoutMs = noSpeechTimeoutMs.coerceAtLeast(7_500L),
                    handoff = handoff,
                    preferredInputDevice = preferredInputDevice,
                    onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
                ) ?: return CaptureBundle(SttResult.Error("SILENT"))
                val wTxt = WhisperNativeBridge.transcribePcm(context, captured.pcm, effectiveWhisperCode, wakeWord)
                    ?.trim().orEmpty()
                if (wTxt.isNotBlank()) {
                    AssistantSettingsStore.logPhase0("transcript", "engine=AUTO_OFFLINE_WHISPER alts=['$wTxt']")
                    return CaptureBundle(SttResult.Success(wTxt, null), listOf(wTxt), captured.pcm)
                }
                return CaptureBundle(SttResult.Error("NO_MATCH_AFTER_SPEECH"), capturedPcm = captured.pcm)
            }
            val offOutcome = wakeDetector.captureViaSystemSpeechRecognizer(
                canRun = { canOperateInCurrentState() && _state.value.overlayVisible },
                languageTag = effectiveSpeechTag,
                noSpeechTimeoutMs = noSpeechTimeoutMs,
                useOnDeviceRecognizer = true,
                biasingStrings = bridge.getBiasingStrings(75),
                handoff = handoff,
                preferredInputDevice = preferredInputDevice,
                isTtsSpeaking = { ttsSpeakingLockout },
                onBargeInStopAck = {
                    ttsEngine.stop()
                    ttsSpeakingLockout = false
                },
                onPartial = { p -> _state.update { it.copy(transcript = "\"$p\"") } },
                onLevel = { lvl -> _state.update { it.copy(audioLevel = lvl) } },
            )
            val offTxt = offOutcome.text?.trim().orEmpty()
            return if (offTxt.isNotBlank()) {
                CaptureBundle(SttResult.Success(offTxt, null), offOutcome.alternatives, offOutcome.capturedPcm)
            } else {
                CaptureBundle(SttResult.Error(offOutcome.error.orEmpty().ifBlank { "Offline recognition unavailable" }), capturedPcm = offOutcome.capturedPcm)
            }
        }
    }

    private data class ExecutionOutcome(
        val intent: AssistantIntent,
        val message: String,
        val isError: Boolean,
        val afterSpeakAction: (suspend () -> Unit)? = null,
        val spokenLangHint: String? = null,
        val choiceStarters: Map<AssistantSongChoice, suspend () -> Unit> = emptyMap(),
        val rawSearchQuery: String = "",
    )

    private suspend fun processTranscript(
        raw: String,
        wakeWord: WakeWord,
        groqKey: String,
        alternatives: List<String> = listOf(raw),
        capturedPcm: ShortArray? = null,
    ): ExecutionOutcome {
        _state.update {
            it.copy(
                transcript = "\"$raw\"",
                phase = AssistantPhase.THINKING,
                statusText = VioL10n.t(VioL10n.currentLang(), "thinking"),
            )
        }
        val parseStartMs = System.currentTimeMillis()
        val offlineOnlyMode = AssistantSettingsStore.speechEngine.value == AssistantSpeechEngine.OFFLINE_ONLY
        var effectiveRaw = raw
        var resolved = if (offlineOnlyMode) {
            ResolvedAssistantResult(IntentResolver.parseLocal(raw, wakeWord))
        } else {
            IntentResolver.resolveWithFallback(
                transcript = raw,
                wakeWord = wakeWord,
                groqKey = groqKey,
                geminiKey = AssistantSettingsStore.geminiKey.value,
                allowLlmFallback = AssistantSettingsStore.llmFallbackEnabled.value,
                conversationHistory = sessionHistory.toList(),
                nowPlaying = bridge.currentTrackSummary(),
                userName = bridge.listenerName(),
            )
        }
        if (resolved.intent == AssistantIntent.Unknown) {
            for (alt in alternatives) {
                if (alt == raw) continue
                val altParsed = IntentResolver.parseLocal(alt, wakeWord)
                if (altParsed != AssistantIntent.Unknown) {
                    resolved = ResolvedAssistantResult(altParsed)
                    effectiveRaw = alt
                    break
                }
            }
        }
        var whisperAutoTranscript: String? = null
        if (resolved.intent == AssistantIntent.Unknown && capturedPcm != null &&
            VoiceModelDownloader.isAnyWhisperInstalled(context) && WhisperNativeBridge.ensureLoaded(context)
        ) {
            val wAuto = WhisperNativeBridge.transcribePcm(context, capturedPcm, "auto", wakeWord)?.trim().orEmpty()
            if (wAuto.isNotBlank() && wAuto != raw) {
                whisperAutoTranscript = wAuto
                AssistantSettingsStore.logPhase0("transcript", "engine=WHISPER_2ND_PASS_AUTO text='$wAuto'")
                val wParsed = IntentResolver.parseLocal(wAuto, wakeWord)
                if (wParsed != AssistantIntent.Unknown) {
                    resolved = ResolvedAssistantResult(wParsed)
                    effectiveRaw = wAuto
                    _state.update { it.copy(transcript = "\"$wAuto\"") }
                }
            }
        }

        val parseDtMs = System.currentTimeMillis() - parseStartMs
        AssistantSettingsStore.logPhase0(
            "intent",
            "type=${resolved.intent::class.simpleName} src=${if (resolved.customReply != null) "LLM_OR_CUSTOM" else "LOCAL"} parseMs=$parseDtMs raw='$effectiveRaw'",
        )
        val execStartMs = System.currentTimeMillis()
        var outcome = executeIntent(resolved.intent, resolved.customReply, effectiveRaw, alternatives)

        // Misheard "play" ("please" / "plasi" / "see") recovery ONLY when the rest matches a real song AND artist
        if (resolved.intent == AssistantIntent.Unknown) {
            val knownArtists = bridge.knownLibraryArtists()
            val misheardCands = (listOf(effectiveRaw) + alternatives).distinct().flatMap { candRaw ->
                IntentResolver.extractMisheardPlayCandidates(candRaw, wakeWord, knownArtists)
            }.distinct()
            if (misheardCands.isNotEmpty()) {
                val strictRes = bridge.resolvePlayAlternatives(
                    queries = misheardCands,
                    kind = "song",
                    strictTitleAndArtist = true,
                )
                if (strictRes is PlayResolution.Match) {
                    val announceLang = VioL10n.currentLang()
                    val songLang = IntentResolver.detectLanguageFamily(
                        utterance = effectiveRaw,
                        titleOrQuery = "${misheardCands.first()} ${strictRes.label}",
                        settingLang = AssistantSettingsStore.speechLanguage.value,
                    )
                    val msg = IntentResolver.localizePlayAnnouncement(strictRes.label, announceLang)
                    resolved = ResolvedAssistantResult(AssistantIntent.PlayQuery(misheardCands.first(), "song"))
                    outcome = ExecutionOutcome(
                        intent = resolved.intent,
                        message = msg,
                        isError = false,
                        afterSpeakAction = strictRes.startPlayback,
                        spokenLangHint = if (announceLang == "en") "en-in" else songLang,
                    )
                }
            }
        }

        if (outcome.choiceStarters.isNotEmpty() && whisperAutoTranscript == null) {
            val pcmLen = capturedPcm?.size ?: -1
            val anyInstalled = VoiceModelDownloader.isAnyWhisperInstalled(context)
            val loaded = if (capturedPcm != null && anyInstalled) WhisperNativeBridge.ensureLoaded(context) else false
            AssistantSettingsStore.log("WHISPER_RETRY_CHECK pcmSamples=$pcmLen whisperInstalled=$anyInstalled loaded=$loaded")
            if (capturedPcm != null && loaded) {
                val wAuto = WhisperNativeBridge.transcribePcm(context, capturedPcm, "auto", wakeWord)?.trim().orEmpty()
                if (wAuto.isNotBlank() && wAuto != effectiveRaw) {
                    AssistantSettingsStore.logPhase0("transcript", "engine=WHISPER_WEAK_MATCH_RETRY text='$wAuto'")
                    val wParsed = IntentResolver.parseLocal(wAuto, wakeWord)
                    if (wParsed is AssistantIntent.PlayQuery) {
                        val secondOutcome = executeIntent(wParsed, null, wAuto, listOf(wAuto) + alternatives)
                        if (secondOutcome.choiceStarters.isEmpty() && !secondOutcome.isError) {
                            outcome = secondOutcome
                            _state.update { it.copy(transcript = "\"$wAuto\"") }
                        } else if (secondOutcome.choiceStarters.isNotEmpty()) {
                            val oldBest = outcome.choiceStarters.keys.maxOfOrNull { it.score } ?: 0f
                            val newBest = secondOutcome.choiceStarters.keys.maxOfOrNull { it.score } ?: 0f
                            if (newBest > oldBest) {
                                outcome = secondOutcome
                                _state.update { it.copy(transcript = "\"$wAuto\"") }
                            }
                        }
                    }
                }
            }
        }

        val execDtMs = System.currentTimeMillis() - execStartMs
        if (outcome.afterSpeakAction == null && outcome.intent != AssistantIntent.Unknown && outcome.choiceStarters.isEmpty()) {
            AssistantSettingsStore.logPhase0(
                "action_done",
                "intent=${outcome.intent::class.simpleName} err=${outcome.isError} dtMs=$execDtMs msg='${outcome.message}'",
            )
        }
        if (resolved.intent != AssistantIntent.Unknown && outcome.message.isNotBlank() && outcome.choiceStarters.isEmpty()) {
            sessionHistory.addLast(effectiveRaw to outcome.message)
            while (sessionHistory.size > 4) sessionHistory.removeFirst()
        }
        return outcome
    }

    private suspend fun executeIntent(
        intent: AssistantIntent,
        customReply: String? = null,
        rawUtterance: String = "",
        rawAlternatives: List<String> = emptyList(),
    ): ExecutionOutcome {
        val message: String
        var isError = false
        var afterSpeak: (suspend () -> Unit)? = null
        var choiceStarters: Map<AssistantSongChoice, suspend () -> Unit> = emptyMap()
        var rawSearchQuery = ""
        var spokenLangHint: String? = IntentResolver.detectLanguageFamily(
            utterance = rawUtterance,
            titleOrQuery = customReply.orEmpty(),
            settingLang = AssistantSettingsStore.speechLanguage.value,
        )
        when (intent) {
            is AssistantIntent.PlayQuery -> {
                _state.update { it.copy(statusText = "Finding \"${intent.query}\"...") }
                rawSearchQuery = intent.query
                val altPlayQueries = buildList {
                    add(intent.query)
                    rawAlternatives.forEach { alt ->
                        val p = IntentResolver.parseLocal(alt, _state.value.wakeWord)
                        if (p is AssistantIntent.PlayQuery && p.query.isNotBlank()) add(p.query)
                    }
                }.distinct()
                when (val resolution = bridge.resolvePlayAlternatives(altPlayQueries, intent.kind)) {
                    is PlayResolution.Match -> {
                        val label = resolution.label
                        val announceLang = VioL10n.currentLang()
                        val songLang = IntentResolver.detectLanguageFamily(
                            utterance = rawUtterance,
                            titleOrQuery = "${intent.query} $label",
                            settingLang = AssistantSettingsStore.speechLanguage.value,
                        )
                        spokenLangHint = if (announceLang == "en") "en-in" else songLang
                        message = when {
                            intent.kind == "artist" -> IntentResolver.localizeArtistAnnouncement(label, announceLang)
                            intent.kind == "song" || customReply.isNullOrBlank() -> IntentResolver.localizePlayAnnouncement(label, announceLang)
                            else -> customReply
                        }
                        afterSpeak = resolution.startPlayback
                    }
                    is PlayResolution.NeedsChoice -> {
                        val linked = LinkedHashMap<AssistantSongChoice, suspend () -> Unit>()
                        resolution.candidates.forEach { (ch, starter) -> linked[ch] = starter }
                        choiceStarters = linked
                        message = "Which one?"
                        isError = false
                    }
                    is PlayResolution.Failed -> {
                        message = resolution.message
                        isError = true
                    }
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
                bridge.resume()
                message = "Resumed playback"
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
            is AssistantIntent.AdjustVolumePercent -> {
                message = bridge.adjustVolumeBy(intent.deltaPercent).getOrElse { it.message ?: "Volume updated" }
            }
            AssistantIntent.UnmuteVolume -> {
                message = bridge.unmuteVolume().getOrElse { isError = true; it.message ?: "Couldn't unmute" }
            }
            is AssistantIntent.ToggleKaraoke -> {
                message = bridge.toggleKaraoke(intent.enable).getOrElse { it.message ?: "Karaoke unavailable" }
            }
            is AssistantIntent.ToggleVideoMode -> {
                val res = bridge.toggleVideoMode(intent.enable)
                message = res.getOrElse { isError = true; it.message ?: "Video mode unavailable" }
            }
            AssistantIntent.StartRadio -> {
                val res = bridge.startRadio()
                message = res.getOrElse { isError = true; it.message ?: "Radio unavailable" }
            }
            AssistantIntent.AddCurrentToQueue -> {
                val res = bridge.addCurrentToQueue()
                message = res.getOrElse { isError = true; it.message ?: "No active song" }
            }
            is AssistantIntent.AddToQueue -> {
                rawSearchQuery = intent.query
                val altQ = buildList {
                    add(intent.query)
                    rawAlternatives.forEach { alt ->
                        val p = IntentResolver.parseLocal(alt, _state.value.wakeWord)
                        if (p is AssistantIntent.AddToQueue && p.query.isNotBlank()) add(p.query)
                    }
                }.distinct()
                when (val res = bridge.addToQueueAlternatives(altQ)) {
                    is PlayResolution.Match -> {
                        message = "Added ${res.label} to queue"
                        afterSpeak = res.startPlayback
                    }
                    is PlayResolution.NeedsChoice -> {
                        val linked = LinkedHashMap<AssistantSongChoice, suspend () -> Unit>()
                        res.candidates.forEach { (ch, starter) -> linked[ch] = starter }
                        choiceStarters = linked
                        message = "Which one?"
                    }
                    is PlayResolution.Failed -> {
                        message = res.message
                        isError = true
                    }
                }
            }
            is AssistantIntent.PlayNext -> {
                rawSearchQuery = intent.query
                val altQ = buildList {
                    add(intent.query)
                    rawAlternatives.forEach { alt ->
                        val p = IntentResolver.parseLocal(alt, _state.value.wakeWord)
                        if (p is AssistantIntent.PlayNext && p.query.isNotBlank()) add(p.query)
                    }
                }.distinct()
                when (val res = bridge.playNextAlternatives(altQ)) {
                    is PlayResolution.Match -> {
                        message = "Playing ${res.label} next"
                        afterSpeak = res.startPlayback
                    }
                    is PlayResolution.NeedsChoice -> {
                        val linked = LinkedHashMap<AssistantSongChoice, suspend () -> Unit>()
                        res.candidates.forEach { (ch, starter) -> linked[ch] = starter }
                        choiceStarters = linked
                        message = "Which one?"
                    }
                    is PlayResolution.Failed -> {
                        message = res.message
                        isError = true
                    }
                }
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
            AssistantIntent.OpenLyrics -> {
                val opened = bridge.openLyrics()
                message = if (opened) "Opening the lyrics" else "Nothing is playing right now"
                isError = !opened
            }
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
        return ExecutionOutcome(intent, message, isError, afterSpeak, spokenLangHint, choiceStarters, rawSearchQuery)
    }

    private fun isSimpleConfirmationIntent(intent: AssistantIntent): Boolean = when (intent) {
        AssistantIntent.Pause,
        AssistantIntent.Resume,
        AssistantIntent.NextTrack,
        AssistantIntent.PreviousTrack,
        is AssistantIntent.SeekRelativeSeconds,
        AssistantIntent.LikeCurrent,
        is AssistantIntent.ToggleShuffle,
        is AssistantIntent.SetVolumePercent,
        is AssistantIntent.AdjustVolumePercent,
        AssistantIntent.UnmuteVolume,
        is AssistantIntent.ToggleKaraoke,
        is AssistantIntent.ToggleVideoMode,
        is AssistantIntent.SetRepeatMode,
        AssistantIntent.OpenLyrics,
        AssistantIntent.AddCurrentToQueue,
        -> true
        else -> false
    }

    @SuppressLint("MissingPermission")
    private fun resolveDeviceCoordinates(): String? {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val best: Location? = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { prov ->
            runCatching { lm.getLastKnownLocation(prov) }.getOrNull()
        }.maxByOrNull { it.time }
        return best?.let { String.format(Locale.US, "%.4f,%.4f", it.latitude, it.longitude) }
    }

    private suspend fun fetchWeatherSummary(location: String?): String = withContext(Dispatchers.IO) {
        val cleanLoc = location?.trim()?.takeIf { it.isNotEmpty() }
        val uiLang = VioL10n.currentLang()
        var targetTarget = cleanLoc?.let { URLEncoder.encode(it, "UTF-8") } ?: ""
        if (cleanLoc == null) {
            val coords = resolveDeviceCoordinates()
            if (coords != null) {
                targetTarget = coords
            } else if (!askedLocationOnce && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                askedLocationOnce = true
                withContext(Dispatchers.Main) { requestLocationPermission?.invoke() }
            }
        }
        val langParam = if (uiLang.isNotBlank() && uiLang != "en") "&lang=$uiLang" else ""
        val fmt = if (uiLang == "en") "It+is+currently+%C+and+%t,+feels+like+%f." else "%l:+%C,+%t"
        val url = "https://wttr.in/$targetTarget?format=$fmt$langParam"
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
        intentLabel: String = "Command",
        pauseRequested: Boolean = false,
        wasPlayingBeforeTurn: Boolean = false,
        pausedForTurn: Boolean = false,
    ) {
        AssistantSettingsStore.log("COMMAND_RESULT intent=$intentLabel err=$isError msg='$message'")
        _state.update {
            it.copy(
                phase = if (isError) AssistantPhase.ERROR else AssistantPhase.CONFIRMED,
                statusText = message,
                errorDetail = if (isError) message else null,
                audioLevel = 0f,
            )
        }
        val shouldSpeakNow = speak && canOperateInCurrentState()
        if (afterSpeak != null) {
            // Never delay music playback for speech; keep subtle ducking only while speaking reply if requested
            if (shouldSpeakNow) audioGuard.acquireDuck(0.16f) else audioGuard.releaseDuck()
            val actStart = System.currentTimeMillis()
            val actionJob = scope.launch {
                afterSpeak.invoke()
                AssistantSettingsStore.logPhase0(
                    "action_done",
                    "asyncStart=true err=$isError dtMs=${System.currentTimeMillis() - actStart} msg='$message'",
                )
            }
            if (shouldSpeakNow) {
                speakGuarded(message, languageHint)
            }
            actionJob.join()
            audioGuard.releaseDuck()
        } else {
            if (shouldSpeakNow) {
                audioGuard.acquireDuck(0.06f)
                speakGuarded(message, languageHint)
            }
            if (!pauseRequested && pausedForTurn && wasPlayingBeforeTurn && !bridge.isPlaying()) {
                runCatching { bridge.resume() }
            }
            audioGuard.releaseDuck()
        }
        dismissJob?.cancel()
        dismissJob = scope.launch {
            try {
                delay(if (isError) 1_700L else if (speak) 700L else 450L)
                cancelActiveCapture()
            } finally {
                if (_state.value.overlayVisible && stage2Job?.isActive != true) {
                    cancelActiveCapture()
                }
            }
        }
    }

    private fun filterSilenceHallucination(raw: String): String {
        val clean = raw.trim()
        val norm = clean.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), "").trim()
        if (norm.isBlank() || norm.length <= 2 || norm in setOf(
                "thank you", "thanks", "thanks for watching", "you", "bye", "mbc",
                "mhm", "mmhmm", "mm hmm", "uh huh", "uhhuh", "hmm", "hm", "huh", "uh", "um", "ah", "eh", "oh",
                "hey", "hey vio", "hey luna", "the", "this", "that", "one", "yeah", "yea",
                "subtitles", "subtitles by", "music", "अधिक जानकारी", "धन्यवाद",
            )
        ) {
            return ""
        }
        return clean
    }

    fun shutdown() {
        val s1 = stage1Job
        val s2 = stage2Job
        idleSleepJob?.cancel()
        previewJob?.cancel()
        stage1DelayedRestartJob?.cancel()
        s1?.cancel()
        s2?.cancel()
        dismissJob?.cancel()
        stage1Job = null
        stage2Job = null
        pendingWakeHandoff?.close()
        pendingWakeHandoff = null
        SpeculativeTrackPrefetcher.clear()
        audioGuard.releaseDuck()
        if (!AssistantSettingsStore.keepListeningMinimized.value && !AssistantSettingsStore.carConnected.value) {
            VioBackgroundService.stop(context)
        }
        val remaining = activeControllerCount.decrementAndGet().coerceAtLeast(0)
        // Always release SCO / native singletons asynchronously after active IO jobs finish unwinding
        // so Main thread never ANRs on runBlocking and native streams are never freed mid-frame.
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { s1?.join() }
            runCatching { s2?.join() }
            runCatching { carScoManager.releaseAfterCommand() }
            runCatching { ttsEngine.shutdown() }
            if (remaining <= 0) {
                SherpaKwsEngine.release()
                SileroVadEngine.release()
                WhisperNativeBridge.release()
            }
        }
    }
}
