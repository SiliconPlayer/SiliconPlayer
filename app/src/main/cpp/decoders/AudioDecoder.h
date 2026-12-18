#ifndef SILICONPLAYER_AUDIODECODER_H
#define SILICONPLAYER_AUDIODECODER_H

#include <atomic>
#include <cstdint>
#include <memory>
#include <string>
#include <utility>
#include <vector>

struct ChannelScopeSharedState;

class AudioDecoder {
public:
    static constexpr int REPEAT_CAP_TRACK = 1 << 0;
    static constexpr int REPEAT_CAP_LOOP_POINT = 1 << 1;
    static constexpr int PLAYBACK_CAP_SEEK = 1 << 0;
    static constexpr int PLAYBACK_CAP_RELIABLE_DURATION = 1 << 1;
    static constexpr int PLAYBACK_CAP_LIVE_REPEAT_MODE = 1 << 2;
    static constexpr int PLAYBACK_CAP_CUSTOM_SAMPLE_RATE = 1 << 3;
    static constexpr int PLAYBACK_CAP_LIVE_SAMPLE_RATE_CHANGE = 1 << 4;
    static constexpr int PLAYBACK_CAP_FIXED_SAMPLE_RATE = 1 << 5;
    static constexpr int PLAYBACK_CAP_DIRECT_SEEK = 1 << 6;
    static constexpr int PLAYBACK_CAP_ASYNC_DIRECT_SEEK = 1 << 7;
    static constexpr int OPTION_APPLY_LIVE = 0;
    static constexpr int OPTION_APPLY_REQUIRES_PLAYBACK_RESTART = 1;
    enum class TimelineMode {
        Unknown = 0,
        ContinuousLinear = 1,
        Discontinuous = 2
    };

    virtual ~AudioDecoder() = default;

    virtual bool open(const char* path) = 0;
    virtual void close() = 0;
    // Lets a stalled open fail fast when the engine moves on (stop or a
    // superseding load). Checked from blocking IO; default ignores it.
    virtual void setOpenAbortFlag(std::atomic<bool>* /*flag*/) {}
    // One-shot advisory raised by open() and consumed by the engine after a
    // successful load, e.g. a core that opened but cannot make sound yet.
    virtual std::string takeStartupNotice() { return {}; }

    // Reads interleaved float samples into buffer. Returns number of frames read.
    // buffer size must be at least numFrames * getChannelCount()
    virtual int read(float* buffer, int numFrames) = 0;
    // True when the last read outage came from a transport error rather
    // than genuine EOF. The engine stalls instead of ending the track.
    virtual bool hasFatalReadError() const { return false; }

    virtual void seek(double seconds) = 0;
    virtual double getDuration() = 0;
    virtual int getSampleRate() = 0;
    virtual int getRenderSampleRate() { return getSampleRate(); }
    virtual bool hasNativeSampleRate() const { return false; }
    virtual int getBitDepth() { return 0; }
    virtual std::string getBitDepthLabel() { return "Unknown"; }
    virtual int getDisplayChannelCount() { return getChannelCount(); }
    virtual int getChannelCount() = 0;
    virtual int getSubtuneCount() const { return 1; }
    virtual int getCurrentSubtuneIndex() const { return 0; }
    virtual bool selectSubtune(int /*index*/) { return false; }
    virtual std::string getSubtuneTitle(int /*index*/) { return ""; }
    virtual std::string getSubtuneArtist(int /*index*/) { return ""; }
    virtual double getSubtuneDurationSeconds(int /*index*/) { return 0.0; }
    virtual std::string getTitle() = 0;
    // Embedded cover art as stored in the container, empty when absent.
    virtual std::vector<uint8_t> getArtworkBytes() { return {}; }
    virtual std::string getArtist() = 0;
    virtual std::string getComposer() { return ""; }
    virtual std::string getGenre() { return ""; }
    virtual std::string getAlbum() { return ""; }
    virtual std::string getYear() { return ""; }
    virtual std::string getDate() { return ""; }
    virtual std::string getCopyright() { return ""; }
    virtual std::string getComment() { return ""; }
    virtual void setOutputSampleRate(int /*sampleRate*/) {}
    virtual void setOutputChannelCount(int /*channels*/) {}
    virtual int getSourceChannelCount() { return getChannelCount(); }
    virtual void setRepeatMode(int /*mode*/) {}
    virtual int getRepeatModeCapabilities() const { return REPEAT_CAP_TRACK; }
    int getLoopPointWrapCount() const { return loopPointWrapCount.load(std::memory_order_relaxed); }
    void resetLoopPointWrapCount() { loopPointWrapCount.store(0, std::memory_order_relaxed); }
    virtual int getPlaybackCapabilities() const {
        return PLAYBACK_CAP_SEEK |
               PLAYBACK_CAP_RELIABLE_DURATION |
               PLAYBACK_CAP_LIVE_REPEAT_MODE;
    }
    virtual int getFixedSampleRateHz() const { return 0; }
    virtual double getPlaybackPositionSeconds() { return -1.0; }
    virtual TimelineMode getTimelineMode() const { return TimelineMode::Unknown; }

    // Configuration
    virtual void setOption(const char* /*name*/, const char* /*value*/) {}
    virtual int getOptionApplyPolicy(const char* /*name*/) const { return OPTION_APPLY_LIVE; }
    // Feature keys for DecoderRegistry::supportsDecoderFeature. Decoders advertise
    // capabilities by implementing the matching virtuals; the app probes the
    // decoder instead of keeping per-core lists.
    static constexpr const char* kFeatureChannelScope = "channel_scope";
    // Channel-scope text capability bits for getChannelScopeTextCapabilities().
    // Text slots: 0 channel, 1 note, 2 volume, 3/4 effect primary, 5/6 effect
    // secondary, 7 instrument, 8 sample, 9 flags, 10..17 extra chord notes
    // (key+1, ascending, primary excluded; engine expands decoder stride 10).
    // Slot 2 carries the native-base value; the engine converts per channel to
    // the provider base (see getChannelScopeVolumeBase) and appends it as
    // expanded slot 28, with the native value kept in expanded slot 29 so the
    // renderer can re-base it for manual decimal/hex overrides.
    // VOLUME is the explicit volume
    // command or column value written in the pattern row; live amplitude,
    // envelope output and meter levels are not volume.
    // Scope-text volume bases: what the decoder's volume slot value means.
    // Auto follows the provider; manual modes convert the native value.
    static constexpr int kScopeVolumeBaseAuto = 0;
    static constexpr int kScopeVolumeBaseDecimal = 10;
    static constexpr int kScopeVolumeBaseHexadecimal = 16;
    static constexpr int kScopeTextNote = 1 << 0;
    static constexpr int kScopeTextVolume = 1 << 1;
    static constexpr int kScopeTextEffects = 1 << 2;
    static constexpr int kScopeTextInstrument = 1 << 3;
    static constexpr int kScopeTextSample = 1 << 4;
    virtual int getChannelScopeTextCapabilities() const { return 0; }
    // -1 when the decoder has no format-specific gating; otherwise the bits
    // supported by the currently loaded song.
    virtual int getCurrentChannelScopeTextCapabilities() const { return -1; }
    virtual std::shared_ptr<ChannelScopeSharedState> getChannelScopeSharedState() const { return {}; }
    // Flat per-channel state payload for channel-scope text overlays.
    // Stride/field semantics are defined on the app side.
    virtual std::vector<int32_t> getChannelScopeTextState(int /*maxChannels*/) { return {}; }
    // Base the volume slot values use (10/16). -1 keeps the values as-is
    // (already normalized) and forbids manual re-basing.
    virtual int getChannelScopeVolumeBase(int /*channel*/) const { return -1; }
    // All active MIDI keys on a channel, ascending; empty for monophonic cores.
    virtual std::vector<int32_t> getChannelScopeChordNotes(int /*channel*/) { return {}; }
    // (Letter ASCII, param) pairs in display order; empty keeps stride slots 3-6.
    virtual std::vector<std::pair<int32_t, int32_t>> getChannelScopeEffects(int /*channel*/) { return {}; }
    // Decoder-specific toggleable channels (names may vary by loaded song/system).
    virtual std::vector<std::string> getToggleChannelNames() { return {}; }
    // Optional per-channel availability bitmap aligned with getToggleChannelNames().
    // 1 = channel currently available/active, 0 = unavailable/disabled placeholder.
    virtual std::vector<uint8_t> getToggleChannelAvailability() { return {}; }
    virtual void setToggleChannelMuted(int /*channelIndex*/, bool /*enabled*/) {}
    virtual bool getToggleChannelMuted(int /*channelIndex*/) const { return false; }
    virtual void clearToggleChannelMutes() {}
    virtual std::string getCoreStringInfo(const char* /*name*/) { return ""; }
    // Player-facing format name (e.g. "ProTracker MOD (M.K.)"). Cores whose
    // detected name lives outside getCoreStringInfo() override this; cores
    // with nothing to report return "" and the app-side table fills the gap.
    virtual std::string getFormatLabel() { return getCoreStringInfo("formatName"); }
    virtual int getCoreIntInfo(const char* /*name*/, int fallback = 0) { return fallback; }
    virtual int64_t getCoreInt64Info(const char* /*name*/, int64_t fallback = 0) { return fallback; }
    virtual float getCoreFloatInfo(const char* /*name*/, float fallback = 0.0f) { return fallback; }
    virtual std::vector<float> getCoreFloatVectorInfo(const char* /*name*/) { return {}; }
    virtual const char* getName() const = 0; // Instance name

    void attachDynamicLibraryLease(std::shared_ptr<void> lease) {
        dynamicLibraryLease = std::move(lease);
    }

protected:
    void notifyLoopPointWrap() { loopPointWrapCount.fetch_add(1, std::memory_order_relaxed); }

private:
    std::shared_ptr<void> dynamicLibraryLease;
    std::atomic<int> loopPointWrapCount { 0 };
};

#endif //SILICONPLAYER_AUDIODECODER_H
