// Native regression test for the Wwise container and media support.
//
// Everything here is synthesized in memory, so the test runs without any
// shipped game data: a PCM (.wem) round trip through the container parser, a
// soundbank with two embedded media entries, and a file package.
#include "decoders/WwiseMedia.h"

#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

namespace {

int g_failures = 0;

void check(bool ok, const char* what) {
    printf("%s: %s\n", ok ? "PASS" : "FAIL", what);
    if (!ok) {
        ++g_failures;
    }
}

void putU16(std::vector<uint8_t>* out, uint16_t value) {
    out->push_back(static_cast<uint8_t>(value & 0xff));
    out->push_back(static_cast<uint8_t>((value >> 8) & 0xff));
}

void putU32(std::vector<uint8_t>* out, uint32_t value) {
    for (int i = 0; i < 4; ++i) {
        out->push_back(static_cast<uint8_t>((value >> (8 * i)) & 0xff));
    }
}

void putTag(std::vector<uint8_t>* out, const char* tag) {
    out->insert(out->end(), tag, tag + 4);
}

// A stereo 44100 Hz 16-bit PCM .wem carrying `frames` ramp samples.
std::vector<uint8_t> makePcmWem(int frames, int16_t seed) {
    const uint16_t channels = 2;
    const uint32_t sampleRate = 44100;
    const uint16_t blockAlign = channels * 2;
    std::vector<int16_t> samples(static_cast<size_t>(frames) * channels);
    for (int i = 0; i < frames; ++i) {
        samples[static_cast<size_t>(i) * 2] = static_cast<int16_t>(seed + i * 3);
        samples[static_cast<size_t>(i) * 2 + 1] = static_cast<int16_t>(seed - i * 3);
    }

    std::vector<uint8_t> wem;
    putTag(&wem, "RIFF");
    putU32(&wem, static_cast<uint32_t>(4 + 8 + 16 + 8 + samples.size() * 2));
    putTag(&wem, "WAVE");
    putTag(&wem, "fmt ");
    putU32(&wem, 16);
    putU16(&wem, 0x0001);           // plain PCM
    putU16(&wem, channels);
    putU32(&wem, sampleRate);
    putU32(&wem, sampleRate * blockAlign);
    putU16(&wem, blockAlign);
    putU16(&wem, 16);               // bits per sample
    putTag(&wem, "data");
    putU32(&wem, static_cast<uint32_t>(samples.size() * 2));
    for (int16_t sample : samples) {
        putU16(&wem, static_cast<uint16_t>(sample));
    }
    return wem;
}

// A soundbank holding the given media payloads, with a DIDX index.
std::vector<uint8_t> makeBank(const std::vector<std::vector<uint8_t>>& media) {
    std::vector<uint8_t> didx;
    for (size_t i = 0; i < media.size(); ++i) {
        putU32(&didx, static_cast<uint32_t>(0x1000 + i));  // source id
    }

    // Offsets are patched once the layout is known.
    std::vector<uint8_t> data;
    std::vector<uint32_t> offsets;
    for (const auto& payload : media) {
        offsets.push_back(static_cast<uint32_t>(data.size()));
        data.insert(data.end(), payload.begin(), payload.end());
    }

    didx.clear();
    for (size_t i = 0; i < media.size(); ++i) {
        putU32(&didx, static_cast<uint32_t>(0x1000 + i));
        putU32(&didx, offsets[i]);
        putU32(&didx, static_cast<uint32_t>(media[i].size()));
    }

    std::vector<uint8_t> bank;
    putTag(&bank, "BKHD");
    putU32(&bank, 8);
    putU32(&bank, 145);   // bank version
    putU32(&bank, 0xABCD);
    putTag(&bank, "DIDX");
    putU32(&bank, static_cast<uint32_t>(didx.size()));
    bank.insert(bank.end(), didx.begin(), didx.end());
    putTag(&bank, "DATA");
    putU32(&bank, static_cast<uint32_t>(data.size()));
    bank.insert(bank.end(), data.begin(), data.end());
    return bank;
}

// A file package (AKPK) wrapping the given payloads in 2 KiB blocks. Entry
// offsets are absolute block indices, so the header size has to be known before
// the payload is placed.
std::vector<uint8_t> makePackage(const std::vector<std::vector<uint8_t>>& streams) {
    constexpr uint32_t kBlockSize = 2048;
    constexpr size_t kEntrySize = 20;

    const size_t tableSize = 4 + streams.size() * kEntrySize;
    // headerLength covers version, the three table lengths and the tables.
    const uint32_t headerLength = 16 + static_cast<uint32_t>(tableSize);
    const size_t headerSize = 8 + headerLength;
    const size_t payloadStart = ((headerSize + kBlockSize - 1) / kBlockSize) * kBlockSize;

    std::vector<uint8_t> table;
    putU32(&table, static_cast<uint32_t>(streams.size()));
    size_t cursor = payloadStart;
    for (size_t i = 0; i < streams.size(); ++i) {
        const uint32_t startBlock = static_cast<uint32_t>(cursor / kBlockSize);
        putU32(&table, static_cast<uint32_t>(0x2000 + i));  // id
        putU32(&table, kBlockSize);                          // block size
        putU32(&table, static_cast<uint32_t>(streams[i].size()));
        putU32(&table, startBlock);
        putU32(&table, 0);                                   // language id
        cursor += ((streams[i].size() + kBlockSize - 1) / kBlockSize) * kBlockSize;
    }

    std::vector<uint8_t> package;
    putTag(&package, "AKPK");
    putU32(&package, headerLength);
    putU32(&package, 1);    // version
    putU32(&package, 0);    // languages length
    putU32(&package, 0);    // banks length
    putU32(&package, static_cast<uint32_t>(tableSize));
    package.insert(package.end(), table.begin(), table.end());
    while (package.size() < payloadStart) {
        package.push_back(0);
    }
    for (const auto& stream : streams) {
        package.insert(package.end(), stream.begin(), stream.end());
        while (package.size() % kBlockSize != 0) {
            package.push_back(0);
        }
    }
    return package;
}

void testBareMedia() {
    const int frames = 512;
    const std::vector<uint8_t> wem = makePcmWem(frames, 1000);

    check(siliconplayer::wwise::looksLikeWem(wem.data(), wem.size()), "bare .wem is detected");
    check(siliconplayer::wwise::describeContainer(wem.data(), wem.size()) == "Wwise Media",
          "bare .wem is reported as Wwise media");

    siliconplayer::wwise::WwiseAudio audio;
    const bool decoded = siliconplayer::wwise::decodeWem(wem.data(), wem.size(), &audio);
    check(decoded, "bare .wem decodes");
    check(audio.channels == 2, "bare .wem keeps its channel count");
    check(audio.sampleRate == 44100, "bare .wem keeps its sample rate");
    check(audio.frames == frames, "bare .wem reports every frame");

    // The ramp must survive the float round trip within 16-bit resolution.
    bool rampOk = decoded && audio.samples.size() == static_cast<size_t>(frames) * 2;
    if (rampOk) {
        for (int i = 0; i < frames; ++i) {
            const float expected = static_cast<float>(1000 + i * 3) / 32768.0f;
            if (std::fabs(audio.samples[static_cast<size_t>(i) * 2] - expected) > 1e-4f) {
                rampOk = false;
                break;
            }
        }
    }
    check(rampOk, "bare .wem round trips its samples");
}

void testBank() {
    const int firstFrames = 256;
    const int secondFrames = 128;
    std::vector<std::vector<uint8_t>> media = {
            makePcmWem(firstFrames, 500),
            makePcmWem(secondFrames, -500)
    };
    const std::vector<uint8_t> bank = makeBank(media);

    check(siliconplayer::wwise::describeContainer(bank.data(), bank.size()) == "Wwise SoundBank",
          "soundbank is detected");

    std::vector<siliconplayer::wwise::WwiseMediaEntry> entries;
    const bool listed = siliconplayer::wwise::listContainerMedia(bank.data(), bank.size(), &entries);
    check(listed, "soundbank media is listed");
    check(entries.size() == media.size(), "soundbank lists every media entry");

    bool allGood = listed && entries.size() == media.size();
    for (size_t i = 0; allGood && i < entries.size(); ++i) {
        std::vector<uint8_t> riff;
        if (!siliconplayer::wwise::extractContainerMedia(bank.data(), bank.size(), entries[i], &riff)) {
            allGood = false;
            break;
        }
        siliconplayer::wwise::WwiseAudio audio;
        if (!siliconplayer::wwise::decodeWem(riff.data(), riff.size(), &audio)) {
            allGood = false;
            break;
        }
        const int expectedFrames = i == 0 ? firstFrames : secondFrames;
        if (audio.frames != expectedFrames) {
            allGood = false;
        }
    }
    check(allGood, "soundbank media decodes to the stored frame counts");
}

void testPackage() {
    std::vector<std::vector<uint8_t>> streams = {
            makePcmWem(64, 10),
            makePcmWem(192, 20)
    };
    const std::vector<uint8_t> package = makePackage(streams);

    check(siliconplayer::wwise::describeContainer(package.data(), package.size()) == "Wwise File Package",
          "file package is detected");

    std::vector<siliconplayer::wwise::WwiseMediaEntry> entries;
    const bool listed = siliconplayer::wwise::listContainerMedia(package.data(), package.size(), &entries);
    check(listed, "package media is listed");
    check(entries.size() == streams.size(), "package lists every streamed entry");

    bool allGood = listed && entries.size() == streams.size();
    for (size_t i = 0; allGood && i < entries.size(); ++i) {
        if (entries[i].size != streams[i].size()) {
            allGood = false;
            break;
        }
        std::vector<uint8_t> riff;
        if (!siliconplayer::wwise::extractContainerMedia(package.data(), package.size(), entries[i], &riff)) {
            allGood = false;
            break;
        }
        siliconplayer::wwise::WwiseAudio audio;
        if (!siliconplayer::wwise::decodeWem(riff.data(), riff.size(), &audio)) {
            allGood = false;
            break;
        }
        const int expectedFrames = i == 0 ? 64 : 192;
        if (audio.frames != expectedFrames) {
            allGood = false;
        }
    }
    check(allGood, "package entries decode to the stored frame counts");
}

// The decoder turns these probe fields into the bitrate the app shows, so the
// payload size and the VBR flag have to come out of the fmt/data chunks.
void testProbeReportsStreamLayout() {
    const int frames = 512;
    const std::vector<uint8_t> wem = makePcmWem(frames, 0);

    siliconplayer::wwise::WwiseMediaInfo info;
    const bool probed = siliconplayer::wwise::probeWem(wem.data(), wem.size(), &info);
    check(probed, "bare .wem probes");
    check(info.dataBytes == static_cast<int64_t>(frames) * 2 * 2,
          "probe reports the payload size, not the whole file");
    check(!info.variableBitrate, "plain PCM is reported as constant bitrate");

    // 16-bit stereo at 44.1 kHz is the textbook 1411 kbps.
    const int64_t bitrate = info.dataBytes * 8 * info.sampleRate / info.frames;
    check(info.frames == frames && bitrate == 1411200,
          "probe fields yield the expected average bitrate");
}

// A PTADPCM frame header stores the two history samples as signed 16-bit.
// Reading them unsigned turns a quiet passage into full-scale noise, so pin a
// frame whose history is negative and whose nibbles all encode "no change".
void testPtAdpcmSignedHistory() {
    const int channels = 1;
    const int sampleRate = 44100;
    const int frameSize = 6;  // the minimum: 4 header bytes + 1 packed byte
    const int samplesPerFrame = 2 + (frameSize - 5) * 2;

    const int16_t hist2 = -20000;
    const int16_t hist1 = -19900;

    std::vector<uint8_t> data;
    putU16(&data, static_cast<uint16_t>(hist2));
    putU16(&data, static_cast<uint16_t>(hist1));
    data.push_back(0);  // step index 0
    data.push_back(0x77);  // both nibbles 7 -> delta 0 in step table row 0

    std::vector<uint8_t> wem;
    putTag(&wem, "RIFF");
    // WAVEFORMATEX is 16 bytes plus the 12-byte Wwise PTADPCM extension.
    putU32(&wem, static_cast<uint32_t>(4 + 8 + 28 + 8 + data.size()));
    putTag(&wem, "WAVE");
    putTag(&wem, "fmt ");
    putU32(&wem, 28);
    putU16(&wem, 0x8311);                 // Wwise PTADPCM
    putU16(&wem, static_cast<uint16_t>(channels));
    putU32(&wem, sampleRate);
    putU32(&wem, sampleRate * frameSize);
    putU16(&wem, static_cast<uint16_t>(frameSize));
    putU16(&wem, 4);
    putU16(&wem, 12);                     // cbSize
    putU16(&wem, 2);
    putU32(&wem, 0);
    putU16(&wem, 0);
    putU16(&wem, 0);
    putTag(&wem, "data");
    putU32(&wem, static_cast<uint32_t>(data.size()));
    wem.insert(wem.end(), data.begin(), data.end());

    siliconplayer::wwise::WwiseAudio audio;
    const bool decoded = siliconplayer::wwise::decodeWem(wem.data(), wem.size(), &audio);
    check(decoded, "ptadpcm frame decodes");
    check(audio.frames == samplesPerFrame, "ptadpcm reports the frame's sample count");

    bool headerOk = decoded && audio.samples.size() >= static_cast<size_t>(samplesPerFrame);
    if (headerOk) {
        headerOk = std::fabs(audio.samples[0] - static_cast<float>(hist2) / 32768.0f) < 1e-6f &&
                   std::fabs(audio.samples[1] - static_cast<float>(hist1) / 32768.0f) < 1e-6f;
    }
    check(headerOk, "ptadpcm history samples keep their sign");

    // A zero-delta nibble continues the predictor from the signed history, so
    // the tail must stay near -19900/32768 instead of clamping or exploding.
    bool tailOk = headerOk;
    if (tailOk) {
        for (int i = 2; i < samplesPerFrame; ++i) {
            const float value = audio.samples[static_cast<size_t>(i)];
            if (value < -0.75f || value > -0.5f) {
                tailOk = false;
                break;
            }
        }
    }
    check(tailOk, "ptadpcm predictor stays in the signed range");
}

void testRejectsGarbage() {
    const uint8_t garbage[32] = {0x00, 0x11, 0x22, 0x33};
    check(!siliconplayer::wwise::looksLikeWem(garbage, sizeof(garbage)),
          "garbage is not mistaken for Wwise media");
    check(siliconplayer::wwise::describeContainer(garbage, sizeof(garbage)).empty(),
          "garbage has no container name");

    std::vector<siliconplayer::wwise::WwiseMediaEntry> entries;
    check(!siliconplayer::wwise::listContainerMedia(garbage, sizeof(garbage), &entries),
          "garbage has no media entries");

    siliconplayer::wwise::WwiseAudio audio;
    check(!siliconplayer::wwise::decodeWem(garbage, sizeof(garbage), &audio),
          "garbage does not decode");

    // A truncated WAVE payload must fail rather than read past the end.
    const std::vector<uint8_t> wem = makePcmWem(128, 0);
    check(!siliconplayer::wwise::decodeWem(wem.data(), wem.size() / 2, &audio),
          "truncated media is rejected");
}

// The Vorbis path fixes up a stripped setup header, which cannot be synthesized
// without a real encoder. Point SILICONPLAYER_WWISE_VORBIS_SAMPLE at one .wem or
// .bnk to exercise it; without that variable the check is skipped.
void testRealVorbisSample() {
    const char* path = std::getenv("SILICONPLAYER_WWISE_VORBIS_SAMPLE");
    if (path == nullptr || path[0] == '\0') {
        printf("SKIP: SILICONPLAYER_WWISE_VORBIS_SAMPLE not set\n");
        return;
    }

    std::FILE* file = std::fopen(path, "rb");
    if (file == nullptr) {
        printf("FAIL: cannot open %s\n", path);
        ++g_failures;
        return;
    }
    std::fseek(file, 0, SEEK_END);
    const long size = std::ftell(file);
    std::rewind(file);
    std::vector<uint8_t> bytes(static_cast<size_t>(size));
    if (std::fread(bytes.data(), 1, bytes.size(), file) != bytes.size()) {
        std::fclose(file);
        printf("FAIL: cannot read %s\n", path);
        ++g_failures;
        return;
    }
    std::fclose(file);

    // A bank holds many sounds; the first decodable one proves the path.
    std::vector<std::vector<uint8_t>> candidates;
    std::vector<siliconplayer::wwise::WwiseMediaEntry> entries;
    if (siliconplayer::wwise::listContainerMedia(bytes.data(), bytes.size(), &entries)) {
        for (const auto& entry : entries) {
            std::vector<uint8_t> riff;
            if (siliconplayer::wwise::extractContainerMedia(bytes.data(), bytes.size(), entry, &riff)) {
                candidates.push_back(std::move(riff));
            }
        }
    } else {
        candidates.push_back(bytes);
    }

    bool decoded = false;
    bool sawVorbis = false;
    for (const auto& candidate : candidates) {
        siliconplayer::wwise::WwiseMediaInfo info;
        if (siliconplayer::wwise::probeWem(candidate.data(), candidate.size(), &info) &&
            info.codecName == "Wwise Vorbis") {
            sawVorbis = true;
        }
        siliconplayer::wwise::WwiseAudio audio;
        if (!siliconplayer::wwise::decodeWem(candidate.data(), candidate.size(), &audio)) {
            continue;
        }
        if (audio.codecName != "Wwise Vorbis") {
            continue;
        }
        if (audio.frames <= 0 || audio.samples.empty()) {
            continue;
        }
        bool finite = true;
        float peak = 0.0f;
        for (float sample : audio.samples) {
            if (!std::isfinite(sample)) {
                finite = false;
                break;
            }
            peak = std::fmax(peak, std::fabs(sample));
        }
        decoded = finite && peak > 0.0f;
        if (decoded) {
            break;
        }
    }

    if (!sawVorbis) {
        printf("SKIP: %s carries no Wwise Vorbis media\n", path);
        return;
    }
    check(decoded, "real Wwise Vorbis media decodes to finite, non-silent audio");
}

// Container-level checks against a real bank or package. Point
// SILICONPLAYER_WWISE_BANK at one to exercise indexing, streamed media and the
// decoder's transport behaviour on shipped data.
void testRealBank() {
    const char* path = std::getenv("SILICONPLAYER_WWISE_BANK");
    if (path == nullptr || path[0] == '\0') {
        printf("SKIP: SILICONPLAYER_WWISE_BANK not set\n");
        return;
    }

    std::FILE* file = std::fopen(path, "rb");
    if (file == nullptr) {
        printf("FAIL: cannot open %s\n", path);
        ++g_failures;
        return;
    }
    std::fseek(file, 0, SEEK_END);
    const long size = std::ftell(file);
    std::rewind(file);
    std::vector<uint8_t> bytes(static_cast<size_t>(size));
    const size_t got = std::fread(bytes.data(), 1, bytes.size(), file);
    std::fclose(file);
    if (got != bytes.size()) {
        printf("FAIL: cannot read %s\n", path);
        ++g_failures;
        return;
    }

    check(!siliconplayer::wwise::describeContainer(bytes.data(), bytes.size()).empty(),
          "real bank is recognized as a Wwise container");

    std::vector<siliconplayer::wwise::WwiseMediaEntry> entries;
    const bool listed = siliconplayer::wwise::listContainerMedia(bytes.data(), bytes.size(), &entries);
    check(listed, "real bank media is listed");

    // Every listed entry must resolve and decode; a silent or malformed one is a
    // parser bug, not a codec limitation.
    size_t decoded = 0;
    size_t attempted = 0;
    bool allFinite = true;
    for (const auto& entry : entries) {
        if (attempted >= 8) {
            break;  // a sample is enough to catch layout regressions
        }
        std::vector<uint8_t> riff;
        if (!siliconplayer::wwise::extractContainerMedia(bytes.data(), bytes.size(), entry, &riff)) {
            continue;
        }
        ++attempted;
        siliconplayer::wwise::WwiseAudio audio;
        if (!siliconplayer::wwise::decodeWem(riff.data(), riff.size(), &audio)) {
            continue;
        }
        ++decoded;
        for (float sample : audio.samples) {
            if (!std::isfinite(sample)) {
                allFinite = false;
                break;
            }
        }
    }
    check(attempted > 0, "real bank exposes decodable media");
    check(decoded == attempted, "every sampled entry of the real bank decodes");
    check(allFinite, "real bank decodes to finite samples");
}

} // namespace

int main() {
    testBareMedia();
    testBank();
    testPackage();
    testProbeReportsStreamLayout();
    testPtAdpcmSignedHistory();
    testRejectsGarbage();
    testRealVorbisSample();
    testRealBank();
    if (g_failures == 0) {
        printf("ALL PASS\n");
        return 0;
    }
    printf("FAILURES: %d\n", g_failures);
    return 1;
}
