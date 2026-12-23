package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.flopster101.siliconplayer.formatDurationWithUnknown
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.ui.screens.TrackInfoLiveMetadata
import com.flopster101.siliconplayer.ui.screens.appendCoreTrackInfoCopyRows
import com.flopster101.siliconplayer.ui.screens.collectTrackInfoCoreSection
import com.flopster101.siliconplayer.ui.screens.formatBitrate
import com.flopster101.siliconplayer.ui.screens.formatFileSize
import com.flopster101.siliconplayer.ui.screens.formatSampleRateForDetails
import com.flopster101.siliconplayer.ui.screens.hasDecoderDetails
import com.flopster101.siliconplayer.ui.screens.queryTrackInfoLiveMetadata
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.databinding.DialogTrackInfoBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.concurrent.Executors

object TrackInfoXmlDialog {

    data class InfoSection(
        val title: String,
        val rows: List<Pair<String, String>>
    )

    private class MaxHeightScrollView(context: Context) : ScrollView(context) {
        var maxHeightPx: Int = Int.MAX_VALUE

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val capped = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
            super.onMeasure(widthMeasureSpec, capped)
        }
    }

    fun show(
        context: Context,
        sections: List<InfoSection>,
        title: String = "Track and decoder info"
    ) {
        val binding = DialogTrackInfoBinding.inflate(LayoutInflater.from(context))
        val density = context.resources.displayMetrics.density
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val onSurfaceVar = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)

        sections.forEachIndexed { sectionIndex, section ->
            if (section.rows.isEmpty()) return@forEachIndexed
            val header = TextView(context).apply {
                text = section.title
                setTextColor(primary)
                textSize = 13f
                SiliconTypeface.applyWeight(this, 500, "title-small", 500)
                setPadding(0, if (sectionIndex == 0) 0 else (14 * density).toInt(), 0, (6 * density).toInt())
            }
            binding.trackInfoContainer.addView(header)

            section.rows.forEach { (label, value) ->
                addRow(context, binding.trackInfoContainer, label, value, density, onSurface, onSurfaceVar)
            }
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(binding.root)
            .setPositiveButton("Close", null)
            .show()
    }

    fun showTrackInfo(
        context: Context,
        file: File?,
        title: String,
        artist: String,
        decoderName: String?,
        playbackSourceLabel: String? = null,
        pathOrUrl: String? = null,
        playbackSourceId: String? = null,
        playlistTitle: String? = null,
        playlistFormatLabel: String? = null,
        playlistTrackCount: Int = 0,
        playlistPathOrUrl: String? = null,
        sampleRateHz: Int = 0,
        channelCount: Int = 0,
        bitDepthLabel: String = "",
        durationSeconds: Double = 0.0,
        hasReliableDuration: Boolean = true,
        onDismiss: () -> Unit = {}
    ) {
        val density = context.resources.displayMetrics.density
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val onSurfaceVar = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
        val binding = DialogTrackInfoBinding.inflate(LayoutInflater.from(context))
        (binding.trackInfoContainer.parent as? ViewGroup)?.removeView(binding.trackInfoContainer)
        val scroll = MaxHeightScrollView(context).apply {
            maxHeightPx = (460 * density).toInt()
            isFillViewport = false
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(
                binding.trackInfoContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val filename = file?.name ?: "No file loaded"
        val extension = file?.name?.let(::inferredPrimaryExtensionForName)?.uppercase() ?: "UNKNOWN"
        val decoderLabel = decoderName?.ifBlank { "Unknown" } ?: "Unknown"
        var latestMetadata = TrackInfoLiveMetadata()
        var renderedCopyText = ""

        fun buildCopyText(metadata: TrackInfoLiveMetadata): String = buildString {
            fun row(label: String, value: String) {
                append(label).append(": ").append(value).append('\n')
            }
            val fileSizeBytes = file?.length()?.takeIf { it > 0L } ?: metadata.sourceSizeBytes
            val bitrateLabel = if (metadata.bitrate > 0L) {
                "${formatBitrate(metadata.bitrate, metadata.isVbr)} (${if (metadata.isVbr) "VBR" else "CBR"})"
            } else "Unavailable"
            val trackRateLabel = if (metadata.hasNativeSampleRate) {
                formatSampleRateForDetails(sampleRateHz)
            } else "N/A"
            val sampleRateChain = "$trackRateLabel -> " +
                "${formatSampleRateForDetails(metadata.renderRateHz)} -> " +
                formatSampleRateForDetails(metadata.outputRateHz)
            val lengthLabel = if (durationSeconds > 0.0) {
                formatDurationWithUnknown(durationSeconds, hasReliableDuration)
            } else "Unavailable"
            val channelsLabel = if (channelCount > 0) "$channelCount channels" else "Unknown"
            val depthLabel = bitDepthLabel.trim().takeIf { it.isNotBlank() && it != "-bit" } ?: "Unknown"
            val playlistCountLabel = when {
                playlistTrackCount <= 0 -> null
                playlistTrackCount == 1 -> "1 track"
                else -> "$playlistTrackCount tracks"
            }
            row("Filename", filename)
            row("Title", title)
            row("Artist", artist)
            if (metadata.composer.isNotBlank()) row("Composer", metadata.composer)
            if (metadata.genre.isNotBlank()) row("Genre", metadata.genre)
            if (metadata.album.isNotBlank()) row("Album", metadata.album)
            if (metadata.year.isNotBlank()) row("Year", metadata.year)
            if (metadata.date.isNotBlank()) row("Date", metadata.date)
            if (metadata.copyrightText.isNotBlank()) row("Copyright", metadata.copyrightText)
            if (metadata.comment.isNotBlank()) row("Comment", metadata.comment)
            row("Format", extension)
            row("Decoder", decoderLabel)
            playbackSourceLabel?.takeIf { it.isNotBlank() }?.let { row("Playback source", it) }
            row("File size", if (fileSizeBytes > 0L) formatFileSize(fileSizeBytes) else "Unavailable")
            row("Sample rate chain", sampleRateChain)
            row("Bitrate", bitrateLabel)
            row("Length", lengthLabel)
            row("Audio channels", channelsLabel)
            row("Bit depth", depthLabel)
            row("Audio backend", metadata.audioBackendLabel.ifBlank { "(inactive)" })
            row("Path / URL", pathOrUrl?.ifBlank { "Unavailable" } ?: "Unavailable")
            playlistTitle?.takeIf { it.isNotBlank() }?.let { row("Playlist", it) }
            playlistFormatLabel?.takeIf { it.isNotBlank() }?.let { row("Playlist format", it) }
            playlistCountLabel?.let { row("Playlist tracks", it) }
            playlistPathOrUrl?.takeIf { it.isNotBlank() }?.let { row("Playlist path / URL", it) }
            appendCoreTrackInfoCopyRows(
                builder = this,
                decoderName = decoderName,
                sampleRateHz = sampleRateHz,
                metadata = metadata
            )
        }

        fun render(metadata: TrackInfoLiveMetadata) {
            val container = binding.trackInfoContainer
            container.removeAllViews()
            val fileSizeBytes = file?.length()?.takeIf { it > 0L } ?: metadata.sourceSizeBytes
            val bitrateLabel = if (metadata.bitrate > 0L) {
                "${formatBitrate(metadata.bitrate, metadata.isVbr)} (${if (metadata.isVbr) "VBR" else "CBR"})"
            } else "Unavailable"
            val trackRateLabel = if (metadata.hasNativeSampleRate) {
                formatSampleRateForDetails(sampleRateHz)
            } else "N/A"
            val sampleRateChain = "$trackRateLabel -> " +
                "${formatSampleRateForDetails(metadata.renderRateHz)} -> " +
                formatSampleRateForDetails(metadata.outputRateHz)
            val lengthLabel = if (durationSeconds > 0.0) {
                formatDurationWithUnknown(durationSeconds, hasReliableDuration)
            } else "Unavailable"
            val channelsLabel = if (channelCount > 0) "$channelCount channels" else "Unknown"
            val depthLabel = bitDepthLabel.trim().takeIf { it.isNotBlank() && it != "-bit" } ?: "Unknown"
            val playlistCountLabel = when {
                playlistTrackCount <= 0 -> null
                playlistTrackCount == 1 -> "1 track"
                else -> "$playlistTrackCount tracks"
            }

            fun add(label: String, value: String) {
                addRow(context, container, label, value, density, onSurface, onSurfaceVar)
            }

            add("Filename", filename)
            add("Title", title)
            add("Artist", artist)
            if (metadata.composer.isNotBlank()) add("Composer", metadata.composer)
            if (metadata.genre.isNotBlank()) add("Genre", metadata.genre)
            if (metadata.album.isNotBlank()) add("Album", metadata.album)
            if (metadata.year.isNotBlank()) add("Year", metadata.year)
            if (metadata.date.isNotBlank()) add("Date", metadata.date)
            if (metadata.copyrightText.isNotBlank()) add("Copyright", metadata.copyrightText)
            if (metadata.comment.isNotBlank()) add("Comment", metadata.comment)
            add("Format", extension)
            add("Decoder", decoderLabel)
            playbackSourceLabel?.takeIf { it.isNotBlank() }?.let { add("Playback source", it) }
            add("File size", if (fileSizeBytes > 0L) formatFileSize(fileSizeBytes) else "Unavailable")
            add("Sample rate chain", sampleRateChain)
            add("Bitrate", bitrateLabel)
            add("Length", lengthLabel)
            add("Audio channels", channelsLabel)
            add("Bit depth", depthLabel)
            add("Audio backend", metadata.audioBackendLabel.ifBlank { "(inactive)" })
            add("Path / URL", pathOrUrl?.ifBlank { "Unavailable" } ?: "Unavailable")
            playlistTitle?.takeIf { it.isNotBlank() }?.let { add("Playlist", it) }
            playlistFormatLabel?.takeIf { it.isNotBlank() }?.let { add("Playlist format", it) }
            playlistCountLabel?.let { add("Playlist tracks", it) }
            playlistPathOrUrl?.takeIf { it.isNotBlank() }?.let { add("Playlist path / URL", it) }
            val coreSection = collectTrackInfoCoreSection(decoderName, sampleRateHz, metadata)
            if (coreSection != null) {
                container.addView(TextView(context).apply {
                    text = coreSection.title
                    setTextColor(primary)
                    textSize = 13f
                    SiliconTypeface.applyWeight(this, 500, "title-small", 500)
                    setPadding(0, (14 * density).toInt(), 0, (6 * density).toInt())
                })
                coreSection.rows.forEach { row ->
                    addRow(context, container, row.label, row.value, density, onSurface, onSurfaceVar)
                }
            }
        }

        render(latestMetadata)
        renderedCopyText = buildCopyText(latestMetadata)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Track and decoder info")
            .setView(scroll)
            .setPositiveButton("Copy all", null)
            .setNegativeButton("Close", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                manager?.setPrimaryClip(ClipData.newPlainText("Track and decoder info", renderedCopyText.trim()))
                Toast.makeText(context, "Copied track and decoder info", Toast.LENGTH_SHORT).show()
            }
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                dialog.dismiss()
            }
        }
        dialog.setOnDismissListener { onDismiss() }
        dialog.show()

        val mainHandler = Handler(Looper.getMainLooper())
        val executor = Executors.newSingleThreadExecutor()
        var lastMetadata = TrackInfoLiveMetadata()
        var dismissed = false

        fun poll() {
            if (dismissed) return
            executor.execute {
                val fresh = runCatching {
                    queryTrackInfoLiveMetadata(decoderName, playbackSourceId ?: pathOrUrl)
                }.getOrNull() ?: return@execute
                mainHandler.post {
                    if (dismissed || !dialog.isShowing) return@post
                    val kept = if (!hasDecoderDetails(lastMetadata, decoderName) ||
                        hasDecoderDetails(fresh, decoderName)
                    ) fresh else lastMetadata
                    if (kept != lastMetadata) {
                        lastMetadata = kept
                        latestMetadata = kept
                        renderedCopyText = buildCopyText(kept)
                        render(kept)
                    }
                    mainHandler.postDelayed({ poll() }, 500L)
                }
            }
        }
        poll()

        val cleanup = Runnable {
            dismissed = true
            mainHandler.removeCallbacksAndMessages(null)
            executor.shutdownNow()
        }
        // Chain cleanup after the dismiss listener registered above.
        dialog.setOnDismissListener {
            cleanup.run()
            onDismiss()
        }
    }

    private fun addRow(
        context: Context,
        container: LinearLayout,
        label: String,
        value: String,
        density: Float,
        onSurface: Int,
        onSurfaceVar: Int
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (3 * density).toInt(), 0, (6 * density).toInt())
        }
        row.addView(TextView(context).apply {
            text = label
            setTextColor(onSurfaceVar)
            textSize = 12f
            SiliconTypeface.applyWeight(this, 500)
        })
        row.addView(TextView(context).apply {
            text = value
            setTextColor(onSurface)
            textSize = 14f
            SiliconTypeface.applyWeight(this, 400)
            setTextIsSelectable(true)
        })
        container.addView(row)
    }
}
