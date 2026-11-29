#include "FurnaceDecoder.h"

#include <algorithm>
#include <cctype>
#include <chrono>
// Upstream filePlayer.h uses UINT_MAX without including <climits>.
#include <climits>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <limits>
#include <unordered_map>

#include <furnace/engine/engine.h>

namespace {
bool parseBoolOptionString(const char* value, bool fallback) {
    if (!value) {
        return fallback;
    }
    const std::string text(value);
    if (text == "1" || text == "true" || text == "TRUE" || text == "True" ||
        text == "yes" || text == "YES" || text == "on" || text == "ON") {
        return true;
    }
    if (text == "0" || text == "false" || text == "FALSE" || text == "False" ||
        text == "no" || text == "NO" || text == "off" || text == "OFF") {
        return false;
    }
    return fallback;
}

constexpr double kSeekEpsilonSeconds = 0.000001;
constexpr double kLoopEpsilonSeconds = 0.000001;
constexpr int kChannelScopeTextStride = 10;
constexpr int kChannelScopeTextFlagActive = 1 << 0;
constexpr int kFurnaceEffectCodeSentinel = 0x100;
constexpr short kFurnacePatternNoteNull = 252;
constexpr short kFurnacePatternNoteOff = 253;
constexpr short kFurnacePatternNoteRelease = 254;
constexpr short kFurnacePatternNoteMacroRelease = 255;
constexpr short kFurnaceFirstVisibleNote = 60;
constexpr short kFurnaceLastVisibleNote = 179;
constexpr short kFurnaceOscResetSample = static_cast<short>(0xfffe);
constexpr int kMaxChannelScopeChannels = 64;
constexpr float kFurnaceDefaultScopeGain = 0.5f;
constexpr float kFurnaceTsuScopeGain = 1.0f;
constexpr float kFurnaceScopeDcFollow = 0.0025f;

std::string cleanFurnaceChipName(DivSystem sys, const char* rawSysName) {
    switch (sys) {
        case DIV_SYSTEM_NES:
            return "Ricoh 2A03";
        case DIV_SYSTEM_C64_6581:
            return "SID 6581";
        case DIV_SYSTEM_C64_8580:
            return "SID 8580";
        case DIV_SYSTEM_AMIGA:
            return "Paula";
        case DIV_SYSTEM_SNES:
            return "Nintendo S-SMP";
        case DIV_SYSTEM_FDS:
            return "Famicom Disk System";
        case DIV_SYSTEM_SMS:
            return "TI SN76489";
        case DIV_SYSTEM_GB:
            return "Game Boy";
        case DIV_SYSTEM_PCE:
            return "PC Engine";
        case DIV_SYSTEM_VRC6:
            return "Konami VRC6";
        case DIV_SYSTEM_VRC7:
            return "Konami VRC7";
        case DIV_SYSTEM_MMC5:
            return "MMC5";
        case DIV_SYSTEM_N163:
            return "Namco 163";
        case DIV_SYSTEM_YM2612:
        case DIV_SYSTEM_YM2612_EXT:
            return "Yamaha YM2612";
        case DIV_SYSTEM_YM2151:
            return "Yamaha YM2151";
        case DIV_SYSTEM_OPLL:
        case DIV_SYSTEM_OPLL_DRUMS:
            return "Yamaha YM2413";
        case DIV_SYSTEM_AY8910:
            return "AY-3-8910";
        case DIV_SYSTEM_AY8930:
            return "AY8930";
        case DIV_SYSTEM_SAA1099:
            return "Philips SAA1099";
        case DIV_SYSTEM_TIA:
            return "Atari TIA";
        case DIV_SYSTEM_VIC20:
            return "Commodore VIC";
        case DIV_SYSTEM_PET:
            return "Commodore PET";
        case DIV_SYSTEM_YM2203:
        case DIV_SYSTEM_YM2203_EXT:
            return "Yamaha YM2203";
        case DIV_SYSTEM_YM2608:
        case DIV_SYSTEM_YM2608_EXT:
            return "Yamaha YM2608";
        case DIV_SYSTEM_OPL:
        case DIV_SYSTEM_OPL_DRUMS:
            return "Yamaha YM3526 (OPL)";
        case DIV_SYSTEM_OPL2:
        case DIV_SYSTEM_OPL2_DRUMS:
            return "Yamaha YM3812 (OPL2)";
        case DIV_SYSTEM_OPL3:
        case DIV_SYSTEM_OPL3_DRUMS:
            return "Yamaha YMF262 (OPL3)";
        case DIV_SYSTEM_POKEY:
            return "Atari POKEY";
        case DIV_SYSTEM_RF5C68:
            return "Ricoh RF5C68";
        case DIV_SYSTEM_QSOUND:
            return "Capcom QSound";
        case DIV_SYSTEM_VERA:
            return "Commander X16 VERA";
        default:
            break;
    }
    if (rawSysName && rawSysName[0] != '\0') {
        std::string s(rawSysName);
        const std::string chipSuffix = " (chip)";
        if (s.size() > chipSuffix.size() &&
            s.compare(s.size() - chipSuffix.size(), chipSuffix.size(), chipSuffix) == 0) {
            s.erase(s.size() - chipSuffix.size());
        }
        return s;
    }
    return "Chip";
}

// Short labels for the channel scope. The long names stay in the track info.
std::string shortFurnaceChipName(DivSystem sys, const char* rawSysName) {
    switch (sys) {
        case DIV_SYSTEM_NES: return "2A03";
        case DIV_SYSTEM_SNES: return "S-SMP";
        case DIV_SYSTEM_FDS: return "FDS";
        case DIV_SYSTEM_SMS: return "SN76489";
        case DIV_SYSTEM_GB: return "GB";
        case DIV_SYSTEM_PCE: return "PCE";
        case DIV_SYSTEM_VRC6: return "VRC6";
        case DIV_SYSTEM_VRC7: return "VRC7";
        case DIV_SYSTEM_N163: return "N163";
        case DIV_SYSTEM_YM2612:
        case DIV_SYSTEM_YM2612_EXT: return "YM2612";
        case DIV_SYSTEM_YM2151: return "YM2151";
        case DIV_SYSTEM_OPLL:
        case DIV_SYSTEM_OPLL_DRUMS: return "YM2413";
        case DIV_SYSTEM_AY8910: return "AY8910";
        case DIV_SYSTEM_SAA1099: return "SAA1099";
        case DIV_SYSTEM_TIA: return "TIA";
        case DIV_SYSTEM_VIC20: return "VIC";
        case DIV_SYSTEM_PET: return "PET";
        case DIV_SYSTEM_YM2203:
        case DIV_SYSTEM_YM2203_EXT: return "YM2203";
        case DIV_SYSTEM_YM2608:
        case DIV_SYSTEM_YM2608_EXT: return "YM2608";
        case DIV_SYSTEM_OPL:
        case DIV_SYSTEM_OPL_DRUMS: return "YM3526";
        case DIV_SYSTEM_OPL2:
        case DIV_SYSTEM_OPL2_DRUMS: return "YM3812";
        case DIV_SYSTEM_OPL3:
        case DIV_SYSTEM_OPL3_DRUMS: return "YMF262";
        case DIV_SYSTEM_POKEY: return "POKEY";
        case DIV_SYSTEM_RF5C68: return "RF5C68";
        case DIV_SYSTEM_QSOUND: return "QSound";
        case DIV_SYSTEM_VERA: return "VERA";
        case DIV_SYSTEM_SOUND_UNIT: return "TSU";
        default: break;
    }
    return cleanFurnaceChipName(sys, rawSysName);
}

std::string abbreviateFurnaceVoiceName(std::string voiceName) {
    if (voiceName.rfind("Square", 0) == 0) {
        voiceName.replace(0, 6, "Sqr");
    } else if (voiceName == "Triangle") {
        voiceName = "Tri";
    }
    return voiceName;
}

std::string cleanFurnaceVoiceName(const std::string& rawVoiceName) {
    if (rawVoiceName == "VRC6 Saw" || rawVoiceName == "VS") {
        return "Sawtooth";
    }
    if (rawVoiceName == "VRC6 1") {
        return "Pulse 1";
    }
    if (rawVoiceName == "VRC6 2") {
        return "Pulse 2";
    }
    if (rawVoiceName == "FDS") {
        return "Wavetable";
    }
    return rawVoiceName;
}

bool isGenericFurnaceVoiceName(const std::string& voiceName) {
    if (voiceName.empty() || voiceName == "??") {
        return true;
    }
    if (voiceName.rfind("Channel ", 0) == 0 || voiceName.rfind("Ch ", 0) == 0) {
        return true;
    }
    return false;
}

std::vector<unsigned char> readBinaryFile(const std::string& path) {
    std::ifstream stream(path, std::ios::binary | std::ios::ate);
    if (!stream) {
        return {};
    }

    const std::streamsize size = stream.tellg();
    if (size <= 0) {
        return {};
    }

    std::vector<unsigned char> data(static_cast<size_t>(size));
    stream.seekg(0, std::ios::beg);
    if (!stream.read(reinterpret_cast<char*>(data.data()), size)) {
        return {};
    }
    return data;
}

std::string uppercaseExtensionWithoutDot(const std::filesystem::path& path) {
    std::string ext = path.extension().string();
    if (!ext.empty() && ext[0] == '.') {
        ext.erase(ext.begin());
    }
    std::transform(ext.begin(), ext.end(), ext.begin(), [](unsigned char ch) {
        return static_cast<char>(std::toupper(ch));
    });
    return ext;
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

int normalizeFurnaceDisplayNote(int rawNote) {
    if (rawNote < kFurnaceFirstVisibleNote || rawNote > kFurnaceLastVisibleNote) {
        return -1;
    }
    return rawNote - kFurnaceFirstVisibleNote + 1;
}

bool isFurnaceSpecialNote(int rawNote) {
    return rawNote == kFurnacePatternNoteNull ||
            rawNote == kFurnacePatternNoteOff ||
            rawNote == kFurnacePatternNoteRelease ||
            rawNote == kFurnacePatternNoteMacroRelease;
}

int normalizeFurnaceAssetIndex(int rawIndex) {
    return rawIndex >= 0 ? rawIndex + 1 : -1;
}

float furnaceChannelScopeGain(DivSystem system) {
    return system == DIV_SYSTEM_SOUND_UNIT ? kFurnaceTsuScopeGain : kFurnaceDefaultScopeGain;
}

void captureFurnaceOscBufferWindow(
        const DivDispatchOscBuffer* oscBuffer,
        int sampleRateHz,
        float* destination,
        int samplesPerChannel
) {
    if (!destination || samplesPerChannel <= 0) {
        return;
    }
    std::fill_n(destination, samplesPerChannel, 0.0f);
    if (!oscBuffer || sampleRateHz <= 0) {
        return;
    }

    const int windowSize = std::clamp(
            static_cast<int>(std::lround(
                    65536.0 * static_cast<double>(samplesPerChannel) / static_cast<double>(sampleRateHz)
            )),
            1,
            65535
    );
    const unsigned short needle = static_cast<unsigned short>(oscBuffer->needle >> OSCBUF_PREC);
    const unsigned short start = static_cast<unsigned short>(needle - windowSize);
    float currentSample = 0.0f;

    for (int i = 0; i < samplesPerChannel; ++i) {
        const int sourceOffset = (i * windowSize) / samplesPerChannel;
        const unsigned short sourceIndex = static_cast<unsigned short>(start + sourceOffset);
        const short rawSample = oscBuffer->data[sourceIndex];
        if (rawSample == -1) {
            destination[i] = currentSample;
            continue;
        }
        if (rawSample == kFurnaceOscResetSample) {
            currentSample = 0.0f;
        } else {
            currentSample = static_cast<float>(rawSample) / 32768.0f;
        }
        destination[i] = currentSample;
    }
}
} // namespace

FurnaceDecoder::FurnaceDecoder()
    : channelScopeState(std::make_shared<ChannelScopeSharedState>()) {}

FurnaceDecoder::~FurnaceDecoder() {
    close();
}

void FurnaceDecoder::DivEngineDeleter::operator()(DivEngine* dead) const noexcept {
    if (dead) {
        dead->~DivEngine();
        std::free(dead);
    }
}

int FurnaceDecoder::normalizeRepeatMode(int mode) {
    if (mode < 0 || mode > 3) {
        return 0;
    }
    return mode;
}

int FurnaceDecoder::clampSampleRate(int sampleRateHz) {
    return std::clamp(sampleRateHz, 8000, 192000);
}

bool FurnaceDecoder::open(const char* path) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeInternalLocked();

    if (!path || path[0] == '\0') {
        return false;
    }

    sourcePath = path;
    const auto fileData = readBinaryFile(sourcePath);
    if (fileData.empty()) {
        closeInternalLocked();
        return false;
    }

    // Upstream ctor under-clears filePlayerBuf (float-sized clear of a pointer
    // array); pre-zero the backing store so those entries always start null.
    void* engineBacking = std::calloc(1, sizeof(DivEngine));
    if (!engineBacking) {
        closeInternalLocked();
        return false;
    }
    DivEngine* rawEngine = nullptr;
    try {
        rawEngine = new (engineBacking) DivEngine;
    } catch (...) {
        std::free(engineBacking);
        closeInternalLocked();
        return false;
    }
    std::unique_ptr<DivEngine, DivEngineDeleter> localEngine(rawEngine);
    localEngine->setAudio(DIV_AUDIO_DUMMY);
    localEngine->setView(DIV_STATUS_NOTHING);
    localEngine->setConsoleMode(true, false);
    localEngine->setConf("audioRate", clampSampleRate(requestedSampleRateHz));
    localEngine->setConf("audioChans", 2);
    localEngine->setConf("audioBufSize", 1024);
    applyCoreOptionsLocked(localEngine.get());

    auto* ownedData = new unsigned char[fileData.size()];
    std::memcpy(ownedData, fileData.data(), fileData.size());

    if (!localEngine->load(ownedData, fileData.size(), sourcePath.c_str())) {
        localEngine->quit(false);
        closeInternalLocked();
        return false;
    }

    // Keep playback/render backend selection consistent even if loading touched config.
    applyCoreOptionsLocked(localEngine.get());

    if (!localEngine->init()) {
        localEngine->quit(false);
        closeInternalLocked();
        return false;
    }

    engine = std::move(localEngine);
    sampleRateHz = std::max(8000, static_cast<int>(std::lround(engine->getAudioDescGot().rate)));
    channels = 2;
    playbackPositionSeconds = 0.0;
    subtuneCount = std::max(1, static_cast<int>(engine->song.subsong.size()));
    currentSubtuneIndex = std::clamp(static_cast<int>(engine->getCurrentSubSong()), 0, subtuneCount - 1);
    timelineRepeatMode = normalizeRepeatMode(repeatMode.load());
    trackRepeatVirtualInitialized = false;
    trackRepeatVirtualSeconds = 0.0;
    subtuneDurations.assign(static_cast<size_t>(subtuneCount), 0.0);

    refreshMetadataLocked();
    refreshTimelineLocked();
    syncToggleChannelsLocked();
    applyToggleChannelMutesLocked();
    applyRepeatModeLocked();

    if (!engine->play()) {
        closeInternalLocked();
        return false;
    }

    return true;
}

void FurnaceDecoder::closeInternalLocked() {
    if (engine) {
        engine->quit(false);
        engine.reset();
    }

    sourcePath.clear();
    title.clear();
    artist.clear();
    composer.clear();
    genre.clear();
    formatName = "Furnace";
    sampleRateHz = 44100;
    channels = 2;
    subtuneCount = 1;
    currentSubtuneIndex = 0;
    durationReliable = false;
    durationSeconds = 0.0;
    loopRegionReliable = false;
    loopStartSeconds = 0.0;
    loopLengthSeconds = 0.0;
    timelineRepeatMode = 0;
    trackRepeatVirtualInitialized = false;
    trackRepeatVirtualSeconds = 0.0;
    playbackPositionSeconds = 0.0;
    toggleChannelNames.clear();
    toggleChannelMuted.clear();
    seekTimeline.clear();
    subtuneDurations.clear();
    leftScratch.clear();
    rightScratch.clear();
    scopeDcEstimate.clear();
    channelScopeSourceSerial = 0;
    if (channelScopeState) {
        channelScopeState->clear();
    }
}

void FurnaceDecoder::close() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeInternalLocked();
}

void FurnaceDecoder::refreshMetadataLocked() {
    const auto sourcePathFs = std::filesystem::path(sourcePath);
    title = sourcePathFs.stem().string();
    artist.clear();
    composer.clear();
    genre = "Tracker";
    formatName = "Furnace";

    const std::string extensionLabel = uppercaseExtensionWithoutDot(sourcePathFs);
    if (!extensionLabel.empty()) {
        formatName = extensionLabel;
    }

    if (!engine) {
        return;
    }

    subtuneCount = std::max(1, static_cast<int>(engine->song.subsong.size()));
    currentSubtuneIndex = std::clamp(static_cast<int>(engine->getCurrentSubSong()), 0, subtuneCount - 1);
    if (static_cast<int>(subtuneDurations.size()) != subtuneCount) {
        subtuneDurations.assign(static_cast<size_t>(subtuneCount), 0.0);
    }

    if (!engine->song.name.empty()) {
        title = engine->song.name;
    }
    if (engine->curSubSong != nullptr && !engine->curSubSong->name.empty()) {
        title = engine->curSubSong->name;
    }
    if (!engine->song.author.empty()) {
        artist = engine->song.author;
        composer = artist;
    }
}

void FurnaceDecoder::refreshTimelineLocked() {
    seekTimeline.clear();
    durationReliable = false;
    durationSeconds = 0.0;
    loopRegionReliable = false;
    loopStartSeconds = 0.0;
    loopLengthSeconds = 0.0;

    if (!engine || !engine->curSubSong) {
        return;
    }

    engine->calcSongTimestamps();
    auto* subSong = engine->curSubSong;

    const double totalDuration = subSong->ts.totalTime.toDouble();
    if (std::isfinite(totalDuration) && totalDuration > 0.0) {
        durationReliable = true;
        durationSeconds = totalDuration;
        if (currentSubtuneIndex >= 0 && currentSubtuneIndex < static_cast<int>(subtuneDurations.size())) {
            subtuneDurations[static_cast<size_t>(currentSubtuneIndex)] = totalDuration;
        }
    }
    if (durationReliable && subSong->ts.isLoopDefined && subSong->ts.isLoopable) {
        const double loopStart = subSong->ts.loopStartTime.toDouble();
        if (std::isfinite(loopStart) &&
            loopStart >= 0.0 &&
            durationSeconds > loopStart + kLoopEpsilonSeconds) {
            loopRegionReliable = true;
            loopStartSeconds = loopStart;
            loopLengthSeconds = durationSeconds - loopStartSeconds;
        }
    }

    const int orderCount = std::max(0, subSong->ordersLen);
    const int rowCount = std::max(1, subSong->patLen);
    seekTimeline.reserve(static_cast<size_t>(orderCount * rowCount));
    for (int order = 0; order < orderCount; ++order) {
        for (int row = 0; row < rowCount; ++row) {
            TimeMicros stamp = subSong->ts.getTimes(order, row);
            if (stamp.seconds < 0) {
                continue;
            }

            const double timestampSeconds = stamp.toDouble();
            if (!std::isfinite(timestampSeconds) || timestampSeconds < 0.0) {
                continue;
            }

            if (!seekTimeline.empty()) {
                const double lastSeconds = seekTimeline.back().seconds;
                if (timestampSeconds + kSeekEpsilonSeconds < lastSeconds) {
                    continue;
                }
                if (std::abs(timestampSeconds - lastSeconds) <= kSeekEpsilonSeconds) {
                    continue;
                }
            }

            seekTimeline.push_back(SeekPoint {
                    timestampSeconds,
                    order,
                    row
            });
        }
    }

    if (seekTimeline.empty()) {
        seekTimeline.push_back(SeekPoint { 0.0, 0, 0 });
    }
}

void FurnaceDecoder::applyRepeatModeLocked() {
    if (!engine) {
        return;
    }

    const int mode = normalizeRepeatMode(repeatMode.load());
    if (mode == 0) {
        // Stop after first full song pass in non-repeat mode.
        engine->setLoops(1);
    } else {
        engine->setLoops(-1);
    }
}

void FurnaceDecoder::syncToggleChannelsLocked() {
    if (!engine) {
        toggleChannelNames.clear();
        toggleChannelMuted.clear();
        return;
    }

    const int channelCount = std::clamp(engine->getTotalChannelCount(), 0, DIV_MAX_CHANS);
    const int systemLen = std::clamp(static_cast<int>(engine->song.systemLen), 0, DIV_MAX_CHIPS);

    std::unordered_map<int, int> chipTypeCount;
    std::vector<int> chipInstance(static_cast<size_t>(systemLen), 1);

    for (int c = 0; c < systemLen; ++c) {
        const int chansOnChip = engine->song.systemChans[c];
        const DivSystem sys = engine->song.system[c];
        if (chansOnChip > 0 && sys != DIV_SYSTEM_NULL) {
            int count = ++chipTypeCount[static_cast<int>(sys)];
            chipInstance[static_cast<size_t>(c)] = count;
        }
    }

    std::vector<std::string> nextNames;
    nextNames.reserve(static_cast<size_t>(channelCount));

    for (int i = 0; i < channelCount; ++i) {
        std::string voiceName;
        const char* name = engine->getChannelName(i);
        if (name && name[0] != '\0' && std::strcmp(name, "??") != 0) {
            voiceName = name;
        } else {
            const char* shortName = engine->getChannelShortName(i);
            if (shortName && shortName[0] != '\0' && std::strcmp(shortName, "??") != 0) {
                voiceName = shortName;
            }
        }
        voiceName = abbreviateFurnaceVoiceName(cleanFurnaceVoiceName(voiceName));

        int chipIdx = (i < DIV_MAX_CHANS) ? engine->song.dispatchOfChan[i] : 0;
        if (chipIdx < 0 || chipIdx >= systemLen) chipIdx = 0;
        const int firstChan = (i < DIV_MAX_CHANS) ? engine->song.dispatchFirstChan[i] : 0;
        const int chanInChip = std::max(0, i - firstChan);
        DivSystem sys = (i < DIV_MAX_CHANS) ? engine->song.sysOfChan[i] : DIV_SYSTEM_NULL;
        if (sys == DIV_SYSTEM_NULL && chipIdx < systemLen) {
            sys = engine->song.system[chipIdx];
        }

        std::string chipPrefix = shortFurnaceChipName(sys, engine->getSystemName(sys));
        const auto typeIt = chipTypeCount.find(static_cast<int>(sys));
        if (typeIt != chipTypeCount.end() && typeIt->second > 1) {
            const int instance = (chipIdx < static_cast<int>(chipInstance.size()))
                    ? chipInstance[static_cast<size_t>(chipIdx)]
                    : 1;
            chipPrefix += " #" + std::to_string(instance);
        }

        const std::string channelName = isGenericFurnaceVoiceName(voiceName)
                ? ("Ch " + std::to_string(chanInChip + 1))
                : voiceName;
        nextNames.push_back(chipPrefix + " " + channelName);
    }

    if (nextNames == toggleChannelNames &&
        static_cast<int>(toggleChannelMuted.size()) == channelCount) {
        return;
    }

    std::vector<bool> nextMuted(static_cast<size_t>(channelCount), false);
    const int preserved = std::min(channelCount, static_cast<int>(toggleChannelMuted.size()));
    for (int i = 0; i < preserved; ++i) {
        nextMuted[static_cast<size_t>(i)] = toggleChannelMuted[static_cast<size_t>(i)];
    }
    toggleChannelNames = std::move(nextNames);
    toggleChannelMuted = std::move(nextMuted);
}

void FurnaceDecoder::applyToggleChannelMutesLocked() {
    if (!engine || toggleChannelMuted.empty()) {
        return;
    }
    const int channelCount = std::min(
            engine->getTotalChannelCount(),
            static_cast<int>(toggleChannelMuted.size())
    );
    for (int i = 0; i < channelCount; ++i) {
        engine->muteChannel(i, toggleChannelMuted[static_cast<size_t>(i)]);
    }
}

void FurnaceDecoder::applyCoreOptionsLocked(DivEngine* targetEngine) const {
    if (!targetEngine) {
        return;
    }
    targetEngine->setConf("ym2612Core", optionYm2612Core);
    targetEngine->setConf("ym2612CoreRender", optionYm2612Core);
    targetEngine->setConf("snCore", optionSnCore);
    targetEngine->setConf("snCoreRender", optionSnCore);
    targetEngine->setConf("nesCore", optionNesCore);
    targetEngine->setConf("nesCoreRender", optionNesCore);
    targetEngine->setConf("c64Core", optionC64Core);
    targetEngine->setConf("c64CoreRender", optionC64Core);
    targetEngine->setConf("gbQuality", optionGbQuality);
    targetEngine->setConf("gbQualityRender", optionGbQuality);
    targetEngine->setConf("dsidQuality", optionDsidQuality);
    targetEngine->setConf("dsidQualityRender", optionDsidQuality);
    targetEngine->setConf("ayCore", optionAyCore);
    targetEngine->setConf("ayCoreRender", optionAyCore);
}

double FurnaceDecoder::normalizeTimelinePositionLocked(double seconds) const {
    if (!std::isfinite(seconds)) {
        return playbackPositionSeconds;
    }

    double normalized = std::max(0.0, seconds);
    if (!durationReliable || durationSeconds <= 0.0) {
        return normalized;
    }

    const int mode = normalizeRepeatMode(repeatMode.load());
    if (mode == 2) {
        if (loopRegionReliable && loopLengthSeconds > kLoopEpsilonSeconds) {
            if (normalized >= loopStartSeconds) {
                normalized = loopStartSeconds + std::fmod(normalized - loopStartSeconds, loopLengthSeconds);
            }
        } else {
            normalized = std::fmod(normalized, durationSeconds);
        }
    } else if (mode == 1 || mode == 3) {
        normalized = std::fmod(normalized, durationSeconds);
    } else {
        normalized = std::clamp(normalized, 0.0, durationSeconds);
    }

    if (normalized < 0.0) {
        normalized += durationSeconds;
    }
    return normalized;
}

double FurnaceDecoder::normalizeSeekTargetLocked(double seconds) const {
    return normalizeTimelinePositionLocked(std::max(0.0, seconds));
}

bool FurnaceDecoder::seekToTimelineLocked(double targetSeconds) {
    if (!engine || seekTimeline.empty()) {
        return false;
    }

    auto it = std::lower_bound(
            seekTimeline.begin(),
            seekTimeline.end(),
            targetSeconds,
            [](const SeekPoint& point, double value) {
                return point.seconds < value;
            });

    if (it == seekTimeline.end()) {
        it = std::prev(seekTimeline.end());
    } else if (it != seekTimeline.begin() && it->seconds > targetSeconds + kSeekEpsilonSeconds) {
        it = std::prev(it);
    }

    const int order = std::max(0, it->order);
    const int row = std::max(0, it->row);
    if (engine->isPlaying()) {
        engine->stop();
    }
    engine->setOrder(static_cast<unsigned char>(std::clamp(order, 0, 255)));
    engine->playToRow(std::max(0, row));
    return true;
}

int FurnaceDecoder::read(float* buffer, int numFrames) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine || !buffer || numFrames <= 0) {
        return 0;
    }

    if (!engine->isPlaying()) {
        return 0;
    }

    if (static_cast<int>(leftScratch.size()) < numFrames) {
        leftScratch.resize(static_cast<size_t>(numFrames));
    }
    if (static_cast<int>(rightScratch.size()) < numFrames) {
        rightScratch.resize(static_cast<size_t>(numFrames));
    }

    std::fill_n(leftScratch.data(), numFrames, 0.0f);
    std::fill_n(rightScratch.data(), numFrames, 0.0f);
    float* planarOut[2] = { leftScratch.data(), rightScratch.data() };
    const double previousCoreSeconds = engine->getCurTime().toDouble();
    engine->nextBuf(nullptr, planarOut, 0, 2, static_cast<unsigned int>(numFrames));

    for (int i = 0; i < numFrames; ++i) {
        const float left = leftScratch[static_cast<size_t>(i)];
        const float right = rightScratch[static_cast<size_t>(i)];
        buffer[static_cast<size_t>(i * channels)] = left;
        if (channels > 1) {
            buffer[static_cast<size_t>(i * channels + 1)] = right;
        }
    }

    const int mode = normalizeRepeatMode(repeatMode.load());
    const double deltaSeconds = (sampleRateHz > 0)
            ? (static_cast<double>(numFrames) / static_cast<double>(sampleRateHz))
            : 0.0;
    if (mode != timelineRepeatMode) {
        timelineRepeatMode = mode;
        trackRepeatVirtualInitialized = false;
        trackRepeatVirtualSeconds = 0.0;
    }

    const double rawPlaybackSeconds = std::max(0.0, engine->getCurTime().toDouble());
    if (mode == 2 && rawPlaybackSeconds < previousCoreSeconds) {
        notifyLoopPointWrap();
    }

    if ((mode == 1 || mode == 3) && durationReliable && durationSeconds > 0.0) {
        if (!trackRepeatVirtualInitialized) {
            const double initial = std::clamp(playbackPositionSeconds, 0.0, durationSeconds);
            trackRepeatVirtualSeconds = initial;
            trackRepeatVirtualInitialized = true;
        }

        trackRepeatVirtualSeconds = std::max(0.0, trackRepeatVirtualSeconds + deltaSeconds);
        const bool wrappedTrackEnd = trackRepeatVirtualSeconds >= durationSeconds - kLoopEpsilonSeconds;
        if (wrappedTrackEnd) {
            trackRepeatVirtualSeconds = std::fmod(trackRepeatVirtualSeconds, durationSeconds);
            if (trackRepeatVirtualSeconds < 0.0) {
                trackRepeatVirtualSeconds += durationSeconds;
            }
            if (engine->isPlaying()) {
                engine->stop();
            }
            engine->setOrder(0);
            engine->playToRow(0);
            applyRepeatModeLocked();
            if (!engine->isPlaying()) {
                engine->play();
            }
        }

        playbackPositionSeconds = std::clamp(trackRepeatVirtualSeconds, 0.0, durationSeconds);
    } else {
        trackRepeatVirtualInitialized = false;
        trackRepeatVirtualSeconds = 0.0;
        if (mode == 0 &&
            durationReliable &&
            durationSeconds > 0.0 &&
            rawPlaybackSeconds > durationSeconds + kLoopEpsilonSeconds) {
            // Core time can keep increasing after a loop; keep UI timeline continuous
            // and enforce a real terminal stop at track end in no-repeat mode.
            const double continuityBase = std::clamp(playbackPositionSeconds, 0.0, durationSeconds);
            playbackPositionSeconds = std::clamp(continuityBase + deltaSeconds, 0.0, durationSeconds);
            if (playbackPositionSeconds >= durationSeconds - kLoopEpsilonSeconds && engine->isPlaying()) {
                engine->stop();
            }
        } else {
            playbackPositionSeconds = normalizeTimelinePositionLocked(rawPlaybackSeconds);
        }
    }

    if (numFrames > 0 &&
        (!channelScopeState ||
         channelScopeState->tryBeginCapture(
                 std::chrono::duration_cast<std::chrono::nanoseconds>(
                         std::chrono::steady_clock::now().time_since_epoch()
                 ).count()))) {
        captureChannelScopeSnapshotLocked();
    }

    return numFrames;
}

void FurnaceDecoder::seek(double seconds) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return;
    }

    const double targetSeconds = normalizeSeekTargetLocked(seconds);

    if (targetSeconds <= 0.0) {
        if (engine->isPlaying()) {
            engine->stop();
        }
        engine->setOrder(0);
        engine->playToRow(0);
    } else if (!seekToTimelineLocked(targetSeconds)) {
        playbackPositionSeconds = targetSeconds;
        return;
    }

    applyRepeatModeLocked();
    if (!engine->isPlaying()) {
        engine->play();
    }

    const int mode = normalizeRepeatMode(repeatMode.load());
    timelineRepeatMode = mode;
    if ((mode == 1 || mode == 3) && durationReliable && durationSeconds > 0.0) {
        trackRepeatVirtualSeconds = std::clamp(targetSeconds, 0.0, durationSeconds);
        trackRepeatVirtualInitialized = true;
        playbackPositionSeconds = trackRepeatVirtualSeconds;
    } else {
        trackRepeatVirtualInitialized = false;
        trackRepeatVirtualSeconds = 0.0;
        playbackPositionSeconds = normalizeTimelinePositionLocked(engine->getCurTime().toDouble());
    }

    if (!std::isfinite(playbackPositionSeconds) || playbackPositionSeconds < 0.0) {
        playbackPositionSeconds = targetSeconds;
    }
}

double FurnaceDecoder::getDuration() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return durationReliable ? durationSeconds : 0.0;
}

int FurnaceDecoder::getSampleRate() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return sampleRateHz;
}

int FurnaceDecoder::getBitDepth() {
    return 32;
}

std::string FurnaceDecoder::getBitDepthLabel() {
    return "32-bit float";
}

int FurnaceDecoder::getDisplayChannelCount() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (engine) {
        const int count = engine->getTotalChannelCount();
        if (count > 0) return count;
    }
    return channels;
}

int FurnaceDecoder::getChannelCount() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return channels;
}

int FurnaceDecoder::getSubtuneCount() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return subtuneCount;
}

int FurnaceDecoder::getCurrentSubtuneIndex() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return currentSubtuneIndex;
}

bool FurnaceDecoder::selectSubtune(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine || index < 0 || index >= subtuneCount) {
        return false;
    }
    if (index == currentSubtuneIndex) {
        return true;
    }

    engine->changeSongP(static_cast<size_t>(index));
    currentSubtuneIndex = index;
    playbackPositionSeconds = 0.0;
    timelineRepeatMode = normalizeRepeatMode(repeatMode.load());
    trackRepeatVirtualInitialized = false;
    trackRepeatVirtualSeconds = 0.0;
    refreshMetadataLocked();
    refreshTimelineLocked();
    syncToggleChannelsLocked();
    applyToggleChannelMutesLocked();
    applyRepeatModeLocked();
    return engine->play();
}

std::string FurnaceDecoder::getSubtuneTitle(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine || index < 0 || index >= subtuneCount) {
        return "";
    }
    if (index >= 0 && index < static_cast<int>(engine->song.subsong.size())) {
        auto* subSong = engine->song.subsong[static_cast<size_t>(index)];
        if (subSong != nullptr && !subSong->name.empty()) {
            return subSong->name;
        }
    }
    if (subtuneCount <= 1) {
        return title;
    }
    return "Subsong " + std::to_string(index + 1);
}

std::string FurnaceDecoder::getSubtuneArtist(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (index < 0 || index >= subtuneCount) {
        return "";
    }
    return artist;
}

double FurnaceDecoder::getSubtuneDurationSeconds(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (index < 0 || index >= static_cast<int>(subtuneDurations.size())) {
        return 0.0;
    }
    return subtuneDurations[static_cast<size_t>(index)];
}

std::string FurnaceDecoder::getTitle() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return title;
}

std::string FurnaceDecoder::getArtist() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return artist;
}

std::string FurnaceDecoder::getComposer() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return composer;
}

std::string FurnaceDecoder::getGenre() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return genre;
}

std::vector<std::string> FurnaceDecoder::getToggleChannelNames() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    syncToggleChannelsLocked();
    return toggleChannelNames;
}

std::vector<uint8_t> FurnaceDecoder::getToggleChannelAvailability() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    syncToggleChannelsLocked();
    return std::vector<uint8_t>(toggleChannelNames.size(), 1u);
}

void FurnaceDecoder::setToggleChannelMuted(int channelIndex, bool enabled) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    syncToggleChannelsLocked();
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return;
    }
    toggleChannelMuted[static_cast<size_t>(channelIndex)] = enabled;
    if (engine) {
        engine->muteChannel(channelIndex, enabled);
    }
}

bool FurnaceDecoder::getToggleChannelMuted(int channelIndex) const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return false;
    }
    return toggleChannelMuted[static_cast<size_t>(channelIndex)];
}

void FurnaceDecoder::clearToggleChannelMutes() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (toggleChannelMuted.empty()) {
        return;
    }
    std::fill(toggleChannelMuted.begin(), toggleChannelMuted.end(), false);
    if (engine) {
        engine->unmuteAll();
    }
}

void FurnaceDecoder::setOutputSampleRate(int sampleRateHzValue) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    requestedSampleRateHz = clampSampleRate(sampleRateHzValue > 0 ? sampleRateHzValue : 44100);
}

void FurnaceDecoder::setOption(const char* name, const char* value) {
    if (!name) {
        return;
    }

    std::lock_guard<std::mutex> lock(decodeMutex);
    if (std::strcmp(name, "furnace.ym2612_core") == 0) {
        optionYm2612Core = std::clamp(parseIntOptionString(value, optionYm2612Core), 0, 2);
    } else if (std::strcmp(name, "furnace.sn_core") == 0) {
        optionSnCore = std::clamp(parseIntOptionString(value, optionSnCore), 0, 1);
    } else if (std::strcmp(name, "furnace.nes_core") == 0) {
        optionNesCore = std::clamp(parseIntOptionString(value, optionNesCore), 0, 1);
    } else if (std::strcmp(name, "furnace.c64_core") == 0) {
        optionC64Core = std::clamp(parseIntOptionString(value, optionC64Core), 0, 2);
    } else if (std::strcmp(name, "furnace.gb_quality") == 0) {
        optionGbQuality = std::clamp(parseIntOptionString(value, optionGbQuality), 0, 5);
    } else if (std::strcmp(name, "furnace.dsid_quality") == 0) {
        optionDsidQuality = std::clamp(parseIntOptionString(value, optionDsidQuality), 0, 5);
    } else if (std::strcmp(name, "furnace.ay_core") == 0) {
        optionAyCore = std::clamp(parseIntOptionString(value, optionAyCore), 0, 1);
    } else if (std::strcmp(name, "furnace.scope_dc_block") == 0) {
        scopeDcBlockEnabled = parseBoolOptionString(value, scopeDcBlockEnabled);
    } else {
        return;
    }

    if (engine) {
        applyCoreOptionsLocked(engine.get());
    }
}

int FurnaceDecoder::getOptionApplyPolicy(const char* name) const {
    if (!name) {
        return OPTION_APPLY_LIVE;
    }
    if (std::strcmp(name, "furnace.scope_dc_block") == 0) {
        return OPTION_APPLY_LIVE;
    }
    if (std::strcmp(name, "furnace.ym2612_core") == 0 ||
        std::strcmp(name, "furnace.sn_core") == 0 ||
        std::strcmp(name, "furnace.nes_core") == 0 ||
        std::strcmp(name, "furnace.c64_core") == 0 ||
        std::strcmp(name, "furnace.gb_quality") == 0 ||
        std::strcmp(name, "furnace.dsid_quality") == 0 ||
        std::strcmp(name, "furnace.ay_core") == 0) {
        return OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
    }
    return OPTION_APPLY_LIVE;
}

void FurnaceDecoder::setRepeatMode(int mode) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    const int normalizedMode = normalizeRepeatMode(mode);
    repeatMode.store(normalizedMode);
    applyRepeatModeLocked();
    timelineRepeatMode = normalizedMode;
    if (normalizedMode == 1 || normalizedMode == 3) {
        // Initialize on next audio read from current on-screen timeline position.
        trackRepeatVirtualInitialized = false;
        trackRepeatVirtualSeconds = 0.0;
    } else {
        trackRepeatVirtualInitialized = false;
        trackRepeatVirtualSeconds = 0.0;
    }
}

int FurnaceDecoder::getRepeatModeCapabilities() const {
    return REPEAT_CAP_TRACK | REPEAT_CAP_LOOP_POINT;
}

int FurnaceDecoder::getPlaybackCapabilities() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    int caps = PLAYBACK_CAP_SEEK |
               PLAYBACK_CAP_LIVE_REPEAT_MODE |
               PLAYBACK_CAP_DIRECT_SEEK |
               PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
    if (durationReliable) {
        caps |= PLAYBACK_CAP_RELIABLE_DURATION;
    }
    return caps;
}

double FurnaceDecoder::getPlaybackPositionSeconds() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return -1.0;
    }

    const int mode = normalizeRepeatMode(repeatMode.load());
    if ((mode == 1 || mode == 3) && durationReliable && durationSeconds > 0.0 && trackRepeatVirtualInitialized) {
        playbackPositionSeconds = std::clamp(trackRepeatVirtualSeconds, 0.0, durationSeconds);
        return playbackPositionSeconds;
    }

    playbackPositionSeconds = normalizeTimelinePositionLocked(playbackPositionSeconds);
    return playbackPositionSeconds;
}

AudioDecoder::TimelineMode FurnaceDecoder::getTimelineMode() const {
    return TimelineMode::Discontinuous;
}

void FurnaceDecoder::captureChannelScopeSnapshotLocked() {
    if (!engine || !channelScopeState) {
        return;
    }

    const int totalChannels = std::clamp(engine->song.chans, 0, kMaxChannelScopeChannels);
    if (totalChannels <= 0) {
        channelScopeState->clear();
        return;
    }

    std::vector<float> raw(
            static_cast<size_t>(totalChannels) * ChannelScopeSharedState::kMaxSamples,
            0.0f
    );
    std::vector<float> vu(static_cast<size_t>(totalChannels), 0.0f);
    const int trailingSamples = std::clamp(sampleRateHz / 50, 64, 2048);
    if (scopeDcEstimate.size() != static_cast<size_t>(totalChannels)) {
        scopeDcEstimate.assign(static_cast<size_t>(totalChannels), 0.0f);
    }

    for (int channel = 0; channel < totalChannels; ++channel) {
        const size_t channelOffset =
                static_cast<size_t>(channel) * ChannelScopeSharedState::kMaxSamples;
        captureFurnaceOscBufferWindow(
                engine->getOscBuffer(channel),
                sampleRateHz,
                raw.data() + channelOffset,
                ChannelScopeSharedState::kMaxSamples
        );

        const float gain = furnaceChannelScopeGain(engine->song.sysOfChan[channel]);
        float* samples = raw.data() + channelOffset;
        if (!scopeDcBlockEnabled) {
            if (gain != 1.0f) {
                for (int sample = 0; sample < ChannelScopeSharedState::kMaxSamples; ++sample) {
                    samples[sample] *= gain;
                }
            }
        } else {
            // Taps arrive raw from the osc buffer; center them with a
            // persistent one-pole follower instead of per-window means.
            float& dc = scopeDcEstimate[static_cast<size_t>(channel)];
            for (int sample = 0; sample < ChannelScopeSharedState::kMaxSamples; ++sample) {
                dc += (samples[sample] - dc) * kFurnaceScopeDcFollow;
                samples[sample] = (samples[sample] - dc) * gain;
            }
        }

        float peak = 0.0f;
        const int start = std::max(0, ChannelScopeSharedState::kMaxSamples - trailingSamples);
        for (int sample = start; sample < ChannelScopeSharedState::kMaxSamples; ++sample) {
            peak = std::max(
                    peak,
                    std::abs(raw[channelOffset + static_cast<size_t>(sample)])
            );
        }
        vu[static_cast<size_t>(channel)] = std::clamp(peak, 0.0f, 1.0f);
    }

    channelScopeState->publish(raw, vu, totalChannels, ++channelScopeSourceSerial, true);
}

std::string FurnaceDecoder::getFormatNameInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return formatName;
}

int FurnaceDecoder::getSongVersionInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    return std::max(0, static_cast<int>(engine->song.version));
}

std::string FurnaceDecoder::getSystemNameInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return "";
    }
    if (engine->song.systemName.empty()) {
        return "";
    }
    return std::string("1. ") + engine->song.systemName;
}

std::string FurnaceDecoder::getSystemNamesInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return "";
    }

    const int count = std::min(std::max(0, static_cast<int>(engine->song.systemLen)), DIV_MAX_CHIPS);
    std::vector<std::string> names;
    for (int i = 0; i < count; ++i) {
        const char* systemName = engine->getSystemName(engine->song.system[i]);
        if (!systemName || systemName[0] == '\0') {
            continue;
        }
        names.emplace_back(systemName);
    }

    if (!names.empty()) {
        std::string numberedList;
        for (size_t i = 0; i < names.size(); ++i) {
            if (!numberedList.empty()) {
                numberedList += '\n';
            }
            numberedList += std::to_string(i + 1);
            numberedList += ". ";
            numberedList += names[i];
        }
        return numberedList;
    }
    return engine->song.systemName;
}

int FurnaceDecoder::getSystemCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    return std::max(0, static_cast<int>(engine->song.systemLen));
}

int FurnaceDecoder::getSongChannelCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    return std::max(0, engine->song.chans);
}

int FurnaceDecoder::getInstrumentCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    return std::max(0, engine->song.insLen);
}

int FurnaceDecoder::getWavetableCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    return std::max(0, engine->song.waveLen);
}

int FurnaceDecoder::getSampleCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    return std::max(0, engine->song.sampleLen);
}

int FurnaceDecoder::getOrderCountInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine || !engine->curSubSong) {
        return 0;
    }
    return std::max(0, engine->curSubSong->ordersLen);
}

int FurnaceDecoder::getRowsPerPatternInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine || !engine->curSubSong) {
        return 0;
    }
    return std::max(0, engine->curSubSong->patLen);
}

int FurnaceDecoder::getCurrentOrderInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return -1;
    }
    return std::max(0, static_cast<int>(engine->getOrder()));
}

int FurnaceDecoder::getCurrentRowInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return -1;
    }
    return std::max(0, engine->getRow());
}

int FurnaceDecoder::getCurrentTickInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return -1;
    }
    int order = 0;
    int row = 0;
    int tick = 0;
    int speed = 0;
    engine->getPlayPosTick(order, row, tick, speed);
    return std::max(0, tick);
}

int FurnaceDecoder::getCurrentSpeedInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    int order = 0;
    int row = 0;
    int tick = 0;
    int speed = 0;
    engine->getPlayPosTick(order, row, tick, speed);
    return std::max(0, speed);
}

int FurnaceDecoder::getGrooveLengthInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0;
    }
    return std::max(0, static_cast<int>(engine->getSpeeds().len));
}

float FurnaceDecoder::getCurrentHzInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return 0.0f;
    }
    const float hz = engine->getCurHz();
    if (!std::isfinite(hz) || hz <= 0.0f) {
        return 0.0f;
    }
    return hz;
}

std::string FurnaceDecoder::getInstrumentNamesInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return "";
    }

    std::string names;
    const int count = std::max(
            std::max(0, engine->song.insLen),
            static_cast<int>(engine->song.ins.size())
    );
    for (int i = 0; i < count; ++i) {
        if (!names.empty()) {
            names.push_back('\n');
        }
        names.append(std::to_string(i + 1));
        names.append(". ");
        if (i < static_cast<int>(engine->song.ins.size()) && engine->song.ins[static_cast<size_t>(i)] != nullptr) {
            names.append(engine->song.ins[static_cast<size_t>(i)]->name);
        }
    }
    return names;
}

std::string FurnaceDecoder::getSampleNamesInfo() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine) {
        return "";
    }

    std::string names;
    const int count = std::max(
            std::max(0, engine->song.sampleLen),
            static_cast<int>(engine->song.sample.size())
    );
    for (int i = 0; i < count; ++i) {
        if (!names.empty()) {
            names.push_back('\n');
        }
        names.append(std::to_string(i + 1));
        names.append(". ");
        if (i < static_cast<int>(engine->song.sample.size()) &&
            engine->song.sample[static_cast<size_t>(i)] != nullptr) {
            names.append(engine->song.sample[static_cast<size_t>(i)]->name);
        }
    }
    return names;
}

int FurnaceDecoder::getChannelScopeTextCapabilities() const {
    return AudioDecoder::kScopeTextNote |
           AudioDecoder::kScopeTextVolume |
           AudioDecoder::kScopeTextEffects |
           AudioDecoder::kScopeTextInstrument |
           AudioDecoder::kScopeTextSample;
}

std::vector<int32_t> FurnaceDecoder::getChannelScopeTextState(int maxChannels) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!engine || !engine->curSubSong) {
        return {};
    }

    const int totalChannels = std::clamp(engine->song.chans, 0, kMaxChannelScopeChannels);
    if (totalChannels <= 0) {
        return {};
    }

    const int requestedChannels = std::clamp(maxChannels, 1, kMaxChannelScopeChannels);
    const int channelsToWrite = std::min(totalChannels, requestedChannels);
    std::vector<int32_t> flat(static_cast<size_t>(channelsToWrite * kChannelScopeTextStride), -1);

    int order = 0;
    int row = 0;
    int tick = 0;
    int speed = 0;
    engine->getPlayPosTick(order, row, tick, speed);
    const int currentOrder = std::clamp(order, 0, std::max(0, engine->curSubSong->ordersLen - 1));
    const int currentRow = std::clamp(row, 0, std::max(0, engine->curSubSong->patLen - 1));

    for (int channel = 0; channel < channelsToWrite; ++channel) {
        const size_t base = static_cast<size_t>(channel * kChannelScopeTextStride);
        const DivChannelState* channelState = engine->getChanState(channel);

        int patternNote = -1;
        int patternInstrument = -1;
        int patternVolume = -1;
        int patternEffectPrimary = -1;
        int patternEffectPrimaryParam = -1;
        int patternEffectSecondary = -1;
        int patternEffectSecondaryParam = -1;

        if (currentOrder < engine->curSubSong->ordersLen && currentRow < engine->curSubSong->patLen) {
            const int patternIndex = engine->curSubSong->orders.ord[channel][currentOrder];
            DivPattern* pattern = engine->curSubSong->pat[channel].getPattern(patternIndex, false);
            if (pattern != nullptr) {
                patternNote = pattern->newData[currentRow][DIV_PAT_NOTE];
                patternInstrument = pattern->newData[currentRow][DIV_PAT_INS];
                patternVolume = pattern->newData[currentRow][DIV_PAT_VOL];
                const int effectCols = std::clamp(
                        static_cast<int>(engine->curSubSong->pat[channel].effectCols),
                        0,
                        8
                );
                if (effectCols > 0) {
                    patternEffectPrimary = pattern->newData[currentRow][DIV_PAT_FX(0)];
                    patternEffectPrimaryParam = pattern->newData[currentRow][DIV_PAT_FXVAL(0)];
                    if (patternEffectPrimary >= 0 && patternEffectPrimaryParam < 0) {
                        patternEffectPrimaryParam = 0;
                    }
                }
                if (effectCols > 1) {
                    patternEffectSecondary = pattern->newData[currentRow][DIV_PAT_FX(1)];
                    patternEffectSecondaryParam = pattern->newData[currentRow][DIV_PAT_FXVAL(1)];
                    if (patternEffectSecondary >= 0 && patternEffectSecondaryParam < 0) {
                        patternEffectSecondaryParam = 0;
                    }
                }
            }
        }

        const int note = normalizeFurnaceDisplayNote(
                patternNote >= 0 ? patternNote : (channelState != nullptr ? channelState->note : -1)
        );
        const int instrument = normalizeFurnaceAssetIndex(
                patternInstrument >= 0 ? patternInstrument : (channelState != nullptr ? channelState->lastIns : -1)
        );
        const DivSamplePos samplePos = engine->getSamplePos(channel);
        const int sample = normalizeFurnaceAssetIndex(samplePos.sample);

        // DivChannelState::volume is the live 8.8 level after slides and
        // envelopes; the row's volume column is the authored command value.
        const int maxVolume = std::max(1, engine->getMaxVolumeChan(channel));
        const int volume = patternVolume >= 0
                ? std::clamp((patternVolume * 255) / maxVolume, 0, 255)
                : -1;

        int flags = 0;
        if ((channelState != nullptr && (channelState->keyOn || channelState->releasing || channelState->doNote)) ||
            note > 0 ||
            instrument > 0 ||
            sample > 0 ||
            volume >= 0 ||
            patternEffectPrimary >= 0 ||
            patternEffectSecondary >= 0 ||
            isFurnaceSpecialNote(patternNote)) {
            flags |= kChannelScopeTextFlagActive;
        }

        flat[base + 0] = channel;
        flat[base + 1] = note;
        flat[base + 2] = volume;
        flat[base + 3] = patternEffectPrimary >= 0
                ? (kFurnaceEffectCodeSentinel | (patternEffectPrimary & 0xFF))
                : 0;
        flat[base + 4] = patternEffectPrimary >= 0 ? (patternEffectPrimaryParam & 0xFF) : -1;
        flat[base + 5] = patternEffectSecondary >= 0
                ? (kFurnaceEffectCodeSentinel | (patternEffectSecondary & 0xFF))
                : 0;
        flat[base + 6] = patternEffectSecondary >= 0 ? (patternEffectSecondaryParam & 0xFF) : -1;
        flat[base + 7] = instrument;
        flat[base + 8] = sample;
        flat[base + 9] = flags;
    }
    return flat;
}

std::vector<std::string> FurnaceDecoder::getSupportedExtensions() {
    return {
            "fur",
            "dmf",
            "ftm",
            "dnm",
            "dnft",
            "eft",
            "fc",
            "tfm",
            "tfe",
            "mod",
            "xm",
            "s3m",
            "it"
    };
}

std::string FurnaceDecoder::getCoreStringInfo(const char* name) {
    if (name == nullptr) return "";
    if (std::strcmp(name, "instrumentNames") == 0) return getInstrumentNamesInfo();
    if (std::strcmp(name, "sampleNames") == 0) return getSampleNamesInfo();
    if (std::strcmp(name, "formatName") == 0) return getFormatNameInfo();
    if (std::strcmp(name, "systemName") == 0) return getSystemNameInfo();
    if (std::strcmp(name, "systemNames") == 0) return getSystemNamesInfo();
    return "";
}

int FurnaceDecoder::getCoreIntInfo(const char* name, int fallback) {
    if (name == nullptr) return fallback;
    if (std::strcmp(name, "songVersion") == 0) return getSongVersionInfo();
    if (std::strcmp(name, "systemCount") == 0) return getSystemCountInfo();
    if (std::strcmp(name, "songChannelCount") == 0) return getSongChannelCountInfo();
    if (std::strcmp(name, "instrumentCount") == 0) return getInstrumentCountInfo();
    if (std::strcmp(name, "wavetableCount") == 0) return getWavetableCountInfo();
    if (std::strcmp(name, "sampleCount") == 0) return getSampleCountInfo();
    if (std::strcmp(name, "orderCount") == 0) return getOrderCountInfo();
    if (std::strcmp(name, "rowsPerPattern") == 0) return getRowsPerPatternInfo();
    if (std::strcmp(name, "currentOrder") == 0) return getCurrentOrderInfo();
    if (std::strcmp(name, "currentRow") == 0) return getCurrentRowInfo();
    if (std::strcmp(name, "currentTick") == 0) return getCurrentTickInfo();
    if (std::strcmp(name, "currentSpeed") == 0) return getCurrentSpeedInfo();
    if (std::strcmp(name, "grooveLength") == 0) return getGrooveLengthInfo();
    return fallback;
}

float FurnaceDecoder::getCoreFloatInfo(const char* name, float fallback) {
    if (name == nullptr) return fallback;
    if (std::strcmp(name, "currentHz") == 0) return getCurrentHzInfo();
    return fallback;
}
