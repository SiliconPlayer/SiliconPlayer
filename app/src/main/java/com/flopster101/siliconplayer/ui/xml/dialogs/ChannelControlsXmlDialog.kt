package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

data class ChannelToggleState(
    val id: String,
    val label: String,
    val muted: Boolean = false
)

object ChannelControlsXmlDialog {

    fun show(
        context: Context,
        masterChannels: List<ChannelToggleState> = listOf(
            ChannelToggleState("L", "Left"),
            ChannelToggleState("R", "Right")
        ),
        coreChannels: List<ChannelToggleState>,
        onToggleMaster: (String, Boolean) -> Unit,
        onToggleCore: (String, Boolean) -> Unit,
        onUnmuteAll: () -> Unit
    ): AlertDialog {
        val d = context.resources.displayMetrics.density
        val pad = (20 * d).toInt()
        val gap = (8 * d).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * d).toInt(), pad, (8 * d).toInt())
        }

        val allButtons = mutableListOf<Pair<MaterialButton, () -> Unit>>()

        fun addSection(title: String, items: List<ChannelToggleState>, onToggle: (String, Boolean) -> Unit) {
            if (items.isEmpty()) return
            root.addView(TextView(context).apply {
                text = title
                textSize = 13f
                alpha = 0.75f
                setPadding(0, (8 * d).toInt(), 0, (6 * d).toInt())
            })
            val grid = GridLayout(context).apply {
                columnCount = 2
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            items.forEach { ch ->
                var isMuted = ch.muted
                val btn = MaterialButton(
                    context,
                    null,
                    com.google.android.material.R.attr.materialButtonTonalStyle
                ).apply {
                    text = ch.label
                    alpha = if (isMuted) 0.45f else 1.0f
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        setMargins(gap / 2, gap / 2, gap / 2, gap / 2)
                    }
                    setOnClickListener {
                        isMuted = !isMuted
                        alpha = if (isMuted) 0.45f else 1.0f
                        onToggle(ch.id, isMuted)
                    }
                }
                allButtons.add(btn to {
                    isMuted = false
                    btn.alpha = 1.0f
                })
                grid.addView(btn)
            }
            root.addView(grid)
        }

        addSection("Master channels", masterChannels, onToggleMaster)
        addSection("Core channels", coreChannels, onToggleCore)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Channel controls")
            .setView(root)
            .setNeutralButton("Unmute all", null)
            .setPositiveButton("Done", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                allButtons.forEach { (_, reset) -> reset() }
                onUnmuteAll()
            }
        }
        dialog.show()
        return dialog
    }
}
