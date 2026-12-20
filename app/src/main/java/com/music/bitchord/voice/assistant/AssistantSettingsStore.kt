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
    private const val KEY_KEEP_MINIMIZED = "vio_keep_minimized"
    private const val KEY_CONTINUOUS_CONVERSATION = "vio_continuous_conversation"
    private const val KEY_BUTTON_STYLE = "vio_button_style"
    private const val KEY_ANIMATION_PRESET = "vio_animation_preset"
    private const val KEY_SPEECH_ENGINE = "vio_speech_engine"
    private const val KEY_SPEECH_LANGUAGE = "vio_speech_language"
    private const val KEY_OFFLINE_ASR_TIER = "vio_offline_asr_tier"
    private const val KEY_SPEAK_RESPONSES = "vio_speak_responses"
    private const val KEY_TTS_PROVIDER = "vio_tts_provider"
    private const val KEY_FREE_CLOUD_VOICE = "vio_free_cloud_voice"
    private const val KEY_BYOK_TTS_SERVICE = "vio_byok_tts_service"
    private const val KEY_VOICE_PACE = "vio_voice_pace"
    private const val KEY_CALIBRATED_RMS = "vio_calibrated_rms"
    private const val KEY_ONBOARDING_DONE = "vio_onboarding_done"
    private const val KEY_PIPER_VOICE = "vio_piper_voice"
    private const val KEY_PIPER_VOICES_BY_LANG = "vio_piper_voices_by_lang"
    private const val KEY_OPENAI_VOICE = "vio_openai_voice"
    private const val KEY_GEMINI_VOICE = "vio_gemini_voice"
    private const val KEY_PIPER_MODEL_PATH = "vio_piper_model_path"
    private const val KEY_LLM_FALLBACK = "vio_llm_fallback"
    private const val KEY_LEARNED_ALIASES = "vio_learned_wake_aliases"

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

    private val _keepListeningMinimized = MutableStateFlow(false)
    val keepListeningMinimized: StateFlow<Boolean> = _keepListeningMinimized.asStateFlow()

    private val _continuousConversation = MutableStateFlow(true)
    val continuousConversation: StateFlow<Boolean> = _continuousConversation.asStateFlow()

    private val _buttonStyle = MutableStateFlow(AssistantButtonStyle.EXPO_ORB)
    val buttonStyle: StateFlow<AssistantButtonStyle> = _buttonStyle.asStateFlow()

    private val _animationPreset = MutableStateFlow(AssistantAnimationPreset.EXPO_SIRI)
    val animationPreset: StateFlow<AssistantAnimationPreset> = _animationPreset.asStateFlow()

    private val _speechEngine = MutableStateFlow(AssistantSpeechEngine.SMART_AUTO)
    val speechEngine: StateFlow<AssistantSpeechEngine> = _speechEngine.asStateFlow()

    private val _speechLanguage = MutableStateFlow(AssistantLanguage.AUTO)
    val speechLanguage: StateFlow<AssistantLanguage> = _speechLanguage.asStateFlow()

    private val _offlineAsrTier = MutableStateFlow(OfflineAsrTier.WHISPER_SMALL_Q5)
    val offlineAsrTier: StateFlow<OfflineAsrTier> = _offlineAsrTier.asStateFlow()

    private val _speakResponses = MutableStateFlow(true)
    val speakResponses: StateFlow<Boolean> = _speakResponses.asStateFlow()

    private val _ttsProvider = MutableStateFlow(AssistantTtsProvider.FREE_NEURAL)
    val ttsProvider: StateFlow<AssistantTtsProvider> = _ttsProvider.asStateFlow()

    private val _freeCloudVoice = MutableStateFlow("")
    val freeCloudVoice: StateFlow<String> = _freeCloudVoice.asStateFlow()

    private val _byokTtsService = MutableStateFlow(ByokTtsService.OPENAI)
    val byokTtsService: StateFlow<ByokTtsService> = _byokTtsService.asStateFlow()

    private val _voicePace = MutableStateFlow(1.0f)
    val voicePace: StateFlow<Float> = _voicePace.asStateFlow()

    private val _calibratedRmsFloor = MutableStateFlow(0f)
    val calibratedRmsFloor: StateFlow<Float> = _calibratedRmsFloor.asStateFlow()

    private val _onboardingDone = MutableStateFlow(false)
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    private val _piperVoice = MutableStateFlow("")
    val piperVoice: StateFlow<String> = _piperVoice.asStateFlow()

    private val _piperVoicesByLang = MutableStateFlow<Map<String, String>>(emptyMap())
    val piperVoicesByLang: StateFlow<Map<String, String>> = _piperVoicesByLang.asStateFlow()

    private val _openAiVoice = MutableStateFlow("")
    val openAiVoice: StateFlow<String> = _openAiVoice.asStateFlow()

    private val _geminiVoice = MutableStateFlow("")
    val geminiVoice: StateFlow<String> = _geminiVoice.asStateFlow()

    private val _piperModelPath = MutableStateFlow("")
    val piperModelPath: StateFlow<String> = _piperModelPath.asStateFlow()

    private val _llmFallbackEnabled = MutableStateFlow(true)
    val llmFallbackEnabled: StateFlow<Boolean> = _llmFallbackEnabled.asStateFlow()

    private val _learnedAliasesByWakeWord = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val learnedAliasesByWakeWord: StateFlow<Map<String, Set<String>>> = _learnedAliasesByWakeWord.asStateFlow()

    private val _phoneUiForeground = MutableStateFlow(false)
    val phoneUiForeground: StateFlow<Boolean> = _phoneUiForeground.asStateFlow()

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
        _keepListeningMinimized.value = p.getBoolean(KEY_KEEP_MINIMIZED, false)
        _continuousConversation.value = p.getBoolean(KEY_CONTINUOUS_CONVERSATION, true)
        _buttonStyle.value = runCatching {
            AssistantButtonStyle.valueOf(p.getString(KEY_BUTTON_STYLE, AssistantButtonStyle.EXPO_ORB.name).orEmpty())
        }.getOrDefault(AssistantButtonStyle.EXPO_ORB)
        _animationPreset.value = runCatching {
            AssistantAnimationPreset.valueOf(p.getString(KEY_ANIMATION_PRESET, AssistantAnimationPreset.EXPO_SIRI.name).orEmpty())
        }.getOrDefault(AssistantAnimationPreset.EXPO_SIRI)
        _speechEngine.value = runCatching {
            AssistantSpeechEngine.valueOf(p.getString(KEY_SPEECH_ENGINE, AssistantSpeechEngine.SMART_AUTO.name).orEmpty())
        }.getOrDefault(AssistantSpeechEngine.SMART_AUTO)
        _speechLanguage.value = AssistantLanguage.fromId(p.getString(KEY_SPEECH_LANGUAGE, AssistantLanguage.AUTO.id))
        _offlineAsrTier.value = OfflineAsrTier.fromId(p.getString(KEY_OFFLINE_ASR_TIER, OfflineAsrTier.WHISPER_SMALL_Q5.id))
        _speakResponses.value = p.getBoolean(KEY_SPEAK_RESPONSES, true)
        val rawTts = p.getString(KEY_TTS_PROVIDER, AssistantTtsProvider.FREE_NEURAL.name).orEmpty()
        _ttsProvider.value = when (rawTts) {
            "OPENAI_TTS", "GEMINI_VOICE", "FISH_AUDIO", "ELEVENLABS", "BYOK_VOICE" -> AssistantTtsProvider.BYOK_VOICE
            else -> runCatching { AssistantTtsProvider.valueOf(rawTts) }.getOrDefault(AssistantTtsProvider.FREE_NEURAL)
        }
        _freeCloudVoice.value = p.getString(KEY_FREE_CLOUD_VOICE, "") ?: ""
        _byokTtsService.value = runCatching {
            ByokTtsService.valueOf(p.getString(KEY_BYOK_TTS_SERVICE, ByokTtsService.OPENAI.name).orEmpty())
        }.getOrDefault(ByokTtsService.OPENAI)
        _voicePace.value = p.getFloat(KEY_VOICE_PACE, 1.0f).coerceIn(0.8f, 1.3f)
        _calibratedRmsFloor.value = p.getFloat(KEY_CALIBRATED_RMS, 0f).coerceAtLeast(0f)
        _onboardingDone.value = p.getBoolean(KEY_ONBOARDING_DONE, false)
        val rawPiper = p.getString(KEY_PIPER_VOICE, "") ?: ""
        val langMap = decodeStringMap(p.getString(KEY_PIPER_VOICES_BY_LANG, "").orEmpty()).toMutableMap()
        if (rawPiper.isNotBlank()) {
            val fam = rawPiper.substringBefore('_').lowercase()
            if (fam.length in 2..3 && fam !in langMap) {
                langMap[fam] = rawPiper
            }
        }
        if ("en" !in langMap) {
            langMap["en"] = PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID
        }
        _piperVoicesByLang.value = langMap
        _piperVoice.value = langMap["en"] ?: PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID
        _openAiVoice.value = p.getString(KEY_OPENAI_VOICE, "") ?: ""
        _geminiVoice.value = p.getString(KEY_GEMINI_VOICE, "") ?: ""
        _piperModelPath.value = p.getString(KEY_PIPER_MODEL_PATH, "") ?: ""
        _llmFallbackEnabled.value = p.getBoolean(KEY_LLM_FALLBACK, true)
        _learnedAliasesByWakeWord.value = decodeAliasesMap(p.getString(KEY_LEARNED_ALIASES, "").orEmpty())

        _groqKey.value = sec?.getString(SECRET_GROQ_KEY, "") ?: ""
        _geminiKey.value = sec?.getString(SECRET_GEMINI_KEY, "") ?: ""
        _openAiKey.value = sec?.getString(SECRET_OPENAI_KEY, "") ?: ""
        _ttsKey.value = sec?.getString(SECRET_TTS_KEY, "") ?: ""
    }

    fun setBetaEnabled(on: Boolean) {
        _betaEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_BETA_ENABLED, on)?.apply()
        log("Beta mode ${if (on) "enabled" else "disabled"}")
    }

    fun setWakeWord(word: WakeWord) {
        _wakeWord.value = word
        prefs?.edit()?.putString(KEY_WAKE_WORD, word.name)?.apply()
        log("Wake word set to ${word.displayName} (${word.gender.name.lowercase()})")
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
        _speechEngine.value = engine
        prefs?.edit()?.putString(KEY_SPEECH_ENGINE, engine.name)?.apply()
    }

    fun setSpeechLanguage(language: AssistantLanguage) {
        _speechLanguage.value = language
        prefs?.edit()?.putString(KEY_SPEECH_LANGUAGE, language.id)?.apply()
    }

    fun setOfflineAsrTier(tier: OfflineAsrTier) {
        _offlineAsrTier.value = tier
        prefs?.edit()?.putString(KEY_OFFLINE_ASR_TIER, tier.id)?.apply()
    }

    fun setSpeakResponses(on: Boolean) {
        _speakResponses.value = on
        prefs?.edit()?.putBoolean(KEY_SPEAK_RESPONSES, on)?.apply()
    }

    fun setTtsProvider(provider: AssistantTtsProvider) {
        _ttsProvider.value = provider
        prefs?.edit()?.putString(KEY_TTS_PROVIDER, provider.name)?.apply()
    }

    fun setFreeCloudVoice(voiceId: String) {
        val clean = voiceId.trim()
        _freeCloudVoice.value = clean
        prefs?.edit()?.putString(KEY_FREE_CLOUD_VOICE, clean)?.apply()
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

    fun setPiperVoice(voiceId: String) {
        val clean = voiceId.trim()
        if (clean.isEmpty()) return
        val fam = PiperVoiceCatalog.findById(clean)?.languageFamily?.lowercase()
            ?: clean.substringBefore('_').lowercase().takeIf { it.length in 2..3 }
            ?: "en"
        setPiperVoiceForLanguage(fam, clean)
    }

    fun setPiperVoiceForLanguage(langFamily: String, voiceId: String) {
        val lang = langFamily.trim().lowercase().ifBlank { "en" }
        val clean = voiceId.trim()
        val updated = _piperVoicesByLang.value.toMutableMap()
        if (clean.isEmpty()) {
            updated.remove(lang)
            updated.remove("${lang}_female")
            updated.remove("${lang}_male")
        } else {
            val vGender = if (PiperVoiceCatalog.isVoiceFemale(clean)) VoiceGender.FEMALE else VoiceGender.MALE
            updated["${lang}_${vGender.name.lowercase()}"] = clean
            updated[lang] = clean
        }
        _piperVoicesByLang.value = updated
        prefs?.edit()?.putString(KEY_PIPER_VOICES_BY_LANG, encodeStringMap(updated))?.apply()
        if (lang == "en") {
            _piperVoice.value = clean
            prefs?.edit()?.putString(KEY_PIPER_VOICE, clean)?.apply()
        }
        log("Assigned $lang Piper voice: ${clean.ifBlank { "default" }}")
    }

    fun clearPiperVoiceById(voiceId: String) {
        val target = voiceId.trim()
        if (target.isEmpty()) return
        val updated = _piperVoicesByLang.value.filterValues { !it.equals(target, ignoreCase = true) }.toMutableMap()
        if (updated.size != _piperVoicesByLang.value.size) {
            _piperVoicesByLang.value = updated
            prefs?.edit()?.putString(KEY_PIPER_VOICES_BY_LANG, encodeStringMap(updated))?.apply()
        }
        if (_piperVoice.value.equals(target, ignoreCase = true)) {
            _piperVoice.value = ""
            prefs?.edit()?.putString(KEY_PIPER_VOICE, "")?.apply()
        }
    }

    fun piperVoiceForLanguage(langFamily: String, targetGender: VoiceGender): String? {
        val lang = langFamily.trim().lowercase().ifBlank { "en" }
        val genderKey = "${lang}_${targetGender.name.lowercase()}"
        _piperVoicesByLang.value[genderKey]?.takeIf { it.isNotBlank() }?.let { return it }
        val legacy = _piperVoicesByLang.value[lang]?.takeIf { it.isNotBlank() }
        if (legacy != null && PiperVoiceCatalog.isVoiceFemale(legacy) == (targetGender == VoiceGender.FEMALE)) {
            return legacy
        }
        return if (lang == "en" && targetGender == VoiceGender.FEMALE) {
            PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID
        } else {
            null
        }
    }

    fun activePiperByLanguageForGender(gender: VoiceGender): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val suffix = "_${gender.name.lowercase()}"
        val map = _piperVoicesByLang.value
        for ((k, v) in map) {
            if (v.isBlank()) continue
            if (k.endsWith(suffix)) {
                out[k.removeSuffix(suffix)] = v
            } else if (!k.contains('_') && !out.containsKey(k)) {
                if (PiperVoiceCatalog.isVoiceFemale(v) == (gender == VoiceGender.FEMALE)) {
                    out[k] = v
                }
            }
        }
        return out
    }

    private fun encodeStringMap(map: Map<String, String>): String =
        map.entries.filter { it.value.isNotBlank() }.joinToString(";") { "${it.key}=${it.value}" }

    private fun decodeStringMap(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        raw.split(";").forEach { entry ->
            val parts = entry.split("=", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                out[parts[0].trim().lowercase()] = parts[1].trim()
            }
        }
        return out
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

    fun setPiperModelPath(path: String) {
        val clean = path.trim()
        _piperModelPath.value = clean
        prefs?.edit()?.putString(KEY_PIPER_MODEL_PATH, clean)?.apply()
    }

    fun setLlmFallbackEnabled(on: Boolean) {
        _llmFallbackEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_LLM_FALLBACK, on)?.apply()
    }

    fun learnedAliasesFor(wakeWord: WakeWord): Set<String> =
        _learnedAliasesByWakeWord.value[wakeWord.name].orEmpty()

    fun addLearnedAliases(wakeWord: WakeWord, aliases: Set<String>) {
        if (aliases.isEmpty()) return
        val cur = _learnedAliasesByWakeWord.value.toMutableMap()
        val updated = (cur[wakeWord.name].orEmpty() + aliases.map { it.trim().lowercase() }.filter { it.length >= 2 })
            .take(12)
            .toSet()
        cur[wakeWord.name] = updated
        _learnedAliasesByWakeWord.value = cur
        prefs?.edit()?.putString(KEY_LEARNED_ALIASES, encodeAliasesMap(cur))?.apply()
        log("Trained voice aliases for ${wakeWord.displayName}: ${updated.joinToString(", ")}")
    }

    fun clearLearnedAliases(wakeWord: WakeWord) {
        val cur = _learnedAliasesByWakeWord.value.toMutableMap()
        if (cur.remove(wakeWord.name) != null) {
            _learnedAliasesByWakeWord.value = cur
            prefs?.edit()?.putString(KEY_LEARNED_ALIASES, encodeAliasesMap(cur))?.apply()
        }
    }

    fun buildWhisperPrompt(wakeWord: WakeWord): String {
        val learned = learnedAliasesFor(wakeWord).take(4).joinToString(", ")
        val extra = if (learned.isNotEmpty()) " ($learned)" else ""
        return "Hey ${wakeWord.displayName}$extra. VetroWave music assistant. Hindi, Hinglish, and English voice commands or conversation."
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
        log("Updated Groq BYOK key (${if (clean.isEmpty()) "cleared" else "configured"})")
    }

    fun setGeminiKey(key: String) {
        val clean = key.trim()
        _geminiKey.value = clean
        secretPrefs?.edit()?.apply {
            if (clean.isEmpty()) remove(SECRET_GEMINI_KEY) else putString(SECRET_GEMINI_KEY, clean)
        }?.apply()
    }

    fun setOpenAiKey(key: String) {
        val clean = key.trim()
        _openAiKey.value = clean
        secretPrefs?.edit()?.apply {
            if (clean.isEmpty()) remove(SECRET_OPENAI_KEY) else putString(SECRET_OPENAI_KEY, clean)
        }?.apply()
    }

    fun setTtsKey(key: String) {
        val clean = key.trim()
        _ttsKey.value = clean
        secretPrefs?.edit()?.apply {
            if (clean.isEmpty()) remove(SECRET_TTS_KEY) else putString(SECRET_TTS_KEY, clean)
        }?.apply()
    }

    @Synchronized
    fun log(message: String) {
        val line = "${logTimeFmt.format(Date())} | ${redact(message)}"
        logEntries.addLast(line)
        while (logEntries.size > 120) logEntries.removeFirst()
    }

    @Synchronized
    fun buildRedactedDebugLog(): String {
        val header = buildString {
            appendLine("=== VetroWave Vio (Beta) Debug Log ===")
            appendLine("betaEnabled=${_betaEnabled.value}, wakeWord=${_wakeWord.value.displayName}, voice=${_wakeWord.value.gender}")
            appendLine("handsFree=${_handsFreeEnabled.value}, keepMinimized=${_keepListeningMinimized.value}")
            appendLine("speechEngine=${_speechEngine.value}, anim=${_animationPreset.value}, button=${_buttonStyle.value}")
            appendLine("ttsProvider=${_ttsProvider.value}, llmFallback=${_llmFallbackEnabled.value}")
            appendLine("groqKey=${if (_groqKey.value.isBlank()) "unset" else "set(redacted)"}, geminiKey=${if (_geminiKey.value.isBlank()) "unset" else "set(redacted)"}")
            appendLine("secureStorage=${_secureStorageAvailable.value}")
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
        s = s.replace(Regex("(?i)[A-Z]:\\\\Users\\\\[^\\\\\\s]+"), "C:\\Users\\[USER]")
        s = s.replace(Regex("/Users/[^/\\s]+"), "/Users/[USER]")
        s = s.replace(Regex("/home/[^/\\s]+"), "/home/[USER]")
        return s
    }
}
