package com.music.bitchord.voice.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.music.bitchord.R
import android.speech.tts.UtteranceProgressListener
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Locale

/**
 * Natural 2-voice TTS router for Vio (Beta):
 * - Female names (`Vio`, `Vira`, `Luna`, `Nova`) -> Female voice profile
 * - Male names (`Luca`, `Rio`, `Kai`, `Nico`) -> Male voice profile
 * Supports Free Natural Cloud (no API key), downloadable MIT Piper Local ONNX (`Amy` & `Ryan`),
 * Gemini Voice, Fish Audio (BYOK key), ElevenLabs (BYOK key), and Device TTS fallback.
 */
class AssistantTtsEngine(context: Context) {
    private val appCtx = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false

    fun warmUp() {
        VoiceModelDownloader.ensureBundledDefaults(appCtx)
        PiperPhonemizerBridge.ensureInitialized(appCtx)
        if (tts != null) return
        tts = TextToSpeech(appCtx) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) runCatching { tts?.language = Locale.US }
        }
    }

    private fun detectScriptFamily(text: String): String? = when {
        Regex("[\\u0900-\\u097F]").containsMatchIn(text) -> "hi"
        Regex("[پچژگٹڈڑںھہئے]").containsMatchIn(text) -> "ur"
        Regex("[\\u0600-\\u06FF]").containsMatchIn(text) -> "ar"
        Regex("[\\u0400-\\u04FF]").containsMatchIn(text) -> "ru"
        else -> null
    }

    internal fun detectTextLanguageFamily(text: String): String {
        detectScriptFamily(text)?.let { return it }
        val low = text.lowercase()
        return when {
            Regex("[¡¿ñ]|\\b(hola|estoy|estás|gracias|canción|reproduciendo|puedo|buenos|buenas|música|también)\\b").containsMatchIn(low) -> "es"
            Regex("[ãõç]|\\b(olá|obrigado|tocando|tudo|ótimo|você|música|como|positivamente)\\b").containsMatchIn(low) -> "pt"
            Regex("\\b(bonjour|salut|merci|lecture|très|comment|vous|suis|musique|écouter|chanson)\\b").containsMatchIn(low) -> "fr"
            else -> "en"
        }
    }

    suspend fun speak(
        text: String,
        gender: VoiceGender,
        provider: AssistantTtsProvider,
        piperPath: String,
        byokKey: String,
        languageHint: String? = null,
    ) {
        if (text.isBlank()) return
        VoiceModelDownloader.ensureBundledDefaults(appCtx)
        val rawHint = languageHint?.trim()?.lowercase()?.takeIf { it.isNotBlank() && it != "auto" }
        val textLang = detectScriptFamily(text)
            ?: rawHint
            ?: detectTextLanguageFamily(text)
        val scriptFamily = if (textLang != "en") textLang else null
        val englishVoiceId = AssistantSettingsStore.piperVoiceForLanguage("en", gender)
            ?.takeIf { VoiceModelDownloader.isPiperIdInstalled(appCtx, it) }
            ?: VoiceModelDownloader.findInstalledPiperForLanguage(appCtx, "en", gender)
        val targetLangPiperId = AssistantSettingsStore.piperVoiceForLanguage(textLang, gender)
            ?.takeIf { VoiceModelDownloader.isPiperIdInstalled(appCtx, it) }
            ?: VoiceModelDownloader.findInstalledPiperForLanguage(appCtx, textLang, gender)

        when (provider) {
            AssistantTtsProvider.FREE_NEURAL -> {
                val freeVoice = AssistantSettingsStore.freeCloudVoice.value.ifBlank {
                    VioVoiceCatalog.defaultFreeCloudForGender(gender)
                }
                if (speakViaFreeNeuralCloud(text, gender, scriptFamily ?: freeVoice)) return
                if (targetLangPiperId != null && speakViaDownloadedPiperId(text, targetLangPiperId, gender)) return
                if (textLang == "en" && englishVoiceId != null && speakViaDownloadedPiperId(text, englishVoiceId, gender)) return
                speakWithSystemTts(text, gender, scriptFamily)
            }
            AssistantTtsProvider.PIPER_LOCAL -> {
                if (textLang != "en") {
                    if (targetLangPiperId != null && speakViaDownloadedPiperId(text, targetLangPiperId, gender)) return
                    if (speakViaFreeNeuralCloud(text, gender, textLang)) return
                    speakWithSystemTts(text, gender, textLang)
                    return
                }
                if (englishVoiceId != null && speakViaDownloadedPiperId(text, englishVoiceId, gender)) return
                if (tryPlayLocalClipHook(text, gender, piperPath)) return
                val freeVoice = VioVoiceCatalog.defaultFreeCloudForGender(gender)
                if (speakViaFreeNeuralCloud(text, gender, freeVoice)) return
                speakWithSystemTts(text, gender, null)
            }
            AssistantTtsProvider.BYOK_VOICE -> {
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
                        byokKey.isNotBlank() && speakViaElevenLabs(text, gender, byokKey.trim())
                    }
                    ByokTtsService.FISH_AUDIO -> {
                        byokKey.isNotBlank() && speakViaFishAudio(text, gender, byokKey.trim())
                    }
                }
                if (ok) return
                val freeVoice = VioVoiceCatalog.defaultFreeCloudForGender(gender)
                if (speakViaFreeNeuralCloud(text, gender, scriptFamily ?: freeVoice)) return
                if (targetLangPiperId != null && speakViaDownloadedPiperId(text, targetLangPiperId, gender)) return
                speakWithSystemTts(text, gender, scriptFamily)
            }
            AssistantTtsProvider.SYSTEM -> speakWithSystemTts(text, gender, scriptFamily)
        }
    }

    /**
     * Plays a catalog voice preview: synthesizes locally if already downloaded,
     * or streams the official `rhasspy.github.io/piper-samples` MP3 preview before downloading.
     */
    suspend fun previewCatalogVoice(voice: PiperCatalogVoice): Boolean = withContext(Dispatchers.IO) {
        VoiceModelDownloader.ensureBundledDefaults(appCtx)
        if (VoiceModelDownloader.isPiperIdInstalled(appCtx, voice.id)) {
            val line = when (voice.languageFamily) {
                "hi" -> "नमस्ते! मैं वियो हूँ, आपका वेट्रोवेव असिस्टेंट।"
                "es" -> "¡Hola! Soy Vio, tu asistente de VetroWave."
                "fr" -> "Bonjour ! Je suis Vio, votre assistant VetroWave."
                "pt" -> "Olá! Eu sou Vio, sua assistente do VetroWave."
                "ru" -> "Привет! Я Вио, ваш голосовой помощник VetroWave."
                "ar" -> "مرحباً! أنا فيو، مساعدك في VetroWave."
                else -> "Hi! I'm Vio. Ask me to play any song or answer anything anytime."
            }
            return@withContext speakViaDownloadedPiperId(line, voice.id, if (voice.isFemaleHint) VoiceGender.FEMALE else VoiceGender.MALE)
        }
        val tmp = File(appCtx.cacheDir, "vio_sample_${voice.id}.mp3")
        val conn = (URL(voice.sampleAudioUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 5_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "VetroWave-Vio/1.0")
        }
        return@withContext runCatching {
            if (conn.responseCode !in 200..299) return@runCatching false
            conn.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
            if (!tmp.isFile || tmp.length() < 400L) return@runCatching false
            playAudioFile(tmp)
        }.getOrDefault(false).also {
            conn.disconnect()
            runCatching { tmp.delete() }
        }
    }

    private val femaleAckToggle = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Siri-style warm vocal wake acknowledgment paired to the chosen voice gender:
     * Female (`Vio/Luna/Vira/Nova`) alternates cleanly between the two bundled clips
     * (`vio_ack_female` "Mhm?" and `vio_ack_female_alt` "Uh-huh?");
     * Male (`Luca/Rio/Kai/Nico`) plays `vio_ack_male`.
     * Played straight from bundled raw audio so it is instant, warm, and works 100% offline.
     */
    suspend fun playWakeAck(gender: VoiceGender) = withContext(Dispatchers.Main) {
        val rawRes = if (gender == VoiceGender.FEMALE) {
            if (femaleAckToggle.getAndSet(!femaleAckToggle.get())) R.raw.vio_ack_female_alt else R.raw.vio_ack_female
        } else {
            R.raw.vio_ack_male
        }
        val done = CompletableDeferred<Boolean>()
        val player = MediaPlayer()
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
            player.start()
            withTimeoutOrNull(2_000L) { done.await() }
        }.also {
            runCatching { player.release() }
        }
    }

    private suspend fun speakViaFreeNeuralCloud(text: String, gender: VoiceGender, voiceId: String): Boolean = withContext(Dispatchers.IO) {
        val detected = detectScriptFamily(text)
        val tl = when {
            detected != null -> detected
            VioVoiceCatalog.freeCloudVoices.any { it.id.equals(voiceId, ignoreCase = true) } -> voiceId
            voiceId.lowercase() in setOf("hi", "ur", "ar", "ru", "es", "fr", "pt") -> voiceId.lowercase()
            else -> VioVoiceCatalog.defaultFreeCloudForGender(gender)
        }
        val chunks = text.trim()
            .split(Regex("(?<=[.!?।])\\s+"))
            .flatMap { sentence -> sentence.chunked(185) }
            .filter { it.isNotBlank() }
            .take(3)
        if (chunks.isEmpty()) return@withContext false

        var spokeAny = false
        for (chunk in chunks) {
            val encoded = URLEncoder.encode(chunk, "UTF-8")
            val tmp = File(appCtx.cacheDir, "vio_cloud_tts.mp3")
            val url = "https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=$tl&q=$encoded"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 1_500
                readTimeout = 2_200
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
            }
            val ok = runCatching {
                if (conn.responseCode !in 200..299) return@runCatching false
                conn.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                if (!tmp.isFile || tmp.length() < 400L) return@runCatching false
                playAudioFile(tmp)
            }.getOrDefault(false).also {
                conn.disconnect()
                runCatching { tmp.delete() }
            }
            if (!ok) return@withContext spokeAny
            spokeAny = true
        }
        spokeAny
    }

    private suspend fun speakViaElevenLabs(text: String, gender: VoiceGender, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        // Curated built-in ElevenLabs pre-made voice IDs (Rachel Female / Josh Male)
        val voiceId = if (gender == VoiceGender.FEMALE) "21m00Tcm4TlvDq8ikWAM" else "TxGEqnHWrfWFTfGW9XjX"
        val tmp = File(appCtx.cacheDir, "vio_11_tts.mp3")
        val conn = (URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8_000
            readTimeout = 15_000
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

    private suspend fun speakViaFishAudio(text: String, gender: VoiceGender, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        val tmp = File(appCtx.cacheDir, "vio_fish_tts.mp3")
        val conn = (URL("https://api.fish.audio/v1/tts").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8_000
            readTimeout = 15_000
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
            connectTimeout = 8_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $openAiKey")
            setRequestProperty("Content-Type", "application/json")
        }
        return@withContext runCatching {
            val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"")
            val safeVoice = if (voiceName in VioVoiceCatalog.openAiVoices) voiceName else "marin"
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
        val safeVoice = if (voiceName in VioVoiceCatalog.geminiVoices) voiceName else "Kore"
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
                connectTimeout = 8_000
                readTimeout = 15_000
                setRequestProperty("Content-Type", "application/json")
            }
            val ok = runCatching {
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    AssistantSettingsStore.log("Gemini TTS ($model) HTTP $code")
                    return@runCatching false
                }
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

    private suspend fun speakViaDownloadedPiperId(text: String, voiceId: String, gender: VoiceGender): Boolean {
        val pcm = PiperOnnxSynthesizer.synthesizeById(appCtx, text, voiceId, gender) ?: return false
        playPcm16Mono(pcm.pcmBytes, pcm.sampleRate)
        return true
    }

    private suspend fun playAudioFile(file: File): Boolean = withContext(Dispatchers.Main) {
        val done = CompletableDeferred<Boolean>()
        val player = MediaPlayer()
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
            player.start()
            withTimeoutOrNull(8_000L) { done.await() } ?: true
        }.getOrDefault(false).also {
            runCatching { player.release() }
        }
    }

    private suspend fun playPcm16Mono(pcmBytes: ByteArray, sampleRate: Int) = withContext(Dispatchers.IO) {
        if (pcmBytes.isEmpty()) return@withContext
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

        try {
            track.play()
            track.write(pcmBytes, 0, pcmBytes.size)
            val ms = ((pcmBytes.size / 2.0) / sampleRate * 1000.0).toLong().coerceAtMost(8_000L)
            Thread.sleep(ms + 80L)
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private suspend fun speakWithSystemTts(text: String, gender: VoiceGender, scriptFamily: String? = null) {
        if (tts == null) warmUp()
        val engine = tts ?: return
        if (!ready) return
        runCatching {
            val targetLang = scriptFamily ?: "en"
            val targetLocale = when (targetLang) {
                "hi" -> Locale("hi", "IN")
                "ur" -> Locale("ur", "PK")
                "ar" -> Locale("ar")
                "es" -> Locale("es", "ES")
                "pt" -> Locale("pt", "BR")
                "fr" -> Locale.FRENCH
                "ru" -> Locale("ru", "RU")
                else -> Locale.US
            }
            engine.language = targetLocale
            val allVoices = engine.voices.orEmpty().filter {
                it.locale.language.equals(targetLang, ignoreCase = true) ||
                    it.locale == Locale.getDefault()
            }
            val preferredHints = if (gender == VoiceGender.FEMALE) {
                listOf("tpf", "sfg", "iob", "hid", "hif", "female", "f00", "f01")
            } else {
                listOf("iom", "tpd", "iol", "hic", "male", "m00", "m01")
            }
            val chosen = allVoices.firstOrNull { v ->
                v.locale.language.equals(targetLang, ignoreCase = true) &&
                    preferredHints.any { h -> v.name.contains(h, ignoreCase = true) }
            } ?: allVoices.firstOrNull { it.locale.language.equals(targetLang, ignoreCase = true) }
            if (chosen != null) engine.voice = chosen
            val pace = AssistantSettingsStore.voicePace.value.coerceIn(0.8f, 1.3f)
            engine.setPitch(if (gender == VoiceGender.FEMALE) 1.04f else 0.88f)
            engine.setSpeechRate(pace)
        }
        val done = CompletableDeferred<Unit>()
        val id = "vio_${System.currentTimeMillis()}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { if (utteranceId == id) done.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { if (utteranceId == id) done.complete(Unit) }
        })
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        withTimeoutOrNull(4_500L) { done.await() }
    }

    private suspend fun tryPlayLocalClipHook(text: String, gender: VoiceGender, configuredPath: String): Boolean {
        if (configuredPath.isBlank()) return false
        val base = File(configuredPath)
        val clipKey = text.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(24)
        val genderPrefix = if (gender == VoiceGender.FEMALE) "female" else "male"
        val candidate = listOf(
            File(base, "${genderPrefix}_$clipKey.opus"),
            File(base, "${genderPrefix}_$clipKey.wav"),
            File(base, "$clipKey.opus"),
            File(base, "$clipKey.wav"),
        ).firstOrNull { it.isFile } ?: return false
        return playAudioFile(candidate)
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        PiperOnnxSynthesizer.release()
        tts = null
        ready = false
    }
}

data class SynthesizedPcm(val pcmBytes: ByteArray, val sampleRate: Int)

/**
 * Pure Kotlin + real GPL-3.0 `espeak-ng 1.52.0` (`libvio_piper.so`) Piper VITS ONNX Runtime synthesizer
 * supporting the preloaded `en_US-hfc_female-medium` voice + all 187 official `rhasspy/piper-voices`.
 */
object PiperOnnxSynthesizer {
    private var loadedVoiceId: String? = null
    private var session: OrtSession? = null
    private var phonemeIds: Map<String, Int> = emptyMap()
    private var sampleRate = 22_050
    private var espeakVoice = "en-us"
    private var noiseScale = 0.667f
    private var baseLengthScale = 1.0f
    private var noiseW = 0.8f
    private var numSpeakers = 1

    private var cmuIpaDict: Map<String, String>? = null

    suspend fun synthesize(context: Context, text: String, option: PiperVoiceOption): SynthesizedPcm? =
        synthesizeById(context, text, option.id, option.gender)

    suspend fun synthesizeById(
        context: Context,
        text: String,
        voiceId: String,
        fallbackGender: VoiceGender = VoiceGender.FEMALE,
    ): SynthesizedPcm? = withContext(Dispatchers.IO) {
        VoiceModelDownloader.ensureBundledDefaults(context)
        if (!ensureLoadedById(context, voiceId, fallbackGender)) return@withContext null
        val sess = session ?: return@withContext null

        val nativeIpa = PiperPhonemizerBridge.textToPhonemes(context, text, espeakVoice)
        val ipaText = nativeIpa ?: run {
            val dict = ensureCmuIpaDict(context)
            englishToIpa(text, dict)
        }
        val ids = ipaToPhonemeIds(ipaText)
        if (ids.size < 3) return@withContext null

        val pace = AssistantSettingsStore.voicePace.value.coerceIn(0.8f, 1.3f)
        val lengthScale = (baseLengthScale / pace).coerceIn(0.72f, 1.30f)

        val env = OrtEnvironment.getEnvironment()
        var tIn: OnnxTensor? = null
        var tLen: OnnxTensor? = null
        var tScales: OnnxTensor? = null
        var tSid: OnnxTensor? = null
        return@withContext runCatching {
            tIn = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1L, ids.size.toLong()))
            tLen = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(ids.size.toLong())), longArrayOf(1L))
            tScales = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(noiseScale, lengthScale, noiseW)), longArrayOf(3L))
            val feed = HashMap<String, OnnxTensor>(4).apply {
                put("input", tIn!!)
                put("input_lengths", tLen!!)
                put("scales", tScales!!)
                if (numSpeakers > 1) {
                    tSid = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(0L)), longArrayOf(1L))
                    put("sid", tSid!!)
                }
            }
            sess.run(feed).use { res ->
                val raw = extractFlattenedAudio(res[0].value) ?: return@use null
                val outBytes = ByteArray(raw.size * 2)
                for (i in raw.indices) {
                    val sample = (raw[i] * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    outBytes[i * 2] = (sample.toInt() and 0xFF).toByte()
                    outBytes[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
                }
                SynthesizedPcm(outBytes, sampleRate)
            }
        }.getOrNull().also {
            runCatching { tIn?.close() }
            runCatching { tLen?.close() }
            runCatching { tScales?.close() }
            runCatching { tSid?.close() }
        }
    }

    @Synchronized
    private fun ensureCmuIpaDict(context: Context): Map<String, String> {
        cmuIpaDict?.let { if (it.isNotEmpty()) return it }
        val loaded = HashMap<String, String>(130_000)
        runCatching {
            context.assets.open("vio/cmudict_ipa.tsv").use { rawIn ->
                BufferedReader(InputStreamReader(rawIn, Charsets.UTF_8)).useLines { seq ->
                    seq.forEach { line ->
                        val tab = line.indexOf('\t')
                        if (tab > 0) {
                            loaded[line.substring(0, tab)] = line.substring(tab + 1)
                        }
                    }
                }
            }
        }
        cmuIpaDict = loaded
        return loaded
    }

    @Synchronized
    private fun ensureLoadedById(context: Context, voiceId: String, fallbackGender: VoiceGender): Boolean {
        val preferredDefault = VoiceModelDownloader.defaultPiperIdForGender(fallbackGender)
        val installed = VoiceModelDownloader.installedPiperVoiceIds(context)
        val targetId = when {
            voiceId in installed -> voiceId
            preferredDefault in installed -> preferredDefault
            PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID in installed -> PiperVoiceCatalog.PRELOADED_DEFAULT_FEMALE_ID
            else -> installed.firstOrNull() ?: return false
        }
        if (loadedVoiceId == targetId && session != null) return true
        release()
        val onnxFile = VoiceModelDownloader.piperModelFile(context, targetId)
        val jsonFile = VoiceModelDownloader.piperConfigFile(context, targetId)
        if (!onnxFile.isFile || !jsonFile.isFile) return false
        return runCatching {
            val cfg = Json { ignoreUnknownKeys = true }.parseToJsonElement(jsonFile.readText()).jsonObject
            sampleRate = cfg["audio"]?.jsonObject?.get("sample_rate")?.jsonPrimitive?.intOrNull ?: 22_050
            espeakVoice = cfg["espeak"]?.jsonObject?.get("voice")?.jsonPrimitive?.content ?: "en-us"
            numSpeakers = cfg["num_speakers"]?.jsonPrimitive?.intOrNull ?: 1
            val inf = cfg["inference"]?.jsonObject
            noiseScale = inf?.get("noise_scale")?.jsonPrimitive?.floatOrNull ?: 0.667f
            baseLengthScale = inf?.get("length_scale")?.jsonPrimitive?.floatOrNull ?: 1.0f
            noiseW = inf?.get("noise_w")?.jsonPrimitive?.floatOrNull ?: 0.8f
            val pMap = cfg["phoneme_id_map"]?.jsonObject ?: return@runCatching false
            val parsed = HashMap<String, Int>(pMap.size)
            for ((k, v) in pMap) {
                val id = v.jsonArray.firstOrNull()?.jsonPrimitive?.intOrNull ?: continue
                parsed[k] = id
            }
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            session = env.createSession(onnxFile.absolutePath, opts)
            phonemeIds = parsed
            loadedVoiceId = targetId
            true
        }.getOrElse {
            release()
            false
        }
    }

    private fun englishToIpa(text: String, dict: Map<String, String>): String {
        val sb = StringBuilder(text.length * 2)
        val tokens = Regex("[A-Za-z']+|[\\u0900-\\u097F]+|[.,!?;:]|\\d+|\\s+").findAll(text)
        for (match in tokens) {
            val tok = match.value
            when {
                tok.isBlank() -> sb.append(' ')
                tok.length == 1 && tok[0] in ".,!?;:" -> sb.append(tok)
                tok[0] in '\u0900'..'\u097F' -> sb.append(devanagariToIpa(tok))
                tok[0].isDigit() -> tok.forEach { d ->
                    val word = when (d) {
                        '0' -> "zero"; '1' -> "one"; '2' -> "two"; '3' -> "three"; '4' -> "four"
                        '5' -> "five"; '6' -> "six"; '7' -> "seven"; '8' -> "eight"; '9' -> "nine"
                        else -> ""
                    }
                    sb.append(dict[word] ?: word)
                    sb.append(' ')
                }
                else -> {
                    val lower = tok.lowercase()
                    val exact = dict[lower] ?: dict[lower.trimEnd('\'')]
                    if (exact != null) {
                        sb.append(exact)
                    } else if (lower.endsWith("'s") && dict[lower.removeSuffix("'s")] != null) {
                        sb.append(dict[lower.removeSuffix("'s")]).append('z')
                    } else {
                        sb.append(fallbackEnglishWordToIpa(lower.replace("'", "")))
                    }
                }
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun devanagariToIpa(word: String): String {
        val vowels = mapOf(
            'अ' to "ə", 'आ' to "ɑː", 'इ' to "ɪ", 'ई' to "iː", 'उ' to "ʊ", 'ऊ' to "uː",
            'ए' to "eɪ", 'ऐ' to "æ", 'ओ' to "oʊ", 'औ' to "aʊ", 'ऋ' to "ɹɪ",
        )
        val matras = mapOf(
            'ा' to "ɑː", 'ि' to "ɪ", 'ी' to "iː", 'ु' to "ʊ", 'ू' to "uː",
            'े' to "eɪ", 'ै' to "æ", 'ो' to "oʊ", 'ौ' to "aʊ", 'ृ' to "ɹɪ",
            'ं' to "n", 'ँ' to "n",
        )
        val cons = mapOf(
            'क' to "k", 'ख' to "k", 'ग' to "ɡ", 'घ' to "ɡ",
            'च' to "tʃ", 'छ' to "tʃ", 'ज' to "dʒ", 'झ' to "dʒ",
            'ट' to "t", 'ठ' to "t", 'ड' to "d", 'ढ' to "d", 'ण' to "n",
            'त' to "t", 'थ' to "t", 'द' to "d", 'ध' to "d", 'न' to "n",
            'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "b", 'म' to "m",
            'य' to "j", 'र' to "ɹ", 'ल' to "l", 'व' to "v",
            'श' to "ʃ", 'ष' to "ʃ", 'स' to "s", 'ह' to "h",
        )
        val out = StringBuilder(word.length * 2)
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val cIpa = cons[ch]
            if (cIpa != null) {
                out.append(cIpa)
                val next = word.getOrNull(i + 1)
                when {
                    next == '्' -> i += 2
                    next != null && next in matras -> { out.append(matras[next]); i += 2 }
                    i < word.lastIndex -> { out.append('ə'); i++ }
                    else -> i++
                }
            } else {
                vowels[ch]?.let { out.append(it) }
                matras[ch]?.let { out.append(it) }
                i++
            }
        }
        return out.toString()
    }

    private fun fallbackEnglishWordToIpa(word: String): String {
        val w = word
        val out = StringBuilder(w.length * 2)
        var i = 0
        while (i < w.length) {
            val rem = w.substring(i)
            when {
                rem.startsWith("tion") -> { out.append("ʃən"); i += 4 }
                rem.startsWith("sion") -> { out.append("ʒən"); i += 4 }
                rem.startsWith("sh") -> { out.append("ʃ"); i += 2 }
                rem.startsWith("ch") -> { out.append("tʃ"); i += 2 }
                rem.startsWith("th") -> { out.append("θ"); i += 2 }
                rem.startsWith("ph") -> { out.append("f"); i += 2 }
                rem.startsWith("ng") -> { out.append("ŋ"); i += 2 }
                rem.startsWith("qu") -> { out.append("kw"); i += 2 }
                rem.startsWith("ck") -> { out.append("k"); i += 2 }
                rem.startsWith("ee") || rem.startsWith("ea") -> { out.append("iː"); i += 2 }
                rem.startsWith("oo") -> { out.append("uː"); i += 2 }
                rem.startsWith("ai") || rem.startsWith("ay") -> { out.append("eɪ"); i += 2 }
                rem.startsWith("oa") -> { out.append("oʊ"); i += 2 }
                rem.startsWith("ow") || rem.startsWith("ou") -> { out.append("aʊ"); i += 2 }
                rem.startsWith("oi") || rem.startsWith("oy") -> { out.append("ɔɪ"); i += 2 }
                rem.startsWith("ar") -> { out.append("ɑːɹ"); i += 2 }
                rem.startsWith("er") || rem.startsWith("ir") || rem.startsWith("ur") -> { out.append("ɜːɹ"); i += 2 }
                rem.startsWith("or") -> { out.append("ɔːɹ"); i += 2 }
                w[i] == 'e' && i == w.lastIndex && w.length > 2 -> { i++ }
                w[i] == 'a' -> { out.append("æ"); i++ }
                w[i] == 'e' -> { out.append("ɛ"); i++ }
                w[i] == 'i' -> { out.append("ɪ"); i++ }
                w[i] == 'o' -> { out.append("ɑː"); i++ }
                w[i] == 'u' -> { out.append("ʌ"); i++ }
                w[i] == 'y' -> { out.append(if (i == 0) "j" else "iː"); i++ }
                w[i] == 'c' -> {
                    val next = w.getOrNull(i + 1)
                    out.append(if (next in listOf('e', 'i', 'y')) "s" else "k")
                    i++
                }
                w[i] == 'j' -> { out.append("dʒ"); i++ }
                w[i] == 'r' -> { out.append("ɹ"); i++ }
                w[i] == 'x' -> { out.append("ks"); i++ }
                else -> { out.append(w[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun ipaToPhonemeIds(ipa: String): LongArray {
        val out = ArrayList<Long>(ipa.length * 2 + 4)
        val pad = (phonemeIds["_"] ?: 0).toLong()
        val bos = (phonemeIds["^"] ?: 1).toLong()
        val eos = (phonemeIds["$"] ?: 2).toLong()
        out.add(bos)
        out.add(pad)
        var i = 0
        while (i < ipa.length) {
            val two = if (i + 1 < ipa.length) ipa.substring(i, i + 2) else null
            val twoId = two?.let { phonemeIds[it] }
            if (twoId != null) {
                out.add(twoId.toLong())
                out.add(pad)
                i += 2
                continue
            }
            val ch = ipa[i]
            val key = if (ch == 'ɡ' && phonemeIds["ɡ"] == null) "g" else ch.toString()
            val singleId = phonemeIds[key]
            if (singleId != null) {
                out.add(singleId.toLong())
                out.add(pad)
            } else if (ch == ' ') {
                phonemeIds[" "]?.let { out.add(it.toLong()); out.add(pad) }
            }
            i++
        }
        out.add(eos)
        return out.toLongArray()
    }

    private fun extractFlattenedAudio(v: Any?): FloatArray? {
        var cur: Any? = v
        while (cur is Array<*>) {
            cur = cur.firstOrNull()
        }
        return cur as? FloatArray
    }

    @Synchronized
    fun release() {
        runCatching { session?.close() }
        session = null
        loadedVoiceId = null
    }
}
