#ifndef SILICONPLAYER_FLUIDSYNTHDECODER_H
#define SILICONPLAYER_FLUIDSYNTHDECODER_H

#include "AudioDecoder.h"
#include "MidiFileScan.h"

#include <array>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

#include <fluidsynth/types.h>

// FluidSynth plays the file itself (fluid_player) while we pump
// fluid_synth_write_float; the player's sample timing source makes the render
// pull the sequencer clock, so pause/stop and offline export stay exact.
class FluidSynthDecoder : public AudioDecoder {
public:
    FluidSynthDecoder();
    ~FluidSynthDecoder() override;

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
    std::string getTitle() override;
    std::string getArtist() override;
    std::string getCopyright() override;
    void setOutputSampleRate(int sampleRate) override;
    void setRepeatMode(int mode) override;
    int getRepeatModeCapabilities() const override {
        return REPEAT_CAP_TRACK | REPEAT_CAP_LOOP_POINT;
    }
    int getPlaybackCapabilities() const override {
        return PLAYBACK_CAP_SEEK |
               PLAYBACK_CAP_RELIABLE_DURATION |
               PLAYBACK_CAP_LIVE_REPEAT_MODE |
               PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
               PLAYBACK_CAP_DIRECT_SEEK;
    }
    double getPlaybackPositionSeconds() override;
    // The sequencer loops inside the core, so the timeline follows the file
    // position instead of the running sample count.
    TimelineMode getTimelineMode() const override { return TimelineMode::Discontinuous; }

    std::string getFormatLabel() override;
    std::string getCoreStringInfo(const char* name) override;
    int getCoreIntInfo(const char* name, int fallback) override;
    void setOption(const char* name, const char* value) override;
    int getOptionApplyPolicy(const char* name) const override;
    std::vector<std::string> getToggleChannelNames() override;
    std::vector<uint8_t> getToggleChannelAvailability() override;
    void setToggleChannelMuted(int channelIndex, bool enabled) override;
    bool getToggleChannelMuted(int channelIndex) const override;
    void clearToggleChannelMutes() override;
    std::string takeStartupNotice() override;

    const char* getName() const override { return "FluidSynth"; }

private:
    void closeLocked();
    void applyPendingSeekLocked();
    bool seekLandedLocked(int ticks, int numFrames);
    void jumpToTicksLocked(int ticks);
    int currentTicksLocked();
    void resetChannelStateLocked();
    void noteChannelEventLocked(fluid_midi_event_t* event);
    static int dispatchMidiEvent(void* data, fluid_midi_event_t* event);

    mutable std::mutex mutex;
    fluid_settings_t* settings = nullptr;
    fluid_synth_t* synth = nullptr;
    fluid_player_t* player = nullptr;

    MidiFileScan scan;
    double duration = 0.0;
    int requestedSampleRateHz = 0;
    int renderRate = 48000;
    int repeatMode = 0;
    bool ended = false;
    int pendingSeekTicks = -1;
    bool seekQueued = false;
    // Repeat-at-loop-point window, in ticks. Without markers this is the whole
    // file, so loop-point mode degrades to a plain track repeat.
    int loopStartTicks = 0;
    int loopEndTicks = 0;
    bool loopWrapPending = false;
    std::string startupNotice;

    // Core options; applied at open, except gain and the reverb/chorus enables.
    double gainPercent = 100.0;
    int polyphony = 64;
    bool reverb = true;
    bool chorus = true;
    std::vector<std::string> soundfontPaths;
    std::string loadedSoundfont;

    std::array<bool, 16> channelMuted {};
    std::array<bool, 16> channelSeen {};
    std::array<int, 16> channelProgram {};
};

#endif //SILICONPLAYER_FLUIDSYNTHDECODER_H
