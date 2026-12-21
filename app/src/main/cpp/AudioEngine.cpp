#include "AudioEngine.h"

#include "decoders/DecoderRegistry.h"
#include "decoders/DecoderPluginLoader.h"
#include "decoders/UadeExtensions.h"
#include "usb/UacDriver.h"

#include <cstring>
#include <utility>

namespace {
    const std::vector<std::string>& getStaticFfmpegExtensions() {
        static const std::vector<std::string> extensions = {
                "3g2", "3gp", "aa", "aac", "ac3", "aif", "aifc", "aiff", "alac",
                "amr", "ape", "asf", "au", "caf", "dts", "dsf", "eac3", "flac",
                "m4a", "m4b", "m4p", "m4r", "mka", "mkv", "mov", "mp2", "mp3",
                "mp4", "mpc", "oga", "ogg", "opus", "qcp", "ra", "tta", "voc",
                "w64", "wav", "weba", "webm", "wma", "wmv", "wv", "xwma"
        };
        return extensions;
    }

    const std::vector<std::string>& getStaticOpenMptExtensions() {
        static const std::vector<std::string> extensions = {
                "667", "669", "amf", "ams", "c67", "cba", "dbm", "digi", "dmf",
                "dsm", "dsym", "dtm", "etx", "far", "fc", "fc13", "fc14", "fmt",
                "fst", "ftm", "gdm", "gmc", "gt2", "gtk", "ice", "imf", "ims",
                "it", "j2b", "m15", "mdl", "med", "mmcmp", "mms", "mo3", "mod",
                "mptm", "mt2", "mtm", "mus", "nru", "nst", "okt", "oxm", "plm",
                "ppm", "psm", "pt36", "ptm", "puma", "rtm", "s3m", "sfx", "sfx2",
                "smod", "st26", "stk", "stm", "stp", "stx", "symmod", "tcb",
                "ult", "umx", "unic", "wow", "xm", "xmf", "xpk"
        };
        return extensions;
    }

    const std::vector<std::string>& getStaticXmpExtensions() {
        static const std::vector<std::string> extensions = {
                "669", "amf", "dbm", "digi", "dtm", "far", "fnk", "gdm",
                "ice", "imf", "it", "j2b", "liq", "m15", "mdl", "med",
                "mgt", "mod", "mptm", "mtm", "okt", "psm", "ptm", "rtm",
                "s3m", "sfx", "stim", "stm", "stx", "ult", "umx", "wow",
                "xm", "xmf"
        };
        return extensions;
    }

    const std::vector<std::string>& getStaticUfmodExtensions() {
        static const std::vector<std::string> extensions = {"xm"};
        return extensions;
    }

    const std::vector<std::string>& getStaticAyflyExtensions() {
        static const std::vector<std::string> extensions = {
                "asc", "ay", "psg", "psc", "pt1", "pt2", "pt3",
                "sqt", "stc", "stp", "vtx", "ym"
        };
        return extensions;
    }

    struct DecoderRegistration {
        DecoderRegistration() {
            DecoderStaticInfo ffmpegStaticInfo;
            ffmpegStaticInfo.hasPlaybackCapabilities = true;
            ffmpegStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_LIVE_SAMPLE_RATE_CHANGE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK |
                    AudioDecoder::PLAYBACK_CAP_ASYNC_DIRECT_SEEK;
            ffmpegStaticInfo.hasRepeatModeCapabilities = true;
            ffmpegStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            ffmpegStaticInfo.hasTimelineMode = true;
            ffmpegStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            ffmpegStaticInfo.hasFixedSampleRateHz = true;
            ffmpegStaticInfo.fixedSampleRateHz = 0;
            ffmpegStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("FFmpeg", getStaticFfmpegExtensions(), []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_ffmpeg_decoder.so");
            }, 0, std::move(ffmpegStaticInfo));

            DecoderStaticInfo openMptStaticInfo;
            openMptStaticInfo.hasPlaybackCapabilities = true;
            openMptStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_LIVE_SAMPLE_RATE_CHANGE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK;
            openMptStaticInfo.hasRepeatModeCapabilities = true;
            openMptStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            openMptStaticInfo.hasTimelineMode = true;
            openMptStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            openMptStaticInfo.hasFixedSampleRateHz = true;
            openMptStaticInfo.fixedSampleRateHz = 0;
            openMptStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("libopenmpt", getStaticOpenMptExtensions(), []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_openmpt_decoder.so");
            }, 10, std::move(openMptStaticInfo));

            DecoderStaticInfo xmpStaticInfo;
            xmpStaticInfo.hasPlaybackCapabilities = true;
            xmpStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK;
            xmpStaticInfo.hasRepeatModeCapabilities = true;
            xmpStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            xmpStaticInfo.hasTimelineMode = true;
            xmpStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            xmpStaticInfo.hasFixedSampleRateHz = true;
            xmpStaticInfo.fixedSampleRateHz = 0;
            xmpStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("libxmp", getStaticXmpExtensions(), []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_xmp_decoder.so");
            }, 11, std::move(xmpStaticInfo));

            DecoderStaticInfo ufmodStaticInfo;
            ufmodStaticInfo.hasPlaybackCapabilities = true;
            ufmodStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            ufmodStaticInfo.hasRepeatModeCapabilities = true;
            ufmodStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK | AudioDecoder::REPEAT_CAP_LOOP_POINT;
            ufmodStaticInfo.hasTimelineMode = true;
            ufmodStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            ufmodStaticInfo.hasFixedSampleRateHz = true;
            ufmodStaticInfo.fixedSampleRateHz = 0;
            ufmodStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
            };
            DecoderRegistry::getInstance().registerDecoder("uFMOD-C", getStaticUfmodExtensions(), []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_ufmod_decoder.so");
            }, 18, std::move(ufmodStaticInfo));

            DecoderStaticInfo ayflyStaticInfo;
            ayflyStaticInfo.hasPlaybackCapabilities = true;
            ayflyStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK;
            ayflyStaticInfo.hasRepeatModeCapabilities = true;
            ayflyStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            ayflyStaticInfo.hasTimelineMode = true;
            ayflyStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            ayflyStaticInfo.hasFixedSampleRateHz = true;
            ayflyStaticInfo.fixedSampleRateHz = 0;
            ayflyStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("ayfly", getStaticAyflyExtensions(), []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_ayfly_decoder.so");
            }, 5, std::move(ayflyStaticInfo));

            DecoderStaticInfo vgmStaticInfo;
            vgmStaticInfo.hasPlaybackCapabilities = true;
            vgmStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK;
            vgmStaticInfo.hasRepeatModeCapabilities = true;
            vgmStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            vgmStaticInfo.hasTimelineMode = true;
            vgmStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            vgmStaticInfo.hasFixedSampleRateHz = true;
            vgmStaticInfo.fixedSampleRateHz = 0;
            vgmStaticInfo.optionApplyPolicy = [](const char* name) {
                if (name == nullptr) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                const bool restart =
                        std::strcmp(name, "vgmplay.resample_mode") == 0 ||
                        std::strcmp(name, "vgmplay.chip_sample_mode") == 0 ||
                        std::strcmp(name, "vgmplay.chip_sample_rate_hz") == 0 ||
                        std::strncmp(name, "vgmplay.chip_core.", std::strlen("vgmplay.chip_core.")) == 0;
                return restart
                        ? AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART
                        : AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("VGMPlay", {"vgm", "vgz", "vgm.gz"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_vgm_decoder.so");
            }, 5, std::move(vgmStaticInfo));

            DecoderStaticInfo nezplugppStaticInfo;
            nezplugppStaticInfo.hasPlaybackCapabilities = true;
            nezplugppStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_FIXED_SAMPLE_RATE;
            nezplugppStaticInfo.hasRepeatModeCapabilities = true;
            nezplugppStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            nezplugppStaticInfo.hasTimelineMode = true;
            nezplugppStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            nezplugppStaticInfo.hasFixedSampleRateHz = true;
            nezplugppStaticInfo.fixedSampleRateHz = 44100;
            nezplugppStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("NEZplug++", {"kss", "nsf", "gbs", "hes", "sgc", "nsd", "ay"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_nezplugpp_decoder.so");
            }, 5, std::move(nezplugppStaticInfo), {"kss"});

            DecoderStaticInfo gmeStaticInfo;
            gmeStaticInfo.hasPlaybackCapabilities = true;
            gmeStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            gmeStaticInfo.hasRepeatModeCapabilities = true;
            gmeStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            gmeStaticInfo.hasTimelineMode = true;
            gmeStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            gmeStaticInfo.hasFixedSampleRateHz = true;
            gmeStaticInfo.fixedSampleRateHz = 0;
            gmeStaticInfo.optionApplyPolicy = [](const char* name) {
                if (name == nullptr) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                if (std::strcmp(name, "gme.spc_use_builtin_fade") == 0 ||
                    std::strcmp(name, "gme.spc_use_native_sample_rate") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("Game Music Emu", {
                    "ay", "gbs", "gym", "hes", "kss", "nsf", "nsfe", "sap", "spc", "vgm", "vgz"
            }, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_gme_decoder.so");
            }, 6, std::move(gmeStaticInfo));

            DecoderStaticInfo crsidStaticInfo;
            crsidStaticInfo.hasPlaybackCapabilities = true;
            crsidStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE;
            crsidStaticInfo.hasRepeatModeCapabilities = true;
            crsidStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            crsidStaticInfo.hasTimelineMode = true;
            crsidStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            crsidStaticInfo.hasFixedSampleRateHz = true;
            crsidStaticInfo.fixedSampleRateHz = 0;
            crsidStaticInfo.optionApplyPolicy = [](const char* name) {
                if (name == nullptr) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                if (std::strcmp(name, "crsid.clock_mode") == 0 ||
                    std::strcmp(name, "crsid.sid_model_mode") == 0 ||
                    std::strcmp(name, "crsid.quality_mode") == 0 ||
                    std::strcmp(name, "crsid.filter_6581_preset") == 0 ||
                    std::strcmp(name, "crsid.stereo") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("cRSID", {"sid", "psid", "rsid"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_crsid_decoder.so");
            }, 4, std::move(crsidStaticInfo));

            DecoderStaticInfo sidplayfpStaticInfo;
            sidplayfpStaticInfo.hasPlaybackCapabilities = true;
            sidplayfpStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            sidplayfpStaticInfo.hasRepeatModeCapabilities = true;
            sidplayfpStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            sidplayfpStaticInfo.hasTimelineMode = true;
            sidplayfpStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            sidplayfpStaticInfo.hasFixedSampleRateHz = true;
            sidplayfpStaticInfo.fixedSampleRateHz = 0;
            sidplayfpStaticInfo.optionApplyPolicy = [](const char* name) {
                if (name == nullptr) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                if (std::strcmp(name, "sidplayfp.backend") == 0 ||
                    std::strcmp(name, "sidplayfp.clock_mode") == 0 ||
                    std::strcmp(name, "sidplayfp.sid_model_mode") == 0 ||
                    std::strcmp(name, "sidplayfp.force_sid_model") == 0 ||
                    std::strcmp(name, "sidplayfp.sid_model") == 0 ||
                    std::strcmp(name, "sidplayfp.digiboost_8580") == 0 ||
                    std::strcmp(name, "sidplayfp.residfp_fast_sampling") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("libsidplayfp", {
                    "sid", "psid", "rsid", "mus", "str", "prg", "p00", "c64", "dat"
            }, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_libsidplayfp_decoder.so");
            }, 7, std::move(sidplayfpStaticInfo));

            DecoderStaticInfo lazyUsf2StaticInfo;
            lazyUsf2StaticInfo.hasPlaybackCapabilities = true;
            lazyUsf2StaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_LIVE_SAMPLE_RATE_CHANGE;
            lazyUsf2StaticInfo.hasRepeatModeCapabilities = true;
            lazyUsf2StaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            lazyUsf2StaticInfo.hasTimelineMode = true;
            lazyUsf2StaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            lazyUsf2StaticInfo.hasFixedSampleRateHz = true;
            lazyUsf2StaticInfo.fixedSampleRateHz = 0;
            lazyUsf2StaticInfo.optionApplyPolicy = [](const char* name) {
                if (name != nullptr && std::strcmp(name, "lazyusf2.use_hle_audio") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("lazyusf2", {"usf", "miniusf"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_lazyusf2_decoder.so");
            }, 8, std::move(lazyUsf2StaticInfo));

            DecoderStaticInfo vio2sfStaticInfo;
            vio2sfStaticInfo.hasPlaybackCapabilities = true;
            vio2sfStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_FIXED_SAMPLE_RATE;
            vio2sfStaticInfo.hasRepeatModeCapabilities = true;
            vio2sfStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            vio2sfStaticInfo.hasTimelineMode = true;
            vio2sfStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            vio2sfStaticInfo.hasFixedSampleRateHz = true;
            vio2sfStaticInfo.fixedSampleRateHz = 44100;
            vio2sfStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("vio2sf", {"2sf", "mini2sf"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_vio2sf_decoder.so");
            }, 9, std::move(vio2sfStaticInfo));

            DecoderStaticInfo libupseStaticInfo;
            libupseStaticInfo.hasPlaybackCapabilities = true;
            libupseStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_FIXED_SAMPLE_RATE;
            libupseStaticInfo.hasRepeatModeCapabilities = true;
            libupseStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            libupseStaticInfo.hasTimelineMode = true;
            libupseStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            libupseStaticInfo.hasFixedSampleRateHz = true;
            libupseStaticInfo.fixedSampleRateHz = 44100;
            libupseStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("libupse", {"psf", "minipsf"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_libupse_decoder.so");
            }, 3, std::move(libupseStaticInfo));

            DecoderStaticInfo viogsfStaticInfo;
            viogsfStaticInfo.hasPlaybackCapabilities = true;
            viogsfStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_FIXED_SAMPLE_RATE;
            viogsfStaticInfo.hasRepeatModeCapabilities = true;
            viogsfStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            viogsfStaticInfo.hasTimelineMode = true;
            viogsfStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            viogsfStaticInfo.hasFixedSampleRateHz = true;
            viogsfStaticInfo.fixedSampleRateHz = 44100;
            viogsfStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("viogsf", {"gsf", "minigsf"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_viogsf_decoder.so");
            }, 2, std::move(viogsfStaticInfo));

            DecoderStaticInfo sc68StaticInfo;
            sc68StaticInfo.hasPlaybackCapabilities = true;
            sc68StaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            sc68StaticInfo.hasRepeatModeCapabilities = true;
            sc68StaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            sc68StaticInfo.hasTimelineMode = true;
            sc68StaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            sc68StaticInfo.hasFixedSampleRateHz = true;
            sc68StaticInfo.fixedSampleRateHz = 0;
            sc68StaticInfo.optionApplyPolicy = [](const char* name) {
                if (name == nullptr) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                if (std::strcmp(name, "sc68.asid") == 0 ||
                    std::strcmp(name, "sc68.default_time_seconds") == 0 ||
                    std::strcmp(name, "sc68.ym_engine") == 0 ||
                    std::strcmp(name, "sc68.ym_volmodel") == 0 ||
                    std::strcmp(name, "sc68.amiga_filter") == 0 ||
                    std::strcmp(name, "sc68.amiga_blend") == 0 ||
                    std::strcmp(name, "sc68.amiga_clock") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("SC68", {"sc68", "sndh"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_sc68_decoder.so");
            }, 12, std::move(sc68StaticInfo));

            DecoderStaticInfo adplugStaticInfo;
            adplugStaticInfo.hasPlaybackCapabilities = true;
            adplugStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            adplugStaticInfo.hasRepeatModeCapabilities = true;
            adplugStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            adplugStaticInfo.hasTimelineMode = true;
            adplugStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            adplugStaticInfo.hasFixedSampleRateHz = true;
            adplugStaticInfo.fixedSampleRateHz = 0;
            adplugStaticInfo.optionApplyPolicy = [](const char* name) {
                if (name != nullptr && std::strcmp(name, "adplug.opl_engine") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("AdPlug", {
                    "hsc", "sng", "imf", "wlf", "adlib", "a2m", "a2t", "xms",
                    "bam", "cmf", "adl", "d00", "dfm", "hsp", "ksm", "mad",
                    "mus", "mdy", "ims", "mdi", "mid", "sci", "laa", "mkj",
                    "cff", "dmo", "s3m", "dtm", "mtk", "mtr", "rad", "rac",
                    "raw", "sat", "sa2", "xad", "lds", "plx", "m", "rol",
                    "xsm", "dro", "pis", "msc", "rix", "mkf", "jbm", "got",
                    "vgm", "vgz", "sop", "hsq", "sqx", "sdb", "agd", "ha2"
            }, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_adplug_decoder.so");
            }, 13, std::move(adplugStaticInfo));

            DecoderStaticInfo fluidSynthStaticInfo;
            fluidSynthStaticInfo.hasPlaybackCapabilities = true;
            fluidSynthStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK;
            fluidSynthStaticInfo.hasRepeatModeCapabilities = true;
            fluidSynthStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            fluidSynthStaticInfo.hasTimelineMode = true;
            fluidSynthStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            fluidSynthStaticInfo.hasFixedSampleRateHz = true;
            fluidSynthStaticInfo.fixedSampleRateHz = 0;
            fluidSynthStaticInfo.optionApplyPolicy = [](const char* name) {
                if (name == nullptr) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                if (std::strcmp(name, "fluidsynth.gain") == 0 ||
                    std::strcmp(name, "fluidsynth.reverb") == 0 ||
                    std::strcmp(name, "fluidsynth.chorus") == 0) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
            };
            // Above AdPlug, which keeps claiming mid as its data-free OPL fallback.
            DecoderRegistry::getInstance().registerDecoder("FluidSynth", {"mid", "midi", "rmi", "kar"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_fluidsynth_decoder.so");
            }, 12, std::move(fluidSynthStaticInfo));

            DecoderStaticInfo uadeStaticInfo;
            uadeStaticInfo.hasPlaybackCapabilities = true;
            uadeStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE |
                    AudioDecoder::PLAYBACK_CAP_LIVE_SAMPLE_RATE_CHANGE;
            uadeStaticInfo.hasRepeatModeCapabilities = true;
            uadeStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            uadeStaticInfo.hasTimelineMode = true;
            uadeStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            uadeStaticInfo.hasFixedSampleRateHz = true;
            uadeStaticInfo.fixedSampleRateHz = 0;
            uadeStaticInfo.optionApplyPolicy = [](const char* name) {
                if (name == nullptr) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                if (std::strcmp(name, "uade.filter_enabled") == 0 ||
                    std::strcmp(name, "uade.ntsc_mode") == 0 ||
                    std::strcmp(name, "uade.panning_mode") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("UADE", getUadeSupportedExtensions(), []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_uade_decoder.so");
            }, 16, std::move(uadeStaticInfo));

            DecoderStaticInfo hivelyStaticInfo;
            hivelyStaticInfo.hasPlaybackCapabilities = true;
            hivelyStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            hivelyStaticInfo.hasRepeatModeCapabilities = true;
            hivelyStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            hivelyStaticInfo.hasTimelineMode = true;
            hivelyStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            hivelyStaticInfo.hasFixedSampleRateHz = true;
            hivelyStaticInfo.fixedSampleRateHz = 0;
            hivelyStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("HivelyTracker", {"ahx", "hvl"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_hivelytracker_decoder.so");
            }, 14, std::move(hivelyStaticInfo));

            DecoderStaticInfo klystrackStaticInfo;
            klystrackStaticInfo.hasPlaybackCapabilities = true;
            klystrackStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            klystrackStaticInfo.hasRepeatModeCapabilities = true;
            klystrackStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            klystrackStaticInfo.hasTimelineMode = true;
            klystrackStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            klystrackStaticInfo.hasFixedSampleRateHz = true;
            klystrackStaticInfo.fixedSampleRateHz = 0;
            klystrackStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("klystrack-plus", {"kt"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_klystrack_decoder.so");
            }, 16, std::move(klystrackStaticInfo));

            DecoderStaticInfo furnaceStaticInfo;
            furnaceStaticInfo.hasPlaybackCapabilities = true;
            furnaceStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            furnaceStaticInfo.hasRepeatModeCapabilities = true;
            furnaceStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            furnaceStaticInfo.hasTimelineMode = true;
            furnaceStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            furnaceStaticInfo.hasFixedSampleRateHz = true;
            furnaceStaticInfo.fixedSampleRateHz = 0;
            furnaceStaticInfo.optionApplyPolicy = [](const char* name) {
                if (!name) {
                    return AudioDecoder::OPTION_APPLY_LIVE;
                }
                if (std::strcmp(name, "furnace.ym2612_core") == 0 ||
                    std::strcmp(name, "furnace.sn_core") == 0 ||
                    std::strcmp(name, "furnace.nes_core") == 0 ||
                    std::strcmp(name, "furnace.c64_core") == 0 ||
                    std::strcmp(name, "furnace.gb_quality") == 0 ||
                    std::strcmp(name, "furnace.dsid_quality") == 0 ||
                    std::strcmp(name, "furnace.ay_core") == 0) {
                    return AudioDecoder::OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
                }
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("Furnace", {
                    "fur", "dmf",
                    "ftm", "dnm", "dnft", "eft",
                    "fc", "tfm", "tfe",
                    "mod", "xm", "s3m", "it"
            }, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_furnace_decoder.so");
            }, 17, std::move(furnaceStaticInfo));

            DecoderStaticInfo dnfamitrackerStaticInfo;
            dnfamitrackerStaticInfo.hasPlaybackCapabilities = true;
            dnfamitrackerStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE |
                    AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK |
                    AudioDecoder::PLAYBACK_CAP_CUSTOM_SAMPLE_RATE;
            dnfamitrackerStaticInfo.hasRepeatModeCapabilities = true;
            dnfamitrackerStaticInfo.repeatModeCapabilities =
                    AudioDecoder::REPEAT_CAP_TRACK |
                    AudioDecoder::REPEAT_CAP_LOOP_POINT;
            dnfamitrackerStaticInfo.hasTimelineMode = true;
            dnfamitrackerStaticInfo.timelineMode = AudioDecoder::TimelineMode::Discontinuous;
            dnfamitrackerStaticInfo.hasFixedSampleRateHz = true;
            dnfamitrackerStaticInfo.fixedSampleRateHz = 0;
            dnfamitrackerStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("libdnfamitracker", {
                    "dnm", "0cc", "ftm", "dnft"
            }, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_libdnfamitracker_decoder.so");
            }, 9, std::move(dnfamitrackerStaticInfo));

            DecoderStaticInfo wwiseStaticInfo;
            wwiseStaticInfo.hasPlaybackCapabilities = true;
            wwiseStaticInfo.playbackCapabilities =
                    AudioDecoder::PLAYBACK_CAP_SEEK |
                    AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE;
            wwiseStaticInfo.hasRepeatModeCapabilities = true;
            wwiseStaticInfo.repeatModeCapabilities = AudioDecoder::REPEAT_CAP_TRACK;
            wwiseStaticInfo.hasTimelineMode = true;
            wwiseStaticInfo.timelineMode = AudioDecoder::TimelineMode::ContinuousLinear;
            wwiseStaticInfo.hasFixedSampleRateHz = true;
            wwiseStaticInfo.fixedSampleRateHz = 0;
            wwiseStaticInfo.optionApplyPolicy = [](const char*) {
                return AudioDecoder::OPTION_APPLY_LIVE;
            };
            DecoderRegistry::getInstance().registerDecoder("Wwise", {"wem", "bnk", "pck"}, []() {
                return DecoderPluginLoader::getInstance().createDecoder("libsiliconplayer_wwise_decoder.so");
            }, 5, std::move(wwiseStaticInfo));
        }
    };

    static DecoderRegistration registration;
}

AudioEngine::AudioEngine(bool offlineMode) {
    offlineRenderMode.store(offlineMode, std::memory_order_relaxed);
    updateRenderQueueTuning();
    seekWorkerThread = std::thread([this]() { seekWorkerLoop(); });
    renderWorkerThread = std::thread([this]() { renderWorkerLoop(); });
    siliconplayer::usb::getUacDriverInstance().setAudioProvider(
        [this](uint8_t* dst, int maxFrames, const siliconplayer::usb::StreamFormat& fmt) {
            return provideUacDirectFrames(dst, maxFrames, fmt);
        }
    );
    createStream();
}

AudioEngine::~AudioEngine() {
    siliconplayer::usb::getUacDriverInstance().setAudioProvider(nullptr);
    {
        std::lock_guard<std::mutex> lock(seekWorkerMutex);
        seekWorkerStop = true;
        seekRequestPending = false;
        seekAbortRequested.store(true);
    }
    seekWorkerCv.notify_all();
    if (seekWorkerThread.joinable()) {
        seekWorkerThread.join();
    }
    {
        std::lock_guard<std::mutex> lock(renderQueueMutex);
        renderWorkerStop = true;
    }
    renderWorkerCv.notify_all();
    if (renderWorkerThread.joinable()) {
        renderWorkerThread.join();
    }
    uacFeederStop.store(true);
    if (uacFeederThread.joinable()) {
        uacFeederThread.join();
        uacFeederThread = {};
    }
    closeStream();
    {
        std::lock_guard<std::mutex> lock(decoderMutex);
        freeOutputSoxrContextLocked();
    }
}
