package app.opah.tv.ui.views

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnPreDraw
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import app.opah.tv.R

internal fun RecyclerView.addNativeFlatDividers(startInsetDp: Int = 12) {
    addItemDecoration(NativeFlatDividerDecoration(context.dp(startInsetDp)))
}

internal fun RecyclerView.focusRow(position: Int): Boolean {
    if (position < 0 || position >= (adapter?.itemCount ?: 0)) return false
    val visible = findViewHolderForAdapterPosition(position)?.itemView
    if (visible != null) {
        if (this is NativeSettingsColumn) {
            // Build 41 (issue 2): scroll the row fully into view FIRST
            // (synchronously), then focus without scrolling. The old
            // plain requestFocus() let the layout manager scroll AFTER
            // focus landed, so the highlight was drawn at the row's old
            // (clipped) position and then had to chase the scroll —
            // the scroll-up jitter (press Up to 更新: the white plate
            // lands, then the bar shifts down and the row follows).
            // Scrolling first puts the row in its final position before
            // the highlight is applied, and focusWithoutScrolling
            // suppresses any second scroll, so there is exactly one
            // scroll and it precedes the focus.
            scrollRowFullyIntoView(visible)
            return focusWithoutScrolling(visible)
        }
        return visible.requestFocus()
    }
    scrollToPosition(position)
    val itemId = adapter?.takeIf { it.hasStableIds() }?.getItemId(position)
    // Build 41 (issue 2): run the focus after the scroll layout, not
    // merely posted. A post{} runnable can run before the
    // scrollToPosition layout pass, focusing the row at its old position
    // (or finding no holder at all). doOnPreDraw runs after the layout
    // and before the draw, so the row is in its final position when the
    // highlight lands — scroll and highlight in one frame.
    doOnPreDraw {
        if (position < (adapter?.itemCount ?: 0) && (itemId == null || adapter?.getItemId(position) == itemId)) {
            val target = findViewHolderForAdapterPosition(position)?.itemView ?: return@doOnPreDraw
            // Build 31: focus without scrolling — scrollToPosition()
            // already put the row in view, so there must be only one
            // scroll.
            if (this is NativeSettingsColumn) focusWithoutScrolling(target) else target.requestFocus()
        }
    }
    return true
}

// Scrolls a visible child fully into the RecyclerView's padded viewport,
// synchronously — RecyclerView.scrollBy offsets children immediately, so
// a subsequent focus lands on the row in its final position. No scroll
// happens when the row is already fully visible. (Build 41, issue 2.)
private fun RecyclerView.scrollRowFullyIntoView(child: View) {
    val topDelta = child.top - paddingTop
    if (topDelta < 0) {
        scrollBy(0, topDelta)
        return
    }
    val bottomDelta = child.bottom - (height - paddingBottom)
    if (bottomDelta > 0) scrollBy(0, bottomDelta)
}

internal fun RecyclerView.focusAdjacentRow(
    rowAdapter: NativeListAdapter,
    focused: View,
    forward: Boolean,
): Boolean {
    val currentPosition = findContainingViewHolder(focused)?.bindingAdapterPosition
        ?.takeIf { it != RecyclerView.NO_POSITION }
        ?: return false
    val positions = if (forward) (currentPosition + 1)..rowAdapter.currentList.lastIndex else (currentPosition - 1) downTo 0
    val target = positions.firstOrNull { rowAdapter.isFocusableRow(rowAdapter.currentList[it]) } ?: return false
    return focusRow(target)
}

private class NativeFlatDividerDecoration(
    private val startInset: Int,
) : RecyclerView.ItemDecoration() {
    private val paint = Paint().apply {
        color = NativeTheme.palette.divider
        strokeWidth = 1f
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        paint.color = NativeTheme.palette.divider
        val left = parent.paddingLeft + startInset.toFloat()
        val right = (parent.width - parent.paddingRight).toFloat()
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            val bottom = child.bottom + child.translationY
            canvas.drawLine(left, bottom, right, bottom, paint)
        }
    }
}

internal class NativeListAdapter(
    private val onActivate: (String) -> Unit,
    private val onFocused: (String, View) -> Unit,
    private val onAdjust: (String, Int) -> Unit = { _, _ -> },
    private val onThumbnailRequested: (NativeRowModel, ImageView) -> Unit = { _, _ -> },
    private val compact: Boolean = false,
    private val focusInformationRows: Boolean = false,
    private val liquidGlassRows: Boolean = false,
    private val showCurrentItemMarker: Boolean = false,
) : ListAdapter<NativeRowModel, RecyclerView.ViewHolder>(DiffCallback) {
    private val viewIds = mutableMapOf<String, Int>()
    private var recyclerView: RecyclerView? = null
    private var currentItemKey: String? = null

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = stableNativeItemId(getItem(position).key)

    override fun getItemViewType(position: Int): Int = getItem(position).kind.ordinal

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        this.recyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        this.recyclerView = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    fun setCurrentItem(key: String?) {
        if (currentItemKey == key) return
        currentItemKey = key
        // Focus may change during RecyclerView layout, when adapter notifications
        // are forbidden. Only drawable/visibility states change; row geometry stays fixed.
        val list = recyclerView ?: return
        for (index in 0 until list.childCount) {
            val holder = list.getChildViewHolder(list.getChildAt(index)) as? RowHolder ?: continue
            val item = currentList.getOrNull(holder.bindingAdapterPosition) ?: continue
            holder.showSelection(item, showCurrentItemMarker, item.key == currentItemKey)
        }
    }

    fun isFocusableRow(item: NativeRowModel): Boolean = item.focusable ||
        (focusInformationRows && item.enabled && item.kind in FOCUSABLE_READING_ROW_KINDS)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            NativeRowKind.SECTION.ordinal -> SectionHolder(
                LayoutInflater.from(parent.context).inflate(
                    R.layout.native_flat_section_header,
                    parent,
                    false,
                ),
            )
            NativeRowKind.INFORMATION.ordinal -> InformationHolder(
                LayoutInflater.from(parent.context).inflate(
                    R.layout.native_flat_information_row,
                    parent,
                    false,
                ),
            )
            NativeRowKind.VISUAL.ordinal -> VisualHolder(
                LayoutInflater.from(parent.context).inflate(
                    R.layout.native_visual_meter_row,
                    parent,
                    false,
                ),
            )
            NativeRowKind.DASHBOARD.ordinal -> DashboardHolder(
                LayoutInflater.from(parent.context).inflate(
                    R.layout.native_dashboard_row,
                    parent,
                    false,
                ),
            )
            NativeRowKind.THEME_PREVIEW.ordinal -> ThemePreviewHolder(
                LayoutInflater.from(parent.context).inflate(
                    R.layout.native_theme_preview_row,
                    parent,
                    false,
                ),
            )
            else -> RowHolder(
                LayoutInflater.from(parent.context).inflate(
                    R.layout.native_flat_list_row,
                    parent,
                    false,
                ),
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        when (holder) {
            is SectionHolder -> holder.bind(item)
            is InformationHolder -> holder.bind(item)
            is VisualHolder -> holder.bind(item)
            is DashboardHolder -> holder.bind(item)
            is ThemePreviewHolder -> holder.bind(item)
            is RowHolder -> holder.bind(
                item = item,
                viewId = viewId(item.key),
                secondaryViewId = item.secondaryActionKey?.let(::viewId),
                onActivate = onActivate,
                onFocused = onFocused,
                onAdjust = onAdjust,
                onThumbnailRequested = onThumbnailRequested,
                compact = compact,
                liquidGlassRows = liquidGlassRows,
            )
        }
        if (holder is RowHolder) holder.showSelection(item, showCurrentItemMarker, item.key == currentItemKey)
        if (item.kind in READING_ROW_KINDS) {
            holder.itemView.apply {
                id = viewId(item.key)
                tag = item.key
                isFocusable = isFocusableRow(item)
                isClickable = false
                if (focusInformationRows) background = context.nativeFlatScrollRegionBackground()
                onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                    if (focused) onFocused(item.key, view)
                }
            }
        }
    }

    private class InformationHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.native_information_title)
        private val description: TextView = view.findViewById(R.id.native_information_description)
        private val value: TextView = view.findViewById(R.id.native_information_value)

        fun bind(item: NativeRowModel) {
            val palette = NativeTheme.palette
            itemView.background = null
            itemView.isClickable = false
            itemView.isEnabled = item.enabled
            itemView.alpha = if (item.enabled) 1f else 0.48f
            itemView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            title.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            description.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            value.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            title.setTextColor(palette.glassText)
            description.setTextColor(palette.glassSecondaryText)
            value.setTextColor(palette.glassSecondaryText)
            title.text = item.title
            title.showColorIndicator(item.indicatorColor)
            title.visibility = if (item.title.isBlank()) View.GONE else View.VISIBLE
            description.text = item.description
            description.visibility = if (item.description.isBlank()) View.GONE else View.VISIBLE
            value.text = item.value
            value.visibility = if (item.value.isBlank()) View.GONE else View.VISIBLE
            itemView.contentDescription = buildList {
                if (item.title.isNotBlank()) add(item.title)
                if (item.description.isNotBlank()) add(item.description)
                if (item.value.isNotBlank()) add(item.value)
            }.joinToString(", ")
        }
    }

    private class VisualHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.native_visual_title)
        private val description: TextView = view.findViewById(R.id.native_visual_description)
        private val value: TextView = view.findViewById(R.id.native_visual_value)
        private val meter: NativeMeterView = view.findViewById(R.id.native_visual_meter)

        fun bind(item: NativeRowModel) {
            itemView.background = null
            itemView.isClickable = false
            title.setTextColor(NativeTheme.palette.glassText)
            description.setTextColor(NativeTheme.palette.glassSecondaryText)
            value.setTextColor(NativeTheme.palette.glassSecondaryText)
            title.text = item.title
            description.text = item.description
            description.visibility = if (item.description.isBlank()) View.GONE else View.VISIBLE
            value.text = item.value
            value.visibility = if (item.value.isBlank()) View.GONE else View.VISIBLE
            meter.show(item.meterSegments)
            itemView.contentDescription = listOf(item.title, item.description, item.value)
                .filter(String::isNotBlank)
                .joinToString(", ")
        }
    }

    private class DashboardHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val metrics: LinearLayout = view.findViewById(R.id.native_dashboard_metrics)

        fun bind(item: NativeRowModel) {
            itemView.background = itemView.context.nativeGlassPanelBackground(strong = true)
            metrics.removeAllViews()
            item.dashboardMetrics.forEachIndexed { index, metric ->
                metrics.addView(
                    LinearLayout(itemView.context).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(itemView.context.dp(8), itemView.context.dp(2), itemView.context.dp(8), itemView.context.dp(2))
                        // Build 42: the category label sits on its own
                        // first line and the value below it. The value
                        // (e.g. a long uptime or an inference range) can
                        // wrap at 25sp in a narrow column; with the label
                        // first, the label never wraps with the value. The
                        // value keeps maxLines = 2 and may wrap on its own
                        // lines below the label.
                        addView(
                            TextView(itemView.context).apply {
                                text = metric.label
                                textSize = 13f
                                setTextColor(NativeTheme.palette.glassSecondaryText)
                                showColorIndicator(metric.color)
                                maxLines = 1
                            },
                        )
                        addView(
                            TextView(itemView.context).apply {
                                text = metric.value
                                textSize = 25f
                                // Build 31: glass tokens, not palette.text —
                                // the dashboard row sits on the translucent
                                // liquid-glass detail panel (its opaque
                                // panel background is overwritten by the
                                // scroll-region background for reading rows),
                                // where dark palette text read as black
                                // labels (e.g. the "1天" uptime).
                                setTextColor(NativeTheme.palette.glassText)
                                setTypeface(typeface, android.graphics.Typeface.BOLD)
                                maxLines = 2
                            },
                        )
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )
            }
            itemView.contentDescription = item.dashboardMetrics.joinToString(", ") { "${it.label} ${it.value}" }
        }
    }

    private class ThemePreviewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val preview: NativeThemePreviewView = view.findViewById(R.id.native_theme_preview)

        fun bind(item: NativeRowModel) {
            preview.show(
                item.previewAccent ?: NativeTheme.palette.focus,
                item.previewBackground ?: NativeTheme.palette.background,
            )
            itemView.contentDescription = itemView.context.getString(R.string.native_list_theme_preview)
            itemView.isFocusable = false
        }
    }

    fun viewIdForKey(key: String): Int? = viewIds[key]

    fun refreshTheme() {
        if (itemCount > 0) notifyItemRangeChanged(0, itemCount, "theme")
    }

    private fun viewId(key: String): Int = viewIds.getOrPut(key, View::generateViewId)

    private class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val thumbnail: ImageView = view.findViewById(R.id.native_row_thumbnail)
        private val title: TextView = view.findViewById(R.id.native_row_title)
        private val description: TextView = view.findViewById(R.id.native_row_description)
        private val progressBar: ProgressBar = view.findViewById(R.id.native_row_progress)
        private val value: TextView = view.findViewById(R.id.native_row_value)
        private val affordance: TextView = view.findViewById(R.id.native_row_affordance)
        private val selection: View = view.findViewById(R.id.native_row_selection)

        /** Direct label colours for this row. A focused row sits on the white
         * focus plate and needs near-black text; every other row keeps the
         * glass colours. (A selected-but-unfocused row uses the same glass
         * colours: selectedText resolves identically to glassText.) */
        private fun applyLabelColors(focused: Boolean) {
            val palette = NativeTheme.palette
            val titleColor = if (focused) palette.onFocus else palette.glassText
            val secondaryColor = if (focused) palette.onFocus else palette.glassSecondaryText
            title.setTextColor(titleColor)
            description.setTextColor(secondaryColor)
            value.setTextColor(secondaryColor)
            affordance.setTextColor(titleColor)
            // Build 40: the progress bar follows the same rule as the
            // labels — dark on the white focus plate, glass text
            // otherwise — so it stays readable in both states. The
            // track is the same colour at ~30% alpha.
            progressBar.progressTintList = ColorStateList.valueOf(titleColor)
            progressBar.progressBackgroundTintList =
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(titleColor, 77))
        }

        fun showSelection(item: NativeRowModel, showMarker: Boolean, current: Boolean) {
            itemView.isSelected = item.selected || (showMarker && current)
            selection.visibility = if (!showMarker) View.GONE else if (current) View.VISIBLE else View.INVISIBLE
            selection.background = GradientDrawable().apply {
                cornerRadius = itemView.context.dp(2).toFloat()
                val palette = NativeTheme.palette
                // Current-item edge marker: the readable-on-FillStrong colour
                // (near-white over a wallpaper, dark over the white
                // wallpaper-OFF canvas). Build 28: no longer the orange
                // accent — the marker is a selection cue, not a focus ring,
                // and orange read as focus.
                setColor(palette.selectedText)
            }
        }

        fun bind(
            item: NativeRowModel,
            viewId: Int,
            secondaryViewId: Int?,
            onActivate: (String) -> Unit,
            onFocused: (String, View) -> Unit,
            onAdjust: (String, Int) -> Unit,
            onThumbnailRequested: (NativeRowModel, ImageView) -> Unit,
            compact: Boolean,
            liquidGlassRows: Boolean,
        ) {
            val palette = NativeTheme.palette
            itemView.minimumHeight = itemView.context.dp(if (compact) 44 else 48)
            itemView.setPadding(
                itemView.context.dp(10), itemView.context.dp(if (compact) 6 else 7),
                itemView.context.dp(10), itemView.context.dp(if (compact) 6 else 7),
            )
            itemView.background = if (liquidGlassRows) {
                itemView.context.nativeLiquidGlassFocusableBackground()
            } else {
                itemView.context.nativeFlatFocusableBackground()
            }
            thumbnail.clipToOutline = true
            thumbnail.background = itemView.context.nativeFlatThumbnailBackground()
            val thumbnailWidth = itemView.context.dp(if (compact) 96 else 112)
            val thumbnailHeight = itemView.context.dp(if (compact) 54 else 63)
            if (thumbnail.layoutParams.width != thumbnailWidth || thumbnail.layoutParams.height != thumbnailHeight) {
                thumbnail.layoutParams = thumbnail.layoutParams.apply {
                    width = thumbnailWidth
                    height = thumbnailHeight
                }
            }
            title.setTextColor(nativeFocusAwareTextColors(palette.glassText))
            title.textSize = if (compact) 16f else 17f
            title.maxLines = 2
            description.setTextColor(nativeFocusAwareTextColors(palette.glassSecondaryText))
            description.textSize = if (compact) 12f else 13f
            description.maxLines = if (compact) 1 else 2
            value.setTextColor(nativeFocusAwareTextColors(palette.glassSecondaryText))
            affordance.setTextColor(nativeFocusAwareTextColors(palette.glassText))
            // Build 28: the focused row is a white plate with dark text, so
            // the labels must flip with it. The stateful colours above
            // follow the row's focused state via duplicateParentState — the
            // row itself (itemView) carries the focus, these labels do not.
            listOf(title, description, value, affordance).forEach { it.isDuplicateParentStateEnabled = true }
            // Build 30: the stateful colours alone cannot flip the title and
            // description — they sit inside a nested layout, so
            // duplicateParentState never delivers the row's focused state to
            // them (the right-arrow affordance IS a direct child, so it did
            // flip — hence a visible arrow with an invisible label). Set the
            // colours directly from the row's focus state instead; the
            // focus listener below keeps them in step on every focus change.
            applyLabelColors(itemView.hasFocus())
            listOf(title, description, value, thumbnail).forEach {
                it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            itemView.id = viewId
            itemView.tag = item.key
            itemView.isEnabled = item.enabled
            itemView.isFocusable = item.focusable
            itemView.isClickable = item.actionable
            itemView.isSelected = item.selected
            itemView.alpha = if (item.enabled) 1f else 0.48f
            itemView.nextFocusUpId = View.NO_ID
            itemView.nextFocusDownId = View.NO_ID
            itemView.nextFocusRightId = View.NO_ID
            title.text = item.title
            title.showColorIndicator(item.indicatorColor)
            description.text = item.description
            description.visibility = if (item.description.isBlank()) View.GONE else View.VISIBLE
            // Build 40: thin determinate progress bar under the row's text,
            // shown only when the model carries a progress value (today
            // only the Update page's download row). Gone otherwise, so
            // every other row is unaffected.
            val progress = item.progress
            if (progress != null) {
                progressBar.visibility = View.VISIBLE
                progressBar.progress = (progress * 100).toInt().coerceIn(0, 100)
            } else {
                progressBar.visibility = View.GONE
            }
            val visibleValue = item.value.takeUnless { item.kind == NativeRowKind.TOGGLE }.orEmpty()
            value.text = visibleValue
            value.visibility = if (visibleValue.isBlank()) View.GONE else View.VISIBLE
            affordance.text = item.secondaryActionLabel.ifBlank { when (item.kind) {
                NativeRowKind.ACTION -> "›"
                NativeRowKind.TOGGLE -> if (item.selected) itemView.context.getString(R.string.native_state_on) else itemView.context.getString(R.string.native_state_off)
                NativeRowKind.CHOICE -> if (item.selected) "✓" else "›"
                NativeRowKind.ADJUSTMENT -> "‹  ›"
                NativeRowKind.READING -> "›"
                    NativeRowKind.INFORMATION,
                    NativeRowKind.VISUAL,
                    NativeRowKind.DASHBOARD,
                    NativeRowKind.THEME_PREVIEW,
                    NativeRowKind.SECTION,
                    -> ""
            } }
            affordance.visibility = if (affordance.text.isBlank()) View.GONE else View.VISIBLE
            val secondaryKey = item.secondaryActionKey
            if (secondaryKey != null && item.secondaryActionLabel.isNotBlank()) {
                affordance.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                affordance.id = requireNotNull(secondaryViewId)
                affordance.tag = secondaryKey
                affordance.isFocusable = item.enabled
                affordance.isClickable = item.enabled
                affordance.isEnabled = item.enabled
                affordance.background = if (liquidGlassRows) {
                    itemView.context.nativeLiquidGlassFocusableBackground()
                } else {
                    itemView.context.nativeFlatFocusableBackground()
                }
                affordance.setPadding(
                    itemView.context.dp(10),
                    itemView.context.dp(5),
                    itemView.context.dp(10),
                    itemView.context.dp(5),
                )
                itemView.nextFocusRightId = affordance.id
                affordance.nextFocusLeftId = itemView.id
                affordance.contentDescription = "${item.secondaryActionLabel} ${item.title}"
                affordance.setOnClickListener { onActivate(secondaryKey) }
                affordance.onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                    if (focused) onFocused(secondaryKey, view)
                }
            } else {
                affordance.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                affordance.tag = null
                affordance.isFocusable = false
                affordance.isClickable = false
                affordance.background = null
                affordance.setPadding(0, 0, 0, 0)
                affordance.setOnClickListener(null)
                affordance.onFocusChangeListener = null
                // Build 31: no rounded box around the on/off text. The
                // affordance is text only now; its colour already follows
                // the row's focus state via applyLabelColors() (dark on the
                // white focus plate, near-white otherwise).
            }
            val requestedThumbnail = item.thumbnail?.cacheKey
            if (thumbnail.tag != requestedThumbnail) thumbnail.setImageDrawable(null)
            thumbnail.tag = requestedThumbnail
            thumbnail.visibility = if (item.thumbnail == null) View.GONE else View.VISIBLE
            if (item.thumbnail != null) onThumbnailRequested(item, thumbnail)
            itemView.contentDescription = buildList {
                add(item.title)
                if (item.description.isNotBlank()) add(item.description)
                if (item.value.isNotBlank()) add(item.value)
                when (item.kind) {
                    NativeRowKind.ACTION -> add(itemView.context.getString(R.string.native_list_kind_action))
                    NativeRowKind.TOGGLE -> add(if (item.selected) itemView.context.getString(R.string.native_state_on) else itemView.context.getString(R.string.native_state_off))
                    NativeRowKind.CHOICE -> add(if (item.selected) itemView.context.getString(R.string.native_selected) else itemView.context.getString(R.string.native_list_not_selected))
                    NativeRowKind.ADJUSTMENT -> add(itemView.context.getString(R.string.native_use_left_and_right_to_change))
                    NativeRowKind.READING -> add(itemView.context.getString(R.string.native_list_read_details))
                    NativeRowKind.INFORMATION,
                    NativeRowKind.VISUAL,
                    NativeRowKind.DASHBOARD,
                    NativeRowKind.THEME_PREVIEW,
                    NativeRowKind.SECTION,
                    -> Unit
                }
            }.joinToString(", ")
            itemView.accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = when (item.kind) {
                        NativeRowKind.TOGGLE -> "android.widget.Switch"
                        NativeRowKind.CHOICE -> "android.widget.RadioButton"
                        NativeRowKind.ADJUSTMENT -> "android.widget.SeekBar"
                        NativeRowKind.ACTION,
                        NativeRowKind.READING,
                        -> "android.widget.Button"
                        NativeRowKind.INFORMATION,
                        NativeRowKind.VISUAL,
                        NativeRowKind.DASHBOARD,
                        NativeRowKind.THEME_PREVIEW,
                        NativeRowKind.SECTION,
                        -> "android.widget.TextView"
                    }
                    if (item.kind == NativeRowKind.TOGGLE || item.kind == NativeRowKind.CHOICE) {
                        info.isCheckable = true
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                            info.setChecked(
                                if (item.selected) {
                                    AccessibilityNodeInfo.CHECKED_STATE_TRUE
                                } else {
                                    AccessibilityNodeInfo.CHECKED_STATE_FALSE
                                },
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            info.isChecked = item.selected
                        }
                    }
                    if (item.kind == NativeRowKind.ADJUSTMENT) {
                        item.adjustmentRange?.let { range ->
                            info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
                                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
                                range.minimum, range.maximum, range.current,
                            )
                        }
                        if (item.enabled) {
                            if (item.adjustmentRange?.canAdjust(1) != false) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                            if (item.adjustmentRange?.canAdjust(-1) != false) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
                        }
                    }
                }

                override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                    val direction = when (action) {
                        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
                        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
                        else -> return super.performAccessibilityAction(host, action, args)
                    }
                    if (item.kind != NativeRowKind.ADJUSTMENT || !item.enabled || item.adjustmentRange?.canAdjust(direction) == false) return false
                    onAdjust(item.key, direction)
                    return true
                }
            }
            itemView.setOnClickListener(if (item.actionable) View.OnClickListener { onActivate(item.key) } else null)
            itemView.setOnKeyListener(
                if (item.kind == NativeRowKind.ADJUSTMENT) {
                    View.OnKeyListener { _, keyCode, event ->
                        if (event.action != android.view.KeyEvent.ACTION_DOWN) return@OnKeyListener false
                        when (keyCode) {
                            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                                onAdjust(item.key, -1)
                                true
                            }
                            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                onAdjust(item.key, 1)
                                true
                            }
                            else -> false
                        }
                    }
                } else {
                    null
                },
            )
            itemView.onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                applyLabelColors(focused)
                if (focused) {
                    onFocused(item.key, view)
                    view.post {
                        if (view.hasFocus()) {
                            view.requestRectangleOnScreen(Rect(0, 0, view.width, view.height), false)
                        }
                    }
                }
            }
        }

    }

    private class SectionHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.native_section_title)
        private val description: TextView = view.findViewById(R.id.native_section_description)

        fun bind(item: NativeRowModel) {
            title.setTextColor(NativeTheme.palette.glassText)
            description.setTextColor(NativeTheme.palette.glassSecondaryText)
            itemView.isClickable = false
            title.text = item.title
            description.text = item.description
            description.visibility = if (item.description.isBlank()) View.GONE else View.VISIBLE
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<NativeRowModel>() {
        override fun areItemsTheSame(oldItem: NativeRowModel, newItem: NativeRowModel): Boolean =
            oldItem.key == newItem.key

        override fun areContentsTheSame(oldItem: NativeRowModel, newItem: NativeRowModel): Boolean =
            oldItem == newItem
    }

    private companion object {
        val READING_ROW_KINDS = setOf(
            NativeRowKind.INFORMATION, NativeRowKind.VISUAL, NativeRowKind.DASHBOARD, NativeRowKind.SECTION,
        )
        /**
         * Build 31: read-only INFORMATION rows are NOT focusable, even in
         * panes that focus reading rows. They show a bare focus stroke
         * (the scroll-region background) instead of the white plate, and
         * tapping one does nothing — so focus must skip them and land on
         * the first actionable item instead (e.g. on Connections/Frigate,
         * Right used to land on the 服务器 info row and show only a black
         * frame). VISUAL/DASHBOARD/SECTION stay as before; DASHBOARD and
         * SECTION are built with enabled=false, so in practice only VISUAL
         * (meter) rows take focus through this branch. Panes with no
         * focusable rows at all fall back to focusing the detail list
         * itself, which stays scrollable (see NativeSettingsSurface).
         *
         * Build 33: VISUAL rows are read-only meter displays too — the
         * 录制存储 block (Storage tab) and CPU占用 (Performance tab) on
         * the Server page are VISUAL rows, and both took focus with a
         * black frame. They are removed here, so no read-only row takes
         * focus anywhere: VISUAL is the only meter kind, and it is only
         * ever built by visual() for the Server page. DASHBOARD/SECTION
         * stay listed but are built enabled=false, so they never take
         * focus through this branch either.
         */
        val FOCUSABLE_READING_ROW_KINDS = setOf(
            NativeRowKind.DASHBOARD, NativeRowKind.SECTION,
        )
    }
}

private fun TextView.showColorIndicator(color: Int?) {
    if (color == null) {
        setCompoundDrawablesRelative(null, null, null, null)
        compoundDrawablePadding = 0
        return
    }
    val size = context.dp(11)
    val indicator = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(context.dp(1), NativeTheme.palette.divider)
        setBounds(0, 0, size, size)
    }
    setCompoundDrawablesRelative(indicator, null, null, null)
    compoundDrawablePadding = context.dp(8)
}
