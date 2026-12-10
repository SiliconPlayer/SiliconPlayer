package com.flopster101.siliconplayer.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.flopster101.siliconplayer.queryRealPathFromUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val SOUNDFONT_MIME_TYPES = arrayOf(
    "audio/x-soundfont",
    "application/x-soundfont",
    "application/octet-stream",
    "*/*"
)

@Composable
internal fun rememberAndroidSoundFontPickerSupport(): SoundFontPickerSupport {
    val context = LocalContext.current
    val documentPicker = rememberUriDocumentPicker()
    return remember(context, documentPicker) {
        object : SoundFontPickerSupport {
            override val systemPickerDescription: String =
                "Browse with Android's document picker (SAF)"

            override suspend fun pickSoundFont(): SoundFontPickResult {
                val uri = documentPicker(SOUNDFONT_MIME_TYPES) ?: return SoundFontPickResult.Cancelled
                val path = withContext(Dispatchers.IO) {
                    runCatching { queryRealPathFromUri(context, uri) }.getOrNull()
                }
                return path?.let { SoundFontPickResult.Picked(it) } ?: SoundFontPickResult.NoPath
            }
        }
    }
}
