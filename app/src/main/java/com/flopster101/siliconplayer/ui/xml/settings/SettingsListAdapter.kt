package com.flopster101.siliconplayer.ui.xml.settings

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.databinding.ItemSettingAboutEntityBinding
import com.flopster101.siliconplayer.databinding.ItemSettingAboutHeroBinding
import com.flopster101.siliconplayer.databinding.ItemSettingAboutSectionBinding
import com.flopster101.siliconplayer.databinding.ItemSettingAudioCoreBinding
import com.flopster101.siliconplayer.databinding.ItemSettingDownloadPackBinding
import com.flopster101.siliconplayer.databinding.ItemSettingHintBinding
import com.flopster101.siliconplayer.databinding.ItemSettingLibrarySourceBinding
import com.flopster101.siliconplayer.databinding.ItemSettingNavigationBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSectionHeaderBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSoundfontAddBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSoundfontBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSoundfontLoadedBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSwitchBinding
import com.google.android.material.color.MaterialColors
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal class SettingsListAdapter(
    private val onStartDrag: ((RecyclerView.ViewHolder) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private enum class GroupPosition { SINGLE, TOP, MIDDLE, BOTTOM }

    private var items: List<SettingsRowItem> = emptyList()
    private var submitGeneration = 0

    val currentList: List<SettingsRowItem>
        get() = items

    fun submitList(list: List<SettingsRowItem>?, commitCallback: Runnable? = null) {
        val next = list ?: emptyList()
        if (next === items) {
            commitCallback?.run()
            return
        }
        val previous = items
        val generation = ++submitGeneration
        if (previous.isEmpty() || next.isEmpty()) {
            items = next
            if (previous.isEmpty()) {
                notifyItemRangeInserted(0, next.size)
            } else {
                notifyItemRangeRemoved(0, previous.size)
            }
            commitCallback?.run()
            return
        }
        diffExecutor.execute {
            val result = runCatching {
                DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                    override fun getOldListSize(): Int = previous.size
                    override fun getNewListSize(): Int = next.size
                    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                        DiffCallback.areItemsTheSame(previous[oldItemPosition], next[newItemPosition])
                    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                        DiffCallback.areContentsTheSame(previous[oldItemPosition], next[newItemPosition])
                })
            }.getOrNull()
            mainHandler.post {
                if (generation != submitGeneration) return@post
                items = next
                if (result != null) {
                    result.dispatchUpdatesTo(this@SettingsListAdapter)
                } else {
                    notifyDataSetChanged()
                }
                commitCallback?.run()
            }
        }
    }

    fun submitListNow(list: List<SettingsRowItem>) {
        submitGeneration++
        items = list
        notifyDataSetChanged()
    }

    private fun getItem(position: Int): SettingsRowItem = items[position]

    override fun getItemCount(): Int = items.size

    fun configureRecycledPool(pool: RecyclerView.RecycledViewPool) {
        pool.setMaxRecycledViews(VIEW_TYPE_HEADER, 16)
        pool.setMaxRecycledViews(VIEW_TYPE_HINT, 12)
        pool.setMaxRecycledViews(VIEW_TYPE_NAV, 24)
        pool.setMaxRecycledViews(VIEW_TYPE_SWITCH, 24)
        pool.setMaxRecycledViews(VIEW_TYPE_LIBRARY_SOURCE, 12)
        pool.setMaxRecycledViews(VIEW_TYPE_AUDIO_CORE, 20)
        pool.setMaxRecycledViews(VIEW_TYPE_SOUNDFONT_LOADED, 4)
        pool.setMaxRecycledViews(VIEW_TYPE_SOUNDFONT, 16)
        pool.setMaxRecycledViews(VIEW_TYPE_SOUNDFONT_ADD, 4)
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is SettingsRowItem.SectionHeader -> VIEW_TYPE_HEADER
        is SettingsRowItem.Hint -> VIEW_TYPE_HINT
        is SettingsRowItem.Navigation -> VIEW_TYPE_NAV
        is SettingsRowItem.Switch -> VIEW_TYPE_SWITCH
        is SettingsRowItem.LibrarySource -> VIEW_TYPE_LIBRARY_SOURCE
        is SettingsRowItem.AudioCore -> VIEW_TYPE_AUDIO_CORE
        is SettingsRowItem.AboutHero -> VIEW_TYPE_ABOUT_HERO
        is SettingsRowItem.AboutSection -> VIEW_TYPE_ABOUT_SECTION
        is SettingsRowItem.DownloadPack -> VIEW_TYPE_DOWNLOAD_PACK
        is SettingsRowItem.SoundFontLoaded -> VIEW_TYPE_SOUNDFONT_LOADED
        is SettingsRowItem.SoundFontCard -> VIEW_TYPE_SOUNDFONT
        is SettingsRowItem.SoundFontAdd -> VIEW_TYPE_SOUNDFONT_ADD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_HEADER -> HeaderHolder(ItemSettingSectionHeaderBinding.inflate(inflater, parent, false))
            VIEW_TYPE_HINT -> HintHolder(ItemSettingHintBinding.inflate(inflater, parent, false))
            VIEW_TYPE_NAV -> NavigationHolder(ItemSettingNavigationBinding.inflate(inflater, parent, false))
            VIEW_TYPE_SWITCH -> SwitchHolder(ItemSettingSwitchBinding.inflate(inflater, parent, false))
            VIEW_TYPE_LIBRARY_SOURCE -> LibrarySourceHolder(ItemSettingLibrarySourceBinding.inflate(inflater, parent, false))
            VIEW_TYPE_AUDIO_CORE -> AudioCoreHolder(ItemSettingAudioCoreBinding.inflate(inflater, parent, false))
            VIEW_TYPE_ABOUT_HERO -> AboutHeroHolder(ItemSettingAboutHeroBinding.inflate(inflater, parent, false))
            VIEW_TYPE_ABOUT_SECTION -> AboutSectionHolder(ItemSettingAboutSectionBinding.inflate(inflater, parent, false))
            VIEW_TYPE_DOWNLOAD_PACK -> DownloadPackHolder(ItemSettingDownloadPackBinding.inflate(inflater, parent, false))
            VIEW_TYPE_SOUNDFONT_LOADED -> SoundFontLoadedHolder(ItemSettingSoundfontLoadedBinding.inflate(inflater, parent, false))
            VIEW_TYPE_SOUNDFONT -> SoundFontCardHolder(ItemSettingSoundfontBinding.inflate(inflater, parent, false))
            VIEW_TYPE_SOUNDFONT_ADD -> SoundFontAddHolder(ItemSettingSoundfontAddBinding.inflate(inflater, parent, false))
            else -> error("Unknown settings viewType: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        val groupPos = computeGroupPosition(position)
        when (holder) {
            is HeaderHolder -> holder.bind(item as SettingsRowItem.SectionHeader)
            is HintHolder -> holder.bind(item as SettingsRowItem.Hint)
            is NavigationHolder -> holder.bind(item as SettingsRowItem.Navigation, groupPos)
            is SwitchHolder -> holder.bind(item as SettingsRowItem.Switch, groupPos)
            is LibrarySourceHolder -> holder.bind(item as SettingsRowItem.LibrarySource, groupPos)
            is AudioCoreHolder -> holder.bind(item as SettingsRowItem.AudioCore, groupPos)
            is AboutHeroHolder -> holder.bind(item as SettingsRowItem.AboutHero)
            is AboutSectionHolder -> holder.bind(item as SettingsRowItem.AboutSection)
            is DownloadPackHolder -> holder.bind(item as SettingsRowItem.DownloadPack, groupPos)
            is SoundFontLoadedHolder -> holder.bind(item as SettingsRowItem.SoundFontLoaded, groupPos)
            is SoundFontCardHolder -> holder.bind(item as SettingsRowItem.SoundFontCard, groupPos)
            is SoundFontAddHolder -> holder.bind(item as SettingsRowItem.SoundFontAdd, groupPos)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        onBindViewHolder(holder, position)
    }

    private fun isGroupedCard(item: SettingsRowItem): Boolean =
        item !is SettingsRowItem.SectionHeader &&
            item !is SettingsRowItem.Hint &&
            item !is SettingsRowItem.AboutHero &&
            item !is SettingsRowItem.AboutSection

    private fun computeGroupPosition(position: Int): GroupPosition {
        val list = currentList
        val prevIsCard = position > 0 && isGroupedCard(list[position - 1])
        val nextIsCard = position + 1 < list.size && isGroupedCard(list[position + 1])
        return when {
            !prevIsCard && !nextIsCard -> GroupPosition.SINGLE
            !prevIsCard && nextIsCard -> GroupPosition.TOP
            prevIsCard && nextIsCard -> GroupPosition.MIDDLE
            else -> GroupPosition.BOTTOM
        }
    }

    private var cachedBgColor: Int = 0
    private var cachedRippleColor: Int = 0
    private var cachedColorsResolved: Boolean = false

    private fun ensureRowColors(view: View) {
        if (cachedColorsResolved) return
        cachedColorsResolved = true
        cachedBgColor = MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceContainerLow)
        val onSurface = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface)
        cachedRippleColor = ColorUtils.setAlphaComponent(onSurface, (255 * 0.12f).toInt())
    }

    private fun applyGroupCardStyle(card: View, pos: GroupPosition) {
        if (card.getTag(R.id.cardContainer) == pos) return
        card.setTag(R.id.cardContainer, pos)
        ensureRowColors(card)
        val density = card.resources.displayMetrics.density
        val outer = 20f * density
        val inner = 4f * density
        val topRadius = if (pos == GroupPosition.SINGLE || pos == GroupPosition.TOP) outer else inner
        val bottomRadius = if (pos == GroupPosition.SINGLE || pos == GroupPosition.BOTTOM) outer else inner
        val radii = floatArrayOf(
            topRadius, topRadius, topRadius, topRadius,
            bottomRadius, bottomRadius, bottomRadius, bottomRadius
        )
        val content = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setColor(cachedBgColor)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setColor(Color.WHITE)
        }
        card.background = RippleDrawable(ColorStateList.valueOf(cachedRippleColor), content, mask)
        val lp = card.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val topMargin = if (pos == GroupPosition.MIDDLE || pos == GroupPosition.BOTTOM) (2f * density).toInt() else 0
        if (lp.topMargin != topMargin || lp.bottomMargin != 0) {
            lp.topMargin = topMargin
            lp.bottomMargin = 0
            card.layoutParams = lp
        }
    }

    private class HeaderHolder(private val binding: ItemSettingSectionHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.SectionHeader) {
            val density = binding.root.resources.displayMetrics.density
            binding.sectionTitle.text = item.title
            SiliconTypeface.applyWeight(binding.sectionTitle, 500, if (item.tintedPrimary) null else "label-large", 500)
            val topDp = when {
                item.tintedPrimary -> 24f
                item.isFirst -> 4f
                else -> 20f
            }
            val startDp = if (item.tintedPrimary) 16f else 8f
            binding.sectionTitle.setPadding(
                (startDp * density).toInt(),
                (topDp * density).toInt(),
                (8f * density).toInt(),
                (8f * density).toInt()
            )
            val colorAttr = if (item.tintedPrimary) {
                androidx.appcompat.R.attr.colorPrimary
            } else {
                com.google.android.material.R.attr.colorOnSurfaceVariant
            }
            binding.sectionTitle.setTextColor(
                MaterialColors.getColor(binding.sectionTitle, colorAttr)
            )
        }
    }

    private class HintHolder(private val binding: ItemSettingHintBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            SiliconTypeface.applyWeight(binding.hintText, 400)
        }

        fun bind(item: SettingsRowItem.Hint) {
            binding.hintText.text = item.text
        }
    }

    private inner class NavigationHolder(private val binding: ItemSettingNavigationBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            SiliconTypeface.applyWeight(binding.titleText, 500)
            SiliconTypeface.applyWeight(binding.statusText, 600)
            SiliconTypeface.applyWeight(binding.valueText, 500)
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
        }

        fun bind(item: SettingsRowItem.Navigation, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            if (binding.titleText.text?.toString() != item.title) binding.titleText.text = item.title
            binding.statusText.text = item.statusText
            binding.statusText.isVisible = !item.statusText.isNullOrBlank()
            binding.descriptionText.text = item.description
            binding.descriptionText.isVisible = !item.description.isNullOrBlank()
            binding.valueText.text = item.valueText
            binding.valueText.isVisible = !item.valueText.isNullOrBlank()
            binding.chevronView.isVisible = item.showChevron && item.valueText.isNullOrBlank()
            val action = item.action
            binding.trailingAction.isVisible = action != null
            binding.trailingAction.isEnabled = item.enabled
            binding.trailingAction.setImageResource(action?.iconRes ?: 0)
            binding.trailingAction.contentDescription = action?.description
            binding.trailingAction.setOnClickListener(if (action != null) View.OnClickListener { action.onClick() } else null)

            if (item.iconRes != null) {
                binding.iconView.setImageResource(item.iconRes)
                binding.iconView.isVisible = true
            } else {
                binding.iconView.isVisible = false
            }

            val titleColorAttr = if (item.isDestructive) {
                androidx.appcompat.R.attr.colorError
            } else {
                com.google.android.material.R.attr.colorOnSurface
            }
            binding.titleText.setTextColor(MaterialColors.getColor(binding.titleText, titleColorAttr))
            val iconColorAttr = if (item.isDestructive) {
                androidx.appcompat.R.attr.colorError
            } else {
                com.google.android.material.R.attr.colorOnSurfaceVariant
            }
            ImageViewCompat.setImageTintList(
                binding.iconView,
                ColorStateList.valueOf(MaterialColors.getColor(binding.iconView, iconColorAttr))
            )

            binding.cardContainer.isEnabled = item.enabled
            binding.cardContainer.alpha = if (item.enabled) 1f else 0.5f
            binding.cardContainer.setOnClickListener {
                if (item.enabled) item.onClick()
            }
        }
    }

    private inner class SwitchHolder(private val binding: ItemSettingSwitchBinding) :
        RecyclerView.ViewHolder(binding.root) {
        private var boundItem: SettingsRowItem.Switch? = null
        private var suppressSwitchCallback = false

        init {
            SiliconTypeface.applyWeight(binding.titleText, 500)
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
            SiliconTypeface.applyWeight(binding.badgeText, 600)
            SiliconTypeface.applyWeight(binding.errorText, 500)
            binding.switchWidget.setOnCheckedChangeListener { view, isChecked ->
                if (!suppressSwitchCallback) {
                    val callback = boundItem?.onCheckedChange ?: return@setOnCheckedChangeListener
                    view.post { callback(isChecked) }
                }
            }
            binding.cardContainer.setOnClickListener {
                if (boundItem?.enabled == true) binding.switchWidget.toggle()
            }
            binding.trailingAction.setOnClickListener {
                boundItem?.trailingAction?.onClick()
            }
        }

        fun bind(item: SettingsRowItem.Switch, pos: GroupPosition) {
            val isNewRow = boundItem?.id != item.id
            boundItem = item
            applyGroupCardStyle(binding.cardContainer, pos)
            if (binding.titleText.text?.toString() != item.title) {
                binding.titleText.text = item.title
            }
            val descVisible = !item.description.isNullOrBlank()
            if (binding.descriptionText.isVisible != descVisible) binding.descriptionText.isVisible = descVisible
            if (descVisible && binding.descriptionText.text?.toString() != item.description) {
                binding.descriptionText.text = item.description
            }
            val badgeVisible = !item.badgeText.isNullOrBlank()
            if (binding.badgeText.isVisible != badgeVisible) binding.badgeText.isVisible = badgeVisible
            if (badgeVisible && binding.badgeText.text?.toString() != item.badgeText) {
                binding.badgeText.text = item.badgeText
            }
            val errVisible = !item.errorText.isNullOrBlank()
            if (binding.errorText.isVisible != errVisible) binding.errorText.isVisible = errVisible
            if (errVisible && binding.errorText.text?.toString() != item.errorText) {
                binding.errorText.text = item.errorText
            }

            val action = item.trailingAction
            val actionVisible = action != null
            if (binding.trailingAction.isVisible != actionVisible) binding.trailingAction.isVisible = actionVisible
            if (action != null) {
                binding.trailingAction.setImageResource(action.iconRes)
                binding.trailingAction.contentDescription = action.description
            }

            if (binding.switchWidget.isChecked != item.checked) {
                suppressSwitchCallback = true
                binding.switchWidget.isChecked = item.checked
                if (isNewRow) binding.switchWidget.jumpDrawablesToCurrentState()
                suppressSwitchCallback = false
            }
            if (binding.switchWidget.isEnabled != item.enabled) binding.switchWidget.isEnabled = item.enabled
            if (binding.cardContainer.isEnabled != item.enabled) binding.cardContainer.isEnabled = item.enabled
            val targetAlpha = if (item.enabled) 1f else 0.5f
            if (binding.cardContainer.alpha != targetAlpha) binding.cardContainer.alpha = targetAlpha
        }
    }

    private inner class LibrarySourceHolder(private val binding: ItemSettingLibrarySourceBinding) :
        RecyclerView.ViewHolder(binding.root) {
        private var boundItem: SettingsRowItem.LibrarySource? = null
        private var suppressSwitchCallback = false

        init {
            SiliconTypeface.applyWeight(binding.titleText, 500)
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
            SiliconTypeface.applyWeight(binding.badgeText, 600)
            binding.switchWidget.setOnCheckedChangeListener { view, isChecked ->
                if (!suppressSwitchCallback) {
                    val callback = boundItem?.onCheckedChange ?: return@setOnCheckedChangeListener
                    view.post { callback(isChecked) }
                }
            }
            binding.cardContainer.setOnClickListener {
                boundItem?.onOpen()
            }
        }

        fun bind(item: SettingsRowItem.LibrarySource, pos: GroupPosition) {
            val isNewRow = boundItem?.id != item.id
            boundItem = item
            applyGroupCardStyle(binding.cardContainer, pos)
            if (binding.titleText.text?.toString() != item.title) binding.titleText.text = item.title
            if (binding.descriptionText.text?.toString() != item.description) binding.descriptionText.text = item.description
            if (binding.badgeText.text?.toString() != item.badgeText) binding.badgeText.text = item.badgeText

            if (binding.switchWidget.isChecked != item.checked) {
                suppressSwitchCallback = true
                binding.switchWidget.isChecked = item.checked
                if (isNewRow) binding.switchWidget.jumpDrawablesToCurrentState()
                suppressSwitchCallback = false
            }
        }
    }

    private inner class AudioCoreHolder(private val binding: ItemSettingAudioCoreBinding) :
        RecyclerView.ViewHolder(binding.root) {
        private var boundItem: SettingsRowItem.AudioCore? = null
        private var suppressSwitchCallback = false

        init {
            SiliconTypeface.applyWeight(binding.coreNameText, 500)
            SiliconTypeface.applyWeight(binding.priorityBadgeText, 500)
            SiliconTypeface.applyWeight(binding.extensionsText, 400)
            binding.coreSwitch.setOnCheckedChangeListener { view, isChecked ->
                if (!suppressSwitchCallback) {
                    val callback = boundItem?.onToggle ?: return@setOnCheckedChangeListener
                    view.post { callback(isChecked) }
                }
            }
            binding.cardContainer.setOnClickListener {
                val cur = boundItem ?: return@setOnClickListener
                if (!cur.editMode) cur.onOpen()
            }
            binding.dragHandleView.setOnTouchListener { _, event ->
                val cur = boundItem
                if (cur != null && cur.editMode && cur.draggable && event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onStartDrag?.invoke(this)
                    true
                } else {
                    false
                }
            }
        }

        fun bind(item: SettingsRowItem.AudioCore, pos: GroupPosition) {
            val isNewRow = boundItem?.id != item.id
            boundItem = item
            applyGroupCardStyle(binding.cardContainer, pos)
            if (binding.coreNameText.text?.toString() != item.coreName) binding.coreNameText.text = item.coreName
            val priorityText = item.priority.toString()
            if (binding.priorityBadgeText.text?.toString() != priorityText) binding.priorityBadgeText.text = priorityText
            if (binding.extensionsText.text?.toString() != item.subtitle) binding.extensionsText.text = item.subtitle

            val showDrag = item.editMode && item.draggable
            if (binding.normalTrailingGroup.isVisible == showDrag) binding.normalTrailingGroup.isVisible = !showDrag
            if (binding.dragTrailingGroup.isVisible != showDrag) binding.dragTrailingGroup.isVisible = showDrag

            if (binding.coreSwitch.isChecked != item.enabled) {
                suppressSwitchCallback = true
                binding.coreSwitch.isChecked = item.enabled
                if (isNewRow) binding.coreSwitch.jumpDrawablesToCurrentState()
                suppressSwitchCallback = false
            }
            val switchEnabled = !item.editMode
            if (binding.coreSwitch.isEnabled != switchEnabled) binding.coreSwitch.isEnabled = switchEnabled

            val targetAlpha = if (item.editMode && !item.draggable) 0.45f else 1f
            if (binding.cardContainer.alpha != targetAlpha) binding.cardContainer.alpha = targetAlpha
            if (binding.cardContainer.isClickable != switchEnabled) binding.cardContainer.isClickable = switchEnabled
        }
    }

    private class AboutHeroHolder(private val binding: ItemSettingAboutHeroBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.AboutHero) {
            binding.aboutVersionText.text = item.versionLabel
            SiliconTypeface.applyWeight(binding.aboutVersionText, 400)
            binding.aboutBuildText.text = item.buildLabel
            SiliconTypeface.applyWeight(binding.aboutBuildText, 400)
            binding.aboutSummaryText.text = item.summary
            SiliconTypeface.applyWeight(binding.aboutSummaryText, 400)
            if (item.useMonet) {
                binding.aboutAppIcon.setImageResource(R.drawable.ic_about_app_monochrome)
                ImageViewCompat.setImageTintList(
                    binding.aboutAppIcon,
                    ColorStateList.valueOf(
                        MaterialColors.getColor(binding.aboutAppIcon, androidx.appcompat.R.attr.colorPrimary)
                    )
                )
            } else {
                binding.aboutAppIcon.setImageResource(R.drawable.ic_about_app_color)
                ImageViewCompat.setImageTintList(binding.aboutAppIcon, null)
            }
            binding.btnAboutGithub.setOnClickListener { item.onGithubClick() }
            binding.btnAboutLicense.setOnClickListener { item.onLicenseClick() }
        }
    }

    private class AboutSectionHolder(private val binding: ItemSettingAboutSectionBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private val expandEasing = PathInterpolator(0.2f, 0f, 0f, 1f)
        private var isExpanded = false
        private var boundGroupId: String? = null
        private var heightAnimator: ValueAnimator? = null
        private var colorAnimator: ValueAnimator? = null

        fun bind(item: SettingsRowItem.AboutSection) {
            if (boundGroupId != item.id) {
                binding.aboutEntriesContainer.removeAllViews()
                boundGroupId = item.id
            }
            binding.aboutSectionIcon.setImageResource(item.iconRes)
            binding.aboutSectionTitle.text = item.title
            SiliconTypeface.applyWeight(binding.aboutSectionTitle, 400)
            binding.aboutSectionCount.text = item.countLabel
            SiliconTypeface.applyWeight(binding.aboutSectionCount, 400)
            isExpanded = item.expanded
            applyExpandedState(item, animated = false)

            binding.aboutSectionHeader.setOnClickListener {
                isExpanded = !isExpanded
                item.onToggleExpand()
                applyExpandedState(item, animated = true)
            }
        }

        private fun ensureEntriesPopulated(item: SettingsRowItem.AboutSection) {
            if (binding.aboutEntriesContainer.childCount > 0) return
            val inflater = LayoutInflater.from(binding.root.context)
            val density = binding.root.resources.displayMetrics.density
            item.entries.forEachIndexed { idx, entry ->
                if (idx > 0) {
                    val divider = View(binding.root.context).apply {
                        layoutParams = ViewGroup.MarginLayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            (1f * density).toInt().coerceAtLeast(1)
                        ).apply {
                            marginStart = (16f * density).toInt()
                            marginEnd = (16f * density).toInt()
                        }
                        setBackgroundColor(
                            MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant)
                        )
                        alpha = 0.45f
                    }
                    binding.aboutEntriesContainer.addView(divider)
                }
                val rowBinding = ItemSettingAboutEntityBinding.inflate(
                    inflater,
                    binding.aboutEntriesContainer,
                    false
                )
                rowBinding.entityNameText.text = entry.name
                SiliconTypeface.applyWeight(rowBinding.entityNameText, 400)
                rowBinding.entitySubtitleText.text = entry.subtitle
                SiliconTypeface.applyWeight(rowBinding.entitySubtitleText, 400)
                rowBinding.root.setOnClickListener { item.onEntryClick(entry.id) }
                binding.aboutEntriesContainer.addView(rowBinding.root)
            }
        }

        private fun applyExpandedState(item: SettingsRowItem.AboutSection, animated: Boolean) {
            heightAnimator?.cancel()
            colorAnimator?.cancel()
            val targetRotation = if (isExpanded) 180f else 0f
            val durationMs = if (isExpanded) 300L else 200L
            binding.aboutSectionChevron.animate().cancel()
            if (animated) {
                binding.aboutSectionChevron.animate()
                    .rotation(targetRotation)
                    .setDuration(durationMs)
                    .setInterpolator(expandEasing)
                    .start()
            } else {
                binding.aboutSectionChevron.rotation = targetRotation
            }

            val collapsedColor = MaterialColors.getColor(
                binding.aboutSectionCard,
                com.google.android.material.R.attr.colorSurfaceContainerLow
            )
            val expandedColor = MaterialColors.getColor(
                binding.aboutSectionCard,
                com.google.android.material.R.attr.colorSurfaceContainer
            )
            val targetColor = if (isExpanded) expandedColor else collapsedColor
            if (animated) {
                val startColor = if (isExpanded) collapsedColor else expandedColor
                colorAnimator = ValueAnimator.ofObject(ArgbEvaluator(), startColor, targetColor).apply {
                    duration = durationMs
                    interpolator = expandEasing
                    addUpdateListener { anim ->
                        binding.aboutSectionHeader.setBackgroundColor(anim.animatedValue as Int)
                    }
                    start()
                }
            } else {
                binding.aboutSectionHeader.setBackgroundColor(targetColor)
            }

            val container = binding.aboutEntriesContainer
            if (!animated) {
                if (isExpanded) {
                    ensureEntriesPopulated(item)
                    container.layoutParams = container.layoutParams.apply {
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                    container.isVisible = true
                } else {
                    container.isVisible = false
                    container.layoutParams = container.layoutParams.apply {
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                }
                return
            }

            if (isExpanded) {
                ensureEntriesPopulated(item)
                val parentWidth = binding.aboutSectionCard.width.takeIf { it > 0 }
                    ?: binding.root.resources.displayMetrics.widthPixels
                val widthSpec = View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY)
                val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                container.measure(widthSpec, heightSpec)
                val targetHeight = container.measuredHeight.coerceAtLeast(1)
                container.layoutParams = container.layoutParams.apply { height = 0 }
                container.isVisible = true
                heightAnimator = ValueAnimator.ofInt(0, targetHeight).apply {
                    duration = 300L
                    interpolator = expandEasing
                    addUpdateListener { anim ->
                        container.layoutParams = container.layoutParams.apply {
                            height = anim.animatedValue as Int
                        }
                    }
                    doOnEnd {
                        container.layoutParams = container.layoutParams.apply {
                            height = ViewGroup.LayoutParams.WRAP_CONTENT
                        }
                    }
                    start()
                }
            } else {
                val startHeight = container.height.coerceAtLeast(0)
                if (startHeight == 0) {
                    container.isVisible = false
                    return
                }
                heightAnimator = ValueAnimator.ofInt(startHeight, 0).apply {
                    duration = 200L
                    interpolator = expandEasing
                    addUpdateListener { anim ->
                        container.layoutParams = container.layoutParams.apply {
                            height = anim.animatedValue as Int
                        }
                    }
                    doOnEnd {
                        container.isVisible = false
                        container.layoutParams = container.layoutParams.apply {
                            height = ViewGroup.LayoutParams.WRAP_CONTENT
                        }
                    }
                    start()
                }
            }
        }
    }

    private inner class SoundFontLoadedHolder(private val binding: ItemSettingSoundfontLoadedBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            SiliconTypeface.applyWeight(binding.loadedTitleText, 500)
            SiliconTypeface.applyWeight(binding.loadedSubtitleText, 400)
        }

        fun bind(item: SettingsRowItem.SoundFontLoaded, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.loadedSubtitleText.text = item.subtitle
        }
    }

    private inner class SoundFontAddHolder(private val binding: ItemSettingSoundfontAddBinding) :
        RecyclerView.ViewHolder(binding.root) {
        private var boundItem: SettingsRowItem.SoundFontAdd? = null

        init {
            SiliconTypeface.applyWeight(binding.btnAddSoundFont, 600)
            binding.btnAddSoundFont.setOnClickListener {
                boundItem?.onClick?.invoke()
            }
        }

        fun bind(item: SettingsRowItem.SoundFontAdd, pos: GroupPosition) {
            boundItem = item
            applyGroupCardStyle(binding.cardContainer, pos)
        }
    }

    private inner class SoundFontCardHolder(private val binding: ItemSettingSoundfontBinding) :
        RecyclerView.ViewHolder(binding.root) {
        private var boundItem: SettingsRowItem.SoundFontCard? = null
        private var currentGain: Int = FluidSynthConfig.defaultGainPercent

        init {
            SiliconTypeface.applyWeight(binding.labelText, 500)
            SiliconTypeface.applyWeight(binding.formatText, 500)
            SiliconTypeface.applyWeight(binding.offText, 500)
            SiliconTypeface.applyWeight(binding.pathText, 400)
            SiliconTypeface.applyWeight(binding.detailsText, 400)
            SiliconTypeface.applyWeight(binding.gainLabelText, 400)
            SiliconTypeface.applyWeight(binding.gainValueText, 400)
            binding.dragHandleContainer.setOnTouchListener { _, event ->
                val cur = boundItem
                if (cur != null && event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onStartDrag?.invoke(this)
                    true
                } else {
                    false
                }
            }
            binding.menuButton.setOnClickListener { anchor ->
                val cur = boundItem ?: return@setOnClickListener
                val entries = listOf(
                    SiliconPopupMenu.Entry.Action("Use this one") { cur.onUse() },
                    SiliconPopupMenu.Entry.Action(if (cur.enabled) "Disable" else "Enable") {
                        cur.onToggle(!cur.enabled)
                    },
                    SiliconPopupMenu.Entry.Action("Remove") { cur.onRemove() }
                )
                SiliconPopupMenu.show(anchor, entries)
            }
            binding.gainSlider.addOnChangeListener { slider, value, fromUser ->
                if (fromUser) {
                    val cur = boundItem ?: return@addOnChangeListener
                    val next = value.roundToInt().coerceIn(
                        FluidSynthConfig.gainPercentRange.first,
                        FluidSynthConfig.gainPercentRange.last
                    )
                    currentGain = next
                    updateGainText(next)
                    cur.onGainPreview(next)
                }
            }
            binding.gainSlider.addOnSliderTouchListener(object : com.google.android.material.slider.Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: com.google.android.material.slider.Slider) = Unit
                override fun onStopTrackingTouch(slider: com.google.android.material.slider.Slider) {
                    val cur = boundItem ?: return
                    val next = currentGain.coerceIn(
                        FluidSynthConfig.gainPercentRange.first,
                        FluidSynthConfig.gainPercentRange.last
                    )
                    cur.onGainCommit(next)
                }
            })
            binding.gainMinusButton.setOnClickListener {
                val cur = boundItem ?: return@setOnClickListener
                nudgeGain(cur, -5)
            }
            binding.gainPlusButton.setOnClickListener {
                val cur = boundItem ?: return@setOnClickListener
                nudgeGain(cur, 5)
            }
        }

        private fun updateGainText(value: Int) {
            binding.gainValueText.text = "$value%"
            binding.gainMinusButton.isEnabled = value > FluidSynthConfig.gainPercentRange.first
            binding.gainPlusButton.isEnabled = value < FluidSynthConfig.gainPercentRange.last
        }

        private fun nudgeGain(item: SettingsRowItem.SoundFontCard, delta: Int) {
            val next = (currentGain + delta).coerceIn(
                FluidSynthConfig.gainPercentRange.first,
                FluidSynthConfig.gainPercentRange.last
            )
            currentGain = next
            binding.gainSlider.value = next.toFloat()
            updateGainText(next)
            item.onGainPreview(next)
            item.onGainCommit(next)
        }

        fun bind(item: SettingsRowItem.SoundFontCard, pos: GroupPosition) {
            boundItem = item
            applyGroupCardStyle(binding.cardContainer, pos)
            if (binding.labelText.text?.toString() != item.label) binding.labelText.text = item.label
            binding.formatText.text = item.formatLabel
            binding.offText.isVisible = !item.enabled
            binding.pathText.text = item.path
            binding.detailsText.text = item.detailsText
            binding.detailsText.setTextColor(
                MaterialColors.getColor(
                    binding.detailsText,
                    if (item.missing) androidx.appcompat.R.attr.colorError
                    else com.google.android.material.R.attr.colorOnSurfaceVariant
                )
            )
            val min = FluidSynthConfig.gainPercentRange.first
            val max = FluidSynthConfig.gainPercentRange.last
            val value = item.gainPercent.coerceIn(min, max)
            currentGain = value
            binding.gainSlider.valueFrom = min.toFloat()
            binding.gainSlider.valueTo = max.toFloat()
            binding.gainSlider.value = value.toFloat()
            updateGainText(value)
        }
    }

    private inner class DownloadPackHolder(private val binding: ItemSettingDownloadPackBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.DownloadPack, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.iconView.setImageResource(item.iconRes)
            binding.titleText.text = item.title
            SiliconTypeface.applyWeight(binding.titleText, 500)
            binding.subtitleText.text = item.subtitle
            SiliconTypeface.applyWeight(binding.subtitleText, 400)
            binding.progressBar.isVisible = item.isDownloading
            if (item.isDownloading) {
                val frac = item.progressFraction
                if (frac != null) {
                    binding.progressBar.isIndeterminate = false
                    binding.progressBar.setProgress((frac.coerceIn(0f, 1f) * 1000f).toInt(), false)
                } else {
                    binding.progressBar.isIndeterminate = true
                }
            }
            val action = item.trailingAction
            binding.trailingAction.isVisible = action != null
            binding.trailingAction.setImageResource(action?.iconRes ?: 0)
            binding.trailingAction.contentDescription = action?.description
            binding.trailingAction.setOnClickListener(
                if (action != null) View.OnClickListener { action.onClick() } else null
            )
            binding.cardContainer.setOnClickListener { item.onClick() }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<SettingsRowItem>() {
        override fun areItemsTheSame(oldItem: SettingsRowItem, newItem: SettingsRowItem): Boolean =
            oldItem.id == newItem.id && oldItem::class == newItem::class

        override fun areContentsTheSame(oldItem: SettingsRowItem, newItem: SettingsRowItem): Boolean =
            when {
                oldItem is SettingsRowItem.SectionHeader && newItem is SettingsRowItem.SectionHeader ->
                    oldItem == newItem
                oldItem is SettingsRowItem.Hint && newItem is SettingsRowItem.Hint ->
                    oldItem == newItem
                oldItem is SettingsRowItem.Navigation && newItem is SettingsRowItem.Navigation ->
                    oldItem.title == newItem.title &&
                        oldItem.description == newItem.description &&
                        oldItem.statusText == newItem.statusText &&
                        oldItem.valueText == newItem.valueText &&
                        oldItem.iconRes == newItem.iconRes &&
                        oldItem.showChevron == newItem.showChevron &&
                        oldItem.isDestructive == newItem.isDestructive &&
                        oldItem.enabled == newItem.enabled &&
                        oldItem.action?.iconRes == newItem.action?.iconRes &&
                        oldItem.action?.description == newItem.action?.description
                oldItem is SettingsRowItem.Switch && newItem is SettingsRowItem.Switch ->
                    oldItem.title == newItem.title &&
                        oldItem.description == newItem.description &&
                        oldItem.checked == newItem.checked &&
                        oldItem.enabled == newItem.enabled &&
                        oldItem.badgeText == newItem.badgeText &&
                        oldItem.errorText == newItem.errorText &&
                        oldItem.trailingAction?.iconRes == newItem.trailingAction?.iconRes &&
                        oldItem.trailingAction?.description == newItem.trailingAction?.description
                oldItem is SettingsRowItem.LibrarySource && newItem is SettingsRowItem.LibrarySource ->
                    oldItem.title == newItem.title &&
                        oldItem.description == newItem.description &&
                        oldItem.badgeText == newItem.badgeText &&
                        oldItem.checked == newItem.checked
                oldItem is SettingsRowItem.AudioCore && newItem is SettingsRowItem.AudioCore ->
                    oldItem.coreName == newItem.coreName &&
                        oldItem.priority == newItem.priority &&
                        oldItem.subtitle == newItem.subtitle &&
                        oldItem.enabled == newItem.enabled &&
                        oldItem.editMode == newItem.editMode &&
                        oldItem.draggable == newItem.draggable
                oldItem is SettingsRowItem.AboutHero && newItem is SettingsRowItem.AboutHero ->
                    oldItem.versionLabel == newItem.versionLabel &&
                        oldItem.buildLabel == newItem.buildLabel &&
                        oldItem.summary == newItem.summary &&
                        oldItem.useMonet == newItem.useMonet
                oldItem is SettingsRowItem.AboutSection && newItem is SettingsRowItem.AboutSection ->
                    oldItem.title == newItem.title &&
                        oldItem.countLabel == newItem.countLabel &&
                        oldItem.iconRes == newItem.iconRes &&
                        oldItem.entries == newItem.entries &&
                        oldItem.expanded == newItem.expanded
                oldItem is SettingsRowItem.DownloadPack && newItem is SettingsRowItem.DownloadPack ->
                    oldItem.title == newItem.title &&
                        oldItem.subtitle == newItem.subtitle &&
                        oldItem.iconRes == newItem.iconRes &&
                        oldItem.isDownloading == newItem.isDownloading &&
                        oldItem.progressFraction == newItem.progressFraction &&
                        oldItem.trailingAction?.iconRes == newItem.trailingAction?.iconRes &&
                        oldItem.trailingAction?.description == newItem.trailingAction?.description
                oldItem is SettingsRowItem.SoundFontLoaded && newItem is SettingsRowItem.SoundFontLoaded ->
                    oldItem.subtitle == newItem.subtitle
                oldItem is SettingsRowItem.SoundFontCard && newItem is SettingsRowItem.SoundFontCard ->
                    oldItem.file == newItem.file &&
                        oldItem.label == newItem.label &&
                        oldItem.formatLabel == newItem.formatLabel &&
                        oldItem.enabled == newItem.enabled &&
                        oldItem.path == newItem.path &&
                        oldItem.detailsText == newItem.detailsText &&
                        oldItem.missing == newItem.missing &&
                        oldItem.gainPercent == newItem.gainPercent
                else -> false
            }
    }

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val diffExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "settings-list-diff").apply { isDaemon = true }
        }
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_HINT = 1
        private const val VIEW_TYPE_NAV = 2
        private const val VIEW_TYPE_SWITCH = 3
        private const val VIEW_TYPE_LIBRARY_SOURCE = 4
        private const val VIEW_TYPE_AUDIO_CORE = 5
        private const val VIEW_TYPE_ABOUT_HERO = 6
        private const val VIEW_TYPE_ABOUT_SECTION = 7
        private const val VIEW_TYPE_DOWNLOAD_PACK = 8
        private const val VIEW_TYPE_SOUNDFONT_LOADED = 9
        private const val VIEW_TYPE_SOUNDFONT = 10
        private const val VIEW_TYPE_SOUNDFONT_ADD = 11
    }
}
