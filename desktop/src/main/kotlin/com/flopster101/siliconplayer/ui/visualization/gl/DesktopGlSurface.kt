package com.flopster101.siliconplayer.ui.visualization.gl

import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.VisualizationChannelScopeTextFont
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationSurface
import java.awt.Font
import java.nio.ByteBuffer

object DesktopGlSurface : OffscreenVisualizationSurface {
    init {
        NativeBridge
    }

    external fun nativeInit(visHandle: Long): Long
    external fun nativeRenderFrame(
        hostHandle: Long,
        visHandle: Long,
        width: Int,
        height: Int,
        density: Float,
        pixelBuffer: ByteBuffer,
        captureOutput: Boolean,
        asyncReadback: Boolean
    ): Boolean
    external fun nativeDestroy(hostHandle: Long, visHandle: Long)

    override fun initialize(visualizerHandle: Long): Long = nativeInit(visualizerHandle)

    override fun renderFrame(
        surfaceHandle: Long,
        visualizerHandle: Long,
        width: Int,
        height: Int,
        density: Float,
        pixels: ByteBuffer,
        captureOutput: Boolean,
        asyncReadback: Boolean,
        fadeGain: Float
    ): Boolean = nativeRenderFrame(
        surfaceHandle, visualizerHandle, width, height, density, pixels, captureOutput, asyncReadback
    )

    override fun close(surfaceHandle: Long, visualizerHandle: Long) {
        nativeDestroy(surfaceHandle, visualizerHandle)
    }

    override fun prepareTextAtlas(
        surfaceHandle: Long,
        visualizerHandle: Long,
        font: VisualizationChannelScopeTextFont
    ): Boolean {
        val resourcePath = when (font) {
            VisualizationChannelScopeTextFont.System -> null
            VisualizationChannelScopeTextFont.RaccoonSerif -> "/font/raccoon_serif_base.ttf"
            VisualizationChannelScopeTextFont.RaccoonMono -> "/font/raccoon_serif_mono.ttf"
            VisualizationChannelScopeTextFont.RetroCuteMono -> "/font/retro_pixel_cute_mono.ttf"
            VisualizationChannelScopeTextFont.RetroThick -> "/font/retro_pixel_thick.ttf"
            VisualizationChannelScopeTextFont.Tiny5Mono -> "/font/tiny5_mono.ttf"
            VisualizationChannelScopeTextFont.Tiny5Code -> "/font/tiny5_code.ttf"
            VisualizationChannelScopeTextFont.Fairfax -> "/font/fairfax.ttf"
            VisualizationChannelScopeTextFont.FairfaxSm -> "/font/fairfax_sm.ttf"
            VisualizationChannelScopeTextFont.FairfaxHax -> "/font/fairfax_hax.ttf"
            VisualizationChannelScopeTextFont.FairfaxSerif -> "/font/fairfax_serif.ttf"
            VisualizationChannelScopeTextFont.Scientifica -> "/font/scientifica.ttf"
            VisualizationChannelScopeTextFont.ScientificaBold -> "/font/scientifica_bold.ttf"
        }
        val atlas = DesktopGlFontAtlas.createAtlasUploadData(
            fontName = Font.SANS_SERIF,
            fontResourcePath = resourcePath,
            baseFontSizePx = 32f
        )
        SiliconVisNativeBridge.nativeSetFontAtlas(
            handle = visualizerHandle,
            byteBuffer = atlas.pixelBuffer,
            width = atlas.width,
            height = atlas.height,
            baseFontSizePx = atlas.baseFontSizePx,
            lineHeightPx = atlas.lineHeightPx,
            glyphBuffer = atlas.glyphBuffer,
            glyphCount = atlas.glyphCount
        )
        return true
    }
}
