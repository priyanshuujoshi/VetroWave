#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>
#include <vector>
#include <android/log.h>

#include "api/echo_canceller3_config.h"
#include "api/echo_canceller3_factory.h"
#include "api/echo_control.h"
#include "api/environment.h"
#include "audio_processing/audio_buffer.h"

#define AEC_TAG "VetroAec3JNI"
#define AECLOGE(...) __android_log_print(ANDROID_LOG_ERROR, AEC_TAG, __VA_ARGS__)

namespace {
constexpr int kSampleRate = 16000;
constexpr int kChannels = 1;
constexpr int kFrameSamples = 160; // 10ms @ 16kHz

struct Aec3Holder {
    webrtc::Environment env;
    std::unique_ptr<webrtc::EchoControl> control;
    webrtc::AudioBuffer renderBuf{kSampleRate, kChannels, kSampleRate, kChannels, kSampleRate, kChannels};
    webrtc::AudioBuffer captureBuf{kSampleRate, kChannels, kSampleRate, kChannels, kSampleRate, kChannels};
};
} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_voice_assistant_VioAec3Engine_nativeCreate(
        JNIEnv * /* env */,
        jobject /* thiz */) {
    try {
        auto holder = std::make_unique<Aec3Holder>();
        webrtc::EchoCanceller3Config cfg;
        cfg.delay.default_delay = 25; // ~100ms initial bulk delay estimate
        cfg.filter.initial_state_seconds = 0.5f;
        cfg.filter.conservative_initial_phase = false;
        webrtc::EchoCanceller3Factory factory(cfg);
        holder->control = factory.Create(holder->env, kSampleRate, kChannels, kChannels);
        if (!holder->control) return 0L;
        return reinterpret_cast<jlong>(holder.release());
    } catch (...) {
        AECLOGE("AEC3 nativeCreate failed");
        return 0L;
    }
}

JNIEXPORT jfloat JNICALL
Java_com_music_bitchord_voice_assistant_VioAec3Engine_nativeProcess10ms(
        JNIEnv *env,
        jobject /* thiz */,
        jlong handle,
        jshortArray jNearPcm,
        jint nearOffset,
        jshortArray jFarPcm,
        jint farOffset,
        jshortArray jOutPcm,
        jint outOffset,
        jboolean farValid) {
    auto *holder = reinterpret_cast<Aec3Holder *>(handle);
    if (holder == nullptr || !holder->control || jNearPcm == nullptr || jOutPcm == nullptr) return 0.0f;
    if (nearOffset < 0 || outOffset < 0) return 0.0f;
    const jsize nearLen = env->GetArrayLength(jNearPcm);
    const jsize outLen = env->GetArrayLength(jOutPcm);
    if (nearOffset + kFrameSamples > nearLen || outOffset + kFrameSamples > outLen) return 0.0f;

    int16_t nearFrame[kFrameSamples];
    int16_t farFrame[kFrameSamples];
    int16_t outFrame[kFrameSamples];
    env->GetShortArrayRegion(jNearPcm, nearOffset, kFrameSamples, nearFrame);
    if (env->ExceptionCheck()) { env->ExceptionClear(); return 0.0f; }

    try {
        if (farValid && jFarPcm != nullptr && farOffset >= 0 && farOffset + kFrameSamples <= env->GetArrayLength(jFarPcm)) {
            env->GetShortArrayRegion(jFarPcm, farOffset, kFrameSamples, farFrame);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
            } else {
                float *const *rCh = holder->renderBuf.channels();
                for (int i = 0; i < kFrameSamples; ++i) {
                    rCh[0][i] = static_cast<float>(farFrame[i]);
                }
                holder->control->AnalyzeRender(&holder->renderBuf);
            }
        }

        float *const *cCh = holder->captureBuf.channels();
        double inEnergy = 0.0;
        for (int i = 0; i < kFrameSamples; ++i) {
            float v = static_cast<float>(nearFrame[i]);
            cCh[0][i] = v;
            inEnergy += static_cast<double>(v) * static_cast<double>(v);
        }
        holder->control->AnalyzeCapture(&holder->captureBuf);
        holder->control->ProcessCapture(&holder->captureBuf, false);

        double outEnergy = 0.0;
        for (int i = 0; i < kFrameSamples; ++i) {
            float clipped = std::max(-32768.0f, std::min(32767.0f, cCh[0][i]));
            outFrame[i] = static_cast<int16_t>(clipped);
            outEnergy += static_cast<double>(clipped) * static_cast<double>(clipped);
        }
        env->SetShortArrayRegion(jOutPcm, outOffset, kFrameSamples, outFrame);
        if (env->ExceptionCheck()) { env->ExceptionClear(); return 0.0f; }

        if (inEnergy < 1e-6) return 0.0f;
        double erle = 10.0 * std::log10(std::max(inEnergy, 1.0) / std::max(outEnergy, 1.0));
        return static_cast<jfloat>(erle);
    } catch (...) {
        AECLOGE("AEC3 nativeProcess10ms exception suppressed");
        return 0.0f;
    }
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_voice_assistant_VioAec3Engine_nativeDestroy(
        JNIEnv * /* env */,
        jobject /* thiz */,
        jlong handle) {
    auto *holder = reinterpret_cast<Aec3Holder *>(handle);
    delete holder;
}

} // extern "C"
