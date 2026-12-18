#ifndef SILICONPLAYER_FLUIDSYNTHDECODER_H
#define SILICONPLAYER_FLUIDSYNTHDECODER_H

#include "AudioDecoder.h"
#include "../ChannelScopeSharedState.h"
#include "MidiFileScan.h"

#include <array>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <set>
#include <string>
#include <thread>
#include <utility>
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
    std::shared_ptr<ChannelScopeSharedState> getChannelScopeSharedState() const override;
    int getChannelScopeTextCapabilities() const override;
    std::vector<int32_t> getChannelScopeTextState(int maxChannels) override;
    int getChannelScopeVolumeBase(int channel) const override;
    std::vector<int32_t> getChannelScopeChordNotes(int channel) override;
    std::vector<std::pair<int32_t, int32_t>> getChannelScopeEffects(int channel) override;

    const char* getName() const override { return "FluidSynth"; }

private:
    void closeLocked();
    bool obtainSynthLocked();
    void releaseSynthLocked();
    void stopPinWorkerLocked();
    void pinWorkerMain();
    void applyPendingSeekLocked();
    bool seekLandedLocked(int ticks, int numFrames);
    void jumpToTicksLocked(int ticks);
    int currentTicksLocked();
    void resetChannelStateLocked();
    void noteChannelEventLocked(fluid_midi_event_t* event);
    void resetChannelScopeLocked();
    void alignScopeCursorLocked();
    void appendScopeTapsLocked(int chunkFrames, int chunkOffset, int totalFrames);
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
    int soundfontId = -1;
    bool synthFromCache = false;
    bool synthOwned = false;

    // Worker pins presets ahead of their program change so dynamic sample
    // loading never stalls a render block; playheadTicks is the driver.
    std::atomic<int64_t> playheadTicks { 0 };
    std::atomic<bool> pinStop { false };
    std::thread pinThread;
    std::set<std::pair<int, int>> pinnedPresets;

    std::shared_ptr<ChannelScopeSharedState> channelScopeState;
    bool scopeCaptureEnabled = false;
    bool scopeAligned = false;
    int scopeWritePos = 0;
    std::vector<float> scopeAppendFlat;
    std::vector<float> scopePublishVu;
    std::vector<float> scopeTapScratch;
    uint64_t channelScopeSourceSerial = 0;

    std::array<bool, 16> channelMuted {};
    std::array<bool, 16> channelSeen {};
    std::array<int, 16> channelProgram {};
    // Active keys per channel in onset order; back() is the shown note.
    std::array<std::vector<int>, 16> channelNotes {};
};

#endif //SILICONPLAYER_FLUIDSYNTHDECODER_H
