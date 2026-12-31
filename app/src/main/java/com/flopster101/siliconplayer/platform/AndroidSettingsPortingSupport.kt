package com.flopster101.siliconplayer.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.flopster101.siliconplayer.settings.porting.PortingFileIo
import com.flopster101.siliconplayer.settings.porting.PortingFileSource
import com.flopster101.siliconplayer.settings.porting.PortingFileTarget
import com.flopster101.siliconplayer.settings.porting.PortingShareRequest
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val PORTING_MIME_TYPE = "application/x-siliconplayer-settings"

/**
 * SAF-backed settings porting IO: system save/open pickers plus the standard
 * FileProvider share sheet for cross-device exports.
 */
internal suspend fun shareAndroidSettingsExport(context: Context, portingData: PortingShareRequest) {
    val contentUri = withContext(Dispatchers.IO) {
        val shareDir = File(context.cacheDir, "shared_settings").apply { mkdirs() }
        val shareFile = File(shareDir, portingData.fileName)
        shareFile.writeBytes(portingData.bytes)
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            shareFile
        )
    }
    withContext(kotlinx.coroutines.Dispatchers.Main) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = PORTING_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, portingData.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share settings"))
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
