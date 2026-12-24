#include <jni.h>
#include <string>
#include <vector>
#include <algorithm>
#include <chrono>
#include <android/log.h>
#include "whisper.h"

#define LOG_TAG "VetroWhisperJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_voice_assistant_WhisperNativeBridge_nativeInit(
        JNIEnv *env,
        jobject /* thiz */,
        jstring jModelPath) {
    if (jModelPath == nullptr) return 0L;
    const char *path = env->GetStringUTFChars(jModelPath, nullptr);
    if (path == nullptr) return 0L;

    struct whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    cparams.flash_attn = false;

    struct whisper_context *ctx = whisper_init_from_file_with_params(path, cparams);
    env->ReleaseStringUTFChars(jModelPath, path);

    if (ctx == nullptr) {
        LOGE("whisper_init_from_file_with_params failed");
        return 0L;
    }
    LOGI("Initialized whisper.cpp native context");
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT jbyteArray JNICALL
Java_com_music_bitchord_voice_assistant_WhisperNativeBridge_nativeTranscribe(
        JNIEnv *env,
        jobject /* thiz */,
        jlong handle,
        jfloatArray jSamples,
        jstring jLanguage,
        jstring jInitialPrompt,
        jint nThreads) {
    auto emptyBytes = [&]() -> jbyteArray {
        return env->NewByteArray(0);
    };
    auto *ctx = reinterpret_cast<struct whisper_context *>(handle);
    if (ctx == nullptr || jSamples == nullptr) return emptyBytes();

    jsize count = env->GetArrayLength(jSamples);
    if (count <= 0) return emptyBytes();

    std::vector<float> pcm(static_cast<size_t>(count));
    env->GetFloatArrayRegion(jSamples, 0, count, pcm.data());

    const char *langCStr = (jLanguage != nullptr) ? env->GetStringUTFChars(jLanguage, nullptr) : nullptr;
    std::string lang = (langCStr != nullptr && langCStr[0] != '\0') ? langCStr : "auto";
    if (langCStr != nullptr) env->ReleaseStringUTFChars(jLanguage, langCStr);

    const char *promptCStr = (jInitialPrompt != nullptr) ? env->GetStringUTFChars(jInitialPrompt, nullptr) : nullptr;
    std::string prompt = (promptCStr != nullptr) ? promptCStr : "";
    if (promptCStr != nullptr) env->ReleaseStringUTFChars(jInitialPrompt, promptCStr);

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = std::max(1, std::min(4, static_cast<int>(nThreads)));
    params.translate = false;
    params.language = lang.c_str();
    if (!prompt.empty()) {
        params.initial_prompt = prompt.c_str();
    }
    params.detect_language = false; // NOTE: "auto" in params.language auto-detects AND decodes; detect_language=true aborts before decoding!
    params.no_context = true;
    params.no_timestamps = true;
    params.single_segment = true;
    params.max_tokens = 28;
    params.suppress_blank = true;
    params.suppress_nst = true;
    params.no_speech_thold = 0.65f;
    params.logprob_thold = -1.5f;
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.greedy.best_of = 1;
    // Scale encoder audio_ctx tightly to actual clip length for short wake/command bursts
    // so mobile CPUs don't run 1500 frames (30s) of attention on a 1–3s utterance (~5-7x faster).
    const double secs = static_cast<double>(count) / 16000.0;
    if (secs <= 12.0) {
        int ctxFrames = static_cast<int>((secs + 0.85) * 50.0);
        ctxFrames = ((ctxFrames + 63) / 64) * 64;
        if (ctxFrames < 96) ctxFrames = 96;
        if (ctxFrames > 1500) ctxFrames = 1500;
        params.audio_ctx = ctxFrames;
    }

    const auto t0 = std::chrono::steady_clock::now();
    if (whisper_full(ctx, params, pcm.data(), static_cast<int>(pcm.size())) != 0) {
        LOGE("whisper_full failed");
        return emptyBytes();
    }

    const int nSegments = whisper_full_n_segments(ctx);
    std::string out;
    for (int i = 0; i < nSegments; ++i) {
        if (whisper_full_get_segment_no_speech_prob(ctx, i) > 0.85f) {
            continue;
        }
        const char *seg = whisper_full_get_segment_text(ctx, i);
        if (seg != nullptr) {
            out.append(seg);
        }
    }
    const auto elapsedMs = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0).count();
    LOGI("whisper_full (%d samples, lang=%s) took %lld ms",
         static_cast<int>(pcm.size()), lang.c_str(), static_cast<long long>(elapsedMs));

    // Return raw UTF-8 bytes rather than NewStringUTF so partial BPE sequences or 4-byte symbols can never SIGABRT ART.
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(out.size()));
    if (arr != nullptr && !out.empty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte *>(out.data()));
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_voice_assistant_WhisperNativeBridge_nativeFree(
        JNIEnv * /* env */,
        jobject /* thiz */,
        jlong handle) {
    auto *ctx = reinterpret_cast<struct whisper_context *>(handle);
    if (ctx != nullptr) {
        whisper_free(ctx);
        LOGI("Released whisper.cpp native context");
    }
}

} // extern "C"
