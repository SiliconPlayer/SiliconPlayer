#pragma once

#include "silicon/vis/vis_types.h"
#include "silicon/vis/IVisualizerRenderer.h"
#include "silicon/vis/IVisualizationAudioProvider.h"
#include "gl/gl_artwork_renderer.h"
#include "gl/gl_transition_overlay.h"
#include "gl/gl_platform.h"
#include "renderers/channel_scope_renderer.h"
#include "renderers/oscilloscope_renderer.h"
#include "renderers/bars_renderer.h"
#include "renderers/starfield_renderer.h"
#include "renderers/vu_meters_renderer.h"
#include <memory>
#include <unordered_map>
#include <vector>

namespace silicon::vis::vk {
class SiliconVisVulkanPipeline;
}

namespace silicon::vis {

class SiliconVisPipeline {
public:
    SiliconVisPipeline();
    ~SiliconVisPipeline();

    bool initGl();
    void resize(int32_t widthPx, int32_t heightPx, float density);
    void releaseGl();

    void setAudioProvider(IVisualizationAudioProvider* provider) { audioProvider_ = provider; }
    IVisualizationAudioProvider* getAudioProvider() const { return audioProvider_; }

    void setMode(SiliconVisMode mode);
    SiliconVisMode getMode() const { return currentMode_; }

    void registerPluginRenderer(VisualizerRendererPtr renderer);

    // Background & Artwork
    void setArtworkPixels(const uint8_t* rgbaPixels, int32_t width, int32_t height);
    void clearArtwork();
    void setIconPixels(const uint8_t* rgbaPixels, int32_t width, int32_t height);
    void clearIcon();
    void setArtworkTheme(uint32_t primaryColorArgb, uint32_t surfaceColorArgb, int32_t placeholderIconType);
    void setContrastMode(SiliconVisContrastMode contrastMode);
    void setContrastScrim(uint32_t argb);
    void setShowArtworkBackground(bool show);
    void setBackdropMonochrome(bool enabled);
    // Offscreen FBO the frame resolves into instead of the window surface
    // (0 = window). Hosts the channel-scope transition's scene texture.
    void setRenderTargetFbo(GLuint fbo) { targetFbo_ = fbo; }
    // 0 = hardware MSAA resolve, 1 = feathered fast lines in-shader.
    void setChannelScopeAntialiasMethod(int32_t method);

    // Font Atlas
    void setFontAtlas(
        const uint8_t* rgbaPixels,
        int32_t width,
        int32_t height,
        float baseFontSizePx,
        float lineHeightPx,
        const gl::Glyph* glyphs,
        int32_t glyphCount
    );

    void setVisualAlpha(float alpha) { visualAlpha_ = std::max(0.0f, std::min(1.0f, alpha)); }

    // Audio feeds
    void pushPcm(const float* pcmInterleaved, int32_t frames, int32_t channels, int32_t sampleRate);
    void pushFft(const float* magnitudes, int32_t binCount);
    void setVuLevels(float left, float right);
    void pushChannelScopeHistory(int32_t channel, const float* history, int32_t sampleCount);
    void pushChannelScopeAllHistories(int32_t channelCount, int32_t samplesPerChannel, const float* flatData);
    void setChannelScopeTextStates(const SiliconVisChannelTextState* states, int32_t count);
    void setChannelScopeChannelNames(const char* newlineSeparatedNames);
    void setChannelScopeIdentifierNames(const char* instruments, const char* samples);
    void setChannelScopeTextEnabled(bool enabled);
    void setChannelScopeTextFields(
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

    // Options
    ChannelScopeRenderer& getChannelScopeRenderer() { return channelScope_; }
    OscilloscopeRenderer& getOscilloscopeRenderer() { return oscilloscope_; }
    BarsRenderer& getBarsRenderer() { return bars_; }
    StarfieldRenderer& getStarfieldRenderer() { return starfield_; }
    VuMetersRenderer& getVuMetersRenderer() { return vuMeters_; }

    void render();

    // Vulkan Lifecycle & Rendering
    bool initVulkan(uint32_t width, uint32_t height, void* nativeWindow = nullptr);
    void resizeVulkan(uint32_t width, uint32_t height, float density);
    void releaseVulkan();
    // Renders via Vulkan. Returns false when the platform surface was
    // lost and only a full surface re-init can recover (swapchain
    // recreation is already exhausted inside).
    bool renderVulkan();
    bool readbackVulkan(void* outRgbaBuffer, size_t bufferSize);
    bool isVulkanReady() const;
    // Snapshot of the last presented frame, shared by both backends: the host
    // arms it when the decoder swaps and feeds the slide/fade alpha after.
    bool takeTransitionSnapshot();
    void releaseTransitionSnapshot();
    void setTransition(float offsetX, float alpha);
    // Draws the snapshot into the bound framebuffer: the host calls this once
    // its own compositing is done, so the fade is not blended twice.
    void drawTransition();

private:
    IVisualizerRenderer* getActiveRenderer();
    bool renderStarfieldVulkan();
    bool ensureMsaaTarget(int32_t width, int32_t height);
    void releaseMsaaTarget();
    bool wantsMsaa() const;

    int32_t widthPx_ = 0;
    int32_t heightPx_ = 0;
    float density_ = 1.0f;
    bool glInitialized_ = false;
    float visualAlpha_ = 1.0f;
    GLuint targetFbo_ = 0;
    float transitionOffsetX_ = 0.0f;
    float transitionAlpha_ = 0.0f;
    gl::GlTransitionOverlay transitionOverlay_;

    // Multisampled offscreen target every mode resolves through when
    // the GPU offers multisampling; falls back to direct rendering.
    GLuint msaaFbo_ = 0;
    GLuint msaaColorRb_ = 0;
    GLuint msaaDepthRb_ = 0;
    int32_t msaaWidth_ = 0;
    int32_t msaaHeight_ = 0;
    int msaaSamples_ = 0;
    int msaaMaxSamples_ = 0;
    bool msaaProbed_ = false;
    bool msaaSupported_ = false;
    bool msaaStarfieldBlocked_ = false;

    // 0 = hardware MSAA resolve, 1 = feathered fast lines (no FBO).
    int32_t scopeAntialiasMethod_ = 0;

    bool probeMsaaSupport();

    SiliconVisMode currentMode_ = SILICON_VIS_MODE_NONE;
    IVisualizationAudioProvider* audioProvider_ = nullptr;

    std::vector<float> nativeWaveformL_;
    std::vector<float> nativeWaveformR_;
    std::vector<float> nativeFftBars_;
    std::vector<float> nativeFlatScope_;
    std::vector<int32_t> nativeTextStates_;

    gl::GlArtworkRenderer artworkRenderer_;
    ChannelScopeRenderer channelScope_;
    OscilloscopeRenderer oscilloscope_;
    BarsRenderer bars_;
    StarfieldRenderer starfield_;
    VuMetersRenderer vuMeters_;

    std::unordered_map<int32_t, VisualizerRendererPtr> pluginRenderers_;

    std::unique_ptr<vk::SiliconVisVulkanPipeline> vulkanPipeline_;
    uint32_t surfaceColorArgb_ = 0xFF000000;
    uint32_t primaryColorArgb_ = 0xFFFFFFFF;
    int32_t placeholderIconType_ = 1;
    SiliconVisContrastMode contrastMode_ = SILICON_VIS_CONTRAST_NONE;
    uint32_t contrastScrimArgb_ = 0xFF000000;
    bool showArtworkBackground_ = true;
    bool backdropMonochrome_ = false;

    std::vector<uint8_t> cachedArtworkRgba_;
    int32_t cachedArtworkWidth_ = 0;
    int32_t cachedArtworkHeight_ = 0;

    std::vector<uint8_t> cachedIconRgba_;
    int32_t cachedIconWidth_ = 0;
    int32_t cachedIconHeight_ = 0;

    std::vector<uint8_t> customFontRgba_;
    int32_t customFontWidth_ = 0;
    int32_t customFontHeight_ = 0;
};

} // namespace silicon::vis
