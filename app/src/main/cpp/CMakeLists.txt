# Native analysis front end for Automix.
#
# Phase 1: whole-track DSP analysis (tempo/key/energy/structure via
# autocorrelation, no ML model). Phase 2 adds the log-mel front end the
# Beat This! ONNX beat/downbeat model reads (mel_spectrogram.cpp / mel_jni.cpp).
# Phase 3 adds the linear-frequency STFT the open-unmix vocal-separation model
# reads (vocal_spectrogram.cpp / vocal_jni.cpp). Both models themselves run
# through ONNX Runtime on the Kotlin side, not here. The shared analyzer
# sources live under the repo's root `native/` tree rather than here, so a
# later phase adding a Rubber Band-based transition renderer can add sources
# to that same tree without duplicating this module.

cmake_minimum_required(VERSION 3.22.1)
project(bitchord_analysis LANGUAGES C CXX)

get_filename_component(BITCHORD_NATIVE_DIR
    "${CMAKE_CURRENT_SOURCE_DIR}/../../../../native"
    ABSOLUTE)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(bitchord_analysis SHARED
    ${BITCHORD_NATIVE_DIR}/analyzer/audio_analysis.cpp
    ${BITCHORD_NATIVE_DIR}/analyzer/tempo_analysis.cpp
    ${BITCHORD_NATIVE_DIR}/analyzer/resampler.cpp
    ${BITCHORD_NATIVE_DIR}/analyzer/mel_spectrogram.cpp
    ${BITCHORD_NATIVE_DIR}/analyzer/vocal_spectrogram.cpp
    jni/analysis_jni.cpp
    jni/mel_jni.cpp
    jni/vocal_jni.cpp
)

target_include_directories(bitchord_analysis PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${BITCHORD_NATIVE_DIR}
)

# -ffast-math is deliberately NOT enabled: the analyzer's log/mel-adjacent
# arithmetic (see audio_analysis.cpp) is tuned against exact IEEE behaviour.
target_compile_options(bitchord_analysis PRIVATE -O3 -fvisibility=hidden)

find_library(log-lib log)
target_link_libraries(bitchord_analysis ${log-lib})

# 16KB page-size support (Android 15+ 16KB kernels, Play requirement): align
# LOAD segments to 16KB. A superset of 4KB alignment, so 4KB devices are
# unaffected. APK-side alignment of uncompressed .so files is handled by AGP.
target_link_options(bitchord_analysis PRIVATE "-Wl,-z,max-page-size=16384")

# Automix's loop mix: two Signalsmith Stretch decks looping whole bars on a
# ramping tempo, rendered inside the outgoing player's audio sink. Signalsmith
# Stretch and its FFT (signalsmith-linear) are MIT and header-only, vendored
# under native/third_party. Fast-math is safe here (nothing in it depends on
# exact IEEE behaviour) and lets the STFT's complex arithmetic vectorise.
add_library(bitchord_loopmix SHARED
    ${BITCHORD_NATIVE_DIR}/loopmix/loop_mix_renderer.cpp
    jni/loopmix_jni.cpp
)
target_include_directories(bitchord_loopmix PRIVATE
    ${BITCHORD_NATIVE_DIR}
    ${BITCHORD_NATIVE_DIR}/third_party
)
target_compile_options(bitchord_loopmix PRIVATE -O3 -ffast-math -fvisibility=hidden -Wno-unused-parameter)
target_link_options(bitchord_loopmix PRIVATE "-Wl,-z,max-page-size=16384")

# DSD playback (DSF/DFF). The decimator turns 1-bit DSD into float PCM for
# DsdExtractor; DST is the lossless compression SACD rips use inside DFF.
# DST is LGPL (see dsd/dst/NOTICE.md), so it is a library of its own that can
# be rebuilt or swapped without touching the rest.
add_library(bitchord_dsd SHARED dsd/dsd_decimator.cpp)
target_compile_options(bitchord_dsd PRIVATE -O3 -fno-fast-math -ffp-contract=off -fvisibility=hidden)
target_link_options(bitchord_dsd PRIVATE "-Wl,-z,max-page-size=16384")

add_library(bitchord_dst SHARED dsd/dst/decoder.c dsd/dst/jni.cpp)
target_compile_options(bitchord_dst PRIVATE -O3 -fno-strict-aliasing -fvisibility=hidden)
target_link_options(bitchord_dst PRIVATE "-Wl,-z,max-page-size=16384")

# Bit-perfect output (see playback/audio/bitperfect). AAudio exclusive streams
# through Oboe, built from a pinned release with its format/rate conversion
# compiled out: a stream that needed converting is one this library rejects.
# Oboe is Apache-2.0; exclusive_output.cpp is adapted from Mornye (LGPL-3.0).
include(FetchContent)
set(OBOE_DISABLE_CONVERSION ON CACHE BOOL "" FORCE)
FetchContent_Declare(oboe
    URL https://github.com/google/oboe/archive/refs/tags/1.11.0.tar.gz
    URL_HASH SHA256=0ccf2110640a2b4489f1c93a404f2978656b434d8c5dc9cb6258f9cc95c79b15)
FetchContent_MakeAvailable(oboe)

add_library(bitchord_exclusive SHARED bitperfect/exclusive_output.cpp)
target_compile_options(bitchord_exclusive PRIVATE -O2 -Wall -Wextra -fvisibility=hidden)
target_link_libraries(bitchord_exclusive PRIVATE oboe ${log-lib})
# Only JNI is public: Oboe is static, and its symbols must not keep otherwise
# unused code alive or be exported from this library.
target_link_options(bitchord_exclusive PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,--gc-sections"
    "-Wl,--version-script,${CMAKE_CURRENT_SOURCE_DIR}/bitperfect/exports.map")
set_property(TARGET bitchord_exclusive APPEND PROPERTY LINK_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/bitperfect/exports.map")

# Direct USB output: a userspace USB Audio Class driver on libusb, so a DAC
# can be streamed to without Android's mixer on any Android version. libusb
# (LGPL-2.1) is built from its pinned release using the source list and
# config.h it ships for Android (android/jni/libusb.mk). The transport is
# adapted from Mornye's Rust driver (LGPL-3.0).
# Two copies of the same release: CMake tries them in order, both checked
# against the hash. GitHub's release downloads intermittently refuse CI runners
# (HTTP 618), and a failed fetch fails the whole build.
FetchContent_Declare(libusb
    URL https://github.com/libusb/libusb/releases/download/v1.0.27/libusb-1.0.27.tar.bz2
        https://downloads.sourceforge.net/project/libusb/libusb-1.0/libusb-1.0.27/libusb-1.0.27.tar.bz2
    URL_HASH SHA256=ffaa41d741a8a3bee244ac8e54a72ea05bf2879663c098c82fc5757853441575)
FetchContent_MakeAvailable(libusb)
add_library(bitchord_libusb STATIC
    ${libusb_SOURCE_DIR}/libusb/core.c
    ${libusb_SOURCE_DIR}/libusb/descriptor.c
    ${libusb_SOURCE_DIR}/libusb/hotplug.c
    ${libusb_SOURCE_DIR}/libusb/io.c
    ${libusb_SOURCE_DIR}/libusb/sync.c
    ${libusb_SOURCE_DIR}/libusb/strerror.c
    ${libusb_SOURCE_DIR}/libusb/os/linux_usbfs.c
    ${libusb_SOURCE_DIR}/libusb/os/events_posix.c
    ${libusb_SOURCE_DIR}/libusb/os/threads_posix.c
    ${libusb_SOURCE_DIR}/libusb/os/linux_netlink.c)
target_include_directories(bitchord_libusb
    PRIVATE ${libusb_SOURCE_DIR}/android ${libusb_SOURCE_DIR}/libusb/os
    PUBLIC ${libusb_SOURCE_DIR}/libusb)
target_compile_options(bitchord_libusb PRIVATE -O2 -fvisibility=hidden -pthread -w)
set_target_properties(bitchord_libusb PROPERTIES POSITION_INDEPENDENT_CODE ON)

add_library(bitchord_usb SHARED bitperfect/usb_transport.cpp)
target_compile_options(bitchord_usb PRIVATE -O2 -Wall -Wextra -fvisibility=hidden)
target_link_libraries(bitchord_usb PRIVATE bitchord_libusb ${log-lib})
target_link_options(bitchord_usb PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,--gc-sections"
    "-Wl,--version-script,${CMAKE_CURRENT_SOURCE_DIR}/bitperfect/exports.map")
set_property(TARGET bitchord_usb APPEND PROPERTY LINK_DEPENDS
    "${CMAKE_CURRENT_SOURCE_DIR}/bitperfect/exports.map")

# Multilingual on-device Whisper speech recognition for Vio (Beta).
# Built from upstream ggml-org/whisper.cpp (MIT License) with zero bundled models:
# users optionally download Base (~142 MB), Compact Turbo Q5 (~574 MB), or Turbo (~1.62 GB).
set(VIO_SAVED_BUILD_SHARED_LIBS ${BUILD_SHARED_LIBS})
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_CURL OFF CACHE BOOL "" FORCE)
set(WHISPER_SDL2 OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
FetchContent_Declare(whispercpp
    URL https://github.com/ggml-org/whisper.cpp/archive/refs/tags/v1.9.6.tar.gz)
FetchContent_MakeAvailable(whispercpp)

add_library(vio_whisper SHARED vio/vio_whisper_jni.cpp)
target_include_directories(vio_whisper PRIVATE
    ${whispercpp_SOURCE_DIR}/include
    ${whispercpp_SOURCE_DIR}/ggml/include)
target_compile_options(vio_whisper PRIVATE -O3 -fvisibility=hidden)
target_link_libraries(vio_whisper PRIVATE whisper ${log-lib})
target_link_options(vio_whisper PRIVATE "-Wl,-z,max-page-size=16384")
set(BUILD_SHARED_LIBS ${VIO_SAVED_BUILD_SHARED_LIBS})

# Real eSpeak-NG 1.52.0 native phonemizer for Piper VITS voices across all 63+ languages (GPL-3.0).
FetchContent_Declare(espeakng
    URL https://github.com/espeak-ng/espeak-ng/archive/refs/tags/1.52.0.tar.gz)
FetchContent_Populate(espeakng)

add_library(vio_ucd STATIC
    ${espeakng_SOURCE_DIR}/src/ucd-tools/src/case.c
    ${espeakng_SOURCE_DIR}/src/ucd-tools/src/categories.c
    ${espeakng_SOURCE_DIR}/src/ucd-tools/src/ctype.c
    ${espeakng_SOURCE_DIR}/src/ucd-tools/src/proplist.c
    ${espeakng_SOURCE_DIR}/src/ucd-tools/src/scripts.c
    ${espeakng_SOURCE_DIR}/src/ucd-tools/src/tostring.c)
set_target_properties(vio_ucd PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(vio_ucd PUBLIC ${espeakng_SOURCE_DIR}/src/ucd-tools/src/include)
target_compile_options(vio_ucd PRIVATE -O3 -fvisibility=hidden -w)

add_library(vio_espeak STATIC
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/common.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/mnemonics.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/error.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/ieee80.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/compiledata.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/compiledict.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/dictionary.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/encoding.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/intonation.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/langopts.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/numbers.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/phoneme.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/phonemelist.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/readclause.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/setlengths.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/soundicon.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/spect.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/ssml.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/synthdata.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/synthesize.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/tr_languages.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/translate.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/translateword.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/voices.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/wavegen.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/speech.c
    ${espeakng_SOURCE_DIR}/src/libespeak-ng/espeak_api.c)
set_target_properties(vio_espeak PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(vio_espeak PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/vio/espeak_config
    ${espeakng_SOURCE_DIR}/src/include
    ${espeakng_SOURCE_DIR}/src/include/compat
    ${espeakng_SOURCE_DIR}/src/libespeak-ng)
target_compile_definitions(vio_espeak PRIVATE
    LIBESPEAK_NG_EXPORT=1
    PATH_ESPEAK_DATA="/data/local/tmp/espeak-ng-data")
target_compile_options(vio_espeak PRIVATE -O3 -fvisibility=hidden -fno-exceptions -fwrapv -w)
target_link_libraries(vio_espeak PRIVATE vio_ucd m)

add_library(vio_piper SHARED vio/vio_piper_jni.cpp)
target_include_directories(vio_piper PRIVATE ${espeakng_SOURCE_DIR}/src/include)
target_compile_options(vio_piper PRIVATE -O3 -fvisibility=hidden)
target_link_libraries(vio_piper PRIVATE vio_espeak ${log-lib})
target_link_options(vio_piper PRIVATE "-Wl,-z,max-page-size=16384")

# Software Acoustic Echo Cancellation (WebRTC AEC3, BSD-3-Clause) using speaker reference frames.
FetchContent_Declare(webrtc_aec3
    URL https://github.com/Enaium/webrtc-aec3/archive/4252234fc2101396d30820ada8c9fc28050cc697.tar.gz)
FetchContent_Populate(webrtc_aec3)

file(GLOB_RECURSE VIO_AEC3_SRC
    "${webrtc_aec3_SOURCE_DIR}/src/*.cc"
    "${webrtc_aec3_SOURCE_DIR}/src/*.c"
    "${webrtc_aec3_SOURCE_DIR}/src/*.cpp"
)
if(NOT (ANDROID_ABI STREQUAL "x86" OR ANDROID_ABI STREQUAL "x86_64"))
    list(FILTER VIO_AEC3_SRC EXCLUDE REGEX ".*_(avx2|sse2|sse)\\.cc$")
else()
    foreach(_vio_src ${VIO_AEC3_SRC})
        if(_vio_src MATCHES ".*_avx2\\.cc$")
            set_source_files_properties(${_vio_src} PROPERTIES COMPILE_OPTIONS "-mavx2;-mfma")
        elseif(_vio_src MATCHES ".*_(sse2|sse)\\.cc$")
            set_source_files_properties(${_vio_src} PROPERTIES COMPILE_OPTIONS "-msse2")
        endif()
    endforeach()
endif()
if(NOT (ANDROID_ABI STREQUAL "arm64-v8a"))
    list(FILTER VIO_AEC3_SRC EXCLUDE REGEX ".*_neon\\.cc$")
endif()

add_library(vio_aec3 STATIC ${VIO_AEC3_SRC})
set_target_properties(vio_aec3 PROPERTIES POSITION_INDEPENDENT_CODE ON CXX_STANDARD 20 CXX_STANDARD_REQUIRED ON)
target_compile_definitions(vio_aec3 PUBLIC WEBRTC_POSIX=1 WEBRTC_LINUX=1)
target_compile_options(vio_aec3 PRIVATE -O3 -fvisibility=hidden -Wno-deprecated -w)
target_include_directories(vio_aec3 PUBLIC
    ${webrtc_aec3_SOURCE_DIR}/src
    ${webrtc_aec3_SOURCE_DIR}/src/api
    ${webrtc_aec3_SOURCE_DIR}/src/base/rtc_base
    ${webrtc_aec3_SOURCE_DIR}/src/base
    ${webrtc_aec3_SOURCE_DIR}/src/base/system_wrappers/include
    ${webrtc_aec3_SOURCE_DIR}/src/audio_processing
    ${webrtc_aec3_SOURCE_DIR}/src/absl
    ${webrtc_aec3_SOURCE_DIR}/src/base/jsoncpp/include
    ${webrtc_aec3_SOURCE_DIR}/src/audio_processing/aec3
    ${webrtc_aec3_SOURCE_DIR}/src/audio_processing/resampler
    ${webrtc_aec3_SOURCE_DIR}/src/audio_processing/logging
    ${webrtc_aec3_SOURCE_DIR}/src/audio_processing/include
    ${webrtc_aec3_SOURCE_DIR}/src/audio_processing/utility
    ${webrtc_aec3_SOURCE_DIR}/src/rtc_base/experiments
    ${webrtc_aec3_SOURCE_DIR}/src/common_audio
    ${webrtc_aec3_SOURCE_DIR}/src/common_audio/third_party/ooura/fft_size_128
)

add_library(vio_aec3_jni SHARED vio/vio_aec3_jni.cpp)
set_target_properties(vio_aec3_jni PROPERTIES CXX_STANDARD 20 CXX_STANDARD_REQUIRED ON)
target_compile_options(vio_aec3_jni PRIVATE -O3 -fvisibility=hidden -w)
target_link_libraries(vio_aec3_jni PRIVATE vio_aec3 ${log-lib})
target_link_options(vio_aec3_jni PRIVATE "-Wl,-z,max-page-size=16384")

# Host/emulator native tests are opt-in so ordinary app builds do not grow a
# second test executable. The policy header has no libusb dependency.
option(BCHORD_BUILD_NATIVE_TESTS "Build BitChord native regression tests" OFF)
if(BCHORD_BUILD_NATIVE_TESTS)
    enable_testing()
    add_executable(iso_packet_policy_test tests/iso_packet_policy_test.cpp)
    target_include_directories(iso_packet_policy_test PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
    target_compile_options(iso_packet_policy_test PRIVATE -std=c++17 -Wall -Wextra)
    add_test(NAME iso_packet_policy_test COMMAND iso_packet_policy_test)

    add_executable(usb_stream_test bitperfect/tests/usb_stream_test.cpp)
    target_include_directories(usb_stream_test PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/bitperfect)
    target_compile_options(usb_stream_test PRIVATE -std=c++17 -Wall -Wextra)
    add_test(NAME usb_stream_test COMMAND usb_stream_test)
endif()
