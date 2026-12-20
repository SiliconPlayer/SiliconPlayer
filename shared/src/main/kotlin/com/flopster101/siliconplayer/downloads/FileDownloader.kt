package com.flopster101.siliconplayer.downloads

import com.flopster101.siliconplayer.NativeHttpConnection

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class DownloadProgress(val downloadedBytes: Long, val totalBytes: Long?) {
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0 }?.let { (downloadedBytes.toFloat() / it).coerceIn(0f, 1f) }
}

/**
 * Single-file HTTP fetch to [destFile] with progress and cooperative
 * cancellation. The file is written to a temporary sibling and moved into
 * place, so a cancelled or failed download never leaves a truncated target.
 */
suspend fun downloadFileTo(
    url: String,
    destFile: File,
    onProgress: (DownloadProgress) -> Unit = {}
): Result<File> = withContext(Dispatchers.IO) {
    var connection: NativeHttpConnection? = null
    var cancellation: kotlinx.coroutines.DisposableHandle? = null
    val tempFile = File(destFile.parentFile, "${destFile.name}.part")
    try {
        destFile.parentFile?.mkdirs()
        if (tempFile.exists()) tempFile.delete()

        connection = NativeHttpConnection(url).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "SiliconPlayer")
        }
        cancellation = connection.cancelOnCancellation()
        connection.connect()
        if (connection.responseCode !in 200..299) {
            return@withContext Result.failure(RuntimeException("HTTP ${connection.responseCode}"))
        }
        val total = connection.contentLengthLong.takeIf { it > 0 }
        var downloaded = 0L
        connection.inputStream.use { input ->
            BufferedInputStream(input).use { buffered ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = buffered.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(DownloadProgress(downloaded, total))
                    }
                }
            }
        }
        connection.disconnect()
        connection = null

        if (destFile.exists()) destFile.delete()
        if (!tempFile.renameTo(destFile)) {
            tempFile.copyTo(destFile, overwrite = true)
            tempFile.delete()
        }
        Result.success(destFile)
    } catch (error: Throwable) {
        runCatching { connection?.disconnect() }
        runCatching { tempFile.delete() }
        Result.failure(error)
    } finally {
        cancellation?.dispose()
        connection?.disconnect()
    }
}
