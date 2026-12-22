package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.platform.corePreferences

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.os.ResultReceiver
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.GmeDefaults
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.REPEAT_CAP_LOOP_POINT
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.VolumeDatabase
import com.flopster101.siliconplayer.applyStoredPluginConfigurationsToNative
import com.flopster101.siliconplayer.export.AudioExportFadePlacement
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.VideoExportSchedule
import com.flopster101.siliconplayer.export.VideoExportTiming
import com.flopster101.siliconplayer.export.applyAudioExportFade
import com.flopster101.siliconplayer.export.videoExportFadeGain
import com.flopster101.siliconplayer.export.videoExportSchedule
import com.flopster101.siliconplayer.export.videoLoopPointProbeFrames
import com.flopster101.siliconplayer.export.withProbedLoopPoint
import com.flopster101.siliconplayer.hasReliableDuration
import com.flopster101.siliconplayer.isVisualizationModeSupported
import com.flopster101.siliconplayer.loadArtworkForFile
import com.flopster101.siliconplayer.platform.AndroidAppPreferences
import com.flopster101.siliconplayer.pushStoredCoreOptionsToNative
import com.flopster101.siliconplayer.pushStoredCorePreferencesToNative
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil

class AndroidVideoExportService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    private var future: Future<*>? = null
    private var resultReceiver: ResultReceiver? = null
    private var exportStartedNs = 0L
    @Volatile
    private var running = false
    @Volatile
    private var lastNotificationNs = 0L
    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NativeBridge.installContext(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Video exports",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelled.set(true)
                future?.cancel(true)
                updateNotification("Cancelling video export…", -1)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (running) return START_NOT_STICKY
                val request = intent.readVideoExportRequest()
                resultReceiver = intent.getParcelableExtra(EXTRA_RESULT_RECEIVER)
                cancelled.set(false)
                exportStartedNs = System.nanoTime()
                running = true
                startForeground(NOTIFICATION_ID, buildNotification("Exporting video", 0))
                future = executor.submit { runExport(request) }
                return START_NOT_STICKY
            }
        }
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cancelled.set(true)
        future?.cancel(true)
        executor.shutdownNow()
        runCatching { NativeBridge.setOfflineRenderMode(false) }
        runCatching { NativeBridge.releaseCurrentDecoderNative() }
        super.onDestroy()
    }

    private fun runExport(request: VideoExportUiRequest) {
        var audioFile: File? = null
        var temporary: File? = null
        var createdMediaStoreUri: Uri? = null
        var createdLegacyFile: File? = null
        try {
            val input = request.source.filePath?.let(::File)
            require(input != null && input.isFile) { "The current track has no readable local file." }
            val prefs = AndroidAppPreferences(
                corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            )
            NativeBridge.setOfflineRenderMode(true)
            applyStoredPluginConfigurationsToNative(prefs)
            pushStoredCoreOptionsToNative(prefs)
            pushStoredCorePreferencesToNative(prefs)

            var repeatPassLimit = request.timing.repeatCount
            var useLoopPointPlayback = false
            fun applyExportRepeatMode() {
                if (useLoopPointPlayback) {
                    NativeBridge.setRepeatMode(RepeatMode.LoopPoint.nativeValue)
                    NativeBridge.setOfflineLoopPointRepeatPasses(repeatPassLimit)
                } else {
                    NativeBridge.setRepeatMode(RepeatMode.None.nativeValue)
                    NativeBridge.setOfflineLoopPointRepeatPasses(0)
                }
            }
            fun loadSong(): String {
                pushStoredAndroidTrackOptions(prefs, unknownDurationSeconds = null)
                NativeBridge.stopEngineSyncNative()
                NativeBridge.loadAudio(input.absolutePath)
                if (request.source.subtuneIndex > 0) {
                    check(NativeBridge.selectSubtune(request.source.subtuneIndex)) { "Subtune is unavailable." }
                }
                val decoderName = NativeBridge.getCurrentDecoderNameImpl()
                applyAndroidExportAudioSettings(
                    prefs = prefs,
                    sourcePath = input.absolutePath,
                    decoderName = decoderName,
                    volumeStore = VolumeDatabase.getInstance(this),
                    useActiveGain = request.useActiveGain,
                    useActiveEffects = request.useActiveEffects
                )
                applyExportRepeatMode()
                return decoderName
            }

            val decoderName = loadSong()
            check(isVisualizationModeSupported(request.visualizer, decoderName)) {
                "$decoderName does not support ${request.visualizer.label} visualization."
            }
            val trackDurationSeconds = NativeBridge.getDurationImpl().takeIf {
                hasReliableDuration(NativeBridge.getPlaybackCapabilities()) && it > 0.0
            } ?: prefs.getInt(
                AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS,
                GmeDefaults.unknownDurationSeconds
            ).toDouble()
            check(trackDurationSeconds.isFinite() && trackDurationSeconds > 0.0) {
                "Could not determine a positive track duration."
            }
            var schedule = videoExportSchedule(trackDurationSeconds, request.timing, request.fps)
            val loopPointSupported =
                NativeBridge.getRepeatModeCapabilities() and REPEAT_CAP_LOOP_POINT != 0
            val wantsCountedLoopPasses = request.timing.loopType == AudioExportLoopType.Repeat &&
                (request.timing.repeatCount > 1 || schedule.fadeFrames > 0L) &&
                request.timing.repeatMode == AudioExportRepeatMode.LoopPoint &&
                loopPointSupported
            val wantsDurationLoopPasses = request.timing.loopType == AudioExportLoopType.Duration &&
                request.timing.repeatMode == AudioExportRepeatMode.LoopPoint &&
                loopPointSupported
            if (wantsCountedLoopPasses) {
                useLoopPointPlayback = true
                applyExportRepeatMode()
                val trackFrames = ceil(trackDurationSeconds * EXPORT_AUDIO_RATE).toLong()
                var probedFrames = 0L
                val probeSamples = FloatArray(4096 * 2)
                while (probedFrames < trackFrames * request.timing.repeatCount) {
                    val frames = minOf(
                        4096L,
                        trackFrames * request.timing.repeatCount - probedFrames
                    ).toInt()
                    val rendered = NativeBridge.renderOfflineAudioFrames(
                        probeSamples, frames, EXPORT_AUDIO_RATE
                    )
                    check(rendered >= 0) { "Probing loop point failed." }
                    if (rendered == 0) break
                    probedFrames += rendered
                    if (probedFrames >= trackFrames &&
                        NativeBridge.getOfflineLoopPointWrapCount() == 0) break
                }
                val probedVideoFrames = videoLoopPointProbeFrames(
                    probedFrames = probedFrames,
                    wrapCount = NativeBridge.getOfflineLoopPointWrapCount(),
                    requiredWraps = request.timing.repeatCount,
                    trackFrames = trackFrames,
                    sampleRateHz = EXPORT_AUDIO_RATE,
                    fps = request.fps
                )
                if (probedVideoFrames != null) {
                    schedule = schedule.withProbedLoopPoint(probedVideoFrames, request.timing)
                    if (schedule.fadeFrames > 0L &&
                        request.timing.endFadePlacement == AudioExportFadePlacement.NextLoop) {
                        repeatPassLimit = Math.addExact(request.timing.repeatCount, 1)
                    }
                    loadSong()
                } else {
                    useLoopPointPlayback = false
                    loadSong()
                }
            } else if (wantsDurationLoopPasses) {
                useLoopPointPlayback = true
                repeatPassLimit = 0
                applyExportRepeatMode()
                schedule = schedule.copy(continuousPlayback = true)
            }
            val frameCount = schedule.totalFrames
            val durationSeconds = frameCount.toDouble() / request.fps
            check(frameCount in 1..Int.MAX_VALUE.toLong()) {
                "The requested export is too long."
            }

            val metadata = if (request.includeMetadata) readAndroidExportMetadata(request.source) else null
            // MediaCodec takes audio while it renders; FFmpeg needs the whole
            // pass up front, so only that path pays for the extra render.
            val renderedAudioFile = if (request.encoder == AudioExportEncoder.ExternalFfmpeg) {
                File.createTempFile("video-export-audio-", ".f32", cacheDir).also { file ->
                    audioFile = file
                    writeAudioPass(file, request.fps, schedule, request.timing) { loadSong() }
                }
            } else {
                null
            }

            loadSong()
            val output = File.createTempFile(
                "video-export-", ".part.${request.container.extension}", cacheDir
            )
            temporary = output
            val writer = createWriter(request, renderedAudioFile, output, metadata)
            val renderer = createAndroidVideoExportRenderer(
                context = this,
                prefs = prefs,
                mode = request.visualizer,
                decoderName = decoderName,
                width = request.width,
                height = request.height,
                channelScopeAntialiasMethod = request.channelScopeAntialiasMethod,
                channelScopeTriggerMode = request.channelScopeTriggerMode,
                artwork = loadArtworkForFile(input),
                preferVulkan = request.preferVulkan,
                encoderSurface = writer.inputSurface,
                fps = request.fps
            )
            val readsBackPixels = writer.inputSurface == null
            val pixels = if (readsBackPixels) {
                ByteBuffer.allocateDirect(request.width * request.height * 4)
            } else {
                ByteBuffer.allocateDirect(0)
            }
            val audioTotalFrames = audioFramesForVideoFrames(schedule.totalFrames, request.fps)
            val audio = renderedAudioFile?.inputStream()?.buffered()
            val renderStartNs = System.nanoTime()
            var lastProgressNs = 0L
            try {
                val audioStream = audio
                try {
                    for (frame in 0 until frameCount.toInt()) {
                        if (cancelled.get() || Thread.currentThread().isInterrupted) {
                            throw CancellationException("Video export cancelled")
                        }
                        if (!schedule.continuousPlayback && frame > 0 &&
                            frame.toLong() % schedule.passFrames == 0L) loadSong()
                        val frameFade = if (request.timing.fadeVideo) {
                            videoExportFadeGain(
                                frameIndex = frame.toLong(),
                                totalFrames = schedule.totalFrames,
                                fadeFrames = schedule.fadeFrames,
                                fadeCurve = request.timing.endFadeCurve
                            )
                        } else {
                            1f
                        }
                        val audioStart = frame.toLong() * EXPORT_AUDIO_RATE / request.fps
                        val audioEnd = (frame + 1L) * EXPORT_AUDIO_RATE / request.fps
                        val framesThisFrame = (audioEnd - audioStart).toInt()
                        val samples = FloatArray(framesThisFrame * 2)
                        check(
                            NativeBridge.renderOfflineAudioFrames(
                                samples, framesThisFrame, EXPORT_AUDIO_RATE
                            ) >= 0
                        ) { "Offline audio rendering failed." }
                        applyAudioExportFade(
                            samples = samples,
                            frameOffset = audioStart,
                            frameCount = framesThisFrame,
                            totalFrames = audioTotalFrames,
                            fadeDurationMs = request.timing.endFadeDurationMs,
                            fadeCurve = request.timing.endFadeCurve,
                            sampleRateHz = EXPORT_AUDIO_RATE
                        )
                        if (audioStream == null) {
                            val pcm = ByteBuffer.allocate(samples.size * 4)
                                .order(ByteOrder.LITTLE_ENDIAN)
                            pcm.asFloatBuffer().put(samples)
                            writer.writeAudio(pcm, framesThisFrame)
                        } else {
                            val slice = ByteArray(framesThisFrame * 8)
                            readFully(audioStream, slice)
                            writer.writeAudio(
                                ByteBuffer.wrap(slice).order(ByteOrder.LITTLE_ENDIAN), framesThisFrame
                            )
                        }
                        check(
                            renderer.renderFrame(
                                pixels,
                                captureOutput = readsBackPixels,
                                fadeGain = frameFade
                            )
                        ) { "Offscreen rendering failed at frame $frame." }
                        writer.writeFrame(if (readsBackPixels) pixels else null)
                        val renderedFrames = frame + 1L
                        val nowNs = System.nanoTime()
                        if (nowNs - lastProgressNs >= PROGRESS_INTERVAL_NS || renderedFrames == frameCount) {
                            reportProgress(
                                renderedFrames, frameCount, request.fps, output.length(),
                                (System.nanoTime() - renderStartNs) / 1_000_000_000.0
                            )
                            lastProgressNs = nowNs
                        }
                    }
                } finally {
                    audioStream?.close()
                }
                writer.finish()
            } finally {
                renderer.close()
                writer.close()
            }

            fun writeToDestination(stream: OutputStream?) {
                if (stream == null) throw IllegalStateException("Could not open the destination document")
                stream.use { destination ->
                    output.inputStream().use { source ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (cancelled.get() || Thread.currentThread().isInterrupted) {
                                throw CancellationException("Video export cancelled")
                            }
                            val count = source.read(buffer)
                            if (count < 0) break
                            destination.write(buffer, 0, count)
                        }
                    }
                }
            }
            val outputName = androidExportOutputName(request)
            when {
                request.destinationLocation == DESTINATION_MOVIES && Build.VERSION.SDK_INT >= 29 -> {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, outputName)
                        put(MediaStore.MediaColumns.MIME_TYPE, request.container.mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    if (request.overwriteExisting) {
                        deleteAndroidMediaStoreExport(
                            contentResolver, uriForMediaStore(request), outputName
                        )
                    }
                    val uri = contentResolver.insert(
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                        values
                    ) ?: throw IllegalStateException("Could not create a file in Movies")
                    createdMediaStoreUri = uri
                    writeToDestination(contentResolver.openOutputStream(uri, "wt"))
                    contentResolver.update(
                        uri,
                        ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                        null,
                        null
                    )
                }
                request.destinationLocation == DESTINATION_MOVIES -> {
                    val directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                    directory.mkdirs()
                    val file = if (request.overwriteExisting) {
                        File(directory, outputName)
                    } else {
                        uniqueAndroidExportFile(directory, outputName)
                    }
                    createdLegacyFile = file
                    writeToDestination(file.outputStream())
                }
                else -> {
                    writeToDestination(
                        contentResolver.openOutputStream(Uri.parse(request.destinationLocation), "wt")
                    )
                }
            }
            resultReceiver?.send(
                RESULT_COMPLETE,
                Bundle().apply {
                    putString(EXTRA_OUTPUT_NAME, outputName)
                    putString(
                        EXTRA_OUTPUT_LOCATION,
                        (createdMediaStoreUri ?: Uri.parse(request.destinationLocation)).toString()
                    )
                    putString(
                        EXTRA_FORMAT_LABEL,
                        "${request.videoCodec.label} · ${request.container.label}"
                    )
                    putDouble(EXTRA_DURATION_SECONDS, durationSeconds)
                    putLong(EXTRA_SIZE_BYTES, output.length())
                    putDouble(
                        EXTRA_ELAPSED_SECONDS,
                        (System.nanoTime() - exportStartedNs) / 1_000_000_000.0
                    )
                    putString(EXTRA_TRACK_TITLE, request.source.title)
                    putBoolean(EXTRA_IS_VIDEO, true)
                }
            )
        } catch (error: Throwable) {
            createdMediaStoreUri?.let { uri -> runCatching { contentResolver.delete(uri, null, null) } }
            createdLegacyFile?.delete()
            if (error is CancellationException || cancelled.get()) {
                resultReceiver?.send(RESULT_CANCELLED, Bundle.EMPTY)
            } else {
                resultReceiver?.send(
                    RESULT_ERROR,
                    Bundle().apply { putString(EXTRA_ERROR, error.message ?: "Video export failed") }
                )
            }
        } finally {
            audioFile?.delete()
            temporary?.delete()
            running = false
            NativeBridge.setOfflineRenderMode(false)
            NativeBridge.releaseCurrentDecoderNative()
            stopForeground(true)
            stopSelf()
        }
    }

    private fun createWriter(
        request: VideoExportUiRequest,
        audioFile: File?,
        output: File,
        metadata: AudioExportMetadata?
    ): AndroidVideoExportWriter = when (request.encoder) {
        AudioExportEncoder.MediaCodec -> AndroidMediaCodecVideoWriter(
            file = output,
            container = request.container,
            width = request.width,
            height = request.height,
            fps = request.fps,
            videoCodec = request.videoCodec,
            videoCodecName = request.videoEncoderName,
            videoBitrateBps = request.videoBitrateBps(),
            audioCodec = request.audioCodec,
            audioBitrateBps = request.audioBitrateBps ?: DEFAULT_AUDIO_BITRATE_BPS,
            sampleRateHz = EXPORT_AUDIO_RATE,
            metadata = metadata
        )
        AudioExportEncoder.ExternalFfmpeg -> {
            val executable = requireNotNull(request.externalBinaryLocation) {
                "Import an FFmpeg binary before exporting through FFmpeg."
            }
            val encoders = requireNotNull(probeFfmpegEncoders(executable)) {
                "Could not query the imported FFmpeg."
            }
            val renderedAudio = requireNotNull(audioFile) {
                "FFmpeg exports render their audio pass first."
            }
            AndroidFfmpegVideoExportWriter(
                file = output,
                executable = executable,
                audioFile = renderedAudio,
                width = request.width,
                height = request.height,
                fps = request.fps,
                audioSampleRateHz = EXPORT_AUDIO_RATE,
                videoBitrate = request.videoBitrate,
                videoEncoder = resolveVideoEncoder(request.videoCodec, encoders),
                audioEncoder = resolveVideoAudioEncoder(request.audioCodec, encoders),
                audioCodec = request.audioCodec,
                audioBitrateBps = request.audioBitrateBps,
                metadata = metadata,
                container = request.container,
                frameBytes = request.width * request.height * 4
            )
        }
        AudioExportEncoder.SystemFfmpeg -> throw IllegalArgumentException("System FFmpeg is desktop-only")
    }

    private fun reportProgress(
        renderedFrames: Long,
        totalFrames: Long,
        fps: Int,
        writtenBytes: Long,
        elapsedSeconds: Double
    ) {
        resultReceiver?.send(
            RESULT_PROGRESS,
            Bundle().apply {
                putLong(EXTRA_RENDERED_FRAMES, renderedFrames)
                putLong(EXTRA_TOTAL_FRAMES, totalFrames)
                putInt(EXTRA_SAMPLE_RATE, fps)
                putDouble(EXTRA_ELAPSED_SECONDS, elapsedSeconds)
                putLong(EXTRA_WRITTEN_BYTES, writtenBytes)
                putDouble(EXTRA_FRAMES_PER_SECOND, framesPerSecond(renderedFrames, elapsedSeconds))
            }
        )
        val nowNs = System.nanoTime()
        if (nowNs - lastNotificationNs >= NOTIFICATION_INTERVAL_NS || renderedFrames >= totalFrames) {
            val percent = if (totalFrames > 0) (renderedFrames * 100 / totalFrames).toInt() else 0
            updateNotification("Exporting video", percent)
        }
    }

    private fun framesPerSecond(renderedFrames: Long, elapsedSeconds: Double): Double =
        renderedFrames / elapsedSeconds.coerceAtLeast(0.001)

    // startForeground keeps the service's own notification exempt from the
    // POST_NOTIFICATIONS gate that silently drops notify() updates.
    private fun updateNotification(status: String, percent: Int) {
        lastNotificationNs = System.nanoTime()
        startForeground(NOTIFICATION_ID, buildNotification(status, percent))
    }

    private fun buildNotification(status: String, percent: Int): Notification {
        val cancelIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, AndroidVideoExportService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle(status)
            .setContentText(if (percent >= 0) "$percent%" else null)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Cancel", cancelIntent)
            .build()
    }

    private fun writeAudioPass(
        file: File,
        fps: Int,
        schedule: VideoExportSchedule,
        timing: VideoExportTiming,
        reloadTrack: () -> Unit
    ) {
        val totalFrames = audioFramesForVideoFrames(schedule.totalFrames, fps)
        val startNs = System.nanoTime()
        BufferedOutputStream(file.outputStream(), 1024 * 1024).use { output ->
            val bytes = ByteBuffer.allocate(4096 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
            var written = 0L
            var passIndex = 0L
            while (written < totalFrames) {
                val passEnd = if (schedule.continuousPlayback) {
                    totalFrames
                } else {
                    minOf(
                        totalFrames,
                        audioFramesForVideoFrames((passIndex + 1) * schedule.passFrames, fps)
                    )
                }
                if (!schedule.continuousPlayback && passIndex > 0) reloadTrack()
                while (written < passEnd) {
                    val frames = minOf(4096L, passEnd - written).toInt()
                    val samples = FloatArray(frames * 2)
                    val rendered = NativeBridge.renderOfflineAudioFrames(
                        samples, frames, EXPORT_AUDIO_RATE
                    )
                    check(rendered >= 0) { "Offline audio rendering failed." }
                    if (rendered < frames) samples.fill(0f, rendered * 2, samples.size)
                    applyAudioExportFade(
                        samples = samples,
                        frameOffset = written,
                        frameCount = frames,
                        totalFrames = totalFrames,
                        fadeDurationMs = timing.endFadeDurationMs,
                        fadeCurve = timing.endFadeCurve,
                        sampleRateHz = EXPORT_AUDIO_RATE
                    )
                    bytes.clear()
                    bytes.asFloatBuffer().put(samples)
                    output.write(bytes.array(), 0, samples.size * 4)
                    written += frames
                    if (cancelled.get() || Thread.currentThread().isInterrupted) {
                        throw CancellationException("Video export cancelled")
                    }
                    reportAudioPassProgress(written, totalFrames, startNs)
                }
                passIndex += 1
            }
        }
    }

    // The audio pass runs before any frame exists, so it reports itself rather
    // than leaving the export sitting at zero.
    private fun reportAudioPassProgress(written: Long, totalFrames: Long, startNs: Long) {
        val nowNs = System.nanoTime()
        if (nowNs - lastNotificationNs < NOTIFICATION_INTERVAL_NS && written < totalFrames) return
        val percent = if (totalFrames > 0) (written * 100 / totalFrames).toInt() else 0
        val elapsed = (nowNs - startNs) / 1_000_000_000.0
        resultReceiver?.send(
            RESULT_PROGRESS,
            Bundle().apply {
                putLong(EXTRA_RENDERED_FRAMES, written)
                putLong(EXTRA_TOTAL_FRAMES, totalFrames)
                putInt(EXTRA_SAMPLE_RATE, EXPORT_AUDIO_RATE)
                putDouble(EXTRA_ELAPSED_SECONDS, elapsed)
                putLong(EXTRA_WRITTEN_BYTES, 0L)
                putDouble(EXTRA_FRAMES_PER_SECOND, 0.0)
            }
        )
        updateNotification("Rendering audio", percent)
    }

    private fun audioFramesForVideoFrames(videoFrames: Long, fps: Int): Long =
        (videoFrames * EXPORT_AUDIO_RATE + fps - 1) / fps

    companion object {
        internal const val DESTINATION_MOVIES = "siliconplayer-movies"
        private const val CHANNEL_ID = "silicon_player_video_export"
        private const val NOTIFICATION_ID = 1103
        private const val ACTION_START = "com.flopster101.siliconplayer.export.VIDEO_START"
        private const val ACTION_CANCEL = "com.flopster101.siliconplayer.export.VIDEO_CANCEL"
        private const val EXPORT_AUDIO_RATE = 48_000
        private const val PROGRESS_INTERVAL_NS = 200_000_000L
        private const val NOTIFICATION_INTERVAL_NS = 1_000_000_000L
        private const val DEFAULT_AUDIO_BITRATE_BPS = 192_000
        private const val EXTRA_RESULT_RECEIVER = "resultReceiver"
        private const val EXTRA_ERROR = "error"
        private const val EXTRA_RENDERED_FRAMES = "renderedFrames"
        private const val EXTRA_TOTAL_FRAMES = "totalFrames"
        private const val EXTRA_SAMPLE_RATE = "sampleRate"
        private const val EXTRA_ELAPSED_SECONDS = "elapsedSeconds"
        private const val EXTRA_WRITTEN_BYTES = "writtenBytes"
        private const val EXTRA_FRAMES_PER_SECOND = "framesPerSecond"
        private const val EXTRA_OUTPUT_NAME = "outputName"
        private const val EXTRA_OUTPUT_LOCATION = "outputLocation"
        private const val EXTRA_FORMAT_LABEL = "formatLabel"
        private const val EXTRA_DURATION_SECONDS = "durationSeconds"
        private const val EXTRA_SIZE_BYTES = "sizeBytes"
        private const val EXTRA_TRACK_TITLE = "trackTitle"
        private const val EXTRA_IS_VIDEO = "isVideo"
        const val RESULT_PROGRESS = 1
        const val RESULT_COMPLETE = 2
        const val RESULT_ERROR = 3
        const val RESULT_CANCELLED = 4

        internal fun start(context: Context, request: VideoExportUiRequest, receiver: ResultReceiver) {
            val intent = Intent(context, AndroidVideoExportService::class.java)
                .setAction(ACTION_START)
                .putVideoExportRequest(request)
                .putExtra(EXTRA_RESULT_RECEIVER, receiver)
            check(com.flopster101.siliconplayer.platform.RustAppPreferences.flushPendingWrites()) { "Failed to save export preferences." }
            ContextCompat.startForegroundService(context, intent)
        }

        internal fun cancel(context: Context) {
            context.startService(
                Intent(context, AndroidVideoExportService::class.java).setAction(ACTION_CANCEL)
            )
        }
    }
}

private fun readFully(input: java.io.InputStream, destination: ByteArray) {
    var offset = 0
    while (offset < destination.size) {
        val count = input.read(destination, offset, destination.size - offset)
        if (count < 0) throw IllegalStateException("The rendered audio ended before the video.")
        offset += count
    }
}

private fun VideoExportUiRequest.videoBitrateBps(): Int {
    val bps = requireNotNull(parseVideoExportBitrateBps(videoBitrate)) { "Invalid video bitrate." }
    check(bps in 1..Int.MAX_VALUE.toLong()) { "Video bitrate is out of range." }
    return bps.toInt()
}

private fun Intent.putVideoExportRequest(request: VideoExportUiRequest): Intent = apply {
    putExtra("sourceId", request.source.sourceId)
    putExtra("filePath", request.source.filePath)
    putExtra("title", request.source.title)
    putExtra("artist", request.source.artist)
    putExtra("decoderName", request.source.decoderName)
    putExtra("subtuneIndex", request.source.subtuneIndex)
    putExtra("subtuneCount", request.source.subtuneCount)
    putExtra("sourceDuration", request.source.durationSeconds)
    putExtra("encoder", request.encoder.name)
    putExtra("externalBinary", request.externalBinaryLocation)
    putExtra("destination", request.destinationLocation)
    putExtra("overwrite", request.overwriteExisting)
    putExtra("outputName", request.destinationName)
    putExtra("container", request.container.name)
    putExtra("videoCodec", request.videoCodec.name)
    putExtra("videoEncoderName", request.videoEncoderName)
    putExtra("fps", request.fps)
    putExtra("width", request.width)
    putExtra("height", request.height)
    putExtra("videoBitrate", request.videoBitrate)
    putExtra("visualizer", request.visualizer.storageValue)
    putExtra("settingsSource", request.settingsSource.name)
    putExtra("preferVulkan", request.preferVulkan)
    putExtra("antialias", request.channelScopeAntialiasMethod?.storageValue)
    putExtra("trigger", request.channelScopeTriggerMode?.storageValue)
    putExtra("durationCap", request.timing.durationCapSeconds ?: 0.0)
    putExtra("loopType", request.timing.loopType.name)
    putExtra("loopDuration", request.timing.loopDurationSeconds ?: 0.0)
    putExtra("repeats", request.timing.repeatCount)
    putExtra("repeatMode", request.timing.repeatMode.storageValue)
    putExtra("fadeMs", request.timing.endFadeDurationMs)
    putExtra("fadeCurve", request.timing.endFadeCurve.name)
    putExtra("fadePlacement", request.timing.endFadePlacement.name)
    putExtra("fadeVideo", request.timing.fadeVideo)
    putExtra("audioCodec", request.audioCodec.name)
    putExtra("audioBitrate", request.audioBitrateBps ?: 0)
    putExtra("includeMetadata", request.includeMetadata)
    putExtra("useGain", request.useActiveGain)
    putExtra("useEffects", request.useActiveEffects)
}

private fun Intent.readVideoExportRequest(): VideoExportUiRequest {
    return VideoExportUiRequest(
        source = AudioExportDialogSource(
            sourceId = getStringExtra("sourceId"),
            filePath = getStringExtra("filePath"),
            title = getStringExtra("title").orEmpty(),
            artist = getStringExtra("artist").orEmpty(),
            decoderName = getStringExtra("decoderName"),
            subtuneIndex = getIntExtra("subtuneIndex", 0),
            subtuneCount = getIntExtra("subtuneCount", 0),
            durationSeconds = getDoubleExtra("sourceDuration", 0.0)
        ),
        encoder = AudioExportEncoder.valueOf(getStringExtra("encoder")!!),
        externalBinaryLocation = getStringExtra("externalBinary"),
        destinationLocation = getStringExtra("destination")!!,
        overwriteExisting = getBooleanExtra("overwrite", false),
        destinationName = getStringExtra("outputName"),
        container = getStringExtra("container")
            ?.let(VideoExportContainer::valueOf)
            ?: VideoExportContainer.Mp4,
        videoCodec = VideoExportCodec.valueOf(getStringExtra("videoCodec")!!),
        videoEncoderName = getStringExtra("videoEncoderName"),
        fps = getIntExtra("fps", 30),
        width = getIntExtra("width", 1920),
        height = getIntExtra("height", 1080),
        videoBitrate = getStringExtra("videoBitrate").orEmpty(),
        visualizer = VisualizationMode.fromStorage(getStringExtra("visualizer")),
        settingsSource = VideoExportSettingsSource.valueOf(
            getStringExtra("settingsSource") ?: VideoExportSettingsSource.AppSettings.name
        ),
        preferVulkan = getBooleanExtra("preferVulkan", true),
        channelScopeAntialiasMethod = getStringExtra("antialias")
            ?.let(VisualizationChannelScopeAntialiasMethod::fromStorage),
        channelScopeTriggerMode = getStringExtra("trigger")
            ?.let(VisualizationOscTriggerMode::fromStorage),
        timing = VideoExportTiming(
            loopType = AudioExportLoopType.valueOf(
                getStringExtra("loopType") ?: AudioExportLoopType.Duration.name
            ),
            repeatCount = getIntExtra("repeats", 1),
            repeatMode = getStringExtra("repeatMode")
                ?.let { raw -> AudioExportRepeatMode.entries.firstOrNull { it.storageValue == raw } }
                ?: AudioExportRepeatMode.LoopPoint,
            loopDurationSeconds = getDoubleExtra("loopDuration", 0.0).takeIf { it > 0.0 },
            durationCapSeconds = getDoubleExtra("durationCap", 0.0).takeIf { it > 0.0 },
            endFadeDurationMs = getIntExtra("fadeMs", 0),
            endFadeCurve = EndFadeCurve.valueOf(
                getStringExtra("fadeCurve") ?: EndFadeCurve.EaseOut.name
            ),
            endFadePlacement = AudioExportFadePlacement.valueOf(
                getStringExtra("fadePlacement") ?: AudioExportFadePlacement.Tail.name
            ),
            fadeVideo = getBooleanExtra("fadeVideo", false)
        ),
        audioCodec = VideoExportAudioCodec.valueOf(getStringExtra("audioCodec")!!),
        audioBitrateBps = getIntExtra("audioBitrate", 0).takeIf { it > 0 },
        includeMetadata = getBooleanExtra("includeMetadata", true),
        useActiveGain = getBooleanExtra("useGain", true),
        useActiveEffects = getBooleanExtra("useEffects", true)
    )
}
