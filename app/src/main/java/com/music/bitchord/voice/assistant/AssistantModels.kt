package com.music.bitchord.voice.assistant

/**
 * 2-voice pairing across the 8 user-selectable wake names:
 * Female / Soft names map to 1 curated Female voice; Male names map to 1 curated Male voice.
 */
enum class VoiceGender { FEMALE, MALE }

enum class WakeWord(
    val displayName: String,
    val gender: VoiceGender,
    val phoneticAliases: List<String>,
) {
    VIO("Vio", VoiceGender.FEMALE, listOf("vio", "veo", "veeo", "vyo", "vo", "hevio", "वियो", "विओ", "वीओ")),
    VIRA("Vira", VoiceGender.FEMALE, listOf("vira", "vera", "veera", "viera", "viraa", "वीरा", "विरा")),
    LUNA("Luna", VoiceGender.FEMALE, listOf("luna", "loona", "luna's", "लूना", "ल्यूना")),
    NOVA("Nova", VoiceGender.FEMALE, listOf("nova", "novah", "नोवा")),
    LUCA("Luca", VoiceGender.MALE, listOf("luca", "luka", "लूका", "लुका")),
    RIO("Rio", VoiceGender.MALE, listOf("rio", "reo", "रियो")),
    KAI("Kai", VoiceGender.MALE, listOf("kai", "kye", "काई", "काय")),
    NICO("Nico", VoiceGender.MALE, listOf("nico", "niko", "nikko", "nicko", "neeko", "निको", "नीको"));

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
    AUTO("auto", "Auto (All Languages)", "auto", "auto"),
    ENGLISH("en", "English", "en", "en-US"),
    HINDI("hi", "Hindi · हिन्दी", "hi", "hi-IN"),
    URDU("ur", "Urdu · اردو", "ur", "ur-PK"),
    SPANISH("es", "Español", "es", "es-ES"),
    PORTUGUESE("pt", "Português", "pt", "pt-PT"),
    ARABIC("ar", "Arabic · العربية", "ar", "ar-SA"),
    FRENCH("fr", "Français", "fr", "fr-FR");

    companion object {
        fun fromId(raw: String?): AssistantLanguage =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

enum class AssistantSpeechEngine(val label: String, val subtitle: String) {
    SMART_AUTO("Automatic (Default)", "Downloaded Whisper/Moonshine on phone first, then Cloud (Groq/OpenAI/Gemini) or Device Speech"),
    ON_DEVICE_MODEL("Whisper / Offline Model", "100% offline speech recognition using your optionally downloaded Whisper/Moonshine model"),
    GROQ_WHISPER("Groq (Cloud · large-v3-turbo)", "Fast cloud multilingual Whisper using your Groq key"),
    OPENAI_STT("OpenAI (Cloud · whisper-1)", "Cloud OpenAI speech transcription using your OpenAI key"),
    GEMINI_STT("Gemini (Cloud · Audio)", "Multimodal Gemini audio recognition using your Gemini key"),
    SYSTEM_SPEECH("Device Speech Recognition", "Android built-in multilingual recognizer (works without heavy downloads)"),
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
        label = "Whisper Small Q5 (~181 MB · Recommended)",
        subtitle = "Best phone balance: sharp accuracy in Hindi, English, Portuguese, French & Spanish without crashing",
        repo = "ggerganov/whisper.cpp",
        approxSizeLabel = "181 MB",
        isWhisperGgml = true,
        ggmlFilename = "ggml-small-q5_1.bin",
    ),
    WHISPER_BASE_Q5(
        id = "whisper_base_q5",
        label = "Whisper Base Q5 (~57 MB · Light)",
        subtitle = "Ultra-lightweight multilingual Whisper for phones with limited storage",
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

enum class AssistantTtsProvider(val label: String) {
    FREE_NEURAL("Natural Multilingual (Free · No Key)"),
    PIPER_LOCAL("Piper Offline Neural Voices (187+ Catalog)"),
    SYSTEM("Device System TTS (Android)"),
    BYOK_VOICE("Custom API Key Voice (OpenAI / Gemini / 11Labs / Fish)"),
}

enum class PiperVoiceOption(
    val id: String,
    val label: String,
    val gender: VoiceGender,
    val repoPath: String,
) {
    AMY_FEMALE("en_US-hfc_female-medium", "HFC Female (Preloaded Default)", VoiceGender.FEMALE, "en/en_US/hfc_female/medium/en_US-hfc_female-medium.onnx"),
    LESSAC_FEMALE("en_US-lessac-medium", "Lessac (US Female)", VoiceGender.FEMALE, "en/en_US/lessac/medium/en_US-lessac-medium.onnx"),
    KRISTIN_FEMALE("hi_IN-priyamvada-medium", "Priyamvada (Hindi Female)", VoiceGender.FEMALE, "hi/hi_IN/priyamvada/medium/hi_IN-priyamvada-medium.onnx"),
    RYAN_MALE("en_US-ryan-medium", "Ryan (US Male)", VoiceGender.MALE, "en/en_US/ryan/medium/en_US-ryan-medium.onnx"),
    BRYCE_MALE("en_US-bryce-medium", "Bryce (US Male)", VoiceGender.MALE, "en/en_US/bryce/medium/en_US-bryce-medium.onnx"),
    JOHN_MALE("hi_IN-pratham-medium", "Pratham (Hindi Male)", VoiceGender.MALE, "hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx");

    companion object {
        fun fromId(raw: String?, fallbackGender: VoiceGender = VoiceGender.FEMALE): PiperVoiceOption {
            val match = entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
            if (match != null) return match
            return if (fallbackGender == VoiceGender.FEMALE) AMY_FEMALE else RYAN_MALE
        }

        fun defaultForGender(gender: VoiceGender): PiperVoiceOption =
            if (gender == VoiceGender.FEMALE) AMY_FEMALE else RYAN_MALE
    }
}

object VioVoiceCatalog {
    val freeCloudVoices = listOf(
        FreeCloudVoice("en-US", "US Neutral (en-US)", VoiceGender.FEMALE),
        FreeCloudVoice("en-IN", "Indian English (en-IN)", VoiceGender.FEMALE),
        FreeCloudVoice("en-GB", "UK Expressive (en-GB)", VoiceGender.FEMALE),
        FreeCloudVoice("hi", "Hindi / Hinglish (hi-IN)", VoiceGender.FEMALE),
        FreeCloudVoice("ur", "Urdu (ur-PK)", VoiceGender.FEMALE),
        FreeCloudVoice("es", "Spanish · Español (es)", VoiceGender.FEMALE),
        FreeCloudVoice("pt", "Portuguese · Português (pt)", VoiceGender.FEMALE),
        FreeCloudVoice("ar", "Arabic · العربية (ar)", VoiceGender.MALE),
        FreeCloudVoice("fr", "French · Français (fr)", VoiceGender.FEMALE),
        FreeCloudVoice("en-AU", "Australian Warm (en-AU)", VoiceGender.MALE),
    )
    val openAiVoices = listOf(
        "marin", "cedar", "coral", "sage", "shimmer", "alloy",
        "ash", "ballad", "echo", "verse", "nova", "onyx", "fable",
    )
    val geminiVoices = listOf(
        "Kore", "Aoede", "Leda", "Zephyr", "Sulafat",
        "Puck", "Charon", "Fenrir", "Orus", "Enceladus",
    )

    fun defaultFreeCloudForGender(gender: VoiceGender): String =
        if (gender == VoiceGender.FEMALE) "en-US" else "en-AU"

    fun defaultOpenAiForGender(gender: VoiceGender): String =
        if (gender == VoiceGender.FEMALE) "marin" else "onyx"

    fun defaultGeminiForGender(gender: VoiceGender): String =
        if (gender == VoiceGender.FEMALE) "Sulafat" else "Puck"
}

data class FreeCloudVoice(val id: String, val label: String, val gender: VoiceGender)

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
    data class ToggleKaraoke(val enable: Boolean? = null) : AssistantIntent
    data class SetSleepTimerMinutes(val minutes: Int) : AssistantIntent
    data object SetSleepTimerAfterTrack : AssistantIntent
    data object CancelSleepTimer : AssistantIntent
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
    val asrInstalled: Boolean = false,
    val piperFemaleInstalled: Boolean = false,
    val piperMaleInstalled: Boolean = false,
    val installedPiperIds: Set<String> = emptySet(),
    val downloading: Boolean = false,
    val progress: Float = 0f,
    val detail: String? = null,
    val whisperDetail: String? = null,
    val piperDetail: String? = null,
)

data class AssistantUiState(
    val betaEnabled: Boolean = false,
    val wakeWord: WakeWord = WakeWord.VIO,
    val handsFreeEnabled: Boolean = false,
    val keepListeningMinimized: Boolean = false,
    val continuousConversation: Boolean = true,
    val foregroundAllowed: Boolean = false,
    val buttonStyle: AssistantButtonStyle = AssistantButtonStyle.EXPO_ORB,
    val animationPreset: AssistantAnimationPreset = AssistantAnimationPreset.EXPO_SIRI,
    val speechEngine: AssistantSpeechEngine = AssistantSpeechEngine.SMART_AUTO,
    val phase: AssistantPhase = AssistantPhase.IDLE,
    val overlayVisible: Boolean = false,
    val transcript: String = "",
    val statusText: String = "Listening...",
    val errorDetail: String? = null,
    val audioLevel: Float = 0f,
    val quotaRemaining: String? = null,
    val rateLimitRetrySeconds: Int = 0,
    val speakResponses: Boolean = true,
    val ttsProvider: AssistantTtsProvider = AssistantTtsProvider.FREE_NEURAL,
    val llmFallbackEnabled: Boolean = true,
    val vadModelReady: Boolean = false,
    val asrModelReady: Boolean = false,
) {
    val activeGlowVisible: Boolean
        get() = overlayVisible || phase == AssistantPhase.LISTENING ||
            phase == AssistantPhase.TRANSCRIBING ||
            phase == AssistantPhase.THINKING ||
            phase == AssistantPhase.CONFIRMED
}

object WakeWordMatcher {
    private val punctuationRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val greetingPrefixes = setOf("hey", "hi", "high", "hello", "ok", "okay", "yo", "हे", "हाय", "हेलो", "ओके")
    private val calibrationStopWords = setOf(
        "play", "playing", "my", "liked", "song", "songs", "music", "what", "whats", "is",
        "right", "now", "skip", "to", "the", "next", "please", "bajao", "chalao", "sunao",
        "hey", "hi", "high", "hello", "ok", "okay", "yo", "he", "and", "in", "on", "for",
    )

    private fun allAliases(wakeWord: WakeWord, extraAliases: Set<String>): List<String> {
        val learned = extraAliases.ifEmpty { AssistantSettingsStore.learnedAliasesFor(wakeWord) }
        return if (learned.isEmpty()) wakeWord.phoneticAliases else (wakeWord.phoneticAliases + learned).distinct()
    }

    /**
     * Extracts how the user's speech engine actually transcribes `<WakeWord>` during
     * onboarding calibration phrases (`"Hey Vira, play my liked songs"` etc.) so future
     * wake recognition adapts to the user's accent & microphone characteristics.
     */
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
            if (tok in greetingPrefixes || tok in calibrationStopWords) continue
            if (tok.length in 2..14 && tok != wakeWord.displayName.lowercase()) {
                out += tok
            }
        }
        return out
    }

    private fun editDistanceOneOrZero(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1 || minOf(la, lb) < 3) return false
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

    fun matchesWakePhrase(
        transcript: String,
        wakeWord: WakeWord,
        extraAliases: Set<String> = emptySet(),
    ): Boolean {
        val clean = transcript.lowercase().replace(punctuationRegex, " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return false
        val tokens = clean.split(" ")
        val aliases = allAliases(wakeWord, extraAliases)
        if (tokens.firstOrNull()?.let { t -> t in aliases || editDistanceOneOrZero(t, wakeWord.displayName.lowercase()) } == true) return true
        for (i in 0 until (tokens.size - 1)) {
            if (tokens[i] in greetingPrefixes && (tokens[i + 1] in aliases || editDistanceOneOrZero(tokens[i + 1], wakeWord.displayName.lowercase()))) {
                return true
            }
        }
        return false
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
     * Strict Stage-1 hands-free matcher guarding against song-lyric and conversational false triggers:
     * - Never matches fuzzy 3-letter words buried in long speech/lyrics (`tokens.size > 4`).
     * - During active music playback (`strictMusicMode = true`), excludes common English/Spanish lyric words
     *   (`"view"`, `"via"`, `"bio"`, `"leo"`, `"sky"`, `"veo"` alone) so song vocals don't false-trigger,
     *   while still scanning the entire sliding window for genuine `"Hey <Name>"` / `"<Name>"` calls.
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
        val exactName = wakeWord.displayName.lowercase()
        val learnedAliases = extraAliases.ifEmpty { AssistantSettingsStore.learnedAliasesFor(wakeWord) }
        val aliases = allAliases(wakeWord, extraAliases)
        val exactSkel = phoneticSkeleton(exactName)

        val strictGreetedExtras: Set<String> = when (wakeWord) {
            WakeWord.VIO -> setOf("vo", "vyo", "veo", "veeo", "viyo", "veeoh", "biyo", "fiyo")
            WakeWord.VIRA -> setOf("vera", "veera", "viera", "viraa")
            WakeWord.LUNA -> setOf("loona", "lunas", "luna's")
            WakeWord.NOVA -> setOf("novah", "nova's")
            WakeWord.LUCA -> setOf("luka", "lucas", "luka's", "luca's")
            WakeWord.RIO -> setOf("reo", "rio's")
            WakeWord.KAI -> setOf("kye", "cai", "kai's")
            WakeWord.NICO -> setOf("niko", "nikko", "nicko", "neeko", "nico's")
        }
        val looseGreetedExtras: Set<String> = when (wakeWord) {
            WakeWord.VIO -> setOf("view", "via", "bio", "leo", "theo", "mio", "gio")
            WakeWord.VIRA -> setOf("era", "hira", "mira")
            WakeWord.LUNA -> setOf("una")
            WakeWord.NOVA -> setOf("noah", "nora")
            WakeWord.LUCA -> emptySet()
            WakeWord.RIO -> setOf("leo", "trio")
            WakeWord.KAI -> setOf("ky", "sky", "guy")
            WakeWord.NICO -> emptySet()
        }

        fun matchesExactOrAlias(tok: String): Boolean {
            if (tok == exactName || tok in learnedAliases) return true
            if (strictMusicMode && tok in lyricConfusableWords) return false
            return tok in aliases
        }

        fun matchesGreetedToken(tok: String): Boolean {
            if (tok == exactName || tok in learnedAliases || tok in strictGreetedExtras) return true
            if (strictMusicMode && tok in lyricConfusableWords) return false
            if (tok in aliases) return true
            if (!strictMusicMode && tok in looseGreetedExtras) return true
            if (!strictMusicMode && editDistanceOneOrZero(tok, exactName)) return true
            return tok.length >= 3 && phoneticSkeleton(tok) == exactSkel && (!strictMusicMode || tok !in lyricConfusableWords)
        }

        // Direct standalone call without greeting ("Vio", "Vio?", "Vio pause", "Vio next song"):
        if (tokens.size <= 3 && matchesExactOrAlias(tokens[0])) {
            return true
        }
        if (strictMusicMode && tokens.size <= 4 && tokens.any { it == exactName || (it in learnedAliases && it !in lyricConfusableWords) }) {
            return true
        }
        if (tokens.size in 2..3 && matchesExactOrAlias(tokens[0] + tokens[1])) {
            return true
        }

        // Greeted call ("Hey Vio ...", or "[song word] hey vio" inside sliding music chunks):
        val scanLimit = if (strictMusicMode) (tokens.size - 1) else minOf(tokens.size - 1, 2)
        for (i in 0 until scanLimit) {
            if (tokens[i] in greetingPrefixes && matchesGreetedToken(tokens[i + 1])) {
                return true
            }
            val joinedPrefixName = tokens[i] + tokens[i + 1]
            if (tokens[i] in greetingPrefixes && matchesExactOrAlias(joinedPrefixName)) {
                return true
            }
            if (i + 2 < tokens.size && tokens[i] in greetingPrefixes) {
                val twoTokName = tokens[i + 1] + tokens[i + 2]
                if (matchesExactOrAlias(twoTokName) || twoTokName in strictGreetedExtras) {
                    return true
                }
            }
        }
        if (tokens.size <= 2 && matchesExactOrAlias(tokens.joinToString(""))) {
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
            "^\\s*(?:(?:hey|hi|high|hello|ok|okay|yo|हे|हाय|हेलो|ओके)[,\\s]+)?(?:$aliasesPattern)[,:.!?।\\s]*",
            RegexOption.IGNORE_CASE,
        )
        return leadingFull.replaceFirst(text, "").trim()
    }
}
