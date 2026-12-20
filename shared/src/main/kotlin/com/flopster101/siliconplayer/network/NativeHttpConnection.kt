package com.flopster101.siliconplayer

import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import org.json.JSONObject

internal class NativeHttpConnection(private val url: String) : AutoCloseable {
    var connectTimeout = 15_000
    var readTimeout = 30_000
    var instanceFollowRedirects = true
    var requestMethod = "GET"
    var useStoredCredentials = false

    private val lock = Any()
    private val headers = JSONObject()
    private var handle = 0L
    private var closed = false
    private var metadata: JSONObject? = null

    fun setRequestProperty(name: String, value: String) {
        headers.put(name, value)
    }

    private fun start(): Long = synchronized(lock) {
        if (closed) throw IOException("HTTP connection closed")
        if (handle == 0L) {
            val request = JSONObject()
                .put("url", url)
                .put("method", requestMethod)
                .put("headers", headers)
                .put("connectTimeout", connectTimeout)
                .put("readTimeout", readTimeout)
                .put("followRedirects", instanceFollowRedirects)
                .put("credentials", if (useStoredCredentials) NetworkCredentialStore.transportCredentials() else JSONObject.NULL)
            handle = SiliconCoreBridge.httpStart(request.toString())
        }
        handle
    }

    private fun response(): JSONObject {
        metadata?.let { return it }
        return try {
            JSONObject(SiliconCoreBridge.httpResponse(start())).also { metadata = it }
        } catch (error: Throwable) {
            disconnect()
            throw error
        }
    }

    fun connect() { response() }

    val responseCode: Int get() = response().getInt("status")
    val responseMessage: String get() = response().optString("reason")
    val finalUrl: String get() = response().getString("finalUrl")
    val contentLengthLong: Long get() = getHeaderFieldLong("Content-Length", -1)
    val contentType: String? get() = getHeaderField("Content-Type")
    val lastModified: Long get() = getHeaderField("Last-Modified")?.let { date ->
        runCatching { SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).parse(date)?.time }.getOrNull()
    } ?: 0L

    fun getHeaderField(name: String): String? =
        response().getJSONObject("headers").optString(name.lowercase(Locale.ROOT)).takeIf { it.isNotEmpty() }

    fun getHeaderFieldLong(name: String, fallback: Long): Long =
        getHeaderField(name)?.toLongOrNull() ?: fallback

    val inputStream: InputStream get() {
        response()
        val id = start()
        return object : InputStream() {
            override fun read(): Int {
                val byte = ByteArray(1)
                return if (read(byte, 0, 1) == -1) -1 else byte[0].toInt() and 0xff
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                SiliconCoreBridge.httpRead(id, buffer, offset, length)

            override fun close() = disconnect()
        }
    }

    fun disconnect() {
        val id = synchronized(lock) {
            closed = true
            handle.also { handle = 0L }
        }
        if (id != 0L) SiliconCoreBridge.httpClose(id)
    }

    @OptIn(InternalCoroutinesApi::class)
    suspend fun cancelOnCancellation() = currentCoroutineContext()[Job]?.invokeOnCompletion(
        onCancelling = true,
        invokeImmediately = true
    ) { cause ->
        if (cause != null) disconnect()
    }

    override fun close() = disconnect()
}
