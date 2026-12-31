package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.content.res.ColorStateList
import android.os.Environment
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.databinding.SheetDirectoryTreeBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import java.io.File

object DirectoryTreeXmlSheet {

    private data class TreeNode(
        val file: File,
        val displayName: String,
        val depth: Int,
        val hasChildren: Boolean,
        val isExpanded: Boolean,
        val isCurrent: Boolean
    )

    fun show(
        context: Context,
        initialDir: File,
        title: String = "Browse Folders",
        onDirectorySelected: (File) -> Unit
    ): BottomSheetDialog {
        val binding = SheetDirectoryTreeBinding.inflate(LayoutInflater.from(context))
        val sheet = BottomSheetDialog(context)
        binding.tvSheetTitle.text = title

        val targetDir = if (initialDir.isDirectory) initialDir else initialDir.parentFile ?: File("/")
        val internalRoot = Environment.getExternalStorageDirectory()
        val treeRoot = if (targetDir.absolutePath.startsWith(internalRoot.absolutePath)) {
            internalRoot
        } else {
            File("/")
        }
        val rootLabel = if (treeRoot.absolutePath == internalRoot.absolutePath) {
            "Internal storage"
        } else {
            "Root"
        }

        val expandedPaths = LinkedHashSet<String>()
        expandedPaths.add(treeRoot.absolutePath)
        var cursor: File? = targetDir
        while (cursor != null) {
            expandedPaths.add(cursor.absolutePath)
            if (cursor.absolutePath == treeRoot.absolutePath) break
            cursor = cursor.parentFile
        }

        val childCache = HashMap<String, List<File>>()
        fun childDirsOf(dir: File): List<File> = childCache.getOrPut(dir.absolutePath) {
            runCatching {
                dir.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase() }
                    .orEmpty()
            }.getOrDefault(emptyList())
        }

        val visibleNodes = mutableListOf<TreeNode>()
        lateinit var adapter: TreeAdapter

        fun rebuildTree() {
            visibleNodes.clear()
            fun visit(dir: File, depth: Int, label: String) {
                val children = childDirsOf(dir)
                val isExpanded = expandedPaths.contains(dir.absolutePath)
                visibleNodes.add(
                    TreeNode(
                        file = dir,
                        displayName = label,
                        depth = depth,
                        hasChildren = children.isNotEmpty(),
                        isExpanded = isExpanded,
                        isCurrent = dir.absolutePath == targetDir.absolutePath
                    )
                )
                if (isExpanded && children.isNotEmpty()) {
                    children.forEach { child -> visit(child, depth + 1, child.name) }
                }
            }
            visit(treeRoot, 0, rootLabel)
            adapter.notifyDataSetChanged()
        }

        adapter = TreeAdapter(
            nodes = visibleNodes,
            onToggleExpand = { node ->
                val key = node.file.absolutePath
                if (expandedPaths.contains(key)) {
                    expandedPaths.remove(key)
                } else {
                    expandedPaths.add(key)
                }
                rebuildTree()
            },
            onSelect = { node ->
                sheet.dismiss()
                onDirectorySelected(node.file)
            }
        )

        binding.rvDirectoryList.layoutManager = LinearLayoutManager(context)
        binding.rvDirectoryList.adapter = adapter
        rebuildTree()

        val currentIndex = visibleNodes.indexOfFirst { it.isCurrent }
        if (currentIndex > 0) {
            binding.rvDirectoryList.scrollToPosition((currentIndex - 2).coerceAtLeast(0))
        }

        sheet.setContentView(binding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
        return sheet
    }

    private class TreeAdapter(
        private val nodes: List<TreeNode>,
        private val onToggleExpand: (TreeNode) -> Unit,
        private val onSelect: (TreeNode) -> Unit
    ) : RecyclerView.Adapter<TreeAdapter.VH>() {

        class VH(
            val row: LinearLayout,
            val chevron: ImageView,
            val folderIcon: ImageView,
            val label: TextView
        ) : RecyclerView.ViewHolder(row)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val d = ctx.resources.displayMetrics.density
            val row = LinearLayout(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (44 * d).toInt()
                isClickable = true
                isFocusable = true
                val tv = TypedValue()
                ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
            }
            val chevron = ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams((32 * d).toInt(), (32 * d).toInt())
                val pad = (6 * d).toInt()
                setPadding(pad, pad, pad, pad)
                scaleType = ImageView.ScaleType.FIT_CENTER
                isClickable = true
                isFocusable = true
            }
            val folderIcon = ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams((20 * d).toInt(), (20 * d).toInt()).apply {
                    marginStart = (2 * d).toInt()
                    marginEnd = (12 * d).toInt()
                }
                setImageResource(R.drawable.ic_folder)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val label = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                val tv = TypedValue()
                ctx.theme.resolveAttribute(com.google.android.material.R.attr.textAppearanceBodyLarge, tv, true)
                setTextAppearance(tv.resourceId)
            }
            row.addView(chevron)
            row.addView(folderIcon)
            row.addView(label)
            return VH(row, chevron, folderIcon, label)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val node = nodes[position]
            val ctx = holder.row.context
            val d = ctx.resources.displayMetrics.density
            val startPad = ((8 + node.depth * 18) * d).toInt()
            holder.row.setPadding(startPad, (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())

            val primary = MaterialColors.getColor(holder.row, androidx.appcompat.R.attr.colorPrimary)
            val onSurface = MaterialColors.getColor(holder.row, com.google.android.material.R.attr.colorOnSurface)
            val onSurfaceVariant = MaterialColors.getColor(
                holder.row,
                com.google.android.material.R.attr.colorOnSurfaceVariant
            )

            if (node.hasChildren) {
                holder.chevron.visibility = View.VISIBLE
                holder.chevron.setImageResource(
                    if (node.isExpanded) R.drawable.ic_expand_more else R.drawable.ic_chevron_right
                )
                ImageViewCompat.setImageTintList(holder.chevron, ColorStateList.valueOf(onSurfaceVariant))
                holder.chevron.setOnClickListener { onToggleExpand(node) }
            } else {
                holder.chevron.visibility = View.INVISIBLE
                holder.chevron.setOnClickListener(null)
            }

            ImageViewCompat.setImageTintList(
                holder.folderIcon,
                ColorStateList.valueOf(if (node.isCurrent) primary else onSurfaceVariant)
            )
            holder.label.text = node.displayName
            holder.label.setTextColor(if (node.isCurrent) primary else onSurface)
            SiliconTypeface.applyWeight(holder.label, if (node.isCurrent) 700 else 400)

            holder.row.setOnClickListener { onSelect(node) }
        }

        override fun getItemCount(): Int = nodes.size
    }
}
