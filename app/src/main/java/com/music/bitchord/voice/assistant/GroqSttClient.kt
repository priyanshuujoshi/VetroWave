package com.music.bitchord.voice.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

sealed interface SttResult {
    data class Success(val text: String, val remainingRequests: String?) : SttResult
    data class RateLimited(val retryAfterSeconds: Int, val remainingRequests: String?) : SttResult
    data class Error(val message: String, val code: Int = 0) : SttResult
}

sealed interface KeyTestResult {
    data class Ok(val detail: String) : KeyTestResult
    data class Failed(val reason: String) : KeyTestResult
}

/**
 * Stage 2 Groq Whisper BYOK client (`whisper-large-v3-turbo`) using `https://api.groq.com/openai/v1/audio/transcriptions`
 * with structured HTTP 429 cooldown handling and header quota telemetry.
 */
object GroqSttClient {
    private const val TRANSCRIPTIONS_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
    private const val MODELS_URL = "https://api.groq.com/openai/v1/models"
    // Full Whisper Large v3 gives significantly better Hindi / Hinglish / Urdu song-title accuracy than turbo
    private const val MODEL_ID = "whisper-large-v3"
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    var rateLimitResetAtMs: Long = 0L
        private set

    fun remainingCooldownSeconds(): Int {
        val diff = rateLimitResetAtMs - System.currentTimeMillis()
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    suspend fun testApiKey(apiKey: String): KeyTestResult = withContext(Dispatchers.IO) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return@withContext KeyTestResult.Failed("Enter a Groq API key first")
        val conn = (URL(MODELS_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Authorization", "Bearer $clean")
            setRequestProperty("User-Agent", "VetroWave-Vio-Beta/1.0")
        }
        try {
            val code = conn.responseCode
            val remaining = conn.getHeaderField("x-ratelimit-remaining-requests")
            return@withContext when (code) {
                in 200..299 -> {
                    val q = remaining?.let { " • Remaining reqs: $it" } ?: ""
                    KeyTestResult.Ok("Groq key verified (whisper-large-v3-turbo ready$q)")
                }
                401, 403 -> KeyTestResult.Failed("Invalid Groq API key (HTTP $code)")
                429 -> {
                    val retry = parseRetryAfter(conn.getHeaderField("retry-after"))
                    KeyTestResult.Failed("Rate limited right now (retry in ${retry}s)")
                }
                else -> KeyTestResult.Failed("Groq returned HTTP $code")
            }
        } catch (t: Throwable) {
            return@withContext KeyTestResult.Failed(t.message ?: "Network error testing key")
        } finally {
            conn.disconnect()
        }
    }

    suspend fun transcribeWav(
        wavBytes: ByteArray,
        apiKey: String,
        wakeWordHint: String,
        languageCode: String = "auto",
    ): SttResult =
        withContext(Dispatchers.IO) {
            val clean = apiKey.trim()
            if (clean.isEmpty()) {
                return@withContext SttResult.Error("Please add an API key in Settings -> Vio (Beta)")
            }
            val cooldown = remainingCooldownSeconds()
            if (cooldown > 0) {
                return@withContext SttResult.RateLimited(cooldown, "0")
            }

            val boundary = "VetroVioBoundary-${UUID.randomUUID()}"
            val body = buildMultipartBody(boundary, wavBytes, wakeWordHint, languageCode)
            val conn = (URL(TRANSCRIPTIONS_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3_500
                readTimeout = 6_500
                setRequestProperty("Authorization", "Bearer $clean")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("User-Agent", "VetroWave-Vio-Beta/1.0")
                setFixedLengthStreamingMode(body.size)
            }

            try {
                conn.outputStream.use { it.write(body) }
                val code = conn.responseCode
                val remaining = conn.getHeaderField("x-ratelimit-remaining-requests")
                if (code == 429) {
                    val retry = parseRetryAfter(conn.getHeaderField("retry-after"))
                    rateLimitResetAtMs = System.currentTimeMillis() + retry * 1000L
                    AssistantSettingsStore.log("Groq STT rate-limited (HTTP 429, retryAfter=${retry}s)")
                    return@withContext SttResult.RateLimited(retry, remaining)
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    return@withContext SttResult.Error("Groq STT error (HTTP $code)", code)
                }
                val text = runCatching {
                    json.parseToJsonElement(raw).jsonObject["text"]?.jsonPrimitive?.content.orEmpty()
                }.getOrDefault("").trim()
                AssistantSettingsStore.log("Groq STT transcribed ${text.length} chars (remaining=${remaining ?: "?"})")
                SttResult.Success(text, remaining)
            } catch (t: Throwable) {
                SttResult.Error(t.message ?: "Transcription failed")
            } finally {
                conn.disconnect()
            }
        }

    private fun parseRetryAfter(header: String?): Int {
        val raw = header?.trim() ?: return 15
        raw.toIntOrNull()?.let { return it.coerceIn(1, 300) }
        raw.toDoubleOrNull()?.let { return it.toInt().coerceIn(1, 300) }
        return 15
    }

    private fun buildMultipartBody(boundary: String, wavBytes: ByteArray, wakeHint: String, languageCode: String): ByteArray {
        val out = ByteArrayOutputStream(wavBytes.size + 1024)
        fun writePartHeader(name: String, filename: String? = null, contentType: String? = null) {
            out.write("--$boundary\r\n".toByteArray())
            val disp = if (filename != null) {
                "Content-Disposition: form-data; name=\"$name\"; filename=\"$filename\"\r\n"
            } else {
                "Content-Disposition: form-data; name=\"$name\"\r\n"
            }
            out.write(disp.toByteArray())
            if (contentType != null) {
                out.write("Content-Type: $contentType\r\n".toByteArray())
            }
            out.write("\r\n".toByteArray())
        }

        writePartHeader("model")
        out.write(MODEL_ID.toByteArray())
        out.write("\r\n".toByteArray())

        if (languageCode != "auto" && languageCode.isNotBlank()) {
            writePartHeader("language")
            out.write(languageCode.toByteArray())
            out.write("\r\n".toByteArray())
        }

        writePartHeader("response_format")
        out.write("json".toByteArray())
        out.write("\r\n".toByteArray())

        writePartHeader("temperature")
        out.write("0".toByteArray())
        out.write("\r\n".toByteArray())

        writePartHeader("prompt")
        out.write(AssistantSettingsStore.buildWhisperPrompt(AssistantSettingsStore.wakeWord.value).toByteArray())
        out.write("\r\n".toByteArray())

        writePartHeader("file", "command.wav", "audio/wav")
        out.write(wavBytes)
        out.write("\r\n--$boundary--\r\n".toByteArray())
        return out.toByteArray()
    }
}

object OpenAiSttClient {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    var rateLimitResetAtMs: Long = 0L
        private set

    fun remainingCooldownSeconds(): Int {
        val diff = rateLimitResetAtMs - System.currentTimeMillis()
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    suspend fun transcribeWav(
        wavBytes: ByteArray,
        apiKey: String,
        wakeWordHint: String,
        languageCode: String = "auto",
    ): SttResult = withContext(Dispatchers.IO) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return@withContext SttResult.Error("Add OpenAI key in Settings -> Vio (Beta)")
        val cooldown = remainingCooldownSeconds()
        if (cooldown > 0) return@withContext SttResult.RateLimited(cooldown, "0")

        var lastResult: SttResult = SttResult.Error("OpenAI STT failed")
        for (modelId in listOf("whisper-1", "gpt-4o-mini-transcribe")) {
            val boundary = "VetroOpenAiStt-${UUID.randomUUID()}"
            val out = ByteArrayOutputStream(wavBytes.size + 1024)
            fun part(name: String, filename: String? = null, contentType: String? = null) {
                out.write("--$boundary\r\n".toByteArray())
                val d = if (filename != null) "Content-Disposition: form-data; name=\"$name\"; filename=\"$filename\"\r\n"
                else "Content-Disposition: form-data; name=\"$name\"\r\n"
                out.write(d.toByteArray())
                if (contentType != null) out.write("Content-Type: $contentType\r\n".toByteArray())
                out.write("\r\n".toByteArray())
            }
            part("model"); out.write(modelId.toByteArray()); out.write("\r\n".toByteArray())
            if (languageCode != "auto" && languageCode.isNotBlank()) {
                part("language"); out.write(languageCode.toByteArray()); out.write("\r\n".toByteArray())
            }
            part("prompt"); out.write(AssistantSettingsStore.buildWhisperPrompt(AssistantSettingsStore.wakeWord.value).toByteArray()); out.write("\r\n".toByteArray())
            part("file", "command.wav", "audio/wav"); out.write(wavBytes); out.write("\r\n--$boundary--\r\n".toByteArray())
            val body = out.toByteArray()

            val conn = (URL("https://api.openai.com/v1/audio/transcriptions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3_500
                readTimeout = 6_500
                setRequestProperty("Authorization", "Bearer $clean")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setFixedLengthStreamingMode(body.size)
            }
            try {
                conn.outputStream.use { it.write(body) }
                val code = conn.responseCode
                val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code == 429) {
                    val errObj = runCatching { json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject }.getOrNull()
                    val errCode = errObj?.get("code")?.jsonPrimitive?.content.orEmpty()
                    val errMsg = errObj?.get("message")?.jsonPrimitive?.content.orEmpty()
                    if (errCode.contains("insufficient_quota", ignoreCase = true) || errMsg.contains("quota", ignoreCase = true) || errMsg.contains("billing", ignoreCase = true)) {
                        rateLimitResetAtMs = System.currentTimeMillis() + 300_000L
                        AssistantSettingsStore.log("OpenAI STT quota exhausted ($modelId): ${errMsg.take(120)}")
                        return@withContext SttResult.Error("OpenAI quota exceeded (add billing or switch to Groq / Gemini / Offline Whisper)", 429)
                    }
                    val retrySec = conn.getHeaderField("retry-after")?.trim()?.toDoubleOrNull()?.toInt()?.coerceIn(10, 300) ?: 30
                    AssistantSettingsStore.log("OpenAI STT rate-limited ($modelId HTTP 429, retryAfter=${retrySec}s)")
                    lastResult = SttResult.RateLimited(retrySec, null)
                    continue
                }
                if (code !in 200..299) {
                    AssistantSettingsStore.log("OpenAI STT ($modelId) HTTP $code: ${raw.take(120)}")
                    lastResult = SttResult.Error("OpenAI STT error (HTTP $code)", code)
                    if (code == 404) continue
                    return@withContext lastResult
                }
                val txt = runCatching { json.parseToJsonElement(raw).jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }.getOrDefault("").trim()
                return@withContext SttResult.Success(txt, null)
            } catch (t: Throwable) {
                lastResult = SttResult.Error(t.message ?: "OpenAI STT failed")
            } finally {
                conn.disconnect()
            }
        }
        if (lastResult is SttResult.RateLimited) {
            rateLimitResetAtMs = System.currentTimeMillis() + lastResult.retryAfterSeconds * 1000L
        }
        lastResult
    }
}

object GeminiModelResolver {
    private val json = Json { ignoreUnknownKeys = true }
    private val chatAudioCache = HashMap<String, List<String>>()
    private val ttsCache = HashMap<String, List<String>>()

    suspend fun resolveChatAndAudioModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        synchronized(chatAudioCache) {
            chatAudioCache[clean]?.let { return@withContext it }
        }
        val discovered = fetchLiveModels(clean).filter { (name, methods) ->
            "generateContent" in methods &&
                !name.contains("tts", ignoreCase = true) &&
                !name.contains("image", ignoreCase = true) &&
                !name.contains("embedding", ignoreCase = true) &&
                !name.contains("aqa", ignoreCase = true)
        }.map { it.first }

        val ranked = buildList {
            val preferred = listOf(
                "gemini-2.5-flash",
                "gemini-flash-latest",
                "gemini-2.5-flash-lite",
                "gemini-2.0-flash",
                "gemini-2.0-flash-lite",
                "gemini-1.5-flash-latest",
                "gemini-1.5-flash",
            )
            preferred.forEach { p -> if (p in discovered) add(p) }
            discovered.filter { it.contains("flash", ignoreCase = true) && it !in this }.forEach { add(it) }
            if (isEmpty()) {
                addAll(listOf("gemini-2.5-flash", "gemini-2.0-flash"))
            }
        }.take(2)

        if (discovered.isNotEmpty()) {
            synchronized(chatAudioCache) { chatAudioCache[clean] = ranked }
        }
        ranked
    }

    suspend fun resolveTtsModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        synchronized(ttsCache) {
            ttsCache[clean]?.let { return@withContext it }
        }
        val discovered = fetchLiveModels(clean).filter { (name, methods) ->
            "generateContent" in methods && name.contains("tts", ignoreCase = true)
        }.map { it.first }
        val ranked = (discovered + listOf("gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts")).distinct()
        if (discovered.isNotEmpty()) {
            synchronized(ttsCache) { ttsCache[clean] = ranked }
        }
        ranked
    }

    private fun fetchLiveModels(apiKey: String): List<Pair<String, Set<String>>> {
        val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$apiKey").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3_500
            readTimeout = 4_500
        }
        return runCatching {
            if (conn.responseCode !in 200..299) return@runCatching emptyList()
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = json.parseToJsonElement(raw).jsonObject["models"]?.jsonArray ?: return@runCatching emptyList()
            arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val name = obj["name"]?.jsonPrimitive?.content?.removePrefix("models/") ?: return@mapNotNull null
                val methods = obj["supportedGenerationMethods"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }?.toSet().orEmpty()
                name to methods
            }
        }.getOrElse { emptyList() }.also { conn.disconnect() }
    }
}

object GeminiSttClient {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    var rateLimitResetAtMs: Long = 0L
        private set

    fun remainingCooldownSeconds(): Int {
        val diff = rateLimitResetAtMs - System.currentTimeMillis()
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    suspend fun transcribeWav(
        wavBytes: ByteArray,
        geminiKey: String,
        languageLabel: String,
    ): SttResult = withContext(Dispatchers.IO) {
        val clean = geminiKey.trim()
        if (clean.isEmpty()) return@withContext SttResult.Error("Add Gemini key in Settings -> Vio (Beta)")
        val cooldown = remainingCooldownSeconds()
        if (cooldown > 0) return@withContext SttResult.RateLimited(cooldown, "0")

        val b64 = android.util.Base64.encodeToString(wavBytes, android.util.Base64.NO_WRAP)
        val langHint = if (languageLabel == "auto") "any spoken language (Hindi, Hinglish, English, Portuguese, French, Spanish, etc.)" else languageLabel
        val prompt = "Transcribe the spoken voice command verbatim in $langHint. Preserve exact Hindi, Hinglish, and English words (keep greetings like 'kaisi ho' and Hindi song titles natural without turning them into unrelated words). Output only the raw transcript with no quotes or explanation."
        val payload = """{"contents":[{"parts":[{"text":"$prompt"},{"inline_data":{"mime_type":"audio/wav","data":"$b64"}}]}],"generationConfig":{"temperature":0}}"""

        val models = GeminiModelResolver.resolveChatAndAudioModels(clean)
        var lastErr: SttResult = SttResult.Error("Gemini STT unavailable")
        var sawRateLimit = false
        for (model in models) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$clean"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3_500
                readTimeout = 6_500
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val code = conn.responseCode
                val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code == 404 || code == 429) {
                    if (code == 429) sawRateLimit = true
                    AssistantSettingsStore.log("Gemini audio model '$model' HTTP $code — trying next")
                    lastErr = if (code == 429) SttResult.RateLimited(45, null) else SttResult.Error("Gemini audio error (HTTP $code)", code)
                    continue
                }
                if (code !in 200..299) {
                    AssistantSettingsStore.log("Gemini audio HTTP $code: ${raw.take(120)}")
                    return@withContext SttResult.Error("Gemini audio error (HTTP $code)", code)
                }
                val txt = runCatching {
                    json.parseToJsonElement(raw).jsonObject["candidates"]
                        ?.jsonArray?.firstOrNull()?.jsonObject?.get("content")
                        ?.jsonObject?.get("parts")?.jsonArray?.firstOrNull()
                        ?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty()
                }.getOrDefault("").trim()
                return@withContext SttResult.Success(txt, null)
            } catch (t: Throwable) {
                lastErr = SttResult.Error(t.message ?: "Gemini STT failed")
            } finally {
                conn.disconnect()
            }
        }
        if (sawRateLimit && lastErr is SttResult.RateLimited) {
            rateLimitResetAtMs = System.currentTimeMillis() + 45_000L
        }
        lastErr
    }
}
