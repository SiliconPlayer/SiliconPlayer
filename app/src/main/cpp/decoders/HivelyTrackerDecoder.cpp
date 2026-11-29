#include "HivelyTrackerDecoder.h"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <filesystem>

extern "C" {
#include <hivelytracker/hvl_replay.h>
void hvl_play_irq(struct hvl_tune* ht);
void hvl_mixchunk(struct hvl_tune* ht, uint32 samples, int8* buf1, int8* buf2, int32 bufmod);
#if defined(__GNUC__)
__attribute__((weak))
#endif
int hvl_GetChannelScopeSamples(const struct hvl_tune* ht, float* scope, int samples_per_channel, int n_channels);
#if defined(__GNUC__)
__attribute__((weak))
#endif
int hvl_GetChannelPatternState(const struct hvl_tune* ht, int* state, int stride, int n_channels);
}

namespace {
constexpr int kChannelScopeTextStride = 10;
constexpr int kHivelyPatternStateStride = 8;
constexpr int kChannelScopeTextFlagActive = 1 << 0;
constexpr int kChannelScopeTextFlagAmigaLeft = 1 << 1;
constexpr int kChannelScopeTextFlagAmigaRight = 1 << 2;
constexpr int kHivelyEffectCodeSentinel = 0x100;

std::string copyFixedString(const char* value, std::size_t maxLen) {
    if (!value || maxLen == 0) {
        return {};
    }
    std::size_t len = 0;
    while (len < maxLen && value[len] != '\0') {
        ++len;
    }
    return std::string(value, len);
}

int normalizeRepeatMode(int mode) {
    if (mode < 0 || mode > 3) return 0;
    return mode;
}

int clampSampleRate(int sampleRateHz) {
    return std::clamp(sampleRateHz, 8000, 192000);
}

int parseIntOptionString(const char* value, int fallback) {
    if (!value) return fallback;
    char* end = nullptr;
    const long parsed = std::strtol(value, &end, 10);
    if (end == value || (end && *end != '\0')) {
        return fallback;
    }
    return static_cast<int>(parsed);
}

int normalizePanningMode(int mode) {
    return std::clamp(mode, -1, 4);
}

int normalizeMixGainPercent(int percent) {
    if (percent < 0) {
        return -1;
    }
    return std::clamp(percent, 25, 300);
}

int panningLeftIndexForMode(int mode) {
    static constexpr int kLeftIndices[5] = {128, 96, 64, 32, 0};
    return kLeftIndices[std::clamp(mode, 0, 4)];
}

int panningRightIndexForMode(int mode) {
    static constexpr int kRightIndices[5] = {128, 160, 193, 225, 255};
    return kRightIndices[std::clamp(mode, 0, 4)];
}

uint32 panMultiplierLeft(int panIndex) {
    constexpr double kHalfPi = 1.5707963267948966;
    const double t = std::clamp(panIndex, 0, 255) / 256.0;
    return static_cast<uint32>(std::llround(std::cos(t * kHalfPi) * 255.0));
}

uint32 panMultiplierRight(int panIndex) {
    constexpr double kHalfPi = 1.5707963267948966;
    const double t = std::clamp(panIndex, 0, 255) / 256.0;
    return static_cast<uint32>(std::llround(std::sin(t * kHalfPi) * 255.0));
}

std::string lowercase(std::string value) {
    std::transform(value.begin(), value.end(), value.begin(), [](unsigned char ch) {
        return static_cast<char>(std::tolower(ch));
    });
    return value;
}

bool isAmigaLeftChannel(int channel) {
    const int mod4 = channel & 3;
    return mod4 == 0 || mod4 == 3;
}
}

HivelyTrackerDecoder::HivelyTrackerDecoder()
    : channelScopeState(std::make_shared<ChannelScopeSharedState>()) {}

HivelyTrackerDecoder::~HivelyTrackerDecoder() {
    close();
}

bool HivelyTrackerDecoder::open(const char* path) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeInternalLocked();

    if (!path || path[0] == '\0') {
        return false;
    }

    hvl_InitReplayer();

    sourcePath = path;
    tune = hvl_LoadTune(
            sourcePath.c_str(),
            static_cast<uint32>(clampSampleRate(requestedSampleRateHz)),
            static_cast<uint32>((optionPanningMode >= 0) ? optionPanningMode : 2));
    if (!tune) {
        closeInternalLocked();
        return false;
    }

    sampleRateHz = std::max(8000, static_cast<int>(tune->ht_Frequency));
    displayChannels = std::clamp(static_cast<int>(tune->ht_Channels), 1, MAX_CHANNELS);
    subtuneCount = std::max(1, static_cast<int>(tune->ht_SubsongNr) + 1);
    currentSubtuneIndex = std::clamp(static_cast<int>(tune->ht_SongNum), 0, subtuneCount - 1);
    if (tune->ht_mixgain <= 0) {
        // Some files can surface zero gain through loader/header oddities.
        tune->ht_mixgain = (76 * 256) / 100;
    }
    loadedTuneMixGain = tune->ht_mixgain;
    if (!hvl_InitSubsong(tune, static_cast<uint32>(currentSubtuneIndex))) {
        closeInternalLocked();
        return false;
    }
    applyMixGainLocked();
    applyStereoPanningLocked();
    syncToggleChannelsLocked();
    applyToggleMutesLocked();

    const std::string extension = lowercase(std::filesystem::path(sourcePath).extension().string());
    if (extension == ".ahx") {
        formatName = "AHX";
        formatVersion = 0;
    } else if (extension == ".hvl") {
        formatName = "HVL";
        formatVersion = std::max(0, static_cast<int>(tune->ht_Version));
    } else {
        formatName = "AHX/HVL";
        formatVersion = 0;
    }

    title = copyFixedString(tune->ht_Name, sizeof(tune->ht_Name));
    if (title.empty()) {
        title = std::filesystem::path(sourcePath).stem().string();
    }
    artist.clear();
    composer.clear();
    genre = "AHX/HVL";

    stopAfterPendingDrain = false;
    pendingInterleaved.clear();
    pendingReadOffset = 0;
    playbackPositionSeconds = 0.0;
    decodeInterleavedScratch.clear();
    channelScopeSourceSerial = 0;
    if (channelScopeState) {
        channelScopeState->clear();
    }
    subtuneDurationSeconds.assign(static_cast<size_t>(subtuneCount), 0.0);
    subtuneDurationKnown.assign(static_cast<size_t>(subtuneCount), 0u);
    subtuneDurationReliable.assign(static_cast<size_t>(subtuneCount), 0u);
    // Analysis reloads and decodes whole tracks; run it here, never on
    // the metadata poll path.
    for (int i = 0; i < subtuneCount; ++i) {
        analyzeSubtuneDurationLocked(i);
    }
    updateCurrentDurationFromCacheLocked();
    return true;
}

void HivelyTrackerDecoder::closeInternalLocked() {
    if (tune) {
        hvl_FreeTune(tune);
        tune = nullptr;
    }
    sourcePath.clear();
    title.clear();
    artist.clear();
    composer.clear();
    genre.clear();
    formatName.clear();
    formatVersion = 0;
    sampleRateHz = 44100;
    channels = 2;
    displayChannels = 2;
    subtuneCount = 1;
    currentSubtuneIndex = 0;
    loadedTuneMixGain = 0;
    durationSeconds = 0.0;
    durationReliable.store(false);
    stopAfterPendingDrain = false;
    pendingInterleaved.clear();
    pendingReadOffset = 0;
    playbackPositionSeconds = 0.0;
    decodeInterleavedScratch.clear();
    subtuneDurationSeconds.clear();
    subtuneDurationKnown.clear();
    subtuneDurationReliable.clear();
    toggleChannelNames.clear();
    toggleChannelMuted.clear();
    channelScopeSourceSerial = 0;
    if (channelScopeState) {
        channelScopeState->clear();
    }
}

void HivelyTrackerDecoder::close() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeInternalLocked();
}

int HivelyTrackerDecoder::getFrameSamplesPerDecodeLocked() const {
    return std::max(1, sampleRateHz / 50);
}

bool HivelyTrackerDecoder::decodeFrameIntoPendingLocked() {
    if (!tune) {
        return false;
    }

    const int frameSamples = getFrameSamplesPerDecodeLocked();
    const int sampleCount = frameSamples * channels;
    if (static_cast<int>(decodeInterleavedScratch.size()) < sampleCount) {
        decodeInterleavedScratch.resize(sampleCount);
    }
    std::fill_n(decodeInterleavedScratch.data(), sampleCount, static_cast<int16_t>(0));

    const bool songEndBefore = tune->ht_SongEndReached != 0;
    int8* bufLeft = reinterpret_cast<int8*>(decodeInterleavedScratch.data());
    int8* bufRight = bufLeft + static_cast<int32>(sizeof(int16_t));
    const int32 bufferStride = static_cast<int32>(sizeof(int16_t) * channels);
    const uint32 loopCount = std::max<uint32>(1u, static_cast<uint32>(tune->ht_SpeedMultiplier));
    const uint32 samplesPerLoop = static_cast<uint32>(frameSamples) / loopCount;
    for (uint32 loop = 0; loop < loopCount; ++loop) {
        hvl_play_irq(tune);
        applyToggleMutesLocked();
        hvl_mixchunk(tune, samplesPerLoop, bufLeft, bufRight, bufferStride);
        bufLeft += static_cast<int32>(samplesPerLoop * static_cast<uint32>(bufferStride));
        bufRight += static_cast<int32>(samplesPerLoop * static_cast<uint32>(bufferStride));
    }
    const bool songEndAfter = tune->ht_SongEndReached != 0;

    pendingInterleaved.resize(static_cast<std::size_t>(frameSamples * channels));
    pendingReadOffset = 0;
    for (int i = 0; i < frameSamples; ++i) {
        const int16_t left = decodeInterleavedScratch[static_cast<std::size_t>(i * 2)];
        const int16_t right = decodeInterleavedScratch[static_cast<std::size_t>(i * 2 + 1)];
        pendingInterleaved[static_cast<std::size_t>(i * 2)] =
                static_cast<float>(left) / 32768.0f;
        pendingInterleaved[static_cast<std::size_t>(i * 2 + 1)] =
                static_cast<float>(right) / 32768.0f;
    }

    if (!songEndBefore &&
        songEndAfter &&
        repeatMode.load() == 0 &&
        !durationReliable.load()) {
        stopAfterPendingDrain = true;
    }
    captureChannelScopeSnapshotLocked();
    return true;
}

void HivelyTrackerDecoder::captureChannelScopeSnapshotLocked() {
    if (!tune || !channelScopeState || hvl_GetChannelScopeSamples == nullptr) {
        return;
    }
    const int totalChannels = std::clamp(static_cast<int>(tune->ht_Channels), 0, MAX_CHANNELS);
    if (totalChannels <= 0) {
        channelScopeState->clear();
        return;
    }

    std::vector<float> raw(
            static_cast<size_t>(totalChannels) * ChannelScopeSharedState::kMaxSamples,
            0.0f
    );
    const int capturedChannels = std::max(
            0,
            hvl_GetChannelScopeSamples(
                    tune,
                    raw.data(),
                    ChannelScopeSharedState::kMaxSamples,
                    totalChannels
            )
    );
    if (capturedChannels <= 0) {
        return;
    }
    raw.resize(static_cast<size_t>(capturedChannels) * ChannelScopeSharedState::kMaxSamples);

    std::vector<float> vu(static_cast<size_t>(capturedChannels), 0.0f);
    const int trailingSamples = std::clamp(sampleRateHz / 50, 64, 1024);
    for (int channel = 0; channel < capturedChannels; ++channel) {
        const size_t channelOffset =
                static_cast<size_t>(channel) * ChannelScopeSharedState::kMaxSamples;
        const int start = std::max(0, ChannelScopeSharedState::kMaxSamples - trailingSamples);
        float peak = 0.0f;
        for (int sample = start; sample < ChannelScopeSharedState::kMaxSamples; ++sample) {
            peak = std::max(
                    peak,
                    std::abs(raw[channelOffset + static_cast<size_t>(sample)])
            );
        }
        vu[static_cast<size_t>(channel)] = std::clamp(peak, 0.0f, 1.0f);
    }

    channelScopeState->publish(raw, vu, capturedChannels, ++channelScopeSourceSerial);
}

bool HivelyTrackerDecoder::resetToSubtuneStartLocked() {
    if (!tune) return false;
    if (!hvl_InitSubsong(tune, static_cast<uint32>(currentSubtuneIndex))) {
        return false;
    }
    applyMixGainLocked();
    applyStereoPanningLocked();
    stopAfterPendingDrain = false;
    pendingInterleaved.clear();
    pendingReadOffset = 0;
    playbackPositionSeconds = 0.0;
    channelScopeSourceSerial = 0;
    if (channelScopeState) {
        channelScopeState->clear();
    }
    return true;
}

bool HivelyTrackerDecoder::analyzeSubtuneDurationLocked(int index) {
    if (index < 0 || index >= subtuneCount) {
        return false;
    }
    const size_t cacheIndex = static_cast<size_t>(index);
    if (cacheIndex < subtuneDurationKnown.size() && subtuneDurationKnown[cacheIndex] != 0u) {
        return subtuneDurationReliable[cacheIndex] != 0u;
    }
    if (sourcePath.empty()) {
        return false;
    }

    hvl_InitReplayer();
    hvl_tune* analysisTune = hvl_LoadTune(
            sourcePath.c_str(),
            static_cast<uint32>(sampleRateHz),
            static_cast<uint32>((optionPanningMode >= 0) ? optionPanningMode : 2)
    );
    if (!analysisTune) {
        if (cacheIndex < subtuneDurationKnown.size()) {
            subtuneDurationKnown[cacheIndex] = 1u;
            subtuneDurationReliable[cacheIndex] = 0u;
            subtuneDurationSeconds[cacheIndex] = 0.0;
        }
        return false;
    }

    if (!hvl_InitSubsong(analysisTune, static_cast<uint32>(index))) {
        hvl_FreeTune(analysisTune);
        if (cacheIndex < subtuneDurationKnown.size()) {
            subtuneDurationKnown[cacheIndex] = 1u;
            subtuneDurationReliable[cacheIndex] = 0u;
            subtuneDurationSeconds[cacheIndex] = 0.0;
        }
        return false;
    }

    const int analysisRate = std::max(8000, static_cast<int>(analysisTune->ht_Frequency));
    const int frameSamples = std::max(1, analysisRate / 50);
    std::vector<int16_t> scratch(static_cast<size_t>(frameSamples * 2));
    int8* scratchBytes = reinterpret_cast<int8*>(scratch.data());
    const int64_t maxFramesToAnalyze = static_cast<int64_t>(analysisRate) * 60 * 30; // 30 minutes cap.
    int64_t decodedFrames = 0;
    bool reachedSongEnd = false;

    while (decodedFrames < maxFramesToAnalyze) {
        if (analysisTune->ht_SongEndReached != 0) {
            reachedSongEnd = true;
            break;
        }
        hvl_DecodeFrame(
                analysisTune,
                scratchBytes,
                scratchBytes + static_cast<int32>(sizeof(int16_t)),
                static_cast<int32>(sizeof(int16_t) * 2)
        );
        decodedFrames += frameSamples;
    }

    hvl_FreeTune(analysisTune);

    if (cacheIndex < subtuneDurationKnown.size()) {
        subtuneDurationKnown[cacheIndex] = 1u;
        subtuneDurationReliable[cacheIndex] = reachedSongEnd ? 1u : 0u;
        subtuneDurationSeconds[cacheIndex] = reachedSongEnd
                ? static_cast<double>(decodedFrames) / static_cast<double>(analysisRate)
                : 0.0;
    }

    return reachedSongEnd;
}

void HivelyTrackerDecoder::updateCurrentDurationFromCacheLocked() {
    if (currentSubtuneIndex < 0 || currentSubtuneIndex >= subtuneCount) {
        durationSeconds = 0.0;
        durationReliable.store(false);
        return;
    }
    const size_t cacheIndex = static_cast<size_t>(currentSubtuneIndex);
    if (cacheIndex >= subtuneDurationKnown.size() || subtuneDurationKnown[cacheIndex] == 0u) {
        durationSeconds = 0.0;
        durationReliable.store(false);
        return;
    }
    const bool reliable = subtuneDurationReliable[cacheIndex] != 0u;
    durationSeconds = reliable ? subtuneDurationSeconds[cacheIndex] : 0.0;
    durationReliable.store(reliable);
}

int HivelyTrackerDecoder::read(float* buffer, int numFrames) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune || !buffer || numFrames <= 0) {
        return 0;
    }

    int framesTarget = numFrames;
    const int mode = repeatMode.load();
    const bool hasReliableDuration = durationReliable.load() && durationSeconds > 0.0;
    if (hasReliableDuration && mode != 2) {
        const int64_t durationFrames = static_cast<int64_t>(
                std::llround(durationSeconds * static_cast<double>(sampleRateHz))
        );
        const int64_t playedFrames = static_cast<int64_t>(
                std::llround(playbackPositionSeconds * static_cast<double>(sampleRateHz))
        );
        const int64_t remainingFrames = durationFrames - playedFrames;
        if (remainingFrames <= 0) {
            return 0;
        }
        framesTarget = static_cast<int>(std::min<int64_t>(framesTarget, remainingFrames));
    }

    int framesWritten = 0;
    while (framesWritten < framesTarget) {
        if (pendingReadOffset >= pendingInterleaved.size()) {
            pendingInterleaved.clear();
            pendingReadOffset = 0;
            if (stopAfterPendingDrain) {
                break;
            }
            const int previousPosition = tune->ht_PosNr;
            const bool songEndBefore = tune->ht_SongEndReached != 0;
            if (!decodeFrameIntoPendingLocked()) {
                break;
            }
            const bool songEndAfter = tune->ht_SongEndReached != 0;
            if (mode == 2 &&
                (tune->ht_PosNr < previousPosition ||
                 (!songEndBefore && songEndAfter && tune->ht_Tempo > 0))) {
                notifyLoopPointWrap();
            }
        }

        const std::size_t availableSamples = pendingInterleaved.size() - pendingReadOffset;
        const int availableFrames = static_cast<int>(availableSamples / channels);
        if (availableFrames <= 0) {
            break;
        }

        const int copyFrames = std::min(framesTarget - framesWritten, availableFrames);
        const std::size_t copySamples = static_cast<std::size_t>(copyFrames * channels);
        std::copy_n(
                pendingInterleaved.data() + pendingReadOffset,
                copySamples,
                buffer + static_cast<std::size_t>(framesWritten * channels));
        pendingReadOffset += copySamples;
        framesWritten += copyFrames;
        playbackPositionSeconds += static_cast<double>(copyFrames) / static_cast<double>(sampleRateHz);
    }

    return framesWritten;
}

void HivelyTrackerDecoder::seek(double seconds) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) {
        return;
    }

    double clampedTarget = std::max(0.0, seconds);
    const bool hasReliableDuration = durationReliable.load() && durationSeconds > 0.0;
    const int mode = repeatMode.load();
    if (hasReliableDuration) {
        if (mode == 2) {
            clampedTarget = std::fmod(clampedTarget, durationSeconds);
            if (clampedTarget < 0.0) {
                clampedTarget += durationSeconds;
            }
        } else {
            clampedTarget = std::min(clampedTarget, durationSeconds);
        }
    }
    if (!resetToSubtuneStartLocked()) {
        return;
    }

    if (clampedTarget <= 0.0) {
        return;
    }

    const int frameSamples = getFrameSamplesPerDecodeLocked();
    const int64_t targetFrames = static_cast<int64_t>(
            std::llround(clampedTarget * static_cast<double>(sampleRateHz))
    );
    int64_t decodedFrames = 0;
    const int64_t maxWholeFrameIterations = std::max<int64_t>(1, (targetFrames / frameSamples) + 2);

    const int sampleCount = frameSamples * channels;
    if (static_cast<int>(decodeInterleavedScratch.size()) < sampleCount) {
        decodeInterleavedScratch.resize(sampleCount);
    }

    for (int64_t i = 0; i < maxWholeFrameIterations && (decodedFrames + frameSamples) <= targetFrames; ++i) {
        const bool songEndBefore = tune->ht_SongEndReached != 0;
        int8* interleavedBase = reinterpret_cast<int8*>(decodeInterleavedScratch.data());
        hvl_DecodeFrame(
                tune,
                interleavedBase,
                interleavedBase + static_cast<int32>(sizeof(int16_t)),
                static_cast<int32>(sizeof(int16_t) * channels));
        const bool songEndAfter = tune->ht_SongEndReached != 0;
        decodedFrames += frameSamples;

        if (!songEndBefore && songEndAfter && repeatMode.load() == 0) {
            stopAfterPendingDrain = true;
            pendingInterleaved.clear();
            pendingReadOffset = 0;
            playbackPositionSeconds =
                    static_cast<double>(decodedFrames) / static_cast<double>(sampleRateHz);
            captureChannelScopeSnapshotLocked();
            return;
        }
    }

    const int64_t remainingFrames = targetFrames - decodedFrames;
    if (remainingFrames > 0) {
        if (decodeFrameIntoPendingLocked()) {
            const int availableFrames = static_cast<int>(pendingInterleaved.size() / channels);
            const int skipFrames = std::clamp<int>(
                    static_cast<int>(remainingFrames),
                    0,
                    availableFrames
            );
            pendingReadOffset = static_cast<std::size_t>(skipFrames * channels);
            decodedFrames += skipFrames;
            if (pendingReadOffset >= pendingInterleaved.size()) {
                pendingInterleaved.clear();
                pendingReadOffset = 0;
            }
        }
    }

    playbackPositionSeconds = static_cast<double>(decodedFrames) / static_cast<double>(sampleRateHz);
    captureChannelScopeSnapshotLocked();
}

double HivelyTrackerDecoder::getDuration() {
    return durationSeconds;
}

int HivelyTrackerDecoder::getSampleRate() {
    return sampleRateHz;
}

int HivelyTrackerDecoder::getBitDepth() {
    return bitDepth;
}

std::string HivelyTrackerDecoder::getBitDepthLabel() {
    return "8-bit";
}

int HivelyTrackerDecoder::getDisplayChannelCount() {
    return displayChannels;
}

int HivelyTrackerDecoder::getChannelCount() {
    return channels;
}

int HivelyTrackerDecoder::getSubtuneCount() const {
    return subtuneCount;
}

int HivelyTrackerDecoder::getCurrentSubtuneIndex() const {
    return currentSubtuneIndex;
}

bool HivelyTrackerDecoder::selectSubtune(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune || index < 0 || index >= subtuneCount) {
        return false;
    }
    if (!hvl_InitSubsong(tune, static_cast<uint32>(index))) {
        return false;
    }
    applyMixGainLocked();
    applyStereoPanningLocked();
    syncToggleChannelsLocked();
    applyToggleMutesLocked();
    currentSubtuneIndex = index;
    analyzeSubtuneDurationLocked(currentSubtuneIndex);
    updateCurrentDurationFromCacheLocked();
    stopAfterPendingDrain = false;
    pendingInterleaved.clear();
    pendingReadOffset = 0;
    playbackPositionSeconds = 0.0;
    channelScopeSourceSerial = 0;
    if (channelScopeState) {
        channelScopeState->clear();
    }
    return true;
}

std::string HivelyTrackerDecoder::getSubtuneTitle(int index) {
    return (index >= 0 && index < subtuneCount) ? title : std::string();
}

std::string HivelyTrackerDecoder::getSubtuneArtist(int index) {
    return (index >= 0 && index < subtuneCount) ? artist : std::string();
}

double HivelyTrackerDecoder::getSubtuneDurationSeconds(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (subtuneCount <= 0) return 0.0;
    if (index < 0 || index >= subtuneCount) return 0.0;
    const size_t cacheIndex = static_cast<size_t>(index);
    if (cacheIndex < subtuneDurationKnown.size() &&
        subtuneDurationKnown[cacheIndex] != 0u &&
        subtuneDurationReliable[cacheIndex] != 0u) {
        return subtuneDurationSeconds[cacheIndex];
    }
    return 0.0;
}

std::string HivelyTrackerDecoder::getTitle() {
    return title;
}

std::string HivelyTrackerDecoder::getArtist() {
    return artist;
}

std::string HivelyTrackerDecoder::getComposer() {
    return composer;
}

std::string HivelyTrackerDecoder::getGenre() {
    return genre;
}

std::string HivelyTrackerDecoder::getFormatNameInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return formatName;
}

int HivelyTrackerDecoder::getFormatVersionInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return formatVersion;
}

int HivelyTrackerDecoder::getPositionCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return 0;
    return std::max(0, static_cast<int>(tune->ht_PositionNr));
}

int HivelyTrackerDecoder::getRestartPositionInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return -1;
    return std::max(0, static_cast<int>(tune->ht_Restart));
}

int HivelyTrackerDecoder::getTrackLengthRowsInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return 0;
    return std::max(0, static_cast<int>(tune->ht_TrackLength));
}

int HivelyTrackerDecoder::getTrackCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return 0;
    return std::max(0, static_cast<int>(tune->ht_TrackNr) + 1);
}

int HivelyTrackerDecoder::getInstrumentCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return 0;
    return std::max(0, static_cast<int>(tune->ht_InstrumentNr));
}

int HivelyTrackerDecoder::getSpeedMultiplierInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return 0;
    return std::max(0, static_cast<int>(tune->ht_SpeedMultiplier));
}

int HivelyTrackerDecoder::getCurrentPositionInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return -1;
    return std::max(0, static_cast<int>(tune->ht_PosNr));
}

int HivelyTrackerDecoder::getCurrentRowInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return -1;
    return std::max(0, static_cast<int>(tune->ht_NoteNr));
}

int HivelyTrackerDecoder::getCurrentTempoInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return 0;
    return std::max(0, static_cast<int>(tune->ht_Tempo));
}

int HivelyTrackerDecoder::getMixGainPercentInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return 0;
    return std::max(0, static_cast<int>((static_cast<int64_t>(tune->ht_mixgain) * 100 + 128) / 256));
}

std::string HivelyTrackerDecoder::getInstrumentNamesInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return "";
    const int instrumentCount = std::max(0, static_cast<int>(tune->ht_InstrumentNr));
    std::string names;
    for (int i = 1; i <= instrumentCount; ++i) {
        const std::string name = copyFixedString(tune->ht_Instruments[i].ins_Name, sizeof(tune->ht_Instruments[i].ins_Name));
        if (!names.empty()) {
            names.push_back('\n');
        }
        names.append(std::to_string(i));
        names.append(". ");
        names.append(name);
    }
    return names;
}

int HivelyTrackerDecoder::getChannelScopeTextCapabilities() const {
    // HVL has no authored volume column; the replayer only exposes its live
    // amplitude, which must not be reported as a volume command.
    return AudioDecoder::kScopeTextNote |
           AudioDecoder::kScopeTextEffects |
           AudioDecoder::kScopeTextInstrument;
}

std::vector<int32_t> HivelyTrackerDecoder::getChannelScopeTextState(int maxChannels) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune || hvl_GetChannelPatternState == nullptr) {
        return {};
    }

    const int totalChannels = std::clamp(static_cast<int>(tune->ht_Channels), 0, MAX_CHANNELS);
    if (totalChannels <= 0) {
        return {};
    }

    const int requestedChannels = std::clamp(maxChannels, 1, MAX_CHANNELS);
    const int channels = std::min(totalChannels, requestedChannels);
    std::vector<int> nativeState(static_cast<size_t>(channels * kHivelyPatternStateStride), -1);
    const int writtenChannels = std::max(
            0,
            hvl_GetChannelPatternState(
                    tune,
                    nativeState.data(),
                    kHivelyPatternStateStride,
                    channels
            )
    );
    if (writtenChannels <= 0) {
        return {};
    }

    std::vector<int32_t> flat(static_cast<size_t>(writtenChannels * kChannelScopeTextStride), -1);
    for (int channel = 0; channel < writtenChannels; ++channel) {
        const size_t nativeBase = static_cast<size_t>(channel * kHivelyPatternStateStride);
        const size_t base = static_cast<size_t>(channel * kChannelScopeTextStride);
        const int note = nativeState[nativeBase + 0];
        const int volume = -1;
        const int effectPrimary = nativeState[nativeBase + 2];
        const int effectPrimaryParam = nativeState[nativeBase + 3];
        const int effectSecondary = nativeState[nativeBase + 4];
        const int effectSecondaryParam = nativeState[nativeBase + 5];
        const int instrument = nativeState[nativeBase + 6];
        int flags = 0;
        if (nativeState[nativeBase + 7] != 0 ||
            note > 0 ||
            instrument > 0 ||
            effectPrimary >= 0 ||
            effectSecondary >= 0) {
            flags |= kChannelScopeTextFlagActive;
        }
        if (isAmigaLeftChannel(channel)) {
            flags |= kChannelScopeTextFlagAmigaLeft;
        } else {
            flags |= kChannelScopeTextFlagAmigaRight;
        }

        flat[base + 0] = channel;
        flat[base + 1] = note;
        flat[base + 2] = volume;
        flat[base + 3] = effectPrimary >= 0 ? (kHivelyEffectCodeSentinel | (effectPrimary & 0xFF)) : 0;
        flat[base + 4] = effectPrimary >= 0 ? effectPrimaryParam : -1;
        flat[base + 5] = effectSecondary >= 0 ? (kHivelyEffectCodeSentinel | (effectSecondary & 0xFF)) : 0;
        flat[base + 6] = effectSecondary >= 0 ? effectSecondaryParam : -1;
        flat[base + 7] = instrument;
        flat[base + 8] = -1;
        flat[base + 9] = flags;
    }
    return flat;
}

std::vector<std::string> HivelyTrackerDecoder::getToggleChannelNames() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    syncToggleChannelsLocked();
    return toggleChannelNames;
}

std::vector<uint8_t> HivelyTrackerDecoder::getToggleChannelAvailability() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    syncToggleChannelsLocked();
    return std::vector<uint8_t>(toggleChannelNames.size(), 1u);
}

void HivelyTrackerDecoder::setToggleChannelMuted(int channelIndex, bool enabled) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    syncToggleChannelsLocked();
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return;
    }
    toggleChannelMuted[static_cast<size_t>(channelIndex)] = enabled;
    applyToggleMutesLocked();
}

bool HivelyTrackerDecoder::getToggleChannelMuted(int channelIndex) const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return false;
    }
    return toggleChannelMuted[static_cast<size_t>(channelIndex)];
}

void HivelyTrackerDecoder::clearToggleChannelMutes() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    syncToggleChannelsLocked();
    if (toggleChannelMuted.empty()) {
        return;
    }
    std::fill(toggleChannelMuted.begin(), toggleChannelMuted.end(), false);
    applyToggleMutesLocked();
}

void HivelyTrackerDecoder::syncToggleChannelsLocked() {
    const int channelCount = tune
            ? std::clamp(static_cast<int>(tune->ht_Channels), 1, MAX_CHANNELS)
            : std::clamp(displayChannels, 1, MAX_CHANNELS);
    if (channelCount == static_cast<int>(toggleChannelNames.size()) &&
        channelCount == static_cast<int>(toggleChannelMuted.size())) {
        return;
    }

    const std::vector<bool> previousMuted = toggleChannelMuted;
    toggleChannelNames.clear();
    toggleChannelNames.reserve(static_cast<size_t>(channelCount));
    toggleChannelMuted.assign(static_cast<size_t>(channelCount), false);

    int leftIndex = 0;
    int rightIndex = 0;
    for (int i = 0; i < channelCount; ++i) {
        const bool isLeft = ((i & 3) == 0) || ((i & 3) == 3);
        if (isLeft) {
            ++leftIndex;
            toggleChannelNames.push_back("Paula L" + std::to_string(leftIndex));
        } else {
            ++rightIndex;
            toggleChannelNames.push_back("Paula R" + std::to_string(rightIndex));
        }
        if (i < static_cast<int>(previousMuted.size())) {
            toggleChannelMuted[static_cast<size_t>(i)] = previousMuted[static_cast<size_t>(i)];
        }
    }
}

void HivelyTrackerDecoder::applyMixGainLocked() {
    if (!tune) {
        return;
    }
    if (optionMixGainPercent < 0) {
        if (loadedTuneMixGain > 0) {
            tune->ht_mixgain = loadedTuneMixGain;
        }
        return;
    }
    tune->ht_mixgain = static_cast<int32>((optionMixGainPercent * 256 + 50) / 100);
}

void HivelyTrackerDecoder::applyStereoPanningLocked() {
    if (!tune) {
        return;
    }

    const int normalizedMode = normalizePanningMode(optionPanningMode);
    if (normalizedMode < 0) {
        return;
    }
    const int leftPan = panningLeftIndexForMode(normalizedMode);
    const int rightPan = panningRightIndexForMode(normalizedMode);
    const uint32 leftMulL = panMultiplierLeft(leftPan);
    const uint32 leftMulR = panMultiplierRight(leftPan);
    const uint32 rightMulL = panMultiplierLeft(rightPan);
    const uint32 rightMulR = panMultiplierRight(rightPan);

    tune->ht_defstereo = normalizedMode;
    tune->ht_defpanleft = leftPan;
    tune->ht_defpanright = rightPan;

    const int channelCount = std::clamp(static_cast<int>(tune->ht_Channels), 0, MAX_CHANNELS);
    for (int i = 0; i < channelCount; ++i) {
        const bool isLeft = ((i & 3) == 0) || ((i & 3) == 3);
        if (isLeft) {
            tune->ht_Voices[i].vc_Pan = static_cast<uint8>(leftPan);
            tune->ht_Voices[i].vc_SetPan = static_cast<uint8>(leftPan);
            tune->ht_Voices[i].vc_PanMultLeft = leftMulL;
            tune->ht_Voices[i].vc_PanMultRight = leftMulR;
        } else {
            tune->ht_Voices[i].vc_Pan = static_cast<uint8>(rightPan);
            tune->ht_Voices[i].vc_SetPan = static_cast<uint8>(rightPan);
            tune->ht_Voices[i].vc_PanMultLeft = rightMulL;
            tune->ht_Voices[i].vc_PanMultRight = rightMulR;
        }
    }
}

void HivelyTrackerDecoder::applyToggleMutesLocked() {
    if (!tune) {
        return;
    }
    const int channelCount = std::min<int>(
            static_cast<int>(toggleChannelMuted.size()),
            std::clamp(static_cast<int>(tune->ht_Channels), 0, MAX_CHANNELS));
    for (int i = 0; i < channelCount; ++i) {
        if (toggleChannelMuted[static_cast<size_t>(i)]) {
            tune->ht_Voices[i].vc_VoiceVolume = 0;
        }
    }
}

void HivelyTrackerDecoder::setOutputSampleRate(int sampleRate) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    requestedSampleRateHz = clampSampleRate(sampleRate);
    if (!tune) {
        sampleRateHz = requestedSampleRateHz;
    }
}

void HivelyTrackerDecoder::setOption(const char* name, const char* value) {
    if (!name) return;
    std::lock_guard<std::mutex> lock(decodeMutex);

    if (std::strcmp(name, "hivelytracker.panning_mode") == 0) {
        optionPanningMode = normalizePanningMode(parseIntOptionString(value, optionPanningMode));
        applyStereoPanningLocked();
    } else if (std::strcmp(name, "hivelytracker.mix_gain_percent") == 0) {
        optionMixGainPercent = normalizeMixGainPercent(parseIntOptionString(value, optionMixGainPercent));
        applyMixGainLocked();
    }
}

int HivelyTrackerDecoder::getOptionApplyPolicy(const char* name) const {
    if (!name) return OPTION_APPLY_LIVE;
    if (std::strcmp(name, "hivelytracker.panning_mode") == 0) {
        return OPTION_APPLY_LIVE;
    }
    if (std::strcmp(name, "hivelytracker.mix_gain_percent") == 0) {
        return OPTION_APPLY_LIVE;
    }
    return OPTION_APPLY_LIVE;
}

void HivelyTrackerDecoder::setRepeatMode(int mode) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    const int normalized = normalizeRepeatMode(mode);
    repeatMode.store(normalized);
    if (normalized != 0) {
        stopAfterPendingDrain = false;
    }
}

int HivelyTrackerDecoder::getRepeatModeCapabilities() const {
    return REPEAT_CAP_TRACK | REPEAT_CAP_LOOP_POINT;
}

int HivelyTrackerDecoder::getPlaybackCapabilities() const {
    int caps = PLAYBACK_CAP_SEEK |
               PLAYBACK_CAP_LIVE_REPEAT_MODE |
               PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
    if (durationReliable.load()) {
        caps |= PLAYBACK_CAP_RELIABLE_DURATION;
    }
    return caps;
}

double HivelyTrackerDecoder::getPlaybackPositionSeconds() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!tune) return -1.0;
    double position = playbackPositionSeconds;
    const bool hasReliableDuration = durationReliable.load() && durationSeconds > 0.0;
    if (hasReliableDuration) {
        if (repeatMode.load() == 2) {
            position = std::fmod(position, durationSeconds);
            if (position < 0.0) {
                position += durationSeconds;
            }
        } else {
            position = std::min(position, durationSeconds);
        }
    }
    return position;
}

AudioDecoder::TimelineMode HivelyTrackerDecoder::getTimelineMode() const {
    return TimelineMode::Discontinuous;
}

std::string HivelyTrackerDecoder::getCoreStringInfo(const char* name) {
    if (name == nullptr) return "";
    if (std::strcmp(name, "formatName") == 0) return getFormatNameInfo();
    if (std::strcmp(name, "instrumentNames") == 0) return getInstrumentNamesInfo();
    return "";
}

int HivelyTrackerDecoder::getCoreIntInfo(const char* name, int fallback) {
    if (name == nullptr) return fallback;
    if (std::strcmp(name, "formatVersion") == 0) return getFormatVersionInfo();
    if (std::strcmp(name, "positionCount") == 0) return getPositionCountInfo();
    if (std::strcmp(name, "restartPosition") == 0) return getRestartPositionInfo();
    if (std::strcmp(name, "trackLengthRows") == 0) return getTrackLengthRowsInfo();
    if (std::strcmp(name, "trackCount") == 0) return getTrackCountInfo();
    if (std::strcmp(name, "instrumentCount") == 0) return getInstrumentCountInfo();
    if (std::strcmp(name, "speedMultiplier") == 0) return getSpeedMultiplierInfo();
    if (std::strcmp(name, "currentPosition") == 0) return getCurrentPositionInfo();
    if (std::strcmp(name, "currentRow") == 0) return getCurrentRowInfo();
    if (std::strcmp(name, "currentTempo") == 0) return getCurrentTempoInfo();
    if (std::strcmp(name, "mixGainPercent") == 0) return getMixGainPercentInfo();
    return fallback;
}

std::vector<std::string> HivelyTrackerDecoder::getSupportedExtensions() {
    return {
            "ahx",
            "hvl"
    };
}
