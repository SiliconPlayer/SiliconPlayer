package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.AppPreferences

private const val VULKAN_BACKEND_MIGRATION_DONE_KEY = "visualization_vulkan_backend_migration_done_v1"

// One-time migration to the default backends: Vulkan SurfaceView where
// supported, OpenGL SurfaceView otherwise. Runs before any backend pref
// is read so migrated values apply on the first frame.
fun migrateVisualizationBackendsToVulkan(prefs: AppPreferences) {
    if (prefs.getBoolean(VULKAN_BACKEND_MIGRATION_DONE_KEY, false)) return
    val target = if (supportsVulkanRendering()) {
        VisualizationRenderBackend.VulkanSurface
    } else {
        VisualizationRenderBackend.OpenGlSurface
    }.storageValue
    prefs.edit()
        .putString(AppPreferenceKeys.VISUALIZATION_BAR_RENDER_BACKEND, target)
        .putString(AppPreferenceKeys.VISUALIZATION_OSC_RENDER_BACKEND, target)
        .putString(AppPreferenceKeys.VISUALIZATION_VU_RENDER_BACKEND, target)
        .putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_RENDER_BACKEND, target)
        .putString(AppPreferenceKeys.VISUALIZATION_STARFIELD_RENDER_BACKEND, target)
        .putBoolean(VULKAN_BACKEND_MIGRATION_DONE_KEY, true)
        .apply()
}

private const val CHANNEL_SCOPE_FONT_MIGRATION_DONE_KEY = "visualization_channel_scope_font_migration_done_v1"

// One-time migration to the scientifica default. Absent or old-default
// values move; any other stored value is a deliberate pick.
fun migrateChannelScopeTextFontToScientifica(prefs: AppPreferences) {
    if (prefs.getBoolean(CHANNEL_SCOPE_FONT_MIGRATION_DONE_KEY, false)) return
    val editor = prefs.edit()
    val stored = prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_FONT, null)
    if (stored == null || stored == VisualizationChannelScopeTextFont.RetroCuteMono.storageValue) {
        editor.putString(
            AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_FONT,
            VisualizationChannelScopeTextFont.Scientifica.storageValue
        )
    }
    editor.putBoolean(CHANNEL_SCOPE_FONT_MIGRATION_DONE_KEY, true).apply()
}
