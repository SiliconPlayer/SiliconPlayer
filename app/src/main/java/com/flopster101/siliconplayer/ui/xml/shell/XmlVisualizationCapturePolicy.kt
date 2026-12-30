package com.flopster101.siliconplayer.ui.xml.shell

import com.flopster101.siliconplayer.VisualizationMode

internal fun shouldCaptureXmlChannelScope(
    hasSupportedDecoder: Boolean,
    visualizationMode: VisualizationMode,
    isPlayerSurfaceVisible: Boolean,
    isHostResumed: Boolean
): Boolean {
    return isPlayerSurfaceVisible &&
        isHostResumed &&
        visualizationMode == VisualizationMode.ChannelScope &&
        hasSupportedDecoder
}
