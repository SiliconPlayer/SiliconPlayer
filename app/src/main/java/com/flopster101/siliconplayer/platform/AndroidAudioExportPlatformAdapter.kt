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
import androidx.core.content.FileProvider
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