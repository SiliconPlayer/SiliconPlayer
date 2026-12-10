package com.flopster101.siliconplayer.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.flopster101.siliconplayer.platform.SoundFontPickResult
import com.flopster101.siliconplayer.platform.SoundFontPickerSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val SOUNDFONT_FILE_FILTER =
    DesktopFileFilter("SoundFonts", listOf("sf2", "sf3", "sf2pack"))

@Composable
internal fun rememberDesktopSoundFontPickerSupport(): SoundFontPickerSupport =
    remember {
        object : SoundFontPickerSupport {
            override val systemPickerDescription: String = "Browse with the desktop file dialog"

            override suspend fun pickSoundFont(): SoundFontPickResult = withContext(Dispatchers.IO) {
                DesktopFileDialogs.openFile("Choose SoundFont", listOf(SOUNDFONT_FILE_FILTER))
                    ?.let { SoundFontPickResult.Picked(it.absolutePath) }
                    ?: SoundFontPickResult.Cancelled
            }
        }
    }
