package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

data class AudioOutputDeviceOption(
    val id: Int,
    val label: String,
    val subtitle: String = "",
    val isActive: Boolean = false
)

object AudioOutputDeviceXmlDialog {

    fun show(
        context: Context,
        devices: List<AudioOutputDeviceOption>,
        selectedDeviceId: Int,
        onSelectDevice: (Int) -> Unit,
        onOpenOutputDetails: (() -> Unit)? = null
    ): AlertDialog {
        val labels = devices.map { device ->
            if (device.subtitle.isBlank()) device.label else "${device.label} — ${device.subtitle}"
        }.toTypedArray()
        val checkedIndex = devices.indexOfFirst { it.id == selectedDeviceId }.coerceAtLeast(0)

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle("Audio output device")
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                devices.getOrNull(which)?.let { onSelectDevice(it.id) }
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)

        if (onOpenOutputDetails != null) {
            builder.setNeutralButton("Output details") { _, _ -> onOpenOutputDetails() }
        }
        return builder.show()
    }
}
