package com.flopster101.siliconplayer.soundfont

import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.downloads.DownloadProgress
import com.flopster101.siliconplayer.downloads.downloadFileTo
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where the built-in download lands, so the page can tell if it is already here. */
internal fun soundFontDownloadTarget(directory: File): File =
    File(directory, FluidSynthConfig.downloadFileName)

/**
 * One download at a time, shared by the SoundFont page and the missing-SoundFont
 * prompt so both land the file in the same place and report progress the same way.
 */
internal class SoundFontDownloadState(
    private val scope: CoroutineScope,
    private val directory: File
) {
    @Volatile var progress: DownloadProgress? = null
        private set
    @Volatile var running: Boolean = false
        private set

    private var job: Job? = null

    fun start(onResult: (Result<File>) -> Unit) {
        if (running) return
        running = true
        progress = null
        job = scope.launch {
            val target = soundFontDownloadTarget(directory)
            val result = downloadFileTo(FluidSynthConfig.downloadUrl, target) { update ->
                progress = update
            }
            job = null
            running = false
            progress = null
            onResult(result)
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        running = false
        progress = null
    }
}
