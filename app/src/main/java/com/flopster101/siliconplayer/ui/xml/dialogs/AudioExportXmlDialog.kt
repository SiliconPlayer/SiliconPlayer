package com.flopster101.siliconplayer.ui.xml.dialogs

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.export.AudioExportCodec
import com.flopster101.siliconplayer.export.AudioExportCompletion
import com.flopster101.siliconplayer.export.AudioExportCompletionAction
import com.flopster101.siliconplayer.export.AudioExportContainer
import com.flopster101.siliconplayer.export.AudioExportDestinationConflict
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportExecutionState
import com.flopster101.siliconplayer.export.AudioExportFadePlacement
import com.flopster101.siliconplayer.export.AudioExportFfmpegMode
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportOutputMode
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.AudioExportRenderOptions
import com.flopster101.siliconplayer.export.AudioExportSampleFormat
import com.flopster101.siliconplayer.export.AudioExportUiRequest
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.VideoExportSettingsSource
import com.flopster101.siliconplayer.export.audioExportBitrates
import com.flopster101.siliconplayer.export.audioExportEstimatedRemainingSeconds
import com.flopster101.siliconplayer.export.defaultAudioExportBitrate
import com.flopster101.siliconplayer.export.defaultVideoExportFileName
import com.flopster101.siliconplayer.export.easyFfmpegOutputArguments
import com.flopster101.siliconplayer.export.exportDestinationRenamedFileName
import com.flopster101.siliconplayer.export.formatAudioExportBitrate
import com.flopster101.siliconplayer.export.formatAudioExportByteRate
import com.flopster101.siliconplayer.export.formatAudioExportSizeEstimate
import com.flopster101.siliconplayer.export.formatVideoExportBitrate
import com.flopster101.siliconplayer.export.formatVideoExportSizeEstimate
import com.flopster101.siliconplayer.export.isExportDestinationNameValid
import com.flopster101.siliconplayer.export.isVideoExportTriggerApplicable
import com.flopster101.siliconplayer.export.parseAudioExportTime
import com.flopster101.siliconplayer.export.suggestedAudioExportFileName
import com.flopster101.siliconplayer.export.suggestedVideoExportFileName
import com.flopster101.siliconplayer.export.supportedAudioExportContainers
import com.flopster101.siliconplayer.export.videoExportBitratePresetsBps
import com.flopster101.siliconplayer.export.videoExportResolutionPresets
import com.flopster101.siliconplayer.formatByteCount
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.isVisualizationModeSupported
import com.flopster101.siliconplayer.platform.AndroidAudioExportSession
import com.flopster101.siliconplayer.ui.dialogs.VideoExportTabState
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.util.Locale
import kotlin.math.roundToInt

internal class AudioExportXmlDialogController(
    private val activity: Activity,
    private val source: AudioExportDialogSource,
    private val session: AndroidAudioExportSession,
    private val onClosed: () -> Unit
) {
    private val context: Context = activity
    private val palette = XmlDialogPalette(context)
    private val stampMs = System.currentTimeMillis()
    private val supportedVisualizers = VisualizationMode.entries.filter {
        it != VisualizationMode.Off && isVisualizationModeSupported(it, source.decoderName)
    }
    private val videoTab: VideoExportTabState? =
        if (session.videoExportSupported) {
            VideoExportTabState(source, session, supportedVisualizers, stampMs)
        } else null

    private enum class Stage { NONE, FORM, PROGRESS, COMPLETION }

    private var stage = Stage.NONE
    private var closed = false
    private var startingExport = false
    private var formHandle: FloatingXmlDialogHandle? = null
    private var progressHandle: FloatingXmlDialogHandle? = null
    private var completionDialog: AlertDialog? = null
    private var conflictDialog: AlertDialog? = null

    private var outputMode = AudioExportOutputMode.Audio
    private var encoder = session.encoders.first()
    private var container = AudioExportContainer.M4a
    private var codec = AudioExportCodec.Aac
    private var sampleRateHz = 48_000
    private var bitrateBps = 256_000
    private var ffmpegMode = AudioExportFfmpegMode.Easy
    private var ffmpegArguments = "-c:a aac -b:a 256k"
    private var includeMetadata = true
    private var useActiveGain = true
    private var useActiveEffects = true
    private var customDuration = false
    private var durationSecondsText = "120"
    private var loopType = if (source.durationReliable) {
        AudioExportLoopType.Repeat
    } else {
        AudioExportLoopType.Duration
    }
    private var repeatMode = AudioExportRepeatMode.LoopPoint
    private var repeatCountText = "1"
    private var loopDurationText = formatTime(source.durationSeconds)
    private var fadeDurationMs = 0
    private var fadeCurve = EndFadeCurve.EaseOut
    private var fadePlacement = AudioExportFadePlacement.Tail

    private lateinit var outputModeToggle: ExportConnectedToggleControl<AudioExportOutputMode>
    private lateinit var audioContainer: LinearLayout
    private lateinit var videoContainer: LinearLayout
    private lateinit var audioEncoderDropdown: ExportDropdownControl<AudioExportEncoder>
    private lateinit var audioBinaryRow: ExportExternalBinaryRow
    private lateinit var ffmpegModeToggle: ExportConnectedToggleControl<AudioExportFfmpegMode>
    private lateinit var audioCodecDropdown: ExportDropdownControl<AudioExportCodec>
    private lateinit var audioContainerDropdown: ExportDropdownControl<AudioExportContainer>
    private lateinit var audioQualityDropdown: ExportDropdownControl<Int>
    private lateinit var sampleRateDropdown: ExportDropdownControl<Int>
    private lateinit var ffmpegArgumentsInput: ExportInputControl
    private lateinit var metadataSwitch: ExportSwitchRowControl
    private lateinit var audioTimingSection: ExportCollapsibleSection
    private lateinit var audioDurationDropdown: ExportDropdownControl<Boolean>
    private lateinit var audioLoopTypeDropdown: ExportDropdownControl<AudioExportLoopType>
    private lateinit var loopInput: ExportInputControl
    private lateinit var repeatModeDropdown: ExportDropdownControl<AudioExportRepeatMode>
    private lateinit var unreliableDurationWarning: TextView
    private lateinit var customDurationInput: ExportInputControl
    private lateinit var fadeDurationDropdown: ExportDropdownControl<Int>
    private lateinit var fadeCurveDropdown: ExportDropdownControl<EndFadeCurve>
    private lateinit var fadePlacementDropdown: ExportDropdownControl<AudioExportFadePlacement>
    private lateinit var audioProcessingSection: ExportCollapsibleSection
    private lateinit var gainSwitch: ExportSwitchRowControl
    private lateinit var effectsSwitch: ExportSwitchRowControl
    private lateinit var destinationCard: ExportDestinationCard
    private lateinit var sizeEstimateValue: TextView

    private var videoEncoderDropdown: ExportDropdownControl<AudioExportEncoder>? = null
    private var videoContainerDropdown: ExportDropdownControl<VideoExportContainer>? = null
    private var videoCodecDropdown: ExportDropdownControl<com.flopster101.siliconplayer.export.VideoExportEncoderOption>? = null
    private var videoBinaryRow: ExportExternalBinaryRow? = null
    private var videoResolutionDropdown: ExportDropdownControl<Int>? = null
    private var videoFpsDropdown: ExportDropdownControl<Int>? = null
    private var customResolutionRow: LinearLayout? = null
    private var videoWidthInput: ExportInputControl? = null
    private var videoHeightInput: ExportInputControl? = null
    private var videoBitrateDropdown: ExportDropdownControl<Int>? = null
    private var videoBitrateInput: ExportInputControl? = null
    private var visualizationSection: ExportCollapsibleSection? = null
    private var visualizerDropdown: ExportDropdownControl<VisualizationMode>? = null
    private var settingsSourceToggle: ExportConnectedToggleControl<VideoExportSettingsSource>? = null
    private var customVisualizerContainer: LinearLayout? = null
    private var rendererDropdown: ExportDropdownControl<Boolean>? = null
    private var antialiasDropdown: ExportDropdownControl<VisualizationChannelScopeAntialiasMethod>? = null
    private var triggerDropdown: ExportDropdownControl<VisualizationOscTriggerMode>? = null
    private var projectMNote: TextView? = null
    private var videoAudioSection: ExportCollapsibleSection? = null
    private var videoAudioCodecDropdown: ExportDropdownControl<VideoExportAudioCodec>? = null
    private var videoAudioQualityDropdown: ExportDropdownControl<Long>? = null
    private var videoMetadataSwitch: ExportSwitchRowControl? = null
    private var videoGainSwitch: ExportSwitchRowControl? = null
    private var videoEffectsSwitch: ExportSwitchRowControl? = null
    private var videoTimingSection: ExportCollapsibleSection? = null
    private var videoDurationDropdown: ExportDropdownControl<Boolean>? = null
    private var videoLoopTypeDropdown: ExportDropdownControl<AudioExportLoopType>? = null
    private var videoLoopInput: ExportInputControl? = null
    private var videoRepeatModeDropdown: ExportDropdownControl<AudioExportRepeatMode>? = null
    private var videoCustomDurationRow: LinearLayout? = null
    private var videoDurationInput: ExportInputControl? = null
    private var videoFrameCountValue: TextView? = null
    private var videoFadeDurationDropdown: ExportDropdownControl<Int>? = null
    private var videoFadeCurveDropdown: ExportDropdownControl<EndFadeCurve>? = null
    private var videoFadePlacementDropdown: ExportDropdownControl<AudioExportFadePlacement>? = null
    private var videoFadeVideoSwitch: ExportSwitchRowControl? = null

    private var progressStatus: TextView? = null
    private var progressIndicator: LinearProgressIndicator? = null
    private var progressDetails: LinearLayout? = null
    private var progressPercent: TextView? = null
    private var progressTime: TextView? = null
    private var progressElapsed: TextView? = null
    private var progressRemaining: TextView? = null
    private var progressSpeed: TextView? = null

    fun show() {
        if (session.executionState.running) {
            stage = Stage.PROGRESS
            showProgressDialog()
            return
        }
        val completion = session.executionState.completion
        if (completion != null) {
            stage = Stage.COMPLETION
            showCompletionDialog(completion)
            return
        }
        showFormDialog()
    }

    fun forceClose() = closeController()

    fun onStateChanged() {
        if (startingExport || closed || stage == Stage.NONE) return
        val state = session.executionState
        val completion = state.completion
        when {
            completion != null -> {
                if (stage != Stage.COMPLETION) {
                    dismissFormDialog()
                    dismissProgressDialog()
                    dismissConflictDialog()
                    stage = Stage.COMPLETION
                    showCompletionDialog(completion)
                }
            }
            state.running -> {
                if (stage != Stage.PROGRESS) {
                    dismissFormDialog()
                    dismissConflictDialog()
                    stage = Stage.PROGRESS
                    showProgressDialog()
                } else {
                    updateProgress(state)
                }
            }
            else -> when (stage) {
                Stage.PROGRESS -> closeController()
                Stage.COMPLETION -> closeController()
                Stage.FORM -> renderForm()
                else -> Unit
            }
        }
    }

    private fun dp(value: Int): Int = palette.dp(value)

    private fun addBlock(parent: LinearLayout, child: View, bottomDp: Int = 16) {
        parent.addView(
            child,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(bottomDp) }
        )
    }

    private fun addContentBlock(parent: LinearLayout, child: View, bottomDp: Int = 16) {
        parent.addView(
            child,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(bottomDp) }
        )
    }

    private fun showFormDialog() {
        stage = Stage.FORM
        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = "Export",
            confirmText = "Export audio",
            confirmIconRes = R.drawable.ic_file_download,
            dismissText = "Cancel",
            bodyMaxHeightDp = 560f,
            headerAction = createDialogFlatIconButton(
                context,
                palette,
                R.drawable.ic_close,
                "Close"
            ) { closeController() },
            onDismissClick = { closeController() },
            onConfirmClick = { onExportPressed() },
            onCancel = { closeController() }
        )
        formHandle = handle
        handle.confirmButton?.apply {
            backgroundTintList = ColorStateList.valueOf(palette.primary)
            setTextColor(palette.onPrimary)
            iconTint = ColorStateList.valueOf(palette.onPrimary)
        }
        styleExportDialog(handle, progress = false)
        val body = handle.bodyContainer
        buildForm(body)
        handle.dialog.showAdaptiveFloating()
        resetDestinationForCurrentMode()
        renderForm()
    }

    private fun styleExportDialog(handle: FloatingXmlDialogHandle, progress: Boolean) {
        (handle.dialogRoot?.background as? android.graphics.drawable.GradientDrawable)?.cornerRadius =
            palette.dpf(24f)
        handle.titleView?.let { title ->
            TextViewCompat.setTextAppearance(
                title,
                com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall
            )
            SiliconTypeface.applyWeight(title, 400)
        }
        handle.headerRow?.setPadding(dp(20), dp(12), dp(8), dp(8))
        if (progress) {
            handle.bodyContainer.setPadding(dp(20), dp(12), dp(20), dp(12))
        } else {
            handle.bodyContainer.setPadding(dp(16), 0, dp(16), dp(16))
        }
        handle.footerRow?.setPadding(dp(16), dp(8), dp(16), dp(16))
    }

    private fun buildForm(body: LinearLayout) {
        addBlock(body, buildExportSourceCard(context, palette, source), 16)

        addBlock(body, exportSectionLabel(context, palette, "Output"), 2)
        outputModeToggle = ExportConnectedToggleControl(
            context,
            palette,
            AudioExportOutputMode.entries,
            { it.label },
            { mode ->
                if (mode == AudioExportOutputMode.Audio) R.drawable.ic_music_note
                else R.drawable.ic_videocam
            }
        ) { selected ->
            outputMode = selected
            resetDestinationForCurrentMode()
            renderForm()
        }
        addBlock(body, outputModeToggle.view, 16)

        audioContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        addBlock(body, audioContainer, 0)
        buildAudioForm(audioContainer)

        videoContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        addBlock(body, videoContainer, 0)
        if (videoTab != null) buildVideoForm(videoContainer)

        addBlock(body, exportSectionLabel(context, palette, "Destination"), 2)
        destinationCard = ExportDestinationCard(context, palette) {
            session.chooseDestination(currentSuggestedFileName())
        }
        addBlock(body, destinationCard.view, 14)

        val sizeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sizeRow.addView(
            exportTextView(
                context,
                palette,
                "Estimated size",
                com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
                palette.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        sizeEstimateValue = exportTextView(
            context,
            palette,
            "",
            com.google.android.material.R.style.TextAppearance_Material3_LabelLarge,
            palette.onSurface
        )
        sizeRow.addView(sizeEstimateValue)
        addBlock(body, sizeRow, 4)
    }

    private fun buildAudioForm(parent: LinearLayout) {
        audioEncoderDropdown = ExportDropdownControl<AudioExportEncoder>(
            context,
            "Encoder",
            palette,
            { it.label }
        ) { selected ->
            encoder = selected
            if (selected == AudioExportEncoder.MediaCodec) {
                codec = session.supportedMediaCodecs.minByOrNull { it.ordinal } ?: AudioExportCodec.Aac
            }
            container = audioContainersFor(codec).firstOrNull() ?: AudioExportContainer.M4a
            bitrateBps = defaultAudioExportBitrate(codec) ?: 256_000
            if (codec == AudioExportCodec.AmrNb) sampleRateHz = 8_000
            if (codec == AudioExportCodec.Opus) sampleRateHz = 48_000
            renderForm()
        }
        addContentBlock(parent, audioEncoderDropdown.view)

        audioBinaryRow = ExportExternalBinaryRow(context, palette) {
            session.chooseExternalBinary()
        }
        addContentBlock(parent, audioBinaryRow.view)

        ffmpegModeToggle = ExportConnectedToggleControl(
            context,
            palette,
            AudioExportFfmpegMode.entries,
            { it.label }
        ) { selected ->
            ffmpegMode = selected
            renderForm()
        }
        addContentBlock(parent, ffmpegModeToggle.view)

        audioCodecDropdown = ExportDropdownControl<AudioExportCodec>(
            context,
            "Codec",
            palette,
            { it.label }
        ) { selected ->
            codec = selected
            container = audioContainersFor(selected).firstOrNull() ?: AudioExportContainer.M4a
            bitrateBps = defaultAudioExportBitrate(selected) ?: 256_000
            if (selected == AudioExportCodec.AmrNb) sampleRateHz = 8_000
            if (selected == AudioExportCodec.Opus) sampleRateHz = 48_000
            renderForm()
        }
        audioContainerDropdown = ExportDropdownControl<AudioExportContainer>(
            context,
            "Container",
            palette,
            { it.label }
        ) { selected ->
            container = selected
            renderForm()
        }
        addContentBlock(
            parent,
            exportFieldRow(context, audioCodecDropdown.view to 1f, audioContainerDropdown.view to 1f)
        )

        audioQualityDropdown = ExportDropdownControl<Int>(
            context,
            "Quality",
            palette,
            { formatAudioExportBitrate(it) }
        ) { selected ->
            bitrateBps = selected
            renderForm()
        }
        sampleRateDropdown = ExportDropdownControl<Int>(
            context,
            "Sample rate",
            palette,
            { "${it / 1000.0} kHz".replace(".0 ", " ") }
        ) { selected ->
            sampleRateHz = selected
            renderForm()
        }
        addContentBlock(
            parent,
            exportFieldRow(context, audioQualityDropdown.view to 1f, sampleRateDropdown.view to 1f)
        )

        ffmpegArgumentsInput = ExportInputControl(
            context,
            "Output arguments",
            palette,
            { true }
        ) { value ->
            ffmpegArguments = value
        }
        addContentBlock(parent, ffmpegArgumentsInput.view)

        metadataSwitch = ExportSwitchRowControl(
            context,
            palette,
            "Include metadata",
            "Title, artist, album, and other decoder tags"
        ) { checked ->
            includeMetadata = checked
            renderForm()
        }
        addContentBlock(parent, metadataSwitch.view)

        audioTimingSection = ExportCollapsibleSection(context, palette, "Timing and fades")
        addContentBlock(parent, audioTimingSection.view)
        buildAudioTimingSection(audioTimingSection.content)

        audioProcessingSection = ExportCollapsibleSection(context, palette, "Audio processing")
        addContentBlock(parent, audioProcessingSection.view)
        gainSwitch = ExportSwitchRowControl(context, palette, "Use active gain") { checked ->
            useActiveGain = checked
            renderForm()
        }
        effectsSwitch = ExportSwitchRowControl(context, palette, "Use active effects") { checked ->
            useActiveEffects = checked
            renderForm()
        }
        audioProcessingSection.addContent(gainSwitch.view)
        audioProcessingSection.addContent(effectsSwitch.view)
    }

    private fun buildAudioTimingSection(content: LinearLayout) {
        audioDurationDropdown = ExportDropdownControl<Boolean>(
            context,
            "Duration",
            palette,
            { if (it) "Custom" else "Full track" }
        ) { selected ->
            customDuration = selected
            renderForm()
        }
        audioLoopTypeDropdown = ExportDropdownControl<AudioExportLoopType>(
            context,
            "Loop type",
            palette,
            { it.label }
        ) { selected ->
            loopType = selected
            renderForm()
        }
        content.addView(
            exportFieldRow(
                context,
                audioDurationDropdown.view to 1f,
                audioLoopTypeDropdown.view to 1f
            ),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(12) }
        )

        loopInput = ExportInputControl(
            context,
            "Repeats",
            palette,
            { raw ->
                if (loopType == AudioExportLoopType.Repeat) raw.all(Char::isDigit)
                else raw.all { it.isDigit() || it == ':' || it == '.' }
            }
        ) { value ->
            if (loopType == AudioExportLoopType.Repeat) repeatCountText = value
            else loopDurationText = value
            renderForm()
        }
        repeatModeDropdown = ExportDropdownControl<AudioExportRepeatMode>(
            context,
            "Repeat mode",
            palette,
            { it.label }
        ) { selected ->
            repeatMode = selected
            renderForm()
        }
        content.addView(
            exportFieldRow(context, loopInput.view to 1f, repeatModeDropdown.view to 1f),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(12) }
        )

        unreliableDurationWarning = exportTextView(
            context,
            palette,
            "This decoder does not report a track length, so repeat passes may not line up with the track.",
            com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
            palette.onSurfaceVariant
        )
        content.addView(
            unreliableDurationWarning,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(12) }
        )

        customDurationInput = ExportInputControl(
            context,
            "Duration in seconds",
            palette,
            { true }
        ) { value ->
            durationSecondsText = value
            renderForm()
        }
        content.addView(
            customDurationInput.view,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(12) }
        )

        fadeDurationDropdown = ExportDropdownControl<Int>(
            context,
            "End fade",
            palette,
            { if (it == 0) "None" else "${it / 1000} seconds" }
        ) { selected ->
            fadeDurationMs = selected
            renderForm()
        }
        fadeCurveDropdown = ExportDropdownControl<EndFadeCurve>(
            context,
            "Fade curve",
            palette,
            { it.label }
        ) { selected ->
            fadeCurve = selected
            renderForm()
        }
        content.addView(
            exportFieldRow(
                context,
                fadeDurationDropdown.view to 1f,
                fadeCurveDropdown.view to 1f
            ),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(12) }
        )
        fadePlacementDropdown = ExportDropdownControl<AudioExportFadePlacement>(
            context,
            "Fade placement",
            palette,
            { it.label }
        ) { selected ->
            fadePlacement = selected
            renderForm()
        }
        content.addView(
            fadePlacementDropdown.view,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(0) }
        )
    }

    private fun buildVideoForm(parent: LinearLayout) {
        val tab = videoTab ?: return
        addContentBlock(parent, exportSectionLabel(context, palette, "Video"))

        val videoEncoder = ExportDropdownControl<AudioExportEncoder>(
            context,
            "Encoder",
            palette,
            { it.label }
        ) { selected ->
            tab.changeEncoder(selected)
            renderForm()
        }
        val videoContainer = ExportDropdownControl<VideoExportContainer>(
            context,
            "Container",
            palette,
            { it.label }
        ) { selected ->
            tab.changeContainer(selected)
            renderForm()
        }
        videoEncoderDropdown = videoEncoder
        videoContainerDropdown = videoContainer
        addContentBlock(
            parent,
            exportFieldRow(context, videoEncoder.view to 1f, videoContainer.view to 1f)
        )

        val videoCodec = ExportDropdownControl<com.flopster101.siliconplayer.export.VideoExportEncoderOption>(
            context,
            "Video codec",
            palette,
            { it.label }
        ) { selected ->
            tab.videoEncoder = selected
            renderForm()
        }
        videoCodecDropdown = videoCodec
        addContentBlock(parent, videoCodec.view)

        val videoBinary = ExportExternalBinaryRow(context, palette) {
            session.chooseExternalBinary()
        }
        videoBinaryRow = videoBinary
        addContentBlock(parent, videoBinary.view)

        val resolution = ExportDropdownControl<Int>(
            context,
            "Resolution",
            palette,
            { index ->
                videoExportResolutionPresets.getOrNull(index)
                    ?.let { (width, height) -> "$width × $height" }
                    ?: "Custom…"
            }
        ) { selected ->
            if (selected < 0) {
                tab.customResolution = true
            } else {
                tab.customResolution = false
                tab.resolutionPresetIndex = selected
            }
            renderForm()
        }
        val fps = ExportDropdownControl<Int>(
            context,
            "Frame rate",
            palette,
            { "$it fps" }
        ) { selected ->
            tab.fps = selected
            renderForm()
        }
        videoResolutionDropdown = resolution
        videoFpsDropdown = fps
        addContentBlock(
            parent,
            exportFieldRow(context, resolution.view to 1f, fps.view to 1f)
        )

        val widthInput = ExportInputControl(
            context,
            "Width",
            palette,
            { it.all(Char::isDigit) }
        ) { value ->
            tab.widthText = value
            renderForm()
        }
        val heightInput = ExportInputControl(
            context,
            "Height",
            palette,
            { it.all(Char::isDigit) }
        ) { value ->
            tab.heightText = value
            renderForm()
        }
        videoWidthInput = widthInput
        videoHeightInput = heightInput
        customResolutionRow = exportFieldRow(context, widthInput.view to 1f, heightInput.view to 1f)
        addContentBlock(parent, customResolutionRow!!)

        val bitrate = ExportDropdownControl<Int>(
            context,
            "Video quality",
            palette,
            { index ->
                videoExportBitratePresetsBps.getOrNull(index)
                    ?.let(::formatVideoExportBitrate)
                    ?: "Custom…"
            }
        ) { selected ->
            if (selected < 0) {
                tab.customBitrate = true
            } else {
                tab.customBitrate = false
                tab.bitratePresetIndex = selected
            }
            renderForm()
        }
        val bitrateInput = ExportInputControl(
            context,
            "Bitrate",
            palette,
            { true }
        ) { value ->
            tab.bitrateText = value
            renderForm()
        }
        videoBitrateDropdown = bitrate
        videoBitrateInput = bitrateInput
        addContentBlock(
            parent,
            exportFieldRow(context, bitrate.view to 1f, bitrateInput.view to 1f)
        )

        val visualization = ExportCollapsibleSection(context, palette, "Visualization")
        visualizationSection = visualization
        addContentBlock(parent, visualization.view)
        val visualizer = ExportDropdownControl<VisualizationMode>(
            context,
            "Visualizer",
            palette,
            { it.label }
        ) { selected ->
            tab.visualizer = selected
            renderForm()
        }
        visualizerDropdown = visualizer
        visualization.addContent(visualizer.view)
        val settingsSource = ExportConnectedToggleControl(
            context,
            palette,
            VideoExportSettingsSource.entries,
            { it.label }
        ) { selected ->
            tab.settingsSource = selected
            renderForm()
        }
        settingsSourceToggle = settingsSource
        visualization.addContent(settingsSource.view)

        val customContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        customVisualizerContainer = customContainer
        visualization.addContent(customContainer)
        val renderer = ExportDropdownControl<Boolean>(
            context,
            "Renderer",
            palette,
            { if (it) "Vulkan" else "OpenGL" }
        ) { selected ->
            tab.preferVulkan = selected
            renderForm()
        }
        rendererDropdown = renderer
        val antialias = ExportDropdownControl<VisualizationChannelScopeAntialiasMethod>(
            context,
            "Antialiasing",
            palette,
            { it.label }
        ) { selected ->
            tab.antialiasMethod = selected
            renderForm()
        }
        antialiasDropdown = antialias
        addContentBlock(
            customContainer,
            exportFieldRow(context, renderer.view to 1f, antialias.view to 1f)
        )
        val trigger = ExportDropdownControl<VisualizationOscTriggerMode>(
            context,
            "Scope trigger",
            palette,
            { it.label }
        ) { selected ->
            tab.triggerMode = selected
            renderForm()
        }
        triggerDropdown = trigger
        addContentBlock(customContainer, trigger.view)
        val note = exportTextView(
            context,
            palette,
            "projectM renders on OpenGL only.",
            com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
            palette.onSurfaceVariant
        )
        projectMNote = note
        addContentBlock(customContainer, note, 0)

        val audioSection = ExportCollapsibleSection(context, palette, "Audio")
        videoAudioSection = audioSection
        addContentBlock(parent, audioSection.view)
        val audioCodec = ExportDropdownControl<VideoExportAudioCodec>(
            context,
            "Audio codec",
            palette,
            { it.label }
        ) { selected ->
            tab.audioCodec = selected
            if (selected == VideoExportAudioCodec.Aac) tab.audioBitrateBps = 192_000
            renderForm()
        }
        videoAudioCodecDropdown = audioCodec
        val audioQuality = ExportDropdownControl<Long>(
            context,
            "Quality",
            palette,
            { formatVideoExportBitrate(it) }
        ) { selected ->
            tab.audioBitrateBps = selected.toInt()
            renderForm()
        }
        videoAudioQualityDropdown = audioQuality
        audioSection.addContent(
            exportFieldRow(context, audioCodec.view to 1f, audioQuality.view to 1f)
        )
        val videoMetadata = ExportSwitchRowControl(
            context,
            palette,
            "Include metadata",
            "Title, artist, album, and other decoder tags"
        ) { checked ->
            tab.includeMetadata = checked
            renderForm()
        }
        videoMetadataSwitch = videoMetadata
        audioSection.addContent(videoMetadata.view)
        val videoGain = ExportSwitchRowControl(context, palette, "Use active gain") { checked ->
            tab.useActiveGain = checked
            renderForm()
        }
        videoGainSwitch = videoGain
        audioSection.addContent(videoGain.view)
        val videoEffects = ExportSwitchRowControl(context, palette, "Use active effects") { checked ->
            tab.useActiveEffects = checked
            renderForm()
        }
        videoEffectsSwitch = videoEffects
        audioSection.addContent(videoEffects.view)

        val timing = ExportCollapsibleSection(context, palette, "Timing and fades")
        videoTimingSection = timing
        addContentBlock(parent, timing.view)
        val duration = ExportDropdownControl<Boolean>(
            context,
            "Duration",
            palette,
            { if (it) "Custom…" else "Full track" }
        ) { selected ->
            tab.customDuration = selected
            renderForm()
        }
        videoDurationDropdown = duration
        val loop = ExportDropdownControl<AudioExportLoopType>(
            context,
            "Loop type",
            palette,
            { it.label }
        ) { selected ->
            tab.loopType = selected
            renderForm()
        }
        videoLoopTypeDropdown = loop
        timing.addContent(exportFieldRow(context, duration.view to 1f, loop.view to 1f))
        val loopInput = ExportInputControl(
            context,
            "Repeats",
            palette,
            { raw ->
                if (tab.loopType == AudioExportLoopType.Repeat) raw.all(Char::isDigit)
                else raw.all { it.isDigit() || it == '.' }
            }
        ) { value ->
            if (tab.loopType == AudioExportLoopType.Repeat) tab.repeatCountText = value
            else tab.loopDurationText = value
            renderForm()
        }
        videoLoopInput = loopInput
        val videoRepeatMode = ExportDropdownControl<AudioExportRepeatMode>(
            context,
            "Repeat mode",
            palette,
            { it.label }
        ) { selected ->
            tab.repeatMode = selected
            renderForm()
        }
        videoRepeatModeDropdown = videoRepeatMode
        timing.addContent(
            exportFieldRow(context, loopInput.view to 1f, videoRepeatMode.view to 1f)
        )
        val durationInputControl = ExportInputControl(
            context,
            "Duration in seconds",
            palette,
            { true }
        ) { value ->
            tab.durationText = value
            renderForm()
        }
        videoDurationInput = durationInputControl
        val frameCountColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        frameCountColumn.addView(exportLabel(context, palette, "Frame count"))
        val frameCountValue = exportTextView(
            context,
            palette,
            "",
            com.google.android.material.R.style.TextAppearance_Material3_BodyLarge,
            palette.onSurface
        ).apply { SiliconTypeface.applyWeight(this, 500) }
        videoFrameCountValue = frameCountValue
        frameCountColumn.addView(frameCountValue)
        val customDurationRow = exportFieldRow(
            context,
            durationInputControl.view to 1f,
            frameCountColumn to 1f
        )
        videoCustomDurationRow = customDurationRow
        timing.addContent(customDurationRow)
        val fade = ExportDropdownControl<Int>(
            context,
            "End fade",
            palette,
            { if (it == 0) "None" else "${it / 1000} seconds" }
        ) { selected ->
            tab.fadeDurationMs = selected
            renderForm()
        }
        videoFadeDurationDropdown = fade
        val curve = ExportDropdownControl<EndFadeCurve>(
            context,
            "Fade curve",
            palette,
            { it.label }
        ) { selected ->
            tab.fadeCurve = selected
            renderForm()
        }
        videoFadeCurveDropdown = curve
        timing.addContent(exportFieldRow(context, fade.view to 1f, curve.view to 1f))
        val placement = ExportDropdownControl<AudioExportFadePlacement>(
            context,
            "Fade placement",
            palette,
            { it.label }
        ) { selected ->
            tab.fadePlacement = selected
            renderForm()
        }
        videoFadePlacementDropdown = placement
        timing.addContent(placement.view)
        val fadeVideo = ExportSwitchRowControl(
            context,
            palette,
            "Fade video with audio"
        ) { checked ->
            tab.fadeVideo = checked
            renderForm()
        }
        videoFadeVideoSwitch = fadeVideo
        timing.addContent(fadeVideo.view)
    }

    private fun audioContainersFor(choice: AudioExportCodec): List<AudioExportContainer> =
        supportedAudioExportContainers(choice, encoder).filter {
            it != AudioExportContainer.WebM ||
                encoder != AudioExportEncoder.MediaCodec ||
                session.mediaCodecSupportsWebM
        }

    private fun sampleRatesFor(choice: AudioExportCodec): List<Int> = when (choice) {
        AudioExportCodec.AmrNb -> listOf(8_000)
        AudioExportCodec.Opus -> listOf(48_000)
        else -> listOf(44_100, 48_000, 96_000)
    }

    private fun suggestedFileNameForMode(): String = if (outputMode == AudioExportOutputMode.Video) {
        videoTab?.let {
            defaultVideoExportFileName(source.title, it.visualizer, it.container, stampMs)
        } ?: suggestedVideoExportFileName(source.title)
    } else {
        suggestedAudioExportFileName(source.title, container)
    }

    private fun currentSuggestedFileName(): String = suggestedFileNameForMode()

    private fun resetDestinationForCurrentMode() {
        session.resetDestination(suggestedFileNameForMode())
    }

    private fun audioDurationCap(): Double? =
        if (customDuration) durationSecondsText.toDoubleOrNull() else null

    private fun audioPlannedSeconds(): Double {
        val loopDuration = parseAudioExportTime(loopDurationText)
        return if (loopType == AudioExportLoopType.Duration) {
            loopDuration ?: source.durationSeconds
        } else {
            val cap = audioDurationCap()
            (cap ?: source.durationSeconds) * (repeatCountText.toIntOrNull() ?: 1)
        }
    }

    private fun audioTimingSummary(): String {
        val planned = audioPlannedSeconds()
        val fadeExtensionSeconds = if (fadePlacement == AudioExportFadePlacement.NextLoop) {
            fadeDurationMs / 1_000.0
        } else 0.0
        return buildString {
            append(formatTime(planned))
            if (fadeDurationMs == 0) {
                append(" · no fade")
            } else if (fadeExtensionSeconds > 0.0) {
                append(" + ${fadeDurationMs / 1000} s fade")
            } else {
                append(" · ${fadeDurationMs / 1000} s fade")
            }
        }
    }

    private fun renderForm() {
        val handle = formHandle ?: return
        if (!::audioEncoderDropdown.isInitialized) return
        outputModeToggle.update(outputMode) { it != AudioExportOutputMode.Video || session.videoExportSupported }
        audioContainer.isVisible = outputMode == AudioExportOutputMode.Audio
        videoContainer.isVisible =
            outputMode == AudioExportOutputMode.Video && videoTab != null

        val usesFfmpeg = encoder != AudioExportEncoder.MediaCodec
        val isLossless = codec == AudioExportCodec.Flac || codec == AudioExportCodec.Pcm24
        val containers = audioContainersFor(codec)
        if (container !in containers && containers.isNotEmpty()) {
            container = containers.first()
        }
        audioEncoderDropdown.update(session.encoders, encoder)
        audioBinaryRow.view.isVisible = encoder == AudioExportEncoder.ExternalFfmpeg
        audioBinaryRow.update(session.externalBinaryLabel)
        ffmpegModeToggle.view.isVisible = usesFfmpeg
        ffmpegModeToggle.update(ffmpegMode)
        audioCodecDropdown.update(
            if (usesFfmpeg) AudioExportCodec.entries
            else session.supportedMediaCodecs.sortedBy { it.ordinal },
            codec
        )
        audioContainerDropdown.update(containers, container)
        audioQualityDropdown.update(
            audioExportBitrates(codec),
            bitrateBps,
            visible = !isLossless
        )
        sampleRateDropdown.update(sampleRatesFor(codec), sampleRateHz)
        ffmpegArgumentsInput.update(
            ffmpegArguments,
            visible = usesFfmpeg && ffmpegMode == AudioExportFfmpegMode.Advanced
        )
        metadataSwitch.update(
            checked = includeMetadata,
            enabled = container != AudioExportContainer.Amr,
            subtitleText = if (container == AudioExportContainer.Amr) {
                "Raw AMR does not support metadata"
            } else {
                "Title, artist, album, and other decoder tags"
            }
        )

        val durationCap = audioDurationCap()
        val invalidDuration = customDuration && (durationCap == null || durationCap <= 0.0)
        val repeatCount = repeatCountText.toIntOrNull()
        val invalidRepeat = loopType == AudioExportLoopType.Repeat &&
            (repeatCount == null || repeatCount <= 0)
        val loopDuration = parseAudioExportTime(loopDurationText)
        val invalidLoopDuration = loopType == AudioExportLoopType.Duration &&
            (loopDuration == null || loopDuration <= 0.0)

        audioTimingSection.updateSummary(audioTimingSummary())
        audioDurationDropdown.update(listOf(false, true), customDuration)
        audioLoopTypeDropdown.update(AudioExportLoopType.entries, loopType)
        loopInput.setLabel(if (loopType == AudioExportLoopType.Repeat) "Repeats" else "Loop duration")
        loopInput.update(
            if (loopType == AudioExportLoopType.Repeat) repeatCountText else loopDurationText,
            error = invalidRepeat || invalidLoopDuration
        )
        repeatModeDropdown.update(AudioExportRepeatMode.entries, repeatMode)
        unreliableDurationWarning.isVisible =
            loopType == AudioExportLoopType.Repeat && !source.durationReliable
        customDurationInput.update(
            durationSecondsText,
            error = invalidDuration,
            visible = customDuration
        )
        fadeDurationDropdown.update(listOf(0, 3_000, 5_000, 10_000), fadeDurationMs)
        fadeCurveDropdown.update(EndFadeCurve.entries, fadeCurve, enabled = fadeDurationMs > 0)
        fadePlacementDropdown.update(
            AudioExportFadePlacement.entries,
            fadePlacement,
            visible = fadeDurationMs > 0
        )
        audioProcessingSection.updateSummary(
            "Gain ${if (useActiveGain) "on" else "off"} · effects ${if (useActiveEffects) "on" else "off"}"
        )
        gainSwitch.update(useActiveGain)
        effectsSwitch.update(useActiveEffects)

        renderVideoForm()

        destinationCard.update(
            labelText = session.destinationLabel ?: currentSuggestedFileName(),
            descriptionText = if (session.destinationLocation == null) {
                "Choose destination"
            } else {
                session.destinationDescription ?: session.destinationLocation.orEmpty()
            }
        )

        val estimated = if (outputMode == AudioExportOutputMode.Video) {
            videoTab?.let { runCatching { it.sizeEstimate }.getOrNull() } ?: "—"
        } else {
            val fadeExtensionSeconds = if (fadePlacement == AudioExportFadePlacement.NextLoop) {
                fadeDurationMs / 1_000.0
            } else 0.0
            runCatching {
                formatAudioExportSizeEstimate(
                    durationSeconds = audioPlannedSeconds() + fadeExtensionSeconds,
                    container = container,
                    codec = codec,
                    sampleRateHz = sampleRateHz,
                    bitrateBps = bitrateBps
                )
            }.getOrNull() ?: "—"
        }
        sizeEstimateValue.text = estimated

        val audioCanExport = session.destinationLocation != null &&
            !(encoder == AudioExportEncoder.ExternalFfmpeg && session.externalBinaryLocation == null) &&
            !invalidDuration && !invalidRepeat && !invalidLoopDuration &&
            (encoder != AudioExportEncoder.MediaCodec || codec in session.supportedMediaCodecs) &&
            container in containers
        val canExportNow = if (outputMode == AudioExportOutputMode.Video) {
            val tab = videoTab
            tab != null && session.destinationLocation != null &&
                runCatching { tab.canExport }.getOrDefault(false)
        } else {
            audioCanExport
        }
        handle.confirmButton?.let { button ->
            button.text = if (outputMode == AudioExportOutputMode.Video) "Export video" else "Export audio"
            button.isEnabled = canExportNow
            button.alpha = if (canExportNow) 1f else 0.38f
        }
    }

    private fun renderVideoForm() {
        val tab = videoTab ?: return
        if (!::videoContainer.isInitialized || videoEncoderDropdown == null) return
        val videoEncoder = videoEncoderDropdown ?: return
        val videoContainerControl = videoContainerDropdown ?: return
        val videoCodec = videoCodecDropdown ?: return
        videoEncoder.update(session.encoders, tab.encoder)
        videoContainerControl.update(tab.containers, tab.container)
        videoCodec.update(
            tab.videoEncoders.ifEmpty { listOf(tab.videoEncoder) },
            tab.videoEncoder
        )
        videoBinaryRow?.let { row ->
            row.view.isVisible = tab.encoder == AudioExportEncoder.ExternalFfmpeg
            row.update(session.externalBinaryLabel)
        }
        val resolutionIndices = videoExportResolutionPresets.indices.toList() + (-1)
        videoResolutionDropdown?.update(
            resolutionIndices,
            if (tab.customResolution) -1 else tab.resolutionPresetIndex
        )
        videoFpsDropdown?.update(listOf(24, 30, 60, 120), tab.fps)
        customResolutionRow?.isVisible = tab.customResolution
        videoWidthInput?.update(
            tab.widthText,
            error = tab.invalidResolution,
            visible = tab.customResolution
        )
        videoHeightInput?.update(
            tab.heightText,
            error = tab.invalidResolution,
            visible = tab.customResolution
        )
        val bitrateIndices = videoExportBitratePresetsBps.indices.toList() + (-1)
        videoBitrateDropdown?.update(
            bitrateIndices,
            if (tab.customBitrate) -1 else tab.bitratePresetIndex
        )
        videoBitrateInput?.update(
            tab.bitrateText,
            error = tab.invalidBitrate,
            visible = tab.customBitrate
        )

        visualizationSection?.updateSummary(tab.visualizationSummary)
        visualizerDropdown?.update(supportedVisualizers, tab.visualizer)
        settingsSourceToggle?.update(tab.settingsSource)
        val custom = tab.settingsSource == VideoExportSettingsSource.Custom
        customVisualizerContainer?.isVisible = custom
        rendererDropdown?.update(
            listOf(true, false),
            tab.preferVulkan,
            enabled = tab.visualizer != VisualizationMode.ProjectM
        )
        antialiasDropdown?.update(
            VisualizationChannelScopeAntialiasMethod.entries,
            tab.antialiasMethod,
            visible = tab.visualizer == VisualizationMode.ChannelScope
        )
        triggerDropdown?.update(
            VisualizationOscTriggerMode.entries,
            tab.triggerMode,
            visible = isVideoExportTriggerApplicable(tab.visualizer)
        )
        projectMNote?.isVisible = tab.visualizer == VisualizationMode.ProjectM

        videoAudioSection?.updateSummary(tab.audioTrackSummary)
        videoAudioCodecDropdown?.update(tab.videoAudioCodecs, tab.audioCodec)
        videoAudioQualityDropdown?.update(
            listOf(128_000L, 192_000L, 256_000L, 320_000L),
            tab.audioBitrateBps.toLong(),
            visible = tab.audioCodec != VideoExportAudioCodec.Flac
        )
        videoMetadataSwitch?.update(tab.includeMetadata)
        videoGainSwitch?.update(tab.useActiveGain)
        videoEffectsSwitch?.update(tab.useActiveEffects)

        videoTimingSection?.updateSummary(tab.timingSummary)
        videoDurationDropdown?.update(listOf(false, true), tab.customDuration)
        videoLoopTypeDropdown?.update(AudioExportLoopType.entries, tab.loopType)
        videoLoopInput?.setLabel(
            if (tab.loopType == AudioExportLoopType.Repeat) "Repeats" else "Loop duration in seconds"
        )
        videoLoopInput?.update(
            if (tab.loopType == AudioExportLoopType.Repeat) tab.repeatCountText else tab.loopDurationText,
            error = tab.invalidRepeat || tab.invalidLoopDuration
        )
        videoRepeatModeDropdown?.update(AudioExportRepeatMode.entries, tab.repeatMode)
        videoCustomDurationRow?.isVisible = tab.customDuration
        videoDurationInput?.update(
            tab.durationText,
            error = tab.invalidDuration,
            visible = tab.customDuration
        )
        videoFrameCountValue?.text = runCatching { tab.frameCount.toString() }.getOrElse { "—" }
        videoFadeDurationDropdown?.update(listOf(0, 3_000, 5_000, 10_000), tab.fadeDurationMs)
        videoFadeCurveDropdown?.update(EndFadeCurve.entries, tab.fadeCurve, enabled = tab.fadeDurationMs > 0)
        videoFadePlacementDropdown?.update(
            AudioExportFadePlacement.entries,
            tab.fadePlacement,
            visible = tab.fadeDurationMs > 0
        )
        videoFadeVideoSwitch?.update(
            tab.fadeVideo,
            visible = tab.fadeDurationMs > 0
        )
    }

    private fun onExportPressed() {
        val conflict = session.destinationConflict()
        if (conflict != null) {
            showConflictDialog(conflict)
        } else {
            startExportNow(overwrite = false, renamedName = null)
        }
    }

    private fun startExportNow(overwrite: Boolean, renamedName: String?) {
        val destination = session.destinationLocation ?: return
        startingExport = true
        if (outputMode == AudioExportOutputMode.Video) {
            val tab = videoTab
            if (tab != null) {
                session.startVideoExport(tab.buildRequest(destination, overwrite, renamedName))
            }
        } else {
            val isLossless = codec == AudioExportCodec.Flac || codec == AudioExportCodec.Pcm24
            val repeatCount = repeatCountText.toIntOrNull()
            val loopDuration = parseAudioExportTime(loopDurationText)
            session.startExport(
                AudioExportUiRequest(
                    source = source,
                    encoder = encoder,
                    container = container,
                    codec = codec,
                    bitrateBps = bitrateBps.takeUnless { isLossless },
                    ffmpegMode = ffmpegMode,
                    ffmpegArguments = if (encoder == AudioExportEncoder.MediaCodec) {
                        ""
                    } else if (ffmpegMode == AudioExportFfmpegMode.Advanced) {
                        ffmpegArguments
                    } else {
                        easyFfmpegOutputArguments(codec, bitrateBps.takeUnless { isLossless })
                            .joinToString(" ")
                    },
                    externalBinaryLocation = session.externalBinaryLocation,
                    destinationLocation = destination,
                    overwriteExisting = overwrite,
                    destinationName = renamedName,
                    includeMetadata = includeMetadata && container != AudioExportContainer.Amr,
                    loopType = loopType,
                    repeatMode = repeatMode,
                    repeatCount = if (loopType == AudioExportLoopType.Repeat) {
                        repeatCount ?: 1
                    } else 1,
                    loopDurationSeconds = if (loopType == AudioExportLoopType.Duration) {
                        loopDuration
                    } else null,
                    renderOptions = AudioExportRenderOptions(
                        sampleRateHz = sampleRateHz,
                        sampleFormat = AudioExportSampleFormat.Pcm24,
                        durationCapSeconds = audioDurationCap(),
                        endFadeDurationMs = fadeDurationMs,
                        endFadeCurve = fadeCurve,
                        endFadePlacement = fadePlacement,
                        useActiveGain = useActiveGain,
                        useActiveEffects = useActiveEffects
                    )
                )
            )
        }
        startingExport = false
        if (session.executionState.running) {
            dismissFormDialog()
            stage = Stage.PROGRESS
            showProgressDialog()
        } else {
            renderForm()
        }
    }

    private fun showConflictDialog(conflict: AudioExportDestinationConflict) {
        if (conflictDialog != null) return
        val renameEnabled = conflict.renameAvailable
        var overwrite: Boolean? = null
        var renameText = exportDestinationRenamedFileName(conflict.fileName) ?: conflict.fileName
        var confirmButton: MaterialButton? = null
        fun updateConfirm() {
            val renameValid = renameEnabled && isExportDestinationNameValid(renameText, conflict.fileName)
            val enabled = overwrite == true || (overwrite == false && renameValid)
            confirmButton?.let { button ->
                button.isEnabled = enabled
                button.alpha = if (enabled) 1f else 0.38f
            }
        }
        var overwriteRadio: RadioButton? = null
        var renameRadio: RadioButton? = null
        fun selectOverwrite() {
            overwrite = true
            overwriteRadio?.isChecked = true
            renameRadio?.isChecked = false
            updateConfirm()
        }
        fun selectRename() {
            if (!renameEnabled) return
            overwrite = false
            overwriteRadio?.isChecked = false
            renameRadio?.isChecked = true
            updateConfirm()
        }
        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = "File already exists",
            confirmText = "Export",
            confirmEnabled = false,
            dismissText = "Cancel",
            onDismissClick = { dismissConflictDialog() },
            onConfirmClick = {
                val selected = overwrite
                if (selected == true) {
                    dismissConflictDialog()
                    startExportNow(overwrite = true, renamedName = null)
                } else if (selected == false && renameEnabled) {
                    if (!isExportDestinationNameValid(renameText, conflict.fileName)) return@createFloatingXmlDialog
                    val trimmed = renameText.trim()
                    if (!session.renameDestination(trimmed)) {
                        updateConfirm()
                        return@createFloatingXmlDialog
                    }
                    dismissConflictDialog()
                    startExportNow(overwrite = false, renamedName = trimmed)
                }
            },
            onCancel = { dismissConflictDialog() }
        )
        confirmButton = handle.confirmButton ?: return
        conflictDialog = handle.dialog
        val body = handle.bodyContainer
        body.addView(
            exportTextView(
                context,
                palette,
                buildString {
                    append("\u201C")
                    append(conflict.fileName)
                    append("\u201D already exists")
                    conflict.displayLocation?.takeIf { it.isNotBlank() }?.let {
                        append(" in ")
                        append(it)
                    }
                    append(".")
                },
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                palette.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(14) }
        )

        val overwriteRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            isClickable = true
            setOnClickListener { selectOverwrite() }
        }
        overwriteRadio = RadioButton(context).apply {
            isChecked = false
            isClickable = false
            setOnClickListener { selectOverwrite() }
        }
        overwriteRow.addView(overwriteRadio)
        overwriteRow.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
                setPadding(0, dp(10), 0, dp(10))
                addView(
                    exportTextView(
                        context,
                        palette,
                        "Overwrite",
                        com.google.android.material.R.style.TextAppearance_Material3_TitleSmall
                    )
                )
                addView(
                    exportTextView(
                        context,
                        palette,
                        "Replace the existing file.",
                        com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
                        palette.onSurfaceVariant
                    )
                )
            }
        )
        body.addView(overwriteRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))

        val renameRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            isClickable = renameEnabled
            alpha = if (renameEnabled) 1f else 0.38f
            setOnClickListener { selectRename() }
        }
        renameRadio = RadioButton(context).apply {
            isChecked = false
            isEnabled = renameEnabled
            isClickable = false
            setOnClickListener { selectRename() }
        }
        renameRow.addView(renameRadio)
        val renameColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            setPadding(0, dp(4), 0, 0)
        }
        renameColumn.addView(
            exportTextView(
                context,
                palette,
                "Rename",
                com.google.android.material.R.style.TextAppearance_Material3_TitleSmall,
                if (renameEnabled) palette.onSurface else palette.onSurfaceVariant
            )
        )
        if (renameEnabled) {
            val renameInput = ExportInputControl(
                context,
                "New file name",
            palette,
                { true }
            ) { value ->
                renameText = value
                updateConfirm()
            }
            renameInput.update(renameText)
            renameColumn.addView(
                renameInput.view,
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(8) }
            )
            renameColumn.addView(
                exportTextView(
                    context,
                    palette,
                    "Name the new file instead; the existing one stays untouched.",
                    com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
                    palette.onSurfaceVariant
                ),
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(4) }
            )
        } else {
            renameColumn.addView(
                exportTextView(
                    context,
                    palette,
                    "Renaming is not available for this destination.",
                    com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
                    palette.onSurfaceVariant
                )
            )
        }
        renameRow.addView(renameColumn)
        body.addView(renameRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
        updateConfirm()
        handle.dialog.showAdaptiveFloating()
    }

    private fun showProgressDialog() {
        val state = session.executionState
        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = if (state.isVideo) "Exporting video" else "Exporting audio",
            confirmText = "Run in background",
            dismissText = "Cancel",
            bodyMaxHeightDp = 560f,
            headerAction = createDialogFlatIconButton(
                context,
                palette,
                R.drawable.ic_close,
                "Close"
            ) { backgroundDismiss() },
            onDismissClick = { session.cancelExport() },
            onConfirmClick = { backgroundDismiss() },
            onCancel = { backgroundDismiss() }
        )
        progressHandle = handle
        handle.confirmButton?.apply {
            backgroundTintList = ColorStateList.valueOf(palette.primary)
            setTextColor(palette.onPrimary)
        }
        styleExportDialog(handle, progress = true)
        val body = handle.bodyContainer
        addBlock(body, buildExportSourceCard(context, palette, source), 16)
        progressStatus = exportTextView(
            context,
            palette,
            state.status.ifBlank { "Preparing export…" },
            com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
            palette.onSurfaceVariant
        )
        addBlock(body, progressStatus!!, 16)
        progressIndicator = LinearProgressIndicator(context).apply {
            max = 1000
            isIndeterminate = true
            setIndicatorColor(palette.primary)
            setTrackColor(palette.surfaceContainerHighest)
        }
        addBlock(body, progressIndicator!!, 16)
        val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        progressDetails = details
        val detailRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        progressPercent = exportTextView(
            context,
            palette,
            "0%",
            com.google.android.material.R.style.TextAppearance_Material3_LabelLarge
        )
        progressTime = exportTextView(
            context,
            palette,
            "",
            com.google.android.material.R.style.TextAppearance_Material3_LabelLarge,
            palette.onSurfaceVariant
        )
        detailRow.addView(progressPercent, LinearLayout.LayoutParams(0, WRAP, 1f))
        detailRow.addView(progressTime)
        details.addView(
            detailRow,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(16) }
        )
        val statsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val elapsed = addProgressStat(statsRow, "Elapsed")
        val remaining = addProgressStat(statsRow, "Est. remaining")
        val speed = addProgressStat(statsRow, "Speed")
        progressElapsed = elapsed
        progressRemaining = remaining
        progressSpeed = speed
        details.addView(statsRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
        addBlock(body, details, 0)
        handle.dialog.showAdaptiveFloating()
        handle.dialog.window?.decorView?.apply {
            alpha = 0f
            animate().alpha(1f).setDuration(120L).start()
        }
        updateProgress(state)
    }

    private fun addProgressStat(parent: LinearLayout, label: String): TextView {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        column.addView(
            exportTextView(
                context,
                palette,
                label,
                com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
                palette.onSurfaceVariant
            )
        )
        val value = exportTextView(
            context,
            palette,
            "",
            com.google.android.material.R.style.TextAppearance_Material3_TitleSmall
        )
        column.addView(value)
        parent.addView(column)
        return value
    }

    private fun updateProgress(state: AudioExportExecutionState) {
        progressStatus?.text = state.status.ifBlank { "Preparing export…" }
        val progress = state.progress
        val indicator = progressIndicator ?: return
        val details = progressDetails
        if (progress == null) {
            indicator.isIndeterminate = true
            details?.isVisible = false
            return
        }
        details?.isVisible = true
        indicator.isIndeterminate = false
        indicator.setProgressCompat((progress.fraction * 1000.0).roundToInt().coerceIn(0, 1000), true)
        progressPercent?.text = "${(progress.fraction * 100.0).toInt()}%"
        progressTime?.text = "${formatTime(progress.renderedSeconds)} / ${formatTime(progress.totalSeconds)}"
        progressElapsed?.text = formatTime(progress.elapsedSeconds)
        progressRemaining?.text =
            audioExportEstimatedRemainingSeconds(progress)?.let(::formatTime) ?: "—"
        progressSpeed?.text = progress.framesPerSecond
            ?.let { String.format(Locale.ROOT, "%.1f fps", it) }
            ?: formatAudioExportByteRate(progress.writtenBytes, progress.elapsedSeconds)
    }

    private fun showCompletionDialog(completion: AudioExportCompletion) {
        dismissCompletionDialog()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(24f)
                setColor(palette.surfaceContainer)
            }
            layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, WRAP)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(12))
        }
        header.addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_check_circle)
                setTintCompat(palette.primary)
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                    marginEnd = dp(12)
                }
            }
        )
        val headerText = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        headerText.addView(
            exportTextView(
                context,
                palette,
                "Export complete",
                com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall
            )
        )
        headerText.addView(
            exportTextView(
                context,
                palette,
                completion.outputName,
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                palette.onSurfaceVariant
            ).apply { maxLines = 1 }
        )
        header.addView(headerText)
        root.addView(header)

        val scroll = MaxHeightScrollView(context).apply {
            maxHeightPx = dp(320).toFloat()
            isFillViewport = false
            isVerticalScrollBarEnabled = true
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
        }
        scroll.addView(body)
        root.addView(scroll)

        val statsCard = exportCard(context, palette)
        val statsColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        addCompletionStat(statsColumn, "Duration", formatTime(completion.durationSeconds))
        addCompletionStat(statsColumn, "Size", formatByteCount(completion.sizeBytes))
        addCompletionStat(statsColumn, "Elapsed", formatTime(completion.elapsedSeconds))
        addCompletionStat(
            statsColumn,
            "Average speed",
            formatAudioExportByteRate(completion.sizeBytes, completion.elapsedSeconds)
        )
        addCompletionStat(statsColumn, "Format", completion.formatLabel)
        statsCard.addView(statsColumn)
        body.addView(
            statsCard,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { bottomMargin = dp(12) }
        )

        val tracksCard = exportCard(context, palette)
        val tracksColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val tracksHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        tracksHeader.addView(
            exportTextView(
                context,
                palette,
                if (completion.trackCount == 1) "1 track" else "${completion.trackCount} tracks",
                com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        val chevron = ImageView(context).apply {
            setImageResource(R.drawable.ic_keyboard_arrow_down)
            setTintCompat(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            contentDescription = "Expand"
        }
        tracksHeader.addView(chevron)
        val tracksContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(14), dp(12))
            isVisible = false
        }
        completion.tracks.forEachIndexed { index, track ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            row.addView(
                exportTextView(
                    context,
                    palette,
                    "${index + 1}.",
                    com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                    palette.onSurfaceVariant
                ),
                LinearLayout.LayoutParams(dp(28), WRAP)
            )
            row.addView(
                exportTextView(
                    context,
                    palette,
                    track.title,
                    com.google.android.material.R.style.TextAppearance_Material3_BodyMedium
                ).apply { maxLines = 1 },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            row.addView(
                exportTextView(
                    context,
                    palette,
                    formatTime(track.durationSeconds),
                    com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
                    palette.onSurfaceVariant
                )
            )
            tracksContent.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
        }
        var tracksExpanded = false
        tracksHeader.setOnClickListener {
            tracksExpanded = !tracksExpanded
            animateExportVisibility(tracksContent, tracksExpanded)
            chevron.rotation = if (tracksExpanded) 180f else 0f
            chevron.contentDescription = if (tracksExpanded) "Collapse" else "Expand"
        }
        tracksColumn.addView(tracksHeader)
        tracksColumn.addView(tracksContent)
        tracksCard.addView(tracksColumn)
        body.addView(
            tracksCard,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
        )

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        footer.addView(
            createFooterTextButton("Close") { closeCompletion() }
        )
        footer.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        if (AudioExportCompletionAction.Share in session.completionActions) {
            footer.addView(
                createFooterTextButton("Share", R.drawable.ic_share) {
                    session.shareCompletion(completion)
                }
            )
        }
        if (AudioExportCompletionAction.OpenFolder in session.completionActions) {
            footer.addView(
                createFooterTextButton("Folder", R.drawable.ic_folder) {
                    session.openCompletionFolder(completion)
                }
            )
        }
        if (AudioExportCompletionAction.PlayNow in session.completionActions) {
            footer.addView(
                MaterialButton(
                    ContextThemeWrapper(
                        context,
                        com.google.android.material.R.style.Widget_Material3_Button
                    )
                ).apply {
                    text = "Play"
                    setIconResource(R.drawable.ic_play_arrow)
                    iconSize = dp(18)
                    iconPadding = dp(6)
                    iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                    iconTint = ColorStateList.valueOf(palette.onPrimary)
                    setTextColor(palette.onPrimary)
                    backgroundTintList = ColorStateList.valueOf(palette.primary)
                    cornerRadius = dp(12)
                    insetTop = 0
                    insetBottom = 0
                    minHeight = dp(40)
                    minimumHeight = dp(40)
                    setPadding(dp(18), 0, dp(18), 0)
                    setOnClickListener { session.playCompletion(completion) }
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8) }
            )
        }
        root.addView(footer)

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(root)
            .create()
        dialog.setOnCancelListener { closeCompletion() }
        completionDialog = dialog
        dialog.showAdaptiveFloating()
    }

    private fun addCompletionStat(parent: LinearLayout, label: String, value: String) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        row.addView(
            exportTextView(
                context,
                palette,
                label,
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                palette.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        row.addView(
            exportTextView(
                context,
                palette,
                value,
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                palette.onSurface
            ).apply { SiliconTypeface.applyWeight(this, 500) }
        )
        parent.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
    }

    private fun createFooterTextButton(
        text: String,
        iconRes: Int? = null,
        onClick: () -> Unit
    ): MaterialButton = MaterialButton(
        ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TextButton)
    ).apply {
        this.text = text
        if (iconRes != null) {
            setIconResource(iconRes)
            iconSize = dp(18)
            iconPadding = dp(6)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        }
        backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
        setTextColor(palette.primary)
        iconTint = ColorStateList.valueOf(palette.primary)
        cornerRadius = dp(12)
        insetTop = 0
        insetBottom = 0
        minHeight = dp(40)
        minimumHeight = dp(40)
        setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { onClick() }
    }

    private fun closeCompletion() {
        dismissCompletionDialog()
        if (stage == Stage.NONE) return
        stage = Stage.NONE
        session.clearCompletion()
        closeController()
    }

    private fun backgroundDismiss() {
        if (closed) return
        dismissProgressDialog()
        stage = Stage.NONE
        closed = true
        onClosed()
    }

    private fun closeController() {
        if (closed) return
        closed = true
        stage = Stage.NONE
        dismissFormDialog()
        dismissProgressDialog()
        dismissCompletionDialog()
        dismissConflictDialog()
        onClosed()
    }

    private fun dismissFormDialog() {
        val dialog = formHandle?.dialog
        formHandle = null
        dialog?.dismiss()
    }

    private fun dismissProgressDialog() {
        val dialog = progressHandle?.dialog
        progressHandle = null
        progressStatus = null
        progressIndicator = null
        progressDetails = null
        progressPercent = null
        progressTime = null
        progressElapsed = null
        progressRemaining = null
        progressSpeed = null
        dialog?.dismiss()
    }

    private fun dismissCompletionDialog() {
        val dialog = completionDialog
        completionDialog = null
        dialog?.dismiss()
    }

    private fun dismissConflictDialog() {
        val dialog = conflictDialog
        conflictDialog = null
        dialog?.dismiss()
    }

    companion object {
        private const val MATCH_PARENT = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
