package com.flopster101.siliconplayer

internal object SmbAvioBridge {
    fun openHandle(requestUri: String): Long {
        val spec = resolveCredentialedSmbSpec(requestUri)
            ?: throw IllegalArgumentException("Invalid SMB AVIO request URI")
        return SiliconCoreBridge.smbCachedOpen(buildSmbRequestUri(spec), -1L, -1L, true)
            .also { check(it > 0L) { "Failed to open SMB AVIO handle" } }
    }

    fun readHandle(handleId: Long, offset: Long, buffer: ByteArray, length: Int): Int =
        SiliconCoreBridge.smbCachedRead(handleId, offset, buffer, length.coerceIn(0, buffer.size))

    fun getHandleSize(handleId: Long): Long = SiliconCoreBridge.smbCachedSize(handleId)

    fun closeHandle(handleId: Long) = SiliconCoreBridge.smbCachedClose(handleId)

    fun cancelAllHandles() = SiliconCoreBridge.smbCachedCancelAll()
}
