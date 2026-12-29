package com.flopster101.siliconplayer.ui.xml.settings

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.BuildConfig
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.settings.porting.ImportPreview
import com.flopster101.siliconplayer.settings.porting.PortingNode
import com.flopster101.siliconplayer.settings.porting.PortingSection
import com.flopster101.siliconplayer.settings.porting.SETTINGS_PORTING_CONFIG_VERSION
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.dialogs.MaxHeightScrollView
import com.flopster101.siliconplayer.ui.xml.dialogs.XmlDialogPalette
import com.flopster101.siliconplayer.ui.xml.dialogs.computeAdaptiveDialogWidthPx
import com.flopster101.siliconplayer.ui.xml.dialogs.xmlRippleDrawable
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.roundToInt

internal class SettingsPortingXmlDialog(
    private val context: Context,
    private val catalog: List<PortingSection>,
    private val onShare: (Set<String>) -> Unit,
    private val onExport: (Set<String>) -> Unit,
    private val onImport: () -> Unit,
    private val onConfirmImport: (preview: ImportPreview.Ok, importText: String, selectedIds: Set<String>) -> Unit,
    private val onClosed: () -> Unit
) {
    private val palette = XmlDialogPalette(context)
    private val allEntries = catalog.flatMap { section -> section.children.flatMap(::flattenEntries) }
    private val selection = LinkedHashMap<String, Boolean>().apply {
        allEntries.forEach { put(it.entry.id, it.entry.defaultSelected) }
    }
    private val checkboxes = LinkedHashMap<String, MaterialCheckBox>()
    private val busyButtons = mutableListOf<MaterialButton>()

    private var busy = false
    private var inConfirmMode = false
    private var selectedCountView: TextView? = null
    private var dialog: AlertDialog? = null
    private var rootFrame: FrameLayout? = null
    private var treeRoot: View? = null
    private var confirmRoot: View? = null

    fun show() {
        if (dialog?.isShowing == true) return
        val container = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val tree = buildTreeView()
        treeRoot = tree
        container.addView(tree)
        rootFrame = container

        val alert = MaterialAlertDialogBuilder(context)
            .setView(container)
            .create()
        alert.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && inConfirmMode) {
                returnToTree()
                true
            } else {
                false
            }
        }
        alert.setOnDismissListener {
            dialog = null
            rootFrame = null
            treeRoot = null
            confirmRoot = null
            selectedCountView = null
            checkboxes.clear()
            busyButtons.clear()
            onClosed()
        }
        dialog = alert
        alert.show()
        alert.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout(computeAdaptiveDialogWidthPx(context), WindowManager.LayoutParams.WRAP_CONTENT)
        }
        applyBusyState()
    }

    fun setBusy(isBusy: Boolean) {
        busy = isBusy
        applyBusyState()
    }

    fun showImportConfirm(preview: ImportPreview.Ok, importText: String) {
        val frame = rootFrame ?: return
        inConfirmMode = true
        busy = false
        confirmRoot?.let { frame.removeView(it) }
        val confirm = buildConfirmView(preview, importText)
        confirmRoot = confirm
        treeRoot?.visibility = View.GONE
        frame.addView(confirm)
        applyBusyState()
    }

    fun dismiss() {
        dialog?.dismiss()
    }

    private fun returnToTree() {
        val frame = rootFrame ?: return
        inConfirmMode = false
        confirmRoot?.let { frame.removeView(it) }
        confirmRoot = null
        treeRoot?.visibility = View.VISIBLE
        applyBusyState()
    }

    private fun selectedLeafIds(): Set<String> =
        allEntries
            .filter { it.children.isEmpty() && selection[it.entry.id] == true }
            .map { it.entry.id }
            .toSet()

    private fun toggleEntry(id: String) {
        val holder = allEntries.firstOrNull { it.entry.id == id } ?: return
        val targets = listOf(holder) + descendants(holder)
        val shouldSelect = targets.any { selection[it.entry.id] != true }
        targets.forEach { selection[it.entry.id] = shouldSelect }
        syncSelectionUi()
    }

    private fun toggleAll(selectAll: Boolean) {
        allEntries.forEach { selection[it.entry.id] = selectAll }
        syncSelectionUi()
    }

    private fun syncSelectionUi() {
        allEntries.forEach { holder ->
            val box = checkboxes[holder.entry.id] ?: return@forEach
            box.checkedState = checkboxStateFor(holder)
        }
        selectedCountView?.text = "${selectedLeafIds().size} selected"
    }

    private fun checkboxStateFor(node: PortingNode.EntryHolder): Int {
        val selectable = listOf(node) + descendants(node)
        val checked = selectable.all { selection[it.entry.id] == true }
        val indeterminate = !checked && selectable.any { selection[it.entry.id] == true }
        return when {
            indeterminate -> MaterialCheckBox.STATE_INDETERMINATE
            checked -> MaterialCheckBox.STATE_CHECKED
            else -> MaterialCheckBox.STATE_UNCHECKED
        }
    }

    private fun applyBusyState() {
        busyButtons.forEach { button ->
            button.isEnabled = !busy
            button.alpha = if (busy) 0.38f else 1f
        }
    }

    private fun buildTreeView(): View {
        checkboxes.clear()
        val (root, content, footer) = createAlertShell("Export and import settings")

        content.addView(TextView(context).apply {
            text = "Choose settings to export, or select what to import from a .spxs file."
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
        })

        content.addView(spacer(12))

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = palette.dp(4)
                bottomMargin = palette.dp(4)
            }
        }
        actionsRow.addView(createTonalPillButton("Select all") { toggleAll(true) })
        actionsRow.addView(View(context), LinearLayout.LayoutParams(palette.dp(8), 0))
        actionsRow.addView(createOutlinedPillButton("Deselect all") { toggleAll(false) })
        content.addView(actionsRow)

        val countText = TextView(context).apply {
            text = "${selectedLeafIds().size} selected"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(palette.onSurfaceVariant)
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        selectedCountView = countText
        content.addView(countText)

        content.addView(spacer(8))

        catalog.forEach { section ->
            content.addView(TextView(context).apply {
                text = section.label.uppercase()
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(palette.onSurfaceVariant)
                setPadding(palette.dp(8), palette.dp(14), palette.dp(8), palette.dp(6))
            })
            section.children.forEach { child ->
                when (child) {
                    is PortingNode.Label -> {
                        content.addView(TextView(context).apply {
                            text = child.label
                            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                            SiliconTypeface.applyWeight(this, 500)
                            setTextColor(palette.onSurfaceVariant)
                            setPadding(palette.dp(16), palette.dp(6), palette.dp(8), palette.dp(2))
                        })
                    }
                    is PortingNode.EntryHolder -> {
                        appendEntryRows(content, child, depth = 0, ancestorPathLast = emptyList())
                    }
                }
            }
        }

        val cancelBtn = createTextActionButton("Cancel") { dismiss() }
        val shareBtn = createTextActionButton("Share") { onShare(selectedLeafIds()) }
        val exportBtn = createTextActionButton("Export") { onExport(selectedLeafIds()) }
        val importBtn = createTextActionButton("Import") { onImport() }
        busyButtons.addAll(listOf(shareBtn, exportBtn, importBtn))

        footer.addView(cancelBtn)
        footer.addView(shareBtn)
        footer.addView(exportBtn)
        footer.addView(importBtn)
        return root
    }

    private fun appendEntryRows(
        container: LinearLayout,
        node: PortingNode.EntryHolder,
        depth: Int,
        ancestorPathLast: List<Boolean>
    ) {
        val row = PortingTreeRowView(
            context = context,
            palette = palette,
            depth = depth,
            hasChildren = node.children.isNotEmpty(),
            ancestorPathLast = ancestorPathLast
        ).apply {
            isClickable = true
            isFocusable = true
            background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, 0f)
            setPadding(
                palette.dp(16 + depth * 20),
                palette.dp(2),
                palette.dp(8),
                palette.dp(2)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { toggleEntry(node.entry.id) }
        }

        val checkbox = MaterialCheckBox(context).apply {
            text = null
            isCenterIfNoTextEnabled = true
            isClickable = false
            isFocusable = false
            isDuplicateParentStateEnabled = false
            minimumWidth = palette.dp(48)
            minimumHeight = palette.dp(48)
            checkedState = checkboxStateFor(node)
            layoutParams = LinearLayout.LayoutParams(palette.dp(48), palette.dp(48))
        }
        checkboxes[node.entry.id] = checkbox
        row.addView(checkbox)

        row.addView(TextView(context).apply {
            text = node.entry.label
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = palette.dp(8)
            }
        })

        container.addView(row)
        node.children.forEachIndexed { index, child ->
            appendEntryRows(
                container = container,
                node = child,
                depth = depth + 1,
                ancestorPathLast = ancestorPathLast + (index == node.children.lastIndex)
            )
        }
    }

    private fun buildConfirmView(preview: ImportPreview.Ok, importText: String): View {
        val (root, content, footer) = createAlertShell("Import these settings?")
        val versionDiffers = preview.meta.configVersion != SETTINGS_PORTING_CONFIG_VERSION
        val appDiffers = preview.meta.appVersion.isNotBlank() &&
            preview.meta.appVersion != BuildConfig.VERSION_NAME

        content.addView(TextView(context).apply {
            text = "From ${preview.meta.appVersion.ifBlank { "an unknown version" }} " +
                "(${preview.meta.appPlatform.ifBlank { "unknown platform" }}). " +
                "Anything unavailable on this platform is skipped and listed below before importing."
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
        })

        if (versionDiffers) {
            content.addView(spacer(8))
            content.addView(TextView(context).apply {
                text = "Settings file format differs (file v${preview.meta.configVersion}, " +
                    "this build v${SETTINGS_PORTING_CONFIG_VERSION}). Unknown entries are skipped."
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(palette.error)
            })
        }
        if (appDiffers) {
            content.addView(spacer(8))
            content.addView(TextView(context).apply {
                text = "App version differs (file ${preview.meta.appVersion}, this build ${BuildConfig.VERSION_NAME})."
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(palette.error)
            })
        }

        if (preview.skipped.isNotEmpty()) {
            content.addView(spacer(12))
            content.addView(TextView(context).apply {
                text = "${preview.skipped.size} values will be skipped:"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(palette.onSurfaceVariant)
            })
            val bySection = preview.skipped.groupBy { it.sectionLabel to it.entryLabel }
            bySection.forEach { (id, items) ->
                content.addView(spacer(8))
                content.addView(TextView(context).apply {
                    text = id.first + if (id.second.isNotBlank()) " — ${id.second}" else ""
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                    SiliconTypeface.applyWeight(this, 500)
                    setTextColor(palette.onSurfaceVariant)
                })
                items.take(6).forEach { item ->
                    content.addView(TextView(context).apply {
                        text = "${item.key} · ${item.reason}"
                        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                        setTextColor(palette.onSurfaceVariant)
                    })
                }
                if (items.size > 6) {
                    content.addView(TextView(context).apply {
                        text = "…and ${items.size - 6} more"
                        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                        setTextColor(palette.onSurfaceVariant)
                    })
                }
            }
        }

        content.addView(spacer(12))
        preview.sections.forEach { sec ->
            content.addView(TextView(context).apply {
                text = "${sec.sectionLabel} — ${sec.entryLabel}"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(palette.onSurfaceVariant)
                setPadding(0, palette.dp(4), 0, 0)
            })
            content.addView(TextView(context).apply {
                text = "${sec.toApply.size} values applied, ${sec.resetToDefault.size} reset to defaults"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(palette.onSurfaceVariant)
            })
        }

        val cancelBtn = createTextActionButton("Cancel") { returnToTree() }
        val confirmBtn = createTextActionButton("Confirm import") {
            onConfirmImport(preview, importText, selectedLeafIds())
        }
        busyButtons.add(confirmBtn)

        footer.addView(cancelBtn)
        footer.addView(confirmBtn)
        return root
    }

    private fun createAlertShell(title: String): Triple<LinearLayout, LinearLayout, LinearLayout> {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(28f)
                setColor(palette.surfaceContainerHigh)
            }
            layoutParams = FrameLayout.LayoutParams(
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

        val maxBodyPx = (palette.dpf(640f) - palette.dpf(152f))
            .coerceAtMost(context.resources.displayMetrics.heightPixels * 0.65f)
        val scroll = MaxHeightScrollView(context).apply {
            maxHeightPx = maxBodyPx
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(palette.dp(24), 0, palette.dp(24), palette.dp(8))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(content)
        root.addView(scroll)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(16), palette.dp(16), palette.dp(24), palette.dp(24))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(footer)
        return Triple(root, content, footer)
    }

    private fun createTonalPillButton(label: String, onClick: () -> Unit): MaterialButton {
        val ctx = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TonalButton)
        return MaterialButton(ctx).apply {
            text = label
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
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
            setPadding(palette.dp(24), 0, palette.dp(24), 0)
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { onClick() }
        }
    }

    private fun createOutlinedPillButton(label: String, onClick: () -> Unit): MaterialButton {
        val ctx = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_OutlinedButton)
        return MaterialButton(ctx).apply {
            text = label
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(palette.primary)
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
            strokeColor = ColorStateList.valueOf(palette.outline)
            strokeWidth = palette.dp(1).coerceAtLeast(1)
            cornerRadius = palette.dp(20)
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = palette.dp(40)
            minimumHeight = palette.dp(40)
            setPadding(palette.dp(24), 0, palette.dp(24), 0)
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { onClick() }
        }
    }

    private fun createTextActionButton(label: String, onClick: () -> Unit): MaterialButton {
        val ctx = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TextButton)
        return MaterialButton(ctx).apply {
            text = label
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(palette.primary)
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
            cornerRadius = palette.dp(20)
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = palette.dp(40)
            minimumHeight = palette.dp(40)
            setPadding(palette.dp(12), 0, palette.dp(12), 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = palette.dp(4)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun spacer(heightDp: Int): View =
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, palette.dp(heightDp))
        }

    private class PortingTreeRowView(
        context: Context,
        private val palette: XmlDialogPalette,
        private val depth: Int,
        private val hasChildren: Boolean,
        private val ancestorPathLast: List<Boolean>
    ) : LinearLayout(context) {
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(palette.onSurfaceVariant, (0.55f * 255f).roundToInt())
            strokeWidth = palette.dpf(1f)
            style = Paint.Style.STROKE
        }

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setWillNotDraw(false)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val centerY = height / 2f
            val connectorStartX = palette.dpf(16f)
            val connectorStep = palette.dpf(20f)
            if (depth > 0) {
                for (level in 0 until depth) {
                    val connectorX = connectorStartX + palette.dpf(24f) + level * connectorStep
                    val isLastBranchDescendant = level < depth - 1 && ancestorPathLast.getOrNull(level) == true
                    if (isLastBranchDescendant) continue
                    val endsAtThisRow = level == depth - 1 && ancestorPathLast.getOrNull(level) == true
                    canvas.drawLine(
                        connectorX,
                        0f,
                        connectorX,
                        if (endsAtThisRow) centerY else height.toFloat(),
                        linePaint
                    )
                }
                val incomingX = connectorStartX + palette.dpf(24f) + (depth - 1) * connectorStep
                canvas.drawLine(
                    incomingX,
                    centerY,
                    connectorStartX + depth * connectorStep + palette.dpf(14f),
                    centerY,
                    linePaint
                )
            }
            if (hasChildren) {
                val outgoingX = connectorStartX + palette.dpf(24f) + depth * connectorStep
                canvas.drawLine(
                    outgoingX,
                    centerY + palette.dpf(12f),
                    outgoingX,
                    height.toFloat(),
                    linePaint
                )
            }
        }
    }

    private companion object {
        fun flattenEntries(node: PortingNode): List<PortingNode.EntryHolder> =
            when (node) {
                is PortingNode.Label -> emptyList()
                is PortingNode.EntryHolder -> listOf(node) + node.children.flatMap(::flattenEntries)
            }

        fun descendants(node: PortingNode.EntryHolder): List<PortingNode.EntryHolder> =
            node.children.flatMap { child -> listOf(child) + descendants(child) }
    }
}
