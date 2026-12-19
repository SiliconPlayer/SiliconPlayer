package com.flopster101.siliconplayer

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.min

internal const val NEXT_TRACK_WARM_PREFETCH_START_DELAY_MS = 12_000L
internal const val NEXT_TRACK_WARM_PREFETCH_MAX_BYTES = 12L * 1024L * 1024L
internal const val NEXT_TRACK_WARM_PREFETCH_RATE_LIMIT_BYTES_PER_SECOND = 256L * 1024L

private fun resolvedCredentialedSmbSpecForWarmPrefetch(
    sourceId: String,
    credentialHintRequestUrl: String?
): SmbSourceSpec? {
    return resolveCredentialedSmbSpec(
        input = sourceId,
        credentialHint = credentialHintRequestUrl
    )
}

internal suspend fun warmProgressiveSmbSourcePrefix(
    context: Context,
    sourceId: String,
    credentialHintRequestUrl: String?,
    maxBytesToPrefetch: Long? = NEXT_TRACK_WARM_PREFETCH_MAX_BYTES,
    rateLimitBytesPerSecond: Long? = NEXT_TRACK_WARM_PREFETCH_RATE_LIMIT_BYTES_PER_SECOND
): Boolean = withContext(Dispatchers.IO) {
    val spec = resolvedCredentialedSmbSpecForWarmPrefetch(
        sourceId = sourceId,
        credentialHintRequestUrl = credentialHintRequestUrl
    ) ?: return@withContext false
    val remotePath = spec.path?.trim().orEmpty()
    if (spec.share.isBlank() || remotePath.isBlank()) {
        return@withContext false
    }

    val normalizedMaxBytes = maxBytesToPrefetch?.coerceAtLeast(0L)
    val normalizedRateLimit = rateLimitBytesPerSecond?.coerceAtLeast(1L)
    SiliconCoreBridge.smbConfigure(context.applicationContext.cacheDir.absolutePath, context.applicationContext.filesDir.absolutePath)
    var handle = -1L
    return@withContext try {
        handle = SiliconCoreBridge.smbCachedOpen(
            buildSmbRequestUri(spec),
            normalizedMaxBytes ?: -1L,
            normalizedRateLimit ?: -1L,
            false
        )
        check(handle > 0L)
        val size = SiliconCoreBridge.smbCachedSize(handle)
        check(size >= 0L)
        val targetBytes = normalizedMaxBytes?.let { min(it, size) } ?: size
        while (true) {
            currentCoroutineContext().ensureActive()
            val prefix = SiliconCoreBridge.smbCachedPrefix(handle)
            if (prefix < 0L) return@withContext false
            if (prefix >= targetBytes) break
            delay(250L)
        }
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        false
    } finally {
        if (handle > 0L) SiliconCoreBridge.smbCachedClose(handle)
    }
}
