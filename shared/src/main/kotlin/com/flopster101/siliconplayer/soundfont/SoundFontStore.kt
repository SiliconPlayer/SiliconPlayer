package com.flopster101.siliconplayer.soundfont

import com.flopster101.siliconplayer.CorePreferenceKeys
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.FluidSynthOptionKeys
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.platform.AppPreferences
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal data class SoundFontEntry(
    val file: String,
    val name: String,
    val gainPercent: Int = FluidSynthConfig.defaultGainPercent,
    val enabled: Boolean = true
) {
    val label: String
        get() = name.takeIf { it.isNotBlank() }
            ?: File(file).name.substringBeforeLast('.').ifBlank { File(file).name }

    val formatLabel: String
        get() = when (File(file).extension.lowercase(Locale.US)) {
            "sf3" -> "SF3"
            else -> "SF2"
        }
}

/**
 * Ordered SoundFont library. The list order is the playback priority: the core
 * loads the first enabled entry that opens. Entries point at the file where the
 * user keeps it, so a SoundFont on an SD card stays there.
 */
internal object SoundFontStore {
    const val PREF_KEY = CorePreferenceKeys.FLUIDSYNTH_SOUNDFONTS

    // Only downloaded SoundFonts land in app storage; picked ones stay in place.
    fun downloadDirectory(appFilesDir: File): File =
        File(appFilesDir, FluidSynthConfig.soundFontDirectoryName).apply { mkdirs() }

    fun load(prefs: AppPreferences): List<SoundFontEntry> {
        val raw = prefs.getString(PREF_KEY, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val file = item.optString("file").takeIf { it.isNotBlank() } ?: continue
                    add(
                        SoundFontEntry(
                            file = file,
                            name = item.optString("name"),
                            gainPercent = item.optInt("gain", FluidSynthConfig.defaultGainPercent)
                                .coerceIn(FluidSynthConfig.gainPercentRange.first,
                                          FluidSynthConfig.gainPercentRange.last),
                            enabled = item.optBoolean("enabled", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(prefs: AppPreferences, entries: List<SoundFontEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("file", entry.file)
                    .put("name", entry.name)
                    .put("gain", entry.gainPercent)
                    .put("enabled", entry.enabled)
            )
        }
        prefs.edit().putString(PREF_KEY, array.toString()).apply()
    }

    // Enabled entries in priority order, as the core expects them.
    fun activePaths(prefs: AppPreferences): List<String> =
        load(prefs).filter { it.enabled && File(it.file).isFile }.map { it.file }

    // Newline-joined so the core can try them in order.
    fun activePathsValue(prefs: AppPreferences): String = activePaths(prefs).joinToString("\n")

    fun hasActiveSoundFont(prefs: AppPreferences): Boolean = activePaths(prefs).isNotEmpty()

    // The startup path goes through CorePreferenceApplier; this covers edits
    // made while the app is running.
    fun pushToCore(prefs: AppPreferences) {
        runCatching {
            NativeBridge.setCoreOption(
                DecoderNames.FLUID_SYNTH,
                FluidSynthOptionKeys.SOUNDFONTS,
                activePathsValue(prefs)
            )
        }
    }

    fun add(prefs: AppPreferences, path: String): List<SoundFontEntry> {
        val entries = load(prefs).toMutableList()
        val existing = entries.indexOfFirst { it.file == path }
        if (existing >= 0) {
            entries[existing] = entries[existing].copy(enabled = true)
        } else {
            val file = File(path)
            val embedded = readSoundFontDetails(file)?.embeddedName.orEmpty()
            entries.add(
                SoundFontEntry(
                    file = path,
                    name = embedded.ifBlank { file.name.substringBeforeLast('.').ifBlank { file.name } }
                )
            )
        }
        save(prefs, entries)
        return entries
    }

    /**
     * Empties the list. Only the copies this app downloaded are deleted; a
     * SoundFont the user picked stays where they keep it.
     */
    fun clear(prefs: AppPreferences, downloadDirectory: File): List<SoundFontEntry> {
        downloadDirectory.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
        save(prefs, emptyList())
        return emptyList()
    }

    fun remove(prefs: AppPreferences, file: String): List<SoundFontEntry> {
        val entries = load(prefs).filterNot { it.file == file }
        save(prefs, entries)
        return entries
    }

    fun update(
        prefs: AppPreferences,
        file: String,
        transform: (SoundFontEntry) -> SoundFontEntry
    ): List<SoundFontEntry> {
        val entries = load(prefs).map { if (it.file == file) transform(it) else it }
        save(prefs, entries)
        return entries
    }

    fun moveToFront(prefs: AppPreferences, file: String): List<SoundFontEntry> {
        val entries = load(prefs)
        val target = entries.firstOrNull { it.file == file } ?: return entries
        val reordered = listOf(target) + entries.filterNot { it.file == file }
        save(prefs, reordered)
        return reordered
    }

    fun move(prefs: AppPreferences, from: Int, to: Int): List<SoundFontEntry> {
        val entries = load(prefs).toMutableList()
        if (from !in entries.indices || to !in entries.indices || from == to) return entries
        entries.add(to, entries.removeAt(from))
        save(prefs, entries)
        return entries
    }
}

/** Preset count, size and title, read straight from the RIFF chunk list. */
internal data class SoundFontDetails(
    val presetCount: Int,
    val sizeBytes: Long,
    val embeddedName: String = ""
) {
    val sizeLabel: String
        get() = when {
            sizeBytes >= 1024L * 1024L ->
                String.format(Locale.US, "%.2f MB", sizeBytes / (1024.0 * 1024.0))
            sizeBytes >= 1024L -> String.format(Locale.US, "%d KB", sizeBytes / 1024L)
            else -> "$sizeBytes B"
        }
}

internal fun readSoundFontDetails(file: File): SoundFontDetails? {
    if (!file.isFile) return null
    val size = file.length()
    val summary = runCatching { readSoundFontSummary(file) }.getOrNull()
    return SoundFontDetails(
        presetCount = summary?.presetCount ?: 0,
        sizeBytes = size,
        embeddedName = summary?.embeddedName.orEmpty()
    )
}

private class SoundFontSummary(val presetCount: Int, val embeddedName: String)

private fun readSoundFontSummary(file: File): SoundFontSummary {
    RandomAccessFile(file, "r").use { raf ->
        val header = ByteArray(12)
        if (raf.read(header) != header.size) return SoundFontSummary(0, "")
        if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF") return SoundFontSummary(0, "")
        if (String(header, 8, 4, Charsets.US_ASCII) != "sfbk") return SoundFontSummary(0, "")
        var position = 12L
        var presets = 0
        var name = ""
        val chunkHeader = ByteArray(8)
        val total = raf.length()
        while (position + 8 <= total) {
            raf.seek(position)
            if (raf.read(chunkHeader) != chunkHeader.size) break
            val size = readLe32(chunkHeader, 4)
            if (size < 0) break
            val body = position + 8
            if (String(chunkHeader, 0, 4, Charsets.US_ASCII) == "LIST") {
                val listType = ByteArray(4)
                if (raf.read(listType) != listType.size) break
                when (String(listType, 0, 4, Charsets.US_ASCII)) {
                    "pdta" -> presets = readPresetCount(raf, body + 4, body + size)
                    "INFO" -> name = readInfoName(raf, body + 4, body + size)
                }
            }
            position = body + size + (size and 1)
        }
        return SoundFontSummary(presets, name)
    }
}

// The `INAM` chunk holds the SoundFont's own title, which is a better label
// than whatever the file happens to be called.
private fun readInfoName(raf: RandomAccessFile, start: Long, end: Long): String {
    var position = start
    val chunkHeader = ByteArray(8)
    while (position + 8 <= end) {
        raf.seek(position)
        if (raf.read(chunkHeader) != chunkHeader.size) return ""
        val size = readLe32(chunkHeader, 4)
        if (size <= 0) return ""
        if (String(chunkHeader, 0, 4, Charsets.US_ASCII) == "INAM") {
            val bytes = ByteArray(size.coerceAtMost(512))
            if (raf.read(bytes) != bytes.size) return ""
            return String(bytes, Charsets.ISO_8859_1)
                .trim { it <= ' ' || it == '\u0000' }
        }
        position += 8 + size + (size and 1)
    }
    return ""
}

private fun readPresetCount(raf: RandomAccessFile, start: Long, end: Long): Int {
    var position = start
    val chunkHeader = ByteArray(8)
    while (position + 8 <= end) {
        raf.seek(position)
        if (raf.read(chunkHeader) != chunkHeader.size) return 0
        val size = readLe32(chunkHeader, 4)
        if (size < 0) return 0
        if (String(chunkHeader, 0, 4, Charsets.US_ASCII) == "phdr") {
            // 38-byte records; the last one is the terminal "EOI" record.
            return (size / 38 - 1).coerceAtLeast(0)
        }
        position += 8 + size + (size and 1)
    }
    return 0
}

private fun readLe32(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 3].toInt() and 0xFF) shl 24)
