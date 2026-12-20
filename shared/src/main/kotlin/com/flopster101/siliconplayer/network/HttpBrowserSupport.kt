package com.flopster101.siliconplayer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale
import org.json.JSONObject
import com.flopster101.siliconplayer.SiliconCoreBridge
import kotlin.coroutines.coroutineContext

internal data class HttpBrowserEntry(
    val name: String,
    val sourceId: String,
    val requestUrl: String,
    val isDirectory: Boolean
)

internal data class HttpDirectoryListingResult(
    val resolvedDirectorySpec: HttpSourceSpec,
    val entries: List<HttpBrowserEntry>
)

internal enum class HttpAuthenticationFailureReason {
    AuthenticationRequired,
    AccessDenied,
    Unknown
}

internal suspend fun listHttpDirectoryEntries(
    spec: HttpSourceSpec,
    onProgress: (suspend (loadedCount: Int, partialEntries: List<HttpBrowserEntry>) -> Unit)? = null
): Result<HttpDirectoryListingResult> = withContext(Dispatchers.IO) {
    runCatching {
        val listing = openHttpDirectoryListingConnection(NetworkCredentialStore.applyTo(spec))
        val resolvedDirectorySpec = listing.resolvedSpec.copy(
            path = normalizeHttpDirectoryPath(listing.resolvedSpec.path)
        )
        try {
            listing.connection.useConnection { connection ->
                val entriesByKey = LinkedHashMap<String, HttpBrowserEntry>()
                connection.inputStream.bufferedReader().use { reader ->
                    readHttpDirectoryListingIncremental(
                        reader = reader,
                        baseRequestSpec = resolvedDirectorySpec,
                        entriesByKey = entriesByKey,
                        onProgress = onProgress
                    )
                }
                val entries = entriesByKey.values
                    .sortedWith(
                        compareBy<HttpBrowserEntry> { !it.isDirectory }
                            .thenBy { it.name.lowercase(Locale.ROOT) }
                    )
                HttpDirectoryListingResult(
                    resolvedDirectorySpec = resolvedDirectorySpec,
                    entries = entries
                )
            }
        } finally {
            listing.cancellation?.dispose()
        }
    }
}

internal fun resolveHttpAuthenticationFailureReason(
    throwable: Throwable?
): HttpAuthenticationFailureReason? {
    val auth = throwable as? HttpAuthenticationException ?: return null
    return when (auth.statusCode) {
        401 -> HttpAuthenticationFailureReason.AuthenticationRequired
        403 -> HttpAuthenticationFailureReason.AccessDenied
        else -> HttpAuthenticationFailureReason.Unknown
    }
}

internal fun httpAuthenticationFailureMessage(reason: HttpAuthenticationFailureReason): String {
    return when (reason) {
        HttpAuthenticationFailureReason.AuthenticationRequired ->
            "This HTTP source requires valid username/password credentials."
        HttpAuthenticationFailureReason.AccessDenied ->
            "Access denied by server (HTTP 403). Check credentials and permissions."
        HttpAuthenticationFailureReason.Unknown ->
            "Authentication failed for this HTTP source."
    }
}

private data class HttpDirectoryConnection(
    val resolvedSpec: HttpSourceSpec,
    val connection: NativeHttpConnection,
    val cancellation: kotlinx.coroutines.DisposableHandle?
)

private class HttpAuthenticationException(
    val statusCode: Int,
    statusMessage: String?
) : IllegalStateException(
    if (statusMessage.isNullOrBlank()) {
        "HTTP $statusCode"
    } else {
        "HTTP $statusCode: $statusMessage"
    }
)

private suspend fun openHttpDirectoryListingConnection(initialSpec: HttpSourceSpec): HttpDirectoryConnection {
    val connection = NativeHttpConnection(buildHttpRequestUri(initialSpec)).apply {
        setRequestProperty("User-Agent", "SiliconPlayer/1.0 (Android)")
        setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        setRequestProperty("Connection", "close")
        useStoredCredentials = true
        httpBasicAuthorizationHeader(initialSpec.username, initialSpec.password)?.let {
            setRequestProperty("Authorization", it)
        }
    }
    val cancellation = connection.cancelOnCancellation()
    try {
        val status = connection.responseCode
        if (status == 401 || status == 403) {
            throw HttpAuthenticationException(status, connection.responseMessage)
        }
        if (status !in 200..299) throw IllegalStateException("HTTP $status: ${connection.responseMessage}")
        val resolved = resolveHttpListingRedirect(initialSpec, connection.finalUrl)?.first
            ?: throw IllegalStateException("Invalid directory URL")
        return HttpDirectoryConnection(NetworkCredentialStore.applyTo(resolved), connection, cancellation)
    } catch (error: Throwable) {
        connection.disconnect()
        cancellation?.dispose()
        throw error
    }
}

private suspend fun readHttpDirectoryListingIncremental(
    reader: java.io.Reader,
    baseRequestSpec: HttpSourceSpec,
    entriesByKey: LinkedHashMap<String, HttpBrowserEntry>,
    onProgress: (suspend (loadedCount: Int, partialEntries: List<HttpBrowserEntry>) -> Unit)?
) {
    val chunkBuffer = CharArray(4096)
    val rollingBuffer = StringBuilder()
    var lastEmittedCount = 0
    var lastEmitNs = System.nanoTime()
    while (true) {
        coroutineContext.ensureActive()
        val readCount = reader.read(chunkBuffer)
        if (readCount <= 0) break
        rollingBuffer.append(chunkBuffer, 0, readCount)
        val completeAnchorEndIndex = findLastCompleteAnchorEndIndex(rollingBuffer)
        if (completeAnchorEndIndex > 0) {
            val completeChunk = rollingBuffer.substring(0, completeAnchorEndIndex)
            parseHttpDirectoryListingEntries(completeChunk, baseRequestSpec).forEach { entry ->
                entriesByKey[entry.sourceId] = entry
            }
            rollingBuffer.delete(0, completeAnchorEndIndex)
            if (onProgress != null) {
                val nowNs = System.nanoTime()
                val newCount = entriesByKey.size
                val shouldEmit = newCount > lastEmittedCount && (
                    (newCount - lastEmittedCount) >= 8 ||
                        nowNs - lastEmitNs >= 150_000_000L
                    )
                if (shouldEmit) {
                    emitHttpDirectoryListingProgress(entriesByKey, onProgress)
                    lastEmittedCount = newCount
                    lastEmitNs = nowNs
                }
            }
        }
    }
    if (rollingBuffer.isNotEmpty()) {
        parseHttpDirectoryListingEntries(rollingBuffer.toString(), baseRequestSpec).forEach { entry ->
            entriesByKey[entry.sourceId] = entry
        }
    }
    if (onProgress != null && entriesByKey.isNotEmpty()) {
        emitHttpDirectoryListingProgress(entriesByKey, onProgress)
    }
}

private suspend fun emitHttpDirectoryListingProgress(
    entriesByKey: LinkedHashMap<String, HttpBrowserEntry>,
    onProgress: suspend (loadedCount: Int, partialEntries: List<HttpBrowserEntry>) -> Unit
) {
    val snapshot = entriesByKey.values
        .sortedWith(
            compareBy<HttpBrowserEntry> { !it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    withContext(Dispatchers.Main.immediate) {
        onProgress(snapshot.size, snapshot)
    }
}

private fun findLastCompleteAnchorEndIndex(buffer: StringBuilder): Int {
    val raw = SiliconCoreBridge.httpBrowserCall(
        "lastCompleteAnchorEnd",
        JSONObject().put("html", buffer.toString()).toString()
    )
    return raw.trim().toIntOrNull() ?: -1
}

private inline fun <T> NativeHttpConnection.useConnection(block: (NativeHttpConnection) -> T): T {
    return try {
        block(this)
    } finally {
        disconnect()
    }
}
