package com.flopster101.siliconplayer.pluginsettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.flopster101.siliconplayer.CoreChoiceSelectorCard
import com.flopster101.siliconplayer.CoreDialogSliderCard
import com.flopster101.siliconplayer.CorePreferenceKeys
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.FluidSynthDefaults
import com.flopster101.siliconplayer.FluidSynthOptionKeys
import com.flopster101.siliconplayer.IntChoice
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.PlayerSettingToggleCard
import com.flopster101.siliconplayer.SettingsValuePickerCard
import com.flopster101.siliconplayer.platform.LocalAppPreferences
import com.flopster101.siliconplayer.soundfont.SoundFontStore
import java.io.File

internal class FluidSynthSettings(
    private val onOpenSoundFonts: () -> Unit
) : PluginSettings {

    @Composable
    override fun buildSettings(builder: PluginSettingsBuilder) {
        val prefs = LocalAppPreferences.current
        var gainPercent by remember {
            mutableIntStateOf(prefs.getInt(CorePreferenceKeys.FLUIDSYNTH_GAIN_PERCENT, FluidSynthDefaults.gainPercent))
        }
        var polyphony by remember {
            mutableIntStateOf(prefs.getInt(CorePreferenceKeys.FLUIDSYNTH_POLYPHONY, FluidSynthDefaults.polyphony))
        }
        var reverb by remember {
            mutableStateOf(prefs.getBoolean(CorePreferenceKeys.FLUIDSYNTH_REVERB, FluidSynthDefaults.reverb))
        }
        var chorus by remember {
            mutableStateOf(prefs.getBoolean(CorePreferenceKeys.FLUIDSYNTH_CHORUS, FluidSynthDefaults.chorus))
        }
        var warnMissingSoundFont by remember {
            mutableStateOf(
                prefs.getBoolean(
                    CorePreferenceKeys.FLUIDSYNTH_WARN_MISSING_SOUNDFONT,
                    FluidSynthDefaults.warnMissingSoundFont
                )
            )
        }
        val soundFonts = remember { SoundFontStore.load(prefs) }
        val active = soundFonts.firstOrNull { it.enabled && File(it.file).isFile }

        fun push(option: String, value: String) {
            runCatching { NativeBridge.setCoreOption(DecoderNames.FLUID_SYNTH, option, value) }
        }

        builder.coreOptions {
            custom {
                SettingsValuePickerCard(
                    title = "SoundFont",
                    description = active?.label ?: "None",
                    value = "Manage",
                    onClick = onOpenSoundFonts
                )
            }
            spacer()
            custom {
                CoreDialogSliderCard(
                    title = "Master gain",
                    description = "100% is FluidSynth's own level.",
                    value = gainPercent,
                    valueRange = FluidSynthConfig.gainPercentRange,
                    step = 5,
                    valueLabel = { "$it%" },
                    onValueChanged = { value ->
                        gainPercent = value
                        prefs.edit().putInt(CorePreferenceKeys.FLUIDSYNTH_GAIN_PERCENT, value).apply()
                        push(FluidSynthOptionKeys.GAIN, value.toString())
                    }
                )
            }
            spacer()
            custom {
                CoreChoiceSelectorCard(
                    title = "Polyphony",
                    description = "Maximum voices at once.",
                    selectedValue = polyphony,
                    options = FluidSynthConfig.polyphonyChoices.map { IntChoice(it, it.toString()) },
                    onSelected = { value ->
                        polyphony = value
                        prefs.edit().putInt(CorePreferenceKeys.FLUIDSYNTH_POLYPHONY, value).apply()
                        push(FluidSynthOptionKeys.POLYPHONY, value.toString())
                    }
                )
            }
            spacer()
            custom {
                PlayerSettingToggleCard(
                    title = "Reverb",
                    description = "SoundFont reverb.",
                    checked = reverb,
                    onCheckedChange = { value ->
                        reverb = value
                        prefs.edit().putBoolean(CorePreferenceKeys.FLUIDSYNTH_REVERB, value).apply()
                        push(FluidSynthOptionKeys.REVERB, value.toString())
                    }
                )
            }
            spacer()
            custom {
                PlayerSettingToggleCard(
                    title = "Chorus",
                    description = "SoundFont chorus.",
                    checked = chorus,
                    onCheckedChange = { value ->
                        chorus = value
                        prefs.edit().putBoolean(CorePreferenceKeys.FLUIDSYNTH_CHORUS, value).apply()
                        push(FluidSynthOptionKeys.CHORUS, value.toString())
                    }
                )
            }
            spacer()
            custom {
                PlayerSettingToggleCard(
                    title = "Warn when no SoundFont loads",
                    description = "Shows a prompt when a MIDI file opens without one.",
                    checked = warnMissingSoundFont,
                    onCheckedChange = { value ->
                        warnMissingSoundFont = value
                        prefs.edit()
                            .putBoolean(CorePreferenceKeys.FLUIDSYNTH_WARN_MISSING_SOUNDFONT, value)
                            .apply()
                    }
                )
            }
        }
    }
}
