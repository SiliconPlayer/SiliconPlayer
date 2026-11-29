package com.flopster101.siliconplayer.desktop

import androidx.compose.ui.graphics.ImageBitmap
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationRenderer
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationRendererFactory
import com.flopster101.siliconplayer.ui.visualization.StaticVisualizationExportThemeProvider
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeNameSource

internal object DesktopOffscreenVisualizationRendererFactory : OffscreenVisualizationRendererFactory {
    override fun create(
        mode: VisualizationMode,
        prefs: AppPreferences,
        decoderName: String,
        width: Int,
        height: Int,
        channelScopeAntialiasMethod: VisualizationChannelScopeAntialiasMethod?,
        channelScopeTriggerMode: VisualizationOscTriggerMode?,
        artwork: ImageBitmap?,
        preferVulkan: Boolean
    ): OffscreenVisualizationRenderer {
        return OffscreenVisualizationRenderer(
            mode = mode,
            prefs = prefs,
            decoderName = decoderName,
            width = width,
            height = height,
            surface = DesktopOffscreenSurface(
                width, height, preferVulkan && mode != VisualizationMode.ProjectM
            ),
            bridge = DesktopOffscreenVisualizationBridge,
            themeProvider = StaticVisualizationExportThemeProvider(prefs),
            nameSource = if (mode == VisualizationMode.ChannelScope) {
                DesktopChannelScopeNameSource
            } else null,
            artwork = artwork,
            channelScopeAntialiasMethod = channelScopeAntialiasMethod,
            channelScopeTriggerMode = channelScopeTriggerMode,
            asyncReadback = true
        )
    }
}
