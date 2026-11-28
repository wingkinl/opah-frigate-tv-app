package app.opah.tv.ui.views

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import app.opah.tv.data.model.AppSettings
import app.opah.tv.data.model.AppearanceMode
import app.opah.tv.data.model.WallpaperMode
import kotlin.math.roundToInt

internal data class NativePalette(
    val background: Int,
    val panel: Int,
    val panelSelected: Int,
    val focus: Int,
    val text: Int,
    val secondaryText: Int,
    val divider: Int,
    val activityBadge: Int,
    val activityBadgeText: Int,
    /**
     * Text colours for labels on translucent glass (aerial Fill / FillStrong)
     * and on bare wallpaper. Near-white while a wallpaper is shown: dark
     * palette text measures ~1:1 on the 18–32% grey glass. With the wallpaper
     * OFF the canvas is the opaque palette background (light in Light mode),
     * so these fall back to [text] / [secondaryText] — see [NativeTheme.snapshot].
     * Defaults keep every palette construction working; snapshot() always
     * resolves them explicitly.
     */
    val glassText: Int = text,
    val glassSecondaryText: Int = secondaryText,
    /**
     * Build 28 aerial focus language. A FOCUSED item is a near-white plate
     * with near-black text — no coloured ring. [focusPlate] is the plate
     * fill; [onFocus] is the text/icon colour on it. Both are resolved in
     * [NativeTheme.snapshot]: on a white wallpaper-OFF canvas a near-white
     * plate would blend in, so the plate drops to a light grey
     * (0xFFE9E9EC) there, with a hairline border and the focus-motion lift
     * keeping it distinct (see [nativeFocusPlateBackground]).
     *
     * A SELECTED-but-unfocused item (e.g. the settings category whose
     * detail pane holds focus) is [selectedFill] (aerial FillStrong, 32%
     * grey) with [selectedText]. [selectedText] deliberately follows the
     * same gate as [glassText]: near-white over a wallpaper, palette text
     * over the white wallpaper-OFF canvas — white text on FillStrong over
     * white would measure ~1.3:1 and be unreadable.
     */
    val focusPlate: Int = 0xFFF5F5F7.toInt(),
    val onFocus: Int = 0xFF1D1D1F.toInt(),
    val selectedFill: Int = 0x52787880,
    val selectedText: Int = glassText,
)

/** Immutable appearance for surfaces that can be shown while the foreground UI is absent. */
internal data class NativeThemeSnapshot(
    val palette: NativePalette,
    val subtleRoundedCorners: Boolean,
    val reducedMotion: Boolean,
    val reducedTransparency: Boolean,
    val highContrast: Boolean,
)

internal object NativeTheme {
    var palette: NativePalette = darkPalette()
        private set
    var subtleRoundedCorners: Boolean = false
        private set
    var reducedMotion: Boolean = false
        private set
    var reducedTransparency: Boolean = false
        private set
    var highContrast: Boolean = false
        private set

    fun snapshot(context: Context, settings: AppSettings): NativeThemeSnapshot {
        val next = when (settings.appearanceMode) {
            AppearanceMode.SYSTEM -> if (
                context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            ) darkPalette() else lightPalette()
            AppearanceMode.DARK -> darkPalette()
            AppearanceMode.LIGHT -> lightPalette()
            AppearanceMode.CUSTOM -> customPalette(
                background = settings.customThemeColors.backgroundArgb,
                accent = settings.customThemeColors.accentArgb,
            )
        }.let { palette ->
            if (settings.highContrast) palette.copy(
                text = readableForeground(palette.background, palette.panel, palette.panelSelected),
                secondaryText = readableForeground(palette.background, palette.panel, palette.panelSelected),
                divider = blend(palette.divider, palette.text, 0.35f),
            ) else palette
        }.let { palette ->
            // Glass text gate (wallpaper-OFF trap): labels on the translucent
            // frosted panels and on bare wallpaper read in near-white, but
            // with the wallpaper OFF the canvas is the opaque palette
            // background — light in Light mode — where near-white would fail
            // exactly the way dark text fails on glass. So the glass tokens
            // resolve to the palette text colours when there is no wallpaper
            // underneath. Custom palettes are covered the same way: their
            // text is derived from the background luminance.
            val glassOn = settings.wallpaperMode != WallpaperMode.OFF
            palette.copy(
                glassText = if (glassOn) 0xFFF7F8FC.toInt() else palette.text,
                glassSecondaryText = if (glassOn) 0xB3F7F8FC.toInt() else palette.secondaryText,
                // Focus plate on a white canvas: a near-white plate on white
                // blends in, so use a light grey plate there (Dark mode keeps
                // the near-white plate — it stands out on the dark canvas).
                // The plate's hairline + focus-motion lift are the second and
                // third legs of the same guarantee; see
                // nativeFocusPlateBackground().
                focusPlate = if (
                    !glassOn && ColorUtils.calculateLuminance(palette.background) > 0.5
                ) 0xFFE9E9EC.toInt() else 0xFFF5F5F7.toInt(),
                onFocus = 0xFF1D1D1F.toInt(),
                selectedFill = 0x52787880,
                // Selected text follows the glass gate for the same reason
                // glass text does: FillStrong over a white canvas is a light
                // grey, where white text would be unreadable.
                selectedText = if (glassOn) 0xFFF7F8FC.toInt() else palette.text,
            )
        }
        return NativeThemeSnapshot(
            next, settings.subtleRoundedCorners, settings.reducedMotion,
            settings.reducedTransparency, settings.highContrast,
        )
    }

    fun update(context: Context, settings: AppSettings): Boolean {
        val next = snapshot(context, settings).palette
        val changed = next != palette || subtleRoundedCorners != settings.subtleRoundedCorners ||
            reducedMotion != settings.reducedMotion || reducedTransparency != settings.reducedTransparency ||
            highContrast != settings.highContrast
        palette = next
        subtleRoundedCorners = settings.subtleRoundedCorners
        reducedMotion = settings.reducedMotion
        reducedTransparency = settings.reducedTransparency
        highContrast = settings.highContrast
        return changed
    }

    private fun darkPalette() = NativePalette(
        background = 0xFF0A0E14.toInt(),
        panel = 0xFF12161F.toInt(),
        panelSelected = 0xFF222B3B.toInt(),
        focus = 0xFFFF7048.toInt(),
        text = 0xFFF7F8FC.toInt(),
        secondaryText = 0xFFBFC8D6.toInt(),
        divider = 0xFF424D5F.toInt(),
        activityBadge = 0xFF57D5FF.toInt(),
        activityBadgeText = 0xFF06131C.toInt(),
    )

    private fun lightPalette() = NativePalette(
        // Build 28: wallpaper OFF is an overall WHITE canvas, not the old
        // light grey-blue (#E8EDF3). The canvas gradient
        // (nativeCanvasBackground) blends this with the white panel, so the
        // OFF background reads as white / near-white. Dark mode keeps its
        // dark canvas — the white request is about the light look.
        background = Color.WHITE,
        panel = Color.WHITE,
        panelSelected = 0xFFD6E0ED.toInt(),
        focus = 0xFFD94B25.toInt(),
        text = 0xFF17202A.toInt(),
        secondaryText = 0xFF4C5968.toInt(),
        divider = 0xFFC7D0DA.toInt(),
        activityBadge = 0xFF007A9E.toInt(),
        activityBadgeText = Color.WHITE,
    )

    private fun customPalette(background: Int, accent: Int): NativePalette {
        val base = opaque(background)
        val text = readableForeground(base)
        val dark = text == Color.WHITE
        // Keep the stored colors intact; derive readable surfaces and foregrounds from them.
        fun readableSurface(candidate: Int): Int {
            var result = candidate
            repeat(12) {
                if (ColorUtils.calculateContrast(text, result) >= 4.5) return result
                result = blend(result, if (dark) Color.BLACK else Color.WHITE, 0.08f)
            }
            return result
        }
        val panel = readableSurface(blend(base, if (dark) Color.WHITE else Color.BLACK, if (dark) 0.07f else 0.045f))
        val selected = readableSurface(blend(panel, opaque(accent), if (dark) 0.18f else 0.12f))
        var secondary = blend(text, base, 0.28f)
        repeat(8) {
            if (listOf(base, panel, selected).any { ColorUtils.calculateContrast(secondary, it) < 4.5 }) {
                secondary = blend(secondary, text, 0.3f)
            }
        }
        if (listOf(base, panel, selected).any { ColorUtils.calculateContrast(secondary, it) < 4.5 }) secondary = text
        val cyan = if (dark) 0xFF57D5FF.toInt() else 0xFF007A9E.toInt()
        val amber = if (dark) 0xFFFFC857.toInt() else 0xFF9A5B00.toInt()
        val activityBadge = if (colorDistance(accent, cyan) < 150) amber else cyan
        return NativePalette(
            background = base,
            panel = panel,
            panelSelected = selected,
            focus = opaque(accent),
            text = text,
            secondaryText = secondary,
            divider = blend(panel, text, if (dark) 0.18f else 0.15f),
            activityBadge = activityBadge,
            activityBadgeText = if (isDark(activityBadge)) Color.WHITE else 0xFF06131C.toInt(),
        )
    }

    private fun opaque(color: Int): Int = color or 0xFF000000.toInt()

    private fun readableForeground(vararg surfaces: Int): Int = listOf(Color.WHITE, Color.BLACK)
        .maxBy { text -> surfaces.minOf { ColorUtils.calculateContrast(text, opaque(it)) } }

    private fun isDark(color: Int): Boolean {
        val luminance = (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) / 255.0
        return luminance < 0.52
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        fun channel(first: Int, second: Int) = (first + (second - first) * amount).roundToInt().coerceIn(0, 255)
        return Color.rgb(
            channel(Color.red(from), Color.red(to)),
            channel(Color.green(from), Color.green(to)),
            channel(Color.blue(from), Color.blue(to)),
        )
    }

    private fun colorDistance(first: Int, second: Int): Int =
        kotlin.math.abs(Color.red(first) - Color.red(second)) +
            kotlin.math.abs(Color.green(first) - Color.green(second)) +
            kotlin.math.abs(Color.blue(first) - Color.blue(second))
}

/** Build 28 aerial focus language (replaces the stage-1 orange ring).
 *
 * Focused = [NativePalette.focusPlate] (near-white, light grey on a white
 * wallpaper-OFF canvas) with [NativePalette.onFocus] (near-black) text and
 * icons. Selected-but-unfocused = [NativePalette.selectedFill] (aerial
 * FillStrong, 32% grey) with [NativePalette.selectedText]. Pressed is
 * FillStrong, resting is transparent. Focused always wins over selected:
 * the focused state is added before the selected state.
 *
 * The background alone is not enough: near-white label text on a white
 * plate is unreadable, so every focusable view must also flip its labels
 * to [NativePalette.onFocus] while focused. Use the stateful lists below —
 * [nativeFocusAwareTextColors] for text, [nativeFocusAwareTintList] for
 * icon tints — so the flip follows the view's own focused state (or its
 * parent's, via `isDuplicateParentStateEnabled = true` on labels inside a focusable
 * container) with no listener code. Labels that are NOT flipped keep the
 * resting colour and will be unreadable on the plate.
 */
internal fun Context.nativeFocusPlateBackground(): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(NativeTheme.palette.focusPlate)
    cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
    // Hairline so the plate stays distinct on a white canvas, where the
    // near-white plate alone would blend in; the focus-motion lift
    // (applyNativeFocusMotion) adds a shadow as well.
    setStroke(dp(1), 0x33000000)
}

/**
 * Static background for a selected-but-unfocused item — the state the
 * zone-navigation work needs for a settings category while focus sits in
 * its detail pane. Pair it with [NativePalette.selectedText] labels.
 * Prefer the stateful focusable backgrounds below when the item can also
 * take focus; they already use this fill for their selected state.
 */
internal fun Context.nativeSelectedUnfocusedBackground(): GradientDrawable =
    nativeUiShape(NativeTheme.palette.selectedFill)

/**
 * Stateful text colours for a label on a focusable surface: [unfocused]
 * at rest (and while selected-but-unfocused), [NativePalette.onFocus] on
 * the white focus plate. Set once — the colour follows the view's focused
 * state, or its parent's when the label sets `isDuplicateParentStateEnabled = true`.
 */
internal fun nativeFocusAwareTextColors(unfocused: Int): ColorStateList = ColorStateList(
    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
    intArrayOf(NativeTheme.palette.onFocus, unfocused),
)

/** Same stateful colours for an icon tint (compound drawables via
 * `compoundDrawableTintList`, ImageViews via `imageTintList`). */
internal fun nativeFocusAwareTintList(unfocused: Int): ColorStateList =
    nativeFocusAwareTextColors(unfocused)

internal fun Context.nativeFlatFocusableBackground(): StateListDrawable = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_pressed), nativeUiShape(NativeTheme.palette.selectedFill))
    addState(
        intArrayOf(android.R.attr.state_focused),
        nativeFocusPlateBackground(),
    )
    addState(
        intArrayOf(android.R.attr.state_selected),
        nativeUiShape(NativeTheme.palette.selectedFill),
    )
    addState(intArrayOf(), nativeUiShape(Color.TRANSPARENT))
}

/**
 * A clearly bounded field treatment for TV text entry. The resting outline
 * keeps the field recognizable without bringing large rounded cards back.
 */
internal fun Context.nativeFlatFieldBackground(): StateListDrawable = StateListDrawable().apply {
    addState(
        intArrayOf(android.R.attr.state_focused),
        nativeUiShape(NativeTheme.palette.panelSelected).also {
            it.setStroke(dp(3), NativeTheme.palette.text)
        },
    )
    addState(
        intArrayOf(),
        nativeUiShape(blendForReading(NativeTheme.palette.panel, NativeTheme.palette.background)).also {
            it.setStroke(dp(1), NativeTheme.palette.divider)
        },
    )
}

internal fun Context.nativeFlatReadingBackground(): StateListDrawable = StateListDrawable().apply {
    addState(
        intArrayOf(android.R.attr.state_focused),
        nativeUiShape(blendForReading(NativeTheme.palette.panel, NativeTheme.palette.background)).also {
            it.setStroke(dp(2), NativeTheme.palette.text)
        },
    )
    addState(
        intArrayOf(),
        nativeUiShape(blendForReading(NativeTheme.palette.panel, NativeTheme.palette.background)).also {
            it.setStroke(dp(1), NativeTheme.palette.divider)
        },
    )
}

internal fun Context.nativeFlatScrollRegionBackground(): StateListDrawable = StateListDrawable().apply {
    addState(
        intArrayOf(android.R.attr.state_focused),
        nativeUiShape(Color.TRANSPARENT).also {
            it.setStroke(dp(2), NativeTheme.palette.text)
        },
    )
    addState(intArrayOf(), nativeUiShape(Color.TRANSPARENT))
}

internal fun Context.nativeUiShape(fillColor: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(fillColor)
    cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
}

/** Tint and highlights provide depth without copying decoded video into the UI renderer. */
internal fun Context.nativeGlassPanelBackground(strong: Boolean = false): Drawable {
    return nativeGlassPanelBackground(
        NativeThemeSnapshot(
            NativeTheme.palette, NativeTheme.subtleRoundedCorners, NativeTheme.reducedMotion,
            NativeTheme.reducedTransparency, NativeTheme.highContrast,
        ),
        strong,
    )
}

internal fun Context.nativeGlassPanelBackground(theme: NativeThemeSnapshot, strong: Boolean = false): Drawable {
    val palette = theme.palette
    val opaque = strong || theme.reducedTransparency || theme.highContrast
    if (opaque) {
        // Opaque palette gradient — unchanged. This is what keeps every dialog
        // readable: light-mode dark text on the opaque white panel is 13.67:1.
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                ColorUtils.blendARGB(palette.panel, palette.text, 0.08f),
                palette.panel,
                ColorUtils.blendARGB(palette.panel, palette.background, 0.18f),
            ),
        ).apply {
            cornerRadius = dp(if (theme.subtleRoundedCorners) 24 else 20).toFloat()
            setStroke(dp(1), ColorUtils.setAlphaComponent(palette.text, if (theme.highContrast) 160 else 42))
        }
    }
    // Translucent (non-strong): aerial Fill top/mid, FillStrong bottom, with a
    // 10%-white hairline — palette-independent, so the panel is the same light
    // frosted glass in every appearance mode. Text on it uses palette.glassText.
    return GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(0x2E787880, 0x2E787880, 0x52787880),
    ).apply {
        cornerRadius = dp(if (theme.subtleRoundedCorners) 24 else 20).toFloat()
        setStroke(dp(1), 0x1AFFFFFF)
    }
}

internal fun Context.nativeGlassOverlayBackground(): Drawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(
        if (NativeTheme.reducedTransparency || NativeTheme.highContrast) 0xFF202733.toInt() else 0x2E787880,
        if (NativeTheme.reducedTransparency || NativeTheme.highContrast) 0xFF141C27.toInt() else 0x52787880,
    ),
).apply {
    cornerRadius = dp(16).toFloat()
    setStroke(dp(1), 0x1AFFFFFF)
}

/**
 * Liquid-glass chrome for the player bottom bar and the event rail, and for
 * the Settings panels: a very translucent light fill, a thin 10%-white
 * hairline and a large radius — no white highlight on top. True backdrop blur
 * is unavailable on API 30 (the Shield runs Android 11), so the glass look
 * comes from translucency + border, not real blur.
 *
 * Aerial/Apple direction (verified in aerial-tv): panels stay LIGHT and very
 * transparent — Fill 18% grey top/mid, FillStrong 32% grey at the bottom —
 * and readability comes from DIMMING THE WALLPAPER underneath (see
 * native_wallpaper_dim.xml), not from darkening the panels. Build 26 used a
 * ~55%/65% dark fill; the user rejected the overall-dark UI, and dark palette
 * text on dark glass measured ~1:1. Text on this glass uses
 * palette.glassText (near-white while a wallpaper is shown). Reduced
 * transparency / high contrast make it fully opaque, like
 * nativeGlassPanelBackground — build 24 ignored those flags here.
 */
internal fun Context.nativeLiquidGlassBackground(): Drawable {
    if (NativeTheme.reducedTransparency || NativeTheme.highContrast) {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFF202733.toInt(), 0xFF141C27.toInt()),
        ).apply {
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), 0x40FFFFFF)
        }
    }
    return GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(
            0x2E787880, // top: aerial Fill, 18% grey
            0x2E787880, // mid: aerial Fill, 18% grey
            0x52787880, // bottom: aerial FillStrong, 32% grey
        ),
    ).apply {
        cornerRadius = dp(24).toFloat()
        setStroke(dp(1), 0x1AFFFFFF)
    }
}

/**
 * The nav rail's background: palette-independent light frosted glass, the
 * same as the panels (aerial Fill top/mid, FillStrong bottom, 10%-white
 * hairline). It must NOT follow the palette: in the light palette panel is
 * Color.WHITE, so nativeGlassPanelBackground() made the whole left bar white
 * whenever Appearance was Light (or System resolving to light) — the white
 * left bar the user reported in build 24. The rail's icons and labels use
 * palette.glassText to match (near-white over a wallpaper, palette text when
 * the wallpaper is Off — see NativeTheme.snapshot).
 *
 * The function name is historical (build 24's rail was ~90% dark glass); the
 * fill is now the light frosted glass. Kept so the single caller
 * (NativeOpahController.styleRoot) does not churn.
 */
internal fun Context.nativeDarkRailBackground(): Drawable = GradientDrawable(
    GradientDrawable.Orientation.TL_BR,
    intArrayOf(0x2E787880, 0x2E787880, 0x52787880),
).apply {
    cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
    setStroke(dp(1), 0x1AFFFFFF)
}

/**
 * Liquid-glass focusable row background for the Settings UI: the translucent
 * liquid-glass fill at rest, the white focus plate when focused, and the
 * FillStrong fill when selected-but-unfocused. Each state gets a fresh
 * drawable so the mutation does not leak between states. (Build 28: the
 * 3dp orange focus ring and the 1dp orange selected stroke are gone.)
 */
internal fun Context.nativeLiquidGlassFocusableBackground(): StateListDrawable = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_pressed), nativeLiquidGlassBackground())
    addState(
        intArrayOf(android.R.attr.state_focused),
        nativeFocusPlateBackground(),
    )
    addState(
        intArrayOf(android.R.attr.state_selected),
        nativeUiShape(NativeTheme.palette.selectedFill),
    )
    addState(intArrayOf(), nativeLiquidGlassBackground())
}

/**
 * Focusable background for image tiles (home camera tiles, rail tiles): a
 * white outline around the whole tile when focused, FillStrong when
 * selected, transparent at rest. A filled focus plate must NOT be used
 * here — the plate shows behind the title below the image as a large white
 * bar (build 29). The tile titles stay near-white on the dimmed wallpaper,
 * as before build 28; the border + focus-motion scale mark focus.
 */
internal fun Context.nativeTileFocusableBackground(): StateListDrawable = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_pressed), nativeUiShape(NativeTheme.palette.selectedFill))
    addState(
        intArrayOf(android.R.attr.state_focused),
        nativeFocusBorderBackground(),
    )
    addState(
        intArrayOf(android.R.attr.state_selected),
        nativeUiShape(NativeTheme.palette.selectedFill),
    )
    addState(intArrayOf(), nativeUiShape(Color.TRANSPARENT))
}

/**
 * White outline around a whole image tile (hero, camera tiles): transparent
 * fill, 3dp white stroke, same corner radius as the other focus shapes.
 * The hero uses this as an overlay view; grid tiles get it from
 * [nativeTileFocusableBackground].
 */
internal fun Context.nativeFocusBorderBackground(): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(Color.TRANSPARENT)
    cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
    setStroke(dp(3), Color.WHITE)
}

/** Bottom scrim for hero tiles: title text stays readable over bright video. */
internal fun Context.nativeHeroScrimBackground(): Drawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(
        Color.TRANSPARENT,
        Color.TRANSPARENT,
        Color.argb(0xB3, 0x00, 0x00, 0x00),
    ),
)

internal fun Context.nativeCanvasBackground(): Drawable = GradientDrawable(
    GradientDrawable.Orientation.TL_BR,
    intArrayOf(
        ColorUtils.blendARGB(NativeTheme.palette.background, NativeTheme.palette.focus, 0.035f),
        NativeTheme.palette.background,
        ColorUtils.blendARGB(NativeTheme.palette.background, NativeTheme.palette.panel, 0.12f),
    ),
)

/** Stage 1 focus motion: a focused surface lifts 1.06x with a soft shadow over 200ms (ease-out). Reduced motion snaps instead. */
internal fun View.applyNativeFocusMotion(focused: Boolean, scale: Float = 1.06f) {
    animate().cancel()
    val targetScale = if (focused && !NativeTheme.reducedMotion) scale else 1f
    val targetLift = if (focused && !NativeTheme.reducedMotion) 10f * resources.displayMetrics.density else 0f
    if (NativeTheme.reducedMotion) {
        scaleX = targetScale
        scaleY = targetScale
        translationZ = targetLift
    } else {
        animate().scaleX(targetScale).scaleY(targetScale).translationZ(targetLift).setDuration(200L)
            .setInterpolator(DecelerateInterpolator()).start()
    }
}

internal fun Context.nativeNavigationIcon(
    iconRes: Int,
    badgeText: String = "",
    centerDot: Boolean = false,
    /** Rail icons sit on the palette-independent frosted rail: callers pass
     * palette.glassText as the tint (near-white over a wallpaper, palette
     * text when the wallpaper is Off). The default is palette text. */
    tint: Int = NativeTheme.palette.text,
): Drawable {
    val icon = requireNotNull(getDrawable(iconRes)).mutate().apply {
        setTint(tint)
    }
    return if (badgeText.isBlank() && !centerDot) {
        icon
    } else {
        NativeNavigationBadgeDrawable(this, icon, badgeText, centerDot)
    }
}

private class NativeNavigationBadgeDrawable(
    context: Context,
    private val icon: Drawable,
    private val badgeText: String,
    private val centerDot: Boolean,
) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val iconSize = (24f * density).toInt()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NativeTheme.palette.activityBadge
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            if (badgeText.length > 2) 7f else 9f,
            context.resources.displayMetrics,
        )
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val textCenterOffset = -(textPaint.fontMetrics.ascent + textPaint.fontMetrics.descent) / 2f
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NativeTheme.palette.activityBadge
    }
    private val dotRadius = 3.5f * density

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val iconLeft = bounds.centerX() - iconSize / 2
        val iconTop = bounds.centerY() - iconSize / 2
        icon.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
    }

    override fun draw(canvas: Canvas) {
        icon.draw(canvas)
        if (badgeText.isNotBlank()) {
            canvas.drawText(
                badgeText,
                bounds.exactCenterX(),
                bounds.exactCenterY() + textCenterOffset,
                textPaint,
            )
        } else if (centerDot) {
            canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), dotRadius, dotPaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        icon.alpha = alpha
        textPaint.alpha = alpha
        dotPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        icon.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in the Android framework")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = iconSize

    override fun getIntrinsicHeight(): Int = iconSize
}

internal fun Context.nativeFlatThumbnailBackground(): GradientDrawable =
    nativeUiShape(0x52787880).also {
        it.setStroke(dp(1), NativeTheme.palette.divider)
    }

internal fun Context.nativeFlatOverlayFocusableBackground(): StateListDrawable =
    StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            nativeFocusPlateBackground(),
        )
        addState(
            intArrayOf(android.R.attr.state_selected),
            nativeUiShape(NativeTheme.palette.selectedFill),
        )
        addState(intArrayOf(), nativeUiShape(if (NativeTheme.reducedTransparency) 0xFF202733.toInt() else 0x2E787880))
    }

internal fun Context.nativeMotionRegionBackground(): StateListDrawable = StateListDrawable().apply {
    addState(
        intArrayOf(android.R.attr.state_focused),
        nativeFocusPlateBackground(),
    )
    addState(
        intArrayOf(android.R.attr.state_selected),
        nativeUiShape(NativeTheme.palette.selectedFill),
    )
    addState(
        intArrayOf(),
        nativeUiShape(0x2E787880).also { it.setStroke(dp(1), 0x66FFFFFF) },
    )
}

private fun blendForReading(first: Int, second: Int): Int = Color.rgb(
    (Color.red(first) * 3 + Color.red(second)) / 4,
    (Color.green(first) * 3 + Color.green(second)) / 4,
    (Color.blue(first) * 3 + Color.blue(second)) / 4,
)
