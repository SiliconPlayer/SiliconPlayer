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
    private val settingsExport = fragment.registerForActivityResult(
        ActivityResultContracts.CreateDocument(SETTINGS_PORTING_MIME)
    ) { uri ->
        val ids = pendingExportIds
        pendingExportIds = emptySet()
        if (uri != null && ids.isNotEmpty()) exportSettings(ids, uri)
    }

    private val settingsImport = fragment.registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) previewSettingsImport(it)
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

    fun showSettingsTransfer() {
        val context = fragment.requireContext()
        val entries = buildSettingsPortingCatalog(prefs(context)).flatMap { section ->
            section.children.filterIsInstance<PortingNode.EntryHolder>().flatMap { entry ->
                choices(entry, section.label)
            }
        }
        val selected = entries.map { it.selected }.toBooleanArray()
        MaterialAlertDialogBuilder(context)
            .setTitle("Export and import settings")
            .setMultiChoiceItems(entries.map { it.label }.toTypedArray(), selected) { _, index, checked ->
                selected[index] = checked
            }
            .setNegativeButton("Import") { _, _ ->
                settingsImport.launch(arrayOf(SETTINGS_PORTING_MIME, "application/octet-stream", "text/plain", "*/*"))
            }
            .setNeutralButton("Share") { _, _ ->
                exportSettings(entries.indices.filter { selected[it] }.map { entries[it].id }.toSet(), null)
            }
            .setPositiveButton("Export") { _, _ ->
                val ids = entries.indices.filter { selected[it] }.map { entries[it].id }.toSet()
                if (ids.isEmpty()) {
                    toast(context, "Select settings to export")
                } else {
                    pendingExportIds = ids
                    settingsExport.launch(defaultPortingFileName(PortingVersionProvider.appVersion))
                }
            }.show()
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

    private fun exportSettings(ids: Set<String>, uri: Uri?) = runAction("Settings export failed") { context ->
        val result = withContext(Dispatchers.IO) {
            val prefs = prefs(context)
            SettingsPortingEngine.buildExport(prefs, buildSettingsPortingCatalog(prefs), PortingSelection(ids))
        }
        when (result) {
            is ExportResult.Failed -> error(result.message)
            is ExportResult.Ok -> {
                val bytes = result.text.encodeToByteArray()
                if (uri != null) {
                    withContext(Dispatchers.IO) { writeDocument(context, uri, bytes) }
                    toast(context, "Exported ${result.keyCount} values")
                } else {
                    shareAndroidSettingsExport(
                        context, PortingShareRequest(bytes, defaultPortingFileName(PortingVersionProvider.appVersion))
                    )
                }
            }
        }
    }

    private fun previewSettingsImport(uri: Uri) = runAction("Settings import failed") { context ->
        val (text, preview) = withContext(Dispatchers.IO) {
            val text = readDocument(context, uri, MAX_SETTINGS_BYTES).decodeToString()
            val prefs = prefs(context)
            text to SettingsPortingEngine.prepareImport(
                prefs, buildSettingsPortingCatalog(prefs), text, PortingPlatformInfo.current
            )
        }
        val sections = (preview as? ImportPreview.Ok)?.sections?.distinctBy { it.entryId }
            ?: error("Cannot read that settings file")
        require(sections.isNotEmpty()) { "The file has no supported settings" }
        val selected = BooleanArray(sections.size) { true }
        MaterialAlertDialogBuilder(context)
            .setTitle("Import settings?")
            .setMultiChoiceItems(
                sections.map { "${it.sectionLabel} · ${it.entryLabel}" }.toTypedArray(), selected
            ) { _, index, checked -> selected[index] = checked }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Import") { _, _ ->
                val ids = sections.indices.filter { selected[it] }.map { sections[it].entryId }.toSet()
                if (ids.isEmpty()) return@setPositiveButton
                runAction("Settings import failed") { currentContext ->
                    val skipped = withContext(Dispatchers.IO) {
                        val prefs = prefs(currentContext)
                        val result = SettingsPortingEngine.applyImport(
                            prefs, buildSettingsPortingCatalog(prefs), text, PortingSelection(ids), PortingPlatformInfo.current
                        )
                        pushDecoderStateToEngine(prefs)
                        persistDecoderStateAfterImport(prefs)
                        result
                    }
                    toast(currentContext, if (skipped.isEmpty()) "Settings imported"
                        else "Settings imported with ${skipped.size} values skipped")
                    onSettingsChanged()
                }
            }.show()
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

    private fun runAction(failure: String, block: suspend (Context) -> Unit) {
        val activity = fragment.activity ?: return
        fragment.lifecycleScope.launch {
            try {
                block(activity)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                toast(activity, "$failure: ${error.message ?: "Unknown error"}")
            }
        }
    }

    private fun toast(context: Context, message: String) =
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    private data class Choice(val id: String, val label: String, val selected: Boolean)

    private fun choices(holder: PortingNode.EntryHolder, prefix: String): List<Choice> {
        val label = "$prefix · ${holder.entry.label}"
        return if (holder.children.isEmpty()) {
            listOf(Choice(holder.entry.id, label, holder.entry.defaultSelected))
        } else holder.children.flatMap { choices(it, label) }
    }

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
