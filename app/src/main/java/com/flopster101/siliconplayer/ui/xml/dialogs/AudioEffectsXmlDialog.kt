package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.databinding.DialogAudioEffectsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

data class AudioEffectsXmlState(
    val isGlobalScope: Boolean = false,
    val masterGainDb: Float = 0f,
    val stereoBalance: Float = 0f,
    val forceMono: Boolean = false,
    val toneEnabled: Boolean = false,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val reverbEnabled: Boolean = false,
    val reverbRoomPercent: Float = 40f,
    val reverbWetPercent: Float = 25f,
    val crossfeedEnabled: Boolean = false,
    val limiterEnabled: Boolean = true
)

object AudioEffectsXmlDialog {

    fun show(
        context: Context,
        initial: AudioEffectsXmlState,
        onStateChanged: (AudioEffectsXmlState) -> Unit,
        onReset: (isGlobalScope: Boolean) -> AudioEffectsXmlState = { AudioEffectsXmlState(isGlobalScope = it) }
    ): AlertDialog {
        val binding = DialogAudioEffectsBinding.inflate(LayoutInflater.from(context))
        var state = initial
        var updating = false

        fun formatDb(v: Float): String = String.format(Locale.US, "%+.1f dB", v)
        fun formatBalance(v: Float): String = when {
            v < -0.02f -> String.format(Locale.US, "L %.0f%%", -v * 100f)
            v > 0.02f -> String.format(Locale.US, "R %.0f%%", v * 100f)
            else -> "Center"
        }

        fun bind(s: AudioEffectsXmlState) {
            updating = true
            binding.chipScopeTrack.isChecked = !s.isGlobalScope
            binding.chipScopeGlobal.isChecked = s.isGlobalScope
            binding.sliderMasterGain.value = s.masterGainDb.coerceIn(-18f, 18f)
            binding.tvMasterGainValue.text = formatDb(s.masterGainDb)
            binding.sliderBalance.value = s.stereoBalance.coerceIn(-1f, 1f)
            binding.tvBalanceValue.text = formatBalance(s.stereoBalance)
            binding.switchForceMono.isChecked = s.forceMono

            binding.switchBassEnabled.isChecked = s.toneEnabled
            binding.containerTone.isVisible = s.toneEnabled
            binding.sliderBass.value = s.bassDb.coerceIn(-12f, 12f)
            binding.tvBassValue.text = formatDb(s.bassDb)
            binding.sliderTreble.value = s.trebleDb.coerceIn(-12f, 12f)
            binding.tvTrebleValue.text = formatDb(s.trebleDb)

            binding.switchReverbEnabled.isChecked = s.reverbEnabled
            binding.containerReverb.isVisible = s.reverbEnabled
            binding.sliderReverbRoom.value = s.reverbRoomPercent.coerceIn(0f, 100f)
            binding.tvReverbRoomValue.text = "${s.reverbRoomPercent.toInt()}%"
            binding.sliderReverbWet.value = s.reverbWetPercent.coerceIn(0f, 100f)
            binding.tvReverbWetValue.text = "${s.reverbWetPercent.toInt()}%"

            binding.switchCrossfeedEnabled.isChecked = s.crossfeedEnabled
            binding.switchLimiterEnabled.isChecked = s.limiterEnabled
            updating = false
        }

        fun emit(updated: AudioEffectsXmlState) {
            state = updated
            if (!updating) onStateChanged(state)
        }

        bind(state)

        binding.cgScope.setOnCheckedStateChangeListener { _, checkedIds ->
            if (updating) return@setOnCheckedStateChangeListener
            val isGlobal = checkedIds.contains(binding.chipScopeGlobal.id)
            emit(state.copy(isGlobalScope = isGlobal))
        }
        binding.sliderMasterGain.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.tvMasterGainValue.text = formatDb(value)
            emit(state.copy(masterGainDb = value))
        }
        binding.sliderBalance.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.tvBalanceValue.text = formatBalance(value)
            emit(state.copy(stereoBalance = value))
        }
        binding.switchForceMono.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            emit(state.copy(forceMono = checked))
        }
        binding.switchBassEnabled.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            binding.containerTone.isVisible = checked
            emit(state.copy(toneEnabled = checked))
        }
        binding.sliderBass.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.tvBassValue.text = formatDb(value)
            emit(state.copy(bassDb = value))
        }
        binding.sliderTreble.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.tvTrebleValue.text = formatDb(value)
            emit(state.copy(trebleDb = value))
        }
        binding.switchReverbEnabled.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            binding.containerReverb.isVisible = checked
            emit(state.copy(reverbEnabled = checked))
        }
        binding.sliderReverbRoom.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.tvReverbRoomValue.text = "${value.toInt()}%"
            emit(state.copy(reverbRoomPercent = value))
        }
        binding.sliderReverbWet.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.tvReverbWetValue.text = "${value.toInt()}%"
            emit(state.copy(reverbWetPercent = value))
        }
        binding.switchCrossfeedEnabled.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            emit(state.copy(crossfeedEnabled = checked))
        }
        binding.switchLimiterEnabled.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            emit(state.copy(limiterEnabled = checked))
        }
        binding.btnResetEffects.setOnClickListener {
            val resetState = onReset(state.isGlobalScope)
            state = resetState
            bind(resetState)
            onStateChanged(resetState)
        }

        return MaterialAlertDialogBuilder(context)
            .setTitle("Audio effects")
            .setView(binding.root)
            .setPositiveButton("Done", null)
            .show()
    }
}
