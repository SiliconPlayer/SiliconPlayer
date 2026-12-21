#ifndef SILICONPLAYER_WWISEDECODER_H
#define SILICONPLAYER_WWISEDECODER_H

#include "AudioDecoder.h"

#include <cstdint>
#include <cstdio>
#include <mutex>
#include <string>
#include <vector>

// AudioKinetic Wwise support: .wem media, .bnk soundbanks and .pck file
// packages. Every piece of media a container holds becomes one subtune, so a
// bank plays through its sounds and a package through its streamed media.
class WwiseDecoder : public AudioDecoder {
public:
    WwiseDecoder() = default;
    ~WwiseDecoder() override;

    bool open(const char* path) override;
    void close() override;
    int read(float* buffer, int numFrames) override;
    void seek(double seconds) override;
    double getDuration() override;
    int getSampleRate() override;
    int getBitDepth() override;
    std::string getBitDepthLabel() override;
    int getChannelCount() override;
    int getDisplayChannelCount() override;
    // The sample rate comes straight from the media fmt chunk, so it is the
    // track's own rate rather than a decoder default.
    bool hasNativeSampleRate() const override { return true; }
    int getSubtuneCount() const override;
    int getCurrentSubtuneIndex() const override;
    bool selectSubtune(int index) override;
    std::string getSubtuneTitle(int index) override;
    double getSubtuneDurationSeconds(int index) override;
    std::string getTitle() override;
    std::string getArtist() override { return {}; }
    std::vector<std::string> getToggleChannelNames() override;
    void setToggleChannelMuted(int channelIndex, bool enabled) override;
    bool getToggleChannelMuted(int channelIndex) const override;
    void clearToggleChannelMutes() override;
    void setRepeatMode(int mode) override;
    int getRepeatModeCapabilities() const override {
        return REPEAT_CAP_TRACK;
    }
    int getPlaybackCapabilities() const override;
    double getPlaybackPositionSeconds() override;
    TimelineMode getTimelineMode() const override { return TimelineMode::ContinuousLinear; }
    std::string getFormatLabel() override;
    int getCoreIntInfo(const char* name, int fallback = 0) override;

    const char* getName() const override { return "Wwise"; }

private:
    // One playable unit: a bare media file, or one entry of a container.
    struct Track {
        uint64_t offset = 0;   // absolute offset inside the container file
        uint64_t size = 0;
        uint32_t sourceId = 0;
        int channels = 0;
        int sampleRate = 0;
        int64_t frames = 0;
        int64_t dataBytes = 0;
        bool variableBitrate = false;
        std::string codecName;
        // Set for media that lives outside the container, i.e. a bank's
        // streamed sounds; empty means the payload sits in `file`.
        std::string path;
    };

    mutable std::mutex decodeMutex;
    std::FILE* file = nullptr;
    uint64_t fileSize = 0;
    std::string openedPath;
    bool bankHasAudioObjects = false;
    std::string containerName;
    std::vector<Track> tracks;
    int currentTrack = -1;

    // Decoded PCM for the current track.
    std::vector<float> pcm;
    int64_t pcmFrames = 0;
    int channels = 0;
    int sampleRate = 0;
    int64_t cursorFrames = 0;
    bool trackDecoded = false;

    std::string title;
    std::vector<std::string> toggleChannelNames;
    std::vector<bool> toggleChannelMuted;

    void closeInternalLocked();
    bool readAt(uint64_t offset, void* buffer, size_t bytes) const;
    static bool readCallback(void* context, uint64_t offset, void* buffer, size_t bytes);
    bool loadContainerLocked();
    bool loadTrackLocked(int index);
    bool probeTrackLocked(Track* track);
    bool loadStreamedMediaLocked();
    std::string trackLabelLocked(int index) const;
    int effectiveChannelsLocked() const;
};

#endif // SILICONPLAYER_WWISEDECODER_H
