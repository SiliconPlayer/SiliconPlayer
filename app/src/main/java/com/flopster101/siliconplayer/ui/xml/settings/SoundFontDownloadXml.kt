package com.flopster101.siliconplayer.ui.xml.settings

import android.content.Context
import android.os.SystemClock
import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.downloads.downloadFileTo
import com.flopster101.siliconplayer.downloads.formatByteSize
import com.flopster101.siliconplayer.soundfont.soundFontDownloadTarget
import com.flopster101.siliconplayer.ui.xml.dialogs.FloatingDownloadProgressHandle
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingDownloadProgressDialog
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SoundFontDownloadXmlController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var job: Job? = null
    private var handle: FloatingDownloadProgressHandle? = null

    val isRunning: Boolean get() = job?.isActive == true

    fun start(onResult: (Result<File>) -> Unit) {
        if (isRunning) return
        val appContext = context.applicationContext
        val target = soundFontDownloadTarget(
            File(appContext.filesDir, FluidSynthConfig.soundFontDirectoryName)
        )
        handle = showFloatingDownloadProgressDialog(context, FluidSynthConfig.downloadLabel) { cancel() }
        var lastUpdateMs = 0L
        val started = scope.launch {
            val thisJob = currentCoroutineContext()[Job]
            val result = downloadFileTo(FluidSynthConfig.downloadUrl, target) { progress ->
                val now = SystemClock.uptimeMillis()
                if (now - lastUpdateMs >= 100L) {
                    lastUpdateMs = now
                    scope.launch(Dispatchers.Main.immediate) {
                        if (job === thisJob) {
                            handle?.update(progress.downloadedBytes, progress.totalBytes, null, ::formatByteSize)
                        }
                    }
                }
            }
            withContext(Dispatchers.Main.immediate) {
                if (job !== thisJob) return@withContext
                job = null
                handle?.dialog?.dismiss()
                handle = null
                if (result.exceptionOrNull() is CancellationException) return@withContext
                onResult(result)
            }
        }
        job = started
        started.invokeOnCompletion {
            if (job === started) {
                job = null
                scope.launch(Dispatchers.Main.immediate) {
                    if (job == null) {
                        handle?.dialog?.dismiss()
                        handle = null
                    }
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        handle?.dialog?.dismiss()
        handle = null
    }

    fun dismiss() = cancel()
}
