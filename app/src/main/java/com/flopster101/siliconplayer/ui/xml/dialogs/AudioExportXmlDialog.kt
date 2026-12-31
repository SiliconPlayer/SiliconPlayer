package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.databinding.DialogAudioExportBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

enum class AudioExportFormatOption(val extension: String) {
    M4A("m4a"),
    WAV("wav"),
    FLAC("flac"),
    MP3("mp3"),
    OPUS("opus"),
    MP4("mp4")
}

data class AudioExportRequest(
    val outputBaseName: String,
    val format: AudioExportFormatOption,
    val sampleRateHz: Int,
    val includeEffects: Boolean,
    val exportAllSubtunes: Boolean,
    val isVideo: Boolean = false,
    val encoder: String = "MediaCodec",
    val codec: String = "AAC",
    val quality: String = "256 kbps",
    val videoResolution: String = "1920 × 1080",
    val videoFps: Int = 30
)

class AudioExportXmlDialogHandle(
    private val dialog: AlertDialog,
    private val binding: DialogAudioExportBinding
) {
    fun updateProgress(percent: Int, status: String) {
        binding.containerProgress.isVisible = true
        binding.tvProgressStatus.text = status
        binding.progressExport.isIndeterminate = percent < 0
        if (percent >= 0) binding.progressExport.setProgressCompat(percent.coerceIn(0, 100), true)
    }

    fun dismiss() = dialog.dismiss()
}

object AudioExportXmlDialog {

    private val sampleRates = listOf(44100, 48000, 88200, 96000)

    fun show(
        context: Context,
        sourceTitle: String,
        suggestedBaseName: String,
        sourceMeta: String = "",
        durationText: String = "",
        hasMultipleSubtunes: Boolean = false,
        onStartExport: (AudioExportRequest, AudioExportXmlDialogHandle) -> Unit
    ): AudioExportXmlDialogHandle {
        val binding = DialogAudioExportBinding.inflate(LayoutInflater.from(context))
        binding.tvExportSource.text = sourceTitle
        binding.tvExportMeta.text = sourceMeta
        binding.tvExportMeta.isVisible = sourceMeta.isNotBlank()
        binding.tvExportDuration.text = durationText
        binding.etOutputName.setText(suggestedBaseName)
        binding.switchExportAllSubtunes.isVisible = hasMultipleSubtunes

        fun bindDropdown(view: android.widget.AutoCompleteTextView, items: List<String>, defaultIdx: Int = 0) {
            view.setAdapter(ArrayAdapter(context, android.R.layout.simple_list_item_1, items))
            view.setText(items.getOrElse(defaultIdx) { items.first() }, false)
        }

        val rateLabels = sampleRates.map { "${it / 1000.0} kHz".replace(".0", "") }
        var selectedRate = 48000
        bindDropdown(binding.ddEncoder, listOf("MediaCodec", "FFmpeg"), 0)
        bindDropdown(binding.ddAudioCodec, listOf("AAC", "FLAC", "PCM", "MP3", "Opus"), 0)
        bindDropdown(binding.ddAudioContainer, listOf("M4A", "FLAC", "WAV", "MP3", "OGG"), 0)
        bindDropdown(binding.ddAudioQuality, listOf("192 kbps", "256 kbps", "320 kbps", "Lossless"), 1)
        bindDropdown(binding.ddSampleRate, rateLabels, 1)
        bindDropdown(binding.ddVideoCodec, listOf("H.264", "H.265 / HEVC"), 0)
        bindDropdown(binding.ddVideoResolution, listOf("1280 × 720", "1920 × 1080", "2560 × 1440"), 1)
        bindDropdown(binding.ddVideoFps, listOf("30 fps", "60 fps"), 0)
        bindDropdown(binding.ddVideoBitrate, listOf("8 Mbps", "12 Mbps", "20 Mbps"), 1)

        binding.ddSampleRate.setOnItemClickListener { _, _, position, _ ->
            selectedRate = sampleRates.getOrElse(position) { 48000 }
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Export")
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Export audio", null)
            .create()

        binding.cgOutputType.setOnCheckedStateChangeListener { _, checkedIds ->
            val isVideo = checkedIds.contains(binding.chipOutputVideo.id)
            binding.containerAudioFields.isVisible = !isVideo
            binding.containerVideoFields.isVisible = isVideo
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.text =
                if (isVideo) "Export video" else "Export audio"
        }

        val handle = AudioExportXmlDialogHandle(dialog, binding)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { btn ->
                val isVideo = binding.chipOutputVideo.isChecked
                val format = if (isVideo) {
                    AudioExportFormatOption.MP4
                } else {
                    when (binding.ddAudioContainer.text?.toString()?.uppercase()) {
                        "FLAC" -> AudioExportFormatOption.FLAC
                        "WAV" -> AudioExportFormatOption.WAV
                        "MP3" -> AudioExportFormatOption.MP3
                        "OGG" -> AudioExportFormatOption.OPUS
                        else -> AudioExportFormatOption.M4A
                    }
                }
                val baseName = binding.etOutputName.text?.toString()?.trim().orEmpty()
                    .ifBlank { suggestedBaseName }
                btn.isEnabled = false
                handle.updateProgress(0, "Starting export…")
                onStartExport(
                    AudioExportRequest(
                        outputBaseName = baseName,
                        format = format,
                        sampleRateHz = selectedRate,
                        includeEffects = binding.switchApplyEffects.isChecked,
                        exportAllSubtunes = hasMultipleSubtunes && binding.switchExportAllSubtunes.isChecked,
                        isVideo = isVideo,
                        encoder = binding.ddEncoder.text?.toString().orEmpty(),
                        codec = if (isVideo) binding.ddVideoCodec.text?.toString().orEmpty()
                        else binding.ddAudioCodec.text?.toString().orEmpty(),
                        quality = if (isVideo) binding.ddVideoBitrate.text?.toString().orEmpty()
                        else binding.ddAudioQuality.text?.toString().orEmpty(),
                        videoResolution = binding.ddVideoResolution.text?.toString().orEmpty(),
                        videoFps = if (binding.ddVideoFps.text?.toString()?.startsWith("60") == true) 60 else 30
                    ),
                    handle
                )
            }
        }
        dialog.show()
        return handle
    }
}
