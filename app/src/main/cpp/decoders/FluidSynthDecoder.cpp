#include "FluidSynthDecoder.h"

#define SP_LOG_MODULE "FluidSynthDecoder"
#include "../SiliconLog.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <limits>
#include <sys/stat.h>

#include <fluidsynth.h>

namespace {
constexpr int kMidiChannels = 16;
constexpr int kDrumChannel = 9;
constexpr size_t kMaxFileBytes = 32u * 1024u * 1024u;
// Calibrated to reference-player loudness; the gain option multiplies this.
constexpr double kDefaultGain = 0.75;
// Past the player's own 2s grace period, so only stuck voices are cut here.
constexpr int64_t kTailLimitSeconds = 3;
constexpr const char* kNoticeMissingSoundfont = "missing_soundfont";
constexpr const char* kNoticeSoundfontFailed = "soundfont_failed";
// Stems peak well under the mix; lift toward full height.
constexpr float kFluidSynthScopeGain = 0.5f;
// FluidSynth render block size; tapped writes never exceed it.
constexpr int kScopeTapChunkFrames = 64;

const char* const kGmProgramNames[128] = {
        "Acoustic Grand", "Bright Piano", "Electric Grand", "Honky-tonk",
        "Electric Piano 1", "Electric Piano 2", "Harpsichord", "Clavinet",
        "Celesta", "Glockenspiel", "Music Box", "Vibraphone",
        "Marimba", "Xylophone", "Tubular Bells", "Dulcimer",
        "Drawbar Organ", "Percussive Organ", "Rock Organ", "Church Organ",
        "Reed Organ", "Accordion", "Harmonica", "Tango Accordion",
        "Nylon Guitar", "Steel Guitar", "Jazz Guitar", "Clean Guitar",
        "Muted Guitar", "Overdriven Guitar", "Distortion Guitar", "Guitar Harmonics",
        "Acoustic Bass", "Finger Bass", "Pick Bass", "Fretless Bass",
        "Slap Bass 1", "Slap Bass 2", "Synth Bass 1", "Synth Bass 2",
        "Violin", "Viola", "Cello", "Contrabass",
        "Tremolo Strings", "Pizzicato Strings", "Orchestral Harp", "Timpani",
        "String Ensemble 1", "String Ensemble 2", "Synth Strings 1", "Synth Strings 2",
        "Choir Aahs", "Voice Oohs", "Synth Voice", "Orchestra Hit",
        "Trumpet", "Trombone", "Tuba", "Muted Trumpet",
        "French Horn", "Brass Section", "Synth Brass 1", "Synth Brass 2",
        "Soprano Sax", "Alto Sax", "Tenor Sax", "Baritone Sax",
        "Oboe", "English Horn", "Bassoon", "Clarinet",
        "Piccolo", "Flute", "Recorder", "Pan Flute",
        "Blown Bottle", "Shakuhachi", "Whistle", "Ocarina",
        "Square Lead", "Saw Lead", "Calliope Lead", "Chiff Lead",
        "Charang Lead", "Voice Lead", "Fifths Lead", "Bass + Lead",
        "New Age Pad", "Warm Pad", "Polysynth Pad", "Choir Pad",
        "Bowed Pad", "Metallic Pad", "Halo Pad", "Sweep Pad",
        "Rain FX", "Soundtrack FX", "Crystal FX", "Atmosphere FX",
        "Brightness FX", "Goblins FX", "Echoes FX", "Sci-Fi FX",
        "Sitar", "Banjo", "Shamisen", "Koto",
        "Kalimba", "Bag Pipe", "Fiddle", "Shanai",
        "Tinkle Bell", "Agogo", "Steel Drums", "Woodblock",
        "Taiko Drum", "Melodic Tom", "Synth Drum", "Reverse Cymbal",
        "Fret Noise", "Breath Noise", "Seashore", "Bird Tweet",
        "Telephone Ring", "Helicopter", "Applause", "Gunshot"
};

std::vector<std::string> splitLines(const std::string& text) {
    std::vector<std::string> items;
    size_t start = 0;
    while (start <= text.size()) {
        const size_t next = text.find('\n', start);
        const size_t end = next == std::string::npos ? text.size() : next;
        if (end > start) items.push_back(text.substr(start, end - start));
        if (next == std::string::npos) break;
        start = next + 1;
    }
    return items;
}

bool readFileBytes(const char* path, std::vector<uint8_t>& out) {
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file.is_open()) return false;
    const std::streamsize size = file.tellg();
    if (size <= 0 || static_cast<uint64_t>(size) > kMaxFileBytes) return false;
    file.seekg(0, std::ios::beg);
    out.resize(static_cast<size_t>(size));
    return static_cast<bool>(file.read(reinterpret_cast<char*>(out.data()), size));
}

int parseClampedInt(const std::string& value, int fallback, int min, int max) {
    if (value.empty()) return fallback;
    const int parsed = std::atoi(value.c_str());
    return std::clamp(parsed, min, max);
}

bool parseFlag(const std::string& value, bool fallback) {
    if (value == "1" || value == "true" || value == "TRUE" || value == "True" ||
        value == "yes" || value == "YES" || value == "on" || value == "ON") {
        return true;
    }
    if (value == "0" || value == "false" || value == "FALSE" || value == "False" ||
        value == "no" || value == "NO" || value == "off" || value == "OFF") {
        return false;
    }
    return fallback;
}

struct FontStamp {
    int64_t size = -1;
    int64_t mtimeNs = -1;
    bool valid = false;
};

FontStamp stampFontFile(const std::string& path) {
    struct stat st {};
    if (::stat(path.c_str(), &st) != 0) return {};
    const int64_t mtimeNs = static_cast<int64_t>(st.st_mtim.tv_sec) * 1000000000LL +
                            static_cast<int64_t>(st.st_mtim.tv_nsec);
    return {static_cast<int64_t>(st.st_size), mtimeNs, true};
}

// One synth kept alive across decoder instances: the engine builds a fresh
// decoder per track, but a 100 MB SoundFont header parse should not repeat.
struct SynthCacheEntry {
    fluid_settings_t* settings = nullptr;
    fluid_synth_t* synth = nullptr;
    int fontId = -1;
    std::string fontPath;
    FontStamp stamp;
    int sampleRate = 0;
    int polyphony = 0;
    int refs = 0;
};

std::mutex g_synthCacheMutex;
SynthCacheEntry g_synthCache;

bool buildSynth(int sampleRate, int polyphony, fluid_settings_t*& settingsOut,
                fluid_synth_t*& synthOut) {
    settingsOut = new_fluid_settings();
    if (!settingsOut) return false;
    fluid_settings_setnum(settingsOut, "synth.sample-rate", sampleRate);
    fluid_settings_setint(settingsOut, "synth.polyphony", polyphony);
    fluid_settings_setint(settingsOut, "synth.threadsafe-api", 0);
    // Header-only sfload; samples arrive per preset (pinned ahead by the
    // decoder's worker, or on selection as a fallback).
    fluid_settings_setint(settingsOut, "synth.dynamic-sample-loading", 1);
    fluid_settings_setint(settingsOut, "synth.channel-tap", 1);
    // Keep our mute/CC state across seeks; the player restarts the file anyway.
    fluid_settings_setint(settingsOut, "player.reset-synth", 0);
    // Sample timing keeps the sequencer on the render clock; "system" would
    // advance on wall time and break pause and offline export.
    fluid_settings_setstr(settingsOut, "player.timing-source", "sample");
    synthOut = new_fluid_synth(settingsOut);
    if (!synthOut) {
        delete_fluid_settings(settingsOut);
        settingsOut = nullptr;
        return false;
    }
    return true;
}

} // namespace

FluidSynthDecoder::FluidSynthDecoder() {
    channelProgram.fill(-1);
    channelScopeState = std::make_shared<ChannelScopeSharedState>();
}

FluidSynthDecoder::~FluidSynthDecoder() {
    close();
}

bool FluidSynthDecoder::open(const char* path) {
    std::lock_guard<std::mutex> lock(mutex);
    closeLocked();
    if (!path) return false;

    std::vector<uint8_t> bytes;
    if (!readFileBytes(path, bytes)) {
        LOGE("Cannot read %s", path);
        return false;
    }
    if (!scanMidiFile(bytes, scan)) {
        LOGE("Not a Standard MIDI File: %s", path);
        return false;
    }

    duration = scan.ticksToSeconds(scan.totalTicks);
    // FluidSynth itself clips synth.sample-rate to 96 kHz.
    renderRate = std::clamp(requestedSampleRateHz > 0 ? requestedSampleRateHz : 48000,
                            8000, 96000);
    loopStartTicks = 0;
    loopEndTicks = static_cast<int>(std::min<int64_t>(
            scan.totalTicks, std::numeric_limits<int>::max()));
    if (scan.loopStartTick >= 0) {
        loopStartTicks = static_cast<int>(std::clamp<int64_t>(scan.loopStartTick, 0, scan.totalTicks));
    }
    if (scan.loopEndTick > 0) {
        loopEndTicks = static_cast<int>(std::clamp<int64_t>(scan.loopEndTick, 0, scan.totalTicks));
    }
    if (loopEndTicks <= loopStartTicks) {
        loopStartTicks = 0;
        loopEndTicks = static_cast<int>(std::min<int64_t>(
                scan.totalTicks, std::numeric_limits<int>::max()));
    }

    if (!obtainSynthLocked()) {
        LOGE("fluid synth creation failed");
        closeLocked();
        return false;
    }
    fluid_synth_system_reset(synth);
    // system_reset alone leaves the old voices sounding; this lands the kill.
    fluid_synth_all_sounds_off(synth, -1);
    // Queued macros (kill, FX resets) execute during the next write; flush
    // them into scratch so no previous-song block reaches the output.
    float scratch[1024];
    fluid_synth_write_float(synth, 512, scratch, 0, 2, scratch, 1, 2);
    fluid_synth_set_gain(synth, static_cast<float>(kDefaultGain * gainPercent / 100.0));
    fluid_synth_reverb_on(synth, -1, reverb ? 1 : 0);
    fluid_synth_chorus_on(synth, -1, chorus ? 1 : 0);
    fluid_synth_set_channel_tap(synth, scopeCaptureEnabled ? 1 : 0);
    scopeAligned = false;
    resetChannelScopeLocked();
    if (loadedSoundfont.empty()) {
        startupNotice = soundfontPaths.empty() ? kNoticeMissingSoundfont
                                               : kNoticeSoundfontFailed;
        LOGW("No SoundFont loaded (%zu configured)", soundfontPaths.size());
    } else {
        const size_t slash = loadedSoundfont.find_last_of('/');
        LOGD("Loaded SoundFont %s",
             slash == std::string::npos ? loadedSoundfont.c_str()
                                        : loadedSoundfont.c_str() + slash + 1);
    }

    player = new_fluid_player(synth);
    if (!player) {
        closeLocked();
        return false;
    }
    fluid_player_set_playback_callback(player, &FluidSynthDecoder::dispatchMidiEvent, this);
    // Always a single pass: the player can only loop the whole playlist from
    // tick 0, and repeat-at-loop-point has to honour the marker window. The
    // engine owns track repeat, this core owns the loop window.
    fluid_player_set_loop(player, 0);
    if (fluid_player_add_mem(player, bytes.data(), bytes.size()) != FLUID_OK ||
        fluid_player_play(player) != FLUID_OK) {
        LOGE("fluid_player rejected %s", path);
        closeLocked();
        return false;
    }

    resetChannelStateLocked();
    ended = false;
    pendingSeekTicks = -1;
    seekQueued = false;
    loopWrapPending = false;
    playheadTicks.store(0);
    pinStop.store(false);
    if (soundfontId >= 0 && !scan.programChanges.empty()) {
        try {
            pinThread = std::thread(&FluidSynthDecoder::pinWorkerMain, this);
        } catch (...) {
            pinThread = {};
        }
    }
    LOGD("Opened %s (format %d, %d ticks, %.2fs)",
         path, scan.format, static_cast<int>(scan.totalTicks), duration);
    return true;
}

void FluidSynthDecoder::close() {
    std::lock_guard<std::mutex> lock(mutex);
    closeLocked();
}

void FluidSynthDecoder::closeLocked() {
    stopPinWorkerLocked();
    if (player) {
        fluid_player_stop(player);
        delete_fluid_player(player);
        player = nullptr;
    }
    releaseSynthLocked();
    scan = MidiFileScan{};
    duration = 0.0;
    ended = false;
    pendingSeekTicks = -1;
    seekQueued = false;
    loopStartTicks = 0;
    loopEndTicks = 0;
    loopWrapPending = false;
    loadedSoundfont.clear();
    startupNotice.clear();
    resetChannelStateLocked();
}

bool FluidSynthDecoder::obtainSynthLocked() {
    {
        std::lock_guard<std::mutex> cacheLock(g_synthCacheMutex);
        SynthCacheEntry& cache = g_synthCache;
        if (cache.synth && cache.fontId >= 0 && cache.sampleRate == renderRate &&
            cache.polyphony == polyphony) {
            const FontStamp stamp = stampFontFile(cache.fontPath);
            const std::string* firstExisting = nullptr;
            for (const auto& path : soundfontPaths) {
                if (stampFontFile(path).valid) {
                    firstExisting = &path;
                    break;
                }
            }
            if (stamp.valid && stamp.size == cache.stamp.size &&
                stamp.mtimeNs == cache.stamp.mtimeNs && firstExisting &&
                *firstExisting == cache.fontPath) {
                cache.refs++;
                settings = cache.settings;
                synth = cache.synth;
                soundfontId = cache.fontId;
                loadedSoundfont = cache.fontPath;
                synthFromCache = true;
                return true;
            }
        }
    }

    fluid_settings_t* newSettings = nullptr;
    fluid_synth_t* newSynth = nullptr;
    if (!buildSynth(renderRate, polyphony, newSettings, newSynth)) return false;

    int newFontId = -1;
    std::string chosen;
    FontStamp chosenStamp;
    for (const auto& soundfont : soundfontPaths) {
        const int id = fluid_synth_sfload(newSynth, soundfont.c_str(), 1);
        if (id >= 0) {
            newFontId = id;
            chosen = soundfont;
            chosenStamp = stampFontFile(soundfont);
            break;
        }
        LOGE("SoundFont rejected: %s", soundfont.c_str());
    }

    settings = newSettings;
    synth = newSynth;
    soundfontId = newFontId;
    loadedSoundfont = chosen;

    if (newFontId >= 0) {
        std::lock_guard<std::mutex> cacheLock(g_synthCacheMutex);
        SynthCacheEntry& cache = g_synthCache;
        if (!cache.synth || cache.refs == 0) {
            if (cache.synth) {
                delete_fluid_synth(cache.synth);
                delete_fluid_settings(cache.settings);
            }
            cache.settings = newSettings;
            cache.synth = newSynth;
            cache.fontId = newFontId;
            cache.fontPath = chosen;
            cache.stamp = chosenStamp;
            cache.sampleRate = renderRate;
            cache.polyphony = polyphony;
            cache.refs = 1;
            synthFromCache = true;
            return true;
        }
    }
    synthOwned = true;
    return true;
}

void FluidSynthDecoder::releaseSynthLocked() {
    stopPinWorkerLocked();
    if (synth && soundfontId >= 0) {
        for (const auto& [bank, program] : pinnedPresets) {
            fluid_synth_unpin_preset(synth, soundfontId, bank, program);
        }
    }
    pinnedPresets.clear();
    if (synth && synthFromCache) {
        std::lock_guard<std::mutex> cacheLock(g_synthCacheMutex);
        if (g_synthCache.synth == synth && g_synthCache.refs > 0) {
            g_synthCache.refs--;
        }
    } else if (synth && synthOwned) {
        delete_fluid_synth(synth);
        delete_fluid_settings(settings);
    }
    synth = nullptr;
    settings = nullptr;
    soundfontId = -1;
    synthFromCache = false;
    synthOwned = false;
}

void FluidSynthDecoder::stopPinWorkerLocked() {
    pinStop.store(true);
    if (pinThread.joinable()) pinThread.join();
}

void FluidSynthDecoder::pinWorkerMain() {
    fluid_synth_t* const synthLocal = synth;
    const int fontId = soundfontId;
    if (!synthLocal || fontId < 0) return;
    const int64_t lookaheadTicks = std::max<int64_t>(scan.secondsToTicks(2.0), 0);
    constexpr size_t kMaxPinnedPresets = 256;
    while (!pinStop.load()) {
        const int64_t horizon = playheadTicks.load() + lookaheadTicks;
        for (const auto& change : scan.programChanges) {
            if (change.tick > horizon) break;
            const auto key = std::make_pair(change.bank, change.program);
            if (pinnedPresets.size() >= kMaxPinnedPresets || !pinnedPresets.insert(key).second) {
                continue;
            }
            fluid_synth_pin_preset(synthLocal, fontId, change.bank, change.program);
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
    }
}

void FluidSynthDecoder::resetChannelStateLocked() {
    channelSeen.fill(false);
    for (int channel = 0; channel < kMidiChannels; ++channel) {
        channelProgram[static_cast<size_t>(channel)] = -1;
        if ((scan.channelMask & (1u << channel)) != 0) {
            channelSeen[static_cast<size_t>(channel)] = true;
        }
    }
}

int FluidSynthDecoder::read(float* buffer, int numFrames) {
    std::lock_guard<std::mutex> lock(mutex);
    if (!synth || !player || !buffer || numFrames <= 0) return 0;
    if (ended) return 0;

    applyPendingSeekLocked();
    if (scopeCaptureEnabled) {
        // Block-sized writes stay inside one mixer render.
        if (!scopeAligned) {
            alignScopeCursorLocked();
        }
        if (scopeAppendFlat.size() < static_cast<size_t>(kMidiChannels) * numFrames) {
            scopeAppendFlat.resize(static_cast<size_t>(kMidiChannels) * numFrames);
        }
        scopePublishVu.assign(static_cast<size_t>(kMidiChannels), 0.0f);
        int done = 0;
        while (done < numFrames) {
            int chunk = std::min(numFrames - done, kScopeTapChunkFrames);
            // The tap holds only the latest block; end chunks at its end.
            const int cursor = fluid_synth_get_render_cursor(synth);
            if (cursor >= 0) {
                chunk = std::min(chunk,
                        kScopeTapChunkFrames - cursor % kScopeTapChunkFrames);
            }
            float* out = buffer + static_cast<size_t>(done) * 2;
            if (fluid_synth_write_float(synth, chunk, out, 0, 2, out, 1, 2) != FLUID_OK) {
                return 0;
            }
            appendScopeTapsLocked(chunk, done, numFrames);
            done += chunk;
        }
        if (channelScopeState && numFrames > 0) {
            const int appended = std::min(numFrames, ChannelScopeSharedState::kMaxSamples);
            channelScopeState->publishAppend(
                    scopeAppendFlat.data(), kMidiChannels, scopeWritePos, appended,
                    scopePublishVu.data(), ++channelScopeSourceSerial);
            scopeWritePos = (scopeWritePos + appended) % ChannelScopeSharedState::kMaxSamples;
        }
    } else if (fluid_synth_write_float(synth, numFrames, buffer, 0, 2, buffer, 1, 2) != FLUID_OK) {
        return 0;
    }

    const int ticks = std::max(0, fluid_player_get_current_tick(player));
    // A queued seek only moves the sequencer during this call, so the target
    // keeps standing in for the position until the player catches up.
    if (seekQueued && !seekLandedLocked(ticks, numFrames)) {
        applyPendingSeekLocked();
    }
    playheadTicks.store(pendingSeekTicks >= 0 ? pendingSeekTicks : ticks);
    if (repeatMode == 2) {
        // Seek back before the player can report the file as finished, so the
        // loop window never falls through to the engine's end-of-track path.
        if (loopEndTicks > 0 && ticks >= loopEndTicks) {
            if (!loopWrapPending) {
                loopWrapPending = true;
                notifyLoopPointWrap();
            }
            jumpToTicksLocked(loopStartTicks);
        } else if (loopWrapPending) {
            loopWrapPending = false;
        }
        return numFrames;
    }

    // The player keeps reporting PLAYING through its reverb tail and stops
    // only once no voice is active; a leaky SoundFont voice never dies and
    // would hold the track open. Past the tail bound, stop regardless.
    if (fluid_player_get_status(player) == FLUID_PLAYER_DONE) {
        ended = fluid_synth_get_active_voice_count(synth) == 0;
    } else if (duration > 0.0 &&
               scan.ticksToSeconds(ticks) > duration + static_cast<double>(kTailLimitSeconds)) {
        ended = true;
    }
    return numFrames;
}

void FluidSynthDecoder::seek(double seconds) {
    std::lock_guard<std::mutex> lock(mutex);
    if (!player) return;
    const double upper = duration > 0.0 ? duration : seconds;
    const double target = std::clamp(seconds, 0.0, upper);
    int64_t ticks = scan.secondsToTicks(target);
    if (scan.totalTicks > 0) ticks = std::min(ticks, scan.totalTicks);
    loopWrapPending = false;
    jumpToTicksLocked(static_cast<int>(std::max<int64_t>(0, ticks)));
    resetChannelScopeLocked();
}

// The player only applies a queued seek on its next callback, and refuses a
// second one while the first is still in flight, so callers just keep it
// pending until it lands.
void FluidSynthDecoder::jumpToTicksLocked(int ticks) {
    if (!player) return;
    if (fluid_player_get_status(player) == FLUID_PLAYER_DONE) {
        // Seeks are dropped while done; play() re-arms the player and the
        // queued position is applied by the reload callback.
        ended = false;
        fluid_player_play(player);
    }
    pendingSeekTicks = std::max(0, ticks);
    seekQueued = false;
    applyPendingSeekLocked();
}

void FluidSynthDecoder::applyPendingSeekLocked() {
    if (!player || pendingSeekTicks < 0 || seekQueued) return;
    seekQueued = fluid_player_seek(player, pendingSeekTicks) == FLUID_OK;
}

// The player drops the ticket once the seek is queued, so "accepted" is not
// "done": the tick only moves on the next render call. Until it does, the
// requested tick stays the reported position, otherwise a seek would report
// the old spot and the timeline would crawl towards the new one.
bool FluidSynthDecoder::seekLandedLocked(int ticks, int numFrames) {
    if (!seekQueued) return true;
    const double blockSeconds = renderRate > 0
            ? static_cast<double>(numFrames) / static_cast<double>(renderRate)
            : 0.0;
    const double tolerance = std::max(0.05, blockSeconds * 2.0);
    const double target = scan.ticksToSeconds(pendingSeekTicks);
    const double current = scan.ticksToSeconds(ticks);
    if (std::abs(current - target) > tolerance) {
        return false;
    }
    pendingSeekTicks = -1;
    seekQueued = false;
    return true;
}

double FluidSynthDecoder::getDuration() {
    std::lock_guard<std::mutex> lock(mutex);
    return duration;
}

int FluidSynthDecoder::getSampleRate() {
    std::lock_guard<std::mutex> lock(mutex);
    return renderRate;
}

int FluidSynthDecoder::getBitDepth() {
    return 0;
}

std::string FluidSynthDecoder::getBitDepthLabel() {
    return "Synthesized";
}

int FluidSynthDecoder::getChannelCount() {
    return 2;
}

int FluidSynthDecoder::getDisplayChannelCount() {
    std::lock_guard<std::mutex> lock(mutex);
    int used = 0;
    for (int channel = 0; channel < kMidiChannels; ++channel) {
        if ((scan.channelMask & (1u << channel)) != 0) ++used;
    }
    return used > 0 ? used : 2;
}

std::string FluidSynthDecoder::getTitle() {
    // Track names are instrument labels in practice ("Kick"); the app falls
    // back to the filename, which is what these files are named after.
    return "";
}

std::string FluidSynthDecoder::getArtist() {
    return "";
}

std::string FluidSynthDecoder::getCopyright() {
    std::lock_guard<std::mutex> lock(mutex);
    return scan.copyright;
}

void FluidSynthDecoder::setOutputSampleRate(int sampleRate) {
    std::lock_guard<std::mutex> lock(mutex);
    // Applied when the synth is created: fluidsynth dropped live sample-rate
    // changes and only accepts 8-96 kHz at construction.
    requestedSampleRateHz = sampleRate > 0 ? std::clamp(sampleRate, 8000, 96000) : 0;
}

void FluidSynthDecoder::setRepeatMode(int mode) {
    std::lock_guard<std::mutex> lock(mutex);
    repeatMode = mode;
    loopWrapPending = false;
    if (mode == 2 && ended) {
        // Turning loop-point repeat on after the file ran out has to restart
        // it, otherwise reads would keep returning nothing.
        ended = false;
        jumpToTicksLocked(loopStartTicks);
    }
}

double FluidSynthDecoder::getPlaybackPositionSeconds() {
    std::lock_guard<std::mutex> lock(mutex);
    if (!scan.valid) return 0.0;
    const double position = scan.ticksToSeconds(currentTicksLocked());
    return duration > 0.0 ? std::min(position, duration) : position;
}

int FluidSynthDecoder::currentTicksLocked() {
    if (!player) return 0;
    // A queued seek is the truth until the player switches over, otherwise the
    // bar would report the old spot for the block the seek is waiting on.
    if (pendingSeekTicks >= 0) return pendingSeekTicks;
    return std::max(0, fluid_player_get_current_tick(player));
}

std::string FluidSynthDecoder::getFormatLabel() {
    std::lock_guard<std::mutex> lock(mutex);
    if (!scan.valid) return "";
    const std::string container = scan.riff ? "RIFF RMID" : "Standard MIDI File";
    return container + " (format " + std::to_string(scan.format) + ")";
}

std::string FluidSynthDecoder::getCoreStringInfo(const char* name) {
    if (!name) return "";
    std::lock_guard<std::mutex> lock(mutex);
    if (std::strcmp(name, "formatName") == 0) {
        if (!scan.valid) return "";
        const std::string container = scan.riff ? "RIFF RMID" : "Standard MIDI File";
        return container + " (format " + std::to_string(scan.format) + ")";
    }
    if (std::strcmp(name, "divisionLabel") == 0) {
        if (!scan.valid) return "";
        if (scan.smpte) {
            return std::to_string(scan.smpteFps) + " fps, " +
                   std::to_string(scan.smpteTicksPerFrame) + " ticks/frame";
        }
        return std::to_string(scan.division) + " ppq";
    }
    if (std::strcmp(name, "channelsUsed") == 0) {
        std::string used;
        for (int channel = 0; channel < kMidiChannels; ++channel) {
            if ((scan.channelMask & (1u << channel)) == 0) continue;
            if (!used.empty()) used += ", ";
            used += std::to_string(channel + 1);
        }
        return used;
    }
    if (std::strcmp(name, "loopInfo") == 0) {
        if (!scan.valid || scan.loopStartTick < 0 ||
            scan.loopEndTick <= scan.loopStartTick) {
            return "";
        }
        char buffer[48];
        std::snprintf(buffer, sizeof(buffer), "%.2fs - %.2fs",
                      scan.ticksToSeconds(scan.loopStartTick),
                      scan.ticksToSeconds(scan.loopEndTick));
        return buffer;
    }
    if (std::strcmp(name, "soundfont") == 0) {
        const size_t slash = loadedSoundfont.find_last_of('/');
        return slash == std::string::npos ? loadedSoundfont
                                          : loadedSoundfont.substr(slash + 1);
    }
    return "";
}

int FluidSynthDecoder::getCoreIntInfo(const char* name, int fallback) {
    if (!name) return fallback;
    std::lock_guard<std::mutex> lock(mutex);
    if (std::strcmp(name, "format") == 0) return scan.format;
    if (std::strcmp(name, "tracks") == 0) return scan.trackCount;
    if (std::strcmp(name, "division") == 0) return scan.division;
    if (std::strcmp(name, "channels") == 0) {
        int used = 0;
        for (int channel = 0; channel < kMidiChannels; ++channel) {
            if ((scan.channelMask & (1u << channel)) != 0) ++used;
        }
        return used;
    }
    if (std::strcmp(name, "polyphony") == 0) return polyphony;
    return fallback;
}

void FluidSynthDecoder::setOption(const char* name, const char* value) {
    if (!name) return;
    const std::string key(name);
    const std::string text(value ? value : "");
    std::lock_guard<std::mutex> lock(mutex);
    if (key == "fluidsynth.gain") {
        gainPercent = parseClampedInt(text, 100, 0, 400);
        if (synth) fluid_synth_set_gain(synth, static_cast<float>(kDefaultGain * gainPercent / 100.0));
        return;
    }
    if (key == "fluidsynth.polyphony") {
        polyphony = parseClampedInt(text, 64, 8, 512);
        return;
    }
    if (key == "fluidsynth.reverb") {
        reverb = parseFlag(text, true);
        if (synth) fluid_synth_reverb_on(synth, -1, reverb ? 1 : 0);
        return;
    }
    if (key == "fluidsynth.chorus") {
        chorus = parseFlag(text, true);
        if (synth) fluid_synth_chorus_on(synth, -1, chorus ? 1 : 0);
        return;
    }
    if (key == "visualization.channel_scope_active") {
        const bool enabled = parseFlag(text, scopeCaptureEnabled);
        if (scopeCaptureEnabled == enabled) return;
        scopeCaptureEnabled = enabled;
        scopeAligned = false;
        if (synth) fluid_synth_set_channel_tap(synth, enabled ? 1 : 0);
        resetChannelScopeLocked();
        return;
    }
    if (key == "fluidsynth.soundfonts") {
        soundfontPaths = splitLines(text);
        return;
    }
}

int FluidSynthDecoder::getOptionApplyPolicy(const char* name) const {
    if (name == nullptr) return OPTION_APPLY_LIVE;
    const std::string key(name);
    if (key == "fluidsynth.gain" || key == "fluidsynth.reverb" ||
        key == "fluidsynth.chorus") {
        return OPTION_APPLY_LIVE;
    }
    return OPTION_APPLY_REQUIRES_PLAYBACK_RESTART;
}

std::shared_ptr<ChannelScopeSharedState> FluidSynthDecoder::getChannelScopeSharedState() const {
    return channelScopeState;
}

int FluidSynthDecoder::getChannelScopeTextCapabilities() const {
    return AudioDecoder::kScopeTextNote |
           AudioDecoder::kScopeTextVolume |
           AudioDecoder::kScopeTextEffects;
}

std::vector<int32_t> FluidSynthDecoder::getChannelScopeChordNotes(int channel) {
    std::lock_guard<std::mutex> lock(mutex);
    if (channel < 0 || channel >= kMidiChannels) return {};
    const auto& notes = channelNotes[static_cast<size_t>(channel)];
    return std::vector<int32_t>(notes.begin(), notes.end());
}

std::vector<std::pair<int32_t, int32_t>> FluidSynthDecoder::getChannelScopeEffects(int channel) {
    std::lock_guard<std::mutex> lock(mutex);
    std::vector<std::pair<int32_t, int32_t>> effects;
    if (!synth || channel < 0 || channel >= kMidiChannels) return effects;
    int value = -1;
    if (fluid_synth_get_cc(synth, channel, 91, &value) == FLUID_OK && value > 0) {
        effects.emplace_back('R', value);
    }
    value = -1;
    if (fluid_synth_get_cc(synth, channel, 93, &value) == FLUID_OK && value > 0) {
        effects.emplace_back('C', value);
    }
    value = -1;
    if (fluid_synth_get_pitch_bend(synth, channel, &value) == FLUID_OK && value != 8192) {
        effects.emplace_back('B', value / 64);
    }
    value = -1;
    if (fluid_synth_get_cc(synth, channel, 10, &value) == FLUID_OK && value != 64) {
        effects.emplace_back('P', value);
    }
    value = -1;
    if (fluid_synth_get_cc(synth, channel, 1, &value) == FLUID_OK && value > 0) {
        effects.emplace_back('M', value);
    }
    return effects;
}

// MIDI CC7 volume is decimal 0..127.
int FluidSynthDecoder::getChannelScopeVolumeBase(int /*channel*/) const {
    return 10;
}

std::vector<int32_t> FluidSynthDecoder::getChannelScopeTextState(int maxChannels) {
    std::lock_guard<std::mutex> lock(mutex);
    constexpr int kStride = 10;
    const int channels = std::min(std::max(maxChannels, 1), kMidiChannels);
    std::vector<int32_t> flat(static_cast<size_t>(channels * kStride), -1);
    for (int channel = 0; channel < channels; ++channel) {
        const size_t base = static_cast<size_t>(channel * kStride);
        const auto& notes = channelNotes[static_cast<size_t>(channel)];
        const int note = notes.empty() ? -1 : notes.back();
        int volume = -1;
        if (synth) {
            int ccVolume = -1;
            if (fluid_synth_get_cc(synth, channel, 7, &ccVolume) == FLUID_OK &&
                ccVolume != 100) {
                volume = ccVolume;
            }
        }
        flat[base + 0] = channel;
        // Slot 1 carries key+1; the renderer treats <= 0 as no note.
        flat[base + 1] = note >= 0 ? note + 1 : -1;
        flat[base + 2] = volume;
        flat[base + 9] = note >= 0 ? 1 : 0;
    }
    return flat;
}

void FluidSynthDecoder::resetChannelScopeLocked() {
    for (auto& notes : channelNotes) {
        notes.clear();
    }
    scopeWritePos = 0;
    if (channelScopeState) {
        channelScopeState->clear();
    }
}

void FluidSynthDecoder::alignScopeCursorLocked() {
    const int cursor = fluid_synth_get_render_cursor(synth);
    if (cursor >= 0) {
        const int pad = (kScopeTapChunkFrames - cursor % kScopeTapChunkFrames) % kScopeTapChunkFrames;
        if (pad > 0) {
            float scratch[kScopeTapChunkFrames * 2];
            fluid_synth_write_float(synth, pad, scratch, 0, 2, scratch, 1, 2);
        }
    }
    scopeAligned = true;
}

void FluidSynthDecoder::appendScopeTapsLocked(int chunkFrames, int chunkOffset, int totalFrames) {
    if (!synth || chunkFrames <= 0) {
        return;
    }
    if (scopeTapScratch.size() < static_cast<size_t>(chunkFrames) * 2) {
        scopeTapScratch.resize(static_cast<size_t>(chunkFrames) * 2);
    }
    float* tapL = scopeTapScratch.data();
    float* tapR = tapL + chunkFrames;
    for (int channel = 0; channel < kMidiChannels; ++channel) {
        // Tap holds one render; copied frames sit at the chunk tail.
        const int copied = fluid_synth_get_channel_tap(synth, channel, tapL, tapR, chunkFrames);
        const int frames = copied > 0 ? copied : 0;
        const int start = chunkFrames - frames;
        float* dst = scopeAppendFlat.data() +
                     static_cast<size_t>(channel) * totalFrames + chunkOffset;
        float peak = scopePublishVu[static_cast<size_t>(channel)];
        for (int i = 0; i < chunkFrames; ++i) {
            const float v = i >= start
                    ? std::clamp((tapL[i - start] + tapR[i - start]) * (0.5f * kFluidSynthScopeGain), -1.0f, 1.0f)
                    : 0.0f;
            dst[i] = v;
            peak = std::max(peak, std::abs(v));
        }
        scopePublishVu[static_cast<size_t>(channel)] = peak;
    }
}

std::vector<std::string> FluidSynthDecoder::getToggleChannelNames() {
    std::lock_guard<std::mutex> lock(mutex);
    std::vector<std::string> names;
    names.reserve(kMidiChannels);
    for (int channel = 0; channel < kMidiChannels; ++channel) {
        std::string name;
        if (channel == kDrumChannel) {
            name = "Drums";
        } else {
            const int program = channelProgram[static_cast<size_t>(channel)];
            if (program >= 0 && program < 128) {
                name = kGmProgramNames[program];
            } else {
                name = "Ch " + std::to_string(channel + 1);
            }
        }
        names.push_back(std::move(name));
    }
    return names;
}

std::vector<uint8_t> FluidSynthDecoder::getToggleChannelAvailability() {
    std::lock_guard<std::mutex> lock(mutex);
    std::vector<uint8_t> availability(kMidiChannels, 0);
    for (int channel = 0; channel < kMidiChannels; ++channel) {
        const bool used = channelSeen[static_cast<size_t>(channel)] ||
                          (scan.channelMask & (1u << channel)) != 0;
        availability[static_cast<size_t>(channel)] = used ? 1 : 0;
    }
    return availability;
}

void FluidSynthDecoder::setToggleChannelMuted(int channelIndex, bool enabled) {
    std::lock_guard<std::mutex> lock(mutex);
    if (channelIndex < 0 || channelIndex >= kMidiChannels) return;
    channelMuted[static_cast<size_t>(channelIndex)] = enabled;
    if (enabled && synth) {
        fluid_synth_cc(synth, channelIndex, 120 /* ALL_SOUND_OFF */, 0);
    }
}

bool FluidSynthDecoder::getToggleChannelMuted(int channelIndex) const {
    std::lock_guard<std::mutex> lock(mutex);
    if (channelIndex < 0 || channelIndex >= kMidiChannels) return false;
    return channelMuted[static_cast<size_t>(channelIndex)];
}

void FluidSynthDecoder::clearToggleChannelMutes() {
    std::lock_guard<std::mutex> lock(mutex);
    channelMuted.fill(false);
}

std::string FluidSynthDecoder::takeStartupNotice() {
    std::lock_guard<std::mutex> lock(mutex);
    std::string notice;
    notice.swap(startupNotice);
    return notice;
}

int FluidSynthDecoder::dispatchMidiEvent(void* data, fluid_midi_event_t* event) {
    auto* self = static_cast<FluidSynthDecoder*>(data);
    if (!self || !event || !self->synth) return FLUID_OK;
    self->noteChannelEventLocked(event);
    const int channel = fluid_midi_event_get_channel(event);
    if (channel >= 0 && channel < kMidiChannels &&
        self->channelMuted[static_cast<size_t>(channel)]) {
        return FLUID_OK;
    }
    return fluid_synth_handle_midi_event(self->synth, event);
}

// Runs on the render thread from inside read(), so the lock is already held
// there; channel bookkeeping is only for names and availability.
void FluidSynthDecoder::noteChannelEventLocked(fluid_midi_event_t* event) {
    const int channel = fluid_midi_event_get_channel(event);
    if (channel < 0 || channel >= kMidiChannels) return;
    channelSeen[static_cast<size_t>(channel)] = true;
    const int type = fluid_midi_event_get_type(event);
    if (type == 0xC0 /* PROGRAM_CHANGE */) {
        channelProgram[static_cast<size_t>(channel)] = fluid_midi_event_get_program(event);
    } else if (type == 0x90 /* NOTE_ON */ || type == 0x80 /* NOTE_OFF */) {
        const int key = fluid_midi_event_get_key(event);
        auto& notes = channelNotes[static_cast<size_t>(channel)];
        const auto it = std::find(notes.begin(), notes.end(), key);
        if (it != notes.end()) {
            notes.erase(it);
        }
        if (type == 0x90 && fluid_midi_event_get_velocity(event) > 0) {
            notes.push_back(key);
        }
    } else if (type == 0xB0 /* CONTROL_CHANGE */ &&
               fluid_midi_event_get_control(event) == 123) {
        channelNotes[static_cast<size_t>(channel)].clear();
    }
}
