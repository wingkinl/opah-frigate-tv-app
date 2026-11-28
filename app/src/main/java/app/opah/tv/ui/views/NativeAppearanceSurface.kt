package app.opah.tv.ui.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.GridLayout
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import app.opah.tv.R
import app.opah.tv.data.model.AppearanceMode
import app.opah.tv.data.model.WallpaperMode
import app.opah.tv.data.model.CustomThemeColors
import app.opah.tv.data.model.HslColor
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

private data class ThemePreset(
    val name: String,
    val colors: CustomThemeColors,
)

@SuppressLint("ViewConstructor")
internal class NativeAppearanceSurface(
    private val activity: ComponentActivity,
    initialState: NativeAppearanceUiState,
    private val onMode: (AppearanceMode) -> Unit,
    private val onColors: (CustomThemeColors) -> Unit,
    private val onReducedMotion: (Boolean) -> Unit,
    private val onHighContrast: (Boolean) -> Unit,
    private val onSubtleRoundedCorners: (Boolean) -> Unit,
    private val onFocused: (String, View) -> Unit,
    private val onReducedTransparency: (Boolean) -> Unit = {},
    private val onWallpaper: (WallpaperMode) -> Unit = {},
) : LinearLayout(activity) {
    private val labels = mutableListOf<TextView>()
    private val preview = NativeThemePreviewView(activity)
    private val modeChoices = linkedMapOf<AppearanceMode, NativeThemeSwatchView>()
    private val wallpaperChoices = linkedMapOf<WallpaperMode, NativeWallpaperChoiceView>()
    private val presetChoices = linkedMapOf<String, NativeThemeSwatchView>()
    private val accentHue = track("accent-hue") { direction -> adjustAccentHue(direction) }
    private val accentStrength = track("accent-strength") { direction -> adjustAccentStrength(direction) }
    private val accentBrightness = track("accent-brightness") { direction -> adjustAccentBrightness(direction) }
    private val backgroundHue = track("background-hue") { direction -> adjustBackgroundHue(direction) }
    private val backgroundStrength = track("background-strength") { direction -> adjustBackgroundStrength(direction) }
    private val backgroundBrightness = track("background-brightness") { direction -> adjustBackgroundBrightness(direction) }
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
    private val customPanel = LinearLayout(activity).apply { orientation = VERTICAL }
    private val editor = ScrollView(activity).apply {
        isFocusable = false
        clipToPadding = true
        clipChildren = true
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    private val presets = listOf(
        ThemePreset("Coral", CustomThemeColors(0xFFFF7048.toInt(), 0xFF07111F.toInt())),
        ThemePreset("Ocean", CustomThemeColors(0xFF53B7FF.toInt(), 0xFF071522.toInt())),
        ThemePreset("Forest", CustomThemeColors(0xFF65D68A.toInt(), 0xFF08170F.toInt())),
        ThemePreset("Plum", CustomThemeColors(0xFFD29BFF.toInt(), 0xFF180D20.toInt())),
        ThemePreset("Sunset", CustomThemeColors(0xFFFFB454.toInt(), 0xFF211108.toInt())),
        ThemePreset("Slate", CustomThemeColors(0xFF7DD8D2.toInt(), 0xFF11171A.toInt())),
    )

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
            AppearanceMode.entries.forEach { mode ->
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
        content.addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, activity.dp(116)).apply {
            topMargin = activity.dp(8)
            bottomMargin = activity.dp(8)
        })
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
        customPanel.addView(label(activity.getString(R.string.native_appearance_custom_palette), 16f, bold = true).apply {
            setPadding(0, activity.dp(10), 0, activity.dp(6))
        })
        customPanel.addView(GridLayout(activity).apply {
            columnCount = 3
            presets.forEachIndexed { index, preset ->
                val swatch = NativeThemeSwatchView(activity).apply {
                    tag = "appearance:preset:" + preset.name.lowercase()
                    isFocusable = true
                    isClickable = true
                    contentDescription = activity.getString(R.string.native_appearance_preset_palette, presetLabel(preset.name))
                    setOnClickListener { onColors(ThemeColorPolicy.sanitize(preset.colors)) }
                    onFocusChangeListener = focusListener(tag as String)
                }
                presetChoices[preset.name] = swatch
                addView(swatch, GridLayout.LayoutParams(GridLayout.spec(index / 3), GridLayout.spec(index % 3, 1f)).apply {
                    width = 0
                    height = LayoutParams.WRAP_CONTENT
                    setMargins(0, 0, activity.dp(5), activity.dp(5))
                })
            }
        })
        customPanel.addView(label(activity.getString(R.string.native_appearance_fine_tune_colors), 16f, bold = true).apply {
            setPadding(0, activity.dp(8), 0, activity.dp(5))
        })
        listOf(accentHue, accentStrength, accentBrightness, backgroundHue, backgroundStrength, backgroundBrightness).forEach {
            customPanel.addView(it)
        }
        content.addView(customPanel)
        editor.addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(editor, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        update(initialState)
    }

    fun update(next: NativeAppearanceUiState) {
        state = next.copy(colors = ThemeColorPolicy.sanitize(next.colors))
        val colors = state.colors
        val customAccent = colors.accentArgb
        val customBackground = colors.backgroundArgb
        modeChoices.forEach { (mode, view) ->
            val sample = modeSample(mode, colors)
            view.show(modeLabel(mode), sample.backgroundArgb, sample.accentArgb, state.mode == mode)
        }
        wallpaperChoices.forEach { (mode, view) ->
            view.show(wallpaperLabel(mode), wallpaperThumbRes(mode), state.wallpaperMode == mode)
        }
        presets.forEach { preset ->
            val safe = ThemeColorPolicy.sanitize(preset.colors)
            presetChoices[preset.name]?.show(
                presetLabel(preset.name),
                safe.backgroundArgb,
                safe.accentArgb,
                state.mode == AppearanceMode.CUSTOM && colors == safe,
            )
        }
        preview.show(NativeTheme.palette.focus, NativeTheme.palette.background)
        val accent = ThemeColorPolicy.toHsl(customAccent)
        val background = ThemeColorPolicy.toHsl(customBackground)
        accentHue.show(activity.getString(R.string.native_appearance_accent_hue), "${accent.hue}°", hueColors(), accent.hue / 30, NativeAdjustmentRange(0f, 359f, accent.hue.toFloat(), wraps = true))
        accentStrength.show(activity.getString(R.string.native_appearance_accent_strength), "${accent.saturation}%", saturationColors(accent), accent.saturation / 10, NativeAdjustmentRange(0f, 100f, accent.saturation.toFloat()))
        accentBrightness.show(activity.getString(R.string.native_accent_brightness), "${accent.lightness}%", lightnessColors(accent), accent.lightness / 10, lightnessRange(accent.lightness))
        backgroundHue.show(activity.getString(R.string.native_appearance_background_hue), "${background.hue}°", hueColors(lightness = 28), background.hue / 30, NativeAdjustmentRange(0f, 359f, background.hue.toFloat(), wraps = true))
        backgroundStrength.show(
            activity.getString(R.string.native_appearance_background_strength),
            "${background.saturation}%",
            saturationColors(background),
            background.saturation / 10,
            NativeAdjustmentRange(0f, 100f, background.saturation.toFloat()),
        )
        backgroundBrightness.show(
            activity.getString(R.string.native_background_brightness),
            "${background.lightness}%",
            lightnessColors(background),
            background.lightness / 10,
            lightnessRange(background.lightness),
        )
        reduceMotion.text = activity.getString(R.string.native_reduce_motion_state, activity.getString(if (state.reducedMotion) R.string.native_state_on else R.string.native_state_off))
        reduceMotion.isSelected = state.reducedMotion
        highContrast.text = activity.getString(R.string.native_high_contrast_state, activity.getString(if (state.highContrast) R.string.native_state_on else R.string.native_state_off))
        highContrast.isSelected = state.highContrast
        subtleCorners.text = activity.getString(R.string.native_extra_rounding_state, activity.getString(if (state.subtleRoundedCorners) R.string.native_state_on else R.string.native_state_off))
        subtleCorners.isSelected = state.subtleRoundedCorners
        reduceTransparency.text = activity.getString(R.string.native_reduce_transparency_state, activity.getString(if (state.reducedTransparency) R.string.native_state_on else R.string.native_state_off))
        reduceTransparency.isSelected = state.reducedTransparency
        customPanel.isVisible = state.mode == AppearanceMode.CUSTOM
        refreshTheme()
    }

    fun refreshTheme() {
        labels.forEach { it.setTextColor(NativeTheme.palette.glassText) }
        listOf(reduceMotion, highContrast, reduceTransparency, subtleCorners).forEach {
            it.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
            it.background = activity.nativeFlatFocusableBackground()
            it.contentDescription = it.text.toString().replace("   ", ", ")
        }
        modeChoices.values.forEach { it.refreshTheme() }
        presetChoices.values.forEach { it.refreshTheme() }
        wallpaperChoices.values.forEach { it.refreshChoice() }
        listOf(accentHue, accentStrength, accentBrightness, backgroundHue, backgroundStrength, backgroundBrightness).forEach {
            it.refreshTheme()
        }
        preview.show(NativeTheme.palette.focus, NativeTheme.palette.background)
    }

    fun capturePosition() = NativeAppearancePosition(findFocus()?.tag as? String, editor.scrollY)

    private fun lightnessRange(value: Int) = NativeAdjustmentRange(minOf(5, value).toFloat(), maxOf(95, value).toFloat(), value.toFloat())

    fun restorePosition(position: NativeAppearancePosition) {
        editor.post {
            position.focusedKey?.let { findViewWithTag<View>(it) }
                ?.takeIf { it.isShown && it.isFocusable && it.isEnabled }?.requestFocus()
            editor.scrollTo(0, position.scrollY.coerceAtLeast(0))
        }
    }

    private fun adjustAccentHue(direction: Int) = onColors(
        state.colors.copy(accentArgb = ThemeColorPolicy.adjustHue(state.colors.accentArgb, direction * 10)),
    )

    private fun adjustAccentStrength(direction: Int) = onColors(
        state.colors.copy(accentArgb = ThemeColorPolicy.adjustSaturation(state.colors.accentArgb, direction * 5)),
    )

    private fun adjustAccentBrightness(direction: Int) = onColors(
        state.colors.copy(accentArgb = ThemeColorPolicy.adjustLightness(state.colors.accentArgb, direction * 5)),
    )

    private fun adjustBackgroundHue(direction: Int) = onColors(
        state.colors.copy(backgroundArgb = ThemeColorPolicy.adjustHue(state.colors.backgroundArgb, direction * 10)),
    )

    private fun adjustBackgroundStrength(direction: Int) = onColors(
        state.colors.copy(backgroundArgb = ThemeColorPolicy.adjustSaturation(state.colors.backgroundArgb, direction * 5)),
    )

    private fun adjustBackgroundBrightness(direction: Int) = onColors(
        state.colors.copy(backgroundArgb = ThemeColorPolicy.adjustLightness(state.colors.backgroundArgb, direction * 3)),
    )

    private fun track(tagKey: String, onAdjust: (Int) -> Unit) = NativeColorTrackView(activity).apply {
        tag = "appearance:track:$tagKey"
        setAdjustmentListener(onAdjust)
        onFocusChangeListener = focusListener(tag as String)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(5) }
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
        background = activity.nativeFlatFocusableBackground()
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

    /** Preset names are display labels; the map keys and view tags stay English. */
    private fun presetLabel(name: String): String = when (name) {
        "Coral" -> activity.getString(R.string.native_coral)
        "Ocean" -> activity.getString(R.string.native_ocean)
        "Forest" -> activity.getString(R.string.native_forest)
        "Plum" -> activity.getString(R.string.native_plum)
        "Sunset" -> activity.getString(R.string.native_sunset)
        "Slate" -> activity.getString(R.string.native_slate)
        else -> name
    }

    private fun modeSample(mode: AppearanceMode, custom: CustomThemeColors): CustomThemeColors = when (mode) {
        AppearanceMode.SYSTEM -> if (
            resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        ) CustomThemeColors(0xFFFF7048.toInt(), 0xFF101319.toInt()) else CustomThemeColors(0xFFD94B25.toInt(), 0xFFF2F4F7.toInt())
        AppearanceMode.DARK -> CustomThemeColors(0xFFFF7048.toInt(), 0xFF101319.toInt())
        AppearanceMode.LIGHT -> CustomThemeColors(0xFFD94B25.toInt(), 0xFFF2F4F7.toInt())
        AppearanceMode.CUSTOM -> custom
    }

    private fun hueColors(lightness: Int = 55): IntArray = IntArray(12) { index ->
        ThemeColorPolicy.hslToArgb(HslColor(index * 30, 82, lightness))
    }

    private fun saturationColors(base: HslColor): IntArray = IntArray(11) { index ->
        ThemeColorPolicy.hslToArgb(base.copy(saturation = index * 10))
    }

    private fun lightnessColors(base: HslColor): IntArray = IntArray(11) { index ->
        ThemeColorPolicy.hslToArgb(base.copy(lightness = (index * 9 + 5).coerceAtMost(95)))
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

private class NativeColorTrackView(context: Context) : LinearLayout(context) {
    private val labelView = TextView(context).apply {
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        // Build 28: the track is a white plate when focused, so its labels
        // must turn dark with it (stateful colours follow the track's
        // focus via duplicateParentState).
        isDuplicateParentStateEnabled = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val valueView = TextView(context).apply {
        textSize = 13f
        isDuplicateParentStateEnabled = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val ramp = NativeColorRampView(context)
    private var onAdjust: (Int) -> Unit = {}
    private var fraction = 0f
    private var adjustmentRange = NativeAdjustmentRange(0f, 1f, 0f)

    init {
        orientation = VERTICAL
        isFocusable = true
        isClickable = true
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        setPadding(context.dp(12), context.dp(9), context.dp(12), context.dp(10))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(labelView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(valueView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(10) })
        })
        addView(ramp, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(14)).apply { topMargin = context.dp(7) })
        setOnClickListener { onAdjust(1) }
        refreshTheme()
    }

    fun setAdjustmentListener(listener: (Int) -> Unit) { onAdjust = listener }

    fun show(label: String, value: String, colors: IntArray, selectedIndex: Int, range: NativeAdjustmentRange) {
        adjustmentRange = range
        labelView.text = label
        valueView.text = value
        fraction = if (colors.size > 1) selectedIndex.coerceIn(colors.indices).toFloat() / (colors.size - 1) else 0f
        ramp.show(colors, fraction)
        contentDescription = context.getString(R.string.native_appearance_track_desc, label, value)
    }

    fun refreshTheme() {
        background = context.nativeFlatFocusableBackground()
        labelView.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
        valueView.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassSecondaryText))
        ramp.invalidate()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT -> { onAdjust(-1); true }
        KeyEvent.KEYCODE_DPAD_RIGHT -> { onAdjust(1); true }
        else -> super.onKeyDown(keyCode, event)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, adjustmentRange.minimum, adjustmentRange.maximum, adjustmentRange.current)
        if (isEnabled && adjustmentRange.canAdjust(1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (isEnabled && adjustmentRange.canAdjust(-1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> adjustAccessibly(1)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> adjustAccessibly(-1)
        else -> super.performAccessibilityAction(action, arguments)
    }

    private fun adjustAccessibly(direction: Int): Boolean {
        if (!isEnabled || !adjustmentRange.canAdjust(direction)) return false
        onAdjust(direction)
        return true
    }
}

private class NativeColorRampView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var colors = intArrayOf(NativeTheme.palette.focus)
    private var fraction = 0f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun show(colors: IntArray, fraction: Float) {
        this.colors = colors
        this.fraction = fraction
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val inset = context.dp(4).toFloat()
        val available = (width - inset * 2).coerceAtLeast(0f)
        colors.forEachIndexed { index, color ->
            paint.color = color
            canvas.drawRect(inset + available * index / colors.size, height * 0.25f, inset + available * (index + 1) / colors.size, height * 0.75f, paint)
        }
        paint.color = NativeTheme.palette.text
        canvas.drawCircle(inset + fraction * available, height / 2f, height * 0.4f, paint)
        paint.color = NativeTheme.palette.background
        canvas.drawCircle(inset + fraction * available, height / 2f, height * 0.18f, paint)
    }
}
