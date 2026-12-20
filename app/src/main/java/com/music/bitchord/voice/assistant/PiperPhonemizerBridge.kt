package com.music.bitchord.voice.assistant

import android.content.Context
import java.io.File

/**
 * Kotlin JNI bridge to GPL-3.0 `espeak-ng 1.52.0` (`libvio_piper.so`) providing
 * authentic IPA phonemization for all 187 official Piper VITS models across 63 languages.
 */
object PiperPhonemizerBridge {
    private val libraryLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("vio_piper")
            true
        }.getOrElse {
            AssistantSettingsStore.log("libvio_piper unavailable in this runtime: ${it.message}")
            false
        }
    }

    @Volatile
    private var initialized: Boolean = false

    private external fun nativeInit(dataPath: String): Boolean
    private external fun nativeTextToPhonemes(text: String, voice: String): String

    @Synchronized
    fun ensureInitialized(context: Context): Boolean {
        if (!libraryLoaded) return false
        if (initialized) return true
        val dataDir = VoiceModelDownloader.espeakDataDir(context)
        if (!File(dataDir, "phondata").isFile) {
            VoiceModelDownloader.ensureBundledDefaults(context)
        }
        if (!File(dataDir, "phondata").isFile) return false
        initialized = runCatching { nativeInit(dataDir.absolutePath) }.getOrDefault(false)
        return initialized
    }

    /**
     * Converts text to espeak-ng IPA clauses while preserving major pause punctuation
     * (`.,!?;:`) so Piper synthesis retains natural prosody and breath pauses.
     */
    fun textToPhonemes(context: Context, text: String, espeakVoice: String): String? {
        if (!ensureInitialized(context)) return null
        val clauses = Regex("([^.!?;:,\\n]+)([.!?;:,\\n]*)").findAll(text)
        val out = StringBuilder(text.length * 2)
        for (match in clauses) {
            val body = match.groupValues[1].trim()
            val punct = match.groupValues[2].trim()
            if (body.isNotEmpty()) {
                val ipa = runCatching {
                    nativeTextToPhonemes(body, espeakVoice.ifBlank { "en-us" })
                }.getOrDefault("").trim()
                if (ipa.isNotEmpty()) {
                    if (out.isNotEmpty()) out.append(' ')
                    out.append(ipa)
                }
            }
            if (punct.isNotEmpty()) {
                val pause = punct.firstOrNull { it in ".!?;:," }
                if (pause != null && out.isNotEmpty()) out.append(pause)
            }
        }
        return out.toString().trim().takeIf { it.isNotEmpty() }
    }
}
