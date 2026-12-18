#pragma once

#include <cstdint>
#include <string>
#include <vector>

class AudioEngine;

AudioEngine* getGlobalAudioEngine();
AudioEngine* sp_engine_ensure();
void sp_engine_set_offline_render_mode(bool enabled);
bool sp_engine_offline_render_mode();

void sp_uade_set_runtime_paths(const std::string& baseDir, const std::string& corePath);
void sp_uade_clear_runtime_paths();
bool sp_uade_get_runtime_paths(std::string& baseDir, std::string& corePath);

struct SpProbeMetadata {
    std::string title;
    std::string artist;
    std::string album;
    double durationSeconds = 0.0;
};

bool sp_probe_track_metadata(const char* path, int subtuneIndex, SpProbeMetadata& out);
bool sp_probe_track_artwork(const char* path, std::vector<uint8_t>& out);
