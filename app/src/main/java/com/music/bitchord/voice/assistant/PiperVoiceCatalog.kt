package com.music.bitchord.voice.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class PiperCatalogVoice(
    val id: String,
    val displayName: String,
    val rawName: String,
    val languageCode: String,
    val languageFamily: String,
    val languageLabel: String,
    val quality: String,
    val onnxRepoPath: String,
    val jsonRepoPath: String,
    val totalSizeBytes: Long,
    val isFemaleHint: Boolean = false,
) {
    val sizeMbLabel: String
        get() {
            val mb = (totalSizeBytes / (1024.0 * 1024.0)).toInt().coerceAtLeast(1)
            return "$mb MB"
        }

    val genderLabel: String
        get() = if (isFemaleHint) "Female" else "Male"

    val sampleAudioUrl: String
        get() = "https://rhasspy.github.io/piper-samples/samples/$languageFamily/$languageCode/$rawName/$quality/speaker_0.mp3"
}

/**
 * Full ~187-voice official `rhasspy/piper-voices` catalog across ~63 languages,
 * matching WacOS (`ilha_vozes.rs`), with instant offline starter list + live HuggingFace sync.
 */
object PiperVoiceCatalog {
    const val PRELOADED_DEFAULT_FEMALE_ID = "en_US-hfc_female-medium"
    const val PRELOADED_DEFAULT_MALE_ID = "en_US-ryan-medium"
    private const val VOICES_JSON_URL = "https://huggingface.co/rhasspy/piper-voices/resolve/main/voices.json"
    private val json = Json { ignoreUnknownKeys = true }

    val curatedStarter: List<PiperCatalogVoice> = listOf(
        PiperCatalogVoice(
            id = "en_US-hfc_female-medium",
            displayName = "HFC Female (Preloaded Default)",
            rawName = "hfc_female",
            languageCode = "en_US",
            languageFamily = "en",
            languageLabel = "English (US)",
            quality = "medium",
            onnxRepoPath = "en/en_US/hfc_female/medium/en_US-hfc_female-medium.onnx",
            jsonRepoPath = "en/en_US/hfc_female/medium/en_US-hfc_female-medium.onnx.json",
            totalSizeBytes = 63_228_369L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "hi_IN-priyamvada-medium",
            displayName = "Priyamvada (Hindi Female)",
            rawName = "priyamvada",
            languageCode = "hi_IN",
            languageFamily = "hi",
            languageLabel = "हिन्दी (Hindi)",
            quality = "medium",
            onnxRepoPath = "hi/hi_IN/priyamvada/medium/hi_IN-priyamvada-medium.onnx",
            jsonRepoPath = "hi/hi_IN/priyamvada/medium/hi_IN-priyamvada-medium.onnx.json",
            totalSizeBytes = 63_200_000L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "hi_IN-rohan-medium",
            displayName = "Rohan (Hindi Male)",
            rawName = "rohan",
            languageCode = "hi_IN",
            languageFamily = "hi",
            languageLabel = "हिन्दी (Hindi)",
            quality = "medium",
            onnxRepoPath = "hi/hi_IN/rohan/medium/hi_IN-rohan-medium.onnx",
            jsonRepoPath = "hi/hi_IN/rohan/medium/hi_IN-rohan-medium.onnx.json",
            totalSizeBytes = 63_200_000L,
        ),
        PiperCatalogVoice(
            id = "hi_IN-pratham-medium",
            displayName = "Pratham (Hindi Male)",
            rawName = "pratham",
            languageCode = "hi_IN",
            languageFamily = "hi",
            languageLabel = "हिन्दी (Hindi)",
            quality = "medium",
            onnxRepoPath = "hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx",
            jsonRepoPath = "hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx.json",
            totalSizeBytes = 63_200_000L,
        ),
        PiperCatalogVoice(
            id = "ur_PK-aegis_female-medium",
            displayName = "Aegis Female (Urdu)",
            rawName = "aegis_female",
            languageCode = "ur_PK",
            languageFamily = "ur",
            languageLabel = "اردو (Urdu)",
            quality = "medium",
            onnxRepoPath = "ur/ur_PK/aegis_female/medium/ur_PK-aegis_female-medium.onnx",
            jsonRepoPath = "ur/ur_PK/aegis_female/medium/ur_PK-aegis_female-medium.onnx.json",
            totalSizeBytes = 63_200_000L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "ur_PK-fasih-medium",
            displayName = "Fasih (Urdu Male)",
            rawName = "fasih",
            languageCode = "ur_PK",
            languageFamily = "ur",
            languageLabel = "اردو (Urdu)",
            quality = "medium",
            onnxRepoPath = "ur/ur_PK/fasih/medium/ur_PK-fasih-medium.onnx",
            jsonRepoPath = "ur/ur_PK/fasih/medium/ur_PK-fasih-medium.onnx.json",
            totalSizeBytes = 63_200_000L,
        ),
        PiperCatalogVoice(
            id = "en_GB-cori-medium",
            displayName = "Cori (UK Female)",
            rawName = "cori",
            languageCode = "en_GB",
            languageFamily = "en",
            languageLabel = "English (UK)",
            quality = "medium",
            onnxRepoPath = "en/en_GB/cori/medium/en_GB-cori-medium.onnx",
            jsonRepoPath = "en/en_GB/cori/medium/en_GB-cori-medium.onnx.json",
            totalSizeBytes = 63_229_509L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "en_GB-alba-medium",
            displayName = "Alba (UK Female)",
            rawName = "alba",
            languageCode = "en_GB",
            languageFamily = "en",
            languageLabel = "English (UK)",
            quality = "medium",
            onnxRepoPath = "en/en_GB/alba/medium/en_GB-alba-medium.onnx",
            jsonRepoPath = "en/en_GB/alba/medium/en_GB-alba-medium.onnx.json",
            totalSizeBytes = 63_228_780L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "en_GB-jenny_dioco-medium",
            displayName = "Jenny (UK Female)",
            rawName = "jenny_dioco",
            languageCode = "en_GB",
            languageFamily = "en",
            languageLabel = "English (UK)",
            quality = "medium",
            onnxRepoPath = "en/en_GB/jenny_dioco/medium/en_GB-jenny_dioco-medium.onnx",
            jsonRepoPath = "en/en_GB/jenny_dioco/medium/en_GB-jenny_dioco-medium.onnx.json",
            totalSizeBytes = 63_228_834L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "en_US-amy-medium",
            displayName = "Amy (US Female)",
            rawName = "amy",
            languageCode = "en_US",
            languageFamily = "en",
            languageLabel = "English (US)",
            quality = "medium",
            onnxRepoPath = "en/en_US/amy/medium/en_US-amy-medium.onnx",
            jsonRepoPath = "en/en_US/amy/medium/en_US-amy-medium.onnx.json",
            totalSizeBytes = 63_228_734L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "en_US-lessac-medium",
            displayName = "Lessac (US Female)",
            rawName = "lessac",
            languageCode = "en_US",
            languageFamily = "en",
            languageLabel = "English (US)",
            quality = "medium",
            onnxRepoPath = "en/en_US/lessac/medium/en_US-lessac-medium.onnx",
            jsonRepoPath = "en/en_US/lessac/medium/en_US-lessac-medium.onnx.json",
            totalSizeBytes = 63_206_530L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "en_US-ryan-medium",
            displayName = "Ryan (US Male)",
            rawName = "ryan",
            languageCode = "en_US",
            languageFamily = "en",
            languageLabel = "English (US)",
            quality = "medium",
            onnxRepoPath = "en/en_US/ryan/medium/en_US-ryan-medium.onnx",
            jsonRepoPath = "en/en_US/ryan/medium/en_US-ryan-medium.onnx.json",
            totalSizeBytes = 63_228_000L,
        ),
        PiperCatalogVoice(
            id = "en_US-bryce-medium",
            displayName = "Bryce (US Male)",
            rawName = "bryce",
            languageCode = "en_US",
            languageFamily = "en",
            languageLabel = "English (US)",
            quality = "medium",
            onnxRepoPath = "en/en_US/bryce/medium/en_US-bryce-medium.onnx",
            jsonRepoPath = "en/en_US/bryce/medium/en_US-bryce-medium.onnx.json",
            totalSizeBytes = 63_228_000L,
        ),
        PiperCatalogVoice(
            id = "pt_BR-faber-medium",
            displayName = "Faber (Português)",
            rawName = "faber",
            languageCode = "pt_BR",
            languageFamily = "pt",
            languageLabel = "Português (Brasil)",
            quality = "medium",
            onnxRepoPath = "pt/pt_BR/faber/medium/pt_BR-faber-medium.onnx",
            jsonRepoPath = "pt/pt_BR/faber/medium/pt_BR-faber-medium.onnx.json",
            totalSizeBytes = 63_228_000L,
        ),
        PiperCatalogVoice(
            id = "es_ES-davefx-medium",
            displayName = "DaveFX (Español)",
            rawName = "davefx",
            languageCode = "es_ES",
            languageFamily = "es",
            languageLabel = "Español",
            quality = "medium",
            onnxRepoPath = "es/es_ES/davefx/medium/es_ES-davefx-medium.onnx",
            jsonRepoPath = "es/es_ES/davefx/medium/es_ES-davefx-medium.onnx.json",
            totalSizeBytes = 63_228_000L,
        ),
        PiperCatalogVoice(
            id = "fr_FR-siwis-medium",
            displayName = "Siwis (Français)",
            rawName = "siwis",
            languageCode = "fr_FR",
            languageFamily = "fr",
            languageLabel = "Français",
            quality = "medium",
            onnxRepoPath = "fr/fr_FR/siwis/medium/fr_FR-siwis-medium.onnx",
            jsonRepoPath = "fr/fr_FR/siwis/medium/fr_FR-siwis-medium.onnx.json",
            totalSizeBytes = 63_228_000L,
            isFemaleHint = true,
        ),
        PiperCatalogVoice(
            id = "ar_JO-kareem-medium",
            displayName = "Kareem (Arabic)",
            rawName = "kareem",
            languageCode = "ar_JO",
            languageFamily = "ar",
            languageLabel = "العربية (Arabic)",
            quality = "medium",
            onnxRepoPath = "ar/ar_JO/kareem/medium/ar_JO-kareem-medium.onnx",
            jsonRepoPath = "ar/ar_JO/kareem/medium/ar_JO-kareem-medium.onnx.json",
            totalSizeBytes = 63_228_000L,
        ),
        PiperCatalogVoice(
            id = "ru_RU-irina-medium",
            displayName = "Irina (Russian)",
            rawName = "irina",
            languageCode = "ru_RU",
            languageFamily = "ru",
            languageLabel = "Русский (Russian)",
            quality = "medium",
            onnxRepoPath = "ru/ru_RU/irina/medium/ru_RU-irina-medium.onnx",
            jsonRepoPath = "ru/ru_RU/irina/medium/ru_RU-irina-medium.onnx.json",
            totalSizeBytes = 63_228_000L,
            isFemaleHint = true,
        ),
    )

    private val _voices = MutableStateFlow(curatedStarter)
    val voices: StateFlow<List<PiperCatalogVoice>> = _voices.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val knownFemaleNames = setOf(
        "hfc_female", "aegis_female", "amy", "lessac", "kristin", "cori", "alba", "jenny_dioco", "kathleen", "ljspeech",
        "priyamvada", "siwis", "jessica", "upmc", "irina", "eva_k", "kerstin", "ramona", "paola", "lada",
        "anna", "sara", "hana", "gosia", "nathalie", "diana", "lili", "marylux", "lisa", "salka", "ugla",
        "berta", "fiona", "claire", "linnea", "katrin",
    )

    fun isVoiceFemale(idOrName: String?): Boolean {
        if (idOrName.isNullOrBlank()) return true
        findById(idOrName)?.let { return it.isFemaleHint }
        val low = idOrName.lowercase()
        if (low.contains("female")) return true
        if (low.contains("male") && !low.contains("female")) return false
        return knownFemaleNames.any { low.contains("-$it-") || low == it || low.endsWith("_$it") }
    }

    fun findById(id: String?): PiperCatalogVoice? {
        if (id.isNullOrBlank()) return null
        return _voices.value.firstOrNull { it.id.equals(id, ignoreCase = true) }
            ?: curatedStarter.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }

    suspend fun ensureLoaded(context: Context, forceRefresh: Boolean = false) = withContext(Dispatchers.IO) {
        val cache = File(VoiceModelDownloader.modelDir(context), "piper_voices_catalog.json")
        if (!forceRefresh && cache.isFile && cache.length() > 10_000L) {
            parseCatalogJson(cache.readText())?.takeIf { it.isNotEmpty() }?.let {
                _voices.value = it
                return@withContext
            }
        }
        if (_loading.value) return@withContext
        _loading.value = true
        _error.value = null
        try {
            val raw = fetchVoicesJson()
            val parsed = parseCatalogJson(raw)
            if (!parsed.isNullOrEmpty()) {
                runCatching { cache.writeText(raw) }
                _voices.value = parsed
            } else if (cache.isFile && cache.length() > 10_000L) {
                parseCatalogJson(cache.readText())?.let { _voices.value = it }
            }
        } catch (t: Throwable) {
            _error.value = t.message ?: "Could not load full 187-voice catalog"
            if (cache.isFile && cache.length() > 10_000L) {
                parseCatalogJson(cache.readText())?.let { _voices.value = it }
            }
        } finally {
            _loading.value = false
        }
    }

    private fun fetchVoicesJson(): String {
        val conn = (URL(VOICES_JSON_URL).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 8_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "VetroWave-Vio/1.0")
        }
        return try {
            check(conn.responseCode in 200..299) { "HTTP ${conn.responseCode}" }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseCatalogJson(raw: String): List<PiperCatalogVoice>? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val parsed = ArrayList<PiperCatalogVoice>(root.size)
        for ((id, elem) in root) {
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: continue
            val rawName = obj["name"]?.jsonPrimitive?.content ?: continue
            val quality = obj["quality"]?.jsonPrimitive?.content ?: "medium"
            val langObj = obj["language"]?.jsonObject ?: continue
            val cod = langObj["code"]?.jsonPrimitive?.content ?: continue
            val fam = langObj["family"]?.jsonPrimitive?.content ?: cod.substringBefore('_')
            val nativo = langObj["name_native"]?.jsonPrimitive?.content.orEmpty()
            val country = langObj["country_english"]?.jsonPrimitive?.content.orEmpty()
            val langLabel = when {
                cod == "en_US" -> "English (US)"
                cod == "en_GB" -> "English (UK)"
                cod == "hi_IN" -> "हिन्दी (Hindi)"
                nativo.isNotBlank() && country.isNotBlank() -> "$nativo ($country)"
                nativo.isNotBlank() -> nativo
                else -> cod
            }
            val filesObj = obj["files"]?.jsonObject ?: continue
            var onnxPath = ""
            var jsonPath = ""
            var sizeSum = 0L
            for ((path, fElem) in filesObj) {
                val sz = fElem.jsonObject["size_bytes"]?.jsonPrimitive?.longOrNull ?: 0L
                when {
                    path.endsWith(".onnx") -> {
                        onnxPath = path
                        sizeSum += sz
                    }
                    path.endsWith(".onnx.json") -> {
                        jsonPath = path
                        sizeSum += sz
                    }
                }
            }
            if (onnxPath.isEmpty() || jsonPath.isEmpty() || sizeSum <= 0L) continue
            val cleanName = rawName.replace('_', ' ').split(' ')
                .joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercase() } }
            val femaleHint = rawName.contains("female", ignoreCase = true) ||
                rawName.lowercase() in knownFemaleNames
            parsed += PiperCatalogVoice(
                id = id,
                displayName = "$cleanName (${quality.replaceFirstChar { it.uppercase() }})",
                rawName = rawName,
                languageCode = cod,
                languageFamily = fam,
                languageLabel = langLabel,
                quality = quality,
                onnxRepoPath = onnxPath,
                jsonRepoPath = jsonPath,
                totalSizeBytes = sizeSum,
                isFemaleHint = femaleHint,
            )
        }
        val starterIds = curatedStarter.mapIndexed { i, v -> v.id to i }.toMap()
        return parsed.sortedWith(
            compareBy<PiperCatalogVoice> { starterIds[it.id] ?: Int.MAX_VALUE }
                .thenBy { it.languageFamily != "en" && it.languageFamily != "hi" }
                .thenBy { it.languageCode }
                .thenBy { it.displayName },
        )
    }
}
