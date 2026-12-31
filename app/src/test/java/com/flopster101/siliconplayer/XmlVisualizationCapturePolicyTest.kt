package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.xml.shell.shouldCaptureXmlChannelScope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XmlVisualizationCapturePolicyTest {
    @Test
    fun keepsCaptureAliveWhenPlayerCollapsesToMiniPlayer() {
        assertTrue(
            shouldCaptureXmlChannelScope(
                hasSupportedDecoder = true,
                visualizationMode = VisualizationMode.ChannelScope,
                isPlayerSurfaceVisible = true
            )
        )
    }

    @Test
    fun disablesCaptureWhenSurfaceHiddenOrSwitchingMode() {
        assertFalse(shouldCaptureXmlChannelScope(false, VisualizationMode.ChannelScope, true))
        assertFalse(shouldCaptureXmlChannelScope(true, VisualizationMode.ChannelScope, false))
        assertFalse(shouldCaptureXmlChannelScope(true, VisualizationMode.Bars, true))
    }
}
