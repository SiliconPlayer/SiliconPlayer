package com.flopster101.siliconplayer.platform

import com.flopster101.siliconplayer.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object DefaultTrackProbeSupport : TrackProbeSupport {
    override suspend fun probeFile(path: String, subtuneIndex: Int): ProbedTrackTags? =
        withContext(Dispatchers.IO) {
            runCatching { NativeBridge.probeMetadata(path, subtuneIndex) }.getOrNull()?.let {
                ProbedTrackTags(it.title, it.artist, it.album, it.durationSeconds)
            }
        }
}
