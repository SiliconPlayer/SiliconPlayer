package com.flopster101.siliconplayer

internal enum class MainView {
    Home,
    Playlists,
    Network,
    Browser,
    Settings
}

enum class SettingsRoute {
    Root,
    AudioPlugins,
    PluginDetail,
    PluginVgmPlayChipSettings,
    SoundFont,
    PluginFfmpeg,
    PluginOpenMpt,
    PluginVgmPlay,
    UrlCache,
    CacheManager,
    StreamingCacheManager,
    GeneralAudio,
    Library,
    LibraryScanner,
    Home,
    FileBrowser,
    Network,
    Player,
    Visualization,
    VisualizationTrackTicker,
    VisualizationBasic,
    VisualizationBasicBars,
    VisualizationBasicOscilloscope,
    VisualizationBasicVuMeters,
    VisualizationAdvanced,
    VisualizationAdvancedChannelScope,
    VisualizationAdvancedStarfield,
    VisualizationAdvancedProjectM,
    VisualizationAdvancedProjectMPacks,
    Misc,
    Ui,
    SettingsManagement,
    About
}

internal fun mainViewOrder(view: MainView): Int = when (view) {
    MainView.Home -> 0
    MainView.Playlists -> 1
    MainView.Network -> 2
    MainView.Browser -> 3
    MainView.Settings -> 4
}

internal fun settingsRouteOrder(route: SettingsRoute): Int = when (route) {
    SettingsRoute.Root -> 0
    SettingsRoute.AudioPlugins -> 1
    SettingsRoute.PluginDetail -> 2
    SettingsRoute.PluginVgmPlayChipSettings -> 3
    SettingsRoute.SoundFont -> 3
    SettingsRoute.PluginFfmpeg -> 2
    SettingsRoute.PluginOpenMpt -> 2
    SettingsRoute.PluginVgmPlay -> 2
    SettingsRoute.UrlCache -> 1
    SettingsRoute.CacheManager -> 2
    SettingsRoute.StreamingCacheManager -> 2
    SettingsRoute.GeneralAudio -> 1
    SettingsRoute.Library -> 1
    SettingsRoute.LibraryScanner -> 2
    SettingsRoute.Home -> 1
    SettingsRoute.FileBrowser -> 1
    SettingsRoute.Network -> 1
    SettingsRoute.Player -> 1
    SettingsRoute.Visualization -> 1
    SettingsRoute.VisualizationTrackTicker -> 2
    SettingsRoute.VisualizationBasic -> 2
    SettingsRoute.VisualizationBasicBars -> 3
    SettingsRoute.VisualizationBasicOscilloscope -> 3
    SettingsRoute.VisualizationBasicVuMeters -> 3
    SettingsRoute.VisualizationAdvanced -> 2
    SettingsRoute.VisualizationAdvancedChannelScope -> 3
    SettingsRoute.VisualizationAdvancedStarfield -> 3
    SettingsRoute.VisualizationAdvancedProjectM -> 3
    SettingsRoute.VisualizationAdvancedProjectMPacks -> 4
    SettingsRoute.Misc -> 1
    SettingsRoute.Ui -> 1
    SettingsRoute.SettingsManagement -> 1
    SettingsRoute.About -> 1
}
