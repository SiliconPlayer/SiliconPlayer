package com.flopster101.siliconplayer.ui.xml.dialogs

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.flopster101.siliconplayer.AboutCatalog
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.audio.EffectChain
import com.flopster101.siliconplayer.audio.EffectChainScopeTarget
import com.flopster101.siliconplayer.audio.EffectDescriptor
import com.flopster101.siliconplayer.audio.EffectNode
import com.flopster101.siliconplayer.audio.EffectNodeIds
import com.flopster101.siliconplayer.audio.EffectParamDescriptor
import com.flopster101.siliconplayer.audio.EffectParamType
import com.flopster101.siliconplayer.audio.EffectPreset
import com.flopster101.siliconplayer.audio.SpatializerBackend
import com.flopster101.siliconplayer.audio.SpatializerConfig
import com.flopster101.siliconplayer.audio.createDefaultEffectNode
import com.flopster101.siliconplayer.audio.findEffectDescriptor
import com.flopster101.siliconplayer.audio.resolveInitialDialogScope
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.player.ExpressiveSeekSliderView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PRESET_EMPTY_ID = "__empty__"
private const val PRESET_CUSTOM_ID = "__custom__"

private val chipgoodizerPresetNames = listOf(
    "Commercial",
    "Safe",
    "Warm Chiptune",
    "Punchy Club",
    "Custom"
)

private val reverbPresetNames = listOf(
    "GM Plate",
    "GM Small Room",
    "GM Medium Room",
    "GM Large Room",
    "GM Medium Hall",
    "GM Large Hall",
    "Generic",
    "Padded Cell",
    "Room",
    "Bathroom",
    "Living Room",
    "Stone Room",
    "Auditorium",
    "Concert Hall",
    "Cave",
    "Arena",
    "Hangar",
    "Carpeted Hallway",
    "Hallway",
    "Stone Corridor",
    "Alley",
    "Forest",
    "City",
    "Mountains",
    "Quarry",
    "Plain",
    "Parking Lot",
    "Sewer Pipe",
    "Underwater"
)

internal data class AudioEffectsXmlSession(
    val hasActiveCore: Boolean = false,
    val hasActivePlaylist: Boolean = false,
    val hasActiveSong: Boolean = false,
    val currentCoreName: String? = null,
    val currentPlaylistName: String? = null,
    val currentSongName: String? = null,
    val selectedScope: EffectChainScopeTarget = EffectChainScopeTarget.Global,
    val masterVolumeDb: Float = 0f,
    val pluginVolumeDb: Float = 0f,
    val songVolumeDb: Float = 0f,
    val ignoreCoreVolumeForSong: Boolean = false,
    val globalChain: EffectChain = EffectChain.Empty,
    val coreChain: EffectChain? = null,
    val playlistChain: EffectChain? = null,
    val songChain: EffectChain? = null,
    val availableEffects: List<EffectDescriptor> = emptyList(),
    val bypassAllEffects: Boolean = false,
    val presets: List<EffectPreset> = emptyList(),
    val showSpatializer: Boolean = false,
    val spatializerConfig: SpatializerConfig = SpatializerConfig()
)

internal object AudioEffectsXmlDialog {

    fun show(
        context: Context,
        initial: AudioEffectsXmlSession,
        onPreviewChanged: (AudioEffectsXmlSession) -> Unit,
        onConfirm: (AudioEffectsXmlSession) -> Unit,
        onCancel: () -> Unit
    ): AlertDialog =
        Controller(context, initial, onPreviewChanged, onConfirm, onCancel).open()
}

private class Controller(
    private val context: Context,
    private val initial: AudioEffectsXmlSession,
    private val onPreviewChanged: (AudioEffectsXmlSession) -> Unit,
    private val onConfirm: (AudioEffectsXmlSession) -> Unit,
    private val onCancel: () -> Unit
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).roundToInt()
    private fun dpf(v: Float): Float = v * density

    private val radiusInner = dpf(4f)
    private val radiusSmall = dpf(8f)
    private val radiusCompact = dpf(10f)
    private val radiusControlCompact = dpf(12f)
    private val radiusControl = dpf(14f)
    private val radiusCard = dpf(16f)
    private val radiusPanel = dpf(20f)
    private val radiusSheet = dpf(28f)
    private val gapPx = dp(2)
    private val fastOutSlowIn = FastOutSlowInInterpolator()

    private val primary = appColor(androidx.appcompat.R.attr.colorPrimary)
    private val onSurface = matColor(com.google.android.material.R.attr.colorOnSurface, Color.WHITE)
    private val onSurfaceVariant = matColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY)
    private val surfaceContainer = matColorOr(
        com.google.android.material.R.attr.colorSurfaceContainer,
        com.google.android.material.R.attr.colorSurface
    )
    private val surfaceContainerLow = matColorOr(
        com.google.android.material.R.attr.colorSurfaceContainerLow,
        com.google.android.material.R.attr.colorSurfaceVariant
    )
    private val surfaceContainerHigh = matColorOr(
        com.google.android.material.R.attr.colorSurfaceContainerHigh,
        com.google.android.material.R.attr.colorSurfaceVariant
    )
    private val surfaceContainerHighest = matColorOr(
        com.google.android.material.R.attr.colorSurfaceContainerHighest,
        com.google.android.material.R.attr.colorSurfaceVariant
    )
    private val secondaryContainer = matColor(com.google.android.material.R.attr.colorSecondaryContainer, Color.DKGRAY)
    private val onSecondaryContainer = matColor(com.google.android.material.R.attr.colorOnSecondaryContainer, Color.WHITE)
    private val tertiaryContainer = matColor(com.google.android.material.R.attr.colorTertiaryContainer, Color.DKGRAY)
    private val onTertiaryContainer = matColor(com.google.android.material.R.attr.colorOnTertiaryContainer, Color.WHITE)
    private val outline = matColor(com.google.android.material.R.attr.colorOutline, Color.GRAY)
    private val outlineVariant = matColor(com.google.android.material.R.attr.colorOutlineVariant, Color.DKGRAY)
    private val errorColor = appColor(androidx.appcompat.R.attr.colorError)
    private val rippleColor = resolveRippleColor()

    private val tonalContext = ContextThemeWrapper(
        context,
        com.google.android.material.R.style.Widget_Material3_Button_TonalButton
    )
    private val textButtonContext = ContextThemeWrapper(
        context,
        com.google.android.material.R.style.Widget_Material3_Button_TextButton
    )
    private val outlinedButtonContext = ContextThemeWrapper(
        context,
        com.google.android.material.R.style.Widget_Material3_Button_OutlinedButton
    )

    private var temp: AudioEffectsXmlSession = initial
    private var selectedScope: EffectChainScopeTarget
    private val customSavedChains = HashMap<EffectChainScopeTarget, EffectChain>()
    private val selectedPresetIds = HashMap<EffectChainScopeTarget, String>()
    private val expandedNodeUids = HashSet<Long>()
    private val exitingNodeUids = HashSet<Long>()
    private var inputAnchorExpanded = false
    private var masterAnchorExpanded = false
    private var showAddEffectMenu = false

    private lateinit var scroll: MaxHeightScrollView
    private lateinit var content: LinearLayout
    private lateinit var dialog: AlertDialog
    private var confirmed = false
    private var dismissed = false
    private var menuAnchor: View? = null
    private var presetDropdownLabelView: TextView? = null
    private var deletePresetButtonView: FrameLayout? = null
    private var deletePresetIconView: ImageView? = null
    private var pipelineView: LinearLayout? = null
    private var nodesContainerView: LinearLayout? = null
    private val liveNodesList = ArrayList<EffectNode>()
    private val liveNodeCards = ArrayList<NodeCardHandle>()

    private class NodeCardHandle(
        val uid: Long,
        val card: MaterialCardView,
        val handleView: ImageView,
        val handleFrame: FrameLayout,
        var drawerBody: LinearLayout?,
        val chevron: ImageView,
        val textsContainer: View,
        val subtitleView: TextView,
        val switchView: MaterialSwitch,
        var isExpanded: Boolean,
        var dragCancel: (() -> Unit)? = null,
        var updateHandleState: (Int) -> Unit = {}
    )

    private class SliderControlBinding(
        val setValue: (Float) -> Unit,
        val setEnabled: (Boolean) -> Unit
    )

    init {
        customSavedChains[EffectChainScopeTarget.Global] = initial.globalChain
        customSavedChains[EffectChainScopeTarget.Core] = initial.coreChain ?: EffectChain.Empty
        customSavedChains[EffectChainScopeTarget.Playlist] = initial.playlistChain ?: EffectChain.Empty
        customSavedChains[EffectChainScopeTarget.Song] = initial.songChain ?: EffectChain.Empty
        selectedPresetIds[EffectChainScopeTarget.Global] = inferPresetId(initial.globalChain)
        selectedPresetIds[EffectChainScopeTarget.Core] = inferPresetId(initial.coreChain)
        selectedPresetIds[EffectChainScopeTarget.Playlist] = inferPresetId(initial.playlistChain)
        selectedPresetIds[EffectChainScopeTarget.Song] = inferPresetId(initial.songChain)
        selectedScope = resolveInitialDialogScope(
            savedScope = initial.selectedScope,
            hasActiveCore = initial.hasActiveCore,
            hasActivePlaylist = initial.hasActivePlaylist,
            hasActiveSong = initial.hasActiveSong,
            coreChain = initial.coreChain,
            playlistChain = initial.playlistChain,
            songChain = initial.songChain
        )
        temp = temp.copy(selectedScope = selectedScope)
    }

    private fun inferPresetId(chain: EffectChain?): String {
        val effective = chain ?: EffectChain.Empty
        if (effective == EffectChain.Empty) return PRESET_EMPTY_ID
        val matched = temp.presets.firstOrNull { it.chain == effective }
        return matched?.id ?: PRESET_CUSTOM_ID
    }

    private fun scopeDisplayLabel(target: EffectChainScopeTarget): String = when (target) {
        EffectChainScopeTarget.Global -> "Global"
        EffectChainScopeTarget.Core ->
            if (!temp.currentCoreName.isNullOrBlank()) "Current core (${temp.currentCoreName})" else "Current core"
        EffectChainScopeTarget.Playlist ->
            if (!temp.currentPlaylistName.isNullOrBlank()) "Playlist (${temp.currentPlaylistName})" else "Playlist"
        EffectChainScopeTarget.Song ->
            if (!temp.currentSongName.isNullOrBlank()) "Song (${temp.currentSongName})" else "Song"
    }

    private fun scopeChainOrNull(target: EffectChainScopeTarget): EffectChain? = when (target) {
        EffectChainScopeTarget.Global -> temp.globalChain
        EffectChainScopeTarget.Core -> temp.coreChain
        EffectChainScopeTarget.Playlist -> temp.playlistChain
        EffectChainScopeTarget.Song -> temp.songChain
    }

    private fun chainForScope(target: EffectChainScopeTarget): EffectChain =
        scopeChainOrNull(target) ?: EffectChain.Empty

    private fun currentChain(): EffectChain = chainForScope(selectedScope)

    private fun currentPresetId(): String =
        selectedPresetIds[selectedScope] ?: inferPresetId(scopeChainOrNull(selectedScope))

    private fun currentPresetLabel(): String {
        val id = currentPresetId()
        return when (id) {
            PRESET_EMPTY_ID -> "(empty)"
            PRESET_CUSTOM_ID -> "Custom"
            else -> temp.presets.firstOrNull { it.id == id }?.name ?: "Custom"
        }
    }

    private fun canDeleteCurrentPreset(): Boolean {
        val id = currentPresetId()
        val custom = customSavedChains[selectedScope] ?: EffectChain.Empty
        return (id == PRESET_CUSTOM_ID && custom != EffectChain.Empty) ||
            temp.presets.any { it.id == id }
    }

    private fun applyTemp(next: AudioEffectsXmlSession) {
        temp = next
        onPreviewChanged(temp)
    }

    private fun commitScopeChain(next: EffectChain?) {
        when (selectedScope) {
            EffectChainScopeTarget.Global -> temp = temp.copy(globalChain = next ?: EffectChain.Empty)
            EffectChainScopeTarget.Core -> if (temp.hasActiveCore) temp = temp.copy(coreChain = next)
            EffectChainScopeTarget.Playlist -> if (temp.hasActivePlaylist) temp = temp.copy(playlistChain = next)
            EffectChainScopeTarget.Song -> if (temp.hasActiveSong) temp = temp.copy(songChain = next)
        }
    }

    private fun mutateCurrentChain(next: EffectChain) {
        customSavedChains[selectedScope] = next
        selectedPresetIds[selectedScope] = if (next == EffectChain.Empty) PRESET_EMPTY_ID else PRESET_CUSTOM_ID
        commitScopeChain(next)
        applyTemp(temp)
        rebuild()
    }

    private fun mutateCurrentChainInPlace(next: EffectChain) {
        customSavedChains[selectedScope] = next
        selectedPresetIds[selectedScope] = if (next == EffectChain.Empty) PRESET_EMPTY_ID else PRESET_CUSTOM_ID
        commitScopeChain(next)
        presetDropdownLabelView?.text = currentPresetLabel()
        updateDeletePresetButtonState()
        applyTemp(temp)
    }

    private fun updateDeletePresetButtonState() {
        val btn = deletePresetButtonView ?: return
        val icon = deletePresetIconView ?: return
        val deleteEnabled = canDeleteCurrentPreset()
        btn.isEnabled = deleteEnabled
        btn.isClickable = deleteEnabled
        btn.isFocusable = deleteEnabled
        btn.background = if (deleteEnabled) {
            rippleDrawable(surfaceContainerLow, radiusControl)
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusControl
                setColor(surfaceContainerLow)
            }
        }
        btn.setOnClickListener(if (deleteEnabled) View.OnClickListener { onDeletePresetClicked() } else null)
        val deleteTint = if (deleteEnabled) errorColor else ColorUtils.setAlphaComponent(onSurfaceVariant, 89)
        icon.setTintCompat(deleteTint)
    }

    private fun ImageView.setTintCompat(color: Int) {
        imageTintList = ColorStateList.valueOf(color)
    }

    private fun inputSubtitleText(chain: EffectChain): String {
        val gain = when (selectedScope) {
            EffectChainScopeTarget.Core -> temp.pluginVolumeDb
            EffectChainScopeTarget.Song -> temp.songVolumeDb
            else -> chain.input.gainDb
        }
        return buildString {
            append("Dry signal • ")
            append(if (chain.input.mono) "Mono downmix" else "Stereo")
            append(" • ")
            append(formatDbLabel(gain))
        }
    }

    private fun masterSubtitleText(chain: EffectChain): String {
        val gain = if (selectedScope == EffectChainScopeTarget.Global) {
            temp.masterVolumeDb
        } else {
            chain.master.gainDb
        }
        return buildString {
            append("Final output • ")
            append(if (chain.master.mono) "Mono downmix" else "Stereo")
            append(" • ")
            append(formatDbLabel(gain))
        }
    }

    fun open(): AlertDialog {
        val dialogRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusSheet
                setColor(surfaceContainer)
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(6))
        }
        val titleView = TextView(context).apply {
            text = "Audio effects"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(onSurface)
            SiliconTypeface.applyWeight(this, 700, "title-large", 500)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerRow.addView(titleView)
        headerRow.addView(buildResetHeaderButton { confirmResetScope() })
        dialogRoot.addView(headerRow)

        scroll = MaxHeightScrollView(context).apply {
            maxHeightPx = scrollMaxHeightPx(context)
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        }
        content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        dialogRoot.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val footerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(18))
        }
        val btnCancel = MaterialButton(textButtonContext).apply {
            text = "Cancel"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(primary)
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(primary, 31))
            cornerRadius = dp(12)
            insetTop = 0
            insetBottom = 0
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(12), 0, dp(12), 0)
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { dialog.cancel() }
        }
        val btnDone = MaterialButton(tonalContext).apply {
            text = "Done"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(onSecondaryContainer)
            backgroundTintList = ColorStateList.valueOf(secondaryContainer)
            setIconResource(R.drawable.ic_check)
            iconSize = dp(18)
            iconPadding = dp(8)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconTint = ColorStateList.valueOf(onSecondaryContainer)
            cornerRadius = dp(12)
            insetTop = 0
            insetBottom = 0
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(20), 0, dp(24), 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
            setOnClickListener {
                confirmed = true
                onConfirm(temp.copy(selectedScope = selectedScope))
                dialog.dismiss()
            }
        }
        footerRow.addView(btnCancel)
        footerRow.addView(btnDone)
        dialogRoot.addView(footerRow)

        rebuild()

        dialog = MaterialAlertDialogBuilder(context)
            .setView(dialogRoot)
            .create()

        dialog.setOnDismissListener {
            if (dismissed) return@setOnDismissListener
            dismissed = true
            if (!confirmed) onCancel()
        }
        dialog.setOnCancelListener {
            if (!dismissed) {
                dismissed = true
                onCancel()
            }
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            val widthPx = computeAdaptiveDialogWidthPx(context)
            setLayout(widthPx, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        return dialog
    }

    private fun buildResetHeaderButton(onClick: () -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = rippleDrawable(Color.TRANSPARENT, radiusSmall)
            setOnClickListener { onClick() }
        }
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_refresh)
            setTintCompat(onSurface)
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(4) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        row.addView(TextView(context).apply {
            text = "Reset"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(onSurface)
            SiliconTypeface.applyWeight(this, 500)
        })
        return row
    }

    private fun rebuild() {
        val y = if (::scroll.isInitialized) scroll.scrollY else 0
        if (::content.isInitialized) {
            content.removeAllViews()
            exitingNodeUids.clear()
            buildInto(content)
            if (::scroll.isInitialized) {
                scroll.post { scroll.scrollTo(0, y) }
            }
        }
    }

    private fun buildInto(root: LinearLayout) {
        root.addView(buildScopeRow())
        root.addView(spacer(dp(8)))
        root.addView(buildPresetRow())
        root.addView(spacer(dp(12)))

        val isGlobal = selectedScope == EffectChainScopeTarget.Global
        root.addView(buildSwitchCard(
            title = "Bypass all effects",
            checked = temp.bypassAllEffects,
            enabled = true,
            isFirst = true,
            isLast = isGlobal
        ) { checked ->
            temp = temp.copy(bypassAllEffects = checked)
            applyTemp(temp)
            pipelineView?.animate()
                ?.alpha(if (checked) 0.45f else 1f)
                ?.setDuration(180L)
                ?.setInterpolator(fastOutSlowIn)
                ?.start()
        })
        if (!isGlobal) {
            val overrideLabel = when (selectedScope) {
                EffectChainScopeTarget.Core -> "Use custom chain for this core"
                EffectChainScopeTarget.Playlist -> "Use custom chain for this playlist"
                EffectChainScopeTarget.Song -> "Use custom chain for this song"
                else -> ""
            }
            val overridden = scopeChainOrNull(selectedScope) != null
            root.addView(spacer(gapPx))
            root.addView(buildSwitchCard(
                title = overrideLabel,
                checked = overridden,
                enabled = true,
                isFirst = false,
                isLast = true
            ) { enabled ->
                val custom = customSavedChains[selectedScope] ?: EffectChain.Empty
                commitScopeChain(if (enabled) custom.withFreshNodeUids() else null)
                selectedPresetIds[selectedScope] = if (enabled) {
                    inferPresetId(chainForScope(selectedScope))
                } else {
                    PRESET_EMPTY_ID
                }
                presetDropdownLabelView?.text = currentPresetLabel()
                updateDeletePresetButtonState()
                applyTemp(temp)
                refreshNodesContainerAnimated()
            })
        }

        root.addView(spacer(dp(10)))
        val pipeline = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            alpha = if (temp.bypassAllEffects) 0.45f else 1f
        }
        pipelineView = pipeline
        buildPipeline(pipeline)
        root.addView(pipeline)
    }

    private fun buildPipeline(parent: LinearLayout) {
        val chain = currentChain()

        var inputSubtitleView: TextView? = null
        parent.addView(buildAnchorCard(
            title = "Input",
            badge = "IN",
            subtitle = inputSubtitleText(chain),
            isFirst = true,
            isLast = false,
            initiallyExpanded = inputAnchorExpanded,
            onSubtitleViewReady = { inputSubtitleView = it },
            onExpandedChanged = { inputAnchorExpanded = it },
            drawer = { drawer ->
                when (selectedScope) {
                    EffectChainScopeTarget.Core -> drawer.addView(buildSliderRow(
                        label = "Core volume",
                        value = temp.pluginVolumeDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = temp.hasActiveCore
                    ) { v ->
                        temp = temp.copy(pluginVolumeDb = v)
                        inputSubtitleView?.text = inputSubtitleText(currentChain())
                        applyTemp(temp)
                    }.first)
                    EffectChainScopeTarget.Song -> {
                        drawer.addView(buildSliderRow(
                            label = "Song volume",
                            value = temp.songVolumeDb,
                            min = -20f,
                            max = 20f,
                            step = 1f,
                            valueText = { formatDbLabel(it) },
                            enabled = temp.hasActiveSong
                        ) { v ->
                            temp = temp.copy(songVolumeDb = v)
                            inputSubtitleView?.text = inputSubtitleText(currentChain())
                            applyTemp(temp)
                        }.first)
                        drawer.addView(spacer(dp(12)))
                        drawer.addView(buildSwitchRow(
                            title = "Ignore core volume for this song",
                            checked = temp.ignoreCoreVolumeForSong,
                            enabled = temp.hasActiveSong
                        ) { checked ->
                            temp = temp.copy(ignoreCoreVolumeForSong = checked)
                            applyTemp(temp)
                        }.first)
                    }
                    else -> drawer.addView(buildSliderRow(
                        label = "Gain",
                        value = chain.input.gainDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = true
                    ) { v ->
                        val next = currentChain().withInputGainDb(v)
                        mutateCurrentChainInPlace(next)
                        inputSubtitleView?.text = inputSubtitleText(next)
                    }.first)
                }
                drawer.addView(spacer(dp(12)))
                drawer.addView(buildSwitchRow(
                    title = "Mono downmix",
                    checked = currentChain().input.mono,
                    enabled = true
                ) { checked ->
                    val next = currentChain().withInputMono(checked)
                    mutateCurrentChainInPlace(next)
                    inputSubtitleView?.text = inputSubtitleText(next)
                }.first)
            }
        ))

        if (temp.showSpatializer) {
            parent.addView(spacer(gapPx))
            parent.addView(buildSpatializerCard())
        }

        val nodesContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        nodesContainerView = nodesContainer
        liveNodesList.clear()
        liveNodeCards.clear()
        liveNodesList.addAll(chain.nodes)
        liveNodesList.forEachIndexed { index, node ->
            val handle = buildNodeCardHandle(node, nodesContainer)
            handle.card.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0) topMargin = gapPx
            }
            liveNodeCards.add(handle)
            nodesContainer.addView(handle.card)
        }
        updateAllNodeHandleStates()
        nodesContainer.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = if (liveNodeCards.isNotEmpty()) gapPx else 0
        }
        parent.addView(nodesContainer)

        parent.addView(spacer(gapPx))
        parent.addView(buildAddEffectCard())

        parent.addView(spacer(gapPx))
        var masterSubtitleView: TextView? = null
        parent.addView(buildAnchorCard(
            title = "Master",
            badge = "OUT",
            subtitle = masterSubtitleText(chain),
            isFirst = false,
            isLast = true,
            initiallyExpanded = masterAnchorExpanded,
            onSubtitleViewReady = { masterSubtitleView = it },
            onExpandedChanged = { masterAnchorExpanded = it },
            drawer = { drawer ->
                if (selectedScope == EffectChainScopeTarget.Global) {
                    drawer.addView(buildSliderRow(
                        label = "Master volume",
                        value = temp.masterVolumeDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = true
                    ) { v ->
                        temp = temp.copy(masterVolumeDb = v)
                        masterSubtitleView?.text = masterSubtitleText(currentChain())
                        applyTemp(temp)
                    }.first)
                } else {
                    drawer.addView(buildSliderRow(
                        label = "Gain",
                        value = chain.master.gainDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = true
                    ) { v ->
                        val next = currentChain().withMasterGainDb(v)
                        mutateCurrentChainInPlace(next)
                        masterSubtitleView?.text = masterSubtitleText(next)
                    }.first)
                }
                drawer.addView(spacer(dp(12)))
                drawer.addView(buildSwitchRow(
                    title = "Mono downmix",
                    checked = currentChain().master.mono,
                    enabled = true
                ) { checked ->
                    val next = currentChain().withMasterMono(checked)
                    mutateCurrentChainInPlace(next)
                    masterSubtitleView?.text = masterSubtitleText(next)
                }.first)
            }
        ))
    }

    private fun refreshNodesContainerAnimated() {
        val nodesContainer = nodesContainerView ?: return
        val nextNodes = currentChain().nodes
        nodesContainer.removeAllViews()
        liveNodesList.clear()
        liveNodeCards.clear()
        liveNodesList.addAll(nextNodes)
        liveNodesList.forEachIndexed { index, node ->
            val handle = buildNodeCardHandle(node, nodesContainer)
            handle.card.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0) topMargin = gapPx
            }
            liveNodeCards.add(handle)
            nodesContainer.addView(handle.card)
        }
        (nodesContainer.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.topMargin = if (liveNodeCards.isNotEmpty()) gapPx else 0
            nodesContainer.layoutParams = lp
        }
        updateAllNodeHandleStates()
    }

    private fun updateAllNodeHandleStates() {
        val count = liveNodeCards.size
        liveNodeCards.forEach { it.updateHandleState(count) }
    }

    private fun appendNodeAnimated(newNode: EffectNode) {
        val nodesContainer = nodesContainerView ?: run {
            val chain = currentChain()
            mutateCurrentChain(chain.copy(nodes = chain.nodes + newNode))
            return
        }
        expandedNodeUids.add(newNode.uid)
        val chain = currentChain()
        mutateCurrentChainInPlace(chain.copy(nodes = chain.nodes + newNode))

        val isFirstNode = liveNodeCards.isEmpty()
        val handle = buildNodeCardHandle(newNode, nodesContainer)
        handle.card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = if (isFirstNode) 0 else gapPx
        }
        liveNodesList.add(newNode)
        liveNodeCards.add(handle)
        nodesContainer.addView(handle.card)
        if (isFirstNode) {
            (nodesContainer.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.topMargin = gapPx
                nodesContainer.layoutParams = lp
            }
        }
        updateAllNodeHandleStates()
        animateExpand(handle.card, durationMs = 220L)
    }

    private fun removeNodeAnimated(nodeUid: Long) {
        if (!exitingNodeUids.add(nodeUid)) return
        val handle = liveNodeCards.firstOrNull { it.uid == nodeUid } ?: run {
            exitingNodeUids.remove(nodeUid)
            val idx = currentChain().nodes.indexOfFirst { it.uid == nodeUid }
            if (idx >= 0) mutateCurrentChain(currentChain().removeNodeAt(idx))
            return
        }
        val nodesContainer = nodesContainerView ?: return
        animateCollapse(handle.card, durationMs = 200L, collapseTopMargin = true) {
            exitingNodeUids.remove(nodeUid)
            expandedNodeUids.remove(nodeUid)
            val cardIdx = liveNodeCards.indexOfFirst { it.uid == nodeUid }
            if (cardIdx >= 0) {
                liveNodeCards.removeAt(cardIdx)
                liveNodesList.removeAt(cardIdx)
                nodesContainer.removeView(handle.card)
            }
            liveNodeCards.forEachIndexed { idx, remaining ->
                (remaining.card.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    val wanted = if (idx > 0) gapPx else 0
                    if (lp.topMargin != wanted) {
                        lp.topMargin = wanted
                        remaining.card.layoutParams = lp
                    }
                }
            }
            (nodesContainer.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                val wanted = if (liveNodeCards.isNotEmpty()) gapPx else 0
                if (lp.topMargin != wanted) {
                    lp.topMargin = wanted
                    nodesContainer.layoutParams = lp
                }
            }
            updateAllNodeHandleStates()
            val chainIdx = currentChain().nodes.indexOfFirst { it.uid == nodeUid }
            if (chainIdx >= 0) {
                mutateCurrentChainInPlace(currentChain().removeNodeAt(chainIdx))
            }
        }
    }

    private fun buildScopeRow(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        val fieldColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        fieldColumn.addView(sectionLabel("Scope"))
        fieldColumn.addView(buildCompactDropdownField(scopeDisplayLabel(selectedScope)) {
            val available = buildList {
                add(EffectChainScopeTarget.Global)
                if (temp.hasActiveCore) add(EffectChainScopeTarget.Core)
                if (temp.hasActivePlaylist) add(EffectChainScopeTarget.Playlist)
                if (temp.hasActiveSong) add(EffectChainScopeTarget.Song)
            }
            showMenu(available.map { scopeDisplayLabel(it) }) { which ->
                selectedScope = available[which]
                temp = temp.copy(selectedScope = selectedScope)
                applyTemp(temp)
                rebuild()
            }
        })
        row.addView(fieldColumn)

        val btnCopy = MaterialButton(tonalContext).apply {
            text = "Copy from…"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 600)
            setTextColor(onSecondaryContainer)
            backgroundTintList = ColorStateList.valueOf(secondaryContainer)
            cornerRadius = dp(14)
            insetTop = 0
            insetBottom = 0
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(14), 0, dp(14), 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(38)
            ).apply { marginStart = dp(8) }
            setOnClickListener { showCopyFromScopeDialog() }
        }
        row.addView(btnCopy)
        return row
    }

    private fun buildPresetRow(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        val fieldColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        fieldColumn.addView(sectionLabel("Preset"))
        fieldColumn.addView(buildCompactDropdownField(
            text = currentPresetLabel(),
            onLabelViewReady = { presetDropdownLabelView = it }
        ) {
            val ids = buildList {
                add(PRESET_EMPTY_ID)
                add(PRESET_CUSTOM_ID)
                temp.presets.forEach { add(it.id) }
            }
            val labels = ids.map { id ->
                when (id) {
                    PRESET_EMPTY_ID -> "(empty)"
                    PRESET_CUSTOM_ID -> "Custom"
                    else -> temp.presets.firstOrNull { it.id == id }?.name ?: "Custom"
                }
            }
            showMenu(labels) { which -> selectPreset(ids[which]) }
        })
        row.addView(fieldColumn)

        val btnSave = compactActionIconButton(
            drawableRes = R.drawable.ic_save,
            description = "Save preset",
            enabled = true,
            tint = onSurfaceVariant
        ) { onSavePresetClicked() }
        btnSave.layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(8) }
        row.addView(btnSave)

        val deleteIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_delete_outline)
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val btnDelete = FrameLayout(context).apply {
            contentDescription = "Delete preset"
            addView(deleteIcon)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(8) }
        }
        deletePresetButtonView = btnDelete
        deletePresetIconView = deleteIcon
        updateDeletePresetButtonState()
        row.addView(btnDelete)
        return row
    }

    private fun buildCompactDropdownField(
        text: String,
        onLabelViewReady: ((TextView) -> Unit)? = null,
        onClick: () -> Unit
    ): View {
        val frame = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            background = rippleDrawable(surfaceContainerLow, radiusControl)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(38)
            )
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val labelView = TextView(context).apply {
            this.text = text
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(onSurface)
            SiliconTypeface.applyWeight(this, 500)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        onLabelViewReady?.invoke(labelView)
        row.addView(labelView)
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_keyboard_arrow_down)
            setTintCompat(onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        frame.addView(row)
        frame.setOnClickListener {
            menuAnchor = frame
            onClick()
        }
        return frame
    }

    private fun buildAnchorCard(
        title: String,
        badge: String,
        subtitle: String,
        isFirst: Boolean,
        isLast: Boolean,
        initiallyExpanded: Boolean,
        onSubtitleViewReady: (TextView) -> Unit,
        onExpandedChanged: (Boolean) -> Unit,
        drawer: (LinearLayout) -> Unit
    ): View {
        val card = groupedCard(isFirst = isFirst, isLast = isLast)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        card.addView(column)

        var expanded = initiallyExpanded
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isClickable = true
            isFocusable = true
            foreground = rippleOverlayDrawable(
                topRadius = if (isFirst) radiusPanel else radiusInner,
                bottomRadius = if (isLast && !expanded) radiusPanel else radiusInner
            )
        }
        header.addView(badgeView(badge, secondaryContainer, onSecondaryContainer))
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
        }
        texts.addView(TextView(context).apply {
            text = title
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            SiliconTypeface.applyWeight(this, 600, "title-small", 500)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val subtitleView = TextView(context).apply {
            text = subtitle
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(onSurfaceVariant)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        onSubtitleViewReady(subtitleView)
        texts.addView(subtitleView)
        header.addView(texts)
        val chevron = ImageView(context).apply {
            setImageResource(R.drawable.ic_keyboard_arrow_down)
            setTintCompat(onSurfaceVariant)
            rotation = if (expanded) 180f else 0f
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(10) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        header.addView(chevron)
        column.addView(header)

        val drawerColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(12))
            visibility = if (expanded) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        drawerColumn.addView(divider(outlineVariant, 0.45f))
        drawerColumn.addView(spacer(dp(12)))
        drawer(drawerColumn)
        column.addView(drawerColumn)

        header.setOnClickListener {
            expanded = !expanded
            onExpandedChanged(expanded)
            chevron.animate()
                .rotation(if (expanded) 180f else 0f)
                .setDuration(200L)
                .setInterpolator(fastOutSlowIn)
                .start()
            header.foreground = rippleOverlayDrawable(
                topRadius = if (isFirst) radiusPanel else radiusInner,
                bottomRadius = if (isLast && !expanded) radiusPanel else radiusInner
            )
            if (expanded) {
                animateExpand(drawerColumn, durationMs = 200L)
            } else {
                animateCollapse(drawerColumn, durationMs = 180L)
            }
        }
        return card
    }

    private fun buildSpatializerCard(): View {
        val card = groupedCard(isFirst = false, isLast = false)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        row.addView(badgeView("HRTF", tertiaryContainer, onTertiaryContainer))
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
                marginEnd = dp(10)
            }
        }
        val backendLabel = when (temp.spatializerConfig.backend) {
            SpatializerBackend.Off -> "Off"
            SpatializerBackend.LibSpatialAudio -> "libspatialaudio"
            SpatializerBackend.SteamAudio -> "Steam Audio"
        }
        texts.addView(TextView(context).apply {
            text = "Spatializer"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            SiliconTypeface.applyWeight(this, 600, "title-small", 500)
        })
        texts.addView(TextView(context).apply {
            text = if (temp.spatializerConfig.enabled) backendLabel else "$backendLabel · Bypassed"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(onSurfaceVariant)
        })
        row.addView(texts)
        row.addView(TextView(context).apply {
            text = "Configured in settings"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextColor(onSurfaceVariant)
        })
        card.addView(row)
        return card
    }

    private fun buildNodeCardHandle(
        initialNode: EffectNode,
        nodesContainer: LinearLayout
    ): NodeCardHandle {
        val nodeUid = initialNode.uid
        val descriptor = findEffectDescriptor(initialNode.id, temp.availableEffects)
        val versionLabel = effectVersionLabel(initialNode.id)
        val expanded = nodeUid in expandedNodeUids
        val card = groupedCard(
            isFirst = false,
            isLast = false,
            background = blendColors(surfaceContainerLow, secondaryContainer, 0.25f)
        )
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        card.addView(column)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(11), dp(16), dp(11))
        }

        val handleFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(34))
        }
        val handleIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_drag_handle)
            setTintCompat(onSurfaceVariant)
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
            contentDescription = "Drag to reorder"
        }
        handleFrame.addView(handleIcon)
        header.addView(handleFrame)

        val titleArea = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            isClickable = true
            isFocusable = true
            background = rippleDrawable(Color.TRANSPARENT, radiusCompact)
            setPadding(0, dp(2), 0, dp(2))
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            alpha = if (initialNode.enabled) 1f else 0.45f
        }
        texts.addView(TextView(context).apply {
            text = descriptor?.displayName ?: initialNode.id
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            SiliconTypeface.applyWeight(this, 600, "title-small", 500)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val subtitleView = TextView(context).apply {
            text = formatEffectNodeSubtitle(initialNode, descriptor, versionLabel)
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(onSurfaceVariant)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(subtitleView)
        titleArea.addView(texts)
        val chevron = ImageView(context).apply {
            setImageResource(R.drawable.ic_keyboard_arrow_down)
            setTintCompat(onSurfaceVariant)
            rotation = if (expanded) 180f else 0f
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(8) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        titleArea.addView(chevron)
        header.addView(titleArea)

        header.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(28)).apply {
                marginStart = dp(8)
                marginEnd = dp(12)
            }
            setBackgroundColor(ColorUtils.setAlphaComponent(onSurfaceVariant, 89))
        })

        val switchView = MaterialSwitch(context).apply {
            isChecked = initialNode.enabled
        }
        header.addView(switchView)
        column.addView(header)

        val drawerBody = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(12))
            visibility = if (expanded) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val paramBindings = HashMap<String, SliderControlBinding>()
        val enumLabelUpdaters = ArrayList<(EffectNode) -> Unit>()
        val enabledUpdaters = ArrayList<(Boolean) -> Unit>()

        val refreshNodeHeaderAndEnums: (EffectNode) -> Unit = { updatedNode ->
            subtitleView.text = formatEffectNodeSubtitle(updatedNode, descriptor, versionLabel)
            enumLabelUpdaters.forEach { it(updatedNode) }
        }

        val syncAllParamControls: (EffectNode) -> Unit = { updatedNode ->
            refreshNodeHeaderAndEnums(updatedNode)
            descriptor?.params.orEmpty().forEach { param ->
                val valNow = updatedNode.params[param.id] ?: param.defaultValue
                paramBindings[param.id]?.setValue?.invoke(valNow)
            }
        }

        drawerBody.addView(divider(outlineVariant, 0.45f))
        drawerBody.addView(spacer(dp(12)))
        descriptor?.params.orEmpty().forEach { param ->
            val rawValue = initialNode.params[param.id] ?: param.defaultValue
            val built = buildParamControl(
                nodeUid = nodeUid,
                effectId = initialNode.id,
                param = param,
                rawValue = rawValue,
                initiallyEnabled = initialNode.enabled,
                enumLabelUpdaters = enumLabelUpdaters,
                onSubtitleRefresh = refreshNodeHeaderAndEnums,
                onEnumOptionSelected = syncAllParamControls
            )
            drawerBody.addView(built.first)
            drawerBody.addView(spacer(dp(12)))
            built.second?.let { paramBindings[param.id] = it }
            enabledUpdaters.add(built.third)
        }
        if (descriptor?.supportsDryWet == true && descriptor.params.none { it.id == "mix" }) {
            val mixPercent = ((initialNode.params["mix"] ?: 1f) * 100f).roundToInt().coerceIn(0, 100)
            val mixRow = buildSliderRow(
                label = "Mix",
                value = mixPercent.toFloat(),
                min = 0f,
                max = 100f,
                step = 5f,
                valueText = { "${it.roundToInt()}%" },
                enabled = initialNode.enabled
            ) { pct ->
                val updated = mutateNodeParamNoRebuild(nodeUid, "mix", (pct / 100f).coerceIn(0f, 1f))
                if (updated != null) refreshNodeHeaderAndEnums(updated)
            }
            drawerBody.addView(mixRow.first)
            drawerBody.addView(spacer(dp(12)))
            paramBindings["mix"] = SliderControlBinding(
                setValue = { v -> mixRow.second.setValue((v * 100f).roundToInt().coerceIn(0, 100).toFloat()) },
                setEnabled = mixRow.second.setEnabled
            )
            enabledUpdaters.add(mixRow.second.setEnabled)
        }
        val monoSwitch = buildSwitchRow(
            title = "Mono downmix",
            checked = initialNode.options.mono,
            enabled = initialNode.enabled
        ) { mono ->
            val curIdx = currentChain().nodes.indexOfFirst { it.uid == nodeUid }
            if (curIdx >= 0) {
                mutateCurrentChainInPlace(currentChain().setNodeMonoAt(curIdx, mono))
            }
        }
        drawerBody.addView(monoSwitch.first)
        enabledUpdaters.add(monoSwitch.second)
        drawerBody.addView(spacer(dp(12)))
        drawerBody.addView(divider(outlineVariant, 0.25f))
        drawerBody.addView(spacer(dp(12)))

        val removeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val btnRemove = MaterialButton(outlinedButtonContext).apply {
            text = "Remove"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            SiliconTypeface.applyWeight(this, 600)
            setTextColor(errorColor)
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(errorColor, 31))
            cornerRadius = dp(12)
            insetTop = 0
            insetBottom = 0
            minimumHeight = 0
            minHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(14), 0, dp(14), 0)
            strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(errorColor, 97))
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(32)
            )
            setOnClickListener { removeNodeAnimated(nodeUid) }
        }
        removeRow.addView(btnRemove)
        drawerBody.addView(removeRow)
        column.addView(drawerBody)

        val handle = NodeCardHandle(
            uid = nodeUid,
            card = card,
            handleView = handleIcon,
            handleFrame = handleFrame,
            drawerBody = drawerBody,
            chevron = chevron,
            textsContainer = texts,
            subtitleView = subtitleView,
            switchView = switchView,
            isExpanded = expanded
        )

        val setExpandedState: (Boolean, Boolean) -> Unit = { nextExpanded, animate ->
            if (handle.isExpanded != nextExpanded) {
                handle.isExpanded = nextExpanded
                if (nextExpanded) expandedNodeUids.add(nodeUid) else expandedNodeUids.remove(nodeUid)
                if (animate) {
                    chevron.animate()
                        .rotation(if (nextExpanded) 180f else 0f)
                        .setDuration(200L)
                        .setInterpolator(fastOutSlowIn)
                        .start()
                    if (nextExpanded) {
                        animateExpand(drawerBody, durationMs = 200L)
                    } else {
                        animateCollapse(drawerBody, durationMs = 180L)
                    }
                } else {
                    chevron.animate().cancel()
                    chevron.rotation = if (nextExpanded) 180f else 0f
                    (drawerBody.tag as? ValueAnimator)?.cancel()
                    drawerBody.tag = null
                    drawerBody.visibility = if (nextExpanded) View.VISIBLE else View.GONE
                    drawerBody.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    drawerBody.alpha = 1f
                }
            }
        }

        titleArea.setOnClickListener {
            setExpandedState(!handle.isExpanded, true)
        }

        switchView.setOnCheckedChangeListener { _, checked ->
            val curIdx = currentChain().nodes.indexOfFirst { it.uid == nodeUid }
            if (curIdx >= 0) {
                val next = currentChain().setNodeEnabledAt(curIdx, checked)
                mutateCurrentChainInPlace(next)
                val updated = next.nodes.firstOrNull { it.uid == nodeUid }
                if (updated != null) {
                    val liveIdx = liveNodesList.indexOfFirst { it.uid == nodeUid }
                    if (liveIdx >= 0) liveNodesList[liveIdx] = updated
                    subtitleView.text = formatEffectNodeSubtitle(updated, descriptor, versionLabel)
                }
            }
            texts.animate()
                .alpha(if (checked) 1f else 0.45f)
                .setDuration(150L)
                .setInterpolator(fastOutSlowIn)
                .start()
            enabledUpdaters.forEach { it(checked) }
        }

        val disabledHandleTint = ColorUtils.setAlphaComponent(onSurfaceVariant, 82)
        val borderWidthPx = dpf(1.5f).roundToInt()
        var currentHandleTint = disabledHandleTint
        var tintAnim: ValueAnimator? = null

        fun animateHandleTint(targetColor: Int) {
            if (currentHandleTint == targetColor) return
            tintAnim?.cancel()
            val startColor = currentHandleTint
            tintAnim = ValueAnimator.ofArgb(startColor, targetColor).apply {
                duration = 120L
                interpolator = fastOutSlowIn
                addUpdateListener { anim ->
                    val c = anim.animatedValue as Int
                    currentHandleTint = c
                    handleIcon.setTintCompat(c)
                }
                start()
            }
        }

        handle.updateHandleState = { totalNodes ->
            val reorderEnabled = totalNodes > 1
            if (reorderEnabled) {
                animateHandleTint(onSurfaceVariant)
                var lastRawY = 0f
                var dragOffsetY = 0f
                var dragSwapRemainderY = 0f
                var activeDrag = false

                handleFrame.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            activeDrag = true
                            lastRawY = event.rawY
                            dragOffsetY = 0f
                            dragSwapRemainderY = 0f
                            scroll.requestDisallowInterceptTouchEvent(true)
                            if (handle.isExpanded) {
                                setExpandedState(false, false)
                            }
                            card.animate().cancel()
                            card.bringToFront()
                            card.cardElevation = dpf(4f)
                            card.strokeWidth = borderWidthPx
                            card.strokeColor = primary
                            animateHandleTint(primary)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!activeDrag) return@setOnTouchListener false
                            val dy = event.rawY - lastRawY
                            lastRawY = event.rawY
                            dragOffsetY += dy
                            dragSwapRemainderY += dy

                            var curIdx = liveNodesList.indexOfFirst { it.uid == nodeUid }
                            while (curIdx >= 0 && curIdx < liveNodesList.lastIndex) {
                                val nextCard = liveNodeCards[curIdx + 1].card
                                val step = nextCard.height + gapPx
                                if (step <= 0 || dragSwapRemainderY < step * 0.62f) break
                                swapNodesInPlace(curIdx, curIdx + 1, nodesContainer, -step * 0.42f)
                                dragSwapRemainderY -= step
                                dragOffsetY -= step
                                curIdx++
                            }
                            while (curIdx > 0) {
                                val prevCard = liveNodeCards[curIdx - 1].card
                                val step = prevCard.height + gapPx
                                if (step <= 0 || dragSwapRemainderY > -step * 0.62f) break
                                swapNodesInPlace(curIdx, curIdx - 1, nodesContainer, step * 0.42f)
                                dragSwapRemainderY += step
                                dragOffsetY += step
                                curIdx--
                            }
                            card.translationY = dragOffsetY
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            if (!activeDrag) return@setOnTouchListener false
                            activeDrag = false
                            scroll.requestDisallowInterceptTouchEvent(false)
                            card.strokeWidth = 0
                            card.cardElevation = 0f
                            animateHandleTint(if (liveNodeCards.size > 1) onSurfaceVariant else disabledHandleTint)
                            val changed = liveNodesList != currentChain().nodes
                            if (changed) {
                                mutateCurrentChainInPlace(currentChain().copy(nodes = liveNodesList.toList()))
                            }
                            card.animate()
                                .translationY(0f)
                                .setDuration(160L)
                                .setInterpolator(DecelerateInterpolator())
                                .start()
                            true
                        }
                        else -> false
                    }
                }
            } else {
                handleFrame.setOnTouchListener(null)
                animateHandleTint(disabledHandleTint)
            }
        }
        handleIcon.setTintCompat(disabledHandleTint)
        return handle
    }

    private fun swapNodesInPlace(
        fromIdx: Int,
        toIdx: Int,
        nodesContainer: LinearLayout,
        displacedStartY: Float
    ) {
        val movedNode = liveNodesList.removeAt(fromIdx)
        liveNodesList.add(toIdx, movedNode)
        val movedHandle = liveNodeCards.removeAt(fromIdx)
        liveNodeCards.add(toIdx, movedHandle)
        val displacedCard = liveNodeCards[fromIdx].card

        nodesContainer.removeView(movedHandle.card)
        nodesContainer.addView(movedHandle.card, toIdx)
        liveNodeCards.forEachIndexed { idx, h ->
            (h.card.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                val wanted = if (idx > 0) gapPx else 0
                if (lp.topMargin != wanted) {
                    lp.topMargin = wanted
                    h.card.layoutParams = lp
                }
            }
        }
        displacedCard.animate().cancel()
        displacedCard.translationY = displacedStartY
        displacedCard.animate()
            .translationY(0f)
            .setDuration(160L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        movedHandle.card.bringToFront()
    }

    private fun buildAddEffectCard(): View {
        val card = groupedCard(isFirst = false, isLast = false)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }
        val toggleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            minimumHeight = dp(48)
            background = rippleDrawable(Color.TRANSPARENT, radiusControlCompact)
            setPadding(0, dp(6), 0, dp(6))
        }
        toggleRow.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_add)
            setTintCompat(primary)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        toggleRow.addView(TextView(context).apply {
            text = "Add effect"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(primary)
            SiliconTypeface.applyWeight(this, 600, "title-small", 500)
        })
        column.addView(toggleRow)

        val listCard = MaterialCardView(context).apply {
            radius = radiusCard
            cardElevation = 0f
            strokeWidth = dp(1)
            strokeColor = outlineVariant
            setCardBackgroundColor(surfaceContainerHighest)
            visibility = if (showAddEffectMenu) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(4)
            }
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        temp.availableEffects.forEachIndexed { idx, descriptor ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                background = rippleDrawable(Color.TRANSPARENT, radiusControlCompact)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = gapPx
                }
                setOnClickListener {
                    val newNode = createDefaultEffectNode(descriptor.id, temp.availableEffects)
                        ?: return@setOnClickListener
                    showAddEffectMenu = false
                    animateCollapse(listCard, durationMs = 150L)
                    appendNodeAnimated(newNode)
                }
            }
            row.addView(TextView(context).apply {
                text = descriptor.displayName
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(onSurface)
                SiliconTypeface.applyWeight(this, 500)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_add)
                setTintCompat(primary)
                contentDescription = "Add ${descriptor.displayName}"
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
            })
            list.addView(row)
        }
        listCard.addView(list)
        column.addView(listCard)

        toggleRow.setOnClickListener {
            showAddEffectMenu = !showAddEffectMenu
            if (showAddEffectMenu) {
                animateExpand(listCard, durationMs = 180L)
            } else {
                animateCollapse(listCard, durationMs = 150L)
            }
        }
        card.addView(column)
        return card
    }

    private fun buildParamControl(
        nodeUid: Long,
        effectId: String,
        param: EffectParamDescriptor,
        rawValue: Float,
        initiallyEnabled: Boolean,
        enumLabelUpdaters: MutableList<(EffectNode) -> Unit>,
        onSubtitleRefresh: (EffectNode) -> Unit,
        onEnumOptionSelected: (EffectNode) -> Unit
    ): Triple<View, SliderControlBinding?, (Boolean) -> Unit> {
        return when (param.type) {
            EffectParamType.Bool -> {
                var updatingFromModel = false
                val pair = buildSwitchRow(
                    title = param.label,
                    checked = rawValue >= 0.5f,
                    enabled = initiallyEnabled
                ) { checked ->
                    if (updatingFromModel) return@buildSwitchRow
                    val updated = mutateNodeParamNoRebuild(nodeUid, param.id, if (checked) 1f else 0f)
                    if (updated != null) onSubtitleRefresh(updated)
                }
                val switch = pair.first.findViewWithTag<MaterialSwitch>("switch")
                val binding = SliderControlBinding(
                    setValue = { v ->
                        updatingFromModel = true
                        switch?.isChecked = v >= 0.5f
                        updatingFromModel = false
                    },
                    setEnabled = pair.second
                )
                Triple(pair.first, binding, pair.second)
            }

            EffectParamType.Enum -> {
                val maxIdx = (param.enumCount - 1).coerceAtLeast(param.maxValue.roundToInt()).coerceAtLeast(0)
                val names = when (effectId) {
                    EffectNodeIds.OPENMPT_REVERB -> reverbPresetNames
                    EffectNodeIds.CHIPGOODIZER -> chipgoodizerPresetNames
                    else -> (0..maxIdx).map { "Option $it" }
                }
                var isEnabled = initiallyEnabled
                val safeValue = rawValue.roundToInt().coerceIn(0, (names.size - 1).coerceAtLeast(0))
                val column = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                }
                val titleLabel = TextView(context).apply {
                    text = param.label
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                    setTextColor(onSurface)
                    SiliconTypeface.applyWeight(this, 500)
                }
                column.addView(titleLabel)
                column.addView(spacer(dp(4)))
                val field = FrameLayout(context).apply {
                    isClickable = isEnabled
                    isFocusable = isEnabled
                    background = outlinedRippleDrawable(
                        fillColor = surfaceContainerHigh,
                        strokeColor = outlineVariant,
                        strokeWidthPx = dp(1),
                        cornerRadiusPx = radiusControl
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(36)
                    )
                }
                val fieldRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), 0, dp(12), 0)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                val enumValueView = TextView(context).apply {
                    text = "$safeValue - ${names.getOrElse(safeValue) { "$safeValue" }}"
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                    setTextColor(onSurface)
                    SiliconTypeface.applyWeight(this, 500)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val enumChevron = ImageView(context).apply {
                    setImageResource(R.drawable.ic_keyboard_arrow_down)
                    setTintCompat(onSurfaceVariant)
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                enumLabelUpdaters.add { updatedNode ->
                    val nextIdx = (updatedNode.params[param.id] ?: param.defaultValue)
                        .roundToInt()
                        .coerceIn(0, (names.size - 1).coerceAtLeast(0))
                    enumValueView.text = "$nextIdx - ${names.getOrElse(nextIdx) { "$nextIdx" }}"
                }
                fieldRow.addView(enumValueView)
                fieldRow.addView(enumChevron)
                field.addView(fieldRow)
                field.setOnClickListener {
                    if (!isEnabled) return@setOnClickListener
                    menuAnchor = field
                    showMenu(names.mapIndexed { i, n -> "$i - $n" }) { which ->
                        val updated = mutateNodeParamNoRebuild(nodeUid, param.id, which.toFloat())
                        if (updated != null) {
                            onEnumOptionSelected(updated)
                        }
                    }
                }
                column.addView(field)

                val setEnabled: (Boolean) -> Unit = { enabledNow ->
                    isEnabled = enabledNow
                    field.isClickable = enabledNow
                    field.isFocusable = enabledNow
                    val alpha = if (enabledNow) 1f else 0.38f
                    titleLabel.alpha = alpha
                    enumValueView.alpha = alpha
                    enumChevron.alpha = alpha
                }
                setEnabled(initiallyEnabled)
                Triple(column, null, setEnabled)
            }

            EffectParamType.Int -> {
                val minInt = param.minValue.roundToInt()
                val maxInt = param.maxValue.roundToInt().coerceAtLeast(minInt)
                val stepInt = param.step.roundToInt().coerceAtLeast(1)
                val currentInt = rawValue.roundToInt().coerceIn(minInt, maxInt)
                val cleanLabel = when {
                    effectId == EffectNodeIds.OPENMPT_SURROUND && param.id == "delayMs" -> "Delay"
                    effectId == EffectNodeIds.OPENMPT_BITCRUSH && param.id == "bits" -> "Bit depth"
                    else -> param.label
                }
                val pair = buildSliderRow(
                    label = cleanLabel,
                    value = currentInt.toFloat(),
                    min = minInt.toFloat(),
                    max = maxInt.toFloat(),
                    step = stepInt.toFloat(),
                    valueText = { v ->
                        val vInt = v.roundToInt()
                        when {
                            effectId == EffectNodeIds.OPENMPT_BITCRUSH && param.id == "bits" -> "$vInt-bit"
                            param.id.endsWith("Ms") -> "$vInt ms"
                            else -> "$vInt"
                        }
                    },
                    enabled = initiallyEnabled
                ) { v ->
                    val updated = mutateNodeParamNoRebuild(nodeUid, param.id, v.roundToInt().toFloat())
                    if (updated != null) onSubtitleRefresh(updated)
                }
                Triple(pair.first, pair.second, pair.second.setEnabled)
            }

            EffectParamType.Float -> {
                val step = if (param.step > 0f) param.step else 0.5f
                val clamped = rawValue.coerceIn(param.minValue, param.maxValue)
                val cleanLabel = if (effectId == EffectNodeIds.GAIN && param.id == "gainDb") "Gain" else param.label
                val pair = buildSliderRow(
                    label = cleanLabel,
                    value = clamped,
                    min = param.minValue,
                    max = param.maxValue,
                    step = step,
                    valueText = { v ->
                        if (param.id.endsWith("Db", ignoreCase = true) ||
                            param.label.contains("dB", ignoreCase = true)
                        ) {
                            val sign = if (v > 0.05f) "+" else ""
                            String.format(Locale.US, "%s%.1f dB", sign, v)
                        } else {
                            String.format(Locale.US, "%.1f", v)
                        }
                    },
                    enabled = initiallyEnabled
                ) { v ->
                    val updated = mutateNodeParamNoRebuild(nodeUid, param.id, v)
                    if (updated != null) onSubtitleRefresh(updated)
                }
                Triple(pair.first, pair.second, pair.second.setEnabled)
            }
        }
    }

    private fun mutateNodeParamNoRebuild(nodeUid: Long, paramId: String, value: Float): EffectNode? {
        val chain = currentChain()
        val curIdx = chain.nodes.indexOfFirst { it.uid == nodeUid }
        if (curIdx < 0) return null
        val next = chain.setNodeParamAt(
            index = curIdx,
            paramId = paramId,
            value = value,
            descriptors = temp.availableEffects
        )
        mutateCurrentChainInPlace(next)
        val updated = next.nodes.firstOrNull { it.uid == nodeUid }
        if (updated != null) {
            val liveIdx = liveNodesList.indexOfFirst { it.uid == nodeUid }
            if (liveIdx >= 0) liveNodesList[liveIdx] = updated
        }
        return updated
    }

    private fun selectPreset(presetId: String) {
        selectedPresetIds[selectedScope] = presetId
        when (presetId) {
            PRESET_EMPTY_ID -> {
                val hasOverride = scopeChainOrNull(selectedScope) != null
                commitScopeChain(
                    if (selectedScope == EffectChainScopeTarget.Global || hasOverride) {
                        EffectChain.Empty
                    } else {
                        null
                    }
                )
            }
            PRESET_CUSTOM_ID -> {
                val restored = (customSavedChains[selectedScope] ?: EffectChain.Empty).withFreshNodeUids()
                commitScopeChain(restored)
            }
            else -> {
                val preset = temp.presets.firstOrNull { it.id == presetId } ?: return
                commitScopeChain(preset.chain.withFreshNodeUids())
            }
        }
        applyTemp(temp)
        rebuild()
    }

    private fun showCopyFromScopeDialog() {
        val otherScopes = buildList {
            if (selectedScope != EffectChainScopeTarget.Global) add(EffectChainScopeTarget.Global)
            if (temp.hasActiveCore && selectedScope != EffectChainScopeTarget.Core) add(EffectChainScopeTarget.Core)
            if (temp.hasActivePlaylist && selectedScope != EffectChainScopeTarget.Playlist) add(EffectChainScopeTarget.Playlist)
            if (temp.hasActiveSong && selectedScope != EffectChainScopeTarget.Song) add(EffectChainScopeTarget.Song)
        }
        if (otherScopes.isEmpty()) return
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(4))
        }
        lateinit var subDialog: AlertDialog
        otherScopes.forEachIndexed { idx, scope ->
            val count = chainForScope(scope).nodes.size
            val countText = when (count) {
                0 -> "Empty"
                1 -> "1 effect"
                else -> "$count effects"
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                background = rippleDrawable(surfaceContainer, radiusControlCompact)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = dp(6)
                }
                setOnClickListener {
                    subDialog.dismiss()
                    mutateCurrentChain(chainForScope(scope).withFreshNodeUids())
                }
            }
            row.addView(TextView(context).apply {
                text = scopeDisplayLabel(scope)
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(onSurface)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(12)
                }
            })
            row.addView(TextView(context).apply {
                text = countText
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
                setTextColor(onSurfaceVariant)
            })
            list.addView(row)
        }
        subDialog = MaterialAlertDialogBuilder(context)
            .setTitle("Copy chain from")
            .setView(list)
            .setPositiveButton("Cancel", null)
            .show()
    }

    private fun onSavePresetClicked() {
        val currentId = currentPresetId()
        val activePreset = temp.presets.firstOrNull { it.id == currentId }
        if (activePreset == null) {
            showSaveNewPresetDialog()
            return
        }
        val d = MaterialAlertDialogBuilder(context)
            .setTitle("Save preset")
            .setMessage("Overwrite \"${activePreset.name}\" or save as a new preset?")
            .setPositiveButton("Overwrite") { _, _ ->
                val updated = temp.presets.map { existing ->
                    if (existing.id == activePreset.id) {
                        existing.copy(chain = currentChain().withFreshNodeUids())
                    } else {
                        existing
                    }
                }
                temp = temp.copy(presets = updated)
                applyTemp(temp)
                rebuild()
            }
            .setNeutralButton("New preset") { _, _ ->
                showSaveNewPresetDialog()
            }
            .setNegativeButton("Cancel", null)
            .show()
        styleSubDialogConfirmTonal(d.getButton(AlertDialog.BUTTON_POSITIVE))
    }

    private fun showSaveNewPresetDialog() {
        val inputLayout = TextInputLayout(
            context,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            hint = "Preset name"
            setBoxCornerRadii(radiusControl, radiusControl, radiusControl, radiusControl)
        }
        val input = TextInputEditText(inputLayout.context).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        inputLayout.addView(
            input,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        val container = LinearLayout(context).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(
                inputLayout,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val d = MaterialAlertDialogBuilder(context)
            .setTitle("New preset")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val cleanName = input.text?.toString()?.trim().orEmpty()
                    .ifEmpty { "Preset ${temp.presets.size + 1}" }
                val newId = "preset_${System.currentTimeMillis()}"
                val newPreset = EffectPreset(
                    id = newId,
                    name = cleanName,
                    chain = currentChain().withFreshNodeUids()
                )
                temp = temp.copy(presets = temp.presets + newPreset)
                selectedPresetIds[selectedScope] = newId
                applyTemp(temp)
                rebuild()
            }
            .setNegativeButton("Cancel", null)
            .show()
        styleSubDialogConfirmTonal(d.getButton(AlertDialog.BUTTON_POSITIVE))
    }

    private fun onDeletePresetClicked() {
        if (!canDeleteCurrentPreset()) return
        val currentId = currentPresetId()
        val isCustom = currentId == PRESET_CUSTOM_ID
        val activePreset = temp.presets.firstOrNull { it.id == currentId }
        val dialogTitle = if (isCustom) "Clear Custom preset?" else "Delete preset?"
        val prompt = if (isCustom) {
            "Clear all changes in Custom and return it to empty?"
        } else {
            "Delete preset \"${activePreset?.name ?: ""}\"?"
        }
        val d = MaterialAlertDialogBuilder(context)
            .setTitle(dialogTitle)
            .setMessage(prompt)
            .setPositiveButton(if (isCustom) "Clear" else "Delete") { _, _ ->
                if (isCustom) {
                    customSavedChains[selectedScope] = EffectChain.Empty
                    selectedPresetIds[selectedScope] = PRESET_EMPTY_ID
                    commitScopeChain(
                        if (selectedScope == EffectChainScopeTarget.Global) EffectChain.Empty else null
                    )
                } else if (activePreset != null) {
                    temp = temp.copy(presets = temp.presets.filterNot { it.id == activePreset.id })
                    EffectChainScopeTarget.entries.forEach { target ->
                        if (selectedPresetIds[target] == activePreset.id) {
                            val activeTargetChain = chainForScope(target)
                            customSavedChains[target] = activeTargetChain
                            selectedPresetIds[target] =
                                if (activeTargetChain == EffectChain.Empty) PRESET_EMPTY_ID else PRESET_CUSTOM_ID
                        }
                    }
                }
                applyTemp(temp)
                rebuild()
            }
            .setNegativeButton("Cancel", null)
            .show()
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(errorColor)
    }

    private fun confirmResetScope() {
        val scopeKey = "scope_${selectedScope.storageKey}"
        val label = when (scopeKey) {
            "scope_core" -> "effect chain and volume for the current core"
            "scope_playlist" -> "effect chain for the active playlist"
            "scope_song" -> "effect chain and volume for the current song"
            else -> "Global effect chain and Master volume"
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Confirm reset")
            .setMessage("Reset $label?")
            .setPositiveButton("Reset") { _, _ ->
                when (scopeKey) {
                    "scope_core" -> temp = temp.copy(pluginVolumeDb = 0f, coreChain = null)
                    "scope_playlist" -> temp = temp.copy(playlistChain = null)
                    "scope_song" -> temp = temp.copy(songVolumeDb = 0f, ignoreCoreVolumeForSong = false, songChain = null)
                    else -> temp = temp.copy(masterVolumeDb = 0f, globalChain = EffectChain.Empty)
                }
                customSavedChains[selectedScope] = EffectChain.Empty
                selectedPresetIds[selectedScope] = PRESET_EMPTY_ID
                applyTemp(temp)
                rebuild()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun styleSubDialogConfirmTonal(button: android.widget.Button?) {
        val mb = button as? MaterialButton ?: return
        mb.backgroundTintList = ColorStateList.valueOf(secondaryContainer)
        mb.setTextColor(onSecondaryContainer)
        mb.cornerRadius = dp(12)
        mb.setPadding(dp(16), mb.paddingTop, dp(16), mb.paddingBottom)
    }

    private fun showMenu(labels: List<String>, onSelect: (Int) -> Unit) {
        if (labels.isEmpty()) return
        val anchor = menuAnchor ?: content
        val popup = PopupMenu(context, anchor)
        labels.forEachIndexed { index, label ->
            popup.menu.add(0, index, index, label)
        }
        popup.setOnMenuItemClickListener { item ->
            onSelect(item.itemId)
            true
        }
        popup.show()
        menuAnchor = null
    }

    private fun buildSwitchCard(
        title: String,
        checked: Boolean,
        enabled: Boolean,
        isFirst: Boolean,
        isLast: Boolean,
        onChange: (Boolean) -> Unit
    ): View {
        val card = groupedCard(isFirst = isFirst, isLast = isLast)
        card.addView(
            buildSwitchRow(
                title = title,
                checked = checked,
                enabled = enabled,
                horizontalPaddingDp = 16,
                verticalPaddingDp = 10,
                onChange = onChange
            ).first
        )
        return card
    }

    private fun buildSwitchRow(
        title: String,
        checked: Boolean,
        enabled: Boolean = true,
        horizontalPaddingDp: Int = 0,
        verticalPaddingDp: Int = 0,
        onChange: (Boolean) -> Unit
    ): Pair<View, (Boolean) -> Unit> {
        var isEnabled = enabled
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                dp(horizontalPaddingDp),
                dp(verticalPaddingDp),
                dp(horizontalPaddingDp),
                dp(verticalPaddingDp)
            )
            alpha = if (enabled) 1f else 0.38f
            isClickable = enabled
            isFocusable = enabled
            background = rippleDrawable(Color.TRANSPARENT, radiusControlCompact)
        }
        row.addView(TextView(context).apply {
            text = title
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            SiliconTypeface.applyWeight(this, 600, "title-small", 500)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            }
        })
        val switch = MaterialSwitch(context).apply {
            tag = "switch"
            this.isEnabled = enabled
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        row.addView(switch)
        row.setOnClickListener {
            if (isEnabled) switch.toggle()
        }
        val setEnabled: (Boolean) -> Unit = { nextEnabled ->
            isEnabled = nextEnabled
            row.isClickable = nextEnabled
            row.isFocusable = nextEnabled
            switch.isEnabled = nextEnabled
            row.animate()
                .alpha(if (nextEnabled) 1f else 0.38f)
                .setDuration(150L)
                .setInterpolator(fastOutSlowIn)
                .start()
        }
        return row to setEnabled
    }

    private fun buildSliderRow(
        label: String,
        value: Float,
        min: Float,
        max: Float,
        step: Float,
        valueText: (Float) -> String,
        enabled: Boolean,
        onValueChange: (Float) -> Unit
    ): Pair<View, SliderControlBinding> {
        var isEnabled = enabled
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val range = max - min
        val safeStep = if (step > 0f) step else 0.5f

        fun snap(v: Float): Float {
            val clamped = v.coerceIn(min, max)
            val snapped = ((clamped / safeStep).roundToInt() * safeStep)
            return snapped.coerceIn(min, max)
        }

        val initial = snap(value)
        var current = initial

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labelView = TextView(context).apply {
            text = label
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(onSurface)
            alpha = if (enabled) 1f else 0.38f
            SiliconTypeface.applyWeight(this, 500)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueLabel = TextView(context).apply {
            text = valueText(initial)
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            setTextColor(primary)
            alpha = if (enabled) 1f else 0.38f
            SiliconTypeface.applyWeight(this, 700)
        }
        topRow.addView(labelView)
        topRow.addView(valueLabel)
        wrapper.addView(topRow)

        if (range > 0.001f) {
            wrapper.addView(spacer(dp(4)))
            val sliderRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val slider = ExpressiveSeekSliderView(context).apply {
                this.isEnabled = enabled
                valueFrom = min
                valueTo = max
                keyStep = safeStep
                this.value = initial
                setTrackColors(active = primary, inactive = surfaceContainerHighest, thumb = primary)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(8)
                    marginEnd = dp(8)
                }
            }

            lateinit var btnDec: View
            lateinit var btnInc: View
            lateinit var iconDec: ImageView
            lateinit var iconInc: ImageView

            fun updateStepButtons() {
                val decEnabled = isEnabled && current > min + 0.0001f
                val incEnabled = isEnabled && current < max - 0.0001f
                btnDec.isEnabled = decEnabled
                btnInc.isEnabled = incEnabled
                btnDec.isClickable = decEnabled
                btnInc.isClickable = incEnabled
                btnDec.alpha = if (decEnabled) 1f else 0.38f
                btnInc.alpha = if (incEnabled) 1f else 0.38f
                iconDec.setTintCompat(if (decEnabled) onSurface else onSurfaceVariant)
                iconInc.setTintCompat(if (incEnabled) onSurface else onSurfaceVariant)
            }

            fun applyValue(next: Float, notify: Boolean) {
                val snapped = snap(next)
                current = snapped
                slider.value = snapped
                valueLabel.text = valueText(snapped)
                updateStepButtons()
                if (notify) onValueChange(snapped)
            }

            val decPair = stepIconButton(R.drawable.ic_remove, "Decrease $label") {
                if (isEnabled) applyValue(current - safeStep, notify = true)
            }
            btnDec = decPair.first
            iconDec = decPair.second

            val incPair = stepIconButton(R.drawable.ic_add, "Increase $label") {
                if (isEnabled) applyValue(current + safeStep, notify = true)
            }
            btnInc = incPair.first
            iconInc = incPair.second

            slider.listener = object : ExpressiveSeekSliderView.Listener {
                override fun onStartTrackingTouch(slider: ExpressiveSeekSliderView) = Unit
                override fun onValueChanged(slider: ExpressiveSeekSliderView, value: Float, fromUser: Boolean) {
                    if (!fromUser) return
                    val snapped = snap(value)
                    slider.value = snapped
                    if (snapped != current) {
                        current = snapped
                        valueLabel.text = valueText(snapped)
                        updateStepButtons()
                        onValueChange(snapped)
                    }
                }
                override fun onStopTrackingTouch(slider: ExpressiveSeekSliderView) {
                    slider.value = current
                }
            }

            updateStepButtons()
            sliderRow.addView(btnDec)
            sliderRow.addView(slider)
            sliderRow.addView(btnInc)
            wrapper.addView(sliderRow)

            val binding = SliderControlBinding(
                setValue = { v -> applyValue(v, notify = false) },
                setEnabled = { nextEnabled ->
                    isEnabled = nextEnabled
                    slider.isEnabled = nextEnabled
                    val targetAlpha = if (nextEnabled) 1f else 0.38f
                    labelView.animate().alpha(targetAlpha).setDuration(150L).setInterpolator(fastOutSlowIn).start()
                    valueLabel.animate().alpha(targetAlpha).setDuration(150L).setInterpolator(fastOutSlowIn).start()
                    updateStepButtons()
                }
            )
            return wrapper to binding
        } else {
            val tv = TextView(context).apply {
                text = valueText(initial)
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(onSurfaceVariant)
            }
            wrapper.addView(tv)
            val binding = SliderControlBinding(
                setValue = { v -> tv.text = valueText(snap(v)) },
                setEnabled = { nextEnabled ->
                    val targetAlpha = if (nextEnabled) 1f else 0.38f
                    labelView.alpha = targetAlpha
                    valueLabel.alpha = targetAlpha
                    tv.alpha = targetAlpha
                }
            )
            return wrapper to binding
        }
    }

    private fun animateExpand(view: View, durationMs: Long = 200L, onEnd: (() -> Unit)? = null) {
        (view.tag as? ValueAnimator)?.cancel()
        view.visibility = View.VISIBLE
        val parentWidth = (view.parent as? View)?.width?.takeIf { it > 0 }
            ?: (content.width - content.paddingLeft - content.paddingRight).coerceAtLeast(1)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val targetHeight = view.measuredHeight
        if (targetHeight <= 0) {
            view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            view.alpha = 1f
            onEnd?.invoke()
            return
        }
        view.layoutParams.height = 0
        view.alpha = 0f
        view.requestLayout()
        val animator = ValueAnimator.ofInt(0, targetHeight).apply {
            duration = durationMs
            interpolator = fastOutSlowIn
            addUpdateListener { anim ->
                val h = anim.animatedValue as Int
                val lp = view.layoutParams
                lp.height = h
                view.layoutParams = lp
                view.alpha = (anim.animatedFraction * 1.2f).coerceIn(0f, 1f)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    view.tag = null
                    if (!cancelled) {
                        view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                        view.alpha = 1f
                        view.requestLayout()
                        onEnd?.invoke()
                    }
                }
            })
        }
        view.tag = animator
        animator.start()
    }

    private fun animateCollapse(
        view: View,
        durationMs: Long = 180L,
        collapseTopMargin: Boolean = false,
        onEnd: (() -> Unit)? = null
    ) {
        (view.tag as? ValueAnimator)?.cancel()
        val startHeight = view.height
        if (startHeight <= 0 || view.visibility != View.VISIBLE) {
            view.visibility = View.GONE
            view.alpha = 0f
            onEnd?.invoke()
            return
        }
        val startAlpha = view.alpha
        val startTopMargin = (view.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = fastOutSlowIn
            addUpdateListener { anim ->
                val f = anim.animatedFraction
                val lp = view.layoutParams
                lp.height = (startHeight * (1f - f)).roundToInt()
                if (collapseTopMargin && lp is ViewGroup.MarginLayoutParams) {
                    lp.topMargin = (startTopMargin * (1f - f)).roundToInt()
                }
                view.layoutParams = lp
                view.alpha = (startAlpha * (1f - f * 1.25f)).coerceIn(0f, 1f)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    view.tag = null
                    if (!cancelled) {
                        view.visibility = View.GONE
                        val lp = view.layoutParams
                        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                        if (collapseTopMargin && lp is ViewGroup.MarginLayoutParams) {
                            lp.topMargin = startTopMargin
                        }
                        view.layoutParams = lp
                        view.alpha = 1f
                        onEnd?.invoke()
                    }
                }
            })
        }
        view.tag = animator
        animator.start()
    }

    private fun stepIconButton(
        drawableRes: Int,
        description: String,
        onClick: () -> Unit
    ): Pair<View, ImageView> {
        val frame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
            background = outlinedRippleDrawable(
                fillColor = Color.TRANSPARENT,
                strokeColor = outline,
                strokeWidthPx = dp(1),
                cornerRadiusPx = radiusSmall
            )
            contentDescription = description
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val icon = ImageView(context).apply {
            setImageResource(drawableRes)
            setTintCompat(onSurface)
            layoutParams = FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        frame.addView(icon)
        return frame to icon
    }

    private fun compactActionIconButton(
        drawableRes: Int,
        description: String,
        enabled: Boolean,
        tint: Int,
        onClick: () -> Unit
    ): View {
        val frame = FrameLayout(context).apply {
            isEnabled = enabled
            isClickable = enabled
            isFocusable = enabled
            contentDescription = description
            background = if (enabled) {
                rippleDrawable(surfaceContainerLow, radiusControl)
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusControl
                    setColor(surfaceContainerLow)
                }
            }
            if (enabled) {
                setOnClickListener { onClick() }
            }
        }
        frame.addView(ImageView(context).apply {
            setImageResource(drawableRes)
            setTintCompat(tint)
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        return frame
    }

    private fun sectionLabel(text: String): TextView = TextView(context).apply {
        this.text = text
        TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_SectionLabel)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(primary)
        SiliconTypeface.applyWeight(this, 600, "label-large", 500)
        setPadding(dp(4), 0, dp(4), dp(4))
    }

    private fun badgeView(text: String, bg: Int, fg: Int): TextView = TextView(context).apply {
        this.text = text
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        SiliconTypeface.applyWeight(this, 700)
        setTextColor(fg)
        gravity = Gravity.CENTER
        setPadding(dp(7), dp(3), dp(7), dp(3))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusCompact
            setColor(bg)
        }
    }

    private fun groupedCard(
        isFirst: Boolean,
        isLast: Boolean,
        background: Int = surfaceContainerLow
    ): MaterialCardView {
        val top = if (isFirst) radiusPanel else radiusInner
        val bottom = if (isLast) radiusPanel else radiusInner
        return MaterialCardView(context).apply {
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(background)
            shapeAppearanceModel = ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, top)
                .setTopRightCorner(CornerFamily.ROUNDED, top)
                .setBottomLeftCorner(CornerFamily.ROUNDED, bottom)
                .setBottomRightCorner(CornerFamily.ROUNDED, bottom)
                .build()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun rippleDrawable(fillColor: Int, cornerRadiusPx: Float): RippleDrawable {
        val content = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(fillColor)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    private fun rippleOverlayDrawable(topRadius: Float, bottomRadius: Float): RippleDrawable {
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(
                topRadius, topRadius,
                topRadius, topRadius,
                bottomRadius, bottomRadius,
                bottomRadius, bottomRadius
            )
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask)
    }

    private fun outlinedRippleDrawable(
        fillColor: Int,
        strokeColor: Int,
        strokeWidthPx: Int,
        cornerRadiusPx: Float
    ): RippleDrawable {
        val content = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(fillColor)
            setStroke(strokeWidthPx, strokeColor)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    private fun divider(color: Int, alpha: Float): View = View(context).apply {
        val a = (Color.alpha(color) * alpha).roundToInt().coerceIn(0, 255)
        setBackgroundColor(ColorUtils.setAlphaComponent(color, a))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(1)
        )
    }

    private fun spacer(heightPx: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            heightPx
        )
    }

    private fun resolveRippleColor(): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(android.R.attr.colorControlHighlight, tv, true)) {
            if (tv.resourceId != 0) context.getColorCompat(tv.resourceId) else tv.data
        } else {
            ColorUtils.setAlphaComponent(onSurface, 31)
        }
    }

    private fun Context.getColorCompat(resId: Int): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) getColor(resId)
        else @Suppress("DEPRECATION") resources.getColor(resId)

    private fun appColor(attr: Int): Int =
        MaterialColors.getColor(context, attr, Color.BLACK)

    private fun matColor(attr: Int, fallback: Int): Int =
        runCatching { MaterialColors.getColor(context, attr, fallback) }.getOrDefault(fallback)

    private fun matColorOr(primaryAttr: Int, fallbackAttr: Int): Int =
        runCatching { MaterialColors.getColor(context, primaryAttr, 0) }
            .getOrNull()
            ?.takeIf { it != 0 }
            ?: matColor(fallbackAttr, Color.DKGRAY)

    private fun blendColors(a: Int, b: Int, fraction: Float): Int =
        ColorUtils.blendARGB(a, b, fraction.coerceIn(0f, 1f))

    private fun formatDbLabel(valueDb: Float): String {
        val clean = if (abs(valueDb) < 0.05f) 0f else valueDb
        return String.format(Locale.US, "%.1f dB", clean)
    }

    private fun effectVersionLabel(effectId: String): String? {
        val entityId = when {
            effectId == EffectNodeIds.CHIPGOODIZER -> "lib.chipgoodizer"
            effectId.startsWith("openmpt.") -> "core.libopenmpt"
            else -> return null
        }
        return AboutCatalog.resolveVersion(entityId)?.takeIf { it.isNotBlank() }
    }

    private fun formatParamValue(param: EffectParamDescriptor, value: Float): String =
        if (param.isInteger) {
            "${param.label} ${value.roundToInt()}"
        } else {
            String.format(Locale.US, "%s %.1f", param.label, value)
        }

    private fun formatEffectNodeSubtitle(
        node: EffectNode,
        descriptor: EffectDescriptor?,
        versionLabel: String?
    ): String {
        val parts = ArrayList<String>()
        parts.add(if (node.enabled) "Enabled" else "Disabled")
        versionLabel?.let(parts::add)
        when (node.id) {
            EffectNodeIds.CHIPGOODIZER -> {
                val preset = (node.params["preset"] ?: 3f).roundToInt()
                    .coerceIn(0, chipgoodizerPresetNames.lastIndex)
                parts.add(chipgoodizerPresetNames[preset])
            }
            EffectNodeIds.OPENMPT_BASS -> {
                val depth = (node.params["depth"] ?: 2f).roundToInt()
                val range = (node.params["range"] ?: 2f).roundToInt()
                parts.add("Depth $depth")
                parts.add("Range $range")
            }
            EffectNodeIds.OPENMPT_SURROUND -> {
                val depth = (node.params["depth"] ?: 8f).roundToInt()
                val delay = (node.params["delayMs"] ?: 20f).roundToInt()
                parts.add("Depth $depth")
                parts.add("$delay ms")
            }
            EffectNodeIds.OPENMPT_REVERB -> {
                val depth = (node.params["depth"] ?: 8f).roundToInt()
                val preset = (node.params["preset"] ?: 0f).roundToInt()
                    .coerceIn(0, reverbPresetNames.lastIndex)
                parts.add(reverbPresetNames[preset])
                parts.add("Depth $depth")
            }
            EffectNodeIds.OPENMPT_BITCRUSH -> {
                val bits = (node.params["bits"] ?: 16f).roundToInt()
                parts.add("$bits-bit")
            }
            EffectNodeIds.GAIN -> {
                val db = node.params["gainDb"] ?: 0f
                val sign = if (db > 0.05f) "+" else ""
                parts.add(String.format(Locale.US, "%s%.1f dB", sign, db))
            }
            else -> {
                descriptor?.params?.firstOrNull()?.let { param ->
                    parts.add(formatParamValue(param, node.params[param.id] ?: param.defaultValue))
                }
            }
        }
        return parts.joinToString(" • ")
    }
}

private fun computeAdaptiveDialogWidthPx(context: Context): Int {
    val config = context.resources.configuration
    val density = context.resources.displayMetrics.density
    val screenWidthPx = context.resources.displayMetrics.widthPixels
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (!isLandscape) {
        return (screenWidthPx * 0.92f).roundToInt().coerceAtMost((520f * density).roundToInt())
    }
    val screenWidthDp = config.screenWidthDp
    val fraction = when {
        screenWidthDp >= 1400 -> 0.50f
        screenWidthDp >= 1100 -> 0.56f
        screenWidthDp >= 840 -> 0.62f
        else -> 0.68f
    }
    val maxWidthDp = when {
        screenWidthDp >= 1400 -> 900f
        screenWidthDp >= 1100 -> 860f
        else -> 800f
    }
    return (screenWidthPx * fraction).roundToInt().coerceAtMost((maxWidthDp * density).roundToInt())
}

private fun scrollMaxHeightPx(context: Context): Float {
    val metrics = context.resources.displayMetrics
    return (metrics.heightPixels * 0.72f).coerceAtMost(760f * metrics.density)
}

private class MaxHeightScrollView(context: Context) : ScrollView(context) {
    var maxHeightPx: Float = Int.MAX_VALUE.toFloat()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(maxHeightPx.toInt(), MeasureSpec.AT_MOST)
        )
    }
}
