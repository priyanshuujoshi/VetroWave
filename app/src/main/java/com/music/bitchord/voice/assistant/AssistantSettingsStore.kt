package com.music.bitchord.voice.assistant

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.auth.EncryptedPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AssistantSettingsStore {
    private const val PREF_SETTINGS = "vetrowave_vio_settings"
    private const val PREF_SECRETS = "vetrowave_vio_secrets"

    private const val KEY_BETA_ENABLED = "vio_beta_enabled"
    private const val KEY_WAKE_WORD = "vio_wake_word"
    private const val KEY_HANDS_FREE = "vio_hands_free"
    private const val KEY_MIC_MUTED = "vio_mic_muted"
    private const val KEY_KEEP_MINIMIZED = "vio_keep_minimized"
    private const val KEY_CONTINUOUS_CONVERSATION = "vio_continuous_conversation"
    private const val KEY_BUTTON_STYLE = "vio_button_style"
    private const val KEY_ANIMATION_PRESET = "vio_animation_preset"
    private const val KEY_SPEECH_ENGINE = "vio_speech_engine"
    private const val KEY_SPEECH_ENGINE_V2_MIGRATED = "vio_speech_engine_v2_default_sys"
    private const val KEY_SPEECH_ENGINE_V3_MIGRATED = "vio_speech_engine_v3_3opt"
    private const val KEY_AUTO_SLEEP_ENABLED = "vio_auto_sleep_enabled"
    private const val KEY_AUTO_SLEEP_V2_OFF = "vio_auto_sleep_v2_off"
    private const val KEY_KWS_V2_TUNED = "vio_kws_v3_bpe_tuned"
    private const val KEY_DEBUG_LOG_RESET_STAMP = "vio_log_cleared_207_p2r5"
    private const val KEY_SPEECH_LANGUAGE = "vio_speech_language"
    private const val KEY_OFFLINE_ASR_TIER = "vio_offline_asr_tier"
    private const val KEY_SPEAK_RESPONSES = "vio_speak_responses"
    private const val KEY_WAKE_ACK_ENABLED = "vio_wake_ack_enabled"
    private const val KEY_BARGE_IN_ENABLED = "vio_barge_in_enabled"
    private const val KEY_VOICE_PRESET = "vio_voice_preset"
    private const val KEY_VOICE_GENDER = "vio_voice_gender"
    private const val KEY_TTS_PROVIDER = "vio_tts_provider"
    private const val KEY_BYOK_TTS_SERVICE = "vio_byok_tts_service"
    private const val KEY_VOICE_PACE = "vio_voice_pace"
    private const val KEY_CALIBRATED_RMS = "vio_calibrated_rms"
    private const val KEY_ONBOARDING_DONE = "vio_onboarding_done"
    private const val KEY_OPENAI_VOICE = "vio_openai_voice"
    private const val KEY_GEMINI_VOICE = "vio_gemini_voice"
    private const val KEY_LLM_FALLBACK = "vio_llm_fallback"
    private const val KEY_LEARNED_ALIASES = "vio_learned_wake_aliases"
    private const val KEY_KWS_BOOST_SCORE = "vio_kws_boost_score"
    private const val KEY_KWS_THRESHOLD = "vio_kws_threshold"
    private const val KEY_LANGUAGE_SWITCH = "vio_language_switch"
    private const val KEY_DEBUG_REC_FAILED = "vio_debug_record_failed"
    private const val KEY_LEARNED_SONGS = "vio_learned_song_corrections"
    private const val KEY_CAR_MIC_SOURCE = "vio_car_mic_source"

    private const val SECRET_GROQ_KEY = "vio_groq_api_key"
    private const val SECRET_GEMINI_KEY = "vio_gemini_api_key"
    private const val SECRET_OPENAI_KEY = "vio_openai_api_key"
    private const val SECRET_TTS_KEY = "vio_tts_api_key"

    private var prefs: SharedPreferences? = null
    private var secretPrefs: SharedPreferences? = null

    private val _betaEnabled = MutableStateFlow(false)
    val betaEnabled: StateFlow<Boolean> = _betaEnabled.asStateFlow()

    private val _wakeWord = MutableStateFlow(WakeWord.VIO)
    val wakeWord: StateFlow<WakeWord> = _wakeWord.asStateFlow()

    private val _handsFreeEnabled = MutableStateFlow(false)
    val handsFreeEnabled: StateFlow<Boolean> = _handsFreeEnabled.asStateFlow()

    private val _micMuted = MutableStateFlow(false)
    val micMuted: StateFlow<Boolean> = _micMuted.asStateFlow()

    private val _keepListeningMinimized = MutableStateFlow(false)
    val keepListeningMinimized: StateFlow<Boolean> = _keepListeningMinimized.asStateFlow()

    private val _continuousConversation = MutableStateFlow(true)
    val continuousConversation: StateFlow<Boolean> = _continuousConversation.asStateFlow()

    private val _buttonStyle = MutableStateFlow(AssistantButtonStyle.EXPO_ORB)
    val buttonStyle: StateFlow<AssistantButtonStyle> = _buttonStyle.asStateFlow()

    private val _animationPreset = MutableStateFlow(AssistantAnimationPreset.EXPO_SIRI)
    val animationPreset: StateFlow<AssistantAnimationPreset> = _animationPreset.asStateFlow()

    private val _speechEngine = MutableStateFlow(AssistantSpeechEngine.AUTOMATIC)
    val speechEngine: StateFlow<AssistantSpeechEngine> = _speechEngine.asStateFlow()

    private val _autoSleepEnabled = MutableStateFlow(false)
    val autoSleepEnabled: StateFlow<Boolean> = _autoSleepEnabled.asStateFlow()

    private val _handsFreeAsleep = MutableStateFlow(false)
    val handsFreeAsleep: StateFlow<Boolean> = _handsFreeAsleep.asStateFlow()

    private val _speechLanguage = MutableStateFlow(AssistantLanguage.AUTO)
    val speechLanguage: StateFlow<AssistantLanguage> = _speechLanguage.asStateFlow()

    private val _offlineAsrTier = MutableStateFlow(OfflineAsrTier.WHISPER_SMALL_Q5)
    val offlineAsrTier: StateFlow<OfflineAsrTier> = _offlineAsrTier.asStateFlow()

    private val _speakResponses = MutableStateFlow(true)
    val speakResponses: StateFlow<Boolean> = _speakResponses.asStateFlow()

    private val _wakeAckEnabled = MutableStateFlow(true)
    val wakeAckEnabled: StateFlow<Boolean> = _wakeAckEnabled.asStateFlow()

    private val _bargeInEnabled = MutableStateFlow(true)
    val bargeInEnabled: StateFlow<Boolean> = _bargeInEnabled.asStateFlow()

    private val _voicePreset = MutableStateFlow(VioVoicePreset.LUNA)
    val voicePreset: StateFlow<VioVoicePreset> = _voicePreset.asStateFlow()

    private val _voiceGender = MutableStateFlow(VoiceGender.FEMALE)
    val voiceGender: StateFlow<VoiceGender> = _voiceGender.asStateFlow()

    private val _ttsProvider = MutableStateFlow(AssistantTtsProvider.LUNA)
    val ttsProvider: StateFlow<AssistantTtsProvider> = _ttsProvider.asStateFlow()

    private val _byokTtsService = MutableStateFlow(ByokTtsService.OPENAI)
    val byokTtsService: StateFlow<ByokTtsService> = _byokTtsService.asStateFlow()

    private val _voicePace = MutableStateFlow(1.0f)
    val voicePace: StateFlow<Float> = _voicePace.asStateFlow()

    private val _calibratedRmsFloor = MutableStateFlow(0f)
    val calibratedRmsFloor: StateFlow<Float> = _calibratedRmsFloor.asStateFlow()

    private val _onboardingDone = MutableStateFlow(false)
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    private val _openAiVoice = MutableStateFlow("")
    val openAiVoice: StateFlow<String> = _openAiVoice.asStateFlow()

    private val _geminiVoice = MutableStateFlow("")
    val geminiVoice: StateFlow<String> = _geminiVoice.asStateFlow()

    private val _llmFallbackEnabled = MutableStateFlow(true)
    val llmFallbackEnabled: StateFlow<Boolean> = _llmFallbackEnabled.asStateFlow()

    private val _learnedAliasesByWakeWord = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val learnedAliasesByWakeWord: StateFlow<Map<String, Set<String>>> = _learnedAliasesByWakeWord.asStateFlow()

    private val _kwsBoostScore = MutableStateFlow(3.10f)
    val kwsBoostScore: StateFlow<Float> = _kwsBoostScore.asStateFlow()

    private val _kwsThreshold = MutableStateFlow(0.055f)
    val kwsThreshold: StateFlow<Float> = _kwsThreshold.asStateFlow()

    private val _languageSwitchEnabled = MutableStateFlow(true)
    val languageSwitchEnabled: StateFlow<Boolean> = _languageSwitchEnabled.asStateFlow()

    private val _debugRecordFailedAudio = MutableStateFlow(com.music.bitchord.BuildConfig.DEBUG)
    val debugRecordFailedAudio: StateFlow<Boolean> = _debugRecordFailedAudio.asStateFlow()

    private val _learnedSongCorrections = MutableStateFlow<Map<String, String>>(emptyMap())
    val learnedSongCorrections: StateFlow<Map<String, String>> = _learnedSongCorrections.asStateFlow()

    private val _phoneUiForeground = MutableStateFlow(false)
    val phoneUiForeground: StateFlow<Boolean> = _phoneUiForeground.asStateFlow()

    private val _carConnected = MutableStateFlow(false)
    val carConnected: StateFlow<Boolean> = _carConnected.asStateFlow()

    private val _carMicSource = MutableStateFlow(CarMicSource.AUTO)
    val carMicSource: StateFlow<CarMicSource> = _carMicSource.asStateFlow()

    private val _calibrationActive = MutableStateFlow(false)
    val calibrationActive: StateFlow<Boolean> = _calibrationActive.asStateFlow()

    fun setCalibrationActive(active: Boolean) {
        _calibrationActive.value = active
    }

    @Volatile
    private var pendingHandsFreePermission: Boolean = false

    fun setPendingHandsFreeOnPermission(pending: Boolean) {
        pendingHandsFreePermission = pending
    }

    fun consumePendingHandsFreeOnPermission(): Boolean {
        val was = pendingHandsFreePermission
        pendingHandsFreePermission = false
        return was
    }

    fun setPhoneUiForeground(active: Boolean) {
        _phoneUiForeground.value = active
    }

    fun setCarConnected(connected: Boolean) {
        if (_carConnected.value == connected) return
        _carConnected.value = connected
        log("CAR_CONNECTED=$connected")
    }

    fun setCarMicSource(source: CarMicSource) {
        _carMicSource.value = source
        prefs?.edit()?.putString(KEY_CAR_MIC_SOURCE, source.id)?.apply()
        log("Car microphone source set to ${source.label}")
    }

    private val _groqKey = MutableStateFlow("")
    val groqKey: StateFlow<String> = _groqKey.asStateFlow()

    private val _geminiKey = MutableStateFlow("")
    val geminiKey: StateFlow<String> = _geminiKey.asStateFlow()

    private val _openAiKey = MutableStateFlow("")
    val openAiKey: StateFlow<String> = _openAiKey.asStateFlow()

    private val _ttsKey = MutableStateFlow("")
    val ttsKey: StateFlow<String> = _ttsKey.asStateFlow()

    private val _secureStorageAvailable = MutableStateFlow(true)
    val secureStorageAvailable: StateFlow<Boolean> = _secureStorageAvailable.asStateFlow()

    private val logEntries = ArrayDeque<String>()
    private val logTimeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private var activeTurnSeq = 0
    private var activeTurnStartMs = 0L
    private var activeTurnTrigger = "none"
    private val activeTurnMilestones = LinkedHashMap<String, Long>()
    private var lastCompletedSummary = "none"
    @Volatile
    private var whisperInventorySummary = "unknown"

    fun setWhisperInventorySummary(summary: String) {
        whisperInventorySummary = summary
    }

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val appCtx = context.applicationContext
        val p = appCtx.getSharedPreferences(PREF_SETTINGS, Context.MODE_PRIVATE)
        prefs = p
        val sec = EncryptedPrefs.openSecure(appCtx, PREF_SECRETS)
        secretPrefs = sec
        _secureStorageAvailable.value = sec != null

        _betaEnabled.value = p.getBoolean(KEY_BETA_ENABLED, false)
        _wakeWord.value = WakeWord.fromName(p.getString(KEY_WAKE_WORD, WakeWord.VIO.name))
        _handsFreeEnabled.value = p.getBoolean(KEY_HANDS_FREE, false)
        _micMuted.value = p.getBoolean(KEY_MIC_MUTED, false)
        _keepListeningMinimized.value = p.getBoolean(KEY_KEEP_MINIMIZED, false)
        _continuousConversation.value = p.getBoolean(KEY_CONTINUOUS_CONVERSATION, true)
        _buttonStyle.value = runCatching {
            AssistantButtonStyle.valueOf(p.getString(KEY_BUTTON_STYLE, AssistantButtonStyle.EXPO_ORB.name).orEmpty())
        }.getOrDefault(AssistantButtonStyle.EXPO_ORB)
        _animationPreset.value = runCatching {
            AssistantAnimationPreset.valueOf(p.getString(KEY_ANIMATION_PRESET, AssistantAnimationPreset.EXPO_SIRI.name).orEmpty())
        }.getOrDefault(AssistantAnimationPreset.EXPO_SIRI)

        _groqKey.value = sec?.getString(SECRET_GROQ_KEY, "") ?: ""
        _geminiKey.value = sec?.getString(SECRET_GEMINI_KEY, "") ?: ""
        _openAiKey.value = sec?.getString(SECRET_OPENAI_KEY, "") ?: ""
        _ttsKey.value = sec?.getString(SECRET_TTS_KEY, "") ?: ""

        val hasAnyKey = hasAnySttApiKey()
        val rawEngineName = p.getString(KEY_SPEECH_ENGINE, AssistantSpeechEngine.AUTOMATIC.name)
        val migratedEngine = AssistantSpeechEngine.migrateLegacy(rawEngineName, hasAnyKey)
        if (!p.getBoolean(KEY_SPEECH_ENGINE_V3_MIGRATED, false) ||
            runCatching { AssistantSpeechEngine.valueOf(rawEngineName.orEmpty()) }.isFailure
        ) {
            _speechEngine.value = migratedEngine
            p.edit()
                .putString(KEY_SPEECH_ENGINE, migratedEngine.name)
                .putBoolean(KEY_SPEECH_ENGINE_V3_MIGRATED, true)
                .apply()
        } else {
            val existing = runCatching { AssistantSpeechEngine.valueOf(rawEngineName.orEmpty()) }
                .getOrDefault(AssistantSpeechEngine.AUTOMATIC)
            _speechEngine.value = if (existing == AssistantSpeechEngine.USE_API_KEY && !hasAnyKey) {
                AssistantSpeechEngine.AUTOMATIC
            } else {
                existing
            }
        }
        if (!p.getBoolean(KEY_AUTO_SLEEP_V2_OFF, false)) {
            _autoSleepEnabled.value = false
            p.edit()
                .putBoolean(KEY_AUTO_SLEEP_ENABLED, false)
                .putBoolean(KEY_AUTO_SLEEP_V2_OFF, true)
                .apply()
        } else {
            _autoSleepEnabled.value = p.getBoolean(KEY_AUTO_SLEEP_ENABLED, false)
        }

        if (!p.getBoolean(KEY_DEBUG_LOG_RESET_STAMP, false)) {
            clearDebugLog()
            p.edit().putBoolean(KEY_DEBUG_LOG_RESET_STAMP, true).apply()
        }

        _speechLanguage.value = AssistantLanguage.fromId(p.getString(KEY_SPEECH_LANGUAGE, AssistantLanguage.AUTO.id))
        _offlineAsrTier.value = OfflineAsrTier.fromId(p.getString(KEY_OFFLINE_ASR_TIER, OfflineAsrTier.WHISPER_SMALL_Q5.id))
        _speakResponses.value = p.getBoolean(KEY_SPEAK_RESPONSES, true)
        _wakeAckEnabled.value = p.getBoolean(KEY_WAKE_ACK_ENABLED, true)
        _bargeInEnabled.value = p.getBoolean(KEY_BARGE_IN_ENABLED, true)

        val rawPreset = p.getString(KEY_VOICE_PRESET, null)
        val preset = if (rawPreset != null) {
            VioVoicePreset.fromId(rawPreset)
        } else {
            val legacyTts = p.getString(KEY_TTS_PROVIDER, "").orEmpty()
            when (legacyTts) {
                "OPENAI_TTS", "GEMINI_VOICE", "FISH_AUDIO", "ELEVENLABS", "BYOK_VOICE" -> VioVoicePreset.CUSTOM_API
                "FREE_NEURAL", "ARIA" -> VioVoicePreset.ARIA
                "VIRA" -> VioVoicePreset.VIRA
                "NOVA" -> VioVoicePreset.NOVA
                else -> VioVoicePreset.LUNA
            }
        }
        _voicePreset.value = preset
        _voiceGender.value = runCatching {
            VoiceGender.valueOf(p.getString(KEY_VOICE_GENDER, VoiceGender.FEMALE.name).orEmpty())
        }.getOrDefault(VoiceGender.FEMALE)
        _ttsProvider.value = AssistantTtsProvider.fromPreset(preset)

        _byokTtsService.value = runCatching {
            ByokTtsService.valueOf(p.getString(KEY_BYOK_TTS_SERVICE, ByokTtsService.OPENAI.name).orEmpty())
        }.getOrDefault(ByokTtsService.OPENAI)
        _voicePace.value = p.getFloat(KEY_VOICE_PACE, 1.0f).coerceIn(0.8f, 1.3f)
        _calibratedRmsFloor.value = p.getFloat(KEY_CALIBRATED_RMS, 0f).coerceAtLeast(0f)
        _onboardingDone.value = p.getBoolean(KEY_ONBOARDING_DONE, false)
        _openAiVoice.value = p.getString(KEY_OPENAI_VOICE, "") ?: ""
        _geminiVoice.value = p.getString(KEY_GEMINI_VOICE, "") ?: ""
        _llmFallbackEnabled.value = p.getBoolean(KEY_LLM_FALLBACK, true)
        _learnedAliasesByWakeWord.value = decodeAliasesMap(p.getString(KEY_LEARNED_ALIASES, "").orEmpty())
        if (!p.getBoolean("vio_kws_v4_tuned", false)) {
            _kwsBoostScore.value = 3.10f
            _kwsThreshold.value = 0.055f
            p.edit()
                .putFloat(KEY_KWS_BOOST_SCORE, 3.10f)
                .putFloat(KEY_KWS_THRESHOLD, 0.055f)
                .putBoolean(KEY_KWS_V2_TUNED, true)
                .putBoolean("vio_kws_v4_tuned", true)
                .apply()
        } else {
            _kwsBoostScore.value = p.getFloat(KEY_KWS_BOOST_SCORE, 3.10f).coerceIn(1.50f, 3.90f)
            _kwsThreshold.value = p.getFloat(KEY_KWS_THRESHOLD, 0.055f).coerceIn(0.03f, 0.35f)
        }
        _languageSwitchEnabled.value = p.getBoolean(KEY_LANGUAGE_SWITCH, true)
        _debugRecordFailedAudio.value = com.music.bitchord.BuildConfig.DEBUG || p.getBoolean(KEY_DEBUG_REC_FAILED, false)
        _learnedSongCorrections.value = decodeCorrectionsMap(p.getString(KEY_LEARNED_SONGS, "").orEmpty())
        _carMicSource.value = CarMicSource.fromId(p.getString(KEY_CAR_MIC_SOURCE, CarMicSource.AUTO.id))
    }

    fun setBetaEnabled(on: Boolean) {
        _betaEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_BETA_ENABLED, on)?.apply()
        log("Beta mode ${if (on) "enabled" else "disabled"}")
    }

    fun setWakeWord(word: WakeWord) {
        _wakeWord.value = word
        prefs?.edit()?.putString(KEY_WAKE_WORD, word.name)?.apply()
        log("Wake word set to Hey ${word.displayName}")
    }

    fun setHandsFreeEnabled(on: Boolean) {
        _handsFreeEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_HANDS_FREE, on)?.apply()
        log("Hands-free wake ${if (on) "enabled" else "disabled"}")
    }

    fun setKeepListeningMinimized(on: Boolean) {
        _keepListeningMinimized.value = on
        prefs?.edit()?.putBoolean(KEY_KEEP_MINIMIZED, on)?.apply()
        log("Minimized background wake ${if (on) "enabled" else "disabled"}")
    }

    fun setMicMuted(muted: Boolean) {
        _micMuted.value = muted
        prefs?.edit()?.putBoolean(KEY_MIC_MUTED, muted)?.apply()
        log("Vio microphone ${if (muted) "muted" else "unmuted"}")
    }

    fun setContinuousConversation(on: Boolean) {
        _continuousConversation.value = on
        prefs?.edit()?.putBoolean(KEY_CONTINUOUS_CONVERSATION, on)?.apply()
        log("Continuous conversation ${if (on) "enabled" else "disabled"}")
    }

    fun setButtonStyle(style: AssistantButtonStyle) {
        _buttonStyle.value = style
        prefs?.edit()?.putString(KEY_BUTTON_STYLE, style.name)?.apply()
    }

    fun setAnimationPreset(preset: AssistantAnimationPreset) {
        _animationPreset.value = preset
        prefs?.edit()?.putString(KEY_ANIMATION_PRESET, preset.name)?.apply()
    }

    fun setSpeechEngine(engine: AssistantSpeechEngine) {
        val safe = if (engine == AssistantSpeechEngine.USE_API_KEY && !hasAnySttApiKey()) {
            AssistantSpeechEngine.AUTOMATIC
        } else engine
        _speechEngine.value = safe
        prefs?.edit()?.putString(KEY_SPEECH_ENGINE, safe.name)?.apply()
        log("Speech engine set to ${safe.name}")
    }

    fun hasAnySttApiKey(): Boolean =
        _groqKey.value.isNotBlank() || _openAiKey.value.isNotBlank() || _geminiKey.value.isNotBlank()

    fun setAutoSleepEnabled(on: Boolean) {
        _autoSleepEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_AUTO_SLEEP_ENABLED, on)?.apply()
        if (!on) _handsFreeAsleep.value = false
        log("Hands-free 3m auto-sleep ${if (on) "enabled" else "disabled"}")
    }

    fun setHandsFreeAsleep(asleep: Boolean) {
        _handsFreeAsleep.value = asleep
    }

    fun setSpeechLanguage(language: AssistantLanguage) {
        _speechLanguage.value = language
        prefs?.edit()?.putString(KEY_SPEECH_LANGUAGE, language.id)?.apply()
    }

    fun setKwsBoostScore(score: Float) {
        val clamped = score.coerceIn(1.50f, 3.80f)
        _kwsBoostScore.value = clamped
        prefs?.edit()?.putFloat(KEY_KWS_BOOST_SCORE, clamped)?.apply()
        log("Wake KWS boost score set to ${"%.2f".format(Locale.US, clamped)}")
    }

    fun setKwsThreshold(threshold: Float) {
        val clamped = threshold.coerceIn(0.03f, 0.35f)
        _kwsThreshold.value = clamped
        prefs?.edit()?.putFloat(KEY_KWS_THRESHOLD, clamped)?.apply()
        log("Wake KWS threshold set to ${"%.2f".format(Locale.US, clamped)}")
    }

    fun setLanguageSwitchEnabled(enabled: Boolean) {
        _languageSwitchEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_LANGUAGE_SWITCH, enabled)?.apply()
        log("Android language switching ${if (enabled) "enabled" else "disabled"}")
    }

    fun setDebugRecordFailedAudio(enabled: Boolean) {
        _debugRecordFailedAudio.value = enabled
        prefs?.edit()?.putBoolean(KEY_DEBUG_REC_FAILED, enabled)?.apply()
    }

    @Synchronized
    fun recordLearnedSongCorrection(heardQuery: String, canonicalSongArtist: String) {
        val key = FuzzySongMatcher.normalize(heardQuery)
        val value = canonicalSongArtist.trim()
        if (key.length < 3 || value.isBlank()) return
        val next = LinkedHashMap(_learnedSongCorrections.value)
        next[key] = value
        while (next.size > 60) {
            val first = next.keys.firstOrNull() ?: break
            next.remove(first)
        }
        _learnedSongCorrections.value = next
        val serialized = next.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        prefs?.edit()?.putString(KEY_LEARNED_SONGS, serialized)?.apply()
        log("LEARNED_CORRECTION '$key' -> '$value'")
    }

    fun findLearnedSongCorrection(query: String): String? {
        val norm = FuzzySongMatcher.normalize(query)
        val map = _learnedSongCorrections.value
        map[norm]?.let { return it }
        return map.entries.firstOrNull { (k, _) ->
            FuzzySongMatcher.levenshteinSimilarity(norm, k) >= 0.84f
        }?.value
    }

    private fun decodeCorrectionsMap(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        raw.lineSequence().forEach { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                out[parts[0]] = parts[1]
            }
        }
        return out
    }

    fun setOfflineAsrTier(tier: OfflineAsrTier) {
        _offlineAsrTier.value = tier
        prefs?.edit()?.putString(KEY_OFFLINE_ASR_TIER, tier.id)?.apply()
    }

    fun setSpeakResponses(on: Boolean) {
        _speakResponses.value = on
        prefs?.edit()?.putBoolean(KEY_SPEAK_RESPONSES, on)?.apply()
    }

    fun setWakeAckEnabled(on: Boolean) {
        _wakeAckEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_WAKE_ACK_ENABLED, on)?.apply()
    }

    fun setBargeInEnabled(on: Boolean) {
        _bargeInEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_BARGE_IN_ENABLED, on)?.apply()
    }

    fun setVoicePreset(preset: VioVoicePreset) {
        _voicePreset.value = preset
        val mapped = AssistantTtsProvider.fromPreset(preset)
        _ttsProvider.value = mapped
        prefs?.edit()
            ?.putString(KEY_VOICE_PRESET, preset.id)
            ?.putString(KEY_TTS_PROVIDER, mapped.name)
            ?.apply()
        log("Voice preset set to ${preset.label}")
    }

    fun setVoiceGender(gender: VoiceGender) {
        _voiceGender.value = gender
        prefs?.edit()?.putString(KEY_VOICE_GENDER, gender.name)?.apply()
        log("Voice gender set to ${gender.label}")
    }

    fun setTtsProvider(provider: AssistantTtsProvider) {
        setVoicePreset(AssistantTtsProvider.toPreset(provider))
    }

    fun setByokTtsService(svc: ByokTtsService) {
        _byokTtsService.value = svc
        prefs?.edit()?.putString(KEY_BYOK_TTS_SERVICE, svc.name)?.apply()
    }

    fun setVoicePace(pace: Float) {
        val clamped = pace.coerceIn(0.8f, 1.3f)
        _voicePace.value = clamped
        prefs?.edit()?.putFloat(KEY_VOICE_PACE, clamped)?.apply()
    }

    fun setCalibratedRmsFloor(rms: Float) {
        val clamped = rms.coerceIn(0f, 3_500f)
        _calibratedRmsFloor.value = clamped
        prefs?.edit()?.putFloat(KEY_CALIBRATED_RMS, clamped)?.apply()
    }

    fun setOnboardingDone(done: Boolean) {
        _onboardingDone.value = done
        prefs?.edit()?.putBoolean(KEY_ONBOARDING_DONE, done)?.apply()
    }

    fun setOpenAiVoice(voice: String) {
        val clean = voice.trim()
        _openAiVoice.value = clean
        prefs?.edit()?.putString(KEY_OPENAI_VOICE, clean)?.apply()
    }

    fun setGeminiVoice(voice: String) {
        val clean = voice.trim()
        _geminiVoice.value = clean
        prefs?.edit()?.putString(KEY_GEMINI_VOICE, clean)?.apply()
    }

    fun setLlmFallbackEnabled(on: Boolean) {
        _llmFallbackEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_LLM_FALLBACK, on)?.apply()
    }

    fun learnedAliasesFor(wakeWord: WakeWord): Set<String> =
        _learnedAliasesByWakeWord.value[wakeWord.name]
            .orEmpty()
            .filterTo(LinkedHashSet()) { WakeWordMatcher.isPlausibleLearnedAlias(it, wakeWord) }

    fun addLearnedAliases(wakeWord: WakeWord, aliases: Set<String>) {
        if (aliases.isEmpty()) return
        val cur = _learnedAliasesByWakeWord.value.toMutableMap()
        val existingClean = cur[wakeWord.name].orEmpty().filter { WakeWordMatcher.isPlausibleLearnedAlias(it, wakeWord) }
        val newClean = aliases.map { it.trim().lowercase() }.filter { WakeWordMatcher.isPlausibleLearnedAlias(it, wakeWord) }
        val updated = (existingClean + newClean).take(12).toSet()
        cur[wakeWord.name] = updated
        _learnedAliasesByWakeWord.value = cur
        prefs?.edit()?.putString(KEY_LEARNED_ALIASES, encodeAliasesMap(cur))?.apply()
        log("Trained voice profile for Hey ${wakeWord.displayName}")
    }

    fun clearLearnedAliases(wakeWord: WakeWord) {
        val cur = _learnedAliasesByWakeWord.value.toMutableMap()
        if (cur.remove(wakeWord.name) != null) {
            _learnedAliasesByWakeWord.value = cur
            prefs?.edit()?.putString(KEY_LEARNED_ALIASES, encodeAliasesMap(cur))?.apply()
        }
    }

    fun buildWhisperPrompt(wakeWord: WakeWord): String {
        return "Play song, Pause, Resume, Next song, Previous, Like, Sleep timer. Hey ${wakeWord.displayName}. VetroWave music assistant in Hindi, Hinglish, and English."
    }

    private fun encodeAliasesMap(map: Map<String, Set<String>>): String =
        map.entries.filter { it.value.isNotEmpty() }
            .joinToString(";") { "${it.key}=${it.value.joinToString(",")}" }

    private fun decodeAliasesMap(raw: String): Map<String, Set<String>> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, Set<String>>()
        raw.split(";").forEach { entry ->
            val parts = entry.split("=", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank()) {
                val vals = parts[1].split(",").map { it.trim().lowercase() }.filter { it.length >= 2 }.toSet()
                if (vals.isNotEmpty()) out[parts[0].trim()] = vals
            }
        }
        return out
    }

    fun setGroqKey(key: String) {
        val clean = key.trim()
        _groqKey.value = clean
        secretPrefs?.edit()?.apply {
            if (clean.isEmpty()) remove(SECRET_GROQ_KEY) else putString(SECRET_GROQ_KEY, clean)
        }?.apply()
        if (!hasAnySttApiKey() && _speechEngine.value == AssistantSpeechEngine.USE_API_KEY) {
            setSpeechEngine(AssistantSpeechEngine.AUTOMATIC)
        }
        log("Updated Groq BYOK key (${if (clean.isEmpty()) "cleared" else "configured"})")
    }

    fun setGeminiKey(key: String) {
        val clean = key.trim()
        _geminiKey.value = clean
        secretPrefs?.edit()?.apply {
            if (clean.isEmpty()) remove(SECRET_GEMINI_KEY) else putString(SECRET_GEMINI_KEY, clean)
        }?.apply()
        if (!hasAnySttApiKey() && _speechEngine.value == AssistantSpeechEngine.USE_API_KEY) {
            setSpeechEngine(AssistantSpeechEngine.AUTOMATIC)
        }
    }

    fun setOpenAiKey(key: String) {
        val clean = key.trim()
        _openAiKey.value = clean
        secretPrefs?.edit()?.apply {
            if (clean.isEmpty()) remove(SECRET_OPENAI_KEY) else putString(SECRET_OPENAI_KEY, clean)
        }?.apply()
        if (!hasAnySttApiKey() && _speechEngine.value == AssistantSpeechEngine.USE_API_KEY) {
            setSpeechEngine(AssistantSpeechEngine.AUTOMATIC)
        }
    }

    fun setTtsKey(key: String) {
        val clean = key.trim()
        _ttsKey.value = clean
        secretPrefs?.edit()?.apply {
            if (clean.isEmpty()) remove(SECRET_TTS_KEY) else putString(SECRET_TTS_KEY, clean)
        }?.apply()
    }

    @Synchronized
    fun beginTraceTurn(trigger: String): Long {
        activeTurnSeq++
        activeTurnStartMs = System.currentTimeMillis()
        activeTurnTrigger = trigger
        activeTurnMilestones.clear()
        log("TRACE#$activeTurnSeq [turn_start] trigger=$trigger (+0ms)")
        return activeTurnStartMs
    }

    @Synchronized
    fun logPhase0(milestone: String, detail: String) {
        val now = System.currentTimeMillis()
        val dt = if (activeTurnStartMs > 0L) (now - activeTurnStartMs).coerceAtLeast(0L) else -1L
        if (dt >= 0L) {
            activeTurnMilestones.putIfAbsent(milestone, dt)
            lastCompletedSummary = buildString {
                append("#$activeTurnSeq($activeTurnTrigger): ")
                append(activeTurnMilestones.entries.joinToString(" -> ") { "${it.key}=+${it.value}ms" })
            }
        }
        val deltaTag = if (dt >= 0L) "+${dt}ms " else ""
        val turnTag = if (activeTurnSeq > 0) "TRACE#$activeTurnSeq " else "TRACE#0 "
        log("$turnTag[$milestone] $deltaTag$detail")
    }

    @Synchronized
    fun log(message: String) {
        val line = "${logTimeFmt.format(Date())} | ${redact(message)}"
        logEntries.addLast(line)
        while (logEntries.size > 250) logEntries.removeFirst()
    }

    @Synchronized
    fun clearDebugLog() {
        logEntries.clear()
        activeTurnSeq = 0
        activeTurnStartMs = 0L
        activeTurnTrigger = "none"
        activeTurnMilestones.clear()
        lastCompletedSummary = "none"
    }

    @Synchronized
    fun buildRedactedDebugLog(): String {
        val header = buildString {
            appendLine("=== VetroWave Vio (Beta) Debug Log ===")
            appendLine("betaEnabled=${_betaEnabled.value}, wakeWord=Hey ${_wakeWord.value.displayName}")
            appendLine("handsFree=${_handsFreeEnabled.value}, keepMinimized=${_keepListeningMinimized.value}, carConnected=${_carConnected.value}, carMic=${_carMicSource.value.id}, autoSleep=${_autoSleepEnabled.value}, asleep=${_handsFreeAsleep.value}")
            appendLine("speechEngine=${_speechEngine.value}, anim=${_animationPreset.value}, button=${_buttonStyle.value}")
            appendLine("voicePreset=${_voicePreset.value}, voiceGender=${_voiceGender.value}, llmFallback=${_llmFallbackEnabled.value}")
            appendLine("groqKey=${if (_groqKey.value.isBlank()) "unset" else "set(redacted)"}, geminiKey=${if (_geminiKey.value.isBlank()) "unset" else "set(redacted)"}")
            appendLine("offlineModels=${redact(whisperInventorySummary)}")
            appendLine("secureStorage=${_secureStorageAvailable.value}")
            appendLine("lastTurnLatency=${redact(lastCompletedSummary)}")
            appendLine("--- Events ---")
        }
        return header + logEntries.joinToString("\n")
    }

    internal fun redact(input: String): String {
        var s = input
        val secrets = listOf(_groqKey.value, _geminiKey.value, _openAiKey.value, _ttsKey.value).filter { it.length >= 6 }
        for (secret in secrets) {
            s = s.replace(secret, "[REDACTED_KEY]")
        }
        s = s.replace(Regex("\\b(gsk_|sk-|AIza|xi-)[A-Za-z0-9_\\-]{8,}\\b"), "[REDACTED_TOKEN]")
        s = s.replace(Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-]{8,}"), "Bearer [REDACTED_TOKEN]")
        s = s.replace(Regex("/data/user/\\d+/[^\\s]+"), "[APP_DATA_PATH]")
        s = s.replace(Regex("/storage/emulated/\\d+/[^\\s]+"), "[DEVICE_STORAGE_PATH]")
        s = s.replace(Regex("/sdcard/[^\\s]+"), "[SDCARD_PATH]")
        s = s.replace(Regex("(?i)[A-Z]:\\\\Users\\\\[^\\\\\\s]+"), "C:\\Users\\[USER]")
        s = s.replace(Regex("/Users/[^/\\s]+"), "/Users/[USER]")
        s = s.replace(Regex("/home/[^/\\s]+"), "/home/[USER]")
        return s
    }
}
