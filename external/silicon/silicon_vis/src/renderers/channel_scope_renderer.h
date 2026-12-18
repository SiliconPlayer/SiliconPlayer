#pragma once

#include "silicon/vis/IVisualizerRenderer.h"
#include "gl/gl_primitives.h"
#include "gl/gl_font_atlas.h"
#include "ChannelScopeTrigger.h"
#include <algorithm>
#include <chrono>
#include <string>
#include <vector>

namespace silicon::vis {

class ChannelScopeRenderer : public IVisualizerRenderer {
public:
    ChannelScopeRenderer();
    ~ChannelScopeRenderer() override { releaseGl(); }

    SiliconVisMode getMode() const override { return SILICON_VIS_MODE_CHANNEL_SCOPE; }
    const char* getName() const override { return "Channel Scope"; }

    bool initGl() override;
    void resize(int32_t widthPx, int32_t heightPx, float density = 1.0f) override;
    void render() override;
    void releaseGl() override;

    void setAlpha(float alpha) override {
        alpha_ = alpha;
        flatRenderer_.setAlpha(alpha);
        waveRenderer_.setAlpha(alpha);
    }

    void renderVk(
        void* cmdBuffer,
        void* pipelines,
        void* dynamicVertexBuffer,
        uint64_t fontDescriptorSet,
        float width,
        float height
    );

    void setOptions(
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
        int32_t windowMs = 30,
        int32_t gainPercent = 100,
        bool dcRemovalEnabled = true,
        int32_t triggerMode = 0,
        int32_t triggerAlgorithm = 0,
        int32_t waveRenderMode = 1,
        bool waveformClipping = true
    );

    int32_t getWindowMs() const { return windowMs_; }
    int32_t getGainPercent() const { return gainPercent_; }
    bool isDcRemovalEnabled() const { return dcRemovalEnabled_; }
    bool isWaveformClippingEnabled() const { return waveformClipping_; }
    int32_t getTriggerMode() const { return triggerMode_; }
    int32_t getTriggerAlgorithm() const { return triggerAlgorithm_; }
    int32_t getWaveRenderMode() const { return waveRenderMode_; }
    void setFastLinesEnabled(bool enabled) { fastLinesEnabled_ = enabled; }

    void setChannelHistory(int32_t channel, const float* history, int32_t sampleCount);
    void setAllChannelHistories(
        int32_t channelCount,
        int32_t samplesPerChannel,
        const float* flatData,
        int32_t displaySamplesPerChannel = 0,
        int32_t triggerWidthSamples = 0
    );
    void setTextStates(const SiliconVisChannelTextState* states, int32_t count);
    void setChannelNames(const char* newlineSeparatedNames);
    void setIdentifierNames(
        const char* newlineSeparatedInstruments,
        const char* newlineSeparatedSamples
    );
    void setTextFields(
        bool showChannel,
        bool showNote,
        bool showVolume,
        bool showEffectPrimary,
        bool showEffectSecondary,
        bool showChip,
        bool showInstrument,
        bool showSample,
        int32_t noteFormat,
        int32_t volumeFormat = 0
    );
    void setTextEnabled(bool enabled) { textEnabled_ = enabled; }
    void setHeldTextTimeoutMs(int32_t ms) { heldTextTimeoutMs_ = std::clamp(ms, 0, 60000); }

    gl::GlFontAtlas& getFontAtlas() { return fontAtlas_; }

private:
    void resolveGrid(int channelCount, int& outCols, int& outRows) const;
    void buildGeometry();
    void buildTextGeometry();
    void drawVuBars();
    void drawText();

    struct TextSegment {
        std::string text;
        bool held = false;
    };
    struct TextFields {
        std::string channel;
        std::vector<TextSegment> noteSegments;
        std::vector<TextSegment> effectSegments;
        std::string volume;
        std::string chip;
        std::string identifier;
        bool volumeHeld = false;
    };

    struct SlotMetrics {
        float noteWidth = 0.0f;
        float volumeWidth = 0.0f;
        float effectWidth = 0.0f;
    };

    struct HeldSlot {
        std::string text;
        std::chrono::steady_clock::time_point holdUntil{};
        bool holding = false;
    };
    struct ChordSlot {
        int32_t note = -1; // encoded key+1
        bool active = false;
        std::chrono::steady_clock::time_point decayUntil{};
    };
    struct EffectSlot {
        int32_t letter = 0;
        int32_t param = -1;
        bool active = false;
        std::chrono::steady_clock::time_point decayUntil{};
    };
    struct HeldSlots {
        std::vector<ChordSlot> chordSlots;
        std::vector<EffectSlot> effectSlots;
        HeldSlot volume;
    };

    static std::vector<std::string> splitNewlineSeparated(const char* text);
    std::string lookupChannelName(int32_t channel, const SiliconVisChannelTextState* state) const;
    std::string applyHold(
        HeldSlot& slot,
        const std::string& text,
        bool isOff,
        std::chrono::steady_clock::time_point now,
        bool& held
    );
    TextFields buildTextFields(
        int32_t channel,
        int32_t sideCounts[2],
        std::chrono::steady_clock::time_point now
    );
    int effectSlotCount() const;

    float updateVuLevel(int channel, const std::vector<float>& history, float deltaSeconds);
    int computeAutoTextSizeSp(int selectedSp, int minimumSp, float cellWidthDp, float paddingDp) const;
    float estimateTextWidthDp(int sp, float paddingDp) const;
    SlotMetrics measureSlotMetrics(float scale) const;

    int32_t widthPx_ = 0;
    int32_t heightPx_ = 0;
    float density_ = 1.0f;

    SiliconVisChannelLayout layout_ = SILICON_VIS_LAYOUT_AUTO;
    SiliconVisTextAnchor anchor_ = SILICON_VIS_TEXT_ANCHOR_TOP_LEFT;
    SiliconVisVuAnchor vuAnchor_ = SILICON_VIS_VU_ANCHOR_TOP;
    bool vuEnabled_ = true;
    int32_t textSizeSp_ = 8;
    float paddingPx_ = 6.0f;
    uint32_t gridColorArgb_ = 0x66FFFFFF;
    float gridWidthPx_ = 1.0f;
    uint32_t lineColorArgb_ = 0xFF80D8FF;
    float lineWidthPx_ = 1.5f;
    uint32_t vuColorArgb_ = 0xFF76FF03;
    SiliconVisTextPalette palette_{};
    bool shadowEnabled_ = true;
    bool hideWhenOverflow_ = false;
    int32_t windowMs_ = 30;
    int32_t gainPercent_ = 100;
    bool dcRemovalEnabled_ = true;
    bool waveformClipping_ = true;
    int32_t triggerMode_ = 0;
    int32_t triggerAlgorithm_ = 0;
    ChannelScopeTrigger triggerEngine_;
    int32_t waveRenderMode_ = 1;
    bool fastLinesEnabled_ = false;
    float alpha_ = 1.0f;
    std::chrono::steady_clock::time_point lastVuUpdate_{};
    std::vector<float> vuLevels_;

    std::vector<std::vector<float>> channelHistories_;
    std::vector<SiliconVisChannelTextState> textStates_;
    std::vector<HeldSlots> heldSlots_;
    int32_t heldTextTimeoutMs_ = 2000;
    std::vector<std::string> channelNames_;
    std::vector<std::string> instrumentNames_;
    std::vector<std::string> sampleNames_;
    bool textEnabled_ = false;
    bool showChannel_ = true;
    bool showNote_ = true;
    bool showVolume_ = true;
    bool showEffectPrimary_ = true;
    bool showEffectSecondary_ = false;
    bool showChip_ = false;
    bool showInstrument_ = false;
    bool showSample_ = false;
    int32_t noteFormat_ = 0;
    int32_t volumeFormat_ = 0;

    gl::GlFlatColorRenderer flatRenderer_;
    gl::GlWaveLineRenderer waveRenderer_;
    gl::GlFontAtlas fontAtlas_;
    gl::GlTextBatchBuilder textBatcher_;
    gl::GlTextProgram textProgram_;

    std::vector<float> gridVertices_;
    std::vector<float> waveformVertices_;
    std::vector<float> vuTrackVertices_;
    std::vector<float> vuFillVertices_;
};

} // namespace silicon::vis
