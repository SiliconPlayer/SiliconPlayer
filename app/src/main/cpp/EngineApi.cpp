#define SP_LOG_MODULE "SiliconPlayerNative"
#include "SiliconLog.h"
#include "engine_api.h"
#include "AudioEngine.h"
#include "EngineSession.h"
#include "ChannelScopeTrigger.h"
#include "decoders/DecoderRegistry.h"
#include "effects/EffectRegistry.h"
#include "spatial/SpatializerConfigJson.h"
#include "silicon/vis/vis_api.h"

#include <algorithm>
#include <clocale>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <exception>
#include <locale>
#include <mutex>
#include <new>
#include <sstream>
#include <string>
#include <string_view>
#include <thread>
#include <vector>

namespace {
ChannelScopeTrigger channelScopeTrigger;

AudioEngine* currentEngine() {
    return getGlobalAudioEngine();
}

static bool isValidUtf8(std::string_view text) {
    size_t i = 0;
    const size_t n = text.size();
    while (i < n) {
        const unsigned char c = static_cast<unsigned char>(text[i]);
        if (c <= 0x7F) {
            ++i;
            continue;
        }

        if (c >= 0xC2 && c <= 0xDF) {
            if (i + 1 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            if ((c1 & 0xC0) != 0x80) return false;
            i += 2;
            continue;
        }

        if (c == 0xE0) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if (c1 < 0xA0 || c1 > 0xBF || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c >= 0xE1 && c <= 0xEC) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if ((c1 & 0xC0) != 0x80 || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c == 0xED) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if (c1 < 0x80 || c1 > 0x9F || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c >= 0xEE && c <= 0xEF) {
            if (i + 2 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            if ((c1 & 0xC0) != 0x80 || (c2 & 0xC0) != 0x80) return false;
            i += 3;
            continue;
        }

        if (c == 0xF0) {
            if (i + 3 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            const unsigned char c3 = static_cast<unsigned char>(text[i + 3]);
            if (c1 < 0x90 || c1 > 0xBF ||
                (c2 & 0xC0) != 0x80 ||
                (c3 & 0xC0) != 0x80) return false;
            i += 4;
            continue;
        }

        if (c >= 0xF1 && c <= 0xF3) {
            if (i + 3 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            const unsigned char c3 = static_cast<unsigned char>(text[i + 3]);
            if ((c1 & 0xC0) != 0x80 ||
                (c2 & 0xC0) != 0x80 ||
                (c3 & 0xC0) != 0x80) return false;
            i += 4;
            continue;
        }

        if (c == 0xF4) {
            if (i + 3 >= n) return false;
            const unsigned char c1 = static_cast<unsigned char>(text[i + 1]);
            const unsigned char c2 = static_cast<unsigned char>(text[i + 2]);
            const unsigned char c3 = static_cast<unsigned char>(text[i + 3]);
            if (c1 < 0x80 || c1 > 0x8F ||
                (c2 & 0xC0) != 0x80 ||
                (c3 & 0xC0) != 0x80) return false;
            i += 4;
            continue;
        }

        return false;
    }
    return true;
}

static std::string latin1ToUtf8(std::string_view latin1) {
    std::string utf8;
    utf8.reserve(latin1.size() * 2);
    for (unsigned char c : latin1) {
        if (c < 0x80) {
            utf8.push_back(static_cast<char>(c));
        } else {
            utf8.push_back(static_cast<char>(0xC0 | (c >> 6)));
            utf8.push_back(static_cast<char>(0x80 | (c & 0x3F)));
        }
    }
    return utf8;
}

SpString copyString(std::string_view value) {
    const std::string text = isValidUtf8(value) ? std::string(value) : latin1ToUtf8(value);
    auto* data = static_cast<char*>(std::malloc(text.size() + 1));
    if (!data) throw std::bad_alloc();
    std::memcpy(data, text.c_str(), text.size() + 1);
    return {data, text.size()};
}

template<typename Array, typename T>
Array copyArray(const std::vector<T>& values) {
    auto* data = static_cast<T*>(std::malloc(std::max<size_t>(1, values.size()) * sizeof(T)));
    if (!data) throw std::bad_alloc();
    if (!values.empty()) {
        std::memcpy(data, values.data(), values.size() * sizeof(T));
    }
    return {data, values.size()};
}

SpFloatArray copyFloats(const std::vector<float>& values) {
    return copyArray<SpFloatArray>(values);
}

SpIntArray copyInts(const std::vector<int32_t>& values) {
    return copyArray<SpIntArray>(values);
}

SpByteArray copyBytes(const std::vector<uint8_t>& values) {
    return copyArray<SpByteArray>(values);
}

SpStringArray copyStrings(const std::vector<std::string>& values) {
    auto* data = static_cast<SpString*>(std::calloc(std::max<size_t>(1, values.size()), sizeof(SpString)));
    if (!data) throw std::bad_alloc();
    SpStringArray result{data, values.size()};
    try {
        for (size_t i = 0; i < values.size(); ++i) {
            data[i] = copyString(values[i]);
        }
        return result;
    } catch (...) {
        siliconplayer_engine_free_strings(result);
        throw;
    }
}
}

#define SP_API_CATCH(fallback) \
    catch (const std::exception& error) { \
        LOGE("%s: %s", __func__, error.what()); \
        return fallback; \
    } catch (...) { \
        LOGE("%s: unexpected exception", __func__); \
        return fallback; \
    }

extern "C" {

uint32_t siliconplayer_engine_abi_version(void) {
    return SP_ENGINE_ABI_VERSION;
}

void siliconplayer_engine_initialize(void) try {
    static std::once_flag initialized;
    std::call_once(initialized, [] {
        std::setlocale(LC_ALL, "C");
        try {
            std::locale::global(std::locale::classic());
        } catch (...) {}
        try {
            std::ostringstream warm;
            warm << 1234567 << 1.5;
            volatile size_t warmSize = warm.str().size();
            (void) warmSize;
        } catch (...) {}
    });
} SP_API_CATCH()

void siliconplayer_engine_free(void* data) {
    std::free(data);
}

void siliconplayer_engine_free_strings(SpStringArray strings) {
    if (strings.data == nullptr) return;
    for (size_t i = 0; i < strings.length; ++i) {
        std::free(strings.data[i].data);
    }
    std::free(strings.data);
}

void siliconplayer_engine_free_track_metadata(SpTrackMetadata metadata) {
    std::free(metadata.title.data);
    std::free(metadata.artist.data);
    std::free(metadata.album.data);
}

}

extern "C" void silicon_vis_projectm_clear_last_preset();

namespace {

struct LegacyDspShimState {
    bool forceMono = false;
    int bassDepth = 2;
    int bassRange = 2;
    int surroundDepth = 8;
    int surroundDelayMs = 20;
    int reverbDepth = 8;
    int reverbPreset = 0;
    int bitCrushBits = 16;
};

std::mutex gLegacyDspShimMutex;
LegacyDspShimState gLegacyDspShim;

int legacyOpenMptOrderRank(std::string_view id) {
    if (id == "openmpt.bass") return 0;
    if (id == "openmpt.surround") return 1;
    if (id == "openmpt.reverb") return 2;
    if (id == "openmpt.bitcrush") return 3;
    return 100;
}

const siliconplayer::effects::EffectNodeSpec* findActiveNode(
        const siliconplayer::effects::EffectChainSpec& spec,
        std::string_view id) {
    for (const auto& node : spec.nodes) {
        if (node.id == id && node.enabled) {
            return &node;
        }
    }
    return nullptr;
}

void syncShimDefaultsFromSpecLocked(const siliconplayer::effects::EffectChainSpec& spec) {
    gLegacyDspShim.forceMono = spec.masterOptions.mono;
    for (const auto& node : spec.nodes) {
        if (node.id == "openmpt.bass" && node.params.size() >= 2) {
            gLegacyDspShim.bassDepth = static_cast<int>(std::lrint(node.params[0]));
            gLegacyDspShim.bassRange = static_cast<int>(std::lrint(node.params[1]));
        } else if (node.id == "openmpt.surround" && node.params.size() >= 2) {
            gLegacyDspShim.surroundDepth = static_cast<int>(std::lrint(node.params[0]));
            gLegacyDspShim.surroundDelayMs = static_cast<int>(std::lrint(node.params[1]));
        } else if (node.id == "openmpt.reverb" && node.params.size() >= 2) {
            gLegacyDspShim.reverbDepth = static_cast<int>(std::lrint(node.params[0]));
            gLegacyDspShim.reverbPreset = static_cast<int>(std::lrint(node.params[1]));
        } else if (node.id == "openmpt.bitcrush" && !node.params.empty()) {
            gLegacyDspShim.bitCrushBits = static_cast<int>(std::lrint(node.params[0]));
        }
    }
}

void upsertOrRemoveLegacyNodeLocked(
        siliconplayer::effects::EffectChainSpec& spec,
        std::string_view id,
        bool enabled,
        std::vector<float> params) {
    for (auto it = spec.nodes.begin(); it != spec.nodes.end(); ++it) {
        if (it->id == id) {
            if (!enabled) {
                spec.nodes.erase(it);
            } else {
                it->enabled = true;
                it->params = std::move(params);
            }
            return;
        }
    }
    if (!enabled) {
        return;
    }
    const int targetRank = legacyOpenMptOrderRank(id);
    auto insertPos = spec.nodes.end();
    for (auto it = spec.nodes.begin(); it != spec.nodes.end(); ++it) {
        const int rank = legacyOpenMptOrderRank(it->id);
        if (rank < 100 && rank > targetRank) {
            insertPos = it;
            break;
        }
    }
    siliconplayer::effects::EffectNodeSpec created;
    created.id = std::string(id);
    created.enabled = true;
    created.params = std::move(params);
    spec.nodes.insert(insertPos, std::move(created));
}

void updateLegacyNodeParamsIfPresentLocked(
        siliconplayer::effects::EffectChainSpec& spec,
        std::string_view id,
        const std::vector<float>& params) {
    for (auto& node : spec.nodes) {
        if (node.id == id) {
            node.params = params;
            return;
        }
    }
}

} // namespace

extern "C" {

uint8_t siliconplayer_engine_is_audio_backend_supported(int32_t backendId) try {
    if (backendId == 0) return 1;
    ma_backend backend = ma_backend_null;
    switch (backendId) {
        case 1: backend = ma_backend_aaudio; break;
        case 2: backend = ma_backend_opensl; break;
        case 3: backend = ma_backend_wasapi; break;
        case 4: backend = ma_backend_dsound; break;
        case 5: backend = ma_backend_winmm; break;
        case 6: backend = ma_backend_coreaudio; break;
        case 7: backend = ma_backend_alsa; break;
        case 8: backend = ma_backend_pulseaudio; break;
        case 9: backend = ma_backend_jack; break;
        case 10: backend = ma_backend_sndio; break;
        case 11: backend = ma_backend_audio4; break;
        case 12: backend = ma_backend_oss; break;
        case 13: backend = ma_backend_null; break;
        default: return 0;
    }
    return ma_is_backend_enabled(backend) ? 1 : 0;
} SP_API_CATCH({})

void siliconplayer_engine_start(void) try {
    sp_engine_ensure();
    currentEngine()->start();
} SP_API_CATCH()

void siliconplayer_engine_stop_async(void) try {
    if (currentEngine() != nullptr) {
        AudioEngine* engine = currentEngine();
        std::thread([engine]() {
            engine->stop();
        }).detach();
    }
} SP_API_CATCH()

void siliconplayer_engine_stop(void) try {
    if (currentEngine() != nullptr) {
        currentEngine()->stop();
    }
} SP_API_CATCH()

uint8_t siliconplayer_engine_is_playing(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->isEnginePlaying() ? 1 : 0;
} SP_API_CATCH({})

void siliconplayer_engine_load_audio(const char* path) try {
    if (path == nullptr) return;
    sp_engine_ensure();

    // A decoder throwing (e.g. bad_alloc on a corrupt file) must not abort
    // the process; a failed open leaves no decoder loaded.
    try {
        currentEngine()->setUrl(path);
    } catch (const std::exception& e) {
        LOGE("loadAudio: decoder threw: %s", e.what());
    } catch (...) {
        LOGE("loadAudio: decoder threw unknown exception");
    }
} SP_API_CATCH()

SpStringArray siliconplayer_engine_get_supported_extensions(void) try {
    return copyStrings(DecoderRegistry::getInstance().getSupportedExtensions());
} SP_API_CATCH({})

double siliconplayer_engine_get_duration(void) try {
    if (currentEngine() == nullptr) {
        return 0.0;
    }
    return currentEngine()->getDurationSeconds();
} SP_API_CATCH({})

double siliconplayer_engine_get_position(void) try {
    if (currentEngine() == nullptr) {
        return 0.0;
    }
    return currentEngine()->getPositionSeconds();
} SP_API_CATCH({})

uint8_t siliconplayer_engine_consume_natural_end_event(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->consumeNaturalEndEvent() ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_consume_transport_error_event(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->consumeTransportErrorEvent() ? 1 : 0;
} SP_API_CATCH({})

SpStringArray siliconplayer_engine_consume_decoder_fallback_event(void) try {
    if (currentEngine() == nullptr) return {};
    std::string unavailable;
    std::string fallback;
    if (!currentEngine()->consumeDecoderFallbackEvent(unavailable, fallback)) return {};
    return copyStrings({unavailable, fallback});
} SP_API_CATCH({})

SpStringArray siliconplayer_engine_consume_decoder_notice_event(void) try {
    if (currentEngine() == nullptr) return {};
    std::string kind;
    std::string decoderName;
    if (!currentEngine()->consumeDecoderNoticeEvent(kind, decoderName)) return {};
    return copyStrings({kind, decoderName});
} SP_API_CATCH({})

void siliconplayer_engine_seek_to(double seconds) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->seekToSeconds(static_cast<double>(seconds));
} SP_API_CATCH()

uint8_t siliconplayer_engine_is_seek_in_progress(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->isSeekInProgress() ? 1 : 0;
} SP_API_CATCH({})

void siliconplayer_engine_set_looping(uint8_t enabled) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setLooping(enabled != 0);
} SP_API_CATCH()

void siliconplayer_engine_set_repeat_mode(int32_t mode) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setRepeatMode(static_cast<int>(mode));
} SP_API_CATCH()

void siliconplayer_engine_set_core_output_sample_rate(const char* coreName, int32_t sampleRateHz) try {
    if (coreName == nullptr) return;
    sp_engine_ensure();

    currentEngine()->setCoreOutputSampleRate(coreName, static_cast<int>(sampleRateHz));
} SP_API_CATCH()

void siliconplayer_engine_set_core_option(const char* coreName, const char* optionName, const char* optionValue) try {
    if (coreName == nullptr || optionName == nullptr || optionValue == nullptr) return;
    sp_engine_ensure();



    currentEngine()->setCoreOption(coreName, optionName, optionValue);
} SP_API_CATCH()

int32_t siliconplayer_engine_get_core_capabilities(const char* coreName) try {
    if (coreName == nullptr) return 0;
    sp_engine_ensure();

    int caps = currentEngine()->getCoreCapabilities(coreName);

    return static_cast<int32_t>(caps);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_core_repeat_mode_capabilities(const char* coreName) try {
    if (coreName == nullptr) return 0;
    sp_engine_ensure();

    const int caps = currentEngine()->getCoreRepeatModeCapabilities(coreName);

    return static_cast<int32_t>(caps);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_core_timeline_mode(const char* coreName) try {
    if (coreName == nullptr) return 0;
    sp_engine_ensure();

    const int mode = currentEngine()->getCoreTimelineMode(coreName);

    return static_cast<int32_t>(mode);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_core_option_apply_policy(const char* coreName, const char* optionName) try {
    if (coreName == nullptr || optionName == nullptr) return 0;
    sp_engine_ensure();


    const int policy = currentEngine()->getCoreOptionApplyPolicy(coreName, optionName);

    return static_cast<int32_t>(policy);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_core_fixed_sample_rate_hz(const char* coreName) try {
    if (coreName == nullptr) return 0;
    sp_engine_ensure();

    int hz = currentEngine()->getCoreFixedSampleRateHz(coreName);

    return static_cast<int32_t>(hz);
} SP_API_CATCH({})

void siliconplayer_engine_set_audio_pipeline_config(int32_t backendPreference, int32_t performanceMode, int32_t bufferPreset, int32_t resamplerPreference, uint8_t allowFallback) try {
    sp_engine_ensure();
    currentEngine()->setAudioPipelineConfig(
            static_cast<int>(backendPreference),
            static_cast<int>(performanceMode),
            static_cast<int>(bufferPreset),
            static_cast<int>(resamplerPreference),
            allowFallback != 0
    );
} SP_API_CATCH()

void siliconplayer_engine_set_end_fade_apply_to_all_tracks(uint8_t enabled) try {
    sp_engine_ensure();
    currentEngine()->setEndFadeApplyToAllTracks(enabled != 0);
} SP_API_CATCH()

void siliconplayer_engine_set_end_fade_duration_ms(int32_t durationMs) try {
    sp_engine_ensure();
    currentEngine()->setEndFadeDurationMs(static_cast<int>(durationMs));
} SP_API_CATCH()

void siliconplayer_engine_set_end_fade_curve(int32_t curve) try {
    sp_engine_ensure();
    currentEngine()->setEndFadeCurve(static_cast<int>(curve));
} SP_API_CATCH()

SpString siliconplayer_engine_get_track_title(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getTitle();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_artist(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getArtist();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_composer(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getComposer();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_genre(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getGenre();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_album(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getAlbum();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_year(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getYear();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_date(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getDate();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_copyright(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getCopyright();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_comment(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getComment();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_track_sample_rate(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getSampleRate());
} SP_API_CATCH({})

uint8_t siliconplayer_engine_has_native_sample_rate(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->hasNativeSampleRate() ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_track_channel_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getDisplayChannelCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_track_bit_depth(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getBitDepth());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_track_bit_depth_label(void) try {
    if (currentEngine() == nullptr) {
        return copyString("Unknown");
    }
    std::string value = currentEngine()->getBitDepthLabel();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_repeat_mode_capabilities(void) try {
    if (currentEngine() == nullptr) {
        return 1; // Track repeat support by default.
    }
    return static_cast<int32_t>(currentEngine()->getRepeatModeCapabilities());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_playback_capabilities(void) try {
    if (currentEngine() == nullptr) {
        return static_cast<int32_t>(
                AudioDecoder::PLAYBACK_CAP_SEEK |
                AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE
        );
    }
    return static_cast<int32_t>(currentEngine()->getPlaybackCapabilities());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_timeline_mode(void) try {
    if (currentEngine() == nullptr) {
        return static_cast<int32_t>(AudioDecoder::TimelineMode::Unknown);
    }
    return static_cast<int32_t>(currentEngine()->getTimelineMode());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_current_decoder_name(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getCurrentDecoderName();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_decoder_render_sample_rate_hz(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getDecoderRenderSampleRateHz());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_output_stream_sample_rate_hz(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getOutputStreamSampleRateHz());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_current_format_label(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getCurrentFormatLabel());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_open_mpt_module_type_long(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getOpenMptModuleTypeLong();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_open_mpt_tracker(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getOpenMptTracker();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_open_mpt_song_message(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getOpenMptSongMessage();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_open_mpt_order_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getOpenMptOrderCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_open_mpt_pattern_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getOpenMptPatternCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_open_mpt_instrument_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getOpenMptInstrumentCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_open_mpt_sample_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getOpenMptSampleCount());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_open_mpt_instrument_names(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getOpenMptInstrumentNames();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_open_mpt_sample_names(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    std::string value = currentEngine()->getOpenMptSampleNames();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_xmp_instrument_names(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getXmpInstrumentNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_xmp_sample_names(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getXmpSampleNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_xmp_format_name(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getXmpFormatName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_xmp_song_message(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getXmpSongMessage());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_xmp_module_md5(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getXmpModuleMd5());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_xmp_mixer_name(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getXmpMixerName());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_ufmod_info(const char* name) try {
    if (currentEngine() == nullptr || name == nullptr) return 0;
    const int value = currentEngine()->getUfmodInfo(name);

    return value;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_channel_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpChannelCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_order_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpOrderCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_pattern_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpPatternCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_track_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpTrackCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_instrument_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpInstrumentCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_sample_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpSampleCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_initial_speed(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpInitialSpeed());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_initial_bpm(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpInitialBpm());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_restart_position(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpRestartPosition());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_current_order(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpCurrentOrder());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_current_pattern(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpCurrentPattern());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_current_row(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpCurrentRow());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_current_tick(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpCurrentTick());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_current_speed(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpCurrentSpeed());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_current_bpm(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpCurrentBpm());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_xmp_loop_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getXmpLoopCount());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ayfly_format_name(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getAyflyFormatName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ayfly_chip_name(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getAyflyChipName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ayfly_player_name(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getAyflyPlayerName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ayfly_mixer_name(void) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    return copyString(currentEngine()->getAyflyMixerName());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_ayfly_channel_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getAyflyChannelCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_ayfly_loop_point_ms(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getAyflyLoopPointMs());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_ayfly_subsong_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getAyflySubsongCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_ayfly_current_subsong(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getAyflyCurrentSubsong());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_ayfly_interrupt_hz(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getAyflyInterruptHz());
} SP_API_CATCH({})

SpFloatArray siliconplayer_engine_get_open_mpt_channel_vu_levels(void) try {
    if (currentEngine() == nullptr) {
        return copyFloats({});
    }
    return copyFloats(currentEngine()->getOpenMptChannelVuLevels());
} SP_API_CATCH({})

SpFloatArray siliconplayer_engine_get_channel_scope_samples(int32_t samplesPerChannel) try {
    if (currentEngine() == nullptr) {
        return copyFloats({});
    }
    return copyFloats(currentEngine()->getChannelScopeSamples(static_cast<int>(samplesPerChannel)));
} SP_API_CATCH({})

SpIntArray siliconplayer_engine_get_channel_scope_cadence(void) try {
    std::vector<int32_t> rates = {0, 0, 0, 0, 0};
    if (currentEngine() != nullptr) {
        int nativeRates[6] = {0, 0, 0, 0, 0, 0};
        currentEngine()->getChannelScopeCadence(nativeRates);
        for (int i = 0; i < 5; ++i) rates[i] = nativeRates[i];
    }
    return copyInts(rates);
} SP_API_CATCH({})

void siliconplayer_engine_set_output_shadow_muted(uint8_t muted) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setOutputShadowMuted(muted != 0);
} SP_API_CATCH()

void siliconplayer_engine_push_external_visualization_samples(const float* samples, size_t sampleCount, int32_t count, float vuLevel) try {
    if (!currentEngine() || !samples || count <= 0 || static_cast<size_t>(count) > sampleCount) return;
    currentEngine()->pushExternalVisualizationSamples(samples, count, -1.0f);
} SP_API_CATCH()

SpIntArray siliconplayer_engine_get_channel_scope_text_state(int32_t maxChannels) try {
    if (currentEngine() == nullptr) {
        return copyInts({});
    }
    return copyInts(currentEngine()->getChannelScopeTextState(static_cast<int>(maxChannels)));
} SP_API_CATCH({})

int64_t siliconplayer_engine_get_channel_scope_data_serial(void) try {
    return currentEngine() == nullptr ? 0L : static_cast<int64_t>(currentEngine()->getDecoderSerial());
} SP_API_CATCH({})

SpIntArray siliconplayer_engine_compute_channel_scope_triggers(const float* flatScopeData, size_t dataLen, int32_t samplesPerChannel, int32_t numChannels, int32_t triggerModeNative, int32_t algorithmMode, int32_t triggerWidthSamples, int32_t sampleRateHz) try {
    if (!flatScopeData || samplesPerChannel < 8 || numChannels <= 0 ||
        static_cast<size_t>(numChannels) > dataLen / static_cast<size_t>(samplesPerChannel)) return copyInts({});
    return copyInts(channelScopeTrigger.computeTriggerIndices(
        flatScopeData, samplesPerChannel, numChannels, triggerModeNative,
        algorithmMode, triggerWidthSamples, sampleRateHz));
} SP_API_CATCH({})

void siliconplayer_engine_reset_channel_scope_triggers(void) try {
    channelScopeTrigger.reset();
} SP_API_CATCH()

SpString siliconplayer_engine_get_vgm_game_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVgmGameName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vgm_system_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVgmSystemName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vgm_release_date(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVgmReleaseDate();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vgm_encoded_by(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVgmEncodedBy();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vgm_notes(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVgmNotes();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vgm_file_version(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVgmFileVersion();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_vgm_device_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getVgmDeviceCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_audio_session_id(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getAudioSessionId());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vgm_used_chip_list(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVgmUsedChipList();
    return copyString(value);
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_vgm_has_loop_point(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getVgmHasLoopPoint() ? 1 : 0;
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ffmpeg_codec_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFfmpegCodecName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ffmpeg_container_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFfmpegContainerName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ffmpeg_sample_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFfmpegSampleFormatName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ffmpeg_channel_layout_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFfmpegChannelLayoutName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_ffmpeg_encoder_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFfmpegEncoderName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_gme_system_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getGmeSystemName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_gme_game_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getGmeGameName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_gme_copyright(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getGmeCopyright();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_gme_comment(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getGmeComment();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_gme_dumper(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getGmeDumper();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_gme_track_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getGmeTrackCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_gme_voice_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getGmeVoiceCount());
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_gme_has_loop_point(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getGmeHasLoopPoint() ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_gme_loop_start_ms(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getGmeLoopStartMs());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_gme_loop_length_ms(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getGmeLoopLengthMs());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_lazy_usf2_game_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLazyUsf2GameName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_lazy_usf2_copyright(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLazyUsf2Copyright();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_lazy_usf2_year(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLazyUsf2Year();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_lazy_usf2_usf_by(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLazyUsf2UsfBy();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_lazy_usf2_length_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLazyUsf2LengthTag();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_lazy_usf2_fade_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLazyUsf2FadeTag();
    return copyString(value);
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_lazy_usf2_enable_compare(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getLazyUsf2EnableCompare() ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_lazy_usf2_enable_fifo_full(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getLazyUsf2EnableFifoFull() ? 1 : 0;
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vio2sf_game_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVio2sfGameName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vio2sf_copyright(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVio2sfCopyright();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vio2sf_year(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVio2sfYear();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vio2sf_comment(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVio2sfComment();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vio2sf_length_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVio2sfLengthTag();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_vio2sf_fade_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getVio2sfFadeTag();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_libupse_game_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLibupseGameName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_libupse_copyright(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLibupseCopyright();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_libupse_year(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLibupseYear();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_libupse_comment(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLibupseComment();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_libupse_length_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLibupseLengthTag();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_libupse_fade_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getLibupseFadeTag();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_viogsf_game_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getViogsfGameName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_viogsf_copyright(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getViogsfCopyright();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_viogsf_year(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getViogsfYear();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_viogsf_comment(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getViogsfComment();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_viogsf_length_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getViogsfLengthTag();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_viogsf_fade_tag(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getViogsfFadeTag();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_nezplugpp_copyright(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getNezplugppCopyright();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_nezplugpp_detail(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getNezplugppDetail();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_nezplugpp_format(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getNezplugppFormat();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_nezplugpp_song_voices(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getNezplugppSongVoices();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_nezplugpp_subtune_info(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getNezplugppSubtuneInfo();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_fluidsynth_format(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFluidsynthFormat();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_fluidsynth_soundfont(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFluidsynthSoundfont();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_fluidsynth_division(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFluidsynthDivision();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_fluidsynth_channels_used(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFluidsynthChannelsUsed();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_fluidsynth_loop_info(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getFluidsynthLoopInfo();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_fluidsynth_tracks(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getFluidsynthTracks();
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidFormatName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_clock_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidClockName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_speed_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidSpeedName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_compatibility_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidCompatibilityName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_backend_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidBackendName();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_sid_chip_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getSidChipCount());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_model_summary(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidModelSummary();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_current_model_summary(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidCurrentModelSummary();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_base_address_summary(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidBaseAddressSummary();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sid_comment_summary(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSidCommentSummary();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68FormatName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_hardware_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68HardwareName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_platform_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68PlatformName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_replay_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68ReplayName();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_sc68_replay_rate_hz(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getSc68ReplayRateHz());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_sc68_track_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getSc68TrackCount());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_album_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68AlbumName();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_year(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68Year();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_ripper(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68Ripper();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_converter(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68Converter();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_sc68_timer(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getSc68Timer();
    return copyString(value);
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_sc68_can_asid(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getSc68CanAsid() ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_sc68_uses_ym(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getSc68UsesYm() ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_sc68_uses_ste(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getSc68UsesSte() ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_sc68_uses_amiga(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getSc68UsesAmiga() ? 1 : 0;
} SP_API_CATCH({})

SpString siliconplayer_engine_get_adplug_description(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getAdplugDescription();
    return copyString(value);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_adplug_pattern_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getAdplugPatternCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_adplug_current_pattern(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getAdplugCurrentPattern());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_adplug_order_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getAdplugOrderCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_adplug_current_order(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getAdplugCurrentOrder());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_adplug_current_row(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getAdplugCurrentRow());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_adplug_current_speed(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getAdplugCurrentSpeed());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_adplug_instrument_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getAdplugInstrumentCount());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_adplug_instrument_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    std::string value = currentEngine()->getAdplugInstrumentNames();
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_hively_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getHivelyFormatName());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_format_version(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelyFormatVersion());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_position_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelyPositionCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_restart_position(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getHivelyRestartPosition());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_track_length_rows(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelyTrackLengthRows());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_track_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelyTrackCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_instrument_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelyInstrumentCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_speed_multiplier(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelySpeedMultiplier());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_current_position(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getHivelyCurrentPosition());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_current_row(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getHivelyCurrentRow());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_current_tempo(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelyCurrentTempo());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_hively_mix_gain_percent(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getHivelyMixGainPercent());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_hively_instrument_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getHivelyInstrumentNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_klystrack_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getKlystrackFormatName());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_klystrack_track_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getKlystrackTrackCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_klystrack_instrument_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getKlystrackInstrumentCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_klystrack_song_length_rows(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getKlystrackSongLengthRows());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_klystrack_current_row(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getKlystrackCurrentRow());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_klystrack_instrument_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getKlystrackInstrumentNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_dnfamitracker_instrument_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getDnfamitrackerInstrumentNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_dnfamitracker_sample_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getDnfamitrackerSampleNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_dnfamitracker_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getDnfamitrackerFormatName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_dnfamitracker_system_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getDnfamitrackerSystemName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_dnfamitracker_expansion_chips(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getDnfamitrackerExpansionChips());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_dnfamitracker_current_song_title(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getDnfamitrackerCurrentSongTitle());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_song_channel_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerSongChannelCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_song_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerSongCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_frame_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerFrameCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_rows_per_pattern(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerRowsPerPattern());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_song_speed(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerSongSpeed());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_song_tempo(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerSongTempo());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_current_frame(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerCurrentFrame());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dnfamitracker_current_row(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getDnfamitrackerCurrentRow());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_furnace_instrument_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getFurnaceInstrumentNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_furnace_sample_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getFurnaceSampleNames());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_furnace_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getFurnaceFormatName());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_song_version(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceSongVersion());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_furnace_system_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getFurnaceSystemName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_furnace_system_names(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getFurnaceSystemNames());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_system_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceSystemCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_song_channel_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceSongChannelCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_instrument_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceInstrumentCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_wavetable_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceWavetableCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_sample_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceSampleCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_order_count(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceOrderCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_rows_per_pattern(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceRowsPerPattern());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_current_order(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getFurnaceCurrentOrder());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_current_row(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getFurnaceCurrentRow());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_current_tick(void) try {
    if (currentEngine() == nullptr) return -1;
    return static_cast<int32_t>(currentEngine()->getFurnaceCurrentTick());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_current_speed(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceCurrentSpeed());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_furnace_groove_length(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getFurnaceGrooveLength());
} SP_API_CATCH({})

float siliconplayer_engine_get_furnace_current_hz(void) try {
    if (currentEngine() == nullptr) return 0.0f;
    return static_cast<float>(currentEngine()->getFurnaceCurrentHz());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadeFormatName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_module_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadeModuleName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_player_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadePlayerName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_module_file_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadeModuleFileName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_player_file_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadePlayerFileName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_module_md5(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadeModuleMd5());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_detection_extension(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadeDetectionExtension());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_detected_format_name(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadeDetectedFormatName());
} SP_API_CATCH({})

SpString siliconplayer_engine_get_uade_detected_format_version(void) try {
    if (currentEngine() == nullptr) return copyString("");
    return copyString(currentEngine()->getUadeDetectedFormatVersion());
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_uade_detection_by_content(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getUadeDetectionByContent() ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_uade_detection_is_custom(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->getUadeDetectionIsCustom() ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_uade_subsong_min(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getUadeSubsongMin());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_uade_subsong_max(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getUadeSubsongMax());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_uade_subsong_default(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getUadeSubsongDefault());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_uade_current_subsong(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int32_t>(currentEngine()->getUadeCurrentSubsong());
} SP_API_CATCH({})

int64_t siliconplayer_engine_get_uade_module_bytes(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int64_t>(currentEngine()->getUadeModuleBytes());
} SP_API_CATCH({})

int64_t siliconplayer_engine_get_uade_song_bytes(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int64_t>(currentEngine()->getUadeSongBytes());
} SP_API_CATCH({})

int64_t siliconplayer_engine_get_uade_subsong_bytes(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int64_t>(currentEngine()->getUadeSubsongBytes());
} SP_API_CATCH({})

void siliconplayer_engine_teardown_output_stream(void) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->teardownOutputStreamForSwitch();
} SP_API_CATCH()

void siliconplayer_engine_start_with_pause_resume_fade(void) try {
    sp_engine_ensure();
    currentEngine()->startWithPauseResumeFade(100, 16.0f);
} SP_API_CATCH()

void siliconplayer_engine_stop_with_pause_resume_fade(void) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->stopWithPauseResumeFade(100, 16.0f);
} SP_API_CATCH()

void siliconplayer_engine_reconfigure_stream(uint8_t resumePlayback) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->reconfigureStream(resumePlayback);
} SP_API_CATCH()

void siliconplayer_engine_release_current_decoder(void) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->releaseCurrentDecoder();
    silicon_vis_projectm_clear_last_preset();
} SP_API_CATCH()

void siliconplayer_engine_load_audio_with_decoder(const char* path, const char* decoderName) try {
    if (path == nullptr || decoderName == nullptr) return;
    sp_engine_ensure();


    try {
        currentEngine()->setUrl(path, decoderName);
    } catch (const std::exception& e) {
        LOGE("loadAudioWithDecoder: decoder threw: %s", e.what());
    } catch (...) {
        LOGE("loadAudioWithDecoder: decoder threw unknown exception");
    }
} SP_API_CATCH()

SpStringArray siliconplayer_engine_get_decoder_claimants_for_file(const char* pathStr) try {
    if (pathStr == nullptr) return {};
    return copyStrings(DecoderRegistry::getInstance().getDecoderClaimants(pathStr));
} SP_API_CATCH({})

SpStringArray siliconplayer_engine_get_decoder_extension_supporters_for_file(const char* pathStr) try {
    if (pathStr == nullptr) return {};
    return copyStrings(DecoderRegistry::getInstance().getDecoderExtensionSupporters(pathStr));
} SP_API_CATCH({})

void siliconplayer_engine_set_fast_track_switch_startup_hint(uint8_t enabled) try {
    sp_engine_ensure();
    currentEngine()->setFastTrackSwitchStartupHint(enabled != 0);
} SP_API_CATCH()

int32_t siliconplayer_engine_get_subtune_count(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getSubtuneCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_current_subtune_index(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return static_cast<int32_t>(currentEngine()->getCurrentSubtuneIndex());
} SP_API_CATCH({})

uint8_t siliconplayer_engine_select_subtune(int32_t index) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->selectSubtune(static_cast<int>(index)) ? 1 : 0;
} SP_API_CATCH({})

SpString siliconplayer_engine_get_subtune_title(int32_t index) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    const std::string value = currentEngine()->getSubtuneTitle(static_cast<int>(index));
    return copyString(value);
} SP_API_CATCH({})

SpString siliconplayer_engine_get_subtune_artist(int32_t index) try {
    if (currentEngine() == nullptr) {
        return copyString("");
    }
    const std::string value = currentEngine()->getSubtuneArtist(static_cast<int>(index));
    return copyString(value);
} SP_API_CATCH({})

double siliconplayer_engine_get_subtune_duration_seconds(int32_t index) try {
    if (currentEngine() == nullptr) {
        return 0.0;
    }
    return static_cast<double>(currentEngine()->getSubtuneDurationSeconds(static_cast<int>(index)));
} SP_API_CATCH({})

int64_t siliconplayer_engine_get_track_bitrate(void) try {
    if (currentEngine() == nullptr) return 0;
    return static_cast<int64_t>(currentEngine()->getTrackBitrate());
} SP_API_CATCH({})

uint8_t siliconplayer_engine_is_track_vbr(void) try {
    if (currentEngine() == nullptr) return 0;
    return currentEngine()->isTrackVBR() ? 1 : 0;
} SP_API_CATCH({})

SpString siliconplayer_engine_get_audio_backend_label(void) try {
    if (currentEngine() == nullptr) {
        return copyString("(inactive)");
    }
    return copyString(currentEngine()->getAudioBackendLabel());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_stream_burst_frames(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->getStreamBurstFrames();
} SP_API_CATCH({})

void siliconplayer_engine_set_bit_perfect_mode(uint8_t enabled) try {
    if (currentEngine() != nullptr) {
        currentEngine()->setBitPerfectMode(enabled != 0);
    }
} SP_API_CATCH()

void siliconplayer_engine_set_uac_settle_pilot_tone(uint8_t enabled) try {
    if (currentEngine() != nullptr) {
        currentEngine()->setUacSettlePilotTone(enabled != 0);
    }
} SP_API_CATCH()

uint8_t siliconplayer_engine_is_bit_perfect_active(void) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->isBitPerfectModeEnabled() ? 1 : 0;
} SP_API_CATCH({})

SpFloatArray siliconplayer_engine_get_visualization_waveform_scope(int32_t channelIndex, int32_t windowMs, int32_t triggerMode) try {
    if (currentEngine() == nullptr) {
        return copyFloats({});
    }
    return copyFloats(currentEngine()->getVisualizationWaveformScope(
                    static_cast<int>(channelIndex),
                    static_cast<int>(windowMs),
                    static_cast<int>(triggerMode)
            )
    );
} SP_API_CATCH({})

SpFloatArray siliconplayer_engine_get_visualization_bars(void) try {
    if (currentEngine() == nullptr) {
        return copyFloats({});
    }
    return copyFloats(currentEngine()->getVisualizationBars());
} SP_API_CATCH({})

SpFloatArray siliconplayer_engine_get_visualization_vu_levels(void) try {
    if (currentEngine() == nullptr) {
        return copyFloats({});
    }
    return copyFloats(currentEngine()->getVisualizationVuLevels());
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_visualization_channel_count(void) try {
    if (currentEngine() == nullptr) {
        return 2;
    }
    return static_cast<int32_t>(currentEngine()->getVisualizationChannelCount());
} SP_API_CATCH({})

int32_t siliconplayer_engine_render_offline_audio_frames(float* output, size_t outputSamples, int32_t numFrames, int32_t sampleRateHz) try {
    if (!currentEngine() || !output || numFrames <= 0 ||
        static_cast<size_t>(numFrames) > outputSamples / 2) return -1;
    return currentEngine()->renderOfflineAudioFrames(output, numFrames, sampleRateHz);
} SP_API_CATCH(-1)

void siliconplayer_engine_set_offline_loop_point_repeat_passes(int32_t passes) try {
    if (currentEngine()) currentEngine()->setOfflineLoopPointRepeatPasses(passes);
} SP_API_CATCH()

int32_t siliconplayer_engine_get_offline_loop_point_wrap_count(void) try {
    return currentEngine() ? currentEngine()->getOfflineLoopPointWrapCount() : 0;
} SP_API_CATCH({})

void siliconplayer_engine_set_offline_render_mode(uint8_t enabled) try {
    sp_engine_set_offline_render_mode(enabled != 0);
} SP_API_CATCH()

void siliconplayer_engine_attach_audio_engine_to_visualizer(void* visHandle) try {
    if (!visHandle) return;
    AudioEngine* engine = currentEngine();
    if (!engine) return;
    silicon_vis_set_audio_provider(reinterpret_cast<SiliconVisHandle>(visHandle), engine);
} SP_API_CATCH()

void siliconplayer_engine_set_channel_scope_visualizer_active(uint8_t active) try {
    AudioEngine* engine = currentEngine();
    if (!engine) return;
    engine->setChannelScopeVisualizerActive(active != 0);
} SP_API_CATCH()

void siliconplayer_engine_set_background_playback_mode(uint8_t enabled) try {
    sp_engine_ensure();
    currentEngine()->setBackgroundPlaybackMode(enabled != 0);
} SP_API_CATCH()

void siliconplayer_engine_set_master_gain(float gainDb) try {
    sp_engine_ensure();
    currentEngine()->setMasterGain(static_cast<float>(gainDb));
} SP_API_CATCH()

void siliconplayer_engine_set_plugin_gain(float gainDb) try {
    sp_engine_ensure();
    currentEngine()->setPluginGain(static_cast<float>(gainDb));
} SP_API_CATCH()

void siliconplayer_engine_set_song_gain(float gainDb) try {
    sp_engine_ensure();
    currentEngine()->setSongGain(static_cast<float>(gainDb));
} SP_API_CATCH()

void siliconplayer_engine_set_effect_chain(const char* chainJson) try {
    sp_engine_ensure();
    const auto spec = siliconplayer::effects::parseEffectChainJson(chainJson ? chainJson : "");
    {
        std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
        syncShimDefaultsFromSpecLocked(spec);
    }
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

SpString siliconplayer_engine_get_effect_chain(void) try {
    if (currentEngine() == nullptr) {
        return copyString(siliconplayer::effects::serializeEffectChainJson({}));
    }
    return copyString(currentEngine()->getEffectChainJson());
} SP_API_CATCH({})

void siliconplayer_engine_set_spatializer_config(const char* configJson) try {
    sp_engine_ensure();
    currentEngine()->setSpatializerConfig(siliconplayer::spatial::parseSpatializerConfigJson(configJson ? configJson : ""));
} SP_API_CATCH()

SpString siliconplayer_engine_get_spatializer_config(void) try {
    if (currentEngine() == nullptr) {
        return copyString(siliconplayer::spatial::serializeSpatializerConfigJson({}));
    }
    return copyString(siliconplayer::spatial::serializeSpatializerConfigJson(currentEngine()->getSpatializerConfig())
    );
} SP_API_CATCH({})

SpString siliconplayer_engine_get_effect_descriptors_json(void) try {
    return copyString(siliconplayer::effects::EffectRegistry::getInstance().getEffectDescriptorsJson());
} SP_API_CATCH({})

void siliconplayer_engine_set_force_mono(uint8_t enabled) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.forceMono = (enabled != 0);
    auto spec = currentEngine()->getEffectChainSpec();
    spec.masterOptions.mono = gLegacyDspShim.forceMono;
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_output_limiter_enabled(uint8_t enabled) try {
    sp_engine_ensure();
    currentEngine()->setOutputLimiterEnabled(enabled != 0);
} SP_API_CATCH()

void siliconplayer_engine_set_lookahead_clipper_mode(int32_t mode) try {
    sp_engine_ensure();
    currentEngine()->setLookaheadClipperMode(static_cast<int>(mode));
} SP_API_CATCH()

void siliconplayer_engine_set_multi_channel_output_mode(int32_t mode) try {
    sp_engine_ensure();
    currentEngine()->setMultiChannelOutputMode(static_cast<int>(mode));
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_bass_enabled(uint8_t enabled) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.bass",
            enabled != 0,
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_bass_depth(int32_t depth) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bassDepth = std::clamp(static_cast<int>(depth), 0, 4);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bass",
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_bass_range(int32_t range) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bassRange = std::clamp(static_cast<int>(range), 0, 4);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bass",
            { static_cast<float>(gLegacyDspShim.bassDepth), static_cast<float>(gLegacyDspShim.bassRange) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_surround_enabled(uint8_t enabled) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.surround",
            enabled != 0,
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_surround_depth(int32_t depth) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.surroundDepth = std::clamp(static_cast<int>(depth), 1, 16);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.surround",
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_surround_delay_ms(int32_t delayMs) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    const int clamped = std::clamp(static_cast<int>(delayMs), 5, 45);
    gLegacyDspShim.surroundDelayMs = 5 + (((clamped - 5) + 2) / 5) * 5;
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.surround",
            { static_cast<float>(gLegacyDspShim.surroundDepth), static_cast<float>(gLegacyDspShim.surroundDelayMs) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_reverb_enabled(uint8_t enabled) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.reverb",
            enabled != 0,
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_reverb_depth(int32_t depth) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.reverbDepth = std::clamp(static_cast<int>(depth), 1, 16);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.reverb",
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_reverb_preset(int32_t preset) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.reverbPreset = std::clamp(static_cast<int>(preset), 0, 28);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.reverb",
            { static_cast<float>(gLegacyDspShim.reverbDepth), static_cast<float>(gLegacyDspShim.reverbPreset) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_bit_crush_enabled(uint8_t enabled) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    auto spec = currentEngine()->getEffectChainSpec();
    upsertOrRemoveLegacyNodeLocked(
            spec,
            "openmpt.bitcrush",
            enabled != 0,
            { static_cast<float>(gLegacyDspShim.bitCrushBits) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

void siliconplayer_engine_set_dsp_bit_crush_bits(int32_t bits) try {
    sp_engine_ensure();
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    gLegacyDspShim.bitCrushBits = std::clamp(static_cast<int>(bits), 1, 24);
    auto spec = currentEngine()->getEffectChainSpec();
    updateLegacyNodeParamsIfPresentLocked(
            spec,
            "openmpt.bitcrush",
            { static_cast<float>(gLegacyDspShim.bitCrushBits) });
    currentEngine()->setEffectChainSpec(spec);
} SP_API_CATCH()

float siliconplayer_engine_get_master_gain(void) try {
    if (currentEngine() == nullptr) {
        return 0.0f;
    }
    return static_cast<float>(currentEngine()->getMasterGain());
} SP_API_CATCH({})

float siliconplayer_engine_get_plugin_gain(void) try {
    if (currentEngine() == nullptr) {
        return 0.0f;
    }
    return static_cast<float>(currentEngine()->getPluginGain());
} SP_API_CATCH({})

float siliconplayer_engine_get_song_gain(void) try {
    if (currentEngine() == nullptr) {
        return 0.0f;
    }
    return static_cast<float>(currentEngine()->getSongGain());
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_force_mono(void) try {
    if (currentEngine() == nullptr) {
        std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
        return gLegacyDspShim.forceMono ? 1 : 0;
    }
    return currentEngine()->getEffectChainSpec().masterOptions.mono ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_dsp_bass_enabled(void) try {
    if (currentEngine() == nullptr) return 0;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.bass") != nullptr ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dsp_bass_depth(void) try {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bass"); node && node->params.size() >= 1) {
            return static_cast<int32_t>(std::lrint(node->params[0]));
        }
    }
    return static_cast<int32_t>(gLegacyDspShim.bassDepth);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dsp_bass_range(void) try {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bass"); node && node->params.size() >= 2) {
            return static_cast<int32_t>(std::lrint(node->params[1]));
        }
    }
    return static_cast<int32_t>(gLegacyDspShim.bassRange);
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_dsp_surround_enabled(void) try {
    if (currentEngine() == nullptr) return 0;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.surround") != nullptr ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dsp_surround_depth(void) try {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.surround"); node && node->params.size() >= 1) {
            return static_cast<int32_t>(std::lrint(node->params[0]));
        }
    }
    return static_cast<int32_t>(gLegacyDspShim.surroundDepth);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dsp_surround_delay_ms(void) try {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.surround"); node && node->params.size() >= 2) {
            return static_cast<int32_t>(std::lrint(node->params[1]));
        }
    }
    return static_cast<int32_t>(gLegacyDspShim.surroundDelayMs);
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_dsp_reverb_enabled(void) try {
    if (currentEngine() == nullptr) return 0;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.reverb") != nullptr ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dsp_reverb_depth(void) try {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.reverb"); node && node->params.size() >= 1) {
            return static_cast<int32_t>(std::lrint(node->params[0]));
        }
    }
    return static_cast<int32_t>(gLegacyDspShim.reverbDepth);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dsp_reverb_preset(void) try {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.reverb"); node && node->params.size() >= 2) {
            return static_cast<int32_t>(std::lrint(node->params[1]));
        }
    }
    return static_cast<int32_t>(gLegacyDspShim.reverbPreset);
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_dsp_bit_crush_enabled(void) try {
    if (currentEngine() == nullptr) return 0;
    const auto spec = currentEngine()->getEffectChainSpec();
    return findActiveNode(spec, "openmpt.bitcrush") != nullptr ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_dsp_bit_crush_bits(void) try {
    std::lock_guard<std::mutex> lock(gLegacyDspShimMutex);
    if (currentEngine() != nullptr) {
        const auto spec = currentEngine()->getEffectChainSpec();
        if (const auto* node = findActiveNode(spec, "openmpt.bitcrush"); node && !node->params.empty()) {
            return static_cast<int32_t>(std::lrint(node->params[0]));
        }
    }
    return static_cast<int32_t>(gLegacyDspShim.bitCrushBits);
} SP_API_CATCH({})

void siliconplayer_engine_set_master_channel_mute(int32_t channelIndex, uint8_t enabled) try {
    sp_engine_ensure();
    currentEngine()->setMasterChannelMute(static_cast<int>(channelIndex), enabled != 0);
} SP_API_CATCH()

void siliconplayer_engine_set_master_channel_solo(int32_t channelIndex, uint8_t enabled) try {
    sp_engine_ensure();
    currentEngine()->setMasterChannelSolo(static_cast<int>(channelIndex), enabled != 0);
} SP_API_CATCH()

uint8_t siliconplayer_engine_get_master_channel_mute(int32_t channelIndex) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->getMasterChannelMute(static_cast<int>(channelIndex)) ? 1 : 0;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_get_master_channel_solo(int32_t channelIndex) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->getMasterChannelSolo(static_cast<int>(channelIndex)) ? 1 : 0;
} SP_API_CATCH({})

SpStringArray siliconplayer_engine_get_decoder_toggle_channel_names(void) try {
    if (currentEngine() == nullptr) {
        return copyStrings({});
    }
    return copyStrings(currentEngine()->getDecoderToggleChannelNames());
} SP_API_CATCH({})

SpByteArray siliconplayer_engine_get_decoder_toggle_channel_availability(void) try {
    if (currentEngine() == nullptr) {
        return copyBytes({});
    }
    return copyBytes(currentEngine()->getDecoderToggleChannelAvailability());
} SP_API_CATCH({})

void siliconplayer_engine_set_decoder_toggle_channel_muted(int32_t channelIndex, uint8_t enabled) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->setDecoderToggleChannelMuted(static_cast<int>(channelIndex), enabled != 0);
} SP_API_CATCH()

uint8_t siliconplayer_engine_get_decoder_toggle_channel_muted(int32_t channelIndex) try {
    if (currentEngine() == nullptr) {
        return 0;
    }
    return currentEngine()->getDecoderToggleChannelMuted(static_cast<int>(channelIndex))
           ? 1
           : 0;
} SP_API_CATCH({})

void siliconplayer_engine_clear_decoder_toggle_channel_mutes(void) try {
    if (currentEngine() == nullptr) {
        return;
    }
    currentEngine()->clearDecoderToggleChannelMutes();
} SP_API_CATCH()

SpStringArray siliconplayer_engine_get_registered_decoder_names(void) try {
    return copyStrings(DecoderRegistry::getInstance().getRegisteredDecoderNames());
} SP_API_CATCH({})

void siliconplayer_engine_set_decoder_enabled(const char* decoderName, uint8_t enabled) try {
    if (decoderName == nullptr) return;
    DecoderRegistry::getInstance().setDecoderEnabled(decoderName, enabled != 0);
} SP_API_CATCH()

uint8_t siliconplayer_engine_is_decoder_enabled(const char* decoderName) try {
    if (decoderName == nullptr) return 0;
    bool enabled = DecoderRegistry::getInstance().isDecoderEnabled(decoderName);

    return enabled ? 1 : 0;
} SP_API_CATCH({})

void siliconplayer_engine_set_decoder_priority(const char* decoderName, int32_t priority) try {
    if (decoderName == nullptr) return;
    DecoderRegistry::getInstance().setDecoderPriority(decoderName, static_cast<int>(priority));
} SP_API_CATCH()

int32_t siliconplayer_engine_get_decoder_priority(const char* decoderName) try {
    if (decoderName == nullptr) return 0;
    int priority = DecoderRegistry::getInstance().getDecoderPriority(decoderName);

    return static_cast<int32_t>(priority);
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_decoder_default_priority(const char* decoderName) try {
    if (decoderName == nullptr) return 0;
    int priority = DecoderRegistry::getInstance().getDecoderDefaultPriority(decoderName);

    return static_cast<int32_t>(priority);
} SP_API_CATCH({})

SpStringArray siliconplayer_engine_get_decoder_supported_extensions(const char* decoderName) try {
    if (decoderName == nullptr) return {};
    return copyStrings(DecoderRegistry::getInstance().getDecoderSupportedExtensions(decoderName));
} SP_API_CATCH({})

SpStringArray siliconplayer_engine_get_decoder_enabled_extensions(const char* decoderName) try {
    if (decoderName == nullptr) return {};
    return copyStrings(DecoderRegistry::getInstance().getDecoderEnabledExtensions(decoderName));
} SP_API_CATCH({})

void siliconplayer_engine_set_decoder_enabled_extensions(const char* decoderName, const char* const* extensions, size_t count) try {
    if (!decoderName || (count != 0 && !extensions)) return;
    std::vector<std::string> values;
    values.reserve(count);
    for (size_t i = 0; i < count; ++i) {
        if (!extensions[i]) return;
        values.emplace_back(extensions[i]);
    }
    DecoderRegistry::getInstance().setDecoderEnabledExtensions(decoderName, values);
} SP_API_CATCH()

uint8_t siliconplayer_engine_decoder_supports_feature(const char* decoderName, const char* feature) try {
    if (decoderName == nullptr) return 0;

    bool supported = DecoderRegistry::getInstance().supportsDecoderFeature(
            decoderName, feature ? feature : "");

    return supported ? 1 : 0;
} SP_API_CATCH({})

int32_t siliconplayer_engine_get_channel_scope_text_capabilities(const char* decoderName) try {
    if (decoderName == nullptr) return 0;
    int caps = DecoderRegistry::getInstance().getChannelScopeTextCapabilities(decoderName);
    if (caps != 0 && currentEngine()) {
        const int current = currentEngine()->getCurrentChannelScopeTextCapabilities(decoderName);
        if (current >= 0) caps &= current;
    }

    return caps;
} SP_API_CATCH({})

uint8_t siliconplayer_engine_has_decoder_extension_override(const char* decoderName) try {
    if (decoderName == nullptr) return 0;
    bool hasOverride = DecoderRegistry::getInstance().hasDecoderExtensionOverride(decoderName);

    return hasOverride ? 1 : 0;
} SP_API_CATCH({})

SpTrackMetadata siliconplayer_engine_probe_track_metadata(const char* pathStr, int32_t subtuneIndex) try {
    if (!pathStr) return {};
    SpProbeMetadata metadata;
    if (!sp_probe_track_metadata(pathStr, subtuneIndex, metadata)) return {};
    SpTrackMetadata result{};
    try {
        result.title = copyString(metadata.title);
        result.artist = copyString(metadata.artist);
        result.album = copyString(metadata.album);
        result.duration_seconds = metadata.durationSeconds;
        result.valid = 1;
        return result;
    } catch (...) {
        siliconplayer_engine_free_track_metadata(result);
        throw;
    }
} SP_API_CATCH({})

SpByteArray siliconplayer_engine_probe_track_artwork(const char* pathStr) try {
    if (!pathStr) return {};
    std::vector<uint8_t> artwork;
    if (!sp_probe_track_artwork(pathStr, artwork)) return {};
    return copyBytes(artwork);
} SP_API_CATCH({})

void siliconplayer_engine_set_uade_runtime_paths(const char* baseDir, const char* uadeCorePath) try {
    if (baseDir == nullptr) {
        sp_uade_clear_runtime_paths();
        return;
    }
    sp_uade_set_runtime_paths(baseDir, uadeCorePath ? uadeCorePath : "");
} SP_API_CATCH()
}
