package com.flopster101.siliconplayer
import com.flopster101.siliconplayer.data.findExistingCachedFileForSource
import com.flopster101.siliconplayer.data.remoteCacheFileForSource
import com.flopster101.siliconplayer.data.sha1Hex

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream

// Same cap as an archive entry, so one bad URL cannot fill storage.
private const val MAX_REMOTE_SOURCE_BYTES = 256_000_000L

internal suspend fun downloadRemoteUrlToCache(
    context: Context,
    url: String,
    requestUrl: String,
    onStatus: suspend (RemoteLoadUiState) -> Unit
): RemoteDownloadResult = withContext(Dispatchers.IO) {
    val resolvedRequestSpec = resolveCredentialedHttpSpec(
        input = url,
        credentialHint = requestUrl
    ) ?: resolveCredentialedHttpSpec(
        input = requestUrl,
        credentialHint = requestUrl
    )
    val effectiveRequestUrl = resolvedRequestSpec
        ?.let(::buildHttpRequestUri)
        ?.let(::stripUrlFragment)
        ?: requestUrl
    val cacheRoot = File(context.cacheDir, REMOTE_SOURCE_CACHE_DIR)
    var target = remoteCacheFileForSource(cacheRoot, url)
    var cancellationHandle: kotlinx.coroutines.DisposableHandle? = null

    suspend fun emitStatus(state: RemoteLoadUiState) {
        withContext(Dispatchers.Main.immediate) {
            onStatus(state)
        }
    }

    findExistingCachedFileForSource(cacheRoot, url)?.let { existing ->
        existing.setLastModified(System.currentTimeMillis())
        rememberSourceForCachedFile(cacheRoot, existing.name, url)
        SpLog.d("UrlSource", "Using existing cached file: ${existing.absolutePath} (${existing.length()} bytes)")
        return@withContext RemoteDownloadResult(file = existing)
    }

    var temp = File(target.absolutePath + ".part")
    SpLog.d("UrlSource",
        "Downloading URL to cache: source=${sanitizeHttpUrlForLog(url)} request=${sanitizeHttpUrlForLog(effectiveRequestUrl)}"
    )
    emitStatus(
        RemoteLoadUiState(
            sourceId = url,
            phase = RemoteLoadPhase.Connecting,
            indeterminate = true
        )
    )

    suspend fun openConnection(): Pair<NativeHttpConnection?, String?> {
        val connection = NativeHttpConnection(effectiveRequestUrl).apply {
            useStoredCredentials = true
            setRequestProperty("User-Agent", "SiliconPlayer/1.0 (Android)")
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Connection", "close")
            setRequestProperty("Icy-MetaData", "1")
        }
        cancellationHandle = connection.cancelOnCancellation()
        return try {
            val status = connection.responseCode
            if (status in 200..299) Pair(connection, null)
            else {
                connection.disconnect()
                Pair(null, "HTTP $status")
            }
        } catch (error: Throwable) {
            connection.disconnect()
            throw error
        }
    }

    var connection: NativeHttpConnection? = null
    return@withContext try {
        val (openedConnection, openError) = openConnection()
        connection = openedConnection
        if (connection == null) {
            SpLog.e("UrlSource",
                "HTTP open failed for URL: source=${sanitizeHttpUrlForLog(url)} request=${sanitizeHttpUrlForLog(effectiveRequestUrl)}"
            )
            RemoteDownloadResult(
                file = null,
                errorMessage = openError ?: "Connection failed"
            )
        } else {
            val contentDispositionName = filenameFromContentDisposition(
                connection.getHeaderField("Content-Disposition")
            )
            if (!contentDispositionName.isNullOrBlank()) {
                val resolvedTarget = File(cacheRoot, "${sha1Hex(url)}_$contentDispositionName")
                if (resolvedTarget.absolutePath != target.absolutePath) {
                    target = resolvedTarget
                    temp = File(target.absolutePath + ".part")
                    findExistingCachedFileForSource(cacheRoot, url)?.let { existing ->
                        existing.setLastModified(System.currentTimeMillis())
                        rememberSourceForCachedFile(cacheRoot, existing.name, url)
                        SpLog.d("UrlSource",
                            "Using existing cached file after Content-Disposition resolution: ${existing.absolutePath} (${existing.length()} bytes)"
                        )
                        return@withContext RemoteDownloadResult(file = existing)
                    }
                }
            }
            val expectedBytes = connection.contentLengthLong
            var totalBytes = 0L
            var latestBytesPerSecond: Long? = null
            val startedAtMs = System.currentTimeMillis()
            var lastSpeedSampleBytes = 0L
            var lastSpeedSampleMs = startedAtMs
            var lastUiUpdateMs = 0L
            suspend fun publishDownloadStatus(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && now - lastUiUpdateMs < 120L) return
                lastUiUpdateMs = now
                val hasKnownTotal = expectedBytes > 0L
                val percentValue = if (hasKnownTotal) {
                    ((totalBytes * 100L) / expectedBytes).toInt().coerceIn(0, 100)
                } else {
                    null
                }
                emitStatus(
                    RemoteLoadUiState(
                        sourceId = url,
                        phase = RemoteLoadPhase.Downloading,
                        downloadedBytes = totalBytes,
                        totalBytes = expectedBytes.takeIf { it > 0L },
                        bytesPerSecond = latestBytesPerSecond,
                        percent = percentValue,
                        indeterminate = !hasKnownTotal
                    )
                )
            }

            publishDownloadStatus(force = true)
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        totalBytes += read
                        if (totalBytes > MAX_REMOTE_SOURCE_BYTES) {
                            error("Download exceeded ${MAX_REMOTE_SOURCE_BYTES / 1_000_000} MB limit")
                        }
                        val now = System.currentTimeMillis()
                        val deltaMs = now - lastSpeedSampleMs
                        if (deltaMs >= 350L) {
                            val deltaBytes = totalBytes - lastSpeedSampleBytes
                            latestBytesPerSecond = ((deltaBytes * 1000L) / deltaMs).coerceAtLeast(0L)
                            lastSpeedSampleBytes = totalBytes
                            lastSpeedSampleMs = now
                        }
                        publishDownloadStatus()
                    }
                    output.flush()
                }
            }
            publishDownloadStatus(force = true)
            SpLog.d("UrlSource",
                "Download complete bytes=$totalBytes expected=$expectedBytes temp=${temp.absolutePath}"
            )
            if (totalBytes <= 0L) {
                return@withContext RemoteDownloadResult(
                    file = null,
                    errorMessage = "Downloaded 0 bytes"
                )
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            rememberSourceForCachedFile(cacheRoot, target.name, url)
            SpLog.d("UrlSource", "Cached file ready: ${target.absolutePath} (${target.length()} bytes)")
            val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(1L)
            val avgSpeed = (totalBytes * 1000L) / elapsedMs
            emitStatus(
                RemoteLoadUiState(
                    sourceId = url,
                    phase = RemoteLoadPhase.Downloading,
                    downloadedBytes = totalBytes,
                    totalBytes = expectedBytes.takeIf { it > 0L },
                    bytesPerSecond = latestBytesPerSecond ?: avgSpeed,
                    percent = if (expectedBytes > 0L) 100 else null,
                    indeterminate = expectedBytes <= 0L
                )
            )
            RemoteDownloadResult(file = target)
        }
    } catch (_: CancellationException) {
        SpLog.d("UrlSource", "Download cancelled for URL: ${sanitizeHttpUrlForLog(url)}")
        RemoteDownloadResult(file = null, errorMessage = "Cancelled", cancelled = true)
    } catch (t: Throwable) {
        SpLog.e("UrlSource",
            "Download failed for URL: ${sanitizeHttpUrlForLog(url)} (${t::class.java.simpleName}: ${t.message})"
        )
        RemoteDownloadResult(
            file = null,
            errorMessage = "${t::class.java.simpleName}: ${t.message ?: "unknown error"}"
        )
    } finally {
        cancellationHandle?.dispose()
        connection?.disconnect()
        if (temp.exists() && (target.length() <= 0L)) {
            temp.delete()
        }
    }
}
