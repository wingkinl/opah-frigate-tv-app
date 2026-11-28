package app.opah.tv.ui.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.GridLayout
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import app.opah.tv.R
import app.opah.tv.data.model.AppearanceMode
import app.opah.tv.data.model.WallpaperMode
import app.opah.tv.data.model.CustomThemeColors
import app.opah.tv.data.model.ThemeColorPolicy

internal data class NativeAppearanceUiState(
    val mode: AppearanceMode,
    val colors: CustomThemeColors,
    val reducedMotion: Boolean,
    val highContrast: Boolean,
    val subtleRoundedCorners: Boolean,
    val reducedTransparency: Boolean = false,
    val wallpaperMode: WallpaperMode = WallpaperMode.CINEMATIC,
)

internal data class NativeAppearancePosition(val focusedKey: String?, val scrollY: Int)

@SuppressLint("ViewConstructor")
internal class NativeAppearanceSurface(
    private val activity: ComponentActivity,
    initialState: NativeAppearanceUiState,
    private val onMode: (AppearanceMode) -> Unit,
    private val onReducedMotion: (Boolean) -> Unit,
    private val onHighContrast: (Boolean) -> Unit,
    private val onSubtleRoundedCorners: (Boolean) -> Unit,
    private val onFocused: (String, View) -> Unit,
    private val onReducedTransparency: (Boolean) -> Unit = {},
    private val onWallpaper: (WallpaperMode) -> Unit = {},
) : LinearLayout(activity) {
    private val labels = mutableListOf<TextView>()
    private val modeChoices = linkedMapOf<AppearanceMode, NativeThemeSwatchView>()
    private val wallpaperChoices = linkedMapOf<WallpaperMode, NativeWallpaperChoiceView>()
    private val reduceMotion = toggle(activity.getString(R.string.native_reduce_motion), "reduce-motion") { onReducedMotion(!state.reducedMotion) }
    private val highContrast = toggle(activity.getString(R.string.native_high_contrast), "high-contrast") { onHighContrast(!state.highContrast) }
    private val reduceTransparency = toggle(activity.getString(R.string.native_appearance_reduce_transparency), "reduce-transparency") { onReducedTransparency(!state.reducedTransparency) }
    private val subtleCorners = toggle(activity.getString(R.string.native_appearance_extra_rounding), "extra-rounding") {
        onSubtleRoundedCorners(!state.subtleRoundedCorners)
    }.apply {
        // Keep the saved focus key valid for people returning to this preference.
        tag = "appearance:toggle:soft-corners"
        onFocusChangeListener = focusListener(tag as String)
    }

    private var state = initialState
    private val editor = ScrollView(activity).apply {
        isFocusable = false
        clipToPadding = true
        clipChildren = true
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    init {
        orientation = VERTICAL
        clipChildren = true
        clipToPadding = true
        val content = LinearLayout(activity).apply {
            orientation = VERTICAL
            setPadding(activity.dp(3), activity.dp(2), activity.dp(3), activity.dp(8))
        }
        content.addView(label(activity.getString(R.string.native_appearance_choose_look), 16f, bold = true))
        content.addView(LinearLayout(activity).apply {
            orientation = HORIZONTAL
            // Build 31: only System / Light / Dark are offered. CUSTOM is
            // still a valid saved mode (see Models.kt), but it is no longer
            // offered here — a saved CUSTOM falls back to showing SYSTEM as
            // selected (see update()).
            listOf(AppearanceMode.SYSTEM, AppearanceMode.LIGHT, AppearanceMode.DARK).forEach { mode ->
                val choice = NativeThemeSwatchView(activity).apply {
                    tag = "appearance:mode:" + mode.name
                    isFocusable = true
                    isClickable = true
                    contentDescription = activity.getString(R.string.native_appearance_mode_theme, modeLabel(mode))
                    setOnClickListener { onMode(mode) }
                    onFocusChangeListener = focusListener(tag as String)
                }
                modeChoices[mode] = choice
                addView(choice, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = activity.dp(5) })
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(5) })
        content.addView(label(activity.getString(R.string.native_wallpaper), 16f, bold = true))
        content.addView(LinearLayout(activity).apply {
            orientation = HORIZONTAL
            WallpaperMode.entries.forEach { mode ->
                val choice = NativeWallpaperChoiceView(activity).apply {
                    tag = "appearance:wallpaper:" + mode.name
                    isFocusable = true
                    isClickable = true
                    setOnClickListener { onWallpaper(mode) }
                    onFocusChangeListener = OnFocusChangeListener { view, focused ->
                        (view as NativeWallpaperChoiceView).refreshChoice()
                        view.invalidate()
                        if (focused) onFocused(tag as String, view)
                    }
                }
                wallpaperChoices[mode] = choice
                addView(choice, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = activity.dp(5) })
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(5) })
        content.addView(label(activity.getString(R.string.native_appearance_comfort_clarity), 16f, bold = true))
        content.addView(GridLayout(activity).apply {
            columnCount = 2
            listOf(reduceMotion, highContrast, reduceTransparency, subtleCorners).forEachIndexed { index, control ->
                addView(control, GridLayout.LayoutParams(GridLayout.spec(index / 2), GridLayout.spec(index % 2, 1f)).apply {
                    width = 0
                    height = LayoutParams.WRAP_CONTENT
                    setMargins(0, activity.dp(6), activity.dp(5), 0)
                })
            }
        })
        editor.addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(editor, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        update(initialState)
    }

    fun update(next: NativeAppearanceUiState) {
        state = next.copy(colors = ThemeColorPolicy.sanitize(next.colors))
        // Build 31: CUSTOM is no longer offered. A saved CUSTOM mode falls
        // back to showing SYSTEM as selected rather than showing nothing
        // selected or crashing.
        val effectiveMode = if (state.mode == AppearanceMode.CUSTOM) AppearanceMode.SYSTEM else state.mode
        modeChoices.forEach { (mode, view) ->
            val sample = modeSample(mode)
            view.show(modeLabel(mode), sample.backgroundArgb, sample.accentArgb, effectiveMode == mode)
        }
        wallpaperChoices.forEach { (mode, view) ->
            view.show(wallpaperLabel(mode), wallpaperThumbRes(mode), state.wallpaperMode == mode)
        }
        reduceMotion.text = activity.getString(R.string.native_reduce_motion_state, activity.getString(if (state.reducedMotion) R.string.native_state_on else R.string.native_state_off))
        reduceMotion.isSelected = state.reducedMotion
        highContrast.text = activity.getString(R.string.native_high_contrast_state, activity.getString(if (state.highContrast) R.string.native_state_on else R.string.native_state_off))
        highContrast.isSelected = state.highContrast
        subtleCorners.text = activity.getString(R.string.native_extra_rounding_state, activity.getString(if (state.subtleRoundedCorners) R.string.native_state_on else R.string.native_state_off))
        subtleCorners.isSelected = state.subtleRoundedCorners
        reduceTransparency.text = activity.getString(R.string.native_reduce_transparency_state, activity.getString(if (state.reducedTransparency) R.string.native_state_on else R.string.native_state_off))
        reduceTransparency.isSelected = state.reducedTransparency
        refreshTheme()
    }

    fun refreshTheme() {
        labels.forEach { it.setTextColor(NativeTheme.palette.glassText) }
        listOf(reduceMotion, highContrast, reduceTransparency, subtleCorners).forEach {
            it.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
            it.background = toggleBackground()
            it.contentDescription = it.text.toString().replace("   ", ", ")
        }
        modeChoices.values.forEach { it.refreshTheme() }
        wallpaperChoices.values.forEach { it.refreshChoice() }
    }

    fun capturePosition() = NativeAppearancePosition(findFocus()?.tag as? String, editor.scrollY)

    fun restorePosition(position: NativeAppearancePosition) {
        editor.post {
            position.focusedKey?.let { findViewWithTag<View>(it) }
                ?.takeIf { it.isShown && it.isFocusable && it.isEnabled }?.requestFocus()
            editor.scrollTo(0, position.scrollY.coerceAtLeast(0))
        }
    }

    private fun toggle(label: String, tagKey: String, onClick: () -> Unit) = TextView(activity).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER_VERTICAL
        minHeight = activity.dp(44)
        maxLines = 2
        setPadding(activity.dp(10), activity.dp(6), activity.dp(10), activity.dp(6))
        // Build 28: the toggle is a white plate when focused, so its label
        // must turn dark with it (stateful colours, own focused state).
        setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
        // Build 31: text only at rest — no persistent rounded box. The
        // white focus plate still marks focus (see toggleBackground).
        // The old nativeFlatFocusableBackground() showed a grey FillStrong
        // box whenever the toggle was on, because isSelected was set below.
        background = toggleBackground()
        isFocusable = true
        isClickable = true
        tag = "appearance:toggle:$tagKey"
        setOnClickListener { onClick() }
        onFocusChangeListener = focusListener(tag as String)
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Switch"
                info.isCheckable = true
                @Suppress("DEPRECATION")
                info.isChecked = host.isSelected
            }
        }
    }

    private fun focusListener(key: String) = OnFocusChangeListener { view, focused ->
        view.invalidate()
        if (focused) onFocused(key, view)
    }

    private fun label(value: String, size: Float, bold: Boolean = false) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(NativeTheme.palette.glassText)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        labels.add(this)
    }

    private fun modeLabel(mode: AppearanceMode): String = when (mode) {
        AppearanceMode.SYSTEM -> activity.getString(R.string.native_appearance_mode_system)
        AppearanceMode.DARK -> activity.getString(R.string.native_appearance_mode_dark)
        AppearanceMode.LIGHT -> activity.getString(R.string.native_appearance_mode_light)
        AppearanceMode.CUSTOM -> activity.getString(R.string.native_custom)
    }

    private fun wallpaperLabel(mode: WallpaperMode): String = when (mode) {
        WallpaperMode.OFF -> activity.getString(R.string.native_state_off)
        WallpaperMode.CINEMATIC -> activity.getString(R.string.native_wallpaper_cinematic)
        WallpaperMode.MOONLIT -> activity.getString(R.string.native_wallpaper_moonlit)
        WallpaperMode.DUSK -> activity.getString(R.string.native_wallpaper_dusk)
    }

    /** Bundled wallpaper thumbnails; OFF has no picture, so it shows a plain
     * dark tile instead. */
    private fun wallpaperThumbRes(mode: WallpaperMode): Int? = when (mode) {
        WallpaperMode.OFF -> null
        WallpaperMode.CINEMATIC -> R.drawable.app_wallpaper
        WallpaperMode.MOONLIT -> R.drawable.app_wallpaper_moonlit
        WallpaperMode.DUSK -> R.drawable.app_wallpaper_dusk
    }

    /** Swatch samples for the three offered modes. CUSTOM is no longer
     * offered, so it has no branch: it falls through to the System sample
     * (which is also what update() shows as selected for a saved CUSTOM). */
    private fun modeSample(mode: AppearanceMode): CustomThemeColors = when (mode) {
        AppearanceMode.DARK -> CustomThemeColors(0xFFFF7048.toInt(), 0xFF101319.toInt())
        AppearanceMode.LIGHT -> CustomThemeColors(0xFFD94B25.toInt(), 0xFFF2F4F7.toInt())
        else -> if (
            resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        ) CustomThemeColors(0xFFFF7048.toInt(), 0xFF101319.toInt()) else CustomThemeColors(0xFFD94B25.toInt(), 0xFFF2F4F7.toInt())
    }

    /**
     * Build 31: toggle background with NO selected state. The old
     * nativeFlatFocusableBackground() painted a grey FillStrong box on any
     * selected (i.e. ON) toggle, which read as a persistent rounded box.
     * Here the toggle is text only at rest and a white plate on focus;
     * isSelected is still set in update() for the accessibility delegate's
     * isChecked, but it has no visual effect.
     */
    private fun toggleBackground(): StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), activity.nativeFocusPlateBackground())
        addState(intArrayOf(android.R.attr.state_pressed), activity.nativeFocusPlateBackground())
        addState(intArrayOf(), activity.nativeUiShape(Color.TRANSPARENT))
    }
}

/**
 * A wallpaper choice: a thumbnail of the bundled picture (or a plain dark
 * tile for Off) above its name. Selected-state language follows aerial-tv
 * and the user's settings screenshot: a focused choice is a near-white plate
 * with near-black text (the focus signal), a selected-but-unfocused choice is
 * a stronger grey fill with a checkmark, and the rest are a quiet grey fill.
 * Build 28: the 3dp orange focus ring is gone — the plate alone marks
 * focus. The plate comes from the palette so the wallpaper-OFF light-grey
 * plate applies on a white canvas.
 */
private class NativeWallpaperChoiceView(context: Context) : LinearLayout(context) {
    private val thumb = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val labelView = TextView(context).apply {
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 2
        gravity = Gravity.CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        orientation = VERTICAL
        setPadding(context.dp(7), context.dp(7), context.dp(7), context.dp(7))
        minimumHeight = context.dp(64)
        addView(thumb, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(40)).apply { bottomMargin = context.dp(5) })
        addView(labelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun show(label: String, thumbRes: Int?, selected: Boolean) {
        isSelected = selected
        labelView.text = if (selected) "✓ $label" else label
        thumb.setBackgroundColor(0xFF0A0E14.toInt())
        if (thumbRes != null) thumb.setImageResource(thumbRes) else thumb.setImageDrawable(null)
        contentDescription = if (selected) context.getString(R.string.home_camera_selected, label) else context.getString(R.string.home_camera_not_selected, label)
        refreshChoice()
    }

    fun refreshChoice() {
        val selected = isSelected
        val focused = isFocused
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(
                when {
                    focused -> NativeTheme.palette.focusPlate // aerial Focus plate
                    selected -> NativeTheme.palette.selectedFill // aerial FillStrong: 32% grey
                    else -> 0x2E787880.toInt() // aerial Fill: 18% grey
                },
            )
            cornerRadius = context.dp(12).toFloat()
            // Build 28: no orange ring. The plate's hairline keeps it
            // distinct on a white wallpaper-OFF canvas.
            if (focused) setStroke(context.dp(1), 0x33000000)
            else if (selected) setStroke(context.dp(1), NativeTheme.palette.divider)
        }
        labelView.setTextColor(if (focused) NativeTheme.palette.onFocus else NativeTheme.palette.glassText)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.RadioButton"
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = isSelected
    }
}

private class NativeThemeSwatchView(context: Context) : LinearLayout(context) {
    private val sample = View(context)
    private val labelView = TextView(context).apply {
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 2
        gravity = Gravity.CENTER
        // Build 28: the swatch is a white plate when focused, so its label
        // must turn dark with it (stateful colours follow the swatch's
        // focus via duplicateParentState).
        isDuplicateParentStateEnabled = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        orientation = VERTICAL
        setPadding(context.dp(7), context.dp(7), context.dp(7), context.dp(7))
        minimumHeight = context.dp(64)
        addView(sample, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(17)).apply { bottomMargin = context.dp(5) })
        addView(labelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun show(label: String, background: Int, accent: Int, selected: Boolean) {
        labelView.text = label
        isSelected = selected
        sample.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(background, background, accent)).apply {
            cornerRadius = context.dp(5).toFloat()
            setStroke(context.dp(1), NativeTheme.palette.divider)
        }
        contentDescription = if (selected) context.getString(R.string.home_camera_selected, label) else context.getString(R.string.home_camera_not_selected, label)
        refreshTheme()
    }

    fun refreshTheme() {
        background = context.nativeFlatFocusableBackground()
        labelView.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.RadioButton"
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = isSelected
    }
}
