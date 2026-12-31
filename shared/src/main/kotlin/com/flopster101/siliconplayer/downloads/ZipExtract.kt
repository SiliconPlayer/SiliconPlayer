package com.flopster101.siliconplayer.downloads

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Extracts [zipFile] into [targetDir]. GitHub archive zips wrap everything in a
 * single top-level folder, so [stripTopLevel] drops that segment.
 */
suspend fun extractZipTo(
    zipFile: File,
    targetDir: File,
    stripTopLevel: Boolean = true,
    maxUncompressedBytes: Long = Long.MAX_VALUE,
    maxEntries: Int = Int.MAX_VALUE
) = withContext(Dispatchers.IO) {
    ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zip ->
        var totalBytes = 0L
        var entryCount = 0
        var entry = zip.nextEntry
        while (entry != null) {
            coroutineContext.ensureActive()
            check(entryCount++ < maxEntries) { "ZIP has too many entries" }
            val name = if (stripTopLevel) entry.name.substringAfter('/', "") else entry.name
            if (name.isEmpty()) {
                check(maxUncompressedBytes == Long.MAX_VALUE || entry.isDirectory) { "Invalid ZIP entry" }
                zip.closeEntry()
                entry = zip.nextEntry
                continue
            }
            val target = File(targetDir, name)
            // Zip entry names are attacker-controlled in a downloaded archive.
            if (!target.canonicalPath.startsWith(targetDir.canonicalPath + File.separator)) {
                check(maxUncompressedBytes == Long.MAX_VALUE) { "Invalid ZIP entry path" }
                zip.closeEntry()
                entry = zip.nextEntry
                continue
            }
            if (entry.isDirectory) {
                target.mkdirs()
            } else {
                target.parentFile?.mkdirs()
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = zip.read(buffer)
                        if (read < 0) break
                        check(read <= maxUncompressedBytes - totalBytes) { "Extracted ZIP exceeds the size limit" }
                        totalBytes += read
                        output.write(buffer, 0, read)
                    }
                }
            }
            zip.closeEntry()
            entry = zip.nextEntry
        }
    }
}
