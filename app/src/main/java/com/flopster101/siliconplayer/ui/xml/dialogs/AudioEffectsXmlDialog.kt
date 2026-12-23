package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.flopster101.siliconplayer.AboutCatalog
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
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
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
    private fun dp(v: Int): Int = (v * density).toInt()
    private fun dpf(v: Float): Float = v * density

    private val primary = appColor(androidx.appcompat.R.attr.colorPrimary)
    private val onSurface = matColor(com.google.android.material.R.attr.colorOnSurface, Color.WHITE)
    private val onSurfaceVariant = matColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY)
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
    private val outlineVariant = matColor(com.google.android.material.R.attr.colorOutlineVariant, Color.DKGRAY)
    private val errorColor = appColor(androidx.appcompat.R.attr.colorError)

    private var temp: AudioEffectsXmlSession = initial
    private var selectedScope: EffectChainScopeTarget = initial.selectedScope
    private val customSavedChains = HashMap<EffectChainScopeTarget, EffectChain>()
    private val selectedPresetIds = HashMap<EffectChainScopeTarget, String>()
    private val expandedNodeUids = HashSet<Long>()
    private var inputAnchorExpanded = false
    private var masterAnchorExpanded = false
    private var showAddEffectMenu = false

    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var dialog: AlertDialog
    private var confirmed = false
    private var dismissed = false

    init {
        customSavedChains[EffectChainScopeTarget.Global] = initial.globalChain
        customSavedChains[EffectChainScopeTarget.Core] = initial.coreChain ?: EffectChain.Empty
        customSavedChains[EffectChainScopeTarget.Playlist] = initial.playlistChain ?: EffectChain.Empty
        customSavedChains[EffectChainScopeTarget.Song] = initial.songChain ?: EffectChain.Empty
        selectedPresetIds[EffectChainScopeTarget.Global] = inferPresetId(initial.globalChain)
        selectedPresetIds[EffectChainScopeTarget.Core] = inferPresetId(initial.coreChain)
        selectedPresetIds[EffectChainScopeTarget.Playlist] = inferPresetId(initial.playlistChain)
        selectedPresetIds[EffectChainScopeTarget.Song] = inferPresetId(initial.songChain)
        selectedScope = resolveInitialScope()
    }

    private fun resolveInitialScope(): EffectChainScopeTarget {
        val saved = initial.selectedScope
        return when {
            initial.hasActiveSong && initial.songChain != null -> EffectChainScopeTarget.Song
            initial.hasActivePlaylist && initial.playlistChain != null -> EffectChainScopeTarget.Playlist
            initial.hasActiveCore && initial.coreChain != null -> EffectChainScopeTarget.Core
            isScopeAvailable(saved) -> saved
            else -> EffectChainScopeTarget.Global
        }
    }

    private fun isScopeAvailable(target: EffectChainScopeTarget): Boolean = when (target) {
        EffectChainScopeTarget.Global -> true
        EffectChainScopeTarget.Core -> temp.hasActiveCore
        EffectChainScopeTarget.Playlist -> temp.hasActivePlaylist
        EffectChainScopeTarget.Song -> temp.hasActiveSong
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

    private fun commitLightThenRebuild() {
        applyTemp(temp)
        rebuild()
    }

    fun open(): AlertDialog {
        scroll = MaxHeightScrollView(context).apply {
            maxHeightPx = scrollMaxHeightPx(context)
            isFillViewport = false
        }
        content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(16))
        }
        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        rebuild()

        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(20), dp(12), dp(4))
        }
        titleRow.addView(TextView(context).apply {
            text = "Audio effects"
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall)
            setTextColor(onSurface)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val btnReset = MaterialButton(
            context, null, com.google.android.material.R.style.Widget_Material3_Button_TextButton
        ).apply {
            text = "Reset"
            insetTop = 0
            insetBottom = 0
        }
        titleRow.addView(btnReset)

        dialog = MaterialAlertDialogBuilder(context)
            .setCustomTitle(titleRow)
            .setView(scroll)
            .setPositiveButton("Done", null)
            .setNegativeButton("Cancel", null)
            .create()

        btnReset.setOnClickListener { confirmResetScope() }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                confirmed = true
                onConfirm(temp)
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                dialog.cancel()
            }
        }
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
        return dialog
    }

    private fun rebuild() {
        val y = if (::scroll.isInitialized) scroll.scrollY else 0
        if (::content.isInitialized) {
            content.removeAllViews()
            buildInto(content)
            if (::scroll.isInitialized) {
                scroll.post { scroll.scrollTo(0, y) }
            }
        }
    }

    private fun buildInto(root: LinearLayout) {
        root.addView(buildScopeRow())
        root.addView(spacer(dp(10)))
        root.addView(buildPresetRow())

        root.addView(spacer(dp(8)))
        root.addView(buildSwitchRow("Bypass all effects", temp.bypassAllEffects, true) { checked ->
            temp = temp.copy(bypassAllEffects = checked)
            applyTemp(temp)
            rebuild()
        })
        if (selectedScope != EffectChainScopeTarget.Global) {
            val overrideLabel = when (selectedScope) {
                EffectChainScopeTarget.Core -> "Use custom chain for this core"
                EffectChainScopeTarget.Playlist -> "Use custom chain for this playlist"
                EffectChainScopeTarget.Song -> "Use custom chain for this song"
                else -> ""
            }
            val overridden = scopeChainOrNull(selectedScope) != null
            root.addView(buildSwitchRow(overrideLabel, overridden, true) { enabled ->
                val custom = customSavedChains[selectedScope] ?: EffectChain.Empty
                commitScopeChain(if (enabled) custom.withFreshNodeUids() else null)
                selectedPresetIds[selectedScope] = if (enabled) {
                    inferPresetId(chainForScope(selectedScope))
                } else {
                    PRESET_EMPTY_ID
                }
                applyTemp(temp)
                rebuild()
            })
        }

        root.addView(spacer(dp(10)))
        val pipeline = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            alpha = if (temp.bypassAllEffects) 0.45f else 1f
        }
        buildPipeline(pipeline)
        root.addView(pipeline)
    }

    private fun buildPipeline(parent: LinearLayout) {
        val chain = currentChain()

        parent.addView(buildAnchorCard(
            title = "Input",
            badge = "IN",
            subtitle = buildString {
                append("Dry signal • ")
                append(if (chain.input.mono) "Mono downmix" else "Stereo")
                append(" • ")
                val gain = when (selectedScope) {
                    EffectChainScopeTarget.Core -> temp.pluginVolumeDb
                    EffectChainScopeTarget.Song -> temp.songVolumeDb
                    else -> chain.input.gainDb
                }
                append(formatDbLabel(gain))
            },
            expanded = inputAnchorExpanded,
            onToggleExpand = {
                inputAnchorExpanded = !inputAnchorExpanded
                rebuild()
            },
            drawer = { drawer ->
                when (selectedScope) {
                    EffectChainScopeTarget.Core -> drawer.addView(buildSliderRow(
                        label = "Core volume",
                        value = temp.pluginVolumeDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = temp.hasActiveCore,
                        onCommit = { rebuild() }
                    ) { v ->
                        temp = temp.copy(pluginVolumeDb = v)
                        applyTemp(temp)
                    })
                    EffectChainScopeTarget.Song -> {
                        drawer.addView(buildSliderRow(
                            label = "Song volume",
                            value = temp.songVolumeDb,
                            min = -20f,
                            max = 20f,
                            step = 1f,
                            valueText = { formatDbLabel(it) },
                            enabled = temp.hasActiveSong,
                            onCommit = { rebuild() }
                        ) { v ->
                            temp = temp.copy(songVolumeDb = v)
                            applyTemp(temp)
                        })
                        drawer.addView(buildSwitchRow(
                            title = "Ignore core volume for this song",
                            checked = temp.ignoreCoreVolumeForSong,
                            enabled = temp.hasActiveSong
                        ) { checked ->
                            temp = temp.copy(ignoreCoreVolumeForSong = checked)
                            applyTemp(temp)
                        })
                    }
                    else -> drawer.addView(buildSliderRow(
                        label = "Gain",
                        value = chain.input.gainDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = true,
                        onCommit = { rebuild() }
                    ) { v ->
                        mutateCurrentChainNoRebuild(currentChain().withInputGainDb(v))
                    })
                }
                drawer.addView(buildSwitchRow(
                    title = "Mono downmix",
                    checked = chain.input.mono,
                    enabled = true
                ) { checked ->
                    mutateCurrentChain(currentChain().withInputMono(checked))
                })
            }
        ))

        if (temp.showSpatializer) {
            parent.addView(spacer(dp(4)))
            parent.addView(buildSpatializerCard())
        }

        chain.nodes.forEachIndexed { index, node ->
            parent.addView(spacer(dp(4)))
            parent.addView(buildNodeCard(index, node, chain.nodes.size))
        }

        parent.addView(spacer(dp(4)))
        parent.addView(buildAddEffectCard())

        parent.addView(spacer(dp(4)))
        parent.addView(buildAnchorCard(
            title = "Master",
            badge = "OUT",
            subtitle = buildString {
                append("Final output • ")
                append(if (chain.master.mono) "Mono downmix" else "Stereo")
                append(" • ")
                val gain = if (selectedScope == EffectChainScopeTarget.Global) {
                    temp.masterVolumeDb
                } else {
                    chain.master.gainDb
                }
                append(formatDbLabel(gain))
            },
            expanded = masterAnchorExpanded,
            onToggleExpand = {
                masterAnchorExpanded = !masterAnchorExpanded
                rebuild()
            },
            drawer = { drawer ->
                if (selectedScope == EffectChainScopeTarget.Global) {
                    drawer.addView(buildSliderRow(
                        label = "Master volume",
                        value = temp.masterVolumeDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = true,
                        onCommit = { rebuild() }
                    ) { v ->
                        temp = temp.copy(masterVolumeDb = v)
                        applyTemp(temp)
                    })
                } else {
                    drawer.addView(buildSliderRow(
                        label = "Gain",
                        value = chain.master.gainDb,
                        min = -20f,
                        max = 20f,
                        step = 1f,
                        valueText = { formatDbLabel(it) },
                        enabled = true,
                        onCommit = { rebuild() }
                    ) { v ->
                        mutateCurrentChainNoRebuild(currentChain().withMasterGainDb(v))
                    })
                }
                drawer.addView(buildSwitchRow(
                    title = "Mono downmix",
                    checked = chain.master.mono,
                    enabled = true
                ) { checked ->
                    mutateCurrentChain(currentChain().withMasterMono(checked))
                })
            }
        ))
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
        fieldColumn.addView(labelText("Scope"))
        fieldColumn.addView(buildDropdownField(scopeDisplayLabel(selectedScope)) {
            val available = buildList {
                add(EffectChainScopeTarget.Global)
                if (temp.hasActiveCore) add(EffectChainScopeTarget.Core)
                if (temp.hasActivePlaylist) add(EffectChainScopeTarget.Playlist)
                if (temp.hasActiveSong) add(EffectChainScopeTarget.Song)
            }
            showMenu(available.map { scopeDisplayLabel(it) }) { which ->
                selectedScope = available[which]
                applyTemp(temp)
                rebuild()
            }
        })
        row.addView(fieldColumn)

        val btnCopy = MaterialButton(
            context, null, com.google.android.material.R.style.Widget_Material3_Button_TonalButton
        ).apply {
            text = "Copy from…"
            insetTop = 0
            insetBottom = 0
            minimumHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)
            ).apply { marginStart = dp(8) }
        }
        btnCopy.setOnClickListener { showCopyFromScopeDialog() }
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
        fieldColumn.addView(labelText("Preset"))
        fieldColumn.addView(buildDropdownField(currentPresetLabel()) {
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

        val btnSave = iconActionButton(com.flopster101.siliconplayer.R.drawable.ic_save, "Save preset") {
            onSavePresetClicked()
        }
        btnSave.isEnabled = true
        btnSave.layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(4) }
        row.addView(btnSave)

        val btnDelete = iconActionButton(
            com.flopster101.siliconplayer.R.drawable.ic_delete,
            "Delete preset",
            tint = errorColor
        ) { onDeletePresetClicked() }
        btnDelete.isEnabled = canDeleteCurrentPreset()
        btnDelete.alpha = if (btnDelete.isEnabled) 1f else 0.38f
        btnDelete.layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
        row.addView(btnDelete)
        return row
    }

    private fun buildDropdownField(text: String, onClick: () -> Unit): View {
        val card = MaterialCardView(context).apply {
            radius = dpf(12f)
            cardElevation = 0f
            setStrokeWidth(dp(1))
            setStrokeColor(outlineVariant)
            setCardBackgroundColor(surfaceContainerHigh)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38)
            ).apply { topMargin = dp(4) }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        row.addView(TextView(context).apply {
            this.text = text
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(onSurface)
            typeface = Typeface.create(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(ImageView(context).apply {
            setImageResource(com.flopster101.siliconplayer.R.drawable.ic_keyboard_arrow_down)
            setColorFilter(onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        card.addView(row)
        card.setOnClickListener {
            menuAnchor = card
            onClick()
        }
        return card
    }

    private fun buildAnchorCard(
        title: String,
        badge: String,
        subtitle: String,
        expanded: Boolean,
        onToggleExpand: () -> Unit,
        drawer: (LinearLayout) -> Unit
    ): View {
        val card = baseCard()
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        card.addView(column)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isClickable = true
            isFocusable = true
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
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            typeface = Typeface.create(typeface, Typeface.BOLD)
            maxLines = 1
        })
        texts.addView(TextView(context).apply {
            text = subtitle
            textSize = 11f
            setTextColor(onSurfaceVariant)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        header.addView(texts)
        header.addView(ImageView(context).apply {
            setImageResource(com.flopster101.siliconplayer.R.drawable.ic_keyboard_arrow_down)
            setColorFilter(onSurfaceVariant)
            rotation = if (expanded) 180f else 0f
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        header.setOnClickListener { onToggleExpand() }
        column.addView(header)

        if (expanded) {
            val drawerColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), 0, dp(16), dp(12))
            }
            drawerColumn.addView(divider(outlineVariant, 0.45f))
            drawerColumn.addView(spacer(dp(8)))
            drawer(drawerColumn)
            column.addView(drawerColumn)
        }
        return card
    }

    private fun buildSpatializerCard(): View {
        val card = baseCard()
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
            }
        }
        val backendLabel = when (temp.spatializerConfig.backend) {
            SpatializerBackend.Off -> "Off"
            SpatializerBackend.LibSpatialAudio -> "libspatialaudio"
            SpatializerBackend.SteamAudio -> "Steam Audio"
        }
        texts.addView(TextView(context).apply {
            text = "Spatializer"
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            typeface = Typeface.create(typeface, Typeface.BOLD)
        })
        texts.addView(TextView(context).apply {
            text = if (temp.spatializerConfig.enabled) backendLabel else "$backendLabel · Bypassed"
            textSize = 11f
            setTextColor(onSurfaceVariant)
        })
        row.addView(texts)
        row.addView(TextView(context).apply {
            text = "Configured in settings"
            textSize = 11f
            setTextColor(onSurfaceVariant)
        })
        card.addView(row)
        return card
    }

    private fun buildNodeCard(index: Int, node: EffectNode, totalNodes: Int): View {
        val descriptor = findEffectDescriptor(node.id, temp.availableEffects)
        val expanded = node.uid in expandedNodeUids
        val contentAlpha = if (node.enabled) 1f else 0.45f
        val card = baseCard(blendColors(surfaceContainerLow, secondaryContainer, 0.25f))
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        card.addView(column)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(11), dp(16), dp(11))
        }

        val handleFrame = android.widget.FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(34))
        }
        val handle = ImageView(context).apply {
            setImageResource(com.flopster101.siliconplayer.R.drawable.ic_drag_handle)
            setColorFilter(
                if (totalNodes > 1) onSurfaceVariant
                else (onSurfaceVariant and 0x00FFFFFF) or (0x52 shl 24)
            )
            layoutParams = android.widget.FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
            contentDescription = "Drag to reorder"
        }
        if (totalNodes > 1) {
            handle.setOnTouchListener(object : View.OnTouchListener {
                private var lastY = 0f
                private var accum = 0f
                private var active = false
                override fun onTouch(v: View, event: MotionEvent): Boolean {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            lastY = event.rawY
                            accum = 0f
                            active = true
                            v.isPressed = true
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!active) return false
                            accum += event.rawY - lastY
                            lastY = event.rawY
                            val threshold = dpf(56f)
                            val chain = currentChain()
                            if (!expandedNodeUids.contains(node.uid)) {
                                if (accum >= threshold && index < chain.nodes.lastIndex) {
                                    active = false
                                    v.isPressed = false
                                    mutateCurrentChain(chain.moveNode(index, index + 1))
                                    return true
                                } else if (accum <= -threshold && index > 0) {
                                    active = false
                                    v.isPressed = false
                                    mutateCurrentChain(chain.moveNode(index, index - 1))
                                    return true
                                }
                            }
                            return true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            active = false
                            v.isPressed = false
                            return true
                        }
                        else -> return false
                    }
                }
            })
            handle.setOnLongClickListener { v ->
                menuAnchor = v
                val chain = currentChain()
                showMenu(listOfNotNull(
                    "Move up".takeIf { index > 0 },
                    "Move down".takeIf { index < chain.nodes.lastIndex }
                )) { which ->
                    val dir = if (which == 0 && index > 0) -1 else 1
                    mutateCurrentChain(chain.moveNode(index, (index + dir).coerceIn(0, chain.nodes.lastIndex)))
                }
                true
            }
        }
        handleFrame.addView(handle)
        header.addView(handleFrame)

        val titleArea = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            isClickable = true
            isFocusable = true
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            alpha = contentAlpha
        }
        texts.addView(TextView(context).apply {
            text = descriptor?.displayName ?: node.id
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            typeface = Typeface.create(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        texts.addView(TextView(context).apply {
            text = formatEffectNodeSubtitle(node, descriptor, effectVersionLabel(node.id))
            textSize = 11f
            setTextColor(onSurfaceVariant)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        titleArea.addView(texts)
        titleArea.addView(ImageView(context).apply {
            setImageResource(com.flopster101.siliconplayer.R.drawable.ic_keyboard_arrow_down)
            setColorFilter(onSurfaceVariant)
            rotation = if (expanded) 180f else 0f
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(8) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        titleArea.setOnClickListener {
            if (expanded) expandedNodeUids.remove(node.uid) else expandedNodeUids.add(node.uid)
            rebuild()
        }
        header.addView(titleArea)

        header.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(28)).apply {
                marginStart = dp(8)
                marginEnd = dp(12)
            }
            setBackgroundColor((onSurfaceVariant and 0x00FFFFFF) or (0x59 shl 24))
        })
        header.addView(MaterialSwitch(context).apply {
            isChecked = node.enabled
            setOnCheckedChangeListener { _, checked ->
                mutateCurrentChain(currentChain().setNodeEnabledAt(index, checked))
            }
        })
        column.addView(header)

        if (expanded) {
            val body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), 0, dp(16), dp(12))
            }
            body.addView(divider(outlineVariant, 0.45f))
            body.addView(spacer(dp(8)))
            descriptor?.params.orEmpty().forEach { param ->
                val rawValue = node.params[param.id] ?: param.defaultValue
                body.addView(buildParamControl(index, node, param, rawValue))
                body.addView(spacer(dp(8)))
            }
            if (descriptor?.supportsDryWet == true && descriptor.params.none { it.id == "mix" }) {
                val mixPercent = ((node.params["mix"] ?: 1f) * 100f).roundToInt().coerceIn(0, 100)
                body.addView(buildSliderRow(
                    label = "Mix",
                    value = mixPercent.toFloat(),
                    min = 0f,
                    max = 100f,
                    step = 5f,
                    valueText = { "${it.roundToInt()}%" },
                    enabled = node.enabled,
                    onCommit = { rebuild() }
                ) { pct ->
                    mutateNodeParamNoRebuild(index, "mix", (pct / 100f).coerceIn(0f, 1f))
                })
                body.addView(spacer(dp(8)))
            }
            body.addView(buildSwitchRow(
                title = "Mono downmix",
                checked = node.options.mono,
                enabled = node.enabled
            ) { mono ->
                mutateCurrentChain(currentChain().setNodeMonoAt(index, mono))
            })
            body.addView(spacer(dp(8)))
            body.addView(divider(outlineVariant, 0.25f))
            body.addView(spacer(dp(8)))

            val removeRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            val btnRemove = MaterialButton(
                context, null, com.google.android.material.R.style.Widget_Material3_Button_OutlinedButton
            ).apply {
                text = "Remove"
                setTextColor(errorColor)
                insetTop = 0
                insetBottom = 0
                minimumHeight = 0
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(14), 0, dp(14), 0)
                strokeWidth = dp(1)
                strokeColor = android.content.res.ColorStateList.valueOf(
                    (errorColor and 0x00FFFFFF) or (0x61 shl 24)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)
                )
            }
            btnRemove.setOnClickListener {
                expandedNodeUids.remove(node.uid)
                mutateCurrentChain(currentChain().removeNodeAt(index))
            }
            removeRow.addView(btnRemove)
            body.addView(removeRow)
            column.addView(body)
        }
        return card
    }

    private fun buildAddEffectCard(): View {
        val card = baseCard()
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }
        val toggleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(0, dp(10), 0, dp(10))
        }
        toggleRow.addView(ImageView(context).apply {
            setImageResource(com.flopster101.siliconplayer.R.drawable.ic_add)
            setColorFilter(primary)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        toggleRow.addView(TextView(context).apply {
            text = "Add effect"
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(primary)
            typeface = Typeface.create(typeface, Typeface.BOLD)
        })
        toggleRow.setOnClickListener {
            showAddEffectMenu = !showAddEffectMenu
            rebuild()
        }
        column.addView(toggleRow)

        if (showAddEffectMenu) {
            val listCard = MaterialCardView(context).apply {
                radius = dpf(16f)
                cardElevation = 0f
                setStrokeWidth(dp(1))
                setStrokeColor(outlineVariant)
                setCardBackgroundColor(surfaceContainerHighest)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(4)
                    bottomMargin = dp(4)
                }
            }
            val list = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
            }
            temp.availableEffects.forEach { descriptor ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                }
                row.addView(TextView(context).apply {
                    text = descriptor.displayName
                    androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                    setTextColor(onSurface)
                    typeface = Typeface.create(typeface, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(ImageView(context).apply {
                    setImageResource(com.flopster101.siliconplayer.R.drawable.ic_add)
                    setColorFilter(primary)
                    contentDescription = "Add ${descriptor.displayName}"
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                })
                row.setOnClickListener {
                    val newNode = createDefaultEffectNode(descriptor.id, temp.availableEffects) ?: return@setOnClickListener
                    expandedNodeUids.add(newNode.uid)
                    showAddEffectMenu = false
                    val chain = currentChain()
                    mutateCurrentChain(chain.copy(nodes = chain.nodes + newNode))
                }
                list.addView(row)
            }
            listCard.addView(list)
            column.addView(listCard)
        }
        card.addView(column)
        return card
    }

    private fun buildParamControl(
        index: Int,
        node: EffectNode,
        param: EffectParamDescriptor,
        rawValue: Float
    ): View {
        return when (param.type) {
            EffectParamType.Bool -> buildSwitchRow(
                title = param.label,
                checked = rawValue >= 0.5f,
                enabled = node.enabled
            ) { checked ->
                mutateCurrentChain(
                    currentChain().setNodeParamAt(
                        index = index,
                        paramId = param.id,
                        value = if (checked) 1f else 0f,
                        descriptors = temp.availableEffects
                    )
                )
            }

            EffectParamType.Enum -> {
                val intVal = rawValue.roundToInt()
                val maxIdx = (param.enumCount - 1).coerceAtLeast(param.maxValue.roundToInt()).coerceAtLeast(0)
                val names = when (node.id) {
                    EffectNodeIds.OPENMPT_REVERB -> reverbPresetNames
                    EffectNodeIds.CHIPGOODIZER -> chipgoodizerPresetNames
                    else -> (0..maxIdx).map { "Option $it" }
                }
                val safeValue = intVal.coerceIn(0, (names.size - 1).coerceAtLeast(0))
                val column = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    alpha = if (node.enabled) 1f else 0.38f
                }
                column.addView(labelText(param.label))
                column.addView(buildDropdownField("$safeValue - ${names.getOrElse(safeValue) { "$safeValue" }}") {
                    if (!node.enabled) return@buildDropdownField
                    showMenu(names.mapIndexed { i, n -> "$i - $n" }) { which ->
                        mutateCurrentChain(
                            currentChain().setNodeParamAt(
                                index = index,
                                paramId = param.id,
                                value = which.toFloat(),
                                descriptors = temp.availableEffects
                            )
                        )
                    }
                })
                column
            }

            EffectParamType.Int -> {
                val minInt = param.minValue.roundToInt()
                val maxInt = param.maxValue.roundToInt().coerceAtLeast(minInt)
                val stepInt = param.step.roundToInt().coerceAtLeast(1)
                val currentInt = rawValue.roundToInt().coerceIn(minInt, maxInt)
                val cleanLabel = when {
                    node.id == EffectNodeIds.OPENMPT_SURROUND && param.id == "delayMs" -> "Delay"
                    node.id == EffectNodeIds.OPENMPT_BITCRUSH && param.id == "bits" -> "Bit depth"
                    else -> param.label
                }
                val valueText = when {
                    node.id == EffectNodeIds.OPENMPT_BITCRUSH && param.id == "bits" -> "$currentInt-bit"
                    param.id.endsWith("Ms") -> "$currentInt ms"
                    else -> "$currentInt"
                }
                buildSliderRow(
                    label = cleanLabel,
                    value = currentInt.toFloat(),
                    min = minInt.toFloat(),
                    max = maxInt.toFloat(),
                    step = stepInt.toFloat(),
                    valueText = { v ->
                        val vInt = v.roundToInt()
                        when {
                            node.id == EffectNodeIds.OPENMPT_BITCRUSH && param.id == "bits" -> "$vInt-bit"
                            param.id.endsWith("Ms") -> "$vInt ms"
                            else -> "$vInt"
                        }
                    },
                    enabled = node.enabled,
                    onCommit = { rebuild() }
                ) { v ->
                    mutateNodeParamNoRebuild(index, param.id, v.roundToInt().toFloat())
                }
            }

            EffectParamType.Float -> {
                val step = if (param.step > 0f) param.step else 0.5f
                val clamped = rawValue.coerceIn(param.minValue, param.maxValue)
                val cleanLabel = if (node.id == EffectNodeIds.GAIN && param.id == "gainDb") "Gain" else param.label
                buildSliderRow(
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
                    enabled = node.enabled,
                    onCommit = { rebuild() }
                ) { v ->
                    mutateNodeParamNoRebuild(index, param.id, v)
                }
            }
        }
    }

    private fun mutateNodeParamNoRebuild(index: Int, paramId: String, value: Float) {
        selectedPresetIds[selectedScope] = PRESET_CUSTOM_ID
        val next = currentChain().setNodeParamAt(
            index = index,
            paramId = paramId,
            value = value,
            descriptors = temp.availableEffects
        )
        customSavedChains[selectedScope] = next
        commitScopeChain(next)
        applyTemp(temp)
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
        val labels = otherScopes.mapIndexed { index, scope ->
            val count = chainForScope(scope).nodes.size
            val countText = when (count) {
                0 -> "Empty"
                1 -> "1 effect"
                else -> "$count effects"
            }
            "${scopeDisplayLabel(scope)}  ($countText) [${index + 1}]"
        }.toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle("Copy chain from")
            .setItems(labels) { d, which ->
                val scope = otherScopes.getOrNull(which) ?: return@setItems
                d.dismiss()
                mutateCurrentChain(chainForScope(scope).withFreshNodeUids())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun onSavePresetClicked() {
        val currentId = currentPresetId()
        val activePreset = temp.presets.firstOrNull { it.id == currentId }
        if (activePreset == null) {
            showSaveNewPresetDialog()
            return
        }
        MaterialAlertDialogBuilder(context)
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
    }

    private fun showSaveNewPresetDialog() {
        val input = EditText(context).apply {
            hint = "Preset name"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        val container = LinearLayout(context).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        MaterialAlertDialogBuilder(context)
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
        MaterialAlertDialogBuilder(context)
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
                    "scope_core" -> {
                        temp = temp.copy(pluginVolumeDb = 0f, coreChain = null)
                    }
                    "scope_playlist" -> {
                        temp = temp.copy(playlistChain = null)
                    }
                    "scope_song" -> {
                        temp = temp.copy(songVolumeDb = 0f, ignoreCoreVolumeForSong = false, songChain = null)
                    }
                    else -> {
                        temp = temp.copy(masterVolumeDb = 0f, globalChain = EffectChain.Empty)
                    }
                }
                customSavedChains[selectedScope] = EffectChain.Empty
                selectedPresetIds[selectedScope] = PRESET_EMPTY_ID
                applyTemp(temp)
                rebuild()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private var menuAnchor: View? = null

    private fun showMenu(labels: List<String>, onSelect: (Int) -> Unit) {
        if (labels.isEmpty()) return
        val anchor = menuAnchor ?: content
        val popup = androidx.appcompat.widget.PopupMenu(context, anchor)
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

    private fun buildSwitchRow(
        title: String,
        checked: Boolean,
        enabled: Boolean = true,
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
            alpha = if (enabled) 1f else 0.38f
            isClickable = enabled
            isFocusable = enabled
        }
        row.addView(TextView(context).apply {
            text = title
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(onSurface)
            typeface = Typeface.create(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            }
        })
        val switch = MaterialSwitch(context).apply {
            isEnabled = enabled
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        row.addView(switch)
        if (enabled) {
            row.setOnClickListener { switch.toggle() }
        }
        return row
    }

    private fun buildSliderRow(
        label: String,
        value: Float,
        min: Float,
        max: Float,
        step: Float,
        valueText: (Float) -> String,
        enabled: Boolean,
        onCommit: (() -> Unit)? = null,
        onValueChange: (Float) -> Unit
    ): View {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            alpha = if (enabled) 1f else 0.38f
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val range = max - min
        val rawStep = if (step > 0f) step else 0.5f
        fun snap(v: Float): Float {
            val clamped = v.coerceIn(min, max)
            if (step <= 0f) return clamped
            val offsets = ((clamped - min) / rawStep).roundToInt()
            return (min + offsets * rawStep).coerceIn(min, max)
        }

        val initial = snap(value)
        var current = initial

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(context).apply {
            text = label
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(onSurface)
            typeface = Typeface.create(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valueLabel = TextView(context).apply {
            text = valueText(initial)
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            setTextColor(primary)
            typeface = Typeface.create(typeface, Typeface.BOLD)
        }
        topRow.addView(valueLabel)
        wrapper.addView(topRow)

        if (range > 0.001f) {
            val sliderRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, 0)
            }
            val useStep = if (step > 0f) {
                val steps = range / rawStep
                val rounded = steps.roundToInt()
                if (rounded in 1..500 && abs(steps - rounded.toFloat()) < 0.001f) rawStep else 0f
            } else 0f

            val slider = Slider(context).apply {
                isEnabled = enabled
                valueFrom = 0f
                valueTo = range
                if (useStep > 0f) stepSize = useStep
                val offset = (initial - min).coerceIn(0f, range)
                this.value = if (useStep > 0f) {
                    ((offset / useStep).roundToInt() * useStep).coerceIn(0f, range)
                } else {
                    offset
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
                addOnChangeListener { _, raw, fromUser ->
                    if (!fromUser) return@addOnChangeListener
                    val actual = snap(min + raw)
                    current = actual
                    valueLabel.text = valueText(actual)
                    onValueChange(actual)
                }
                addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                    override fun onStartTrackingTouch(slider: Slider) = Unit
                    override fun onStopTrackingTouch(slider: Slider) {
                        onCommit?.invoke()
                    }
                })
            }

            fun applyValue(next: Float) {
                val snapped = snap(next)
                current = snapped
                valueLabel.text = valueText(snapped)
                val offset = (snapped - min).coerceIn(0f, range)
                slider.value = if (useStep > 0f) {
                    ((offset / useStep).roundToInt() * useStep).coerceIn(0f, range)
                } else {
                    offset
                }
                onValueChange(snapped)
            }

            val btnDec = stepButton("−") {
                if (enabled) applyValue(current - rawStep)
            }
            btnDec.isEnabled = enabled && current > min + 0.0001f
            val btnInc = stepButton("+") {
                if (enabled) applyValue(current + rawStep)
            }
            btnInc.isEnabled = enabled && current < max - 0.0001f
            sliderRow.addView(btnDec)
            sliderRow.addView(slider)
            sliderRow.addView(btnInc)
            wrapper.addView(sliderRow)
        } else {
            wrapper.addView(TextView(context).apply {
                text = valueText(initial)
                textSize = 12f
                setTextColor(onSurfaceVariant)
            })
        }
        return wrapper
    }

    private fun stepButton(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(
            context, null, com.google.android.material.R.style.Widget_Material3_Button_OutlinedButton
        ).apply {
            this.text = text
            textSize = 16f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            cornerRadius = dp(8)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
            setOnClickListener { onClick() }
        }

    private fun iconActionButton(
        drawableRes: Int,
        description: String,
        tint: Int = onSurfaceVariant,
        onClick: () -> Unit
    ): MaterialButton {
        val outValue = android.util.TypedValue()
        context.theme.resolveAttribute(
            android.R.attr.selectableItemBackgroundBorderless, outValue, true
        )
        return MaterialButton(
            context, null, com.google.android.material.R.style.Widget_Material3_Button_IconButton
        ).apply {
            setIconResource(drawableRes)
            iconTint = android.content.res.ColorStateList.valueOf(tint)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconPadding = 0
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            contentDescription = description
            setOnClickListener { onClick() }
        }
    }

    private fun labelText(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 11f
        setTextColor(onSurfaceVariant)
    }

    private fun badgeView(text: String, bg: Int, fg: Int): TextView = TextView(context).apply {
        this.text = text
        textSize = 10f
        typeface = Typeface.create(typeface, Typeface.BOLD)
        setTextColor(fg)
        gravity = Gravity.CENTER
        setPadding(dp(7), dp(3), dp(7), dp(3))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpf(6f)
            setColor(bg)
        }
    }

    private fun baseCard(background: Int = surfaceContainerLow): MaterialCardView =
        MaterialCardView(context).apply {
            radius = dpf(16f)
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(background)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

    private fun divider(color: Int, alpha: Float): View = View(context).apply {
        val a = (Color.alpha(color) * alpha).roundToInt().coerceIn(0, 255)
        setBackgroundColor((color and 0x00FFFFFF) or (a shl 24))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)
        )
    }

    private fun spacer(heightPx: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, heightPx
        )
    }

    private fun appColor(attr: Int): Int =
        MaterialColors.getColor(context, attr, Color.BLACK)

    private fun matColor(attr: Int, fallback: Int): Int =
        runCatching { MaterialColors.getColor(context, attr, fallback) }.getOrDefault(fallback)

    private fun matColorOr(primaryAttr: Int, fallbackAttr: Int): Int =
        runCatching { MaterialColors.getColor(context, primaryAttr, 0) }
            .getOrNull()
            ?.takeIf { it != 0 }
            ?: matColor(fallbackAttr, Color.DKGRAY)

    private fun blendColors(a: Int, b: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val aA = Color.alpha(a)
        val aR = Color.red(a)
        val aG = Color.green(a)
        val aB = Color.blue(a)
        val bA = Color.alpha(b)
        val bR = Color.red(b)
        val bG = Color.green(b)
        val bB = Color.blue(b)
        return Color.argb(
            (aA + (bA - aA) * f).roundToInt(),
            (aR + (bR - aR) * f).roundToInt(),
            (aG + (bG - aG) * f).roundToInt(),
            (aB + (bB - aB) * f).roundToInt()
        )
    }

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

    private fun mutateCurrentChainNoRebuild(next: EffectChain) {
        customSavedChains[selectedScope] = next
        selectedPresetIds[selectedScope] = if (next == EffectChain.Empty) PRESET_EMPTY_ID else PRESET_CUSTOM_ID
        commitScopeChain(next)
        applyTemp(temp)
    }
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
