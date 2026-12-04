package com.flopster101.siliconplayer.desktop

import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * Desktop file dialogs: the XDG portal when the session offers one, Swing otherwise (SSH, a
 * headless run, a desktop without a portal).
 *
 * Each call blocks while its dialog is open, so all of them are suspending. The portal dialog lives
 * in another process, and a plain blocking wait would freeze the app window while it is up.
 */
internal object DesktopFileDialogs {
    suspend fun openFile(
        title: String,
        filters: List<DesktopFileFilter> = emptyList(),
        currentFolder: File? = null
    ): File? = show(
        portal = { DesktopFileChooserPortal.openFile(title, filters, currentFolder) },
        swing = {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.FILES_ONLY
                filters.firstOrNull()?.let { fileFilter = it.toSwingFilter() }
                currentFolder?.let { currentDirectory = it }
            }
            if (chooser.showOpenDialog(DesktopWindowHandle.currentWindow()) == JFileChooser.APPROVE_OPTION) {
                chooser.selectedFile
            } else {
                null
            }
        }
    )

    suspend fun saveFile(
        title: String,
        suggestedName: String,
        filters: List<DesktopFileFilter> = emptyList(),
        currentFolder: File? = null
    ): File? = show(
        portal = {
            DesktopFileChooserPortal.saveFile(title, suggestedName, filters, currentFolder)
        },
        swing = {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.FILES_ONLY
                filters.firstOrNull()?.let { fileFilter = it.toSwingFilter() }
                currentFolder?.let { currentDirectory = it }
                selectedFile = File(currentFolder ?: File(""), suggestedName)
            }
            if (chooser.showSaveDialog(DesktopWindowHandle.currentWindow()) == JFileChooser.APPROVE_OPTION) {
                chooser.selectedFile
            } else {
                null
            }
        }
    )

    suspend fun selectFolder(title: String, currentFolder: File? = null): File? = show(
        portal = { DesktopFileChooserPortal.selectFolder(title, currentFolder) },
        swing = {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                currentFolder?.let { currentDirectory = it }
            }
            if (chooser.showOpenDialog(DesktopWindowHandle.currentWindow()) == JFileChooser.APPROVE_OPTION) {
                chooser.selectedFile
            } else {
                null
            }
        }
    )

    private suspend fun show(
        portal: () -> DesktopFileChooserPortal.Result,
        swing: () -> File?
    ): File? = withContext(Dispatchers.IO) {
        // Interruptible so a cancelled export does not leave the dialog parked on this thread.
        when (val result = runInterruptible { portal() }) {
            is DesktopFileChooserPortal.Result.Picked -> result.file
            // A cancel must not reopen the same question in a different toolkit.
            DesktopFileChooserPortal.Result.Cancelled -> null
            DesktopFileChooserPortal.Result.Unavailable -> swingOnEventThread(swing)
        }
    }

    private fun swingOnEventThread(dialog: () -> File?): File? {
        if (SwingUtilities.isEventDispatchThread()) return dialog()
        var result: File? = null
        SwingUtilities.invokeAndWait { result = dialog() }
        return result
    }

    private fun DesktopFileFilter.toSwingFilter(): FileNameExtensionFilter =
        FileNameExtensionFilter(label, *extensions.toTypedArray())
}
