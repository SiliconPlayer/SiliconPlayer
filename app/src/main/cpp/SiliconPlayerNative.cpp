#include <jni.h>
#define SP_LOG_MODULE "SiliconPlayerNative"
#include "SiliconLog.h"
#include "engine_api.h"

#include <cmath>
#include <cstdint>
#include <exception>
#include <string>
#include <vector>

namespace {

class JniString {
public:
    JniString(JNIEnv* env, jstring value) : env_(env), value_(value),
        chars_(value ? env->GetStringUTFChars(value, nullptr) : nullptr) {}
    ~JniString() {
        if (chars_) env_->ReleaseStringUTFChars(value_, chars_);
    }
    JniString(const JniString&) = delete;
    JniString& operator=(const JniString&) = delete;
    const char* get() const { return chars_; }

private:
    JNIEnv* env_;
    jstring value_;
    const char* chars_;
};

class JniFloats {
public:
    JniFloats(JNIEnv* env, jfloatArray array, jint releaseMode) :
        env_(env), array_(array), releaseMode_(releaseMode),
        size_(array ? env->GetArrayLength(array) : 0),
        data_(array ? env->GetFloatArrayElements(array, nullptr) : nullptr) {}
    ~JniFloats() {
        if (data_) env_->ReleaseFloatArrayElements(array_, data_, releaseMode_);
    }
    JniFloats(const JniFloats&) = delete;
    JniFloats& operator=(const JniFloats&) = delete;
    float* get() const { return data_; }
    size_t size() const { return static_cast<size_t>(size_); }

private:
    JNIEnv* env_;
    jfloatArray array_;
    jint releaseMode_;
    jsize size_;
    jfloat* data_;
};

jstring toJString(JNIEnv* env, SpString text) {
    jstring result = env->NewStringUTF(text.data ? text.data : "");
    siliconplayer_engine_free(text.data);
    return result;
}

jobjectArray toJStringArray(JNIEnv* env, SpStringArray strings) {
    if (!strings.data) return nullptr;
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = stringClass ? env->NewObjectArray(static_cast<jsize>(strings.length), stringClass, nullptr) : nullptr;
    if (result) {
        for (size_t i = 0; i < strings.length && !env->ExceptionCheck(); ++i) {
            const char* text = strings.data[i].data;
            if (!text) continue;
            jstring value = env->NewStringUTF(text);
            env->SetObjectArrayElement(result, static_cast<jsize>(i), value);
            env->DeleteLocalRef(value);
        }
    }
    siliconplayer_engine_free_strings(strings);
    return result;
}

jfloatArray toJFloatArray(JNIEnv* env, SpFloatArray values) {
    if (!values.data) return nullptr;
    jfloatArray result = env->NewFloatArray(static_cast<jsize>(values.length));
    if (result && values.length) {
        env->SetFloatArrayRegion(result, 0, static_cast<jsize>(values.length), values.data);
    }
    siliconplayer_engine_free(values.data);
    return result;
}

jintArray toJIntArray(JNIEnv* env, SpIntArray values) {
    if (!values.data) return nullptr;
    jintArray result = env->NewIntArray(static_cast<jsize>(values.length));
    if (result && values.length) {
        env->SetIntArrayRegion(result, 0, static_cast<jsize>(values.length), values.data);
    }
    siliconplayer_engine_free(values.data);
    return result;
}

jbooleanArray toJBooleanArray(JNIEnv* env, SpByteArray values) {
    if (!values.data) return nullptr;
    jbooleanArray result = env->NewBooleanArray(static_cast<jsize>(values.length));
    if (result && values.length) {
        env->SetBooleanArrayRegion(result, 0, static_cast<jsize>(values.length), reinterpret_cast<const jboolean*>(values.data));
    }
    siliconplayer_engine_free(values.data);
    return result;
}

jbyteArray toJByteArray(JNIEnv* env, SpByteArray values) {
    if (!values.data) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(values.length));
    if (result && values.length) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(values.length), reinterpret_cast<const jbyte*>(values.data));
    }
    siliconplayer_engine_free(values.data);
    return result;
}

jobjectArray toJTrackMetadata(JNIEnv* env, SpTrackMetadata metadata) {
    struct Cleanup {
        SpTrackMetadata data;
        ~Cleanup() { siliconplayer_engine_free_track_metadata(data); }
    } cleanup{metadata};
    if (!metadata.valid) return nullptr;
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    jobjectArray result = env->NewObjectArray(4, stringClass, nullptr);
    if (!result) return nullptr;
    const SpString fields[] = {metadata.title, metadata.artist, metadata.album};
    for (jsize i = 0; i < 3 && !env->ExceptionCheck(); ++i) {
        if (!fields[i].data || fields[i].length == 0) continue;
        jstring value = env->NewStringUTF(fields[i].data);
        env->SetObjectArrayElement(result, i, value);
        env->DeleteLocalRef(value);
    }
    if (!env->ExceptionCheck() && std::isfinite(metadata.duration_seconds) && metadata.duration_seconds > 0.0) {
        std::string duration = std::to_string(metadata.duration_seconds);
        jstring value = env->NewStringUTF(duration.c_str());
        env->SetObjectArrayElement(result, 3, value);
        env->DeleteLocalRef(value);
    }
    return result;
}
}

#define SP_JNI_CATCH(fallback) \
    catch (const std::exception& error) { \
        LOGE("%s: %s", __func__, error.what()); \
        return fallback; \
    } catch (...) { \
        LOGE("%s: unexpected exception", __func__); \
        return fallback; \
    }

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
    siliconplayer_engine_initialize();
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT void JNICALL JNI_OnUnload(JavaVM*, void*) {
    siliconplayer_set_io_provider(nullptr);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_installRustIoProvider(
        JNIEnv* env, jobject, jlongArray addresses) {
    if (!addresses || env->GetArrayLength(addresses) != 6) return;
    jlong pointers[6]{};
    env->GetLongArrayRegion(addresses, 0, 6, pointers);
    if (env->ExceptionCheck()) return;
    SpIoProvider provider{};
    provider.resolve_archive_companion = reinterpret_cast<decltype(provider.resolve_archive_companion)>(static_cast<uintptr_t>(pointers[0]));
    provider.open_smb_avio = reinterpret_cast<decltype(provider.open_smb_avio)>(static_cast<uintptr_t>(pointers[1]));
    provider.read_smb_avio = reinterpret_cast<decltype(provider.read_smb_avio)>(static_cast<uintptr_t>(pointers[2]));
    provider.get_smb_avio_size = reinterpret_cast<decltype(provider.get_smb_avio_size)>(static_cast<uintptr_t>(pointers[3]));
    provider.close_smb_avio = reinterpret_cast<decltype(provider.close_smb_avio)>(static_cast<uintptr_t>(pointers[4]));
    provider.cancel_smb_avio = reinterpret_cast<decltype(provider.cancel_smb_avio)>(static_cast<uintptr_t>(pointers[5]));
    siliconplayer_set_io_provider(&provider);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stringFromJNI(JNIEnv* env, jobject) {
    return env->NewStringUTF("Hello from Miniaudio C++");
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isAudioBackendSupported(JNIEnv*, jobject, jint backendId) try {
    return siliconplayer_engine_is_audio_backend_supported(backendId);
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_startEngine(JNIEnv*, jobject) try {
    siliconplayer_engine_start();
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stopEngine(JNIEnv*, jobject) try {
    siliconplayer_engine_stop_async();
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stopEngineSync(JNIEnv*, jobject) try {
    siliconplayer_engine_stop();
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineSyncNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_stopEngineSync(env, thiz);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_isEnginePlaying(JNIEnv*, jobject) try {
    return siliconplayer_engine_is_playing();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_loadAudio(JNIEnv* env, jobject, jstring path) try {
    JniString pathChars(env, path);
    siliconplayer_engine_load_audio(pathChars.get());
} SP_JNI_CATCH()

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getSupportedExtensions(JNIEnv* env, jobject) try {
    return toJStringArray(env, siliconplayer_engine_get_supported_extensions());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getDuration(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_duration();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getPosition(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_position();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeNaturalEndEvent(JNIEnv*, jobject) try {
    return siliconplayer_engine_consume_natural_end_event();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeTransportErrorEvent(JNIEnv*, jobject) try {
    return siliconplayer_engine_consume_transport_error_event();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeDecoderFallbackEvent(JNIEnv* env, jobject) try {
    return toJStringArray(env, siliconplayer_engine_consume_decoder_fallback_event());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeDecoderNoticeEvent(JNIEnv* env, jobject) try {
    return toJStringArray(env, siliconplayer_engine_consume_decoder_notice_event());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_seekTo(JNIEnv*, jobject, jdouble seconds) try {
    siliconplayer_engine_seek_to(seconds);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_isSeekInProgress(JNIEnv*, jobject) try {
    return siliconplayer_engine_is_seek_in_progress();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setLooping(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_looping(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setRepeatMode(JNIEnv*, jobject, jint mode) try {
    siliconplayer_engine_set_repeat_mode(mode);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setCoreOutputSampleRate(JNIEnv* env, jobject, jstring coreName, jint sampleRateHz) try {
    JniString coreNameChars(env, coreName);
    siliconplayer_engine_set_core_output_sample_rate(coreNameChars.get(), sampleRateHz);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setCoreOption(JNIEnv* env, jobject, jstring coreName, jstring optionName, jstring optionValue) try {
    JniString coreNameChars(env, coreName);
    JniString optionNameChars(env, optionName);
    JniString optionValueChars(env, optionValue);
    siliconplayer_engine_set_core_option(coreNameChars.get(), optionNameChars.get(), optionValueChars.get());
} SP_JNI_CATCH()

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreCapabilities(JNIEnv* env, jobject, jstring coreName) try {
    JniString coreNameChars(env, coreName);
    return siliconplayer_engine_get_core_capabilities(coreNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreRepeatModeCapabilities(JNIEnv* env, jobject, jstring coreName) try {
    JniString coreNameChars(env, coreName);
    return siliconplayer_engine_get_core_repeat_mode_capabilities(coreNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreTimelineMode(JNIEnv* env, jobject, jstring coreName) try {
    JniString coreNameChars(env, coreName);
    return siliconplayer_engine_get_core_timeline_mode(coreNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreOptionApplyPolicy(JNIEnv* env, jobject, jstring coreName, jstring optionName) try {
    JniString coreNameChars(env, coreName);
    JniString optionNameChars(env, optionName);
    return siliconplayer_engine_get_core_option_apply_policy(coreNameChars.get(), optionNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreFixedSampleRateHz(JNIEnv* env, jobject, jstring coreName) try {
    JniString coreNameChars(env, coreName);
    return siliconplayer_engine_get_core_fixed_sample_rate_hz(coreNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setAudioPipelineConfig(JNIEnv*, jobject, jint backendPreference, jint performanceMode, jint bufferPreset, jint resamplerPreference, jboolean allowFallback) try {
    siliconplayer_engine_set_audio_pipeline_config(backendPreference, performanceMode, bufferPreset, resamplerPreference, allowFallback);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeApplyToAllTracks(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_end_fade_apply_to_all_tracks(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeDurationMs(JNIEnv*, jobject, jint durationMs) try {
    siliconplayer_engine_set_end_fade_duration_ms(durationMs);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeCurve(JNIEnv*, jobject, jint curve) try {
    siliconplayer_engine_set_end_fade_curve(curve);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackTitle(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_title());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackArtist(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_artist());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackComposer(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_composer());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackGenre(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_genre());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackAlbum(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_album());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackYear(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_year());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackDate(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_date());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackCopyright(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_copyright());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackComment(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_comment());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackSampleRate(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_track_sample_rate();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_hasNativeSampleRate(JNIEnv*, jobject) try {
    return siliconplayer_engine_has_native_sample_rate();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackChannelCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_track_channel_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepth(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_track_bit_depth();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepthLabel(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_track_bit_depth_label());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getRepeatModeCapabilities(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_repeat_mode_capabilities();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getPlaybackCapabilities(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_playback_capabilities();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTimelineMode(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_timeline_mode();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCurrentDecoderName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_current_decoder_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getDecoderRenderSampleRateHz(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_decoder_render_sample_rate_hz();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getOutputStreamSampleRateHz(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_output_stream_sample_rate_hz();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCurrentFormatLabel(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_current_format_label());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptModuleTypeLong(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_open_mpt_module_type_long());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptTracker(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_open_mpt_tracker());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSongMessage(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_open_mpt_song_message());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptOrderCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_open_mpt_order_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptPatternCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_open_mpt_pattern_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptInstrumentCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_open_mpt_instrument_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSampleCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_open_mpt_sample_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptInstrumentNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_open_mpt_instrument_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSampleNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_open_mpt_sample_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInstrumentNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_xmp_instrument_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSampleNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_xmp_sample_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_xmp_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSongMessage(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_xmp_song_message());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpModuleMd5(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_xmp_module_md5());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpMixerName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_xmp_mixer_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUfmodInfo(JNIEnv* env, jobject, jstring name) try {
    JniString nameChars(env, name);
    return siliconplayer_engine_get_ufmod_info(nameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpChannelCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_channel_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpOrderCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_order_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpPatternCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_pattern_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpTrackCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_track_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInstrumentCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_instrument_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSampleCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_sample_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInitialSpeed(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_initial_speed();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInitialBpm(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_initial_bpm();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpRestartPosition(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_restart_position();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentOrder(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_current_order();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentPattern(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_current_pattern();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentRow(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_current_row();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentTick(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_current_tick();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentSpeed(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_current_speed();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentBpm(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_current_bpm();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpLoopCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_xmp_loop_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ayfly_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyChipName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ayfly_chip_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyPlayerName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ayfly_player_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyMixerName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ayfly_mixer_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyChannelCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_ayfly_channel_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyLoopPointMs(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_ayfly_loop_point_ms();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflySubsongCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_ayfly_subsong_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyCurrentSubsong(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_ayfly_current_subsong();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyInterruptHz(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_ayfly_interrupt_hz();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptChannelVuLevels(JNIEnv* env, jobject) try {
    return toJFloatArray(env, siliconplayer_engine_get_open_mpt_channel_vu_levels());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeSamples(JNIEnv* env, jobject, jint samplesPerChannel) try {
    return toJFloatArray(env, siliconplayer_engine_get_channel_scope_samples(samplesPerChannel));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeCadence(JNIEnv* env, jobject) try {
    return toJIntArray(env, siliconplayer_engine_get_channel_scope_cadence());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOutputShadowMuted(JNIEnv*, jobject, jboolean muted) try {
    siliconplayer_engine_set_output_shadow_muted(muted);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_pushExternalVisualizationSamples(JNIEnv* env, jobject, jfloatArray samples, jint count, jfloat vuLevel) try {
    JniFloats data(env, samples, JNI_ABORT);
    siliconplayer_engine_push_external_visualization_samples(data.get(), data.size(), count, vuLevel);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeTextState(JNIEnv* env, jobject, jint maxChannels) try {
    return toJIntArray(env, siliconplayer_engine_get_channel_scope_text_state(maxChannels));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeDataSerial(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_channel_scope_data_serial();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_computeChannelScopeTriggers(JNIEnv* env, jobject, jfloatArray flatScopeData, jint samplesPerChannel, jint numChannels, jint triggerModeNative, jint algorithmMode, jint triggerWidthSamples, jint sampleRateHz) try {
    JniFloats data(env, flatScopeData, JNI_ABORT);
    return toJIntArray(env, siliconplayer_engine_compute_channel_scope_triggers(
        data.get(), data.size(), samplesPerChannel, numChannels, triggerModeNative,
        algorithmMode, triggerWidthSamples, sampleRateHz));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_resetChannelScopeTriggers(JNIEnv*, jobject) try {
    siliconplayer_engine_reset_channel_scope_triggers();
} SP_JNI_CATCH()

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmGameName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vgm_game_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmSystemName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vgm_system_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmReleaseDate(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vgm_release_date());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmEncodedBy(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vgm_encoded_by());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmNotes(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vgm_notes());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmFileVersion(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vgm_file_version());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmDeviceCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_vgm_device_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAudioSessionId(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_audio_session_id();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmUsedChipList(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vgm_used_chip_list());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmHasLoopPoint(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_vgm_has_loop_point();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegCodecName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ffmpeg_codec_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegContainerName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ffmpeg_container_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegSampleFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ffmpeg_sample_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegChannelLayoutName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ffmpeg_channel_layout_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegEncoderName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_ffmpeg_encoder_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeSystemName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_gme_system_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeGameName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_gme_game_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeCopyright(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_gme_copyright());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeComment(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_gme_comment());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeDumper(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_gme_dumper());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeTrackCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_gme_track_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeVoiceCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_gme_voice_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeHasLoopPoint(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_gme_has_loop_point();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeLoopStartMs(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_gme_loop_start_ms();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeLoopLengthMs(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_gme_loop_length_ms();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2GameName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_lazy_usf2_game_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2Copyright(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_lazy_usf2_copyright());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2Year(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_lazy_usf2_year());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2UsfBy(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_lazy_usf2_usf_by());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2LengthTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_lazy_usf2_length_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2FadeTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_lazy_usf2_fade_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2EnableCompare(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_lazy_usf2_enable_compare();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2EnableFifoFull(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_lazy_usf2_enable_fifo_full();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfGameName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vio2sf_game_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfCopyright(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vio2sf_copyright());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfYear(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vio2sf_year());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfComment(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vio2sf_comment());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfLengthTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vio2sf_length_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfFadeTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_vio2sf_fade_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseGameName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_libupse_game_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseCopyright(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_libupse_copyright());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseYear(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_libupse_year());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseComment(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_libupse_comment());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseLengthTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_libupse_length_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseFadeTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_libupse_fade_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfGameName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_viogsf_game_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfCopyright(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_viogsf_copyright());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfYear(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_viogsf_year());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfComment(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_viogsf_comment());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfLengthTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_viogsf_length_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfFadeTag(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_viogsf_fade_tag());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppCopyright(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_nezplugpp_copyright());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppDetail(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_nezplugpp_detail());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppFormat(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_nezplugpp_format());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppSongVoices(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_nezplugpp_song_voices());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppSubtuneInfo(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_nezplugpp_subtune_info());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthFormat(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_fluidsynth_format());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthSoundfont(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_fluidsynth_soundfont());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthDivision(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_fluidsynth_division());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthChannelsUsed(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_fluidsynth_channels_used());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthLoopInfo(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_fluidsynth_loop_info());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthTracks(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_fluidsynth_tracks();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidClockName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_clock_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidSpeedName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_speed_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCompatibilityName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_compatibility_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidBackendName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_backend_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidChipCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_sid_chip_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidModelSummary(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_model_summary());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCurrentModelSummary(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_current_model_summary());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidBaseAddressSummary(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_base_address_summary());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCommentSummary(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sid_comment_summary());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68FormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68HardwareName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_hardware_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68PlatformName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_platform_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68ReplayName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_replay_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68ReplayRateHz(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_sc68_replay_rate_hz();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68TrackCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_sc68_track_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68AlbumName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_album_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Year(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_year());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Ripper(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_ripper());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Converter(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_converter());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Timer(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_sc68_timer());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68CanAsid(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_sc68_can_asid();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesYm(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_sc68_uses_ym();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesSte(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_sc68_uses_ste();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesAmiga(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_sc68_uses_amiga();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugDescription(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_adplug_description());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugPatternCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_adplug_pattern_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentPattern(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_adplug_current_pattern();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugOrderCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_adplug_order_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentOrder(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_adplug_current_order();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentRow(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_adplug_current_row();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentSpeed(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_adplug_current_speed();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugInstrumentCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_adplug_instrument_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugInstrumentNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_adplug_instrument_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_hively_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyFormatVersion(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_format_version();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyPositionCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_position_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyRestartPosition(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_restart_position();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyTrackLengthRows(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_track_length_rows();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyTrackCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_track_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyInstrumentCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_instrument_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelySpeedMultiplier(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_speed_multiplier();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentPosition(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_current_position();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentRow(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_current_row();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentTempo(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_current_tempo();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyMixGainPercent(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_hively_mix_gain_percent();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyInstrumentNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_hively_instrument_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_klystrack_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackTrackCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_klystrack_track_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackInstrumentCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_klystrack_instrument_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackSongLengthRows(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_klystrack_song_length_rows();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackCurrentRow(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_klystrack_current_row();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackInstrumentNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_klystrack_instrument_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerInstrumentNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_dnfamitracker_instrument_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSampleNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_dnfamitracker_sample_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_dnfamitracker_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSystemName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_dnfamitracker_system_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerExpansionChips(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_dnfamitracker_expansion_chips());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentSongTitle(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_dnfamitracker_current_song_title());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongChannelCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_song_channel_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_song_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerFrameCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_frame_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerRowsPerPattern(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_rows_per_pattern();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongSpeed(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_song_speed();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongTempo(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_song_tempo();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentFrame(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_current_frame();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentRow(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dnfamitracker_current_row();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceInstrumentNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_furnace_instrument_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSampleNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_furnace_sample_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_furnace_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSongVersion(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_song_version();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_furnace_system_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemNames(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_furnace_system_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_system_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSongChannelCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_song_channel_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceInstrumentCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_instrument_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceWavetableCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_wavetable_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSampleCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_sample_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceOrderCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_order_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceRowsPerPattern(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_rows_per_pattern();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentOrder(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_current_order();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentRow(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_current_row();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentTick(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_current_tick();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentSpeed(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_current_speed();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceGrooveLength(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_groove_length();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentHz(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_furnace_current_hz();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_module_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadePlayerName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_player_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleFileName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_module_file_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadePlayerFileName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_player_file_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleMd5(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_module_md5());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionExtension(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_detection_extension());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectedFormatName(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_detected_format_name());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectedFormatVersion(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_uade_detected_format_version());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionByContent(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_detection_by_content();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionIsCustom(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_detection_is_custom();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongMin(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_subsong_min();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongMax(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_subsong_max();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongDefault(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_subsong_default();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeCurrentSubsong(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_current_subsong();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleBytes(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_module_bytes();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSongBytes(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_song_bytes();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongBytes(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_uade_subsong_bytes();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_teardownOutputStream(JNIEnv*, jobject) try {
    siliconplayer_engine_teardown_output_stream();
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_startEngineNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_startEngine(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_startEngineWithPauseResumeFadeNative(JNIEnv*, jobject) try {
    siliconplayer_engine_start_with_pause_resume_fade();
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_stopEngine(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineWithPauseResumeFadeNative(JNIEnv*, jobject) try {
    siliconplayer_engine_stop_with_pause_resume_fade();
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_reconfigureStream(JNIEnv*, jobject, jboolean resumePlayback) try {
    siliconplayer_engine_reconfigure_stream(resumePlayback);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_releaseCurrentDecoderNative(JNIEnv*, jobject) try {
    siliconplayer_engine_release_current_decoder();
} SP_JNI_CATCH()

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isEnginePlayingImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_isEnginePlaying(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_loadAudio(JNIEnv* env, jobject thiz, jstring path) {
    Java_com_flopster101_siliconplayer_MainActivity_loadAudio(env, thiz, path);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_loadAudioWithDecoder(JNIEnv* env, jobject, jstring path, jstring decoderName) try {
    JniString pathChars(env, path);
    JniString decoderNameChars(env, decoderName);
    siliconplayer_engine_load_audio_with_decoder(pathChars.get(), decoderNameChars.get());
} SP_JNI_CATCH()

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderClaimantsForFile(JNIEnv* env, jobject, jstring pathStr) try {
    JniString pathStrChars(env, pathStr);
    return toJStringArray(env, siliconplayer_engine_get_decoder_claimants_for_file(pathStrChars.get()));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderExtensionSupportersForFile(JNIEnv* env, jobject, jstring pathStr) try {
    JniString pathStrChars(env, pathStr);
    return toJStringArray(env, siliconplayer_engine_get_decoder_extension_supporters_for_file(pathStrChars.get()));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setFastTrackSwitchStartupHint(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_fast_track_switch_startup_hint(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSupportedExtensions(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getSupportedExtensions(env, thiz);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDurationImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getDuration(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCoreFixedSampleRateHz(
        JNIEnv* env, jobject thiz, jstring coreName) {
    return Java_com_flopster101_siliconplayer_MainActivity_getCoreFixedSampleRateHz(env, thiz, coreName);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getPositionImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getPosition(env, thiz);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_consumeNaturalEndEventImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_consumeNaturalEndEvent(env, thiz);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_consumeTransportErrorEventImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_consumeTransportErrorEvent(env, thiz);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_consumeDecoderFallbackEventImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_consumeDecoderFallbackEvent(env, thiz);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_consumeDecoderNoticeEventImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_consumeDecoderNoticeEvent(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_seekToImpl(JNIEnv* env, jobject thiz, jdouble seconds) {
    Java_com_flopster101_siliconplayer_MainActivity_seekTo(env, thiz, seconds);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isSeekInProgressImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_isSeekInProgress(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setLooping(JNIEnv* env, jobject thiz, jboolean enabled) {
    Java_com_flopster101_siliconplayer_MainActivity_setLooping(env, thiz, enabled);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setRepeatMode(JNIEnv* env, jobject thiz, jint mode) {
    Java_com_flopster101_siliconplayer_MainActivity_setRepeatMode(env, thiz, mode);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackTitle(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackTitle(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackArtist(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackArtist(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackComposer(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackComposer(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackGenre(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackGenre(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackAlbum(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackAlbum(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackYear(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackYear(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackDate(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackDate(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackCopyright(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackCopyright(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackComment(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackComment(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackSampleRate(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackSampleRate(env, thiz);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_hasNativeSampleRate(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_hasNativeSampleRate(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackChannelCount(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackChannelCount(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackBitDepth(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepth(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackBitDepthLabel(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepthLabel(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getRepeatModeCapabilities(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getRepeatModeCapabilities(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getPlaybackCapabilities(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getPlaybackCapabilities(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTimelineMode(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getTimelineMode(env, thiz);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCurrentDecoderNameImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getCurrentDecoderName(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_subtune_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCurrentSubtuneIndex(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_current_subtune_index();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_selectSubtune(JNIEnv*, jobject, jint index) try {
    return siliconplayer_engine_select_subtune(index);
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneTitle(JNIEnv* env, jobject, jint index) try {
    return toJString(env, siliconplayer_engine_get_subtune_title(index));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneArtist(JNIEnv* env, jobject, jint index) try {
    return toJString(env, siliconplayer_engine_get_subtune_artist(index));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneDurationSeconds(JNIEnv*, jobject, jint index) try {
    return siliconplayer_engine_get_subtune_duration_seconds(index);
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderRenderSampleRateHz(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getDecoderRenderSampleRateHz(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOutputStreamSampleRateHz(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getOutputStreamSampleRateHz(env, thiz);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackBitrate(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_track_bitrate();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isTrackVBR(JNIEnv*, jobject) try {
    return siliconplayer_engine_is_track_vbr();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAudioBackendLabel(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_audio_backend_label());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getStreamBurstFrames(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_stream_burst_frames();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setBitPerfectMode(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_bit_perfect_mode(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setUacSettlePilotTone(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_uac_settle_pilot_tone(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isBitPerfectActive(JNIEnv*, jobject) try {
    return siliconplayer_engine_is_bit_perfect_active();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationWaveformScope(JNIEnv* env, jobject, jint channelIndex, jint windowMs, jint triggerMode) try {
    return toJFloatArray(env, siliconplayer_engine_get_visualization_waveform_scope(channelIndex, windowMs, triggerMode));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationBars(JNIEnv* env, jobject) try {
    return toJFloatArray(env, siliconplayer_engine_get_visualization_bars());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationVuLevels(JNIEnv* env, jobject) try {
    return toJFloatArray(env, siliconplayer_engine_get_visualization_vu_levels());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationChannelCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_visualization_channel_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_renderOfflineAudioFrames(JNIEnv* env, jobject, jfloatArray output, jint numFrames, jint sampleRateHz) try {
    JniFloats data(env, output, 0);
    return siliconplayer_engine_render_offline_audio_frames(data.get(), data.size(), numFrames, sampleRateHz);
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOfflineLoopPointRepeatPasses(JNIEnv*, jobject, jint passes) try {
    siliconplayer_engine_set_offline_loop_point_repeat_passes(passes);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOfflineLoopPointWrapCount(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_offline_loop_point_wrap_count();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOfflineRenderMode(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_offline_render_mode(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_attachAudioEngineToVisualizer(JNIEnv*, jobject, jlong visHandle) try {
    siliconplayer_engine_attach_audio_engine_to_visualizer(reinterpret_cast<void*>(static_cast<uintptr_t>(visHandle)));
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setChannelScopeVisualizerActive(JNIEnv*, jobject, jboolean active) try {
    siliconplayer_engine_set_channel_scope_visualizer_active(active);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setCoreOutputSampleRate(
        JNIEnv* env, jobject thiz, jstring coreName, jint sampleRateHz) {
    Java_com_flopster101_siliconplayer_MainActivity_setCoreOutputSampleRate(
            env, thiz, coreName, sampleRateHz
    );
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setCoreOption(
        JNIEnv* env, jobject thiz, jstring coreName, jstring optionName, jstring optionValue) {
    Java_com_flopster101_siliconplayer_MainActivity_setCoreOption(
            env, thiz, coreName, optionName, optionValue
    );
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCoreCapabilities(
        JNIEnv* env, jobject thiz, jstring coreName) {
    return Java_com_flopster101_siliconplayer_MainActivity_getCoreCapabilities(env, thiz, coreName);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCoreRepeatModeCapabilities(
        JNIEnv* env, jobject thiz, jstring coreName) {
    return Java_com_flopster101_siliconplayer_MainActivity_getCoreRepeatModeCapabilities(
            env, thiz, coreName
    );
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCoreTimelineMode(
        JNIEnv* env, jobject thiz, jstring coreName) {
    return Java_com_flopster101_siliconplayer_MainActivity_getCoreTimelineMode(
            env, thiz, coreName
    );
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCoreOptionApplyPolicy(
        JNIEnv* env, jobject thiz, jstring coreName, jstring optionName) {
    return Java_com_flopster101_siliconplayer_MainActivity_getCoreOptionApplyPolicy(
            env, thiz, coreName, optionName
    );
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setAudioPipelineConfig(
        JNIEnv* env,
        jobject thiz,
        jint backendPreference,
        jint performanceMode,
        jint bufferPreset,
        jint resamplerPreference,
        jboolean allowFallback) {
    Java_com_flopster101_siliconplayer_MainActivity_setAudioPipelineConfig(
            env,
            thiz,
            backendPreference,
            performanceMode,
            bufferPreset,
            resamplerPreference,
            allowFallback
    );
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setBackgroundPlaybackMode(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_background_playback_mode(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setEndFadeApplyToAllTracks(
        JNIEnv* env, jobject thiz, jboolean enabled) {
    Java_com_flopster101_siliconplayer_MainActivity_setEndFadeApplyToAllTracks(env, thiz, enabled);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setEndFadeDurationMs(
        JNIEnv* env, jobject thiz, jint durationMs) {
    Java_com_flopster101_siliconplayer_MainActivity_setEndFadeDurationMs(env, thiz, durationMs);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setEndFadeCurve(
        JNIEnv* env, jobject thiz, jint curve) {
    Java_com_flopster101_siliconplayer_MainActivity_setEndFadeCurve(env, thiz, curve);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterGain(JNIEnv*, jobject, jfloat gainDb) try {
    siliconplayer_engine_set_master_gain(gainDb);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setPluginGain(JNIEnv*, jobject, jfloat gainDb) try {
    siliconplayer_engine_set_plugin_gain(gainDb);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setSongGain(JNIEnv*, jobject, jfloat gainDb) try {
    siliconplayer_engine_set_song_gain(gainDb);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setEffectChain(JNIEnv* env, jobject, jstring chainJson) try {
    JniString chainJsonChars(env, chainJson);
    siliconplayer_engine_set_effect_chain(chainJsonChars.get());
} SP_JNI_CATCH()

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getEffectChain(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_effect_chain());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setSpatializerConfig(JNIEnv* env, jobject, jstring configJson) try {
    JniString configJsonChars(env, configJson);
    siliconplayer_engine_set_spatializer_config(configJsonChars.get());
} SP_JNI_CATCH()

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSpatializerConfig(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_spatializer_config());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getEffectDescriptorsJson(JNIEnv* env, jobject) try {
    return toJString(env, siliconplayer_engine_get_effect_descriptors_json());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setForceMono(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_force_mono(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOutputLimiterEnabled(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_output_limiter_enabled(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setLookaheadClipperMode(JNIEnv*, jobject, jint mode) try {
    siliconplayer_engine_set_lookahead_clipper_mode(mode);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMultiChannelOutputMode(JNIEnv*, jobject, jint mode) try {
    siliconplayer_engine_set_multi_channel_output_mode(mode);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassEnabled(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_dsp_bass_enabled(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassDepth(JNIEnv*, jobject, jint depth) try {
    siliconplayer_engine_set_dsp_bass_depth(depth);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassRange(JNIEnv*, jobject, jint range) try {
    siliconplayer_engine_set_dsp_bass_range(range);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundEnabled(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_dsp_surround_enabled(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundDepth(JNIEnv*, jobject, jint depth) try {
    siliconplayer_engine_set_dsp_surround_depth(depth);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundDelayMs(JNIEnv*, jobject, jint delayMs) try {
    siliconplayer_engine_set_dsp_surround_delay_ms(delayMs);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbEnabled(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_dsp_reverb_enabled(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbDepth(JNIEnv*, jobject, jint depth) try {
    siliconplayer_engine_set_dsp_reverb_depth(depth);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbPreset(JNIEnv*, jobject, jint preset) try {
    siliconplayer_engine_set_dsp_reverb_preset(preset);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBitCrushEnabled(JNIEnv*, jobject, jboolean enabled) try {
    siliconplayer_engine_set_dsp_bit_crush_enabled(enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBitCrushBits(JNIEnv*, jobject, jint bits) try {
    siliconplayer_engine_set_dsp_bit_crush_bits(bits);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterGain(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_master_gain();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getPluginGain(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_plugin_gain();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSongGain(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_song_gain();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getForceMono(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_force_mono();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassEnabled(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_bass_enabled();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassDepth(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_bass_depth();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassRange(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_bass_range();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundEnabled(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_surround_enabled();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundDepth(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_surround_depth();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundDelayMs(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_surround_delay_ms();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbEnabled(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_reverb_enabled();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbDepth(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_reverb_depth();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbPreset(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_reverb_preset();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBitCrushEnabled(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_bit_crush_enabled();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBitCrushBits(JNIEnv*, jobject) try {
    return siliconplayer_engine_get_dsp_bit_crush_bits();
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterChannelMute(JNIEnv*, jobject, jint channelIndex, jboolean enabled) try {
    siliconplayer_engine_set_master_channel_mute(channelIndex, enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterChannelSolo(JNIEnv*, jobject, jint channelIndex, jboolean enabled) try {
    siliconplayer_engine_set_master_channel_solo(channelIndex, enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterChannelMute(JNIEnv*, jobject, jint channelIndex) try {
    return siliconplayer_engine_get_master_channel_mute(channelIndex);
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterChannelSolo(JNIEnv*, jobject, jint channelIndex) try {
    return siliconplayer_engine_get_master_channel_solo(channelIndex);
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelNames(JNIEnv* env, jobject) try {
    return toJStringArray(env, siliconplayer_engine_get_decoder_toggle_channel_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jbooleanArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelAvailability(JNIEnv* env, jobject) try {
    return toJBooleanArray(env, siliconplayer_engine_get_decoder_toggle_channel_availability());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderToggleChannelMuted(JNIEnv*, jobject, jint channelIndex, jboolean enabled) try {
    siliconplayer_engine_set_decoder_toggle_channel_muted(channelIndex, enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelMuted(JNIEnv*, jobject, jint channelIndex) try {
    return siliconplayer_engine_get_decoder_toggle_channel_muted(channelIndex);
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_clearDecoderToggleChannelMutes(JNIEnv*, jobject) try {
    siliconplayer_engine_clear_decoder_toggle_channel_mutes();
} SP_JNI_CATCH()

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getRegisteredDecoderNames(JNIEnv* env, jobject) try {
    return toJStringArray(env, siliconplayer_engine_get_registered_decoder_names());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderEnabled(JNIEnv* env, jobject, jstring decoderName, jboolean enabled) try {
    JniString decoderNameChars(env, decoderName);
    siliconplayer_engine_set_decoder_enabled(decoderNameChars.get(), enabled);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isDecoderEnabled(JNIEnv* env, jobject, jstring decoderName) try {
    JniString decoderNameChars(env, decoderName);
    return siliconplayer_engine_is_decoder_enabled(decoderNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderPriority(JNIEnv* env, jobject, jstring decoderName, jint priority) try {
    JniString decoderNameChars(env, decoderName);
    siliconplayer_engine_set_decoder_priority(decoderNameChars.get(), priority);
} SP_JNI_CATCH()

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderPriority(JNIEnv* env, jobject, jstring decoderName) try {
    JniString decoderNameChars(env, decoderName);
    return siliconplayer_engine_get_decoder_priority(decoderNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderDefaultPriority(JNIEnv* env, jobject, jstring decoderName) try {
    JniString decoderNameChars(env, decoderName);
    return siliconplayer_engine_get_decoder_default_priority(decoderNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderSupportedExtensions(JNIEnv* env, jobject, jstring decoderName) try {
    JniString decoderNameChars(env, decoderName);
    return toJStringArray(env, siliconplayer_engine_get_decoder_supported_extensions(decoderNameChars.get()));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderEnabledExtensions(JNIEnv* env, jobject, jstring decoderName) try {
    JniString decoderNameChars(env, decoderName);
    return toJStringArray(env, siliconplayer_engine_get_decoder_enabled_extensions(decoderNameChars.get()));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderEnabledExtensions(JNIEnv* env, jobject, jstring decoderName, jobjectArray extensions) try {
    JniString name(env, decoderName);
    if (!name.get() || !extensions) return;
    std::vector<std::string> values;
    std::vector<const char*> pointers;
    const jsize length = env->GetArrayLength(extensions);
    values.reserve(length);
    for (jsize i = 0; i < length; ++i) {
        auto item = static_cast<jstring>(env->GetObjectArrayElement(extensions, i));
        {
            JniString value(env, item);
            if (value.get()) values.emplace_back(value.get());
        }
        env->DeleteLocalRef(item);
        if (values.size() != static_cast<size_t>(i + 1)) return;
    }
    pointers.reserve(values.size());
    for (const auto& value : values) pointers.push_back(value.c_str());
    siliconplayer_engine_set_decoder_enabled_extensions(name.get(), pointers.data(), pointers.size());
} SP_JNI_CATCH()

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_decoderSupportsFeature(JNIEnv* env, jobject, jstring decoderName, jstring feature) try {
    JniString decoderNameChars(env, decoderName);
    JniString featureChars(env, feature);
    return siliconplayer_engine_decoder_supports_feature(decoderNameChars.get(), featureChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeTextCapabilities(JNIEnv* env, jobject, jstring decoderName) try {
    JniString decoderNameChars(env, decoderName);
    return siliconplayer_engine_get_channel_scope_text_capabilities(decoderNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_hasDecoderExtensionOverride(JNIEnv* env, jobject, jstring decoderName) try {
    JniString decoderNameChars(env, decoderName);
    return siliconplayer_engine_has_decoder_extension_override(decoderNameChars.get());
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_probeTrackMetadata(JNIEnv* env, jobject, jstring pathStr, jint subtuneIndex) try {
    JniString path(env, pathStr);
    return toJTrackMetadata(env, siliconplayer_engine_probe_track_metadata(path.get(), subtuneIndex));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_probeTrackArtwork(JNIEnv* env, jobject, jstring pathStr) try {
    JniString pathStrChars(env, pathStr);
    return toJByteArray(env, siliconplayer_engine_probe_track_artwork(pathStrChars.get()));
} SP_JNI_CATCH({})

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setUadeRuntimePaths(JNIEnv* env, jobject, jstring baseDir, jstring uadeCorePath) try {
    JniString baseDirChars(env, baseDir);
    JniString uadeCorePathChars(env, uadeCorePath);
    siliconplayer_engine_set_uade_runtime_paths(baseDirChars.get(), uadeCorePathChars.get());
} SP_JNI_CATCH()
