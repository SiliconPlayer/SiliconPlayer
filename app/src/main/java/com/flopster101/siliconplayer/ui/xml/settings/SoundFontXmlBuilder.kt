package com.flopster101.siliconplayer.ui.xml.settings

import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.downloads.formatByteSize
import com.flopster101.siliconplayer.soundfont.SoundFontDetails
import com.flopster101.siliconplayer.soundfont.SoundFontEntry
import java.io.File
import java.util.Locale

internal fun isSoundFontFile(file: File): Boolean =
    file.extension.lowercase(Locale.US) in setOf("sf2", "sf3", "sf2pack")

internal object SoundFontXmlBuilder {

    interface Callbacks {
        fun onAddRequested()
        fun onDownloadRequested()
        fun onClearRequested()
        fun onGainPreview(entry: SoundFontEntry, value: Int)
        fun onGainCommit(entry: SoundFontEntry, value: Int)
        fun onUse(entry: SoundFontEntry)
        fun onToggle(entry: SoundFontEntry, enabled: Boolean)
        fun onRemove(entry: SoundFontEntry)
    }

    fun build(
        entries: List<SoundFontEntry>,
        details: Map<String, SoundFontDetails?>,
        downloadDirectory: File,
        callbacks: Callbacks
    ): List<SettingsRowItem> {
        val active = entries.firstOrNull { it.enabled && File(it.file).isFile }
        val downloadTarget = File(downloadDirectory, FluidSynthConfig.downloadFileName).absolutePath
        val alreadyDownloaded = entries.any { it.file == downloadTarget && File(it.file).isFile }
        return buildList {
            add(SettingsRowItem.SectionHeader("sec_sf", "SoundFonts", isFirst = true))
            add(
                SettingsRowItem.SoundFontLoaded(
                    id = "soundfont_loaded",
                    subtitle = active?.label ?: "Nothing loaded. MIDI files play silently."
                )
            )
            entries.forEach { entry ->
                val missing = !File(entry.file).isFile
                val entryDetails = details[entry.file]
                val detailsText = when {
                    missing -> "Not available"
                    entryDetails != null && entryDetails.presetCount > 0 ->
                        "${entryDetails.presetCount} presets, ${formatByteSize(entryDetails.sizeBytes)}"
                    entryDetails != null -> formatByteSize(entryDetails.sizeBytes)
                    else -> "Reading…"
                }
                add(
                    SettingsRowItem.SoundFontCard(
                        id = "soundfont_${entry.file}",
                        file = entry.file,
                        label = entry.label,
                        formatLabel = entry.formatLabel,
                        enabled = entry.enabled,
                        path = entry.file,
                        detailsText = detailsText,
                        missing = missing,
                        gainPercent = entry.gainPercent,
                        onGainPreview = { callbacks.onGainPreview(entry, it) },
                        onGainCommit = { callbacks.onGainCommit(entry, it) },
                        onUse = { callbacks.onUse(entry) },
                        onToggle = { callbacks.onToggle(entry, it) },
                        onRemove = { callbacks.onRemove(entry) }
                    )
                )
            }
            add(SettingsRowItem.SoundFontAdd(id = "soundfont_add") { callbacks.onAddRequested() })
            add(SettingsRowItem.SectionHeader("sec_sf_library", "Library"))
            add(
                SettingsRowItem.Navigation(
                    id = "soundfont_download",
                    title = "Download ${FluidSynthConfig.downloadLabel}",
                    description = if (alreadyDownloaded) {
                        "Already in the list."
                    } else {
                        "${FluidSynthConfig.downloadSizeLabel} General MIDI SoundFont."
                    },
                    iconRes = R.drawable.ic_file_download,
                    showChevron = false,
                    enabled = !alreadyDownloaded,
                    onClick = { callbacks.onDownloadRequested() }
                )
            )
            add(
                SettingsRowItem.Navigation(
                    id = "soundfont_clear",
                    title = "Clear all SoundFonts",
                    description = "Empties the list and deletes the downloaded copy. Your own files stay put.",
                    iconRes = R.drawable.ic_delete,
                    showChevron = false,
                    onClick = { callbacks.onClearRequested() }
                )
            )
        }
    }
}
