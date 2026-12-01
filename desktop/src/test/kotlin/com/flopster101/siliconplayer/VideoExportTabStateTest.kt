package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportExecutionState
import com.flopster101.siliconplayer.export.AudioExportPlatformAdapter
import com.flopster101.siliconplayer.export.AudioExportUiRequest
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.ui.dialogs.VideoExportTabState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExportTabStateTest {

    @Test
    fun encoderSelectionDrivesTheAvailableVideoCodecSets() {
        val platform = FakeVideoPlatform(
            mediaCodecVideo = listOf(VideoExportCodec.H264, VideoExportCodec.Hevc),
            ffmpegVideo = listOf(VideoExportCodec.H264, VideoExportCodec.Hevc, VideoExportCodec.Av1),
            ffmpegAudio = listOf(VideoExportAudioCodec.Aac, VideoExportAudioCodec.Opus)
        )
        val state = VideoExportTabState(source(), platform, listOf(VisualizationMode.ChannelScope))

        assertEquals(AudioExportEncoder.MediaCodec, state.encoder)
        assertEquals(listOf(VideoExportCodec.H264, VideoExportCodec.Hevc), state.videoCodecs)
        assertEquals(listOf(VideoExportAudioCodec.Aac), state.videoAudioCodecs)
        assertTrue(state.canExport)

        state.changeEncoder(AudioExportEncoder.ExternalFfmpeg)
        assertEquals(
            listOf(VideoExportCodec.H264, VideoExportCodec.Hevc, VideoExportCodec.Av1),
            state.videoCodecs
        )
        assertEquals(
            listOf(VideoExportAudioCodec.Aac, VideoExportAudioCodec.Opus),
            state.videoAudioCodecs
        )
        assertTrue(state.canExport)
    }

    @Test
    fun switchingBackToMediaCodecSnapsUnsupportedSelections() {
        val platform = FakeVideoPlatform(
            mediaCodecVideo = listOf(VideoExportCodec.H264),
            ffmpegVideo = listOf(VideoExportCodec.H264, VideoExportCodec.Av1),
            ffmpegAudio = listOf(VideoExportAudioCodec.Aac, VideoExportAudioCodec.Opus)
        )
        val state = VideoExportTabState(source(), platform, listOf(VisualizationMode.ChannelScope))
        state.changeEncoder(AudioExportEncoder.ExternalFfmpeg)
        state.videoCodec = VideoExportCodec.Av1
        state.audioCodec = VideoExportAudioCodec.Opus

        state.changeEncoder(AudioExportEncoder.MediaCodec)

        assertEquals(VideoExportCodec.H264, state.videoCodec)
        assertEquals(VideoExportAudioCodec.Aac, state.audioCodec)
        assertTrue(state.canExport)
    }

    private fun source() = AudioExportDialogSource(
        sourceId = "fixtures/example.pt3",
        filePath = "fixtures/example.pt3",
        title = "Example",
        artist = "",
        decoderName = "libopenmpt",
        subtuneIndex = 0,
        subtuneCount = 1,
        durationSeconds = 42.0
    )
}

private class FakeVideoPlatform(
    private val mediaCodecVideo: List<VideoExportCodec>,
    private val ffmpegVideo: List<VideoExportCodec>,
    private val ffmpegAudio: List<VideoExportAudioCodec>
) : AudioExportPlatformAdapter {
    override val executionState = AudioExportExecutionState()
    override val encoders = listOf(
        AudioExportEncoder.MediaCodec,
        AudioExportEncoder.ExternalFfmpeg
    )
    override val videoExportSupported = true
    override val externalBinaryLocation = "fixtures/ffmpeg"
    override val externalBinaryLabel = "ffmpeg"
    override val externalBinaryActionLabel = "Import"
    override val destinationLocation = "fixtures/out.mp4"
    override val destinationLabel: String? = null
    override val destinationDescription: String? = null

    override fun videoCodecsFor(encoder: AudioExportEncoder): List<VideoExportCodec> =
        when (encoder) {
            AudioExportEncoder.MediaCodec -> mediaCodecVideo
            AudioExportEncoder.ExternalFfmpeg -> ffmpegVideo
            else -> emptyList()
        }

    override fun videoAudioCodecsFor(encoder: AudioExportEncoder): List<VideoExportAudioCodec> =
        when (encoder) {
            AudioExportEncoder.MediaCodec -> listOf(VideoExportAudioCodec.Aac)
            AudioExportEncoder.ExternalFfmpeg -> ffmpegAudio
            else -> emptyList()
        }

    override fun chooseExternalBinary() = Unit
    override fun chooseDestination(suggestedFileName: String) = Unit
    override fun resetDestination(suggestedFileName: String) = Unit
    override fun setDestination(location: String) = Unit
    override fun startExport(request: AudioExportUiRequest) = Unit
    override fun cancelExport() = Unit
}
