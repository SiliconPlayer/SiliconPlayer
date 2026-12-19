package com.flopster101.siliconplayer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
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
    }
}

internal fun resolveHttpAuthenticationFailureReason(
    throwable: Throwable?
): HttpAuthenticationFailureReason? {
    val auth = throwable as? HttpAuthenticationException ?: return null
    return when (auth.statusCode) {
        HttpURLConnection.HTTP_UNAUTHORIZED -> HttpAuthenticationFailureReason.AuthenticationRequired
        HttpURLConnection.HTTP_FORBIDDEN -> HttpAuthenticationFailureReason.AccessDenied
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
    val connection: HttpURLConnection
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

private fun openHttpDirectoryListingConnection(
    initialSpec: HttpSourceSpec,
    maxRedirects: Int = 6
): HttpDirectoryConnection {
    var currentSpec = initialSpec
    repeat(maxRedirects + 1) {
        val requestUrl = buildHttpRequestUri(currentSpec)
        val connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            requestMethod = "GET"
            setRequestProperty("User-Agent", "SiliconPlayer/1.0 (Android)")
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            setRequestProperty("Connection", "close")
            httpBasicAuthorizationHeader(
                username = currentSpec.username,
                password = currentSpec.password
            )?.let { header ->
                setRequestProperty("Authorization", header)
            }
        }
        val responseCode = connection.responseCode
        if (responseCode in 300..399) {
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location.isNullOrBlank()) {
                throw IllegalStateException("Redirect missing Location header (HTTP $responseCode)")
            }
            val resolved = resolveHttpListingRedirect(currentSpec, location)
                ?: throw IllegalStateException("Invalid redirect URL: $location")
            currentSpec = resolved.first
            return@repeat
        }
        if (
            responseCode == HttpURLConnection.HTTP_UNAUTHORIZED ||
            responseCode == HttpURLConnection.HTTP_FORBIDDEN
        ) {
            connection.disconnect()
            throw HttpAuthenticationException(responseCode, connection.responseMessage)
        }
        if (responseCode !in 200..299) {
            connection.disconnect()
            throw IllegalStateException(
                if (connection.responseMessage.isNullOrBlank()) {
                    "HTTP $responseCode"
                } else {
                    "HTTP $responseCode: ${connection.responseMessage}"
                }
            )
        }
        return HttpDirectoryConnection(
            resolvedSpec = currentSpec,
            connection = connection
        )
    }
    throw IllegalStateException("Too many redirects")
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

private inline fun <T> HttpURLConnection.useConnection(block: (HttpURLConnection) -> T): T {
    return try {
        block(this)
    } finally {
        disconnect()
    }
}
