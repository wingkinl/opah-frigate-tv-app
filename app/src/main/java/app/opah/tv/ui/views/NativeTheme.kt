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
import app.opah.tv.data.model.DevRailStyle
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
     * [NativeTheme.snapshot]: on a light wallpaper-OFF canvas the plate is
     * pure white (0xFFFFFFFF) — the brightest surface on screen, with a
     * stronger hairline (see [nativeFocusPlateBackground]) and the
     * focus-motion lift keeping it distinct from the light-grey canvas
     * (build 36: the old light-grey plate 0xFFE9E9EC measured only 1.03:1
     * against the new 0xFFECECF0 canvas, i.e. invisible; a near-white
     * plate was no better at 1.08:1, so the plate went fully white and
     * the hairline did the edge work). Dark mode keeps the near-white
     * plate — it stands out on the dark canvas.
     *
     * A SELECTED-but-unfocused item (e.g. the settings category whose
     * detail pane holds focus) is [selectedFill] (aerial FillStrong, 32%
     * grey) with [selectedText]. Build 36: on a light wallpaper-OFF
     * canvas the fill is bumped to 45% grey (0x73787880), whose composite
     * over the canvas is ~1.68:1 — clearly darker than the canvas, where
     * the 32% fill's composite was only ~1.43:1. [selectedText]
     * deliberately follows the same gate as [glassText]: near-white over
     * a wallpaper, palette text over the light wallpaper-OFF canvas —
     * white text on FillStrong over white would measure ~1.3:1 and be
     * unreadable.
     *
     * [glassFill] / [glassFillStrong] are the translucent glass fills
     * (aerial Fill 18% / FillStrong 32% grey) used by the glass panels,
     * rail and overlays. Build 36: with a wallpaper ON in Dark mode
     * they resolve to a darker, more opaque fill (0x59141C27 /
     * 0x73141C27, dark navy at 35%/45%) so dark mode is visibly
     * different from light mode over the same wallpaper; light mode
     * keeps the current light frosted glass, and wallpaper-OFF keeps
     * the light fills in both modes (item 2 owns the OFF look).
     */
    val focusPlate: Int = 0xFFF5F5F7.toInt(),
    val onFocus: Int = 0xFF1D1D1F.toInt(),
    val selectedFill: Int = 0x52787880,
    val selectedText: Int = glassText,
    val glassFill: Int = 0x2E787880,
    val glassFillStrong: Int = 0x52787880,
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
            // Build 36: light = background luminance > 0.5 (light canvas
            // 0xFFECECF0 is 0.84, dark canvas 0xFF0A0E14 is 0.00; a custom
            // palette resolves the same way from its own background).
            val lightCanvas = ColorUtils.calculateLuminance(palette.background) > 0.5f
            palette.copy(
                glassText = if (glassOn) 0xFFF7F8FC.toInt() else palette.text,
                glassSecondaryText = if (glassOn) 0xB3F7F8FC.toInt() else palette.secondaryText,
                // Focus plate on a light wallpaper-OFF canvas: pure white
                // (the brightest surface on screen) with the stronger
                // hairline + focus-motion lift as the edge guarantee; see
                // nativeFocusPlateBackground(). Dark mode keeps the
                // near-white plate — it stands out on the dark canvas.
                focusPlate = if (
                    !glassOn && lightCanvas
                ) Color.WHITE else 0xFFF5F5F7.toInt(),
                onFocus = 0xFF1D1D1F.toInt(),
                // Selected fill on a light wallpaper-OFF canvas: 45% grey
                // instead of 32%, so the composite over the light-grey
                // canvas (~1.68:1) is clearly darker than the canvas.
                // Over a wallpaper, and in dark mode, the aerial 32%
                // FillStrong is unchanged.
                selectedFill = if (!glassOn && lightCanvas) 0x73787880 else 0x52787880,
                // Selected text follows the glass gate for the same reason
                // glass text does: FillStrong over a light canvas is a
                // light grey, where white text would be unreadable.
                selectedText = if (glassOn) 0xFFF7F8FC.toInt() else palette.text,
                // Glass fills (build 36): with a wallpaper ON in Dark
                // mode the panels go darker and more opaque, so the theme
                // is visible over the same wallpaper; Light mode keeps
                // the current light frosted glass, and wallpaper-OFF
                // keeps the light fills in both modes.
                glassFill = if (glassOn && !lightCanvas) 0x59141C27 else 0x2E787880,
                glassFillStrong = if (glassOn && !lightCanvas) 0x73141C27 else 0x52787880,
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
        // Build 36: wallpaper OFF is a NEUTRAL light-grey canvas
        // (0xFFECECF0), not white — the user found white too bright with
        // the wallpaper off, and asked for light grey. Neutral, not the
        // build-29 blue-grey #E8EDF3 the user rejected (equal R/G/B
        // channels: EC/EC/F0 is near-neutral, a touch cool only from the
        // F0 blue channel). The panel stays Color.WHITE: the canvas
        // gradient (nativeCanvasBackground) blends background with the
        // panel at 12%, so the canvas reads as one even light-grey
        // surface (panel-vs-canvas 1.04:1), while opaque panels/dialogs
        // stay a touch lighter than the canvas and read as surfaces.
        // Dark mode keeps its dark canvas — the grey request is about
        // the light look.
        background = 0xFFECECF0.toInt(),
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
    // Hairline so the plate stays distinct on a light canvas, where the
    // white plate alone measures only ~1.18:1 against the light-grey
    // canvas (build 36: the plate went fully white on OFF+Light, so the
    // hairline is doubled to 40% black there); the focus-motion lift
    // (applyNativeFocusMotion) adds a shadow as well. On a dark canvas
    // the near-white plate already stands out, so the hairline stays 20%.
    setStroke(dp(1), if (NativeTheme.palette.focusPlate == Color.WHITE) 0x66000000 else 0x33000000)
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
    // Translucent (non-strong): theme-aware glass fills — the light
    // frosted glass in Light mode / wallpaper-OFF, a darker, more opaque
    // navy glass in Dark mode with a wallpaper ON (build 36) — with a
    // 10%-white hairline. Text on it uses palette.glassText.
    return GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(palette.glassFill, palette.glassFill, palette.glassFillStrong),
    ).apply {
        cornerRadius = dp(if (theme.subtleRoundedCorners) 24 else 20).toFloat()
        setStroke(dp(1), 0x1AFFFFFF)
    }
}

internal fun Context.nativeGlassOverlayBackground(): Drawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(
        if (NativeTheme.reducedTransparency || NativeTheme.highContrast) 0xFF202733.toInt() else NativeTheme.palette.glassFill,
        if (NativeTheme.reducedTransparency || NativeTheme.highContrast) 0xFF141C27.toInt() else NativeTheme.palette.glassFillStrong,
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
 * transparent in Light mode — Fill 18% grey top/mid, FillStrong 32% grey at
 * the bottom — and readability comes from DIMMING THE WALLPAPER underneath
 * (see native_wallpaper_dim.xml), not from darkening the panels. Build 26 used a
 * ~55%/65% dark fill; the user rejected the overall-dark UI, and dark palette
 * text on dark glass measured ~1:1. Text on this glass uses
 * palette.glassText (near-white while a wallpaper is shown). Build 36: in
 * Dark mode with a wallpaper ON the fills resolve darker and more opaque
 * (palette.glassFill / glassFillStrong — dark navy 35%/45%), so the theme
 * is visible over the same wallpaper; Light mode keeps the light frosted
 * glass above. Reduced transparency / high contrast make it fully opaque, like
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
            NativeTheme.palette.glassFill, // top: theme-aware glass Fill
            NativeTheme.palette.glassFill, // mid: theme-aware glass Fill
            NativeTheme.palette.glassFillStrong, // bottom: theme-aware FillStrong
        ),
    ).apply {
        cornerRadius = dp(24).toFloat()
        setStroke(dp(1), 0x1AFFFFFF)
    }
}

/**
 * The nav rail's background: theme-aware frosted glass (build 36) — the
 * light frosted glass in Light mode, a darker, more opaque navy glass in
 * Dark mode with a wallpaper ON. It must NOT follow the palette panel:
 * in the light palette panel is Color.WHITE, so nativeGlassPanelBackground()
 * made the whole left bar white whenever Appearance was Light (or System
 * resolving to light) — the white left bar the user reported in build 24.
 * The rail's icons and labels use palette.glassText to match (near-white
 * over a wallpaper, palette text when the wallpaper is Off — see
 * NativeTheme.snapshot).
 *
 * The function name is historical (build 24's rail was ~90% dark glass); the
 * fill is now the light frosted glass. Kept so the single caller
 * (NativeOpahController.styleRoot) does not churn.
 */
internal fun Context.nativeDarkRailBackground(): Drawable = GradientDrawable(
    GradientDrawable.Orientation.TL_BR,
    intArrayOf(NativeTheme.palette.glassFill, NativeTheme.palette.glassFill, NativeTheme.palette.glassFillStrong),
).apply {
    cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
    setStroke(dp(1), 0x1AFFFFFF)
}

/**
 * DEV-ONLY (build 37): the nav rail's background for the active Dev rail
 * style (see DevRailStyle). CURRENT and DARKER_TINT keep the existing
 * frosted glass (nativeDarkRailBackground); DARKER_TINT differs only in
 * its scrim tint, which BlurredScrim.applySettings handles. SOLID is
 * mockup A — solid opaque white with a faint 10%-black hairline so the
 * edge still reads against the light-grey wallpaper-OFF canvas.
 * DARK is mockup B — solid near-black navy 0xFF141C27 (the same navy as
 * the reduced-transparency fallback gradient's bottom) with a faint
 * 10%-white hairline. OPAQUE_GLASS is mockup C — milky-white frosted
 * glass, ~70% white (0xB3FFFFFF), with a visible 20%-black 1dp
 * hairline; the soft drop shadow is the rail view's elevation, set in
 * NativeOpahController.styleRoot, not here (a Drawable cannot cast one).
 *
 * LIGHT + WALLPAPER-OFF BOOST (build 37 refinement): when [boostOpacity]
 * is true — Light mode (palette background luminance > 0.5, the same
 * gate snapshot() uses for lightCanvas) with the wallpaper OFF — the
 * glass styles go near-opaque white, because the translucent glass over
 * the light-grey canvas is the hardest-to-read rail: CURRENT and
 * DARKER_TINT use a 90% white top/mid fading to ~95% white at the
 * bottom (keeping the existing gradient direction), OPAQUE_GLASS rises
 * from ~70% to 90% white. SOLID and DARK are already opaque and ignore
 * the flag. With a wallpaper ON, or in Dark mode, the styles keep their
 * normal opacity. The flag is computed in NativeOpahController
 * (styleRoot's caller) from the fresh settings, because styleRoot can
 * run while currentState still holds the previous settings.
 * The rail's labels/icons use palette.glassText for every style except
 * DARK, which forces near-white — see NativeOpahController.railTextColor.
 */
internal fun Context.nativeRailBackground(style: DevRailStyle, boostOpacity: Boolean = false): Drawable = when (style) {
    DevRailStyle.CURRENT, DevRailStyle.DARKER_TINT -> if (boostOpacity) {
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xE6FFFFFF.toInt(), 0xE6FFFFFF.toInt(), 0xF2FFFFFF.toInt()),
        ).apply {
            cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
            // Faint dark hairline (as on SOLID) so the near-white edge
            // still reads against the light-grey canvas.
            setStroke(dp(1), 0x14000000)
        }
    } else {
        nativeDarkRailBackground()
    }
    DevRailStyle.SOLID -> GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(0xFFFFFFFF.toInt())
        cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
        setStroke(dp(1), 0x14000000)
    }
    DevRailStyle.DARK -> GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(0xFF141C27.toInt())
        cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
        setStroke(dp(1), 0x1AFFFFFF)
    }
    DevRailStyle.OPAQUE_GLASS -> GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        // ~70% white normally; 90% white when boostOpacity (Light +
        // wallpaper OFF) — clearly more opaque on the light-grey canvas.
        setColor((if (boostOpacity) 0xE6FFFFFF else 0xB3FFFFFF).toInt())
        cornerRadius = dp(if (NativeTheme.subtleRoundedCorners) 24 else 20).toFloat()
        setStroke(dp(1), 0x33000000)
    }
}

/**
 * DEV-ONLY (build 37): the rail items' focusable background for the
 * active Dev rail style. Same states as
 * nativeFlatOverlayFocusableBackground (white focus plate when focused,
 * selectedFill when selected-but-unfocused) — but the resting fill is
 * transparent for the opaque styles (SOLID, DARK, OPAQUE_GLASS), so the
 * rail items do not show a translucent glass pill on every row over the
 * solid/milky rail, as the mockups show none. CURRENT and DARKER_TINT
 * keep the glassFill rest, exactly as before — except when
 * [boostOpacity] (Light + wallpaper OFF, see nativeRailBackground):
 * the boosted rail is near-opaque white, where the 18% grey glassFill
 * rest would show as a grey pill on every row, so the rest is
 * transparent for every style while boosted.
 */
internal fun Context.nativeRailItemFocusableBackground(
    style: DevRailStyle,
    boostOpacity: Boolean = false,
): StateListDrawable =
    StateListDrawable().apply {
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
            nativeUiShape(
                when {
                    boostOpacity -> Color.TRANSPARENT
                    style == DevRailStyle.CURRENT || style == DevRailStyle.DARKER_TINT ->
                        if (NativeTheme.reducedTransparency) 0xFF202733.toInt() else NativeTheme.palette.glassFill
                    else -> Color.TRANSPARENT
                },
            ),
        )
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
        addState(intArrayOf(), nativeUiShape(if (NativeTheme.reducedTransparency) 0xFF202733.toInt() else NativeTheme.palette.glassFill))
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
        nativeUiShape(NativeTheme.palette.glassFill).also { it.setStroke(dp(1), 0x66FFFFFF) },
    )
}

private fun blendForReading(first: Int, second: Int): Int = Color.rgb(
    (Color.red(first) * 3 + Color.red(second)) / 4,
    (Color.green(first) * 3 + Color.green(second)) / 4,
    (Color.blue(first) * 3 + Color.blue(second)) / 4,
)
