package com.flopster101.siliconplayer

import org.json.JSONObject

internal object ProgressiveCachePolicy {
    private fun call(op: String, args: JSONObject): String {
        val raw = SiliconCoreBridge.cachePolicyCall(op, args.toString())
        return raw.trim()
    }

    private fun parseAny(raw: String): Any? {
        if (raw.isEmpty() || raw == "null") return null
        val wrapper = org.json.JSONArray("[$raw]")
        if (wrapper.isNull(0)) return null
        return wrapper.get(0)
    }

    fun metaContents(sizeBytes: Long, chunkSizeBytes: Int): String =
        (parseAny(call("metaContents", JSONObject().put("sizeBytes", sizeBytes).put("chunkSizeBytes", chunkSizeBytes))) as? String).orEmpty()

    fun metaMatches(existing: String?, sizeBytes: Long, chunkSizeBytes: Int): Boolean {
        val args = JSONObject()
            .put("sizeBytes", sizeBytes)
            .put("chunkSizeBytes", chunkSizeBytes)
            .put("existing", existing ?: JSONObject.NULL)
        return parseAny(call("metaMatches", args)) as? Boolean ?: false
    }

    fun chunkCount(sizeBytes: Long, chunkSizeBytes: Int): Int =
        (parseAny(call("chunkCount", JSONObject().put("sizeBytes", sizeBytes).put("chunkSizeBytes", chunkSizeBytes))) as? Number)?.toInt() ?: 0

    fun chunkSize(chunkIndex: Int, sizeBytes: Long, chunkSizeBytes: Int): Int =
        (parseAny(call("chunkSize", JSONObject().put("chunkIndex", chunkIndex).put("sizeBytes", sizeBytes).put("chunkSizeBytes", chunkSizeBytes))) as? Number)?.toInt() ?: 0

    fun chunkEndOffset(chunkIndex: Int, sizeBytes: Long, chunkSizeBytes: Int): Long =
        (parseAny(call("chunkEndOffset", JSONObject().put("chunkIndex", chunkIndex).put("sizeBytes", sizeBytes).put("chunkSizeBytes", chunkSizeBytes))) as? Number)?.toLong() ?: 0L

    fun cachedPrefixBytes(states: ByteArray, sizeBytes: Long, chunkSizeBytes: Int): Long {
        val args = JSONObject()
            .put("states", String(states, Charsets.ISO_8859_1))
            .put("sizeBytes", sizeBytes)
            .put("chunkSizeBytes", chunkSizeBytes)
        return (parseAny(call("cachedPrefixBytes", args)) as? Number)?.toLong() ?: 0L
    }

    fun prefetchTargetBytes(maxBytesToPrefetch: Long?, sizeBytes: Long): Long {
        val args = JSONObject()
            .put("maxBytesToPrefetch", maxBytesToPrefetch ?: JSONObject.NULL)
            .put("sizeBytes", sizeBytes)
        return (parseAny(call("prefetchTargetBytes", args)) as? Number)?.toLong() ?: 0L
    }

    fun hasRemainingPrefetchWork(
        states: ByteArray,
        sizeBytes: Long,
        chunkSizeBytes: Int,
        maxBytesToPrefetch: Long?
    ): Boolean {
        val args = JSONObject()
            .put("states", String(states, Charsets.ISO_8859_1))
            .put("sizeBytes", sizeBytes)
            .put("chunkSizeBytes", chunkSizeBytes)
            .put("maxBytesToPrefetch", maxBytesToPrefetch ?: JSONObject.NULL)
        return parseAny(call("hasRemainingPrefetchWork", args)) as? Boolean ?: false
    }

    fun restoreChunkStates(
        persisted: ByteArray,
        dataFileLength: Long,
        sizeBytes: Long,
        chunkSizeBytes: Int
    ): ByteArray {
        val args = JSONObject()
            .put("persisted", String(persisted, Charsets.ISO_8859_1))
            .put("dataFileLength", dataFileLength)
            .put("sizeBytes", sizeBytes)
            .put("chunkSizeBytes", chunkSizeBytes)
        val text = parseAny(call("restoreChunkStates", args)) as? String ?: ""
        return text.toByteArray(Charsets.ISO_8859_1)
    }

    fun staleCachedChunks(
        states: ByteArray,
        dataFileLength: Long,
        sizeBytes: Long,
        chunkSizeBytes: Int
    ): List<Int> {
        val args = JSONObject()
            .put("states", String(states, Charsets.ISO_8859_1))
            .put("dataFileLength", dataFileLength)
            .put("sizeBytes", sizeBytes)
            .put("chunkSizeBytes", chunkSizeBytes)
        val raw = call("staleCachedChunks", args)
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).map { array.getInt(it) }
        }.getOrElse { emptyList() }
    }

    fun rateLimitDelayMs(
        bytesFetched: Long,
        startedAtMs: Long,
        nowMs: Long,
        rateLimitBytesPerSecond: Long?
    ): Long {
        val args = JSONObject()
            .put("bytesFetched", bytesFetched)
            .put("startedAtMs", startedAtMs)
            .put("nowMs", nowMs)
            .put("rateLimitBytesPerSecond", rateLimitBytesPerSecond ?: JSONObject.NULL)
        return (parseAny(call("rateLimitDelayMs", args)) as? Number)?.toLong() ?: 0L
    }
}
