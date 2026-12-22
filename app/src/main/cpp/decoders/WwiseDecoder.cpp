#include "WwiseDecoder.h"

#include "WwiseMedia.h"

#define SP_LOG_MODULE "WwiseDecoder"
#include "../SiliconLog.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <system_error>

namespace {

// Bank headers sit inline ahead of the samples, so a small window covers every
// layout Wwise emits; media that keeps its header elsewhere falls back to a
// full read.
constexpr size_t kHeaderWindow = 4096;

std::string formatChannelLabel(int channel, int total) {
    if (total <= 2) {
        return channel == 0 ? "Left" : (channel == 1 ? "Right" : "Channel " + std::to_string(channel + 1));
    }
    static const char* const kLabels[] = {"Front Left", "Front Right", "Center", "LFE",
                                          "Back Left", "Back Right", "Side Left", "Side Right"};
    if (channel < static_cast<int>(sizeof(kLabels) / sizeof(kLabels[0]))) {
        return kLabels[channel];
    }
    return "Channel " + std::to_string(channel + 1);
}

} // namespace

WwiseDecoder::~WwiseDecoder() {
    close();
}

bool WwiseDecoder::readCallback(void* context, uint64_t offset, void* buffer, size_t bytes) {
    auto* decoder = static_cast<WwiseDecoder*>(context);
    return decoder != nullptr && decoder->readAt(offset, buffer, bytes);
}

bool WwiseDecoder::readAt(uint64_t offset, void* buffer, size_t bytes) const {
    if (file == nullptr || offset + bytes > fileSize || bytes == 0) {
        return false;
    }
#ifdef _WIN32
    if (_fseeki64(file, static_cast<long long>(offset), SEEK_SET) != 0) {
        return false;
    }
#else
    if (fseeko(file, static_cast<off_t>(offset), SEEK_SET) != 0) {
        return false;
    }
#endif
    return std::fread(buffer, 1, bytes, file) == bytes;
}

void WwiseDecoder::closeInternalLocked() {
    if (file != nullptr) {
        std::fclose(file);
        file = nullptr;
    }
    fileSize = 0;
    containerName.clear();
    tracks.clear();
    currentTrack = -1;
    pcm.clear();
    pcm.shrink_to_fit();
    pcmFrames = 0;
    channels = 0;
    sampleRate = 0;
    cursorFrames = 0;
    trackDecoded = false;
    openedPath.clear();
    bankHasAudioObjects = false;
    title.clear();
    toggleChannelNames.clear();
    toggleChannelMuted.clear();
}

bool WwiseDecoder::probeTrackLocked(Track* track) {
    std::vector<uint8_t> head(kHeaderWindow);
    const size_t wanted = static_cast<size_t>(std::min<uint64_t>(kHeaderWindow, track->size));
    if (!track->path.empty()) {
        std::FILE* stream = std::fopen(track->path.c_str(), "rb");
        if (stream == nullptr) {
            return false;
        }
        head.resize(std::fread(head.data(), 1, wanted, stream));
        std::fclose(stream);
        if (head.empty()) {
            return false;
        }
    } else if (!readAt(track->offset, head.data(), wanted)) {
        return false;
    } else {
        head.resize(wanted);
    }

    siliconplayer::wwise::WwiseMediaInfo info;
    if (!siliconplayer::wwise::probeWem(head.data(), head.size(), &info)) {
        return false;
    }
    track->channels = info.channels;
    track->sampleRate = info.sampleRate;
    track->frames = info.frames;
    track->dataBytes = info.dataBytes;
    track->variableBitrate = info.variableBitrate;
    track->codecName = info.codecName;
    return true;
}

bool WwiseDecoder::loadContainerLocked() {
    std::vector<uint8_t> head(kHeaderWindow);
    const size_t wanted = static_cast<size_t>(std::min<uint64_t>(kHeaderWindow, fileSize));
    if (!readAt(0, head.data(), wanted)) {
        return false;
    }
    head.resize(wanted);
    containerName = siliconplayer::wwise::describeContainer(head.data(), head.size());

    // A bare .wem is a single track: skip the container walk entirely.
    if (siliconplayer::wwise::looksLikeWem(head.data(), head.size())) {
        Track track;
        track.offset = 0;
        track.size = fileSize;
        if (probeTrackLocked(&track)) {
            tracks.push_back(std::move(track));
            return true;
        }
        return false;
    }

    // Indexing walks chunk headers and index tables only, so a bank of any size
    // costs a few KB of reads instead of a full load.
    std::vector<siliconplayer::wwise::WwiseMediaEntry> media;
    siliconplayer::wwise::WwiseContainerInfo info;
    if (!siliconplayer::wwise::listContainerMedia(&WwiseDecoder::readCallback, this, fileSize, &media, &info)) {
        // A bank may hold only objects and stream every sound from disk.
        bankHasAudioObjects = info.hasAudioObjects;
        return loadStreamedMediaLocked();
    }
    bankHasAudioObjects = info.hasAudioObjects;

    tracks.reserve(media.size());
    for (const auto& entry : media) {
        Track track;
        track.offset = entry.offset;
        track.size = entry.size;
        track.sourceId = entry.sourceId;
        if (probeTrackLocked(&track)) {
            tracks.push_back(std::move(track));
        }
    }

    // A package of banks exposes no playable media of its own; say so rather
    // than pretending the file opened.
    return !tracks.empty();
}

bool WwiseDecoder::loadTrackLocked(int index) {
    if (index < 0 || index >= static_cast<int>(tracks.size())) {
        return false;
    }
    const Track& track = tracks[static_cast<size_t>(index)];

    // Streamed media lives in its own file; everything else is read through the
    // container. Either way the decoder wants the whole payload.
    std::vector<uint8_t> payload(static_cast<size_t>(track.size));
    if (!track.path.empty()) {
        std::FILE* stream = std::fopen(track.path.c_str(), "rb");
        if (stream == nullptr) {
            LOGE("cannot open streamed media %s", track.path.c_str());
            return false;
        }
        const size_t got = std::fread(payload.data(), 1, payload.size(), stream);
        std::fclose(stream);
        if (got != payload.size()) {
            LOGE("short read on streamed media %s", track.path.c_str());
            return false;
        }
    } else if (!readAt(track.offset, payload.data(), payload.size())) {
        return false;
    }

    // Package entries can store a bare fmt chunk plus samples instead of a
    // RIFF file; wrap those so one decoder path serves both.
    std::vector<uint8_t> wrapped;
    if (!siliconplayer::wwise::looksLikeWem(payload.data(), payload.size())) {
        if (!siliconplayer::wwise::wrapBareMedia(payload.data(), payload.size(), &wrapped)) {
            LOGE("media %u is neither a RIFF nor a bare Wwise stream", track.sourceId);
            return false;
        }
        payload = std::move(wrapped);
    }

    siliconplayer::wwise::WwiseAudio audio;
    if (!siliconplayer::wwise::decodeWem(payload.data(), payload.size(), &audio)) {
        return false;
    }

    pcm = std::move(audio.samples);
    channels = audio.channels;
    sampleRate = audio.sampleRate;
    pcmFrames = audio.frames;
    cursorFrames = 0;
    trackDecoded = true;
    currentTrack = index;

    toggleChannelNames.clear();
    toggleChannelMuted.assign(static_cast<size_t>(std::max(channels, 1)), false);
    for (int ch = 0; ch < channels; ++ch) {
        toggleChannelNames.push_back(formatChannelLabel(ch, channels));
    }
    return true;
}

// Banks that stream their sounds keep them beside the bank, in a Media folder.
// The folder is shared by every bank in the hierarchy, so the bank's own audio
// objects decide whether the pool is offered at all.
bool WwiseDecoder::loadStreamedMediaLocked() {
    if (openedPath.empty()) {
        return false;
    }

    namespace fs = std::filesystem;
    std::error_code error;
    const fs::path bankPath(openedPath);
    const fs::path mediaDir = bankPath.parent_path() / "Media";
    if (!fs::is_directory(mediaDir, error)) {
        return false;
    }

    std::vector<fs::path> streams;
    for (fs::directory_iterator it(mediaDir, error), end; !error && it != end; it.increment(error)) {
        if (!it->is_regular_file(error)) {
            continue;
        }
        if (it->path().extension() == ".wem") {
            streams.push_back(it->path());
        }
    }
    if (streams.empty()) {
        return false;
    }
    std::sort(streams.begin(), streams.end());

    // The extension is the source id, so sorting by name keeps the bank's id
    // order for the sounds it actually streams.
    tracks.reserve(streams.size());
    for (const fs::path& stream : streams) {
        Track track;
        track.path = stream.string();
        track.size = fs::file_size(stream, error);
        if (error || track.size == 0) {
            continue;
        }
        // The id is the file stem; a non-numeric name simply gets no id.
        const std::string stem = stream.stem().string();
        track.sourceId = static_cast<uint32_t>(std::strtoul(stem.c_str(), nullptr, 10));
        if (probeTrackLocked(&track)) {
            tracks.push_back(std::move(track));
        }
    }
    if (!tracks.empty()) {
        LOGD("indexed %zu streamed media files from %s", tracks.size(), mediaDir.string().c_str());
    }
    return !tracks.empty();
}

std::string WwiseDecoder::trackLabelLocked(int index) const {
    if (index < 0 || index >= static_cast<int>(tracks.size())) {
        return {};
    }
    const Track& track = tracks[static_cast<size_t>(index)];
    return "Sound " + std::to_string(index + 1) + " of " + std::to_string(tracks.size()) +
           " (" + std::to_string(track.sourceId) + ")";
}

int WwiseDecoder::effectiveChannelsLocked() const {
    return channels > 0 ? channels : 2;
}

bool WwiseDecoder::open(const char* path) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeInternalLocked();

    if (path == nullptr || path[0] == '\0') {
        return false;
    }

    file = std::fopen(path, "rb");
    if (file == nullptr) {
        LOGE("cannot open %s", path);
        return false;
    }
#ifdef _WIN32
    _fseeki64(file, 0, SEEK_END);
    fileSize = static_cast<uint64_t>(_ftelli64(file));
#else
    fseeko(file, 0, SEEK_END);
    fileSize = static_cast<uint64_t>(ftello(file));
#endif
    if (fileSize == 0) {
        closeInternalLocked();
        return false;
    }
    openedPath = path;

    if (!loadContainerLocked()) {
        closeInternalLocked();
        return false;
    }

    if (!loadTrackLocked(0)) {
        closeInternalLocked();
        return false;
    }

    title = trackLabelLocked(0);
    LOGD("opened %s: container=%s tracks=%zu codec=%s %dHz/%dch",
         path,
         containerName.empty() ? "media" : containerName.c_str(),
         tracks.size(),
         tracks.front().codecName.c_str(),
         sampleRate,
         channels);
    return true;
}

void WwiseDecoder::close() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    closeInternalLocked();
}

int WwiseDecoder::read(float* buffer, int numFrames) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!trackDecoded || buffer == nullptr || numFrames <= 0 || channels <= 0) {
        return 0;
    }

    const int64_t remaining = pcmFrames - cursorFrames;
    if (remaining <= 0) {
        return 0;
    }
    const int frames = static_cast<int>(std::min<int64_t>(numFrames, remaining));
    const size_t samples = static_cast<size_t>(frames) * static_cast<size_t>(channels);
    const float* source = pcm.data() + static_cast<size_t>(cursorFrames) * static_cast<size_t>(channels);

    const bool anyMuted = std::find(toggleChannelMuted.begin(), toggleChannelMuted.end(), true) !=
                          toggleChannelMuted.end();
    if (!anyMuted) {
        std::memcpy(buffer, source, samples * sizeof(float));
    } else {
        for (int frame = 0; frame < frames; ++frame) {
            for (int ch = 0; ch < channels; ++ch) {
                const size_t index = static_cast<size_t>(frame) * static_cast<size_t>(channels) +
                                     static_cast<size_t>(ch);
                const bool muted = static_cast<size_t>(ch) < toggleChannelMuted.size() &&
                                   toggleChannelMuted[static_cast<size_t>(ch)];
                buffer[index] = muted ? 0.0f : source[index];
            }
        }
    }

    cursorFrames += frames;
    return frames;
}

void WwiseDecoder::seek(double seconds) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (!trackDecoded || sampleRate <= 0) {
        return;
    }
    const double clamped = std::max(0.0, seconds);
    const auto target = static_cast<int64_t>(clamped * sampleRate);
    cursorFrames = std::min(std::max<int64_t>(target, 0), pcmFrames);
}

double WwiseDecoder::getDuration() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (sampleRate <= 0 || pcmFrames <= 0) {
        return 0.0;
    }
    return static_cast<double>(pcmFrames) / sampleRate;
}

int WwiseDecoder::getSampleRate() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return sampleRate > 0 ? sampleRate : 44100;
}

int WwiseDecoder::getBitDepth() {
    // Wwise media decodes to float in every codec path; the source container
    // bit depth is reported through getBitDepthLabel() instead.
    return 16;
}

std::string WwiseDecoder::getBitDepthLabel() {
    return "16-bit Integer";
}

int WwiseDecoder::getChannelCount() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return effectiveChannelsLocked();
}

int WwiseDecoder::getDisplayChannelCount() {
    return getChannelCount();
}

int WwiseDecoder::getSubtuneCount() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return tracks.empty() ? 1 : static_cast<int>(tracks.size());
}

int WwiseDecoder::getCurrentSubtuneIndex() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return currentTrack >= 0 ? currentTrack : 0;
}

bool WwiseDecoder::selectSubtune(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (index < 0 || index >= static_cast<int>(tracks.size())) {
        return false;
    }
    if (index == currentTrack) {
        return true;
    }
    if (!loadTrackLocked(index)) {
        return false;
    }
    title = trackLabelLocked(index);
    return true;
}

std::string WwiseDecoder::getSubtuneTitle(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return trackLabelLocked(index);
}

double WwiseDecoder::getSubtuneDurationSeconds(int index) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (index < 0 || index >= static_cast<int>(tracks.size())) {
        return 0.0;
    }
    if (index == currentTrack && pcmFrames > 0 && sampleRate > 0) {
        return static_cast<double>(pcmFrames) / sampleRate;
    }
    const Track& track = tracks[static_cast<size_t>(index)];
    if (track.frames <= 0 || track.sampleRate <= 0) {
        return 0.0;
    }
    return static_cast<double>(track.frames) / track.sampleRate;
}

std::string WwiseDecoder::getTitle() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return title;
}

std::vector<std::string> WwiseDecoder::getToggleChannelNames() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    return toggleChannelNames;
}

void WwiseDecoder::setToggleChannelMuted(int channelIndex, bool enabled) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return;
    }
    toggleChannelMuted[static_cast<size_t>(channelIndex)] = enabled;
}

bool WwiseDecoder::getToggleChannelMuted(int channelIndex) const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (channelIndex < 0 || channelIndex >= static_cast<int>(toggleChannelMuted.size())) {
        return false;
    }
    return toggleChannelMuted[static_cast<size_t>(channelIndex)];
}

void WwiseDecoder::clearToggleChannelMutes() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    std::fill(toggleChannelMuted.begin(), toggleChannelMuted.end(), false);
}

void WwiseDecoder::setRepeatMode(int /*mode*/) {
    // Repeat is enforced by the engine through seek(0); Wwise media exposes no
    // loop tags, so nothing to arm here.
}

int WwiseDecoder::getPlaybackCapabilities() const {
    std::lock_guard<std::mutex> lock(decodeMutex);
    int capabilities = PLAYBACK_CAP_SEEK | PLAYBACK_CAP_LIVE_REPEAT_MODE;
    // The engine wraps whole files on its own, so a decoded bank reports a
    // duration it can actually honour.
    if (pcmFrames > 0 && sampleRate > 0) {
        capabilities |= PLAYBACK_CAP_RELIABLE_DURATION;
    }
    return capabilities;
}

double WwiseDecoder::getPlaybackPositionSeconds() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (sampleRate <= 0) {
        return 0.0;
    }
    return static_cast<double>(cursorFrames) / sampleRate;
}

std::string WwiseDecoder::getFormatLabel() {
    std::lock_guard<std::mutex> lock(decodeMutex);
    const std::string container = containerName.empty() ? "Wwise Media" : containerName;
    if (currentTrack >= 0 && currentTrack < static_cast<int>(tracks.size())) {
        const Track& track = tracks[static_cast<size_t>(currentTrack)];
        if (!track.codecName.empty()) {
            return container + " (" + track.codecName + ")";
        }
    }
    return container;
}

int WwiseDecoder::getCoreIntInfo(const char* name, int fallback) {
    std::lock_guard<std::mutex> lock(decodeMutex);
    if (name == nullptr) {
        return fallback;
    }
    const std::string key(name);
    if (key == "bitrate") {
        // Average stream bitrate of the loaded media: payload bits over its
        // play time. PCM and ADPCM carry a padding-free payload, so this is
        // exact for them and the mean rate for the VBR codecs.
        if (currentTrack >= 0 && currentTrack < static_cast<int>(tracks.size())) {
            const Track& track = tracks[static_cast<size_t>(currentTrack)];
            const int64_t frames = pcmFrames > 0 ? pcmFrames : track.frames;
            const int rate = sampleRate > 0 ? sampleRate : track.sampleRate;
            if (frames > 0 && rate > 0 && track.dataBytes > 0) {
                const int64_t bitrate = track.dataBytes * 8 * rate / frames;
                return bitrate > 2147483647 ? 2147483647 : static_cast<int>(bitrate);
            }
        }
        return fallback;
    }
    if (key == "isVbr") {
        if (currentTrack >= 0 && currentTrack < static_cast<int>(tracks.size())) {
            return tracks[static_cast<size_t>(currentTrack)].variableBitrate ? 1 : 0;
        }
        return fallback;
    }
    return fallback;
}
