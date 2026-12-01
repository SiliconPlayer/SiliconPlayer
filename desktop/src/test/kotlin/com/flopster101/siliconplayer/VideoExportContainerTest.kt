package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.availableVideoCodecs
import com.flopster101.siliconplayer.export.buildFfmpegVideoArguments
import com.flopster101.siliconplayer.export.parseFfmpegEncoderNames
import com.flopster101.siliconplayer.export.suggestedVideoExportFileName
import com.flopster101.siliconplayer.export.videoExportContainerOf
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExportContainerTest {

    @Test
    fun containersRestrictFormatsAndAudioCodecs() {
        assertTrue(VideoExportContainer.Mp4.supports(VideoExportCodec.H264))
        assertTrue(VideoExportContainer.Mp4.supports(VideoExportCodec.Av1))
        assertFalse(VideoExportContainer.Mp4.supports(VideoExportCodec.Vp9))

        assertTrue(VideoExportContainer.WebM.supports(VideoExportCodec.Vp9))
        assertTrue(VideoExportContainer.WebM.supports(VideoExportCodec.Vp8))
        assertFalse(VideoExportContainer.WebM.supports(VideoExportCodec.H264))

        assertTrue(VideoExportContainer.Mkv.supports(VideoExportCodec.Hevc))
        assertTrue(VideoExportContainer.Mkv.supports(VideoExportCodec.Vp8))

        assertEquals(listOf(VideoExportAudioCodec.Aac), VideoExportContainer.Mp4.audioCodecs)
        assertEquals(listOf(VideoExportAudioCodec.Opus), VideoExportContainer.WebM.audioCodecs)
        assertEquals(
            listOf(
                VideoExportAudioCodec.Aac,
                VideoExportAudioCodec.Opus,
                VideoExportAudioCodec.Flac
            ),
            VideoExportContainer.Mkv.audioCodecs
        )
    }

    @Test
    fun webmArgumentsSwapTheMuxerAndDropTheMp4Flags() {
        val command = arguments(VideoExportContainer.WebM, "libvpx-vp9")

        assertEquals(listOf("-f", "webm", "/tmp/out.webm"), command.takeLast(3))
        assertFalse(command.contains("-movflags"))
        assertFalse(command.contains("+faststart"))
    }

    @Test
    fun mp4ArgumentsKeepFastStartAndTheHvc1Tag() {
        val mp4 = arguments(VideoExportContainer.Mp4, "libx265")
        assertEquals(listOf("-f", "mp4", "/tmp/out.mp4"), mp4.takeLast(3))
        assertTrue(mp4.contains("+faststart"))
        assertEquals("hvc1", mp4[mp4.indexOf("-tag:v") + 1])

        val mkv = arguments(VideoExportContainer.Mkv, "libx265")
        assertEquals(listOf("-f", "matroska", "/tmp/out.mkv"), mkv.takeLast(3))
        assertFalse(mkv.contains("-tag:v"))
    }

    @Test
    fun vp9AndVp8ComeFromTheirOwnFfmpegEncoders() {
        val listing = """
            Encoders:
             V....D libvpx-vp9           libvpx VP9 (codec vp9)
             V....D libvpx               libvpx VP8 (codec vp8)
        """.trimIndent()

        val codecs = availableVideoCodecs(parseFfmpegEncoderNames(listing))

        assertEquals(listOf(VideoExportCodec.Vp9, VideoExportCodec.Vp8), codecs)
    }

    @Test
    fun fileNamesFollowTheChosenContainer() {
        assertEquals(
            "Example.webm",
            suggestedVideoExportFileName("Example", VideoExportContainer.WebM)
        )
        assertEquals("Example.mp4", suggestedVideoExportFileName("Example"))
        assertEquals(VideoExportContainer.WebM, videoExportContainerOf("clips/Example.webm"))
        assertEquals(VideoExportContainer.Mkv, videoExportContainerOf("Example.MKV"))
        assertNull(videoExportContainerOf("Example.mp3"))
    }

    private fun arguments(container: VideoExportContainer, videoEncoder: String): List<String> =
        buildFfmpegVideoArguments(
            executable = "ffmpeg",
            audioFile = File("/tmp/audio.f32le"),
            output = File("/tmp/out.${container.extension}"),
            width = 640,
            height = 360,
            fps = 30,
            audioSampleRateHz = 48_000,
            videoBitrate = "2M",
            videoEncoder = videoEncoder,
            audioEncoder = "aac",
            audioCodec = VideoExportAudioCodec.Aac,
            audioBitrateBps = 192_000,
            metadata = null,
            container = container
        )
}
