package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.R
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
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.concurrent.Executors

object TrackInfoXmlDialog {

    data class InfoSection(
        val title: String,
        val rows: List<Pair<String, String>>
    )

    private fun createAlertShell(
        context: Context,
        palette: XmlDialogPalette,
        title: String,
        positiveText: String,
        negativeText: String? = null,
        onPositive: (AlertDialog) -> Unit,
        onNegative: ((AlertDialog) -> Unit)? = null
    ): Triple<AlertDialog, MaxHeightScrollView, LinearLayout> {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(28f)
                setColor(palette.surfaceContainerHigh)
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        root.addView(TextView(context).apply {
            text = title
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_HeadlineSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 400, "headline-small", 400)
            setPadding(palette.dp(24), palette.dp(24), palette.dp(24), palette.dp(16))
        })

        val scroll = MaxHeightScrollView(context).apply {
            maxHeightPx = palette.dpf(460f)
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            scrollBarSize = palette.dp(6)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                verticalScrollbarThumbDrawable = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = palette.dpf(3f)
                    setColor(ColorUtils.setAlphaComponent(palette.primary, (0.68f * 255f).toInt()))
                }
                verticalScrollbarTrackDrawable = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = palette.dpf(3f)
                    setColor(ColorUtils.setAlphaComponent(palette.onSurfaceVariant, (0.14f * 255f).toInt()))
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = palette.dp(24)
                marginEnd = palette.dp(14)
            }
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, palette.dp(10), 0)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(container)
        root.addView(scroll)

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(root)
            .create()

        val textBtnCtx = ContextThemeWrapper(
            context,
            com.google.android.material.R.style.Widget_Material3_Button_TextButton
        )
        fun textButton(label: String, onClick: () -> Unit): MaterialButton =
            MaterialButton(textBtnCtx).apply {
                text = label
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(palette.primary)
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
                cornerRadius = palette.dp(20)
                insetTop = 0
                insetBottom = 0
                minHeight = palette.dp(40)
                minimumHeight = palette.dp(40)
                minWidth = 0
                minimumWidth = 0
                setPadding(palette.dp(12), 0, palette.dp(12), 0)
                stateListAnimator = null
                elevation = 0f
                setOnClickListener { onClick() }
            }

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(24), palette.dp(24), palette.dp(24), palette.dp(20))
        }
        if (negativeText != null) {
            footer.addView(textButton(negativeText) {
                if (onNegative != null) onNegative(dialog) else dialog.dismiss()
            })
        }
        val positiveBtn = textButton(positiveText) { onPositive(dialog) }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (negativeText != null) marginStart = palette.dp(8)
            }
        }
        footer.addView(positiveBtn)
        root.addView(footer)
        return Triple(dialog, scroll, container)
    }

    fun show(
        context: Context,
        sections: List<InfoSection>,
        title: String = "Track and decoder info"
    ) {
        val palette = XmlDialogPalette(context)
        val (dialog, _, container) = createAlertShell(
            context = context,
            palette = palette,
            title = title,
            positiveText = "Close",
            onPositive = { it.dismiss() }
        )

        var rowIndex = 0
        sections.forEachIndexed { sectionIndex, section ->
            if (section.rows.isEmpty()) return@forEachIndexed
            val header = sectionHeader(context, palette, section.title, isFirst = sectionIndex == 0)
            container.addView(header)
            section.rows.forEach { (label, value) ->
                addRow(context, palette, container, label, value, addTopGap = rowIndex > 0 && sectionIndex == 0 || rowIndex > 0)
                rowIndex++
            }
        }

        dialog.showAdaptiveFloating()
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
        val palette = XmlDialogPalette(context)
        val filename = file?.name ?: "No file loaded"
        val extension = file?.name?.let(::inferredPrimaryExtensionForName)?.uppercase() ?: "UNKNOWN"
        val decoderLabel = decoderName?.ifBlank { "Unknown" } ?: "Unknown"
        var renderedCopyText = ""

        fun collectRows(metadata: TrackInfoLiveMetadata): List<Pair<String, String>> {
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
            return buildList {
                add("Filename" to filename)
                add("Title" to title)
                add("Artist" to artist)
                if (metadata.composer.isNotBlank()) add("Composer" to metadata.composer)
                if (metadata.genre.isNotBlank()) add("Genre" to metadata.genre)
                if (metadata.album.isNotBlank()) add("Album" to metadata.album)
                if (metadata.year.isNotBlank()) add("Year" to metadata.year)
                if (metadata.date.isNotBlank()) add("Date" to metadata.date)
                if (metadata.copyrightText.isNotBlank()) add("Copyright" to metadata.copyrightText)
                if (metadata.comment.isNotBlank()) add("Comment" to metadata.comment)
                add("Format" to extension)
                add("Decoder" to decoderLabel)
                playbackSourceLabel?.takeIf { it.isNotBlank() }?.let { add("Playback source" to it) }
                add("File size" to if (fileSizeBytes > 0L) formatFileSize(fileSizeBytes) else "Unavailable")
                add("Sample rate chain" to sampleRateChain)
                add("Bitrate" to bitrateLabel)
                add("Length" to lengthLabel)
                add("Audio channels" to channelsLabel)
                add("Bit depth" to depthLabel)
                add("Audio backend" to metadata.audioBackendLabel.ifBlank { "(inactive)" })
                add("Path / URL" to (pathOrUrl?.ifBlank { "Unavailable" } ?: "Unavailable"))
                playlistTitle?.takeIf { it.isNotBlank() }?.let { add("Playlist" to it) }
                playlistFormatLabel?.takeIf { it.isNotBlank() }?.let { add("Playlist format" to it) }
                playlistCountLabel?.let { add("Playlist tracks" to it) }
                playlistPathOrUrl?.takeIf { it.isNotBlank() }?.let { add("Playlist path / URL" to it) }
            }
        }

        fun buildCopyText(metadata: TrackInfoLiveMetadata): String = buildString {
            collectRows(metadata).forEach { (label, value) ->
                append(label).append(": ").append(value).append('\n')
            }
            appendCoreTrackInfoCopyRows(
                builder = this,
                decoderName = decoderName,
                sampleRateHz = sampleRateHz,
                metadata = metadata
            )
        }

        val (dialog, scroll, container) = createAlertShell(
            context = context,
            palette = palette,
            title = "Track and decoder info",
            positiveText = "Copy all",
            negativeText = "Close",
            onPositive = {
                val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                manager?.setPrimaryClip(ClipData.newPlainText("Track and decoder info", renderedCopyText.trim()))
                Toast.makeText(context, "Copied track and decoder info", Toast.LENGTH_SHORT).show()
            },
            onNegative = { it.dismiss() }
        )

        fun render(metadata: TrackInfoLiveMetadata) {
            val savedScrollY = scroll.scrollY
            container.removeAllViews()
            collectRows(metadata).forEachIndexed { index, (label, value) ->
                addRow(context, palette, container, label, value, addTopGap = index > 0)
            }
            val coreSection = collectTrackInfoCoreSection(decoderName, sampleRateHz, metadata)
            if (coreSection != null) {
                container.addView(sectionHeader(context, palette, coreSection.title, isFirst = false))
                coreSection.rows.forEach { row ->
                    addRow(context, palette, container, row.label, row.value, addTopGap = true)
                }
            }
            scroll.post { scroll.scrollTo(0, savedScrollY) }
        }

        val initialMetadata = TrackInfoLiveMetadata()
        render(initialMetadata)
        renderedCopyText = buildCopyText(initialMetadata)

        val mainHandler = Handler(Looper.getMainLooper())
        val executor = Executors.newSingleThreadExecutor()
        var lastMetadata = initialMetadata
        var dismissed = false

        dialog.setOnDismissListener {
            dismissed = true
            mainHandler.removeCallbacksAndMessages(null)
            executor.shutdownNow()
            onDismiss()
        }
        dialog.showAdaptiveFloating()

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
                        renderedCopyText = buildCopyText(kept)
                        render(kept)
                    }
                    mainHandler.postDelayed({ poll() }, 500L)
                }
            }
        }
        poll()
    }

    private fun sectionHeader(
        context: Context,
        palette: XmlDialogPalette,
        title: String,
        isFirst: Boolean
    ): TextView = TextView(context).apply {
        text = title
        TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_TitleSmall)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(palette.primary)
        SiliconTypeface.applyWeight(this, 500, "title-small", 500)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            if (!isFirst) topMargin = palette.dp(14)
        }
    }

    private fun addRow(
        context: Context,
        palette: XmlDialogPalette,
        container: LinearLayout,
        label: String,
        value: String,
        addTopGap: Boolean
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (addTopGap) topMargin = palette.dp(8)
            }
        }
        row.addView(TextView(context).apply {
            text = label
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            setTextColor(palette.onSurfaceVariant)
            SiliconTypeface.applyWeight(this, 500)
        })
        row.addView(TextView(context).apply {
            text = value
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 400)
            setTextIsSelectable(true)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = palette.dp(2)
            }
        })
        container.addView(row)
    }
}
