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
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.export.AndroidAudioExportService
import com.flopster101.siliconplayer.export.AndroidVideoExportService
import com.flopster101.siliconplayer.export.AudioExportCodec
import com.flopster101.siliconplayer.export.AudioExportCompletedTrack
import com.flopster101.siliconplayer.export.AudioExportCompletion
import com.flopster101.siliconplayer.export.AudioExportCompletionAction
import com.flopster101.siliconplayer.export.AudioExportDestinationConflict
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportExecutionState
import com.flopster101.siliconplayer.export.AudioExportPlatformAdapter
import com.flopster101.siliconplayer.export.AudioExportPlaybackRequests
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun rememberAndroidAudioExportPlatformAdapter(
    context: Context,
    prefs: AppPreferences,
    toastHandler: ToastHandler
): AudioExportPlatformAdapter {
    var externalBinaryLocationState by remember {
        mutableStateOf(
            prefs.getString(AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG, null)
                ?.takeIf { File(it).isFile && File(it).canExecute() }
        )
    }
    var externalBinaryName by remember {
        mutableStateOf(prefs.getString(AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG_NAME, null))
    }
    var destinationLocationState by remember {
        mutableStateOf<String?>(AndroidAudioExportService.DESTINATION_MUSIC)
    }
    var destinationLabelState by remember { mutableStateOf<String?>(null) }
    var destinationDescriptionState by remember { mutableStateOf("Music") }
    var destinationRenamedNameState by remember { mutableStateOf<String?>(null) }
    var executionStateState by remember { mutableStateOf(AudioExportExecutionState()) }
    var runningExportIsVideo by remember { mutableStateOf(false) }
    val supportedCodecs = remember {
        detectAndroidMediaCodecEncoders().ifEmpty { setOf(AudioExportCodec.Aac) }
    }
    var mediaCodecVideoEncoders by remember {
        mutableStateOf(
            detectAndroidMediaCodecVideoEncoderOptions().ifEmpty {
                listOf(VideoExportEncoderOption(VideoExportCodec.H264, VideoExportCodec.H264.label))
            }
        )
    }
    var ffmpegVideoCodecs by remember { mutableStateOf(VideoExportCodec.entries.toList()) }
    var ffmpegVideoAudioCodecs by remember { mutableStateOf(VideoExportAudioCodec.entries.toList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(externalBinaryLocationState) {
        val binary = externalBinaryLocationState ?: return@LaunchedEffect
        val encoders = withContext(Dispatchers.IO) { probeFfmpegEncoders(binary) } ?: return@LaunchedEffect
        availableVideoCodecs(encoders).takeIf { it.isNotEmpty() }?.let { ffmpegVideoCodecs = it }
        availableVideoAudioCodecs(encoders).takeIf { it.isNotEmpty() }
            ?.let { ffmpegVideoAudioCodecs = it }
    }
    val binaryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching { importAndroidFfmpegBinary(context, uri) }
            result.onSuccess { (file, name) ->
                externalBinaryLocationState = file.absolutePath
                externalBinaryName = name
                prefs.edit()
                    .putString(AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG, file.absolutePath)
                    .putString(AppPreferenceKeys.AUDIO_EXPORT_EXTERNAL_FFMPEG_NAME, name)
                    .apply()
                toastHandler.showToast("Imported $name")
            }.onFailure { error ->
                toastHandler.showToast(error.message ?: "Could not import FFmpeg")
            }
        }
    }
    val destinationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            destinationRenamedNameState = null
            destinationLocationState = uri.toString()
            destinationLabelState = readAndroidDocumentName(context, uri)
            destinationDescriptionState = formatAndroidDocumentUri(context, uri)
        }
    }
    return remember(binaryLauncher, destinationLauncher) {
        object : AudioExportPlatformAdapter {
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
            override fun videoEncoderOptionsFor(
                encoder: AudioExportEncoder
            ): List<VideoExportEncoderOption> =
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
            override fun videoContainersFor(
                encoder: AudioExportEncoder
            ): List<VideoExportContainer> =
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

            override fun chooseExternalBinary() {
                binaryLauncher.launch(arrayOf("*/*"))
            }

            override fun chooseDestination(suggestedFileName: String) {
                destinationLauncher.launch(suggestedFileName)
            }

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
                        // <Q: no MediaStore query; service uniquifies.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
                        val displayName = destinationLabelState?.takeIf { it.isNotBlank() }
                            ?: return null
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
                        // Fresh SAF pick: picker just created it; never prompt.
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
                return when {
                    location == AndroidVideoExportService.DESTINATION_MOVIES ||
                        location == AndroidAudioExportService.DESTINATION_MUSIC -> {
                        // DISPLAY_NAME only; nothing on disk yet.
                        destinationRenamedNameState = newName
                        destinationLabelState = newName
                        true
                    }
                    location.startsWith("content://") -> {
                        val uri = Uri.parse(location)
                        if (!DocumentsContract.isDocumentUri(context, uri)) return false
                        // Never rename the picked document; chosen name rides the request.
                        val parentId = runCatching {
                            DocumentsContract.getDocumentId(uri)
                        }.getOrNull()?.substringBeforeLast('/', "") ?: return false
                        if (androidDocumentChildExists(context, uri, parentId, newName)) return false
                        destinationRenamedNameState = newName
                        destinationLabelState = newName
                        true
                    }
                    else -> {
                        // Repoint only; existing file stays.
                        val file = File(location)
                        val target = File(file.parentFile, newName)
                        if (target.exists()) return false
                        destinationLocationState = target.absolutePath
                        destinationRenamedNameState = newName
                        destinationLabelState = newName
                        true
                    }
                }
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
            }

            override fun startExport(request: AudioExportUiRequest) {
                if (executionStateState.running) return
                runningExportIsVideo = false
                val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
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
                            }
                            AndroidAudioExportService.RESULT_COMPLETE -> {
                                executionStateState = AudioExportExecutionState(
                                    completion = resultData.toAudioExportCompletion()
                                )
                            }
                            AndroidAudioExportService.RESULT_CANCELLED -> {
                                executionStateState = AudioExportExecutionState()
                                toastHandler.showToast("Audio export cancelled")
                            }
                            AndroidAudioExportService.RESULT_ERROR -> {
                                executionStateState = AudioExportExecutionState()
                                toastHandler.showToast(
                                    resultData.getString("error") ?: "Audio export failed"
                                )
                            }
                        }
                    }
                }
                executionStateState = AudioExportExecutionState(
                    running = true,
                    status = "Starting export…"
                )
                try {
                    AndroidAudioExportService.start(context, request, receiver)
                } catch (error: Exception) {
                    executionStateState = AudioExportExecutionState()
                    toastHandler.showToast(error.message ?: "Could not start audio export")
                }
            }

            override fun startVideoExport(request: VideoExportUiRequest) {
                if (executionStateState.running) return
                runningExportIsVideo = true
                val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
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
                            }
                            AndroidVideoExportService.RESULT_COMPLETE -> {
                                executionStateState = AudioExportExecutionState(
                                    completion = resultData.toAudioExportCompletion()
                                )
                            }
                            AndroidVideoExportService.RESULT_CANCELLED -> {
                                executionStateState = AudioExportExecutionState()
                                toastHandler.showToast("Video export cancelled")
                            }
                            AndroidVideoExportService.RESULT_ERROR -> {
                                executionStateState = AudioExportExecutionState()
                                toastHandler.showToast(
                                    resultData.getString("error") ?: "Video export failed"
                                )
                            }
                        }
                    }
                }
                executionStateState = AudioExportExecutionState(
                    running = true,
                    status = "Starting export…",
                    isVideo = true
                )
                try {
                    AndroidVideoExportService.start(context, request, receiver)
                } catch (error: Exception) {
                    executionStateState = AudioExportExecutionState()
                    toastHandler.showToast(error.message ?: "Could not start video export")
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
                        toastHandler.showToast("Unable to share the exported file")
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
                    }.onFailure {
                        toastHandler.showToast("Unable to share the exported file")
                    }
                }
            }

            override fun playCompletion(completion: AudioExportCompletion) {
                scope.launch {
                    val file = runCatching {
                        completion.localPlayableFile(context)
                    }.getOrNull()
                    if (file == null) {
                        toastHandler.showToast("Unable to open the exported file")
                        return@launch
                    }
                    withContext(Dispatchers.Main) {
                        executionStateState = AudioExportExecutionState()
                        AudioExportPlaybackRequests.request(file)
                    }
                }
            }

            override fun clearCompletion() {
                executionStateState = AudioExportExecutionState()
            }

            override fun cancelExport() {
                if (!executionStateState.running) return
                executionStateState = executionStateState.copy(status = "Cancelling…")
                if (runningExportIsVideo) {
                    AndroidVideoExportService.cancel(context)
                } else {
                    AndroidAudioExportService.cancel(context)
                }
            }
        }
    }
}

internal fun findAndroidMediaStoreExport(context: Context, collection: Uri, displayName: String): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val cursor = runCatching {
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(displayName),
            null
        )
    }.getOrNull() ?: return null
    return cursor.use { if (it.moveToFirst()) displayName else null }
}

internal fun androidDocumentRenamable(context: Context, uri: Uri): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false
    // getDocumentFlags hidden; FLAG_SUPPORTS_RENAME via cursor.
    val cursor = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
            null,
            null,
            null
        )
    }.getOrNull() ?: return false
    return cursor.use { cur ->
        if (!cur.moveToFirst()) return false
        val flags = cur.getInt(0)
        flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME != 0
    }
}

internal fun androidDocumentChildExists(
    context: Context,
    documentUri: Uri,
    parentDocumentId: String,
    displayName: String
): Boolean {
    if (parentDocumentId.isEmpty()) return false
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
        documentUri,
        parentDocumentId
    )
    return runCatching {
        context.contentResolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            "${DocumentsContract.Document.COLUMN_DISPLAY_NAME} = ?",
            arrayOf(displayName),
            null
        )?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)
}

internal fun readAndroidDocumentName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

internal fun formatAndroidDocumentUri(context: Context, uri: Uri): String {
    val documentId = runCatching {
        when {
            DocumentsContract.isDocumentUri(context, uri) -> DocumentsContract.getDocumentId(uri)
            DocumentsContract.isTreeUri(uri) -> DocumentsContract.getTreeDocumentId(uri)
            else -> null
        }
    }.getOrNull()
    val decodedId = documentId?.let(Uri::decode)?.substringAfter(':')?.removePrefix("/")
    return decodedId?.takeIf { it.isNotBlank() }
        ?: readAndroidDocumentName(context, uri)
        ?: uri.lastPathSegment?.let(Uri::decode)
        ?: "Selected document"
}

internal suspend fun importAndroidFfmpegBinary(context: Context, uri: Uri): Pair<File, String> =
    withContext(Dispatchers.IO) {
        val displayName = context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "ffmpeg"
        val directory = File(context.filesDir, "audio-export").apply { mkdirs() }
        val destination = File(directory, "ffmpeg")
        val temporary = File(directory, "ffmpeg.importing")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalArgumentException("Could not open the selected binary")
            if (temporary.length() == 0L) throw IllegalArgumentException("The selected binary is empty")
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
            if (!destination.setExecutable(true, false) && !destination.canExecute()) {
                throw IllegalStateException("Could not make the imported binary executable")
            }
            destination to displayName
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

internal fun Bundle.toAudioExportCompletion(): AudioExportCompletion {
    val title = getString("trackTitle") ?: "Exported audio"
    return AudioExportCompletion(
        outputName = getString("outputName") ?: title,
        outputLocation = getString("outputLocation").orEmpty(),
        formatLabel = getString("formatLabel").orEmpty(),
        durationSeconds = getDouble("durationSeconds"),
        sizeBytes = getLong("sizeBytes"),
        elapsedSeconds = getDouble("elapsedSeconds"),
        tracks = listOf(
            AudioExportCompletedTrack(title = title, durationSeconds = getDouble("durationSeconds"))
        ),
        isVideo = getBoolean("isVideo", false)
    )
}

internal suspend fun AudioExportCompletion.shareableUri(context: Context): Uri? =
    withContext(Dispatchers.IO) {
        val parsed = Uri.parse(outputLocation)
        when (parsed.scheme) {
            "content" -> parsed
            "file" -> parsed.path?.let { path -> File(path).toShareableUri(context) }
            else -> File(outputLocation).toShareableUri(context)
        }
    }

internal fun File.toShareableUri(context: Context): Uri? {
    if (!isFile) return null
    return runCatching {
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            this
        )
    }.getOrElse {
        // Exported files live outside the app sandbox, so shared copies are staged in cache.
        val staged = File(context.cacheDir, "export_share/$name").apply {
            parentFile?.mkdirs()
            writeBytes(readBytes())
        }
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            staged
        )
    }
}

internal suspend fun AudioExportCompletion.localPlayableFile(context: Context): File? =
    withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(outputLocation)
            if (parsed.scheme == "content") {
                val target = File(context.cacheDir, "export_playback/$outputName").apply {
                    parentFile?.mkdirs()
                }
                context.contentResolver.openInputStream(parsed)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Could not read the exported file")
                target
            } else {
                File(if (parsed.scheme == "file") parsed.path.orEmpty() else outputLocation)
                    .takeIf { it.isFile }
            }
        }.getOrNull()
    }
