package com.flopster101.siliconplayer


data class SettingsDp(val value: Int)

internal val SETTINGS_PAGE_MAX_WIDTH = SettingsDp(640)
internal val SETTINGS_TWO_PANE_MIN_WIDTH = SettingsDp(900)

internal fun settingsSecondaryTitle(route: SettingsRoute, selectedPluginName: String?): String? {
    return when (route) {
        SettingsRoute.Root -> null
        SettingsRoute.AudioPlugins -> "Audio cores"
        SettingsRoute.PluginDetail -> selectedPluginName?.let { "$it core settings" } ?: "Core settings"
        SettingsRoute.SoundFont -> "SoundFonts"
        SettingsRoute.PluginVgmPlayChipSettings -> "VGMPlay chip settings"
        SettingsRoute.PluginFfmpeg -> "FFmpeg core settings"
        SettingsRoute.PluginOpenMpt -> "OpenMPT core settings"
        SettingsRoute.PluginVgmPlay -> "VGMPlay core settings"
        SettingsRoute.UrlCache -> "Cache settings"
        SettingsRoute.CacheManager -> "Manage cached files"
        SettingsRoute.StreamingCacheManager -> "Manage cached files"
        SettingsRoute.GeneralAudio -> "General audio"
        SettingsRoute.Library -> "Library"
        SettingsRoute.LibraryScanner -> "Storage scanner"
        SettingsRoute.Home -> "Home settings"
        SettingsRoute.FileBrowser -> "File browser settings"
        SettingsRoute.Network -> "Network settings"
        SettingsRoute.Player -> "Player settings"
        SettingsRoute.Visualization -> "Visualization settings"
        SettingsRoute.VisualizationTrackTicker -> "Track ticker"
        SettingsRoute.VisualizationBasic -> "Basic visualizations"
        SettingsRoute.VisualizationBasicBars -> "Bars settings"
        SettingsRoute.VisualizationBasicOscilloscope -> "Oscilloscope settings"
        SettingsRoute.VisualizationBasicVuMeters -> "VU meters settings"
        SettingsRoute.VisualizationAdvanced -> "Advanced visualizations"
        SettingsRoute.VisualizationAdvancedChannelScope -> "Channel scope settings"
        SettingsRoute.VisualizationAdvancedStarfield -> "Starfield settings"
        SettingsRoute.VisualizationAdvancedProjectM -> "projectM settings"
        SettingsRoute.VisualizationAdvancedProjectMPacks -> "Preset packs"
        SettingsRoute.Misc -> "Misc settings"
        SettingsRoute.Ui -> "UI settings"
        SettingsRoute.SettingsManagement -> "Settings management"
        SettingsRoute.About -> "About"
    }
}
