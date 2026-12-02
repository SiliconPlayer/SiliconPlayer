package com.flopster101.siliconplayer.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.flopster101.siliconplayer.platform.LocalToastHandler
import com.flopster101.siliconplayer.platform.ToastHandler
import com.flopster101.siliconplayer.settings.porting.PortingFileIo
import com.flopster101.siliconplayer.settings.porting.PortingFileSource
import com.flopster101.siliconplayer.settings.porting.PortingFileTarget
import com.flopster101.siliconplayer.settings.porting.PortingShareRequest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Desktop settings porting IO via the XDG FileChooser portal. Without a
 * session bus the pickers report [DesktopFileChooserPortal.Result.Unavailable],
 * so the flow degrades to a toast.
 */
@Composable
internal fun rememberDesktopPortingFileIo(): PortingFileIo {
    val toastHandler = LocalToastHandler.current
    return remember(toastHandler) {
        object : PortingFileIo {
            override suspend fun pickExportTarget(defaultName: String): PortingFileTarget? {
                val picked = withContext(Dispatchers.IO) {
                    DesktopFileChooserPortal.saveFile("Export settings as\u2026", defaultName)
                } as? DesktopFileChooserPortal.Result.Picked
                if (picked == null) {
                    toastUnavailable(toastHandler)
                    return null
                }
                return PortingFileTarget(picked.file.absolutePath)
            }

            override suspend fun writeTarget(target: PortingFileTarget, data: ByteArray) {
                withContext(Dispatchers.IO) {
                    File(target.pathOrUri).writeBytes(data)
                }
            }

            override suspend fun pickImportSource(): PortingFileSource? {
                val picked = withContext(Dispatchers.IO) {
                    DesktopFileChooserPortal.openFile("Import settings file (.spxs)")
                } as? DesktopFileChooserPortal.Result.Picked
                if (picked == null) {
                    toastUnavailable(toastHandler)
                    return null
                }
                val file = picked.file
                if (!file.isFile) {
                    toastHandler.showToast("Cannot read that settings file")
                    return null
                }
                val bytes = withContext(Dispatchers.IO) {
                    file.inputStream().use { com.flopster101.siliconplayer.readBytesAtMost(it, MAX_PORTING_FILE_BYTES) }
                }
                if (bytes == null) {
                    toastHandler.showToast("That settings file is too large")
                    return null
                }
                return PortingFileSource(file.name, bytes)
            }

            override suspend fun shareExport(portingData: PortingShareRequest) {
                // No desktop share sheet: the save dialog is the closest flow.
                val target = pickExportTarget(portingData.fileName) ?: return
                writeTarget(target, portingData.bytes)
                toastHandler.showToast("Saved ${portingData.fileName}")
            }

            override fun toast(message: String) {
                toastHandler.showToast(message)
            }
        }
    }
}

private fun toastUnavailable(toastHandler: ToastHandler) {
    toastHandler.showToast("No file picker available (requires XDG desktop portal)")
}

private const val MAX_PORTING_FILE_BYTES = 4 * 1024 * 1024
