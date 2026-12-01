package com.flopster101.siliconplayer.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.BufferedOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

internal interface AndroidVideoExportWriter : AutoCloseable {
    /** Non-null when the renderer must present into a MediaCodec input surface. */
    val inputSurface: Surface?
    fun writeAudio(pcm32Bit: ByteBuffer, frameCount: Int)
    fun writeFrame(pixels: ByteBuffer?)
    fun finish()
}

internal class AndroidMediaCodecVideoWriter(
    private val file: File,
    private val container: VideoExportContainer,
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    videoCodec: VideoExportCodec,
    videoCodecName: String?,
    private val videoBitrateBps: Int,
    audioCodec: VideoExportAudioCodec,
    audioBitrateBps: Int,
    private val sampleRateHz: Int,
    private val metadata: AudioExportMetadata?
) : AndroidVideoExportWriter {
    private val videoEncoder = createAndroidMediaCodecVideoEncoder(videoCodec, videoCodecName)
    private val audioEncoder = createAndroidMediaCodecEncoder(
        when (audioCodec) {
            VideoExportAudioCodec.Aac -> AudioExportCodec.Aac
            VideoExportAudioCodec.Opus -> AudioExportCodec.Opus
            VideoExportAudioCodec.Flac ->
                throw IllegalArgumentException("FLAC audio needs the FFmpeg encoder.")
        }
    )
    private val muxer = MediaMuxer(
        file.absolutePath,
        when (container) {
            VideoExportContainer.Mp4 -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            VideoExportContainer.WebM -> MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
            VideoExportContainer.Mkv ->
                throw IllegalArgumentException("MKV needs the FFmpeg encoder.")
        }
    )
    private val bufferInfo = MediaCodec.BufferInfo()
    private val audioFormat = when (audioCodec) {
        VideoExportAudioCodec.Aac -> MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC, sampleRateHz, 2
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, audioBitrateBps)
        }
        else -> MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_OPUS, sampleRateHz, 2
        ).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, audioBitrateBps)
        }
    }
    private val videoFormat = MediaFormat.createVideoFormat(
        requireNotNull(androidMediaCodecVideoMime(videoCodec)), width, height
    ).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, videoBitrateBps)
        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var muxerStarted = false
    private var muxerReleased = false
    private val pendingVideo = ArrayDeque<PendingSample>()
    private val pendingAudio = ArrayDeque<PendingSample>()
    private var audioPresentationUs = 0L
    private var videoEos = false
    private var audioEos = false
    private var finished = false
    private var codecsReleased = false

    override val inputSurface: Surface

    init {
        require(videoBitrateBps > 0) { "Video bitrate must be positive." }
        require(audioBitrateBps > 0) { "Audio bitrate must be positive." }
        try {
            videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()
            audioEncoder.start()
        } catch (error: Exception) {
            release()
            throw error
        }
    }

    override fun writeAudio(pcm32Bit: ByteBuffer, frameCount: Int) {
        check(!finished && !audioEos) { "Audio arrived after the writer finished." }
        require(frameCount > 0) { "Audio chunks must span at least one frame." }
        require(pcm32Bit.remaining() >= frameCount * 8) { "Audio chunks are shorter than their frame count." }
        val bytes = ByteArray(frameCount * 4)
        val floats = pcm32Bit.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        floats.position(0)
        var cursor = 0
        repeat(frameCount * 2) {
            val value = (floats.get().coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt()
            bytes[cursor++] = (value and 0xff).toByte()
            bytes[cursor++] = ((value shr 8) and 0xff).toByte()
        }
        var offset = 0
        while (offset < bytes.size) {
            val index = dequeueAudioInput()
            val input = requireNotNull(audioEncoder.getInputBuffer(index))
            input.clear()
            val chunk = minOf(bytes.size - offset, input.remaining())
            input.put(bytes, offset, chunk)
            audioEncoder.queueInputBuffer(index, 0, chunk, audioPresentationUs, 0)
            offset += chunk
            audioPresentationUs += chunk.toLong() * 1_000_000L / (sampleRateHz * 4L)
            drainAudioOutputs(0L)
        }
    }

    override fun writeFrame(pixels: ByteBuffer?) {
        check(!finished) { "Frames arrived after the writer finished." }
        drainVideoOutputs(0L)
    }

    override fun finish() {
        if (finished) return
        finished = true
        try {
            videoEncoder.signalEndOfInputStream()
            queueAudioEndOfStream()
            drainVideoOutputs(DRAIN_TIMEOUT_US)
            drainAudioOutputs(DRAIN_TIMEOUT_US)
            check(videoEos && audioEos) { "The encoders did not finalize the export." }
            check(muxerStarted) { "No encoded tracks were produced." }
            muxer.stop()
            muxer.release()
            muxerReleased = true
            if (metadata != null && container == VideoExportContainer.Mp4) {
                writeAndroidMp4Metadata(file, metadata)
            }
        } finally {
            release()
        }
    }

    override fun close() {
        release()
    }

    private fun release() {
        if (!codecsReleased) {
            codecsReleased = true
            runCatching { videoEncoder.stop() }
            runCatching { videoEncoder.release() }
            runCatching { audioEncoder.stop() }
            runCatching { audioEncoder.release() }
        }
        if (!muxerReleased) {
            muxerReleased = true
            runCatching { muxer.release() }
        }
    }

    private fun dequeueAudioInput(): Int {
        while (true) {
            val index = audioEncoder.dequeueInputBuffer(500L)
            if (index >= 0) return index
            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("Video export cancelled")
            }
            drainAudioOutputs(0L)
            drainVideoOutputs(0L)
        }
    }

    private fun queueAudioEndOfStream() {
        val index = dequeueAudioInput()
        audioEncoder.queueInputBuffer(
            index, 0, 0, audioPresentationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
        )
    }

    private fun drainVideoOutputs(timeoutUs: Long) {
        var remainingWaits = EOS_WAIT_ATTEMPTS
        while (!videoEos) {
            val result = videoEncoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                result == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    videoTrackIndex = muxer.addTrack(videoEncoder.outputFormat)
                    maybeStartMuxer()
                }
                result >= 0 -> {
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        videoEncoder.releaseOutputBuffer(result, false)
                        videoEos = true
                        return
                    }
                    val buffer = videoEncoder.getOutputBuffer(result)
                    if (buffer != null && bufferInfo.size > 0) {
                        if (muxerStarted) {
                            buffer.position(bufferInfo.offset)
                            buffer.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(videoTrackIndex, buffer, bufferInfo)
                        } else {
                            stash(buffer, pendingVideo)
                        }
                    }
                    videoEncoder.releaseOutputBuffer(result, false)
                    if (timeoutUs == 0L) return
                }
                else -> {
                    if (timeoutUs == 0L) return
                    check(--remainingWaits > 0) { "The video encoder stalled before the end of stream." }
                }
            }
        }
    }

    private fun drainAudioOutputs(timeoutUs: Long) {
        var remainingWaits = EOS_WAIT_ATTEMPTS
        while (!audioEos) {
            val result = audioEncoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                result == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    audioTrackIndex = muxer.addTrack(audioEncoder.outputFormat)
                    maybeStartMuxer()
                }
                result >= 0 -> {
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        audioEncoder.releaseOutputBuffer(result, false)
                        audioEos = true
                        return
                    }
                    val buffer = audioEncoder.getOutputBuffer(result)
                    if (buffer != null && bufferInfo.size > 0) {
                        if (muxerStarted) {
                            buffer.position(bufferInfo.offset)
                            buffer.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(audioTrackIndex, buffer, bufferInfo)
                        } else {
                            stash(buffer, pendingAudio)
                        }
                    }
                    audioEncoder.releaseOutputBuffer(result, false)
                    if (timeoutUs == 0L) return
                }
                else -> {
                    if (timeoutUs == 0L) return
                    check(--remainingWaits > 0) { "The audio encoder stalled before the end of stream." }
                }
            }
        }
    }

    private fun maybeStartMuxer() {
        if (videoTrackIndex >= 0 && audioTrackIndex >= 0 && !muxerStarted) {
            muxer.start()
            muxerStarted = true
            flushPending(pendingVideo, videoTrackIndex)
            flushPending(pendingAudio, audioTrackIndex)
        }
    }

    // Either encoder can emit packets before the other track reports its
    // format; MediaMuxer only accepts samples after start().
    private fun stash(buffer: ByteBuffer, track: ArrayDeque<PendingSample>) {
        val bytes = ByteArray(bufferInfo.size)
        buffer.position(bufferInfo.offset)
        buffer.get(bytes)
        track.addLast(
            PendingSample(
                bytes = bytes,
                info = MediaCodec.BufferInfo().also {
                    it.set(0, bytes.size, bufferInfo.presentationTimeUs, bufferInfo.flags)
                }
            )
        )
        check(track.size <= MAX_PENDING_SAMPLES) {
            "Encoders overflowed before both tracks were ready."
        }
    }

    private fun flushPending(track: ArrayDeque<PendingSample>, trackIndex: Int) {
        while (track.isNotEmpty()) {
            val sample = track.removeFirst()
            muxer.writeSampleData(trackIndex, ByteBuffer.wrap(sample.bytes), sample.info)
        }
    }

    private class PendingSample(val bytes: ByteArray, val info: MediaCodec.BufferInfo)

    private companion object {
        const val DRAIN_TIMEOUT_US = 10_000L
        const val EOS_WAIT_ATTEMPTS = 1_200
        const val MAX_PENDING_SAMPLES = 2_000
    }
}

internal class AndroidFfmpegVideoExportWriter(
    private val file: File,
    executable: String,
    audioFile: File,
    width: Int,
    height: Int,
    fps: Int,
    audioSampleRateHz: Int,
    videoBitrate: String,
    videoEncoder: String,
    audioEncoder: String,
    audioCodec: VideoExportAudioCodec,
    audioBitrateBps: Int?,
    metadata: AudioExportMetadata?,
    container: VideoExportContainer,
    private val frameBytes: Int
) : AndroidVideoExportWriter {
    private val queued = ArrayBlockingQueue<ByteArray>(QUEUE_DEPTH)
    private val available = ArrayBlockingQueue<ByteArray>(QUEUE_DEPTH).apply {
        repeat(QUEUE_DEPTH) { add(ByteArray(frameBytes)) }
    }
    private val failure = AtomicReference<Throwable?>(null)
    private val endOfFrames = ByteArray(0)
    private val process = ProcessBuilder(
        buildFfmpegVideoArguments(
            executable = executable,
            audioFile = audioFile,
            output = file,
            width = width,
            height = height,
            fps = fps,
            audioSampleRateHz = audioSampleRateHz,
            videoBitrate = videoBitrate,
            videoEncoder = videoEncoder,
            audioEncoder = audioEncoder,
            audioCodec = audioCodec,
            audioBitrateBps = audioBitrateBps,
            metadata = metadata,
            container = container
        )
    )
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
    private val writer = Thread({
        try {
            BufferedOutputStream(process.outputStream, 1024 * 1024).use { video ->
                while (true) {
                    val frame = queued.take()
                    if (frame === endOfFrames) break
                    video.write(frame)
                    available.put(frame)
                }
            }
        } catch (error: Throwable) {
            failure.set(error)
        }
    }, "video-export-ffmpeg-writer").apply {
        isDaemon = true
        start()
    }
    private var finished = false

    override val inputSurface: Surface? = null

    override fun writeAudio(pcm32Bit: ByteBuffer, frameCount: Int) = Unit

    override fun writeFrame(pixels: ByteBuffer?) {
        check(!finished) { "Frames arrived after the writer finished." }
        val source = requireNotNull(pixels) { "FFmpeg exports need read-back frames." }
        val frame = awaitBuffer()
        source.position(0)
        source.get(frame)
        queueFrame(frame)
    }

    override fun finish() {
        if (finished) return
        finished = true
        queueFrame(endOfFrames)
        writer.join()
        failure.get()?.let {
            throw IllegalStateException("Failed to send rendered frames to FFmpeg.", it)
        }
        check(process.waitFor() == 0) { "FFmpeg failed while encoding the video." }
    }

    override fun close() {
        if (process.isAlive) process.destroyForcibly()
    }

    private fun awaitBuffer(): ByteArray {
        while (true) {
            failure.get()?.let {
                throw IllegalStateException("Failed to send rendered frames to FFmpeg.", it)
            }
            available.poll(100, TimeUnit.MILLISECONDS)?.let { return it }
            check(process.isAlive) { "FFmpeg exited while rendering video frames." }
        }
    }

    private fun queueFrame(frame: ByteArray) {
        while (!queued.offer(frame, 100, TimeUnit.MILLISECONDS)) {
            failure.get()?.let {
                throw IllegalStateException("Failed to send rendered frames to FFmpeg.", it)
            }
            check(process.isAlive) { "FFmpeg exited while rendering video frames." }
        }
    }

    private companion object {
        const val QUEUE_DEPTH = 3
    }
}
