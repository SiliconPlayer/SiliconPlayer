package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.dialogs.promoteDecoderForFile
import com.flopster101.siliconplayer.ui.dialogs.readPlayWithNativeChoices
import com.google.android.material.R as MaterialR
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.radiobutton.MaterialRadioButton
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object PlayWithXmlDialog {
    fun show(
        context: Context,
        scope: CoroutineScope,
        fileName: String,
        localFile: File?,
        prefs: AppPreferences,
        showDontAskAgain: Boolean = false,
        onSelectCore: (String) -> Unit
    ): AlertDialog {
        val palette = XmlDialogPalette(context)
        var loadJob: Job? = null
        var selection: String? = null
        var claimants = emptyList<String>()
        var disabled = emptyList<String>()
        var allEnabled = emptyList<String>()
        var platformAvailable = false
        var platformEnabled = false
        var userSelection = false
        val showAll = checkbox(context, palette, "Show all cores")
        val prioritize = checkbox(context, palette, "Always prioritize this core")
        val dontAskAgain = checkbox(context, palette, "Don't ask again")
        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = "Play with...",
            confirmText = "Play",
            confirmEnabled = false,
            confirmAsTextButton = true,
            dismissText = "Cancel",
            onConfirmClick = confirm@{ dialog ->
                val chosen = selection ?: return@confirm
                val promote = prioritize.isEnabled && prioritize.isChecked
                val skipNextPrompt = showDontAskAgain && dontAskAgain.isChecked
                dialog.dismiss()
                scope.launch {
                    val promoted = withContext(Dispatchers.IO) {
                        if (skipNextPrompt) {
                            prefs.edit().putBoolean(AppPreferenceKeys.PLAY_WITH_EXTERNAL_OPEN_DIALOG, false).apply()
                        }
                        promote && promoteDecoderForFile(File(localFile?.absolutePath ?: fileName), chosen, prefs)
                    }
                    if (promoted) Toast.makeText(context, "Prioritized $chosen for this format", Toast.LENGTH_SHORT).show()
                    onSelectCore(chosen)
                }
            },
            onDismiss = { loadJob?.cancel() }
        )
        val body = handle.bodyContainer
        body.setPadding(palette.dp(24), palette.dp(8), palette.dp(24), palette.dp(8))
        body.addView(TextView(context).apply {
            text = fileName
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            TextViewCompat.setTextAppearance(this, MaterialR.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = palette.dp(12) })

        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(palette.dp(8), palette.dp(6), palette.dp(14), palette.dp(6))
        }
        val list = MaxHeightScrollView(context).apply {
            maxHeightPx = palette.dpf(240f)
            isNestedScrollingEnabled = true
            clipToOutline = true
            background = GradientDrawable().apply {
                cornerRadius = palette.dpf(14f)
                setColor(palette.surfaceContainerLow)
            }
            addView(rows, LinearLayout.LayoutParams(-1, -2))
            applyDialogFadingScrollbar(this, palette)
        }
        body.addView(list, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = palette.dp(12) })
        body.addView(showAll)
        body.addView(prioritize)
        if (showDontAskAgain) body.addView(dontAskAgain)
        showAll.isEnabled = false
        prioritize.isEnabled = false
        rows.addView(ProgressBar(context).apply {
            isIndeterminate = true
        }, LinearLayout.LayoutParams(palette.dp(24), palette.dp(24)).apply { gravity = Gravity.CENTER })

        fun updateActions() {
            val canPrioritize = claimants.size >= 2 && selection in claimants
            prioritize.isEnabled = canPrioritize
            if (!canPrioritize) prioritize.isChecked = false
            handle.confirmButton?.apply {
                isEnabled = selection != null
                alpha = if (isEnabled) 1f else 0.38f
            }
        }

        fun renderRows() {
            val visible = (if (showAll.isChecked) allEnabled else claimants + disabled) +
                listOfNotNull(DecoderNames.PLATFORM_DOLBY.takeIf { platformAvailable })
            if (!userSelection || selection !in visible) {
                selection = DecoderNames.PLATFORM_DOLBY.takeIf { platformAvailable && platformEnabled }
                    ?: claimants.firstOrNull() ?: visible.firstOrNull()
            }
            rows.removeAllViews()
            if (visible.isEmpty()) {
                rows.addView(TextView(context).apply {
                    text = "No compatible cores found."
                    gravity = Gravity.CENTER
                    TextViewCompat.setTextAppearance(this, MaterialR.style.TextAppearance_Material3_BodyMedium)
                    setTextColor(palette.onSurfaceVariant)
                }, LinearLayout.LayoutParams(-1, -2))
            }
            val radioButtons = visible.associateWith { core ->
                MaterialRadioButton(context).apply {
                    text = if (core in disabled || (core == DecoderNames.PLATFORM_DOLBY && !platformEnabled)) {
                        "$core (disabled)"
                    } else core
                    configureChoiceRow(palette)
                    setTextColor(palette.onSurface)
                    isChecked = core == selection
                    rows.addView(this, LinearLayout.LayoutParams(-1, -2))
                }
            }
            radioButtons.forEach { (core, button) ->
                button.setOnClickListener {
                    selection = core
                    userSelection = true
                    radioButtons.forEach { (name, row) -> row.isChecked = name == core }
                    updateActions()
                }
            }
            list.scrollTo(0, 0)
            updateActions()
        }

        handle.dialog.showAdaptiveFloating()
        loadJob = scope.launch {
            val path = localFile?.absolutePath ?: fileName
            val showDisabled = prefs.getBoolean(AppPreferenceKeys.PLAY_WITH_SHOW_DISABLED_CORES, true)
            platformEnabled = prefs.getBoolean(
                AppPreferenceKeys.PLATFORM_DOLBY_DECODER,
                AppDefaults.OutputPipeline.platformDolbyDecoder
            )
            val options = withContext(Dispatchers.IO) { readPlayWithNativeChoices(path, showDisabled) }
            claimants = options.claimants
            disabled = options.disabledSupporters
            allEnabled = options.allEnabled
            showAll.isEnabled = true
            showAll.setOnCheckedChangeListener { _, _ ->
                userSelection = false
                renderRows()
            }
            renderRows()
            if (localFile != null && (platformEnabled || showDisabled) &&
                withContext(Dispatchers.IO) { NativeBridge.platformDolbyClaims(path) }
            ) {
                platformAvailable = true
                renderRows()
            }
        }
        return handle.dialog
    }

    private fun checkbox(context: Context, palette: XmlDialogPalette, label: String): MaterialCheckBox =
        MaterialCheckBox(context).apply {
            text = label
            configureChoiceRow(palette)
        }

    private fun CompoundButton.configureChoiceRow(palette: XmlDialogPalette) {
        TextViewCompat.setTextAppearance(this, MaterialR.style.TextAppearance_Material3_BodyMedium)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = palette.dp(32)
        setPadding(palette.dp(8), 0, palette.dp(8), 0)
        compoundDrawablePadding = palette.dp(8)
    }
}
