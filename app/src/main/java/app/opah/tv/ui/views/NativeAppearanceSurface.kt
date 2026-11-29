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
                    onFocusChangeListener = OnFocusChangeListener { view, focused ->
                        (view as NativeThemeSwatchView).refresh()
                        view.invalidate()
                        if (focused) onFocused(tag as String, view)
                    }
                }
                modeChoices[mode] = choice
                addView(choice, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = activity.dp(5) })
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(5) })
        content.addView(label(activity.getString(R.string.native_wallpaper), 16f, bold = true))
        // Build 52: 18 choices (Off + 3 bundled + 14 aerial) no longer fit
        // one horizontal row — each would be ~5% wide — so they lay out in
        // a 4-column grid; the Appearance page scrolls, so the extra rows
        // are fine. Left/Right moves to the adjacent cell in the grid (see
        // focusHorizontalAppearanceChoice in NativeSettingsSurface, which
        // walks the parent's flat child list); Up/Down uses the framework's
        // geometric search, which finds the cell above/below in a GridLayout.
        content.addView(GridLayout(activity).apply {
            columnCount = 4
            WallpaperMode.entries.forEachIndexed { index, mode ->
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
                addView(choice, GridLayout.LayoutParams(
                    GridLayout.spec(index / 4),
                    GridLayout.spec(index % 4, 1f),
                ).apply {
                    width = 0
                    height = LayoutParams.WRAP_CONTENT
                    setMargins(0, 0, activity.dp(5), activity.dp(6))
                })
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
            view.show(modeLabel(mode), mode, effectiveMode == mode)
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
        modeChoices.values.forEach { it.refresh() }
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
        WallpaperMode.AERIAL_HILLS_DAWN -> activity.getString(R.string.native_wallpaper_aerial_hills_dawn)
        WallpaperMode.AERIAL_HILLS_DUSK -> activity.getString(R.string.native_wallpaper_aerial_hills_dusk)
        WallpaperMode.AERIAL_HILLS_MIST -> activity.getString(R.string.native_wallpaper_aerial_hills_mist)
        WallpaperMode.AERIAL_HILLS_NIGHT -> activity.getString(R.string.native_wallpaper_aerial_hills_night)
        WallpaperMode.AERIAL_DUNES_GOLD -> activity.getString(R.string.native_wallpaper_aerial_dunes_gold)
        WallpaperMode.AERIAL_DUNES_MOON -> activity.getString(R.string.native_wallpaper_aerial_dunes_moon)
        WallpaperMode.AERIAL_SEA_SUNSET -> activity.getString(R.string.native_wallpaper_aerial_sea_sunset)
        WallpaperMode.AERIAL_SEA_CLEAR -> activity.getString(R.string.native_wallpaper_aerial_sea_clear)
        WallpaperMode.AERIAL_WAVES_BLUE -> activity.getString(R.string.native_wallpaper_aerial_waves_blue)
        WallpaperMode.AERIAL_WAVES_CORAL -> activity.getString(R.string.native_wallpaper_aerial_waves_coral)
        WallpaperMode.AERIAL_WAVES_VIOLET -> activity.getString(R.string.native_wallpaper_aerial_waves_violet)
        WallpaperMode.AERIAL_GLOW_PINK -> activity.getString(R.string.native_wallpaper_aerial_glow_pink)
        WallpaperMode.AERIAL_AURORA -> activity.getString(R.string.native_wallpaper_aerial_aurora)
        WallpaperMode.AERIAL_GLOW_LIME -> activity.getString(R.string.native_wallpaper_aerial_glow_lime)
    }

    /** Bundled wallpaper thumbnails; OFF has no picture, so it shows a plain
     * dark tile instead.
     * Build 53: these are the 320x180 downscales (app_wallpaper_*_thumb.jpg),
     * NOT the full 2048x1152 background JPGs. The grid's thumbs are ~320px
     * wide on screen, but build 52 pointed them at the full drawables, so
     * opening this page decoded 17 full JPGs on the UI thread (~9.4 MB
     * decoded each, ~160 MB total) and the page went slow. The full JPGs
     * are still what applyWallpaperMode() uses for the actual background. */
    private fun wallpaperThumbRes(mode: WallpaperMode): Int? = when (mode) {
        WallpaperMode.OFF -> null
        WallpaperMode.CINEMATIC -> R.drawable.app_wallpaper_thumb
        WallpaperMode.MOONLIT -> R.drawable.app_wallpaper_moonlit_thumb
        WallpaperMode.DUSK -> R.drawable.app_wallpaper_dusk_thumb
        WallpaperMode.AERIAL_HILLS_DAWN -> R.drawable.app_wallpaper_aerial_hills_dawn_thumb
        WallpaperMode.AERIAL_HILLS_DUSK -> R.drawable.app_wallpaper_aerial_hills_dusk_thumb
        WallpaperMode.AERIAL_HILLS_MIST -> R.drawable.app_wallpaper_aerial_hills_mist_thumb
        WallpaperMode.AERIAL_HILLS_NIGHT -> R.drawable.app_wallpaper_aerial_hills_night_thumb
        WallpaperMode.AERIAL_DUNES_GOLD -> R.drawable.app_wallpaper_aerial_dunes_gold_thumb
        WallpaperMode.AERIAL_DUNES_MOON -> R.drawable.app_wallpaper_aerial_dunes_moon_thumb
        WallpaperMode.AERIAL_SEA_SUNSET -> R.drawable.app_wallpaper_aerial_sea_sunset_thumb
        WallpaperMode.AERIAL_SEA_CLEAR -> R.drawable.app_wallpaper_aerial_sea_clear_thumb
        WallpaperMode.AERIAL_WAVES_BLUE -> R.drawable.app_wallpaper_aerial_waves_blue_thumb
        WallpaperMode.AERIAL_WAVES_CORAL -> R.drawable.app_wallpaper_aerial_waves_coral_thumb
        WallpaperMode.AERIAL_WAVES_VIOLET -> R.drawable.app_wallpaper_aerial_waves_violet_thumb
        WallpaperMode.AERIAL_GLOW_PINK -> R.drawable.app_wallpaper_aerial_glow_pink_thumb
        WallpaperMode.AERIAL_AURORA -> R.drawable.app_wallpaper_aerial_aurora_thumb
        WallpaperMode.AERIAL_GLOW_LIME -> R.drawable.app_wallpaper_aerial_glow_lime_thumb
    }

    /** No orange anywhere: the theme options are miniature preview tiles
     * (see NativeThemeSwatchView), not accent-colour bars. */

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
 * focus. The plate comes from the palette so the wallpaper-OFF white
 * plate (build 36) applies on the light-grey canvas.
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
                    else -> NativeTheme.palette.glassFill // theme-aware glass Fill
                },
            )
            cornerRadius = context.dp(12).toFloat()
            // Build 28: no orange ring. The plate's hairline keeps it
            // distinct on a light-grey wallpaper-OFF canvas.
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

/**
 * Build 33: a miniature theme preview tile — a small card showing what
 * that theme looks like, replacing the old orange accent bars (orange is
 * no longer used anywhere in the UI).
 *
 * - System: the card is split half light / half dark (vertical split),
 *   each half with tiny dark/light text lines — "follows the system".
 * - Light: a light card with dark text lines.
 * - Dark: a dark card with white text lines.
 *
 * Selected option: the white-plate treatment (white solid background +
 * dark text + a checkmark), the same aerial language as the wallpaper
 * choice. Unselected options sit on translucent glass. Focused also
 * shows the white plate, so focus is always visible. No orange anywhere.
 */
private class NativeThemeSwatchView(context: Context) : LinearLayout(context) {
    private val preview = FrameLayout(context).apply {
        clipToOutline = true
        // Rounded outline for clipToOutline: the split halves are square,
        // the outline keeps the card's corners round.
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xFFF2F4F7.toInt())
            cornerRadius = context.dp(8).toFloat()
        }
    }
    private val labelView = TextView(context).apply {
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 2
        gravity = Gravity.CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        orientation = VERTICAL
        setPadding(context.dp(7), context.dp(7), context.dp(7), context.dp(7))
        addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(64)).apply { bottomMargin = context.dp(5) })
        addView(labelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun show(label: String, mode: AppearanceMode, selected: Boolean) {
        isSelected = selected
        labelView.text = if (selected) "✓ $label" else label
        preview.removeAllViews()
        when (mode) {
            AppearanceMode.LIGHT -> preview.addView(
                previewHalf(LIGHT_CARD, DARK_LINE),
                FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
            )
            AppearanceMode.DARK -> preview.addView(
                previewHalf(DARK_CARD, LIGHT_LINE),
                FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
            )
            else -> preview.addView(
                LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    addView(previewHalf(LIGHT_CARD, DARK_LINE), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
                    addView(previewHalf(DARK_CARD, LIGHT_LINE), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
                },
                FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
            )
        }
        contentDescription = if (selected) context.getString(R.string.home_camera_selected, label) else context.getString(R.string.home_camera_not_selected, label)
        refresh()
    }

    /** One half of a preview card: a solid card colour with three tiny
     * text lines, like lines of text on a miniature page. */
    private fun previewHalf(cardColor: Int, lineColor: Int): LinearLayout = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(cardColor)
        // Varied line lengths read as text; the end margin sets each
        // line's length so the lines scale with the card width.
        listOf(16, 30, 22).forEach { endMarginDp ->
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(lineColor)
                    cornerRadius = context.dp(2).toFloat()
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(3)).apply {
                marginStart = context.dp(8)
                marginEnd = context.dp(endMarginDp)
                topMargin = context.dp(3)
                bottomMargin = context.dp(3)
            })
        }
    }

    fun refresh() {
        val selected = isSelected
        val focused = isFocused
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(
                when {
                    focused || selected -> NativeTheme.palette.focusPlate // aerial white plate
                    else -> NativeTheme.palette.glassFill // theme-aware glass Fill, translucent glass
                },
            )
            cornerRadius = context.dp(12).toFloat()
            // Build 28: no orange ring. The plate's hairline keeps it
            // distinct on a light-grey wallpaper-OFF canvas (build 36:
            // the hairline is stronger when the plate is pure white —
            // see nativeFocusPlateBackground; this tile keeps the 20%
            // hairline, its checkmark + label flip are the second leg).
            if (focused || selected) setStroke(context.dp(1), 0x33000000)
        }
        labelView.setTextColor(if (focused || selected) NativeTheme.palette.onFocus else NativeTheme.palette.glassText)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.RadioButton"
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = isSelected
    }

    private companion object {
        // Plain vals, not const: these literals exceed Int.MAX_VALUE, so
        // .toInt() is needed and const initialisers cannot call it.
        val LIGHT_CARD = 0xFFF2F4F7.toInt()
        val DARK_CARD = 0xFF101319.toInt()
        val LIGHT_LINE = 0xFFF7F8FC.toInt()
        val DARK_LINE = 0xFF17202A.toInt()
    }
}
