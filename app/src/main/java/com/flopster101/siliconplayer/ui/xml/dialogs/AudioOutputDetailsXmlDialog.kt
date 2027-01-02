package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.AudioResamplerPreference
import com.flopster101.siliconplayer.BitPerfectCoordinator
import com.flopster101.siliconplayer.BitPerfectDriverMethod
import com.flopster101.siliconplayer.BitPerfectSupportStatus
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.REMOTE_SOURCE_CACHE_DIR
import com.flopster101.siliconplayer.audio.EffectChain
import com.flopster101.siliconplayer.audio.SpatializerBackend
import com.flopster101.siliconplayer.audio.readSpatializerConfig
import com.flopster101.siliconplayer.audio.shouldShowSpatializerNode
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.decodePercentEncodedForDisplay
import com.flopster101.siliconplayer.decoderArtworkHintForName
import com.flopster101.siliconplayer.isCachedRemoteSourceFile
import com.flopster101.siliconplayer.platform.AudioOutputRouteInfo
import com.flopster101.siliconplayer.platform.AudioOutputRouteType
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import com.flopster101.siliconplayer.sourceIdForCachedFileName
import com.flopster101.siliconplayer.stripRemoteCacheHashPrefix
import com.flopster101.siliconplayer.supportsLiveSampleRateChange
import com.flopster101.siliconplayer.ui.dialogs.formatSampleRateForInspector
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.player.ExpressiveSeekSliderView
import com.flopster101.siliconplayer.usb.DirectUacVolumeMode
import com.flopster101.siliconplayer.usb.UacDriverCoordinator
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

object AudioOutputDetailsXmlDialog {

    data class Params(
        val routeInfo: AudioOutputRouteInfo,
        val displayFile: File?,
        val sourceId: String?,
        val requestUrl: String? = null,
        val decoderName: String?,
        val trackSampleRateHz: Int,
        val decoderRenderRateHz: Int = runCatching { NativeBridge.getDecoderRenderSampleRateHz() }.getOrDefault(0),
        val outputStreamRateHz: Int = runCatching { NativeBridge.getOutputStreamSampleRateHz() }.getOrDefault(0),
        val channelCount: Int,
        val bitDepthLabel: String,
        val isPlaying: Boolean = false,
        val playbackCapabilitiesFlags: Int = 0,
        val bitPerfectEnabled: Boolean = false,
        val onBitPerfectToggled: (Boolean) -> Unit = {},
        val onRestartTrack: () -> Unit = {}
    )

    private data class StageSpec(
        val iconRes: Int,
        val iconSizeDp: Int,
        val iconContainerColor: Int,
        val iconContentColor: Int,
        val title: String,
        val badgeText: String,
        val badgeContainerColor: Int,
        val badgeContentColor: Int,
        val subtitle: String,
        val isOutput: Boolean = false
    )

    fun show(context: Context, params: Params): AlertDialog {
        val palette = XmlDialogPalette(context)
        val prefs = context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        var bitPerfectEnabled = params.bitPerfectEnabled
        val rootFrame = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setView(rootFrame)
            .create()

        var collectJob: Job? = null
        fun render() {
            val prevScrollY = rootFrame.findViewWithTag<MaxHeightScrollView>(BODY_SCROLL_TAG)?.scrollY ?: 0
            rootFrame.removeAllViews()
            val view = buildDialogView(
                context = context,
                palette = palette,
                prefs = prefs,
                scope = scope,
                params = params,
                bitPerfectEnabled = bitPerfectEnabled,
                onBitPerfectChanged = { enabled ->
                    bitPerfectEnabled = enabled
                    params.onBitPerfectToggled(enabled)
                    render()
                },
                onClose = { dialog.dismiss() },
                onRefresh = { render() }
            )
            rootFrame.addView(view)
            if (prevScrollY > 0) {
                view.findViewWithTag<MaxHeightScrollView>(BODY_SCROLL_TAG)?.post {
                    view.findViewWithTag<MaxHeightScrollView>(BODY_SCROLL_TAG)?.scrollTo(0, prevScrollY)
                }
            }
        }

        render()
        if (params.routeInfo.type == AudioOutputRouteType.Usb) {
            var skipInitial = true
            collectJob = scope.launch {
                combine(
                    UacDriverCoordinator.isOpen,
                    UacDriverCoordinator.isStreaming,
                    UacDriverCoordinator.lastErrorMessage,
                    UacDriverCoordinator.volumeMode,
                    UacDriverCoordinator.manualVolume
                ) { _, _, _, _, _ -> Unit }.collect {
                    if (skipInitial) {
                        skipInitial = false
                    } else {
                        render()
                    }
                }
            }
        }

        dialog.setOnDismissListener {
            collectJob?.cancel()
            scope.cancel()
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout(computeAdaptiveDialogWidthPx(context), WindowManager.LayoutParams.WRAP_CONTENT)
        }
        return dialog
    }

    private fun buildDialogView(
        context: Context,
        palette: XmlDialogPalette,
        prefs: com.flopster101.siliconplayer.platform.CorePreferences,
        scope: CoroutineScope,
        params: Params,
        bitPerfectEnabled: Boolean,
        onBitPerfectChanged: (Boolean) -> Unit,
        onClose: () -> Unit,
        onRefresh: () -> Unit
    ): View {
        val activeResamplerPref = AudioResamplerPreference.fromStorage(
            prefs.getString(AppPreferenceKeys.AUDIO_RESAMPLER_PREFERENCE, null)
        )
        val spatializerConfig = readSpatializerConfig(prefs)
        val cacheRoot = File(context.cacheDir, REMOTE_SOURCE_CACHE_DIR)
        val resolvedSourceId = resolveSourceId(params.displayFile, params.sourceId, params.requestUrl, cacheRoot)
        val effectiveDecoderName = params.decoderName?.takeIf { it.isNotBlank() } ?: "Unknown"
        val effectiveFileName = resolveFileName(params.displayFile, resolvedSourceId, params.sourceId, params.requestUrl)
        val effectiveDecoderRate = params.decoderRenderRateHz
        val effectiveOutputRate = params.outputStreamRateHz
        val effectiveChannels = if (params.channelCount > 0) params.channelCount else 2

        val burstFrames = runCatching { NativeBridge.getStreamBurstFrames() }.getOrDefault(0)
        val hasNativeRate = runCatching { NativeBridge.hasNativeSampleRate() }.getOrDefault(false)
        val trackBitrate = runCatching { NativeBridge.getTrackBitrate() }.getOrDefault(0L)
        val isTrackVbr = runCatching { NativeBridge.isTrackVBR() }.getOrDefault(false)
        val bufferPeriodMs = if (burstFrames > 0 && effectiveOutputRate > 0) {
            burstFrames * 1000.0 / effectiveOutputRate
        } else {
            null
        }

        val driverMethod = BitPerfectDriverMethod.fromStorage(
            prefs.getString(AppPreferenceKeys.BIT_PERFECT_DRIVER_METHOD, null)
        )
        val bitPerfectSupportStatus = BitPerfectCoordinator.checkBitPerfectSupport(context, driverMethod)
        val isBitPerfectSupported = bitPerfectSupportStatus == BitPerfectSupportStatus.Supported
        val isUacDriverOpen = UacDriverCoordinator.isOpen.value
        val isUacStreaming = UacDriverCoordinator.isStreaming.value
        val isBitPerfectActive = params.routeInfo.type == AudioOutputRouteType.Usb &&
            bitPerfectEnabled &&
            (isUacDriverOpen || BitPerfectCoordinator.isBitPerfectActive(context) || isBitPerfectSupported)

        val isResamplingActive = effectiveDecoderRate > 0 && effectiveOutputRate > 0 &&
            effectiveDecoderRate != effectiveOutputRate
        val isSpatializerActive = shouldShowSpatializerNode(
            effectiveDecoderName,
            effectiveChannels,
            spatializerConfig
        )
        val activeEffectCount = runCatching {
            EffectChain.fromJson(NativeBridge.getEffectChain()).nodes.count { it.enabled }
        }.getOrDefault(0)
        val hasActiveDspEffects = activeEffectCount > 0

        val storageSourceLabel = resolveStorageSourceLabel(
            params.displayFile,
            resolvedSourceId,
            params.sourceId,
            params.requestUrl,
            cacheRoot
        )
        val fileFormatBadge = effectiveFileName.substringAfterLast('.', "")
            .uppercase(Locale.ROOT)
            .let { if (it.isNotBlank() && it.length <= 5) it else "AUDIO" }
        val fileArtworkHint = decoderArtworkHintForName(effectiveDecoderName)
            ?: resolveDecoderArtworkHintForFileName(effectiveFileName, buildDecoderExtensionArtworkHintMap())

        val nativeBackend = runCatching { NativeBridge.getAudioBackendLabel() }.getOrDefault("")
        val backendLabel = if (nativeBackend.isNotBlank() && nativeBackend != "(inactive)" && nativeBackend != "Unknown") {
            nativeBackend
        } else {
            INACTIVE_BACKEND_LABEL
        }
        val showBackend = backendLabel.isNotBlank() && backendLabel != INACTIVE_BACKEND_LABEL && backendLabel != "Unknown"
        val speakerBadgeText = if (backendLabel == INACTIVE_BACKEND_LABEL) "Internal" else backendLabel

        val routeIconRes = when (params.routeInfo.type) {
            AudioOutputRouteType.Bluetooth -> R.drawable.ic_bluetooth
            AudioOutputRouteType.Headphones -> R.drawable.ic_headphones
            AudioOutputRouteType.Usb -> R.drawable.ic_usb
            AudioOutputRouteType.Hdmi -> R.drawable.ic_hdmi
            AudioOutputRouteType.Spdif -> R.drawable.ic_cable
            AudioOutputRouteType.Speaker -> R.drawable.ic_volume_up
        }
        val sinkBadgeText = when (params.routeInfo.type) {
            AudioOutputRouteType.Speaker -> speakerBadgeText
            AudioOutputRouteType.Headphones -> "Wired"
            AudioOutputRouteType.Hdmi -> "HDMI"
            AudioOutputRouteType.Spdif -> "S/PDIF"
            AudioOutputRouteType.Usb -> if (isBitPerfectActive) "Bit-Perfect" else "USB"
            AudioOutputRouteType.Bluetooth -> "A2DP"
        }
        val sinkFormatText = if (isUacStreaming && isUacDriverOpen) {
            val bits = UacDriverCoordinator.getDiagnostics()?.bitsPerSample?.takeIf { it > 0 } ?: 16
            "$bits-bit PCM"
        } else {
            null
        }
        val rateLabel = formatSampleRateForInspector(effectiveOutputRate)
        val verdictText = if (rateLabel == "Unknown") sinkBadgeText else "$sinkBadgeText • $rateLabel"

        val fileSubtitleItems = buildList {
            if (hasNativeRate && params.trackSampleRateHz > 0) {
                add(formatSampleRateForInspector(params.trackSampleRateHz))
            }
            if (params.channelCount > 0) add("${params.channelCount} ch")
            val cleanBitDepth = params.bitDepthLabel.trim()
                .takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
            if (cleanBitDepth != null) {
                add(if (cleanBitDepth.all { it.isDigit() }) "$cleanBitDepth-bit" else cleanBitDepth)
            }
            if (hasNativeRate && trackBitrate > 0L) {
                val formatted = formatBitrateForInspector(trackBitrate, isTrackVbr)
                if (formatted.isNotBlank()) add(formatted)
            }
            if (storageSourceLabel != "Local storage") add(storageSourceLabel)
        }

        val stages = buildList {
            add(
                StageSpec(
                    iconRes = when (fileArtworkHint) {
                        DecoderArtworkHint.TrackedFile -> R.drawable.ic_file_tracked
                        DecoderArtworkHint.GameFile -> R.drawable.ic_file_game
                        else -> R.drawable.ic_file_audio
                    },
                    iconSizeDp = 18,
                    iconContainerColor = palette.surfaceContainerHighest,
                    iconContentColor = palette.onSurface,
                    title = effectiveFileName,
                    badgeText = fileFormatBadge,
                    badgeContainerColor = palette.surfaceContainerHighest,
                    badgeContentColor = palette.onSurfaceVariant,
                    subtitle = fileSubtitleItems.joinToString(" • ")
                )
            )
            add(
                StageSpec(
                    iconRes = R.drawable.ic_placeholder_tracker_chip,
                    iconSizeDp = 18,
                    iconContainerColor = palette.secondaryContainer,
                    iconContentColor = palette.onSecondaryContainer,
                    title = effectiveDecoderName,
                    badgeText = "Decoder",
                    badgeContainerColor = palette.surfaceContainerHighest,
                    badgeContentColor = palette.onSurfaceVariant,
                    subtitle = listOfNotNull(
                        formatSampleRateForInspector(effectiveDecoderRate).takeIf { it != "Unknown" },
                        "32-bit Float"
                    ).joinToString(" • ")
                )
            )
            if (isResamplingActive) {
                val resamplerTitle = when (activeResamplerPref) {
                    AudioResamplerPreference.Sox -> "SoX resampler"
                    AudioResamplerPreference.BuiltIn -> "Built-in resampler"
                }
                val resamplerEngine = when (activeResamplerPref) {
                    AudioResamplerPreference.Sox -> "SoX (libsoxr)"
                    AudioResamplerPreference.BuiltIn -> "miniaudio linear"
                }
                add(
                    StageSpec(
                        iconRes = R.drawable.ic_graphic_eq,
                        iconSizeDp = 19,
                        iconContainerColor = palette.tertiaryContainer,
                        iconContentColor = palette.onTertiaryContainer,
                        title = resamplerTitle,
                        badgeText = "Resampler",
                        badgeContainerColor = palette.surfaceContainerHighest,
                        badgeContentColor = palette.onSurfaceVariant,
                        subtitle = "${formatSampleRateForInspector(effectiveDecoderRate)} → $rateLabel • $resamplerEngine"
                    )
                )
            }
            if (isSpatializerActive) {
                add(
                    StageSpec(
                        iconRes = R.drawable.ic_surround_sound,
                        iconSizeDp = 19,
                        iconContainerColor = ColorUtils.setAlphaComponent(palette.primary, (0.18f * 255f).roundToInt()),
                        iconContentColor = palette.primary,
                        title = "Spatializer",
                        badgeText = "Spatializer",
                        badgeContainerColor = palette.surfaceContainerHighest,
                        badgeContentColor = palette.onSurfaceVariant,
                        subtitle = listOfNotNull(
                            rateLabel.takeIf { it != "Unknown" },
                            when (spatializerConfig.backend) {
                                SpatializerBackend.LibSpatialAudio -> "libspatialaudio"
                                SpatializerBackend.SteamAudio -> "Steam Audio"
                                SpatializerBackend.Off -> null
                            }
                        ).joinToString(" • ")
                    )
                )
            }
            if (hasActiveDspEffects) {
                add(
                    StageSpec(
                        iconRes = R.drawable.ic_equalizer,
                        iconSizeDp = 19,
                        iconContainerColor = palette.surfaceContainerHighest,
                        iconContentColor = palette.primary,
                        title = "DSP effects",
                        badgeText = "DSP",
                        badgeContainerColor = palette.surfaceContainerHighest,
                        badgeContentColor = palette.onSurfaceVariant,
                        subtitle = listOfNotNull(
                            rateLabel.takeIf { it != "Unknown" },
                            "$activeEffectCount active"
                        ).joinToString(" • ")
                    )
                )
            }
            val outputContainer = if (isBitPerfectActive) palette.primary else palette.primaryContainer
            val outputContent = if (isBitPerfectActive) palette.onPrimary else palette.onPrimaryContainer
            add(
                StageSpec(
                    iconRes = routeIconRes,
                    iconSizeDp = 19,
                    iconContainerColor = outputContainer,
                    iconContentColor = outputContent,
                    title = params.routeInfo.name,
                    badgeText = sinkBadgeText,
                    badgeContainerColor = if (isBitPerfectActive) outputContainer else palette.surfaceContainerHighest,
                    badgeContentColor = if (isBitPerfectActive) outputContent else palette.onSurfaceVariant,
                    subtitle = listOfNotNull(rateLabel.takeIf { it != "Unknown" }, sinkFormatText).joinToString(" • "),
                    isOutput = true
                )
            )
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(28f)
                setColor(palette.surfaceContainer)
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(palette.dp(24), palette.dp(20), palette.dp(24), palette.dp(14))
        }
        val burstColor = if (isBitPerfectActive) palette.primary else palette.primaryContainer
        val burstIconColor = if (isBitPerfectActive) palette.onPrimary else palette.onPrimaryContainer
        val burstBox = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(palette.dp(48), palette.dp(48)).apply {
                marginEnd = palette.dp(14)
            }
        }
        burstBox.addView(SoftBurstView(context, burstColor).apply {
            rotation = if (isBitPerfectActive) 22.5f else 0f
            scaleX = if (isBitPerfectActive) 1.04f else 1f
            scaleY = if (isBitPerfectActive) 1.04f else 1f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        burstBox.addView(ImageView(context).apply {
            setImageResource(routeIconRes)
            setTintCompat(burstIconColor)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = FrameLayout.LayoutParams(palette.dp(22), palette.dp(22), Gravity.CENTER)
        })
        header.addView(burstBox)

        val headerText = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerText.addView(TextView(context).apply {
            text = "Audio output details"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 600, "title-large", 500)
        })
        headerText.addView(TextView(context).apply {
            text = params.routeInfo.name
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(palette.onSurfaceVariant)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        headerText.addView(View(context), LinearLayout.LayoutParams(0, palette.dp(8)))
        headerText.addView(
            createPillBadge(
                context = context,
                palette = palette,
                text = verdictText,
                containerColor = palette.secondaryContainer,
                contentColor = palette.onSecondaryContainer,
                padHDp = 10,
                padVDp = 4
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        )
        header.addView(headerText)
        root.addView(header)

        val maxBodyPx = palette.dpf(540f).coerceAtMost(context.resources.displayMetrics.heightPixels * 0.65f)
        val scroll = MaxHeightScrollView(context).apply {
            tag = BODY_SCROLL_TAG
            maxHeightPx = maxBodyPx
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(palette.dp(20), palette.dp(2), palette.dp(20), palette.dp(10))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        body.addView(createSectionHeader(context, palette, "Signal chain", "${stages.size} stages"))
        body.addView(spacer(context, palette, 8))

        val seamsAreBitPerfect = isBitPerfectActive && !isResamplingActive &&
            !isSpatializerActive && !hasActiveDspEffects
        val chainOverlay = SignalChainContainerView(
            context = context,
            palette = palette,
            bitPerfectSeams = seamsAreBitPerfect
        )
        val chainColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        stages.forEachIndexed { index, stage ->
            val card = buildSignalNodeCard(
                context = context,
                palette = palette,
                stage = stage,
                isFirst = index == 0,
                isLast = index == stages.lastIndex
            )
            card.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0) topMargin = palette.dp(STAGE_CARD_GAP_DP)
            }
            chainColumn.addView(card)
        }
        chainOverlay.addView(chainColumn)
        body.addView(chainOverlay)

        body.addView(spacer(context, palette, 16))
        body.addView(createSectionHeader(context, palette, "Output metrics", null))
        body.addView(spacer(context, palette, 8))

        val metricsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        metricsRow.addView(
            buildMetricTile(
                context = context,
                palette = palette,
                iconRes = R.drawable.ic_memory,
                label = "Audio engine",
                value = "miniaudio",
                sub = backendLabel.takeIf { showBackend }
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = palette.dp(4)
                }
            }
        )
        metricsRow.addView(
            buildMetricTile(
                context = context,
                palette = palette,
                iconRes = R.drawable.ic_schedule,
                label = "Buffer period",
                value = if (bufferPeriodMs != null) {
                    String.format(Locale.US, "%.1f ms", bufferPeriodMs)
                } else {
                    "Unknown"
                },
                sub = if (bufferPeriodMs != null) {
                    "$burstFrames frames at ${formatSampleRateForInspector(effectiveOutputRate)}"
                } else {
                    null
                }
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = palette.dp(4)
                }
            }
        )
        body.addView(metricsRow)

        if (params.routeInfo.type == AudioOutputRouteType.Usb) {
            body.addView(spacer(context, palette, 16))
            body.addView(
                buildUsbBitPerfectSection(
                    context = context,
                    palette = palette,
                    scope = scope,
                    params = params,
                    driverMethod = driverMethod,
                    supportStatus = bitPerfectSupportStatus,
                    effectiveDecoderName = effectiveDecoderName,
                    effectiveDecoderRateHz = effectiveDecoderRate,
                    effectiveOutputRateHz = effectiveOutputRate,
                    effectiveChannels = effectiveChannels,
                    bitPerfectEnabled = bitPerfectEnabled,
                    onBitPerfectChanged = onBitPerfectChanged,
                    onRefresh = onRefresh
                )
            )
        }

        scroll.addView(body)
        root.addView(scroll)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(24), palette.dp(12), palette.dp(24), palette.dp(16))
        }
        val btnCtx = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TonalButton)
        footer.addView(MaterialButton(btnCtx).apply {
            text = "Close"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 600)
            setTextColor(palette.onSecondaryContainer)
            backgroundTintList = ColorStateList.valueOf(palette.secondaryContainer)
            strokeWidth = 0
            cornerRadius = palette.dp(20)
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = palette.dp(40)
            minimumHeight = palette.dp(40)
            setPadding(palette.dp(24), palette.dp(10), palette.dp(24), palette.dp(10))
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { onClose() }
        })
        root.addView(footer)
        return root
    }

    private fun buildSignalNodeCard(
        context: Context,
        palette: XmlDialogPalette,
        stage: StageSpec,
        isFirst: Boolean,
        isLast: Boolean
    ): View {
        val topR = palette.dpf(if (isFirst) 22f else 6f)
        val botR = palette.dpf(if (isLast) 22f else 6f)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = palette.dp(STAGE_CARD_HEIGHT_DP)
            setPadding(palette.dp(16), palette.dp(14), palette.dp(16), palette.dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
                setColor(palette.surfaceContainerHigh)
            }
        }

        val iconBox = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(if (stage.isOutput) 20f else 12f)
                setColor(stage.iconContainerColor)
            }
            layoutParams = LinearLayout.LayoutParams(palette.dp(40), palette.dp(40)).apply {
                marginEnd = palette.dp(12)
            }
        }
        iconBox.addView(ImageView(context).apply {
            setImageResource(stage.iconRes)
            setTintCompat(stage.iconContentColor)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = FrameLayout.LayoutParams(
                palette.dp(stage.iconSizeDp),
                palette.dp(stage.iconSizeDp),
                Gravity.CENTER
            )
        })
        row.addView(iconBox)

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val topLine = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        topLine.addView(TextView(context).apply {
            text = stage.title
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.onSurfaceVariant)
            SiliconTypeface.applyWeight(this, 600)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = palette.dp(8)
            }
        })
        topLine.addView(
            createPillBadge(
                context = context,
                palette = palette,
                text = stage.badgeText,
                containerColor = stage.badgeContainerColor,
                contentColor = stage.badgeContentColor,
                padHDp = 8,
                padVDp = 2
            )
        )
        textCol.addView(topLine)

        if (stage.subtitle.isNotBlank()) {
            textCol.addView(TextView(context).apply {
                text = stage.subtitle
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurface)
                fontFeatureSettings = "tnum"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, palette.dp(3), 0, 0)
            })
        }
        row.addView(textCol)
        return row
    }

    private fun buildMetricTile(
        context: Context,
        palette: XmlDialogPalette,
        iconRes: Int,
        label: String,
        value: String,
        sub: String?
    ): View {
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = palette.dp(88)
            setPadding(palette.dp(14), palette.dp(13), palette.dp(14), palette.dp(13))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(18f)
                setColor(palette.surfaceContainerHigh)
            }
        }
        val labelRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        labelRow.addView(ImageView(context).apply {
            setImageResource(iconRes)
            setTintCompat(palette.onSurfaceVariant)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(palette.dp(13), palette.dp(13)).apply {
                marginEnd = palette.dp(6)
            }
        })
        labelRow.addView(TextView(context).apply {
            text = label
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(palette.onSurfaceVariant)
        })
        tile.addView(labelRow)
        tile.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))

        val valueCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        valueCol.addView(TextView(context).apply {
            text = value
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(palette.onSurface)
            fontFeatureSettings = "tnum"
            SiliconTypeface.applyWeight(this, 700)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!sub.isNullOrBlank()) {
            valueCol.addView(TextView(context).apply {
                text = sub
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(palette.onSurfaceVariant)
                fontFeatureSettings = "tnum"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        tile.addView(valueCol)
        return tile
    }

    private fun buildUsbBitPerfectSection(
        context: Context,
        palette: XmlDialogPalette,
        scope: CoroutineScope,
        params: Params,
        driverMethod: BitPerfectDriverMethod,
        supportStatus: BitPerfectSupportStatus,
        effectiveDecoderName: String,
        effectiveDecoderRateHz: Int,
        effectiveOutputRateHz: Int,
        effectiveChannels: Int,
        bitPerfectEnabled: Boolean,
        onBitPerfectChanged: (Boolean) -> Unit,
        onRefresh: () -> Unit
    ): View {
        val isSupported = supportStatus == BitPerfectSupportStatus.Supported
        val isActive = bitPerfectEnabled && isSupported
        val uacLastError = UacDriverCoordinator.lastErrorMessage.value
        val uacVolumeMode = UacDriverCoordinator.volumeMode.value
        val uacManualVolume = UacDriverCoordinator.manualVolume.value
        val directRate = UacDriverCoordinator.getDiagnostics()?.sampleRateHz?.takeIf { it > 0 }
        val currentRate = directRate ?: effectiveOutputRateHz
        val reportedRates = BitPerfectCoordinator.getUsbDeviceSupportedSampleRates(context)
        val supportedRates = if (directRate != null) (reportedRates + directRate).distinct().sorted() else reportedRates
        val uacLabel = if (BitPerfectCoordinator.isConnectedUsbAudioUac1(context)) "UAC 1.0" else "UAC 2.0"
        val showVolumeControls = isActive && driverMethod == BitPerfectDriverMethod.DirectUac

        fun showReplugNotice() {
            showFloatingConfirmDialog(
                context = context,
                title = "Device reconnect notice",
                message = "Disabling direct USB audio while a device is active releases exclusive hardware control. " +
                    "To route audio through Android's standard audio mixer again, you may need to unplug and " +
                    "reconnect your USB audio device.",
                confirmText = "Got it",
                dismissText = null,
                onConfirm = {}
            )
        }

        fun applyToggle(targetEnabled: Boolean, restartAfter: Boolean) {
            if (targetEnabled) {
                if (driverMethod == BitPerfectDriverMethod.DirectUac) {
                    val rawUsb = UacDriverCoordinator.findUsbAudioDevice(context)
                    if (rawUsb != null) {
                        scope.launch {
                            val granted = UacDriverCoordinator.requestPermission(context, rawUsb)
                            if (granted) {
                                UacDriverCoordinator.open(context, rawUsb)
                                onBitPerfectChanged(true)
                                if (params.isPlaying || restartAfter) {
                                    val bitDepth = runCatching { NativeBridge.getTrackBitDepth() }
                                        .getOrDefault(16)
                                        .takeIf { it in listOf(16, 24, 32) } ?: 16
                                    val ok = UacDriverCoordinator.start(effectiveDecoderRateHz, bitDepth, 2)
                                    NativeBridge.setBitPerfectMode(ok)
                                    if (ok && restartAfter) {
                                        params.onRestartTrack()
                                    } else if (!ok) {
                                        onBitPerfectChanged(false)
                                    }
                                } else {
                                    NativeBridge.setBitPerfectMode(true)
                                }
                            } else {
                                onBitPerfectChanged(false)
                            }
                        }
                    } else {
                        onBitPerfectChanged(false)
                    }
                } else if (BitPerfectCoordinator.isBitPerfectPlatformSupported()) {
                    val usbDevice = BitPerfectCoordinator.findConnectedUsbAudioDevice(context)
                    if (usbDevice != null) {
                        onBitPerfectChanged(true)
                        if (params.isPlaying || restartAfter) {
                            BitPerfectCoordinator.setPreferredBitPerfectMixer(
                                context, usbDevice, effectiveDecoderRateHz, effectiveChannels
                            )
                        }
                        NativeBridge.setBitPerfectMode(true)
                        if (restartAfter) params.onRestartTrack()
                    } else {
                        BitPerfectCoordinator.clearBitPerfectMixer(context)
                        NativeBridge.setBitPerfectMode(false)
                        onBitPerfectChanged(false)
                    }
                }
            } else {
                UacDriverCoordinator.close()
                BitPerfectCoordinator.clearBitPerfectMixer(context)
                NativeBridge.setBitPerfectMode(false)
                onBitPerfectChanged(false)
                showReplugNotice()
                if (restartAfter) params.onRestartTrack()
            }
        }

        val section = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        section.addView(createSectionHeader(context, palette, "Bit-perfect routing", if (isActive) "ACTIVE" else "OFF"))
        section.addView(spacer(context, palette, 8))

        val bpText = if (isActive) palette.onPrimaryContainer else palette.onSurface
        val bpSecondary = if (isActive) {
            ColorUtils.setAlphaComponent(palette.onPrimaryContainer, (0.88f * 255f).roundToInt())
        } else {
            palette.onSurfaceVariant
        }
        val toggleCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(palette.dp(16), palette.dp(15), palette.dp(16), palette.dp(15))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(20f)
                setColor(if (isActive) palette.primaryContainer else palette.surfaceContainerHigh)
                if (isActive) {
                    setStroke(
                        palette.dp(1).coerceAtLeast(1),
                        ColorUtils.setAlphaComponent(palette.onPrimaryContainer, (0.12f * 255f).roundToInt())
                    )
                }
            }
        }
        val toggleText = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = palette.dp(12)
            }
        }
        toggleText.addView(TextView(context).apply {
            text = "Bit-perfect USB audio"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(bpText)
            SiliconTypeface.applyWeight(this, 600)
        })
        val (statusText, statusColor) = when (supportStatus) {
            BitPerfectSupportStatus.Supported ->
                "Bypasses Android audio mixer for bit-perfect output." to bpSecondary
            BitPerfectSupportStatus.UnsupportedAudioHal ->
                "Platform bit-perfect API is not supported by this device's audio HAL." to palette.error
            BitPerfectSupportStatus.UnsupportedApiLevel ->
                "Platform bit-perfect USB routing requires Android 14 or higher." to palette.error
            BitPerfectSupportStatus.NoUsbDeviceConnected ->
                "No compatible USB audio device connected." to palette.error
        }
        toggleText.addView(TextView(context).apply {
            text = statusText
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(statusColor)
            setPadding(0, palette.dp(4), 0, palette.dp(6))
        })
        val driverRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val driverTint = if (isActive) bpText else palette.primary
        driverRow.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_usb)
            setTintCompat(driverTint)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(palette.dp(13), palette.dp(13)).apply {
                marginEnd = palette.dp(6)
            }
        })
        driverRow.addView(TextView(context).apply {
            text = "Driver: ${driverMethod.displayName}"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(driverTint)
            SiliconTypeface.applyWeight(this, 600)
        })
        toggleText.addView(driverRow)
        if (driverMethod == BitPerfectDriverMethod.DirectUac && uacLastError != null) {
            toggleText.addView(TextView(context).apply {
                text = "Error: $uacLastError"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(palette.error)
                SiliconTypeface.applyWeight(this, 500)
                setPadding(0, palette.dp(3), 0, 0)
            })
        }
        toggleCard.addView(toggleText)
        var suppressSwitchCallback = false
        toggleCard.addView(MaterialSwitch(context).apply {
            isChecked = isActive
            isEnabled = isSupported
            setOnCheckedChangeListener { _, targetEnabled ->
                if (suppressSwitchCallback) return@setOnCheckedChangeListener
                val canLiveChange = supportsLiveSampleRateChange(params.playbackCapabilitiesFlags)
                if (params.isPlaying && !canLiveChange) {
                    suppressSwitchCallback = true
                    isChecked = isActive
                    suppressSwitchCallback = false
                    var confirmDialog: AlertDialog? = null
                    confirmDialog = showFloatingConfirmDialog(
                        context = context,
                        title = "Restart playback?",
                        message = "Changing bit-perfect audio for $effectiveDecoderName won't take effect " +
                            "until playback is restarted. Would you like to restart playback now?",
                        confirmText = "Restart",
                        dismissText = "Keep playing",
                        onDismissClick = {
                            confirmDialog?.dismiss()
                            onBitPerfectChanged(targetEnabled)
                            if (!targetEnabled) {
                                UacDriverCoordinator.close()
                                BitPerfectCoordinator.clearBitPerfectMixer(context)
                                NativeBridge.setBitPerfectMode(false)
                                showReplugNotice()
                            }
                        },
                        onConfirm = { applyToggle(targetEnabled, restartAfter = true) }
                    )
                } else {
                    applyToggle(targetEnabled, restartAfter = false)
                }
            }
        })
        section.addView(toggleCard)
        section.addView(spacer(context, palette, 8))

        val ratesCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(palette.dp(15), palette.dp(13), palette.dp(15), palette.dp(13))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(18f)
                setColor(palette.surfaceContainerHigh)
            }
        }
        ratesCard.addView(TextView(context).apply {
            text = "Supported Rates ($uacLabel)"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.onSurfaceVariant)
            SiliconTypeface.applyWeight(this, 600)
            setPadding(0, 0, 0, palette.dp(9))
        })
        val chipFlow = WrappingChipLayout(context, palette.dp(6), palette.dp(6))
        supportedRates.forEach { rate ->
            val isCurrent = rate == currentRate
            val bg = if (isCurrent) palette.primaryContainer else palette.surfaceContainerHighest
            val fg = if (isCurrent) palette.onPrimaryContainer else palette.onSurfaceVariant
            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(palette.dp(11), palette.dp(5), palette.dp(11), palette.dp(5))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = palette.dpf(999f)
                    setColor(bg)
                }
            }
            if (isCurrent) {
                chip.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_check)
                    setTintCompat(fg)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = LinearLayout.LayoutParams(palette.dp(12), palette.dp(12)).apply {
                        marginEnd = palette.dp(5)
                    }
                })
            }
            chip.addView(TextView(context).apply {
                text = formatSampleRateForInspector(rate)
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(fg)
                fontFeatureSettings = "tnum"
                SiliconTypeface.applyWeight(this, if (isCurrent) 600 else 500)
            })
            chipFlow.addView(chip)
        }
        if (supportedRates.isEmpty()) {
            ratesCard.addView(TextView(context).apply {
                text = "Sample rates unavailable"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(palette.onSurfaceVariant)
            })
        } else {
            ratesCard.addView(chipFlow)
        }
        section.addView(ratesCard)

        if (showVolumeControls) {
            section.addView(spacer(context, palette, 8))
            val volumeCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(palette.dp(14), palette.dp(14), palette.dp(14), palette.dp(14))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = palette.dpf(18f)
                    setColor(palette.surfaceContainerHigh)
                }
            }
            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val volText = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = palette.dp(8)
                }
            }
            volText.addView(TextView(context).apply {
                text = "DAC Volume Scaling"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
                setTextColor(palette.onSurface)
                SiliconTypeface.applyWeight(this, 600)
            })
            volText.addView(TextView(context).apply {
                text = when (uacVolumeMode) {
                    DirectUacVolumeMode.None -> "None (0 dBFS unity gain)"
                    DirectUacVolumeMode.System -> "Match Android system volume"
                    DirectUacVolumeMode.Manual -> "Manual slider"
                }
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(palette.onSurfaceVariant)
            })
            topRow.addView(volText)
            val modeBtnCtx = ContextThemeWrapper(
                context,
                com.google.android.material.R.style.Widget_Material3_Button_TonalButton
            )
            topRow.addView(MaterialButton(modeBtnCtx).apply {
                text = uacVolumeMode.displayName
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
                SiliconTypeface.applyWeight(this, 600)
                setTextColor(palette.onSecondaryContainer)
                backgroundTintList = ColorStateList.valueOf(palette.secondaryContainer)
                cornerRadius = palette.dp(12)
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                minimumWidth = 0
                minHeight = palette.dp(34)
                minimumHeight = palette.dp(34)
                setPadding(palette.dp(12), palette.dp(6), palette.dp(12), palette.dp(6))
                stateListAnimator = null
                elevation = 0f
                setOnClickListener {
                    val modes = DirectUacVolumeMode.entries
                    val checked = modes.indexOf(uacVolumeMode).coerceAtLeast(0)
                    MaterialAlertDialogBuilder(context)
                        .setTitle("DAC Volume Scaling")
                        .setSingleChoiceItems(modes.map { it.displayName }.toTypedArray(), checked) { d, which ->
                            modes.getOrNull(which)?.let { UacDriverCoordinator.setVolumeMode(context, it) }
                            d.dismiss()
                            onRefresh()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            })
            volumeCard.addView(topRow)

            if (uacVolumeMode == DirectUacVolumeMode.Manual) {
                var percent = (uacManualVolume * 100f).roundToInt().coerceIn(0, 100)
                volumeCard.addView(spacer(context, palette, 8))
                val labelRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                labelRow.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_volume_up)
                    setTintCompat(palette.primary)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = LinearLayout.LayoutParams(palette.dp(18), palette.dp(18)).apply {
                        marginEnd = palette.dp(8)
                    }
                })
                labelRow.addView(TextView(context).apply {
                    text = "Manual volume"
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
                    setTextColor(palette.onSurfaceVariant)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                val pctView = TextView(context).apply {
                    text = "$percent%"
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
                    setTextColor(palette.primary)
                    fontFeatureSettings = "tnum"
                    SiliconTypeface.applyWeight(this, 700)
                }
                labelRow.addView(pctView)
                volumeCard.addView(labelRow)
                volumeCard.addView(spacer(context, palette, 6))

                val slider = ExpressiveSeekSliderView(context).apply {
                    valueFrom = 0f
                    valueTo = 100f
                    keyStep = 1f
                    value = percent.toFloat()
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                fun applyPercent(next: Int) {
                    percent = next.coerceIn(0, 100)
                    pctView.text = "$percent%"
                    slider.value = percent.toFloat()
                    UacDriverCoordinator.setManualVolume(context, percent / 100f)
                }
                slider.listener = object : ExpressiveSeekSliderView.Listener {
                    override fun onStartTrackingTouch(slider: ExpressiveSeekSliderView) = Unit
                    override fun onValueChanged(slider: ExpressiveSeekSliderView, value: Float, fromUser: Boolean) {
                        if (!fromUser) return
                        applyPercent(value.roundToInt())
                    }
                    override fun onStopTrackingTouch(slider: ExpressiveSeekSliderView) = Unit
                }
                val nudgeRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                fun makeNudge(iconRes: Int, cd: String, delta: Int, isStart: Boolean): View =
                    FrameLayout(context).apply {
                        isClickable = true
                        isFocusable = true
                        contentDescription = cd
                        background = xmlOutlinedRippleDrawable(
                            rippleColor = ColorUtils.setAlphaComponent(palette.primary, 31),
                            fillColor = Color.TRANSPARENT,
                            strokeColor = palette.outline,
                            strokeWidthPx = palette.dp(1).coerceAtLeast(1),
                            cornerRadiusPx = palette.dpf(12f)
                        )
                        addView(ImageView(context).apply {
                            setImageResource(iconRes)
                            setTintCompat(palette.primary)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            layoutParams = FrameLayout.LayoutParams(palette.dp(20), palette.dp(20), Gravity.CENTER)
                        })
                        layoutParams = LinearLayout.LayoutParams(palette.dp(44), palette.dp(40)).apply {
                            if (isStart) marginEnd = palette.dp(8) else marginStart = palette.dp(8)
                        }
                        setOnClickListener { applyPercent(percent + delta) }
                    }
                nudgeRow.addView(makeNudge(R.drawable.ic_remove, "Decrease volume", -1, isStart = true))
                nudgeRow.addView(slider)
                nudgeRow.addView(makeNudge(R.drawable.ic_add, "Increase volume", 1, isStart = false))
                volumeCard.addView(nudgeRow)
            }
            section.addView(volumeCard)
        }
        return section
    }

    private fun createSectionHeader(
        context: Context,
        palette: XmlDialogPalette,
        text: String,
        meta: String?
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        addView(TextView(context).apply {
            this.text = text
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_SectionLabel)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.primary)
            SiliconTypeface.applyWeight(this, 600, "label-large", 500)
            setPadding(palette.dp(4), 0, palette.dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (!meta.isNullOrBlank()) {
            addView(TextView(context).apply {
                this.text = meta
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(palette.onSurfaceVariant)
                fontFeatureSettings = "tnum"
                setPadding(palette.dp(4), 0, palette.dp(4), 0)
            })
        }
    }

    private fun createPillBadge(
        context: Context,
        palette: XmlDialogPalette,
        text: String,
        containerColor: Int,
        contentColor: Int,
        padHDp: Int,
        padVDp: Int
    ): TextView = TextView(context).apply {
        this.text = text
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(contentColor)
        SiliconTypeface.applyWeight(this, 600)
        setPadding(palette.dp(padHDp), palette.dp(padVDp), palette.dp(padHDp), palette.dp(padVDp))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = palette.dpf(999f)
            setColor(containerColor)
        }
    }

    private fun spacer(context: Context, palette: XmlDialogPalette, heightDp: Int): View =
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, palette.dp(heightDp))
        }

    private fun resolveSourceId(
        displayFile: File?,
        sourceId: String?,
        requestUrl: String?,
        cacheRoot: File
    ): String? {
        val direct = sourceId?.trim()?.takeIf { it.isNotBlank() } ?: requestUrl?.trim()?.takeIf { it.isNotBlank() }
        return if (direct != null && isRemoteUrl(direct)) {
            direct
        } else if (displayFile != null && isCachedRemoteSourceFile(displayFile)) {
            sourceIdForCachedFileName(cacheRoot, displayFile.name) ?: direct
        } else {
            direct
        }
    }

    private fun resolveFileName(
        displayFile: File?,
        resolvedSourceId: String?,
        sourceId: String?,
        requestUrl: String?
    ): String {
        val candidate = when {
            resolvedSourceId != null && isRemoteUrl(resolvedSourceId) -> {
                val leaf = resolvedSourceId.substringAfterLast('/').trim()
                decodePercentEncodedForDisplay(leaf) ?: leaf
            }
            displayFile != null -> {
                val stripped = stripRemoteCacheHashPrefix(displayFile.name)
                decodePercentEncodedForDisplay(stripped) ?: stripped
            }
            sourceId != null -> {
                val leaf = stripRemoteCacheHashPrefix(sourceId.substringAfterLast('/').trim())
                decodePercentEncodedForDisplay(leaf) ?: leaf
            }
            requestUrl != null -> {
                val leaf = stripRemoteCacheHashPrefix(requestUrl.substringAfterLast('/').trim())
                decodePercentEncodedForDisplay(leaf) ?: leaf
            }
            else -> "Unknown audio"
        }
        return if (candidate.isBlank() || candidate == "remote") {
            val fallbackLeaf = resolvedSourceId?.substringAfterLast('/')?.trim()
            fallbackLeaf?.let { decodePercentEncodedForDisplay(it) ?: it }
                ?.takeIf { it.isNotBlank() && it != "remote" } ?: candidate
        } else {
            candidate
        }
    }

    private fun resolveStorageSourceLabel(
        displayFile: File?,
        resolvedSourceId: String?,
        sourceId: String?,
        requestUrl: String?,
        cacheRoot: File
    ): String = when {
        isSmb(resolvedSourceId) || isSmb(sourceId) || isSmb(requestUrl) -> "SMB share"
        isHttp(resolvedSourceId) || isHttp(sourceId) || isHttp(requestUrl) -> "HTTP stream"
        displayFile != null && isCachedRemoteSourceFile(displayFile) -> {
            val cachedSource = sourceIdForCachedFileName(cacheRoot, displayFile.name)
            when {
                isSmb(cachedSource) -> "SMB share"
                isHttp(cachedSource) -> "HTTP stream"
                else -> "Local storage"
            }
        }
        else -> "Local storage"
    }

    private fun isRemoteUrl(value: String): Boolean = isSmb(value) || isHttp(value)
    private fun isSmb(value: String?): Boolean = value?.startsWith("smb://", ignoreCase = true) == true
    private fun isHttp(value: String?): Boolean =
        value?.startsWith("http://", ignoreCase = true) == true ||
            value?.startsWith("https://", ignoreCase = true) == true

    private fun formatBitrateForInspector(bitrateBps: Long, isVbr: Boolean): String {
        if (bitrateBps <= 0L) return ""
        val kbps = bitrateBps / 1000.0
        val prefix = if (isVbr) "~" else ""
        return if (kbps >= 1000) {
            String.format(Locale.US, "%s%.1f Mbps", prefix, kbps / 1000.0)
        } else {
            String.format(Locale.US, "%s%.0f kbps", prefix, kbps)
        }
    }

    private class SoftBurstView(context: Context, color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val dim = min(width, height).toFloat()
            if (dim <= 0f) return
            val center = dim / 2f
            val outer = center
            val inner = outer * 0.87f
            val steps = 96
            path.reset()
            for (i in 0..steps) {
                val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
                val radius = inner + (outer - inner) * (1f + cos(8f * angle)) / 2f
                val x = center + radius * cos(angle)
                val y = center + radius * sin(angle)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    /** Keeps connector rails and chevrons clear of stage-card clipping. */
    private class SignalChainContainerView(
        context: Context,
        private val palette: XmlDialogPalette,
        private val bitPerfectSeams: Boolean
    ) : FrameLayout(context) {
        private val railPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (bitPerfectSeams) {
                ColorUtils.setAlphaComponent(palette.primary, (0.72f * 255f).roundToInt())
            } else {
                ColorUtils.setAlphaComponent(palette.onSurfaceVariant, (0.32f * 255f).roundToInt())
            }
            strokeWidth = palette.dpf(2f)
            style = Paint.Style.STROKE
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.surfaceContainer
            style = Paint.Style.FILL
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.primaryContainer
            style = Paint.Style.FILL
        }
        private val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (bitPerfectSeams) {
                palette.onPrimaryContainer
            } else {
                ColorUtils.setAlphaComponent(palette.onSurfaceVariant, (0.70f * 255f).roundToInt())
            }
            strokeWidth = palette.dpf(if (bitPerfectSeams) 1.5f else 1.25f)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.MITER
            strokeMiter = 4f
        }
        private val chevronPath = Path()

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            val railX = palette.dpf(36f)
            val borderRadius = palette.dpf(if (bitPerfectSeams) 9f else 8f)
            val fillRadius = palette.dpf(if (bitPerfectSeams) 7f else 6f)
            val chevronHalfWidth = palette.dpf(if (bitPerfectSeams) 3f else 2.5f)
            val column = getChildAt(0) as? LinearLayout ?: return
            for (seam in 0 until column.childCount - 1) {
                val upperCard = column.getChildAt(seam)
                val lowerCard = column.getChildAt(seam + 1)
                val y = column.top + (upperCard.bottom + lowerCard.top) / 2f
                canvas.drawLine(railX, y - palette.dpf(14f), railX, y + palette.dpf(14f), railPaint)
                canvas.drawCircle(railX, y, borderRadius, borderPaint)
                if (bitPerfectSeams) {
                    canvas.drawCircle(railX, y, fillRadius, fillPaint)
                }
                chevronPath.reset()
                chevronPath.moveTo(railX - chevronHalfWidth, y - palette.dpf(2f))
                chevronPath.lineTo(railX, y + palette.dpf(2f))
                chevronPath.lineTo(railX + chevronHalfWidth, y - palette.dpf(2f))
                canvas.drawPath(chevronPath, chevronPaint)
            }
        }
    }

    private class WrappingChipLayout(
        context: Context,
        private val hGapPx: Int,
        private val vGapPx: Int
    ) : ViewGroup(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxWidth = MeasureSpec.getSize(widthMeasureSpec)
            var x = 0
            var y = 0
            var rowHeight = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                measureChild(
                    child,
                    MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                )
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (x > 0 && x + cw > maxWidth) {
                    x = 0
                    y += rowHeight + vGapPx
                    rowHeight = 0
                }
                x += cw + hGapPx
                if (ch > rowHeight) rowHeight = ch
            }
            setMeasuredDimension(maxWidth, y + rowHeight)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val maxWidth = r - l
            var x = 0
            var y = 0
            var rowHeight = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (x > 0 && x + cw > maxWidth) {
                    x = 0
                    y += rowHeight + vGapPx
                    rowHeight = 0
                }
                child.layout(x, y, x + cw, y + ch)
                x += cw + hGapPx
                if (ch > rowHeight) rowHeight = ch
            }
        }
    }

    private const val INACTIVE_BACKEND_LABEL = "AAudio"
    private const val BODY_SCROLL_TAG = "audioOutputDetailsScroll"
    private const val STAGE_CARD_HEIGHT_DP = 68
    private const val STAGE_CARD_GAP_DP = 4
}
