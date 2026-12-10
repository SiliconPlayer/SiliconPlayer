package com.flopster101.siliconplayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.flopster101.siliconplayer.platform.LocalAppFilesDir
import com.flopster101.siliconplayer.platform.LocalAppPreferences
import com.flopster101.siliconplayer.platform.LocalToastHandler
import com.flopster101.siliconplayer.soundfont.SoundFontDownloadDialog
import com.flopster101.siliconplayer.soundfont.SoundFontStore
import com.flopster101.siliconplayer.soundfont.rememberSoundFontDownload

internal const val DECODER_NOTICE_MISSING_SOUNDFONT = "missing_soundfont"
internal const val DECODER_NOTICE_SOUNDFONT_FAILED = "soundfont_failed"

/**
 * Surfaces one-shot notices raised by a core that opened successfully, e.g. a
 * SoundFont synth with nothing to load. The prompt can be turned off in the
 * core's settings; "Ignore" only dismisses the current one.
 */
@Composable
internal fun AppNavigationDecoderNoticeEffects(
    notice: Pair<String, String>?,
    onNoticeConsumed: () -> Unit,
    onOpenSoundFonts: () -> Unit,
    onSoundFontReady: () -> Unit
) {
    val prefs = LocalAppPreferences.current
    val appFilesDir = LocalAppFilesDir.current
    val toast = LocalToastHandler.current
    val kind = notice?.first
    val isSoundFontNotice = kind == DECODER_NOTICE_MISSING_SOUNDFONT ||
        kind == DECODER_NOTICE_SOUNDFONT_FAILED
    val download = rememberSoundFontDownload(SoundFontStore.downloadDirectory(appFilesDir))

    // The notice is consumed as soon as the download starts, so the progress
    // dialog outlives it.
    if (download.running) {
        SoundFontDownloadDialog(download)
        return
    }
    if (!isSoundFontNotice) {
        if (notice != null) onNoticeConsumed()
        return
    }
    if (!prefs.getBoolean(CorePreferenceKeys.FLUIDSYNTH_WARN_MISSING_SOUNDFONT, true)) {
        onNoticeConsumed()
        return
    }

    AlertDialog(
        onDismissRequest = onNoticeConsumed,
        title = { Text("No SoundFont") },
        text = {
            Text(
                if (kind == DECODER_NOTICE_SOUNDFONT_FAILED) {
                    "The selected SoundFont could not be loaded, so this track is silent."
                } else {
                    "FluidSynth needs a SoundFont to make sound. This track plays silently."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onNoticeConsumed()
                download.start { result ->
                    result
                        .onSuccess { file ->
                            SoundFontStore.add(prefs, file.absolutePath)
                            SoundFontStore.pushToCore(prefs)
                            toast.showToast("Added ${file.name}")
                            onSoundFontReady()
                        }
                        .onFailure { error ->
                            toast.showToast("Download failed: ${error.message ?: "unknown error"}")
                        }
                }
            }) {
                Text("Download ${FluidSynthConfig.downloadLabel}")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    onOpenSoundFonts()
                    onNoticeConsumed()
                }) { Text("SoundFonts") }
                TextButton(onClick = onNoticeConsumed) { Text("Ignore") }
            }
        }
    )
}
