package com.flopster101.siliconplayer.data

import java.io.File
import java.net.URI
import java.util.Locale
import org.json.JSONObject
import com.flopster101.siliconplayer.SiliconCoreBridge
import com.flopster101.siliconplayer.optNullableString
import com.flopster101.siliconplayer.normalizeSourceIdentity
import com.flopster101.siliconplayer.remoteFilenameHintForUrl
import kotlin.math.max
import com.flopster101.siliconplayer.sanitizeRemoteLeafName

internal const val ARCHIVE_SOURCE_SCHEME = "archive"
internal const val ARCHIVE_DIRECTORY_SCHEME = "archive-dir"
internal const val ARCHIVE_CACHE_MAX_MOUNTS_DEFAULT = 24
internal const val ARCHIVE_CACHE_MAX_BYTES_DEFAULT = 2L * 1024L * 1024L * 1024L // 2 GB
internal const val ARCHIVE_CACHE_MAX_AGE_DAYS_DEFAULT = 14

internal data class ArchiveSourceRef(
    val archivePath: String,
    val entryPath: String
)

internal fun isSupportedArchive(file: File): Boolean {
    return file.isFile && SiliconCoreBridge.archiveIsSupported(file.absolutePath)
}

internal fun parseArchiveLogicalPath(path: String?): Pair<String, String?>? {
    val raw = SiliconCoreBridge.archiveParseLogicalPath(path)
    if (raw.isBlank() || raw == "null") return null
    return runCatching {
        val json = JSONObject(raw)
        val archivePath = json.optString("archivePath", "")
        val directoryPath = json.optNullableString("directoryPath")
        if (archivePath.isBlank()) {
            null
        } else {
            archivePath to directoryPath
        }
    }.getOrNull()
}

internal fun isArchiveLogicalFolderPath(path: String?): Boolean {
    return parseArchiveLogicalPath(path) != null
}

internal fun parseArchiveSourceId(sourceId: String?): ArchiveSourceRef? {
    val raw = SiliconCoreBridge.archiveParseSourceId(sourceId)
    if (raw.isBlank() || raw == "null") return null
    return runCatching {
        val json = JSONObject(raw)
        ArchiveSourceRef(
            archivePath = json.optString("archivePath", ""),
            entryPath = json.optString("entryPath", "")
        ).takeIf { it.archivePath.isNotBlank() && it.entryPath.isNotBlank() }
    }.getOrNull()
}

internal fun buildArchiveSourceId(
    archivePath: String,
    entryRelativePath: String
): String = SiliconCoreBridge.archiveBuildSourceId(archivePath, entryRelativePath)

internal fun buildArchiveDirectoryPath(
    archivePath: String,
    inArchiveDirectoryPath: String? = null
): String = SiliconCoreBridge.archiveBuildDirectoryPath(archivePath, inArchiveDirectoryPath)

internal const val ARCHIVE_MOUNT_ROOT_DIR = "archive_mounts"
private const val ARCHIVE_READY_MARKER = ".ready"
private const val MAX_ARCHIVE_ENTRIES = 20_000

internal data class ResolvedArchiveDirectory(
    val archivePath: String,
    val parentPath: String,
    val mountDirectory: File,
    val targetDirectory: File
)

internal fun archiveMountRoot(cacheDir: File): File = File(cacheDir, ARCHIVE_MOUNT_ROOT_DIR)

internal fun touchArchiveMountMarker(marker: File) {
    val now = System.currentTimeMillis()
    marker.setLastModified(now)
    marker.parentFile?.setLastModified(now)
}

internal fun sha1Hex(value: String): String = SiliconCoreBridge.archiveSha1Hex(value)

internal fun findExistingCachedFileForSource(cacheRoot: File, url: String): File? {
    if (!cacheRoot.exists()) return null
    val prefix = "${sha1Hex(url)}_"
    return cacheRoot.listFiles().orEmpty()
        .firstOrNull { it.isFile && it.name.startsWith(prefix) && !it.name.endsWith(".part") && it.length() > 0L }
}

internal fun remoteCacheFileForSource(cacheRoot: File, url: String): File {
    if (!cacheRoot.exists()) {
        cacheRoot.mkdirs()
    }
    val safeLeaf = remoteFilenameHintForUrl(url)
        ?: sanitizeRemoteLeafName(runCatching { URI(url).host }.getOrNull())
        ?: "remote"
    return File(cacheRoot, "${sha1Hex(url)}_$safeLeaf")
}

internal fun ensureArchiveMounted(cacheDir: File, archiveFile: File): File {
    require(isSupportedArchive(archiveFile)) { "Unsupported archive: ${archiveFile.absolutePath}" }
    val mounted = SiliconCoreBridge.archiveEnsureMounted(cacheDir.absolutePath, archiveFile.absolutePath)
        ?: error("Failed to mount archive: ${archiveFile.absolutePath}")
    return File(mounted)
}

internal fun resolveArchiveContainerParentLocation(archiveLocation: String): String? {
    val trimmed = archiveLocation.trim()
    if (trimmed.isBlank()) return null
    com.flopster101.siliconplayer.parseSmbSourceSpecFromInput(trimmed)?.let { smbSpec ->
        if (smbSpec.share.isBlank()) return null
        val normalizedPath = com.flopster101.siliconplayer.normalizeSmbPathForShare(smbSpec.path).orEmpty()
        val parentPath = normalizedPath
            .substringBeforeLast('/', missingDelimiterValue = "")
            .trim()
            .ifBlank { null }
        return com.flopster101.siliconplayer.buildSmbRequestUri(smbSpec.copy(path = parentPath))
    }
    com.flopster101.siliconplayer.parseHttpSourceSpecFromInput(trimmed)?.let { httpSpec ->
        val normalizedPath = com.flopster101.siliconplayer.normalizeHttpPath(httpSpec.path)
        val parentPath = normalizedPath
            .trimEnd('/')
            .substringBeforeLast('/', missingDelimiterValue = "")
            .trim()
            .ifBlank { null }
        return com.flopster101.siliconplayer.buildHttpRequestUri(httpSpec.copy(path = parentPath ?: "/"))
    }
    return File(trimmed).parentFile?.absolutePath
}

internal fun resolveArchiveFileForLocation(cacheDir: File, archiveLocation: String): File? {
    val trimmed = archiveLocation.trim()
    if (trimmed.isBlank()) return null
    val normalized = normalizeSourceIdentity(trimmed) ?: trimmed
    val normalizedUri = runCatching { java.net.URI(normalized) }.getOrNull()
    val scheme = normalizedUri?.scheme?.lowercase(Locale.ROOT)
    if (scheme == "http" || scheme == "https" || scheme == "smb") {
        val cacheRoot = File(cacheDir, com.flopster101.siliconplayer.REMOTE_SOURCE_CACHE_DIR)
        return findExistingCachedFileForSource(cacheRoot, normalized)
    }
    val path = if (scheme == "file") {
        normalizedUri?.path?.trim()
    } else {
        normalized
    }
    val candidate = path?.takeIf { it.isNotBlank() }?.let(::File) ?: return null
    return candidate.takeIf { it.exists() && it.isFile }
}

internal fun resolveArchiveLocationToFile(
    cacheDir: File,
    archiveLocation: String
): File? {
    return resolveArchiveFileForLocation(cacheDir, archiveLocation)
}

internal fun resolveArchiveLogicalDirectory(
    cacheDir: File,
    logicalPath: String?
): ResolvedArchiveDirectory? {
    val parsed = parseArchiveLogicalPath(logicalPath) ?: return null
    val archiveLocation = parsed.first
    val archiveFile = resolveArchiveFileForLocation(cacheDir, archiveLocation) ?: return null
    if (!isSupportedArchive(archiveFile) || !archiveFile.exists()) return null
    val mountDir = ensureArchiveMounted(cacheDir, archiveFile)
    val targetDirectory = parsed.second?.let { entryPath ->
        File(mountDir, entryPath)
    } ?: mountDir

    val mountCanonicalPrefix = mountDir.canonicalPath + File.separator
    val targetCanonical = targetDirectory.canonicalPath
    if (targetCanonical != mountDir.canonicalPath &&
        !targetCanonical.startsWith(mountCanonicalPrefix)
    ) {
        return null
    }
    if (!targetDirectory.exists() || !targetDirectory.isDirectory) return null

    return ResolvedArchiveDirectory(
        archivePath = archiveLocation,
        parentPath = resolveArchiveContainerParentLocation(archiveLocation)
            ?: archiveFile.parentFile?.absolutePath
            ?: return null,
        mountDirectory = mountDir,
        targetDirectory = targetDirectory
    )
}

internal fun readZipEntrySizesForDirectory(
    cacheDir: File,
    archivePath: String,
    relativeDirectory: String
): Map<String, Long> {
    val archiveFile = resolveArchiveLocationToFile(cacheDir, archivePath) ?: return emptyMap()
    return runCatching {
        val json = JSONObject(SiliconCoreBridge.archiveReadEntrySizes(archiveFile.absolutePath, relativeDirectory))
        val sizes = LinkedHashMap<String, Long>()
        json.keys().forEach { key -> sizes[key] = json.optLong(key, 0L) }
        sizes
    }.getOrElse { emptyMap() }
}

internal data class ArchiveMountCacheEntry(
    val directory: File,
    val readyMarker: File,
    val sizeBytes: Long,
    val lastAccessTimeMs: Long
)

internal data class ArchiveMountCachePruneResult(
    val deletedMounts: Int,
    val freedBytes: Long
)

internal data class ArchiveMountCacheClearResult(
    val deletedMounts: Int,
    val freedBytes: Long
)

internal fun clearArchiveMountCache(cacheDir: File): ArchiveMountCacheClearResult {
    val json = runCatching {
        JSONObject(SiliconCoreBridge.archiveClearMountCache(cacheDir.absolutePath))
    }.getOrNull() ?: return ArchiveMountCacheClearResult(deletedMounts = 0, freedBytes = 0L)
    return ArchiveMountCacheClearResult(
        deletedMounts = json.optInt("deletedMounts", 0),
        freedBytes = json.optLong("freedBytes", 0L)
    )
}

internal fun enforceArchiveMountCacheLimits(
    cacheDir: File,
    maxMounts: Int,
    maxBytes: Long,
    maxAgeDays: Int
): ArchiveMountCachePruneResult {
    val json = runCatching {
        JSONObject(
            SiliconCoreBridge.archiveEnforceMountCacheLimits(
                cacheDir = cacheDir.absolutePath,
                maxMounts = maxMounts,
                maxBytes = maxBytes,
                maxAgeDays = maxAgeDays
            )
        )
    }.getOrNull() ?: return ArchiveMountCachePruneResult(deletedMounts = 0, freedBytes = 0L)
    return ArchiveMountCachePruneResult(
        deletedMounts = json.optInt("deletedMounts", 0),
        freedBytes = json.optLong("freedBytes", 0L)
    )
}
