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
    stripTopLevel: Boolean = true
) = withContext(Dispatchers.IO) {
    ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            coroutineContext.ensureActive()
            val name = if (stripTopLevel) entry.name.substringAfter('/', "") else entry.name
            if (name.isEmpty()) {
                zip.closeEntry()
                entry = zip.nextEntry
                continue
            }
            val target = File(targetDir, name)
            // Zip entry names are attacker-controlled in a downloaded archive.
            if (!target.canonicalPath.startsWith(targetDir.canonicalPath + File.separator)) {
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
                        output.write(buffer, 0, read)
                    }
                }
            }
            zip.closeEntry()
            entry = zip.nextEntry
        }
    }
}
