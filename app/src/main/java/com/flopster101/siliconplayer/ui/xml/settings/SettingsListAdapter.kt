package com.flopster101.siliconplayer.ui.xml.settings

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import android.widget.ArrayAdapter
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.databinding.ItemSettingAboutEntityBinding
import com.flopster101.siliconplayer.databinding.ItemSettingAboutHeroBinding
import com.flopster101.siliconplayer.databinding.ItemSettingAboutSectionBinding
import com.flopster101.siliconplayer.databinding.ItemSettingAudioCoreBinding
import com.flopster101.siliconplayer.databinding.ItemSettingDropdownBinding
import com.flopster101.siliconplayer.databinding.ItemSettingHintBinding
import com.flopster101.siliconplayer.databinding.ItemSettingLibrarySourceBinding
import com.flopster101.siliconplayer.databinding.ItemSettingNavigationBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSectionHeaderBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSliderBinding
import com.flopster101.siliconplayer.databinding.ItemSettingSwitchBinding
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel

internal class SettingsListAdapter(
    private val onStartDrag: ((RecyclerView.ViewHolder) -> Unit)? = null
) : ListAdapter<SettingsRowItem, RecyclerView.ViewHolder>(DiffCallback) {

    private enum class GroupPosition { SINGLE, TOP, MIDDLE, BOTTOM }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is SettingsRowItem.SectionHeader -> VIEW_TYPE_HEADER
        is SettingsRowItem.Hint -> VIEW_TYPE_HINT
        is SettingsRowItem.Navigation -> VIEW_TYPE_NAV
        is SettingsRowItem.Switch -> VIEW_TYPE_SWITCH
        is SettingsRowItem.LibrarySource -> VIEW_TYPE_LIBRARY_SOURCE
        is SettingsRowItem.AudioCore -> VIEW_TYPE_AUDIO_CORE
        is SettingsRowItem.AboutHero -> VIEW_TYPE_ABOUT_HERO
        is SettingsRowItem.AboutSection -> VIEW_TYPE_ABOUT_SECTION
        is SettingsRowItem.Slider -> VIEW_TYPE_SLIDER
        is SettingsRowItem.Dropdown -> VIEW_TYPE_DROPDOWN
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
            VIEW_TYPE_SLIDER -> SliderHolder(ItemSettingSliderBinding.inflate(inflater, parent, false))
            VIEW_TYPE_DROPDOWN -> DropdownHolder(ItemSettingDropdownBinding.inflate(inflater, parent, false))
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
            is SliderHolder -> holder.bind(item as SettingsRowItem.Slider, groupPos)
            is DropdownHolder -> holder.bind(item as SettingsRowItem.Dropdown, groupPos)
        }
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

    private fun applyGroupCardStyle(card: MaterialCardView, pos: GroupPosition) {
        val density = card.resources.displayMetrics.density
        val outer = 20f * density
        val inner = 4f * density
        val topRadius = if (pos == GroupPosition.SINGLE || pos == GroupPosition.TOP) outer else inner
        val bottomRadius = if (pos == GroupPosition.SINGLE || pos == GroupPosition.BOTTOM) outer else inner
        card.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setTopLeftCorner(CornerFamily.ROUNDED, topRadius)
            .setTopRightCorner(CornerFamily.ROUNDED, topRadius)
            .setBottomLeftCorner(CornerFamily.ROUNDED, bottomRadius)
            .setBottomRightCorner(CornerFamily.ROUNDED, bottomRadius)
            .build()
        val lp = card.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        lp.topMargin = if (pos == GroupPosition.MIDDLE || pos == GroupPosition.BOTTOM) (2f * density).toInt() else 0
        lp.bottomMargin = 0
        card.layoutParams = lp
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
        fun bind(item: SettingsRowItem.Hint) {
            binding.hintText.text = item.text
            SiliconTypeface.applyWeight(binding.hintText, 400)
        }
    }

    private inner class NavigationHolder(private val binding: ItemSettingNavigationBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.Navigation, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.titleText.text = item.title
            SiliconTypeface.applyWeight(binding.titleText, 500)
            binding.statusText.text = item.statusText
            SiliconTypeface.applyWeight(binding.statusText, 600)
            SiliconTypeface.applyWeight(binding.valueText, 500)
            binding.statusText.isVisible = !item.statusText.isNullOrBlank()
            binding.descriptionText.text = item.description
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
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
        fun bind(item: SettingsRowItem.Switch, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.titleText.text = item.title
            SiliconTypeface.applyWeight(binding.titleText, 500)
            binding.descriptionText.text = item.description
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
            binding.descriptionText.isVisible = !item.description.isNullOrBlank()
            binding.badgeText.text = item.badgeText
            SiliconTypeface.applyWeight(binding.badgeText, 600)
            binding.badgeText.isVisible = !item.badgeText.isNullOrBlank()
            binding.errorText.text = item.errorText
            SiliconTypeface.applyWeight(binding.errorText, 500)
            binding.errorText.isVisible = !item.errorText.isNullOrBlank()

            binding.switchWidget.setOnCheckedChangeListener(null)
            binding.switchWidget.isChecked = item.checked
            binding.switchWidget.isEnabled = item.enabled
            binding.cardContainer.isEnabled = item.enabled
            binding.cardContainer.alpha = if (item.enabled) 1f else 0.5f

            binding.switchWidget.setOnCheckedChangeListener { _, isChecked ->
                item.onCheckedChange(isChecked)
            }
            binding.cardContainer.setOnClickListener {
                if (item.enabled) binding.switchWidget.toggle()
            }
        }
    }

    private inner class LibrarySourceHolder(private val binding: ItemSettingLibrarySourceBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.LibrarySource, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.titleText.text = item.title
            SiliconTypeface.applyWeight(binding.titleText, 500)
            binding.descriptionText.text = item.description
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
            binding.badgeText.text = item.badgeText
            SiliconTypeface.applyWeight(binding.badgeText, 600)

            binding.switchWidget.setOnCheckedChangeListener(null)
            binding.switchWidget.isChecked = item.checked
            binding.switchWidget.setOnCheckedChangeListener { _, isChecked ->
                item.onCheckedChange(isChecked)
            }
            binding.cardContainer.setOnClickListener { item.onOpen() }
        }
    }

    private inner class AudioCoreHolder(private val binding: ItemSettingAudioCoreBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.AudioCore, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.coreNameText.text = item.coreName
            SiliconTypeface.applyWeight(binding.coreNameText, 500)
            binding.priorityBadgeText.text = item.priority.toString()
            SiliconTypeface.applyWeight(binding.priorityBadgeText, 500)
            binding.extensionsText.text = item.subtitle
            SiliconTypeface.applyWeight(binding.extensionsText, 400)

            val showDrag = item.editMode && item.draggable
            binding.normalTrailingGroup.isVisible = !showDrag
            binding.dragTrailingGroup.isVisible = showDrag

            binding.coreSwitch.setOnCheckedChangeListener(null)
            binding.coreSwitch.isChecked = item.enabled
            binding.coreSwitch.isEnabled = !item.editMode
            binding.coreSwitch.setOnCheckedChangeListener { _, isChecked ->
                item.onToggle(isChecked)
            }

            binding.cardContainer.alpha = if (item.editMode && !item.draggable) 0.45f else 1f
            binding.cardContainer.isClickable = !item.editMode
            binding.cardContainer.setOnClickListener {
                if (!item.editMode) item.onOpen()
            }

            binding.dragHandleView.setOnTouchListener { _, event ->
                if (showDrag && event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onStartDrag?.invoke(this)
                    true
                } else {
                    false
                }
            }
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

    private inner class SliderHolder(private val binding: ItemSettingSliderBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.Slider, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.titleText.text = item.title
            binding.descriptionText.text = item.description
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
            binding.descriptionText.isVisible = !item.description.isNullOrBlank()
            SiliconTypeface.applyWeight(binding.titleText, 500)
            binding.valueBadgeText.text = item.formatValue(item.value)
            SiliconTypeface.applyWeight(binding.valueBadgeText, 600)

            binding.sliderWidget.clearOnChangeListeners()
            binding.sliderWidget.valueFrom = item.valueFrom
            binding.sliderWidget.valueTo = item.valueTo
            binding.sliderWidget.stepSize = item.stepSize
            binding.sliderWidget.value = item.value.coerceIn(item.valueFrom, item.valueTo)
            binding.sliderWidget.isEnabled = item.enabled
            binding.cardContainer.alpha = if (item.enabled) 1f else 0.5f

            binding.sliderWidget.addOnChangeListener { _, value, fromUser ->
                binding.valueBadgeText.text = item.formatValue(value)
                if (fromUser) item.onValueChange(value)
            }
        }
    }

    private inner class DropdownHolder(private val binding: ItemSettingDropdownBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SettingsRowItem.Dropdown, pos: GroupPosition) {
            applyGroupCardStyle(binding.cardContainer, pos)
            binding.titleText.text = item.title
            binding.descriptionText.text = item.description
            SiliconTypeface.applyWeight(binding.descriptionText, 400)
            binding.descriptionText.isVisible = !item.description.isNullOrBlank()
            SiliconTypeface.applyWeight(binding.titleText, 500)
            binding.highlightedText.text = item.highlightedDescription
            SiliconTypeface.applyWeight(binding.highlightedText, 600)
            binding.highlightedText.isVisible = !item.highlightedDescription.isNullOrBlank()

            val labels = item.options.map { it.label }
            val arrayAdapter = ArrayAdapter(
                binding.root.context,
                android.R.layout.simple_list_item_1,
                labels
            )
            binding.dropdownAutoComplete.setAdapter(arrayAdapter)
            val currentLabel = item.options.firstOrNull { it.key == item.selectedKey }?.label ?: ""
            binding.dropdownAutoComplete.setText(currentLabel, false)
            SiliconTypeface.applyWeight(binding.dropdownAutoComplete, 400)
            binding.dropdownInputLayout.isEnabled = item.enabled
            binding.dropdownAutoComplete.isEnabled = item.enabled
            binding.cardContainer.alpha = if (item.enabled) 1f else 0.5f

            binding.dropdownAutoComplete.setOnItemClickListener { _, _, idx, _ ->
                val picked = item.options.getOrNull(idx) ?: return@setOnItemClickListener
                if (picked.enabled) item.onSelected(picked.key)
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<SettingsRowItem>() {
        override fun areItemsTheSame(oldItem: SettingsRowItem, newItem: SettingsRowItem): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: SettingsRowItem, newItem: SettingsRowItem): Boolean =
            oldItem == newItem
    }

    companion object {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_HINT = 1
        private const val VIEW_TYPE_NAV = 2
        private const val VIEW_TYPE_SWITCH = 3
        private const val VIEW_TYPE_LIBRARY_SOURCE = 4
        private const val VIEW_TYPE_AUDIO_CORE = 5
        private const val VIEW_TYPE_ABOUT_HERO = 6
        private const val VIEW_TYPE_ABOUT_SECTION = 7
        private const val VIEW_TYPE_SLIDER = 8
        private const val VIEW_TYPE_DROPDOWN = 9
    }
}
