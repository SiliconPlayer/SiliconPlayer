package com.flopster101.siliconplayer.platform

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.export.AndroidAudioExportService
import com.flopster101.siliconplayer.export.AndroidVideoExportService
import com.flopster101.siliconplayer.export.AudioExportCodec
import com.flopster101.siliconplayer.export.AudioExportCompletion
import com.flopster101.siliconplayer.export.AudioExportCompletionAction
import com.flopster101.siliconplayer.export.AudioExportDestinationConflict
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportExecutionState
import com.flopster101.siliconplayer.export.AudioExportPlatformAdapter
import com.flopster101.siliconplayer.export.AudioExportProgress
import com.flopster101.siliconplayer.export.AudioExportUiRequest
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.VideoExportEncoderOption
import com.flopster101.siliconplayer.export.VideoExportUiRequest
import com.flopster101.siliconplayer.export.androidMediaCodecVideoContainers
import com.flopster101.siliconplayer.export.availableVideoAudioCodecs
import com.flopster101.siliconplayer.export.availableVideoCodecs
import com.flopster101.siliconplayer.export.detectAndroidMediaCodecEncoders
import com.flopster101.siliconplayer.export.detectAndroidMediaCodecVideoEncoderOptions
import com.flopster101.siliconplayer.export.probeFfmpegEncoders
import com.flopster101.siliconplayer.export.videoExportContainerOf
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class AndroidAudioExportSession(
    private val context: Context,
    private val prefs: AppPreferences,
    private val onToast: (String) -> Unit,
    private val onStateChanged: () -> Unit,
    private val onPlayCompletion: (File) -> Unit,
    private val launchBinaryPicker: () -> Unit,
    private val launchDestinationPicker: (String) -> Unit
) : AudioExportPlatformAdapter {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val supportedCodecs = detectAndroidMediaCodecEncoders().ifEmpty { setOf(AudioExportCodec.Aac) }
    private var mediaCodecVideoEncoders = detectAndroidMediaCodecVideoEncoderOptions().ifEmpty {
        listOf(VideoExportEncoderOption(VideoExportCodec.H264, VideoExportCodec.H264.label))
    }
    private var ffmpegVideoCodecs = VideoExportCodec.entries.toList()
    private var ffmpegVideoAudioCodecs = VideoExportAudioCodec.entries.toList()

    private var externalBinaryLocationState: String? = prefs.getString(
        AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG,
        null
    )?.takeIf { File(it).isFile && File(it).canExecute() }
    private var externalBinaryName: String? = prefs.getString(
        AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG_NAME,
        null
    )
    private var destinationLocationState: String? = AndroidAudioExportService.DESTINATION_MUSIC
    private var destinationLabelState: String? = null
    private var destinationDescriptionState: String? = "Music"
    private var destinationRenamedNameState: String? = null
    private var executionStateState = AudioExportExecutionState()
    private var runningExportIsVideo = false

    init {
        externalBinaryLocationState?.let(::probeFfmpegVideoCodecs)
    }

    fun onBinaryPicked(uri: Uri) {
        scope.launch {
            val result = runCatching { importAndroidFfmpegBinary(context, uri) }
            result.onSuccess { (file, name) ->
                externalBinaryLocationState = file.absolutePath
                externalBinaryName = name
                prefs.edit()
                    .putString(AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG, file.absolutePath)
                    .putString(AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG_NAME, name)
                    .apply()
                onToast("Imported $name")
                probeFfmpegVideoCodecs(file.absolutePath)
                onStateChanged()
            }.onFailure { error ->
                onToast(error.message ?: "Could not import FFmpeg")
            }
        }
    }

    fun onDestinationPicked(uri: Uri) {
        destinationRenamedNameState = null
        destinationLocationState = uri.toString()
        destinationLabelState = readAndroidDocumentName(context, uri)
        destinationDescriptionState = formatAndroidDocumentUri(context, uri)
        onStateChanged()
    }

    private fun probeFfmpegVideoCodecs(binary: String) {
        scope.launch {
            val encoders = withContext(Dispatchers.IO) { probeFfmpegEncoders(binary) } ?: return@launch
            availableVideoCodecs(encoders).takeIf { it.isNotEmpty() }?.let { ffmpegVideoCodecs = it }
            availableVideoAudioCodecs(encoders).takeIf { it.isNotEmpty() }
                ?.let { ffmpegVideoAudioCodecs = it }
            onStateChanged()
        }
    }

    override val encoders = listOf(
        AudioExportEncoder.MediaCodec,
        AudioExportEncoder.ExternalFfmpeg
    )

    override val supportedMediaCodecs: Set<AudioExportCodec>
        get() = supportedCodecs

    override val mediaCodecSupportsWebM = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    override val videoExportSupported = true

    override fun videoCodecsFor(encoder: AudioExportEncoder): List<VideoExportCodec> =
        when (encoder) {
            AudioExportEncoder.MediaCodec -> mediaCodecVideoEncoders.map { it.codec }.distinct()
            AudioExportEncoder.ExternalFfmpeg -> ffmpegVideoCodecs
            else -> emptyList()
        }

    override fun videoEncoderOptionsFor(encoder: AudioExportEncoder): List<VideoExportEncoderOption> =
        when (encoder) {
            AudioExportEncoder.MediaCodec -> mediaCodecVideoEncoders
            AudioExportEncoder.ExternalFfmpeg ->
                ffmpegVideoCodecs.map { VideoExportEncoderOption(it, it.label) }
            else -> emptyList()
        }

    override fun videoAudioCodecsFor(encoder: AudioExportEncoder): List<VideoExportAudioCodec> =
        when (encoder) {
            AudioExportEncoder.MediaCodec -> listOfNotNull(
                VideoExportAudioCodec.Aac,
                VideoExportAudioCodec.Opus.takeIf { AudioExportCodec.Opus in supportedCodecs }
            )
            AudioExportEncoder.ExternalFfmpeg -> ffmpegVideoAudioCodecs
            else -> emptyList()
        }

    override fun videoContainersFor(encoder: AudioExportEncoder): List<VideoExportContainer> =
        when (encoder) {
            AudioExportEncoder.MediaCodec ->
                androidMediaCodecVideoContainers(mediaCodecVideoEncoders, supportedCodecs)
            AudioExportEncoder.ExternalFfmpeg -> super.videoContainersFor(encoder)
            else -> emptyList()
        }

    override val executionState: AudioExportExecutionState
        get() = executionStateState

    override val externalBinaryLocation: String?
        get() = externalBinaryLocationState

    override val externalBinaryLabel: String?
        get() = if (externalBinaryLocationState == null) {
            null
        } else {
            externalBinaryName ?: externalBinaryLocationState?.let(::File)?.name
        }

    override val externalBinaryActionLabel = "Import"

    override val destinationLocation: String?
        get() = destinationLocationState

    override val destinationLabel: String?
        get() = destinationLabelState

    override val destinationDescription: String?
        get() = destinationDescriptionState

    override fun chooseExternalBinary() = launchBinaryPicker()

    override fun chooseDestination(suggestedFileName: String) = launchDestinationPicker(suggestedFileName)

    override fun setDestination(location: String) = Unit

    override fun destinationConflict(): AudioExportDestinationConflict? {
        val location = destinationLocationState ?: return null
        val renamed = destinationRenamedNameState
        return when {
            location == AndroidVideoExportService.DESTINATION_MOVIES ||
                location == AndroidAudioExportService.DESTINATION_MUSIC -> {
                val mediaUri = if (location == AndroidVideoExportService.DESTINATION_MOVIES) {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
                val displayName = destinationLabelState?.takeIf { it.isNotBlank() } ?: return null
                findAndroidMediaStoreExport(context, mediaUri, displayName) ?: return null
                AudioExportDestinationConflict(
                    fileName = displayName,
                    displayLocation = destinationDescriptionState,
                    renameAvailable = true
                )
            }
            location.startsWith("content://") -> {
                val uri = Uri.parse(location)
                if (!DocumentsContract.isDocumentUri(context, uri)) return null
                if (renamed == null) return null
                val targetName = renamed
                val parentId = runCatching {
                    DocumentsContract.getDocumentId(uri)
                }.getOrNull()?.substringBeforeLast('/', "") ?: return null
                if (androidDocumentChildExists(context, uri, parentId, targetName)) {
                    AudioExportDestinationConflict(
                        fileName = targetName,
                        displayLocation = destinationDescriptionState,
                        renameAvailable = androidDocumentRenamable(context, uri)
                    )
                } else null
            }
            else -> {
                val file = File(location)
                if (file.isFile) {
                    AudioExportDestinationConflict(
                        fileName = file.name,
                        displayLocation = file.parentFile?.path,
                        renameAvailable = true
                    )
                } else null
            }
        }
    }

    override fun renameDestination(newName: String): Boolean {
        if (newName.isBlank() || newName.contains('/') || newName.contains('\\')) return false
        val location = destinationLocationState ?: return false
        val renamed = when {
            location == AndroidVideoExportService.DESTINATION_MOVIES ||
                location == AndroidAudioExportService.DESTINATION_MUSIC -> {
                destinationRenamedNameState = newName
                destinationLabelState = newName
                true
            }
            location.startsWith("content://") -> {
                val uri = Uri.parse(location)
                if (!DocumentsContract.isDocumentUri(context, uri)) return false
                val parentId = runCatching {
                    DocumentsContract.getDocumentId(uri)
                }.getOrNull()?.substringBeforeLast('/', "") ?: return false
                if (androidDocumentChildExists(context, uri, parentId, newName)) return false
                destinationRenamedNameState = newName
                destinationLabelState = newName
                true
            }
            else -> {
                val file = File(location)
                val target = File(file.parentFile, newName)
                if (target.exists()) return false
                destinationLocationState = target.absolutePath
                destinationRenamedNameState = newName
                destinationLabelState = newName
                true
            }
        }
        if (renamed) onStateChanged()
        return renamed
    }

    override fun resetDestination(suggestedFileName: String) {
        destinationRenamedNameState = null
        if (videoExportContainerOf(suggestedFileName) != null) {
            destinationLocationState = AndroidVideoExportService.DESTINATION_MOVIES
            destinationLabelState = null
            destinationDescriptionState = "Movies"
        } else {
            destinationLocationState = AndroidAudioExportService.DESTINATION_MUSIC
            destinationLabelState = null
            destinationDescriptionState = "Music"
        }
        onStateChanged()
    }

    override fun startExport(request: AudioExportUiRequest) {
        if (executionStateState.running) return
        runningExportIsVideo = false
        val receiver = object : ResultReceiver(mainHandler) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle) {
                when (resultCode) {
                    AndroidAudioExportService.RESULT_PROGRESS -> {
                        executionStateState = executionStateState.copy(
                            status = "Encoding audio",
                            progress = AudioExportProgress(
                                renderedFrames = resultData.getLong("renderedFrames"),
                                totalFrames = resultData.getLong("totalFrames"),
                                sampleRateHz = resultData.getInt("sampleRate"),
                                elapsedSeconds = resultData.getDouble("elapsedSeconds"),
                                writtenBytes = resultData.getLong("writtenBytes")
                            )
                        )
                        onStateChanged()
                    }
                    AndroidAudioExportService.RESULT_COMPLETE -> {
                        executionStateState = AudioExportExecutionState(
                            completion = resultData.toAudioExportCompletion()
                        )
                        onStateChanged()
                    }
                    AndroidAudioExportService.RESULT_CANCELLED -> {
                        executionStateState = AudioExportExecutionState()
                        onToast("Audio export cancelled")
                        onStateChanged()
                    }
                    AndroidAudioExportService.RESULT_ERROR -> {
                        executionStateState = AudioExportExecutionState()
                        onToast(resultData.getString("error") ?: "Audio export failed")
                        onStateChanged()
                    }
                }
            }
        }
        executionStateState = AudioExportExecutionState(
            running = true,
            status = "Starting export…"
        )
        onStateChanged()
        try {
            AndroidAudioExportService.start(context, request, receiver)
        } catch (error: Exception) {
            executionStateState = AudioExportExecutionState()
            onToast(error.message ?: "Could not start audio export")
            onStateChanged()
        }
    }

    override fun startVideoExport(request: VideoExportUiRequest) {
        if (executionStateState.running) return
        runningExportIsVideo = true
        val receiver = object : ResultReceiver(mainHandler) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle) {
                when (resultCode) {
                    AndroidVideoExportService.RESULT_PROGRESS -> {
                        executionStateState = executionStateState.copy(
                            status = "Rendering video",
                            progress = AudioExportProgress(
                                renderedFrames = resultData.getLong("renderedFrames"),
                                totalFrames = resultData.getLong("totalFrames"),
                                sampleRateHz = resultData.getInt("sampleRate"),
                                elapsedSeconds = resultData.getDouble("elapsedSeconds"),
                                writtenBytes = resultData.getLong("writtenBytes"),
                                framesPerSecond = resultData.getDouble("framesPerSecond")
                                    .takeIf { it > 0.0 }
                            )
                        )
                        onStateChanged()
                    }
                    AndroidVideoExportService.RESULT_COMPLETE -> {
                        executionStateState = AudioExportExecutionState(
                            completion = resultData.toAudioExportCompletion()
                        )
                        onStateChanged()
                    }
                    AndroidVideoExportService.RESULT_CANCELLED -> {
                        executionStateState = AudioExportExecutionState()
                        onToast("Video export cancelled")
                        onStateChanged()
                    }
                    AndroidVideoExportService.RESULT_ERROR -> {
                        executionStateState = AudioExportExecutionState()
                        onToast(resultData.getString("error") ?: "Video export failed")
                        onStateChanged()
                    }
                }
            }
        }
        executionStateState = AudioExportExecutionState(
            running = true,
            status = "Starting export…",
            isVideo = true
        )
        onStateChanged()
        try {
            AndroidVideoExportService.start(context, request, receiver)
        } catch (error: Exception) {
            executionStateState = AudioExportExecutionState()
            onToast(error.message ?: "Could not start video export")
            onStateChanged()
        }
    }

    override val completionActions = setOf(
        AudioExportCompletionAction.Share,
        AudioExportCompletionAction.PlayNow
    )

    override fun shareCompletion(completion: AudioExportCompletion) {
        scope.launch {
            val uri = runCatching { completion.shareableUri(context) }.getOrNull()
            if (uri == null) {
                onToast("Unable to share the exported file")
                return@launch
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = context.contentResolver.getType(uri)
                    ?: if (completion.isVideo) {
                        videoExportContainerOf(completion.outputName)?.mimeType
                            ?: VideoExportContainer.Mp4.mimeType
                    } else {
                        "audio/*"
                    }
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(completion.outputName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(
                    Intent.createChooser(intent, "Share audio")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            }.onFailure { onToast("Unable to share the exported file") }
        }
    }

    override fun playCompletion(completion: AudioExportCompletion) {
        scope.launch {
            val file = runCatching { completion.localPlayableFile(context) }.getOrNull()
            if (file == null) {
                onToast("Unable to open the exported file")
                return@launch
            }
            executionStateState = AudioExportExecutionState()
            onStateChanged()
            onPlayCompletion(file)
        }
    }

    override fun clearCompletion() {
        executionStateState = AudioExportExecutionState()
        onStateChanged()
    }

    override fun cancelExport() {
        if (!executionStateState.running) return
        executionStateState = executionStateState.copy(status = "Cancelling…")
        onStateChanged()
        if (runningExportIsVideo) {
            AndroidVideoExportService.cancel(context)
        } else {
            AndroidAudioExportService.cancel(context)
        }
    }
}
