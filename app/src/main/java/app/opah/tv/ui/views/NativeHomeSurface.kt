package app.opah.tv.ui.views

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.doOnLayout
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import app.opah.tv.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil

internal enum class NativeHomeTileKind { CAMERA, CAMERA_GROUP, SAVED_VIEW, BIRDSEYE }

internal data class NativeHomeTile(
    val key: String,
    val title: String,
    val subtitle: String,
    val kind: NativeHomeTileKind,
    val sourceId: String? = null,
    val previewCameraName: String? = null,
    val cameraNames: List<String> = emptyList(),
    val favorite: Boolean = false,
)

internal data class NativeHomeQuickAction(
    val key: String,
    val title: String,
    val detail: String,
    val iconRes: Int,
    val accentColor: Int,
    val value: String = "Open",
    val enabled: Boolean = true,
    val selected: Boolean = false,
    /** Small count shown on the top-bar icon (for example unreviewed alerts). */
    val badge: String? = null,
    val onClick: () -> Unit,
)

internal data class NativeHomeUiState(
    val subtitle: String,
    val tiles: List<NativeHomeTile>,
    val quickActions: List<NativeHomeQuickAction>,
    /** Camera shown in the large hero tile: the most recent unreviewed alert, else the first camera. */
    val heroCameraName: String? = null,
)

/** Identities only: restoration always resolves against the current privacy-projected list. */
internal data class NativeHomeBookmark(
    val filterKey: String = "all",
    val focusedKey: String? = null,
    val selectedTileKey: String? = null,
    val anchorKey: String? = null,
    val anchorOffset: Int = 0,
)

@SuppressLint("ViewConstructor", "SetTextI18n")
internal class NativeHomeSurface(
    private val activity: ComponentActivity,
    initialState: NativeHomeUiState,
    private val cachedBitmap: (String) -> Bitmap?,
    private val refreshBitmap: suspend (String, Int) -> Bitmap?,
    private val onPrimary: (NativeHomeTile) -> Unit,
    private val onOptions: (NativeHomeTile) -> Unit,
    private val imageLoadedAtMillis: (String) -> Long? = { null },
) : LinearLayout(activity) {
    private val subtitleView = text(16f, secondary = true).apply {
        // Bare-wallpaper text: aerial's small-text shadow (black 50%, blur 8).
        setShadowLayer(8f, 0f, 2f, Color.argb(128, 0, 0, 0))
    }
    private val filterButtons = linkedMapOf<String, TextView>()
    /** Top-bar icon buttons for the quick actions (Activity, Highlights, Mode, …). */
    private val quickIconRow = LinearLayout(activity).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private val quickIconButtons = mutableMapOf<String, View>()
    private val quickIconBadges = mutableMapOf<String, TextView>()
    private val clockView = TextClock(activity).apply {
        format12Hour = "h:mm a"
        format24Hour = "HH:mm"
        textSize = 28f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(NativeTheme.palette.glassText)
        gravity = Gravity.END
        // Bare-wallpaper text: aerial's large-clock shadow (black 28%,
        // offset 0/2, blur 18) so the time reads over a bright picture.
        setShadowLayer(18f, 0f, 2f, Color.argb(71, 0, 0, 0))
    }
    private val dateView = text(14f, secondary = true).apply {
        gravity = Gravity.END
        setShadowLayer(8f, 0f, 0f, Color.argb(128, 0, 0, 0))
    }
    // Stage 1 hero: one large tile for the most recent alert camera, with a
    // LIVE badge and a big title over a scrim. Height is a share of the
    // viewport so hero + rail + header always fit without scrolling.
    // Build 33: these are only the pre-layout fallbacks. The surface lives
    // inside the content host, which insets it 28dp top + 28dp bottom, so
    // a hero sized against the full display height overflows the space it
    // actually has by that padding — the bottom of the camera area (and a
    // focused tile's white outline) ran past the bottom edge of the
    // screen. The fallbacks below already subtract the host padding and
    // a bottom clearance; once laid out, fitHeroHeightDp() re-fits the
    // hero against the measured surface and header heights instead.
    private val heroHeightDp: Int = run {
        val metrics = activity.resources.displayMetrics
        val viewportDp = (metrics.heightPixels / metrics.density).toInt()
        (viewportDp - HEADER_HEIGHT_DP - RAIL_HEIGHT_DP - 24 - HOST_VERTICAL_PADDING_DP - BOTTOM_CLEARANCE_DP).coerceIn(140, 420)
    }
    // Single-camera hero: nearly the whole viewport below the header, so a
    // lone camera's live thumbnail fills the page instead of leaving the
    // space for a rail and grid that have nothing to show.
    private val singleCameraHeroHeightDp: Int = run {
        val metrics = activity.resources.displayMetrics
        val viewportDp = (metrics.heightPixels / metrics.density).toInt()
        (viewportDp - HEADER_HEIGHT_DP - 32 - HOST_VERTICAL_PADDING_DP - BOTTOM_CLEARANCE_DP).coerceIn(140, 1200)
    }
    private val heroImage = ImageView(activity).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = activity.nativeGlassPanelBackground()
        clipToOutline = true
    }
    private val heroScrim = View(activity).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        background = activity.nativeHeroScrimBackground()
    }
    private val heroLiveBadge = TextView(activity).apply {
        text = "● ${activity.getString(R.string.native_live_badge)}"
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.WHITE)
        background = activity.getDrawable(R.drawable.native_live_badge_alert)
        setPadding(activity.dp(10), activity.dp(4), activity.dp(10), activity.dp(4))
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START,
        ).apply { setMargins(activity.dp(16), activity.dp(16), 0, 0) }
    }
    private val heroTitle = TextView(activity).apply {
        textSize = 30f
        setTypeface(typeface, Typeface.BOLD)
        // Build 30: the title is always white over the scrim — build 28's
        // white plate behind it read as a large white bar across the bottom
        // of the hero. Focus is the white outline around the whole hero
        // (heroFocusBorder, toggled in the focus listener below).
        setTextColor(Color.WHITE)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.START,
        ).apply { setMargins(activity.dp(20), 0, activity.dp(20), activity.dp(16)) }
    }
    /** White outline around the whole hero while focused (build 30): the
     * focus signal for an image tile, replacing the build-28 white plate
     * behind the title. Added last so it draws above the image; the hero
     * clips children to its rounded outline, so the border follows it. */
    private val heroFocusBorder = View(activity).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        background = activity.nativeFocusBorderBackground()
        visibility = View.GONE
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val heroContainer = FrameLayout(activity).apply {
        tag = "home:hero"
        clipToOutline = true
        background = activity.nativeGlassPanelBackground()
        isFocusable = true
        isClickable = true
        addView(heroImage)
        addView(heroScrim)
        addView(heroLiveBadge)
        addView(heroTitle)
        addView(heroFocusBorder)
        onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
            // Full-width hero: no focus scale — scaling it would push the title
            // and LIVE badge off the screen edges. Build 30: focus is the
            // white outline around the whole hero (heroFocusBorder), not a
            // plate behind the title — the plate read as a white bar.
            view.applyNativeFocusMotion(focused, scale = 1f)
            heroFocusBorder.visibility = if (focused) View.VISIBLE else View.GONE
            if (focused) heroTile?.let(::selectTile)
        }
        setOnClickListener { heroTile?.let { tile -> selectTile(tile); onPrimary(tile) } }
        setOnLongClickListener { heroTile?.let { tile -> selectTile(tile); onOptions(tile) }; true }
    }
    private var heroTile: NativeHomeTile? = null
    private var heroCameraName: String? = null
    private var restoringVisibleTileFocus: View? = null
    private val gridManager = object : GridLayoutManager(activity, GRID_COLUMNS) {
        override fun onRequestChildFocus(
            parent: RecyclerView,
            state: RecyclerView.State,
            child: View,
            focused: View?,
        ): Boolean = child === restoringVisibleTileFocus || super.onRequestChildFocus(parent, state, child, focused)
    }
    private val tilesView = RecyclerView(activity).apply {
        layoutManager = gridManager
        itemAnimator = null
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        clipChildren = false
        setPadding(activity.dp(5), activity.dp(5), activity.dp(5), activity.dp(8))
        setItemViewCacheSize(GRID_COLUMNS)
        addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                outRect.set(activity.dp(5), activity.dp(5), activity.dp(5), activity.dp(5))
            }
        })
    }
    private val emptyView = text(19f, secondary = true).apply {
        gravity = Gravity.CENTER
        visibility = View.GONE
    }
    private val tileAdapter = HomeTileAdapter(
        onFocused = ::selectTile,
        onActivated = { tile -> selectTile(tile); onPrimary(tile) },
        onOptions = { tile -> selectTile(tile); onOptions(tile) },
        onImage = ::loadTileImage,
        onRecycled = ::releaseTileImage,
        onAttached = { image -> tilePreviews[image]?.let(::startTilePreview) },
        onDetached = { image -> tilePreviews[image]?.job?.cancel() },
        revealOnFocus = { focused -> focused !== restoringVisibleTileFocus },
    )
    /** Horizontal rail of the remaining cameras, below the hero. */
    private val railAdapter = HomeTileAdapter(
        onFocused = ::selectTile,
        onActivated = { tile -> selectTile(tile); onPrimary(tile) },
        onOptions = { tile -> selectTile(tile); onOptions(tile) },
        onImage = ::loadTileImage,
        onRecycled = ::releaseTileImage,
        onAttached = { image -> tilePreviews[image]?.let(::startTilePreview) },
        onDetached = { image -> tilePreviews[image]?.job?.cancel() },
        revealOnFocus = { focused -> focused !== restoringVisibleTileFocus },
        fixedItemWidthDp = RAIL_TILE_WIDTH_DP,
    )
    private val railView = RecyclerView(activity).apply {
        layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
        itemAnimator = null
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        clipChildren = false
        setPadding(activity.dp(5), activity.dp(5), activity.dp(5), activity.dp(8))
        adapter = railAdapter
        addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                outRect.set(activity.dp(5), activity.dp(5), activity.dp(5), activity.dp(5))
            }
        })
    }
    private var state = initialState
    private var filterKey = "all"
    /** Last single-camera decision, so the post-layout hero re-fit in init
     * can repeat it (see updateHeroHeight / fitHeroHeightDp). */
    private var lastSingleCamera = false
    private var selectedTile: NativeHomeTile? = null
    private val tilePreviews = mutableMapOf<ImageView, TilePreviewBinding>()
    private var firstSubmission = true
    private var suppressInitialFocus = false
    private var pendingBookmark: NativeHomeBookmark? = null
    private var pendingRestoreFocus = false
    private var closed = false

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = false
        isFocusable = false
        addView(
            LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(activity).apply {
                    orientation = VERTICAL
                    addView(text(30f, bold = true).apply {
                        text = activity.getString(R.string.native_cameras)
                        // Bare-wallpaper text: aerial's tile-name shadow
                        // (black 60%, blur 8) so the heading reads over a
                        // bright picture.
                        setShadowLayer(8f, 0f, 2f, Color.argb(153, 0, 0, 0))
                    })
                    addView(subtitleView)
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(LinearLayout(activity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = activity.nativeGlassPanelBackground()
                    setPadding(activity.dp(4), activity.dp(4), activity.dp(4), activity.dp(4))
                    listOf(
                        "all" to activity.getString(R.string.native_all),
                        "favorites" to activity.getString(R.string.native_home_filter_favorites),
                        "views" to activity.getString(R.string.native_home_filter_views),
                    ).forEach { (key, label) ->
                        val chip = button(label, "home:filter:$key") { selectFilter(key) }
                        filterButtons[key] = chip
                        addView(chip)
                    }
                })
                addView(quickIconRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    marginStart = activity.dp(12)
                })
                addView(LinearLayout(activity).apply {
                    orientation = VERTICAL
                    gravity = Gravity.END
                    addView(clockView)
                    addView(dateView)
                }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    marginStart = activity.dp(16)
                })
            },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
        addView(heroContainer, LayoutParams(LayoutParams.MATCH_PARENT, activity.dp(heroHeightDp)).apply {
            topMargin = activity.dp(HERO_TOP_MARGIN_DP)
        })
        addView(railView, LayoutParams(LayoutParams.MATCH_PARENT, activity.dp(RAIL_HEIGHT_DP)).apply {
            topMargin = activity.dp(RAIL_TOP_MARGIN_DP)
        })
        tilesView.adapter = tileAdapter
        addView(FrameLayout(activity).apply {
            tag = "home:grid-viewport"
            // Allow focus growth within the grid's padding, while keeping scrolling tiles
            // inside this viewport so they cannot cover the fixed header and quick actions.
            clipChildren = true
            clipToPadding = true
            addView(tilesView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(emptyView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        updateDate()
        update(initialState)
        // Build 33: re-fit the hero once laid out — the first submitTiles
        // above ran before layout, so it used the displayMetrics fallback;
        // the measured fit (surface height minus the real header height)
        // is what keeps the camera area inside the viewport.
        doOnLayout { updateHeroHeight(lastSingleCamera) }
    }

    private fun updateDate() {
        dateView.text = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())
    }

    fun captureBookmark(): NativeHomeBookmark {
        val first = gridManager.findFirstVisibleItemPosition()
        val anchor = tileAdapter.currentList.getOrNull(first)
        return NativeHomeBookmark(
            filterKey = filterKey,
            focusedKey = findFocus()?.tag as? String,
            selectedTileKey = selectedTile?.key,
            anchorKey = anchor?.key,
            anchorOffset = gridManager.findViewByPosition(first)?.let { gridManager.getDecoratedTop(it) - tilesView.paddingTop } ?: 0,
        )
    }

    fun restoreBookmark(bookmark: NativeHomeBookmark, requestFocus: Boolean = true) {
        suppressInitialFocus = true
        pendingBookmark = bookmark
        pendingRestoreFocus = requestFocus
        filterKey = bookmark.filterKey.takeIf(filterButtons::containsKey) ?: "all"
        submitTiles()
    }

    fun update(next: NativeHomeUiState) {
        state = next
        subtitleView.text = next.subtitle
        updateDate()
        updateQuickActions(next.quickActions)
        submitTiles()
    }

    fun refreshPreview(tileKey: String) {
        tilePreviews.values.firstOrNull { it.tile.key == tileKey }?.let(::startTilePreview)
    }

    fun close() {
        closed = true
        tilePreviews.values.forEach { it.job?.cancel() }
        tilePreviews.clear()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val focused = findFocus()
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
                (filterButtons.values.any { it === focused } || quickIconRow.containsDescendant(focused))) {
                focusHeroOrFirstTile()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun focusHeroOrFirstTile() {
        if (heroContainer.visibility == View.VISIBLE) {
            heroContainer.requestFocus()
            return
        }
        focusTile(railAdapter.currentList.firstOrNull()?.key ?: selectedTile?.key)
    }

    private fun selectFilter(key: String) {
        if (filterKey == key) return
        filterKey = key
        selectedTile = null
        gridManager.scrollToPositionWithOffset(0, 0)
        submitTiles()
    }

    private fun submitTiles() {
        val focusedKey = findFocus()?.tag as? String
        val hadGridFocus = tilesView.hasFocus()
        val hadRailFocus = railView.hasFocus()
        val oldIndex = tileAdapter.currentList.indexOfFirst { it.key == selectedTile?.key }.coerceAtLeast(0)
        val matchesFilter: (NativeHomeTile) -> Boolean = { tile ->
            when (filterKey) {
                "favorites" -> tile.favorite
                "views" -> tile.kind != NativeHomeTileKind.CAMERA
                else -> true
            }
        }
        val cameras = state.tiles.filter { it.kind == NativeHomeTileKind.CAMERA && matchesFilter(it) }
        val views = state.tiles.filter { it.kind != NativeHomeTileKind.CAMERA && matchesFilter(it) }
        // Stage 1 layout: hero + camera rail when cameras are shown; the
        // Views filter (or no cameras at all) is a plain grid of view tiles.
        // In all/favorites mode the grid is hidden — hero + rail fill the
        // viewport, and saved views are one tap on the Views chip away.
        val showCameraRows = filterKey != "views" && cameras.isNotEmpty()
        val hero = if (showCameraRows) {
            cameras.firstOrNull { it.previewCameraName == state.heroCameraName }
                ?: cameras.firstOrNull { it.key == selectedTile?.key }
                ?: cameras.firstOrNull()
        } else null
        val railTiles = if (showCameraRows) cameras.filterNot { it.key == hero?.key } else emptyList()
        // A single camera gets the whole page: with no rail and no saved
        // views to fill the space below, the hero stretches to nearly the
        // full viewport instead of the capped multi-camera height.
        updateHeroHeight(showCameraRows && cameras.size == 1 && views.isEmpty())
        filterButtons.forEach { (key, view) -> view.isSelected = key == filterKey }
        updateHero(hero)
        heroContainer.visibility = if (hero != null) View.VISIBLE else View.GONE
        railView.visibility = if (railTiles.isNotEmpty()) View.VISIBLE else View.GONE
        tilesView.visibility = if (showCameraRows) View.GONE else View.VISIBLE
        val nothingShown = hero == null && railTiles.isEmpty() && views.isEmpty()
        railAdapter.submitList(railTiles)
        tileAdapter.submitList(views) {
            if (closed) return@submitList
            val bookmark = pendingBookmark
            val selectedKey = bookmark?.selectedTileKey ?: selectedTile?.key
            val next = (if (hero?.key == selectedKey) hero else null)
                ?: railTiles.firstOrNull { it.key == selectedKey }
                ?: views.firstOrNull { it.key == selectedKey }
                ?: hero
                ?: railTiles.firstOrNull()
                ?: views.getOrNull(oldIndex.coerceAtMost(views.lastIndex))
            selectedTile = next
            if (next != null) selectTile(next)
            emptyView.visibility = if (nothingShown) View.VISIBLE else View.GONE
            emptyView.text = when (filterKey) {
                "favorites" -> activity.getString(R.string.native_home_empty_favorites)
                "views" -> activity.getString(R.string.native_home_empty_views)
                else -> activity.getString(R.string.native_home_empty_no_cameras)
            }
            if (bookmark != null) {
                val anchorPosition = views.indexOfFirst { it.key == bookmark.anchorKey }
                if (anchorPosition >= 0) gridManager.scrollToPositionWithOffset(anchorPosition, bookmark.anchorOffset)
                val restoreFocus = pendingRestoreFocus
                pendingBookmark = null
                pendingRestoreFocus = false
                if (restoreFocus) doOnLayout {
                    post { restoreFocusedKey(bookmark.focusedKey) }
                }
            } else if ((hadGridFocus || hadRailFocus) && focusedKey != null &&
                hero?.key != focusedKey && railTiles.none { it.key == focusedKey } && views.none { it.key == focusedKey }) {
                post { focusTile(next?.key) }
            } else if (firstSubmission) {
                doOnLayout {
                    post {
                        val focused = rootView.findFocus()
                        val focusBelongsHere = focused == null || focused === this || containsDescendant(focused)
                        if (!closed && !suppressInitialFocus && focusBelongsHere) focusTile(next?.key)
                    }
                }
            }
            firstSubmission = false
        }
    }

    /** Stretch the hero to nearly the full viewport for a lone camera (no
     *  rail, no saved views); otherwise the capped multi-camera height. */
    private fun updateHeroHeight(singleCamera: Boolean) {
        lastSingleCamera = singleCamera
        val targetDp = fitHeroHeightDp(singleCamera)
            ?: if (singleCamera) singleCameraHeroHeightDp else heroHeightDp
        val params = heroContainer.layoutParams as? LayoutParams ?: return
        if (params.height != activity.dp(targetDp)) {
            params.height = activity.dp(targetDp)
            heroContainer.layoutParams = params
        }
    }

    /**
     * Build 33: the hero height that actually fits, from measured sizes —
     * the surface's own height (already inside the content host's 28dp
     * top + 28dp bottom padding) minus the real header height, the hero
     * and rail margins, the rail, and a bottom clearance. Returns null
     * before the first layout, when nothing is measured yet (the caller
     * then uses the displayMetrics fallback). The header is the surface's
     * first child.
     *
     * Trace, 1080p Shield (540dp viewport, density 2.0): the surface is
     * 540 − 56 = 484dp tall; the header measures ~54–60dp. Single camera:
     * 484 − 54 − 16 − 16 = 398dp, so the hero bottom sits 28 (host
     * padding) + 16 (clearance) = 44dp above the screen edge. Several
     * cameras: 484 − 54 − 16 − 8 − 208 − 16 = 182dp, rail bottom likewise
     * 44dp above the edge — and a focused rail tile scaling 1.06x (~6dp
     * past the rail) still clears it. Before this fix the hero was sized
     * against the full 540dp display height while the surface is 56dp
     * shorter, so the fixed stack had almost no slack: with a ~58dp
     * header the multi-camera rail bottom sat only ~10dp above the
     * screen edge, and a focused rail tile's 1.06x white outline reached
     * to within ~4dp of it — any slightly taller header (larger font
     * scale) clipped the outline at the bottom edge; the single-camera
     * hero likewise had only ~0–4dp of slack against the surface.
     */
    private fun fitHeroHeightDp(singleCamera: Boolean): Int? {
        val density = activity.resources.displayMetrics.density
        if (density <= 0f) return null
        val availableDp = (height / density).toInt()
        val headerHeightPx = getChildAt(0)?.height ?: 0
        if (availableDp <= 0 || headerHeightPx <= 0) return null
        val headerDp = (headerHeightPx / density).toInt()
        val target = if (singleCamera) {
            availableDp - headerDp - HERO_TOP_MARGIN_DP - BOTTOM_CLEARANCE_DP
        } else {
            availableDp - headerDp - HERO_TOP_MARGIN_DP - RAIL_TOP_MARGIN_DP - RAIL_HEIGHT_DP - BOTTOM_CLEARANCE_DP
        }
        return target.coerceIn(96, 1200)
    }

    /**
     * Binds the hero tile. A new hero camera fades its image in (crossfade on
     * camera switch); the bitmap itself arrives through the normal preview
     * pipeline, which fades it in via [fadeHeroImageIn] once loaded.
     */
    private fun updateHero(tile: NativeHomeTile?) {
        val previousCamera = heroCameraName
        heroTile = tile
        heroCameraName = tile?.previewCameraName
        if (tile == null) {
            releaseTileImage(heroImage)
            heroImage.setImageDrawable(null)
            return
        }
        heroTitle.text = tile.title
        heroContainer.contentDescription = activity.getString(R.string.native_home_hero_live, tile.title)
        if (tile.previewCameraName != previousCamera) {
            heroImage.animate().cancel()
            heroImage.alpha = 0f
            loadTileImage(tile, heroImage, null)
        }
    }

    private fun fadeHeroImageIn() {
        if (NativeTheme.reducedMotion) {
            heroImage.alpha = 1f
        } else if (heroImage.alpha < 1f) {
            heroImage.animate().alpha(1f).setDuration(250L).start()
        }
    }

    private fun restoreFocusedKey(key: String?) {
        if (closed) return
        val fixedControl = key?.let { findViewWithTag<View>(it) }?.takeUnless { view ->
            view.parent === tilesView && tileAdapter.currentList.none { it.key == key }
        }
        if (fixedControl?.isFocusable == true && fixedControl.isShown && fixedControl.isEnabled) {
            val visibleTile = fixedControl.parent === tilesView && fixedControl.width > 0 && fixedControl.height > 0 &&
                fixedControl.left >= tilesView.paddingLeft && fixedControl.top >= tilesView.paddingTop &&
                fixedControl.right <= tilesView.width - tilesView.paddingRight &&
                fixedControl.bottom <= tilesView.height - tilesView.paddingBottom
            if (visibleTile) {
                // The saved viewport already shows this tile. RecyclerView includes
                // decoration in its focus reveal, which would shift the saved anchor.
                restoringVisibleTileFocus = fixedControl
                try { fixedControl.requestFocus() } finally { restoringVisibleTileFocus = null }
            } else {
                fixedControl.requestFocus()
            }
        } else {
            focusTile(key?.takeIf { candidate ->
                tileAdapter.currentList.any { it.key == candidate } ||
                    railAdapter.currentList.any { it.key == candidate } ||
                    candidate == heroTile?.key
            } ?: selectedTile?.key)
        }
    }

    private fun focusTile(key: String?) {
        if (key == heroTile?.key && heroContainer.visibility == View.VISIBLE) {
            heroContainer.requestFocus()
            return
        }
        val railPosition = railAdapter.currentList.indexOfFirst { it.key == key }
        if (railPosition >= 0 && railView.visibility == View.VISIBLE) {
            val existing = railView.findViewHolderForAdapterPosition(railPosition)?.itemView
            if (existing != null) {
                existing.requestFocus()
            } else {
                railView.scrollToPosition(railPosition)
                railView.doOnLayout {
                    if (!closed) railView.findViewHolderForAdapterPosition(railPosition)?.itemView?.requestFocus()
                }
            }
            return
        }
        val list = tileAdapter.currentList
        if (list.isEmpty()) {
            if (heroContainer.visibility == View.VISIBLE) heroContainer.requestFocus()
            else if (railAdapter.currentList.isNotEmpty()) focusTile(railAdapter.currentList.firstOrNull()?.key)
            else filterButtons[filterKey]?.requestFocus()
            return
        }
        val position = list.indexOfFirst { it.key == key }.takeIf { it >= 0 } ?: 0
        val existing = tilesView.findViewHolderForAdapterPosition(position)?.itemView
        if (existing != null) {
            existing.requestFocus()
        } else {
            tilesView.scrollToPosition(position)
            tilesView.doOnLayout {
                if (!closed) tilesView.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
            }
        }
    }

    private fun selectTile(tile: NativeHomeTile) {
        selectedTile = tile
    }

    /**
     * Stage 1: the text-action row (Activity / Highlights / Mode / New view /
     * Monitor) is a row of 48dp icon buttons in the top bar. The unread
     * activity count rides as a red badge on the Activity icon.
     */
    private fun updateQuickActions(actions: List<NativeHomeQuickAction>) {
        val focusedKey = quickIconRow.findFocus()?.tag as? String
        val keys = (0 until quickIconRow.childCount).map { quickIconRow.getChildAt(it).tag as? String }
        if (keys != actions.map { "home:quick:${it.key}" }) {
            quickIconRow.removeAllViews()
            quickIconButtons.clear()
            quickIconBadges.clear()
            actions.forEach { action ->
                val holder = FrameLayout(activity).apply {
                    tag = "home:quick:${action.key}"
                    isFocusable = true
                    isClickable = true
                    background = activity.nativeFlatFocusableBackground()
                    setPadding(activity.dp(4), activity.dp(4), activity.dp(4), activity.dp(4))
                    layoutParams = LayoutParams(activity.dp(48), activity.dp(48)).apply { marginEnd = activity.dp(8) }
                    onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                        view.applyNativeFocusMotion(focused)
                    }
                }
                val icon = ImageView(activity).apply {
                    layoutParams = FrameLayout.LayoutParams(activity.dp(24), activity.dp(24), Gravity.CENTER)
                    setImageDrawable(activity.getDrawable(action.iconRes)?.mutate())
                    // Build 28: the holder is a white plate when focused, so
                    // the icon must turn dark with it. The stateful tint
                    // follows the holder's focus via duplicateParentState.
                    isDuplicateParentStateEnabled = true
                    imageTintList = nativeFocusAwareTintList(NativeTheme.palette.glassText)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                holder.addView(icon)
                val badge = TextView(activity).apply {
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    background = activity.getDrawable(R.drawable.native_live_badge_alert)
                    setPadding(activity.dp(5), activity.dp(1), activity.dp(5), activity.dp(1))
                    visibility = View.GONE
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP or Gravity.END,
                    )
                }
                holder.addView(badge)
                quickIconButtons[action.key] = holder
                quickIconBadges[action.key] = badge
                quickIconRow.addView(holder)
            }
        }
        actions.forEach { action ->
            val holder = quickIconButtons[action.key] ?: return@forEach
            holder.contentDescription = listOf(action.title, action.value, action.detail).filter(String::isNotBlank).joinToString(", ")
            holder.isEnabled = action.enabled
            holder.isFocusable = action.enabled
            holder.isSelected = action.selected
            holder.alpha = if (action.enabled) 1f else 0.48f
            quickIconBadges[action.key]?.apply {
                text = action.badge
                visibility = if (action.badge != null) View.VISIBLE else View.GONE
            }
            holder.setOnClickListener(if (action.enabled) View.OnClickListener {
                if (isEnabled) action.onClick()
            } else null)
            // Setting an OnClickListener can mark a View clickable; apply availability last.
            holder.isClickable = action.enabled
        }
        quickIconRow.visibility = if (actions.isEmpty()) View.GONE else View.VISIBLE
        if (focusedKey != null) {
            val remembered = quickIconRow.findViewWithTag<View>(focusedKey)?.takeIf { it.isFocusable }
            val fallback = (0 until quickIconRow.childCount).map(quickIconRow::getChildAt).firstOrNull { it.isFocusable }
            (remembered ?: fallback ?: filterButtons[filterKey])?.takeUnless { it.hasFocus() }?.requestFocus()
        }
    }

    /**
     * @param label the subtitle view to write the preview status into, or null
     * to skip status text entirely. Camera tiles pass null in stage 1 — the
     * "Preview · checked just now" line is dropped; the LIVE badge says it
     * all. Non-camera tiles pass their subtitle.
     */
    private fun loadTileImage(tile: NativeHomeTile, target: ImageView, label: TextView?) {
        val wasUnavailable = tilePreviews[target]?.takeIf { it.tile.key == tile.key }?.unavailable == true
        releaseTileImage(target)
        target.tag = tile.key
        val cameraName = tile.previewCameraName ?: run {
            // No preview camera: a hero tile must not stay faded out.
            if (target === heroImage) heroImage.alpha = 1f
            return
        }
        val cached = cachedBitmap(cameraName)
        cached?.let(target::setImageBitmap)
        if (target === heroImage && cached != null) fadeHeroImageIn()
        val binding = TilePreviewBinding(tile, target, label, imageLoadedAtMillis(cameraName), cached != null, wasUnavailable)
        tilePreviews[target] = binding
        updatePreviewLabel(binding)
        // Start the preview unconditionally: the first hero bind happens while
        // this surface is still being built (not attached to a window yet),
        // and the hero is only re-bound when its camera changes — so gating on
        // attachment here meant the hero preview never started and the tile
        // stayed blank. startTilePreview defers through doOnLayout until the
        // view is laid out, so this is safe before attachment.
        startTilePreview(binding)
    }

    private fun startTilePreview(binding: TilePreviewBinding) {
        binding.job?.cancel()
        val generation = ++binding.refreshGeneration
        // RecyclerView attaches a holder before its image has visible bounds. Wait for that
        // traversal so the first request cannot accidentally sleep for the refresh interval.
        binding.image.doOnLayout {
            binding.image.post {
                if (!closed && binding.image.isAttachedToWindow && tilePreviews[binding.image] === binding &&
                    binding.refreshGeneration == generation) {
                    refreshVisibleTile(binding)
                }
            }
        }
    }

    private fun refreshVisibleTile(binding: TilePreviewBinding) {
        binding.job = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive && !closed && tilePreviews[binding.image] === binding) {
                    if (binding.image.isShown && binding.image.getLocalVisibleRect(Rect())) {
                        val cameraName = requireNotNull(binding.tile.previewCameraName)
                        val bitmap = try {
                            refreshBitmap(cameraName, TILE_IMAGE_HEIGHT)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                        currentCoroutineContext().ensureActive()
                        if (closed || tilePreviews[binding.image] !== binding || binding.image.tag != binding.tile.key) return@repeatOnLifecycle
                        binding.unavailable = bitmap == null
                        if (bitmap != null) {
                            binding.image.setImageBitmap(bitmap)
                            binding.hasImage = true
                            binding.loadedAtMillis = imageLoadedAtMillis(cameraName) ?: System.currentTimeMillis()
                            if (binding.image === heroImage) fadeHeroImageIn()
                        }
                        updatePreviewLabel(binding)
                    }
                    delay(PREVIEW_REFRESH_MILLIS)
                }
            }
        }
    }

    private fun updatePreviewLabel(binding: TilePreviewBinding) {
        val label = binding.label ?: return
        if (binding.tile.kind != NativeHomeTileKind.CAMERA) return
        val status = cameraPreviewStatus(activity, binding.loadedAtMillis, binding.hasImage, binding.unavailable)
        if (label.text.toString() != status) label.text = status
        val favoriteSuffix = if (binding.tile.favorite) ", ${activity.getString(R.string.native_home_favorite)}" else ""
        (binding.image.parent as? View)?.contentDescription =
            "${binding.tile.title}, $status$favoriteSuffix"
    }

    private fun releaseTileImage(target: ImageView) {
        tilePreviews.remove(target)?.job?.cancel()
        target.tag = null
        target.setImageDrawable(null)
    }

    private data class TilePreviewBinding(
        val tile: NativeHomeTile,
        val image: ImageView,
        val label: TextView?,
        var loadedAtMillis: Long?,
        var hasImage: Boolean,
        var unavailable: Boolean = false,
        var job: Job? = null,
        var refreshGeneration: Long = 0,
    )

    private fun text(size: Float, bold: Boolean = false, secondary: Boolean = false) = TextView(activity).apply {
        textSize = size
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(if (secondary) NativeTheme.palette.glassSecondaryText else NativeTheme.palette.glassText)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(label: String, key: String, revealQuickAction: Boolean = false, action: () -> Unit) = text(15f).apply {
        tag = key
        text = label
        gravity = Gravity.CENTER
        // Build 28: the button is a white plate when focused, so its label
        // must turn dark with it (stateful colours, own focused state).
        setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
        isFocusable = true
        isClickable = true
        background = activity.nativeFlatFocusableBackground()
        setPadding(activity.dp(12), activity.dp(5), activity.dp(12), activity.dp(5))
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, activity.dp(38)).apply { marginEnd = activity.dp(4) }
        setOnClickListener { action() }
        onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
            view.applyNativeFocusMotion(focused, scale = BUTTON_FOCUS_SCALE)
            if (focused) revealButton(view, revealQuickAction)
        }
    }

    private fun revealButton(view: View, quickAction: Boolean) {
        val scale = if (quickAction && !NativeTheme.reducedMotion) BUTTON_FOCUS_SCALE else 1f
        val horizontal = ceil(view.width * (scale - 1f) / 2f).toInt()
        val vertical = ceil(view.height * (scale - 1f) / 2f).toInt()
        view.requestRectangleOnScreen(
            Rect(-horizontal, -vertical, view.width + horizontal, view.height + vertical),
            quickAction,
        )
    }

    private fun ViewGroup.containsDescendant(view: View?): Boolean {
        var parent = view?.parent
        while (parent is View) {
            if (parent === this) return true
            parent = parent.parent
        }
        return false
    }

    private class HomeTileAdapter(
        private val onFocused: (NativeHomeTile) -> Unit,
        private val onActivated: (NativeHomeTile) -> Unit,
        private val onOptions: (NativeHomeTile) -> Unit,
        private val onImage: (NativeHomeTile, ImageView, TextView?) -> Unit,
        private val onRecycled: (ImageView) -> Unit,
        private val onAttached: (ImageView) -> Unit,
        private val onDetached: (ImageView) -> Unit,
        private val revealOnFocus: (View) -> Boolean,
        /** Fixed item width for horizontal rails; null lets the grid manager size items. */
        private val fixedItemWidthDp: Int? = null,
    ) : ListAdapter<NativeHomeTile, TileHolder>(DIFF) {
        init { setHasStableIds(true) }
        override fun getItemId(position: Int): Long = stableNativeItemId(getItem(position).key)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TileHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.native_home_tile, parent, false)
            fixedItemWidthDp?.let { widthDp ->
                view.layoutParams = RecyclerView.LayoutParams(
                    parent.context.dp(widthDp),
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            return TileHolder(view)
        }
        override fun onBindViewHolder(holder: TileHolder, position: Int) {
            holder.bind(getItem(position), onFocused, onActivated, onOptions, onImage, revealOnFocus)
        }
        override fun onViewAttachedToWindow(holder: TileHolder) {
            super.onViewAttachedToWindow(holder)
            onAttached(holder.image)
        }
        override fun onViewDetachedFromWindow(holder: TileHolder) {
            onDetached(holder.image)
            super.onViewDetachedFromWindow(holder)
        }
        override fun onViewRecycled(holder: TileHolder) {
            onRecycled(holder.image)
            holder.itemView.animate().cancel()
            holder.itemView.scaleX = 1f
            holder.itemView.scaleY = 1f
            holder.itemView.translationZ = 0f
            super.onViewRecycled(holder)
        }
        companion object {
            private val DIFF = object : DiffUtil.ItemCallback<NativeHomeTile>() {
                override fun areItemsTheSame(oldItem: NativeHomeTile, newItem: NativeHomeTile) = oldItem.key == newItem.key
                override fun areContentsTheSame(oldItem: NativeHomeTile, newItem: NativeHomeTile) = oldItem == newItem
            }
        }
    }

    private class TileHolder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.native_home_tile_image)
        private val title: TextView = view.findViewById(R.id.native_home_tile_title)
        private val subtitle: TextView = view.findViewById(R.id.native_home_tile_subtitle)
        private val liveBadge: TextView = view.findViewById(R.id.native_home_tile_live_badge)

        fun bind(
            tile: NativeHomeTile,
            onFocused: (NativeHomeTile) -> Unit,
            onActivated: (NativeHomeTile) -> Unit,
            onOptions: (NativeHomeTile) -> Unit,
            onImage: (NativeHomeTile, ImageView, TextView?) -> Unit,
            revealOnFocus: (View) -> Boolean,
        ) {
            // Build 30: focus is a white outline around the whole tile, not
            // a filled plate — the plate showed behind the title/subtitle
            // below the image as a large white bar. The titles stay near-
            // white on the dimmed wallpaper, as before build 28; the red
            // LIVE badge is unchanged.
            itemView.background = itemView.context.nativeTileFocusableBackground()
            image.background = itemView.context.nativeGlassPanelBackground()
            image.clipToOutline = true
            title.setTextColor(NativeTheme.palette.glassText)
            subtitle.setTextColor(NativeTheme.palette.glassSecondaryText)
            itemView.tag = tile.key
            itemView.contentDescription = listOf(
                tile.title,
                tile.subtitle,
                if (tile.favorite) itemView.context.getString(R.string.native_home_favorite) else null,
            ).filter { !it.isNullOrBlank() }.joinToString(", ")
            title.text = if (tile.favorite) "★ ${tile.title}" else tile.title
            subtitle.text = tile.subtitle
            // Stage 1: camera tiles show a LIVE badge and no status line; the
            // subtitle is hidden when empty (camera health messages still show).
            subtitle.visibility = if (tile.subtitle.isBlank()) View.GONE else View.VISIBLE
            liveBadge.visibility = if (tile.kind == NativeHomeTileKind.CAMERA) View.VISIBLE else View.GONE
            if (tile.kind == NativeHomeTileKind.CAMERA) {
                liveBadge.text = "● ${itemView.context.getString(R.string.native_live_badge)}"
            }
            onImage(tile, image, if (tile.kind == NativeHomeTileKind.CAMERA) null else subtitle)
            itemView.setOnClickListener { onActivated(tile) }
            itemView.setOnLongClickListener { onOptions(tile); true }
            itemView.onFocusChangeListener = View.OnFocusChangeListener { focusedView, focused ->
                focusedView.applyNativeFocusMotion(focused)
                if (focused) {
                    onFocused(tile)
                    // Decide synchronously while bookmark focus restoration owns the
                    // request; its suppression ends before a posted reveal would run.
                    if (revealOnFocus(focusedView)) focusedView.post {
                        if (focusedView.hasFocus()) focusedView.requestRectangleOnScreen(
                            Rect(0, 0, focusedView.width, focusedView.height), false,
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val BUTTON_FOCUS_SCALE = 1.06f
        const val GRID_COLUMNS = 3
        const val TILE_IMAGE_HEIGHT = 320
        const val PREVIEW_REFRESH_MILLIS = 10_000L
        /** Header (title + filter chips + quick icons + clock) height, for the hero fit. */
        const val HEADER_HEIGHT_DP = 96
        /** Content-host vertical padding: 28dp top + 28dp bottom (see
         * native_opah_root.xml / setContentInsets in
         * NativeOpahController). The Home surface is that much shorter
         * than the screen, so hero heights must be sized against the
         * viewport minus this padding, not the full display height. */
        const val HOST_VERTICAL_PADDING_DP = 56
        /** Clearance kept below the hero (single camera) or the rail
         * (several cameras) so the bottom of the camera area — and a
         * focused tile's white outline, which scales 1.06x past the tile
         * bounds — never sits flush with, or past, the screen's bottom
         * edge. */
        const val BOTTOM_CLEARANCE_DP = 16
        /** Top margin of the hero below the header. */
        const val HERO_TOP_MARGIN_DP = 16
        /** Top margin of the camera rail below the hero. */
        const val RAIL_TOP_MARGIN_DP = 8
        /** Horizontal camera rail height (320dp tiles are 184dp tall in XML). */
        const val RAIL_HEIGHT_DP = 208
        /** Fixed width of each camera tile in the horizontal rail. */
        const val RAIL_TILE_WIDTH_DP = 320
    }
}
