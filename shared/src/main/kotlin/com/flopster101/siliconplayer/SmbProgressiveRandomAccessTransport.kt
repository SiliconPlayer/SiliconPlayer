package com.flopster101.siliconplayer

import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

internal class RustSmbException(val kind: String, message: String) : IOException(message)

internal fun rustSmbCall(op: String, spec: SmbSourceSpec): Any {
    val response = JSONObject(SiliconCoreBridge.smbCall(op, smbSpecToJson(NetworkCredentialStore.applyTo(spec))))
    if (response.has("error")) {
        throw RustSmbException(response.optString("kind"), response.getString("error"))
    }
    return response.get("value")
}

internal class SmbProgressiveRandomAccessTransport(
    spec: SmbSourceSpec,
    remotePath: String
) : java.io.Closeable {
    private val opened = rustSmbCall("open", spec.copy(path = remotePath)) as JSONObject
    private val handle = opened.getLong("handle")
    private val cancelled = AtomicBoolean(false)
    val sizeBytes: Long = opened.getLong("size")

    fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int {
        require(offset >= 0L)
        require(bufferOffset in 0..buffer.size)
        val count = length.coerceIn(0, buffer.size - bufferOffset)
        if (count == 0) return 0
        if (cancelled.get()) throw IOException("SMB AVIO transport cancelled")
        val read = SiliconCoreBridge.smbRead(handle, offset, buffer, bufferOffset, count)
        if (read < 0) throw IOException("SMB read failed")
        return read
    }

    fun cancel() {
        if (cancelled.compareAndSet(false, true)) SiliconCoreBridge.smbClose(handle)
    }

    override fun close() = cancel()
}

internal fun SmbProgressiveRandomAccessTransport.inputStream(): java.io.InputStream = object : java.io.InputStream() {
    private var offset = 0L

    override fun read(): Int {
        val byte = ByteArray(1)
        return if (read(byte, 0, 1) == -1) -1 else byte[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, bufferOffset: Int, length: Int): Int {
        if (length == 0) return 0
        val count = readAt(offset, buffer, bufferOffset, length)
        if (count == 0) return -1
        offset += count
        return count
    }

    override fun close() = this@inputStream.close()
}
