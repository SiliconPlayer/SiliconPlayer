package com.flopster101.siliconplayer.settings.porting

internal fun defaultPortingFileName(appVersion: String): String =
    "SiliconPlayer_Settings_${PortingPlatformInfo.displayName}_$appVersion.$SETTINGS_PORTING_EXTENSION"
