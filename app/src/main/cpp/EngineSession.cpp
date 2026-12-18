#include "EngineSession.h"
#include "engine_api.h"
#include "AudioEngine.h"
#include "decoders/DecoderRegistry.h"

#include <cmath>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
std::mutex gEngineMutex;
AudioEngine* gAudioEngine = nullptr;
bool gOfflineRenderModeRequested = false;

std::mutex gUadePathsMutex;
std::string gUadeRuntimeBaseDir;
std::string gUadeRuntimeCorePath;

constexpr size_t kMaxArtworkBytes = 8 * 1024 * 1024;
}

AudioEngine* getGlobalAudioEngine() {
    std::lock_guard<std::mutex> lock(gEngineMutex);
    return gAudioEngine;
}

AudioEngine* sp_engine_ensure() {
    std::lock_guard<std::mutex> lock(gEngineMutex);
    if (gAudioEngine == nullptr) {
        gAudioEngine = new AudioEngine(gOfflineRenderModeRequested);
    }
    return gAudioEngine;
}

void sp_engine_set_offline_render_mode(bool enabled) {
    std::lock_guard<std::mutex> lock(gEngineMutex);
    gOfflineRenderModeRequested = enabled;
    if (gAudioEngine != nullptr) {
        gAudioEngine->setOfflineRenderMode(enabled);
    }
}

bool sp_engine_offline_render_mode() {
    std::lock_guard<std::mutex> lock(gEngineMutex);
    return gOfflineRenderModeRequested;
}

void sp_uade_set_runtime_paths(const std::string& baseDir, const std::string& corePath) {
    std::lock_guard<std::mutex> lock(gUadePathsMutex);
    gUadeRuntimeBaseDir = baseDir;
    gUadeRuntimeCorePath = corePath;
}

void sp_uade_clear_runtime_paths() {
    std::lock_guard<std::mutex> lock(gUadePathsMutex);
    gUadeRuntimeBaseDir.clear();
    gUadeRuntimeCorePath.clear();
}

bool sp_uade_get_runtime_paths(std::string& baseDir, std::string& corePath) {
    std::lock_guard<std::mutex> lock(gUadePathsMutex);
    if (gUadeRuntimeBaseDir.empty()) {
        baseDir.clear();
        corePath.clear();
        return false;
    }
    baseDir = gUadeRuntimeBaseDir;
    corePath = gUadeRuntimeCorePath;
    return true;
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
    std::string runtimeBaseDir;
    std::string runtimeCorePath;
    if (!sp_uade_get_runtime_paths(runtimeBaseDir, runtimeCorePath)) {
        baseDir[0] = '\0';
        uadeCorePath[0] = '\0';
        return 0;
    }
    std::strncpy(baseDir, runtimeBaseDir.c_str(), baseDirSize - 1);
    baseDir[baseDirSize - 1] = '\0';
    std::strncpy(uadeCorePath, runtimeCorePath.c_str(), uadeCorePathSize - 1);
    uadeCorePath[uadeCorePathSize - 1] = '\0';
    return 1;
}

bool sp_probe_track_metadata(const char* path, int subtuneIndex, SpProbeMetadata& out) {
    if (path == nullptr || path[0] == '\0') {
        return false;
    }
    auto decoder = DecoderRegistry::getInstance().createDecoder(path);
    if (!decoder || !decoder->open(path)) {
        return false;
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
    const bool hasReliableDuration =
            (decoder->getPlaybackCapabilities() & AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION) != 0;
    if (!hasReliableDuration) {
        duration = 0.0;
    }
    decoder->close();

    out.title = std::move(title);
    out.artist = std::move(artist);
    out.album = std::move(album);
    out.durationSeconds = duration;
    return true;
}

bool sp_probe_track_artwork(const char* path, std::vector<uint8_t>& out) {
    out.clear();
    if (path == nullptr || path[0] == '\0') {
        return false;
    }
    std::vector<uint8_t> artwork;
    auto decoder = DecoderRegistry::getInstance().createDecoderByName("FFmpeg");
    if (decoder && decoder->open(path)) {
        artwork = decoder->getArtworkBytes();
        decoder->close();
    }
    if (artwork.empty() || artwork.size() > kMaxArtworkBytes) {
        return false;
    }
    out = std::move(artwork);
    return true;
}
