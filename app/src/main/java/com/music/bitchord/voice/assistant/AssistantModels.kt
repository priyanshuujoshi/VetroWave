package com.music.bitchord.voice.assistant

/**
 * Voice gender preserved for optional Custom API voice fallbacks;
 * default curated Vio presets use warm, natural female neural voices.
 */
enum class VoiceGender(val label: String) {
    FEMALE("Female"),
    MALE("Male"),
}

enum class WakeWord(
    val displayName: String,
    val gender: VoiceGender,
    val phoneticAliases: List<String>,
    val kwsTokens: String,
) {
    VIO(
        "Vio",
        VoiceGender.FEMALE,
        listOf("vio", "veo", "veeo", "vyo", "viyo", "veeoh", "hevio", "वियो", "विओ", "वीओ"),
        "▁HE Y ▁VI O",
    ),
    VIRA(
        "Vira",
        VoiceGender.FEMALE,
        listOf("vira", "vera", "veera", "viera", "viraa", "hevira", "वीरा", "विरा"),
        "▁HE Y ▁VI RA",
    ),
    LUNA(
        "Luna",
        VoiceGender.FEMALE,
        listOf("luna", "loona", "luna's", "heluna", "लूना", "ल्यूना"),
        "▁HE Y ▁ LU N A",
    ),
    NOVA(
        "Nova",
        VoiceGender.FEMALE,
        listOf("nova", "novah", "नोवा"),
        "▁HE Y ▁NO V A",
    ),
    LUCA(
        "Luca",
        VoiceGender.MALE,
        listOf("luca", "luka", "लूका", "लुका"),
        "▁HE Y ▁ LU CA",
    ),
    RIO(
        "Rio",
        VoiceGender.MALE,
        listOf("rio", "reo", "रियो"),
        "▁HE Y ▁RI O",
    ),
    KAI(
        "Kai",
        VoiceGender.MALE,
        listOf("kai", "cai", "काई", "काय"),
        "▁HE Y ▁K A I",
    ),
    NICO(
        "Nico",
        VoiceGender.MALE,
        listOf("nico", "niko", "nikko", "nicko", "neeko", "निको", "नीको"),
        "▁HE Y ▁ N IC O",
    );

    val greetingHint: String get() = "Hey $displayName"

    companion object {
        fun fromName(raw: String?): WakeWord =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: VIO
    }
}

enum class AssistantButtonStyle(val label: String, val subtitle: String) {
    EXPO_ORB("Expo Glass Orb", "Luminous prismatic liquid-glass button with curved wave emblem (Default)"),
    FLUID_DOTS("Fluid Dots", "Soft orbiting liquid-glass dots"),
    WAVE("Siri Wave", "Multi-strand animated chromatic waveform"),
}

enum class AssistantAnimationPreset(val label: String, val subtitle: String) {
    EXPO_SIRI("Expo Siri AI (Default)", "Bottom-weighted luminous liquid glass fill + traveling aurora perimeter glow"),
    SIRI_27("Siri 27 Fluid & Wave", "Orbiting fluid metaball dots morphing into spectral wave ribbons"),
    IOS9_WAVE("iOS 9 Multi-Wave", "Classic symmetric attenuated multi-curve SiriWave envelopes"),
}

enum class AssistantLanguage(
    val id: String,
    val label: String,
    val whisperCode: String,
    val speechRecognizerTag: String,
) {
    AUTO("auto", "Auto (All Languages)", "auto", "en-IN"),
    ENGLISH("en", "English", "en", "en-US"),
    HINDI("hi", "Hindi · हिन्दी", "hi", "hi-IN"),
    URDU("ur", "Urdu · اردو", "ur", "ur-PK"),
    SPANISH("es", "Español", "es", "es-ES"),
    PORTUGUESE("pt", "Português", "pt", "pt-BR"),
    ARABIC("ar", "Arabic · العربية", "ar", "ar-SA"),
    FRENCH("fr", "Français", "fr", "fr-FR"),
    GERMAN("de", "Deutsch", "de", "de-DE"),
    RUSSIAN("ru", "Русский", "ru", "ru-RU"),
    ITALIAN("it", "Italiano", "it", "it-IT"),
    JAPANESE("ja", "日本語", "ja", "ja-JP"),
    KOREAN("ko", "한국어", "ko", "ko-KR");

    companion object {
        fun fromId(raw: String?): AssistantLanguage =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

enum class AssistantSpeechEngine(val label: String, val subtitle: String) {
    AUTOMATIC(
        "Automatic",
        "Uses your API key if set, otherwise device speech recognition with automatic offline fallback",
    ),
    OFFLINE_ONLY(
        "Offline only",
        "Never sends audio or text to any server",
    ),
    USE_API_KEY(
        "Use my API key",
        "Always transcribes speech with your saved recognition key",
    );

    companion object {
        fun migrateLegacy(raw: String?, hasApiKey: Boolean): AssistantSpeechEngine = when (raw?.uppercase()) {
            "OFFLINE_ONLY", "ON_DEVICE_MODEL" -> OFFLINE_ONLY
            "USE_API_KEY", "GROQ_WHISPER", "OPENAI_STT", "GEMINI_STT" ->
                if (hasApiKey) USE_API_KEY else AUTOMATIC
            else -> AUTOMATIC
        }
    }
}

enum class CarMicSource(val id: String, val label: String, val subtitle: String) {
    AUTO(
        "auto",
        "Auto",
        "Uses car Bluetooth mic when available during commands, otherwise phone mic",
    ),
    PHONE_MIC(
        "phone",
        "Phone mic",
        "Always uses the phone microphone with acoustic echo cancellation",
    ),
    CAR_BLUETOOTH(
        "bluetooth",
        "Car Bluetooth mic",
        "Opens car Bluetooth SCO mic during commands, falling back to phone mic if unavailable",
    );

    companion object {
        fun fromId(raw: String?): CarMicSource =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

enum class OfflineAsrTier(
    val id: String,
    val label: String,
    val subtitle: String,
    val repo: String,
    val approxSizeLabel: String,
    val isWhisperGgml: Boolean = true,
    val ggmlFilename: String = "",
) {
    WHISPER_SMALL_Q5(
        id = "whisper_small_q5",
        label = "Whisper Small Q5 (~181 MB · Optional)",
        subtitle = "Sharp accuracy in Hindi, English, Portuguese, French & Spanish when offline",
        repo = "ggerganov/whisper.cpp",
        approxSizeLabel = "181 MB",
        isWhisperGgml = true,
        ggmlFilename = "ggml-small-q5_1.bin",
    ),
    WHISPER_BASE_Q5(
        id = "whisper_base_q5",
        label = "Whisper Base Q5 (~57 MB · Light)",
        subtitle = "Lightweight multilingual Whisper for phones with limited storage",
        repo = "ggerganov/whisper.cpp",
        approxSizeLabel = "57 MB",
        isWhisperGgml = true,
        ggmlFilename = "ggml-base-q5_1.bin",
    );

    companion object {
        fun fromId(raw: String?): OfflineAsrTier =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: WHISPER_SMALL_Q5
    }
}

/**
 * 5 curated, human-like voice presets supporting both Female & Male voices across languages.
 */
enum class VioVoicePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val pitch: Float,
    val rate: Float,
) {
    LUNA(
        "luna",
        "Luna (Default — Warm & Natural)",
        "Confirmed neural/network device voice with natural tone & per-language switching",
        1.00f,
        1.00f,
    ),
    VIRA(
        "vira",
        "Vira (Soft & Calm)",
        "Deeper, calmer cadence for relaxed responses",
        0.86f,
        0.90f,
    ),
    NOVA(
        "nova",
        "Nova (Bright & Energetic)",
        "Crisper, higher-energy upbeat delivery",
        1.16f,
        1.10f,
    ),
    ARIA(
        "aria",
        "Aria (Offline Neural · Supertonic 3 / Kokoro)",
        "Uses downloaded Supertonic 3 (OpenRAIL-M) or Kokoro / Piper neural pack, else device voice",
        1.05f,
        1.03f,
    ),
    CUSTOM_API(
        "custom_api",
        "Custom API Voice",
        "Uses your optional ElevenLabs, OpenAI, Gemini, or Fish Audio key",
        1.00f,
        1.00f,
    );

    companion object {
        fun fromId(raw: String?): VioVoicePreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) } ?: LUNA
    }
}

enum class AssistantTtsProvider(val label: String) {
    LUNA("Luna · Warm & Natural (Default)"),
    VIRA("Vira · Soft & Calm"),
    NOVA("Nova · Bright & Energetic"),
    ARIA("Aria · Expressive Multilingual"),
    BYOK_VOICE("Custom API Voice");

    companion object {
        fun fromPreset(preset: VioVoicePreset): AssistantTtsProvider = when (preset) {
            VioVoicePreset.LUNA -> LUNA
            VioVoicePreset.VIRA -> VIRA
            VioVoicePreset.NOVA -> NOVA
            VioVoicePreset.ARIA -> ARIA
            VioVoicePreset.CUSTOM_API -> BYOK_VOICE
        }

        fun toPreset(provider: AssistantTtsProvider): VioVoicePreset = when (provider) {
            LUNA -> VioVoicePreset.LUNA
            VIRA -> VioVoicePreset.VIRA
            NOVA -> VioVoicePreset.NOVA
            ARIA -> VioVoicePreset.ARIA
            BYOK_VOICE -> VioVoicePreset.CUSTOM_API
        }
    }
}

object VioVoiceCatalog {
    val openAiVoices = listOf(
        "nova", "shimmer", "marin", "cedar", "coral", "sage",
        "alloy", "ash", "ballad", "echo", "verse", "onyx", "fable",
    )
    val geminiVoices = listOf(
        "Kore", "Aoede", "Leda", "Zephyr", "Sulafat",
        "Puck", "Charon", "Fenrir", "Orus", "Enceladus",
    )

    fun defaultOpenAiForGender(gender: VoiceGender): String =
        if (gender == VoiceGender.MALE) "onyx" else "nova"

    fun defaultGeminiForGender(gender: VoiceGender): String =
        if (gender == VoiceGender.MALE) "Charon" else "Aoede"
}

enum class ByokTtsService(val label: String) {
    OPENAI("OpenAI TTS"),
    GEMINI("Gemini Voice"),
    ELEVENLABS("ElevenLabs"),
    FISH_AUDIO("Fish Audio"),
}

enum class AssistantPhase {
    DISABLED,
    IDLE,
    ARMED_HANDS_FREE,
    LISTENING,
    TRANSCRIBING,
    THINKING,
    CONFIRMED,
    ERROR,
}

sealed interface AssistantIntent {
    data class PlayQuery(val query: String, val kind: String = "song") : AssistantIntent
    data object PlayLikedSongs : AssistantIntent
    data object Pause : AssistantIntent
    data object Resume : AssistantIntent
    data object NextTrack : AssistantIntent
    data object PreviousTrack : AssistantIntent
    data class SeekRelativeSeconds(val deltaSeconds: Int) : AssistantIntent
    data object LikeCurrent : AssistantIntent
    data class ToggleShuffle(val enable: Boolean? = null) : AssistantIntent
    data class SetVolumePercent(val percent: Int) : AssistantIntent
    data class AdjustVolumePercent(val deltaPercent: Int) : AssistantIntent
    data class ToggleKaraoke(val enable: Boolean? = null) : AssistantIntent
    data class SetSleepTimerMinutes(val minutes: Int) : AssistantIntent
    data object SetSleepTimerAfterTrack : AssistantIntent
    data object CancelSleepTimer : AssistantIntent
    data class AddToQueue(val query: String) : AssistantIntent
    data class PlayNext(val query: String) : AssistantIntent
    data object AddCurrentToQueue : AssistantIntent
    data class ToggleVideoMode(val enable: Boolean? = null) : AssistantIntent
    data object StartRadio : AssistantIntent
    data object UnmuteVolume : AssistantIntent
    data class AddToPlaylist(val playlistName: String) : AssistantIntent
    data class SetRepeatMode(val mode: String) : AssistantIntent
    data object DownloadCurrent : AssistantIntent
    data object OpenLyrics : AssistantIntent
    data object CurrentTime : AssistantIntent
    data object CurrentDate : AssistantIntent
    data class WeatherQuery(val location: String? = null) : AssistantIntent
    data object WhatIsPlaying : AssistantIntent
    data class SpeakReply(val text: String) : AssistantIntent
    data object Unknown : AssistantIntent
}

data class ModelDownloadStatus(
    val vadInstalled: Boolean = false,
    val kwsInstalled: Boolean = false,
    val asrInstalled: Boolean = false,
    val supertonicInstalled: Boolean = false,
    val kokoroInstalled: Boolean = false,
    val downloading: Boolean = false,
    val progress: Float = 0f,
    val detail: String? = null,
    val whisperDetail: String? = null,
    val ttsDownloading: Boolean = false,
    val ttsProgress: Float = 0f,
    val ttsDetail: String? = null,
)

data class AssistantSongChoice(
    val title: String,
    val artist: String,
    val score: Float,
    val reason: String,
    val songId: String = "",
)

data class AssistantUiState(
    val betaEnabled: Boolean = false,
    val wakeWord: WakeWord = WakeWord.VIO,
    val handsFreeEnabled: Boolean = false,
    val micMuted: Boolean = false,
    val keepListeningMinimized: Boolean = false,
    val continuousConversation: Boolean = true,
    val foregroundAllowed: Boolean = false,
    val carConnected: Boolean = false,
    val carMicSource: CarMicSource = CarMicSource.AUTO,
    val buttonStyle: AssistantButtonStyle = AssistantButtonStyle.EXPO_ORB,
    val animationPreset: AssistantAnimationPreset = AssistantAnimationPreset.EXPO_SIRI,
    val speechEngine: AssistantSpeechEngine = AssistantSpeechEngine.AUTOMATIC,
    val phase: AssistantPhase = AssistantPhase.IDLE,
    val overlayVisible: Boolean = false,
    val transcript: String = "",
    val statusText: String = "Listening...",
    val errorDetail: String? = null,
    val audioLevel: Float = 0f,
    val quotaRemaining: String? = null,
    val rateLimitRetrySeconds: Int = 0,
    val speakResponses: Boolean = true,
    val voicePreset: VioVoicePreset = VioVoicePreset.LUNA,
    val llmFallbackEnabled: Boolean = true,
    val vadModelReady: Boolean = false,
    val asrModelReady: Boolean = false,
    val songChoices: List<AssistantSongChoice> = emptyList(),
    val wakeAsleep: Boolean = false,
    val needsOfflineModelDownload: Boolean = false,
    val batterySaverPopupMessage: String? = null,
) {
    val activeGlowVisible: Boolean
        get() = overlayVisible || phase == AssistantPhase.LISTENING ||
            phase == AssistantPhase.TRANSCRIBING ||
            phase == AssistantPhase.THINKING ||
            phase == AssistantPhase.CONFIRMED
}

object WakeWordMatcher {
    private val punctuationRegex = Regex("[^\\p{L}\\p{N}\\s]")
    // Strictly "Hey" (never "Hi", never bare single-word wake names during hands-free listening).
    private val greetingPrefixes = setOf("hey", "हे")
    private val calibrationStopWords = setOf(
        "play", "playing", "my", "liked", "song", "songs", "music", "what", "whats", "is",
        "right", "now", "skip", "to", "the", "next", "please", "bajao", "chalao", "sunao",
        "hey", "he", "and", "in", "on", "for",
    )

    private fun allAliases(wakeWord: WakeWord, extraAliases: Set<String>): List<String> {
        val learned = extraAliases.ifEmpty { AssistantSettingsStore.learnedAliasesFor(wakeWord) }
        return if (learned.isEmpty()) wakeWord.phoneticAliases else (wakeWord.phoneticAliases + learned).distinct()
    }

    private val commonChatterRejects = setOf(
        "the", "a", "an", "that", "this", "there", "here", "what", "when", "where", "who", "why", "how",
        "are", "you", "your", "i", "am", "is", "was", "were", "will", "would", "can", "could", "have", "has",
        "yes", "yeah", "yea", "nah", "nope", "not", "just", "only", "very", "well", "good", "bad", "fine",
        "vo", "woh", "wo", "kya", "hai", "hain", "tha", "thi", "the", "ho", "haan", "nahi", "na", "ka", "ke", "ki",
        "se", "ko", "me", "mein", "par", "pe", "aur", "bhi", "toh", "to", "ab", "abhi", "kar", "karo", "raha",
        "talking", "saying", "speaking", "hello", "sorry", "thanks", "thank", "please", "bro", "dude", "man", "hi",
    )

    fun isPlausibleLearnedAlias(token: String, wakeWord: WakeWord): Boolean {
        val tok = token.trim().lowercase().replace(punctuationRegex, "")
        if (tok.length !in 3..14) return false
        if (tok in commonChatterRejects || tok in lyricConfusableWords || tok in calibrationStopWords || tok in greetingPrefixes) {
            return false
        }
        val exact = wakeWord.displayName.lowercase()
        if (tok == exact) return false
        if (tok in wakeWord.phoneticAliases) return true
        val tokSkel = phoneticSkeleton(tok)
        val exactSkel = phoneticSkeleton(exact)
        if (tokSkel == exactSkel) return true
        val firstMatch = tok.first() == exact.first() ||
            (exact.startsWith("v") && (tok.startsWith("b") || tok.startsWith("f") || tok.startsWith("w"))) ||
            (exact.startsWith("k") && tok.startsWith("c"))
        return firstMatch && editDistanceOneOrZero(tok, exact, minLen = 3)
    }

    fun extractLearnedAliases(heardTranscript: String, wakeWord: WakeWord): Set<String> {
        val clean = heardTranscript.lowercase().replace(punctuationRegex, " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return emptySet()
        val tokens = clean.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptySet()

        val firstAnchorIdx = tokens.indexOfFirst { it in calibrationStopWords && it !in greetingPrefixes }
        val searchEnd = if (firstAnchorIdx in 1..4) firstAnchorIdx else minOf(tokens.size, 3)
        val out = LinkedHashSet<String>()
        for (i in 0 until searchEnd) {
            val tok = tokens[i]
            if (isPlausibleLearnedAlias(tok, wakeWord)) {
                out += tok
            }
        }
        return out
    }

    private fun editDistanceOneOrZero(a: String, b: String, minLen: Int = 4): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1 || minOf(la, lb) < minLen) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < la && j < lb) {
            if (a[i] == b[j]) {
                i++; j++
            } else {
                edits++
                if (edits > 1) return false
                when {
                    la > lb -> i++
                    lb > la -> j++
                    else -> { i++; j++ }
                }
            }
        }
        return edits + (la - i) + (lb - j) <= 1
    }

    /** Requires strictly two-word `"Hey <WakeName>"` (never single-word wake calls or `"Hi"`). */
    fun matchesWakePhrase(
        transcript: String,
        wakeWord: WakeWord,
        extraAliases: Set<String> = emptySet(),
    ): Boolean {
        val clean = transcript.lowercase().replace(punctuationRegex, " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return false
        val tokens = clean.split(" ").filter { it.isNotBlank() }
        val aliases = allAliases(wakeWord, extraAliases)
        val exact = wakeWord.displayName.lowercase()
        for (i in 0 until (tokens.size - 1)) {
            if (tokens[i] in greetingPrefixes && (tokens[i + 1] in aliases || editDistanceOneOrZero(tokens[i + 1], exact, minLen = 3))) {
                return true
            }
        }
        val fused = setOf("hey$exact", "he$exact") + aliases.map { "hey$it" }
        return tokens.any { it in fused }
    }

    private fun phoneticSkeleton(word: String): String {
        val w = word.lowercase()
            .replace("ph", "f")
            .replace("ee", "i")
            .replace("ea", "i")
            .replace("ie", "i")
            .replace("oo", "u")
        val sb = StringBuilder(w.length)
        for (ch in w) {
            val mapped = when (ch) {
                'b', 'w', 'f' -> 'v'
                'c', 'q' -> 'k'
                'y' -> 'i'
                'h' -> continue
                else -> ch
            }
            if (sb.isEmpty() || sb.last() != mapped) sb.append(mapped)
        }
        return sb.toString()
    }

    private val lyricConfusableWords = setOf(
        "view", "via", "bio", "leo", "theo", "mio", "gio", "noah", "nora", "sky", "guy",
        "una", "era", "hira", "mira", "trio", "ky", "veo", "you", "your", "yeah", "yea",
        "two", "to", "too", "do", "go", "so", "no", "know", "new", "now", "we", "me", "be", "he", "she",
    )

    /**
     * Strict two-word `"Hey [WakeName]"` hands-free matcher guarding against song vocals & casual speech.
     */
    fun matchesStrictStage1Wake(
        transcript: String,
        wakeWord: WakeWord,
        extraAliases: Set<String> = emptySet(),
        strictMusicMode: Boolean = false,
    ): Boolean {
        val clean = transcript.lowercase().replace(punctuationRegex, " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return false
        val tokens = clean.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false
        if (tokens.size > 6) return false
        if (!strictMusicMode && tokens.size > 5) return false
        val exactName = wakeWord.displayName.lowercase()
        val learnedAliases = extraAliases.ifEmpty { AssistantSettingsStore.learnedAliasesFor(wakeWord) }
        val aliases = allAliases(wakeWord, extraAliases)
        val exactSkel = phoneticSkeleton(exactName)

        val strictGreetedExtras: Set<String> = when (wakeWord) {
            WakeWord.VIO -> setOf("vyo", "veo", "veeo", "viyo", "veeoh")
            WakeWord.VIRA -> setOf("vera", "veera", "viera", "viraa")
            WakeWord.LUNA -> setOf("loona", "lunas", "luna's")
            WakeWord.NOVA -> setOf("novah", "nova's")
            WakeWord.LUCA -> setOf("luka", "lucas", "luka's", "luca's")
            WakeWord.RIO -> setOf("reo", "riyo", "rio's")
            WakeWord.KAI -> setOf("kye", "cai", "kai's")
            WakeWord.NICO -> setOf("niko", "nikko", "nicko", "neeko", "nico's")
        }

        fun matchesExactOrAlias(tok: String): Boolean {
            if (tok in commonChatterRejects) return false
            if (tok == exactName || (tok in learnedAliases && isPlausibleLearnedAlias(tok, wakeWord))) return true
            if (strictMusicMode && tok in lyricConfusableWords) return false
            return tok in aliases
        }

        fun matchesGreetedToken(tok: String): Boolean {
            if (tok in commonChatterRejects) return false
            if (tok == exactName || (tok in learnedAliases && isPlausibleLearnedAlias(tok, wakeWord)) || tok in strictGreetedExtras) return true
            if (strictMusicMode || tokens.size >= 4) return false
            if (tok in aliases) return true
            if (tok !in lyricConfusableWords && editDistanceOneOrZero(tok, exactName)) return true
            return tok.length >= 3 && tok !in lyricConfusableWords && phoneticSkeleton(tok) == exactSkel
        }

        val fusedGreetedSet: Set<String> = (greetingPrefixes + "he").flatMap { p ->
            (aliases + exactName).map { a -> "$p$a" }
        }.toSet()
        val scanLimit = if (strictMusicMode) (tokens.size - 1) else minOf(tokens.size - 1, 3)
        for (i in 0 until scanLimit) {
            if (tokens[i] in greetingPrefixes && matchesGreetedToken(tokens[i + 1])) {
                return true
            }
            val joinedPrefixName = tokens[i] + tokens[i + 1]
            if (tokens[i] in greetingPrefixes && (joinedPrefixName in strictGreetedExtras || matchesExactOrAlias(joinedPrefixName))) {
                return true
            }
            if (i + 2 < tokens.size && tokens[i] in greetingPrefixes) {
                val twoTokName = tokens[i + 1] + tokens[i + 2]
                if (matchesExactOrAlias(twoTokName) || twoTokName in strictGreetedExtras) {
                    return true
                }
            }
        }
        val checkLimit = if (strictMusicMode) tokens.size else minOf(tokens.size, 3)
        for (i in 0 until checkLimit) {
            if (tokens[i] in fusedGreetedSet) return true
        }
        if (tokens.size == 2 && (tokens[0] + tokens[1]) in fusedGreetedSet) {
            return true
        }
        return false
    }

    fun stripWakeGreeting(
        transcript: String,
        wakeWord: WakeWord,
        extraAliases: Set<String> = emptySet(),
    ): String {
        val text = transcript.trim()
        if (text.isEmpty()) return ""
        val aliasesPattern = allAliases(wakeWord, extraAliases).joinToString("|") { Regex.escape(it) }
        val leadingFull = Regex(
            "^\\s*(?:(?:hey|he|हे)[,\\s]+)?(?:$aliasesPattern)[,:.!?।\\s]*",
            RegexOption.IGNORE_CASE,
        )
        return leadingFull.replaceFirst(text, "").trim()
    }
}
