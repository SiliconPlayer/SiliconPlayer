package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.videoEncoderLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoEncoderLabelTest {

    @Test
    fun codecComponentsAreShortenedToAVendorAndApiPair() {
        assertEquals(
            "H.264 (Exynos C2)",
            videoEncoderLabel(VideoExportCodec.H264, "c2.exynos.h264.encoder")
        )
        assertEquals(
            "HEVC (Exynos OMX)",
            videoEncoderLabel(VideoExportCodec.Hevc, "OMX.Exynos.HEVC.Encoder")
        )
        assertEquals(
            "HEVC (Android C2)",
            videoEncoderLabel(VideoExportCodec.Hevc, "c2.android.hevc.encoder")
        )
        assertEquals(
            "AV1 (Qualcomm C2)",
            videoEncoderLabel(VideoExportCodec.Av1, "c2.qti.av1.encoder")
        )
        assertEquals(
            "H.264 (Google OMX)",
            videoEncoderLabel(VideoExportCodec.H264, "OMX.google.h264.encoder")
        )
    }

    @Test
    fun unknownVendorsKeepTheirNameAndFormatsFallBackToTheCodecLabel() {
        assertEquals(
            "H.264 (Somevendor C2)",
            videoEncoderLabel(VideoExportCodec.H264, "c2.somevendor.h264.encoder")
        )
        assertEquals(
            "H.264 (libx264)",
            videoEncoderLabel(VideoExportCodec.H264, "libx264")
        )
        assertEquals("H.264", videoEncoderLabel(VideoExportCodec.H264, null))
        assertEquals("HEVC · H.265", videoEncoderLabel(VideoExportCodec.Hevc, " "))
    }
}
