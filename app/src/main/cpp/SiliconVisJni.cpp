#include <jni.h>
#include "silicon/vis/vis_api.h"
#include "ProjectMVisualizer.h"
#if defined(__ANDROID__)
#include <android/native_window_jni.h>
#endif
#include <mutex>
#include <vector>
#include <cstring>

extern "C" {

// The plugin is owned by the pipeline of the handle it was registered with.
// A newer registration on a different handle implies the old pipeline died.
static std::mutex s_projectMMutex;
static ProjectMVisualizer* s_projectMPlugin = nullptr;
static jlong s_projectMRegisteredHandle = 0;
// Last active preset across surface teardowns; cleared on decoder release.
static std::string s_projectMLastPreset;

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeAttachProjectM(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobjectArray setIds,
    jobjectArray setDirs,
    jstring startPresetKey
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!handle) return;
    jsize setCount = setIds ? env->GetArrayLength(setIds) : 0;
    if (setDirs && env->GetArrayLength(setDirs) != setCount) return;

    std::vector<std::pair<std::string, std::string>> sets;
    sets.reserve(static_cast<size_t>(setCount));
    for (jsize i = 0; i < setCount; ++i) {
        auto idObj = static_cast<jstring>(env->GetObjectArrayElement(setIds, i));
        auto dirObj = static_cast<jstring>(env->GetObjectArrayElement(setDirs, i));
        if (!idObj || !dirObj) {
            if (idObj) env->DeleteLocalRef(idObj);
            if (dirObj) env->DeleteLocalRef(dirObj);
            continue;
        }
        const char* idC = env->GetStringUTFChars(idObj, nullptr);
        const char* dirC = env->GetStringUTFChars(dirObj, nullptr);
        if (idC && dirC) {
            sets.emplace_back(idC, dirC);
        }
        if (idC) env->ReleaseStringUTFChars(idObj, idC);
        if (dirC) env->ReleaseStringUTFChars(dirObj, dirC);
        env->DeleteLocalRef(idObj);
        env->DeleteLocalRef(dirObj);
    }

    std::string startKey;
    if (startPresetKey) {
        const char* keyC = env->GetStringUTFChars(startPresetKey, nullptr);
        if (keyC) {
            startKey = keyC;
            env->ReleaseStringUTFChars(startPresetKey, keyC);
        }
    }
    // A preset selected in a previous session wins over the persisted one.
    const std::string& effectiveStart = !s_projectMLastPreset.empty() ? s_projectMLastPreset : startKey;

    if (s_projectMPlugin && s_projectMRegisteredHandle == handle) {
        s_projectMPlugin->setPresetSets(sets);
        s_projectMPlugin->setStartPreset(effectiveStart);
    } else {
        auto* visHandle = reinterpret_cast<SiliconVisHandle>(handle);
        auto* plugin = new ProjectMVisualizer(silicon::vis::silicon_vis_get_audio_provider(visHandle));
        plugin->setPresetSets(sets);
        plugin->setStartPreset(effectiveStart);
        silicon_vis_register_plugin_renderer(visHandle, plugin);
        s_projectMPlugin = plugin;
        s_projectMRegisteredHandle = handle;
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeAttachProjectMWithKeys(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobjectArray setIds,
    jobjectArray setDirs,
    jobjectArray presetKeys,
    jstring startPresetKey
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!handle) return;
    jsize setCount = setIds ? env->GetArrayLength(setIds) : 0;
    if (setDirs && env->GetArrayLength(setDirs) != setCount) return;
    std::vector<std::pair<std::string, std::string>> sets;
    sets.reserve(static_cast<size_t>(setCount));
    for (jsize i = 0; i < setCount; ++i) {
        auto idObj = static_cast<jstring>(env->GetObjectArrayElement(setIds, i));
        auto dirObj = static_cast<jstring>(env->GetObjectArrayElement(setDirs, i));
        if (!idObj || !dirObj) {
            if (idObj) env->DeleteLocalRef(idObj);
            if (dirObj) env->DeleteLocalRef(dirObj);
            continue;
        }
        const char* idC = env->GetStringUTFChars(idObj, nullptr);
        const char* dirC = env->GetStringUTFChars(dirObj, nullptr);
        if (idC && dirC) sets.emplace_back(idC, dirC);
        if (idC) env->ReleaseStringUTFChars(idObj, idC);
        if (dirC) env->ReleaseStringUTFChars(dirObj, dirC);
        env->DeleteLocalRef(idObj);
        env->DeleteLocalRef(dirObj);
    }
    std::vector<std::string> keys;
    if (presetKeys) {
        jsize kc = env->GetArrayLength(presetKeys);
        keys.reserve(static_cast<size_t>(kc));
        for (jsize i = 0; i < kc; ++i) {
            auto kObj = static_cast<jstring>(env->GetObjectArrayElement(presetKeys, i));
            if (!kObj) continue;
            const char* kcStr = env->GetStringUTFChars(kObj, nullptr);
            if (kcStr) keys.emplace_back(kcStr);
            if (kcStr) env->ReleaseStringUTFChars(kObj, kcStr);
            env->DeleteLocalRef(kObj);
        }
    }
    std::string startKey;
    if (startPresetKey) {
        const char* keyC = env->GetStringUTFChars(startPresetKey, nullptr);
        if (keyC) { startKey = keyC; env->ReleaseStringUTFChars(startPresetKey, keyC); }
    }
    const std::string& effectiveStart = !s_projectMLastPreset.empty() ? s_projectMLastPreset : startKey;
    if (s_projectMPlugin && s_projectMRegisteredHandle == handle) {
        if (!keys.empty()) s_projectMPlugin->setPresetKeys(sets, keys);
        else s_projectMPlugin->setPresetSets(sets);
        s_projectMPlugin->setStartPreset(effectiveStart);
    } else {
        auto* visHandle = reinterpret_cast<SiliconVisHandle>(handle);
        auto* plugin = new ProjectMVisualizer(silicon::vis::silicon_vis_get_audio_provider(visHandle));
        if (!keys.empty()) plugin->setPresetKeys(sets, keys);
        else plugin->setPresetSets(sets);
        plugin->setStartPreset(effectiveStart);
        silicon_vis_register_plugin_renderer(visHandle, plugin);
        s_projectMPlugin = plugin;
        s_projectMRegisteredHandle = handle;
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeDetachProjectM(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!handle || s_projectMRegisteredHandle != handle) return;
    if (s_projectMPlugin) {
        s_projectMLastPreset = s_projectMPlugin->currentPresetKey();
    }
    s_projectMPlugin = nullptr;
    s_projectMRegisteredHandle = 0;
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeClearProjectMLastPreset(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    s_projectMLastPreset.clear();
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMNextPreset(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean smoothTransition
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->nextPreset(smoothTransition == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMPreviousPreset(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean smoothTransition
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->previousPreset(smoothTransition == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetPresetLocked(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean locked
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setPresetLocked(locked == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMIsPresetLocked(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return JNI_FALSE;
    return s_projectMPlugin->isPresetLocked() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetPresetDuration(
    JNIEnv* env,
    jobject /* thiz */,
    jdouble seconds
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setPresetDuration(seconds);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetHardCutEnabled(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean enabled
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setHardCutEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetHardCutSensitivity(
    JNIEnv* env,
    jobject /* thiz */,
    jfloat sensitivity
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setHardCutSensitivity(sensitivity);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetRotationRandom(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean random
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setRotationRandom(random == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetMeshSize(
    JNIEnv* env,
    jobject /* thiz */,
    jint size
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setMeshSize(size);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetAspectCorrection(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean enabled
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setAspectCorrection(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetFps(
    JNIEnv* env,
    jobject /* thiz */,
    jint fps
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setFps(fps);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMSetMaxResolution(
    JNIEnv* env,
    jobject /* thiz */,
    jint maxLongEdgePx
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return;
    s_projectMPlugin->setMaxResolutionPx(maxLongEdgePx);
}

JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMGetPresetName(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return nullptr;
    return env->NewStringUTF(s_projectMPlugin->currentPresetName().c_str());
}

JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMGetPresetKeys(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return nullptr;
    const auto keys = s_projectMPlugin->presetKeys();
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(keys.size()), stringClass, nullptr);
    for (jsize i = 0; i < static_cast<jsize>(keys.size()); ++i) {
        jstring value = env->NewStringUTF(keys[static_cast<size_t>(i)].c_str());
        env->SetObjectArrayElement(result, i, value);
        env->DeleteLocalRef(value);
    }
    env->DeleteLocalRef(stringClass);
    return result;
}

JNIEXPORT jobjectArray JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMGetPresetSetIds(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return nullptr;
    const auto setIds = s_projectMPlugin->presetSetIds();
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(setIds.size()), stringClass, nullptr);
    for (jsize i = 0; i < static_cast<jsize>(setIds.size()); ++i) {
        jstring value = env->NewStringUTF(setIds[static_cast<size_t>(i)].c_str());
        env->SetObjectArrayElement(result, i, value);
        env->DeleteLocalRef(value);
    }
    env->DeleteLocalRef(stringClass);
    return result;
}

JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMGetCurrentPresetKey(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle) return nullptr;
    std::string current = s_projectMPlugin->currentPresetKey();
    if (current.empty()) return nullptr;
    return env->NewStringUTF(current.c_str());
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeProjectMLoadPreset(
    JNIEnv* env,
    jobject /* thiz */,
    jstring presetKey,
    jboolean smoothTransition
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!s_projectMPlugin || !s_projectMRegisteredHandle || !presetKey) return;
    const char* keyC = env->GetStringUTFChars(presetKey, nullptr);
    if (!keyC) return;
    s_projectMPlugin->loadPresetKey(keyC, smoothTransition == JNI_TRUE);
    env->ReleaseStringUTFChars(presetKey, keyC);
}

JNIEXPORT jlong JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeCreate(
    JNIEnv* env,
    jobject /* thiz */
) {
    SiliconVisHandle handle = silicon_vis_create();
    return reinterpret_cast<jlong>(handle);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeDestroy(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return;
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (s_projectMRegisteredHandle == handle) {
        s_projectMPlugin = nullptr;
        s_projectMRegisteredHandle = 0;
    }
    silicon_vis_destroy(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeInitGl(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return JNI_FALSE;
    return silicon_vis_init_gl(reinterpret_cast<SiliconVisHandle>(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeResize(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint widthPx,
    jint heightPx,
    jfloat density
) {
    if (!handle) return;
    silicon_vis_resize(reinterpret_cast<SiliconVisHandle>(handle), widthPx, heightPx, density);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeReleaseGl(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    if (!handle) return;
    // Keep the last live preset for the next attach.
    if (s_projectMPlugin && s_projectMRegisteredHandle == handle) {
        const std::string lastKey = s_projectMPlugin->currentPresetKey();
        if (!lastKey.empty()) s_projectMLastPreset = lastKey;
    }
    silicon_vis_release_gl(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetMode(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint mode
) {
    if (!handle) return;
    silicon_vis_set_mode(reinterpret_cast<SiliconVisHandle>(handle), static_cast<SiliconVisMode>(mode));
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetVisualAlpha(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jfloat alpha
) {
    if (!handle) return;
    silicon_vis_set_visual_alpha(reinterpret_cast<SiliconVisHandle>(handle), alpha);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetChannelScopeAntialiasMethod(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint method
) {
    if (!handle) return;
    silicon_vis_set_channel_scope_antialias_method(reinterpret_cast<SiliconVisHandle>(handle), method);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetArtworkPixels(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobject byteBuffer,
    jint width,
    jint height
) {
    if (!handle) return;
    if (!byteBuffer || width <= 0 || height <= 0) {
        silicon_vis_clear_artwork(reinterpret_cast<SiliconVisHandle>(handle));
        return;
    }
    const uint8_t* pixels = static_cast<const uint8_t*>(env->GetDirectBufferAddress(byteBuffer));
    if (pixels) {
        silicon_vis_set_artwork_pixels(reinterpret_cast<SiliconVisHandle>(handle), pixels, width, height);
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeClearArtwork(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return;
    silicon_vis_clear_artwork(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetArtworkTheme(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint primaryArgb,
    jint surfaceArgb,
    jint iconType
) {
    if (!handle) return;
    silicon_vis_set_artwork_theme(
        reinterpret_cast<SiliconVisHandle>(handle),
        static_cast<uint32_t>(primaryArgb),
        static_cast<uint32_t>(surfaceArgb),
        iconType
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetContrastMode(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint contrastMode
) {
    if (!handle) return;
    silicon_vis_set_contrast_mode(
        reinterpret_cast<SiliconVisHandle>(handle),
        static_cast<SiliconVisContrastMode>(contrastMode)
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetRenderTargetFbo(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint fbo
) {
    if (!handle) return;
    silicon_vis_set_render_target_fbo(reinterpret_cast<SiliconVisHandle>(handle), static_cast<uint32_t>(fbo));
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetContrastScrim(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint argb
) {
    if (!handle) return;
    silicon_vis_set_contrast_scrim(
        reinterpret_cast<SiliconVisHandle>(handle),
        static_cast<uint32_t>(argb)
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetShowArtworkBackground(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jboolean show
) {
    if (!handle) return;
    silicon_vis_set_show_artwork_background(
        reinterpret_cast<SiliconVisHandle>(handle),
        show ? true : false
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetBackdropMonochrome(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jboolean enabled
) {
    if (!handle) return;
    silicon_vis_set_backdrop_monochrome(
        reinterpret_cast<SiliconVisHandle>(handle),
        enabled ? true : false
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativePushPcm(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jfloatArray pcmArray,
    jint frames,
    jint channels,
    jint sampleRate
) {
    if (!handle || !pcmArray || frames <= 0) return;
    jfloat* pcm = env->GetFloatArrayElements(pcmArray, nullptr);
    if (pcm) {
        silicon_vis_push_pcm(reinterpret_cast<SiliconVisHandle>(handle), pcm, frames, channels, sampleRate);
        env->ReleaseFloatArrayElements(pcmArray, pcm, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativePushFft(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jfloatArray fftArray,
    jint binCount
) {
    if (!handle || !fftArray || binCount <= 0) return;
    jfloat* fft = env->GetFloatArrayElements(fftArray, nullptr);
    if (fft) {
        silicon_vis_push_fft(reinterpret_cast<SiliconVisHandle>(handle), fft, binCount);
        env->ReleaseFloatArrayElements(fftArray, fft, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetIconPixels(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobject byteBuffer,
    jint width,
    jint height
) {
    if (!handle) return;
    if (!byteBuffer || width <= 0 || height <= 0) {
        silicon_vis_clear_icon(reinterpret_cast<SiliconVisHandle>(handle));
        return;
    }
    const uint8_t* pixels = static_cast<const uint8_t*>(env->GetDirectBufferAddress(byteBuffer));
    if (pixels) {
        silicon_vis_set_icon_pixels(reinterpret_cast<SiliconVisHandle>(handle), pixels, width, height);
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeClearIcon(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return;
    silicon_vis_clear_icon(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetFontAtlas(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobject byteBuffer,
    jint width,
    jint height,
    jfloat baseFontSizePx,
    jfloat lineHeightPx,
    jobject glyphBuffer,
    jint glyphCount
) {
    if (!handle || !byteBuffer || !glyphBuffer || width <= 0 || height <= 0 || glyphCount <= 0) return;
    const uint8_t* pixels = static_cast<const uint8_t*>(env->GetDirectBufferAddress(byteBuffer));
    const void* glyphs = env->GetDirectBufferAddress(glyphBuffer);
    if (pixels && glyphs) {
        silicon_vis_set_font_atlas(
            reinterpret_cast<SiliconVisHandle>(handle),
            pixels,
            width,
            height,
            baseFontSizePx,
            lineHeightPx,
            glyphs,
            glyphCount
        );
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetVuLevels(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jfloat left,
    jfloat right
) {
    if (!handle) return;
    silicon_vis_set_vu_levels(reinterpret_cast<SiliconVisHandle>(handle), left, right);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativePushChannelScopeHistory(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint channel,
    jfloatArray historyArray,
    jint sampleCount
) {
    if (!handle || !historyArray || sampleCount <= 0) return;
    jfloat* hist = env->GetFloatArrayElements(historyArray, nullptr);
    if (hist) {
        silicon_vis_push_channel_scope_history(reinterpret_cast<SiliconVisHandle>(handle), channel, hist, sampleCount);
        env->ReleaseFloatArrayElements(historyArray, hist, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativePushChannelScopeAllHistories(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint channelCount,
    jint samplesPerChannel,
    jfloatArray flatArray
) {
    if (!handle || !flatArray || channelCount <= 0 || samplesPerChannel <= 0) return;
    jfloat* flat = env->GetFloatArrayElements(flatArray, nullptr);
    if (flat) {
        silicon_vis_push_channel_scope_all_histories(
            reinterpret_cast<SiliconVisHandle>(handle),
            channelCount,
            samplesPerChannel,
            flat
        );
        env->ReleaseFloatArrayElements(flatArray, flat, JNI_ABORT);
    }
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetChannelScopeOptions(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint layout,
    jint anchor,
    jint vuAnchor,
    jboolean vuEnabled,
    jint textSizeSp,
    jfloat paddingPx,
    jint gridColorArgb,
    jfloat gridWidthPx,
    jint lineColorArgb,
    jfloat lineWidthPx,
    jint vuColorArgb,
    jint chArgb,
    jint noteArgb,
    jint volArgb,
    jint effArgb,
    jint instArgb,
    jint sepArgb,
    jboolean shadowEnabled,
    jboolean hideWhenOverflow,
    jint windowMs,
    jint gainPercent,
    jboolean dcRemovalEnabled,
    jint triggerMode,
    jint triggerAlgorithm,
    jint waveRenderMode,
    jboolean waveformClipping
) {
    if (!handle) return;
    SiliconVisTextPalette pal;
    pal.channelArgb = static_cast<uint32_t>(chArgb);
    pal.noteArgb = static_cast<uint32_t>(noteArgb);
    pal.volumeArgb = static_cast<uint32_t>(volArgb);
    pal.effectArgb = static_cast<uint32_t>(effArgb);
    pal.instrumentOrSampleArgb = static_cast<uint32_t>(instArgb);
    pal.separatorArgb = static_cast<uint32_t>(sepArgb);

    silicon_vis_set_channel_scope_options(
        reinterpret_cast<SiliconVisHandle>(handle),
        static_cast<SiliconVisChannelLayout>(layout),
        static_cast<SiliconVisTextAnchor>(anchor),
        static_cast<SiliconVisVuAnchor>(vuAnchor),
        vuEnabled,
        textSizeSp,
        paddingPx,
        static_cast<uint32_t>(gridColorArgb),
        gridWidthPx,
        static_cast<uint32_t>(lineColorArgb),
        lineWidthPx,
        static_cast<uint32_t>(vuColorArgb),
        &pal,
        shadowEnabled,
        hideWhenOverflow,
        windowMs,
        gainPercent,
        dcRemovalEnabled,
        triggerMode,
        triggerAlgorithm,
        static_cast<SiliconVisWaveRenderMode>(waveRenderMode),
        waveformClipping
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetOscilloscopeOptions(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jboolean stereo,
    jint windowMs,
    jint triggerMode,
    jint waveColorArgb,
    jfloat lineWidthPx,
    jint gridColorArgb,
    jfloat gridWidthPx,
    jboolean showCenterLine,
    jboolean showGrid
) {
    if (!handle) return;
    silicon_vis_set_oscilloscope_options(
        reinterpret_cast<SiliconVisHandle>(handle),
        stereo,
        windowMs,
        triggerMode,
        static_cast<uint32_t>(waveColorArgb),
        lineWidthPx,
        static_cast<uint32_t>(gridColorArgb),
        gridWidthPx,
        showCenterLine,
        showGrid
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetBarsOptions(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint barCount,
    jfloat smoothing,
    jint startColorArgb,
    jint endColorArgb,
    jfloat cornerRadiusPx,
    jboolean showFrequencyGuide,
    jint guideColorArgb
) {
    if (!handle) return;
    silicon_vis_set_bars_options(
        reinterpret_cast<SiliconVisHandle>(handle),
        barCount,
        smoothing,
        static_cast<uint32_t>(startColorArgb),
        static_cast<uint32_t>(endColorArgb),
        cornerRadiusPx,
        showFrequencyGuide,
        static_cast<uint32_t>(guideColorArgb)
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetVuMetersOptions(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jboolean stereo,
    jint anchor,
    jfloat smoothing,
    jint fillColorArgb,
    jint trackColorArgb,
    jint labelColorArgb
) {
    if (!handle) return;
    silicon_vis_set_vu_meters_options(
        reinterpret_cast<SiliconVisHandle>(handle),
        stereo,
        anchor,
        smoothing,
        static_cast<uint32_t>(fillColorArgb),
        static_cast<uint32_t>(trackColorArgb),
        static_cast<uint32_t>(labelColorArgb)
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetStarfieldOptions(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint starCount,
    jfloat speed,
    jfloat fov,
    jfloat nearPlane,
    jint starColorArgb,
    jfloat baseSizePx,
    jfloat sizeGrowth,
    jfloat farDim,
    jfloat softness,
    jfloat beatGlow,
    jfloat glowSize,
    jfloat trailPersistence,
    jboolean streaks,
    jfloat streakLength,
    jfloat centerX,
    jfloat centerY,
    jboolean autoDrift,
    jboolean beatFollow,
    jfloat reactSpeed,
    jfloat flash,
    jboolean squareStars
) {
    if (!handle) return;
    silicon_vis_set_starfield_options(
        reinterpret_cast<SiliconVisHandle>(handle),
        starCount,
        speed,
        fov,
        nearPlane,
        static_cast<uint32_t>(starColorArgb),
        baseSizePx,
        sizeGrowth,
        farDim,
        softness,
        beatGlow,
        glowSize,
        trailPersistence,
        streaks,
        streakLength,
        centerX,
        centerY,
        autoDrift,
        beatFollow,
        reactSpeed,
        flash,
        squareStars
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeRender(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return;
    silicon_vis_render(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeVulkanIsSupported(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return silicon_vis_vulkan_is_supported() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeVulkanGetTier(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(silicon_vis_vulkan_get_tier());
}

JNIEXPORT jint JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeVulkanGetApiVersion(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(silicon_vis_vulkan_get_api_version());
}

JNIEXPORT jstring JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeVulkanGetDeviceName(
    JNIEnv* env,
    jobject /* thiz */
) {
    const char* name = silicon_vis_vulkan_get_device_name();
    return (name && *name) ? env->NewStringUTF(name) : nullptr;
}

JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeInitVulkan(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jint widthPx,
    jint heightPx,
    jobject surface
) {
    if (!handle) return JNI_FALSE;
    void* nativeWindow = nullptr;
#if defined(__ANDROID__)
    if (surface != nullptr) {
        nativeWindow = ANativeWindow_fromSurface(env, surface);
    }
#endif
    bool res = silicon_vis_init_vulkan(
        reinterpret_cast<SiliconVisHandle>(handle),
        nativeWindow,
        static_cast<uint32_t>(widthPx),
        static_cast<uint32_t>(heightPx)
    );
#if defined(__ANDROID__)
    if (nativeWindow != nullptr) {
        ANativeWindow_release(static_cast<ANativeWindow*>(nativeWindow));
    }
#endif
    return res ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeResizeVulkan(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jint widthPx,
    jint heightPx,
    jfloat density
) {
    if (!handle) return;
    silicon_vis_resize_vulkan(
        reinterpret_cast<SiliconVisHandle>(handle),
        static_cast<uint32_t>(widthPx),
        static_cast<uint32_t>(heightPx),
        density
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeReleaseVulkan(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return;
    silicon_vis_release_vulkan(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeRenderVulkan(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return JNI_TRUE;
    return silicon_vis_render_vulkan(reinterpret_cast<SiliconVisHandle>(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeReadbackVulkan(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobject byteBuffer
) {
    if (!handle || !byteBuffer) return JNI_FALSE;
    void* bufferPtr = env->GetDirectBufferAddress(byteBuffer);
    jlong capacity = env->GetDirectBufferCapacity(byteBuffer);
    if (!bufferPtr || capacity <= 0) return JNI_FALSE;
    return silicon_vis_readback_vulkan(
        reinterpret_cast<SiliconVisHandle>(handle),
        bufferPtr,
        static_cast<size_t>(capacity)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeTakeTransitionSnapshot(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return JNI_FALSE;
    return silicon_vis_take_transition_snapshot(reinterpret_cast<SiliconVisHandle>(handle)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeReleaseTransitionSnapshot(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return;
    silicon_vis_release_transition_snapshot(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetTransition(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jfloat offsetX,
    jfloat alpha
) {
    if (!handle) return;
    silicon_vis_set_transition(reinterpret_cast<SiliconVisHandle>(handle), offsetX, alpha);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeDrawTransition(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (!handle) return;
    silicon_vis_draw_transition(reinterpret_cast<SiliconVisHandle>(handle));
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetChannelScopeChannelNames(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jstring names
) {
    if (!handle) return;
    const char* utf = names ? env->GetStringUTFChars(names, nullptr) : nullptr;
    silicon_vis_set_channel_scope_channel_names(reinterpret_cast<SiliconVisHandle>(handle), utf);
    if (utf) env->ReleaseStringUTFChars(names, utf);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetChannelScopeIdentifierNames(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jstring instruments,
    jstring samples
) {
    if (!handle) return;
    const char* instrumentUtf = instruments ? env->GetStringUTFChars(instruments, nullptr) : nullptr;
    const char* sampleUtf = samples ? env->GetStringUTFChars(samples, nullptr) : nullptr;
    silicon_vis_set_channel_scope_identifier_names(
        reinterpret_cast<SiliconVisHandle>(handle),
        instrumentUtf,
        sampleUtf
    );
    if (instrumentUtf) env->ReleaseStringUTFChars(instruments, instrumentUtf);
    if (sampleUtf) env->ReleaseStringUTFChars(samples, sampleUtf);
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetChannelScopeTextFields(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jboolean showChannel,
    jboolean showNote,
    jboolean showVolume,
    jboolean showEffectPrimary,
    jboolean showEffectSecondary,
    jboolean showChip,
    jboolean showInstrument,
    jboolean showSample,
    jint noteFormat,
    jint volumeFormat
) {
    if (!handle) return;
    silicon_vis_set_channel_scope_text_fields(
        reinterpret_cast<SiliconVisHandle>(handle),
        showChannel == JNI_TRUE,
        showNote == JNI_TRUE,
        showVolume == JNI_TRUE,
        showEffectPrimary == JNI_TRUE,
        showEffectSecondary == JNI_TRUE,
        showChip == JNI_TRUE,
        showInstrument == JNI_TRUE,
        showSample == JNI_TRUE,
        noteFormat,
        volumeFormat
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetChannelScopeTextEnabled(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jboolean enabled
) {
    if (!handle) return;
    silicon_vis_set_channel_scope_text_enabled(
        reinterpret_cast<SiliconVisHandle>(handle),
        enabled == JNI_TRUE
    );
}

JNIEXPORT void JNICALL
Java_com_flopster101_siliconplayer_ui_visualization_gl_SiliconVisNativeBridge_nativeSetChannelScopeTextStates(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jintArray flatStates
) {
    if (!handle) return;
    if (!flatStates) {
        silicon_vis_set_channel_scope_text_states(
            reinterpret_cast<SiliconVisHandle>(handle),
            nullptr,
            0
        );
        return;
    }
    constexpr jsize kStride = 30;
    const jsize length = env->GetArrayLength(flatStates);
    const jsize channelCount = length / kStride;
    if (channelCount <= 0) {
        silicon_vis_set_channel_scope_text_states(
            reinterpret_cast<SiliconVisHandle>(handle),
            nullptr,
            0
        );
        return;
    }
    std::vector<jint> flat(static_cast<size_t>(channelCount) * kStride);
    env->GetIntArrayRegion(flatStates, 0, static_cast<jsize>(flat.size()), flat.data());
    std::vector<SiliconVisChannelTextState> states(static_cast<size_t>(channelCount));
    for (jsize channel = 0; channel < channelCount; ++channel) {
        const jint* row = flat.data() + (channel * kStride);
        SiliconVisChannelTextState& state = states[static_cast<size_t>(channel)];
        state.channelIndex = row[0];
        state.note = row[1];
        state.volume = row[2];
        state.effectPrimaryLetterAscii = row[3];
        state.effectPrimaryParam = static_cast<int16_t>(row[4]);
        state.effectSecondaryLetterAscii = row[5];
        state.effectSecondaryParam = static_cast<int16_t>(row[6]);
        state.instrumentIndex = row[7];
        state.sampleIndex = row[8];
        state.flags = static_cast<uint32_t>(row[9]);
        state.volumeBase = row[28];
        state.nativeVolume = row[29];
        for (int extra = 0; extra < 8; ++extra) {
            state.extraNotes[extra] = row[10 + extra];
        }
        for (int extra = 0; extra < 5; ++extra) {
            state.extraEffectLetters[extra] = row[18 + extra * 2];
            state.extraEffectParams[extra] = row[19 + extra * 2];
        }
    }
    silicon_vis_set_channel_scope_text_states(
        reinterpret_cast<SiliconVisHandle>(handle),
        states.data(),
        channelCount
    );
}

} // extern "C"

extern "C" __attribute__((visibility("default")))
void silicon_vis_projectm_clear_last_preset() {
    std::lock_guard<std::mutex> lock(s_projectMMutex);
    s_projectMLastPreset.clear();
}
