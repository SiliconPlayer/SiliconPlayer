#ifndef SILICONPLAYER_AUDIOENGINE_H
#define SILICONPLAYER_AUDIOENGINE_H

#include "miniaudio.h"
#include <cmath>
#include <cstdint>
#include <thread>
#include <atomic>
#include <mutex>
#include <condition_variable>
#include <memory>
#include <vector>
#include <unordered_map>
#include <functional>
#include <array>
#include <chrono>
#include "ChannelScopeSharedState.h"
#include "decoders/AudioDecoder.h"
#include "effects/AudioEffectChain.h"
#include "spatial/SpatializerEngine.h"
#include "silicon/vis/IVisualizationAudioProvider.h"

struct SwrContext;

namespace siliconplayer::usb {
    struct StreamFormat;
}

class AudioEngine : public silicon::vis::IVisualizationAudioProvider {
public:
    explicit AudioEngine(bool offlineMode = false);
    ~AudioEngine();

    bool start();
    bool startWithPauseResumeFade(int durationMs, float attenuationDb);
    void stop();
    void stopWithPauseResumeFade(int durationMs, float attenuationDb);
    void teardownOutputStreamForSwitch();
    void releaseCurrentDecoder();
    bool isEnginePlaying() const;
    int renderOfflineAudioFrames(float* outputStereo, int numFrames, int sampleRateHz);
    void setOfflineLoopPointRepeatPasses(int passes);
    int getOfflineLoopPointWrapCount();
    void setOfflineRenderMode(bool enabled);
    bool isOfflineRenderMode() const { return offlineRenderMode.load(std::memory_order_relaxed); }
    void restart();
    void setUrl(const char* url, const char* forcedDecoder = nullptr);
    double getDurationSeconds();
    double getPositionSeconds();
    void seekToSeconds(double seconds);
    bool isSeekInProgress() const;
    void setLooping(bool enabled);
    void setRepeatMode(int mode);
    int getRepeatModeCapabilities();
    int getPlaybackCapabilities();
    int getTimelineMode();
    void pushExternalVisualizationSamples(const float* mono, int count, float vuLevel);
    void setCoreOutputSampleRate(const std::string& coreName, int sampleRateHz);
    void setCoreOption(const std::string& coreName, const std::string& optionName, const std::string& optionValue);
    void setFastTrackSwitchStartupHint(bool enabled);
    void setOutputShadowMuted(bool muted);
    // Whether channel scope is mounted on screen. Its queue ceiling must hold
    // then, not only while it is actively pulling: a paused scope stops
    // pulling, and the next start would otherwise fill past what the scope's
    // presentation-delay estimate can span.
    void setChannelScopeVisualizerActive(bool active);
    int getCoreOptionApplyPolicy(const std::string& coreName, const std::string& optionName);
    int getCoreCapabilities(const std::string& coreName);
    int getCoreRepeatModeCapabilities(const std::string& coreName);
    int getCoreTimelineMode(const std::string& coreName);
    int getCoreFixedSampleRateHz(const std::string& coreName);
    void setAudioPipelineConfig(int backendPreference, int performanceMode, int bufferPreset, int resamplerPreference, bool allowFallback);
    void setBackgroundPlaybackMode(bool enabled);
    bool consumeNaturalEndEvent();
    bool consumeTransportErrorEvent();
    bool consumeDecoderFallbackEvent(std::string& unavailable, std::string& fallback);
    // One-shot advisory from the decoder that just opened (see
    // AudioDecoder::takeStartupNotice).
    bool consumeDecoderNoticeEvent(std::string& kind, std::string& decoderName);
    std::string getTitle();
    std::string getArtist();
    std::string getComposer();
    std::string getGenre();
    std::string getAlbum();
    std::string getYear();
    std::string getDate();
    std::string getCopyright();
    std::string getComment();
    int getSampleRate();
    bool hasNativeSampleRate();
    int getDisplayChannelCount();
    int getChannelCount() override;
    int getBitDepth();
    std::string getBitDepthLabel();
    std::string getCurrentDecoderName();
    int getSubtuneCount();
    int getCurrentSubtuneIndex();
    bool selectSubtune(int index);
    std::string getSubtuneTitle(int index);
    std::string getSubtuneArtist(int index);
    double getSubtuneDurationSeconds(int index);
    int getDecoderRenderSampleRateHz() const;
    int getOutputStreamSampleRateHz() const;
    std::string getCurrentFormatLabel();
    std::string getOpenMptModuleTypeLong();
    std::string getOpenMptTracker();
    std::string getOpenMptSongMessage();
    int getOpenMptOrderCount();
    int getOpenMptPatternCount();
    int getOpenMptInstrumentCount();
    int getOpenMptSampleCount();
    std::string getOpenMptInstrumentNames();
    std::string getOpenMptSampleNames();
    std::string getXmpInstrumentNames();
    std::string getXmpSampleNames();
    std::string getXmpFormatName();
    std::string getXmpSongMessage();
    std::string getXmpModuleMd5();
    std::string getXmpMixerName();
    int getXmpChannelCount();
    int getXmpOrderCount();
    int getXmpPatternCount();
    int getXmpTrackCount();
    int getXmpInstrumentCount();
    int getXmpSampleCount();
    int getXmpInitialSpeed();
    int getXmpInitialBpm();
    int getXmpRestartPosition();
    int getXmpCurrentOrder();
    int getXmpCurrentPattern();
    int getXmpCurrentRow();
    int getXmpCurrentTick();
    int getXmpCurrentSpeed();
    int getXmpCurrentBpm();
    int getXmpLoopCount();
    int getUfmodInfo(const std::string& name);
    std::string getAyflyFormatName();
    std::string getAyflyChipName();
    std::string getAyflyPlayerName();
    std::string getAyflyMixerName();
    int getAyflyChannelCount();
    int getAyflyLoopPointMs();
    int getAyflySubsongCount();
    int getAyflyCurrentSubsong();
    int getAyflyInterruptHz();
    std::vector<float> getOpenMptChannelVuLevels();
    std::vector<float> getChannelScopeSamples(int samplesPerChannel);
    void getChannelScopeSamples(int samplesPerChannel, std::vector<float>& outFlat);
    bool tryGetChannelScopeSamples(int samplesPerChannel, std::vector<float>& outFlat);
    void scopeHoldStore(const std::vector<float>& window) {
        std::lock_guard<std::mutex> lock(scopeHoldMutex);
        scopeHoldFlat = window;
        scopeHoldValid = true;
    }
    void scopeHoldRestore(std::vector<float>& out) {
        std::lock_guard<std::mutex> lock(scopeHoldMutex);
        if (scopeHoldValid) out = scopeHoldFlat;
    }
    void scopeHoldReset() {
        std::lock_guard<std::mutex> lock(scopeHoldMutex);
        scopeHoldFlat.clear();
        scopeHoldFlat.shrink_to_fit();
        scopeHoldValid = false;
    }
    // Debug-overlay cadence rates:
    // [0] draws/s, [1] snapshot updates/s, [2] stale-draw %,
    // [3] static-draw % (no publish AND no window slide),
    // [4] window rewinds/s (per-callback delay jumps).
    // Counters accumulate across both scope fetch paths and reset on read.
    void getChannelScopeCadence(int ratesOut[6]);
    void accumulateScopeCadenceLocked(
            const std::shared_ptr<ChannelScopeSharedState>& state,
            int presentationDelayFrames);
    double scopePresentationDelayDecoderFrames(
            int decoderSampleRate,
            int outputSampleRate,
            int samplesPerChannel) const;
    std::vector<int32_t> getChannelScopeTextState(int maxChannels);
    // -1 when the named decoder is not loaded or reports no format-specific caps.
    int getCurrentChannelScopeTextCapabilities(const char* name);
    // Decoder generation; flips before every decoder swap (any thread).
    uint64_t getDecoderSerial() const { return decoderSerial.load(std::memory_order_relaxed); }
    std::vector<std::string> getDecoderToggleChannelNames();
    std::vector<uint8_t> getDecoderToggleChannelAvailability();
    void setDecoderToggleChannelMuted(int channelIndex, bool enabled);
    bool getDecoderToggleChannelMuted(int channelIndex);
    void clearDecoderToggleChannelMutes();
    std::string getVgmGameName();
    std::string getVgmSystemName();
    std::string getVgmReleaseDate();
    std::string getVgmEncodedBy();
    std::string getVgmNotes();
    std::string getVgmFileVersion();
    int getVgmDeviceCount();
    std::string getVgmUsedChipList();
    bool getVgmHasLoopPoint();
    std::string getFfmpegCodecName();
    std::string getFfmpegContainerName();
    std::string getFfmpegSampleFormatName();
    std::string getFfmpegChannelLayoutName();
    std::string getFfmpegEncoderName();
    std::string getGmeSystemName();
    std::string getGmeGameName();
    std::string getGmeCopyright();
    std::string getGmeComment();
    std::string getGmeDumper();
    int getGmeTrackCount();
    int getGmeVoiceCount();
    bool getGmeHasLoopPoint();
    int getGmeLoopStartMs();
    int getGmeLoopLengthMs();
    std::string getLazyUsf2GameName();
    std::string getLazyUsf2Copyright();
    std::string getLazyUsf2Year();
    std::string getLazyUsf2UsfBy();
    std::string getLazyUsf2LengthTag();
    std::string getLazyUsf2FadeTag();
    bool getLazyUsf2EnableCompare();
    bool getLazyUsf2EnableFifoFull();
    std::string getVio2sfGameName();
    std::string getVio2sfCopyright();
    std::string getVio2sfYear();
    std::string getVio2sfComment();
    std::string getVio2sfLengthTag();
    std::string getVio2sfFadeTag();
    std::string getLibupseGameName();
    std::string getLibupseCopyright();
    std::string getLibupseYear();
    std::string getLibupseComment();
    std::string getLibupseLengthTag();
    std::string getLibupseFadeTag();
    std::string getViogsfGameName();
    std::string getViogsfCopyright();
    std::string getViogsfYear();
    std::string getViogsfComment();
    std::string getViogsfLengthTag();
    std::string getViogsfFadeTag();
    std::string getNezplugppCopyright();
    std::string getNezplugppDetail();
    std::string getNezplugppFormat();
    std::string getNezplugppSongVoices();
    std::string getNezplugppSubtuneInfo();
    std::string getFluidsynthFormat();
    std::string getFluidsynthSoundfont();
    std::string getFluidsynthDivision();
    std::string getFluidsynthChannelsUsed();
    std::string getFluidsynthLoopInfo();
    int getFluidsynthTracks();
    std::string getSidFormatName();
    std::string getSidClockName();
    std::string getSidSpeedName();
    std::string getSidCompatibilityName();
    std::string getSidBackendName();
    int getSidChipCount();
    std::string getSidModelSummary();
    std::string getSidCurrentModelSummary();
    std::string getSidBaseAddressSummary();
    std::string getSidCommentSummary();
    std::string getSc68FormatName();
    std::string getSc68HardwareName();
    std::string getSc68PlatformName();
    std::string getSc68ReplayName();
    int getSc68ReplayRateHz();
    int getSc68TrackCount();
    std::string getSc68AlbumName();
    std::string getSc68Year();
    std::string getSc68Ripper();
    std::string getSc68Converter();
    std::string getSc68Timer();
    bool getSc68CanAsid();
    bool getSc68UsesYm();
    bool getSc68UsesSte();
    bool getSc68UsesAmiga();
    std::string getAdplugDescription();
    int getAdplugPatternCount();
    int getAdplugCurrentPattern();
    int getAdplugOrderCount();
    int getAdplugCurrentOrder();
    int getAdplugCurrentRow();
    int getAdplugCurrentSpeed();
    int getAdplugInstrumentCount();
    std::string getAdplugInstrumentNames();
    std::string getHivelyFormatName();
    int getHivelyFormatVersion();
    int getHivelyPositionCount();
    int getHivelyRestartPosition();
    int getHivelyTrackLengthRows();
    int getHivelyTrackCount();
    int getHivelyInstrumentCount();
    int getHivelySpeedMultiplier();
    int getHivelyCurrentPosition();
    int getHivelyCurrentRow();
    int getHivelyCurrentTempo();
    int getHivelyMixGainPercent();
    std::string getHivelyInstrumentNames();
    std::string getKlystrackFormatName();
    int getKlystrackTrackCount();
    int getKlystrackInstrumentCount();
    int getKlystrackSongLengthRows();
    int getKlystrackCurrentRow();
    std::string getKlystrackInstrumentNames();
    std::string getDnfamitrackerInstrumentNames();
    std::string getDnfamitrackerSampleNames();
    std::string getDnfamitrackerFormatName();
    std::string getDnfamitrackerSystemName();
    std::string getDnfamitrackerExpansionChips();
    std::string getDnfamitrackerCurrentSongTitle();
    int getDnfamitrackerSongChannelCount();
    int getDnfamitrackerSongCount();
    int getDnfamitrackerFrameCount();
    int getDnfamitrackerRowsPerPattern();
    int getDnfamitrackerSongSpeed();
    int getDnfamitrackerSongTempo();
    int getDnfamitrackerCurrentFrame();
    int getDnfamitrackerCurrentRow();
    std::string getFurnaceInstrumentNames();
    std::string getFurnaceSampleNames();
    std::string getFurnaceFormatName();
    int getFurnaceSongVersion();
    std::string getFurnaceSystemName();
    std::string getFurnaceSystemNames();
    int getFurnaceSystemCount();
    int getFurnaceSongChannelCount();
    int getFurnaceInstrumentCount();
    int getFurnaceWavetableCount();
    int getFurnaceSampleCount();
    int getFurnaceOrderCount();
    int getFurnaceRowsPerPattern();
    int getFurnaceCurrentOrder();
    int getFurnaceCurrentRow();
    int getFurnaceCurrentTick();
    int getFurnaceCurrentSpeed();
    int getFurnaceGrooveLength();
    float getFurnaceCurrentHz();
    std::string getUadeFormatName();
    std::string getUadeModuleName();
    std::string getUadePlayerName();
    std::string getUadeModuleFileName();
    std::string getUadePlayerFileName();
    std::string getUadeModuleMd5();
    std::string getUadeDetectionExtension();
    std::string getUadeDetectedFormatName();
    std::string getUadeDetectedFormatVersion();
    bool getUadeDetectionByContent();
    bool getUadeDetectionIsCustom();
    int getUadeSubsongMin();
    int getUadeSubsongMax();
    int getUadeSubsongDefault();
    int getUadeCurrentSubsong();
    int64_t getUadeModuleBytes();
    int64_t getUadeSongBytes();
    int64_t getUadeSubsongBytes();

    // Bitrate information
    int64_t getTrackBitrate();
    bool isTrackVBR();
    std::string getAudioBackendLabel() const;
    int getStreamBurstFrames() const;
    int getStreamBurstPeriods() const;
    void setBitPerfectMode(bool enabled);
    bool isBitPerfectModeEnabled() const { return bitPerfectModeEnabled; }
    void setUacSettlePilotTone(bool enabled) { uacSettlePilotToneEnabled.store(enabled, std::memory_order_release); }
    bool isUacSettlePilotToneEnabled() const { return uacSettlePilotToneEnabled.load(std::memory_order_acquire); }

    // Gain control
    void setMasterGain(float gainDb);
    void setPluginGain(float gainDb);
    void setSongGain(float gainDb);
    void reconfigureStream(bool resumePlayback = true);
    void syncUacStreamRate(int sampleRateHz, int channels);
    void setOutputLimiterEnabled(bool enabled);
    void setLookaheadClipperMode(int mode);
    void setMultiChannelOutputMode(int mode);
    void setEffectChainJson(std::string_view chainJson);
    std::string getEffectChainJson();
    void setEffectChainSpec(const siliconplayer::effects::EffectChainSpec& spec);
    siliconplayer::effects::EffectChainSpec getEffectChainSpec();
    void setSpatializerConfig(const siliconplayer::spatial::SpatializerConfig& config);
    siliconplayer::spatial::SpatializerConfig getSpatializerConfig();
    double getEffectChainLatencyFrames() const;
    void setMasterChannelMute(int channelIndex, bool enabled);
    void setMasterChannelSolo(int channelIndex, bool enabled);
    void setEndFadeApplyToAllTracks(bool enabled);
    void setEndFadeDurationMs(int durationMs);
    void setEndFadeCurve(int curve);
    std::vector<float> getVisualizationWaveformScope(int channelIndex, int windowMs, int triggerMode) const;
    std::vector<float> getVisualizationBars() const;
    std::vector<float> getVisualizationVuLevels() const;
    int getVisualizationChannelCount() const;
    int getAudioSessionId() const;

    // IVisualizationAudioProvider implementation
    void getWaveformScope(int channelIndex, int windowMs, int triggerMode, std::vector<float>& out) override {
        out = getVisualizationWaveformScope(channelIndex, windowMs, triggerMode);
    }
    bool getNewPcmMono(int32_t maxFrames, std::vector<float>& out) override;
    void getFftBars(std::vector<float>& out) override {
        out = getVisualizationBars();
    }
    void getVuLevels(float& left, float& right) override {
        std::vector<float> vu = getVisualizationVuLevels();
        left = vu.size() > 0 ? vu[0] : 0.0f;
        right = vu.size() > 1 ? vu[1] : left;
    }
    void getChannelScopeHistories(int samplesPerChannel, int presentationDelayFrames, std::vector<float>& flatOut, int& channelCount) override {
        // Non-blocking: on decoder contention the previous window stays in
        // place and is redrawn, instead of stalling the render thread.
        tryGetChannelScopeSamples(samplesPerChannel, flatOut);
        channelCount = samplesPerChannel > 0 ? static_cast<int>(flatOut.size() / samplesPerChannel) : 0;
    }
    void getChannelScopeTextStates(int maxChannels, std::vector<int32_t>& flatOut) override {
        flatOut = getChannelScopeTextState(maxChannels);
    }
    float getMasterGain() const;
    float getPluginGain() const;
    float getSongGain() const;
    bool getMasterChannelMute(int channelIndex) const;
    bool getMasterChannelSolo(int channelIndex) const;

private:
    ma_context miniaudioContext {};
    bool miniaudioContextInitialized = false;
    ma_device miniaudioDevice {};
    bool miniaudioDeviceInitialized = false;
    ma_backend activeMiniaudioBackend = ma_backend_null;
    int miniaudioBufferFrames = 4096;
    // Serializes stop/setUrl/start so a follow-up setUrl/start cannot
    // race the detached stopEngine thread and have its prefill cleared.
    std::mutex lifecycleMutex;
    // True while setUrl() is inside a decoder open: the open can stall
    // without bound (network reads, foreign-format probes), so stop /
    // release / start must flag instead of blocking on lifecycleMutex.
    // Count of setUrl calls in flight (quick state work plus the
    // unlocked probe): a plain bool lets an older generation's exit
    // clear a newer one's mark. stop/release/start consult this instead
    // of blocking, so a stuck probe parks only its own loader thread.
    std::atomic<int> decoderOpenCount { 0 };
    // loadGeneration value installed as the live decoder (0 = none yet).
    // Lets start() tell a pending load (defer) from an abandoned stuck
    // probe with a usable decoder installed (start now).
    std::atomic<uint64_t> installedLoadGeneration { 0 };
    // Wakes decoder IO that has no usable timeout of its own: the
    // stalled open, and later blocking reads (the seek-skip loop on a
    // dead stream) that setUrl/release wait on. Stamped by stop/release
    // or a superseding setUrl; armed for the installed decoder's whole
    // life via setOpenAbortFlag, cleared at decoder teardown.
    std::mutex openAbortMutex;
    std::atomic<bool> openAbortFlag { false };
    // Bumped on every setUrl entry; stop/release stamp the current value to
    // abort it. The open path discards its result when it finally returns.
    std::atomic<uint64_t> loadGeneration { 0 };
    std::atomic<uint64_t> abortLoadGeneration { 0 };
    // Play pressed while an open holds the mutex; honored post-install.
    std::atomic<bool> startRequestedDuringLoad { false };
    // Lock-free part of stop() shared with the open-in-flight fast path.
    void silenceForAbortDuringLoad();
    // Guards ma_device init/uninit/start/stop; held inside close/create/start
    // so short device ops (seek worker, repeat-mode stops) cannot interleave
    // with a concurrent teardown without taking lifecycleMutex.
    std::mutex deviceMutex;
    int streamSampleRate = 0;
    int streamChannelCount = 2;
    bool streamStartupPrerollPending = true;
    std::atomic<bool> fastTrackSwitchStartupHint { false }; // one-shot hint from UI track switching
    std::atomic<bool> outputStreamReady { false };
    std::atomic<int> activeOutputBackend { 0 }; // 0 inactive, or ma_backend value + 1
    int outputBackendPreference = 0; // 0 auto, 1 aaudio, 2 opensl, 3 wasapi, ...
    int outputPerformanceMode = 2; // 0 auto, 1 low-latency, 2 none, 3 power-saving
    int outputBufferPreset = 3; // 0 very small, 1 small, 2 medium, 3 large, 4 very large
    int outputResamplerPreference = 1; // 1 built-in, 2 sox
    bool outputAllowFallback = true;
    bool bitPerfectModeEnabled = false;
    std::atomic<bool> uacSettlePilotToneEnabled { false };
    std::atomic<bool> isPlaying { false };
    std::atomic<bool> playbackStreamStarted { false };
    // Shadow-render mute: when the platform (system Dolby) core owns audible
    // playback, the engine still renders to feed the visualization pipeline
    // but its output is zeroed after visualization capture.
    std::atomic<bool> outputShadowMuted { false };
    std::atomic<bool> looping { false };
    std::atomic<int> repeatMode { 0 };
    std::atomic<double> positionSeconds { 0.0 };
    std::atomic<double> cachedDurationSeconds { 0.0 };
    // Last successfully read track metadata. Served when decoderMutex is
    // busy so UI polls never block on decoder work; refreshed under
    // decoderMutex at decoder install and subtune switch.
    struct CachedSubtuneEntry {
        std::string title;
        std::string artist;
        double durationSeconds = 0.0;
    };
    mutable std::mutex metadataCacheMutex;
    std::mutex textCapsCacheMutex;
    std::string cachedTextCapsDecoderName;
    int cachedTextCaps = -1;
    std::string cachedMetadataTitle;
    std::string cachedMetadataArtist;
    std::string cachedMetadataAlbum;
    std::string cachedMetadataDecoderName;
    std::string cachedMetadataBitDepthLabel = "Unknown";
    std::string cachedMetadataCopyright;
    std::string cachedMetadataComment;
    std::string cachedMetadataNezplugppCopyright;
    std::string cachedMetadataNezplugppDetail;
    std::string cachedMetadataNezplugppFormat;
    std::string cachedMetadataNezplugppSongVoices;
    std::string cachedMetadataNezplugppSubtuneInfo;
    std::vector<CachedSubtuneEntry> cachedSubtuneEntries;
    int cachedMetadataSampleRate = 0;
    int cachedMetadataChannelCount = 0;
    int cachedMetadataSubtuneCount = 0;
    int cachedMetadataSubtuneIndex = 0;
    int cachedMetadataRepeatCaps = 1;  // AudioDecoder::REPEAT_CAP_TRACK
    // No-decoder default: SEEK | RELIABLE_DURATION | LIVE_REPEAT_MODE.
    int cachedMetadataPlaybackCaps = 7;
    bool cachedMetadataHasNativeSampleRate = false;
    // Set whenever decoder state feeding the cache changes; cleared by
    // refreshMetadataCacheLocked(). Getters serve the cache untouched
    // while clean so polls never contend on decoderMutex.
    std::atomic<bool> metadataCacheDirty { true };
    void refreshMetadataCacheLocked();

    std::unique_ptr<AudioDecoder> decoder;
    std::mutex decoderMutex;
    std::unordered_map<std::string, int> coreOutputSampleRateHz;
    std::unordered_map<std::string, std::unordered_map<std::string, std::string>> coreOptions;
    int decoderRenderSampleRate = 48000;
    std::vector<float> resampleInputBuffer;
    int resampleInputStartFrame = 0;
    double resampleInputPosition = 0.0;
    std::vector<float> resampleDecodeScratch;
    int64_t sharedAbsoluteInputPosition = 0;  // Frames consumed, shared between resamplers
    double sharedAbsoluteInputPositionBaseSeconds = 0.0;
    SwrContext* outputSoxrContext = nullptr;
    int outputSoxrInputRate = 0;
    int outputSoxrOutputRate = 0;
    int outputSoxrChannels = 0;
    bool outputSoxrUnavailable = false;
    bool resamplerPathLoggedForCurrentTrack = false;
    bool resamplerNoOpLoggedForCurrentTrack = false;
    double pendingBackwardTimelineTargetSeconds = -1.0;
    int pendingBackwardTimelineConfirmations = 0;
    double outputClockSeconds = 0.0;
    bool timelineSmootherInitialized = false;
    double timelineSmoothedSeconds = 0.0;
    std::atomic<bool> naturalEndPending { false };
    // A mid-track transport error stalls instead of ending the track: reads
    // keep retrying for kTransportStallTimeoutNs, then transportErrorPending
    // fires once and playback stops. Never set for genuine EOF.
    std::atomic<bool> transportErrorPending { false };
    std::mutex decoderFallbackMutex;
    bool decoderFallbackPending = false;
    std::string unavailableDecoderName;
    std::string fallbackDecoderName;
    void clearDecoderFallbackEvent();
    void noteDecoderFallback(const std::string& unavailable, const std::string& fallback);
    void clearDecoderNoticeEvent();
    void noteDecoderNotice(const std::string& kind, const std::string& decoderName);
    std::mutex decoderNoticeMutex;
    bool decoderNoticePending = false;
    std::string decoderNoticeKind;
    std::string decoderNoticeDecoderName;
    std::atomic<int64_t> transportStallStartNs { 0 };
    static constexpr int64_t kTransportStallTimeoutNs = 15'000'000'000;
    void clearTransportStallState() {
        transportStallStartNs.store(0, std::memory_order_relaxed);
        transportErrorPending.store(false, std::memory_order_relaxed);
    }

    // Gain control state
    std::atomic<float> masterGainDb { 0.0f };
    std::atomic<float> pluginGainDb { 0.0f };
    std::atomic<float> songGainDb { 0.0f };
    std::atomic<bool> masterMuteLeft { false };
    std::atomic<bool> masterMuteRight { false };
    std::atomic<bool> masterSoloLeft { false };
    std::atomic<bool> masterSoloRight { false };
    std::atomic<bool> outputLimiterEnabled { false };
    std::atomic<int> lookaheadClipperMode { 1 };
    std::atomic<int> multiChannelOutputMode { 0 }; // 0 ffmpeg only, 1 all decoders, 2 disabled
    siliconplayer::effects::AudioEffectChain effectChain;
    // Guarded by decoderMutex. The install marker tracks which decoder the
    // chain was pushed for; the generation invalidates in-flight chunks.
    uint64_t decoderInstallGeneration = 0;
    uint64_t effectChainDecoderGeneration = 0;
    uint64_t effectChainGeneration = 0;
    siliconplayer::spatial::SpatializerEngine spatializerEngine;
    float outputLimiterGain = 1.0f;
    std::vector<float> lookaheadClipperDelayLine;
    size_t lookaheadClipperWriteIndex = 0;
    int lookaheadClipperSampleRate = 0;
    int lookaheadClipperChannels = 0;
    int lookaheadClipperLastMode = 1;
    std::atomic<bool> endFadeApplyToAllTracks { false };
    std::atomic<int> endFadeDurationMs { 10000 };
    std::atomic<int> endFadeCurve { 0 }; // 0 linear, 1 ease-in, 2 ease-out
    std::atomic<int> offlineLoopPointRepeatPasses { 0 };
    mutable std::mutex visualizationMutex;
    std::array<float, 256> visualizationWaveformLeft {};
    std::array<float, 256> visualizationWaveformRight {};
    std::array<float, 16384> visualizationScopeHistoryLeft {};
    std::array<float, 16384> visualizationScopeHistoryRight {};
    int visualizationScopeWriteIndex = 0;
    int visualizationPcmFeedReadIndex = 0;
    mutable std::array<int, 2> visualizationScopePrevTriggerIndex { -1, -1 };
    std::array<float, 2> visualizationVuLevels {};
    std::atomic<int> visualizationChannelCount { 2 };
    std::array<float, 16384> visualizationMonoHistory {};
    int visualizationMonoWriteIndex = 0;
    int visualizationLastCallbackFrames = 0;
    // Frames handed to the ring since the last callback gap longer than
    // kVisBurstBoundaryNs; the playhead sweeps that whole span, which rides
    // out AAudio's bursty delivery. Bounded to half the history ring.
    int visualizationScopeBurstFrames = 0;
    static constexpr int64_t kVisBurstBoundaryNs = 20'000'000;
    int64_t visualizationLastCallbackNs = 0;
    // Monotonic frames handed to the ring since the stream opened; paired with
    // the device's consumed-frame counter to derive the exact play position.
    int64_t visualizationScopeWrittenFrames = 0;
    // Last produced scope window, served while the fetch returns empty.
    mutable std::mutex scopeHoldMutex;
    std::vector<float> scopeHoldFlat;
    bool scopeHoldValid = false;
    // Frames handed to the miniaudio device callback; the only playhead
    // source that works on AAudio builds whose consumed-frame counter
    // always reads zero (observed on JieLi).
    std::atomic<int64_t> miniaudioFramesFed { 0 };
    // Scope compensation ratchet: base bounded per callback, decays uncapped
    // across the interval so the window slides on large-period transports.
    mutable std::atomic<double> visScopeCompBase { 0.0 };
    mutable std::atomic<int64_t> visScopeCompBaseCbNs { 0 };
    mutable std::mutex visScopeCadenceMutex;
    mutable uint64_t visScopeCadenceDraws = 0;
    mutable uint64_t visScopeCadenceStaleDraws = 0;
    mutable uint64_t visScopeCadencePublishes = 0;
    mutable uint64_t visScopeCadenceLastPubTotal = 0;
    mutable int64_t visScopeCadenceWindowStartNs = 0;
    mutable int visScopeCadenceLastDelay = -1;
    mutable uint64_t visScopeCadenceStaticDraws = 0;
    mutable uint64_t visScopeCadenceRewinds = 0;
    mutable std::atomic<int64_t> visualizationLastRequestNs { 0 };
    mutable std::atomic<uint32_t> visualizationRequestedFeatures { 0 };

    static constexpr uint32_t kVisualizationFeatureWaveform = 1u << 0;
    static constexpr uint32_t kVisualizationFeatureBars = 1u << 1;
    static constexpr uint32_t kVisualizationFeatureVu = 1u << 2;
    static constexpr uint32_t kVisualizationFeatureChannelCount = 1u << 3;
    // Declares vis demand without gating the waveform/bars/VU work; the
    // per-chunk timestamp refresh stays alive for channel-scope-only sessions.
    static constexpr uint32_t kVisualizationFeatureChannelScope = 1u << 4;

    int resolveOutputSampleRateForCore(const std::string& coreName) const;
    int resolveOutputStreamChannelsForTrackLocked() const;
    bool isFfmpegMultichannelTrackLocked() const;
    int resolveDecoderOutputChannelsForTrackLocked() const;
    siliconplayer::spatial::BedLayoutId resolveDecoderOutputBedLayoutLocked(int decodeChannels) const;
    void applyStreamBufferPreset();
    void resetResamplerStateLocked(bool preserveBuffer = false);
    // Callers must hold decoderMutex, which also orders it before the decoder
    // can be destroyed and its plugin unloaded.
    void resetScopeStateCacheLocked();
    bool ensureOutputSoxrContextLocked(int channels, int inputRate, int outputRate);
    void freeOutputSoxrContextLocked();
    int readFromDecoderLocked(float* buffer, int numFrames, int channels, bool& reachedEnd);
    void renderResampledLocked(float* outputData, int32_t numFrames, int channels, int streamRate, bool& reachedEnd, int* renderedFrames = nullptr);
    void renderSoxrResampledLocked(float* outputData, int32_t numFrames, int channels, int streamRate, int renderRate, bool& reachedEnd, int* renderedFrames = nullptr);
    void recoverStreamIfNeeded();
    void recoverStreamIfNeededLocked();
    void primeRenderQueueForStreamStart();
    void stopOutputStreamLocked();
    void clearRenderQueue();
    void prependRenderQueueSilence(int numFrames, int channels);
    void appendRenderQueue(const float* data, int numFrames, int channels);
    int popRenderQueue(float* outputData, int numFrames, int channels);
    int renderQueueFrames() const;
    void ensureRenderQueueCapacityLocked(size_t minSampleCapacity);
    void renderWorkerLoop();
    void updateRenderQueueTuning();
    bool requestStreamStart();
    void requestStreamStop();
    bool isStreamDisconnectedOrClosed() const;
    bool createMiniaudioStream();
    void closeMiniaudioStream();
    bool renderOutputCallbackFrames(float* outputData, int32_t numFrames, int callbackRate, int* outFramesCopied = nullptr);
    int provideUacDirectFrames(uint8_t* dst, int maxFrames, const siliconplayer::usb::StreamFormat& fmt);
    void uacFeederLoop();
    void clearUacFifo();
    void clearUacFifoLocked();
    int popUacFifo(float* dst, int frames, int channels);
    void pushUacFifo(const float* data, int frames, int channels);
    int uacFifoFramesLocked() const;

    // Renders ahead into a FIFO so USB packet pacing never depends on the
    // render pipeline's worst-case latency.
    std::thread uacFeederThread;
    std::atomic<bool> uacFeederStop { false };
    std::atomic<bool> uacFifoPrimed { false };
    std::mutex uacFifoMutex;
    std::vector<float> uacFifoRing;
    size_t uacFifoReadIndex = 0;
    size_t uacFifoWriteIndex = 0;
    size_t uacFifoSampleCount = 0;
    int uacFifoRate = 0;
    int uacFifoChannels = 0;

    std::atomic<bool> intentionalStreamTeardown{false};

    void createStream();
    void closeStream();

    // Gain processing helpers
    static float dbToGain(float db);
    float computeEndFadeGainLocked(double playbackPositionSeconds) const;
    void beginPauseResumeFadeLocked(bool fadeIn, int streamRate, int durationMs, float attenuationDb);
    float nextPauseResumeFadeGainLocked();
    void applyGain(float* buffer, int numFrames, int channels, float extraGain = 1.0f);
    void applyMasterChannelRouting(float* buffer, int numFrames, int channels);
    void applyEffectChain(float* buffer, int numFrames, int channels, int sampleRate);
    void applyOutputLimiter(float* buffer, int numFrames, int channels);
    void applyLookaheadClipper(float* buffer, int numFrames, int channels, int sampleRate);
    void resetLookaheadClipperStateLocked();
    void updateVisualizationDataFromOutputCallback(const float* buffer, int numFrames, int channels, uint32_t requestedFeatures);
    void markVisualizationRequested(uint32_t features) const;
    bool shouldUpdateVisualization(uint32_t* outFeatures) const;
    // Frames behind the newest ring sample at "now"; -1 when the backend cannot
    // report its consumed-frame position. extractFrames bounds the read window.
    int64_t visualizationScopePlayheadBehindFrames(int extractFrames) const;
    int64_t visualizationDeviceFramesRead() const;
    // Depth of the downstream sink buffer between the data callback and the
    // output clock, from AAudioStream_getTimestamp; -1 when unsupported.
    int64_t visualizationSinkBacklogFrames() const;

    // Callback
    static void miniaudioDataCallback(
            ma_device* pDevice,
            void* pOutput,
            const void* pInput,
            ma_uint32 frameCount);
    static void miniaudioStopCallback(ma_device* pDevice);

    float phase = 0.0f;
    std::atomic<bool> streamNeedsRebuild { false };
    std::atomic<bool> resumeAfterRebuild { false };
    std::atomic<bool> refreshPausedStreamOnNextStart { false };
    std::atomic<uint64_t> decoderSerial { 0 };
    // Scope pulls run on the GL thread without the decoder mutex; this cache
    // is refreshed whenever a scope call holds the mutex and validated
    // against decoderSerial so a decoder swap never serves a dead state.
    // Holds plugin-owned state, so it must be dropped before the decoder is.
    mutable std::mutex scopeStateCacheMutex;
    mutable std::shared_ptr<ChannelScopeSharedState> scopeStateCache;
    mutable int scopeStateCacheDecoderRate = 0;
    mutable uint64_t scopeStateCacheSerial = 0;
    mutable bool scopeStateCacheValid = false;
    // Same idea for the toggle channel list: a contended decoder mutex would
    // otherwise hand the UI an empty list, which sticks for the whole track.
    mutable std::mutex toggleChannelNamesCacheMutex;
    mutable std::vector<std::string> toggleChannelNamesCache;
    mutable uint64_t toggleChannelNamesCacheSerial = 0;
    mutable bool toggleChannelNamesCacheValid = false;
    // Last good values for the decoder-specific info getters. A track info
    // poll issues dozens of them; under contention they must all serve the
    // same snapshot instead of mixing fresh values with blank defaults.
    struct DecoderInfoCache {
        mutable std::mutex mutex;
        std::unordered_map<std::string, std::string> strings;
        std::unordered_map<std::string, int> ints;
        std::unordered_map<std::string, int64_t> int64s;
        std::unordered_map<std::string, float> floats;
        std::vector<uint8_t> channelAvailability;
        bool channelAvailabilityValid = false;
        uint64_t serial = 0;
        std::chrono::steady_clock::time_point updatedAt;
        bool valid = false;
    };
    mutable DecoderInfoCache decoderInfoCache;
    std::string getCachedCoreString(const char* key, const char* infoKey);
    std::string getCachedCoreString(const char* key, const std::function<std::string()>& read);
    int getCachedCoreInt(const char* key, const char* infoKey, int fallback);
    int getCachedCoreInt(const char* key, const std::function<int()>& read, int fallback = 0);
    int64_t getCachedCoreInt64(const char* key, const char* infoKey, int64_t fallback);
    float getCachedCoreFloat(const char* key, const char* infoKey, float fallback);
    std::vector<uint8_t> getCachedChannelAvailability();
    void clearDecoderInfoCaches();
    std::thread seekWorkerThread;
    std::mutex seekWorkerMutex;
    std::condition_variable seekWorkerCv;
    bool seekWorkerStop = false;
    bool seekRequestPending = false;
    double seekRequestSeconds = 0.0;
    uint64_t seekRequestDecoderSerial = 0;
    std::atomic<bool> seekInProgress { false };
    std::atomic<bool> seekAbortRequested { false };
    std::atomic<bool> stopStreamAfterSeek { false };
    std::vector<float> asyncSeekDiscardBuffer;
    double runAsyncSeekLocked(double targetSeconds);
    void seekWorkerLoop();
    std::thread renderWorkerThread;
    mutable std::mutex renderQueueMutex;
    std::condition_variable renderWorkerCv;
    std::vector<float> renderQueueRing;
    size_t renderQueueReadIndex = 0;
    size_t renderQueueWriteIndex = 0;
    size_t renderQueueSampleCount = 0;
    std::atomic<int> renderWorkerChunkFrames { 256 };
    std::atomic<int> renderWorkerTargetFrames { 16384 };
    std::atomic<bool> backgroundPlaybackMode { false };
    std::atomic<bool> channelScopeVisualizerActive { false };
    std::atomic<bool> offlineRenderMode { false };
    std::atomic<int64_t> renderQueueRecoveryBoostUntilNs { 0 };
    std::atomic<int64_t> lastFillDecodeNs { 0 };
    std::atomic<uint64_t> renderQueueUnderrunCount { 0 };
    std::atomic<uint64_t> renderQueueUnderrunFrames { 0 };
    std::atomic<uint64_t> renderQueueCallbackCount { 0 };
    std::atomic<int64_t> renderQueueLastUnderrunLogNs { 0 };
    std::atomic<int64_t> lastAudibleStreamStartNs { 0 };
    bool renderWorkerStop = false;
    std::atomic<bool> renderTerminalStopPending { false };
    std::atomic<bool> pendingResumeFadeOnStart { false };
    std::atomic<int> pendingResumeFadeDurationMs { 100 };
    std::atomic<float> pendingResumeFadeAttenuationDb { 16.0f };
    std::atomic<bool> pendingPauseFadeRequest { false };
    std::atomic<int> pendingPauseFadeDurationMs { 100 };
    std::atomic<float> pendingPauseFadeAttenuationDb { 16.0f };
    bool pauseResumeFadeOutStopPending = false;
    int pauseResumeFadeTotalFrames = 0;
    int pauseResumeFadeProcessedFrames = 0;
    float pauseResumeFadeFromGain = 1.0f;
    float pauseResumeFadeToGain = 1.0f;
};

#endif //SILICONPLAYER_AUDIOENGINE_H
