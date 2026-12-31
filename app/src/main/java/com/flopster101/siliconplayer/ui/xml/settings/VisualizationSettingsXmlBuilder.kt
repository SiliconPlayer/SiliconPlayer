package com.flopster101.siliconplayer.ui.xml.settings

import android.content.Context
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSets
import com.google.android.material.dialog.MaterialAlertDialogBuilder

import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.VisualizationFullscreenMode
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.SettingsRoute

internal object VisualizationSettingsXmlBuilder {

    fun buildRoot(
        prefs: CorePreferences,
        onNavigate: (SettingsRoute) -> Unit,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_vis_renderer", "Rendering Backend", isFirst = true),
        SettingsRowItem.Dropdown(
            id = "vis_backend",
            title = "Graphics API",
            description = "Choose Vulkan or OpenGL ES for hardware visualizers",
            selectedKey = prefs.getString("vis_render_backend", "auto") ?: "auto",
            options = listOf(
                SettingsRowItem.DropdownOption("auto", "Auto (Vulkan if supported)"),
                SettingsRowItem.DropdownOption("vulkan", "Vulkan"),
                SettingsRowItem.DropdownOption("gles", "OpenGL ES")
            ),
            onSelected = { v ->
                prefs.edit().putString("vis_render_backend", v).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Slider(
            id = "vis_target_fps",
            title = "Target frame rate",
            description = "Maximum visualizer refresh rate",
            value = prefs.getInt("vis_target_fps", 60).toFloat().coerceIn(30f, 120f),
            valueFrom = 30f,
            valueTo = 120f,
            stepSize = 15f,
            formatValue = { "${it.toInt()} FPS" },
            onValueChange = { v ->
                prefs.edit().putInt("vis_target_fps", v.toInt()).apply()
                onChanged()
            }
        ),
        SettingsRowItem.SectionHeader("sec_vis_groups", "Visualizers"),
        SettingsRowItem.Navigation(
            id = "nav_vis_basic",
            title = "Basic visualizers",
            description = "Spectrum Bars, Oscilloscope, VU Meters",
            onClick = { onNavigate(SettingsRoute.VisualizationBasic) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_vis_advanced",
            title = "Advanced visualizers",
            description = "Channel Scope, Starfield, projectM",
            onClick = { onNavigate(SettingsRoute.VisualizationAdvanced) }
        ),
        SettingsRowItem.SectionHeader("sec_vis_fullscreen", "Fullscreen"),
        SettingsRowItem.Dropdown(
            id = AppPreferenceKeys.VISUALIZATION_FULLSCREEN_MODE,
            title = "Fullscreen mode",
            description = "Choose between complete and compact fullscreen layouts.",
            selectedKey = VisualizationFullscreenMode.fromStorage(
                prefs.getString(AppPreferenceKeys.VISUALIZATION_FULLSCREEN_MODE, null)
            ).storageValue,
            options = listOf(VisualizationFullscreenMode.Complete, VisualizationFullscreenMode.Compact).map { mode ->
                SettingsRowItem.DropdownOption(mode.storageValue, mode.label)
            },
            onSelected = { value ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_FULLSCREEN_MODE, value).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Navigation(
            id = "nav_vis_ticker",
            title = "Fullscreen track ticker",
            description = "Overlay track metadata on track or subtune change",
            onClick = { onNavigate(SettingsRoute.VisualizationTrackTicker) }
        )
    )

    fun buildBasicMenu(onNavigate: (SettingsRoute) -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_vis_basic", "Basic Visualizers", isFirst = true),
        SettingsRowItem.Navigation(
            id = "nav_vis_bars",
            title = "Spectrum Bars",
            description = "Bar count, smoothing, peak caps, and color scheme",
            onClick = { onNavigate(SettingsRoute.VisualizationBasicBars) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_vis_osc",
            title = "Oscilloscope",
            description = "Triggering, line width, phosphor glow, and persistence",
            onClick = { onNavigate(SettingsRoute.VisualizationBasicOscilloscope) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_vis_vu",
            title = "VU Meters",
            description = "Ballistics, peak hold, and stereo layout",
            onClick = { onNavigate(SettingsRoute.VisualizationBasicVuMeters) }
        )
    )

    fun buildAdvancedMenu(onNavigate: (SettingsRoute) -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_vis_adv", "Advanced Visualizers", isFirst = true),
        SettingsRowItem.Navigation(
            id = "nav_vis_chscope",
            title = "Channel Scope",
            description = "Per-channel oscilloscope grid and chip voice labels",
            onClick = { onNavigate(SettingsRoute.VisualizationAdvancedChannelScope) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_vis_starfield",
            title = "Starfield",
            description = "Star density, warp speed, and beat reactivity",
            onClick = { onNavigate(SettingsRoute.VisualizationAdvancedStarfield) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_vis_projectm",
            title = "projectM (MilkDrop)",
            description = "Preset duration, mesh size, beat sensitivity, and preset packs",
            onClick = { onNavigate(SettingsRoute.VisualizationAdvancedProjectM) }
        )
    )

    fun buildBars(prefs: CorePreferences, onChanged: () -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_bars", "Spectrum Bars", isFirst = true),
        SettingsRowItem.Slider(
            id = "bars_count",
            title = "Bar count",
            value = prefs.getInt("vis_bars_count", 32).toFloat().coerceIn(8f, 128f),
            valueFrom = 8f,
            valueTo = 128f,
            stepSize = 8f,
            formatValue = { "${it.toInt()}" },
            onValueChange = { v ->
                prefs.edit().putInt("vis_bars_count", v.toInt()).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Switch(
            id = "bars_peaks",
            title = "Show peak caps",
            checked = prefs.getBoolean("vis_bars_peaks", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_bars_peaks", c).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Slider(
            id = "bars_smoothing",
            title = "Smoothing",
            value = prefs.getFloat("vis_bars_smoothing", 0.65f).coerceIn(0f, 0.95f),
            valueFrom = 0f,
            valueTo = 0.95f,
            stepSize = 0.05f,
            formatValue = { "${(it * 100).toInt()}%" },
            onValueChange = { v ->
                prefs.edit().putFloat("vis_bars_smoothing", v).apply()
                onChanged()
            }
        )
    )

    fun buildOscilloscope(prefs: CorePreferences, onChanged: () -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_osc", "Oscilloscope", isFirst = true),
        SettingsRowItem.Switch(
            id = "osc_trigger",
            title = "Zero-crossing trigger",
            description = "Stabilize periodic waveforms on rising edge",
            checked = prefs.getBoolean("vis_osc_trigger", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_osc_trigger", c).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Slider(
            id = "osc_line_width",
            title = "Trace thickness",
            value = prefs.getFloat("vis_osc_line_width", 2.5f).coerceIn(1f, 6f),
            valueFrom = 1f,
            valueTo = 6f,
            stepSize = 0.5f,
            formatValue = { String.format(java.util.Locale.US, "%.1f px", it) },
            onValueChange = { v ->
                prefs.edit().putFloat("vis_osc_line_width", v).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Switch(
            id = "osc_glow",
            title = "CRT phosphor glow",
            checked = prefs.getBoolean("vis_osc_glow", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_osc_glow", c).apply()
                onChanged()
            }
        )
    )

    fun buildVuMeters(prefs: CorePreferences, onChanged: () -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_vu", "VU Meters", isFirst = true),
        SettingsRowItem.Switch(
            id = "vu_peak_hold",
            title = "Peak hold indicator",
            checked = prefs.getBoolean("vis_vu_peak_hold", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_vu_peak_hold", c).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Slider(
            id = "vu_decay",
            title = "Needle decay speed",
            value = prefs.getFloat("vis_vu_decay", 0.5f).coerceIn(0.1f, 1.0f),
            valueFrom = 0.1f,
            valueTo = 1.0f,
            stepSize = 0.1f,
            formatValue = { "${(it * 100).toInt()}%" },
            onValueChange = { v ->
                prefs.edit().putFloat("vis_vu_decay", v).apply()
                onChanged()
            }
        )
    )

    fun buildChannelScope(prefs: CorePreferences, onChanged: () -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_chscope", "Channel Scope", isFirst = true),
        SettingsRowItem.Switch(
            id = "chscope_labels",
            title = "Show voice labels",
            description = "Display chip voice names and channel numbers",
            checked = prefs.getBoolean("vis_chscope_labels", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_chscope_labels", c).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Slider(
            id = "chscope_columns",
            title = "Grid columns",
            value = prefs.getInt("vis_chscope_columns", 2).toFloat().coerceIn(1f, 4f),
            valueFrom = 1f,
            valueTo = 4f,
            stepSize = 1f,
            formatValue = { "${it.toInt()}" },
            onValueChange = { v ->
                prefs.edit().putInt("vis_chscope_columns", v.toInt()).apply()
                onChanged()
            }
        )
    )

    fun buildStarfield(prefs: CorePreferences, onChanged: () -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_starfield", "Starfield", isFirst = true),
        SettingsRowItem.Slider(
            id = "starfield_density",
            title = "Star density",
            value = prefs.getInt("vis_starfield_density", 250).toFloat().coerceIn(50f, 600f),
            valueFrom = 50f,
            valueTo = 600f,
            stepSize = 50f,
            formatValue = { "${it.toInt()} stars" },
            onValueChange = { v ->
                prefs.edit().putInt("vis_starfield_density", v.toInt()).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Switch(
            id = "starfield_beat_warp",
            title = "Beat warp boost",
            checked = prefs.getBoolean("vis_starfield_beat_warp", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_starfield_beat_warp", c).apply()
                onChanged()
            }
        )
    )

    fun buildProjectM(
        prefs: CorePreferences,
        onNavigate: (SettingsRoute) -> Unit,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_projectm", "projectM (MilkDrop)", isFirst = true),
        SettingsRowItem.Slider(
            id = "projectm_preset_duration",
            title = "Preset duration",
            value = prefs.getInt("vis_projectm_duration_sec", 30).toFloat().coerceIn(5f, 120f),
            valueFrom = 5f,
            valueTo = 120f,
            stepSize = 5f,
            formatValue = { "${it.toInt()}s" },
            onValueChange = { v ->
                prefs.edit().putInt("vis_projectm_duration_sec", v.toInt()).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Slider(
            id = "projectm_beat_sens",
            title = "Beat sensitivity",
            value = prefs.getFloat("vis_projectm_beat_sens", 1.0f).coerceIn(0.2f, 2.5f),
            valueFrom = 0.2f,
            valueTo = 2.5f,
            stepSize = 0.1f,
            formatValue = { String.format(java.util.Locale.US, "%.1fx", it) },
            onValueChange = { v ->
                prefs.edit().putFloat("vis_projectm_beat_sens", v).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Switch(
            id = "projectm_shuffle",
            title = "Shuffle presets",
            checked = prefs.getBoolean("vis_projectm_shuffle", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_projectm_shuffle", c).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Navigation(
            id = "nav_projectm_packs",
            title = "Preset sets & packs",
            description = "Manage installed MilkDrop .milk preset packs",
            onClick = { onNavigate(SettingsRoute.VisualizationAdvancedProjectMPacks) }
        )
    )

    fun buildProjectMPacks(
        context: Context,
        prefs: CorePreferences,
        onImportPack: () -> Unit,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val enabled = ProjectMPresetSets.enabledSetIds(prefs)
        val userSetIds = ProjectMPresetSets.userSets(prefs).map { it.id }.toSet()
        add(SettingsRowItem.SectionHeader("sec_projectm_packs", "MilkDrop Preset Sets", isFirst = true))
        ProjectMPresetSets.allSets(context, prefs).forEach { set ->
            add(SettingsRowItem.Switch(
                id = "pack:${set.id}",
                title = set.label,
                description = set.dir,
                checked = set.id in enabled,
                enabled = set.id !in enabled || enabled.size > 1,
                onCheckedChange = { checked ->
                    if (ProjectMPresetSets.setEnabled(prefs, set.id, checked)) onChanged()
                }
            ))
            if (set.id in userSetIds) {
                add(SettingsRowItem.Navigation(
                    id = "pack_remove:${set.id}",
                    title = "Remove preset folder",
                    showChevron = false,
                    onClick = {
                        MaterialAlertDialogBuilder(context)
                            .setTitle("Remove preset folder?")
                            .setMessage("The folder will stay on storage and its presets will no longer be sampled.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Remove") { _, _ ->
                                ProjectMPresetSets.removeUserSet(prefs, set.id)
                                onChanged()
                            }.show()
                    }
                ))
            }
        }
        add(SettingsRowItem.Navigation(
            id = "pack_import",
            title = "Import preset pack folder or ZIP",
            description = "Add custom .milk preset collections",
            onClick = onImportPack
        ))
    }

    fun buildTrackTicker(prefs: CorePreferences, onChanged: () -> Unit): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_ticker", "Fullscreen Track Ticker", isFirst = true),
        SettingsRowItem.Switch(
            id = "ticker_enabled",
            title = "Show track ticker on change",
            description = "Briefly display title, artist, and format badge in fullscreen",
            checked = prefs.getBoolean("vis_track_ticker_enabled", true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean("vis_track_ticker_enabled", c).apply()
                onChanged()
            }
        ),
        SettingsRowItem.Slider(
            id = "ticker_duration",
            title = "Display duration",
            value = prefs.getInt("vis_track_ticker_duration_sec", 5).toFloat().coerceIn(2f, 15f),
            valueFrom = 2f,
            valueTo = 15f,
            stepSize = 1f,
            formatValue = { "${it.toInt()}s" },
            onValueChange = { v ->
                prefs.edit().putInt("vis_track_ticker_duration_sec", v.toInt()).apply()
                onChanged()
            }
        )
    )
}
