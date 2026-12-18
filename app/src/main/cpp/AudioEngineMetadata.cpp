#include "AudioEngine.h"
#include "ChannelScopeSharedState.h"

#define SP_LOG_MODULE "AudioEngine"
#include "SiliconLog.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <functional>

namespace {
constexpr auto kDecoderInfoTtl = std::chrono::milliseconds(200);
}

void AudioEngine::clearDecoderInfoCaches() {
    std::lock_guard<std::mutex> lock(decoderInfoCache.mutex);
    decoderInfoCache.strings.clear();
    decoderInfoCache.ints.clear();
    decoderInfoCache.int64s.clear();
    decoderInfoCache.floats.clear();
    decoderInfoCache.channelAvailability.clear();
    decoderInfoCache.channelAvailabilityValid = false;
    decoderInfoCache.valid = false;
    std::lock_guard<std::mutex> namesLock(toggleChannelNamesCacheMutex);
    toggleChannelNamesCacheValid = false;
    toggleChannelNamesCache.clear();
}

std::string AudioEngine::getCachedCoreString(const char* key, const char* infoKey) {
    return getCachedCoreString(key, [this, infoKey] { return decoder->getCoreStringInfo(infoKey); });
}

std::string AudioEngine::getCachedCoreString(const char* key, const std::function<std::string()>& read) {
    const uint64_t serial = decoderSerial.load(std::memory_order_relaxed);
    const auto now = std::chrono::steady_clock::now();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.strings.find(key);
        if (decoderInfoCache.valid && decoderInfoCache.serial == serial &&
            now - decoderInfoCache.updatedAt < kDecoderInfoTtl &&
            it != decoderInfoCache.strings.end()) {
            return it->second;
        }
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.strings.find(key);
        return it != decoderInfoCache.strings.end() ? it->second : std::string();
    }
    const std::string value = read();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        decoderInfoCache.serial = serial;
        decoderInfoCache.updatedAt = now;
        decoderInfoCache.valid = true;
        decoderInfoCache.strings[key] = value;
    }
    return value;
}

int AudioEngine::getCachedCoreInt(const char* key, const char* infoKey, int fallback) {
    return getCachedCoreInt(key, [this, infoKey, fallback] {
        return decoder->getCoreIntInfo(infoKey, fallback);
    }, fallback);
}

int AudioEngine::getCachedCoreInt(const char* key, const std::function<int()>& read, int fallback) {
    const uint64_t serial = decoderSerial.load(std::memory_order_relaxed);
    const auto now = std::chrono::steady_clock::now();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.ints.find(key);
        if (decoderInfoCache.valid && decoderInfoCache.serial == serial &&
            now - decoderInfoCache.updatedAt < kDecoderInfoTtl &&
            it != decoderInfoCache.ints.end()) {
            return it->second;
        }
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.ints.find(key);
        return it != decoderInfoCache.ints.end() ? it->second : fallback;
    }
    const int value = read();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        decoderInfoCache.serial = serial;
        decoderInfoCache.updatedAt = now;
        decoderInfoCache.valid = true;
        decoderInfoCache.ints[key] = value;
    }
    return value;
}

int64_t AudioEngine::getCachedCoreInt64(const char* key, const char* infoKey, int64_t fallback) {
    const uint64_t serial = decoderSerial.load(std::memory_order_relaxed);
    const auto now = std::chrono::steady_clock::now();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.int64s.find(key);
        if (decoderInfoCache.valid && decoderInfoCache.serial == serial &&
            now - decoderInfoCache.updatedAt < kDecoderInfoTtl &&
            it != decoderInfoCache.int64s.end()) {
            return it->second;
        }
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.int64s.find(key);
        return it != decoderInfoCache.int64s.end() ? it->second : fallback;
    }
    const int64_t value = decoder->getCoreInt64Info(infoKey, fallback);
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        decoderInfoCache.serial = serial;
        decoderInfoCache.updatedAt = now;
        decoderInfoCache.valid = true;
        decoderInfoCache.int64s[key] = value;
    }
    return value;
}

float AudioEngine::getCachedCoreFloat(const char* key, const char* infoKey, float fallback) {
    const uint64_t serial = decoderSerial.load(std::memory_order_relaxed);
    const auto now = std::chrono::steady_clock::now();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.floats.find(key);
        if (decoderInfoCache.valid && decoderInfoCache.serial == serial &&
            now - decoderInfoCache.updatedAt < kDecoderInfoTtl &&
            it != decoderInfoCache.floats.end()) {
            return it->second;
        }
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        auto it = decoderInfoCache.floats.find(key);
        return it != decoderInfoCache.floats.end() ? it->second : fallback;
    }
    const float value = decoder->getCoreFloatInfo(infoKey, fallback);
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        decoderInfoCache.serial = serial;
        decoderInfoCache.updatedAt = now;
        decoderInfoCache.valid = true;
        decoderInfoCache.floats[key] = value;
    }
    return value;
}

std::vector<uint8_t> AudioEngine::getCachedChannelAvailability() {
    const uint64_t serial = decoderSerial.load(std::memory_order_relaxed);
    const auto now = std::chrono::steady_clock::now();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        if (decoderInfoCache.channelAvailabilityValid && decoderInfoCache.serial == serial &&
            now - decoderInfoCache.updatedAt < kDecoderInfoTtl) {
            return decoderInfoCache.channelAvailability;
        }
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        return decoderInfoCache.channelAvailability;
    }
    const std::vector<uint8_t> value = decoder->getToggleChannelAvailability();
    {
        std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
        decoderInfoCache.serial = serial;
        decoderInfoCache.updatedAt = now;
        decoderInfoCache.valid = true;
        decoderInfoCache.channelAvailability = value;
        decoderInfoCache.channelAvailabilityValid = true;
    }
    return value;
}

bool AudioEngine::consumeNaturalEndEvent() {
    return naturalEndPending.exchange(false);
}

bool AudioEngine::consumeTransportErrorEvent() {
    return transportErrorPending.exchange(false);
}

void AudioEngine::clearDecoderNoticeEvent() {
    std::lock_guard<std::mutex> lock(decoderNoticeMutex);
    decoderNoticePending = false;
    decoderNoticeKind.clear();
    decoderNoticeDecoderName.clear();
}

void AudioEngine::noteDecoderNotice(const std::string& kind, const std::string& decoderName) {
    if (kind.empty()) {
        return;
    }
    std::lock_guard<std::mutex> lock(decoderNoticeMutex);
    decoderNoticePending = true;
    decoderNoticeKind = kind;
    decoderNoticeDecoderName = decoderName;
}

bool AudioEngine::consumeDecoderNoticeEvent(std::string& kind, std::string& decoderName) {
    std::lock_guard<std::mutex> lock(decoderNoticeMutex);
    if (!decoderNoticePending) {
        return false;
    }
    decoderNoticePending = false;
    kind = decoderNoticeKind;
    decoderNoticeKind.clear();
    decoderName = decoderNoticeDecoderName;
    decoderNoticeDecoderName.clear();
    return true;
}

void AudioEngine::clearDecoderFallbackEvent() {
    std::lock_guard<std::mutex> lock(decoderFallbackMutex);
    decoderFallbackPending = false;
    unavailableDecoderName.clear();
    fallbackDecoderName.clear();
}

void AudioEngine::noteDecoderFallback(
        const std::string& unavailable,
        const std::string& fallback) {
    std::lock_guard<std::mutex> lock(decoderFallbackMutex);
    decoderFallbackPending = true;
    unavailableDecoderName = unavailable;
    fallbackDecoderName = fallback;
}

bool AudioEngine::consumeDecoderFallbackEvent(std::string& unavailable, std::string& fallback) {
    std::lock_guard<std::mutex> lock(decoderFallbackMutex);
    if (!decoderFallbackPending) {
        return false;
    }
    decoderFallbackPending = false;
    unavailable = unavailableDecoderName;
    fallback = fallbackDecoderName;
    return true;
}

// Caller must hold decoderMutex. Copies the live decoder's metadata into
// the cache served while the mutex is busy.
void AudioEngine::refreshMetadataCacheLocked() {
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    if (!decoder) {
        cachedMetadataTitle.clear();
        cachedMetadataArtist.clear();
        cachedMetadataAlbum.clear();
        cachedMetadataDecoderName.clear();
        cachedMetadataBitDepthLabel = "Unknown";
        cachedMetadataCopyright.clear();
        cachedMetadataComment.clear();
        cachedMetadataNezplugppCopyright.clear();
        cachedMetadataNezplugppDetail.clear();
        cachedMetadataNezplugppFormat.clear();
        cachedMetadataNezplugppSongVoices.clear();
        cachedMetadataNezplugppSubtuneInfo.clear();
        cachedSubtuneEntries.clear();
        cachedMetadataSampleRate = 0;
        cachedMetadataChannelCount = 0;
        cachedMetadataSubtuneCount = 0;
        cachedMetadataSubtuneIndex = 0;
        cachedMetadataRepeatCaps = AudioDecoder::REPEAT_CAP_TRACK;
        cachedMetadataPlaybackCaps = AudioDecoder::PLAYBACK_CAP_SEEK |
                                     AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                                     AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE;
        cachedMetadataHasNativeSampleRate = false;
        metadataCacheDirty.store(false, std::memory_order_release);
        return;
    }
    cachedMetadataTitle = decoder->getTitle();
    cachedMetadataArtist = decoder->getArtist();
    cachedMetadataAlbum = decoder->getAlbum();
    cachedMetadataDecoderName = decoder->getName();
    cachedMetadataBitDepthLabel = decoder->getBitDepthLabel();
    cachedMetadataCopyright = decoder->getCopyright();
    cachedMetadataComment = decoder->getComment();
    cachedMetadataNezplugppCopyright = decoder->getCoreStringInfo("copyright");
    cachedMetadataNezplugppDetail = decoder->getCoreStringInfo("detail");
    cachedMetadataNezplugppFormat = decoder->getCoreStringInfo("format");
    cachedMetadataNezplugppSongVoices = decoder->getCoreStringInfo("songVoices");
    cachedMetadataNezplugppSubtuneInfo = decoder->getCoreStringInfo("subtuneInfo");
    cachedMetadataSampleRate = decoder->getSampleRate();
    cachedMetadataChannelCount = decoder->getDisplayChannelCount();
    cachedMetadataSubtuneCount = decoder->getSubtuneCount();
    cachedMetadataSubtuneIndex = decoder->getCurrentSubtuneIndex();
    cachedMetadataRepeatCaps = decoder->getRepeatModeCapabilities();
    cachedMetadataPlaybackCaps = decoder->getPlaybackCapabilities();
    cachedMetadataHasNativeSampleRate = decoder->hasNativeSampleRate();
    const int count = cachedMetadataSubtuneCount;
    cachedSubtuneEntries.clear();
    cachedSubtuneEntries.reserve(count > 0 ? static_cast<size_t>(count) : 0);
    for (int i = 0; i < count; ++i) {
        CachedSubtuneEntry entry;
        entry.title = decoder->getSubtuneTitle(i);
        entry.artist = decoder->getSubtuneArtist(i);
        entry.durationSeconds = decoder->getSubtuneDurationSeconds(i);
        cachedSubtuneEntries.push_back(std::move(entry));
    }
}

std::string AudioEngine::getTitle() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataTitle;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataTitle;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataTitle;
}

std::string AudioEngine::getArtist() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataArtist;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataArtist;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataArtist;
}

std::string AudioEngine::getComposer() {
    return getCachedCoreString("getComposer", [this] { return decoder->getComposer(); });
}

std::string AudioEngine::getGenre() {
    return getCachedCoreString("getGenre", [this] { return decoder->getGenre(); });
}

std::string AudioEngine::getAlbum() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataAlbum;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataAlbum;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataAlbum;
}

std::string AudioEngine::getYear() {
    return getCachedCoreString("getYear", [this] { return decoder->getYear(); });
}

std::string AudioEngine::getDate() {
    return getCachedCoreString("getDate", [this] { return decoder->getDate(); });
}

std::string AudioEngine::getCopyright() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataCopyright;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataCopyright;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataCopyright;
}

std::string AudioEngine::getComment() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataComment;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataComment;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataComment;
}

int AudioEngine::getSampleRate() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataSampleRate;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataSampleRate;
    }
    if (!decoder) {
        return 0;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataSampleRate;
}

bool AudioEngine::hasNativeSampleRate() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataHasNativeSampleRate;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataHasNativeSampleRate;
    }
    if (!decoder) {
        return false;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataHasNativeSampleRate;
}

int AudioEngine::getDisplayChannelCount() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataChannelCount;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataChannelCount;
    }
    if (!decoder) {
        return 0;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataChannelCount;
}

int AudioEngine::getChannelCount() {
    return getCachedCoreInt("getChannelCount", [this] { return decoder->getChannelCount(); });
}

int AudioEngine::getBitDepth() {
    return getCachedCoreInt("getBitDepth", [this] { return decoder->getBitDepth(); });
}

std::string AudioEngine::getBitDepthLabel() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataBitDepthLabel;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataBitDepthLabel;
    }
    if (!decoder) {
        return "Unknown";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataBitDepthLabel;
}

std::string AudioEngine::getCurrentDecoderName() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataDecoderName;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataDecoderName;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataDecoderName;
}

int AudioEngine::getSubtuneCount() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataSubtuneCount;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataSubtuneCount;
    }
    if (!decoder) {
        return 0;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataSubtuneCount;
}

int AudioEngine::getCurrentSubtuneIndex() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataSubtuneIndex;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataSubtuneIndex;
    }
    if (!decoder) {
        return 0;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataSubtuneIndex;
}

bool AudioEngine::selectSubtune(int index) {
    std::lock_guard<std::mutex> lock(decoderMutex);
    if (!decoder) {
        return false;
    }
    const bool applied = decoder->selectSubtune(index);
    if (applied) {
        effectChain.reset();
        clearTransportStallState();
        refreshMetadataCacheLocked();
    }
    return applied;
}

std::string AudioEngine::getSubtuneTitle(int index) {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        if (index >= 0 &&
            static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
            return cachedSubtuneEntries[static_cast<size_t>(index)].title;
        }
        return "";
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        if (index >= 0 &&
            static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
            return cachedSubtuneEntries[static_cast<size_t>(index)].title;
        }
        return "";
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    if (index >= 0 &&
        static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
        return cachedSubtuneEntries[static_cast<size_t>(index)].title;
    }
    return "";
}

std::string AudioEngine::getSubtuneArtist(int index) {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        if (index >= 0 &&
            static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
            return cachedSubtuneEntries[static_cast<size_t>(index)].artist;
        }
        return "";
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        if (index >= 0 &&
            static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
            return cachedSubtuneEntries[static_cast<size_t>(index)].artist;
        }
        return "";
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    if (index >= 0 &&
        static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
        return cachedSubtuneEntries[static_cast<size_t>(index)].artist;
    }
    return "";
}

double AudioEngine::getSubtuneDurationSeconds(int index) {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        if (index >= 0 &&
            static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
            return cachedSubtuneEntries[static_cast<size_t>(index)].durationSeconds;
        }
        return 0.0;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        if (index >= 0 &&
            static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
            return cachedSubtuneEntries[static_cast<size_t>(index)].durationSeconds;
        }
        return 0.0;
    }
    if (!decoder) {
        return 0.0;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    if (index >= 0 &&
        static_cast<size_t>(index) < cachedSubtuneEntries.size()) {
        return cachedSubtuneEntries[static_cast<size_t>(index)].durationSeconds;
    }
    return 0.0;
}

int AudioEngine::getDecoderRenderSampleRateHz() const {
    return decoderRenderSampleRate;
}

int AudioEngine::getOutputStreamSampleRateHz() const {
    return streamSampleRate;
}

std::string AudioEngine::getCurrentFormatLabel() {
    return getCachedCoreString("getCurrentFormatLabel", [this] { return decoder->getFormatLabel(); });
}

std::string AudioEngine::getOpenMptModuleTypeLong() {
    return getCachedCoreString("getOpenMptModuleTypeLong", "moduleTypeLong");
}

std::string AudioEngine::getOpenMptTracker() {
    return getCachedCoreString("getOpenMptTracker", "tracker");
}

std::string AudioEngine::getOpenMptSongMessage() {
    return getCachedCoreString("getOpenMptSongMessage", "songMessage");
}

int AudioEngine::getOpenMptOrderCount() {
    return getCachedCoreInt("getOpenMptOrderCount", "orderCount", 0);
}

int AudioEngine::getOpenMptPatternCount() {
    return getCachedCoreInt("getOpenMptPatternCount", "patternCount", 0);
}

int AudioEngine::getOpenMptInstrumentCount() {
    return getCachedCoreInt("getOpenMptInstrumentCount", "instrumentCount", 0);
}

int AudioEngine::getOpenMptSampleCount() {
    return getCachedCoreInt("getOpenMptSampleCount", "sampleCount", 0);
}

std::string AudioEngine::getOpenMptInstrumentNames() {
    return getCachedCoreString("getOpenMptInstrumentNames", "instrumentNames");
}

std::string AudioEngine::getOpenMptSampleNames() {
    return getCachedCoreString("getOpenMptSampleNames", "sampleNames");
}

std::string AudioEngine::getFluidsynthFormat() {
    return getCachedCoreString("getFluidsynthFormat", "formatName");
}

std::string AudioEngine::getFluidsynthSoundfont() {
    return getCachedCoreString("getFluidsynthSoundfont", "soundfont");
}

std::string AudioEngine::getFluidsynthDivision() {
    return getCachedCoreString("getFluidsynthDivision", "divisionLabel");
}

std::string AudioEngine::getFluidsynthChannelsUsed() {
    return getCachedCoreString("getFluidsynthChannelsUsed", "channelsUsed");
}

std::string AudioEngine::getFluidsynthLoopInfo() {
    return getCachedCoreString("getFluidsynthLoopInfo", "loopInfo");
}

int AudioEngine::getFluidsynthTracks() {
    return getCachedCoreInt("getFluidsynthTracks", "tracks", 0);
}

std::string AudioEngine::getXmpInstrumentNames() {
    return getCachedCoreString("getXmpInstrumentNames", "instrumentNames");
}

std::string AudioEngine::getXmpSampleNames() {
    return getCachedCoreString("getXmpSampleNames", "sampleNames");
}

std::string AudioEngine::getXmpFormatName() {
    return getCachedCoreString("getXmpFormatName", "moduleTypeLong");
}

int AudioEngine::getUfmodInfo(const std::string& name) {
    return getCachedCoreInt(name.c_str(), [this, &name] {
        return decoder->getCoreIntInfo(name.c_str(), 0);
    });
}

std::string AudioEngine::getXmpSongMessage() {
    return getCachedCoreString("getXmpSongMessage", "songMessage");
}

std::string AudioEngine::getXmpModuleMd5() {
    return getCachedCoreString("getXmpModuleMd5", "moduleMd5");
}

std::string AudioEngine::getXmpMixerName() {
    return getCachedCoreString("getXmpMixerName", "mixerName");
}

int AudioEngine::getXmpChannelCount() {
    return getCachedCoreInt("getXmpChannelCount", "channelCount", 0);
}

int AudioEngine::getXmpOrderCount() {
    return getCachedCoreInt("getXmpOrderCount", "orderCount", 0);
}

int AudioEngine::getXmpPatternCount() {
    return getCachedCoreInt("getXmpPatternCount", "patternCount", 0);
}

int AudioEngine::getXmpTrackCount() {
    return getCachedCoreInt("getXmpTrackCount", "trackCount", 0);
}

int AudioEngine::getXmpInstrumentCount() {
    return getCachedCoreInt("getXmpInstrumentCount", "instrumentCount", 0);
}

int AudioEngine::getXmpSampleCount() {
    return getCachedCoreInt("getXmpSampleCount", "sampleCount", 0);
}

int AudioEngine::getXmpInitialSpeed() {
    return getCachedCoreInt("getXmpInitialSpeed", "initialSpeed", 0);
}

int AudioEngine::getXmpInitialBpm() {
    return getCachedCoreInt("getXmpInitialBpm", "initialBpm", 0);
}

int AudioEngine::getXmpRestartPosition() {
    return getCachedCoreInt("getXmpRestartPosition", "restartPosition", 0);
}

int AudioEngine::getXmpCurrentOrder() {
    return getCachedCoreInt("getXmpCurrentOrder", "currentOrder", 0);
}

int AudioEngine::getXmpCurrentPattern() {
    return getCachedCoreInt("getXmpCurrentPattern", "currentPattern", 0);
}

int AudioEngine::getXmpCurrentRow() {
    return getCachedCoreInt("getXmpCurrentRow", "currentRow", 0);
}

int AudioEngine::getXmpCurrentTick() {
    return getCachedCoreInt("getXmpCurrentTick", "currentTick", 0);
}

int AudioEngine::getXmpCurrentSpeed() {
    return getCachedCoreInt("getXmpCurrentSpeed", "currentSpeed", 0);
}

int AudioEngine::getXmpCurrentBpm() {
    return getCachedCoreInt("getXmpCurrentBpm", "currentBpm", 0);
}

int AudioEngine::getXmpLoopCount() {
    return getCachedCoreInt("getXmpLoopCount", "loopCount", 0);
}

std::string AudioEngine::getAyflyFormatName() {
    return getCachedCoreString("getAyflyFormatName", "formatName");
}

std::string AudioEngine::getAyflyChipName() {
    return getCachedCoreString("getAyflyChipName", "chipName");
}

std::string AudioEngine::getAyflyPlayerName() {
    return getCachedCoreString("getAyflyPlayerName", "playerName");
}

std::string AudioEngine::getAyflyMixerName() {
    return getCachedCoreString("getAyflyMixerName", "mixerName");
}

int AudioEngine::getAyflyChannelCount() {
    return getCachedCoreInt("getAyflyChannelCount", "channelCount", 0);
}

int AudioEngine::getAyflyLoopPointMs() {
    return getCachedCoreInt("getAyflyLoopPointMs", "loopPointMs", 0);
}

int AudioEngine::getAyflySubsongCount() {
    return getCachedCoreInt("getAyflySubsongCount", "subsongCount", 0);
}

int AudioEngine::getAyflyCurrentSubsong() {
    return getCachedCoreInt("getAyflyCurrentSubsong", "currentSubsong", 0);
}

int AudioEngine::getAyflyInterruptHz() {
    return getCachedCoreInt("getAyflyInterruptHz", "interruptHz", 0);
}

std::vector<float> AudioEngine::getOpenMptChannelVuLevels() {
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) return {};
    return decoder->getCoreFloatVectorInfo("channelVuLevels");
}


// Both scope fetch paths land here, so the cadence accumulation covers the
// native vis pipeline and the Compose poller alike.
void AudioEngine::accumulateScopeCadenceLocked(
        const std::shared_ptr<ChannelScopeSharedState>& state,
        int presentationDelayFrames) {
    std::lock_guard<std::mutex> lock(visScopeCadenceMutex);
    const uint64_t pubTotal = state->acceptedPublishCount();
    const uint64_t publishesDelta =
            pubTotal > visScopeCadenceLastPubTotal ? pubTotal - visScopeCadenceLastPubTotal : 0;
    const int delayDelta = visScopeCadenceLastDelay < 0
            ? 0 : presentationDelayFrames - visScopeCadenceLastDelay;
    visScopeCadenceDraws++;
    if (publishesDelta == 0) visScopeCadenceStaleDraws++;
    if (publishesDelta == 0 && delayDelta == 0) visScopeCadenceStaticDraws++;
    // The sweep between callbacks only slides the window forward (delay
    // shrinks); every increase is a burst re-anchor rewind.
    if (delayDelta > 64) visScopeCadenceRewinds++;
    visScopeCadenceLastDelay = presentationDelayFrames;
    visScopeCadencePublishes += publishesDelta;
    visScopeCadenceLastPubTotal = pubTotal;
}

std::vector<float> AudioEngine::getChannelScopeSamples(int samplesPerChannel) {
    std::vector<float> flat;
    getChannelScopeSamples(samplesPerChannel, flat);
    return flat;
}

// Plugin-allocated scope state releases through a shared_ptr vtable that is
// unmapped once the plugin is dlclose'd, so the cache must not outlive it.
void AudioEngine::resetScopeStateCacheLocked() {
    {
        std::lock_guard<std::mutex> lock(scopeStateCacheMutex);
        scopeStateCacheValid = false;
        scopeStateCache.reset();
    }
    scopeHoldReset();
}

static void holdOrRestoreScopeWindow(AudioEngine& engine, std::vector<float>& outFlat) {
    if (!outFlat.empty()) {
        engine.scopeHoldStore(outFlat);
        return;
    }
    std::vector<float> held;
    engine.scopeHoldRestore(held);
    if (!held.empty()) {
        outFlat.swap(held);
    }
}

void AudioEngine::getChannelScopeSamples(int samplesPerChannel, std::vector<float>& outFlat) {
    // Declare vis demand so the render worker bumps the snapshot serial
    // frequently and keeps `visualizationLastCallbackNs` fresh.
    markVisualizationRequested(kVisualizationFeatureChannelScope);
    {
        std::lock_guard<std::mutex> cacheLock(scopeStateCacheMutex);
        if (scopeStateCacheValid &&
            scopeStateCache &&
            scopeStateCacheSerial == decoderSerial.load(std::memory_order_relaxed)) {
            const int decoderSampleRate = scopeStateCacheDecoderRate;
            const int outputSampleRate = streamSampleRate > 0 ? streamSampleRate : decoderSampleRate;
            const double presentationDelayDecoderFrames =
                scopePresentationDelayDecoderFrames(decoderSampleRate, outputSampleRate, samplesPerChannel);
            scopeStateCache->getProcessedSamples(
                    samplesPerChannel,
                    static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))),
                    outFlat
            );
            holdOrRestoreScopeWindow(*this, outFlat);
            accumulateScopeCadenceLocked(
                    scopeStateCache,
                    static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))));
            return;
        }
    }
    std::shared_ptr<ChannelScopeSharedState> state;
    int decoderSampleRate = 0;
    {
        std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
        if (!lock.owns_lock()) {
            return;
        }
        if (!decoder) {
            resetScopeStateCacheLocked();
            outFlat.clear();
            return;
        }
        state = decoder->getChannelScopeSharedState();
        decoderSampleRate = decoderRenderSampleRate > 0 ? decoderRenderSampleRate : decoder->getRenderSampleRate();
        {
            std::lock_guard<std::mutex> cacheLock(scopeStateCacheMutex);
            scopeStateCache = state;
            scopeStateCacheDecoderRate = decoderSampleRate;
            scopeStateCacheSerial = decoderSerial.load(std::memory_order_relaxed);
            scopeStateCacheValid = true;
        }
    }
    if (!state) {
        outFlat.clear();
        return;
    }
    const int outputSampleRate = streamSampleRate > 0 ? streamSampleRate : decoderSampleRate;
    const double presentationDelayDecoderFrames =
        scopePresentationDelayDecoderFrames(decoderSampleRate, outputSampleRate, samplesPerChannel);
    state->getProcessedSamples(
            samplesPerChannel,
            static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))),
            outFlat
    );
    holdOrRestoreScopeWindow(*this, outFlat);
    accumulateScopeCadenceLocked(
            state,
            static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))));
}

bool AudioEngine::tryGetChannelScopeSamples(int samplesPerChannel, std::vector<float>& outFlat) {
    // Declare vis demand so the render worker bumps the snapshot serial
    // frequently and keeps `visualizationLastCallbackNs` fresh.
    markVisualizationRequested(kVisualizationFeatureChannelScope);
    {
        std::lock_guard<std::mutex> cacheLock(scopeStateCacheMutex);
        if (scopeStateCacheValid &&
            scopeStateCache &&
            scopeStateCacheSerial == decoderSerial.load(std::memory_order_relaxed)) {
            const int decoderSampleRate = scopeStateCacheDecoderRate;
            const int outputSampleRate = streamSampleRate > 0 ? streamSampleRate : decoderSampleRate;
            const double presentationDelayDecoderFrames =
                scopePresentationDelayDecoderFrames(decoderSampleRate, outputSampleRate, samplesPerChannel);
            scopeStateCache->getProcessedSamples(
                    samplesPerChannel,
                    static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))),
                    outFlat
            );
            holdOrRestoreScopeWindow(*this, outFlat);
            accumulateScopeCadenceLocked(
                    scopeStateCache,
                    static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))));
            return true;
        }
    }
    std::shared_ptr<ChannelScopeSharedState> state;
    int decoderSampleRate = 0;
    {
        std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
        // Decoder busy (long seek, heavy metadata read): leave the previous
        // window in place so the renderer redraws it instead of stalling.
        if (!lock.owns_lock()) {
            return false;
        }
        if (!decoder) {
            resetScopeStateCacheLocked();
            outFlat.clear();
            return true;
        }
        state = decoder->getChannelScopeSharedState();
        decoderSampleRate = decoderRenderSampleRate > 0 ? decoderRenderSampleRate : decoder->getRenderSampleRate();
        {
            std::lock_guard<std::mutex> cacheLock(scopeStateCacheMutex);
            scopeStateCache = state;
            scopeStateCacheDecoderRate = decoderSampleRate;
            scopeStateCacheSerial = decoderSerial.load(std::memory_order_relaxed);
            scopeStateCacheValid = true;
        }
    }
    if (!state) {
        outFlat.clear();
        return true;
    }
    const int outputSampleRate = streamSampleRate > 0 ? streamSampleRate : decoderSampleRate;
    const double presentationDelayDecoderFrames =
        scopePresentationDelayDecoderFrames(decoderSampleRate, outputSampleRate, samplesPerChannel);
    state->getProcessedSamples(
            samplesPerChannel,
            static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))),
            outFlat
    );
    holdOrRestoreScopeWindow(*this, outFlat);
    accumulateScopeCadenceLocked(
            state,
            static_cast<int>(std::ceil(std::max(0.0, presentationDelayDecoderFrames))));
    return true;
}

double AudioEngine::scopePresentationDelayDecoderFrames(
        int decoderSampleRate,
        int outputSampleRate,
        int samplesPerChannel
) const {
    int callbackFrames = 0;
    int64_t callbackNs = 0;
    {
        std::lock_guard<std::mutex> lock(visualizationMutex);
        callbackFrames = std::max(visualizationLastCallbackFrames, 0);
        callbackNs = visualizationLastCallbackNs;
    }

    // Decoder-output -> ear FIFO drained at outputSampleRate so the window
    // slides smoothly between callbacks across all backends.
    const int backendBufferedFrames = offlineRenderMode.load(std::memory_order_relaxed)
            ? 0 : std::max(miniaudioBufferFrames, 0);

    double presentationDelayOutputFrames = static_cast<double>(renderQueueFrames());
    const int64_t sinkBacklogFrames = offlineRenderMode.load(std::memory_order_relaxed)
            ? 0 : visualizationSinkBacklogFrames();
    if (sinkBacklogFrames > 0) {
        // Feed the window past the HAL boundary to the output clock so the
        // scope matches what leaves the sink, not what entered it.
        presentationDelayOutputFrames += static_cast<double>(sinkBacklogFrames);
    }
    presentationDelayOutputFrames += effectChain.latencyFrames();
    if (lookaheadClipperMode.load(std::memory_order_relaxed) > 0) {
        const int lookaheadFrames = std::clamp((outputSampleRate * 5) / 1000, 32, 512);
        presentationDelayOutputFrames += static_cast<double>(lookaheadFrames);
    }
    if (outputSampleRate > 0 && callbackNs > 0) {
        const int64_t nowNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                std::chrono::steady_clock::now().time_since_epoch()
        ).count();
        const int64_t elapsedNs = std::max<int64_t>(0, nowNs - callbackNs);
        const double elapsedFrames =
                (static_cast<double>(elapsedNs) * static_cast<double>(outputSampleRate)) / 1.0e9;
        // Bound the base once per callback, then decay uncapped: per-poll
        // caps flatten the term on large-period transports and pin the window.
        const int64_t previousCompCbNs = visScopeCompBaseCbNs.load(std::memory_order_relaxed);
        if (callbackNs != previousCompCbNs) {
            const double base = static_cast<double>(callbackFrames) +
                    static_cast<double>(backendBufferedFrames);
            visScopeCompBase.store(
                    std::min(base, static_cast<double>(ChannelScopeSharedState::kBufferedAheadEstimateCapFrames)),
                    std::memory_order_relaxed);
            visScopeCompBaseCbNs.store(callbackNs, std::memory_order_relaxed);
        }
        presentationDelayOutputFrames += std::max(
                0.0,
                visScopeCompBase.load(std::memory_order_relaxed) - elapsedFrames);
    } else {
        // No callback timestamp yet (cold start). Fall back to the static
        // backend buffer size so we still report a sane delay on the first
        // poll.
        presentationDelayOutputFrames += static_cast<double>(std::min(
                backendBufferedFrames,
                ChannelScopeSharedState::kBufferedAheadEstimateCapFrames));
    }
    double presentationDelayDecoderFrames = presentationDelayOutputFrames;
    if (decoderSampleRate > 0 && outputSampleRate > 0 && decoderSampleRate != outputSampleRate) {
        presentationDelayDecoderFrames =
                presentationDelayOutputFrames *
                (static_cast<double>(decoderSampleRate) / static_cast<double>(outputSampleRate));
    }
    // Keep the estimate within the history's service range; overshoot leads
    // the trace instead of freezing it at the newest edge.
    const double maxUsableDelayFrames = static_cast<double>(
            std::max(0, ChannelScopeSharedState::kMaxSamples - samplesPerChannel -
                    ChannelScopeSharedState::kMinSliderHeadroomFrames));
    const double finalDelay = std::min(presentationDelayDecoderFrames, maxUsableDelayFrames);

    return finalDelay;
}

void AudioEngine::getChannelScopeCadence(int ratesOut[6]) {
    // Playhead-lag probe runs outside the cadence mutex: fetch paths hold
    // the visualization lock while accumulating cadence, and the delay
    // estimate reads that same lock, so ordering the locks the other way
    // would deadlock.
    int lagMs = -100000;
    const char* lagReason = "off";
    {
        std::unique_lock<std::mutex> decoderLock(decoderMutex, std::try_to_lock);
        if (!decoderLock.owns_lock()) {
            lagReason = "mutex";
        } else if (!decoder) {
            lagReason = "decoder";
        } else if (offlineRenderMode.load(std::memory_order_relaxed)) {
            lagReason = "offline";
        } else {
            const auto scopeState = decoder->getChannelScopeSharedState();
            const int decoderSampleRate = decoder->getSampleRate();
            const int outputSampleRate = streamSampleRate;
            if (!scopeState || decoderSampleRate <= 0 || outputSampleRate <= 0) {
                lagReason = "state";
            } else {
                int64_t deviceRead = visualizationDeviceFramesRead();
                if (deviceRead <= 0) {
                    // JieLi's AAudio consumed-frame counter reads zero while
                    // streaming; fall back to what the data callback handed
                    // over, less the frames still held in the device buffer.
                    const int64_t fed = miniaudioFramesFed.load(std::memory_order_relaxed);
                    if (fed > miniaudioBufferFrames) {
                        deviceRead = fed - miniaudioBufferFrames;
                    }
                }
                if (deviceRead <= 0) {
                    // USB/Bluetooth backends lack a consumed-frame counter;
                    // written minus the queued frames approximates the
                    // device playhead for any transport.
                    deviceRead = std::max<int64_t>(
                            0, visualizationScopeWrittenFrames -
                            std::max(renderQueueFrames(), 0));
                }
                const int64_t sinkBacklog = visualizationSinkBacklogFrames();
                if (sinkBacklog > 0) {
                    // The fed/device counters stop at the HAL boundary; the
                    // output sink holds the rest, so the true playhead is
                    // the fed counter minus that backlog.
                    deviceRead = std::max<int64_t>(0,
                            miniaudioFramesFed.load(std::memory_order_relaxed) - sinkBacklog);
                }
                if (deviceRead <= 0) {
                    lagReason = "device";
                } else {
                    lagReason = "ok";
                    const int64_t playheadOutputFrames = deviceRead;
                    const double delayFrames = scopePresentationDelayDecoderFrames(
                            decoderSampleRate, outputSampleRate, 3360);
                    const double playheadDecoderFrames =
                            static_cast<double>(playheadOutputFrames) *
                            static_cast<double>(decoderSampleRate) /
                            static_cast<double>(outputSampleRate);
                    const double lagFrames =
                            static_cast<double>(scopeState->totalAppendedFrames()) -
                            delayFrames - playheadDecoderFrames;
                    const double rawMs = lagFrames /
                            static_cast<double>(decoderSampleRate) * 1000.0;
                    lagMs = static_cast<int>(std::clamp(rawMs, -9999.0, 9999.0));
                }
            }
        }
    }
    std::lock_guard<std::mutex> lock(visScopeCadenceMutex);

    const int64_t nowNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count();
    const int64_t windowNs = visScopeCadenceWindowStartNs == 0
            ? 0 : nowNs - visScopeCadenceWindowStartNs;
    if (windowNs <= 0) {
        ratesOut[0] = 0;
        ratesOut[1] = 0;
        ratesOut[2] = 0;
        ratesOut[3] = 0;
        ratesOut[4] = 0;
    } else {
        const double scale = 1.0e9 / static_cast<double>(windowNs);
        ratesOut[0] = static_cast<int>(static_cast<double>(visScopeCadenceDraws) * scale + 0.5);
        ratesOut[1] = static_cast<int>(static_cast<double>(visScopeCadencePublishes) * scale + 0.5);
        ratesOut[2] = visScopeCadenceDraws > 0
                ? static_cast<int>((static_cast<double>(visScopeCadenceStaleDraws) *
                                    100.0) / static_cast<double>(visScopeCadenceDraws) + 0.5)
                : 0;
        ratesOut[3] = visScopeCadenceDraws > 0
                ? static_cast<int>((static_cast<double>(visScopeCadenceStaticDraws) *
                                    100.0) / static_cast<double>(visScopeCadenceDraws) + 0.5)
                : 0;
        ratesOut[4] = static_cast<int>(static_cast<double>(visScopeCadenceRewinds) * scale + 0.5);
    }
    ratesOut[5] = lagMs;
    visScopeCadenceDraws = 0;
    visScopeCadenceStaleDraws = 0;
    visScopeCadencePublishes = 0;
    visScopeCadenceLastPubTotal = 0;
    visScopeCadenceStaticDraws = 0;
    visScopeCadenceRewinds = 0;
    visScopeCadenceWindowStartNs = nowNs;
}

int AudioEngine::getCurrentChannelScopeTextCapabilities(const char* name) {
    if (name == nullptr) return -1;
    std::lock_guard<std::mutex> cacheLock(textCapsCacheMutex);
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) {
        return cachedTextCapsDecoderName == name ? cachedTextCaps : -1;
    }
    if (std::string(decoder->getName()) != name) return -1;
    cachedTextCapsDecoderName = name;
    cachedTextCaps = decoder->getCurrentChannelScopeTextCapabilities();
    return cachedTextCaps;
}

namespace {
// Re-express a volume authored in one base in another, via the 0..255 scale
// decoders normalize to; rounding keeps full-scale values exact.
int32_t convertScopeVolume(int32_t value, int fromBase, int toBase) {
    if (value < 0 || fromBase <= 0 || toBase <= 0) return value;
    return std::clamp((value * toBase + fromBase / 2) / fromBase, 0, 255);
}

} // namespace

std::vector<int32_t> AudioEngine::getChannelScopeTextState(int maxChannels) {
    // Non-blocking: text is cosmetic and polled at low rate; returning empty
    // on contention lets callers keep their previous states instead of
    // stalling behind long decoder operations.
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) return {};
    if (decoder->getChannelScopeTextCapabilities() == 0) return {};
    constexpr int kDecoderStride = 10;
    constexpr int kExpandedStride = 30;
    const std::vector<int32_t> flat = decoder->getChannelScopeTextState(maxChannels);
    if (flat.empty() || flat.size() % kDecoderStride != 0) return flat;
    const size_t channels = flat.size() / kDecoderStride;
    std::vector<int32_t> expanded(channels * kExpandedStride, -1);
    for (size_t channel = 0; channel < channels; ++channel) {
        const int32_t* src = flat.data() + channel * kDecoderStride;
        int32_t* dst = expanded.data() + channel * kExpandedStride;
        std::copy_n(src, kDecoderStride, dst);
        // Volume slot keeps the native value; expanded 28/29 carry the
        // provider base and the native value for renderer re-basing.
        dst[29] = src[2];
        const int volumeBase = decoder->getChannelScopeVolumeBase(static_cast<int>(channel));
        dst[28] = volumeBase;
        if (volumeBase == 10 || volumeBase == 16) {
            dst[2] = convertScopeVolume(src[2], 10, volumeBase);
        }
        std::vector<int32_t> chord = decoder->getChannelScopeChordNotes(static_cast<int>(channel));
        std::sort(chord.begin(), chord.end());
        int extra = 0;
        for (const int32_t key : chord) {
            if (extra >= 8 || key == src[1] - 1) continue;
            dst[kDecoderStride + extra] = key + 1;
            ++extra;
        }
        const auto effects =
            decoder->getChannelScopeEffects(static_cast<int>(channel));
        for (size_t i = 0; i < effects.size(); ++i) {
            if (i == 0) {
                dst[3] = effects[i].first;
                dst[4] = effects[i].second;
            } else if (i == 1) {
                dst[5] = effects[i].first;
                dst[6] = effects[i].second;
            } else if (i < 7) {
                dst[18 + (i - 2) * 2] = effects[i].first;
                dst[19 + (i - 2) * 2] = effects[i].second;
            }
        }
    }
    return expanded;
}

std::vector<std::string> AudioEngine::getDecoderToggleChannelNames() {
    const uint64_t serial = decoderSerial.load(std::memory_order_relaxed);
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (lock.owns_lock() && decoder) {
        std::vector<std::string> names = decoder->getToggleChannelNames();
        // A decoder reports names only once its file is loaded, so an empty
        // answer is "ask again", not "this core has none".
        if (names.empty()) return names;
        std::lock_guard<std::mutex> cacheLock(toggleChannelNamesCacheMutex);
        toggleChannelNamesCache = names;
        toggleChannelNamesCacheSerial = serial;
        toggleChannelNamesCacheValid = true;
        return names;
    }
    std::lock_guard<std::mutex> cacheLock(toggleChannelNamesCacheMutex);
    // Seeks bump the serial without changing the channel layout, so a stale
    // name list is still better than an empty one. Decoder installs clear it.
    if (toggleChannelNamesCacheValid) return toggleChannelNamesCache;
    return {};
}

std::vector<uint8_t> AudioEngine::getDecoderToggleChannelAvailability() {
    return getCachedChannelAvailability();
}

void AudioEngine::setDecoderToggleChannelMuted(int channelIndex, bool enabled) {
    std::lock_guard<std::mutex> lock(decoderMutex);
    if (!decoder) return;
    decoder->setToggleChannelMuted(channelIndex, enabled);
    std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
    decoderInfoCache.ints["toggleMute:" + std::to_string(channelIndex)] = enabled ? 1 : 0;
}

bool AudioEngine::getDecoderToggleChannelMuted(int channelIndex) {
    const std::string key = "toggleMute:" + std::to_string(channelIndex);
    return getCachedCoreInt(key.c_str(), [this, channelIndex] {
        return decoder->getToggleChannelMuted(channelIndex) ? 1 : 0;
    }) != 0;
}

void AudioEngine::clearDecoderToggleChannelMutes() {
    std::lock_guard<std::mutex> lock(decoderMutex);
    if (!decoder) return;
    decoder->clearToggleChannelMutes();
    std::lock_guard<std::mutex> cacheLock(decoderInfoCache.mutex);
    for (auto& entry : decoderInfoCache.ints) {
        if (entry.first.rfind("toggleMute:", 0) == 0) entry.second = 0;
    }
}

std::string AudioEngine::getVgmGameName() {
    return getCachedCoreString("getVgmGameName", "gameName");
}

std::string AudioEngine::getVgmSystemName() {
    return getCachedCoreString("getVgmSystemName", "systemName");
}

std::string AudioEngine::getVgmReleaseDate() {
    return getCachedCoreString("getVgmReleaseDate", "releaseDate");
}

std::string AudioEngine::getVgmEncodedBy() {
    return getCachedCoreString("getVgmEncodedBy", "encodedBy");
}

std::string AudioEngine::getVgmNotes() {
    return getCachedCoreString("getVgmNotes", "notes");
}

std::string AudioEngine::getVgmFileVersion() {
    return getCachedCoreString("getVgmFileVersion", "fileVersion");
}

int AudioEngine::getVgmDeviceCount() {
    return getCachedCoreInt("getVgmDeviceCount", "deviceCount", 0);
}

std::string AudioEngine::getVgmUsedChipList() {
    return getCachedCoreString("getVgmUsedChipList", "usedChipList");
}

bool AudioEngine::getVgmHasLoopPoint() {
    return getCachedCoreInt("getVgmHasLoopPoint", "hasLoopPoint", 0) != 0;
}

std::string AudioEngine::getFfmpegCodecName() {
    return getCachedCoreString("getFfmpegCodecName", "codecName");
}

std::string AudioEngine::getFfmpegContainerName() {
    return getCachedCoreString("getFfmpegContainerName", "containerName");
}

std::string AudioEngine::getFfmpegSampleFormatName() {
    return getCachedCoreString("getFfmpegSampleFormatName", "sampleFormatName");
}

std::string AudioEngine::getFfmpegChannelLayoutName() {
    return getCachedCoreString("getFfmpegChannelLayoutName", "channelLayoutName");
}

std::string AudioEngine::getFfmpegEncoderName() {
    return getCachedCoreString("getFfmpegEncoderName", "encoderName");
}

std::string AudioEngine::getGmeSystemName() {
    return getCachedCoreString("getGmeSystemName", "systemName");
}

std::string AudioEngine::getGmeGameName() {
    return getCachedCoreString("getGmeGameName", "gameName");
}

std::string AudioEngine::getGmeCopyright() {
    return getCachedCoreString("getGmeCopyright", "copyright");
}

std::string AudioEngine::getGmeComment() {
    return getCachedCoreString("getGmeComment", "comment");
}

std::string AudioEngine::getGmeDumper() {
    return getCachedCoreString("getGmeDumper", "dumper");
}

int AudioEngine::getGmeTrackCount() {
    return getCachedCoreInt("getGmeTrackCount", "trackCount", 0);
}

int AudioEngine::getGmeVoiceCount() {
    return getCachedCoreInt("getGmeVoiceCount", "voiceCount", 0);
}

bool AudioEngine::getGmeHasLoopPoint() {
    return getCachedCoreInt("getGmeHasLoopPoint", "hasLoopPoint", 0) != 0;
}

int AudioEngine::getGmeLoopStartMs() {
    return getCachedCoreInt("getGmeLoopStartMs", "loopStartMs", -1);
}

int AudioEngine::getGmeLoopLengthMs() {
    return getCachedCoreInt("getGmeLoopLengthMs", "loopLengthMs", -1);
}

std::string AudioEngine::getLazyUsf2GameName() {
    return getCachedCoreString("getLazyUsf2GameName", "gameName");
}

std::string AudioEngine::getLazyUsf2Copyright() {
    return getCachedCoreString("getLazyUsf2Copyright", "copyright");
}

std::string AudioEngine::getLazyUsf2Year() {
    return getCachedCoreString("getLazyUsf2Year", "year");
}

std::string AudioEngine::getLazyUsf2UsfBy() {
    return getCachedCoreString("getLazyUsf2UsfBy", "usfBy");
}

std::string AudioEngine::getLazyUsf2LengthTag() {
    return getCachedCoreString("getLazyUsf2LengthTag", "lengthTag");
}

std::string AudioEngine::getLazyUsf2FadeTag() {
    return getCachedCoreString("getLazyUsf2FadeTag", "fadeTag");
}

bool AudioEngine::getLazyUsf2EnableCompare() {
    return getCachedCoreInt("getLazyUsf2EnableCompare", "enableCompare", 0) != 0;
}

bool AudioEngine::getLazyUsf2EnableFifoFull() {
    return getCachedCoreInt("getLazyUsf2EnableFifoFull", "enableFifoFull", 0) != 0;
}

std::string AudioEngine::getVio2sfGameName() {
    return getCachedCoreString("getVio2sfGameName", "gameName");
}

std::string AudioEngine::getVio2sfCopyright() {
    return getCachedCoreString("getVio2sfCopyright", "copyright");
}

std::string AudioEngine::getVio2sfYear() {
    return getCachedCoreString("getVio2sfYear", "year");
}

std::string AudioEngine::getVio2sfComment() {
    return getCachedCoreString("getVio2sfComment", "comment");
}

std::string AudioEngine::getVio2sfLengthTag() {
    return getCachedCoreString("getVio2sfLengthTag", "lengthTag");
}

std::string AudioEngine::getVio2sfFadeTag() {
    return getCachedCoreString("getVio2sfFadeTag", "fadeTag");
}

std::string AudioEngine::getLibupseGameName() {
    return getCachedCoreString("getLibupseGameName", "gameName");
}

std::string AudioEngine::getLibupseCopyright() {
    return getCachedCoreString("getLibupseCopyright", "copyright");
}

std::string AudioEngine::getLibupseYear() {
    return getCachedCoreString("getLibupseYear", "year");
}

std::string AudioEngine::getLibupseComment() {
    return getCachedCoreString("getLibupseComment", "comment");
}

std::string AudioEngine::getLibupseLengthTag() {
    return getCachedCoreString("getLibupseLengthTag", "lengthTag");
}

std::string AudioEngine::getLibupseFadeTag() {
    return getCachedCoreString("getLibupseFadeTag", "fadeTag");
}

std::string AudioEngine::getViogsfGameName() {
    return getCachedCoreString("getViogsfGameName", "gameName");
}

std::string AudioEngine::getViogsfCopyright() {
    return getCachedCoreString("getViogsfCopyright", "copyright");
}

std::string AudioEngine::getViogsfYear() {
    return getCachedCoreString("getViogsfYear", "year");
}

std::string AudioEngine::getViogsfComment() {
    return getCachedCoreString("getViogsfComment", "comment");
}

std::string AudioEngine::getViogsfLengthTag() {
    return getCachedCoreString("getViogsfLengthTag", "lengthTag");
}

std::string AudioEngine::getViogsfFadeTag() {
    return getCachedCoreString("getViogsfFadeTag", "fadeTag");
}

std::string AudioEngine::getNezplugppCopyright() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppCopyright;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppCopyright;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataNezplugppCopyright;
}

std::string AudioEngine::getNezplugppDetail() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppDetail;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppDetail;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataNezplugppDetail;
}

std::string AudioEngine::getNezplugppFormat() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppFormat;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppFormat;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataNezplugppFormat;
}

std::string AudioEngine::getNezplugppSongVoices() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppSongVoices;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppSongVoices;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataNezplugppSongVoices;
}

std::string AudioEngine::getNezplugppSubtuneInfo() {
    if (!metadataCacheDirty.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppSubtuneInfo;
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataNezplugppSubtuneInfo;
    }
    if (!decoder) {
        return "";
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataNezplugppSubtuneInfo;
}

std::string AudioEngine::getSidFormatName() {
    return getCachedCoreString("getSidFormatName", "sidFormatName");
}

std::string AudioEngine::getSidClockName() {
    return getCachedCoreString("getSidClockName", "sidClockName");
}

std::string AudioEngine::getSidSpeedName() {
    return getCachedCoreString("getSidSpeedName", "sidSpeedName");
}

std::string AudioEngine::getSidCompatibilityName() {
    return getCachedCoreString("getSidCompatibilityName", "sidCompatibilityName");
}

std::string AudioEngine::getSidBackendName() {
    return getCachedCoreString("getSidBackendName", "sidBackendName");
}

int AudioEngine::getSidChipCount() {
    return getCachedCoreInt("getSidChipCount", "sidChipCount", 0);
}

std::string AudioEngine::getSidModelSummary() {
    return getCachedCoreString("getSidModelSummary", "sidModelSummary");
}

std::string AudioEngine::getSidCurrentModelSummary() {
    return getCachedCoreString("getSidCurrentModelSummary", "sidCurrentModelSummary");
}

std::string AudioEngine::getSidBaseAddressSummary() {
    return getCachedCoreString("getSidBaseAddressSummary", "sidBaseAddressSummary");
}

std::string AudioEngine::getSidCommentSummary() {
    return getCachedCoreString("getSidCommentSummary", "sidCommentSummary");
}

std::string AudioEngine::getSc68FormatName() {
    return getCachedCoreString("getSc68FormatName", "formatName");
}

std::string AudioEngine::getSc68HardwareName() {
    return getCachedCoreString("getSc68HardwareName", "hardwareName");
}

std::string AudioEngine::getSc68PlatformName() {
    return getCachedCoreString("getSc68PlatformName", "platformName");
}

std::string AudioEngine::getSc68ReplayName() {
    return getCachedCoreString("getSc68ReplayName", "replayName");
}

int AudioEngine::getSc68ReplayRateHz() {
    return getCachedCoreInt("getSc68ReplayRateHz", "replayRateHz", 0);
}

int AudioEngine::getSc68TrackCount() {
    return getCachedCoreInt("getSc68TrackCount", "trackCount", 0);
}

std::string AudioEngine::getSc68AlbumName() {
    return getCachedCoreString("getSc68AlbumName", "albumName");
}

std::string AudioEngine::getSc68Year() {
    return getCachedCoreString("getSc68Year", "year");
}

std::string AudioEngine::getSc68Ripper() {
    return getCachedCoreString("getSc68Ripper", "ripper");
}

std::string AudioEngine::getSc68Converter() {
    return getCachedCoreString("getSc68Converter", "converter");
}

std::string AudioEngine::getSc68Timer() {
    return getCachedCoreString("getSc68Timer", "timer");
}

bool AudioEngine::getSc68CanAsid() {
    return getCachedCoreInt("getSc68CanAsid", "canAsid", 0) != 0;
}

bool AudioEngine::getSc68UsesYm() {
    return getCachedCoreInt("getSc68UsesYm", "usesYm", 0) != 0;
}

bool AudioEngine::getSc68UsesSte() {
    return getCachedCoreInt("getSc68UsesSte", "usesSte", 0) != 0;
}

bool AudioEngine::getSc68UsesAmiga() {
    return getCachedCoreInt("getSc68UsesAmiga", "usesAmiga", 0) != 0;
}

std::string AudioEngine::getAdplugDescription() {
    return getCachedCoreString("getAdplugDescription", "description");
}

int AudioEngine::getAdplugPatternCount() {
    return getCachedCoreInt("getAdplugPatternCount", "patternCount", 0);
}

int AudioEngine::getAdplugCurrentPattern() {
    return getCachedCoreInt("getAdplugCurrentPattern", "currentPattern", 0);
}

int AudioEngine::getAdplugOrderCount() {
    return getCachedCoreInt("getAdplugOrderCount", "orderCount", 0);
}

int AudioEngine::getAdplugCurrentOrder() {
    return getCachedCoreInt("getAdplugCurrentOrder", "currentOrder", 0);
}

int AudioEngine::getAdplugCurrentRow() {
    return getCachedCoreInt("getAdplugCurrentRow", "currentRow", 0);
}

int AudioEngine::getAdplugCurrentSpeed() {
    return getCachedCoreInt("getAdplugCurrentSpeed", "currentSpeed", 0);
}

int AudioEngine::getAdplugInstrumentCount() {
    return getCachedCoreInt("getAdplugInstrumentCount", "instrumentCount", 0);
}

std::string AudioEngine::getAdplugInstrumentNames() {
    return getCachedCoreString("getAdplugInstrumentNames", "instrumentNames");
}

std::string AudioEngine::getHivelyFormatName() {
    return getCachedCoreString("getHivelyFormatName", "formatName");
}

int AudioEngine::getHivelyFormatVersion() {
    return getCachedCoreInt("getHivelyFormatVersion", "formatVersion", 0);
}

int AudioEngine::getHivelyPositionCount() {
    return getCachedCoreInt("getHivelyPositionCount", "positionCount", 0);
}

int AudioEngine::getHivelyRestartPosition() {
    return getCachedCoreInt("getHivelyRestartPosition", "restartPosition", -1);
}

int AudioEngine::getHivelyTrackLengthRows() {
    return getCachedCoreInt("getHivelyTrackLengthRows", "trackLengthRows", 0);
}

int AudioEngine::getHivelyTrackCount() {
    return getCachedCoreInt("getHivelyTrackCount", "trackCount", 0);
}

int AudioEngine::getHivelyInstrumentCount() {
    return getCachedCoreInt("getHivelyInstrumentCount", "instrumentCount", 0);
}

int AudioEngine::getHivelySpeedMultiplier() {
    return getCachedCoreInt("getHivelySpeedMultiplier", "speedMultiplier", 0);
}

int AudioEngine::getHivelyCurrentPosition() {
    return getCachedCoreInt("getHivelyCurrentPosition", "currentPosition", -1);
}

int AudioEngine::getHivelyCurrentRow() {
    return getCachedCoreInt("getHivelyCurrentRow", "currentRow", -1);
}

int AudioEngine::getHivelyCurrentTempo() {
    return getCachedCoreInt("getHivelyCurrentTempo", "currentTempo", 0);
}

int AudioEngine::getHivelyMixGainPercent() {
    return getCachedCoreInt("getHivelyMixGainPercent", "mixGainPercent", 0);
}

std::string AudioEngine::getHivelyInstrumentNames() {
    return getCachedCoreString("getHivelyInstrumentNames", "instrumentNames");
}

std::string AudioEngine::getKlystrackFormatName() {
    return getCachedCoreString("getKlystrackFormatName", "formatName");
}

int AudioEngine::getKlystrackTrackCount() {
    return getCachedCoreInt("getKlystrackTrackCount", "trackCount", 0);
}

int AudioEngine::getKlystrackInstrumentCount() {
    return getCachedCoreInt("getKlystrackInstrumentCount", "instrumentCount", 0);
}

int AudioEngine::getKlystrackSongLengthRows() {
    return getCachedCoreInt("getKlystrackSongLengthRows", "songLengthRows", 0);
}

int AudioEngine::getKlystrackCurrentRow() {
    return getCachedCoreInt("getKlystrackCurrentRow", "currentRow", -1);
}

std::string AudioEngine::getKlystrackInstrumentNames() {
    return getCachedCoreString("getKlystrackInstrumentNames", "instrumentNames");
}

std::string AudioEngine::getDnfamitrackerInstrumentNames() {
    return getCachedCoreString("getDnfamitrackerInstrumentNames", "instrumentNames");
}

std::string AudioEngine::getDnfamitrackerSampleNames() {
    return getCachedCoreString("getDnfamitrackerSampleNames", "sampleNames");
}

std::string AudioEngine::getDnfamitrackerFormatName() {
    return getCachedCoreString("getDnfamitrackerFormatName", "formatName");
}

std::string AudioEngine::getDnfamitrackerSystemName() {
    return getCachedCoreString("getDnfamitrackerSystemName", "systemName");
}

std::string AudioEngine::getDnfamitrackerExpansionChips() {
    return getCachedCoreString("getDnfamitrackerExpansionChips", "expansionChips");
}

std::string AudioEngine::getDnfamitrackerCurrentSongTitle() {
    return getCachedCoreString("getDnfamitrackerCurrentSongTitle", "currentSongTitle");
}

int AudioEngine::getDnfamitrackerSongChannelCount() {
    return getCachedCoreInt("getDnfamitrackerSongChannelCount", "songChannelCount", 0);
}

int AudioEngine::getDnfamitrackerSongCount() {
    return getCachedCoreInt("getDnfamitrackerSongCount", "songCount", 0);
}

int AudioEngine::getDnfamitrackerFrameCount() {
    return getCachedCoreInt("getDnfamitrackerFrameCount", "frameCount", 0);
}

int AudioEngine::getDnfamitrackerRowsPerPattern() {
    return getCachedCoreInt("getDnfamitrackerRowsPerPattern", "rowsPerPattern", 0);
}

int AudioEngine::getDnfamitrackerSongSpeed() {
    return getCachedCoreInt("getDnfamitrackerSongSpeed", "songSpeed", 0);
}

int AudioEngine::getDnfamitrackerSongTempo() {
    return getCachedCoreInt("getDnfamitrackerSongTempo", "songTempo", 0);
}

int AudioEngine::getDnfamitrackerCurrentFrame() {
    return getCachedCoreInt("getDnfamitrackerCurrentFrame", "currentFrame", -1);
}

int AudioEngine::getDnfamitrackerCurrentRow() {
    return getCachedCoreInt("getDnfamitrackerCurrentRow", "currentRow", -1);
}

std::string AudioEngine::getFurnaceInstrumentNames() {
    return getCachedCoreString("getFurnaceInstrumentNames", "instrumentNames");
}

std::string AudioEngine::getFurnaceSampleNames() {
    return getCachedCoreString("getFurnaceSampleNames", "sampleNames");
}

std::string AudioEngine::getFurnaceFormatName() {
    return getCachedCoreString("getFurnaceFormatName", "formatName");
}

int AudioEngine::getFurnaceSongVersion() {
    return getCachedCoreInt("getFurnaceSongVersion", "songVersion", 0);
}

std::string AudioEngine::getFurnaceSystemName() {
    return getCachedCoreString("getFurnaceSystemName", "systemName");
}

std::string AudioEngine::getFurnaceSystemNames() {
    return getCachedCoreString("getFurnaceSystemNames", "systemNames");
}

int AudioEngine::getFurnaceSystemCount() {
    return getCachedCoreInt("getFurnaceSystemCount", "systemCount", 0);
}

int AudioEngine::getFurnaceSongChannelCount() {
    return getCachedCoreInt("getFurnaceSongChannelCount", "songChannelCount", 0);
}

int AudioEngine::getFurnaceInstrumentCount() {
    return getCachedCoreInt("getFurnaceInstrumentCount", "instrumentCount", 0);
}

int AudioEngine::getFurnaceWavetableCount() {
    return getCachedCoreInt("getFurnaceWavetableCount", "wavetableCount", 0);
}

int AudioEngine::getFurnaceSampleCount() {
    return getCachedCoreInt("getFurnaceSampleCount", "sampleCount", 0);
}

int AudioEngine::getFurnaceOrderCount() {
    return getCachedCoreInt("getFurnaceOrderCount", "orderCount", 0);
}

int AudioEngine::getFurnaceRowsPerPattern() {
    return getCachedCoreInt("getFurnaceRowsPerPattern", "rowsPerPattern", 0);
}

int AudioEngine::getFurnaceCurrentOrder() {
    return getCachedCoreInt("getFurnaceCurrentOrder", "currentOrder", -1);
}

int AudioEngine::getFurnaceCurrentRow() {
    return getCachedCoreInt("getFurnaceCurrentRow", "currentRow", -1);
}

int AudioEngine::getFurnaceCurrentTick() {
    return getCachedCoreInt("getFurnaceCurrentTick", "currentTick", -1);
}

int AudioEngine::getFurnaceCurrentSpeed() {
    return getCachedCoreInt("getFurnaceCurrentSpeed", "currentSpeed", 0);
}

int AudioEngine::getFurnaceGrooveLength() {
    return getCachedCoreInt("getFurnaceGrooveLength", "grooveLength", 0);
}

float AudioEngine::getFurnaceCurrentHz() {
    return getCachedCoreFloat("getFurnaceCurrentHz", "currentHz", 0.0f);
}

std::string AudioEngine::getUadeFormatName() {
    return getCachedCoreString("getUadeFormatName", "formatName");
}

std::string AudioEngine::getUadeModuleName() {
    return getCachedCoreString("getUadeModuleName", "moduleName");
}

std::string AudioEngine::getUadePlayerName() {
    return getCachedCoreString("getUadePlayerName", "playerName");
}

std::string AudioEngine::getUadeModuleFileName() {
    return getCachedCoreString("getUadeModuleFileName", "moduleFileName");
}

std::string AudioEngine::getUadePlayerFileName() {
    return getCachedCoreString("getUadePlayerFileName", "playerFileName");
}

std::string AudioEngine::getUadeModuleMd5() {
    return getCachedCoreString("getUadeModuleMd5", "moduleMd5");
}

std::string AudioEngine::getUadeDetectionExtension() {
    return getCachedCoreString("getUadeDetectionExtension", "detectionExtension");
}

std::string AudioEngine::getUadeDetectedFormatName() {
    return getCachedCoreString("getUadeDetectedFormatName", "detectedFormatName");
}

std::string AudioEngine::getUadeDetectedFormatVersion() {
    return getCachedCoreString("getUadeDetectedFormatVersion", "detectedFormatVersion");
}

bool AudioEngine::getUadeDetectionByContent() {
    return getCachedCoreInt("getUadeDetectionByContent", "detectionByContent", 0) != 0;
}

bool AudioEngine::getUadeDetectionIsCustom() {
    return getCachedCoreInt("getUadeDetectionIsCustom", "detectionIsCustom", 0) != 0;
}

int AudioEngine::getUadeSubsongMin() {
    return getCachedCoreInt("getUadeSubsongMin", "subsongMin", 0);
}

int AudioEngine::getUadeSubsongMax() {
    return getCachedCoreInt("getUadeSubsongMax", "subsongMax", 0);
}

int AudioEngine::getUadeSubsongDefault() {
    return getCachedCoreInt("getUadeSubsongDefault", "subsongDefault", 0);
}

int AudioEngine::getUadeCurrentSubsong() {
    return getCachedCoreInt("getUadeCurrentSubsong", "currentSubsong", 0);
}

int64_t AudioEngine::getUadeModuleBytes() {
    return getCachedCoreInt64("getUadeModuleBytes", "moduleBytes", 0);
}

int64_t AudioEngine::getUadeSongBytes() {
    return getCachedCoreInt64("getUadeSongBytes", "songBytes", 0);
}

int64_t AudioEngine::getUadeSubsongBytes() {
    return getCachedCoreInt64("getUadeSubsongBytes", "subsongBytes", 0);
}
