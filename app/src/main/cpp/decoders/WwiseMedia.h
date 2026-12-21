#ifndef SILICONPLAYER_WWISEMEDIA_H
#define SILICONPLAYER_WWISEMEDIA_H

#include <cstdint>
#include <string>
#include <vector>

// Wwise container and codec support shared by the Wwise decoder.
//
// A .wem is a RIFF file whose fmt tag picks the codec: plain PCM, Wwise IMA or
// PTADPCM, or the proprietary 0xFFFF "Wwise Vorbis" variant that keeps its
// setup header stripped and its packets headerless. A .bnk embeds those media
// in a DIDX/DATA pair, and a .pck (AKPK) embeds whole banks or bare streamed
// media. Everything here turns any of those into interleaved float PCM.
namespace siliconplayer::wwise {

struct WwiseAudio {
    std::vector<float> samples;  // interleaved
    int channels = 0;
    int sampleRate = 0;
    int64_t frames = 0;
    int bitDepth = 16;
    std::string codecName;
};

struct WwiseMediaInfo {
    int channels = 0;
    int sampleRate = 0;
    int64_t frames = 0;
    int bitDepth = 16;
    // Size of the compressed payload (the data chunk), which is what the
    // bitrate is derived from; the file around it carries headers and indexes.
    int64_t dataBytes = 0;
    // Vorbis and the block codecs vary their frame payloads, so their stream
    // bitrate is an average rather than a constant.
    bool variableBitrate = false;
    std::string codecName;
};

// True when the bytes carry a Wwise RIFF signature (RIFF or RIFX + WAVE).
bool looksLikeWem(const uint8_t* data, size_t size);

// Reads the fmt/data chunks of a .wem and reports its stream layout.
bool probeWem(const uint8_t* data, size_t size, WwiseMediaInfo* out);

// Decodes a whole .wem into PCM.
bool decodeWem(const uint8_t* data, size_t size, WwiseAudio* out);

// Lists the embedded media of a .bnk (DIDX/DATA) or .pck (AKPK) in stored
// order. A media entry hands back a synthetic RIFF for banks and packages that
// store bare streamed media instead of a WAVE payload.
struct WwiseMediaEntry {
    uint32_t sourceId = 0;
    uint64_t offset = 0;   // absolute, already resolved
    uint64_t size = 0;
};

// Random-access reader so containers can be indexed without loading them.
using WwiseReadFn = bool (*)(void* context, uint64_t offset, void* buffer, size_t bytes);

// Per-container facts a bank reveals while it is being indexed.
struct WwiseContainerInfo {
    // True when the bank's HIRC table holds Sound or MusicTrack objects, i.e.
    // when it can own audio rather than just describe settings.
    bool hasAudioObjects = false;
};

// Indexes the media of a container through `read`. Only chunk headers and index
// tables are read, never the media payloads, so a 100 MB bank costs a few KB.
// `info` may be null.
bool listContainerMedia(WwiseReadFn read, void* context, uint64_t fileSize,
                        std::vector<WwiseMediaEntry>* out,
                        WwiseContainerInfo* info = nullptr);

// Same over a fully resident buffer.
bool listContainerMedia(const uint8_t* data, size_t size, std::vector<WwiseMediaEntry>* out);

// Materialises one container entry as a RIFF/WAVE buffer, building a WAVE
// header for streamed entries that store the codec fmt inline.
bool extractContainerMedia(const uint8_t* data, size_t size,
                           const WwiseMediaEntry& entry,
                           std::vector<uint8_t>* outRiff);

// Wraps a bare Wwise stream (a fmt chunk body followed by packets or samples)
// in a RIFF/WAVE header so the normal decode path can read it.
bool wrapBareMedia(const uint8_t* data, size_t size, std::vector<uint8_t>* outRiff);

// Name of the container that would handle the file, for the format label.
std::string describeContainer(const uint8_t* data, size_t size);

} // namespace siliconplayer::wwise

#endif // SILICONPLAYER_WWISEMEDIA_H
