package com.music.bitchord.voice.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.music.bitchord.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Curated Phase-4 voice router for Vio (Beta):
 * - 100% GPL-3.0 compatible: ZERO unofficial Google Translate or Bing Edge URLs.
 * - Supports Female & Male selection persisting across English, Hindi, Spanish, Portuguese & French.
 * - Uses verified-gender installed Android Neural/Network voices (`0 MB`) and optional offline
 *   `sherpa-onnx` Kokoro-82M (`Apache-2.0`) / Piper VITS (`MIT`) neural packs when downloaded,
 *   never silently mislabeling an unverified system voice as Female or Male.
 */
class AssistantTtsEngine(context: Context) {
    data class VerifiedVoiceProbe(
        val langCode: String,
        val langLabel: String,
        val femaleVoiceName: String?,
        val maleVoiceName: String?,
        val unverifiedFallbackName: String?,
    )

    private val appCtx = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val phrasePcmCache = ConcurrentHashMap<String, SherpaTtsEngine.SynthPcm>()
    private val resolvedVoiceCache = ConcurrentHashMap<String, Voice>()
    private val ttsSynthMutex = Mutex()
    @Volatile
    private var precachingSignature: String = ""
    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null
    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    @Volatile
    private var stopRequested = false

    private val commonPrecachePhrases = listOf(
        "Resuming",
        "Resumed playback",
        "Paused",
        "Skipped to next",
        "Playing previous",
        "Restarting song",
        "Opening the lyrics",
        "Playing",
        "Playing your liked songs",
        "Shuffle on",
        "Shuffle off",
    )

    private fun isNetworkOnline(): Boolean = runCatching {
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@runCatching true
        val net = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    fun warmUp() {
        VoiceModelDownloader.ensureBundledDefaults(appCtx)
        if (tts == null) {
            tts = TextToSpeech(appCtx) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    runCatching {
                        tts?.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                        tts?.language = Locale.US
                    }
                    scheduleCommonPhrasePrecache()
                }
            }
        } else if (ready) {
            scheduleCommonPhrasePrecache()
        }
    }

    fun invalidatePhraseCacheAndPrecache() {
        phrasePcmCache.clear()
        resolvedVoiceCache.clear()
        precachingSignature = ""
        scheduleCommonPhrasePrecache()
    }

    private fun cacheKey(
        phrase: String,
        preset: VioVoicePreset,
        gender: VoiceGender,
        lang: String,
    ): String = "${preset.id}:${gender.name}:${lang.lowercase()}:${phrase.trim().lowercase()}"

    private fun scheduleCommonPhrasePrecache() {
        val preset = AssistantSettingsStore.voicePreset.value
        if (preset == VioVoicePreset.CUSTOM_API) return
        val gender = AssistantSettingsStore.voiceGender.value
        val settingLang = AssistantSettingsStore.speechLanguage.value
        val primaryLang = if (settingLang == AssistantLanguage.AUTO) "en" else settingLang.whisperCode
        val targetLangs = buildList {
            add(primaryLang)
            if (primaryLang == "en" || settingLang == AssistantLanguage.AUTO) {
                add("en-in")
            }
        }.distinct()
        val useSupertonic = SherpaTtsEngine.isSupertonicInstalled(appCtx) || SherpaTtsEngine.isKokoroInstalled(appCtx)
        val sig = "${preset.id}:${gender.name}:${targetLangs.joinToString(",")}:$useSupertonic"
        if (precachingSignature == sig) return
        precachingSignature = sig
        cacheScope.launch {
            val pace = (preset.rate * AssistantSettingsStore.voicePace.value).coerceIn(0.75f, 1.45f)
            val cacheDir = File(appCtx.cacheDir, "vio_tts_cache").apply { mkdirs() }
            for (lang in targetLangs) {
                val phrases = if (lang == "en-in") {
                    listOf("Playing", "Resuming", "Resumed playback", "Paused")
                } else {
                    commonPrecachePhrases
                }
                for (phrase in phrases) {
                    if (precachingSignature != sig) return@launch
                    val k = cacheKey(phrase, preset, gender, lang)
                    if (phrasePcmCache.containsKey(k)) continue
                    val synth = if (useSupertonic) {
                        SherpaTtsEngine.synthesize(appCtx, phrase, lang, gender, preset, pace)
                    } else {
                        synthesizeSystemTtsToPcm(phrase, lang, gender, preset, File(cacheDir, "pre_${k.hashCode()}.wav"))
                    }
                    if (synth != null) {
                        phrasePcmCache[k] = synth
                    }
                }
            }
        }
    }

    private fun detectScriptFamily(text: String): String? = when {
        Regex("[\\u0900-\\u097F]").containsMatchIn(text) -> "hi"
        Regex("[پچژگٹڈڑںھہئے]").containsMatchIn(text) -> "ur"
        Regex("[\\u0600-\\u06FF]").containsMatchIn(text) -> "ar"
        Regex("[\\u0400-\\u04FF]").containsMatchIn(text) -> "ru"
        Regex("[\\u3040-\\u30FF]").containsMatchIn(text) -> "ja"
        Regex("[\\uAC00-\\uD7AF]").containsMatchIn(text) -> "ko"
        else -> null
    }

    internal fun detectTextLanguageFamily(text: String): String {
        detectScriptFamily(text)?.let { return it }
        val low = text.lowercase()
        return when {
            Regex("[¡¿ñ]|\\b(hola|estoy|estás|gracias|canción|reproduciendo|puedo|buenos|buenas|música|también)\\b").containsMatchIn(low) -> "es"
            Regex("[ãõç]|\\b(olá|obrigado|tocando|tudo|ótimo|você|música|como|positivamente)\\b").containsMatchIn(low) -> "pt"
            Regex("\\b(bonjour|salut|merci|lecture|très|comment|vous|suis|musique|écouter|chanson)\\b").containsMatchIn(low) -> "fr"
            Regex("\\b(hallo|guten|danke|musik|spiele|wie geht|ich bin)\\b").containsMatchIn(low) -> "de"
            Regex("\\b(ciao|grazie|riproduzione|musica|come stai)\\b").containsMatchIn(low) -> "it"
            Regex("\\b(tu aisa|kaise|nahi|dekha|pehli dafa|kesariya|tum hi ho|tera|mera|pyaar|dil|ishq|zindagi|kaisi|hai|mein|hum|sanam|jaan|mohabbat|aashiqui)\\b").containsMatchIn(low) -> "en-IN"
            else -> "en"
        }
    }

    suspend fun speak(
        text: String,
        gender: VoiceGender = AssistantSettingsStore.voiceGender.value,
        preset: VioVoicePreset = AssistantSettingsStore.voicePreset.value,
        byokKey: String = AssistantSettingsStore.ttsKey.value,
        languageHint: String? = null,
    ) {
        if (text.isBlank()) return
        stopRequested = false
        val settingLang = AssistantSettingsStore.speechLanguage.value
        val rawHint = languageHint?.trim()?.lowercase()?.takeIf { it.isNotBlank() && it != "auto" }
        val detectedScript = detectScriptFamily(text)
        val detectedFamily = detectTextLanguageFamily(text)
        val targetLang = when {
            detectedScript != null -> detectedScript
            detectedFamily != "en" -> detectedFamily
            rawHint != null -> rawHint
            settingLang != AssistantLanguage.AUTO -> settingLang.whisperCode
            else -> "en"
        }

        val pace = (preset.rate * AssistantSettingsStore.voicePace.value).coerceIn(0.75f, 1.45f)

        when (preset) {
            VioVoicePreset.LUNA,
            VioVoicePreset.VIRA,
            VioVoicePreset.NOVA,
            VioVoicePreset.ARIA -> {
                val trimText = text.trim()
                val exactKey = cacheKey(trimText, preset, gender, targetLang)
                val cachedExact = phrasePcmCache[exactKey]
                if (cachedExact != null) {
                    playPcm16Mono(cachedExact.pcm16, cachedExact.sampleRate)
                    return
                }
                // Match user-supplied studio Female English phrases when no neural pack is active
                if (gender == VoiceGender.FEMALE && !targetLang.startsWith("hi", true)) {
                    val norm = trimText.lowercase().trimEnd('.', '!', '?')
                    val clipRes = when {
                        norm == "which song would you like to play" -> R.raw.vio_phrase_which_song
                        norm.startsWith("i didn't understand") -> R.raw.vio_phrase_didnt_catch
                        else -> null
                    }
                    if (clipRes != null && playRawResClip(clipRes)) return
                }
                // Pre-cached "Playing" lead-in starts audio immediately (<30ms after tts_start) while tail prepares concurrently
                if (trimText.startsWith("Playing ", ignoreCase = true) && trimText.length > 10) {
                    val leadCached = phrasePcmCache[cacheKey("Playing", preset, gender, targetLang)]
                        ?: phrasePcmCache[cacheKey("Playing", preset, gender, "en")]
                    val tailText = trimText.substring("Playing ".length).trim()
                    if (leadCached != null && tailText.isNotBlank()) {
                        val useOfflineNeural = SherpaTtsEngine.isSupertonicInstalled(appCtx) || SherpaTtsEngine.isKokoroInstalled(appCtx)
                        var synthesized: SherpaTtsEngine.SynthPcm? = null
                        val tailJob = cacheScope.launch {
                            synthesized = if (useOfflineNeural) {
                                SherpaTtsEngine.synthesize(appCtx, tailText, targetLang, gender, preset, pace)
                            } else {
                                val tmp = File(appCtx.cacheDir, "vio_tts_cache/tail_${System.nanoTime()}.wav")
                                tmp.parentFile?.mkdirs()
                                synthesizeSystemTtsToPcm(tailText, targetLang, gender, preset, tmp)
                            }
                        }
                        playPcm16Mono(leadCached.pcm16, leadCached.sampleRate)
                        if (stopRequested) {
                            tailJob.cancel()
                            return
                        }
                        withTimeoutOrNull(1_200L) { tailJob.join() }
                        if (stopRequested) {
                            tailJob.cancel()
                            return
                        }
                        val tailResult = synthesized
                        if (tailResult != null) {
                            playPcm16Mono(tailResult.pcm16, tailResult.sampleRate)
                            return
                        }
                        tailJob.cancel()
                        speakWithSystemTts(tailText, targetLang, gender, preset)
                        return
                    }
                }
                val neural = withContext(Dispatchers.IO) {
                    SherpaTtsEngine.synthesize(appCtx, trimText, targetLang, gender, preset, pace)
                }
                if (neural != null) {
                    AssistantSettingsStore.log("TTS [sherpa-onnx] backend=${neural.backendLabel} lang=$targetLang gender=$gender")
                    playPcm16Mono(neural.pcm16, neural.sampleRate)
                    return
                }
                speakWithSystemTts(trimText, targetLang, gender, preset)
            }
            VioVoicePreset.CUSTOM_API -> {
                val svc = AssistantSettingsStore.byokTtsService.value
                val ok = when (svc) {
                    ByokTtsService.OPENAI -> {
                        val k = AssistantSettingsStore.openAiKey.value.trim()
                        val v = AssistantSettingsStore.openAiVoice.value.ifBlank { VioVoiceCatalog.defaultOpenAiForGender(gender) }
                        k.isNotEmpty() && speakViaOpenAiVoice(text, v, k)
                    }
                    ByokTtsService.GEMINI -> {
                        val k = AssistantSettingsStore.geminiKey.value.trim()
                        val v = AssistantSettingsStore.geminiVoice.value.ifBlank { VioVoiceCatalog.defaultGeminiForGender(gender) }
                        k.isNotEmpty() && speakViaGeminiVoice(text, v, k)
                    }
                    ByokTtsService.ELEVENLABS -> {
                        byokKey.isNotBlank() && speakViaElevenLabs(text, byokKey.trim())
                    }
                    ByokTtsService.FISH_AUDIO -> {
                        byokKey.isNotBlank() && speakViaFishAudio(text, byokKey.trim())
                    }
                }
                if (!ok) {
                    speakWithSystemTts(text, targetLang, gender, VioVoicePreset.LUNA)
                }
            }
        }
    }

    suspend fun previewPreset(
        preset: VioVoicePreset,
        wakeWord: WakeWord,
        gender: VoiceGender = AssistantSettingsStore.voiceGender.value,
        overrideLanguage: AssistantLanguage? = null,
    ) {
        val lang = overrideLanguage ?: AssistantSettingsStore.speechLanguage.value
        val sample = when (lang) {
            AssistantLanguage.HINDI -> "नमस्ते! मैं ${wakeWord.displayName} हूँ। कोई भी गाना बजाने के लिए बोलिए।"
            AssistantLanguage.SPANISH -> "¡Hola! Soy ${wakeWord.displayName}. Pídeme cualquier canción cuando quieras."
            AssistantLanguage.FRENCH -> "Bonjour ! Je suis ${wakeWord.displayName}. Demandez-moi n'importe quelle chanson."
            AssistantLanguage.PORTUGUESE -> "Olá! Eu sou ${wakeWord.displayName}. Peça qualquer música quando quiser."
            else -> "Hi! I'm ${wakeWord.displayName}. Ask me to play any song, set a timer, or answer anything."
        }
        speak(
            text = sample,
            gender = gender,
            preset = preset,
            languageHint = lang.whisperCode.takeIf { it != "auto" },
        )
    }

    suspend fun probeSystemVoices(): List<VerifiedVoiceProbe> {
        if (tts == null || !ready) warmUp()
        if (!ready) delay(260)
        val voices = tts?.voices.orEmpty()
        val langs = listOf(
            "en" to "English",
            "hi" to "Hindi",
            "es" to "Spanish",
            "pt" to "Portuguese",
            "fr" to "French",
        )
        return langs.map { (code, label) ->
            val loc = localeForFamily(code)
            val female = selectConfirmedVoice(voices, loc, VoiceGender.FEMALE, VioVoicePreset.LUNA, exactGenderOnly = true)?.name
            val male = selectConfirmedVoice(voices, loc, VoiceGender.MALE, VioVoicePreset.LUNA, exactGenderOnly = true)?.name
            val anyBest = selectConfirmedVoice(voices, loc, AssistantSettingsStore.voiceGender.value, VioVoicePreset.LUNA, exactGenderOnly = false)?.name
            VerifiedVoiceProbe(
                langCode = code,
                langLabel = label,
                femaleVoiceName = female,
                maleVoiceName = male,
                unverifiedFallbackName = anyBest,
            )
        }
    }

    private val femaleAckToggle = AtomicBoolean(false)

    private suspend fun playRawResClip(rawRes: Int): Boolean = withContext(Dispatchers.Main) {
        val done = CompletableDeferred<Boolean>()
        val player = MediaPlayer()
        activeMediaPlayer = player
        runCatching {
            val afd = appCtx.resources.openRawResourceFd(rawRes)
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            afd.use {
                player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            player.setOnCompletionListener { if (!done.isCompleted) done.complete(true) }
            player.setOnErrorListener { _, _, _ -> if (!done.isCompleted) done.complete(false); true }
            player.prepare()
            if (stopRequested) return@runCatching false
            player.start()
            withTimeoutOrNull(3_200L) { done.await() } ?: true
        }.getOrDefault(false).also {
            if (activeMediaPlayer === player) activeMediaPlayer = null
            runCatching { player.release() }
        }
    }

    suspend fun playWakeAck(gender: VoiceGender = AssistantSettingsStore.voiceGender.value) = withContext(Dispatchers.Main) {
        stopRequested = false
        val rawRes = if (gender == VoiceGender.FEMALE) {
            if (femaleAckToggle.getAndSet(!femaleAckToggle.get())) R.raw.vio_ack_female_alt else R.raw.vio_ack_female
        } else {
            R.raw.vio_ack_male
        }
        val done = CompletableDeferred<Boolean>()
        val player = MediaPlayer()
        activeMediaPlayer = player
        runCatching {
            val afd = appCtx.resources.openRawResourceFd(rawRes)
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            afd.use {
                player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            player.setOnCompletionListener { if (!done.isCompleted) done.complete(true) }
            player.setOnErrorListener { _, _, _ -> if (!done.isCompleted) done.complete(false); true }
            player.setVolume(0.42f, 0.42f)
            player.prepare()
            if (stopRequested) return@runCatching
            player.start()
            withTimeoutOrNull(1_600L) { done.await() }
        }.also {
            if (activeMediaPlayer === player) activeMediaPlayer = null
            runCatching { player.release() }
        }
    }

    private suspend fun speakViaElevenLabs(text: String, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        val voiceId = "21m00Tcm4TlvDq8ikWAM" // Rachel natural multilingual female
        val tmp = File(appCtx.cacheDir, "vio_11_tts.mp3")
        val conn = (URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 7_000
            readTimeout = 12_000
            setRequestProperty("xi-api-key", apiKey)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "audio/mpeg")
        }
        return@withContext runCatching {
            val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"")
            val payload = """{"text":"$escaped","model_id":"eleven_turbo_v2_5"}"""
            conn.outputStream.use { it.write(payload.toByteArray()) }
            if (conn.responseCode !in 200..299) return@runCatching false
            conn.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
            playAudioFile(tmp)
        }.getOrDefault(false).also {
            conn.disconnect()
            runCatching { tmp.delete() }
        }
    }

    private suspend fun speakViaFishAudio(text: String, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        val tmp = File(appCtx.cacheDir, "vio_fish_tts.mp3")
        val conn = (URL("https://api.fish.audio/v1/tts").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 7_000
            readTimeout = 12_000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
        }
        return@withContext runCatching {
            val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"")
            val payload = """{"text":"$escaped","format":"mp3"}"""
            conn.outputStream.use { it.write(payload.toByteArray()) }
            if (conn.responseCode !in 200..299) return@runCatching false
            conn.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
            playAudioFile(tmp)
        }.getOrDefault(false).also {
            conn.disconnect()
            runCatching { tmp.delete() }
        }
    }

    private suspend fun speakViaOpenAiVoice(text: String, voiceName: String, openAiKey: String): Boolean = withContext(Dispatchers.IO) {
        val tmp = File(appCtx.cacheDir, "vio_oai_tts.mp3")
        val conn = (URL("https://api.openai.com/v1/audio/speech").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 7_000
            readTimeout = 12_000
            setRequestProperty("Authorization", "Bearer $openAiKey")
            setRequestProperty("Content-Type", "application/json")
        }
        return@withContext runCatching {
            val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"")
            val safeVoice = if (voiceName in VioVoiceCatalog.openAiVoices) voiceName else "nova"
            val payload = """{"model":"gpt-4o-mini-tts","input":"$escaped","voice":"$safeVoice","response_format":"mp3"}"""
            conn.outputStream.use { it.write(payload.toByteArray()) }
            if (conn.responseCode !in 200..299) return@runCatching false
            conn.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
            playAudioFile(tmp)
        }.getOrDefault(false).also {
            conn.disconnect()
            runCatching { tmp.delete() }
        }
    }

    private suspend fun speakViaGeminiVoice(text: String, voiceName: String, geminiKey: String): Boolean = withContext(Dispatchers.IO) {
        val safeVoice = if (voiceName in VioVoiceCatalog.geminiVoices) voiceName else "Aoede"
        val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"")
        val payload = """
            {"contents":[{"parts":[{"text":"$escaped"}]}],"generationConfig":{"responseModalities":["AUDIO"],"speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"$safeVoice"}}}}}
        """.trimIndent()
        val models = GeminiModelResolver.resolveTtsModels(geminiKey)
        for (model in models) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$geminiKey"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 7_000
                readTimeout = 12_000
                setRequestProperty("Content-Type", "application/json")
            }
            val ok = runCatching {
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val code = conn.responseCode
                if (code !in 200..299) return@runCatching false
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val b64 = Json { ignoreUnknownKeys = true }.parseToJsonElement(body).jsonObject["candidates"]
                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")
                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("inlineData")?.jsonObject?.get("data")?.jsonPrimitive?.content
                    ?: return@runCatching false
                val pcm = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                playPcm16Mono(pcm, 24_000)
                true
            }.getOrDefault(false).also { conn.disconnect() }
            if (ok) return@withContext true
        }
        false
    }

    private suspend fun playAudioFile(file: File): Boolean = withContext(Dispatchers.Main) {
        stopRequested = false
        val done = CompletableDeferred<Boolean>()
        val player = MediaPlayer()
        activeMediaPlayer = player
        runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { if (!done.isCompleted) done.complete(true) }
            player.setOnErrorListener { _, _, _ -> if (!done.isCompleted) done.complete(false); true }
            player.prepare()
            val pace = AssistantSettingsStore.voicePace.value.coerceIn(0.8f, 1.3f)
            if (kotlin.math.abs(pace - 1.0f) > 0.02f) {
                runCatching { player.playbackParams = player.playbackParams.setSpeed(pace) }
            }
            if (stopRequested) return@runCatching false
            player.start()
            withTimeoutOrNull(8_000L) { done.await() } ?: true
        }.getOrDefault(false).also {
            if (activeMediaPlayer === player) activeMediaPlayer = null
            runCatching { player.release() }
        }
    }

    private suspend fun playPcm16Mono(pcmBytes: ByteArray, sampleRate: Int) = withContext(Dispatchers.IO) {
        if (pcmBytes.isEmpty() || stopRequested) return@withContext
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            .coerceAtLeast(pcmBytes.size)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return@withContext

        activeAudioTrack = track
        try {
            track.play()
            track.write(pcmBytes, 0, pcmBytes.size)
            val endAt = System.currentTimeMillis() + ((pcmBytes.size / 2.0) / sampleRate * 1000.0).toLong().coerceAtMost(8_000L) + 80L
            while (!stopRequested && System.currentTimeMillis() < endAt) {
                delay(35)
            }
        } finally {
            if (activeAudioTrack === track) activeAudioTrack = null
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun localeForFamily(targetLang: String): Locale = when (targetLang.lowercase()) {
        "hi" -> Locale("hi", "IN")
        "ur" -> Locale("ur", "PK")
        "ar" -> Locale("ar", "SA")
        "es" -> Locale("es", "ES")
        "pt" -> Locale("pt", "BR")
        "fr" -> Locale.FRENCH
        "de" -> Locale.GERMAN
        "it" -> Locale.ITALIAN
        "ja" -> Locale.JAPANESE
        "ko" -> Locale.KOREAN
        "ru" -> Locale("ru", "RU")
        "en-in" -> Locale("en", "IN")
        else -> Locale.US
    }

    /**
     * Classifies an Android [Voice]'s gender ONLY when verified via OS `features` metadata or
     * documented Google TTS speaker IDs. Returns `null` when unknown rather than guessing.
     */
    internal fun classifyAndroidVoiceGender(voice: Voice): VoiceGender? {
        val rawGenderFeature = voice.features
            ?.firstOrNull { it.startsWith("gender", ignoreCase = true) || it.equals("female", true) || it.equals("male", true) }
            ?.lowercase()
        if (rawGenderFeature != null) {
            if (rawGenderFeature.contains("female")) return VoiceGender.FEMALE
            if (rawGenderFeature.contains("male") && !rawGenderFeature.contains("female")) return VoiceGender.MALE
        }
        val low = voice.name.lowercase()
        if (low.contains("-female") || low.contains("_female") || low.contains("#female")) return VoiceGender.FEMALE
        if (low.contains("-male") || low.contains("_male") || low.contains("#male")) return VoiceGender.MALE
        val verifiedFemaleTokens = listOf(
            // en-US / en-IN / en-GB Google TTS speaker IDs
            "-sfg", "-tpf", "-iob", "-tpc", "-ena", "-enc", "-ene", "-ahp", "-gba", "-gbb", "-fis",
            // hi-IN / es / fr / pt Google TTS female IDs
            "-hia", "-hic", "-cfn", "-eef", "-eec", "-esf", "-sfb", "-frf", "-vlf", "-ptf", "-bfs",
        )
        val verifiedMaleTokens = listOf(
            "-iom", "-tpd", "-iol", "-end", "-enb", "-gbd", "-rjs",
            "-hid", "-hie", "-eed", "-esd", "-sfd", "-frd", "-vld", "-ptd", "-omd",
        )
        if (verifiedFemaleTokens.any { it in low }) return VoiceGender.FEMALE
        if (verifiedMaleTokens.any { it in low }) return VoiceGender.MALE
        return null
    }

    internal fun selectConfirmedVoice(
        voices: Set<Voice>?,
        targetLocale: Locale,
        gender: VoiceGender,
        preset: VioVoicePreset = VioVoicePreset.LUNA,
        exactGenderOnly: Boolean = false,
    ): Voice? {
        if (voices.isNullOrEmpty()) return null
        val candidates = voices.filter { v ->
            v.locale.language.equals(targetLocale.language, ignoreCase = true)
        }
        if (candidates.isEmpty()) return null

        val genderMatched = candidates.filter { classifyAndroidVoiceGender(it) == gender }
        if (exactGenderOnly && genderMatched.isEmpty()) return null

        val pool = genderMatched.ifEmpty { candidates }
        val ranked = pool.sortedWith(
            compareByDescending<Voice> { v ->
                val lowName = v.name.lowercase()
                var score = 0
                if (v.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 35
                if (v.quality >= Voice.QUALITY_VERY_HIGH) score += 45
                else if (v.quality >= Voice.QUALITY_HIGH) score += 30
                else if (v.quality >= Voice.QUALITY_NORMAL) score += 10
                if (!v.isNetworkConnectionRequired) score += 18
                if (classifyAndroidVoiceGender(v) == gender) score += 60
                if (lowName.contains("neural") || lowName.contains("wavenet")) score += 15
                score
            }.thenBy { it.name },
        )
        if (ranked.isEmpty()) return null
        val slot = when (preset) {
            VioVoicePreset.LUNA -> 0
            VioVoicePreset.VIRA -> 1
            VioVoicePreset.NOVA -> 2
            VioVoicePreset.ARIA -> 3
            VioVoicePreset.CUSTOM_API -> 0
        }
        return ranked[slot % ranked.size]
    }

    private suspend fun speakWithSystemTts(
        text: String,
        targetLang: String,
        gender: VoiceGender = AssistantSettingsStore.voiceGender.value,
        preset: VioVoicePreset = VioVoicePreset.LUNA,
    ) {
        for (attempt in 0..1) {
            if (tts == null || !ready) warmUp()
            val engine = tts ?: return
            if (!ready) {
                delay(220)
                if (!ready) return
            }
            val userPace = AssistantSettingsStore.voicePace.value.coerceIn(0.8f, 1.3f)
            // Distinct tonal identity per preset so Luna / Vira / Nova / Aria never collapse to identical audio
            val genderBasePitch = if (gender == VoiceGender.MALE) 0.90f else 1.00f
            val pitch = (preset.pitch * genderBasePitch).coerceIn(0.70f, 1.35f)
            val rate = (preset.rate * userPace).coerceIn(0.75f, 1.45f)
            runCatching {
                val targetLocale = localeForFamily(targetLang)
                engine.language = targetLocale
                val vKey = "${targetLang.lowercase()}:${gender.name}:${preset.id}"
                val chosenVoice = resolvedVoiceCache[vKey] ?: selectConfirmedVoice(
                    engine.voices,
                    targetLocale,
                    gender,
                    preset,
                    exactGenderOnly = false,
                )?.also { resolvedVoiceCache[vKey] = it }
                if (chosenVoice != null) {
                    engine.voice = chosenVoice
                }
                engine.setPitch(pitch)
                engine.setSpeechRate(rate)
            }
            val done = CompletableDeferred<Boolean>()
            val id = "vio_${System.currentTimeMillis()}_$attempt"
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (utteranceId == id) done.complete(true) }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { if (utteranceId == id) done.complete(false) }
            })
            val enqueueStatus = runCatching {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
            }.getOrDefault(TextToSpeech.ERROR)
            if (enqueueStatus == TextToSpeech.SUCCESS) {
                val ok = withTimeoutOrNull(4_800L) { done.await() } ?: true
                if (ok) return
            }
            // TTS binder died or returned error: recreate engine once so user doesn't have to restart app
            AssistantSettingsStore.log("System TTS error; reinitializing TTS engine")
            shutdown()
            delay(120)
        }
    }

    private suspend fun synthesizeSystemTtsToPcm(
        phrase: String,
        targetLang: String,
        gender: VoiceGender,
        preset: VioVoicePreset,
        outFile: File,
    ): SherpaTtsEngine.SynthPcm? = withContext(Dispatchers.IO) {
        val engine = tts ?: return@withContext null
        if (!ready) return@withContext null
        val userPace = AssistantSettingsStore.voicePace.value.coerceIn(0.8f, 1.3f)
        val genderBasePitch = if (gender == VoiceGender.MALE) 0.90f else 1.00f
        val pitch = (preset.pitch * genderBasePitch).coerceIn(0.70f, 1.35f)
        val rate = (preset.rate * userPace).coerceIn(0.75f, 1.45f)
        val done = CompletableDeferred<Boolean>()
        val id = "vio_pre_${phrase.hashCode()}_${System.nanoTime()}"
        val ok = ttsSynthMutex.withLock {
            runCatching {
                val targetLocale = localeForFamily(targetLang)
                engine.language = targetLocale
                val vKey = "${targetLang.lowercase()}:${gender.name}:${preset.id}"
                val chosenVoice = resolvedVoiceCache[vKey] ?: selectConfirmedVoice(
                    engine.voices,
                    targetLocale,
                    gender,
                    preset,
                    exactGenderOnly = false,
                )?.also { resolvedVoiceCache[vKey] = it }
                if (chosenVoice != null) {
                    engine.voice = chosenVoice
                }
                engine.setPitch(pitch)
                engine.setSpeechRate(rate)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { if (utteranceId == id) done.complete(true) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { if (utteranceId == id) done.complete(false) }
                })
                val res = engine.synthesizeToFile(phrase, Bundle(), outFile, id)
                res == TextToSpeech.SUCCESS && withTimeoutOrNull(2_800L) { done.await() } == true
            }.getOrDefault(false)
        }
        if (!ok || !outFile.isFile || outFile.length() <= 44L) {
            runCatching { outFile.delete() }
            return@withContext null
        }
        val wav = runCatching { outFile.readBytes() }.getOrNull()
        runCatching { outFile.delete() }
        if (wav == null || wav.size <= 44) return@withContext null
        val sr = ((wav[24].toInt() and 0xFF)) or
            ((wav[25].toInt() and 0xFF) shl 8) or
            ((wav[26].toInt() and 0xFF) shl 16) or
            ((wav[27].toInt() and 0xFF) shl 24)
        val pcm = wav.copyOfRange(44, wav.size)
        SherpaTtsEngine.SynthPcm(pcm16 = pcm, sampleRate = sr.coerceIn(8_000, 48_000), backendLabel = "SystemTTS Cache")
    }

    fun stop() {
        stopRequested = true
        runCatching { tts?.stop() }
        runCatching {
            activeMediaPlayer?.let { p ->
                if (p.isPlaying) p.stop()
                p.release()
            }
        }
        activeMediaPlayer = null
        runCatching {
            activeAudioTrack?.let { tr ->
                tr.pause()
                tr.flush()
                tr.stop()
            }
        }
        activeAudioTrack = null
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ready = false
        resolvedVoiceCache.clear()
    }
}
