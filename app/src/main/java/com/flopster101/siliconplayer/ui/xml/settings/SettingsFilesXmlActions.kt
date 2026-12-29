package com.flopster101.siliconplayer.ui.xml.settings

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.PLAYLIST_PACKAGE_EXTENSION
import com.flopster101.siliconplayer.PLAYLIST_PACKAGE_MIME_TYPE
import com.flopster101.siliconplayer.createPlaylistPackage
import com.flopster101.siliconplayer.downloads.extractZipTo
import com.flopster101.siliconplayer.parsePlaylistPackage
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.platform.playlistCoversDirectory
import com.flopster101.siliconplayer.platform.shareAndroidSettingsExport
import com.flopster101.siliconplayer.readBytesAtMost
import com.flopster101.siliconplayer.readPlaylistLibraryState
import com.flopster101.siliconplayer.restorePlaylistPackageCovers
import com.flopster101.siliconplayer.settings.porting.ExportResult
import com.flopster101.siliconplayer.settings.porting.ImportPreview
import com.flopster101.siliconplayer.settings.porting.PortingEntry
import com.flopster101.siliconplayer.settings.porting.PortingNode
import com.flopster101.siliconplayer.settings.porting.PortingPlatformInfo
import com.flopster101.siliconplayer.settings.porting.PortingSelection
import com.flopster101.siliconplayer.settings.porting.PortingShareRequest
import com.flopster101.siliconplayer.settings.porting.PortingVersionProvider
import com.flopster101.siliconplayer.settings.porting.SETTINGS_PORTING_MIME
import com.flopster101.siliconplayer.settings.porting.SettingsPortingEngine
import com.flopster101.siliconplayer.settings.porting.buildSettingsPortingCatalog
import com.flopster101.siliconplayer.settings.porting.defaultPortingFileName
import com.flopster101.siliconplayer.settings.porting.persistDecoderStateAfterImport
import com.flopster101.siliconplayer.settings.porting.pushDecoderStateToEngine
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSets
import com.flopster101.siliconplayer.ui.xml.dialogs.DirectoryTreeXmlSheet
import com.flopster101.siliconplayer.writePlaylistLibraryState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SettingsFilesXmlActions(
    private val fragment: Fragment,
    private val onSettingsChanged: () -> Unit,
    private val onPlaylistImported: () -> Unit,
    private val onPresetPacksChanged: () -> Unit
) {
    private var pendingExportIds: Set<String> = emptySet()
    private var pendingExportBytes: ByteArray? = null
    private var pendingExportKeyCount: Int = 0
    private var activePortingDialog: SettingsPortingXmlDialog? = null
    private val settingsExport = fragment.registerForActivityResult(
        ActivityResultContracts.CreateDocument(SETTINGS_PORTING_MIME)
    ) { uri ->
        val ids = pendingExportIds
        val cachedBytes = pendingExportBytes
        val cachedCount = pendingExportKeyCount
        pendingExportIds = emptySet()
        pendingExportBytes = null
        pendingExportKeyCount = 0
        if (uri != null && (cachedBytes != null || ids.isNotEmpty())) {
            writeSettingsExport(uri, ids, cachedBytes, cachedCount)
        } else {
            activePortingDialog?.setBusy(false)
        }
    }

    private val settingsImport = fragment.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            previewSettingsImport(uri)
        } else {
            activePortingDialog?.setBusy(false)
        }
    }

    private val playlistExport = fragment.registerForActivityResult(
        ActivityResultContracts.CreateDocument(PLAYLIST_PACKAGE_MIME_TYPE)
    ) { uri ->
        if (uri != null) runAction("Playlist export failed") { context ->
            withContext(Dispatchers.IO) {
                val data = createPlaylistPackage(readPlaylistLibraryState(prefs(context)))
                require(data.isNotEmpty()) { "Could not create a playlist package" }
                writeDocument(context, uri, data)
            }
            toast(context, "Playlists exported")
        }
    }

    private val playlistImport = fragment.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runAction("Playlist import failed") { context ->
            val imported = withContext(Dispatchers.IO) {
                parsePlaylistPackage(readDocument(context, uri, MAX_PLAYLIST_BYTES))
            } ?: error("Cannot read that playlist package")
            MaterialAlertDialogBuilder(context)
                .setTitle("Replace playlists?")
                .setMessage("This will replace all current playlists and folders with the backup contents.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Replace") { _, _ ->
                    runAction("Playlist import failed") { currentContext ->
                        withContext(Dispatchers.IO) {
                            val prefs = prefs(currentContext)
                            val covers = playlistCoversDirectory(currentContext)
                            val favorites = readPlaylistLibraryState(prefs).favorites
                            val restored = restorePlaylistPackageCovers(imported, covers).copy(favorites = favorites)
                            writePlaylistLibraryState(prefs, restored)
                        }
                        onPlaylistImported()
                        toast(currentContext, "Playlists imported")
                    }
                }.show()
        }
    }

    private val presetZip = fragment.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runAction("Preset pack import failed") { context ->
            withContext(Dispatchers.IO) { importPresetZip(context, uri) }
            onPresetPacksChanged()
            toast(context, "Preset pack imported")
        }
    }

    fun saveState(outState: Bundle) {
        outState.putStringArrayList(EXPORT_SELECTION, ArrayList(pendingExportIds))
    }

    fun restoreState(state: Bundle?) {
        pendingExportIds = state?.getStringArrayList(EXPORT_SELECTION).orEmpty().toSet()
    }

    fun exportPlaylists() = playlistExport.launch("playlists.$PLAYLIST_PACKAGE_EXTENSION")

    fun importPlaylists() = playlistImport.launch(
        arrayOf(PLAYLIST_PACKAGE_MIME_TYPE, "application/octet-stream", "*/*")
    )

    fun dismissDialogs() {
        activePortingDialog?.dismiss()
        activePortingDialog = null
    }

    fun showSettingsTransfer() {
        val context = fragment.requireContext()
        activePortingDialog?.dismiss()
        val catalog = buildSettingsPortingCatalog(prefs(context))
        val dialog = SettingsPortingXmlDialog(
            context = context,
            catalog = catalog,
            onShare = { ids -> shareSettings(ids) },
            onExport = { ids -> beginSettingsExport(ids) },
            onImport = { beginSettingsImport() },
            onConfirmImport = { _, text, ids -> applySettingsImport(text, ids) },
            onClosed = { activePortingDialog = null }
        )
        activePortingDialog = dialog
        dialog.show()
    }

    fun resetSettings() = runAction("Could not reset settings") { context ->
        withContext(Dispatchers.IO) {
            val prefs = prefs(context)
            val coreEntries = buildSettingsPortingCatalog(prefs)
                .filter { it.id == "audioCores" || it.id == "audioCoresPriority" }
                .flatMap { it.children.filterIsInstance<PortingNode.EntryHolder>() }
                .flatMap(::leaves)
            val coreKeys = coreEntries.flatMap { it.keys }.map { it.key }.toSet()
            val editor = prefs.edit()
            prefs.allKeys().filter { key ->
                key !in coreKeys && key != AppPreferenceKeys.PLAYLIST_LIBRARY_JSON &&
                    !key.startsWith("session_") &&
                    coreEntries.none { entry -> entry.dynamicKey?.invoke(key) != null }
            }.forEach(editor::remove)
            check(editor.commit()) { "Could not save defaults" }
        }
        toast(context, "App settings reset")
        onSettingsChanged()
    }

    fun showPresetPackImport() {
        val context = fragment.requireContext()
        MaterialAlertDialogBuilder(context)
            .setTitle("Import preset pack")
            .setItems(arrayOf("Choose folder", "Open ZIP")) { _, which ->
                if (which == 0) {
                    DirectoryTreeXmlSheet.show(context, Environment.getExternalStorageDirectory(), "Add preset folder") { folder ->
                        runAction("Preset pack import failed") { currentContext ->
                            withContext(Dispatchers.IO) {
                                require(hasPresets(folder)) { "Folder has no .milk presets" }
                                ProjectMPresetSets.addUserSet(prefs(currentContext), folder.canonicalPath)
                            }
                            onPresetPacksChanged()
                            toast(currentContext, "Preset folder added")
                        }
                    }
                } else {
                    presetZip.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun shareSettings(ids: Set<String>) {
        activePortingDialog?.setBusy(true)
        runAction(
            failure = "Export failed",
            onFinally = { activePortingDialog?.setBusy(false) }
        ) { context ->
            val result = withContext(Dispatchers.IO) {
                val prefs = prefs(context)
                SettingsPortingEngine.buildExport(prefs, buildSettingsPortingCatalog(prefs), PortingSelection(ids))
            }
            when (result) {
                is ExportResult.Failed -> toast(context, result.message)
                is ExportResult.Ok -> {
                    shareAndroidSettingsExport(
                        context,
                        PortingShareRequest(
                            result.text.encodeToByteArray(),
                            defaultPortingFileName(PortingVersionProvider.appVersion)
                        )
                    )
                    toast(context, "Shared ${result.keyCount} values")
                }
            }
        }
    }

    private fun beginSettingsExport(ids: Set<String>) {
        if (fragment.activity == null) return
        activePortingDialog?.setBusy(true)
        runAction("Export failed") { context ->
            val result = try {
                withContext(Dispatchers.IO) {
                    val prefs = prefs(context)
                    SettingsPortingEngine.buildExport(prefs, buildSettingsPortingCatalog(prefs), PortingSelection(ids))
                }
            } catch (error: CancellationException) {
                activePortingDialog?.setBusy(false)
                throw error
            } catch (error: Exception) {
                activePortingDialog?.setBusy(false)
                throw error
            }
            when (result) {
                is ExportResult.Failed -> {
                    activePortingDialog?.setBusy(false)
                    toast(context, result.message)
                }
                is ExportResult.Ok -> {
                    pendingExportIds = ids
                    pendingExportBytes = result.text.encodeToByteArray()
                    pendingExportKeyCount = result.keyCount
                    runCatching {
                        settingsExport.launch(defaultPortingFileName(PortingVersionProvider.appVersion))
                    }.onFailure { error ->
                        pendingExportIds = emptySet()
                        pendingExportBytes = null
                        pendingExportKeyCount = 0
                        activePortingDialog?.setBusy(false)
                        toast(context, "Export failed: ${error.message ?: "Unknown error"}")
                    }
                }
            }
        }
    }

    private fun writeSettingsExport(uri: Uri, ids: Set<String>, cachedBytes: ByteArray?, cachedCount: Int) {
        activePortingDialog?.setBusy(true)
        runAction(
            failure = "Export failed",
            onFinally = { activePortingDialog?.setBusy(false) }
        ) { context ->
            val keyCount = withContext(Dispatchers.IO) {
                if (cachedBytes != null) {
                    writeDocument(context, uri, cachedBytes)
                    cachedCount
                } else {
                    val prefs = prefs(context)
                    val result = SettingsPortingEngine.buildExport(
                        prefs, buildSettingsPortingCatalog(prefs), PortingSelection(ids)
                    )
                    when (result) {
                        is ExportResult.Failed -> error(result.message)
                        is ExportResult.Ok -> {
                            writeDocument(context, uri, result.text.encodeToByteArray())
                            result.keyCount
                        }
                    }
                }
            }
            toast(context, "Exported $keyCount values")
        }
    }

    private fun beginSettingsImport() {
        if (fragment.context == null) return
        activePortingDialog?.setBusy(true)
        runCatching {
            settingsImport.launch(arrayOf(SETTINGS_PORTING_MIME, "application/octet-stream", "text/plain", "*/*"))
        }.onFailure { error ->
            activePortingDialog?.setBusy(false)
            fragment.context?.let { toast(it, "Import failed: ${error.message ?: "Unknown error"}") }
        }
    }

    private fun previewSettingsImport(uri: Uri) {
        activePortingDialog?.setBusy(true)
        runAction(
            failure = "Import failed",
            onFinally = { activePortingDialog?.setBusy(false) }
        ) { context ->
            val (text, preview) = withContext(Dispatchers.IO) {
                val text = readDocument(context, uri, MAX_SETTINGS_BYTES).decodeToString()
                val prefs = prefs(context)
                text to SettingsPortingEngine.prepareImport(
                    prefs, buildSettingsPortingCatalog(prefs), text, PortingPlatformInfo.current
                )
            }
            val ok = preview as? ImportPreview.Ok
            if (ok == null) {
                toast(context, "Cannot read that settings file")
                return@runAction
            }
            activePortingDialog?.showImportConfirm(ok, text)
        }
    }

    private fun applySettingsImport(text: String, ids: Set<String>) {
        activePortingDialog?.setBusy(true)
        runAction(
            failure = "Import failed",
            onFinally = { activePortingDialog?.setBusy(false) }
        ) { context ->
            val skipped = withContext(Dispatchers.IO) {
                val prefs = prefs(context)
                val result = SettingsPortingEngine.applyImport(
                    prefs, buildSettingsPortingCatalog(prefs), text, PortingSelection(ids), PortingPlatformInfo.current
                )
                pushDecoderStateToEngine(prefs)
                persistDecoderStateAfterImport(prefs)
                result
            }
            toast(
                context,
                if (skipped.isEmpty()) "Imported"
                else "Imported with ${skipped.size} value(s) skipped"
            )
            dismissDialogs()
            onSettingsChanged()
        }
    }

    private suspend fun importPresetZip(context: Context, uri: Uri) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        val label = name.orEmpty().substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9 ._-]"), "_")
            .trim('.', ' ').take(80).ifBlank { "Preset pack" }
        val root = File(context.filesDir, "projectm_user_packs").apply { mkdirs() }
        val target = File(root, label).let {
            if (it.exists()) File(root, "$label ${UUID.randomUUID().toString().take(8)}") else it
        }
        check(target.mkdir()) { "Could not create the preset folder" }
        var imported = false
        var archive: File? = null
        try {
            val zipFile = File.createTempFile("preset-pack-", ".zip", context.cacheDir)
            archive = zipFile
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                zipFile.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var bytes = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        bytes += n
                        check(bytes <= MAX_PRESET_ZIP_BYTES) { "Preset ZIP exceeds the size limit" }
                        output.write(buffer, 0, n)
                    }
                }
            }
            extractZipTo(zipFile, target, stripTopLevel = false,
                maxUncompressedBytes = MAX_EXTRACTED_PRESET_BYTES, maxEntries = 30_000)
            require(hasPresets(target)) { "ZIP has no .milk presets" }
            ProjectMPresetSets.addUserSet(prefs(context), target.absolutePath)
            imported = true
        } finally {
            archive?.delete()
            if (!imported) target.deleteRecursively()
        }
    }

    private fun hasPresets(dir: File): Boolean =
        dir.walkTopDown().any { it.isFile && it.extension.equals("milk", ignoreCase = true) }

    private fun readDocument(context: Context, uri: Uri, limit: Int): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { readBytesAtMost(it, limit) }
            ?: error("Could not read the file or it exceeds the size limit")

    private fun writeDocument(context: Context, uri: Uri, data: ByteArray) {
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
    }

    private fun prefs(context: Context) =
        context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)

    private fun runAction(
        failure: String,
        onFinally: (() -> Unit)? = null,
        block: suspend (Context) -> Unit
    ) {
        val activity = fragment.activity ?: run {
            onFinally?.invoke()
            return
        }
        fragment.lifecycleScope.launch {
            try {
                block(activity)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                toast(activity, "$failure: ${error.message ?: "Unknown error"}")
            } finally {
                onFinally?.invoke()
            }
        }
    }

    private fun toast(context: Context, message: String) =
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    private fun leaves(holder: PortingNode.EntryHolder): List<PortingEntry> =
        if (holder.children.isEmpty()) listOf(holder.entry) else holder.children.flatMap(::leaves)

    private companion object {
        const val EXPORT_SELECTION = "settings_export_selection"
        const val MAX_SETTINGS_BYTES = 4 * 1024 * 1024
        const val MAX_PLAYLIST_BYTES = 64 * 1024 * 1024
        const val MAX_PRESET_ZIP_BYTES = 128L * 1024 * 1024
        const val MAX_EXTRACTED_PRESET_BYTES = 512L * 1024 * 1024
    }
}
