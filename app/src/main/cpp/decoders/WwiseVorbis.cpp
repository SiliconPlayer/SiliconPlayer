#include "WwiseVorbis.h"

#include "WwiseCodebooks.h"

#define SP_LOG_MODULE "WwiseVorbis"
#include "../SiliconLog.h"

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <utility>
#include <vector>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavutil/channel_layout.h>
#include <libavutil/samplefmt.h>
}

namespace siliconplayer::wwise {
namespace {

// Bits are stored least-significant-first throughout Wwise, so every field is
// read and rewritten through these two helpers.
class BitReader {
public:
    BitReader(const uint8_t* data, size_t size) : data_(data), size_(size) {}

    uint32_t read(uint32_t bits) {
        uint32_t value = 0;
        for (uint32_t i = 0; i < bits; ++i) {
            const size_t byteIndex = bitPos_ >> 3;
            if (byteIndex >= size_) {
                overrun_ = true;
                return value;
            }
            value |= static_cast<uint32_t>((data_[byteIndex] >> (bitPos_ & 7u)) & 1u) << i;
            ++bitPos_;
        }
        return value;
    }

    bool overrun() const { return overrun_; }

private:
    const uint8_t* data_ = nullptr;
    size_t size_ = 0;
    size_t bitPos_ = 0;
    bool overrun_ = false;
};

class BitWriter {
public:
    void write(uint32_t value, uint32_t bits) {
        for (uint32_t i = 0; i < bits; ++i) {
            const size_t byteIndex = bitPos_ >> 3;
            if (byteIndex >= bytes_.size()) {
                bytes_.resize(byteIndex + 1, 0);
            }
            if ((value >> i) & 1u) {
                bytes_[byteIndex] |= static_cast<uint8_t>(1u << (bitPos_ & 7u));
            }
            ++bitPos_;
        }
    }

    // Whole bytes only; the trailing partial byte is zero padded.
    std::vector<uint8_t> take() {
        bytes_.resize((bitPos_ + 7) >> 3, 0);
        return std::move(bytes_);
    }

private:
    std::vector<uint8_t> bytes_;
    size_t bitPos_ = 0;
};

uint32_t readU32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

uint32_t ilog(uint32_t value) {
    uint32_t bits = 0;
    while (value > 0) {
        ++bits;
        value >>= 1;
    }
    return bits;
}

// Largest r with (r + 1)^dimensions <= entries, the type-1 codebook lookup size.
uint32_t lookup1Values(uint32_t entries, uint32_t dimensions) {
    if (dimensions == 0) {
        return 0;
    }
    uint32_t r = 1;
    for (;;) {
        uint64_t power = 1;
        for (uint32_t i = 0; i < dimensions; ++i) {
            power *= static_cast<uint64_t>(r + 1);
            if (power > entries) {
                return r;
            }
        }
        ++r;
    }
}

// The external codebook blob is a packed region followed by a trailing u32
// offset table; codebook i spans [offset[i], offset[i + 1]).
struct CodebookLibrary {
    const uint8_t* data = nullptr;
    uint32_t count = 0;
    uint32_t offsetTable = 0;
    bool ready = false;

    bool load(const uint8_t* blob, size_t blobSize) {
        if (blob == nullptr || blobSize < 8) {
            return false;
        }
        const uint32_t table = readU32(blob + blobSize - 4);
        if (table >= blobSize - 4 || ((blobSize - table) & 3u) != 0) {
            return false;
        }
        data = blob;
        offsetTable = table;
        count = static_cast<uint32_t>((blobSize - table) / 4 - 1);
        ready = true;
        return true;
    }
};

const CodebookLibrary& codebooks() {
    static const CodebookLibrary library = [] {
        CodebookLibrary loaded;
        loaded.load(kPackedCodebooksAoTuV603, sizeof(kPackedCodebooksAoTuV603));
        return loaded;
    }();
    return library;
}

// Expands one packed codebook into its canonical Vorbis form.
bool unpackCodebook(uint16_t id, BitWriter& out) {
    const CodebookLibrary& library = codebooks();
    if (!library.ready || id >= library.count) {
        return false;
    }

    const uint32_t offset = readU32(library.data + library.offsetTable + static_cast<size_t>(id) * 4);
    const uint32_t next = readU32(library.data + library.offsetTable + static_cast<size_t>(id + 1) * 4);
    if (offset >= next || next > library.offsetTable) {
        return false;
    }

    BitReader in(library.data + offset, next - offset);
    const uint32_t dimensions = in.read(4);
    const uint32_t entries = in.read(14);

    out.write(0x564342u, 24);
    out.write(dimensions, 16);
    out.write(entries, 24);

    const uint32_t ordered = in.read(1);
    out.write(ordered, 1);

    if (ordered) {
        out.write(in.read(5), 5);
        uint32_t current = 0;
        while (current < entries) {
            const uint32_t bits = ilog(entries - current);
            const uint32_t run = in.read(bits);
            out.write(run, bits);
            current += run;
        }
    } else {
        const uint32_t lengthBits = in.read(3);
        const uint32_t sparse = in.read(1);
        out.write(sparse, 1);
        for (uint32_t entry = 0; entry < entries; ++entry) {
            const uint32_t present = sparse != 0 ? in.read(1) : 1u;
            if (sparse != 0) {
                out.write(present, 1);
            }
            if (present != 0) {
                out.write(in.read(lengthBits), 5);
            }
        }
    }

    const uint32_t lookupType = in.read(1);
    out.write(lookupType, 4);

    if (lookupType == 1) {
        out.write(in.read(32), 32);  // minimum value
        out.write(in.read(32), 32);  // maximum value
        const uint32_t valueBits = in.read(4);
        out.write(valueBits, 4);
        out.write(in.read(1), 1);    // sequence flag
        const uint32_t values = lookup1Values(entries, dimensions);
        for (uint32_t i = 0; i < values; ++i) {
            out.write(in.read(valueBits + 1), valueBits + 1);
        }
    }

    return !in.overrun();
}

// Rebuilds the stripped setup header and collects the per-mode block flags that
// decide whether a packet carries window information.
bool rebuildSetup(const uint8_t* setup, size_t setupSize,
                  uint16_t channels,
                  BitWriter& out,
                  uint8_t* outModeBits,
                  uint8_t* outModeBlockFlags,
                  uint32_t* outModeCount) {
    BitReader in(setup, setupSize);

    const uint32_t bookCount = in.read(8) + 1;
    if (bookCount > 256) {
        return false;
    }
    out.write(bookCount - 1, 8);
    for (uint32_t i = 0; i < bookCount; ++i) {
        if (!unpackCodebook(static_cast<uint16_t>(in.read(10)), out)) {
            return false;
        }
    }

    // One placeholder time-domain transform; Wwise keeps none.
    out.write(0, 6);
    out.write(0, 16);

    const uint32_t floorCount = in.read(6) + 1;
    out.write(floorCount - 1, 6);
    for (uint32_t i = 0; i < floorCount; ++i) {
        out.write(1, 16);  // floor type 1
        const uint32_t partitions = in.read(5);
        out.write(partitions, 5);

        uint8_t classes[32] = {};
        int maxClass = -1;
        for (uint32_t j = 0; j < partitions && j < 32; ++j) {
            const uint32_t cls = in.read(4);
            classes[j] = static_cast<uint8_t>(cls);
            maxClass = std::max(maxClass, static_cast<int>(cls));
            out.write(cls, 4);
        }

        uint8_t dims[16] = {};
        for (int cls = 0; cls <= maxClass && cls < 16; ++cls) {
            const uint32_t dim = in.read(3);
            const uint32_t subclasses = in.read(2);
            dims[cls] = static_cast<uint8_t>(dim + 1);
            out.write(dim, 3);
            out.write(subclasses, 2);
            if (subclasses > 0) {
                out.write(in.read(8), 8);  // masterbook
            }
            for (uint32_t s = 0; s < (1u << subclasses); ++s) {
                out.write(in.read(8), 8);  // subclass books
            }
        }

        out.write(in.read(2), 2);  // multiplier
        const uint32_t rangeBits = in.read(4);
        out.write(rangeBits, 4);
        for (uint32_t j = 0; j < partitions && j < 32; ++j) {
            for (uint32_t k = 0; k < dims[classes[j]]; ++k) {
                out.write(in.read(rangeBits), rangeBits);
            }
        }
    }

    const uint32_t residueCount = in.read(6) + 1;
    out.write(residueCount - 1, 6);
    for (uint32_t i = 0; i < residueCount; ++i) {
        out.write(in.read(2), 16);   // residue type
        out.write(in.read(24), 24);  // begin
        out.write(in.read(24), 24);  // end
        out.write(in.read(24), 24);  // partition size
        const uint32_t classifications = in.read(6) + 1;
        out.write(classifications - 1, 6);
        out.write(in.read(8), 8);    // classbook

        uint8_t cascade[64] = {};
        for (uint32_t c = 0; c < classifications && c < 64; ++c) {
            const uint32_t low = in.read(3);
            const uint32_t hasHigh = in.read(1);
            const uint32_t high = hasHigh != 0 ? in.read(5) : 0;
            cascade[c] = static_cast<uint8_t>((high << 3) | low);
            out.write(low, 3);
            out.write(hasHigh, 1);
            if (hasHigh != 0) {
                out.write(high, 5);
            }
        }
        for (uint32_t c = 0; c < classifications && c < 64; ++c) {
            for (uint32_t bit = 0; bit < 8; ++bit) {
                if ((cascade[c] & (1u << bit)) != 0) {
                    out.write(in.read(8), 8);
                }
            }
        }
    }

    const uint32_t mappingCount = in.read(6) + 1;
    out.write(mappingCount - 1, 6);
    const uint32_t channelBits = channels > 1 ? ilog(static_cast<uint32_t>(channels) - 1) : 0;
    for (uint32_t i = 0; i < mappingCount; ++i) {
        out.write(0, 16);  // mapping type 0, implicit channel coupling
        const uint32_t hasSubmaps = in.read(1);
        const uint32_t submaps = hasSubmaps != 0 ? (in.read(4) + 1) : 1u;
        out.write(hasSubmaps, 1);
        if (hasSubmaps != 0) {
            out.write(submaps - 1, 4);
        }

        const uint32_t hasPolar = in.read(1);
        out.write(hasPolar, 1);
        if (hasPolar != 0) {
            const uint32_t couplingSteps = in.read(8) + 1;
            out.write(couplingSteps - 1, 8);
            for (uint32_t j = 0; j < couplingSteps; ++j) {
                out.write(in.read(channelBits), channelBits);
                out.write(in.read(channelBits), channelBits);
            }
        }

        if (in.read(2) != 0) {
            return false;  // reserved bits must be zero
        }
        out.write(0, 2);

        if (submaps > 1) {
            for (uint16_t ch = 0; ch < channels; ++ch) {
                out.write(in.read(4), 4);
            }
        }
        for (uint32_t s = 0; s < submaps; ++s) {
            out.write(in.read(8), 8);  // time config
            out.write(in.read(8), 8);  // floor
            out.write(in.read(8), 8);  // residue
        }
    }

    const uint32_t modeCount = in.read(6) + 1;
    if (modeCount > 64) {
        return false;
    }
    out.write(modeCount - 1, 6);
    for (uint32_t i = 0; i < modeCount; ++i) {
        const uint32_t blockFlag = in.read(1);
        outModeBlockFlags[i] = static_cast<uint8_t>(blockFlag);
        out.write(blockFlag, 1);
        out.write(0, 16);          // window type
        out.write(0, 16);          // transform type
        out.write(in.read(8), 8);  // mapping
    }
    out.write(1, 1);  // framing bit

    *outModeBits = static_cast<uint8_t>(ilog(modeCount - 1));
    *outModeCount = modeCount;
    return !in.overrun();
}

std::vector<uint8_t> buildIdHeader(uint16_t channels, uint32_t sampleRate,
                                   uint32_t nominalBitrate,
                                   uint8_t blocksize0Pow, uint8_t blocksize1Pow) {
    std::vector<uint8_t> id(30, 0);
    id[0] = 1;
    std::memcpy(id.data() + 1, "vorbis", 6);
    id[11] = static_cast<uint8_t>(channels);
    for (int i = 0; i < 4; ++i) {
        id[12 + i] = static_cast<uint8_t>((sampleRate >> (8 * i)) & 0xff);
        id[20 + i] = static_cast<uint8_t>((nominalBitrate >> (8 * i)) & 0xff);
    }
    id[28] = static_cast<uint8_t>((blocksize0Pow & 0x0f) | ((blocksize1Pow & 0x0f) << 4));
    id[29] = 1;  // framing
    return id;
}

std::vector<uint8_t> buildCommentHeader() {
    static const char vendor[] = "converted from Audiokinetic Wwise by SiliconPlayer";
    const auto vendorLength = static_cast<uint32_t>(sizeof(vendor) - 1);

    std::vector<uint8_t> comment;
    comment.reserve(7 + 4 + vendorLength + 4 + 1);
    comment.push_back(3);
    comment.insert(comment.end(), vendor, vendor + 6);
    for (int i = 0; i < 4; ++i) {
        comment.push_back(static_cast<uint8_t>((vendorLength >> (8 * i)) & 0xff));
    }
    comment.insert(comment.end(), vendor, vendor + vendorLength);
    comment.insert(comment.end(), 4, 0);  // no user comments
    comment.push_back(1);                 // framing
    return comment;
}

// Packs the three header packets into Xiph-laced extradata.
std::vector<uint8_t> buildExtradata(const std::vector<uint8_t>& id,
                                    const std::vector<uint8_t>& comment,
                                    const std::vector<uint8_t>& setup) {
    std::vector<uint8_t> extra;
    extra.push_back(2);
    for (const std::vector<uint8_t>* header : {&id, &comment}) {
        size_t remaining = header->size();
        while (remaining >= 255) {
            extra.push_back(255);
            remaining -= 255;
        }
        extra.push_back(static_cast<uint8_t>(remaining));
    }
    extra.insert(extra.end(), id.begin(), id.end());
    extra.insert(extra.end(), comment.begin(), comment.end());
    extra.insert(extra.end(), setup.begin(), setup.end());
    return extra;
}

// Appends one decoded frame as interleaved float samples.
bool appendFrame(const AVFrame* frame, std::vector<float>* out) {
    const int channels = frame->ch_layout.nb_channels > 0 ? frame->ch_layout.nb_channels : 1;
    const auto format = static_cast<AVSampleFormat>(frame->format);
    const int frames = frame->nb_samples;
    if (frames <= 0 || channels <= 0) {
        return true;
    }

    const size_t base = out->size();
    out->resize(base + static_cast<size_t>(frames) * static_cast<size_t>(channels));

    if (av_sample_fmt_is_planar(format) != 0) {
        for (int ch = 0; ch < channels; ++ch) {
            const uint8_t* plane = frame->extended_data[ch];
            for (int i = 0; i < frames; ++i) {
                float value = 0.0f;
                switch (format) {
                    case AV_SAMPLE_FMT_FLTP:
                        value = reinterpret_cast<const float*>(plane)[i];
                        break;
                    case AV_SAMPLE_FMT_DBLP:
                        value = static_cast<float>(reinterpret_cast<const double*>(plane)[i]);
                        break;
                    case AV_SAMPLE_FMT_S16P:
                        value = static_cast<float>(reinterpret_cast<const int16_t*>(plane)[i]) / 32768.0f;
                        break;
                    case AV_SAMPLE_FMT_S32P:
                        value = static_cast<float>(reinterpret_cast<const int32_t*>(plane)[i]) / 2147483648.0f;
                        break;
                    default:
                        return false;
                }
                (*out)[base + static_cast<size_t>(i) * static_cast<size_t>(channels) + ch] = value;
            }
        }
        return true;
    }

    const auto count = static_cast<size_t>(frames) * static_cast<size_t>(channels);
    switch (format) {
        case AV_SAMPLE_FMT_FLT:
            std::memcpy(out->data() + base, frame->data[0], count * sizeof(float));
            return true;
        case AV_SAMPLE_FMT_S16: {
            const auto* src = reinterpret_cast<const int16_t*>(frame->data[0]);
            for (size_t i = 0; i < count; ++i) {
                (*out)[base + i] = static_cast<float>(src[i]) / 32768.0f;
            }
            return true;
        }
        default:
            return false;
    }
}

// Feeds the rebuilt headers and packets through libavcodec's Vorbis decoder.
bool decodeVorbisPackets(const std::vector<uint8_t>& extradata,
                         const std::vector<std::vector<uint8_t>>& packets,
                         int channels,
                         std::vector<float>* outSamples) {
    const AVCodec* codec = avcodec_find_decoder(AV_CODEC_ID_VORBIS);
    if (codec == nullptr) {
        LOGE("libavcodec has no Vorbis decoder");
        return false;
    }

    AVCodecContext* context = avcodec_alloc_context3(codec);
    if (context == nullptr) {
        return false;
    }

    context->extradata = static_cast<uint8_t*>(
            av_mallocz(extradata.size() + AV_INPUT_BUFFER_PADDING_SIZE));
    if (context->extradata == nullptr) {
        avcodec_free_context(&context);
        return false;
    }
    std::memcpy(context->extradata, extradata.data(), extradata.size());
    context->extradata_size = static_cast<int>(extradata.size());
    av_channel_layout_default(&context->ch_layout, channels);

    if (avcodec_open2(context, codec, nullptr) < 0) {
        LOGE("Vorbis decoder rejected the rebuilt headers");
        avcodec_free_context(&context);
        return false;
    }

    AVPacket* packet = av_packet_alloc();
    AVFrame* frame = av_frame_alloc();
    if (packet == nullptr || frame == nullptr) {
        if (packet != nullptr) av_packet_free(&packet);
        if (frame != nullptr) av_frame_free(&frame);
        avcodec_free_context(&context);
        return false;
    }

    bool ok = true;
    for (const std::vector<uint8_t>& audio : packets) {
        packet->data = const_cast<uint8_t*>(audio.data());
        packet->size = static_cast<int>(audio.size());
        if (avcodec_send_packet(context, packet) < 0) {
            continue;
        }
        while (avcodec_receive_frame(context, frame) == 0) {
            if (!appendFrame(frame, outSamples)) {
                ok = false;
            }
            av_frame_unref(frame);
        }
    }

    if (avcodec_send_packet(context, nullptr) == 0) {
        while (avcodec_receive_frame(context, frame) == 0) {
            if (!appendFrame(frame, outSamples)) {
                ok = false;
            }
            av_frame_unref(frame);
        }
    }

    av_packet_free(&packet);
    av_frame_free(&frame);
    avcodec_free_context(&context);
    return ok && !outSamples->empty();
}

// Stream layout of a Wwise Vorbis file. Wwise keeps these fields either in a
// dedicated "vorb" chunk or, more commonly, in the tail of the fmt chunk.
struct VorbisLayout {
    uint16_t channels = 0;
    uint32_t sampleRate = 0;
    uint32_t avgBytesPerSecond = 0;
    uint32_t sampleCount = 0;
    uint32_t setupOffset = 0;
    uint32_t audioOffset = 0;
    uint8_t blocksize0Pow = 0;
    uint8_t blocksize1Pow = 0;
    bool modifiedPackets = true;
};

// Fills `out` from the layout body. Only the stripped layouts Wwise emits for
// PC and console banks are supported, i.e. a body of at least 0x2a bytes with
// the sample count first.
bool parseLayout(const uint8_t* fmt, size_t fmtSize,
                 const uint8_t* vorb, size_t vorbSize,
                 VorbisLayout* out) {
    const uint8_t* body = nullptr;
    size_t bodySize = 0;
    if (vorb != nullptr && vorbSize >= 0x2a) {
        body = vorb;
        bodySize = vorbSize;
    } else if (fmtSize > 0x18 && fmtSize - 0x18 >= 0x2a) {
        body = fmt + 0x18;
        bodySize = fmtSize - 0x18;
    } else {
        return false;
    }
    (void) bodySize;

    out->channels = static_cast<uint16_t>(fmt[2] | (fmt[3] << 8));
    out->sampleRate = readU32(fmt + 4);
    out->avgBytesPerSecond = readU32(fmt + 8);
    out->sampleCount = readU32(body + 0x00);
    out->setupOffset = readU32(body + 0x10);
    out->audioOffset = readU32(body + 0x14);
    out->blocksize0Pow = body[0x28];
    out->blocksize1Pow = body[0x29];

    if (out->channels == 0 || out->channels > 8 || out->sampleRate == 0) {
        return false;
    }
    if (out->blocksize0Pow < 6 || out->blocksize0Pow > 13 ||
        out->blocksize1Pow < out->blocksize0Pow || out->blocksize1Pow > 13) {
        return false;
    }

    // Standard packets announce themselves with a small set of sentinel values.
    const uint32_t modSignal = readU32(body + 0x04);
    out->modifiedPackets =
            modSignal != 0x4A && modSignal != 0x4B && modSignal != 0x69 && modSignal != 0x70;
    return true;
}

} // namespace

bool decodeWwiseVorbis(const uint8_t* fmt, size_t fmtSize,
                       const uint8_t* vorb, size_t vorbSize,
                       const uint8_t* wdata, size_t wdataSize,
                       WwiseVorbisResult* out) {
    if (fmt == nullptr || wdata == nullptr || out == nullptr || fmtSize < 0x18) {
        return false;
    }
    if (!codebooks().ready) {
        LOGE("external codebook blob rejected");
        return false;
    }

    VorbisLayout layout;
    if (!parseLayout(fmt, fmtSize, vorb, vorbSize, &layout)) {
        LOGE("unsupported Wwise Vorbis layout (fmt=%zu vorb=%zu)", fmtSize, vorbSize);
        return false;
    }

    if (static_cast<size_t>(layout.setupOffset) + 2 > wdataSize ||
        layout.audioOffset > wdataSize) {
        return false;
    }
    const uint16_t setupSize = static_cast<uint16_t>(wdata[layout.setupOffset] |
                                                     (wdata[layout.setupOffset + 1] << 8));
    if (static_cast<size_t>(layout.setupOffset) + 2 + setupSize > wdataSize) {
        return false;
    }

    BitWriter setupBits;
    uint8_t modeBlockFlags[64] = {};
    uint8_t modeBits = 0;
    uint32_t modeCount = 0;
    if (!rebuildSetup(wdata + layout.setupOffset + 2, setupSize, layout.channels,
                      setupBits, &modeBits, modeBlockFlags, &modeCount)) {
        LOGE("setup header rebuild failed");
        return false;
    }

    std::vector<uint8_t> setupPacket;
    setupPacket.push_back(5);
    setupPacket.insert(setupPacket.end(), {'v', 'o', 'r', 'b', 'i', 's'});
    {
        const std::vector<uint8_t> body = setupBits.take();
        setupPacket.insert(setupPacket.end(), body.begin(), body.end());
    }

    const std::vector<uint8_t> idHeader = buildIdHeader(
            layout.channels, layout.sampleRate, layout.avgBytesPerSecond * 8u,
            layout.blocksize0Pow, layout.blocksize1Pow);
    const std::vector<uint8_t> commentHeader = buildCommentHeader();
    const std::vector<uint8_t> extradata = buildExtradata(idHeader, commentHeader, setupPacket);

    // Each packet stores only the mode number; the Vorbis packet type and, for
    // long blocks, the neighbouring window flags have to be put back.
    std::vector<std::pair<const uint8_t*, size_t>> raw;
    for (size_t pos = layout.audioOffset; pos + 2 <= wdataSize;) {
        const uint16_t packetSize = static_cast<uint16_t>(wdata[pos] | (wdata[pos + 1] << 8));
        if (packetSize == 0 || pos + 2 + packetSize > wdataSize) {
            break;
        }
        raw.emplace_back(wdata + pos + 2, packetSize);
        pos += 2u + packetSize;
    }
    if (raw.empty()) {
        return false;
    }

    std::vector<std::vector<uint8_t>> packets;
    packets.reserve(raw.size());
    for (size_t i = 0; i < raw.size(); ++i) {
        BitReader in(raw[i].first, raw[i].second);
        const uint32_t mode = in.read(modeBits);
        if (in.overrun()) {
            break;
        }

        BitWriter packetBits;
        packetBits.write(0, 1);  // packet type: audio
        packetBits.write(mode, modeBits);

        if (layout.modifiedPackets && mode < modeCount && modeBlockFlags[mode] != 0) {
            auto blockFlagAt = [&](size_t index) -> uint32_t {
                if (index >= raw.size()) {
                    return 0;
                }
                BitReader neighbor(raw[index].first, raw[index].second);
                const uint32_t neighborMode = neighbor.read(modeBits);
                return neighborMode < modeCount ? modeBlockFlags[neighborMode] : 0;
            };
            packetBits.write(i > 0 ? blockFlagAt(i - 1) : 0, 1);
            packetBits.write(blockFlagAt(i + 1), 1);
        }

        const size_t totalBits = raw[i].second * 8u;
        for (size_t bit = modeBits; bit < totalBits; ++bit) {
            packetBits.write(static_cast<uint32_t>((raw[i].first[bit >> 3] >> (bit & 7u)) & 1u), 1);
        }
        packets.push_back(packetBits.take());
    }

    std::vector<float> samples;
    if (!decodeVorbisPackets(extradata, packets, layout.channels, &samples)) {
        return false;
    }

    const auto totalFrames = static_cast<int64_t>(samples.size() / layout.channels);
    if (layout.sampleCount > 0 && totalFrames > static_cast<int64_t>(layout.sampleCount)) {
        samples.resize(static_cast<size_t>(layout.sampleCount) * layout.channels);
    }

    out->samples = std::move(samples);
    out->channels = static_cast<int>(layout.channels);
    out->sampleRate = static_cast<int>(layout.sampleRate);
    out->bitDepth = 16;
    return true;
}

} // namespace siliconplayer::wwise
