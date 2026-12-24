package com.music.bitchord.voice.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ResolvedAssistantResult(
    val intent: AssistantIntent,
    val customReply: String? = null,
)

/**
 * Deterministic local parser for music & utility commands first; falls back to WacOS-style
 * conversational AI (Groq / Gemini / OpenAI) with live context, multi-turn memory, and
 * `@command` + natural spoken replies across all languages.
 */
object IntentResolver {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile
    private var groqChatCooldownUntilMs: Long = 0L

    private val realPlayWords = setOf(
        "play", "plays", "played", "playing", "player", "players", "playlist", "playlists",
        "playback", "playbill", "playboy", "playdate", "playful", "playfully", "playfulness",
        "playground", "playgrounds", "playhouse", "playmate", "playmates", "playoff", "playoffs",
        "playpen", "playroom", "playset", "playsuit", "plaything", "playthings", "playtime",
        "playwright", "playwrights", "playability", "playable",
    )

    private fun normalizeMergedWhisperWords(input: String): String {
        val exactCompounds = mapOf(
            "playsomething" to "play something",
            "playsong" to "play song",
            "playsongs" to "play songs",
            "playmusic" to "play music",
            "playliked" to "play liked",
            "skipsong" to "skip song",
            "skipthis" to "skip this",
            "nextsong" to "next song",
            "pausemusic" to "pause music",
            "pausesong" to "pause song",
            "stopmusic" to "stop music",
            "resumemusic" to "resume music",
            "likesong" to "like song",
        )
        return input.split(Regex("\\s+")).joinToString(" ") { tok ->
            val low = tok.lowercase()
            exactCompounds[low] ?: when {
                low.startsWith("play") && low.length >= 9 && low !in realPlayWords && tok.drop(4).all { it.isLetter() } ->
                    "play " + tok.drop(4)
                else -> tok
            }
        }
    }

    private val barePlayLeadWords = setOf(
        "play", "paly", "plai", "प्ले", "प्लेय", "पले", "प्लाय",
        "bajao", "chalao", "sunao", "lagao", "बजाओ", "चलाओ", "सुनाओ", "बजाइए", "चलाइए", "सुनाइए",
        "toca", "reproduce", "pon", "joue", "mets",
    )

    private val nonMusicPlayIdioms = setOf(
        "games", "a game", "game", "around", "along", "fair", "safe", "it safe",
        "it cool", "dumb", "dead", "hard to get", "with me", "with fire", "hooky",
        "by ear", "the fool", "a role", "a part", "sports", "football", "cricket",
        "shayari", "shairi", "sher", "kavita", "poem", "story", "kahani", "joke", "chutkula", "kissa",
    )

    private val blockedBareSongQueries = setOf(
        "play", "paly", "plai", "resume", "continue", "pause", "stop",
        "प्ले", "प्लेय", "पले", "प्लाय", "बजाओ", "चलाओ", "सुनाओ",
    )

    fun isBarePlayLeadCommand(rawTranscript: String, wakeWord: WakeWord): Boolean {
        val cleaned = normalizeMergedWhisperWords(
            WakeWordMatcher.stripWakeGreeting(rawTranscript, wakeWord)
                .trim()
                .trimEnd('.', '!', '?', ',', ':', ';', '।', '-', ' '),
        ).lowercase()
        return cleaned in barePlayLeadWords
    }

    fun startsWithPlayLead(text: String): Boolean {
        val first = text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.trimEnd(',', ':', '.', '-', '!', '?').orEmpty()
        return first in barePlayLeadWords
    }

    /**
     * Extracts possible song+artist queries when the recognizer misheard `"play"` as
     * `"please"`, `"plasi"`, or `"see"` (e.g. `"please see Anna by the Maria's"` or
     * `"plasi Anna by the Maria"`). Returns non-empty ONLY when an artist structure
     * (`by/from <artist>` or a known artist tail) is present; caller must also enforce
     * strict song + artist matching on candidates.
     */
    fun extractMisheardPlayCandidates(
        rawTranscript: String,
        wakeWord: WakeWord,
        candidateArtists: List<String> = emptyList(),
    ): List<String> {
        val cleaned = normalizeMergedWhisperWords(
            WakeWordMatcher.stripWakeGreeting(rawTranscript, wakeWord)
                .trim()
                .trimEnd('.', '!', '?', ',', ':', ';', '।', '-', ' '),
        ).replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return emptyList()
        val m = Regex("^(please|plasi|plasy|see)\\s+(.+)$", RegexOption.IGNORE_CASE).find(cleaned)
            ?: return emptyList()
        val prefix = m.groupValues[1].lowercase()
        val rest = m.groupValues[2].trim()
        if (rest.length < 4) return emptyList()

        val rawCandidates = buildList {
            when (prefix) {
                "please" -> {
                    add(rest)
                    val afterSee = rest.replaceFirst(Regex("^see\\s+", RegexOption.IGNORE_CASE), "").trim()
                    if (afterSee.isNotBlank() && afterSee != rest) add(afterSee)
                }
                "plasi", "plasy" -> {
                    add("si $rest")
                    add(rest)
                }
                "see" -> {
                    add(cleaned) // keeps "see Anna" intact for phonetic match to "Sienna"
                    add(rest)
                }
            }
        }.distinct()

        return rawCandidates.filter { cand ->
            val parsed = FuzzySongMatcher.parseTitleAndArtist(cand, candidateArtists)
            parsed.titlePart.length >= 2 && parsed.artistPart.length >= 2
        }
    }

    fun parseLocal(rawTranscript: String, wakeWord: WakeWord): AssistantIntent {
        val cmd = parseCommandOnly(rawTranscript, wakeWord)
        if (cmd != AssistantIntent.Unknown) return cmd
        return parseOfflineChatFallback(rawTranscript, wakeWord)
    }

    private fun normalizeSpokenNumbers(input: String): String {
        val numberMap = mapOf(
            "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4",
            "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
            "ten" to "10", "eleven" to "11", "twelve" to "12", "thirteen" to "13",
            "fourteen" to "14", "fifteen" to "15", "sixteen" to "16", "seventeen" to "17",
            "eighteen" to "18", "nineteen" to "19", "twenty" to "20", "thirty" to "30",
            "forty" to "40", "fifty" to "50", "sixty" to "60", "seventy" to "70",
            "eighty" to "80", "ninety" to "90", "hundred" to "100", "half an hour" to "30 minutes",
        )
        var text = input
        numberMap.forEach { (word, digit) ->
            if (word.contains(' ')) {
                text = text.replace(Regex("\\b${Regex.escape(word)}\\b", RegexOption.IGNORE_CASE), digit)
            }
        }
        val tokens = text.split(Regex("\\s+")).toMutableList()
        val tens = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90)
        val ones = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9)
        val out = ArrayList<String>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val cur = tokens[i].lowercase()
            val tVal = tens[cur]
            if (tVal != null && i + 1 < tokens.size) {
                val oVal = ones[tokens[i + 1].lowercase()]
                if (oVal != null) {
                    out += (tVal + oVal).toString()
                    i += 2
                    continue
                }
            }
            out += numberMap[cur] ?: tokens[i]
            i++
        }
        return out.joinToString(" ")
    }

    fun parseCommandOnly(rawTranscript: String, wakeWord: WakeWord): AssistantIntent {
        val cleaned = normalizeSpokenNumbers(
            normalizeMergedWhisperWords(
                WakeWordMatcher.stripWakeGreeting(rawTranscript, wakeWord)
                    .trim()
                    .trimEnd('.', '!', '?', ',', ':', ';', '।', '-', ' '),
            ),
        )
        if (cleaned.isEmpty()) return AssistantIntent.Unknown
        val lower = cleaned.lowercase()

        when {
            Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:pause|stop)(?:\\s+(?:the|this))?(?:\\s+(?:song|track|music|playback|playing))?$").matches(lower) ||
                lower in setOf("pausa", "pausa la música", "pon pausa", "detener", "pare", "pausa a música", "mets en pause", "mets la musique en pause", "pause la musique", "pausiere", "pausiere die musik", "musik pausieren", "пауза", "поставь на паузу", "поставь музыку на паузу", "توقف", "أوقف الموسيقى", "روکو", "ruko", "roko", "band karo", "gaana roko", "gana roko", "रुको", "रोको", "बंद करो", "गाना रोको", "गाना बंद करो", "ferma", "pausa la musica", "一時停止", "일시정지") ->
                return AssistantIntent.Pause
            Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+|i\\s+asked\\s+you\\s+to\\s+)?(?:(?:resume|continue)(?:\\s+(?:playing\\s+)?(?:the|this|current))?(?:\\s+(?:song|track|music|playback))?|play\\s+(?:the\\s+|this\\s+)?(?:current|paused|same)(?:\\s+(?:song|track|music))?|play\\s+(?:the|this)\\s+(?:song|track|music|playback))$").matches(lower) ||
                lower in setOf("continua", "continúa", "reanuda", "seguir", "continúe", "reprendre", "continue la musique", "weiterspielen", "fortsetzen", "продолжи", "продолжить", "استمر", "أكمل", "chalu karo", "शुरू करो", "riprendi", "再開", "재생") ->
                return AssistantIntent.Resume
            Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:(?:play|go\\s+to|move\\s+to|change\\s+to)\\s+(?:the\\s+)?)?(?:skip|next)(?:\\s+(?:this|the|to\\s+(?:the\\s+)?next))?(?:\\s+(?:song|track|one|music))?(?:\\s+please)?$").matches(lower) ||
                lower in setOf("play next", "play the next", "play next song", "play the next song", "play next track", "change song", "change this song", "siguiente", "siguiente canción", "salta a la siguiente canción", "próxima", "proxima", "próxima música", "pula para a próxima música", "suivant", "chanson suivante", "passe au titre suivant", "nächster song", "nächste", "spiele den nächsten song", "дальше", "следующая песня", "включи следующую песню", "التالي", "الأغنية التالية", "اگلا گانا", "agla", "agla gana", "agla gaana", "next karo", "skip karo", "gaana change karo", "अगला", "अगला गाना", "गाना बदलो", "स्किप करो", "नेक्स्ट", "prossima", "次へ", "다음 곡") ->
                return AssistantIntent.NextTrack
            Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:(?:play|go\\s+to)\\s+(?:the\\s+)?)?(?:previous|prev|back|go\\s+back|last)(?:\\s+(?:this|the|to\\s+(?:the\\s+)?previous))?(?:\\s+(?:song|track|one))?(?:\\s+please)?$").matches(lower) ||
                lower in setOf("play previous", "play previous song", "play the previous song", "last song", "previous one", "anterior", "canción anterior", "música anterior", "précédent", "precedent", "chanson précédente", "vorheriger song", "zurück", "назад", "предыдущая песня", "السابق", "پچھلا گانا", "pichla", "pichla gana", "pichla gaana", "पिछला", "पिछला गाना", "precedente", "前へ", "이전 곡") ->
                return AssistantIntent.PreviousTrack
            Regex("^(?:please\\s+)?(?:like|love|favorite|favourite|save)(?:\\s+(?:this|the|current))?(?:\\s+(?:song|track|music))?(?:\\s+to\\s+favorites)?$").matches(lower) ||
                lower in setOf("add to favorites", "add to liked", "me gusta", "añadir a favoritos", "gostei", "curtir", "j'aime", "ajouter aux favoris", "gefällt mir", "нравится", "в любимые", "إعجاب", "like karo", "लाइक करो", "पसंद करो", "सेव करो") ->
                return AssistantIntent.LikeCurrent
            lower.contains("open lyrics") || lower.contains("show lyrics") || lower.contains("show me the lyrics") || lower == "lyrics" ||
                lower in setOf("letra", "letras", "paroles", "songtext", "текст песни", "كلمات الأغنية", "testo", "歌詞", "가사") ->
                return AssistantIntent.OpenLyrics
            lower in setOf("shuffle", "shuffle on", "turn on shuffle", "enable shuffle", "turn shuffle on", "shuffle songs", "shuffle music", "shuffle my music", "shuffle my playlist", "modo aleatorio", "aleatorio", "ordre aléatoire", "aléatoire", "zufallswiedergabe", "перемешать", "عشوائي") ->
                return AssistantIntent.ToggleShuffle(true)
            lower in setOf("shuffle off", "turn off shuffle", "disable shuffle", "turn shuffle off", "stop shuffle", "desactivar aleatorio", "désactiver aléatoire", "отключить перемешивание") ->
                return AssistantIntent.ToggleShuffle(false)
            lower == "karaoke" || lower == "karaoke on" || lower == "turn on karaoke" || lower == "enable karaoke" || lower == "turn karaoke on" ->
                return AssistantIntent.ToggleKaraoke(true)
            lower == "karaoke off" || lower == "turn off karaoke" || lower == "disable karaoke" || lower == "turn karaoke off" ->
                return AssistantIntent.ToggleKaraoke(false)
            // Switch to audio-only / turn off video mode (EN / HI / ES / PT / FR)
            lower in setOf(
                "convert to audio", "convert back to audio", "convert the song to audio", "convert this song to audio",
                "switch to audio", "switch back to audio", "audio only", "audio mode", "music only", "music mode",
                "turn off video", "close video", "stop video", "disable video",
                "audio mein badlo", "sirf audio", "video band karo", "ऑडियो में बदलो", "सिर्फ ऑडियो", "वीडियो बंद करो",
                "cambiar a audio", "solo audio", "modo audio", "quitar video", "cerrar video",
                "mudar para áudio", "mudar para audio", "apenas áudio", "modo áudio", "fechar vídeo",
                "passer en audio", "audio uniquement", "mode audio", "fermer la vidéo",
            ) ->
                return AssistantIntent.ToggleVideoMode(false)
            // Convert / switch to video mode (EN / HI / ES / PT / FR)
            Regex("^(?:please\\s+|can\\s+you\\s+)?(?:convert|switch|change|turn)(?:\\s+(?:this|the)\\s+(?:song|track|music))?\\s+(?:into|to|2)\\s+video(?:\\s+mode|\\s+version)?$").matches(lower) ||
                lower in setOf(
                    "video mode", "video version", "video on", "turn on video", "enable video", "open video",
                    "play video", "play the video", "play video version", "play as video", "show video", "show music video",
                    "video chalao", "video mein badlo", "video me badlo", "वीडियो चलाओ", "वीडियो में बदलो", "वीडियो दिखाओ",
                    "convertir a video", "cambiar a video", "modo video", "pon el video", "ver video", "poner en video",
                    "converter para vídeo", "converter para video", "mudar para vídeo", "modo vídeo", "ver vídeo", "colocar vídeo",
                    "convertir en vidéo", "passer en vidéo", "mettre en vidéo", "mode vidéo", "afficher la vidéo", "regarder la vidéo",
                ) ->
                return AssistantIntent.ToggleVideoMode(true)
            // Start song radio / station (EN / HI / ES / PT / FR)
            Regex("^(?:please\\s+|can\\s+you\\s+)?(?:start|play|open|create|make|begin|launch)\\s+(?:a\\s+|the\\s+)?(?:song\\s+)?radio(?:\\s+(?:for|of|on|from)\\s+(?:this|the\\s+current)\\s+(?:song|track|music|one))?$").matches(lower) ||
                lower in setOf(
                    "start radio", "start radio for this", "radio for this song", "song radio", "play this song radio",
                    "radio chalao", "is gaane ka radio chalao", "is gane ka radio chalao", "रेडियो चलाओ", "इस गाने का रेडियो चलाओ",
                    "iniciar radio", "empezar radio", "pon la radio", "radio de esta canción", "iniciar la radio",
                    "iniciar rádio", "iniciar radio", "tocar rádio", "rádio desta música", "começar rádio",
                    "lancer la radio", "démarrer la radio", "mets la radio", "radio de cette chanson",
                ) ->
                return AssistantIntent.StartRadio
            lower.contains("what time") || lower.contains("what's the time") || lower.contains("whats the time") ||
                lower == "time" || lower.contains("current time") || lower.contains("kitne baje") || lower.contains("samay kya") ||
                lower.contains("कितने बजे") || lower.contains("समय क्या") ||
                lower.contains("qué hora") || lower.contains("que hora") || lower.contains("que horas") ||
                lower.contains("quelle heure") || lower.contains("wie spät") || lower.contains("который час") ||
                lower.contains("كم الساعة") || lower.contains("che ora") || lower.contains("今何時") || lower.contains("몇 시") ->
                return AssistantIntent.CurrentTime
            lower.contains("what's the date") || lower.contains("whats the date") || lower.contains("today's date") ||
                lower.contains("what day is it") || lower.contains("what day is today") || lower.contains("आज की तारीख") ||
                lower.contains("qué fecha") || lower.contains("qué día es") || lower.contains("quel jour sommes") ||
                lower.contains("welches datum") || lower.contains("какое сегодня число") || lower.contains("ما التاريخ") ->
                return AssistantIntent.CurrentDate
            lower.contains("what song") || lower.contains("what is playing") || lower.contains("what's playing") ||
                lower.contains("कौन सा गाना") || lower.contains("qué canción está") || lower.contains("que música está") ||
                lower.contains("quelle chanson") || lower.contains("welcher song") || lower.contains("что играет") ||
                lower.contains("ما هذه الأغنية") ->
                return AssistantIntent.WhatIsPlaying
            Regex("^(?:please\\s+|can\\s+you\\s+)?(?:play|put\\s+on)\\s+(?:something|anything|some\\s+music|music|songs|something\\s+nice|something\\s+good|a\\s+song)$").matches(lower) ->
                return AssistantIntent.PlayQuery("trending songs", "song")
            Regex("^(?:please\\s+|zara\\s+)?(?:kuch|koi)\\s+(?:achha\\s+|accha\\s+)?(?:gaana\\s+|gana\\s+)?(?:bajao|chalao|play\\s+karo|sunao)$").matches(lower) ||
                lower in setOf("कुछ बजाओ", "कुछ अच्छा बजाओ", "कोई अच्छा गाना बजाओ") ->
                return AssistantIntent.PlayQuery("trending Hindi songs", "song")
            Regex("^(?:mere\\s+liye\\s+|मेरे\\s+लिए\\s+)?(?:koi\\s+|ek\\s+|achha\\s+|कोई\\s+|एक\\s+|अच्छा\\s+)?(?:gaana|gana|song|गाना)\\s*(?:play\\s+karogi|play\\s+karoge|play\\s+kar\\s+do|play\\s+karo|bajao|baja\\s+do|chalao|chala\\s+do|sunao|suna\\s+do|lagao|laga\\s+do|प्ले\\s+करोगी|प्ले\\s+करोगे|प्ले\\s+करो|प्ले\\s+कर\\s+दो|बजाओ|बजा\\s+दो|चलाओ|चला\\s+दो|सुनाओ|सुना\\s+दो|लगाओ)?$").matches(lower) ->
                return AssistantIntent.PlayQuery("trending Hindi songs", "song")
            Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:play|put\\s+on|listen\\s+to|bajao|chalao|toca|reproduce|pon|joue|mets|spiele|включи|поставь|شغل|बजाओ|चलाओ)?\\s*(?:my\\s+|mis\\s+|minhas\\s+|mes\\s+|meine\\s+|мои\\s+|mere\\s+|मेरे\\s+)?(?:liked\\s+songs|liked\\s+music|liked\\s+tracks|favorite\\s+songs|favorites|favourites|canciones\\s+favoritas|músicas\\s+curtidas|titres\\s+likés|chansons\\s+aimées|lieblingssongs|любимые\\s+треки|أغاني\\s+المفضلة|پسندیدہ\\s+گانے|pasandida\\s+gane|पसंदीदा\\s+गाने)\\s*(?:बजाओ|चलाओ)?$").matches(lower) ->
                return AssistantIntent.PlayLikedSongs
        }

        Regex("(?:(?:fast\\s+)?forward|skip(?:\\s+ahead|\\s+forward)?|jump(?:\\s+ahead|\\s+forward)?|move\\s+(?:ahead|forward)|seek(?:\\s+ahead|\\s+forward)?|aage(?:\\s+badhao|\\s+karo)?|adelant[ae]r?|avanç(?:a|ar)|avance[zr]?)\\s*(?:by\\s+|for\\s+|de\\s+)?(\\d{1,4})\\s*(m|min|mins|minute|minutes|minutos|minuto|sec|secs|second|seconds|segundos|secondes|s\\b|मिनट|सेकंड)").find(lower)?.let { m ->
            val amt = m.groupValues[1].toIntOrNull() ?: 10
            val sec = if (m.groupValues[2].startsWith("m") || m.groupValues[2] == "मिनट") amt * 60 else amt
            return AssistantIntent.SeekRelativeSeconds(sec.coerceIn(1, 3600))
        }
        Regex("(\\d{1,4})\\s*(m|min|mins|minute|minutes|sec|secs|second|seconds|s\\b|मिनट|सेकंड)\\s*(?:of\\s+the\\s+(?:song|track)|in\\s+the\\s+(?:song|track))?\\s*(?:ahead|forward|skip|aage(?:\\s+badhao|\\s+karo)?|आगे\\s+बढ़ाओ|आगे\\s+करो)").find(lower)?.let { m ->
            val amt = m.groupValues[1].toIntOrNull() ?: 10
            val sec = if (m.groupValues[2].startsWith("m") || m.groupValues[2] == "मिनट") amt * 60 else amt
            return AssistantIntent.SeekRelativeSeconds(sec.coerceIn(1, 3600))
        }
        Regex("(?:rewind|skip\\s+back(?:ward)?|jump\\s+back(?:ward)?|move\\s+back(?:ward)?|go\\s+back(?:ward)?|back|piche(?:\\s+karo)?|retroced[ae]r?|recule[zr]?|voltar?)\\s*(?:by\\s+|for\\s+|de\\s+)?(\\d{1,4})\\s*(m|min|mins|minute|minutes|minutos|minuto|sec|secs|second|seconds|segundos|secondes|s\\b|मिनट|सेकंड)").find(lower)?.let { m ->
            val amt = m.groupValues[1].toIntOrNull() ?: 10
            val sec = if (m.groupValues[2].startsWith("m") || m.groupValues[2] == "मिनट") amt * 60 else amt
            return AssistantIntent.SeekRelativeSeconds(-sec.coerceIn(1, 3600))
        }
        Regex("(\\d{1,4})\\s*(m|min|mins|minute|minutes|sec|secs|second|seconds|s\\b|मिनट|सेकंड)\\s*(?:back|backward|rewind|piche(?:\\s+karo)?|पीछे\\s+करो)").find(lower)?.let { m ->
            val amt = m.groupValues[1].toIntOrNull() ?: 10
            val sec = if (m.groupValues[2].startsWith("m") || m.groupValues[2] == "मिनट") amt * 60 else amt
            return AssistantIntent.SeekRelativeSeconds(-sec.coerceIn(1, 3600))
        }
        Regex("^(\\d{1,3})\\s*(?:sec|secs|second|seconds|segundos|secondes|सेकंड)$").find(lower)?.let { m ->
            val sec = (m.groupValues[1].toIntOrNull() ?: 10).coerceIn(1, 300)
            return AssistantIntent.SeekRelativeSeconds(sec)
        }
        if (lower in setOf("captain second", "captain seconds", "cap 10 second", "cap 10 seconds", "kept in seconds")) {
            return AssistantIntent.SeekRelativeSeconds(10)
        }
        if (lower in setOf("skip ahead", "skip forward", "fast forward", "forward", "seek forward", "aage badhao", "आगे बढ़ाओ")) {
            return AssistantIntent.SeekRelativeSeconds(10)
        }
        if (lower in setOf("rewind", "skip back", "skip backward", "go backward", "piche karo", "पीछे करो")) {
            return AssistantIntent.SeekRelativeSeconds(-10)
        }
        if (lower in setOf(
                "restart", "restart song", "restart this song", "restart the song",
                "play from start", "play from the start", "play from beginning", "play from the beginning",
                "start over", "start again", "start this song again", "replay", "replay song", "replay this song", "replay the song",
                "play this song again", "play the song again", "play song again", "play it again", "play again",
                "dobara bajao", "phir se bajao", "fir se bajao", "dobara chalao", "दोबारा बजाओ", "फिर से बजाओ",
                "reiniciar", "recomeçar", "recommencer", "neu starten", "сначала",
            )
        ) {
            return AssistantIntent.SeekRelativeSeconds(-36_000)
        }
        Regex("(?:set\\s+(?:the\\s+)?|make\\s+(?:the\\s+)?|keep\\s+(?:the\\s+)?|put\\s+(?:the\\s+)?|change\\s+(?:the\\s+)?|turn\\s+(?:the\\s+)?|pon\\s+(?:el\\s+)?|coloca\\s+(?:o\\s+)?|coloque\\s+(?:o\\s+)?|mets\\s+(?:le\\s+)?)?(?:volume|volumen|volúmen|le\\s+volume|lautstärke|громкость|awaz|आवाज़)\\s*(?:to|at|on|a|al|em|à|auf|на|ko|को)?\\s*(\\d{1,3})\\s*(?:%|percent|per\\s+cent|por\\s+ciento|porcento|pour\\s+cent|प्रतिशत)?(?:\\s*(?:karo|करो|do|दो))?$").find(lower)?.let { m ->
            return AssistantIntent.SetVolumePercent((m.groupValues[1].toIntOrNull() ?: 50).coerceIn(0, 100))
        }
        Regex("^(\\d{1,3})\\s*(?:%|percent|per\\s+cent|por\\s+ciento)\\s+(?:of\\s+)?volume$").find(lower)?.let { m ->
            return AssistantIntent.SetVolumePercent((m.groupValues[1].toIntOrNull() ?: 50).coerceIn(0, 100))
        }
        if (lower in setOf("full volume", "volume full", "set volume to full", "set volume full", "make volume full", "max volume", "maximum volume", "volume max", "volume maximum", "set volume to max", "set volume to maximum", "awaz full karo", "आवाज़ फुल करो", "फुल वॉल्यूम", "volumen máximo", "volumen al máximo", "volume máximo", "volume au maximum", "mets le volume au maximum")) {
            return AssistantIntent.SetVolumePercent(100)
        }
        if (lower in setOf("half volume", "volume half", "set volume to half", "set volume half", "make volume half", "aadha volume", "आधा वॉल्यूम", "volumen a la mitad", "mitad de volumen", "metade do volume", "volume pela metade", "volume à moitié", "moitié du volume")) {
            return AssistantIntent.SetVolumePercent(50)
        }
        if (lower in setOf("unmute", "unmute volume", "unmute audio", "unmute sound", "turn sound back on", "turn on sound", "restore volume", "awaz kholo", "म्यूट हटाओ", "आवाज़ खोलो", "quitar silencio", "activar sonido", "desmutar", "ativar som", "tirar do mudo", "réactiver le son", "remets le son")) {
            return AssistantIntent.UnmuteVolume
        }
        if (lower in setOf("mute", "mute volume", "mute audio", "mute sound", "volume zero", "silencio", "silenciar", "mudo", "mutar", "muet", "couper le son", "stumm", "без звука", "चुप करो", "म्यूट करो")) return AssistantIntent.SetVolumePercent(0)
        if (lower in setOf("volume up", "turn up volume", "turn up the volume", "increase volume", "increase the volume", "raise volume", "raise the volume", "turn it up", "louder", "awaz badhao", "आवाज़ बढ़ाओ", "sube el volumen", "subir volumen", "más alto", "aumentar volume", "aumenta o volume", "mais alto", "monte le volume", "augmente le volume", "plus fort", "lauter", "громче")) {
            return AssistantIntent.AdjustVolumePercent(15)
        }
        if (lower in setOf("volume down", "turn down volume", "turn down the volume", "decrease volume", "decrease the volume", "lower volume", "lower the volume", "turn it down", "quieter", "awaz kam karo", "आवाज़ कम करो", "baja el volumen", "bajar volumen", "más bajo", "diminuir volume", "diminui o volume", "mais baixo", "baisse le volume", "moins fort", "leiser", "тише")) {
            return AssistantIntent.AdjustVolumePercent(-15)
        }

        // Repeat / Loop commands (EN / HI / ES / PT / FR)
        when {
            lower in setOf("repeat off", "turn off repeat", "turn repeat off", "disable repeat", "stop repeat", "stop repeating", "stop looping", "loop off", "turn off loop", "repeat band karo", "रिपीट बंद करो", "desactivar repetición", "sin repetir", "desativar repetição", "désactiver la répétition", "répétition désactivée") ->
                return AssistantIntent.SetRepeatMode("off")
            lower in setOf("repeat one", "repeat this song", "repeat song", "repeat the song", "play this song on repeat", "loop this song", "loop song", "loop on", "repeat on", "repeat", "enable repeat", "turn on repeat", "turn repeat on", "is gaane ko repeat karo", "गाना रिपीट करो", "repetir", "repetir canción", "repetir esta canción", "repetir música", "repetir esta música", "répéter", "répéter cette chanson", "wiederholen", "повтор") ->
                return AssistantIntent.SetRepeatMode("one")
            lower in setOf("repeat all", "repeat queue", "repeat playlist", "repeat the playlist", "loop playlist", "loop all", "repetir todo", "repetir lista", "repetir tudo", "tout répéter", "répéter la playlist") ->
                return AssistantIntent.SetRepeatMode("all")
        }

        // Add current song to queue (before generic AddToQueue)
        if (lower in setOf(
                "add this to queue", "add this to the queue", "add this song to queue", "add this song to the queue",
                "add current song to queue", "add the current song to queue", "add the current song to the queue",
                "queue this", "queue this song", "is gaane ko queue mein add karo", "इस गाने को क्यू में जोड़ो",
                "agrega esta canción a la cola", "añade esta canción a la cola", "añadir esta canción a la cola",
                "adicionar esta música à fila", "colocar esta música na fila", "ajoute cette chanson à la file", "ajouter cette chanson à la file",
            )
        ) {
            return AssistantIntent.AddCurrentToQueue
        }

        // Add specific song to queue (EN / HI / ES / PT / FR)
        Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:add|put)\\s+(.+?)\\s+(?:to|in|into|on)\\s+(?:the\\s+|my\\s+)?queue$", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return AssistantIntent.AddToQueue(target)
        }
        Regex("^(?:please\\s+|can\\s+you\\s+)?queue(?:\\s+up)?\\s+(.+)$", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return AssistantIntent.AddToQueue(target)
        }
        Regex("^(?:please\\s+|por\\s+favor\\s+|s'il\\s+te\\s+pla[îi]t\\s+)?(?:agrega|añade|añadir|pon|adiciona|adicionar|coloca|coloque|ajoute|ajouter|mets)\\s+(.+?)\\s+(?:a\\s+la\\s+cola|en\\s+(?:la\\s+)?cola|à\\s+fila|na\\s+fila|à\\s+la\\s+file(?:\\s+d'attente)?|en\\s+file(?:\\s+d'attente)?)$", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return AssistantIntent.AddToQueue(target)
        }
        Regex("^(.+?)\\s+(?:ko|को)\\s+queue\\s+(?:mein|में)\\s+(?:add\\s+karo|daal\\s+do|जोड़ो)$", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return AssistantIntent.AddToQueue(target)
        }

        // Play specific song next (while keeping bare "play next" / "play the next song" as NextTrack above)
        Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:play|put|reproduce|toca|joue|mets)\\s+(.+?)\\s+(?:up\\s+next|next|después|depois|ensuite)$", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty() && target.lowercase() !in setOf("the", "this", "a", "my", "song", "track")) {
                return AssistantIntent.PlayNext(target)
            }
        }

        // Sleep timer commands (natural multilingual phrasing included)
        if (lower in setOf("cancel sleep timer", "cancel timer", "cancel the sleep timer", "turn off sleep timer", "turn off the sleep timer", "stop sleep timer", "disable sleep timer", "clear sleep timer", "sleep timer off", "sleep timer band karo", "स्लीप टाइमर बंद करो", "cancela el temporizador", "cancelar timer", "annule le minuteur", "timer stoppen", "отмени таймер")) {
            return AssistantIntent.CancelSleepTimer
        }
        if (lower in setOf("stop after this song", "sleep after this song", "pause after this song", "stop after current track", "stop after this track")) {
            return AssistantIntent.SetSleepTimerAfterTrack
        }
        Regex("(?:(?:set|start|turn\\s+on|put|enable|create)\\s+(?:a\\s+|the\\s+)?sleep\\s+timer|(?:set|start)\\s+(?:a\\s+)?timer|sleep\\s+timer|sleep|pon\\s+(?:un\\s+)?temporizador|define\\s+(?:um\\s+)?timer|mets\\s+(?:un\\s+)?minuteur|stelle\\s+(?:einen\\s+)?(?:sleep-?)?timer|поставь\\s+таймер(?:\\s+сна)?|مؤقت\\s+النوم|stop\\s+(?:music|playing)?|pause\\s+(?:music|playing)?)\\s*(?:for\\s+|of\\s+|in\\s+|after\\s+|to\\s+|on\\s+|de\\s+|pour\\s+|für\\s+|на\\s+|لـ\\s+)?(\\d{1,3})\\s*(h|hr|hrs|hour|hours|m|min|mins|minute|minutes|minutos|minuten|минут|минуты|घंटे|मिनट)?").find(lower)?.let { m ->
            val num = m.groupValues[1].toIntOrNull() ?: 30
            val unit = m.groupValues[2]
            val mins = if (unit.startsWith("h") || unit == "घंटे") num * 60 else num
            return AssistantIntent.SetSleepTimerMinutes(mins.coerceIn(1, 720))
        }
        Regex("(?:set\\s+(?:a\\s+|the\\s+)?)?(\\d{1,3})[-\\s]+(h|hr|hrs|hour|hours|m|min|mins|minute|minutes|minutos|minuten|минут|मिनट)\\s+(?:sleep\\s+)?(?:timer|temporizador|minuteur|таймер)").find(lower)?.let { m ->
            val num = m.groupValues[1].toIntOrNull() ?: 30
            val mins = if (m.groupValues[2].startsWith("h")) num * 60 else num
            return AssistantIntent.SetSleepTimerMinutes(mins.coerceIn(1, 720))
        }
        Regex("(\\d{1,3})\\s*(?:min|mins|minute|minutes|मिनट)\\s+(?:ka\\s+|का\\s+)?sleep\\s+timer").find(lower)?.let { m ->
            val mins = (m.groupValues[1].toIntOrNull() ?: 30).coerceIn(1, 720)
            return AssistantIntent.SetSleepTimerMinutes(mins)
        }
        if (lower in setOf("sleep timer", "set sleep timer", "set a sleep timer", "turn on sleep timer", "enable sleep timer", "start sleep timer", "put a sleep timer")) {
            return AssistantIntent.SetSleepTimerMinutes(30)
        }

        // Download current song
        if (lower in setOf("download", "download this", "download this song", "download song", "download this track", "save this song offline", "save offline", "download current song", "is gaane ko download karo", "गाना डाउनलोड करो", "डाउनलोड करो")) {
            return AssistantIntent.DownloadCurrent
        }

        // Add current song to playlist
        Regex("^(?:please\\s+|can\\s+you\\s+)?(?:add|put|save)\\s+(?:this\\s+|the\\s+current\\s+)?(?:(?:song|track)\\s+)?(?:to|in|into)\\s+(?:my\\s+)?(?:playlist\\s+)?(.+)$", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            val pl = m.groupValues[1].replace(Regex("\\s+playlist$", RegexOption.IGNORE_CASE), "").trim()
            if (pl.isNotEmpty() && !pl.equals("favorites", ignoreCase = true) && !pl.equals("liked songs", ignoreCase = true)) {
                return AssistantIntent.AddToPlaylist(pl)
            }
        }
        Regex("^(?:is\\s+gaane\\s+ko\\s+|इस\\s+गाने\\s+को\\s+)?(.+?)\\s+(?:playlist\\s+)?(?:mein|में)\\s+(?:add|daal)\\s+(?:karo|do|करो|दो)$", RegexOption.IGNORE_CASE).find(cleaned)?.let { m ->
            val pl = m.groupValues[1].replace(Regex("\\s+playlist$", RegexOption.IGNORE_CASE), "").trim()
            if (pl.isNotEmpty()) return AssistantIntent.AddToPlaylist(pl)
        }

        // Explicit artist playback: `"play songs by Osho Jain"`, `"Osho Jain ke gane bajao"`, `"play artist ..."`
        val artistByMatch = Regex(
            "^(?:please\\s+|zara\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:play\\s+|put\\s+on\\s+|listen\\s+to\\s+|bajao\\s+|chalao\\s+|प्ले\\s+)?(?:(?:all|some|top|best)\\s+)?(?:songs|tracks|music|hits|gane|gaane|गाने)\\s+(?:by|of|from)\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (artistByMatch != null) {
            val target = artistByMatch.groupValues[1].trim()
            if (target.isNotEmpty()) return AssistantIntent.PlayQuery(target, "artist")
        }
        val artistPrefixMatch = Regex(
            "^(?:please\\s+|can\\s+you\\s+)?(?:play|put\\s+on|listen\\s+to|bajao|chalao|प्ले)\\s+artist\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (artistPrefixMatch != null) {
            val target = artistPrefixMatch.groupValues[1].trim()
            if (target.isNotEmpty()) return AssistantIntent.PlayQuery(target, "artist")
        }
        val hindiArtistMatch = Regex(
            "^(.+?)\\s+(?:ke|ka|ki|के|का|की)\\s+(?:songs|tracks|gane|gaane|hits|गाने|गीत)(?:\\s+(?:play\\s+karo|play\\s+kar\\s+do|bajao|chalao|sunao|baja\\s+do|chala\\s+do|बजाओ|चलाओ|सुनाओ|बजा\\s+दो|चला\\s+दो))?$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (hindiArtistMatch != null) {
            val target = hindiArtistMatch.groupValues[1]
                .replace(Regex("^(?:play|bajao|chalao|प्ले)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
            if (target.isNotEmpty() && !target.equals("my", ignoreCase = true) && !target.equals("liked", ignoreCase = true)) {
                return AssistantIntent.PlayQuery(target, "artist")
            }
        }

        // Playlist by specific artist: `"play workout playlist by The Weeknd"`, `"play a playlist by The Marias"`
        val playlistByArtistMatch = Regex(
            "^(?:please\\s+|zara\\s+|can\\s+you\\s+|could\\s+you\\s+)?(?:play|put\\s+on|listen\\s+to|open|start|bajao|chalao|प्ले|चलाओ)\\s+(?:a\\s+|an\\s+|the\\s+|some\\s+|my\\s+)?(?:(.+?)\\s+)?playlists?\\s+(?:by|of|from)\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (playlistByArtistMatch != null) {
            val plName = playlistByArtistMatch.groupValues[1].trim()
                .replace(Regex("^(?:a|an|the|some|my)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
            val artistName = playlistByArtistMatch.groupValues[2].trim()
            val combined = listOf(plName, artistName).filter { it.isNotBlank() }.joinToString(" ")
            if (combined.isNotEmpty()) return AssistantIntent.PlayQuery(combined, "playlist")
        }

        // Hindi/possessive playlist: `"The Marias ki playlist"`, `"The Weeknd's playlist"`
        val possessivePlaylistMatch = Regex(
            "^(?:please\\s+|zara\\s+)?(?:play\\s+|bajao\\s+|chalao\\s+|प्ले\\s+)?(.+?)(?:'s\\s+|\\s+(?:ki|ka|ke|की|का|के)\\s+)playlist(?:\\s+(?:bajao|chalao|play|बजाओ|चलाओ))?$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (possessivePlaylistMatch != null) {
            val target = possessivePlaylistMatch.groupValues[1]
                .replace(Regex("^(?:play|bajao|chalao|प्ले)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
            if (target.isNotEmpty() && !target.equals("my", ignoreCase = true)) {
                return AssistantIntent.PlayQuery(target, "playlist")
            }
        }

        // Explicit playlist prefix: `"play playlist Late Night Vibes"` or `"play my Chill playlist from my library"`
        val playlistPrefixMatch = Regex(
            "^(?:please\\s+|zara\\s+|can\\s+you\\s+)?(?:play|put\\s+on|listen\\s+to|open|start|bajao|chalao|toca|reproduce|joue|mets|प्ले|चलाओ)\\s+(?:a\\s+|an\\s+|the\\s+|some\\s+|my\\s+)?playlists?\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (playlistPrefixMatch != null) {
            val target = playlistPrefixMatch.groupValues[1]
                .replace(Regex("^(?:by|of|from|named|called)\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+(?:from|in)\\s+(?:my\\s+|the\\s+)?(?:library|offline\\s+playlists?|saved\\s+playlists?|downloads?)$", RegexOption.IGNORE_CASE), "")
                .trim()
            if (target.isNotEmpty()) return AssistantIntent.PlayQuery(target, "playlist")
        }

        // "<song/playlist> from <name> playlist": e.g. "play best from best playlist" -> playlist "best"
        val fromPlaylistMatch = Regex(
            "^(?:please\\s+|can\\s+you\\s+)?(?:play|put\\s+on|listen\\s+to|toca|reproduce|joue)\\s+.+?\\s+(?:from|in)\\s+(?:my\\s+|the\\s+)?(.+?)\\s+playlist$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (fromPlaylistMatch != null) {
            val plName = fromPlaylistMatch.groupValues[1].trim()
            if (plName.isNotEmpty()) return AssistantIntent.PlayQuery(plName, "playlist")
        }

        val playMatch = Regex(
            "^(?:please\\s+|just\\s+|now\\s+|ok\\s+|okay\\s+|yeah\\s+|zara\\s+|ek\\s+baar\\s+|can\\s+you\\s+|could\\s+you\\s+|i\\s+want\\s+to\\s+|por\\s+favor\\s+|s'il\\s+te\\s+pla[îi]t\\s+|bitte\\s+|пожалуйста\\s+|प्लीज\\s+|ज़रा\\s+)?(?:play\\s+kar\\s+do|play\\s+karo|play|paly|plai|put\\s+on|listen\\s+to|bajao|chalao|sunao|lagao|toca|tocar|reproduce|reproduz|pon|escuchar|joue|mets|écouter|spiele|spiel|включи|поставь|riproduci|metti|شغل|شغّل|ابدأ|ابدا|چلاؤ|بجاؤ|سناؤ|چلائیں|प्ले\\s+कर\\s+दो|प्ले\\s+करो|प्लेय|पले|प्लाय|प्ले|बजा\\s+दो|चला\\s+दो|लगा\\s+दो|सुना\\s+दो|बजाइए|चलाइए|लगाइए|सुनाइए|बजाओ|चलाओ|सुनाओ|लगाओ)(?:[,:\\-\\s]+|\\.\\s+)(.+)$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (playMatch != null) {
            val rawTarget = playMatch.groupValues[1]
                .replace(Regex("^(?:a|an|the|some)\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+(?:on|in)\\s+vetrowave$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+(?:please|now|right\\s+now)$", RegexOption.IGNORE_CASE), "")
                .trim()
            val normIdiom = rawTarget.lowercase()
            val isNonMusicIdiom = nonMusicPlayIdioms.any { idiom ->
                normIdiom == idiom || normIdiom.startsWith("$idiom ") || normIdiom.endsWith(" $idiom")
            }
            if (rawTarget.isNotEmpty() && !isNonMusicIdiom) {
                val lowerTarget = rawTarget.lowercase()
                if (lowerTarget in setOf("my liked songs", "liked songs", "liked music", "my favorite songs", "favorite songs", "favorites", "favourites", "पसंदीदा गाने")) {
                    return AssistantIntent.PlayLikedSongs
                }
                val kind = when {
                    rawTarget.endsWith(" album", ignoreCase = true) -> "album"
                    rawTarget.endsWith(" playlist", ignoreCase = true) -> "playlist"
                    rawTarget.endsWith(" songs", ignoreCase = true) || rawTarget.endsWith("'s songs", ignoreCase = true) -> "artist"
                    else -> "song"
                }
                val cleanTarget = rawTarget
                    .replace(Regex("^(?:my\\s+)?(?:song|gaana|gana|गाना|playlist|album)\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("^(?:a|an|the|some)\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("\\s+(?:playlist|album|song|gaana|gana|गाना)(?:\\s+(?:bajao|chalao|play|बजाओ|चलाओ))?$", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("(?:'s)?\\s+songs$", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifEmpty { rawTarget }
                return AssistantIntent.PlayQuery(cleanTarget, kind)
            }
        }
        val hindiSuffixMatch = Regex(
            "^(.+?)(?:[,\\s]+)(?:(?:song|gaana|gana|गाना)\\s+)?(?:baja\\s+do|chala\\s+do|laga\\s+do|suna\\s+do|play\\s+kar\\s+do|play\\s+karo|bajao|chalao|sunao|lagao|बजा\\s+दो|चला\\s+दो|लगा\\s+दो|सुना\\s+दो|प्ले\\s+कर\\s+दो|प्ले\\s+करो|प्ले|बजाइए|चलाइए|सुनाइए|बजाओ|चलाओ|सुनाओ|लगाओ)$",
            RegexOption.IGNORE_CASE,
        ).find(cleaned)
        if (hindiSuffixMatch != null) {
            val rawTarget = hindiSuffixMatch.groupValues[1].trim()
            val normSuffixIdiom = rawTarget.lowercase()
            val isNonMusicSuffixIdiom = nonMusicPlayIdioms.any { idiom ->
                normSuffixIdiom == idiom || normSuffixIdiom.startsWith("$idiom ") || normSuffixIdiom.endsWith(" $idiom")
            }
            if (!isNonMusicSuffixIdiom) {
                val kind = when {
                    rawTarget.endsWith(" playlist", ignoreCase = true) -> "playlist"
                    rawTarget.endsWith(" album", ignoreCase = true) -> "album"
                    else -> "song"
                }
                val target = rawTarget
                    .replace(Regex("\\s+(?:playlist|album|song|gaana|gana|गाना)$", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (target.isNotEmpty()) {
                    if (target.lowercase() in setOf("mere pasandida gane", "pasandida gane", "मेरे पसंदीदा गाने", "पसंदीदा गाने", "liked songs", "my liked songs")) {
                        return AssistantIntent.PlayLikedSongs
                    }
                    return AssistantIntent.PlayQuery(target, kind)
                }
            }
        }
        return AssistantIntent.Unknown
    }

    /**
     * Offline / zero-key conversational fallback when no LLM API key is available.
     * When a Groq / Gemini / OpenAI key IS configured, conversational prompts skip straight
     * to the LLM so replies are always fresh, varied, and context-aware like WacOS.
     */
    fun parseOfflineChatFallback(
        rawTranscript: String,
        wakeWord: WakeWord,
        userName: String? = null,
    ): AssistantIntent {
        val cleaned = normalizeMergedWhisperWords(
            WakeWordMatcher.stripWakeGreeting(rawTranscript, wakeWord).trim().trimEnd('.', '!', '?'),
        )
        if (cleaned.isEmpty()) return AssistantIntent.Unknown
        val lower = cleaned.lowercase()
        val safeName = userName?.trim()?.takeIf { it.isNotBlank() }
        val firstName = safeName?.substringBefore(' ')?.trim()?.takeIf { it.isNotBlank() } ?: safeName
        return when {
            lower in setOf(
                "what is my name", "what's my name", "whats my name", "do you know my name",
                "who am i", "tell me my name", "say my name",
            ) -> AssistantIntent.SpeakReply(
                if (safeName != null) "Your name is $safeName." else "You haven't entered your name yet.",
            )
            lower in setOf("mera naam kya hai", "मेरा नाम क्या है", "मेरा नाम बताओ", "मैं कौन हूँ") ->
                AssistantIntent.SpeakReply(
                    if (safeName != null) "आपका नाम $safeName है।" else "आपने अभी तक अपना नाम दर्ज नहीं किया है।",
                )
            lower in setOf("how are you", "how r u", "how are you doing", "how do you do", "how's it going", "hows it going") ->
                AssistantIntent.SpeakReply("I'm doing great and ready to help!")
            lower in setOf("how was your day", "hows your day", "how's your day", "how is your day", "did you have a good day") ->
                AssistantIntent.SpeakReply("It's been great, especially now that we're listening together!")
            lower in setOf("what do you like", "what are your favorite songs", "what music do you like") ->
                AssistantIntent.SpeakReply("I love discovering good music with you! Tell me any song or mood.")
            lower in setOf("tumhara din kaisa tha", "aapka din kaisa raha", "din kaisa tha") ->
                AssistantIntent.SpeakReply("Mera din badhiya raha! Aapka din kaisa raha?")
            lower in setOf("what's up", "whats up", "sup", "what is up") ->
                AssistantIntent.SpeakReply("All good here! Tell me what song you want or ask me anything.")
            lower in setOf("are you there", "you there", "are you listening", "are you awake", "hello you there") ->
                AssistantIntent.SpeakReply("I'm right here listening!")
            lower in setOf("tell me a joke", "say a joke", "joke") ->
                AssistantIntent.SpeakReply("Why did the singer climb a ladder? To reach the high notes!")
            lower in setOf("ek joke sunao", "joke sunao") ->
                AssistantIntent.SpeakReply("Gaana gaane wala seedhi kyon chadha? Kyunki high notes pakadne the!")
            lower in setOf("i love you", "love you") ->
                AssistantIntent.SpeakReply("Thank you! Ask me for your favorite music anytime.")
            lower in setOf("sorry", "i'm sorry", "im sorry", "i am sorry", "my bad", "apologies") ->
                AssistantIntent.SpeakReply("No worries at all! How can I help?")
            lower in setOf("maaf karna", "maaf kijiye", "माफ़ करना", "माफ करना") ->
                AssistantIntent.SpeakReply("Koi baat nahi! Bolo kya sunna hai?")
            lower in setOf("welcome", "you're welcome", "youre welcome", "you are welcome", "no problem", "anytime", "my pleasure") ->
                AssistantIntent.SpeakReply("Glad to help! Just call me anytime.")
            lower in setOf("ok", "okay", "alright", "cool", "nice", "great", "awesome", "good", "badhiya", "theek hai", "अच्छा", "ठीक है") ->
                AssistantIntent.SpeakReply("Got it! Let me know if you want to play anything.")
            lower in setOf("good afternoon", "afternoon") ->
                AssistantIntent.SpeakReply("Good afternoon! What would you like to listen to?")
            lower in setOf("good evening", "evening") ->
                AssistantIntent.SpeakReply("Good evening! Ready to play some music?")
            lower in setOf("kaisi ho", "kaise ho", "tum kaisi ho", "tum kaise ho", "aap kaisi ho", "aap kaise ho", "aap kaise hain", "kya haal hai", "kya haal", "sab theek") ->
                AssistantIntent.SpeakReply("Main bilkul theek hoon! Aap batao, kya sunna hai?")
            lower in setOf("कैसी हो", "कैसे हो", "तुम कैसी हो", "तुम कैसे हो", "आप कैसी हैं", "आप कैसे हैं", "क्या हाल है") ->
                AssistantIntent.SpeakReply("मैं बिल्कुल ठीक हूँ! आप बताओ, क्या सुनना है?")
            lower in setOf("kya kar rahi ho", "kya kar rahe ho") ->
                AssistantIntent.SpeakReply("Bas aapka gaana play karne ka wait kar rahi hoon!")
            lower in setOf("क्या कर रही हो", "क्या कर रहे हो") ->
                AssistantIntent.SpeakReply("बस आपका गाना चलाने का इंतज़ार कर रही हूँ!")
            lower in setOf("tum kaun ho", "aap kaun ho", "tumhara naam kya hai") ->
                AssistantIntent.SpeakReply("Main ${wakeWord.displayName} hoon, aapki VetroWave assistant.")
            lower in setOf("तुम कौन हो", "आपका नाम क्या है") ->
                AssistantIntent.SpeakReply("मैं ${wakeWord.displayName} हूँ, आपकी वेट्रोवेव असिस्टेंट।")
            lower in setOf("namaste") -> AssistantIntent.SpeakReply("Namaste! Kya sunna hai?")
            lower in setOf("नमस्ते") -> AssistantIntent.SpeakReply("नमस्ते! क्या सुनना है?")
            lower in setOf("shukriya", "dhanyawad", "thanks dost") -> AssistantIntent.SpeakReply("Koi baat nahi!")
            lower in setOf("धन्यवाद", "शुक्रिया") -> AssistantIntent.SpeakReply("कोई बात नहीं!")
            lower in setOf("آپ کیسے ہیں", "کیا حال ہے", "کیسی ہو", "کیسے ہو", "السلام علیکم") ->
                AssistantIntent.SpeakReply("وعلیکم السلام! میں بالکل ٹھیک ہوں، بتائیں کون سا گانا سننا ہے؟")
            lower in setOf("شکریہ", "بہت شکریہ") ->
                AssistantIntent.SpeakReply("کوئی بات نہیں! ہمیشہ حاضر ہوں۔")
            lower in setOf("كيف حالك", "كيفك", "مرحبا", "اهلا", "أهلا", "شكرا", "شكراً") ->
                AssistantIntent.SpeakReply("أهلاً بك! أنا بخير، ماذا تحب أن تسمع الآن؟")
            lower in setOf("hola", "buenos dias", "buenas tardes", "buenos días") -> AssistantIntent.SpeakReply("¡Hola! ¿Qué te gustaría escuchar?")
            lower in setOf("como estas", "cómo estás", "que tal", "qué tal") -> AssistantIntent.SpeakReply("¡Estoy muy bien! ¿Qué canción quieres escuchar?")
            lower in setOf("gracias", "muchas gracias") -> AssistantIntent.SpeakReply("¡De nada! Dime cualquier canción cuando quieras.")
            lower in setOf("perdón", "perdon", "lo siento") -> AssistantIntent.SpeakReply("¡No pasa nada! ¿En qué te ayudo?")
            lower in setOf("cómo me llamo", "como me llamo", "cuál es mi nombre") ->
                AssistantIntent.SpeakReply(if (safeName != null) "Te llamas $safeName." else "Aún no has guardado tu nombre.")
            lower in setOf("quién eres", "quien eres") -> AssistantIntent.SpeakReply("Soy ${wakeWord.displayName}, tu asistente en VetroWave.")
            lower in setOf("bonjour", "salut") -> AssistantIntent.SpeakReply("Bonjour ! Que voulez-vous écouter ?")
            lower in setOf("comment vas tu", "comment allez vous", "ça va", "ca va") -> AssistantIntent.SpeakReply("Je vais très bien ! Que veux-tu écouter ?")
            lower in setOf("merci", "merci beaucoup") -> AssistantIntent.SpeakReply("Avec plaisir ! Dis-moi le titre d'une chanson quand tu veux.")
            lower in setOf("pardon", "désolé", "desole") -> AssistantIntent.SpeakReply("Aucun problème !")
            lower in setOf("quel est mon nom", "comment je m'appelle") ->
                AssistantIntent.SpeakReply(if (safeName != null) "Tu t'appelles $safeName." else "Tu n'as pas encore enregistré ton nom.")
            lower in setOf("qui es-tu", "qui es tu") -> AssistantIntent.SpeakReply("Je suis ${wakeWord.displayName}, votre assistant VetroWave.")
            lower in setOf("oi", "olá", "ola", "tudo bem", "como vai") -> AssistantIntent.SpeakReply("Tudo ótimo! O que você quer ouvir?")
            lower in setOf("obrigado", "obrigada", "valeu") -> AssistantIntent.SpeakReply("De nada! Peça qualquer música quando quiser.")
            lower in setOf("desculpa", "foi mal") -> AssistantIntent.SpeakReply("Sem problemas!")
            lower in setOf("qual é o meu nome", "qual meu nome") ->
                AssistantIntent.SpeakReply(if (safeName != null) "Seu nome é $safeName." else "Você ainda não salvou seu nome.")
            lower in setOf("hallo", "guten tag", "wie geht's", "wie geht es dir", "wie gehts") ->
                AssistantIntent.SpeakReply("Mir geht es super! Welchen Song möchtest du hören?")
            lower in setOf("danke", "vielen dank") -> AssistantIntent.SpeakReply("Gern geschehen!")
            lower in setOf("wie heiße ich", "wie ist mein name") ->
                AssistantIntent.SpeakReply(if (safeName != null) "Du heißt $safeName." else "Du hast deinen Namen noch nicht eingegeben.")
            lower in setOf("привет", "как дела", "как ты") ->
                AssistantIntent.SpeakReply("У меня всё отлично! Какую песню включить?")
            lower in setOf("спасибо", "большое спасибо") -> AssistantIntent.SpeakReply("Всегда пожалуйста!")
            lower in setOf("как меня зовут") ->
                AssistantIntent.SpeakReply(if (safeName != null) "Тебя зовут $safeName." else "Ты ещё не указал своё имя.")
            lower in setOf("ciao", "come stai") -> AssistantIntent.SpeakReply("Tutto bene! Quale canzone vuoi ascoltare?")
            lower in setOf("grazie", "grazie mille") -> AssistantIntent.SpeakReply("Prego!")
            lower in setOf("こんにちは", "元気ですか", "お元気ですか") -> AssistantIntent.SpeakReply("元気ですよ！どの曲を再生しますか？")
            lower in setOf("ありがとう", "ありがとうございます") -> AssistantIntent.SpeakReply("どういたしまして！")
            lower in setOf("안녕하세요", "잘 지내세요") -> AssistantIntent.SpeakReply("잘 지내고 있어요! 어떤 노래를 틀어드릴까요?")
            lower in setOf("감사합니다", "고마워") -> AssistantIntent.SpeakReply("천만에요!")
            lower in setOf("who are you", "what is your name", "what's your name") ->
                AssistantIntent.SpeakReply("I'm ${wakeWord.displayName}, your VetroWave voice assistant.")
            lower in setOf("hello", "hi", "hey") ->
                AssistantIntent.SpeakReply(if (firstName != null) "Hi $firstName! How can I help?" else "Hi there! How can I help?")
            lower in setOf("what can you do", "help", "help me", "what do you do") ->
                AssistantIntent.SpeakReply("I can play any song, artist, album, or playlist, check the weather, and answer questions.")
            lower in setOf("good morning", "morning") ->
                AssistantIntent.SpeakReply(if (firstName != null) "Good morning, $firstName! What would you like to listen to?" else "Good morning! What would you like to listen to?")
            lower in setOf("good night") ->
                AssistantIntent.SpeakReply(if (firstName != null) "Good night, $firstName! Let me know if you want relaxing music." else "Good night! Let me know if you want relaxing music.")
            lower in setOf("thank you", "thanks", "thanks a lot") -> AssistantIntent.SpeakReply("You're welcome!")
            else -> AssistantIntent.Unknown
        }
    }

    fun parseWeatherQuery(rawTranscript: String, wakeWord: WakeWord): AssistantIntent.WeatherQuery? {
        val cleaned = normalizeMergedWhisperWords(
            WakeWordMatcher.stripWakeGreeting(rawTranscript, wakeWord).trim().trimEnd('.', '!', '?'),
        )
        val lower = cleaned.lowercase()
        if (lower.contains("weather") || lower.contains("temperature") || lower.contains("forecast") ||
            lower.contains("mausam") || lower.contains("मौसम") || lower.contains("तापमान") ||
            lower.contains("tiempo") || lower.contains("clima") || lower.contains("tempo") ||
            lower.contains("météo") || lower.contains("meteo") || lower.contains("wetter") ||
            lower.contains("погод") || lower.contains("الطقس") || lower.contains("موسم") ||
            lower.contains("天気") || lower.contains("날씨")
        ) {
            val locMatch = Regex("\\b(?:in|at|for|en|em|à|dans|в|في|में|का)\\s+([\\p{L}\\s]{2,30})$", RegexOption.IGNORE_CASE).find(cleaned)
            val loc = locMatch?.groupValues?.get(1)?.trim()
                ?.takeIf { it.lowercase() !in setOf("today", "now", "right now", "outside", "आज", "hoy", "hoje", "aujourd'hui", "heute", "сегодня") }
            return AssistantIntent.WeatherQuery(loc)
        }
        return null
    }

    private fun localizeApiKeyRequiredReply(langFamily: String): String = when (langFamily.lowercase()) {
        "hi" -> "ऐसे सवाल पूछने के लिए कृपया एक API कुंजी जोड़ें।"
        "ur" -> "ایسے سوالات پوچھنے کے لیے براہِ کرم ایک API کلید شامل کریں۔"
        "es" -> "Para hacer ese tipo de preguntas, por favor agrega una clave API."
        "pt" -> "Para fazer esse tipo de pergunta, adicione uma chave API."
        "fr" -> "Pour poser ce genre de questions, veuillez ajouter une clé API."
        "de" -> "Um solche Fragen zu stellen, füge bitte einen API-Schlüssel hinzu."
        "ar" -> "لطرح مثل هذه الأسئلة، يرجى إضافة مفتاح API."
        "ru" -> "Чтобы задавать такие вопросы, пожалуйста, добавьте ключ API."
        "it" -> "Per fare domande di questo tipo, aggiungi una chiave API."
        "ja" -> "このような質問をするには、APIキーを追加してください。"
        "ko" -> "이런 질문을 하려면 API 키를 추가해 주세요."
        else -> "To ask such questions, please add an API key."
    }

    suspend fun resolveWithFallback(
        transcript: String,
        wakeWord: WakeWord,
        groqKey: String,
        geminiKey: String,
        allowLlmFallback: Boolean,
        conversationHistory: List<Pair<String, String>> = emptyList(),
        nowPlaying: String? = null,
        userName: String? = null,
    ): ResolvedAssistantResult {
        val cmd = parseCommandOnly(transcript, wakeWord)
        if (cmd != AssistantIntent.Unknown) return ResolvedAssistantResult(cmd)

        val cleaned = WakeWordMatcher.stripWakeGreeting(transcript, wakeWord).trim().trimEnd('.', '!', '?', ',', ':', ';', '।', '-', ' ')
        if (cleaned.isBlank()) return ResolvedAssistantResult(AssistantIntent.Unknown)

        parseWeatherQuery(transcript, wakeWord)?.let { w ->
            val hasAnyApiKey = groqKey.isNotBlank() || geminiKey.isNotBlank() || AssistantSettingsStore.openAiKey.value.trim().isNotBlank()
            if (hasAnyApiKey) return ResolvedAssistantResult(w)
            // Weather still needs an API key or can run wttr when explicitly asked as weather
            return ResolvedAssistantResult(w)
        }

        val openAiKey = AssistantSettingsStore.openAiKey.value.trim()
        val hasAnyApiKey = groqKey.isNotBlank() || geminiKey.isNotBlank() || openAiKey.isNotBlank()
        if (!hasAnyApiKey) {
            val offlineChat = parseOfflineChatFallback(transcript, wakeWord, userName)
            if (offlineChat != AssistantIntent.Unknown) return ResolvedAssistantResult(offlineChat)
            val looksLikeQuestion = cleaned.contains("?") || Regex(
                "\\b(what|whats|what's|who|when|where|why|how|tell|explain|define|translate|meaning|weather|news|is|are|can|could|do|does|did|will|would|should|kya|kaise|kab|kaun|kyu|kyon|batao|batana|samjhao|qué|quién|cuándo|dónde|cómo|cuál|explica|dime|quel|quelle|qui|quand|où|pourquoi|comment|explique|wie|was|warum|wer|wann|wo|что|как|кто|когда|где|почему)\\b",
                RegexOption.IGNORE_CASE,
            ).containsMatchIn(cleaned)
            if (!looksLikeQuestion) return ResolvedAssistantResult(AssistantIntent.Unknown)
            val langFamily = detectLanguageFamily(cleaned)
            return ResolvedAssistantResult(AssistantIntent.SpeakReply(localizeApiKeyRequiredReply(langFamily)))
        }

        if (allowLlmFallback) {
            val sysPrompt = buildWacosSystemPrompt(wakeWord, nowPlaying, userName)
            if (groqKey.isNotBlank()) {
                queryGroqWacos(cleaned, groqKey.trim(), sysPrompt, conversationHistory)?.let { return it }
            }
            if (geminiKey.isNotBlank()) {
                queryGeminiWacos(cleaned, geminiKey.trim(), sysPrompt, conversationHistory)?.let { return it }
            }
            if (openAiKey.isNotBlank()) {
                queryOpenAiWacos(cleaned, openAiKey, sysPrompt, conversationHistory)?.let { return it }
            }
        }

        val offlineChat = parseOfflineChatFallback(transcript, wakeWord, userName)
        if (offlineChat != AssistantIntent.Unknown) return ResolvedAssistantResult(offlineChat)
        queryFreeWebAnswer(cleaned)?.let { return ResolvedAssistantResult(it) }
        return ResolvedAssistantResult(AssistantIntent.Unknown)
    }

    private suspend fun queryFreeWebAnswer(utterance: String): AssistantIntent? = withContext(Dispatchers.IO) {
        val q = utterance.trim().trimEnd('?', '.', '!')
        if (q.length < 4 || q.split(Regex("\\s+")).size > 14) return@withContext null

        // 1. DuckDuckGo Instant Answer (no API key, ~0.3s, handles facts/math/definitions)
        runCatching {
            val encoded = java.net.URLEncoder.encode(q, "UTF-8")
            val ddgConn = (URL("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_200
                readTimeout = 2_800
                setRequestProperty("User-Agent", "VetroWave-Vio/1.0")
            }
            try {
                if (ddgConn.responseCode in 200..299) {
                    val obj = json.parseToJsonElement(ddgConn.inputStream.bufferedReader().use { it.readText() }).jsonObject
                    val rawAns = obj["AbstractText"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                        ?: obj["Answer"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                        ?: obj["Definition"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    if (!rawAns.isNullOrBlank()) {
                        val concise = rawAns.split(Regex("(?<=[.!?])\\s+")).take(2).joinToString(" ").trim().take(220)
                        if (concise.isNotEmpty()) return@withContext AssistantIntent.SpeakReply(concise)
                    }
                }
            } finally {
                ddgConn.disconnect()
            }
        }

        // 2. Wikipedia REST Summary for clear factual questions ("who is X", "what is X")
        val topicMatch = Regex("^(?:who|what|where|when)\\s+(?:is|are|was|were)\\s+(?:the\\s+|a\\s+|an\\s+)?(.+)$", RegexOption.IGNORE_CASE).find(q)
        val topic = topicMatch?.groupValues?.get(1)?.trim() ?: return@withContext null
        runCatching {
            val slug = java.net.URLEncoder.encode(topic.replace(" ", "_"), "UTF-8")
            val wikiConn = (URL("https://en.wikipedia.org/api/rest_v1/page/summary/$slug").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_200
                readTimeout = 2_800
                setRequestProperty("User-Agent", "VetroWave-Vio/1.0")
            }
            try {
                if (wikiConn.responseCode in 200..299) {
                    val obj = json.parseToJsonElement(wikiConn.inputStream.bufferedReader().use { it.readText() }).jsonObject
                    val extract = obj["extract"]?.jsonPrimitive?.content.orEmpty()
                    if (extract.isNotBlank()) {
                        val concise = extract.split(Regex("(?<=[.!?])\\s+")).take(2).joinToString(" ").trim().take(220)
                        if (concise.isNotEmpty()) return@withContext AssistantIntent.SpeakReply(concise)
                    }
                }
            } finally {
                wikiConn.disconnect()
            }
        }
        null
    }

    internal fun parseStrictIntentJson(rawJson: String): AssistantIntent {
        return runCatching {
            val start = rawJson.indexOf('{')
            val end = rawJson.lastIndexOf('}')
            if (start < 0 || end <= start) return AssistantIntent.Unknown
            val obj = json.parseToJsonElement(rawJson.substring(start, end + 1)).jsonObject
            val action = obj["action"]?.jsonPrimitive?.content?.lowercase().orEmpty()
            when (action) {
                "play" -> {
                    val q = obj["query"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val rawKind = obj["kind"]?.jsonPrimitive?.content?.trim()?.lowercase().orEmpty()
                    val kind = if (rawKind in setOf("song", "artist", "album", "playlist")) rawKind else "song"
                    if (q.equals("liked songs", ignoreCase = true) || q.equals("my liked songs", ignoreCase = true)) {
                        AssistantIntent.PlayLikedSongs
                    } else if (q.lowercase() in blockedBareSongQueries) {
                        AssistantIntent.Resume
                    } else if (q.isNotEmpty()) {
                        AssistantIntent.PlayQuery(q, kind)
                    } else {
                        AssistantIntent.Unknown
                    }
                }
                "liked", "play_liked", "liked_songs" -> AssistantIntent.PlayLikedSongs
                "pause" -> AssistantIntent.Pause
                "resume" -> AssistantIntent.Resume
                "next" -> AssistantIntent.NextTrack
                "previous" -> AssistantIntent.PreviousTrack
                "like" -> AssistantIntent.LikeCurrent
                "lyrics" -> AssistantIntent.OpenLyrics
                "shuffle" -> AssistantIntent.ToggleShuffle(obj["enable"]?.jsonPrimitive?.content?.toBooleanStrictOrNull())
                "karaoke" -> AssistantIntent.ToggleKaraoke(obj["enable"]?.jsonPrimitive?.content?.toBooleanStrictOrNull())
                "sleep_timer" -> {
                    val enable = obj["enable"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
                    val mins = obj["value"]?.jsonPrimitive?.intOrNull
                    when {
                        enable == false -> AssistantIntent.CancelSleepTimer
                        mins != null && mins > 0 -> AssistantIntent.SetSleepTimerMinutes(mins.coerceIn(1, 720))
                        else -> AssistantIntent.SetSleepTimerAfterTrack
                    }
                }
                "add_to_playlist" -> {
                    val pl = obj["query"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (pl.isNotEmpty()) AssistantIntent.AddToPlaylist(pl) else AssistantIntent.Unknown
                }
                "repeat" -> AssistantIntent.SetRepeatMode(obj["query"]?.jsonPrimitive?.content?.trim()?.lowercase().orEmpty().ifBlank { "one" })
                "download" -> AssistantIntent.DownloadCurrent
                "volume" -> AssistantIntent.SetVolumePercent((obj["value"]?.jsonPrimitive?.intOrNull ?: 60).coerceIn(0, 100))
                "seek" -> AssistantIntent.SeekRelativeSeconds(obj["value"]?.jsonPrimitive?.intOrNull ?: 15)
                "time" -> AssistantIntent.CurrentTime
                "date" -> AssistantIntent.CurrentDate
                "weather" -> AssistantIntent.WeatherQuery(obj["query"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() })
                "answer" -> {
                    val reply = obj["reply"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (reply.isNotEmpty()) AssistantIntent.SpeakReply(reply) else AssistantIntent.Unknown
                }
                else -> {
                    val fallbackReply = obj["reply"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (fallbackReply.isNotEmpty()) AssistantIntent.SpeakReply(fallbackReply) else AssistantIntent.Unknown
                }
            }
        }.getOrElse {
            val trimmed = rawJson.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("{") && !trimmed.startsWith("```")) {
                AssistantIntent.SpeakReply(trimmed.take(220))
            } else {
                AssistantIntent.Unknown
            }
        }
    }

    private fun buildWacosSystemPrompt(
        wakeWord: WakeWord,
        nowPlaying: String?,
        userName: String? = null,
    ): String {
        val nowStr = SimpleDateFormat("EEEE, MMMM d, yyyy, HH:mm", Locale.US).format(Date())
        val playingHint = nowPlaying?.takeIf { it.isNotBlank() }?.let { " Music playing right now: $it." }.orEmpty()
        val userHint = userName?.trim()?.takeIf { it.isNotBlank() }?.let { " The user's name is \"$it\" — remember and use their name naturally when relevant." }.orEmpty()
        return """
            You are ${wakeWord.displayName}, a smart, warm, conversational voice assistant living inside VetroWave (a music player app), in the spirit of Apple Siri and JARVIS: quick, friendly, natural, and helpful.
            Current local date and time: $nowStr.$playingHint$userHint
            Your reply is read aloud: ALWAYS understand and answer in the EXACT language and script the user spoke (Hindi, English, Spanish, Portuguese, Arabic, Urdu, or French — e.g. Hindi -> Devanagari हिन्दी, Urdu -> اردو script, Hinglish -> natural Hindi/Hinglish, Spanish -> Español, Portuguese -> Português, Arabic -> العربية).
            Write 1 to 3 short spoken sentences as plain text WITHOUT Markdown (** / # / `), bullet lists, emojis, or URLs.

            ONLY when the user asks you to control VetroWave or play music, put ONE command line at the very top of your reply using ONLY these exact tags, then a short friendly confirmation on the next line:
            @play <song name>
            @play_artist <artist name>
            @play_playlist <playlist name>
            @play_album <album name>
            @liked
            @pause
            @resume
            @next
            @previous
            @like
            @lyrics
            @shuffle <on|off|toggle>
            @karaoke <on|off|toggle>
            @repeat <off|one|all>
            @sleep_timer <minutes|after_track|off>
            @add_playlist <playlist name>
            @download
            @volume <0-100|up|down|mute>
            @seek <signed seconds, e.g. 15 or -15>
            @weather <city or empty>

            Music rules: ONLY emit `@play`, `@play_artist`, `@play_playlist`, or `@play_album` when the user EXPLICITLY asks to play, put on, queue, or listen to a song/artist/playlist (for example "play Gharahua", "pahli dafa bajao", or "तू ऐसा कैसा है चलाओ" -> emit `@play Gharahua`, `@play Pehli Dafa`, `@play Tu Aisa Kaise Hai`). If the user only says "play" or "resume" without any song name, emit `@resume` — NEVER emit `@play play`. Do NOT guess or emit `@play` if the user was only talking or asking a question!
            Conversation rules: For greetings ("how are you", "how was your day", "kaisi ho", "kaise ho"), opinions ("what do you like"), apologies, thanks, jokes, facts, math, or general Q&A, NEVER emit `@play` or any `@` tag — reply naturally in plain spoken sentences. NEVER confuse Hindi greetings or casual sentences with song titles, and NEVER say "I don't know".
        """.trimIndent()
    }

    private fun cleanPlainText(raw: String): String {
        var s = raw.trim()
        s = s.replace("**", "").replace("__", "").replace("`", "")
        return s.lines().joinToString(" ") { line ->
            line.trimStart('#', '-', '*', '•', ' ').trim()
        }.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Parses WacOS-style `@command` prefix lines + natural spoken text (and still accepts JSON if any model emits it).
     */
    internal fun parseWacosResponse(rawText: String): ResolvedAssistantResult {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ResolvedAssistantResult(AssistantIntent.Unknown)
        if (trimmed.startsWith("{") || trimmed.startsWith("```json")) {
            val jsonIntent = parseStrictIntentJson(trimmed)
            if (jsonIntent != AssistantIntent.Unknown) return ResolvedAssistantResult(jsonIntent)
        }

        val tagRegex = Regex("@(play_artist|play_playlist|play_album|play_liked|play|liked|pause|resume|next|previous|like|lyrics|shuffle|karaoke|repeat|sleep_timer|add_playlist|download|volume|seek|weather|time|date)\\b(?:[ \\t]+([^\\r\\n*`]+))?", RegexOption.IGNORE_CASE)
        var foundIntent: AssistantIntent? = null
        val spokenLines = ArrayList<String>()
        for (rawLine in trimmed.lines()) {
            val strippedLine = rawLine.trim().replace("**", "").replace("`", "")
            val tagMatch = if (foundIntent == null) tagRegex.find(strippedLine) else null
            if (tagMatch != null) {
                val tag = tagMatch.groupValues[1].lowercase()
                val arg = tagMatch.groupValues[2].trim().trimEnd('.', ',', ';')
                foundIntent = when (tag) {
                    "play" -> when {
                        arg.equals("liked songs", true) || arg.equals("my liked songs", true) -> AssistantIntent.PlayLikedSongs
                        arg.lowercase() in blockedBareSongQueries -> AssistantIntent.Resume
                        arg.isNotEmpty() -> AssistantIntent.PlayQuery(arg, "song")
                        else -> null
                    }
                    "play_artist" -> if (arg.isNotEmpty()) AssistantIntent.PlayQuery(arg, "artist") else null
                    "play_playlist" -> if (arg.isNotEmpty()) AssistantIntent.PlayQuery(arg, "playlist") else null
                    "play_album" -> if (arg.isNotEmpty()) AssistantIntent.PlayQuery(arg, "album") else null
                    "liked", "play_liked" -> AssistantIntent.PlayLikedSongs
                    "pause" -> AssistantIntent.Pause
                    "resume" -> AssistantIntent.Resume
                    "next" -> AssistantIntent.NextTrack
                    "previous" -> AssistantIntent.PreviousTrack
                    "like" -> AssistantIntent.LikeCurrent
                    "lyrics" -> AssistantIntent.OpenLyrics
                    "shuffle" -> AssistantIntent.ToggleShuffle(when (arg.lowercase()) { "on", "true" -> true; "off", "false" -> false; else -> null })
                    "karaoke" -> AssistantIntent.ToggleKaraoke(when (arg.lowercase()) { "on", "true" -> true; "off", "false" -> false; else -> null })
                    "repeat" -> AssistantIntent.SetRepeatMode(arg.lowercase().ifBlank { "one" })
                    "sleep_timer" -> when (arg.lowercase()) {
                        "off", "cancel", "false" -> AssistantIntent.CancelSleepTimer
                        "after_track", "after" -> AssistantIntent.SetSleepTimerAfterTrack
                        else -> arg.filter { it.isDigit() }.toIntOrNull()?.let { AssistantIntent.SetSleepTimerMinutes(it.coerceIn(1, 720)) }
                            ?: AssistantIntent.SetSleepTimerAfterTrack
                    }
                    "add_playlist" -> if (arg.isNotEmpty()) AssistantIntent.AddToPlaylist(arg) else null
                    "download" -> AssistantIntent.DownloadCurrent
                    "volume" -> when (arg.lowercase()) {
                        "mute", "0" -> AssistantIntent.SetVolumePercent(0)
                        "up", "louder", "increase" -> AssistantIntent.AdjustVolumePercent(15)
                        "down", "quieter", "decrease" -> AssistantIntent.AdjustVolumePercent(-15)
                        else -> AssistantIntent.SetVolumePercent((arg.filter { it.isDigit() }.toIntOrNull() ?: 60).coerceIn(0, 100))
                    }
                    "seek" -> AssistantIntent.SeekRelativeSeconds(arg.toIntOrNull() ?: 15)
                    "weather" -> AssistantIntent.WeatherQuery(arg.takeIf { it.isNotEmpty() })
                    "time" -> AssistantIntent.CurrentTime
                    "date" -> AssistantIntent.CurrentDate
                    else -> null
                }
                val beforeTag = strippedLine.substring(0, tagMatch.range.first).trim()
                if (beforeTag.isNotEmpty()) spokenLines += beforeTag
            } else if (strippedLine.isNotEmpty() && !strippedLine.startsWith("@")) {
                spokenLines += strippedLine
            }
        }
        val cleanSpeech = cleanPlainText(spokenLines.joinToString(" ")).take(280)
        return if (foundIntent != null) {
            ResolvedAssistantResult(foundIntent, cleanSpeech.takeIf { it.isNotEmpty() })
        } else if (cleanSpeech.isNotEmpty()) {
            ResolvedAssistantResult(AssistantIntent.SpeakReply(cleanSpeech))
        } else {
            ResolvedAssistantResult(AssistantIntent.Unknown)
        }
    }

    private suspend fun queryGroqWacos(
        utterance: String,
        groqKey: String,
        sysPrompt: String,
        history: List<Pair<String, String>>,
    ): ResolvedAssistantResult? = withContext(Dispatchers.IO) {
        if (System.currentTimeMillis() < groqChatCooldownUntilMs) return@withContext null
        val messagesJson = buildString {
            append("""{"role":"system","content":${jsonEscape(sysPrompt)}}""")
            for ((u, a) in history.takeLast(4)) {
                append(""",{"role":"user","content":${jsonEscape(u)}}""")
                append(""",{"role":"assistant","content":${jsonEscape(a)}}""")
            }
            append(""",{"role":"user","content":${jsonEscape(utterance)}}""")
        }
        for (model in listOf("openai/gpt-oss-120b", "llama-3.3-70b-versatile", "llama-3.1-8b-instant")) {
            val conn = (URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 4_000
                readTimeout = 8_000
                setRequestProperty("Authorization", "Bearer $groqKey")
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                val payload = """{"model":"$model","temperature":0.6,"max_tokens":512,"messages":[$messagesJson]}"""
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val code = conn.responseCode
                if (code == 429) {
                    val errText = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    AssistantSettingsStore.log("Groq Chat ($model) HTTP 429: ${errText.take(100)}")
                    continue
                }
                if (code !in 200..299) {
                    AssistantSettingsStore.log("Groq Chat ($model) HTTP $code")
                    continue
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val content = json.parseToJsonElement(text).jsonObject["choices"]
                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("message")
                    ?.jsonObject?.get("content")?.jsonPrimitive?.content.orEmpty()
                val parsed = parseWacosResponse(content)
                if (parsed.intent != AssistantIntent.Unknown) return@withContext parsed
            } catch (t: Throwable) {
                AssistantSettingsStore.log("Groq Chat ($model) error: ${t.message}")
            } finally {
                conn.disconnect()
            }
        }
        null
    }

    private suspend fun queryGeminiWacos(
        utterance: String,
        geminiKey: String,
        sysPrompt: String,
        history: List<Pair<String, String>>,
    ): ResolvedAssistantResult? = withContext(Dispatchers.IO) {
        val models = GeminiModelResolver.resolveChatAndAudioModels(geminiKey).take(2)
        val historyBlock = buildString {
            for ((u, a) in history.takeLast(4)) {
                append("User: $u\nAssistant: $a\n")
            }
            append("User: $utterance")
        }
        for (model in models) {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$geminiKey")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 4_000
                readTimeout = 8_000
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                val payload = """
                    {"systemInstruction":{"parts":[{"text":${jsonEscape(sysPrompt)}}]},"contents":[{"role":"user","parts":[{"text":${jsonEscape(historyBlock)}}]}],"generationConfig":{"temperature":0.6,"maxOutputTokens":512}}
                """.trimIndent()
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    AssistantSettingsStore.log("Gemini Chat ($model) HTTP $code")
                    continue
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val content = json.parseToJsonElement(text).jsonObject["candidates"]
                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("content")
                    ?.jsonObject?.get("parts")?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty()
                val parsed = parseWacosResponse(content)
                if (parsed.intent != AssistantIntent.Unknown) return@withContext parsed
            } catch (t: Throwable) {
                AssistantSettingsStore.log("Gemini Chat ($model) error: ${t.message}")
            } finally {
                conn.disconnect()
            }
        }
        null
    }

    private suspend fun queryOpenAiWacos(
        utterance: String,
        openAiKey: String,
        sysPrompt: String,
        history: List<Pair<String, String>>,
    ): ResolvedAssistantResult? = withContext(Dispatchers.IO) {
        val messagesJson = buildString {
            append("""{"role":"system","content":${jsonEscape(sysPrompt)}}""")
            for ((u, a) in history.takeLast(4)) {
                append(""",{"role":"user","content":${jsonEscape(u)}}""")
                append(""",{"role":"assistant","content":${jsonEscape(a)}}""")
            }
            append(""",{"role":"user","content":${jsonEscape(utterance)}}""")
        }
        val conn = (URL("https://api.openai.com/v1/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 4_000
            readTimeout = 8_000
            setRequestProperty("Authorization", "Bearer $openAiKey")
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            val payload = """{"model":"gpt-4o-mini","temperature":0.6,"max_tokens":512,"messages":[$messagesJson]}"""
            conn.outputStream.use { it.write(payload.toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                AssistantSettingsStore.log("OpenAI Chat HTTP $code")
                return@withContext null
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val content = json.parseToJsonElement(text).jsonObject["choices"]
                ?.jsonArray?.firstOrNull()?.jsonObject?.get("message")
                ?.jsonObject?.get("content")?.jsonPrimitive?.content.orEmpty()
            val parsed = parseWacosResponse(content)
            parsed.takeIf { it.intent != AssistantIntent.Unknown }
        } catch (_: Throwable) {
            null
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Detects the natural spoken language for any utterance or song request (Hindi, Urdu, Spanish,
     * Portuguese, French, Arabic, Russian, or English) so titles and replies are pronounced naturally
     * in that language instead of garbled US English.
     */
    fun detectLanguageFamily(
        utterance: String,
        titleOrQuery: String = "",
        settingLang: AssistantLanguage = AssistantLanguage.AUTO,
    ): String {
        val combined = "$utterance $titleOrQuery"
        when {
            Regex("[\\u0900-\\u097F]").containsMatchIn(combined) -> return "hi"
            Regex("[پچژگٹڈڑںھہئے]").containsMatchIn(combined) -> return "ur"
            Regex("[\\u0600-\\u06FF]").containsMatchIn(combined) -> {
                val low = combined.lowercase()
                return if (low.contains("urdu") || settingLang == AssistantLanguage.URDU) "ur" else "ar"
            }
            Regex("[\\u3040-\\u30FF\\u4E00-\\u9FFF]").containsMatchIn(combined) -> return if (Regex("[\\u3040-\\u30FF]").containsMatchIn(combined)) "ja" else "zh"
            Regex("[\\uAC00-\\uD7AF]").containsMatchIn(combined) -> return "ko"
            Regex("[\\u0400-\\u04FF]").containsMatchIn(combined) -> return "ru"
        }
        val low = combined.lowercase()
        val activeUiLang = VioL10n.currentLang()
        return when {
            Regex("[¡¿ñ]|\\b(reproduce|pon|cancion|canción|escuchar|buenos|buenas|hola|estoy|estás|gracias|artista|música|también|temporizador)\\b").containsMatchIn(low) -> "es"
            Regex("[ãõç]|\\b(toca|tocar|música|ouvir|olá|obrigado|obrigada|você|brasileiro|sertanejo|pagode)\\b").containsMatchIn(low) -> "pt"
            Regex("\\b(joue|mets|chanson|écouter|bonjour|salut|merci|musique|minuteur)\\b").containsMatchIn(low) -> "fr"
            Regex("\\b(spiele|spiel|pausiere|lieblingssongs|danke|hallo|musik|wetter)\\b").containsMatchIn(low) -> "de"
            Regex("\\b(riproduci|metti|canzone|ciao|grazie|musica)\\b").containsMatchIn(low) -> "it"
            Regex("\\b(hindi|bollywood|punjabi|bajao|chalao|sunao|lagao|gaana|gana|kaisi|kaise|mere liye|tum|tera|mera|pyaar|pyar|ishq|dil|zindagi|mohabbat|pehli dafa|kesariya|gharahua|tu aisa|arijit|shreya|atif|pritam|osho jain|diljit|jubin|kk|sonu nigam|ar rahman|lata|kishore|rafi)\\b").containsMatchIn(low) ||
                looksRomanizedIndicTitle(titleOrQuery) -> "hi"
            Regex("\\b(urdu|ghazal|qawwali|nusrat|rahat|abida|faiz|jaun)\\b").containsMatchIn(low) -> "ur"
            Regex("\\b(arabic|habibi|amr diab|nancy ajram|fairouz|elissa)\\b").containsMatchIn(low) -> "ar"
            settingLang != AssistantLanguage.AUTO -> settingLang.whisperCode.lowercase()
            activeUiLang != "en" -> activeUiLang
            else -> "en"
        }
    }

    private fun looksRomanizedIndicTitle(text: String): Boolean {
        val clean = text.lowercase().replace(Regex("[^a-z\\s]"), " ").trim()
        if (clean.isBlank()) return false
        val tokens = clean.split(Regex("\\s+"))
        val indicShortWords = setOf(
            "hum", "tum", "main", "mein", "hai", "ho", "hain", "tha", "thi", "ke", "ka", "ki",
            "ko", "se", "ne", "pe", "par", "mere", "tere", "humko", "tumko", "tujhe", "mujhe",
            "nahi", "nhi", "kya", "kyun", "kaisa", "kaisi", "aise", "waise", "jaise", "aisa",
            "dil", "jaan", "pyar", "pyaar", "ishq", "sanam", "baat", "raat", "chand", "sitara",
            "saath", "yaad", "khuda", "duniya", "sapna", "zindagi", "safar", "nazar", "dhadkan",
            "humsafar", "ashiqui", "aashiqui", "khamoshiyan", "kesariya", "gharahua", "pehli", "dafa",
        )
        return tokens.any { it in indicShortWords }
    }

    fun conciseSongTitle(rawTitle: String): String {
        var t = rawTitle.trim()
        if (t.isEmpty()) return ""
        t = t.replace(Regex("\\s+[|｜].*$"), "")
        t = t.replace(
            Regex("\\s*[(\\[]\\s*(?:from|feat\\.?|ft\\.?|with|official|lyric|lyrics|audio|video|full|version|live|acoustic|reprise|slowed|reverb|remaster|hd|4k)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE),
            "",
        )
        t = t.replace(Regex("\\s+[—–-]\\s+(?:official|lyric|from|full|audio|video|live|remaster).*$", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("\\s+(?:feat\\.?|ft\\.)\\s+.*$", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("\\s+by\\s+.+$", RegexOption.IGNORE_CASE), "")
        return t.trim().trimEnd('-', '–', '—', '|').trim().ifBlank { rawTitle.trim() }
    }

    fun formatSongWithArtist(rawTitle: String, rawArtist: String): String {
        val cleanTitle = conciseSongTitle(rawTitle)
        val cleanArtist = rawArtist
            .trim()
            .replace(Regex("\\s*[|｜].*$"), "")
            .trim()
        if (cleanArtist.isBlank()) return cleanTitle
        if (cleanTitle.contains(cleanArtist, ignoreCase = true)) return cleanTitle
        return "$cleanTitle by $cleanArtist"
    }

    fun localizeArtistAnnouncement(artistName: String, langFamily: String): String = when (langFamily.lowercase()) {
        "hi" -> "सुनिए, $artistName के गाने"
        "ur" -> "اب سنیں، $artistName کے گانے"
        "es" -> "Reproduciendo canciones de $artistName"
        "pt" -> "Tocando músicas de $artistName"
        "fr" -> "Lecture des chansons de $artistName"
        "de" -> "Spiele Songs von $artistName"
        "it" -> "Riproduco brani di $artistName"
        "ja" -> "$artistName の曲を再生します"
        "ko" -> "$artistName 노래 재생 중"
        "ar" -> "جارٍ تشغيل أغاني $artistName"
        "ru" -> "Включаю песни $artistName"
        else -> "Playing songs from $artistName"
    }

    fun localizePlayAnnouncement(label: String, langFamily: String): String = when (langFamily.lowercase()) {
        "hi" -> "सुनिए, $label"
        "ur" -> "اب سنیں، $label"
        "es" -> "Reproduciendo $label"
        "pt" -> "Tocando $label"
        "fr" -> "Lecture de $label"
        "de" -> "Spiele $label"
        "it" -> "Riproduco $label"
        "ja" -> "$label を再生します"
        "ko" -> "$label 재생 중"
        "ar" -> "جارٍ تشغيل $label"
        "ru" -> "Включаю $label"
        else -> "Playing $label"
    }

    fun parseSpokenChoiceIndex(
        raw: String,
        wakeWord: WakeWord = AssistantSettingsStore.wakeWord.value,
        maxChoices: Int = 2,
    ): Int? {
        val stripped = WakeWordMatcher.stripWakeGreeting(raw, wakeWord)
            .trim()
            .trimEnd('.', '!', '?', ',', ' ')
            .lowercase()
        if (stripped.isEmpty()) return null
        val isFirst = Regex("^(?:the\\s+)?(?:first|1st|option\\s+1|option\\s+one|number\\s+1|number\\s+one|one|1|pehla|pehli|पहला|पहली|एक)(?:\\s+one)?$").matches(stripped) ||
            Regex("\\b(?:play\\s+)?(?:the\\s+)?first(?:\\s+one|\\s+song|\\s+track)?\\b").matches(stripped)
        if (isFirst && maxChoices >= 1) return 0
        val isSecond = Regex("^(?:the\\s+)?(?:second|2nd|option\\s+2|option\\s+two|number\\s+2|number\\s+two|two|2|doosra|dusra|दूसरा|दूसरी|दो)(?:\\s+one)?$").matches(stripped) ||
            Regex("\\b(?:play\\s+)?(?:the\\s+)?second(?:\\s+one|\\s+song|\\s+track)?\\b").matches(stripped)
        if (isSecond && maxChoices >= 2) return 1
        return null
    }

    private fun jsonEscape(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "") + "\""
}
