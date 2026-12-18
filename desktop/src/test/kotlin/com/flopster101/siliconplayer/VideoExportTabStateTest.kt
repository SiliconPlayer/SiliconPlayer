package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.export.AudioExportDestinationConflict
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportExecutionState
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportPlatformAdapter
import com.flopster101.siliconplayer.export.AudioExportUiRequest
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.VideoExportEncoderOption
import com.flopster101.siliconplayer.export.suggestedVideoExportFileName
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
        assertEquals(
            listOf(VideoExportCodec.H264, VideoExportCodec.Hevc),
            state.videoEncoders.map { it.codec }
        )
        assertEquals(listOf(VideoExportAudioCodec.Aac), state.videoAudioCodecs)
        assertTrue(state.canExport)

        state.changeEncoder(AudioExportEncoder.ExternalFfmpeg)
        assertEquals(
            listOf(VideoExportCodec.H264, VideoExportCodec.Hevc, VideoExportCodec.Av1),
            state.videoEncoders.map { it.codec }
        )
        assertEquals(listOf(VideoExportAudioCodec.Aac), state.videoAudioCodecs)

        state.changeContainer(VideoExportContainer.Mkv)
        assertEquals(
            listOf(VideoExportAudioCodec.Aac, VideoExportAudioCodec.Opus),
            state.videoAudioCodecs
        )
        assertTrue(state.canExport)
    }

    @Test
        fun conflictWithoutRenameStillPromptsWithOverwriteOnly() {
            val platform = FakeVideoPlatform(
                mediaCodecVideo = listOf(VideoExportCodec.H264),
                ffmpegVideo = listOf(VideoExportCodec.H264),
                ffmpegAudio = listOf(VideoExportAudioCodec.Aac),
                conflict = AudioExportDestinationConflict(
                    fileName = "Song.mp4",
                    displayLocation = "Movies",
                    renameAvailable = false
                ),
                renameAllowed = false
            )
            val state = VideoExportTabState(source(), platform, listOf(VisualizationMode.ChannelScope))

            val conflict = platform.destinationConflict()
            assertTrue(conflict != null)
            assertEquals(false, conflict!!.renameAvailable)
            assertEquals(false, platform.renameDestination("Song (2).mp4"))
                assertTrue(state.buildRequest("fixtures/out.mp4", overwriteExisting = true).overwriteExisting)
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
        state.videoEncoder = state.videoEncoders.first { it.codec == VideoExportCodec.Av1 }
        state.audioCodec = VideoExportAudioCodec.Opus

        state.changeEncoder(AudioExportEncoder.MediaCodec)

        assertEquals(VideoExportCodec.H264, state.videoEncoder.codec)
        assertEquals(VideoExportAudioCodec.Aac, state.audioCodec)
        assertTrue(state.canExport)
    }

    @Test
    fun theCodecListCarriesEveryInstalledEncoder() {
        val platform = FakeVideoPlatform(
            mediaCodecVideo = listOf(VideoExportCodec.H264),
            ffmpegVideo = listOf(VideoExportCodec.H264),
            ffmpegAudio = listOf(VideoExportAudioCodec.Aac),
            mediaCodecVideoEncoders = listOf(
                VideoExportEncoderOption(VideoExportCodec.H264, "H.264 (Exynos C2)", "c2.exynos.h264.encoder"),
                VideoExportEncoderOption(VideoExportCodec.H264, "H.264 (Android C2)", "c2.android.avc.encoder"),
                VideoExportEncoderOption(VideoExportCodec.Hevc, "HEVC (Exynos OMX)", "OMX.Exynos.HEVC.Encoder")
            )
        )
        val state = VideoExportTabState(source(), platform, listOf(VisualizationMode.ChannelScope))

        assertEquals(
            listOf(
                "H.264 (Exynos C2)",
                "H.264 (Android C2)",
                "HEVC (Exynos OMX)"
            ),
            state.videoEncoders.map { it.label }
        )
        state.videoEncoder = state.videoEncoders.last()

        val request = state.buildRequest("fixtures/out.mp4")
        assertEquals(VideoExportCodec.Hevc, request.videoCodec)
        assertEquals("OMX.Exynos.HEVC.Encoder", request.videoEncoderName)
    }

    @Test
    fun switchingEncodersKeepsTheChosenFormat() {
        val platform = FakeVideoPlatform(
            mediaCodecVideo = listOf(VideoExportCodec.H264, VideoExportCodec.Hevc),
            ffmpegVideo = listOf(VideoExportCodec.H264, VideoExportCodec.Hevc),
            ffmpegAudio = listOf(VideoExportAudioCodec.Aac),
            mediaCodecVideoEncoders = listOf(
                VideoExportEncoderOption(VideoExportCodec.H264, "H.264 (Exynos C2)", "c2.exynos.h264.encoder"),
                VideoExportEncoderOption(VideoExportCodec.Hevc, "HEVC (Exynos OMX)", "OMX.Exynos.HEVC.Encoder")
            )
        )
        val state = VideoExportTabState(source(), platform, listOf(VisualizationMode.ChannelScope))
        state.videoEncoder = state.videoEncoders.last()

        state.changeEncoder(AudioExportEncoder.ExternalFfmpeg)

        assertEquals(VideoExportCodec.Hevc, state.videoEncoder.codec)
        assertEquals(null, state.videoEncoder.codecName)

        state.changeEncoder(AudioExportEncoder.MediaCodec)

        assertEquals(VideoExportCodec.Hevc, state.videoEncoder.codec)
        assertEquals("OMX.Exynos.HEVC.Encoder", state.videoEncoder.codecName)
    }

    @Test
    fun containersDriveTheCodecAndAudioLists() {
        val platform = FakeVideoPlatform(
            mediaCodecVideo = listOf(VideoExportCodec.H264),
            ffmpegVideo = listOf(VideoExportCodec.H264, VideoExportCodec.Vp9, VideoExportCodec.Vp8),
            ffmpegAudio = listOf(
                VideoExportAudioCodec.Aac,
                VideoExportAudioCodec.Opus,
                VideoExportAudioCodec.Flac
            )
        )
        val state = VideoExportTabState(source(), platform, listOf(VisualizationMode.ChannelScope))
        assertEquals(listOf(VideoExportContainer.Mp4), state.containers)

        state.changeEncoder(AudioExportEncoder.ExternalFfmpeg)
        assertEquals(
            listOf(VideoExportContainer.Mp4, VideoExportContainer.WebM, VideoExportContainer.Mkv),
            state.containers
        )

        state.changeContainer(VideoExportContainer.WebM)
        assertEquals(
            listOf(VideoExportCodec.Vp9, VideoExportCodec.Vp8),
            state.videoEncoders.map { it.codec }
        )
        assertEquals(VideoExportCodec.Vp9, state.videoEncoder.codec)
        assertEquals(listOf(VideoExportAudioCodec.Opus), state.videoAudioCodecs)
        assertEquals(VideoExportAudioCodec.Opus, state.audioCodec)
        assertTrue(state.canExport)
        assertEquals("Example.webm", suggestedVideoExportFileName("Example", state.container))

        state.changeContainer(VideoExportContainer.Mkv)
        assertEquals(
            listOf(
                VideoExportAudioCodec.Aac,
                VideoExportAudioCodec.Opus,
                VideoExportAudioCodec.Flac
            ),
            state.videoAudioCodecs
        )
        assertEquals(VideoExportCodec.Vp9, state.videoEncoder.codec)
        assertEquals(VideoExportContainer.Mkv, state.buildRequest("fixtures/out.mkv").container)
    }

    @Test
    fun theLoopDurationStartsFromTheTrackLength() {
        val reliable = VideoExportTabState(
            source(duration = 209.0),
            FakeVideoPlatform(
                mediaCodecVideo = listOf(VideoExportCodec.H264),
                ffmpegVideo = listOf(VideoExportCodec.H264),
                ffmpegAudio = listOf(VideoExportAudioCodec.Aac)
            ),
            listOf(VisualizationMode.ChannelScope)
        )
        assertEquals(AudioExportLoopType.Repeat, reliable.loopType)
        assertEquals("1", reliable.repeatCountText)
        assertEquals("03:29", reliable.loopDurationText)
        assertEquals(209.0, reliable.plannedSeconds, 0.001)

        val unreliable = VideoExportTabState(
            source(duration = 180.0, reliable = false),
            FakeVideoPlatform(
                mediaCodecVideo = listOf(VideoExportCodec.H264),
                ffmpegVideo = listOf(VideoExportCodec.H264),
                ffmpegAudio = listOf(VideoExportAudioCodec.Aac)
            ),
            listOf(VisualizationMode.ChannelScope)
        )
        assertEquals(AudioExportLoopType.Duration, unreliable.loopType)
        assertEquals("03:00", unreliable.loopDurationText)
    }

    private fun source(duration: Double = 42.0, reliable: Boolean = true) =
        AudioExportDialogSource(
            sourceId = "fixtures/example.pt3",
            filePath = "fixtures/example.pt3",
            title = "Example",
            artist = "",
            decoderName = "libopenmpt",
            subtuneIndex = 0,
            subtuneCount = 1,
            durationSeconds = duration,
            durationReliable = reliable
        )
}

private class FakeVideoPlatform(
    private val mediaCodecVideo: List<VideoExportCodec>,
    private val ffmpegVideo: List<VideoExportCodec>,
    private val ffmpegAudio: List<VideoExportAudioCodec>,
    private val mediaCodecVideoEncoders: List<VideoExportEncoderOption>? = null,
    private val conflict: AudioExportDestinationConflict? = null,
    private val renameAllowed: Boolean = true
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

    override fun videoContainersFor(
        encoder: AudioExportEncoder
    ): List<VideoExportContainer> =
        // MediaCodec can only mux MP4 in this setup; FFmpeg writes whatever it can.
        when (encoder) {
            AudioExportEncoder.MediaCodec -> listOf(VideoExportContainer.Mp4)
            else -> super.videoContainersFor(encoder)
        }

    override fun videoEncoderOptionsFor(
        encoder: AudioExportEncoder
    ): List<VideoExportEncoderOption> =
        mediaCodecVideoEncoders.takeIf { encoder == AudioExportEncoder.MediaCodec }
            ?: super.videoEncoderOptionsFor(encoder)

    override fun videoAudioCodecsFor(encoder: AudioExportEncoder): List<VideoExportAudioCodec> =
        when (encoder) {
            AudioExportEncoder.MediaCodec -> listOf(VideoExportAudioCodec.Aac)
            AudioExportEncoder.ExternalFfmpeg -> ffmpegAudio
            else -> emptyList()
        }

    override fun destinationConflict(): AudioExportDestinationConflict? = conflict

    override fun renameDestination(newName: String): Boolean = renameAllowed

    override fun chooseExternalBinary() = Unit
    override fun chooseDestination(suggestedFileName: String) = Unit
    override fun resetDestination(suggestedFileName: String) = Unit
    override fun setDestination(location: String) = Unit
    override fun startExport(request: AudioExportUiRequest) = Unit
    override fun cancelExport() = Unit
}
