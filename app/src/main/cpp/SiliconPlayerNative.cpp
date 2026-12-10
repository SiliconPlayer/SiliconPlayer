#include <jni.h>
#define SP_LOG_MODULE "SiliconPlayerNative"
#include "SiliconLog.h"
#include <string>
#include <exception>
#include <cstdint>
#include <cstring>
#include <cmath>
#include <clocale>
#include <locale>
#include "AudioEngine.h"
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
static AudioEngine *audioEngine = nullptr;
static bool offlineRenderModeRequested = false;
static std::mutex engineMutex;

AudioEngine* getGlobalAudioEngine() {
    std::lock_guard<std::mutex> lock(engineMutex);
    return audioEngine;
}
static ChannelScopeTrigger channelScopeTrigger;
static jstring toJString(JNIEnv* env, std::string_view value);
static JavaVM* gJavaVm = nullptr;
static jclass gNativeBridgeClass = nullptr;
static jmethodID gResolveArchiveCompanionMethod = nullptr;
static jmethodID gOpenSmbAvioHandleMethod = nullptr;
static jmethodID gReadSmbAvioHandleMethod = nullptr;
static jmethodID gGetSmbAvioHandleSizeMethod = nullptr;
static jmethodID gCloseSmbAvioHandleMethod = nullptr;
static std::mutex gUadeRuntimePathsMutex;
static std::string gUadeRuntimeBaseDir;
static std::string gUadeRuntimeCorePath;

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
        if (gJavaVm == nullptr) {
            return;
        }
        const jint getEnvResult = gJavaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (getEnvResult == JNI_EDETACHED) {
            if (attachCurrentThreadCompat(gJavaVm, &env, nullptr) == JNI_OK && env != nullptr) {
                didAttach = true;
            } else {
                env = nullptr;
            }
        } else if (getEnvResult != JNI_OK || env == nullptr) {
            env = nullptr;
        }
    }

    ~AttachedEnv() {
        if (didAttach && gJavaVm != nullptr) {
            gJavaVm->DetachCurrentThread();
        }
    }
};
}

std::string resolveArchiveCompanionPathForNative(
        const std::string& basePath,
        const std::string& requestedPath
) {
    if (gJavaVm == nullptr || gNativeBridgeClass == nullptr || gResolveArchiveCompanionMethod == nullptr) {
        return {};
    }
    JNIEnv* env = nullptr;
    bool didAttach = false;
    const jint getEnvResult = gJavaVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
    if (getEnvResult == JNI_EDETACHED) {
        if (attachCurrentThreadCompat(gJavaVm, &env, nullptr) != JNI_OK || env == nullptr) {
            return {};
        }
        didAttach = true;
    } else if (getEnvResult != JNI_OK || env == nullptr) {
        return {};
    }

    std::string resolvedPath;
    jstring jBasePath = env->NewStringUTF(basePath.c_str());
    jstring jRequestedPath = env->NewStringUTF(requestedPath.c_str());
    jobject jResolvedObj = env->CallStaticObjectMethod(
            gNativeBridgeClass,
            gResolveArchiveCompanionMethod,
            jBasePath,
            jRequestedPath
    );
    if (!env->ExceptionCheck() && jResolvedObj != nullptr) {
        auto* jResolved = reinterpret_cast<jstring>(jResolvedObj);
        const char* utf = env->GetStringUTFChars(jResolved, nullptr);
        if (utf != nullptr) {
            resolvedPath = utf;
            env->ReleaseStringUTFChars(jResolved, utf);
        }
        env->DeleteLocalRef(jResolved);
    } else if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    env->DeleteLocalRef(jRequestedPath);
    env->DeleteLocalRef(jBasePath);
    if (didAttach) {
        gJavaVm->DetachCurrentThread();
    }
    return resolvedPath;
}

bool openSmbAvioHandleForNative(const std::string& requestUri, int64_t* outHandleId) {
    if (outHandleId == nullptr ||
        gNativeBridgeClass == nullptr ||
        gOpenSmbAvioHandleMethod == nullptr) {
        return false;
    }

    AttachedEnv attachedEnv;
    if (attachedEnv.env == nullptr) {
        return false;
    }

    JNIEnv* env = attachedEnv.env;
    jstring jRequestUri = env->NewStringUTF(requestUri.c_str());
    if (jRequestUri == nullptr) {
        return false;
    }

    const jlong handleId = env->CallStaticLongMethod(
            gNativeBridgeClass,
            gOpenSmbAvioHandleMethod,
            jRequestUri
    );
    env->DeleteLocalRef(jRequestUri);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return false;
    }
    if (handleId <= 0) {
        return false;
    }
    *outHandleId = static_cast<int64_t>(handleId);
    return true;
}

int readSmbAvioHandleForNative(int64_t handleId, int64_t offset, uint8_t* buffer, int length) {
    if (handleId <= 0 ||
        buffer == nullptr ||
        length <= 0 ||
        gNativeBridgeClass == nullptr ||
        gReadSmbAvioHandleMethod == nullptr) {
        return -1;
    }

    AttachedEnv attachedEnv;
    if (attachedEnv.env == nullptr) {
        return -1;
    }

    JNIEnv* env = attachedEnv.env;
    jbyteArray jBuffer = env->NewByteArray(length);
    if (jBuffer == nullptr) {
        return -1;
    }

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
        env->GetByteArrayRegion(
                jBuffer,
                0,
                static_cast<jsize>(std::min(bytesRead, length)),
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

int64_t getSmbAvioHandleSizeForNative(int64_t handleId) {
    if (handleId <= 0 ||
        gNativeBridgeClass == nullptr ||
        gGetSmbAvioHandleSizeMethod == nullptr) {
        return -1;
    }

    AttachedEnv attachedEnv;
    if (attachedEnv.env == nullptr) {
        return -1;
    }

    JNIEnv* env = attachedEnv.env;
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

void closeSmbAvioHandleForNative(int64_t handleId) {
    if (handleId <= 0 ||
        gNativeBridgeClass == nullptr ||
        gCloseSmbAvioHandleMethod == nullptr) {
        return;
    }

    AttachedEnv attachedEnv;
    if (attachedEnv.env == nullptr) {
        return;
    }

    JNIEnv* env = attachedEnv.env;
    env->CallStaticVoidMethod(
            gNativeBridgeClass,
            gCloseSmbAvioHandleMethod,
            static_cast<jlong>(handleId)
    );
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
}

extern "C" __attribute__((visibility("default")))
int siliconplayer_open_smb_avio_handle(const char* requestUri, int64_t* outHandleId) {
    if (requestUri == nullptr) return 0;
    return openSmbAvioHandleForNative(requestUri, outHandleId) ? 1 : 0;
}

extern "C" __attribute__((visibility("default")))
int siliconplayer_read_smb_avio_handle(int64_t handleId, int64_t offset, uint8_t* buffer, int length) {
    return readSmbAvioHandleForNative(handleId, offset, buffer, length);
}

extern "C" __attribute__((visibility("default")))
int64_t siliconplayer_get_smb_avio_handle_size(int64_t handleId) {
    return getSmbAvioHandleSizeForNative(handleId);
}

extern "C" __attribute__((visibility("default")))
void siliconplayer_close_smb_avio_handle(int64_t handleId) {
    closeSmbAvioHandleForNative(handleId);
}

extern "C" __attribute__((visibility("default")))
int siliconplayer_resolve_archive_companion_path(
        const char* basePath,
        const char* requestedPath,
        char* outputPath,
        size_t outputPathSize
) {
    if (basePath == nullptr || requestedPath == nullptr || outputPath == nullptr || outputPathSize == 0) {
        return 0;
    }
    const std::string resolved = resolveArchiveCompanionPathForNative(basePath, requestedPath);
    if (resolved.empty() || resolved.size() >= outputPathSize) {
        outputPath[0] = '\0';
        return 0;
    }
    std::memcpy(outputPath, resolved.c_str(), resolved.size() + 1);
    return 1;
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    std::setlocale(LC_ALL, "C");
    try {
        std::locale::global(std::locale::classic());
    } catch (...) {}
    // Warm the classic-locale facet caches while this runtime is pristine:
    // third-party libs with a statically linked libstdc++ (Skiko) scramble
    // lazy facet init once loaded, faulting later integer formats inside
    // moneypunct::do_grouping. Built caches are never rebuilt, so one dummy
    // format here immunizes the process (the desktop entry point loads this
    // library before Compose pulls in Skiko).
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
    if (localNativeBridgeClass == nullptr) {
        return JNI_ERR;
    }
    gNativeBridgeClass = reinterpret_cast<jclass>(env->NewGlobalRef(localNativeBridgeClass));
    env->DeleteLocalRef(localNativeBridgeClass);
    if (gNativeBridgeClass == nullptr) {
        return JNI_ERR;
    }

    gResolveArchiveCompanionMethod = env->GetStaticMethodID(
            gNativeBridgeClass,
            "resolveArchiveCompanionPathForNative",
            "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"
    );
    if (gResolveArchiveCompanionMethod == nullptr) {
        return JNI_ERR;
    }

    gOpenSmbAvioHandleMethod = env->GetStaticMethodID(
            gNativeBridgeClass,
            "openSmbAvioHandle",
            "(Ljava/lang/String;)J"
    );
    if (gOpenSmbAvioHandleMethod == nullptr) {
        return JNI_ERR;
    }

    gReadSmbAvioHandleMethod = env->GetStaticMethodID(
            gNativeBridgeClass,
            "readSmbAvioHandle",
            "(JJ[BI)I"
    );
    if (gReadSmbAvioHandleMethod == nullptr) {
        return JNI_ERR;
    }

    gGetSmbAvioHandleSizeMethod = env->GetStaticMethodID(
            gNativeBridgeClass,
            "getSmbAvioHandleSize",
            "(J)J"
    );
    if (gGetSmbAvioHandleSizeMethod == nullptr) {
        return JNI_ERR;
    }

    gCloseSmbAvioHandleMethod = env->GetStaticMethodID(
            gNativeBridgeClass,
            "closeSmbAvioHandle",
            "(J)V"
    );
    if (gCloseSmbAvioHandleMethod == nullptr) {
        return JNI_ERR;
    }

    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* vm, void*) {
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
}

static void ensureEngine() {
    std::lock_guard<std::mutex> lock(engineMutex);
    if (audioEngine == nullptr) {
        audioEngine = new AudioEngine(offlineRenderModeRequested);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setUadeRuntimePaths(
        JNIEnv* env,
        jobject,
        jstring baseDir,
        jstring uadeCorePath) {
    if (baseDir == nullptr) {
        std::lock_guard<std::mutex> lock(gUadeRuntimePathsMutex);
        gUadeRuntimeBaseDir.clear();
        gUadeRuntimeCorePath.clear();
        return;
    }
    const char* nativeBaseDir = env->GetStringUTFChars(baseDir, 0);
    const char* nativeUadeCorePath = nullptr;
    if (uadeCorePath != nullptr) {
        nativeUadeCorePath = env->GetStringUTFChars(uadeCorePath, 0);
    }
    if (nativeBaseDir != nullptr && nativeUadeCorePath != nullptr) {
        {
            std::lock_guard<std::mutex> lock(gUadeRuntimePathsMutex);
            gUadeRuntimeBaseDir = nativeBaseDir;
            gUadeRuntimeCorePath = nativeUadeCorePath;
        }
        env->ReleaseStringUTFChars(uadeCorePath, nativeUadeCorePath);
        env->ReleaseStringUTFChars(baseDir, nativeBaseDir);
    } else if (nativeBaseDir != nullptr) {
        {
            std::lock_guard<std::mutex> lock(gUadeRuntimePathsMutex);
            gUadeRuntimeBaseDir = nativeBaseDir;
            gUadeRuntimeCorePath.clear();
        }
        if (nativeUadeCorePath != nullptr) {
            env->ReleaseStringUTFChars(uadeCorePath, nativeUadeCorePath);
        }
        env->ReleaseStringUTFChars(baseDir, nativeBaseDir);
    } else {
        if (nativeUadeCorePath != nullptr) {
            env->ReleaseStringUTFChars(uadeCorePath, nativeUadeCorePath);
        }
        std::lock_guard<std::mutex> lock(gUadeRuntimePathsMutex);
        gUadeRuntimeBaseDir.clear();
        gUadeRuntimeCorePath.clear();
    }
}

extern "C" __attribute__((visibility("default")))
int siliconplayer_get_uade_runtime_paths(
        char* baseDir,
        size_t baseDirSize,
        char* uadeCorePath,
        size_t uadeCorePathSize
) {
    if (baseDir == nullptr || uadeCorePath == nullptr || baseDirSize == 0 || uadeCorePathSize == 0) {
        return 0;
    }
    std::lock_guard<std::mutex> lock(gUadeRuntimePathsMutex);
    if (gUadeRuntimeBaseDir.empty()) {
        baseDir[0] = '\0';
        uadeCorePath[0] = '\0';
        return 0;
    }
    std::strncpy(baseDir, gUadeRuntimeBaseDir.c_str(), baseDirSize - 1);
    baseDir[baseDirSize - 1] = '\0';
    std::strncpy(uadeCorePath, gUadeRuntimeCorePath.c_str(), uadeCorePathSize - 1);
    uadeCorePath[uadeCorePathSize - 1] = '\0';
    return 1;
}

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
    ensureEngine();
    audioEngine->start();
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stopEngine(JNIEnv* env, jobject) {
    if (audioEngine != nullptr) {
        AudioEngine* engine = audioEngine;
        std::thread([engine]() {
            engine->stop();
        }).detach();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_stopEngineSync(JNIEnv*, jobject) {
    if (audioEngine != nullptr) {
        audioEngine->stop();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineSyncNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_stopEngineSync(env, thiz);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_isEnginePlaying(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->isEnginePlaying() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_loadAudio(JNIEnv* env, jobject, jstring path) {
    ensureEngine();
    const char *nativePath = env->GetStringUTFChars(path, 0);
    // A decoder throwing (e.g. bad_alloc on a corrupt file) must not abort
    // the process; a failed open leaves no decoder loaded.
    try {
        audioEngine->setUrl(nativePath);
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
    if (audioEngine == nullptr) {
        return 0.0;
    }
    return audioEngine->getDurationSeconds();
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getPosition(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return 0.0;
    }
    return audioEngine->getPositionSeconds();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeNaturalEndEvent(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->consumeNaturalEndEvent() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeTransportErrorEvent(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->consumeTransportErrorEvent() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_MainActivity_consumeDecoderFallbackEvent(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return nullptr;
    }
    std::string unavailable;
    std::string fallback;
    if (!audioEngine->consumeDecoderFallbackEvent(unavailable, fallback)) {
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
    if (audioEngine == nullptr) {
        return nullptr;
    }
    std::string kind;
    std::string decoderName;
    if (!audioEngine->consumeDecoderNoticeEvent(kind, decoderName)) {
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
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->seekToSeconds(static_cast<double>(seconds));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_isSeekInProgress(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->isSeekInProgress() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setLooping(JNIEnv* env, jobject, jboolean enabled) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->setLooping(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setRepeatMode(JNIEnv* env, jobject, jint mode) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->setRepeatMode(static_cast<int>(mode));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setCoreOutputSampleRate(
        JNIEnv* env, jobject, jstring coreName, jint sampleRateHz) {
    ensureEngine();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    audioEngine->setCoreOutputSampleRate(nativeCoreName, static_cast<int>(sampleRateHz));
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setCoreOption(
        JNIEnv* env, jobject, jstring coreName, jstring optionName, jstring optionValue) {
    ensureEngine();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const char* nativeOptionName = env->GetStringUTFChars(optionName, 0);
    const char* nativeOptionValue = env->GetStringUTFChars(optionValue, 0);
    audioEngine->setCoreOption(nativeCoreName, nativeOptionName, nativeOptionValue);
    env->ReleaseStringUTFChars(optionValue, nativeOptionValue);
    env->ReleaseStringUTFChars(optionName, nativeOptionName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreCapabilities(
        JNIEnv* env, jobject, jstring coreName) {
    ensureEngine();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    int caps = audioEngine->getCoreCapabilities(nativeCoreName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(caps);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreRepeatModeCapabilities(
        JNIEnv* env, jobject, jstring coreName) {
    ensureEngine();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const int caps = audioEngine->getCoreRepeatModeCapabilities(nativeCoreName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(caps);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreTimelineMode(
        JNIEnv* env, jobject, jstring coreName) {
    ensureEngine();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const int mode = audioEngine->getCoreTimelineMode(nativeCoreName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(mode);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreOptionApplyPolicy(
        JNIEnv* env, jobject, jstring coreName, jstring optionName) {
    ensureEngine();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    const char* nativeOptionName = env->GetStringUTFChars(optionName, 0);
    const int policy = audioEngine->getCoreOptionApplyPolicy(nativeCoreName, nativeOptionName);
    env->ReleaseStringUTFChars(optionName, nativeOptionName);
    env->ReleaseStringUTFChars(coreName, nativeCoreName);
    return static_cast<jint>(policy);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCoreFixedSampleRateHz(
        JNIEnv* env, jobject, jstring coreName) {
    ensureEngine();
    const char* nativeCoreName = env->GetStringUTFChars(coreName, 0);
    int hz = audioEngine->getCoreFixedSampleRateHz(nativeCoreName);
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
    ensureEngine();
    audioEngine->setAudioPipelineConfig(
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
    ensureEngine();
    audioEngine->setEndFadeApplyToAllTracks(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeDurationMs(
        JNIEnv*,
        jobject,
        jint durationMs) {
    ensureEngine();
    audioEngine->setEndFadeDurationMs(static_cast<int>(durationMs));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_MainActivity_setEndFadeCurve(
        JNIEnv*,
        jobject,
        jint curve) {
    ensureEngine();
    audioEngine->setEndFadeCurve(static_cast<int>(curve));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackTitle(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getTitle();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackArtist(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getArtist();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackComposer(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getComposer();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackGenre(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getGenre();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackAlbum(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getAlbum();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackYear(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackDate(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getDate();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackCopyright(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackComment(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackSampleRate(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getSampleRate());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_MainActivity_hasNativeSampleRate(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->hasNativeSampleRate() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackChannelCount(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getDisplayChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepth(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getBitDepth());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTrackBitDepthLabel(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "Unknown");
    }
    std::string value = audioEngine->getBitDepthLabel();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getRepeatModeCapabilities(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return 1; // Track repeat support by default.
    }
    return static_cast<jint>(audioEngine->getRepeatModeCapabilities());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getPlaybackCapabilities(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return static_cast<jint>(
                AudioDecoder::PLAYBACK_CAP_SEEK |
                AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE
        );
    }
    return static_cast<jint>(audioEngine->getPlaybackCapabilities());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getTimelineMode(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return static_cast<jint>(AudioDecoder::TimelineMode::Unknown);
    }
    return static_cast<jint>(audioEngine->getTimelineMode());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getCurrentDecoderName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getCurrentDecoderName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getDecoderRenderSampleRateHz(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getDecoderRenderSampleRateHz());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_MainActivity_getOutputStreamSampleRateHz(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getOutputStreamSampleRateHz());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCurrentFormatLabel(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getCurrentFormatLabel());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptModuleTypeLong(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getOpenMptModuleTypeLong();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptTracker(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getOpenMptTracker();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSongMessage(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getOpenMptSongMessage();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptOrderCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getOpenMptOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptPatternCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getOpenMptPatternCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptInstrumentCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getOpenMptInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSampleCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getOpenMptSampleCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptInstrumentNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getOpenMptInstrumentNames();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptSampleNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    std::string value = audioEngine->getOpenMptSampleNames();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInstrumentNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getXmpInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSampleNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getXmpSampleNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getXmpFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSongMessage(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getXmpSongMessage());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpModuleMd5(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getXmpModuleMd5());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpMixerName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getXmpMixerName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUfmodInfo(JNIEnv* env, jobject, jstring name) {
    if (audioEngine == nullptr || name == nullptr) return 0;
    const char* nameChars = env->GetStringUTFChars(name, nullptr);
    if (nameChars == nullptr) return 0;
    const int value = audioEngine->getUfmodInfo(nameChars);
    env->ReleaseStringUTFChars(name, nameChars);
    return value;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpChannelCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpOrderCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpPatternCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpPatternCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpTrackCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInstrumentCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpSampleCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpSampleCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInitialSpeed(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpInitialSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpInitialBpm(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpInitialBpm());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpRestartPosition(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpRestartPosition());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentOrder(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpCurrentOrder());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentPattern(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpCurrentPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentRow(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentTick(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpCurrentTick());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentSpeed(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpCurrentSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpCurrentBpm(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpCurrentBpm());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getXmpLoopCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getXmpLoopCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getAyflyFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyChipName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getAyflyChipName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyPlayerName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getAyflyPlayerName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyMixerName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    return toJString(env, audioEngine->getAyflyMixerName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyChannelCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getAyflyChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyLoopPointMs(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getAyflyLoopPointMs());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflySubsongCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getAyflySubsongCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyCurrentSubsong(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getAyflyCurrentSubsong());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAyflyInterruptHz(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getAyflyInterruptHz());
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOpenMptChannelVuLevels(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, audioEngine->getOpenMptChannelVuLevels());
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeSamples(JNIEnv* env, jobject, jint samplesPerChannel) {
    if (audioEngine == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, audioEngine->getChannelScopeSamples(static_cast<int>(samplesPerChannel)));
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeCadence(JNIEnv* env, jobject) {
    std::vector<int32_t> rates = {0, 0, 0, 0, 0};
    if (audioEngine != nullptr) {
        int nativeRates[6] = {0, 0, 0, 0, 0, 0};
        audioEngine->getChannelScopeCadence(nativeRates);
        for (int i = 0; i < 5; ++i) rates[i] = nativeRates[i];
    }
    return toJIntArray(env, rates);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOutputShadowMuted(JNIEnv*, jobject, jboolean muted) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->setOutputShadowMuted(muted == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_pushExternalVisualizationSamples(
        JNIEnv* env, jobject, jfloatArray samples, jint count, jfloat vuLevel) {
    if (audioEngine == nullptr || samples == nullptr) {
        return;
    }
    jfloat* data = env->GetFloatArrayElements(samples, nullptr);
    if (data == nullptr) {
        return;
    }
    audioEngine->pushExternalVisualizationSamples(data, static_cast<int>(count), -1.0f);
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeTextState(JNIEnv* env, jobject, jint maxChannels) {
    if (audioEngine == nullptr) {
        return env->NewIntArray(0);
    }
    return toJIntArray(env, audioEngine->getChannelScopeTextState(static_cast<int>(maxChannels)));
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getChannelScopeDataSerial(JNIEnv*, jobject) {
    return audioEngine == nullptr ? 0L : static_cast<jlong>(audioEngine->getDecoderSerial());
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
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVgmGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmSystemName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVgmSystemName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmReleaseDate(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVgmReleaseDate();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmEncodedBy(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVgmEncodedBy();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmNotes(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVgmNotes();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmFileVersion(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVgmFileVersion();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmDeviceCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getVgmDeviceCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAudioSessionId(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getAudioSessionId());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmUsedChipList(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVgmUsedChipList();
    return toJString(env, value);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVgmHasLoopPoint(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getVgmHasLoopPoint() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegCodecName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFfmpegCodecName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegContainerName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFfmpegContainerName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegSampleFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFfmpegSampleFormatName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegChannelLayoutName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFfmpegChannelLayoutName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFfmpegEncoderName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFfmpegEncoderName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeSystemName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getGmeSystemName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeGameName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getGmeGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeCopyright(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getGmeCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeComment(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getGmeComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeDumper(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getGmeDumper();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeTrackCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getGmeTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeVoiceCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getGmeVoiceCount());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeHasLoopPoint(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getGmeHasLoopPoint() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeLoopStartMs(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getGmeLoopStartMs());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getGmeLoopLengthMs(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getGmeLoopLengthMs());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2GameName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLazyUsf2GameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2Copyright(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLazyUsf2Copyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2Year(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLazyUsf2Year();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2UsfBy(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLazyUsf2UsfBy();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2LengthTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLazyUsf2LengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2FadeTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLazyUsf2FadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2EnableCompare(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getLazyUsf2EnableCompare() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLazyUsf2EnableFifoFull(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getLazyUsf2EnableFifoFull() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfGameName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVio2sfGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfCopyright(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVio2sfCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfYear(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVio2sfYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfComment(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVio2sfComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfLengthTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVio2sfLengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVio2sfFadeTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getVio2sfFadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseGameName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLibupseGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseCopyright(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLibupseCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseYear(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLibupseYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseComment(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLibupseComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseLengthTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLibupseLengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getLibupseFadeTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getLibupseFadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfGameName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getViogsfGameName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfCopyright(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getViogsfCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfYear(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getViogsfYear();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfComment(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getViogsfComment();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfLengthTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getViogsfLengthTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getViogsfFadeTag(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getViogsfFadeTag();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppCopyright(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getNezplugppCopyright();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppDetail(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getNezplugppDetail();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppFormat(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getNezplugppFormat();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppSongVoices(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getNezplugppSongVoices();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getNezplugppSubtuneInfo(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getNezplugppSubtuneInfo();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthFormat(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFluidsynthFormat();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthSoundfont(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFluidsynthSoundfont();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthDivision(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFluidsynthDivision();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthChannelsUsed(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFluidsynthChannelsUsed();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthLoopInfo(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getFluidsynthLoopInfo();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFluidsynthTracks(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return 0;
    return audioEngine->getFluidsynthTracks();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidFormatName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidClockName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidClockName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidSpeedName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidSpeedName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCompatibilityName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidCompatibilityName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidBackendName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidBackendName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidChipCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getSidChipCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidModelSummary(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidModelSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCurrentModelSummary(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidCurrentModelSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidBaseAddressSummary(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidBaseAddressSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSidCommentSummary(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSidCommentSummary();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68FormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68FormatName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68HardwareName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68HardwareName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68PlatformName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68PlatformName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68ReplayName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68ReplayName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68ReplayRateHz(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getSc68ReplayRateHz());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68TrackCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getSc68TrackCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68AlbumName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68AlbumName();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Year(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68Year();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Ripper(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68Ripper();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Converter(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68Converter();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68Timer(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getSc68Timer();
    return toJString(env, value);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68CanAsid(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getSc68CanAsid() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesYm(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getSc68UsesYm() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesSte(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getSc68UsesSte() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSc68UsesAmiga(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getSc68UsesAmiga() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugDescription(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getAdplugDescription();
    return toJString(env, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugPatternCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getAdplugPatternCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentPattern(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getAdplugCurrentPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugOrderCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getAdplugOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentOrder(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getAdplugCurrentOrder());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentRow(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getAdplugCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugCurrentSpeed(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getAdplugCurrentSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugInstrumentCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getAdplugInstrumentCount());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAdplugInstrumentNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    std::string value = audioEngine->getAdplugInstrumentNames();
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getHivelyFormatName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyFormatVersion(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelyFormatVersion());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyPositionCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelyPositionCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyRestartPosition(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getHivelyRestartPosition());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyTrackLengthRows(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelyTrackLengthRows());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyTrackCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelyTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyInstrumentCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelyInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelySpeedMultiplier(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelySpeedMultiplier());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentPosition(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getHivelyCurrentPosition());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentRow(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getHivelyCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyCurrentTempo(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelyCurrentTempo());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyMixGainPercent(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getHivelyMixGainPercent());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getHivelyInstrumentNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getHivelyInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getKlystrackFormatName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackTrackCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getKlystrackTrackCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackInstrumentCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getKlystrackInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackSongLengthRows(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getKlystrackSongLengthRows());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackCurrentRow(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getKlystrackCurrentRow());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getKlystrackInstrumentNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getKlystrackInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerInstrumentNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getDnfamitrackerInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSampleNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getDnfamitrackerSampleNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getDnfamitrackerFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSystemName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getDnfamitrackerSystemName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerExpansionChips(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getDnfamitrackerExpansionChips());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentSongTitle(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getDnfamitrackerCurrentSongTitle());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongChannelCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerSongChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerSongCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerFrameCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerFrameCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerRowsPerPattern(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerRowsPerPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongSpeed(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerSongSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerSongTempo(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerSongTempo());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentFrame(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerCurrentFrame());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDnfamitrackerCurrentRow(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getDnfamitrackerCurrentRow());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceInstrumentNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getFurnaceInstrumentNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSampleNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getFurnaceSampleNames());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getFurnaceFormatName());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSongVersion(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceSongVersion());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getFurnaceSystemName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemNames(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getFurnaceSystemNames());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSystemCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceSystemCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSongChannelCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceSongChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceInstrumentCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceInstrumentCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceWavetableCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceWavetableCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceSampleCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceSampleCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceOrderCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceOrderCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceRowsPerPattern(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceRowsPerPattern());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentOrder(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getFurnaceCurrentOrder());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentRow(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getFurnaceCurrentRow());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentTick(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return -1;
    return static_cast<jint>(audioEngine->getFurnaceCurrentTick());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentSpeed(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceCurrentSpeed());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceGrooveLength(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getFurnaceGrooveLength());
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getFurnaceCurrentHz(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0.0f;
    return static_cast<jfloat>(audioEngine->getFurnaceCurrentHz());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadeFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadeModuleName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadePlayerName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadePlayerName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleFileName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadeModuleFileName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadePlayerFileName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadePlayerFileName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleMd5(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadeModuleMd5());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionExtension(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadeDetectionExtension());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectedFormatName(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadeDetectedFormatName());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectedFormatVersion(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) return toJString(env, "");
    return toJString(env, audioEngine->getUadeDetectedFormatVersion());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionByContent(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getUadeDetectionByContent() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeDetectionIsCustom(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->getUadeDetectionIsCustom() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongMin(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getUadeSubsongMin());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongMax(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getUadeSubsongMax());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongDefault(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getUadeSubsongDefault());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeCurrentSubsong(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jint>(audioEngine->getUadeCurrentSubsong());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeModuleBytes(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jlong>(audioEngine->getUadeModuleBytes());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSongBytes(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jlong>(audioEngine->getUadeSongBytes());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getUadeSubsongBytes(JNIEnv*, jobject) {
    if (audioEngine == nullptr) return 0;
    return static_cast<jlong>(audioEngine->getUadeSubsongBytes());
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_teardownOutputStream(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->teardownOutputStreamForSwitch();
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_startEngineNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_startEngine(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_startEngineWithPauseResumeFadeNative(JNIEnv*, jobject) {
    ensureEngine();
    audioEngine->startWithPauseResumeFade(100, 16.0f);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineNative(JNIEnv* env, jobject thiz) {
    Java_com_flopster101_siliconplayer_MainActivity_stopEngine(env, thiz);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_stopEngineWithPauseResumeFadeNative(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->stopWithPauseResumeFade(100, 16.0f);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_reconfigureStream(JNIEnv*, jobject, jboolean resumePlayback) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->reconfigureStream(resumePlayback);
}

extern "C" void silicon_vis_projectm_clear_last_preset();

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_releaseCurrentDecoderNative(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->releaseCurrentDecoder();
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
    ensureEngine();
    const char* nativePath = env->GetStringUTFChars(path, 0);
    const char* nativeDecoder = env->GetStringUTFChars(decoderName, 0);
    try {
        audioEngine->setUrl(nativePath, nativeDecoder);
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
    ensureEngine();
    audioEngine->setFastTrackSwitchStartupHint(enabled == JNI_TRUE);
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
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getSubtuneCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getCurrentSubtuneIndex(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return static_cast<jint>(audioEngine->getCurrentSubtuneIndex());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_selectSubtune(JNIEnv*, jobject, jint index) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->selectSubtune(static_cast<int>(index)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneTitle(JNIEnv* env, jobject, jint index) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    const std::string value = audioEngine->getSubtuneTitle(static_cast<int>(index));
    return toJString(env, value);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneArtist(JNIEnv* env, jobject, jint index) {
    if (audioEngine == nullptr) {
        return toJString(env, "");
    }
    const std::string value = audioEngine->getSubtuneArtist(static_cast<int>(index));
    return toJString(env, value);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSubtuneDurationSeconds(JNIEnv*, jobject, jint index) {
    if (audioEngine == nullptr) {
        return 0.0;
    }
    return static_cast<jdouble>(audioEngine->getSubtuneDurationSeconds(static_cast<int>(index)));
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
    if (audioEngine == nullptr) return 0;
    return static_cast<jlong>(audioEngine->getTrackBitrate());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isTrackVBR(JNIEnv* env, jobject thiz) {
    if (audioEngine == nullptr) return JNI_FALSE;
    return audioEngine->isTrackVBR() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getAudioBackendLabel(JNIEnv* env, jobject thiz) {
    if (audioEngine == nullptr) {
        return toJString(env, "(inactive)");
    }
    return toJString(env, audioEngine->getAudioBackendLabel());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getStreamBurstFrames(JNIEnv* env, jobject thiz) {
    if (audioEngine == nullptr) {
        return 0;
    }
    return audioEngine->getStreamBurstFrames();
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setBitPerfectMode(JNIEnv* env, jobject thiz, jboolean enabled) {
    if (audioEngine != nullptr) {
        audioEngine->setBitPerfectMode(enabled == JNI_TRUE);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setUacSettlePilotTone(JNIEnv* env, jobject thiz, jboolean enabled) {
    if (audioEngine != nullptr) {
        audioEngine->setUacSettlePilotTone(enabled == JNI_TRUE);
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_isBitPerfectActive(JNIEnv* env, jobject thiz) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->isBitPerfectModeEnabled() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationWaveformScope(
        JNIEnv* env, jobject, jint channelIndex, jint windowMs, jint triggerMode) {
    if (audioEngine == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(
            env,
            audioEngine->getVisualizationWaveformScope(
                    static_cast<int>(channelIndex),
                    static_cast<int>(windowMs),
                    static_cast<int>(triggerMode)
            )
    );
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationBars(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, audioEngine->getVisualizationBars());
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationVuLevels(JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return env->NewFloatArray(0);
    }
    return toJFloatArray(env, audioEngine->getVisualizationVuLevels());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getVisualizationChannelCount(JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 2;
    }
    return static_cast<jint>(audioEngine->getVisualizationChannelCount());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_renderOfflineAudioFrames(
        JNIEnv* env, jobject, jfloatArray output, jint numFrames, jint sampleRateHz) {
    if (!audioEngine || !output || numFrames <= 0 ||
        env->GetArrayLength(output) < numFrames * 2) return -1;
    jfloat* samples = env->GetFloatArrayElements(output, nullptr);
    if (!samples) return -1;
    const int rendered = audioEngine->renderOfflineAudioFrames(samples, numFrames, sampleRateHz);
    env->ReleaseFloatArrayElements(output, samples, 0);
    return rendered;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOfflineLoopPointRepeatPasses(
        JNIEnv*, jobject, jint passes) {
    if (audioEngine) audioEngine->setOfflineLoopPointRepeatPasses(passes);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getOfflineLoopPointWrapCount(JNIEnv*, jobject) {
    return audioEngine ? audioEngine->getOfflineLoopPointWrapCount() : 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOfflineRenderMode(
        JNIEnv*, jobject, jboolean enabled) {
    offlineRenderModeRequested = enabled == JNI_TRUE;
    if (audioEngine) audioEngine->setOfflineRenderMode(offlineRenderModeRequested);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_attachAudioEngineToVisualizer(
        JNIEnv*, jobject, jlong visHandle) {
    if (!visHandle) return;
    std::lock_guard<std::mutex> lock(engineMutex);
    if (!audioEngine) return;
    silicon_vis_set_audio_provider(reinterpret_cast<SiliconVisHandle>(visHandle), audioEngine);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setChannelScopeVisualizerActive(
        JNIEnv*, jobject, jboolean active) {
    std::lock_guard<std::mutex> lock(engineMutex);
    if (!audioEngine) return;
    audioEngine->setChannelScopeVisualizerActive(active == JNI_TRUE);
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
    ensureEngine();
    audioEngine->setBackgroundPlaybackMode(enabled == JNI_TRUE);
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
    ensureEngine();
    audioEngine->setMasterGain(static_cast<float>(gainDb));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setPluginGain(
        JNIEnv* env, jobject thiz, jfloat gainDb) {
    ensureEngine();
    audioEngine->setPluginGain(static_cast<float>(gainDb));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setSongGain(
        JNIEnv* env, jobject thiz, jfloat gainDb) {
    ensureEngine();
    audioEngine->setSongGain(static_cast<float>(gainDb));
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
    ensureEngine();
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
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getEffectChain(
        JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, siliconplayer::effects::serializeEffectChainJson({}));
    }
    return toJString(env, audioEngine->getEffectChainJson());
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setSpatializerConfig(
        JNIEnv* env, jobject, jstring configJson) {
    ensureEngine();
    std::string jsonStr;
    if (configJson != nullptr) {
        const char* utf = env->GetStringUTFChars(configJson, nullptr);
        if (utf != nullptr) {
            jsonStr = utf;
            env->ReleaseStringUTFChars(configJson, utf);
        }
    }
    audioEngine->setSpatializerConfig(siliconplayer::spatial::parseSpatializerConfigJson(jsonStr));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSpatializerConfig(
        JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return toJString(env, siliconplayer::spatial::serializeSpatializerConfigJson({}));
    }
    return toJString(
            env,
            siliconplayer::spatial::serializeSpatializerConfigJson(audioEngine->getSpatializerConfig())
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
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.forceMono = (enabled == JNI_TRUE);
    auto spec = audioEngine->getEffectChainSpec();
    spec.masterOptions.mono = gLegacyDspShim.forceMono;
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setOutputLimiterEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    ensureEngine();
    audioEngine->setOutputLimiterEnabled(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setLookaheadClipperMode(
        JNIEnv*, jobject, jint mode) {
    ensureEngine();
    audioEngine->setLookaheadClipperMode(static_cast<int>(mode));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMultiChannelOutputMode(
        JNIEnv*, jobject, jint mode) {
    ensureEngine();
    audioEngine->setMultiChannelOutputMode(static_cast<int>(mode));
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = audioEngine->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.bass",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassDepth(
        JNIEnv*, jobject, jint depth) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bassDepth = std::clamp(static_cast<int>(depth), 0, 4);
    auto spec = audioEngine->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bass",
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBassRange(
        JNIEnv*, jobject, jint range) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bassRange = std::clamp(static_cast<int>(range), 0, 4);
    auto spec = audioEngine->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bass",
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = audioEngine->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.surround",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundDepth(
        JNIEnv*, jobject, jint depth) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.surroundDepth = std::clamp(static_cast<int>(depth), 1, 16);
    auto spec = audioEngine->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.surround",
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspSurroundDelayMs(
        JNIEnv*, jobject, jint delayMs) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    const int clamped = std::clamp(static_cast<int>(delayMs), 5, 45);
    gLegacyDspShim.surroundDelayMs = 5 + (((clamped - 5) + 2) / 5) * 5;
    auto spec = audioEngine->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.surround",
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = audioEngine->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.reverb",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbDepth(
        JNIEnv*, jobject, jint depth) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.reverbDepth = std::clamp(static_cast<int>(depth), 1, 16);
    auto spec = audioEngine->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.reverb",
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspReverbPreset(
        JNIEnv*, jobject, jint preset) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.reverbPreset = std::clamp(static_cast<int>(preset), 0, 28);
    auto spec = audioEngine->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.reverb",
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBitCrushEnabled(
        JNIEnv*, jobject, jboolean enabled) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = audioEngine->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.bitcrush",
            enabled == JNI_TRUE,
            { static_cast<float>(gLegacyDspShim.bitCrushBits) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDspBitCrushBits(
        JNIEnv*, jobject, jint bits) {
    ensureEngine();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bitCrushBits = std::clamp(static_cast<int>(bits), 1, 24);
    auto spec = audioEngine->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bitcrush",
            { static_cast<float>(gLegacyDspShim.bitCrushBits) });
    audioEngine->setEffectChainSpec(spec);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterGain(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0.0f;
    }
    return static_cast<jfloat>(audioEngine->getMasterGain());
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getPluginGain(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0.0f;
    }
    return static_cast<jfloat>(audioEngine->getPluginGain());
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getSongGain(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return 0.0f;
    }
    return static_cast<jfloat>(audioEngine->getSongGain());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getForceMono(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
        return gLegacyDspShim.forceMono ? JNI_TRUE : JNI_FALSE;
    }
    return audioEngine->getEffectChainSpec().masterOptions.mono ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassEnabled(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    const auto spec = audioEngine->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.bass") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBassDepth(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (audioEngine != nullptr) {
        const auto spec = audioEngine->getEffectChainSpec();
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
    if (audioEngine != nullptr) {
        const auto spec = audioEngine->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bass"); node && node->params.size() >= 2) {
            return static_cast<jint>(std::lrint(node->params[1]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.bassRange);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundEnabled(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    const auto spec = audioEngine->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.surround") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspSurroundDepth(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (audioEngine != nullptr) {
        const auto spec = audioEngine->getEffectChainSpec();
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
    if (audioEngine != nullptr) {
        const auto spec = audioEngine->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.surround"); node && node->params.size() >= 2) {
            return static_cast<jint>(std::lrint(node->params[1]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.surroundDelayMs);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbEnabled(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    const auto spec = audioEngine->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.reverb") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspReverbDepth(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (audioEngine != nullptr) {
        const auto spec = audioEngine->getEffectChainSpec();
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
    if (audioEngine != nullptr) {
        const auto spec = audioEngine->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.reverb"); node && node->params.size() >= 2) {
            return static_cast<jint>(std::lrint(node->params[1]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.reverbPreset);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBitCrushEnabled(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) return JNI_FALSE;
    const auto spec = audioEngine->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.bitcrush") != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDspBitCrushBits(
        JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (audioEngine != nullptr) {
        const auto spec = audioEngine->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bitcrush"); node && !node->params.empty()) {
            return static_cast<jint>(std::lrint(node->params[0]));
        }
    }
    return static_cast<jint>(gLegacyDspShim.bitCrushBits);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterChannelMute(
        JNIEnv*, jobject, jint channelIndex, jboolean enabled) {
    ensureEngine();
    audioEngine->setMasterChannelMute(static_cast<int>(channelIndex), enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setMasterChannelSolo(
        JNIEnv*, jobject, jint channelIndex, jboolean enabled) {
    ensureEngine();
    audioEngine->setMasterChannelSolo(static_cast<int>(channelIndex), enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterChannelMute(
        JNIEnv*, jobject, jint channelIndex) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->getMasterChannelMute(static_cast<int>(channelIndex)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getMasterChannelSolo(
        JNIEnv*, jobject, jint channelIndex) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->getMasterChannelSolo(static_cast<int>(channelIndex)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelNames(
        JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return env->NewObjectArray(0, env->FindClass("java/lang/String"), nullptr);
    }
    return toJStringArray(env, audioEngine->getDecoderToggleChannelNames());
}

extern "C" JNIEXPORT jbooleanArray JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelAvailability(
        JNIEnv* env, jobject) {
    if (audioEngine == nullptr) {
        return env->NewBooleanArray(0);
    }
    return toJBooleanArray(env, audioEngine->getDecoderToggleChannelAvailability());
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_setDecoderToggleChannelMuted(
        JNIEnv*, jobject, jint channelIndex, jboolean enabled) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->setDecoderToggleChannelMuted(static_cast<int>(channelIndex), enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_getDecoderToggleChannelMuted(
        JNIEnv*, jobject, jint channelIndex) {
    if (audioEngine == nullptr) {
        return JNI_FALSE;
    }
    return audioEngine->getDecoderToggleChannelMuted(static_cast<int>(channelIndex))
           ? JNI_TRUE
           : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_NativeBridge_clearDecoderToggleChannelMutes(
        JNIEnv*, jobject) {
    if (audioEngine == nullptr) {
        return;
    }
    audioEngine->clearDecoderToggleChannelMutes();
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
    if (caps != 0 && audioEngine) {
        const int current = audioEngine->getCurrentChannelScopeTextCapabilities(name);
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

    auto decoder = DecoderRegistry::getInstance().createDecoder(path);
    if (!decoder || !decoder->open(path)) {
        env->ReleaseStringUTFChars(pathStr, path);
        return nullptr;
    }

    std::string title;
    std::string artist;
    std::string album = decoder->getAlbum();
    double duration = 0.0;

    int numSubtunes = decoder->getSubtuneCount();
    if (subtuneIndex >= 0 && subtuneIndex < numSubtunes) {
        decoder->selectSubtune(subtuneIndex);
        title = decoder->getSubtuneTitle(subtuneIndex);
        artist = decoder->getSubtuneArtist(subtuneIndex);
        duration = decoder->getSubtuneDurationSeconds(subtuneIndex);
    }
    if (title.empty()) {
        title = decoder->getTitle();
    }
    if (artist.empty()) {
        artist = decoder->getArtist();
    }
    if (duration <= 0.0) {
        duration = decoder->getDuration();
    }
    const bool hasReliableDuration = (decoder->getPlaybackCapabilities() & AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION) != 0;
    if (!hasReliableDuration) {
        duration = 0.0;
    }
    decoder->close();
    env->ReleaseStringUTFChars(pathStr, path);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(4, stringClass, nullptr);
    if (!title.empty()) {
        jstring jTitle = env->NewStringUTF(title.c_str());
        env->SetObjectArrayElement(result, 0, jTitle);
        env->DeleteLocalRef(jTitle);
    }
    if (!artist.empty()) {
        jstring jArtist = env->NewStringUTF(artist.c_str());
        env->SetObjectArrayElement(result, 1, jArtist);
        env->DeleteLocalRef(jArtist);
    }
    if (!album.empty()) {
        jstring jAlbum = env->NewStringUTF(album.c_str());
        env->SetObjectArrayElement(result, 2, jAlbum);
        env->DeleteLocalRef(jAlbum);
    }
    if (std::isfinite(duration) && duration > 0.0) {
        std::string durStr = std::to_string(duration);
        jstring jDur = env->NewStringUTF(durStr.c_str());
        env->SetObjectArrayElement(result, 3, jDur);
        env->DeleteLocalRef(jDur);
    }
    return result;
}

// Embedded cover art comes from the container header, so probing a remote file
// reads only that much and never the body.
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
    auto decoder = DecoderRegistry::getInstance().createDecoderByName("FFmpeg");
    if (decoder && decoder->open(path)) {
        artwork = decoder->getArtworkBytes();
        decoder->close();
    }
    env->ReleaseStringUTFChars(pathStr, path);

    constexpr size_t kMaxArtworkBytes = 8 * 1024 * 1024;
    if (artwork.empty() || artwork.size() > kMaxArtworkBytes) {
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
