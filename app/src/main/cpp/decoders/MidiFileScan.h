#ifndef SILICONPLAYER_MIDIFILESCAN_H
#define SILICONPLAYER_MIDIFILESCAN_H

#include <cstdint>
#include <string>
#include <vector>

// Header and tempo map of a Standard MIDI File. No event stream and no
// sequencing: FluidSynth's player already does both, but it speaks ticks while
// the engine needs seconds for duration and seek. Cheap enough to re-read at
// open, replaced wholesale once the in-tree MIDI parser lands.
struct MidiTempoChange {
    int64_t tick = 0;
    int32_t usecPerQuarter = 500000;
};

// One program change with the effective bank resolved at that point, so the
// decoder can preload the preset's samples ahead of the change.
struct MidiProgramChange {
    int64_t tick = 0;
    int channel = 0;
    int bank = 0;
    int program = 0;
};

struct MidiFileScan {
    bool valid = false;
    bool riff = false;      // RIFF RMID wrapper
    int format = 0;
    int trackCount = 0;
    int division = 0;       // ticks per quarter, or fps * ticksPerFrame when smpte
    bool smpte = false;
    double smpteTickSeconds = 0.0;
    int smpteFps = 0;
    int smpteTicksPerFrame = 0;
    int64_t totalTicks = 0;
    uint16_t channelMask = 0;
    std::vector<MidiTempoChange> tempo;
    std::vector<MidiProgramChange> programChanges;
    std::string trackName;
    std::string copyright;
    // Tick of the first "loopstart"/"loopend" marker pair, or -1 when absent.
    int64_t loopStartTick = -1;
    int64_t loopEndTick = -1;

    // Tempo map is sorted by tick and tempo[0] wins ties at tick 0.
    void finish();
    double ticksToSeconds(int64_t ticks) const;
    int64_t secondsToTicks(double seconds) const;
};

// Accepts an SMF or a RIFF RMID wrapping one.
bool scanMidiFile(const std::vector<uint8_t>& bytes, MidiFileScan& out);

#endif //SILICONPLAYER_MIDIFILESCAN_H
