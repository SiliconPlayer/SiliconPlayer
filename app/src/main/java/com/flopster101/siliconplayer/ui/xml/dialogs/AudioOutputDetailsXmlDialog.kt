package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import com.flopster101.siliconplayer.databinding.DialogAudioOutputDetailsBinding
import com.flopster101.siliconplayer.databinding.ItemSignalChainNodeBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object AudioOutputDetailsXmlDialog {

    data class SignalNode(
        val role: String,
        val title: String,
        val detail: String
    )

    data class UsbBitPerfectInfo(
        val deviceName: String,
        val statusSummary: String
    )

    fun show(
        context: Context,
        nodes: List<SignalNode>,
        usbBitPerfect: UsbBitPerfectInfo? = null
    ) {
        val inflater = LayoutInflater.from(context)
        val binding = DialogAudioOutputDetailsBinding.inflate(inflater)

        nodes.forEachIndexed { index, node ->
            val nodeBinding = ItemSignalChainNodeBinding.inflate(
                inflater,
                binding.signalChainContainer,
                false
            )
            nodeBinding.connectorContainer.visibility = if (index > 0) View.VISIBLE else View.GONE
            nodeBinding.tvNodeRole.text = node.role
            nodeBinding.tvNodeTitle.text = node.title
            nodeBinding.tvNodeDetail.text = node.detail
            nodeBinding.tvNodeDetail.visibility = if (node.detail.isNotBlank()) View.VISIBLE else View.GONE
            binding.signalChainContainer.addView(nodeBinding.root)
        }

        if (usbBitPerfect != null) {
            binding.usbBitPerfectSection.visibility = View.VISIBLE
            binding.tvUsbDeviceName.text = usbBitPerfect.deviceName
            binding.tvUsbStatusSummary.text = usbBitPerfect.statusSummary
        }

        MaterialAlertDialogBuilder(context)
            .setTitle("Audio output details")
            .setView(binding.root)
            .setPositiveButton("Close", null)
            .show()
    }
}
