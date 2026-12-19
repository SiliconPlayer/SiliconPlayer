package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.SiliconCoreBridge

internal fun parseAudioExportTime(raw: String): Double? =
    SiliconCoreBridge.exportParseAudioExportTime(raw).takeIf { it.isFinite() }
