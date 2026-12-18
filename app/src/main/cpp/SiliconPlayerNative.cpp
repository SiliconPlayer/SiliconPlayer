#include <jni.h>
#define SP_LOG_MODULE "SiliconPlayerNative"
#include "SiliconLog.h"
#include <string>
#include <exception>
#include <cstdint>
#include <cstring>
#include <cmath>
#include <clocale>
#include <sstream>
#include <locale>
#include "AudioEngine.h"
#include "EngineSession.h"
#include "engine_api.h"
#include "ChannelScopeTrigger.h"
#include "decoders/DecoderRegistry.h"
#include "effects/EffectRegistry.h"
#include "spatial/SpatializerConfigJson.h"
#include "silicon/vis/vis_api.h"
#include <algorithm>
#include <vector>
#include <string_view>
#include <thread>
#include <mutex>
static ChannelScopeTrigger channelScopeTrigger;

static AudioEngine* currentEngine() {
    return getGlobalAudioEngine();
}

static JavaVM* gJavaVm = nullptr;
static jclass gNativeBridgeClass = nullptr;
static jmethodID gResolveArchiveCompanionMethod = nullptr;
static jmethodID gOpenSmbAvioHandleMethod = nullptr;
static jmethodID gReadSmbAvioHandleMethod = nullptr;
static jmethodID gGetSmbAvioHandleSizeMethod = nullptr;
static jmethodID gCloseSmbAvioHandleMethod = nullptr;
static jmethodID gCancelSmbAvioHandlesMethod = nullptr;

namespace {
inline jint attachCurrentThreadCompat(JavaVM* vm, JNIEnv** env, void* args) {
#if defined(__ANDROID__)
    return vm->AttachCurrentThread(env, args);
#else
    return vm->AttachCurrentThread(reinterpret_cast<void**>(env), args);
#endif
}

struct AttachedEnv {
    JNIEnv* env = nullptr;
    bool didAttach = false;

    AttachedEnv() {
        if (gJavaVm == nullptr) return;
        const jint result = gJavaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (result == JNI_EDETACHED) {
            if (attachCurrentThreadCompat(gJavaVm, &env, nullptr) == JNI_OK && env != nullptr) {
                didAttach = true;
            } else {
                env = nullptr;
            }
        } else if (result != JNI_OK || env == nullptr) {
            env = nullptr;
        }
    }

    ~AttachedEnv() {
        if (didAttach && gJavaVm != nullptr) {
            gJavaVm->DetachCurrentThread();
        }
    }
};

int jniResolveArchiveCompanion(
        void*,
        const char* basePath,
        const char* requestedPath,
        char* outputPath,
        size_t outputPathSize
) {
    if (basePath == nullptr || requestedPath == nullptr || outputPath == nullptr || outputPathSize == 0) {
        return 0;
    }
    outputPath[0] = '\0';
    if (gNativeBridgeClass == nullptr || gResolveArchiveCompanionMethod == nullptr) {
        return 0;
    }
    AttachedEnv attached;
    if (attached.env == nullptr) return 0;
    JNIEnv* env = attached.env;

    jstring jBase = env->NewStringUTF(basePath);
    jstring jRequested = env->NewStringUTF(requestedPath);
    jobject jResolved = env->CallStaticObjectMethod(
            gNativeBridgeClass,
            gResolveArchiveCompanionMethod,
            jBase,
            jRequested
    );
    int result = 0;
    if (!env->ExceptionCheck() && jResolved != nullptr) {
        auto* resolved = reinterpret_cast<jstring>(jResolved);
        const char* utf = env->GetStringUTFChars(resolved, nullptr);
        if (utf != nullptr) {
            if (utf[0] != '\0' && std::strlen(utf) < outputPathSize) {
                std::strcpy(outputPath, utf);
                result = 1;
            }
            env->ReleaseStringUTFChars(resolved, utf);
        }
        env->DeleteLocalRef(jResolved);
    } else if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    env->DeleteLocalRef(jRequested);
    env->DeleteLocalRef(jBase);
    return result;
}

int jniOpenSmbAvio(void*, const char* requestUri, int64_t* outHandleId) {
    if (requestUri == nullptr || outHandleId == nullptr) return 0;
    if (gNativeBridgeClass == nullptr || gOpenSmbAvioHandleMethod == nullptr) return 0;
    AttachedEnv attached;
    if (attached.env == nullptr) return 0;
    JNIEnv* env = attached.env;
    jstring jUri = env->NewStringUTF(requestUri);
    if (jUri == nullptr) return 0;
    const jlong handleId = env->CallStaticLongMethod(
            gNativeBridgeClass,
            gOpenSmbAvioHandleMethod,
            jUri
    );
    env->DeleteLocalRef(jUri);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return 0;
    }
    if (handleId <= 0) return 0;
    *outHandleId = static_cast<int64_t>(handleId);
    return 1;
}

int jniReadSmbAvio(void*, int64_t handleId, int64_t offset, uint8_t* buffer, int length) {
    if (handleId <= 0 || buffer == nullptr || length <= 0) return -1;
    if (gNativeBridgeClass == nullptr || gReadSmbAvioHandleMethod == nullptr) return -1;
    AttachedEnv attached;
    if (attached.env == nullptr) return -1;
    JNIEnv* env = attached.env;
    jbyteArray jBuffer = env->NewByteArray(length);
    if (jBuffer == nullptr) return -1;
    const jint readCount = env->CallStaticIntMethod(
            gNativeBridgeClass,
            gReadSmbAvioHandleMethod,
            static_cast<jlong>(handleId),
            static_cast<jlong>(offset),
            jBuffer,
            static_cast<jint>(length)
    );
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        env->DeleteLocalRef(jBuffer);
        return -1;
    }
    const int bytesRead = static_cast<int>(readCount);
    if (bytesRead > 0) {
        const int copyBytes = std::min(bytesRead, length);
        env->GetByteArrayRegion(
                jBuffer,
                0,
                static_cast<jsize>(copyBytes),
                reinterpret_cast<jbyte*>(buffer)
        );
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            env->DeleteLocalRef(jBuffer);
            return -1;
        }
    }
    env->DeleteLocalRef(jBuffer);
    return std::max(0, bytesRead);
}

int64_t jniGetSmbAvioSize(void*, int64_t handleId) {
    if (handleId <= 0) return -1;
    if (gNativeBridgeClass == nullptr || gGetSmbAvioHandleSizeMethod == nullptr) return -1;
    AttachedEnv attached;
    if (attached.env == nullptr) return -1;
    JNIEnv* env = attached.env;
    const jlong sizeBytes = env->CallStaticLongMethod(
            gNativeBridgeClass,
            gGetSmbAvioHandleSizeMethod,
            static_cast<jlong>(handleId)
    );
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return -1;
    }
    return static_cast<int64_t>(sizeBytes);
}

void jniCloseSmbAvio(void*, int64_t handleId) {
    if (handleId <= 0) return;
    if (gNativeBridgeClass == nullptr || gCloseSmbAvioHandleMethod == nullptr) return;
    AttachedEnv attached;
    if (attached.env == nullptr) return;
    JNIEnv* env = attached.env;
    env->CallStaticVoidMethod(
            gNativeBridgeClass,
            gCloseSmbAvioHandleMethod,
            static_cast<jlong>(handleId)
    );
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
}

void jniCancelSmbAvio(void*) {
    if (gNativeBridgeClass == nullptr || gCancelSmbAvioHandlesMethod == nullptr) return;
    AttachedEnv attached;
    if (attached.env == nullptr) return;
    JNIEnv* env = attached.env;
    env->CallStaticVoidMethod(gNativeBridgeClass, gCancelSmbAvioHandlesMethod);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
}

SpIoProvider makeJniIoProvider() {
    SpIoProvider provider{};
    provider.user_data = nullptr;
    provider.resolve_archive_companion = jniResolveArchiveCompanion;
    provider.open_smb_avio = jniOpenSmbAvio;
    provider.read_smb_avio = jniReadSmbAvio;
    provider.get_smb_avio_size = jniGetSmbAvioSize;
    provider.close_smb_avio = jniCloseSmbAvio;
    provider.cancel_smb_avio = jniCancelSmbAvio;
    return provider;
}
} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    std::setlocale(LC_ALL, "C");
    try {
        std::locale::global(std::locale::classic());
    } catch (...) {}
    try {
        std::ostringstream warm;
        warm << 1234567 << 1.5;
        volatile size_t warmSize = warm.str().size();
        (void) warmSize;
    } catch (...) {}

    gJavaVm = vm;
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK || env == nullptr) {
        return JNI_ERR;
    }

    jclass localNativeBridgeClass = env->FindClass("com/flopster101/siliconplayer/NativeBridge");
    if (localNativeBridgeClass == nullptr) return JNI_ERR;
    gNativeBridgeClass = reinterpret_cast<jclass>(env->NewGlobalRef(localNativeBridgeClass));
    env->DeleteLocalRef(localNativeBridgeClass);
    if (gNativeBridgeClass == nullptr) return JNI_ERR;

    gResolveArchiveCompanionMethod = env->GetStaticMethodID(
            gNativeBridgeClass,
            "resolveArchiveCompanionPathForNative",
            "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"
    );
    gOpenSmbAvioHandleMethod = env->GetStaticMethodID(
            gNativeBridgeClass, "openSmbAvioHandle", "(Ljava/lang/String;)J");
    gReadSmbAvioHandleMethod = env->GetStaticMethodID(
            gNativeBridgeClass, "readSmbAvioHandle", "(JJ[BI)I");
    gGetSmbAvioHandleSizeMethod = env->GetStaticMethodID(
            gNativeBridgeClass, "getSmbAvioHandleSize", "(J)J");
    gCloseSmbAvioHandleMethod = env->GetStaticMethodID(
            gNativeBridgeClass, "closeSmbAvioHandle", "(J)V");
    gCancelSmbAvioHandlesMethod = env->GetStaticMethodID(
            gNativeBridgeClass, "cancelActiveSmbAvioHandles", "()V");
    if (gResolveArchiveCompanionMethod == nullptr ||
        gOpenSmbAvioHandleMethod == nullptr ||
        gReadSmbAvioHandleMethod == nullptr ||
        gGetSmbAvioHandleSizeMethod == nullptr ||
        gCloseSmbAvioHandleMethod == nullptr ||
        gCancelSmbAvioHandlesMethod == nullptr) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return JNI_ERR;
    }

    SpIoProvider provider = makeJniIoProvider();
    siliconplayer_set_io_provider(&provider);
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* vm, void*) {
    siliconplayer_set_io_provider(nullptr);
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK || env == nullptr) {
        return;
    }
    if (gNativeBridgeClass != nullptr) {
        env->DeleteGlobalRef(gNativeBridgeClass);
        gNativeBridgeClass = nullptr;
    }
    gResolveArchiveCompanionMethod = nullptr;
    gOpenSmbAvioHandleMethod = nullptr;
    gReadSmbAvioHandleMethod = nullptr;
    gGetSmbAvioHandleSizeMethod = nullptr;
    gCloseSmbAvioHandleMethod = nullptr;
    gCancelSmbAvioHandlesMethod = nullptr;
}
static jstring toJString(JNIEnv* env, std::string_view value);
static jfloatArray toJFloatArray(JNIEnv* env, const std::vector<float>& values) {
    jfloatArray array = env->NewFloatArray(static_cast<jsize>(values.size()));
    if (array == nullptr || values.empty()) {
        return array;
    }
    env->SetFloatArrayRegion(
            array,
            0,
            static_cast<jsize>(values.size()),
            reinterpret_cast<const jfloat*>(values.data())
    );
    return array;
}

static jintArray toJIntArray(JNIEnv* env, const std::vector<int32_t>& values) {
    jintArray array = env->NewIntArray(static_cast<jsize>(values.size()));
    if (array == nullptr || values.empty()) {
        return array;
    }
    env->SetIntArrayRegion(
            array,
            0,
            static_cast<jsize>(values.size()),
            reinterpret_cast<const jint*>(values.data())
    );
    return array;
}

static jbooleanArray toJBooleanArray(JNIEnv* env, const std::vector<uint8_t>& values) {
    jbooleanArray array = env->NewBooleanArray(static_cast<jsize>(values.size()));
    if (array == nullptr || values.empty()) {
        return array;
    }
    std::vector<jboolean> tmp(values.size(), JNI_FALSE);
    for (size_t i = 0; i < values.size(); ++i) {
        tmp[i] = values[i] != 0 ? JNI_TRUE : JNI_FALSE;
    }
    env->SetBooleanArrayRegion(
            array,
            0,
            static_cast<jsize>(tmp.size()),
            tmp.data()
    );
    return array;
}

static jobjectArray toJStringArray(JNIEnv* env, const std::vector<std::string>& values) {
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(values.size()), stringClass, nullptr);
    for (size_t i = 0; i < values.size(); ++i) {
        jstring value = toJString(env, values[i]);
        env->SetObjectArrayElement(result, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
    }
    return result;
}

static bool isValidUtf8(std::string_view text) {
    size_t i = 0;
    const size_t n = text.size();
    while (i < n) {
        const unsigned char c = static_cast<unsigned char>(text[i]);
        if (c <= 0x7F) {
            ++i;
            continue;
        }

        if (c >= 0xC2 && c <= 0xDF) {
            if (i + 1 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            if ((c1 & 0xC0) != 0x80) return false;
            i += 2;
            continue;
        }

        if (c == 0xE0) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if (c1 < 0xA0 || c1 > 0xBF || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c >= 0xE1 && c <= 0xEC) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if ((c1 & 0xC0) != 0x80 || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c == 0xED) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if (c1 < 0x80 || c1 > 0x9F || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c >= 0xEE && c <= 0xEF) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if ((c1 & 0xC0) != 0x80 || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c == 0xF0) {
            if (i + 3 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            const unsigned char c3 = static_cast<unsigned char>(text[i + 3]);
            if (c1 < 0x90 || c1 > 0xBF ||
                (c2 & 0xC0) != 0x80 ||
                (c3 & 0xC0) != 0x80) return false;
            i += 4;
            continue;
        }

        if (c >= 0xF1 && c <= 0xF3) {
            if (i + 3 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            const unsigned char c3 = static_cast<unsigned char>(text[i + 3]);
            if ((c1 & 0xC0) != 0x80 ||
                (c2 & 0xC0) != 0x80 ||
                (c3 & 0xC0) != 0x80) return false;
            i += 4;
            continue;
        }

        if (c == 0xF4) {
            if (i + 3 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            const unsigned char c3 = static_cast<unsigned char>(text[i + 3]);
            if (c1 < 0x80 || c1 > 0x8F ||
                (c2 & 0xC0) != 0x80 ||
                (c3 & 0xC0) != 0x80) return false;
            i += 4;
            continue;
        }

        return false;
    }
    return true;
}

static std::string latin1ToUtf8(std::string_view latin1) {
    std::string utf8;
    utf8.reserve(latin1.size() * 2);
    for (unsigned char c : latin1) {
        if (c < 0x80) {
            utf8.push_back(static_cast<char>(c));
        } else {
            utf8.push_back(static_cast<char>(0xC0 | (c >> 6)));
            utf8.push_back(static_cast<char>(0x80 | (c & 0x3F)));
        }
    }
    return utf8;
}

static jstring toJString(JNIEnv* env, std::string_view value) {
    if (value.empty()) {
        return env->NewStringUTF("");
    }
    if (isValidUtf8(value)) {
        const std::string utf8(value);
        return env->NewStringUTF(utf8.c_str());
    }
    const std::string converted = latin1ToUtf8(value);
    return env->NewStringUTF(converted.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stringFromJNI(
        JNIEnv* env,
        jobject /* this */) {
    std::string hello = "Hello from Miniaudio C++";
    return toJString(env, hello);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isAudioBackendSupported(
        JNIEnv* /*env*/, jobject /*thiz*/, jint backendId) {
    if (backendId == 0) return JNI_TRUE;
    ma_backend backend = ma_backend_null;
    switch (backendId) {
        case 1: backend = ma_backend_aaudio; break;
        case 2: backend = ma_backend_opensl; break;
        case 3: backend = ma_backend_wasapi; break;
        case 4: backend = ma_backend_dsound; break;
        case 5: backend = ma_backend_winmm; break;
        case 6: backend = ma_backend_coreaudio; break;
        case 7: backend = ma_backend_alsa; break;
        case 8: backend = ma_backend_pulseaudio; break;
        case 9: backend = ma_backend_jack; break;
        case 10: backend = ma_backend_sndio; break;
        case 11: backend = ma_backend_audio4; break;
        case 12: backend = ma_backend_oss; break;
        case 13: backend = ma_backend_null; break;
        default: return JNI_FALSE;
    }
    return ma_is_backend_enabled(backend) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_startEngine(JNIEnv* env, jobject) {
    sp_engine_ensure();
    currentEngine()->start();
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stopEngine(JNIEnv* env, jobject) {
    if (currentEngine() != nullptr) {
        AudioEngine* engine = currentEngine();
        std::thread([engine]() {
            engine->stop();
        }).detach();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stopEngineSync(JNIEnv*, jobject) {
    if (currentEngine() != nullptr) {
        currentEngine()->stop();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineSyncNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_stopEngineSync(env, thiz);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_isEnginePlaying(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->isEnginePlaying() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_loadAudio(JNIEnv* env, jobject, jstring path) {
    sp_engine_ensure();
    const char *nativePath = env->GetStringUTFChars(path, 0);
    // A decoder throwing (e.g. bad_alloc on a corrupt file) must not abort
    // the process; a failed open leaves no decoder loaded.
    try {
        currentEngine()->setUrl(nativePath);
    } catch (const std::exception& e) {
        LOGE("loadAudio: decoder threw: %s", e.what());
    } catch (...) {
        LOGE("loadAudio: decoder threw unknown exception");
    }
    env->ReleaseStringUTFChars(path, nativePath);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getSupportedExtensions(JNIEnv* env, jobject) {
    std::vector<std::string> extensions = DecoderRegistry::getInstance().getSupportedExtensions();

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(extensions.size(), stringClass, nullptr);

    for (size_t i = 0; i < extensions.size(); ++i) {
        jstring ext = env->NewStringUTF(extensions[i].c_str());
        env->SetObjectArrayElement(result, i, ext);
        env->DeleteLocalRef(ext);
    }

    return result;
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getDuration(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return 0.0;
    }
    return currentEngine()->getDurationSeconds();
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getPosition(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return 0.0;
    }
    return currentEngine()->getPositionSeconds();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeNaturalEndEvent(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->consumeNaturalEndEvent() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeTransportErrorEvent(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->consumeTransportErrorEvent() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeDecoderFallbackEvent(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return nullptr;
    }
    std::string unavailable;
    std::string fallback;
    if (!currentEngine()->consumeDecoderFallbackEvent(unavailable, fallback)) {
        return nullptr;
    }
    jclass stringClass = env->FindClass("java/lang/String");
    if (stringClass == nullptr) {
        return nullptr;
    }
    jobjectArray result = env->NewObjectArray(2, stringClass, nullptr);
    if (result == nullptr) {
        return nullptr;
    }
    env->SetObjectArrayElement(result, 0, toJString(env, unavailable));
    env->SetObjectArrayElement(result, 1, toJString(env, fallback));
    return result;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeDecoderNoticeEvent(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return nullptr;
    }
    std::string kind;
    std::string decoderName;
    if (!currentEngine()->consumeDecoderNoticeEvent(kind, decoderName)) {
        return nullptr;
    }
    jclass stringClass = env->FindClass("java/lang/String");
    if (stringClass == nullptr) {
        return nullptr;
    }
    jobjectArray result = env->NewObjectArray(2, stringClass, nullptr);
    if (result == nullptr) {
        return nullptr;
    }
    env->SetObjectArrayElement(result, 0, toJString(env, kind));
    env->SetObjectArrayElement(result, 1, toJString(env, decoderName));
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_seekTo(JNIEnv* env, jobject, jdouble seconds) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->seekToSeconds(static_cast<double>(seconds));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_isSeekInProgress(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->isSeekInProgress() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setLooping(JNIEnv* env, jobject, jboolean enabled) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setLooping(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setRepeatMode(JNIEnv* env, jobject, jint mode) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setRepeatMode(static_cast<int>(mode));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setCoreOutputSampleRate(
        JNIEnv* env, jobject, jstring coreName, jint sampleRateHz) {
    sp_engine_ensure();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    currentEngine()->setCoreOutputSampleRate(nativeCoreName, static_cast<int>(sampleRateHz));
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setCoreOption(
        JNIEnv* env, jobject, jstring coreName, jstring optionName, jstring optionValue) {
    sp_engine_ensure();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const char* nativeOptionName = env->GetStringUTFChars(optionName, 0);
    const char* nativeOptionValue = env->GetStringUTFChars(optionValue, 0);
    currentEngine()->setCoreOption(nativeCoreName, nativeOptionName, nativeOptionValue);
    env->ReleaseStringUTFChars(optionValue, nativeOptionValue);
    env->ReleaseStringUTFChars(optionName, nativeOptionName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreCapabilities(
        JNIEnv* env, jobject, jstring coreName) {
    sp_engine_ensure();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    int caps = currentEngine()->getCoreCapabilities(nativeCoreName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(caps);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreRepeatModeCapabilities(
        JNIEnv* env, jobject, jstring coreName) {
    sp_engine_ensure();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const int caps = currentEngine()->getCoreRepeatModeCapabilities(nativeCoreName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(caps);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreTimelineMode(
        JNIEnv* env, jobject, jstring coreName) {
    sp_engine_ensure();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const int mode = currentEngine()->getCoreTimelineMode(nativeCoreName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(mode);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreOptionApplyPolicy(
        JNIEnv* env, jobject, jstring coreName, jstring optionName) {
    sp_engine_ensure();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const char* nativeOptionName = env->GetStringUTFChars(optionName, 0);
    const int policy = currentEngine()->getCoreOptionApplyPolicy(nativeCoreName, nativeOptionName);
    env->ReleaseStringUTFChars(optionName, nativeOptionName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(policy);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreFixedSampleRateHz(
        JNIEnv* env, jobject, jstring coreName) {
    sp_engine_ensure();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    int hz = currentEngine()->getCoreFixedSampleRateHz(nativeCoreName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(hz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setAudioPipelineConfig(
        JNIEnv*,
        jobject,
        jint backendPreference,
        jint performanceMode,
        jint bufferPreset,
        jint resamplerPreference,
        jboolean allowFallback) {
    sp_engine_ensure();
    currentEngine()->setAudioPipelineConfig(
            static_cast<int>(backendPreference),
            static_cast<int>(performanceMode),
            static_cast<int>(bufferPreset),
            static_cast<int>(resamplerPreference),
            allowFallback == JNI_TRUE
    );
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeApplyToAllTracks(
        JNIEnv*,
        jobject,
        jboolean enabled) {
    sp_engine_ensure();
    currentEngine()->setEndFadeApplyToAllTracks(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeDurationMs(
        JNIEnv*,
        jobject,
        jint durationMs) {
    sp_engine_ensure();
    currentEngine()->setEndFadeDurationMs(static_cast<int>(durationMs));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeCurve(
        JNIEnv*,
        jobject,
        jint curve) {
    sp_engine_ensure();
    currentEngine()->setEndFadeCurve(static_cast<int>(curve));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackTitle(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getTitle();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackArtist(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getArtist();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackComposer(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getComposer();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackGenre(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getGenre();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackAlbum(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getAlbum();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackYear(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackDate(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getDate();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackCopyright(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackComment(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackSampleRate(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getSampleRate());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_hasNativeSampleRate(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->hasNativeSampleRate() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackChannelCount(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getDisplayChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepth(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getBitDepth());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepthLabel(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "Unknown");
    }
    std::string value = currentEngine()->getBitDepthLabel();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getRepeatModeCapabilities(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return 1; // Track repeat support by default.
    }
    return static_cast<jint>(currentEngine()->getRepeatModeCapabilities());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getPlaybackCapabilities(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return static_cast<jint>(
                AudioDecoder::PLAYBACK_CAP_SEEK |
                AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE
        );
    }
    return static_cast<jint>(currentEngine()->getPlaybackCapabilities());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTimelineMode(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return static_cast<jint>(AudioDecoder::TimelineMode::Unknown);
    }
    return static_cast<jint>(currentEngine()->getTimelineMode());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCurrentDecoderName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getCurrentDecoderName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getDecoderRenderSampleRateHz(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getDecoderRenderSampleRateHz());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getOutputStreamSampleRateHz(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getOutputStreamSampleRateHz());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCurrentFormatLabel(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getCurrentFormatLabel());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptModuleTypeLong(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getOpenMptModuleTypeLong();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptTracker(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getOpenMptTracker();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSongMessage(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getOpenMptSongMessage();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptOrderCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getOpenMptOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptPatternCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getOpenMptPatternCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptInstrumentCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getOpenMptInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSampleCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getOpenMptSampleCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptInstrumentNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getOpenMptInstrumentNames();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSampleNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    std::string value = currentEngine()->getOpenMptSampleNames();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInstrumentNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getXmpInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSampleNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getXmpSampleNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getXmpFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSongMessage(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getXmpSongMessage());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpModuleMd5(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getXmpModuleMd5());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpMixerName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getXmpMixerName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUfmodInfo(JNIEnv* env, jobject, jstring name) {
    if (currentEngine() == nullptr || name == nullptr) return 0;
    const char* nameChars = env->GetStringUTFChars(name, nullptr);
    if (nameChars == nullptr) return 0;
    const int value = currentEngine()->getUfmodInfo(nameChars);
    env->ReleaseStringUTFChars(name, nameChars);
    return value;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpChannelCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpOrderCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpPatternCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpPatternCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpTrackCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInstrumentCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSampleCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpSampleCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInitialSpeed(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpInitialSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInitialBpm(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpInitialBpm());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpRestartPosition(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpRestartPosition());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentOrder(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpCurrentOrder());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentPattern(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpCurrentPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentRow(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentTick(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpCurrentTick());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentSpeed(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpCurrentSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentBpm(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpCurrentBpm());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpLoopCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getXmpLoopCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getAyflyFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyChipName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getAyflyChipName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyPlayerName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getAyflyPlayerName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyMixerName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, currentEngine()->getAyflyMixerName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyChannelCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getAyflyChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyLoopPointMs(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getAyflyLoopPointMs());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflySubsongCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getAyflySubsongCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyCurrentSubsong(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getAyflyCurrentSubsong());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyInterruptHz(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getAyflyInterruptHz());
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptChannelVuLevels(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, currentEngine()->getOpenMptChannelVuLevels());
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeSamples(JNIEnv* env, jobject, jint samplesPerChannel) {
    if (currentEngine() == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, currentEngine()->getChannelScopeSamples(static_cast<int>(samplesPerChannel)));
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeCadence(JNIEnv* env, jobject) {
    std::vector<int32_t> rates = {0, 0, 0, 0, 0};
    if (currentEngine() != nullptr) {
        int nativeRates[6] = {0, 0, 0, 0, 0, 0};
        currentEngine()->getChannelScopeCadence(nativeRates);
        for (int i = 0; i < 5; ++i) rates[i] = nativeRates[i];
    }
    return toJIntArray(env, rates);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOutputShadowMuted(JNIEnv*, jobject, jboolean muted) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setOutputShadowMuted(muted == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_pushExternalVisualizationSamples(
        JNIEnv* env, jobject, jfloatArray samples, jint count, jfloat vuLevel) {
    if (currentEngine() == nullptr || samples == nullptr) {
        return;
    }
    jfloat* data = env->GetFloatArrayElements(samples, nullptr);
    if (data == nullptr) {
        return;
    }
    currentEngine()->pushExternalVisualizationSamples(data, static_cast<int>(count), -1.0f);
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeTextState(JNIEnv* env, jobject, jint maxChannels) {
    if (currentEngine() == nullptr) {
        return env->NewIntArray(0);
    }
    return toJIntArray(env, currentEngine()->getChannelScopeTextState(static_cast<int>(maxChannels)));
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeDataSerial(JNIEnv*, jobject) {
    return currentEngine() == nullptr ? 0L : static_cast<jlong>(currentEngine()->getDecoderSerial());
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_computeChannelScopeTriggers(
    JNIEnv* env, jobject,
    jfloatArray flatScopeData, jint samplesPerChannel, jint numChannels,
    jint triggerModeNative, jint algorithmMode, jint triggerWidthSamples, jint sampleRateHz
) {
    if (flatScopeData == nullptr) return env->NewIntArray(0);
    jint dataLen = env->GetArrayLength(flatScopeData);
    if (dataLen <= 0 || samplesPerChannel < 8 || numChannels <= 0) return env->NewIntArray(0);

    jfloat* dataPtr = env->GetFloatArrayElements(flatScopeData, nullptr);
    if (dataPtr == nullptr) return env->NewIntArray(0);

    auto indices = channelScopeTrigger.computeTriggerIndices(
        dataPtr, static_cast<int>(samplesPerChannel), static_cast<int>(numChannels),
        static_cast<int>(triggerModeNative), static_cast<int>(algorithmMode),
        static_cast<int>(triggerWidthSamples), static_cast<int>(sampleRateHz)
    );

    env->ReleaseFloatArrayElements(flatScopeData, dataPtr, JNI_ABORT);
    return toJIntArray(env, indices);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_resetChannelScopeTriggers(JNIEnv*, jobject) {
    channelScopeTrigger.reset();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmGameName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVgmGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmSystemName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVgmSystemName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmReleaseDate(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVgmReleaseDate();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmEncodedBy(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVgmEncodedBy();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmNotes(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVgmNotes();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmFileVersion(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVgmFileVersion();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmDeviceCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getVgmDeviceCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAudioSessionId(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getAudioSessionId());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmUsedChipList(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVgmUsedChipList();
    return toJString(env, value);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmHasLoopPoint(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getVgmHasLoopPoint() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegCodecName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFfmpegCodecName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegContainerName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFfmpegContainerName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegSampleFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFfmpegSampleFormatName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegChannelLayoutName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFfmpegChannelLayoutName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegEncoderName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFfmpegEncoderName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeSystemName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getGmeSystemName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeGameName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getGmeGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeCopyright(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getGmeCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeComment(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getGmeComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeDumper(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getGmeDumper();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeTrackCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getGmeTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeVoiceCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getGmeVoiceCount());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeHasLoopPoint(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getGmeHasLoopPoint() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeLoopStartMs(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getGmeLoopStartMs());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeLoopLengthMs(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getGmeLoopLengthMs());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2GameName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLazyUsf2GameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2Copyright(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLazyUsf2Copyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2Year(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLazyUsf2Year();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2UsfBy(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLazyUsf2UsfBy();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2LengthTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLazyUsf2LengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2FadeTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLazyUsf2FadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2EnableCompare(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getLazyUsf2EnableCompare() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2EnableFifoFull(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getLazyUsf2EnableFifoFull() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfGameName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVio2sfGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfCopyright(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVio2sfCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfYear(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVio2sfYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfComment(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVio2sfComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfLengthTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVio2sfLengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfFadeTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getVio2sfFadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseGameName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLibupseGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseCopyright(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLibupseCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseYear(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLibupseYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseComment(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLibupseComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseLengthTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLibupseLengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseFadeTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getLibupseFadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfGameName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getViogsfGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfCopyright(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getViogsfCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfYear(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getViogsfYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfComment(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getViogsfComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfLengthTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getViogsfLengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfFadeTag(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getViogsfFadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppCopyright(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getNezplugppCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppDetail(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getNezplugppDetail();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppFormat(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getNezplugppFormat();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppSongVoices(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getNezplugppSongVoices();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppSubtuneInfo(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getNezplugppSubtuneInfo();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthFormat(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFluidsynthFormat();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthSoundfont(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFluidsynthSoundfont();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthDivision(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFluidsynthDivision();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthChannelsUsed(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFluidsynthChannelsUsed();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthLoopInfo(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getFluidsynthLoopInfo();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthTracks(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getFluidsynthTracks();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidFormatName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidClockName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidClockName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidSpeedName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidSpeedName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCompatibilityName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidCompatibilityName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidBackendName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidBackendName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidChipCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getSidChipCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidModelSummary(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidModelSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCurrentModelSummary(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidCurrentModelSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidBaseAddressSummary(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidBaseAddressSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCommentSummary(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSidCommentSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68FormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68FormatName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68HardwareName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68HardwareName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68PlatformName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68PlatformName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68ReplayName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68ReplayName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68ReplayRateHz(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getSc68ReplayRateHz());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68TrackCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getSc68TrackCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68AlbumName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68AlbumName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Year(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68Year();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Ripper(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68Ripper();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Converter(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68Converter();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Timer(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getSc68Timer();
    return toJString(env, value);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68CanAsid(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getSc68CanAsid() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesYm(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getSc68UsesYm() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesSte(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getSc68UsesSte() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesAmiga(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getSc68UsesAmiga() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugDescription(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getAdplugDescription();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugPatternCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getAdplugPatternCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentPattern(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getAdplugCurrentPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugOrderCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getAdplugOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentOrder(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getAdplugCurrentOrder());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentRow(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getAdplugCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentSpeed(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getAdplugCurrentSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugInstrumentCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getAdplugInstrumentCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugInstrumentNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    std::string value = currentEngine()->getAdplugInstrumentNames();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getHivelyFormatName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyFormatVersion(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelyFormatVersion());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyPositionCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelyPositionCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyRestartPosition(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getHivelyRestartPosition());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyTrackLengthRows(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelyTrackLengthRows());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyTrackCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelyTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyInstrumentCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelyInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelySpeedMultiplier(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelySpeedMultiplier());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentPosition(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getHivelyCurrentPosition());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentRow(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getHivelyCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentTempo(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelyCurrentTempo());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyMixGainPercent(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getHivelyMixGainPercent());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyInstrumentNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getHivelyInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getKlystrackFormatName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackTrackCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getKlystrackTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackInstrumentCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getKlystrackInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackSongLengthRows(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getKlystrackSongLengthRows());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackCurrentRow(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getKlystrackCurrentRow());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackInstrumentNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getKlystrackInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerInstrumentNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getDnfamitrackerInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSampleNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getDnfamitrackerSampleNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getDnfamitrackerFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSystemName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getDnfamitrackerSystemName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerExpansionChips(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getDnfamitrackerExpansionChips());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentSongTitle(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getDnfamitrackerCurrentSongTitle());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongChannelCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerSongChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerSongCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerFrameCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerFrameCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerRowsPerPattern(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerRowsPerPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongSpeed(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerSongSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongTempo(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerSongTempo());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentFrame(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerCurrentFrame());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentRow(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getDnfamitrackerCurrentRow());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceInstrumentNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getFurnaceInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSampleNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getFurnaceSampleNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getFurnaceFormatName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSongVersion(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceSongVersion());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getFurnaceSystemName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemNames(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getFurnaceSystemNames());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceSystemCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSongChannelCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceSongChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceInstrumentCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceWavetableCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceWavetableCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSampleCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceSampleCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceOrderCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceRowsPerPattern(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceRowsPerPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentOrder(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getFurnaceCurrentOrder());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentRow(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getFurnaceCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentTick(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return -1;
    return static_cast<jint>(currentEngine()->getFurnaceCurrentTick());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentSpeed(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceCurrentSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceGrooveLength(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getFurnaceGrooveLength());
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentHz(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0.0f;
    return static_cast<jfloat>(currentEngine()->getFurnaceCurrentHz());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadeFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadeModuleName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadePlayerName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadePlayerName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleFileName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadeModuleFileName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadePlayerFileName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadePlayerFileName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleMd5(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadeModuleMd5());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionExtension(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadeDetectionExtension());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectedFormatName(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadeDetectedFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectedFormatVersion(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) return toJString(env, "");
    return toJString(env, currentEngine()->getUadeDetectedFormatVersion());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionByContent(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getUadeDetectionByContent() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionIsCustom(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->getUadeDetectionIsCustom() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongMin(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getUadeSubsongMin());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongMax(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getUadeSubsongMax());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongDefault(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getUadeSubsongDefault());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeCurrentSubsong(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jint>(currentEngine()->getUadeCurrentSubsong());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleBytes(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jlong>(currentEngine()->getUadeModuleBytes());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSongBytes(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jlong>(currentEngine()->getUadeSongBytes());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongBytes(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jlong>(currentEngine()->getUadeSubsongBytes());
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_teardownOutputStream(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->teardownOutputStreamForSwitch();
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_startEngineNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_startEngine(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_startEngineWithPauseResumeFadeNative(JNIEnv*, jobject) {
    sp_engine_ensure();
    currentEngine()->startWithPauseResumeFade(100, 16.0f);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_stopEngine(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineWithPauseResumeFadeNative(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->stopWithPauseResumeFade(100, 16.0f);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_reconfigureStream(JNIEnv*, jobject, jboolean resumePlayback) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->reconfigureStream(resumePlayback);
}

extern "C" void silicon_vis_projectm_clear_last_preset();

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_releaseCurrentDecoderNative(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->releaseCurrentDecoder();
    silicon_vis_projectm_clear_last_preset();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isEnginePlayingImpl(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_isEnginePlaying(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_loadAudio(JNIEnv* env, jobject thiz, jstring path) {
    Java_com_flopster101_siliconplayer_MainActivity_loadAudio(env, thiz, path);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_loadAudioWithDecoder(
        JNIEnv* env, jobject, jstring path, jstring decoderName) {
    sp_engine_ensure();
    const char* nativePath = env->GetStringUTFChars(path, 0);
    const char* nativeDecoder = env->GetStringUTFChars(decoderName, 0);
    try {
        currentEngine()->setUrl(nativePath, nativeDecoder);
    } catch (const std::exception& e) {
        LOGE("loadAudioWithDecoder: decoder threw: %s", e.what());
    } catch (...) {
        LOGE("loadAudioWithDecoder: decoder threw unknown exception");
    }
    env->ReleaseStringUTFChars(decoderName, nativeDecoder);
    env->ReleaseStringUTFChars(path, nativePath);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderClaimantsForFile(
        JNIEnv* env, jobject, jstring pathStr) {
    if (pathStr == nullptr) {
        return nullptr;
    }
    const char* path = env->GetStringUTFChars(pathStr, nullptr);
    std::vector<std::string> claimants = DecoderRegistry::getInstance().getDecoderClaimants(path);
    env->ReleaseStringUTFChars(pathStr, path);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(claimants.size(), stringClass, nullptr);
    for (size_t i = 0; i < claimants.size(); ++i) {
        jstring item = env->NewStringUTF(claimants[i].c_str());
        env->SetObjectArrayElement(result, i, item);
        env->DeleteLocalRef(item);
    }
    return result;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderExtensionSupportersForFile(
        JNIEnv* env, jobject, jstring pathStr) {
    if (pathStr == nullptr) {
        return nullptr;
    }
    const char* path = env->GetStringUTFChars(pathStr, nullptr);
    std::vector<std::string> supporters = DecoderRegistry::getInstance().getDecoderExtensionSupporters(path);
    env->ReleaseStringUTFChars(pathStr, path);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(supporters.size(), stringClass, nullptr);
    for (size_t i = 0; i < supporters.size(); ++i) {
        jstring item = env->NewStringUTF(supporters[i].c_str());
        env->SetObjectArrayElement(result, i, item);
        env->DeleteLocalRef(item);
    }
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setFastTrackSwitchStartupHint(
        JNIEnv*,
        jobject,
        jboolean enabled) {
    sp_engine_ensure();
    currentEngine()->setFastTrackSwitchStartupHint(enabled == JNI_TRUE);
}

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
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getSubtuneCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCurrentSubtuneIndex(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<jint>(currentEngine()->getCurrentSubtuneIndex());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_selectSubtune(JNIEnv*, jobject, jint index) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->selectSubtune(static_cast<int>(index)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneTitle(JNIEnv* env, jobject, jint index) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    const std::string value = currentEngine()->getSubtuneTitle(static_cast<int>(index));
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneArtist(JNIEnv* env, jobject, jint index) {
    if (currentEngine() == nullptr) {
        return toJString(env, "");
    }
    const std::string value = currentEngine()->getSubtuneArtist(static_cast<int>(index));
    return toJString(env, value);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneDurationSeconds(JNIEnv*, jobject, jint index) {
    if (currentEngine() == nullptr) {
        return 0.0;
    }
    return static_cast<jdouble>(currentEngine()->getSubtuneDurationSeconds(static_cast<int>(index)));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderRenderSampleRateHz(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getDecoderRenderSampleRateHz(env, thiz);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOutputStreamSampleRateHz(JNIEnv* env, jobject thiz) {
    return Java_com_flopster101_siliconplayer_MainActivity_getOutputStreamSampleRateHz(env, thiz);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getTrackBitrate(JNIEnv* env, jobject thiz) {
    if (currentEngine() == nullptr) return 0;
    return static_cast<jlong>(currentEngine()->getTrackBitrate());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isTrackVBR(JNIEnv* env, jobject thiz) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    return currentEngine()->isTrackVBR() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAudioBackendLabel(JNIEnv* env, jobject thiz) {
    if (currentEngine() == nullptr) {
        return toJString(env, "(inactive)");
    }
    return toJString(env, currentEngine()->getAudioBackendLabel());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getStreamBurstFrames(JNIEnv* env, jobject thiz) {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->getStreamBurstFrames();
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setBitPerfectMode(JNIEnv* env, jobject thiz, jboolean enabled) {
    if (currentEngine() != nullptr) {
        currentEngine()->setBitPerfectMode(enabled == JNI_TRUE);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setUacSettlePilotTone(JNIEnv* env, jobject thiz, jboolean enabled) {
    if (currentEngine() != nullptr) {
        currentEngine()->setUacSettlePilotTone(enabled == JNI_TRUE);
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isBitPerfectActive(JNIEnv* env, jobject thiz) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->isBitPerfectModeEnabled() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationWaveformScope(
        JNIEnv* env, jobject, jint channelIndex, jint windowMs, jint triggerMode) {
    if (currentEngine() == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(
            env,
            currentEngine()->getVisualizationWaveformScope(
                    static_cast<int>(channelIndex),
                    static_cast<int>(windowMs),
                    static_cast<int>(triggerMode)
            )
    );
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationBars(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, currentEngine()->getVisualizationBars());
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationVuLevels(JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, currentEngine()->getVisualizationVuLevels());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationChannelCount(JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 2;
    }
    return static_cast<jint>(currentEngine()->getVisualizationChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_renderOfflineAudioFrames(
        JNIEnv* env, jobject, jfloatArray output, jint numFrames, jint sampleRateHz) {
    if (!currentEngine() || !output || numFrames <= 0 ||
        env->GetArrayLength(output) < numFrames * 2) return -1;
    jfloat* samples = env->GetFloatArrayElements(output, nullptr);
    if (!samples) return -1;
    const int rendered = currentEngine()->renderOfflineAudioFrames(samples, numFrames, sampleRateHz);
    env->ReleaseFloatArrayElements(output, samples, 0);
    return rendered;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOfflineLoopPointRepeatPasses(
        JNIEnv*, jobject, jint passes) {
    if (currentEngine()) currentEngine()->setOfflineLoopPointRepeatPasses(passes);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOfflineLoopPointWrapCount(JNIEnv*, jobject) {
    return currentEngine() ? currentEngine()->getOfflineLoopPointWrapCount() : 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOfflineRenderMode(
        JNIEnv*, jobject, jboolean enabled) {
    sp_engine_set_offline_render_mode(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_attachAudioEngineToVisualizer(
        JNIEnv*, jobject, jlong visHandle) {
    if (!visHandle) return;
    AudioEngine* engine = currentEngine();
    if (!engine) return;
    silicon_vis_set_audio_provider(reinterpret_cast<SiliconVisHandle>(visHandle), engine);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setChannelScopeVisualizerActive(
        JNIEnv*, jobject, jboolean active) {
    AudioEngine* engine = currentEngine();
    if (!engine) return;
    engine->setChannelScopeVisualizerActive(active == JNI_TRUE);
}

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
Java_com_flopster101_siliconplayer_NativeBridge_setBackgroundPlaybackMode(
        JNIEnv*,
        jobject,
        jboolean enabled) {
    sp_engine_ensure();
    currentEngine()->setBackgroundPlaybackMode(enabled == JNI_TRUE);
}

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

// Gain control JNI methods
extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterGain(
        JNIEnv* env, jobject thiz, jfloat gainDb) {
    sp_engine_ensure();
    currentEngine()->setMasterGain(static_cast<float>(gainDb));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setPluginGain(
        JNIEnv* env, jobject thiz, jfloat gainDb) {
    sp_engine_ensure();
    currentEngine()->setPluginGain(static_cast<float>(gainDb));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setSongGain(
        JNIEnv* env, jobject thiz, jfloat gainDb) {
    sp_engine_ensure();
    currentEngine()->setSongGain(static_cast<float>(gainDb));
}

namespace {

struct LegacyDspShimState {
    bool forceMono = false;
    int bassDepth = 2;
    int bassRange = 2;
    int surroundDepth = 8;
    int surroundDelayMs = 20;
    int reverbDepth = 8;
    int reverbPreset = 0;
    int bitCrushBits = 16;
};

std::mutex gLegacyDspShimMutex;
LegacyDspShimState gLegacyDspShim;

int legacyOpenMptOrderRank(std::string_view id) {
    if (id == "openmpt.bass") return 0;
    if (id == "openmpt.surround") return 1;
    if (id == "openmpt.reverb") return 2;
    if (id == "openmpt.bitcrush") return 3;
    return 100;
}

const siliconplayer::effects::EffectNodeSpec* findActiveNode(
        const siliconplayer::effects::EffectChainSpec& spec,
        std::string_view id) {
    for (const auto& node : spec.nodes) {
        if (node.id == id && node.enabled) {
            return &node;
        }
    }
    return nullptr;
}

void syncShimDefaultsFromSpecLocked(const siliconplayer::effects::EffectChainSpec& spec) {
    gLegacyDspShim.forceMono = spec.masterOptions.mono;
    for (const auto& node : spec.nodes) {
        if (node.id == "openmpt.bass" && node.params.size() >= 2) {
            gLegacyDspShim.bassDepth = static_cast<int>(std::lrint(node.params[0]));
            gLegacyDspShim.bassRange = static_cast<int>(std::lrint(node.params[1]));
        } else if (node.id == "openmpt.surround" && node.params.size() >= 2) {
            gLegacyDspShim.surroundDepth = static_cast<int>(std::lrint(node.params[0]));
            gLegacyDspShim.surroundDelayMs = static_cast<int>(std::lrint(node.params[1]));
        } else if (node.id == "openmpt.reverb" && node.params.size() >= 2) {
            gLegacyDspShim.reverbDepth = static_cast<int>(std::lrint(node.params[0]));
            gLegacyDspShim.reverbPreset = static_cast<int>(std::lrint(node.params[1]));
        } else if (node.id == "openmpt.bitcrush" && !node.params.empty()) {
            gLegacyDspShim.bitCrushBits = static_cast<int>(std::lrint(node.params[0]));
        }
    }
}

void upsertOrRemoveLegacyNodeLocked(
        siliconplayer::effects::EffectChainSpec& spec,
        std::string_view id,
        bool enabled,
        std::vector<float> params) {
    for (auto it = spec.nodes.begin(); it != spec.nodes.end(); ++it) {
        if (it->id == id) {
            if (!enabled) {
                spec.nodes.erase(it);
            } else {
                it->enabled = true;
                it->params = std::move(params);
            }
            return;
        }
    }
    if (!enabled) {
        return;
    }
    const int targetRank = legacyOpenMptOrderRank(id);
    auto insertPos = spec.nodes.end();
    for (auto it = spec.nodes.begin(); it != spec.nodes.end(); ++it) {
        const int rank = legacyOpenMptOrderRank(it->id);
        if (rank < 100 && rank > targetRank) {
            insertPos = it;
            break;
        }
    }
    siliconplayer::effects::EffectNodeSpec created;
    created.id = std::string(id);
    created.enabled = true;
    created.params = std::move(params);
    spec.nodes.insert(insertPos, std::move(created));
}

void updateLegacyNodeParamsIfPresentLocked(
        siliconplayer::effects::EffectChainSpec& spec,
        std::string_view id,
        const std::vector<float>& params) {
    for (auto& node : spec.nodes) {
        if (node.id == id) {
            node.params = params;
            return;
        }
    }
}

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setEffectChain(
        JNIEnv* env, jobject, jstring chainJson) {
    sp_engine_ensure();
    std::string jsonStr;
    if (chainJson != nullptr) {
        const char* utf = env->GetStringUTFChars(chainJson, nullptr);
        if (utf != nullptr) {
            jsonStr = utf;
            env->ReleaseStringUTFChars(chainJson, utf);
        }
    }
    const auto spec = siliconplayer::effects::parseEffectChainJson(jsonStr);
    {
        std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
        syncShimDefaultsFromSpecLocked(spec);
    }
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getEffectChain(
        JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, siliconplayer::effects::serializeEffectChainJson({}));
    }
    return toJString(env, currentEngine()->getEffectChainJson());
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setSpatializerConfig(
        JNIEnv* env, jobject, jstring configJson) {
    sp_engine_ensure();
    std::string jsonStr;
    if (configJson != nullptr) {
        const char* utf = env->GetStringUTFChars(configJson, nullptr);
        if (utf != nullptr) {
            jsonStr = utf;
            env->ReleaseStringUTFChars(configJson, utf);
        }
    }
    currentEngine()->setSpatializerConfig(siliconplayer::spatial::parseSpatializerConfigJson(jsonStr));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSpatializerConfig(
        JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return toJString(env, siliconplayer::spatial::serializeSpatializerConfigJson({}));
    }
    return toJString(
            env,
            siliconplayer::spatial::serializeSpatializerConfigJson(currentEngine()->getSpatializerConfig())
    );
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getEffectDescriptorsJson(
        JNIEnv* env, jobject) {
    return toJString(env, siliconplayer::effects::EffectRegistry::getInstance().getEffectDescriptorsJson());
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setForceMono(
        JNIEnv*, jobject, jboolean enabled) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.forceMono = (enabled == JNI_TRUE);
    auto spec = currentEngine()->getEffectChainSpec();
    spec.masterOptions.mono = gLegacyDspShim.forceMono;
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOutputLimiterEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    sp_engine_ensure();
    currentEngine()->setOutputLimiterEnabled(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setLookaheadClipperMode(
        JNIEnv*, jobject, jint mode) {
    sp_engine_ensure();
    currentEngine()->setLookaheadClipperMode(static_cast<int>(mode));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMultiChannelOutputMode(
        JNIEnv*, jobject, jint mode) {
    sp_engine_ensure();
    currentEngine()->setMultiChannelOutputMode(static_cast<int>(mode));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.bass",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassDepth(
        JNIEnv*, jobject, jint depth) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bassDepth = std::clamp(static_cast<int>(depth), 0, 4);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bass",
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassRange(
        JNIEnv*, jobject, jint range) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bassRange = std::clamp(static_cast<int>(range), 0, 4);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bass",
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.surround",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundDepth(
        JNIEnv*, jobject, jint depth) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.surroundDepth = std::clamp(static_cast<int>(depth), 1, 16);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.surround",
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundDelayMs(
        JNIEnv*, jobject, jint delayMs) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    const int clamped = std::clamp(static_cast<int>(delayMs), 5, 45);
    gLegacyDspShim.surroundDelayMs = 5 + (((clamped - 5) + 2) / 5) * 5;
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.surround",
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.reverb",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbDepth(
        JNIEnv*, jobject, jint depth) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.reverbDepth = std::clamp(static_cast<int>(depth), 1, 16);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.reverb",
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbPreset(
        JNIEnv*, jobject, jint preset) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.reverbPreset = std::clamp(static_cast<int>(preset), 0, 28);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.reverb",
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBitCrushEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.bitcrush",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.bitCrushBits) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBitCrushBits(
        JNIEnv*, jobject, jint bits) {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bitCrushBits = std::clamp(static_cast<int>(bits), 1, 24);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bitcrush",
            { static_cast<float>(gLegacyDspShim.bitCrushBits) });
    currentEngine()->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterGain(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0.0f;
    }
    return static_cast<jfloat>(currentEngine()->getMasterGain());
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getPluginGain(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0.0f;
    }
    return static_cast<jfloat>(currentEngine()->getPluginGain());
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSongGain(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return 0.0f;
    }
    return static_cast<jfloat>(currentEngine()->getSongGain());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getForceMono(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
        return gLegacyDspShim.forceMono ? JNI_TRUE : JNI_FALSE;
    }
    return currentEngine()->getEffectChainSpec().masterOptions.mono ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassEnabled(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.bass") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassDepth(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bass"); node && node->params.size() >= 1) {
            return static_cast<jint>(std::lrint(node->params[0]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.bassDepth);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassRange(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bass"); node && node->params.size() >= 2) {
            return static_cast<jint>(std::lrint(node->params[1]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.bassRange);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundEnabled(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.surround") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundDepth(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.surround"); node && node->params.size() >= 1) {
            return static_cast<jint>(std::lrint(node->params[0]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.surroundDepth);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundDelayMs(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.surround"); node && node->params.size() >= 2) {
            return static_cast<jint>(std::lrint(node->params[1]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.surroundDelayMs);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbEnabled(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.reverb") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbDepth(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.reverb"); node && node->params.size() >= 1) {
            return static_cast<jint>(std::lrint(node->params[0]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.reverbDepth);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbPreset(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.reverb"); node && node->params.size() >= 2) {
            return static_cast<jint>(std::lrint(node->params[1]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.reverbPreset);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBitCrushEnabled(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) return JNI_FALSE;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.bitcrush") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBitCrushBits(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bitcrush"); node && !node->params.empty()) {
            return static_cast<jint>(std::lrint(node->params[0]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.bitCrushBits);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterChannelMute(
        JNIEnv*, jobject, jint channelIndex, jboolean enabled) {
    sp_engine_ensure();
    currentEngine()->setMasterChannelMute(static_cast<int>(channelIndex), enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterChannelSolo(
        JNIEnv*, jobject, jint channelIndex, jboolean enabled) {
    sp_engine_ensure();
    currentEngine()->setMasterChannelSolo(static_cast<int>(channelIndex), enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterChannelMute(
        JNIEnv*, jobject, jint channelIndex) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->getMasterChannelMute(static_cast<int>(channelIndex)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterChannelSolo(
        JNIEnv*, jobject, jint channelIndex) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->getMasterChannelSolo(static_cast<int>(channelIndex)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelNames(
        JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return env->NewObjectArray(0, env->FindClass("java/lang/String"), nullptr);
    }
    return toJStringArray(env, currentEngine()->getDecoderToggleChannelNames());
}

extern "C" JNIEXPORT jbooleanArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelAvailability(
        JNIEnv* env, jobject) {
    if (currentEngine() == nullptr) {
        return env->NewBooleanArray(0);
    }
    return toJBooleanArray(env, currentEngine()->getDecoderToggleChannelAvailability());
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderToggleChannelMuted(
        JNIEnv*, jobject, jint channelIndex, jboolean enabled) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setDecoderToggleChannelMuted(static_cast<int>(channelIndex), enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelMuted(
        JNIEnv*, jobject, jint channelIndex) {
    if (currentEngine() == nullptr) {
        return JNI_FALSE;
    }
    return currentEngine()->getDecoderToggleChannelMuted(static_cast<int>(channelIndex))
           ? JNI_TRUE
           : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_clearDecoderToggleChannelMutes(
        JNIEnv*, jobject) {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->clearDecoderToggleChannelMutes();
}

// ============================================================================
// Decoder Registry Management JNI Methods
// ============================================================================

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getRegisteredDecoderNames(
        JNIEnv* env, jobject thiz) {
    std::vector<std::string> names = DecoderRegistry::getInstance().getRegisteredDecoderNames();

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(names.size(), stringClass, nullptr);

    for (size_t i = 0; i < names.size(); ++i) {
        jstring name = env->NewStringUTF(names[i].c_str());
        env->SetObjectArrayElement(result, i, name);
        env->DeleteLocalRef(name);
    }

    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderEnabled(
        JNIEnv* env, jobject thiz, jstring decoderName, jboolean enabled) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    DecoderRegistry::getInstance().setDecoderEnabled(name, enabled == JNI_TRUE);
    env->ReleaseStringUTFChars(decoderName, name);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isDecoderEnabled(
        JNIEnv* env, jobject thiz, jstring decoderName) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    bool enabled = DecoderRegistry::getInstance().isDecoderEnabled(name);
    env->ReleaseStringUTFChars(decoderName, name);
    return enabled ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderPriority(
        JNIEnv* env, jobject thiz, jstring decoderName, jint priority) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    DecoderRegistry::getInstance().setDecoderPriority(name, static_cast<int>(priority));
    env->ReleaseStringUTFChars(decoderName, name);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderPriority(
        JNIEnv* env, jobject thiz, jstring decoderName) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    int priority = DecoderRegistry::getInstance().getDecoderPriority(name);
    env->ReleaseStringUTFChars(decoderName, name);
    return static_cast<jint>(priority);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderDefaultPriority(
        JNIEnv* env, jobject thiz, jstring decoderName) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    int priority = DecoderRegistry::getInstance().getDecoderDefaultPriority(name);
    env->ReleaseStringUTFChars(decoderName, name);
    return static_cast<jint>(priority);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderSupportedExtensions(
        JNIEnv* env, jobject thiz, jstring decoderName) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    std::vector<std::string> extensions = DecoderRegistry::getInstance().getDecoderSupportedExtensions(name);
    env->ReleaseStringUTFChars(decoderName, name);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(extensions.size(), stringClass, nullptr);

    for (size_t i = 0; i < extensions.size(); ++i) {
        jstring ext = env->NewStringUTF(extensions[i].c_str());
        env->SetObjectArrayElement(result, i, ext);
        env->DeleteLocalRef(ext);
    }

    return result;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderEnabledExtensions(
        JNIEnv* env, jobject thiz, jstring decoderName) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    std::vector<std::string> extensions = DecoderRegistry::getInstance().getDecoderEnabledExtensions(name);
    env->ReleaseStringUTFChars(decoderName, name);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(extensions.size(), stringClass, nullptr);

    for (size_t i = 0; i < extensions.size(); ++i) {
        jstring ext = env->NewStringUTF(extensions[i].c_str());
        env->SetObjectArrayElement(result, i, ext);
        env->DeleteLocalRef(ext);
    }

    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderEnabledExtensions(
        JNIEnv* env, jobject thiz, jstring decoderName, jobjectArray extensions) {
    const char* name = env->GetStringUTFChars(decoderName, 0);

    std::vector<std::string> extVector;
    jsize length = env->GetArrayLength(extensions);
    for (jsize i = 0; i < length; ++i) {
        jstring ext = (jstring) env->GetObjectArrayElement(extensions, i);
        const char* extChars = env->GetStringUTFChars(ext, 0);
        extVector.push_back(extChars);
        env->ReleaseStringUTFChars(ext, extChars);
        env->DeleteLocalRef(ext);
    }

    DecoderRegistry::getInstance().setDecoderEnabledExtensions(name, extVector);
    env->ReleaseStringUTFChars(decoderName, name);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_decoderSupportsFeature(
        JNIEnv* env, jobject thiz, jstring decoderName, jstring feature) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    const char* featureChars = env->GetStringUTFChars(feature, 0);
    bool supported = DecoderRegistry::getInstance().supportsDecoderFeature(
            name, featureChars ? featureChars : "");
    env->ReleaseStringUTFChars(decoderName, name);
    env->ReleaseStringUTFChars(feature, featureChars);
    return supported ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeTextCapabilities(
        JNIEnv* env, jobject thiz, jstring decoderName) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    int caps = DecoderRegistry::getInstance().getChannelScopeTextCapabilities(name);
    if (caps != 0 && currentEngine()) {
        const int current = currentEngine()->getCurrentChannelScopeTextCapabilities(name);
        if (current >= 0) caps &= current;
    }
    env->ReleaseStringUTFChars(decoderName, name);
    return caps;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_hasDecoderExtensionOverride(
        JNIEnv* env, jobject thiz, jstring decoderName) {
    const char* name = env->GetStringUTFChars(decoderName, 0);
    bool hasOverride = DecoderRegistry::getInstance().hasDecoderExtensionOverride(name);
    env->ReleaseStringUTFChars(decoderName, name);
    return hasOverride ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_probeTrackMetadata(
        JNIEnv* env, jobject, jstring pathStr, jint subtuneIndex) {
    if (pathStr == nullptr) {
        return nullptr;
    }
    const char* path = env->GetStringUTFChars(pathStr, nullptr);
    if (path == nullptr) {
        return nullptr;
    }

    SpProbeMetadata meta;
    const bool ok = sp_probe_track_metadata(path, static_cast<int>(subtuneIndex), meta);
    env->ReleaseStringUTFChars(pathStr, path);
    if (!ok) {
        return nullptr;
    }

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(4, stringClass, nullptr);
    if (result == nullptr) {
        return nullptr;
    }
    if (!meta.title.empty()) {
        jstring jTitle = toJString(env, meta.title);
        env->SetObjectArrayElement(result, 0, jTitle);
        env->DeleteLocalRef(jTitle);
    }
    if (!meta.artist.empty()) {
        jstring jArtist = toJString(env, meta.artist);
        env->SetObjectArrayElement(result, 1, jArtist);
        env->DeleteLocalRef(jArtist);
    }
    if (!meta.album.empty()) {
        jstring jAlbum = toJString(env, meta.album);
        env->SetObjectArrayElement(result, 2, jAlbum);
        env->DeleteLocalRef(jAlbum);
    }
    if (std::isfinite(meta.durationSeconds) && meta.durationSeconds > 0.0) {
        std::string durStr = std::to_string(meta.durationSeconds);
        jstring jDur = toJString(env, durStr);
        env->SetObjectArrayElement(result, 3, jDur);
        env->DeleteLocalRef(jDur);
    }
    return result;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_probeTrackArtwork(
        JNIEnv* env, jobject, jstring pathStr) {
    if (pathStr == nullptr) {
        return nullptr;
    }
    const char* path = env->GetStringUTFChars(pathStr, nullptr);
    if (path == nullptr) {
        return nullptr;
    }

    std::vector<uint8_t> artwork;
    const bool ok = sp_probe_track_artwork(path, artwork);
    env->ReleaseStringUTFChars(pathStr, path);
    if (!ok) {
        return nullptr;
    }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(artwork.size()));
    if (result == nullptr) {
        return nullptr;
    }
    env->SetByteArrayRegion(
            result,
            0,
            static_cast<jsize>(artwork.size()),
            reinterpret_cast<const jbyte*>(artwork.data())
    );
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setUadeRuntimePaths(
        JNIEnv* env,
        jobject,
        jstring baseDir,
        jstring uadeCorePath) {
    if (baseDir == nullptr) {
        sp_uade_clear_runtime_paths();
        return;
    }
    const char* nativeBaseDir = env->GetStringUTFChars(baseDir, 0);
    const char* nativeUadeCorePath = nullptr;
    if (uadeCorePath != nullptr) {
        nativeUadeCorePath = env->GetStringUTFChars(uadeCorePath, 0);
    }
    if (nativeBaseDir != nullptr) {
        sp_uade_set_runtime_paths(
                nativeBaseDir,
                nativeUadeCorePath != nullptr ? nativeUadeCorePath : ""
        );
    } else {
        sp_uade_clear_runtime_paths();
    }
    if (nativeUadeCorePath != nullptr) {
        env->ReleaseStringUTFChars(uadeCorePath, nativeUadeCorePath);
    }
    if (nativeBaseDir != nullptr) {
        env->ReleaseStringUTFChars(baseDir, nativeBaseDir);
    }
}
