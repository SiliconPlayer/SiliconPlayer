#pragma once

#include "vis_types.h"
#include <stddef.h>

#ifdef __cplusplus
namespace silicon::vis { class IVisualizerRenderer; }
#endif

#if defined(_WIN32) || defined(__CYGWIN__)
  #if defined(SILICON_VIS_BUILDING_DLL)
    #define SILICON_VIS_API __declspec(dllexport)
  #else
    #define SILICON_VIS_API __declspec(dllimport)
  #endif
#else
  #if defined(__GNUC__) && __GNUC__ >= 4
    #define SILICON_VIS_API __attribute__((visibility("default")))
  #else
    #define SILICON_VIS_API
  #endif
#endif

#ifdef __cplusplus
extern "C" {
#endif

typedef void* SiliconVisHandle;

// Engine lifecycle
SILICON_VIS_API SiliconVisHandle silicon_vis_create(void);
SILICON_VIS_API void silicon_vis_destroy(SiliconVisHandle handle);

SILICON_VIS_API bool silicon_vis_init_gl(SiliconVisHandle handle);
SILICON_VIS_API void silicon_vis_resize(SiliconVisHandle handle, int32_t widthPx, int32_t heightPx, float density);
SILICON_VIS_API void silicon_vis_release_gl(SiliconVisHandle handle);
SILICON_VIS_API void silicon_vis_set_audio_provider(SiliconVisHandle handle, void* audioProvider);

// Vulkan Probing & Diagnostics
SILICON_VIS_API bool silicon_vis_vulkan_is_supported(void);
SILICON_VIS_API int32_t silicon_vis_vulkan_get_tier(void);
SILICON_VIS_API uint32_t silicon_vis_vulkan_get_api_version(void);
SILICON_VIS_API const char* silicon_vis_vulkan_get_device_name(void);

// Vulkan Lifecycle & Rendering
SILICON_VIS_API bool silicon_vis_init_vulkan(SiliconVisHandle handle, void* nativeWindow, uint32_t width, uint32_t height);
SILICON_VIS_API void silicon_vis_resize_vulkan(SiliconVisHandle handle, uint32_t width, uint32_t height, float density);
SILICON_VIS_API void silicon_vis_release_vulkan(SiliconVisHandle handle);
SILICON_VIS_API bool silicon_vis_render_vulkan(SiliconVisHandle handle);
SILICON_VIS_API bool silicon_vis_readback_vulkan(SiliconVisHandle handle, void* outRgbaBuffer, size_t bufferSize);
SILICON_VIS_API bool silicon_vis_take_transition_snapshot(SiliconVisHandle handle);
SILICON_VIS_API void silicon_vis_release_transition_snapshot(SiliconVisHandle handle);
SILICON_VIS_API void silicon_vis_set_transition(SiliconVisHandle handle, float offsetX, float alpha);
SILICON_VIS_API void silicon_vis_draw_transition(SiliconVisHandle handle);

// Mode selection
SILICON_VIS_API void silicon_vis_set_mode(SiliconVisHandle handle, SiliconVisMode mode);
SILICON_VIS_API SiliconVisMode silicon_vis_get_mode(SiliconVisHandle handle);

// Background Artwork & Fallback
SILICON_VIS_API void silicon_vis_set_artwork_pixels(SiliconVisHandle handle, const uint8_t* rgbaPixels, int32_t width, int32_t height);
SILICON_VIS_API void silicon_vis_clear_artwork(SiliconVisHandle handle);
SILICON_VIS_API void silicon_vis_set_icon_pixels(SiliconVisHandle handle, const uint8_t* rgbaPixels, int32_t width, int32_t height);
SILICON_VIS_API void silicon_vis_clear_icon(SiliconVisHandle handle);
SILICON_VIS_API void silicon_vis_set_artwork_theme(SiliconVisHandle handle, uint32_t primaryColorArgb, uint32_t surfaceColorArgb, int32_t placeholderIconType);
SILICON_VIS_API void silicon_vis_set_contrast_mode(SiliconVisHandle handle, SiliconVisContrastMode contrastMode);
SILICON_VIS_API void silicon_vis_set_contrast_scrim(SiliconVisHandle handle, uint32_t argb);
SILICON_VIS_API void silicon_vis_set_show_artwork_background(SiliconVisHandle handle, bool show);
// Target state for the monochrome fallback backdrop; the renderer eases toward it.
SILICON_VIS_API void silicon_vis_set_backdrop_monochrome(SiliconVisHandle handle, bool enabled);
SILICON_VIS_API void silicon_vis_set_visual_alpha(SiliconVisHandle handle, float alpha);
SILICON_VIS_API void silicon_vis_set_channel_scope_antialias_method(SiliconVisHandle handle, int32_t method);
// Offscreen FBO the frame resolves into instead of the window surface (0 = window).
SILICON_VIS_API void silicon_vis_set_render_target_fbo(SiliconVisHandle handle, uint32_t fbo);

// Font Atlas
SILICON_VIS_API void silicon_vis_set_font_atlas(
    SiliconVisHandle handle,
    const uint8_t* rgbaPixels,
    int32_t width,
    int32_t height,
    float baseFontSizePx,
    float lineHeightPx,
    const void* glyphs,
    int32_t glyphCount
);

// Audio Feeds
SILICON_VIS_API void silicon_vis_push_pcm(SiliconVisHandle handle, const float* pcmInterleaved, int32_t frames, int32_t channels, int32_t sampleRate);
SILICON_VIS_API void silicon_vis_push_fft(SiliconVisHandle handle, const float* magnitudes, int32_t binCount);
SILICON_VIS_API void silicon_vis_set_vu_levels(SiliconVisHandle handle, float left, float right);
SILICON_VIS_API void silicon_vis_push_channel_scope_history(SiliconVisHandle handle, int32_t channel, const float* history, int32_t sampleCount);
SILICON_VIS_API void silicon_vis_push_channel_scope_all_histories(SiliconVisHandle handle, int32_t channelCount, int32_t samplesPerChannel, const float* flatData);
SILICON_VIS_API void silicon_vis_set_channel_scope_text_states(SiliconVisHandle handle, const SiliconVisChannelTextState* states, int32_t channelCount);
// Newline separated per-channel labels used for the row tag. Missing or empty
// entries fall back to "Ch N".
SILICON_VIS_API void silicon_vis_set_channel_scope_channel_names(SiliconVisHandle handle, const char* newlineSeparatedNames);

// Positional, newline separated names for the instrument/sample slots. Index 0
// is unused because tracker identifiers are 1-based.
SILICON_VIS_API void silicon_vis_set_channel_scope_identifier_names(SiliconVisHandle handle, const char* newlineSeparatedInstruments, const char* newlineSeparatedSamples);

// Which label slots a row shows; the auto-size search uses the same set.
// volumeFormat: 0 = follow each channel's provider base, 10/16 = force base.
SILICON_VIS_API void silicon_vis_set_channel_scope_text_fields(
    SiliconVisHandle handle,
    bool showChannel,
    bool showNote,
    bool showVolume,
    bool showEffectPrimary,
    bool showEffectSecondary,
    bool showChip,
    bool showInstrument,
    bool showSample,
    int32_t noteFormat,
    int32_t volumeFormat = 0);
SILICON_VIS_API void silicon_vis_set_channel_scope_text_enabled(SiliconVisHandle handle, bool enabled);

// Options & Parameters
SILICON_VIS_API void silicon_vis_set_channel_scope_options(
    SiliconVisHandle handle,
    SiliconVisChannelLayout layout,
    SiliconVisTextAnchor anchor,
    SiliconVisVuAnchor vuAnchor,
    bool vuEnabled,
    int32_t textSizeSp,
    float paddingPx,
    uint32_t gridColorArgb,
    float gridWidthPx,
    uint32_t lineColorArgb,
    float lineWidthPx,
    uint32_t vuColorArgb,
    const SiliconVisTextPalette* palette,
    bool shadowEnabled,
    bool hideWhenOverflow,
    int32_t windowMs,
    int32_t gainPercent,
    bool dcRemovalEnabled,
    int32_t triggerMode,
    int32_t triggerAlgorithm,
    SiliconVisWaveRenderMode waveRenderMode,
    bool waveformClipping = true
);

SILICON_VIS_API void silicon_vis_set_oscilloscope_options(
    SiliconVisHandle handle,
    bool stereo,
    int32_t windowMs,
    int32_t triggerMode,
    uint32_t waveColorArgb,
    float lineWidthPx,
    uint32_t gridColorArgb,
    float gridWidthPx,
    bool showCenterLine,
    bool showGrid
);

SILICON_VIS_API void silicon_vis_set_bars_options(
    SiliconVisHandle handle,
    int32_t barCount,
    float smoothing,
    uint32_t startColorArgb,
    uint32_t endColorArgb,
    float cornerRadiusPx,
    bool showFrequencyGuide,
    uint32_t guideColorArgb
);

SILICON_VIS_API void silicon_vis_set_vu_meters_options(
    SiliconVisHandle handle,
    bool stereo,
    int anchor,
    float smoothing,
    uint32_t fillColorArgb,
    uint32_t trackColorArgb,
    uint32_t labelColorArgb
);

SILICON_VIS_API void silicon_vis_set_starfield_options(
    SiliconVisHandle handle,
    int32_t starCount,
    float speed,
    float fov,
    float nearPlane,
    uint32_t starColorArgb,
    float baseSizePx,
    float sizeGrowth,
    float farDim,
    float softness,
    float beatGlow,
    float glowSize,
    float trailPersistence,
    bool streaks,
    float streakLength,
    float centerX,
    float centerY,
    bool autoDrift,
    bool beatFollow,
    float reactSpeed,
    float flash,
    bool squareStars
);

// Render frame (calls active visualizer + background inside current GL context)
SILICON_VIS_API void silicon_vis_render(SiliconVisHandle handle);

#ifdef __cplusplus
} // extern "C"

namespace silicon::vis {
class IVisualizationAudioProvider;
// Registers a plugin renderer; the pipeline takes ownership and keys it by
// renderer->getMode(). Custom modes start at SILICON_VIS_MODE_CUSTOM_PLUGIN.
SILICON_VIS_API void silicon_vis_register_plugin_renderer(SiliconVisHandle handle, IVisualizerRenderer* renderer);
// Returns the audio provider attached via silicon_vis_set_audio_provider, or null.
SILICON_VIS_API IVisualizationAudioProvider* silicon_vis_get_audio_provider(SiliconVisHandle handle);
}
#endif
