package app.opah.tv.ui.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.AttributeSet
import android.view.FocusFinder
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.isVisible
import app.opah.tv.R
import kotlin.math.roundToInt

/**
 * Rail open/close animation duration (build 39): the width animator in
 * animateRailEntrance/animateRailExit and the controller's label fade
 * (NativeOpahController.startRailLabelFade) share this so the labels
 * finish fading exactly when the rail finishes narrowing. Matches the
 * 200ms focus-motion duration.
 */
internal const val RAIL_ANIMATION_DURATION_MS = 200L

internal class NativeRootLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    private lateinit var navigationRail: LinearLayout
    private lateinit var contentHost: FrameLayout
    private lateinit var navigationScrim: View
    private lateinit var navigationScrimBlur: ImageView
    private lateinit var navigationScrimTint: View
    private var blurredScrimBitmap: Bitmap? = null
    private var selectedNavigationView: View? = null
    private var lastContentFocus: View? = null
    private var consumedRootKey: Int? = null
    private var consumedRootDownTime = 0L
    private var contentFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    // Generation counter for the rail slide animations: every entrance,
    // exit, and forced end-state bumps it, and a pending exit end-action
    // only applies if its generation is still current. That is what keeps
    // a rapid open-close-open from applying a stale close end-state after
    // the rail has already reopened (see animateRailExit).
    private var railAnimationGeneration = 0
    // Build 39: the animator driving the rail width (see
    // animateRailEntrance/animateRailExit). Cancelled wherever
    // navigationRail.animate().cancel() is called — finishRailExit(),
    // and the start of either animation — so a stale animator can never
    // keep moving the width after the rail has snapped or reopened.
    private var railSlideAnimator: ValueAnimator? = null
    // Build 39: a close animation is in flight and finishRailExit()
    // still owes the controller its collapse callback. Set in
    // animateRailExit, cleared in finishRailExit before the callback
    // fires. openNavigation() snaps a still-closing rail via
    // finishRailExit(), so the callback fires there too — and only
    // there, never on a plain open with no close in flight.
    private var railClosePending = false
    // Build 41: the animator fading the scrim (blur + tint + plain
    // fallback) in sync with the rail width animation. Cancelled
    // wherever the width animator is cancelled — finishRailExit(), and
    // the start of either animation — so a stale fade can never leave
    // the scrim half-faded or visible after the rail is closed.
    private var scrimFadeAnimator: ValueAnimator? = null
    // Build 41: current alpha of the scrim layers (0 = fully
    // transparent, 1 = fully dimmed). Fade animators start from this
    // value, so a close during an opening fade (or vice versa)
    // continues from the current alpha instead of jumping.
    private var scrimAlpha = 0f

    var navigationOpen: Boolean = false
        private set

    var onBackFromContent: (() -> Unit)? = null
    var onNavigationOpened: (() -> Unit)? = null
    var onNavigationStateChanged: ((Boolean) -> Unit)? = null
    // Build 39 (issue 3): invoked at the end of finishRailExit(), after
    // the narrow width and the scrim hide are applied — the controller
    // applies the collapsed rail layout (labels gone, icons centred)
    // here, not at close start. In the reduced-motion path
    // finishRailExit() is called directly from animateRailExit(), so the
    // callback fires immediately there too.
    var onRailCollapseFinished: (() -> Unit)? = null
    var onRestoreContentFocus: (() -> Boolean)? = null

    override fun onFinishInflate() {
        super.onFinishInflate()
        navigationRail = findViewById(R.id.native_nav_rail)
        contentHost = findViewById(R.id.native_content_host)
        navigationScrim = findViewById(R.id.native_nav_scrim)
        navigationScrim.setOnClickListener { closeNavigation() }
        navigationScrimBlur = findViewById(R.id.native_nav_scrim_blur)
        navigationScrimTint = findViewById(R.id.native_nav_scrim_tint)
        // The tint colour is painted in showNavigationScrim() from
        // BlurredScrim.tintAlpha every time the blurred scrim is shown,
        // so a Dev-page tint change applies on the next rail open. That
        // is the single place that paints it — nothing is set here.
        // The tint is the topmost blurred-scrim layer, so it takes the
        // tap-to-close; the blur image gets the same listener in case the
        // tint is ever hidden while the image is shown.
        navigationScrimTint.setOnClickListener { closeNavigation() }
        navigationScrimBlur.setOnClickListener { closeNavigation() }
        navigationRail.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }

    fun setSelectedNavigationView(view: View?) {
        selectedNavigationView = view
    }

    fun rememberContentFocus(view: View?) {
        if (view != null && contentHost.isAncestorOf(view)) lastContentFocus = view
    }

    fun openNavigation() {
        if (navigationOpen || navigationRail.visibility != View.VISIBLE) return
        rememberContentFocus(findFocus())
        navigationOpen = true
        contentFocusability = contentHost.descendantFocusability
        contentHost.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        navigationRail.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        // A close animation may still be sliding the rail out (rapid
        // open-close-open): snap it to its collapsed end state first, or
        // the still-wide rail would photograph itself into the blurred
        // snapshot below — the same hazard build 34 avoided by capturing
        // before the rail widens.
        finishRailExit()
        // Capture the blurred snapshot BEFORE the rail widens: the capture
        // crops the content area out of the root, and a 172dp rail would
        // reach into that area and photograph itself into the snapshot.
        // The widen itself is animated by animateRailEntrance (56dp ->
        // 172dp, width only), never snapped — the instant width
        // set that used to live here was the jump the eye read.
        showNavigationScrim()
        animateRailEntrance()
        onNavigationStateChanged?.invoke(true)
        onNavigationOpened?.invoke()
        selectedNavigationView?.requestFocus()
    }

    fun closeNavigation(restoreContentFocus: Boolean = true) {
        if (!navigationOpen) return
        navigationOpen = false
        contentHost.descendantFocusability = contentFocusability
        navigationRail.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        onNavigationStateChanged?.invoke(false)
        if (restoreContentFocus) {
            val remembered = lastContentFocus
            val restored = remembered?.takeIf { it.isAttachedToWindow && it.isShown && it.isEnabled && it.isFocusable }
                ?.requestFocus() == true
            if (!restored && onRestoreContentFocus?.invoke() != true) {
                contentHost.focusSearch(View.FOCUS_DOWN)?.requestFocus()
            }
        }
        // The rail itself narrows over ~200ms (animateRailExit, the
        // mirror of animateRailEntrance); the scrim hides and the rail
        // narrows when that animation ends. Focus, focusability, and the
        // state callback above all happen immediately, exactly as before
        // — only the visual collapse is deferred.
        animateRailExit()
    }

    /**
     * Blurred-snapshot scrim (build 34; tunable from the Dev page since
     * build 35). The switch is now BlurredScrim.enabled (Dev toggle);
     * turning it off uses the old plain 45% black scrim again, exactly
     * as before. The plain-scrim path below is untouched and is also the
     * fallback whenever the capture fails.
     */
    private fun showNavigationScrim() {
        if (BlurredScrim.enabled) {
            val bitmap = BlurredScrim.captureBlurred(this, contentHost)
            if (bitmap != null) {
                blurredScrimBitmap = bitmap
                // Paint the tint from the live value on every show, so a
                // Dev-page tint change applies on the next rail open.
                navigationScrimTint.setBackgroundColor(
                    Color.argb((255 * BlurredScrim.tintAlpha).toInt(), 0, 0, 0),
                )
                navigationScrimBlur.setImageBitmap(bitmap)
                navigationScrimBlur.visibility = View.VISIBLE
                navigationScrimTint.visibility = View.VISIBLE
                return
            }
            // Capture failed: fall through to the plain scrim below.
        }
        navigationScrim.visibility = View.VISIBLE
    }

    private fun hideNavigationScrim() {
        navigationScrimBlur.visibility = View.GONE
        navigationScrimBlur.setImageBitmap(null)
        navigationScrimTint.visibility = View.GONE
        blurredScrimBitmap?.recycle()
        blurredScrimBitmap = null
        navigationScrim.visibility = View.GONE
    }

    // Build 41: the dimming behind the rail is a transition too, not an
    // instant change. All three scrim layers fade together (blurred
    // snapshot, tint, plain fallback — only one path is visible at a
    // time, but fading all three keeps them in sync whatever the path
    // is). The fade uses the same 200ms and DecelerateInterpolator as
    // the rail width animation and starts together with it, so the dim
    // tracks the bar instead of snapping while the bar glides.
    private fun setScrimAlpha(alpha: Float) {
        scrimAlpha = alpha
        navigationScrimBlur.alpha = alpha
        navigationScrimTint.alpha = alpha
        navigationScrim.alpha = alpha
    }

    private fun animateScrimAlpha(target: Float) {
        scrimFadeAnimator?.cancel()
        scrimFadeAnimator = null
        if (NativeTheme.reducedMotion) {
            setScrimAlpha(target)
            return
        }
        val start = scrimAlpha
        if (start == target) return
        scrimFadeAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = RAIL_ANIMATION_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator -> setScrimAlpha(animator.animatedValue as Float) }
            start()
        }
    }

    private fun cancelScrimFade() {
        scrimFadeAnimator?.cancel()
        scrimFadeAnimator = null
    }

    override fun onDetachedFromWindow() {
        cancelScrimFade()
        blurredScrimBitmap?.recycle()
        blurredScrimBitmap = null
        super.onDetachedFromWindow()
    }

    override fun focusSearch(focused: View?, direction: Int): View? {
        val proposed = super.focusSearch(focused, direction)
        val focusedInContent = focused != null && contentHost.isAncestorOf(focused)
        val proposedInNavigation = proposed != null && navigationRail.isAncestorOf(proposed)
        return if (shouldKeepFocusInContent(direction, focusedInContent, proposedInNavigation)) {
            focused
        } else {
            proposed
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == consumedRootKey) {
            val newPress = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                event.downTime != consumedRootDownTime
            if (newPress) {
                // Android may finish Back through its system callback without
                // delivering key-up here. A later physical press must still work.
                consumedRootKey = null
            } else {
                if (event.action == KeyEvent.ACTION_UP && event.downTime == consumedRootDownTime) {
                    consumedRootKey = null
                }
                return true
            }
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_MENU -> {
                if (event.repeatCount > 0) return true
                consumeRootPress(event)
                if (navigationOpen) closeNavigation() else openNavigation()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (event.repeatCount > 0) return true
                consumeRootPress(event)
                if (navigationOpen) {
                    closeNavigation()
                } else if (!super.dispatchKeyEvent(event)) {
                    onBackFromContent?.invoke()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (navigationOpen) {
                consumeRootPress(event)
                closeNavigation()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            -> if (navigationOpen) {
                val focused = findFocus()
                if (focused != null && navigationRail.isAncestorOf(focused)) {
                    focusNavigationSibling(
                        focused,
                        forward = event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN,
                    )
                    return true
                }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (navigationOpen) return true
                // Sliders, timelines, editors and grid children get first refusal.
                if (super.dispatchKeyEvent(event)) return true
                val focused = findFocus()
                if (!navigationOpen && focused != null && contentHost.isAncestorOf(focused)) {
                    val next = FocusFinder.getInstance().findNextFocus(contentHost, focused, View.FOCUS_LEFT)
                    if ((next == null || next === focused) && event.repeatCount == 0) {
                        consumeRootPress(event)
                        openNavigation()
                        return true
                    }
                }
                return false
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun consumeRootPress(event: KeyEvent) {
        consumedRootKey = event.keyCode
        consumedRootDownTime = event.downTime
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) consumedRootKey = null
    }

    /**
     * Rail entrance (build 40): the width is ANIMATED 56dp -> 172dp by
     * one ValueAnimator, DecelerateInterpolator, 200ms
     * (RAIL_ANIMATION_DURATION_MS, matching the 200ms focus-motion
     * duration). Width ONLY — the translationX slide (-6dp -> 0) that
     * builds 35/39 animated alongside it is gone: it shifted the whole
     * rail, so the left edge moved a little during open/close, and the
     * user wants it pinned at x=0 with only the width changing. Before
     * build 39 the width snapped to 172dp instantly here and only the
     * slide was animated — the snap was the jump the eye read. The
     * blurred-snapshot capture still happens before this
     * (in openNavigation), so a widened rail never photographs itself
     * into the snapshot. With reduced motion the end state applies
     * immediately, exactly like the instant open before.
     */
    private fun animateRailEntrance() {
        // Bump first: if a close animation is cancelled by the call
        // below, its end-action must see a stale generation and no-op
        // (it may fire synchronously from cancel()).
        ++railAnimationGeneration
        cancelRailAnimators()
        // Build 41: fade the scrim in together with the widening — the
        // snapshot was captured before this (in openNavigation), so the
        // fade starts from alpha 0 (reset by the previous
        // finishRailExit) and tracks the bar.
        animateScrimAlpha(1f)
        val endWidth = context.dp(172)
        if (NativeTheme.reducedMotion) {
            setRailWidth(endWidth)
            return
        }
        val startWidth = navigationRail.layoutParams.width.takeIf { it > 0 } ?: context.dp(56)
        railSlideAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = RAIL_ANIMATION_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                setRailWidth((startWidth + (endWidth - startWidth) * fraction).roundToInt())
            }
            start()
        }
    }

    /**
     * Close animation (build 40): the exact mirror of
     * animateRailEntrance — the same animator drives the width 172dp ->
     * 56dp, width only (no slide — see animateRailEntrance), same
     * duration (200ms), same interpolator, reversed. The narrow (56dp)
     * end state and the scrim hide land in finishRailExit() when the
     * animation ends, so the close reads as the open played backwards.
     * With reduced motion the end state applies immediately, exactly
     * like the instant close before build 35.
     */
    private fun animateRailExit() {
        // Bump first, then cancel: a stale end-action from an earlier
        // close (if any) must no-op, and this close's own end-action
        // captures the generation below.
        ++railAnimationGeneration
        cancelRailAnimators()
        // Build 41: fade the scrim out together with the narrowing, from
        // the current alpha (1f normally, partial if the opening fade
        // was interrupted). The hide/recycle stays in finishRailExit at
        // the end — never here at close start.
        animateScrimAlpha(0f)
        railClosePending = true
        if (NativeTheme.reducedMotion) {
            finishRailExit()
            return
        }
        val generation = railAnimationGeneration
        val startWidth = navigationRail.layoutParams.width.takeIf { it > 0 } ?: context.dp(172)
        val endWidth = context.dp(56)
        railSlideAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = RAIL_ANIMATION_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                setRailWidth((startWidth + (endWidth - startWidth) * fraction).roundToInt())
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (generation == railAnimationGeneration) finishRailExit()
                }
            })
            start()
        }
    }

    /**
     * Deterministic end state of a rail close: narrow rail, no offset,
     * scrim hidden (and its bitmap recycled). Idempotent and safe to call
     * directly — openNavigation() does so to snap a still-closing rail
     * before capturing the blurred snapshot. Bumps the generation so a
     * pending exit end-action can never fire after this. Fires
     * onRailCollapseFinished when a close was actually pending, so the
     * controller can apply the collapsed rail layout now (not at close
     * start — see build 39, issue 3).
     */
    private fun finishRailExit() {
        ++railAnimationGeneration
        cancelRailAnimators()
        // Build 41: the scrim fade ends here with the width animation —
        // cancel it, pin alpha to 0, and only then hide the scrim and
        // recycle the bitmap. Hiding here (never at close start) is
        // what keeps a half-faded scrim from ever being visible after
        // the rail is closed. openNavigation() also funnels through
        // here to snap a still-closing rail, which resets the fade so
        // the new open starts cleanly from alpha 0.
        cancelScrimFade()
        setScrimAlpha(0f)
        navigationRail.translationX = 0f
        navigationRail.layoutParams = navigationRail.layoutParams.apply { width = context.dp(56) }
        hideNavigationScrim()
        if (railClosePending) {
            railClosePending = false
            onRailCollapseFinished?.invoke()
        }
    }

    /**
     * Cancels every rail animation: the ViewPropertyAnimator (kept for
     * safety — nothing starts one anymore) and the width
     * ValueAnimator. Called in finishRailExit(), and at the start of
     * animateRailEntrance/animateRailExit. The generation is bumped by
     * the caller first, so a cancelled exit animator's end-action sees
     * a stale generation and no-ops.
     */
    private fun cancelRailAnimators() {
        navigationRail.animate().cancel()
        railSlideAnimator?.cancel()
        railSlideAnimator = null
    }

    private fun setRailWidth(widthPx: Int) {
        navigationRail.layoutParams = navigationRail.layoutParams.apply { width = widthPx }
    }

    private fun focusNavigationSibling(focused: View, forward: Boolean): Boolean {
        val parent = focused.parent as? ViewGroup ?: return false
        val currentIndex = parent.indexOfChild(focused)
        if (currentIndex < 0) return false
        val positions = if (forward) {
            (currentIndex + 1) until parent.childCount
        } else {
            currentIndex - 1 downTo 0
        }
        val target = positions
            .map(parent::getChildAt)
            .firstOrNull { it.isFocusable && it.isEnabled && it.isVisible }
        return target?.requestFocus() == true
    }
}

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

private fun ViewGroup.isAncestorOf(view: View): Boolean {
    var parent = view.parent
    while (parent is View) {
        if (parent === this) return true
        parent = parent.parent
    }
    return false
}
