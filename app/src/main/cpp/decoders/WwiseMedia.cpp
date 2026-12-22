#include "WwiseMedia.h"

#include "WwiseVorbis.h"

#define SP_LOG_MODULE "WwiseMedia"
#include "../SiliconLog.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace siliconplayer::wwise {
namespace {

// Wwise repurposes the Microsoft ADPCM tag for its own 36-byte-block IMA
// variant and 0x8311 for PTADPCM, so the fmt length is the real discriminator.
constexpr uint16_t kTagPcm = 0x0001;
constexpr uint16_t kTagAdpcm = 0x0002;
constexpr uint16_t kTagFloat = 0x0003;
constexpr uint16_t kTagImaOlder = 0x0069;
constexpr uint16_t kTagExtensible = 0xFFFE;
constexpr uint16_t kTagVorbis = 0xFFFF;
constexpr uint16_t kTagPtAdpcm = 0x8311;

uint16_t readU16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0] | (p[1] << 8));
}

int16_t readS16(const uint8_t* p) {
    return static_cast<int16_t>(static_cast<uint16_t>(p[0] | (p[1] << 8)));
}

uint32_t readU32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

float readF32(const uint8_t* p) {
    const uint32_t raw = readU32(p);
    float value = 0.0f;
    std::memcpy(&value, &raw, sizeof(value));
    return value;
}

int16_t clampS16(int32_t value) {
    if (value > 32767) return 32767;
    if (value < -32768) return -32768;
    return static_cast<int16_t>(value);
}

// Vorbis channel order and the order the engine expects agree for the mono and
// stereo cases; wider beds are folded to stereo with headroom so nothing clips.
void downmixToStereo(const float* in, int channels, float* outLeftRight) {
    if (channels == 6) {
        // ITU-R BS.775-1: FL FR FC LFE BL BR.
        outLeftRight[0] = 0.5f * in[0] + 0.35355339f * in[2] +
                          0.35355339f * in[4] + 0.17677670f * in[3];
        outLeftRight[1] = 0.5f * in[1] + 0.35355339f * in[2] +
                          0.35355339f * in[5] + 0.17677670f * in[3];
        return;
    }
    const float scale = 1.0f / std::sqrt(static_cast<float>((channels + 1) / 2));
    float left = 0.0f;
    float right = 0.0f;
    for (int ch = 0; ch < channels; ++ch) {
        if ((ch & 1) == 0) {
            left += in[ch] * scale;
        } else {
            right += in[ch] * scale;
        }
    }
    outLeftRight[0] = left;
    outLeftRight[1] = right;
}

struct WemLayout {
    const uint8_t* fmt = nullptr;
    size_t fmtSize = 0;
    const uint8_t* vorb = nullptr;
    size_t vorbSize = 0;
    const uint8_t* data = nullptr;
    size_t dataSize = 0;
    uint16_t codecTag = 0;
};

// Wwise chunk sizes are not padded to even boundaries, unlike standard RIFF.
bool parseWem(const uint8_t* data, size_t size, WemLayout* out) {
    if (data == nullptr || size < 12) {
        return false;
    }
    const bool riff = std::memcmp(data, "RIFF", 4) == 0;
    const bool rifx = std::memcmp(data, "RIFX", 4) == 0;
    if ((!riff && !rifx) || std::memcmp(data + 8, "WAVE", 4) != 0) {
        return false;
    }
    if (rifx) {
        // Bank data is little-endian for every platform Wwise ships on PC and
        // Android; big-endian payloads are out of scope.
        LOGW("big-endian RIFX media is not supported");
        return false;
    }

    for (size_t pos = 12; pos + 8 <= size;) {
        const uint32_t chunkSize = readU32(data + pos + 4);
        const size_t body = pos + 8;
        if (body > size) {
            break;
        }
        if (std::memcmp(data + pos, "fmt ", 4) == 0 && chunkSize >= 16 && body + chunkSize <= size) {
            out->fmt = data + body;
            out->fmtSize = chunkSize;
        } else if (std::memcmp(data + pos, "vorb", 4) == 0 && body + chunkSize <= size) {
            out->vorb = data + body;
            out->vorbSize = chunkSize;
        } else if (std::memcmp(data + pos, "data", 4) == 0) {
            // Probes run against a header window, so the payload itself may sit
            // past it; the declared size is still what callers need.
            out->data = data + body;
            out->dataSize = chunkSize;
        }
        pos = body + chunkSize;
    }

    if (out->fmt == nullptr || out->data == nullptr) {
        return false;
    }
    out->codecTag = readU16(out->fmt);
    return true;
}

// Wwise IMA: 36-byte blocks per channel, first sample plus 4-bit deltas.
bool decodeWwiseIma(const uint8_t* data, size_t size, int channels,
                    int sampleRate, int blockAlign, WwiseAudio* out) {
    static const int16_t kStepTable[89] = {
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31,
            34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143,
            157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658,
            724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024,
            3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
            15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    };
    static const int8_t kIndexTable[16] = {
            -1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8
    };

    constexpr int kChannelBlock = 0x24;
    if (channels <= 0 || channels > 2 || blockAlign != kChannelBlock * channels) {
        return false;
    }
    const int samplesPerBlock = 1 + (kChannelBlock - 4) * 2;
    const size_t blocks = size / static_cast<size_t>(blockAlign);
    if (blocks == 0) {
        return false;
    }

    const size_t frames = blocks * static_cast<size_t>(samplesPerBlock);
    out->samples.assign(frames * static_cast<size_t>(channels), 0.0f);
    out->channels = channels;
    out->sampleRate = sampleRate;
    out->bitDepth = 16;

    for (size_t block = 0; block < blocks; ++block) {
        const uint8_t* base = data + block * static_cast<size_t>(blockAlign);
        for (int ch = 0; ch < channels; ++ch) {
            const uint8_t* src = base + static_cast<size_t>(ch) * kChannelBlock;
            int32_t predictor = readS16(src);
            int32_t index = std::min<int32_t>(src[2], 88);

            size_t sample = block * static_cast<size_t>(samplesPerBlock);
            out->samples[sample * channels + ch] = static_cast<float>(predictor) / 32768.0f;
            int produced = 1;

            auto step = [&](uint8_t nibble) {
                const int32_t delta = kStepTable[index];
                int32_t diff = delta >> 3;
                if ((nibble & 1) != 0) diff += delta >> 2;
                if ((nibble & 2) != 0) diff += delta >> 1;
                if ((nibble & 4) != 0) diff += delta;
                predictor += ((nibble & 8) != 0) ? -diff : diff;
                predictor = clampS16(predictor);
                index = std::clamp<int32_t>(index + kIndexTable[nibble & 15], 0, 88);
                if (produced < samplesPerBlock) {
                    out->samples[(sample + static_cast<size_t>(produced)) * channels + ch] =
                            static_cast<float>(predictor) / 32768.0f;
                    ++produced;
                }
            };

            for (size_t byte = 4; byte < static_cast<size_t>(kChannelBlock); ++byte) {
                step(static_cast<uint8_t>(src[byte] & 0x0f));
                step(static_cast<uint8_t>((src[byte] >> 4) & 0x0f));
            }
        }
    }
    return true;
}

// Wwise PTADPCM (tag 0x8311): externally interleaved per-channel frames.
bool decodeWwisePtAdpcm(const uint8_t* data, size_t size, int channels,
                        int sampleRate, int blockAlign, WwiseAudio* out) {
    static const int16_t kTable[16][16][2] = {
            {{-14, 2}, {-10, 2}, {-7, 1}, {-5, 1}, {-3, 0}, {-2, 0}, {-1, 0}, {0, 0},
             {0, 0}, {1, 0}, {2, 0}, {3, 0}, {5, 1}, {7, 1}, {10, 2}, {14, 2}},
            {{-28, 3}, {-20, 3}, {-14, 2}, {-10, 2}, {-7, 1}, {-5, 1}, {-3, 1}, {-1, 0},
             {1, 0}, {3, 1}, {5, 1}, {7, 1}, {10, 2}, {14, 2}, {20, 3}, {28, 3}},
            {{-56, 4}, {-40, 4}, {-28, 3}, {-20, 3}, {-14, 2}, {-10, 2}, {-6, 2}, {-2, 1},
             {2, 1}, {6, 2}, {10, 2}, {14, 2}, {20, 3}, {28, 3}, {40, 4}, {56, 4}},
            {{-112, 5}, {-80, 5}, {-56, 4}, {-40, 4}, {-28, 3}, {-20, 3}, {-12, 3}, {-4, 2},
             {4, 2}, {12, 3}, {20, 3}, {28, 3}, {40, 4}, {56, 4}, {80, 5}, {112, 5}},
            {{-224, 6}, {-160, 6}, {-112, 5}, {-80, 5}, {-56, 4}, {-40, 4}, {-24, 4}, {-8, 3},
             {8, 3}, {24, 4}, {40, 4}, {56, 4}, {80, 5}, {112, 5}, {160, 6}, {224, 6}},
            {{-448, 7}, {-320, 7}, {-224, 6}, {-160, 6}, {-112, 5}, {-80, 5}, {-48, 5}, {-16, 4},
             {16, 4}, {48, 5}, {80, 5}, {112, 5}, {160, 6}, {224, 6}, {320, 7}, {448, 7}},
            {{-896, 8}, {-640, 8}, {-448, 7}, {-320, 7}, {-224, 6}, {-160, 6}, {-96, 6}, {-32, 5},
             {32, 5}, {96, 6}, {160, 6}, {224, 6}, {320, 7}, {448, 7}, {640, 8}, {896, 8}},
            {{-1792, 9}, {-1280, 9}, {-896, 8}, {-640, 8}, {-448, 7}, {-320, 7}, {-192, 7}, {-64, 6},
             {64, 6}, {192, 7}, {320, 7}, {448, 7}, {640, 8}, {896, 8}, {1280, 9}, {1792, 9}},
            {{-3584, 10}, {-2560, 10}, {-1792, 9}, {-1280, 9}, {-896, 8}, {-640, 8}, {-384, 8}, {-128, 7},
             {128, 7}, {384, 8}, {640, 8}, {896, 8}, {1280, 9}, {1792, 9}, {2560, 10}, {3584, 10}},
            {{-7168, 11}, {-5120, 11}, {-3584, 10}, {-2560, 10}, {-1792, 9}, {-1280, 9}, {-768, 9}, {-256, 8},
             {256, 8}, {768, 9}, {1280, 9}, {1792, 9}, {2560, 10}, {3584, 10}, {5120, 11}, {7168, 11}},
            {{-14336, 11}, {-10240, 11}, {-7168, 11}, {-5120, 11}, {-3584, 10}, {-2560, 10}, {-1536, 10}, {-512, 9},
             {512, 9}, {1536, 10}, {2560, 10}, {3584, 10}, {5120, 11}, {7168, 11}, {10240, 11}, {14336, 11}},
            {{-28672, 11}, {-20480, 11}, {-14336, 11}, {-10240, 11}, {-7168, 11}, {-5120, 11}, {-3072, 11}, {-1024, 10},
             {1024, 10}, {3072, 11}, {5120, 11}, {7168, 11}, {10240, 11}, {14336, 11}, {20480, 11}, {28672, 11}},
            {{0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0},
             {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}},
            {{0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0},
             {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}},
            {{0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0},
             {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}},
            {{0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0},
             {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}, {0, 0}}
    };

    if (channels <= 0 || channels > 2 || blockAlign < channels * 6 || (blockAlign % channels) != 0) {
        return false;
    }
    const size_t frameSize = static_cast<size_t>(blockAlign) / static_cast<size_t>(channels);
    if (frameSize < 6 || frameSize > 0x104) {
        return false;
    }
    const size_t framesPerChannel = size / static_cast<size_t>(blockAlign);
    if (framesPerChannel == 0) {
        return false;
    }

    const size_t samplesPerFrame = 2 + (frameSize - 5) * 2;
    const size_t totalFrames = framesPerChannel * samplesPerFrame;
    out->samples.assign(totalFrames * static_cast<size_t>(channels), 0.0f);
    out->channels = channels;
    out->sampleRate = sampleRate;
    out->bitDepth = 16;

    for (size_t frame = 0; frame < framesPerChannel; ++frame) {
        for (int ch = 0; ch < channels; ++ch) {
            const uint8_t* src = data + frame * static_cast<size_t>(blockAlign) +
                                 static_cast<size_t>(ch) * frameSize;
            int32_t hist2 = readS16(src);
            int32_t hist1 = readS16(src + 2);
            int32_t index = std::min<int32_t>(src[4], 12);

            const size_t base = (frame * samplesPerFrame) * static_cast<size_t>(channels) +
                                static_cast<size_t>(ch);
            out->samples[base] = static_cast<float>(hist2) / 32768.0f;
            out->samples[base + channels] = static_cast<float>(hist1) / 32768.0f;

            for (size_t i = 0; i < samplesPerFrame - 2; ++i) {
                const uint8_t packed = src[5 + i / 2];
                const int32_t nibble = (i & 1) != 0 ? ((packed >> 4) & 0x0f) : (packed & 0x0f);
                const int32_t delta = kTable[index][nibble][0];
                index = kTable[index][nibble][1];
                const int32_t sample = clampS16(delta + 2 * hist1 - hist2);
                out->samples[base + (i + 2) * static_cast<size_t>(channels)] =
                        static_cast<float>(sample) / 32768.0f;
                hist2 = hist1;
                hist1 = sample;
            }
        }
    }
    return true;
}

// Raw PCM (tags 0x0001 / 0xFFFE): Wwise stores it little-endian, 8/16/24-bit or
// 32-bit float, and only ever as interleaved data.
bool decodePcm(const uint8_t* data, size_t size, int channels, int sampleRate,
               int bits, bool isFloat, WwiseAudio* out) {
    if (channels <= 0 || channels > 8 || bits < 8) {
        return false;
    }
    if (!(bits == 8 || bits == 16 || bits == 24 || (isFloat && bits == 32))) {
        return false;
    }

    const size_t bytesPerSample = static_cast<size_t>(bits) / 8;
    const size_t frameBytes = bytesPerSample * static_cast<size_t>(channels);
    const size_t frames = size / frameBytes;
    if (frames == 0) {
        return false;
    }

    const int outChannels = channels > 2 ? 2 : channels;
    out->samples.assign(frames * static_cast<size_t>(outChannels), 0.0f);
    out->channels = outChannels;
    out->sampleRate = sampleRate;
    out->bitDepth = bits;

    auto readSample = [&](size_t index) -> float {
        const uint8_t* src = data + index * bytesPerSample;
        if (isFloat && bits == 32) {
            return readF32(src);
        }
        if (bits == 16) {
            return static_cast<float>(readS16(src)) / 32768.0f;
        }
        if (bits == 24) {
            const int32_t value = (static_cast<int32_t>(src[2]) << 16) |
                                  (static_cast<int32_t>(src[1]) << 8) |
                                  static_cast<int32_t>(src[0]);
            return static_cast<float>((value << 8) >> 8) / 8388608.0f;
        }
        return (static_cast<float>(src[0]) - 128.0f) / 128.0f;
    };

    if (channels > 2) {
        float frame[8] = {};
        for (size_t i = 0; i < frames; ++i) {
            for (int ch = 0; ch < channels; ++ch) {
                frame[ch] = readSample(i * static_cast<size_t>(channels) + static_cast<size_t>(ch));
            }
            downmixToStereo(frame, channels, &out->samples[i * 2]);
        }
        return true;
    }

    const size_t total = frames * static_cast<size_t>(channels);
    for (size_t i = 0; i < total; ++i) {
        out->samples[i] = readSample(i);
    }
    return true;
}

bool decodeLayout(const WemLayout& layout, WwiseAudio* out) {
    const int channels = readU16(layout.fmt + 2);
    const int sampleRate = static_cast<int>(readU32(layout.fmt + 4));
    const int blockAlign = readU16(layout.fmt + 12);
    const int bits = readU16(layout.fmt + 14);
    if (channels <= 0 || channels > 8 || sampleRate <= 0) {
        return false;
    }

    switch (layout.codecTag) {
        case kTagVorbis:
            out->codecName = "Wwise Vorbis";
            break;
        case kTagPcm:
        case kTagExtensible:
            out->codecName = "PCM";
            break;
        case kTagFloat:
            out->codecName = "PCM Float";
            break;
        case kTagAdpcm:
        case kTagImaOlder:
            out->codecName = "Wwise IMA ADPCM";
            break;
        case kTagPtAdpcm:
            out->codecName = "Wwise PTADPCM";
            break;
        default:
            break;
    }

    bool ok = false;
    switch (layout.codecTag) {
        case kTagVorbis: {
            WwiseVorbisResult decoded;
            ok = decodeWwiseVorbis(layout.fmt, layout.fmtSize,
                                   layout.vorb, layout.vorbSize,
                                   layout.data, layout.dataSize, &decoded);
            if (ok) {
                out->samples = std::move(decoded.samples);
                out->channels = decoded.channels;
                out->sampleRate = decoded.sampleRate;
                out->bitDepth = decoded.bitDepth;
            }
            break;
        }
        case kTagPcm:
        case kTagExtensible:
            ok = decodePcm(layout.data, layout.dataSize, channels, sampleRate, bits, false, out);
            break;
        case kTagFloat:
            ok = decodePcm(layout.data, layout.dataSize, channels, sampleRate, bits, true, out);
            break;
        case kTagAdpcm:
        case kTagImaOlder:
            ok = decodeWwiseIma(layout.data, layout.dataSize, channels, sampleRate, blockAlign, out);
            break;
        case kTagPtAdpcm:
            ok = decodeWwisePtAdpcm(layout.data, layout.dataSize, channels, sampleRate, blockAlign, out);
            break;
        default:
            LOGW("unsupported Wwise codec tag 0x%04x", layout.codecTag);
            break;
    }

    if (!ok) {
        return false;
    }
    out->frames = static_cast<int64_t>(out->samples.size() / static_cast<size_t>(out->channels));
    return true;
}

// Appends a RIFF/WAVE header for `payloadBytes` of `fmt`-described audio.
void appendWavHeader(std::vector<uint8_t>* out, const uint8_t* fmt, size_t fmtSize,
                     size_t payloadBytes) {
    auto appendU32 = [out](uint32_t v) {
        for (int i = 0; i < 4; ++i) {
            out->push_back(static_cast<uint8_t>((v >> (8 * i)) & 0xff));
        }
    };

    const size_t fmtPadded = fmtSize + (fmtSize & 1);
    const uint32_t riffSize = static_cast<uint32_t>(4 + 8 + fmtPadded + 8 + payloadBytes);
    out->insert(out->end(), {'R', 'I', 'F', 'F'});
    appendU32(riffSize);
    out->insert(out->end(), {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
    appendU32(static_cast<uint32_t>(fmtSize));
    out->insert(out->end(), fmt, fmt + fmtSize);
    if ((fmtSize & 1) != 0) {
        out->push_back(0);
    }
    out->insert(out->end(), {'d', 'a', 't', 'a'});
    appendU32(static_cast<uint32_t>(payloadBytes));
}

} // namespace

bool looksLikeWem(const uint8_t* data, size_t size) {
    if (data == nullptr || size < 12) {
        return false;
    }
    return std::memcmp(data, "RIFF", 4) == 0 && std::memcmp(data + 8, "WAVE", 4) == 0;
}

bool probeWem(const uint8_t* data, size_t size, WwiseMediaInfo* out) {
    WemLayout layout;
    if (out == nullptr || !parseWem(data, size, &layout)) {
        return false;
    }
    out->channels = readU16(layout.fmt + 2);
    out->sampleRate = static_cast<int>(readU32(layout.fmt + 4));
    out->bitDepth = readU16(layout.fmt + 14);
    if (out->bitDepth == 0) {
        out->bitDepth = 16;
    }
    out->dataBytes = static_cast<int64_t>(layout.dataSize);
    out->variableBitrate = layout.codecTag == kTagVorbis;

    if (layout.codecTag == kTagVorbis) {
        out->codecName = "Wwise Vorbis";
        // The sample count lives in the fmt extension; it is authoritative and
        // saves decoding the whole stream just to report a duration.
        const uint8_t* body = layout.vorb != nullptr && layout.vorbSize >= 0x2a
                              ? layout.vorb : layout.fmt + 0x18;
        const size_t bodySize = layout.vorb != nullptr && layout.vorbSize >= 0x2a
                                ? layout.vorbSize : (layout.fmtSize > 0x18 ? layout.fmtSize - 0x18 : 0);
        out->frames = bodySize >= 0x04 ? static_cast<int64_t>(readU32(body)) : 0;
        return true;
    }

    if (layout.codecTag == kTagPtAdpcm || layout.codecTag == kTagAdpcm || layout.codecTag == kTagImaOlder) {
        out->codecName = layout.codecTag == kTagPtAdpcm ? "Wwise PTADPCM" : "Wwise IMA ADPCM";
        out->frames = 0;  // only the decoder can size a block-coded stream
        return true;
    }

    out->codecName = layout.codecTag == kTagFloat ? "PCM Float" : "PCM";
    const int blockAlign = readU16(layout.fmt + 12);
    if (blockAlign > 0) {
        out->frames = static_cast<int64_t>(layout.dataSize / static_cast<size_t>(blockAlign));
    }
    return true;
}

bool decodeWem(const uint8_t* data, size_t size, WwiseAudio* out) {
    WemLayout layout;
    if (out == nullptr || !parseWem(data, size, &layout)) {
        return false;
    }
    const size_t payloadOffset = static_cast<size_t>(layout.data - data);
    if (payloadOffset + layout.dataSize > size) {
        LOGW("truncated Wwise media (need %zu bytes, have %zu)", payloadOffset + layout.dataSize, size);
        return false;
    }
    *out = WwiseAudio();
    if (!decodeLayout(layout, out)) {
        LOGW("failed to decode Wwise media (tag 0x%04x)", layout.codecTag);
        return false;
    }
    return true;
}

// A bare stream starts with a fmt chunk body: a known codec tag, sane channel
// count and sample rate. Anything else is not media.
bool wrapBareMedia(const uint8_t* data, size_t size, std::vector<uint8_t>* outRiff) {
    constexpr size_t kFmtSize = 0x18;
    if (data == nullptr || outRiff == nullptr || size < kFmtSize) {
        return false;
    }
    outRiff->clear();

    const uint16_t codecTag = readU16(data);
    const int channels = readU16(data + 2);
    const uint32_t sampleRate = readU32(data + 4);
    const bool knownTag = codecTag == kTagPcm || codecTag == kTagAdpcm || codecTag == kTagFloat ||
                          codecTag == kTagImaOlder || codecTag == kTagExtensible ||
                          codecTag == kTagVorbis || codecTag == kTagPtAdpcm;
    if (!knownTag || channels == 0 || channels > 8 || sampleRate == 0 || sampleRate > 384000) {
        return false;
    }

    appendWavHeader(outRiff, data, kFmtSize, size - kFmtSize);
    outRiff->insert(outRiff->end(), data + kFmtSize, data + size);
    return true;
}

std::string describeContainer(const uint8_t* data, size_t size) {
    if (data == nullptr || size < 8) {
        return {};
    }
    if (std::memcmp(data, "AKPK", 4) == 0) {
        return "Wwise File Package";
    }
    if (std::memcmp(data, "RIFF", 4) == 0 && size >= 12 && std::memcmp(data + 8, "WAVE", 4) == 0) {
        return "Wwise Media";
    }
    // A bank opens with BKHD; the version and id follow the chunk size and the
    // next chunk is the object table.
    if (std::memcmp(data, "BKHD", 4) == 0) {
        return "Wwise SoundBank";
    }
    return {};
}

namespace {

// Counts the objects in a HIRC table that can own audio: Sound (0x02) and
// MusicTrack (0x0b). Only each object's type and length are read, so a bank of
// any size costs a handful of small reads.
bool hircHasAudioObjects(WwiseReadFn read, void* context, uint64_t hircPos, uint64_t hircSize) {
    uint8_t header[5];
    if (!read(context, hircPos, header, 4)) {
        return false;
    }
    const uint32_t objects = readU32(header);
    uint64_t pos = hircPos + 4;
    for (uint32_t i = 0; i < objects && pos + 5 <= hircPos + hircSize; ++i) {
        if (!read(context, pos, header, sizeof(header))) {
            return false;
        }
        const uint8_t type = header[0];
        if (type == 0x02 || type == 0x0b) {
            return true;
        }
        pos += 5u + readU32(header + 1);
    }
    return false;
}

} // namespace

bool listContainerMedia(WwiseReadFn read, void* context, uint64_t fileSize,
                        std::vector<WwiseMediaEntry>* out,
                        WwiseContainerInfo* info) {
    if (read == nullptr || out == nullptr || fileSize < 16) {
        return false;
    }
    out->clear();

    auto readAt = [&](uint64_t offset, void* buffer, size_t bytes) {
        return read(context, offset, buffer, bytes);
    };
    auto readU32At = [&](uint64_t offset, uint32_t* value) {
        uint8_t raw[4];
        if (!readAt(offset, raw, sizeof(raw))) {
            return false;
        }
        *value = readU32(raw);
        return true;
    };

    uint8_t head[24];
    const size_t headBytes = static_cast<size_t>(std::min<uint64_t>(sizeof(head), fileSize));
    if (!readAt(0, head, headBytes)) {
        return false;
    }

    // AKPK package: a language blob, then a bank table and a streamed-media
    // table whose entries address 2 KiB blocks.
    if (headBytes >= 20 && std::memcmp(head, "AKPK", 4) == 0) {
        const uint32_t headerLength = readU32(head + 4);
        const uint32_t languagesLength = readU32(head + 12);
        const uint32_t banksLength = readU32(head + 16);
        const uint32_t streamsLength = headBytes >= 24 ? readU32(head + 20) : 0;
        if (headerLength > fileSize) {
            return false;
        }

        size_t pos = 24;
        if (headerLength != languagesLength + banksLength + streamsLength + 16) {
            pos += 4;  // newer packages add an externals table length
        }
        pos += languagesLength;

        auto readTable = [&](uint64_t tablePos, uint64_t tableLength) {
            uint32_t count = 0;
            if (!readU32At(tablePos, &count)) {
                return;
            }
            constexpr uint32_t kEntrySize = 20;
            const uint64_t fitted = (tableLength >= 4 ? tableLength - 4 : 0) / kEntrySize;
            const uint64_t usable = std::min<uint64_t>(count, fitted);
            std::vector<uint8_t> entries(static_cast<size_t>(usable) * kEntrySize);
            if (usable == 0 || !readAt(tablePos + 4, entries.data(), entries.size())) {
                return;
            }
            for (uint64_t i = 0; i < usable; ++i) {
                const uint8_t* entry = entries.data() + static_cast<size_t>(i) * kEntrySize;
                WwiseMediaEntry media;
                media.sourceId = readU32(entry);
                const uint32_t blockSize = readU32(entry + 4);
                media.size = readU32(entry + 8);
                const uint32_t startBlock = readU32(entry + 12);
                media.offset = static_cast<uint64_t>(blockSize) * startBlock;
                if (media.size == 0 || media.offset + media.size > fileSize) {
                    continue;
                }
                out->push_back(media);
            }
        };

        readTable(pos, banksLength);
        readTable(pos + banksLength, streamsLength);
        return !out->empty();
    }

    // SoundBank: DIDX entries address offsets inside the DATA chunk. Wwise chunk
    // sizes are not padded to even boundaries.
    uint64_t didxPos = 0;
    uint64_t didxSize = 0;
    uint64_t dataPos = 0;
    uint64_t dataSize = 0;
    for (uint64_t pos = 0; pos + 8 <= fileSize;) {
        uint8_t chunk[8];
        if (!readAt(pos, chunk, sizeof(chunk))) {
            break;
        }
        const uint32_t chunkSize = readU32(chunk + 4);
        const uint64_t body = pos + 8;
        if (body + chunkSize > fileSize) {
            break;
        }
        if (std::memcmp(chunk, "DIDX", 4) == 0) {
            didxPos = body;
            didxSize = chunkSize;
        } else if (std::memcmp(chunk, "DATA", 4) == 0) {
            dataPos = body;
            dataSize = chunkSize;
        } else if (info != nullptr && std::memcmp(chunk, "HIRC", 4) == 0) {
            info->hasAudioObjects = hircHasAudioObjects(read, context, body, chunkSize);
        }
        pos = body + chunkSize;
    }
    if (didxSize == 0 || dataSize == 0) {
        return false;
    }

    const uint64_t count = didxSize / 12;
    std::vector<uint8_t> entries(static_cast<size_t>(count) * 12);
    if (count == 0 || !readAt(didxPos, entries.data(), entries.size())) {
        return false;
    }
    for (uint64_t i = 0; i < count; ++i) {
        const uint8_t* entry = entries.data() + static_cast<size_t>(i) * 12;
        WwiseMediaEntry media;
        media.sourceId = readU32(entry);
        const uint32_t offset = readU32(entry + 4);
        media.size = readU32(entry + 8);
        if (media.size == 0 || static_cast<uint64_t>(offset) + media.size > dataSize) {
            continue;
        }
        media.offset = dataPos + offset;
        out->push_back(media);
    }
    return !out->empty();
}

namespace {

// Adapter so resident buffers share one implementation with random access.
bool readFromBuffer(void* context, uint64_t offset, void* buffer, size_t bytes) {
    const auto* view = static_cast<const std::pair<const uint8_t*, size_t>*>(context);
    if (offset + bytes > view->second) {
        return false;
    }
    std::memcpy(buffer, view->first + offset, bytes);
    return true;
}

} // namespace

bool listContainerMedia(const uint8_t* data, size_t size, std::vector<WwiseMediaEntry>* out) {
    if (data == nullptr) {
        return false;
    }
    const std::pair<const uint8_t*, size_t> view{data, size};
    return listContainerMedia(&readFromBuffer, const_cast<void*>(static_cast<const void*>(&view)),
                             size, out);
}

bool extractContainerMedia(const uint8_t* data, size_t size,
                           const WwiseMediaEntry& entry,
                           std::vector<uint8_t>* outRiff) {
    if (data == nullptr || outRiff == nullptr || entry.offset + entry.size > size) {
        return false;
    }
    outRiff->clear();

    const uint8_t* payload = data + entry.offset;
    if (WemLayout existing; parseWem(payload, static_cast<size_t>(entry.size), &existing)) {
        outRiff->assign(payload, payload + entry.size);
        return true;
    }

    return wrapBareMedia(payload, static_cast<size_t>(entry.size), outRiff);
}

} // namespace siliconplayer::wwise
