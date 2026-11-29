package com.flopster101.siliconplayer.desktop

import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationBridge
import com.flopster101.siliconplayer.ui.visualization.VisualizationConfigSink
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeTextSetters
import com.flopster101.siliconplayer.ui.visualization.gl.DesktopChannelScopeTextSetters
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisConfigSink
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge

internal object DesktopOffscreenVisualizationBridge : OffscreenVisualizationBridge {
    override fun setVisualizationActive(
        mode: VisualizationMode,
        decoderName: String,
        active: Boolean
    ) {
        if (mode != VisualizationMode.ChannelScope) return
        NativeBridge.setCoreOption(
            com.flopster101.siliconplayer.pluginNameForCoreName(decoderName) ?: decoderName,
            "visualization.channel_scope_active",
            active.toString()
        )
        NativeBridge.setChannelScopeVisualizerActive(active)
    }

    override fun createVisualizer(): Long = SiliconVisNativeBridge.nativeCreate()

    override fun attachAudioEngine(visualizerHandle: Long) {
        NativeBridge.attachAudioEngineToVisualizer(visualizerHandle)
    }

    override fun configSink(): VisualizationConfigSink = SiliconVisConfigSink

    override fun getChannelScopeTextState(maxChannels: Int): IntArray =
        NativeBridge.getChannelScopeTextState(maxChannels)

    override fun channelScopeTextSetters(visualizerHandle: Long): ChannelScopeTextSetters =
        DesktopChannelScopeTextSetters().also { it.handle = visualizerHandle }

    override fun destroyVisualizer(visualizerHandle: Long) {
        SiliconVisNativeBridge.nativeDestroy(visualizerHandle)
    }
}
