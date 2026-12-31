package com.flopster101.siliconplayer.ui.xml.playlists

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.databinding.FragmentPlaylistsBinding
import com.google.android.material.chip.Chip

class PlaylistsXmlFragment : Fragment() {

    interface Host {
        fun onNavigateUp()
        fun onBreadcrumbClick(folderId: String?)
        fun onSortClick(anchor: View)
        fun onNewPlaylistClick()
        fun onRowClick(item: PlaylistRowUiItem)
        fun onRowLongClick(item: PlaylistRowUiItem)
        fun onRowOverflowClick(item: PlaylistRowUiItem, anchor: View)
        fun onPlaylistReordered(fromIndex: Int, toIndex: Int)
        fun onSelectionClose()
        fun onSelectionPin()
        fun onSelectionDelete()
    }

    private var _binding: FragmentPlaylistsBinding? = null
    private val binding get() = _binding!!

    var host: Host? = null
    private lateinit var itemTouchHelper: ItemTouchHelper

    private val adapter by lazy {
        PlaylistRowAdapter(object : PlaylistRowAdapter.Callbacks {
            override fun onClick(item: PlaylistRowUiItem) { host?.onRowClick(item) }
            override fun onLongClick(item: PlaylistRowUiItem) { host?.onRowLongClick(item) }
            override fun onOverflowClick(item: PlaylistRowUiItem, anchor: View) {
                host?.onRowOverflowClick(item, anchor)
            }
            override fun onStartDrag(holder: RecyclerView.ViewHolder) {
                itemTouchHelper.startDrag(holder)
            }
        })
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlaylistsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.playlistsRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.playlistsRecyclerView.adapter = adapter

        itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false

            override fun onMove(
                rv: RecyclerView,
                source: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = source.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                host?.onPlaylistReordered(from, to)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        })
        itemTouchHelper.attachToRecyclerView(binding.playlistsRecyclerView)

        binding.playlistsToolbar.setNavigationOnClickListener { host?.onNavigateUp() }
        binding.btnSort.setOnClickListener { host?.onSortClick(it) }
        binding.fabNewPlaylist.setOnClickListener { host?.onNewPlaylistClick() }
        binding.btnReorderToggle.setOnClickListener {
            adapter.reorderMode = !adapter.reorderMode
            binding.btnReorderToggle.text = if (adapter.reorderMode) "Done" else "Reorder"
        }
        binding.btnSelectionClose.setOnClickListener { host?.onSelectionClose() }
        binding.btnSelectionPin.setOnClickListener { host?.onSelectionPin() }
        binding.btnSelectionDelete.setOnClickListener { host?.onSelectionDelete() }
    }

    fun submitRows(rows: List<PlaylistRowUiItem>, summaryText: String, canReorder: Boolean) {
        adapter.submitList(rows)
        binding.tvPlaylistCount.text = summaryText
        binding.btnReorderToggle.visibility = if (canReorder) View.VISIBLE else View.GONE
        binding.playlistsEmptyState.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        binding.playlistsRecyclerView.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
    }

    fun updateBreadcrumbs(segments: List<Pair<String?, String>>) {
        binding.breadcrumbGroup.removeAllViews()
        binding.breadcrumbScroll.visibility = if (segments.size > 1) View.VISIBLE else View.GONE
        segments.forEach { (folderId, label) ->
            val chip = Chip(requireContext()).apply {
                text = label
                isCheckable = false
                setOnClickListener { host?.onBreadcrumbClick(folderId) }
            }
            binding.breadcrumbGroup.addView(chip)
        }
    }

    fun setMiniPlayerBottomInsetPx(insetPx: Int) {
        _binding?.let { b ->
            val baseFabMargin = (16 * resources.displayMetrics.density).toInt()
            val lp = b.fabNewPlaylist.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                lp.bottomMargin = baseFabMargin + insetPx
                b.fabNewPlaylist.layoutParams = lp
            }
            b.playlistsRecyclerView.setPadding(
                b.playlistsRecyclerView.paddingLeft,
                b.playlistsRecyclerView.paddingTop,
                b.playlistsRecyclerView.paddingRight,
                baseFabMargin * 5 + insetPx
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
