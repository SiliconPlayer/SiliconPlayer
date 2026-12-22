#ifndef SILICONPLAYER_WWISEVORBIS_H
#define SILICONPLAYER_WWISEVORBIS_H

#include <cstdint>
#include <string>
#include <vector>

// Wwise Vorbis is a stripped Vorbis stream: the setup header keeps only
// codebook ids (the tables live in an external codebook blob), each packet
// drops its Vorbis header and instead leads with the mode number, and the
// window flags move into the packet. Rebuilding a canonical setup header and
// re-inserting those header bits lets libavcodec's stock Vorbis decoder take
// the stream.
//
// Ported from ww2ogg by Adam Gashlin (Xiph.Org / Adam Gashlin,
// BSD-3-Clause); the codebook tables are Xiph.Org aoTuV 6.03 data.
namespace siliconplayer::wwise {

struct WwiseVorbisResult {
    std::vector<float> samples;  // interleaved
    int channels = 0;
    int sampleRate = 0;
    int bitDepth = 16;
};

// Decodes a RIFF "fmt " chunk of tag 0xFFFF plus the packet payload it points
// into. `vorb` is the "vorb" chunk payload when present, else null.
bool decodeWwiseVorbis(const uint8_t* fmt, size_t fmtSize,
                       const uint8_t* vorb, size_t vorbSize,
                       const uint8_t* wdata, size_t wdataSize,
                       WwiseVorbisResult* out);

} // namespace siliconplayer::wwise

#endif // SILICONPLAYER_WWISEVORBIS_H
