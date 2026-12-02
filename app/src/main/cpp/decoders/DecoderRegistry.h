#ifndef SILICONPLAYER_DECODERREGISTRY_H
#define SILICONPLAYER_DECODERREGISTRY_H

#include <vector>
#include <string>
#include <functional>
#include <memory>
#include <unordered_map>
#include "AudioDecoder.h"

// Factory function type
using DecoderFactory = std::function<std::unique_ptr<AudioDecoder>()>;

struct DecoderStaticInfo {
    bool hasPlaybackCapabilities = false;
    int playbackCapabilities = 0;
    bool hasRepeatModeCapabilities = false;
    int repeatModeCapabilities = AudioDecoder::REPEAT_CAP_TRACK;
    bool hasTimelineMode = false;
    AudioDecoder::TimelineMode timelineMode = AudioDecoder::TimelineMode::Unknown;
    bool hasFixedSampleRateHz = false;
    int fixedSampleRateHz = 0;
    std::function<int(const char*)> optionApplyPolicy;
};

struct DecoderInfo {
    std::string name;
    std::vector<std::string> supportedExtensions;
    DecoderFactory factory;
    int defaultPriority; // Built-in default priority from registration
    int priority; // Lower numeric value means higher priority (Linux nice-style)
    bool enabled; // Whether this decoder is enabled
    std::vector<std::string> enabledExtensions; // User override subset (only meaningful when hasUserExtensionOverride)
    bool hasUserExtensionOverride = false; // True once setDecoderEnabledExtensions was called
    std::vector<std::string> defaultEnabledExtensions; // Decoder-declared default subset (empty = all enabled)
    DecoderStaticInfo staticInfo;
};

class DecoderRegistry {
public:
    static DecoderRegistry& getInstance();

    void registerDecoder(
            const std::string& name,
            const std::vector<std::string>& extensions,
            DecoderFactory factory,
            int priority = 0,
            DecoderStaticInfo staticInfo = {},
            const std::vector<std::string>& defaultEnabledExtensions = {});

    // failedDecoder receives the first enabled decoder whose factory failed.
    std::unique_ptr<AudioDecoder> createDecoder(const char* path, std::string* failedDecoder = nullptr);
    std::unique_ptr<AudioDecoder> createDecoderByName(const std::string& name);
    // Enabled decoders claiming the path's extensions, in pick order.
    std::vector<std::string> getDecoderClaimants(const char* path);
    // Enabled decoders whose supported extensions match the path, ignoring
    // the per-extension enable state (superset of getDecoderClaimants).
    std::vector<std::string> getDecoderExtensionSupporters(const char* path);

    // List supported extensions (only from enabled decoders with enabled extensions)
    std::vector<std::string> getSupportedExtensions();

    // Plugin management
    void setDecoderEnabled(const std::string& name, bool enabled);
    bool isDecoderEnabled(const std::string& name);
    void setDecoderPriority(const std::string& name, int priority);
    int getDecoderPriority(const std::string& name);
    int getDecoderDefaultPriority(const std::string& name);
    void setDecoderEnabledExtensions(const std::string& name, const std::vector<std::string>& extensions);
    std::vector<std::string> getDecoderEnabledExtensions(const std::string& name);
    bool hasDecoderExtensionOverride(const std::string& name);
    std::vector<std::string> getDecoderSupportedExtensions(const std::string& name);
    std::vector<std::string> getRegisteredDecoderNames();
    bool getDecoderStaticInfo(const std::string& name, DecoderStaticInfo& staticInfo);
    // Generic decoder feature detection (see AudioDecoder::kFeature* keys).
    // Probes the decoder itself; results are cached per decoder and feature.
    bool supportsDecoderFeature(const std::string& name, const std::string& feature);
    // Channel-scope text capability mask (AudioDecoder::kScopeText* bits),
    // probed from the decoder itself; cached per decoder.
    int getChannelScopeTextCapabilities(const std::string& name);

private:
    DecoderRegistry() = default;
    std::vector<DecoderInfo> decoders;

    DecoderInfo* findDecoderInfo(const std::string& name);
    void sortDecodersByPriority();
    std::unordered_map<std::string, std::unordered_map<std::string, bool>> featureSupportCache;
    std::unordered_map<std::string, int> textCapabilitiesCache;
};

#endif //SILICONPLAYER_DECODERREGISTRY_H
