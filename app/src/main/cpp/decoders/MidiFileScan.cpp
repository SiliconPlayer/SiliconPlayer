#include "MidiFileScan.h"

#include <algorithm>
#include <cctype>
#include <cstring>

namespace {
constexpr int32_t kDefaultTempoUsec = 500000;
// Guards against absurd VLQ chains turning into an endless scan.
constexpr int64_t kMaxTick = 1LL << 42;

// RIFF chunks are little-endian; everything inside the SMF is big-endian.
uint16_t readLe16(const std::vector<uint8_t>& bytes, size_t pos) {
    return static_cast<uint16_t>(bytes[pos] | (bytes[pos + 1] << 8));
}

uint32_t readLe32(const std::vector<uint8_t>& bytes, size_t pos) {
    return static_cast<uint32_t>(bytes[pos]) |
           (static_cast<uint32_t>(bytes[pos + 1]) << 8) |
           (static_cast<uint32_t>(bytes[pos + 2]) << 16) |
           (static_cast<uint32_t>(bytes[pos + 3]) << 24);
}

uint16_t readBe16(const std::vector<uint8_t>& bytes, size_t pos) {
    return static_cast<uint16_t>((bytes[pos] << 8) | bytes[pos + 1]);
}

uint32_t readBe32(const std::vector<uint8_t>& bytes, size_t pos) {
    return (static_cast<uint32_t>(bytes[pos]) << 24) |
           (static_cast<uint32_t>(bytes[pos + 1]) << 16) |
           (static_cast<uint32_t>(bytes[pos + 2]) << 8) |
           static_cast<uint32_t>(bytes[pos + 3]);
}

bool readVarLen(const std::vector<uint8_t>& bytes, size_t end, size_t& pos, int32_t& out) {
    int32_t value = 0;
    for (int i = 0; i < 4; ++i) {
        if (pos >= end) return false;
        const uint8_t byte = bytes[pos++];
        value = (value << 7) | (byte & 0x7F);
        if ((byte & 0x80) == 0) {
            out = value;
            return true;
        }
    }
    return false;
}

// Marker text is free-form, so compare a normalized name: lowercase, with the
// separators authoring tools tend to sprinkle in removed.
std::string normalizeMarkerName(const uint8_t* payload, size_t length) {
    std::string name;
    name.reserve(length);
    for (size_t i = 0; i < length; ++i) {
        const char ch = static_cast<char>(payload[i]);
        if (ch == ' ' || ch == '_' || ch == '-' || ch == '.') continue;
        name.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(ch))));
    }
    return name;
}

bool isLoopStartMarker(const std::string& name) {
    return name == "loopstart" || name == "loopbegin" || name == "loopfrom" ||
           name == "loopstartpoint";
}

bool isLoopEndMarker(const std::string& name) {
    return name == "loopend" || name == "loopfinish" || name == "loopto" ||
           name == "loopendpoint";
}

bool isRiffRmid(const std::vector<uint8_t>& bytes) {
    return bytes.size() >= 12 &&
           std::memcmp(bytes.data(), "RIFF", 4) == 0 &&
           std::memcmp(bytes.data() + 8, "RMID", 4) == 0;
}

bool unwrapRiffRmid(const std::vector<uint8_t>& bytes, std::vector<uint8_t>& out) {
    size_t pos = 12;
    while (pos + 8 <= bytes.size()) {
        const uint32_t size = readLe32(bytes, pos + 4);
        const size_t body = pos + 8;
        if (size > bytes.size() || body + size > bytes.size()) return false;
        if (std::memcmp(bytes.data() + pos, "data", 4) == 0) {
            out.assign(bytes.begin() + static_cast<long>(body),
                       bytes.begin() + static_cast<long>(body + size));
            return true;
        }
        pos = body + size + (size & 1);
    }
    return false;
}

// Malformed tails stop the walk but keep the ticks reached so far: real files
// carry junk after the last event more often than they are truly truncated.
void scanTrack(
        const std::vector<uint8_t>& bytes,
        size_t pos,
        size_t end,
        std::string& nameOut,
        MidiFileScan& scan) {
    int64_t tick = 0;
    uint8_t runningStatus = 0;
    uint8_t bankMsb[16] = {};
    uint8_t bankLsb[16] = {};
    while (pos < end) {
        int32_t delta = 0;
        if (!readVarLen(bytes, end, pos, delta)) break;
        tick += delta;
        if (tick > kMaxTick || pos >= end) break;

        uint8_t status = bytes[pos];
        if ((status & 0x80) != 0) {
            ++pos;
            if (status < 0xF0) runningStatus = status;
        } else {
            if (runningStatus == 0) break;
            status = runningStatus;
        }

        if (status < 0xF0) {
            scan.channelMask |= static_cast<uint16_t>(1u << (status & 0x0F));
            const uint8_t kind = status & 0xF0;
            const size_t payload = (kind == 0xC0 || kind == 0xD0) ? 1 : 2;
            if (pos + payload > end) break;
            const int channel = status & 0x0F;
            if (kind == 0xB0) {
                if (bytes[pos] == 0) bankMsb[channel] = bytes[pos + 1];
                else if (bytes[pos] == 32) bankLsb[channel] = bytes[pos + 1];
            } else if (kind == 0xC0) {
                scan.programChanges.push_back(
                        {tick, channel, bankMsb[channel] * 128 + bankLsb[channel], bytes[pos]});
            }
            pos += payload;
            continue;
        }

        if (status == 0xFF) {
            if (pos >= end) break;
            const uint8_t metaType = bytes[pos++];
            int32_t metaLen = 0;
            if (!readVarLen(bytes, end, pos, metaLen)) break;
            if (metaLen < 0 || static_cast<size_t>(metaLen) > end - pos) break;
            const uint8_t* payload = bytes.data() + pos;
            if (metaType == 0x51 && metaLen == 3) {
                const int32_t usec = (payload[0] << 16) | (payload[1] << 8) | payload[2];
                if (usec > 0) scan.tempo.push_back({tick, usec});
            } else if (metaType == 0x03 && nameOut.empty() && metaLen > 0) {
                nameOut.assign(reinterpret_cast<const char*>(payload),
                               static_cast<size_t>(metaLen));
            } else if (metaType == 0x02 && scan.copyright.empty() && metaLen > 0) {
                scan.copyright.assign(reinterpret_cast<const char*>(payload),
                                      static_cast<size_t>(metaLen));
            } else if ((metaType == 0x06 || metaType == 0x07) && metaLen > 0) {
                const std::string marker =
                        normalizeMarkerName(payload, static_cast<size_t>(metaLen));
                if (scan.loopStartTick < 0 && isLoopStartMarker(marker)) {
                    scan.loopStartTick = tick;
                } else if (scan.loopEndTick < 0 && isLoopEndMarker(marker)) {
                    scan.loopEndTick = tick;
                }
            }
            pos += static_cast<size_t>(metaLen);
            if (metaType == 0x2F) break;
            continue;
        }

        if (status == 0xF0 || status == 0xF7) {
            int32_t sysexLen = 0;
            if (!readVarLen(bytes, end, pos, sysexLen)) break;
            if (sysexLen < 0 || static_cast<size_t>(sysexLen) > end - pos) break;
            pos += static_cast<size_t>(sysexLen);
            continue;
        }

        size_t payload = 0;
        if (status == 0xF1 || status == 0xF3) payload = 1;
        else if (status == 0xF2) payload = 2;
        if (pos + payload > end) break;
        pos += payload;
    }

    scan.totalTicks = std::max(scan.totalTicks, tick);
}

} // namespace

void MidiFileScan::finish() {
    std::stable_sort(tempo.begin(), tempo.end(), [](const MidiTempoChange& a,
                                                    const MidiTempoChange& b) {
        return a.tick < b.tick;
    });
    std::stable_sort(programChanges.begin(), programChanges.end(),
                     [](const MidiProgramChange& a, const MidiProgramChange& b) {
                         return a.tick < b.tick;
                     });
    tempo.erase(std::remove_if(tempo.begin(), tempo.end(),
                               [](const MidiTempoChange& change) {
                                   return change.tick < 0 || change.usecPerQuarter <= 0;
                               }),
                tempo.end());
    valid = trackCount > 0 && division > 0 && (smpte || totalTicks >= 0);
}

double MidiFileScan::ticksToSeconds(int64_t ticks) const {
    if (ticks <= 0) return 0.0;
    if (smpte) return static_cast<double>(ticks) * smpteTickSeconds;
    if (division <= 0) return 0.0;
    double seconds = 0.0;
    int64_t prevTick = 0;
    int32_t usec = kDefaultTempoUsec;
    for (const auto& change : tempo) {
        if (change.tick >= ticks) break;
        seconds += static_cast<double>(change.tick - prevTick) * usec / (1e6 * division);
        prevTick = change.tick;
        usec = change.usecPerQuarter;
    }
    seconds += static_cast<double>(ticks - prevTick) * usec / (1e6 * division);
    return seconds;
}

int64_t MidiFileScan::secondsToTicks(double seconds) const {
    if (seconds <= 0.0) return 0;
    if (smpte) {
        if (smpteTickSeconds <= 0.0) return 0;
        return static_cast<int64_t>(seconds / smpteTickSeconds);
    }
    if (division <= 0) return 0;
    double elapsed = 0.0;
    int64_t prevTick = 0;
    int32_t usec = kDefaultTempoUsec;
    double tickSeconds = usec / (1e6 * division);
    for (const auto& change : tempo) {
        const double span = static_cast<double>(change.tick - prevTick) * tickSeconds;
        if (elapsed + span >= seconds) break;
        elapsed += span;
        prevTick = change.tick;
        usec = change.usecPerQuarter;
        tickSeconds = usec / (1e6 * division);
    }
    if (tickSeconds <= 0.0) return prevTick;
    return prevTick + static_cast<int64_t>((seconds - elapsed) / tickSeconds);
}

bool scanMidiFile(const std::vector<uint8_t>& input, MidiFileScan& out) {
    out = MidiFileScan{};

    std::vector<uint8_t> unwrapped;
    const std::vector<uint8_t>* source = &input;
    if (isRiffRmid(input)) {
        if (!unwrapRiffRmid(input, unwrapped)) return false;
        out.riff = true;
        source = &unwrapped;
    }

    const std::vector<uint8_t>& bytes = *source;
    if (bytes.size() < 14) return false;
    if (std::memcmp(bytes.data(), "MThd", 4) != 0) return false;
    const uint32_t headerSize = readBe32(bytes, 4);
    if (headerSize < 6 || 8 + static_cast<size_t>(headerSize) > bytes.size()) return false;

    out.format = readBe16(bytes, 8);
    out.trackCount = readBe16(bytes, 10);
    const int division = readBe16(bytes, 12);
    if ((division & 0x8000) != 0) {
        const int fps = 256 - ((division >> 8) & 0xFF);
        const int ticksPerFrame = division & 0xFF;
        if (fps <= 0 || ticksPerFrame <= 0) return false;
        out.smpte = true;
        out.smpteFps = fps;
        out.smpteTicksPerFrame = ticksPerFrame;
        out.smpteTickSeconds = 1.0 / (static_cast<double>(fps) * ticksPerFrame);
        out.division = fps * ticksPerFrame;
    } else {
        out.division = division;
    }

    size_t pos = 8 + static_cast<size_t>(headerSize);
    int tracksSeen = 0;
    while (pos + 8 <= bytes.size()) {
        const uint32_t len = readBe32(bytes, pos + 4);
        const size_t body = pos + 8;
        if (body + len > bytes.size()) break;
        if (std::memcmp(bytes.data() + pos, "MTrk", 4) == 0) {
            std::string trackName;
            scanTrack(bytes, body, body + len, trackName, out);
            if (!trackName.empty() && out.trackName.empty()) out.trackName = trackName;
            ++tracksSeen;
        }
        // SMF chunks are not word-padded (RIFF wrapping is, see above).
        pos = body + len;
    }
    if (tracksSeen <= 0) out.trackCount = 0;

    out.finish();
    return out.valid;
}
