package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.databinding.DialogTrackInfoBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object TrackInfoXmlDialog {

    data class InfoSection(
        val title: String,
        val rows: List<Pair<String, String>>
    )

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
                binding.trackInfoContainer.addView(row)
            }
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(binding.root)
            .setPositiveButton("Close", null)
            .show()
    }
}
