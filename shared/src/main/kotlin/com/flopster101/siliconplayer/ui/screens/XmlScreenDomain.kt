package com.flopster101.siliconplayer.ui.screens

import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.FilePreviewKind
import com.flopster101.siliconplayer.FormatLabel
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.canonicalDecoderNameForAlias
import com.flopster101.siliconplayer.decodePercentEncodedForDisplay
import com.flopster101.siliconplayer.detectFilePreviewKind
import com.flopster101.siliconplayer.extensionCandidatesForName
import com.flopster101.siliconplayer.fileMatchesSupportedExtensions
import com.flopster101.siliconplayer.formatByteCount
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.platform.ArtworkCacheSupport
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import java.io.File
import java.net.URLConnection
import java.util.Locale

internal data class BrowserInfoEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long?
)

internal data class BrowserInfoField(
    val label: String,
    val value: String
)

internal fun buildBrowserInfoFields(
    entries: List<BrowserInfoEntry>,
    path: String,
    storageOrHostLabel: String,
    storageOrHost: String
): List<BrowserInfoField> {
    if (entries.isEmpty()) return emptyList()
    val single = entries.size == 1
    val fields = mutableListOf<BrowserInfoField>()
    val displayPath = decodePercentEncodedForDisplay(path) ?: path
    fields += BrowserInfoField("Path", displayPath)
    if (single) {
        fields += BrowserInfoField(
            "Filename",
            decodePercentEncodedForDisplay(entries.first().name) ?: entries.first().name
        )
    }
    fields += BrowserInfoField(
        if (single) "Size" else "Total size",
        describeSize(entries)
    )
    fields += BrowserInfoField(
        storageOrHostLabel,
        decodePercentEncodedForDisplay(storageOrHost) ?: storageOrHost
    )
    fields += BrowserInfoField(
        if (single) "Extension" else "Extensions",
        describeExtensions(entries)
    )
    fields += BrowserInfoField(
        "Compatible cores",
        describePlayableCores(entries)
    )
    return fields
}

private fun describeSize(entries: List<BrowserInfoEntry>): String {
    val singleEntry = entries.singleOrNull()
    if (singleEntry != null) {
        return if (singleEntry.isDirectory) {
            "Folder"
        } else {
            singleEntry.sizeBytes?.takeIf { it >= 0L }?.let(::formatByteCount) ?: "Unknown"
        }
    }
    val fileEntries = entries.filterNot { it.isDirectory }
    if (fileEntries.isEmpty()) return "Folders only"
    val knownSizes = fileEntries.mapNotNull { entry ->
        entry.sizeBytes?.takeIf { it >= 0L }
    }
    val unknownCount = fileEntries.size - knownSizes.size
    val knownTotal = knownSizes.sum()
    if (knownSizes.isEmpty()) return "Unknown"
    if (unknownCount <= 0) return formatByteCount(knownTotal)
    return "${formatByteCount(knownTotal)} + $unknownCount unknown"
}

private fun describeExtensions(entries: List<BrowserInfoEntry>): String {
    val singleEntry = entries.singleOrNull()
    if (singleEntry != null) {
        return extensionLabelForEntry(singleEntry)
    }
    val extensionCounts = entries
        .groupingBy(::extensionLabelForEntry)
        .eachCount()
        .toList()
        .sortedWith(
            compareBy<Pair<String, Int>> { if (it.first == "Folder") 0 else 1 }
                .thenBy { it.first.lowercase(Locale.ROOT) }
        )
    return extensionCounts.joinToString(", ") { (extension, count) ->
        "$extension ($count)"
    }
}

private fun extensionLabelForEntry(entry: BrowserInfoEntry): String {
    if (entry.isDirectory) return "Folder"
    val primary = inferredPrimaryExtensionForName(entry.name) ?: return "Unknown"
    return primary.uppercase(Locale.ROOT)
}

private fun describePlayableCores(entries: List<BrowserInfoEntry>): String {
    val candidateExtensions = entries
        .asSequence()
        .filterNot { it.isDirectory }
        .flatMap { entry -> extensionCandidatesForName(entry.name).asSequence() }
        .mapNotNull(::normalizeExtensionToken)
        .toSet()
    if (candidateExtensions.isEmpty()) return "None"

    val matchingCores = NativeBridge.getRegisteredDecoderNames()
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() && NativeBridge.isDecoderEnabled(it) }
        .mapNotNull { decoderName ->
            val enabledExtensions = NativeBridge.getDecoderEnabledExtensions(decoderName)
                .asSequence()
                .mapNotNull(::normalizeExtensionToken)
                .toSet()
            val supportedExtensions = if (enabledExtensions.isNotEmpty()) {
                enabledExtensions
            } else {
                NativeBridge.getDecoderSupportedExtensions(decoderName)
                    .asSequence()
                    .mapNotNull(::normalizeExtensionToken)
                    .toSet()
            }
            if (supportedExtensions.intersect(candidateExtensions).isEmpty()) return@mapNotNull null
            DecoderMatch(
                label = canonicalDecoderNameForAlias(decoderName) ?: decoderName,
                priority = NativeBridge.getDecoderPriority(decoderName)
            )
        }
        .sortedWith(compareBy<DecoderMatch> { it.priority }.thenBy { it.label.lowercase(Locale.ROOT) })
        .map { it.label }
        .distinct()
        .toList()

    if (matchingCores.isEmpty()) return "None"
    return matchingCores.joinToString(", ")
}

private data class DecoderMatch(
    val label: String,
    val priority: Int
)

private fun normalizeExtensionToken(raw: String?): String? {
    val normalized = raw
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.removePrefix("*.")
        ?.removePrefix(".")
        ?.takeUnless { it.isNullOrBlank() }
        ?: return null
    return normalized
}


internal fun matchesBrowserSearchQuery(
    candidate: String,
    query: String
): Boolean {
    if (query.isBlank()) return true
    return candidate.contains(query, ignoreCase = true)
}

internal fun browserArchiveCapabilityForName(name: String): BrowserArchiveCapability {
    val extension = inferredPrimaryExtensionForName(name)
        ?.lowercase(Locale.ROOT)
        ?: return BrowserArchiveCapability.None
    return when {
        extension in BROWSABLE_ARCHIVE_EXTENSIONS -> BrowserArchiveCapability.Browsable
        extension in KNOWN_ARCHIVE_EXTENSIONS -> BrowserArchiveCapability.KnownUnsupported
        else -> BrowserArchiveCapability.None
    }
}

internal fun isBrowsableArchiveName(name: String): Boolean {
    return browserArchiveCapabilityForName(name) == BrowserArchiveCapability.Browsable
}

internal fun shouldShowRemoteBrowserEntry(
    name: String,
    isDirectory: Boolean,
    supportedExtensions: Set<String>,
    showUnsupportedFiles: Boolean = false,
    showPreviewFiles: Boolean = true,
    showHiddenFilesAndFolders: Boolean = false,
    isHiddenHint: Boolean = false
): Boolean {
    val isHiddenName = name.startsWith(".")
    if (!showHiddenFilesAndFolders && (isHiddenHint || isHiddenName)) return false
    if (isDirectory) return true
    if (browserArchiveCapabilityForName(name) != BrowserArchiveCapability.None) return true
    if (showPreviewFiles && browserPreviewKindForName(name) != null) return true
    return showUnsupportedFiles || fileMatchesSupportedExtensions(File(name), supportedExtensions)
}

internal fun browserRemoteEntryVisualKind(
    name: String,
    isDirectory: Boolean,
    supportedExtensions: Set<String>,
    decoderExtensionArtworkHints: Map<String, DecoderArtworkHint> = emptyMap()
): BrowserRemoteEntryVisualKind {
    if (isDirectory) return BrowserRemoteEntryVisualKind.Directory
    if (browserArchiveCapabilityForName(name) != BrowserArchiveCapability.None) {
        return BrowserRemoteEntryVisualKind.ArchiveFile
    }
    val decoderArtworkHint = resolveDecoderArtworkHintForFileName(name, decoderExtensionArtworkHints)
    if (decoderArtworkHint == DecoderArtworkHint.TrackedFile) {
        return BrowserRemoteEntryVisualKind.TrackedFile
    }
    if (decoderArtworkHint == DecoderArtworkHint.GameFile) {
        return BrowserRemoteEntryVisualKind.GameFile
    }
    when (browserPreviewKindForName(name)) {
        FilePreviewKind.Text -> return BrowserRemoteEntryVisualKind.TextFile
        FilePreviewKind.Image -> return BrowserRemoteEntryVisualKind.ImageFile
        null -> Unit
    }
    val extension = inferredPrimaryExtensionForName(name)?.lowercase(Locale.ROOT)
    return if (extension != null && isBrowserVideoExtension(extension)) {
        BrowserRemoteEntryVisualKind.VideoFile
    } else if (fileMatchesSupportedExtensions(File(name), supportedExtensions)) {
        BrowserRemoteEntryVisualKind.AudioFile
    } else {
        BrowserRemoteEntryVisualKind.UnsupportedFile
    }
}

internal fun browserPreviewKindForName(name: String): FilePreviewKind? {
    return detectFilePreviewKind(name)
}

internal fun isBrowserVideoExtension(extension: String): Boolean =
    extension in BROWSER_VIDEO_EXTENSIONS ||
        runCatching { URLConnection.guessContentTypeFromName("file.$extension") }
            .getOrNull()?.startsWith("video/", ignoreCase = true) == true

private val BROWSER_VIDEO_EXTENSIONS = setOf(
    "3g2", "3gp", "asf", "avi", "divx", "f4v", "flv", "m2ts", "m2v", "m4v",
    "mkv", "mov", "mp4", "mpeg", "mpg", "mts", "ogm", "ogv", "rm", "rmvb",
    "ts", "vob", "webm", "wmv"
)

private val BROWSABLE_ARCHIVE_EXTENSIONS = setOf("zip")

private val KNOWN_ARCHIVE_EXTENSIONS = setOf(
    "zip", "7z", "rar", "tar", "gz", "bz2", "xz", "lz", "lzma", "zst", "lha", "lzh"
)


internal fun inferBrowserFormatLabel(name: String): String {
    val ext = inferredPrimaryExtensionForName(name)
    return ext?.uppercase(Locale.ROOT) ?: "Unknown"
}

internal fun readRemoteTextPreviewContent(
    file: File,
    maxBytes: Int = 512 * 1024
): String? {
    if (!file.exists() || !file.isFile) return null
    return runCatching {
        val bytes = file.inputStream().use { input ->
            val buffer = ByteArray(maxBytes + 1)
            var totalRead = 0
            while (totalRead < buffer.size) {
                val read = input.read(buffer, totalRead, buffer.size - totalRead)
                if (read <= 0) break
                totalRead += read
            }
            buffer.copyOf(totalRead)
        }
        val wasTruncated = bytes.size > maxBytes
        val previewBytes = if (wasTruncated) bytes.copyOf(maxBytes) else bytes
        val text = previewBytes.toString(Charsets.UTF_8)
        if (wasTruncated) {
            "$text\n\n[Preview truncated at ${maxBytes / 1024} KB]"
        } else {
            text
        }
    }.getOrNull()
}


internal fun buildFolderSummary(folder: File): String {
    val children = folder.listFiles().orEmpty()
    val folderCount = children.count { it.isDirectory }
    val fileCount = children.count { it.isFile }

    val parts = mutableListOf<String>()
    if (folderCount > 0) {
        parts += pluralize(folderCount, "folder")
    }
    // Only show file count if there are files OR if there are no folders
    if (fileCount > 0 || folderCount == 0) {
        parts += pluralize(fileCount, "file")
    }
    return parts.joinToString(" • ")
}

private fun pluralize(count: Int, singular: String): String {
    val word = if (count == 1) singular else "${singular}s"
    return "$count $word"
}


internal fun readTextPreviewContent(
    file: File,
    maxBytes: Int = 512 * 1024
): String? {
    if (!file.exists() || !file.isFile) return null
    return runCatching {
        val bytes = file.inputStream().use { input ->
            val buffer = ByteArray(maxBytes + 1)
            var totalRead = 0
            while (totalRead < buffer.size) {
                val read = input.read(buffer, totalRead, buffer.size - totalRead)
                if (read <= 0) break
                totalRead += read
            }
            buffer.copyOf(totalRead)
        }
        val wasTruncated = bytes.size > maxBytes
        val previewBytes = if (wasTruncated) bytes.copyOf(maxBytes) else bytes
        val text = previewBytes.toString(Charsets.UTF_8)
        if (wasTruncated) {
            "$text\n\n[Preview truncated at ${maxBytes / 1024} KB]"
        } else {
            text
        }
    }.getOrNull()
}


internal enum class ArtistContentMode(val label: String) {
    Albums("Albums"),
    Tracks("Tracks")
}


internal val PLAYLIST_COVER_TINT_PALETTE: List<Long?> = listOf(
    null,
    0xFFE53935L,
    0xFFF4511EL,
    0xFFFB8C00L,
    0xFFFFB300L,
    0xFF7CB342L,
    0xFF43A047L,
    0xFF00897BL,
    0xFF00ACC1L,
    0xFF1E88E5L,
    0xFF5E35B1L,
    0xFF8E24AAL,
    0xFFD81B60L,
    0xFF546E7AL
)


internal suspend fun resolvePlaylistCoverArtworks(
    artworkCache: ArtworkCacheSupport,
    entries: List<PlaylistTrackEntry>,
    maxCount: Int = 4,
    preferLarge: Boolean = false
): List<android.graphics.Bitmap> {
    val results = mutableListOf<android.graphics.Bitmap>()
    val seenArtworkKeys = mutableSetOf<String>()

    var checkedCount = 0
    for (entry in entries) {
        if (entry.source.isBlank()) continue
        checkedCount++
        if (checkedCount > 40 && results.size < 4) {
            break
        }
        val cacheKey = entry.artworkThumbnailCacheKey?.takeIf { it.isNotBlank() }
            ?: artworkCache.peekGeneratedKey(entry.source)
        val effectiveKey = cacheKey ?: run {
            if (results.size < maxCount) {
                artworkCache.ensureArtworkCached(entry.source, preferLarge)
            } else null
        } ?: continue

        if (!seenArtworkKeys.add(effectiveKey)) continue

        val file = artworkCache.cacheFile(effectiveKey, preferLarge)
            ?: if (preferLarge) {
                artworkCache.ensureArtworkCached(entry.source, true)
                artworkCache.cacheFile(effectiveKey, preferLarge = true)
            } else null

        if (file != null && file.exists() && file.isFile && file.length() > 0L) {
            val bitmap = artworkCache.loadImageFile(file)
            if (bitmap != null) {
                results.add(bitmap)
                if (results.size >= maxCount) {
                    break
                }
            }
        }
    }
    return results
}


internal data class TrackTechnicalInfo(
    val lines: List<String>
)

internal fun buildTrackTechnicalInfo(
    formatLabel: FormatLabel?,
    extensionLabel: String,
    bitrateOrSize: String?,
    sampleRateHz: Int,
    channelCount: Int,
    bitDepthLabel: String,
    decoderName: String?,
    hasTrack: Boolean
): TrackTechnicalInfo {
    if (!hasTrack) {
        return TrackTechnicalInfo(lines = emptyList())
    }

    val bitrateLabel = bitrateOrSize?.ifBlank { "--" } ?: "--"
    val sampleRateLabel = if (sampleRateHz > 0) {
        formatSampleRateForDetails(sampleRateHz)
    } else {
        "-- kHz"
    }
    val showBitDepth = decoderName.equals(DecoderNames.FFMPEG, ignoreCase = true)
    val depthDisplay = bitDepthLabel.trim().takeIf { it.isNotBlank() && it != "-bit" } ?: "Unknown"
    val channelsAndDepth = when {
        channelCount > 0 && showBitDepth -> "${channelCount} ch / $depthDisplay"
        channelCount > 0 -> "${channelCount} ch"
        showBitDepth -> depthDisplay
        else -> "-- ch"
    }

    val specsList = listOf(
        bitrateLabel,
        sampleRateLabel,
        channelsAndDepth
    )

    val names = listOfNotNull(
        formatLabel?.full?.takeIf { it.isNotBlank() },
        formatLabel?.short?.takeIf { it.isNotBlank() },
        extensionLabel.takeIf { it.isNotBlank() }
    ).distinct()
    val specs = specsList.joinToString(" • ")

    return TrackTechnicalInfo(
        lines = names.ifEmpty { listOf("") }.map { name ->
            if (name.isBlank()) specs else "$name • $specs"
        }
    )
}

internal fun formatSampleRateForDetails(rateHz: Int): String {
    if (rateHz <= 0) return "Unknown"
    return if (rateHz % 1000 == 0) {
        "${rateHz / 1000} kHz"
    } else {
        String.format(java.util.Locale.US, "%.1f kHz", rateHz / 1000.0)
    }
}

internal fun formatFileSize(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB")
    var size = bytes.toDouble().coerceAtLeast(0.0)
    var unitIndex = 0

    while (size >= 1024.0 && unitIndex < units.lastIndex) {
        size /= 1024.0
        unitIndex++
    }

    return if (unitIndex == 0) {
        String.format(java.util.Locale.US, "%.0f %s", size, units[unitIndex])
    } else {
        String.format(java.util.Locale.US, "%.1f %s", size, units[unitIndex])
    }
}


internal enum class BrowserRemoteEntryVisualKind {
    Directory,
    ArchiveFile,
    TrackedFile,
    GameFile,
    TextFile,
    ImageFile,
    AudioFile,
    VideoFile,
    UnsupportedFile
}

internal enum class BrowserArchiveCapability {
    None,
    Browsable,
    KnownUnsupported
}

internal fun formatPlaylistInfoDuration(seconds: Double): String {
    val totalSeconds = seconds.toInt().coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, secs)
    }
}

internal fun formatBitrate(bitrateInBitsPerSecond: Long, isVBR: Boolean): String {
    val kbps = bitrateInBitsPerSecond / 1000.0
    val prefix = if (isVBR) "~" else ""
    return when {
        kbps >= 1000 -> String.format(Locale.US, "%s%.1f Mbps", prefix, kbps / 1000.0)
        else -> String.format(Locale.US, "%s%.0f kbps", prefix, kbps)
    }
}
