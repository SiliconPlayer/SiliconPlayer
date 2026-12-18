#include "AyflyDecoder.h"

#define SP_LOG_MODULE "AyflyDecoder"
#include "../SiliconLog.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <filesystem>
#include <fstream>
#include <type_traits>

#include <ayfly/ayfly.h>

namespace {
constexpr int kBytesPerFrame = 4; // 16-bit stereo
// Chip DAC full scale: init_levels[15] / 6, AY and YM agree (65535/6).
constexpr float kAyTapFullScale = 1.0f / 10922.5f;
// Full-volume channels reach full scale; 40% keeps the default 240% scope
// gain under the ceiling (peak x gain = 0.96) with DC removal disabled.
constexpr float kAyScopeHeadroom = 0.4f;

static_assert(std::is_same<AY_CHAR, wchar_t>::value,
              "ayfly must be compiled with UNICODE/_UNICODE like the library");

std::string ayTextToUtf8(const wchar_t* text) {
    // bionic wide strings are UTF-32, so code points can be encoded directly.
    std::string out;
    if (text == nullptr) return out;
    for (const wchar_t* p = text; *p != L'\0'; ++p) {
        const unsigned int cp = static_cast<unsigned int>(*p);
        if (cp >= 0xD800 && cp <= 0xDFFF) continue;
        if (cp > 0x10FFFF) continue;
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }
    return out;
}

int parseIntString(const std::string& value, int fallback) {
    try {
        return std::stoi(value);
    } catch (...) {
        return fallback;
    }
}

int clampRenderRate(int sampleRateHz) {
    return std::clamp(sampleRateHz, 8000, 192000);
}

std::string normalizeFormatName(const wchar_t* format) {
    std::string out = ayTextToUtf8(format);
    if (!out.empty() && out[0] == '.') out.erase(0, 1);
    for (char& c : out) {
        if (c >= 'a' && c <= 'z') c = static_cast<char>(c - 'a' + 'A');
    }
    return out;
}
}

AyflyDecoder::AyflyDecoder() = default;

AyflyDecoder::~AyflyDecoder() {
    close();
}

// Called from inside ay_rendersongbuffer: returning true stops the pull loop
// at the end of the song, false loops back to the song's loop point.
bool AyflyDecoder::onSongElapsed(void* arg) {
    AyflyDecoder* self = static_cast<AyflyDecoder*>(arg);
    const bool loopForever = self->repeatMode == 2 || self->duration <= 0.0;
    return !loopForever;
}

bool AyflyDecoder::open(const char* path) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeLocked();

    if (path == nullptr || path[0] == '\0') return false;

    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file.is_open()) {
        LOGE("Failed to open file: %s", path);
        return false;
    }
    const std::streamsize size = file.tellg();
    if (size <= 0) {
        LOGE("File is empty: %s", path);
        return false;
    }
    file.seekg(0, std::ios::beg);
    fileBuffer.resize(static_cast<size_t>(size));
    if (!file.read(fileBuffer.data(), size)) {
        LOGE("Failed to read file: %s", path);
        return false;
    }

    if (!createSongLocked(path)) {
        LOGE("Failed to detect song: %s", path);
        return false;
    }
    if (title.empty()) {
        title = std::filesystem::path(path).stem().string();
    }

    LOGD("Opened song: %s, duration: %.2f, channels: %d", path, duration, sourceChannels);
    return true;
}

bool AyflyDecoder::createSongLocked(const char* path) {
    renderSampleRate = clampRenderRate(requestedSampleRateHz);

    // In-memory loads carry no path, so detection needs the extension hint
    // that path loads fall back on when a content detector rejects a file.
    std::wstring typeHint;
    const std::string ext = std::filesystem::path(path).extension().string();
    if (!ext.empty() &&
        std::all_of(ext.begin(), ext.end(), [](unsigned char c) { return c < 0x80; })) {
        typeHint.assign(ext.begin(), ext.end());
    }

    song = ay_initsongindirect(
            reinterpret_cast<unsigned char*>(fileBuffer.data()),
            static_cast<unsigned long>(renderSampleRate),
            static_cast<unsigned long>(fileBuffer.size()),
            nullptr,
            typeHint.empty() ? nullptr : typeHint.c_str());
    if (song == nullptr) return false;
    applyOptionsLocked();

    title = ayTextToUtf8(ay_getsongname(song));
    artist = ayTextToUtf8(ay_getsongauthor(song));
    const unsigned long lengthTicks = ay_getsonglength(song);
    duration = lengthTicks > 0 ? static_cast<double>(lengthTicks) / tickRate : 0.0;
    sourceChannels = ay_ists(song) ? 6 : 3;
    static const char* kChannelLabels[6] = {"A", "B", "C", "A2", "B2", "C2"};
    toggleChannelNames.assign(kChannelLabels, kChannelLabels + sourceChannels);
    toggleChannelMuted.assign(static_cast<size_t>(sourceChannels), 0);
    formatName = normalizeFormatName(ay_getsongformat(song));
    if (formatName == "AY" && !ay_ists(song)) {
        sourceChannels = 4;
        toggleChannelNames = {"A", "B", "C", "Beeper"};
        toggleChannelMuted.assign(static_cast<size_t>(sourceChannels), 0);
    }
    if (formatName == "VTX" && lengthTicks == 0) {
        // Corrupt VTX files are zeroed out at init; fail the open instead
        // of loading a silent endless track.
        return false;
    }
    subsongCount = static_cast<int>(ay_getsubsongcount(song));
    currentSubsong = static_cast<int>(ay_getsubsong(song));
    if (subsongCount > 1) {
        // Name and length only follow the selected subsong, so visit every
        // subsong once here and return to the default selection afterwards.
        subsongTitles.resize(static_cast<size_t>(subsongCount));
        subsongDurations.resize(static_cast<size_t>(subsongCount));
        for (int i = 0; i < subsongCount; ++i) {
            if (!ay_setsubsong(song, static_cast<unsigned long>(i))) continue;
            subsongTitles[static_cast<size_t>(i)] = ayTextToUtf8(ay_getsongname(song));
            subsongDurations[static_cast<size_t>(i)] =
                    static_cast<double>(ay_getsonglength(song)) / tickRate;
        }
        ay_setsubsong(song, static_cast<unsigned long>(currentSubsong));
    }
    ended = false;
    ay_setelapsedcallback(song, &AyflyDecoder::onSongElapsed, this);
    return true;
}

void AyflyDecoder::close() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeLocked();
}

void AyflyDecoder::closeLocked() {
    if (song != nullptr) {
        ay_closesong(&song);
    }
    fileBuffer.clear();
    fileBuffer.shrink_to_fit();
    mixBuffer.clear();
    mixBuffer.shrink_to_fit();
    duration = 0.0;
    sourceChannels = 0;
    ended = false;
    title.clear();
    artist.clear();
    formatName.clear();
    subsongCount = 1;
    currentSubsong = 0;
    subsongTitles.clear();
    subsongDurations.clear();
    toggleChannelNames.clear();
    toggleChannelMuted.clear();
    channelScopeSourceSerial = 0;
    channelScopeLastReadNs = 0;
    if (channelScopeState) {
        channelScopeState->clear();
    }
}

int AyflyDecoder::read(float* buffer, int numFrames) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (song == nullptr || buffer == nullptr || numFrames <= 0) return 0;
    if (ended) return 0;

    const size_t totalBytes = static_cast<size_t>(numFrames) * kBytesPerFrame;
    if (mixBuffer.size() < totalBytes) {
        mixBuffer.resize(totalBytes);
    }

    // The renderer stops on a short buffer only when the song ran out, so a
    // zero return is the terminal event; anything else is decimation rounding.
    int framesFilled = 0;
    bool resumedAfterStop = false;
    while (framesFilled < numFrames) {
        const size_t offset = static_cast<size_t>(framesFilled) * kBytesPerFrame;
        const unsigned long written = ay_rendersongbuffer(
                song, mixBuffer.data() + offset,
                static_cast<unsigned long>(totalBytes - offset));
        if (written == 0) {
            // The stop flag clears only on seek, so entering loop-point repeat
            // after the song already stopped resumes from the loop point.
            if (repeatMode == 2 && !resumedAfterStop) {
                resumedAfterStop = true;
                ay_seeksong(song, static_cast<long>(ay_getsongloop(song)));
                notifyLoopPointWrap();
                applyOptionsLocked();
                continue;
            }
            ended = true;
            break;
        }
        framesFilled += static_cast<int>(written / kBytesPerFrame);
    }

    const int16_t* in = reinterpret_cast<const int16_t*>(mixBuffer.data());
    const int samples = framesFilled * 2;
    for (int i = 0; i < samples; ++i) {
        buffer[i] = static_cast<float>(in[i]) / 32768.0f;
    }

    channelScopeLastReadNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch()
    ).count();
    if (!channelScopeState ||
        channelScopeState->tryBeginCapture(channelScopeLastReadNs, sourceChannels)) {
        channelScopeSourceSerial++;
        captureChannelScopeSnapshotLocked();
    }
    return framesFilled;
}

void AyflyDecoder::captureChannelScopeSnapshotLocked() {
    if (!channelScopeState || song == nullptr) return;
    const int totalChannels = std::clamp(sourceChannels, 0, 6);
    if (totalChannels <= 0) return;

    const int maxSamples = ChannelScopeSharedState::kMaxSamples;
    thread_local std::vector<float> scratchRaw;
    thread_local std::vector<float> scratchVu;
    scratchRaw.assign(static_cast<size_t>(totalChannels) * maxSamples, 0.0f);
    scratchVu.assign(static_cast<size_t>(totalChannels), 0.0f);

    for (int ch = 0; ch < totalChannels; ++ch) {
        float* dest = scratchRaw.data() + static_cast<size_t>(ch) * maxSamples;
        const bool isBeeper = formatName == "AY" && !ay_ists(song) && ch == 3;
        if (isBeeper) {
            ay_getbeeperscope(song, dest, static_cast<unsigned long>(maxSamples));
            scratchVu[static_cast<size_t>(ch)] = std::clamp(
                    ay_getbeeperlevel(song) * kAyTapFullScale, 0.0f, 1.0f);
        } else {
            ay_getchannelscope(song, static_cast<unsigned char>(ch),
                               dest, static_cast<unsigned long>(maxSamples));
            // Taps arrive pre-centered from the core; VU reads the DAC level.
            scratchVu[static_cast<size_t>(ch)] = std::clamp(
                    ay_getchannellevel(song, static_cast<unsigned char>(ch)) * kAyTapFullScale,
                    0.0f, 1.0f);
        }
        for (int i = 0; i < maxSamples; ++i) {
            dest[i] = std::clamp(dest[i] * kAyTapFullScale * kAyScopeHeadroom,
                                 -1.0f, 1.0f);
        }
    }

    channelScopeState->publish(scratchRaw, scratchVu, totalChannels,
                               channelScopeSourceSerial, true);
}

void AyflyDecoder::seek(double seconds) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (song == nullptr) return;
    double target = std::max(0.0, seconds);
    if (duration > 0.0) {
        target = std::min(target, duration);
    }
    // Positions are tick counts; the library re-executes ticks to the target.
    ay_seeksong(song, static_cast<long>(std::llround(target * tickRate)));
    applyOptionsLocked(); // rewindsong may reinit the song's default parameters
    ended = false;
}

double AyflyDecoder::getDuration() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return duration;
}

int AyflyDecoder::getSampleRate() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return renderSampleRate;
}

int AyflyDecoder::getBitDepth() {
    return 16;
}

std::string AyflyDecoder::getBitDepthLabel() {
    return "16-bit";
}

int AyflyDecoder::getChannelCount() {
    return 2;
}

int AyflyDecoder::getDisplayChannelCount() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return sourceChannels;
}

int AyflyDecoder::getSourceChannelCount() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return sourceChannels > 0 ? sourceChannels : 3;
}

int AyflyDecoder::getSubtuneCount() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return subsongCount;
}

int AyflyDecoder::getCurrentSubtuneIndex() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return currentSubsong;
}

bool AyflyDecoder::selectSubtune(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (song == nullptr || index < 0 || index >= subsongCount) return false;
    if (index == currentSubsong) return true;
    if (!ay_setsubsong(song, static_cast<unsigned long>(index))) return false;
    applyOptionsLocked();
    currentSubsong = index;
    title = ayTextToUtf8(ay_getsongname(song));
    const unsigned long lengthTicks = ay_getsonglength(song);
    duration = lengthTicks > 0 ? static_cast<double>(lengthTicks) / tickRate : 0.0;
    ended = false;
    return true;
}

std::string AyflyDecoder::getSubtuneTitle(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (index < 0 || index >= static_cast<int>(subsongTitles.size())) return "";
    return subsongTitles[static_cast<size_t>(index)];
}

std::string AyflyDecoder::getSubtuneArtist(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (index < 0 || index >= subsongCount) return "";
    return artist;
}

double AyflyDecoder::getSubtuneDurationSeconds(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (index < 0 || index >= static_cast<int>(subsongDurations.size())) return 0.0;
    return subsongDurations[static_cast<size_t>(index)];
}

std::string AyflyDecoder::getCoreStringInfo(const char* name) {
    if (name == nullptr) return "";
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (song == nullptr) return "";
    const std::string key(name);
    if (key == "formatName") return formatName;
    if (key == "chipName") return ay_getchiptype(song) != 0 ? "YM2149" : "AY-3-8910";
    if (key == "playerName") {
        return static_cast<const AYSongInfo*>(song)->is_z80 ? "Z80" : "Software";
    }
    if (key == "mixerName") {
        switch (ay_getmixtype(song)) {
        case AY_ABC: return "ABC";
        case AY_ACB: return "ACB";
        case AY_BAC: return "BAC";
        case AY_BCA: return "BCA";
        case AY_CAB: return "CAB";
        case AY_CBA: return "CBA";
        default: return "";
        }
    }
    return "";
}

int AyflyDecoder::getCoreIntInfo(const char* name, int fallback) {
    if (name == nullptr) return fallback;
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (song == nullptr) return fallback;
    const std::string key(name);
    if (key == "channelCount") return sourceChannels > 0 ? sourceChannels : 3;
    if (key == "subsongCount") return subsongCount;
    if (key == "currentSubsong") return currentSubsong;
    if (key == "loopPointMs") {
        const unsigned long loop = ay_getsongloop(song);
        return loop > 0 ? static_cast<int>(static_cast<double>(loop) * 1000.0 / tickRate) : 0;
    }
    if (key == "interruptHz") {
        const double hz = ay_getintfreq(song);
        return hz > 0.0 ? static_cast<int>(hz + 0.5) : fallback;
    }
    return fallback;
}

void AyflyDecoder::applyOptionsLocked() {
    if (song == nullptr) return;
    ay_setoversample(song, static_cast<unsigned long>(oversample));
    if (chipType >= 0) ay_setchiptype(song, static_cast<unsigned char>(chipType));
    if (mixType >= 0) ay_setmixtype(song, static_cast<AYMixTypes>(mixType));
    // The chip mixes with crossfeed, the complement of the separation the
    // player shows: 100% is every channel on one side only.
    const float crossfeed = static_cast<float>(100 - separationPercent) / 100.0f;
    ay_setcrossfeed(song, crossfeed);
    if (ay_ists(song)) ay_setcrossfeed(song, crossfeed, 1);
    if (intFreqHz > 0) ay_setintfreq(song, static_cast<float>(intFreqHz));
    refreshTickRateLocked();
    applyToggleChannelMutesLocked(); // seeks reinit chip state
}

void AyflyDecoder::refreshTickRateLocked() {
    tickRate = intFreqHz > 0 ? static_cast<double>(intFreqHz)
                             : (song != nullptr ? static_cast<double>(ay_getintfreq(song)) : 50.0);
}

void AyflyDecoder::setOption(const char* name, const char* value) {
    if (name == nullptr || value == nullptr) return;
    std::lock_guard<std::mutex> lock(decodeMutex);
    const std::string key(name);
    const double previousTickRate = tickRate;
    if (key == "ayfly.oversample") {
        oversample = std::clamp(parseIntString(value, 1), 1, 8);
    } else if (key == "ayfly.chip_type") {
        chipType = std::clamp(parseIntString(value, -1), -1, 1);
    } else if (key == "ayfly.mix_type") {
        mixType = std::clamp(parseIntString(value, -1), -1, 5);
    } else if (key == "ayfly.int_freq") {
        intFreqHz = std::clamp(parseIntString(value, 0), 0, 1000);
    } else if (key == "ayfly.stereo_separation") {
        separationPercent = std::clamp(parseIntString(value, 67), 0, 100);
    } else {
        return;
    }
    applyOptionsLocked();
    if (tickRate != previousTickRate && song != nullptr) {
        // Durations are tick counts; only the seconds divisor changed.
        const unsigned long lengthTicks = ay_getsonglength(song);
        duration = lengthTicks > 0 ? static_cast<double>(lengthTicks) / tickRate : 0.0;
        for (double& cached : subsongDurations) {
            cached = cached * previousTickRate / tickRate;
        }
    }
}

std::string AyflyDecoder::getTitle() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return title;
}

std::string AyflyDecoder::getArtist() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return artist;
}

void AyflyDecoder::setOutputSampleRate(int sampleRate) {
    if (sampleRate <= 0) return;
    std::lock_guard<std::mutex> lock(decodeMutex);
    // Applied when the next song opens; the engine resamples to the output rate.
    requestedSampleRateHz = clampRenderRate(sampleRate);
}

void AyflyDecoder::setRepeatMode(int mode) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    repeatMode = mode;
    if (mode == 2) {
        ended = false;
    }
}

double AyflyDecoder::getPlaybackPositionSeconds() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (song == nullptr) return -1.0;
    return static_cast<double>(ay_getelapsedtime(song)) / tickRate;
}

std::vector<std::string> AyflyDecoder::getToggleChannelNames() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return toggleChannelNames;
}

std::vector<uint8_t> AyflyDecoder::getToggleChannelAvailability() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return std::vector<uint8_t>(toggleChannelNames.size(), 1);
}

void AyflyDecoder::setToggleChannelMuted(int channelIndex, bool enabled) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return;
    }
    toggleChannelMuted[static_cast<size_t>(channelIndex)] = enabled ? 1 : 0;
    applyToggleChannelMutesLocked();
}

bool AyflyDecoder::getToggleChannelMuted(int channelIndex) const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return false;
    }
    return toggleChannelMuted[static_cast<size_t>(channelIndex)] != 0;
}

void AyflyDecoder::clearToggleChannelMutes() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    std::fill(toggleChannelMuted.begin(), toggleChannelMuted.end(), 0);
    applyToggleChannelMutesLocked();
}

void AyflyDecoder::applyToggleChannelMutesLocked() {
    if (song == nullptr) return;
    for (size_t i = 0; i < toggleChannelMuted.size(); ++i) {
        if (formatName == "AY" && i == 3) {
            ay_setbeepermuted(song, toggleChannelMuted[i] != 0);
        } else {
            ay_chnlmute(song, static_cast<unsigned long>(i % 3),
                        toggleChannelMuted[i] != 0,
                        static_cast<unsigned char>(i / 3));
        }
    }
}

int AyflyDecoder::getChannelScopeTextCapabilities() const {
    return AudioDecoder::kScopeTextNote |
           AudioDecoder::kScopeTextVolume |
           AudioDecoder::kScopeTextEffects |
           AudioDecoder::kScopeTextInstrument |
           AudioDecoder::kScopeTextSample;
}

int AyflyDecoder::getCurrentChannelScopeTextCapabilities() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!song) return getChannelScopeTextCapabilities();
    return ay_getchanneltextcapabilities(song);
}

// AY volume is a 0..15 nibble, shown hex in native editors.
int AyflyDecoder::getChannelScopeVolumeBase(int /*channel*/) const {
    return 16;
}

std::vector<int32_t> AyflyDecoder::getChannelScopeTextState(int maxChannels) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!channelScopeState) return {};
    const std::vector<float> vu = channelScopeState->publishedVu();
    const int totalChannels = std::min(static_cast<int>(vu.size()),
                                       std::clamp(maxChannels, 1, 6));
    if (totalChannels <= 0) return {};

    constexpr int kTextStride = 10;
    constexpr int kFlagActive = 1 << 0;
    std::vector<int32_t> flat(static_cast<size_t>(totalChannels) * kTextStride, -1);
    bool hasText = false;
    for (int ch = 0; ch < totalChannels; ++ch) {
        const float recentPeak = vu[static_cast<size_t>(ch)];
        const size_t base = static_cast<size_t>(ch) * kTextStride;
        int32_t fields[AY_CHANNEL_TEXT_FIELD_COUNT] = {};
        const int written = song == nullptr ? 0 : ay_getchanneltextstate(
                song, static_cast<unsigned long>(ch), fields, AY_CHANNEL_TEXT_FIELD_COUNT);
        const int note = written > AY_CHANNEL_TEXT_NOTE
                ? fields[AY_CHANNEL_TEXT_NOTE] : -1;
        int volume = -1;
        if (written > AY_CHANNEL_TEXT_VOLUME && fields[AY_CHANNEL_TEXT_VOLUME] >= 0) {
            volume = fields[AY_CHANNEL_TEXT_VOLUME];
        }
        const int effect = written > AY_CHANNEL_TEXT_EFFECT
                ? fields[AY_CHANNEL_TEXT_EFFECT] : 0;
        const int effectParam = written > AY_CHANNEL_TEXT_EFFECT_PARAM
                ? fields[AY_CHANNEL_TEXT_EFFECT_PARAM] : -1;
        const int instrument = written > AY_CHANNEL_TEXT_INSTRUMENT
                ? fields[AY_CHANNEL_TEXT_INSTRUMENT] : -1;
        const int sample = written > AY_CHANNEL_TEXT_SAMPLE
                ? fields[AY_CHANNEL_TEXT_SAMPLE] : -1;
        int flags = 0;
        if (recentPeak > 0.0015f || note > 0 || volume > 0) flags |= kFlagActive;
        if (note > 0) hasText = true;
        flat[base + 0] = ch;
        flat[base + 1] = note;
        flat[base + 2] = volume;
        flat[base + 3] = effect;
        flat[base + 4] = effectParam;
        flat[base + 5] = 0;
        flat[base + 6] = -1;
        flat[base + 7] = instrument;
        flat[base + 8] = sample;
        flat[base + 9] = flags;
    }
    if (!hasText) return {};
    return flat;
}
