#include <jni.h>
#include <mutex>
#include <string>
#include <android/log.h>
#include "espeak-ng/speak_lib.h"

#define LOG_TAG "VetroPiperJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {
std::mutex g_espeak_mutex;
bool g_initialized = false;
std::string g_current_voice;
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_voice_assistant_PiperPhonemizerBridge_nativeInit(
        JNIEnv *env,
        jobject /* thiz */,
        jstring jDataPath) {
    if (jDataPath == nullptr) return JNI_FALSE;
    const char *path = env->GetStringUTFChars(jDataPath, nullptr);
    if (path == nullptr) return JNI_FALSE;

    std::lock_guard<std::mutex> lock(g_espeak_mutex);
    if (g_initialized) {
        env->ReleaseStringUTFChars(jDataPath, path);
        return JNI_TRUE;
    }
    int sampleRate = espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, path, 0);
    env->ReleaseStringUTFChars(jDataPath, path);
    if (sampleRate <= 0) {
        LOGE("espeak_Initialize failed (rc=%d)", sampleRate);
        return JNI_FALSE;
    }
    g_initialized = true;
    g_current_voice.clear();
    LOGI("Initialized espeak-ng native phonemizer (sr=%d)", sampleRate);
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_voice_assistant_PiperPhonemizerBridge_nativeTextToPhonemes(
        JNIEnv *env,
        jobject /* thiz */,
        jstring jText,
        jstring jVoice) {
    if (jText == nullptr) return env->NewStringUTF("");
    const char *textCStr = env->GetStringUTFChars(jText, nullptr);
    if (textCStr == nullptr) return env->NewStringUTF("");
    const char *voiceCStr = (jVoice != nullptr) ? env->GetStringUTFChars(jVoice, nullptr) : nullptr;
    std::string voice = (voiceCStr != nullptr && voiceCStr[0] != '\0') ? voiceCStr : "en-us";
    std::string input(textCStr);
    env->ReleaseStringUTFChars(jText, textCStr);
    if (voiceCStr != nullptr) env->ReleaseStringUTFChars(jVoice, voiceCStr);

    std::lock_guard<std::mutex> lock(g_espeak_mutex);
    if (!g_initialized) {
        return env->NewStringUTF("");
    }
    if (g_current_voice != voice) {
        espeak_ERROR err = espeak_SetVoiceByName(voice.c_str());
        if (err != EE_OK && voice.find('-') != std::string::npos) {
            std::string shortVoice = voice.substr(0, voice.find('-'));
            err = espeak_SetVoiceByName(shortVoice.c_str());
        }
        if (err != EE_OK && voice.find('_') != std::string::npos) {
            std::string dashed = voice;
            for (char &c : dashed) if (c == '_') c = '-';
            err = espeak_SetVoiceByName(dashed.c_str());
        }
        if (err == EE_OK) {
            g_current_voice = voice;
        } else {
            LOGE("espeak_SetVoiceByName(%s) failed", voice.c_str());
        }
    }

    std::string phonemes;
    const void *ptr = input.c_str();
    while (ptr != nullptr) {
        const char *cur = static_cast<const char *>(ptr);
        if (*cur == '\0') break;
        const char *out = espeak_TextToPhonemes(&ptr, espeakCHARS_UTF8, espeakPHONEMES_IPA);
        if (out != nullptr && out[0] != '\0') {
            if (!phonemes.empty() && phonemes.back() != ' ') {
                phonemes.push_back(' ');
            }
            phonemes.append(out);
        }
        if (ptr == cur) break;
    }
    return env->NewStringUTF(phonemes.c_str());
}

} // extern "C"
