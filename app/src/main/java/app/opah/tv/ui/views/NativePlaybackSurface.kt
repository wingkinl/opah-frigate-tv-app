package app.opah.tv.ui.views

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.os.Bundle
import android.text.TextUtils
import android.view.FocusFinder
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.activity.ComponentActivity
import androidx.core.view.isEmpty
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.opah.tv.OpahApplication
import app.opah.tv.PictureInPictureRequest
import app.opah.tv.R
import app.opah.tv.BuildConfig
import app.opah.tv.pipAspectRatio
import app.opah.tv.playback.LivePlaybackOptions
import app.opah.tv.playback.LivePlayer
import app.opah.tv.playback.LivePlayerFactory
import app.opah.tv.playback.PlaybackKind
import app.opah.tv.playback.PlaybackRequest
import app.opah.tv.playback.RecordedPlayerFactory
import app.opah.tv.playback.compatibility.AudioMode
import app.opah.tv.playback.compatibility.ClassifiedPlaybackFailure
import app.opah.tv.playback.compatibility.DecoderMode
import app.opah.tv.playback.compatibility.PlaybackCandidate
import app.opah.tv.playback.compatibility.PlaybackCompatibilityState
import app.opah.tv.playback.compatibility.PlaybackResult
import app.opah.tv.playback.compatibility.PlaybackTerminalCause
import app.opah.tv.playback.compatibility.PlaybackSnapshotPresentationOutcome
import app.opah.tv.playback.compatibility.FailureCategory
import app.opah.tv.playback.compatibility.PlaybackDiagnosticCode
import app.opah.tv.playback.compatibility.isMissingRtspSetup
import app.opah.tv.playback.media3.DefaultMedia3PlaybackFailureClassifier
import app.opah.tv.playback.media3.classify
import app.opah.tv.playback.compatibility.TransportMode
import app.opah.tv.playback.media3.PlayerViewMedia3VideoOutputTarget
import app.opah.tv.ui.DOCUMENTATION_URI_PREFIX
import app.opah.tv.ui.DocumentationSupport
import app.opah.tv.ui.boundedSeekPosition
import app.opah.tv.playback.media3.SingleLivePlaybackRequestId
import app.opah.tv.playback.media3.SingleLivePlaybackSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class NativePlaybackControl(
    val key: String,
    val label: String,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

internal data class NativeLiveRecoveryActions(
    val retry: (() -> Unit)? = null,
    val chooseStream: (() -> Unit)? = null,
    val tryHttps: (() -> Unit)? = null,
    val chooseConnection: (() -> Unit)? = null,
)

/** One recent event for the live camera, shown in the right-hand event rail. */
internal data class NativeLiveEventItem(
    val id: String,
    val timeLabel: String,
    val label: String,
    val thumbnail: NativeThumbnailRequest? = null,
    val onClick: () -> Unit,
)

/** Route and stream facts the controller knows; the surface adds the live failure itself. */
internal data class NativeLivePlaybackDiagnostics(
    val rtspRoute: String,
    val configuredRoute: String,
    val mseUrl: String?,
    val streamDetails: List<String>,
)

internal enum class NativePlaybackControlPlacement { CONTEXT, MORE }

internal fun nativePlaybackControlPlacement(@Suppress("UNUSED_PARAMETER") key: String): NativePlaybackControlPlacement =
    NativePlaybackControlPlacement.CONTEXT

internal fun nativePlaybackResizeMode(stretched: Boolean): Int = if (stretched) {
    AspectRatioFrameLayout.RESIZE_MODE_FILL
} else {
    AspectRatioFrameLayout.RESIZE_MODE_FIT
}

internal const val AUTOMATIC_REVIEW_WATCH_MILLIS = 8_000L

/** Live chrome fades out after 4s of no remote input; the fade itself is 200ms. */
private const val CHROME_AUTO_HIDE_MILLIS = 4_000L
private const val CHROME_FADE_MILLIS = 200L

private val playbackMediaKeys = setOf(
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
    KeyEvent.KEYCODE_MEDIA_PLAY,
    KeyEvent.KEYCODE_MEDIA_PAUSE,
    KeyEvent.KEYCODE_MEDIA_REWIND,
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
)

internal fun automaticReviewWatchThresholdMillis(durationMillis: Long?): Long =
    durationMillis?.takeIf { it > 0L }?.coerceAtMost(AUTOMATIC_REVIEW_WATCH_MILLIS)
        ?: AUTOMATIC_REVIEW_WATCH_MILLIS

internal fun watchedEnoughForAutomaticReview(watchedMillis: Long, durationMillis: Long?): Boolean =
    watchedMillis >= automaticReviewWatchThresholdMillis(durationMillis)

internal data class NativeTimelineRange(val positionMillis: Long = 0L, val durationMillis: Long? = null, val seekable: Boolean = false)

internal class NativeTimelineAccessibility(
    private val range: () -> NativeTimelineRange,
    private val seekBy: (Long) -> Unit,
) : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = "android.widget.SeekBar"
        val state = range()
        val duration = state.durationMillis?.takeIf { it > 0L } ?: return
        val position = state.positionMillis.coerceIn(0L, duration)
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, 0f, duration / 1_000f, position / 1_000f,
        )
        if (host.isEnabled && state.seekable) {
            if (position < duration) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            if (position > 0L) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }
    }

    override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
        val offset = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 10_000L
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -10_000L
            else -> return super.performAccessibilityAction(host, action, args)
        }
        val state = range()
        val duration = state.durationMillis?.takeIf { it > 0L } ?: return false
        if (!host.isEnabled || !state.seekable || (offset > 0L && state.positionMillis >= duration) ||
            (offset < 0L && state.positionMillis <= 0L)) return false
        seekBy(offset)
        return true
    }
}

/** Content-sized live chrome remains bounded by the TV safe area. */
private class NativePlaybackOverlayColumn @JvmOverloads constructor(
    context: Context,
    minimumDp: Int = 0,
    private val maximumDp: Int? = null,
) : LinearLayout(context) {
    init { minimumWidth = context.dp(minimumDp) }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maximum = maximumDp?.let(context::dp)
        val mode = MeasureSpec.getMode(widthMeasureSpec)
        val boundedWidth = if (maximum != null && mode != MeasureSpec.EXACTLY) {
            val available = if (mode == MeasureSpec.UNSPECIFIED) maximum else MeasureSpec.getSize(widthMeasureSpec)
            MeasureSpec.makeMeasureSpec(minOf(available, maximum), MeasureSpec.AT_MOST)
        } else widthMeasureSpec
        super.onMeasure(boundedWidth, heightMeasureSpec)
    }
}

@UnstableApi
@SuppressLint("ViewConstructor")
internal class NativePlaybackSurface(
    private val activity: ComponentActivity,
    val request: PlaybackRequest,
    private val preferRtpTcp: Boolean,
    startMuted: Boolean,
    private val diagnosticsEnabled: Boolean = false,
    private val autoHidePlayerControls: Boolean = true,
    private val liveDiagnostics: NativeLivePlaybackDiagnostics? = null,
    initialControls: List<NativePlaybackControl> = emptyList(),
    initialActionMessage: String? = null,
    pictureInPictureAvailable: Boolean = false,
    private val onEnterPictureInPicture: (PictureInPictureRequest) -> Boolean = { false },
    private val onCompatibilityTestStatus: (String) -> Unit = {},
    private val onClose: () -> Unit,
    private val onAutomaticReviewWatchThresholdReached: () -> Unit = {},
    private val onPlaybackEnded: () -> Unit = {},
    initialFeedbackPending: Boolean = false,
    initialLiveRecoveryActions: NativeLiveRecoveryActions = NativeLiveRecoveryActions(),
    private val prepareHttpLive: suspend (PlaybackRequest) -> app.opah.tv.playback.AuthenticatedHttpLive? = { null },
    private val httpsPlayerFactory: (app.opah.tv.playback.AuthenticatedHttpLive, app.opah.tv.playback.media3.ExclusiveVideoOutputLease) -> app.opah.tv.playback.HttpsLivePlayer =
        { live, lease -> app.opah.tv.playback.HttpsLivePlayer(activity, (activity.application as OpahApplication).container.httpClient, lease, live.isAuthorized,
            localTransport = live.localTransport) },
    private val livePlayerFactory: LivePlayerFactory = (activity.application as OpahApplication).container.livePlayerFactory,
    private val openLiveSession: suspend (SingleLivePlaybackRequestId, PlayerViewMedia3VideoOutputTarget, Boolean) -> SingleLivePlaybackSession =
        { id, output, videoOnly -> (activity.application as OpahApplication).container.singleLivePlaybackCoordinator.open(id, output, videoOnly) },
    private val recordedPlayerFactory: (Context, okhttp3.OkHttpClient, Boolean) -> ExoPlayer = RecordedPlayerFactory::create,
    private val onLoadEventThumbnail: (NativeThumbnailRequest, ImageView) -> Unit = { _, _ -> },
) : FrameLayout(activity) {
    private val application = activity.application as OpahApplication
    private val documentationPlayback = BuildConfig.DOCUMENTATION_MODE &&
        request.uri.startsWith(DOCUMENTATION_URI_PREFIX)
    private val playerView = PlayerView(activity).apply {
        useController = false
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        isFocusable = false
        setBackgroundColor(Color.BLACK)
    }
    private val documentationImage = if (documentationPlayback) {
        ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            val cameraName = request.cameraName
                ?: request.uri.removePrefix(DOCUMENTATION_URI_PREFIX).substringBefore('?')
            setImageBitmap(DocumentationSupport.images(activity).camera(cameraName)?.bitmap)
            contentDescription = activity.getString(R.string.native_playback_doc_scene)
        }
    } else {
        null
    }
    private val title = TextView(activity).apply {
        setTextColor(Color.WHITE)
        textSize = 20f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setShadowLayer(5f, 0f, 2f, Color.BLACK)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        text = request.title
    }
    private val status = TextView(activity).apply {
        setTextColor(0xFFD7E1EE.toInt())
        textSize = 13f
        maxLines = 2
        text = request.detail ?: activity.getString(if (request.kind == PlaybackKind.LIVE) R.string.playback_context_live else R.string.playback_context_recording)
        setShadowLayer(5f, 0f, 2f, Color.BLACK)
    }

    /**
     * Sets the status line text and makes sure the line is visible. The line is hidden only
     * while live playback is playing (see the STATE_READY branch below), where the red ● 直播
     * badge already says it; every other status message must be visible.
     */
    private fun setStatusText(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
    }

    private fun setStatusText(@StringRes resId: Int) {
        status.setText(resId)
        status.visibility = View.VISIBLE
    }
    /** Stage 2 live top chips: red LIVE badge beside the camera name. */
    private val liveBadge = TextView(activity).apply {
        text = "● ${activity.getString(R.string.native_live_badge)}"
        textSize = 13f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(Color.WHITE)
        background = activity.getDrawable(R.drawable.native_live_badge_alert)
        setPadding(activity.dp(8), activity.dp(4), activity.dp(8), activity.dp(4))
    }
    /** Stage 2 live top chips: the clock, same 24-hour format as the home header. */
    private val clockView = TextClock(activity).apply {
        format12Hour = "h:mm a"
        format24Hour = "HH:mm"
        textSize = 28f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(Color.WHITE)
        gravity = Gravity.END
        // The glass is far more translucent than the old overlay, so the
        // clock needs the same shadow the title and status use.
        setShadowLayer(5f, 0f, 2f, Color.BLACK)
    }
    private val progress = TextView(activity).apply {
        // Build 28: the timeline strip is a white plate when focused, so
        // the time label must turn dark with it (stateful colours follow
        // the strip's focus via duplicateParentState).
        isDuplicateParentStateEnabled = true
        setTextColor(nativeFocusAwareTextColors(0xFFD7E1EE.toInt()))
        textSize = 12f
        setShadowLayer(5f, 0f, 2f, Color.BLACK)
        visibility = if (request.kind == PlaybackKind.RECORDED) View.VISIBLE else View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val primaryControls = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        clipChildren = false
    }
    private val contextControls = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        clipChildren = false
        visibility = View.GONE
    }
    private val mainControlRow = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        clipChildren = false
    }
    private val mainControlScroller = HorizontalScrollView(activity).apply {
        isFocusable = false
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_NEVER
        isHorizontalScrollBarEnabled = false
        clipChildren = false
        clipToPadding = false
        setPadding(0, activity.dp(3), 0, activity.dp(3))
        addView(mainControlRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }
    private val moreControls = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }
    private val moreScroller = HorizontalScrollView(activity).apply {
        isFocusable = false
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_NEVER
        isHorizontalScrollBarEnabled = false
        visibility = View.GONE
        addView(moreControls, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }
    private val actionMessage = TextView(activity).apply {
        setTextColor(0xFFE6F0FB.toInt())
        textSize = 12f
        gravity = Gravity.CENTER
        visibility = View.GONE
        setPadding(activity.dp(10), activity.dp(6), activity.dp(10), activity.dp(6))
    }
    private val controlHint = TextView(activity).apply {
        setTextColor(0xFFE6F0FB.toInt())
        textSize = 12f
        gravity = Gravity.CENTER
        minHeight = activity.dp(20)
        maxWidth = activity.dp(320)
        setLines(2)
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }
    private val timeline = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        max = 1_000
        progressTintList = ColorStateList.valueOf(NativeTheme.palette.focus)
        progressBackgroundTintList = ColorStateList.valueOf(0xFF586575.toInt())
    }
    private val progressStrip = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = if (request.kind == PlaybackKind.RECORDED) View.VISIBLE else View.GONE
        isFocusable = request.kind == PlaybackKind.RECORDED
        isClickable = request.kind == PlaybackKind.RECORDED
        tag = "recorded:timeline"
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        background = activity.nativeFlatOverlayFocusableBackground()
        contentDescription = activity.getString(R.string.native_playback_timeline_a11y)
        accessibilityDelegate = NativeTimelineAccessibility({ timelineRange }, ::seekBy)
        setPadding(activity.dp(10), 0, activity.dp(10), activity.dp(3))
        setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN || request.kind != PlaybackKind.RECORDED) {
                return@setOnKeyListener false
            }
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { seekBy(-10_000L); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { seekBy(10_000L); true }
                else -> false
            }
        }
        setOnClickListener { togglePlayback() }
        onFocusChangeListener = OnFocusChangeListener { _, focused ->
            if (focused) controlHint.setText(R.string.native_playback_seek_help)
        }
        addView(progress, LinearLayout.LayoutParams(activity.dp(92), LayoutParams.WRAP_CONTENT))
        addView(
            timeline,
            LinearLayout.LayoutParams(0, activity.dp(3), 1f).apply { marginStart = activity.dp(8) },
        )
    }
    private val diagnostics = TextView(activity).apply {
        setTextColor(0xFFE6F0FB.toInt())
        // TV-readable: 16sp body text, wide enough for route and error lines.
        textSize = 16f
        background = activity.nativeLiquidGlassBackground()
        // The glass is far more translucent than the old overlay, so the
        // text needs the same shadow the title and status use.
        setShadowLayer(5f, 0f, 2f, Color.BLACK)
        setPadding(activity.dp(14), activity.dp(10), activity.dp(14), activity.dp(10))
        maxWidth = activity.dp(760)
        visibility = View.GONE
    }
    private var player: ExoPlayer? = null
    private var liveJob: Job? = null
    private var httpsBackend: app.opah.tv.playback.HttpsLivePlayer? = null
    private var directPlaybackJob: Job? = null
    private var directLivePlayer: LivePlayer? = null
    private var recordedPositionMillis = 0L
    private var recordedPlayWhenReady = true
    private var progressJob: Job? = null
    private var muted = startMuted
    private var compatibilityTestExitScheduled = false
    private var playbackEndedReported = false
    private var automaticReviewThresholdReported = false
    private var watchedPlaybackMillis = 0L
    private var lastWatchSampleElapsedRealtime: Long? = null
    private var documentationPositionMillis =
        if (documentationPlayback) DocumentationSupport.data.nativePlaybackPositionMillis() else 0L
    private var timelineRange = NativeTimelineRange()
    private val documentationDurationMillis =
        if (documentationPlayback) DocumentationSupport.data.nativePlaybackDurationMillis() else 0L
    private var pictureInPictureReady = false
    private var pictureInPictureActive = false
    private var chromeVisible = true
    private var moreExpanded = false
    private var diagnosticsVisible = false
    private var chromeHideJob: Job? = null
    private val heldKeys = mutableSetOf<Int>()
    private var revealKey: Int? = null
    private var selectTarget: View? = null
    private var interactionOverlayOpen = false
    private var closed = false
    private var feedbackPending = initialFeedbackPending
    private var liveRecoveryActions = initialLiveRecoveryActions
    private var automaticConnectionActive = false
    private var liveConnectionPreparing = false
    private val allowPictureInPicture = pictureInPictureAvailable
    private var setupRecoveryVisible = false
    private var recoveryBackOnly = false
    private var recoverySizeOnly = false
    private val dynamicButtons = linkedMapOf<String, TextView>()
    /** Live bar buttons rendered with an icon above a short text label. */
    private val labeledControlButtons = mutableSetOf<TextView>()
    private val coordinatorOwned = request.kind == PlaybackKind.LIVE &&
        (request.liveCompatibilityRequestId != null || request.httpsLiveRequestId != null)
    private val playPause = controlButton(activity.getString(R.string.playback_controls_pause), R.drawable.ic_pause, activity.getString(R.string.native_playback_pause_playback), emphasized = true, labeled = request.kind == PlaybackKind.LIVE) {
        togglePlayback()
    }
    private val seekBack = controlButton(activity.getString(R.string.native_playback_10_sec), R.drawable.ic_replay, activity.getString(R.string.playback_controls_back_10)) { seekBy(-10_000L) }.apply {
        visibility = if (request.kind == PlaybackKind.RECORDED) View.VISIBLE else View.GONE
    }
    private val seekForward = controlButton(activity.getString(R.string.native_playback_10_sec), R.drawable.ic_forward, activity.getString(R.string.playback_controls_forward_10)) { seekBy(10_000L) }.apply {
        visibility = if (request.kind == PlaybackKind.RECORDED) View.VISIBLE else View.GONE
    }
    private val audio = controlButton(
        if (muted) activity.getString(R.string.monitor_muted) else activity.getString(R.string.native_playback_audio_label),
        if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_on,
        if (muted) activity.getString(R.string.playback_mute_turn_on_audio) else activity.getString(R.string.playback_mute_audio),
        labeled = request.kind == PlaybackKind.LIVE,
    ) { toggleAudio() }
    private val retry = controlButton(activity.getString(R.string.review_retry), R.drawable.ic_retry, activity.getString(R.string.native_playback_try_again_playback), labeled = request.kind == PlaybackKind.LIVE) { retryPlayback() }.apply {
        visibility = View.GONE
    }
    private val pictureInPicture = controlButton(
        activity.getString(R.string.native_playback_pip_short),
        R.drawable.ic_picture_in_picture,
        activity.getString(R.string.native_camgroup_pip),
        labeled = request.kind == PlaybackKind.LIVE,
    ) { enterPictureInPicture() }.apply {
        isEnabled = false
        alpha = 0.45f
        visibility = if (pictureInPictureAvailable && request.kind == PlaybackKind.LIVE) View.VISIBLE else View.GONE
    }
    private val diagnosticButton = controlButton(
        activity.getString(R.string.native_playback_info),
        R.drawable.ic_playback_info,
        activity.getString(R.string.playback_controls_show_info),
        labeled = request.kind == PlaybackKind.LIVE,
    ) { toggleDiagnostics() }.apply {
        visibility = if (diagnosticsEnabled) View.VISIBLE else View.GONE
    }
    private val moreButton = controlButton(activity.getString(R.string.clips_more), R.drawable.ic_more, activity.getString(R.string.native_playback_more_actions)) { toggleMoreControls() }.apply {
        tag = "more"
        visibility = View.GONE
    }
    private val recoveryChooseStream = controlButton(activity.getString(R.string.home_stream_label), R.drawable.ic_videocam, activity.getString(R.string.native_choose_another_stream), labeled = request.kind == PlaybackKind.LIVE) {
        liveRecoveryActions.chooseStream?.invoke()
    }.apply { tag = "playback:recovery-stream" }
    private val recoveryRetry = controlButton(activity.getString(R.string.native_try_again), R.drawable.ic_retry, activity.getString(R.string.native_try_again), labeled = request.kind == PlaybackKind.LIVE) {
        liveRecoveryActions.retry?.invoke()
    }.apply { tag = "playback:recovery-retry" }
    private val recoveryHttps = controlButton(activity.getString(R.string.settings_page_connection), R.drawable.ic_videocam, activity.getString(R.string.native_playback_try_another_connection), labeled = request.kind == PlaybackKind.LIVE) { liveRecoveryActions.tryHttps?.invoke() }
        .apply { tag = "playback:recovery-https" }
    private val recoveryConnection = controlButton(activity.getString(R.string.settings_page_connection), R.drawable.ic_videocam, activity.getString(R.string.native_playback_choose_another_connection), labeled = request.kind == PlaybackKind.LIVE) { liveRecoveryActions.chooseConnection?.invoke() }
        .apply { tag = "playback:recovery-connection" }
    /**
     * Failed-state Info: the primary bar (which holds the main Info button)
     * is replaced by this recovery bar once the stream gives up, so without
     * this button the diagnostics overlay — the only way to read the Last
     * error / Player error — is unreachable in the failed state. It opens
     * the same overlay as the main Info button (toggleDiagnostics).
     */
    private val recoveryDiagnostics = controlButton(activity.getString(R.string.native_playback_info), R.drawable.ic_playback_info, activity.getString(R.string.playback_controls_show_info), labeled = request.kind == PlaybackKind.LIVE) { toggleDiagnostics() }
        .apply { tag = "playback:recovery-diagnostics" }
    private val recoveryBack = controlButton(activity.getString(R.string.settings_back), R.drawable.ic_arrow_back, activity.getString(R.string.settings_back), labeled = request.kind == PlaybackKind.LIVE, action = onClose)
        .apply { tag = "playback:recovery-back" }
    private val recoveryControls = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        addView(recoveryHttps)
        addView(recoveryChooseStream)
        addView(recoveryRetry)
        addView(recoveryConnection)
        addView(recoveryDiagnostics)
        addView(recoveryBack)
    }
    /** Stage 2 live event rail: recent events for this camera, right edge.
     *  The list lives inside a scroll wrapper; the slim collapsed indicator
     *  is the always-visible affordance (see below). */
    private val eventRail = LinearLayout(activity).apply {
        tag = "playback:event-rail"
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(activity.dp(10), activity.dp(6), activity.dp(10), activity.dp(6))
        layoutParams = FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }
    /** Vertically scrollable holder for the event list; height is bounded by
     *  the layout margins so it never overlaps the bottom toolbar. */
    private val eventRailScroll = ScrollView(activity).apply {
        tag = "playback:event-rail-scroll"
        background = activity.nativeLiquidGlassBackground()
        addView(eventRail)
        visibility = View.GONE
    }
    private val eventRailBadge = TextView(activity).apply {
        textSize = 18f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setShadowLayer(
            activity.dp(2).toFloat(),
            0f,
            activity.dp(1).toFloat(),
            0xCC000000.toInt(),
        )
    }
    /** Slim collapsed event indicator: a narrow right-edge strip with the
     *  event count. It is part of the chrome, so it auto-hides with the
     *  rest of it while playing and comes back on any remote press.
     *  Focusing it (or pressing Right with nowhere else to go) expands
     *  the full rail. */
    private val eventRailCollapsed = LinearLayout(activity).apply {
        tag = "playback:event-rail-collapsed"
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        // Build 28: the collapsed rail is a focusable glass strip — focused
        // it is the white plate (no orange ring). Its label flips to dark
        // with the plate via the stateful colours below.
        background = activity.nativeLiquidGlassFocusableBackground()
        setPadding(activity.dp(8), activity.dp(12), activity.dp(8), activity.dp(12))
        isFocusable = true
        isClickable = true
        contentDescription = activity.getString(R.string.native_playback_show_events)
        visibility = View.GONE
        addView(
            TextView(activity).apply {
                text = activity.getString(R.string.native_playback_events)
                textSize = 13f
                isDuplicateParentStateEnabled = true
                setTextColor(nativeFocusAwareTextColors(Color.WHITE))
                gravity = Gravity.CENTER
                setShadowLayer(
                    activity.dp(2).toFloat(),
                    0f,
                    activity.dp(1).toFloat(),
                    0xCC000000.toInt(),
                )
            },
        )
        addView(eventRailBadge)
        onFocusChangeListener = OnFocusChangeListener { view, focused ->
            view.applyNativeFocusMotion(focused)
            if (focused) setEventRailExpanded(true)
        }
        setOnClickListener { setEventRailExpanded(true) }
    }
    private var eventRailExpanded = false
    private var liveEventItems: List<NativeLiveEventItem> = emptyList()
    /** Last failure captured from the playback session, for the Info overlay. */
    private var lastCompatibilityFailure: String? = null
    private var lastAttemptLabel: String? = null
    private var lastPlayerError: String? = null
    private var lastHttpsFailure: String? = null
    private val topPanel: LinearLayout
    private val bottomPanel: LinearLayout

    init {
        setBackgroundColor(Color.BLACK)
        isFocusable = true
        addView(playerView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        documentationImage?.let { image ->
            addView(image, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        // Stage 2 live header: glass chips over edge-to-edge video — a camera
        // chip (red LIVE badge + name + status) on the left, the clock on the
        // right. Recordings keep the single heading panel.
        val isLive = request.kind == PlaybackKind.LIVE
        if (isLive) {
            title.textSize = 28f
            status.textSize = 16f
        }
        topPanel = if (isLive) {
            LinearLayout(activity).apply {
                tag = "playback:heading"
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    NativePlaybackOverlayColumn(activity, minimumDp = 220, maximumDp = 680).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(activity.dp(18), activity.dp(12), activity.dp(18), activity.dp(12))
                        background = activity.nativeLiquidGlassBackground()
                        addView(
                            LinearLayout(activity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                addView(liveBadge)
                                addView(
                                    title,
                                    LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                                        marginStart = activity.dp(10)
                                    },
                                )
                            },
                        )
                        addView(status)
                    },
                    LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT),
                )
                // Spacer pushes the clock chip to the right edge.
                addView(View(activity), LinearLayout.LayoutParams(0, 0, 1f))
                addView(
                    LinearLayout(activity).apply {
                        background = activity.nativeLiquidGlassBackground()
                        setPadding(activity.dp(18), activity.dp(12), activity.dp(18), activity.dp(12))
                        addView(clockView)
                    },
                    LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT),
                )
            }
        } else {
            NativePlaybackOverlayColumn(activity, minimumDp = 220, maximumDp = 680).apply {
                tag = "playback:heading"
                orientation = LinearLayout.VERTICAL
                setPadding(activity.dp(18), activity.dp(12), activity.dp(18), activity.dp(12))
                background = activity.nativeLiquidGlassBackground()
                addView(title)
                addView(status)
            }
        }
        addView(
            topPanel,
            LayoutParams(
                if (isLive) LayoutParams.MATCH_PARENT else activity.dp(680),
                LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ).apply {
                topMargin = activity.dp(24)
                marginStart = activity.dp(36)
                marginEnd = activity.dp(36)
            },
        )
        mainControlRow.addView(controlButton(
            if (isLive) activity.getString(R.string.native_playback_exit) else activity.getString(R.string.settings_back),
            R.drawable.ic_arrow_back,
            if (isLive) activity.getString(R.string.native_playback_exit) else activity.getString(R.string.settings_back),
            labeled = isLive,
            action = onClose,
        ).apply { tag = "playback:back" })
        mainControlRow.addView(contextControls)
        mainControlRow.addView(primaryControls)
        primaryControls.addView(seekBack)
        primaryControls.addView(playPause)
        primaryControls.addView(seekForward)
        primaryControls.addView(audio)
        primaryControls.addView(retry)
        primaryControls.addView(pictureInPicture)
        primaryControls.addView(diagnosticButton)
        primaryControls.addView(moreButton)
        bottomPanel = NativePlaybackOverlayColumn(activity, minimumDp = 320).apply {
            tag = "playback:controls"
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(activity.dp(16), activity.dp(8), activity.dp(16), activity.dp(10))
            background = activity.nativeLiquidGlassBackground()
            clipChildren = false
            addView(
                actionMessage,
                LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
            )
            addView(progressStrip, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(controlHint, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(moreScroller, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(mainControlScroller, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(recoveryControls, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(
            bottomPanel,
            LayoutParams(if (request.kind == PlaybackKind.LIVE) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                marginStart = activity.dp(36)
                marginEnd = activity.dp(36)
                bottomMargin = activity.dp(24)
            },
        )
        addView(
            diagnostics,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                // Live: sit below the clock chip instead of covering it.
                topMargin = if (request.kind == PlaybackKind.LIVE) activity.dp(108) else activity.dp(24)
                marginEnd = activity.dp(36)
            },
        )
        addView(
            eventRailCollapsed,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = activity.dp(16)
            },
        )
        addView(
            eventRailScroll,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.END).apply {
                // Bounded above the bottom toolbar and below the top chips,
                // so the expanded rail can never cover either.
                topMargin = activity.dp(112)
                bottomMargin = activity.dp(170)
                marginEnd = activity.dp(36)
            },
        )
        if (documentationPlayback) {
            startDocumentationPlayback()
        } else if (request.httpsLiveRequestId != null) {
            startHttpsPlayback()
        } else if (request.kind == PlaybackKind.LIVE && request.liveCompatibilityRequestId != null) {
            startCompatibilityPlayback(request.liveCompatibilityRequestId)
        } else {
            directPlaybackJob = activity.lifecycleScope.launch {
                activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    try {
                        startDirectPlayback()
                        awaitCancellation()
                    } finally {
                        releaseDirectPlayback()
                    }
                }
            }
        }
        updateControls(initialControls, initialActionMessage, initialFeedbackPending)
        updateDiagnostics()
        if (request.compatibilityTest) {
            bottomPanel.visibility = View.GONE
        } else {
            primaryControls.post { if (!setupRecoveryVisible) playPause.requestFocus() }
        }
    }

    fun updateLiveRecoveryActions(actions: NativeLiveRecoveryActions) {
        liveRecoveryActions = actions
        recoveryChooseStream.visibility = if (actions.chooseStream == null || recoveryBackOnly) View.GONE else View.VISIBLE
        recoveryRetry.visibility = if (actions.retry == null || recoveryBackOnly || recoverySizeOnly) View.GONE else View.VISIBLE
        recoveryHttps.visibility = if (actions.tryHttps == null || recoveryBackOnly || recoverySizeOnly) View.GONE else View.VISIBLE
        recoveryConnection.visibility = if (actions.chooseConnection == null || recoveryBackOnly || recoverySizeOnly) View.GONE else View.VISIBLE
        // The Info button follows the same back-only rule as the other
        // recovery actions, and its selected state tracks the overlay so it
        // reads correctly if the overlay was already open when the stream
        // failed (or when actions are refreshed while it is showing).
        recoveryDiagnostics.visibility = if (!diagnosticsEnabled || recoveryBackOnly) View.GONE else View.VISIBLE
        recoveryDiagnostics.isSelected = diagnosticsVisible
        if (setupRecoveryVisible && findFocus()?.takeIf {
                recoveryControls.isAncestorOf(it) && it.isShown && it.isEnabled && it.isFocusable
            } == null
        ) focusRecovery()
    }

    private fun showSetupRecovery(visible: Boolean, backOnly: Boolean = false) {
        val newlyVisible = visible && !setupRecoveryVisible
        recoveryBackOnly = backOnly
        setupRecoveryVisible = visible && !request.compatibilityTest
        recoveryControls.visibility = if (setupRecoveryVisible) View.VISIBLE else View.GONE
        mainControlScroller.visibility = if (setupRecoveryVisible) View.GONE else View.VISIBLE
        if (setupRecoveryVisible) {
            moreExpanded = false
            moreScroller.visibility = View.GONE
            pictureInPictureReady = false
            updateLiveRecoveryActions(liveRecoveryActions)
            showChrome(requestFocus = false)
            if (newlyVisible) recoveryControls.post { if (!closed && setupRecoveryVisible && !interactionOverlayOpen) focusRecovery() }
        }
    }

    private fun focusRecovery() {
        (recoveryControls.firstEnabledFocusableChild() ?: recoveryBack).requestFocus()
    }

    fun updateControls(updated: List<NativePlaybackControl>, message: String?, feedbackPending: Boolean = false) {
        val messageChanged = actionMessage.text.toString() != message.orEmpty()
        val pendingChanged = this.feedbackPending != feedbackPending
        this.feedbackPending = feedbackPending
        val focusedKey = findFocus()?.tag as? String
        val dynamicControlHadFocus = focusedKey != null
        playerView.resizeMode = nativePlaybackResizeMode(
            updated.firstOrNull { it.key == "stretch" }?.selected == true,
        )
        val nextKeys = updated.map(NativePlaybackControl::key).toSet()
        dynamicButtons.keys.filter { it !in nextKeys }.toList().forEach { key ->
            dynamicButtons.remove(key)?.let { button ->
                labeledControlButtons.remove(button)
                if (selectTarget === button) {
                    button.isPressed = false
                    selectTarget = null
                }
                (button.parent as? ViewGroup)?.removeView(button)
            }
        }
        fun reconcile(group: LinearLayout, placement: NativePlaybackControlPlacement) {
            updated.filter { nativePlaybackControlPlacement(it.key) == placement }.forEachIndexed { index, control ->
                val icon = nativePlaybackControlIcon(control.key)
                val labeled = request.kind == PlaybackKind.LIVE && icon != null
                val visibleLabel = if (labeled) nativePlaybackControlShortLabel(control.key) ?: control.label else control.label
                val button = dynamicButtons.getOrPut(control.key) {
                    controlButton(visibleLabel, icon, control.label, labeled = labeled, action = control.onClick)
                        .apply { tag = control.key }
                }
                if (group.indexOfChild(button) != index) {
                    (button.parent as? ViewGroup)?.removeView(button)
                    group.addView(button, index)
                }
                if (button.contentDescription?.toString() != control.label) {
                    updateControlContent(button, visibleLabel, icon, control.label)
                }
                button.isEnabled = control.enabled
                button.isSelected = control.selected
                button.alpha = if (control.enabled) 1f else 0.5f
                button.setOnClickListener { control.onClick() }
                if (!control.enabled && selectTarget === button) {
                    button.isPressed = false
                    selectTarget = null
                }
            }
        }
        reconcile(contextControls, NativePlaybackControlPlacement.CONTEXT)
        reconcile(moreControls, NativePlaybackControlPlacement.MORE)
        contextControls.visibility = if (contextControls.isEmpty()) View.GONE else View.VISIBLE
        moreButton.visibility = if (moreControls.isEmpty()) View.GONE else View.VISIBLE
        if (moreControls.isEmpty()) moreExpanded = false
        updateMoreControlsVisibility()
        actionMessage.text = message.orEmpty()
        actionMessage.visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE
        if (dynamicControlHadFocus && chromeVisible && !interactionOverlayOpen &&
            findFocus()?.let { eventRail.isAncestorOf(it) } != true &&
            findFocus()?.takeIf { bottomPanel.isAncestorOf(it) && it.isEnabled && it.isFocusable && it.isShown } == null
        ) {
            bottomPanel.post {
                if (closed || !chromeVisible || interactionOverlayOpen) return@post
                val target = findViewWithTag<View>(focusedKey)?.takeIf { it.isEnabled && it.isFocusable }
                    ?: contextControls.firstEnabledFocusableChild()
                    ?: primaryControls.firstEnabledFocusableChild()
                    ?: moreControls.firstEnabledFocusableChild()
                target?.requestFocus()
            }
        }
        if ((messageChanged && !message.isNullOrBlank()) || (pendingChanged && feedbackPending)) {
            showChrome(requestFocus = false)
        } else if (messageChanged || pendingChanged) {
            scheduleChromeHide()
        }
    }

    /**
     * Recent events for the live camera, shown in the right-hand rail.
     * Rebuilt only when the event ids change; thumbnails arrive through the
     * controller's thumbnail pipeline.
     */
    fun updateLiveEventRail(items: List<NativeLiveEventItem>) {
        val nextIds = items.map { it.id }
        if (nextIds == liveEventItems.map { it.id }) return
        liveEventItems = items
        eventRail.removeAllViews()
        items.forEach { item ->
            eventRail.addView(
                LinearLayout(activity).apply {
                    tag = "live-event:${item.id}"
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isFocusable = true
                    isClickable = true
                    // Build 28: focused event is the white plate (no orange
                    // ring); the time label flips to dark with it.
                    background = activity.nativeLiquidGlassFocusableBackground()
                    setPadding(activity.dp(6), activity.dp(6), activity.dp(6), activity.dp(6))
                    contentDescription = "${item.label}, ${item.timeLabel}"
                    layoutParams = LinearLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT,
                        LayoutParams.WRAP_CONTENT,
                    ).apply {
                        topMargin = activity.dp(5)
                        bottomMargin = activity.dp(5)
                    }
                    val thumb = ImageView(activity).apply {
                        layoutParams = LinearLayout.LayoutParams(activity.dp(144), activity.dp(81))
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = activity.nativeLiquidGlassBackground()
                        clipToOutline = true
                    }
                    addView(thumb)
                    addView(
                        TextView(activity).apply {
                            text = item.timeLabel
                            textSize = 14f
                            isDuplicateParentStateEnabled = true
                            setTextColor(nativeFocusAwareTextColors(Color.WHITE))
                            gravity = Gravity.CENTER
                            setPadding(0, activity.dp(4), 0, 0)
                            setShadowLayer(
                                activity.dp(2).toFloat(),
                                0f,
                                activity.dp(1).toFloat(),
                                0xCC000000.toInt(),
                            )
                        },
                    )
                    onFocusChangeListener = OnFocusChangeListener { view, focused ->
                        view.applyNativeFocusMotion(focused, scale = 1.05f)
                        // Browsing the rail is a deliberate interaction: hold
                        // the chrome open while an event has focus.
                        if (focused) chromeHideJob?.cancel() else scheduleChromeHide()
                    }
                    setOnClickListener { item.onClick() }
                    item.thumbnail?.let { request -> onLoadEventThumbnail(request, thumb) }
                },
            )
        }
        if (items.isEmpty()) eventRailExpanded = false
        refreshEventRailVisibility()
    }

    /** Whether the expanded rail may show: live events, chrome open, no Info overlay. */
    private fun eventRailShouldShowExpanded(): Boolean =
        request.kind == PlaybackKind.LIVE && liveEventItems.isNotEmpty() &&
            eventRailExpanded && chromeVisible && !request.compatibilityTest &&
            !pictureInPictureActive && !diagnosticsVisible

    /** The slim indicator shows whenever live events exist, the rail is
     *  collapsed and the chrome is open. It is part of the chrome: it fades
     *  out with the top chips and bottom bar after 4s idle while playing,
     *  and comes back with them on any remote press (including Right).
     *  The Info overlay takes the right side instead. */
    private fun eventRailShouldShowCollapsed(): Boolean =
        request.kind == PlaybackKind.LIVE && liveEventItems.isNotEmpty() &&
            !eventRailExpanded && !request.compatibilityTest &&
            !pictureInPictureActive && !diagnosticsVisible && chromeVisible

    private fun refreshEventRailVisibility() {
        eventRailScroll.visibility = if (eventRailShouldShowExpanded()) View.VISIBLE else View.GONE
        eventRail.visibility = if (eventRailShouldShowExpanded()) View.VISIBLE else View.GONE
        eventRailCollapsed.visibility = if (eventRailShouldShowCollapsed()) View.VISIBLE else View.GONE
        eventRailBadge.text = liveEventItems.size.toString()
        eventRailCollapsed.contentDescription =
            activity.getString(R.string.native_playback_show_events_count, liveEventItems.size)
    }

    /** Expand the full rail (scrollable, up to 20 events) or collapse back to
     *  the slim indicator. Expanding shows the chrome and focuses the first
     *  event; collapsing returns focus to the indicator. */
    private fun setEventRailExpanded(expanded: Boolean) {
        if (request.kind != PlaybackKind.LIVE || liveEventItems.isEmpty() || request.compatibilityTest) return
        if (eventRailExpanded == expanded) return
        eventRailExpanded = expanded
        if (expanded) {
            diagnosticsVisible = false
            diagnostics.visibility = View.GONE
            diagnosticButton.isSelected = false
            recoveryDiagnostics.isSelected = false
            showChrome(requestFocus = false)
            refreshEventRailVisibility()
            eventRail.post {
                if (closed || !eventRailExpanded) return@post
                (eventRail.getChildAt(0) as? View)?.takeIf { it.isFocusable }?.requestFocus()
            }
        } else {
            refreshEventRailVisibility()
            // Focus the bottom bar, not the slim indicator: focusing the
            // indicator re-expands the rail (its focus listener), so
            // returning focus to it here would immediately reopen the rail
            // and leave Back with nowhere to go.
            playPause.post {
                if (closed || eventRailExpanded) return@post
                playPause.requestFocus()
            }
        }
    }

    fun close() {
        closed = true
        stopHttpsPlayback()
        selectTarget?.isPressed = false
        selectTarget = null
        heldKeys.clear()
        chromeHideJob?.cancel()
        chromeHideJob = null
        liveJob?.cancel()
        liveJob = null
        directPlaybackJob?.cancel()
        directPlaybackJob = null
        progressJob?.cancel()
        progressJob = null
        playerView.player = null
        if (!coordinatorOwned) releaseDirectPlayback()
        else player = null
    }

    fun setPictureInPictureActive(active: Boolean) {
        pictureInPictureActive = active
        if (active) {
            selectTarget?.isPressed = false
            selectTarget = null
            heldKeys.clear()
            revealKey = null
            chromeHideJob?.cancel()
            topPanel.visibility = View.GONE
            bottomPanel.visibility = View.GONE
            eventRailScroll.visibility = View.GONE
            eventRail.visibility = View.GONE
            eventRailCollapsed.visibility = View.GONE
            diagnostics.visibility = View.GONE
        } else {
            showChrome(requestFocus = false)
        }
    }

    /** Controller-owned selectors and dialogs suspend idle chrome until dismissed. */
    fun setInteractionOverlayOpen(open: Boolean) {
        interactionOverlayOpen = open
        selectTarget?.isPressed = false
        selectTarget = null
        heldKeys.clear()
        revealKey = null
        if (open) chromeHideJob?.cancel() else scheduleChromeHide()
    }

    /** Remote and system Back dismiss all visible playback controls before leaving. */
    fun dismissPlaybackOsd(): Boolean {
        // An expanded event rail collapses back to the slim indicator first.
        if (eventRailExpanded) {
            setEventRailExpanded(false)
            return true
        }
        if (request.httpsLiveRequestId != null || automaticConnectionActive) return false
        // A pending live connection has no picture to keep watching behind the controls.
        if (liveConnectionPreparing && player == null) return false
        if (closed || pictureInPictureActive || !chromeVisible || setupRecoveryVisible) return false
        chromeHideJob?.cancel()
        chromeHideJob = null
        selectTarget?.isPressed = false
        selectTarget = null
        heldKeys.clear()
        revealKey = null
        moreExpanded = false
        diagnosticsVisible = false
        updateMoreControlsVisibility()
        diagnosticButton.isSelected = false
        recoveryDiagnostics.isSelected = false
        hideChrome(force = true)
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (closed) return true
        val key = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        val up = event.action == KeyEvent.ACTION_UP
        if (down) {
            heldKeys.add(key)
            chromeHideJob?.cancel()
        } else if (up) {
            heldKeys.remove(key)
        }
        // Consume the entire press that reveals chrome, including repeats and its key-up.
        if (revealKey == key) {
            if (up) {
                revealKey = null
                scheduleChromeHide()
            }
            return true
        }
        if (key == KeyEvent.KEYCODE_BACK) {
            // NativeRootLayout consumes the matching key-up after dispatching Back down.
            heldKeys.remove(key)
            if (down && event.repeatCount == 0 && !event.isCanceled && !dismissPlaybackOsd()) onClose()
            return true
        }
        if (key in playbackMediaKeys) {
            if (down && event.repeatCount == 0) {
                when (key) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> togglePlayback()
                    KeyEvent.KEYCODE_MEDIA_PLAY -> player?.play()
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> player?.pause()
                    KeyEvent.KEYCODE_MEDIA_REWIND -> seekBy(-10_000L)
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> seekBy(10_000L)
                }
            }
            if (up) scheduleChromeHide()
            return true
        }
        // Channel up/down switches cameras in live view, even with the chrome
        // hidden — the controller already provides Previous/Next controls.
        if (request.kind == PlaybackKind.LIVE &&
            (key == KeyEvent.KEYCODE_CHANNEL_UP || key == KeyEvent.KEYCODE_CHANNEL_DOWN)
        ) {
            if (down && event.repeatCount == 0) {
                val targetKey = if (key == KeyEvent.KEYCODE_CHANNEL_UP) "next" else "previous"
                val target = findViewWithTag<View>(targetKey)?.takeIf { it.isEnabled && it.isFocusable }
                if (target != null) {
                    showChrome(requestFocus = false)
                    target.performClick()
                }
            }
            if (up) scheduleChromeHide()
            return true
        }
        // Up opens the event rail directly: from a hidden chrome, or from
        // the bottom bar when the chrome is shown — no need to walk Right
        // across every bar button first. Down from a hidden chrome just
        // reveals the chrome (the generic reveal below focuses Pause).
        // When the rail is already open, Up falls through so it scrolls
        // the list instead.
        if (down && key == KeyEvent.KEYCODE_DPAD_UP && request.kind == PlaybackKind.LIVE &&
            liveEventItems.isNotEmpty() && !eventRailExpanded && !request.compatibilityTest &&
            !pictureInPictureActive
        ) {
            val focused = findFocus()
            if (!chromeVisible || (focused != null && bottomPanel.isAncestorOf(focused))) {
                setEventRailExpanded(true)
                return true
            }
        }
        val select = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER ||
            key == KeyEvent.KEYCODE_NUMPAD_ENTER
        val directional = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT ||
            key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
        val chromeActuallyVisible = topPanel.isVisible &&
            (request.compatibilityTest || bottomPanel.isVisible)
        if (down && (select || directional) && (!chromeVisible || !chromeActuallyVisible) && !pictureInPictureActive) {
            revealKey = key
            showChrome(requestFocus = true)
            return true
        }
        if (select) {
            if (down && event.repeatCount == 0) {
                selectTarget = findFocus()?.takeIf { it.isClickable && it.isEnabled && it.isShown }
                selectTarget?.isPressed = true
            } else if (up) {
                val target = selectTarget
                selectTarget = null
                target?.isPressed = false
                // A refreshed action row cannot redirect a held Select to a different action.
                if (!event.isCanceled && target != null && target === findFocus() &&
                    target.isAttachedToWindow && target.isShown && target.isEnabled && !interactionOverlayOpen
                ) target.performClick()
                scheduleChromeHide()
            }
            return true
        }
        // Left inside the expanded rail collapses it back to the indicator.
        if (down && key == KeyEvent.KEYCODE_DPAD_LEFT && eventRailExpanded && eventRail.hasFocus()) {
            setEventRailExpanded(false)
            return true
        }
        // Right with nowhere else to go expands the rail. (Focusing the
        // slim indicator expands it too, so this is the fallback for when
        // focus search finds no target to the right.)
        if (down && key == KeyEvent.KEYCODE_DPAD_RIGHT && !eventRailExpanded && chromeVisible &&
            request.kind == PlaybackKind.LIVE && liveEventItems.isNotEmpty() && !request.compatibilityTest
        ) {
            val focused = findFocus()
            if (focused != null &&
                FocusFinder.getInstance().findNextFocus(this, focused, View.FOCUS_RIGHT) == null
            ) {
                setEventRailExpanded(true)
                return true
            }
        }
        val handled = super.dispatchKeyEvent(event)
        if (up) scheduleChromeHide()
        return handled
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            selectTarget?.isPressed = false
            selectTarget = null
            heldKeys.clear()
            revealKey = null
            chromeHideJob?.cancel()
        } else {
            scheduleChromeHide()
        }
    }

    private fun controlButton(
        label: String,
        iconRes: Int?,
        accessibilityLabel: String,
        emphasized: Boolean = false,
        labeled: Boolean = false,
        action: () -> Unit,
    ): TextView = TextView(activity).apply {
        text = if (iconRes == null || labeled) label else ""
        textSize = if (labeled) 14f else 13f
        // Build 28: a focused button is a white plate with dark text and
        // icons — the stateful colours/tint follow this view's own focus.
        setTextColor(nativeFocusAwareTextColors(Color.WHITE))
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        isFocusable = true
        isClickable = true
        contentDescription = accessibilityLabel
        if (labeled) {
            // Liquid-glass pill at rest; the white focus plate when focused.
            // The fill is deliberately translucent, so the label gets a soft
            // shadow to stay readable over bright video.
            background = activity.nativeLiquidGlassFocusableBackground()
            setShadowLayer(
                activity.dp(2).toFloat(),
                0f,
                activity.dp(1).toFloat(),
                0xCC000000.toInt(),
            )
            labeledControlButtons.add(this)
        } else {
            background = activity.nativeFlatOverlayFocusableBackground()
        }
        if (emphasized) setTypeface(typeface, android.graphics.Typeface.BOLD)
        if (labeled) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, iconRes ?: 0, 0, 0)
            compoundDrawablePadding = activity.dp(2)
        } else {
            iconRes?.let { resource ->
                setCompoundDrawablesRelativeWithIntrinsicBounds(resource, 0, 0, 0)
                compoundDrawablePadding = 0
            }
        }
        compoundDrawableTintList = nativeFocusAwareTintList(Color.WHITE)
        setPadding(activity.dp(if (labeled) 10 else 8), activity.dp(if (labeled) 8 else 5), activity.dp(if (labeled) 10 else 8), activity.dp(if (labeled) 8 else 5))
        layoutParams = LinearLayout.LayoutParams(
            if (labeled) activity.dp(84) else if (iconRes == null) LayoutParams.WRAP_CONTENT else activity.dp(42),
            activity.dp(if (labeled) 64 else 40),
        ).apply {
            marginStart = activity.dp(2)
            marginEnd = activity.dp(2)
        }
        onFocusChangeListener = OnFocusChangeListener { _, focused ->
            applyNativeFocusMotion(focused, scale = 1.05f)
            if (focused) {
                controlHint.text = contentDescription
            } else if (controlHint.text == contentDescription) {
                controlHint.text = ""
            }
        }
        setOnClickListener { action() }
    }

    /** Short visible labels for the live bar; the full label stays the content description. */
    private fun nativePlaybackControlShortLabel(key: String): String? = when (key) {
        "previous" -> activity.getString(R.string.review_previous)
        "next" -> activity.getString(R.string.review_next)
        "rewind" -> activity.getString(R.string.native_playback_rewind)
        "snapshot" -> activity.getString(R.string.native_playback_snapshot)
        "recording" -> activity.getString(R.string.native_playback_record)
        "stretch" -> activity.getString(R.string.native_playback_stretch)
        "next-activity" -> activity.getString(R.string.review_next)
        else -> null
    }

    private fun nativePlaybackControlIcon(key: String): Int? = when (key) {
        "previous" -> R.drawable.ic_chevron_left
        "next" -> R.drawable.ic_chevron_right
        "next-activity" -> R.drawable.ic_forward
        "return-live" -> R.drawable.ic_videocam
        "rewind" -> R.drawable.ic_replay
        "reviewed" -> R.drawable.ic_mark_reviewed
        "save" -> R.drawable.ic_save_recording
        "stretch" -> R.drawable.ic_stretch
        "recording" -> R.drawable.ic_videocam
        "snapshot" -> R.drawable.ic_snapshot
        else -> null
    }

    private fun toggleMoreControls() {
        moreExpanded = !moreExpanded
        if (moreExpanded) {
            diagnosticsVisible = false
            diagnostics.visibility = View.GONE
            diagnosticButton.isSelected = false
            recoveryDiagnostics.isSelected = false
        }
        updateMoreControlsVisibility()
        if (moreExpanded) {
            val target = (0 until moreControls.childCount)
                .map(moreControls::getChildAt)
                .firstOrNull { it.isEnabled && it.isFocusable }
            target?.requestFocus()
        } else {
            moreButton.requestFocus()
        }
        showChrome(requestFocus = false)
    }

    private fun updateMoreControlsVisibility() {
        moreScroller.visibility = if (moreExpanded && moreControls.isNotEmpty()) View.VISIBLE else View.GONE
        moreButton.isSelected = moreExpanded
    }

    private fun toggleDiagnostics() {
        diagnosticsVisible = !diagnosticsVisible
        if (diagnosticsVisible) {
            moreExpanded = false
            updateMoreControlsVisibility()
        }
        diagnostics.visibility = if (diagnosticsVisible && chromeVisible) View.VISIBLE else View.GONE
        diagnosticButton.isSelected = diagnosticsVisible
        recoveryDiagnostics.isSelected = diagnosticsVisible
        refreshEventRailVisibility()
        updateDiagnostics()
        if (diagnosticsVisible) chromeHideJob?.cancel() else scheduleChromeHide()
    }

    private fun showChrome(requestFocus: Boolean) {
        if (pictureInPictureActive) return
        chromeVisible = true
        val railVisible = eventRailShouldShowExpanded()
        if (NativeTheme.reducedMotion) {
            topPanel.visibility = View.VISIBLE
            bottomPanel.visibility = if (request.compatibilityTest) View.GONE else View.VISIBLE
            eventRailScroll.visibility = if (railVisible) View.VISIBLE else View.GONE
            eventRail.visibility = if (railVisible) View.VISIBLE else View.GONE
            eventRailCollapsed.visibility = if (eventRailShouldShowCollapsed()) View.VISIBLE else View.GONE
            diagnostics.visibility = if (diagnosticsVisible) View.VISIBLE else View.GONE
        } else {
            fadeChromeViewIn(topPanel)
            fadeChromeViewIn(bottomPanel, visible = !request.compatibilityTest)
            fadeChromeViewIn(eventRailScroll, visible = railVisible)
            eventRail.visibility = if (railVisible) View.VISIBLE else View.GONE
            // Fade the indicator in (and cancel a hide fade still in
            // flight) rather than flipping visibility, which a running
            // fade-out would undo at its end.
            fadeChromeViewIn(eventRailCollapsed, visible = eventRailShouldShowCollapsed())
            fadeChromeViewIn(diagnostics, visible = diagnosticsVisible)
        }
        val focused = findFocus()
        if (
            !request.compatibilityTest &&
            !interactionOverlayOpen &&
            (requestFocus || focused == null || focused === this ||
                (!bottomPanel.isAncestorOf(focused) && !eventRail.isAncestorOf(focused) &&
                    focused !== eventRailCollapsed))
        ) {
            if (setupRecoveryVisible) focusRecovery() else playPause.requestFocus()
        }
        scheduleChromeHide()
    }

    /** Fade a chrome panel in; a panel that should stay hidden is left gone. */
    private fun fadeChromeViewIn(view: View, visible: Boolean = true) {
        view.animate().cancel()
        if (!visible) {
            view.visibility = View.GONE
            view.alpha = 1f
            return
        }
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
        }
        view.animate().alpha(1f).setDuration(CHROME_FADE_MILLIS).start()
    }

    private fun hideChrome(force: Boolean = false) {
        if (!force && !canHideChrome()) return
        chromeVisible = false
        chromeHideJob?.cancel()
        chromeHideJob = null
        if (NativeTheme.reducedMotion) {
            topPanel.visibility = View.GONE
            bottomPanel.visibility = View.GONE
            eventRailScroll.visibility = View.GONE
            eventRail.visibility = View.GONE
            diagnostics.visibility = View.GONE
            eventRailCollapsed.visibility = View.GONE
        } else {
            // Fade the whole chrome (top chips, bottom bar, expanded event
            // rail, and the slim event indicator) out, leaving clean
            // full-screen video.
            listOf(topPanel, bottomPanel, eventRailScroll, diagnostics, eventRailCollapsed).forEach { view ->
                if (view.visibility == View.VISIBLE) {
                    view.animate().cancel()
                    view.animate().alpha(0f).setDuration(CHROME_FADE_MILLIS).withEndAction {
                        view.visibility = View.GONE
                        view.alpha = 1f
                    }.start()
                }
            }
            eventRail.visibility = View.GONE
        }
        requestFocus()
    }

    private fun scheduleChromeHide() {
        chromeHideJob?.cancel()
        chromeHideJob = null
        if (!canHideChrome()) return
        chromeHideJob = activity.lifecycleScope.launch {
            delay(CHROME_AUTO_HIDE_MILLIS)
            hideChrome()
        }
    }

    private fun canHideChrome(): Boolean = autoHidePlayerControls && !closed && !request.compatibilityTest &&
        !pictureInPictureActive && !interactionOverlayOpen && !moreExpanded && !diagnosticsVisible && !setupRecoveryVisible &&
        heldKeys.isEmpty() && revealKey == null && selectTarget == null && !feedbackPending &&
        !eventRail.hasFocus() &&
        hasWindowFocus() && player?.isPlaying == true

    private fun startDirectPlayback() {
        retry.visibility = View.GONE
        setStatusText(R.string.native_playback_starting)
        runCatching {
            when (request.kind) {
                PlaybackKind.LIVE -> {
                    val livePlayer = livePlayerFactory.create(activity, false)
                    directLivePlayer = livePlayer
                    player = livePlayer.player
                    livePlayer.prepare(
                        request.uri,
                        LivePlaybackOptions(forceRtpTcp = preferRtpTcp, videoOnly = false),
                    )
                    livePlayer.player
                }
                PlaybackKind.RECORDED -> recordedPlayerFactory(
                    activity,
                    application.container.httpClient,
                    false,
                ).apply {
                    player = this
                    val item = MediaItem.Builder().setUri(request.uri).apply {
                        val path = request.uri.substringBefore('?').lowercase()
                        when {
                            path.endsWith(".m3u8") -> setMimeType("application/x-mpegURL")
                            path.endsWith(".mp4") -> setMimeType("video/mp4")
                        }
                    }.build()
                    setMediaItem(item)
                    if (recordedPositionMillis > 0L) seekTo(recordedPositionMillis)
                    prepare()
                }
            }
        }.onSuccess(::attachPlayer).onFailure {
            releaseDirectPlayback()
            setStatusText(R.string.native_playback_start_failed)
        }
    }

    private fun stopHttpsPlayback(): Boolean {
        val backend = httpsBackend ?: return true
        httpsBackend = null
        return backend.close()
    }

    private fun showHttpsFailure(reason: app.opah.tv.playback.HttpsLiveFailure) {
        lastHttpsFailure = reason.name
        updateDiagnostics()
        if (reason == app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED) {
            title.setText(R.string.native_https_title)
            playerView.visibility = View.INVISIBLE
            diagnosticsVisible = false
        }
        recoverySizeOnly = reason == app.opah.tv.playback.HttpsLiveFailure.VIDEO_SIZE
        setStatusText(when (reason) {
            app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED -> R.string.native_live_access_changed
            app.opah.tv.playback.HttpsLiveFailure.LOCAL_UNAVAILABLE -> R.string.native_local_live_unavailable
            app.opah.tv.playback.HttpsLiveFailure.VIDEO_SIZE -> R.string.native_live_video_size_unsupported
            app.opah.tv.playback.HttpsLiveFailure.TIMEOUT -> R.string.native_https_timeout
            app.opah.tv.playback.HttpsLiveFailure.UNAVAILABLE -> R.string.native_https_unavailable
            app.opah.tv.playback.HttpsLiveFailure.CLEANUP_FAILED -> R.string.native_https_cleanup_failed
            app.opah.tv.playback.HttpsLiveFailure.BUSY -> R.string.native_https_busy
            app.opah.tv.playback.HttpsLiveFailure.FAILED -> R.string.native_https_failed
        })
        showSetupRecovery(true, reason == app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED ||
            reason == app.opah.tv.playback.HttpsLiveFailure.LOCAL_UNAVAILABLE ||
            reason == app.opah.tv.playback.HttpsLiveFailure.CLEANUP_FAILED)
    }

    private fun startHttpsPlayback() {
        liveJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                showSetupRecovery(false)
                recoverySizeOnly = false
                if (request.kind != PlaybackKind.LIVE || request.compatibilityTest || request.liveCompatibilityRequestId != null) {
                    showHttpsFailure(app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED)
                    return@repeatOnLifecycle
                }
                setStatusText(R.string.native_https_connecting)
                val live = try { prepareHttpLive(request) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: app.opah.tv.playback.LocalLiveUnavailableException) {
                    showHttpsFailure(app.opah.tv.playback.HttpsLiveFailure.LOCAL_UNAVAILABLE)
                    return@repeatOnLifecycle
                }
                catch (_: Exception) { null }
                if (closed) { live?.close(); return@repeatOnLifecycle }
                if (live == null || !live.isAuthorized()) {
                    live?.close()
                    showHttpsFailure(app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED)
                    return@repeatOnLifecycle
                }
                try {
                    title.text = request.title
                    val target = PlayerViewMedia3VideoOutputTarget(playerView, ::attachPlayer) { if (player === it) detachPlayer() }
                    val attempt = app.opah.tv.playback.compatibility.PlaybackAttemptId(
                        app.opah.tv.playback.compatibility.PlaybackSessionId("https-${java.util.UUID.randomUUID()}"), 1)
                    val lease = app.opah.tv.playback.media3.awaitExclusiveVideoOutput(
                        app.opah.tv.playback.media3.ProcessMedia3VideoOutputRegistry.instance, target, attempt,
                        { !closed && live.isAuthorized() }, elapsedMillis = SystemClock::elapsedRealtime)
                    if (lease == null) {
                        showHttpsFailure(if (live.isAuthorized()) app.opah.tv.playback.HttpsLiveFailure.BUSY else app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED)
                        return@repeatOnLifecycle
                    }
                    val backend = try { httpsPlayerFactory(live, lease) } catch (_: Exception) {
                        lease.finish { false }
                        showHttpsFailure(app.opah.tv.playback.HttpsLiveFailure.CLEANUP_FAILED)
                        return@repeatOnLifecycle
                    }
                    httpsBackend = backend
                    var firstFrame = false
                    var failure: app.opah.tv.playback.HttpsLiveFailure? = null
                    val frames = java.util.concurrent.atomic.AtomicLong()
                    backend.player.setVideoFrameMetadataListener { _, _, _, _ -> frames.incrementAndGet() }
                    val listener = object : Player.Listener {
                        override fun onRenderedFirstFrame() { firstFrame = true }
                        override fun onPlayerError(error: PlaybackException) {
                            failure = when {
                                !live.isAuthorized() || app.opah.tv.playback.liveFailureStatus(error) in setOf("HTTP 401", "HTTP 403") -> app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED
                                DefaultMedia3PlaybackFailureClassifier.classify(error).category == FailureCategory.UNSUPPORTED_VIDEO_SIZE -> app.opah.tv.playback.HttpsLiveFailure.VIDEO_SIZE
                                else -> app.opah.tv.playback.HttpsLiveFailure.UNAVAILABLE
                            }
                        }
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) failure = app.opah.tv.playback.HttpsLiveFailure.UNAVAILABLE
                        }
                    }
                    try {
                        backend.player.addListener(listener)
                        kotlinx.coroutines.coroutineScope {
                            val refresh = launch {
                                while (true) { delay(30_000L); if (!live.refreshAuthorization()) { failure = app.opah.tv.playback.HttpsLiveFailure.ACCESS_CHANGED; break } }
                            }
                            try {
                                val result = app.opah.tv.playback.runAuthorizedLiveSession(
                                    authorized = { !closed && live.isAuthorized() },
                                    start = { backend.prepare(live.uri, LivePlaybackOptions(videoOnly = request.compatibilityTestVideoOnly)) },
                                    firstFrame = { firstFrame }, failure = { failure },
                                    close = { if (!stopHttpsPlayback()) failure = app.opah.tv.playback.HttpsLiveFailure.CLEANUP_FAILED },
                                    progress = frames::get, wantsPlayback = { backend.player.playWhenReady }, elapsedMillis = SystemClock::elapsedRealtime)
                                if (!closed) showHttpsFailure(if (failure == app.opah.tv.playback.HttpsLiveFailure.CLEANUP_FAILED) requireNotNull(failure)
                                    else result ?: failure ?: app.opah.tv.playback.HttpsLiveFailure.FAILED)
                            } finally { refresh.cancel() }
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { if (!closed) showHttpsFailure(app.opah.tv.playback.HttpsLiveFailure.FAILED) }
                    finally {
                        backend.player.removeListener(listener)
                        stopHttpsPlayback()
                        detachPlayer()
                    }
                } finally { live.close() }
            }
        }
    }

    private fun startDocumentationPlayback() {
        setStatusText(request.detail ?: activity.getString(if (request.kind == PlaybackKind.LIVE) R.string.playback_context_live else R.string.playback_context_recording))
        if (request.kind == PlaybackKind.LIVE) {
            pictureInPictureReady = true
            pictureInPicture.isEnabled = true
            pictureInPicture.alpha = 1f
        } else {
            updateDocumentationProgress()
        }
        updatePlayPauseControl(true)
    }

    /**
     * Build 46: the Home hero session may still be closing when a tile tap
     * opens fullscreen live — the coordinator allows only one live session,
     * and its open() throws "Another live camera is still closing" while the
     * hero's close runs. The hero close is quick (it releases the slot within
     * a frame or two), so retry exactly that error a bounded number of times
     * before giving up; every other failure fails immediately, as before.
     * Without this, a tap from Home could show "Live video could not start"
     * on a race that has nothing to do with the stream.
     */
    private suspend fun openLiveSessionWithRetry(
        requestId: SingleLivePlaybackRequestId,
        target: PlayerViewMedia3VideoOutputTarget,
        videoOnly: Boolean,
    ): SingleLivePlaybackSession {
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                return openLiveSession(requestId, target, videoOnly)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                if (error.message?.contains("Another live camera is still closing") != true || attempt == 2) throw error
                delay(150L)
            }
        }
        throw lastError ?: IllegalStateException("Live playback could not start")
    }

    private fun startCompatibilityPlayback(rawRequestId: String) {
        liveJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                compatibilityTestExitScheduled = false
                showSetupRecovery(false)
                retry.visibility = View.GONE
                lastCompatibilityFailure = null
                lastAttemptLabel = null
                lastPlayerError = null
                lastHttpsFailure = null
                setStatusText(if (request.compatibilityTest) {
                    activity.getString(R.string.native_playback_checking_compat)
                } else {
                    activity.getString(R.string.playback_state_finding_stream)
                })
                val target = PlayerViewMedia3VideoOutputTarget(
                    playerView = playerView,
                    onAttached = { attached -> attachPlayer(attached) },
                    onDetached = { detached -> if (player === detached) detachPlayer() },
                )
                liveConnectionPreparing = true
                val session = try {
                    openLiveSessionWithRetry(
                        SingleLivePlaybackRequestId(rawRequestId),
                        target,
                        request.compatibilityTestVideoOnly,
                    )
                } catch (cancelled: CancellationException) {
                    liveConnectionPreparing = false
                    throw cancelled
                } catch (_: Exception) {
                    liveConnectionPreparing = false
                    setStatusText(R.string.native_live_start_failed)
                    return@repeatOnLifecycle
                }
                try {
                    var automaticRecoveryUsed = false
                    session.snapshots.collect { snapshot ->
                        val state = snapshot.state
                        if (state is PlaybackCompatibilityState.Finished) liveConnectionPreparing = false
                        automaticConnectionActive = when (state) {
                            is PlaybackCompatibilityState.Attempting -> state.attempt.candidate.alternativeConnection
                            is PlaybackCompatibilityState.UnpersistedLive -> state.attempt.candidate.alternativeConnection
                            is PlaybackCompatibilityState.Releasing -> state.attempt.candidate.alternativeConnection
                            else -> false
                        }
                        automaticRecoveryUsed = automaticRecoveryUsed || automaticConnectionActive
                        // Capture the failure trail for the Info overlay.
                        when (state) {
                            is PlaybackCompatibilityState.Attempting ->
                                lastAttemptLabel = nativeCompatibilityChoiceLabel(activity, state.attempt.candidate)
                            is PlaybackCompatibilityState.Releasing ->
                                lastAttemptLabel = nativeCompatibilityChoiceLabel(activity, state.attempt.candidate)
                            is PlaybackCompatibilityState.Persisting ->
                                lastAttemptLabel = nativeCompatibilityChoiceLabel(activity, state.attempt.candidate)
                            is PlaybackCompatibilityState.Verified ->
                                lastAttemptLabel = nativeCompatibilityChoiceLabel(activity, state.attempt.candidate)
                            is PlaybackCompatibilityState.UnpersistedLive ->
                                lastAttemptLabel = nativeCompatibilityChoiceLabel(activity, state.attempt.candidate)
                            is PlaybackCompatibilityState.Recovering -> {
                                lastAttemptLabel = nativeCompatibilityChoiceLabel(activity, state.candidate)
                                lastCompatibilityFailure = playbackFailureSummary(state.failure)
                            }
                            is PlaybackCompatibilityState.Finished ->
                                lastCompatibilityFailure = playbackFailureSummary(activity, state.result)
                            else -> Unit
                        }
                        pictureInPicture.visibility = if (allowPictureInPicture && request.kind == PlaybackKind.LIVE &&
                            !automaticConnectionActive) View.VISIBLE else View.GONE
                        if (automaticConnectionActive) { pictureInPictureReady = false; pictureInPicture.isEnabled = false }
                        val statusText = when (state) {
                            is PlaybackCompatibilityState.Attempting -> if (automaticConnectionActive) activity.getString(R.string.native_playback_trying_another_connection) else activity.getString(R.string.native_playback_trying_option)
                            is PlaybackCompatibilityState.Recovering -> activity.getString(R.string.native_playback_trying_next_option)
                            is PlaybackCompatibilityState.Verified,
                            is PlaybackCompatibilityState.UnpersistedLive,
                            is PlaybackCompatibilityState.Persisting,
                            -> session.downgradeExplanation(snapshot) ?: activity.getString(R.string.playback_context_live)
                            is PlaybackCompatibilityState.Finished -> when (state.result) {
                                is PlaybackResult.VerifiedLive,
                                is PlaybackResult.UnpersistedLive,
                                -> activity.getString(R.string.native_playback_verified_setting)
                                is PlaybackResult.Cancelled -> activity.getString(R.string.native_playback_compat_stopped)
                                else -> if (nativePlaybackAccessDenied(state.result)) {
                                    activity.getString(R.string.native_live_access_changed)
                                } else if (nativePlaybackMissingSetup(state.result) != null) {
                                    activity.getString(nativeMissingSetupMessage(requireNotNull(nativePlaybackMissingSetup(state.result))))
                                } else if (nativePlaybackSizeRejected(state.result)) {
                                    activity.getString(R.string.native_live_video_size_unsupported)
                                } else activity.getString(R.string.native_playback_no_reliable_choice)
                            }
                            is PlaybackCompatibilityState.Idle -> activity.getString(R.string.native_playback_preparing_check)
                            is PlaybackCompatibilityState.Releasing,
                            is PlaybackCompatibilityState.ReleasedAwaitingPersistence,
                            -> activity.getString(R.string.native_playback_saving_setting)
                            is PlaybackCompatibilityState.PresentingSnapshot -> activity.getString(R.string.native_playback_confirming_output)
                        }
                        // Build 30: the player listener hides this line once
                        // live is READY (build 23), but every Verified /
                        // Persisting snapshot re-showed the generic "直播"
                        // text through setStatusText() — the second "直播"
                        // line under the red badge. While live is already
                        // playing, the badge says it: keep the redundant
                        // line hidden. Real messages (a downgrade
                        // explanation, errors, recovery states) still show.
                        if (request.kind == PlaybackKind.LIVE &&
                            player?.playbackState == Player.STATE_READY &&
                            statusText == activity.getString(R.string.playback_context_live)
                        ) {
                            status.visibility = View.GONE
                        } else {
                            setStatusText(statusText)
                        }
                        val result = (state as? PlaybackCompatibilityState.Finished)?.result
                        val denied = result?.let(::nativePlaybackAccessDenied) == true
                        if (result != null && automaticRecoveryUsed) recoverySizeOnly = nativePlaybackSizeRejected(result)
                        showSetupRecovery(denied || result?.let(::nativePlaybackMissingSetup) != null ||
                            (automaticRecoveryUsed && result != null && result !is PlaybackResult.Cancelled), backOnly = denied)
                        if (request.compatibilityTest) {
                            nativeCompatibilityTestStatus(activity, request.title, state)?.let(onCompatibilityTestStatus)
                        }
                        updateDiagnostics()
                        if (
                            request.compatibilityTest &&
                            nativeCompatibilityTestComplete(state) &&
                            !compatibilityTestExitScheduled
                        ) {
                            compatibilityTestExitScheduled = true
                            delay(COMPATIBILITY_TEST_RESULT_DISPLAY_MILLIS)
                            onClose()
                        }
                    }
                } finally {
                    liveConnectionPreparing = false
                    withContext(NonCancellable) { session.close() }
                    detachPlayer()
                }
            }
        }
    }

    private fun attachPlayer(attached: ExoPlayer) {
        if (player !== attached) {
            if (!coordinatorOwned) player?.release()
            player = attached
        }
        playerView.player = attached
        attached.volume = if (muted) 0f else 1f
        attached.playWhenReady = if (request.kind == PlaybackKind.RECORDED) recordedPlayWhenReady else true
        attached.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                updatePlayPauseControl(attached.isPlaying)
                when (playbackState) {
                    Player.STATE_IDLE -> Unit
                    Player.STATE_BUFFERING -> setStatusText(R.string.native_playback_loading)
                    Player.STATE_READY -> if (!request.compatibilityTest) {
                        if (request.kind == PlaybackKind.LIVE) {
                            // Live and playing: the red ● 直播 badge already says it, so hide
                            // the redundant second status line. setStatusText() shows it again
                            // whenever a new message (buffering, error, finished) is set.
                            status.visibility = View.GONE
                            pictureInPictureReady = !automaticConnectionActive
                            pictureInPicture.isEnabled = !automaticConnectionActive
                            pictureInPicture.alpha = 1f
                        } else {
                            setStatusText(request.detail ?: activity.getString(R.string.playback_context_recording))
                        }
                    }
                    Player.STATE_ENDED -> {
                        setStatusText(R.string.native_playback_finished)
                        showChrome(requestFocus = false)
                        if (!playbackEndedReported) {
                            playbackEndedReported = true
                            onPlaybackEnded()
                        }
                    }
                }
                updateDiagnostics()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPauseControl(isPlaying)
                if (isPlaying) scheduleChromeHide() else showChrome(requestFocus = false)
            }

            override fun onPlayerError(error: PlaybackException) {
                // Capture the raw error for the Info overlay (diagnosis only).
                lastPlayerError = error.message?.take(400) ?: error.toString().take(400)
                // The coordinator owns live failure/recovery text after its bounded ladder.
                val failure = DefaultMedia3PlaybackFailureClassifier.classify(error)
                if (!coordinatorOwned) setStatusText(when {
                    failure.diagnosticCode.isMissingRtspSetup -> nativeMissingSetupMessage(failure.diagnosticCode)
                    failure.category == FailureCategory.UNSUPPORTED_VIDEO_SIZE -> R.string.native_live_video_size_unsupported
                    else -> R.string.native_playback_failed
                })
                retry.visibility = if (coordinatorOwned) View.GONE else View.VISIBLE
                updateDiagnostics()
                showChrome(requestFocus = false)
            }

            override fun onEvents(player: Player, events: Player.Events) {
                updateDiagnostics()
            }
        })
        startProgressUpdates(attached)
        updateDiagnostics()
    }

    private fun detachPlayer() {
        timelineRange = NativeTimelineRange()
        progressJob?.cancel()
        progressJob = null
        playerView.player = null
        player = null
        pictureInPictureReady = false
        pictureInPicture.isEnabled = false
        pictureInPicture.alpha = 0.45f
    }

    private fun releaseDirectPlayback() {
        val active = player
        if (request.kind == PlaybackKind.RECORDED && active != null) {
            recordedPositionMillis = active.currentPosition.coerceAtLeast(0L)
            recordedPlayWhenReady = active.playWhenReady
        }
        val live = directLivePlayer
        directLivePlayer = null
        detachPlayer()
        if (live != null) live.release() else active?.release()
        lastWatchSampleElapsedRealtime = null
    }

    private fun seekBy(offsetMillis: Long) {
        if (request.kind != PlaybackKind.RECORDED) return
        if (documentationPlayback) {
            documentationPositionMillis = boundedSeekPosition(
                documentationPositionMillis,
                documentationDurationMillis,
                offsetMillis,
            )
            updateDocumentationProgress()
            return
        }
        val active = player ?: return
        val duration = active.duration.takeIf { it > 0L }
        if (!active.isCurrentMediaItemSeekable || duration == null) {
            setStatusText(R.string.native_playback_seek_unavailable)
            showChrome(requestFocus = false)
            return
        }
        active.seekTo(boundedSeekPosition(active.currentPosition, duration, offsetMillis))
        updateProgress(active)
    }

    private fun updateDocumentationProgress() {
        timelineRange = NativeTimelineRange(documentationPositionMillis, documentationDurationMillis, seekable = true)
        progress.text = activity.getString(
            R.string.native_playback_progress,
            playbackTime(documentationPositionMillis),
            playbackTime(documentationDurationMillis),
        )
        timeline.progress = (
            documentationPositionMillis.toDouble() / documentationDurationMillis.toDouble() * timeline.max
            ).toInt().coerceIn(0, timeline.max)
        progressStrip.contentDescription =
            activity.getString(R.string.native_playback_timeline_with_time, progress.text)
    }

    private fun startProgressUpdates(active: ExoPlayer) {
        progressJob?.cancel()
        if (request.kind != PlaybackKind.RECORDED) return
        progressJob = activity.lifecycleScope.launch {
            while (player === active) {
                updateProgress(active)
                delay(500)
            }
        }
    }

    private fun updateProgress(active: Player) {
        recordAutomaticReviewWatch(active)
        val position = active.currentPosition.coerceAtLeast(0L)
        val duration = active.duration.takeIf { it > 0 }
        val seekable = active.isCurrentMediaItemSeekable && duration != null
        timelineRange = NativeTimelineRange(position, duration, seekable)
        progressStrip.isEnabled = seekable
        progressStrip.alpha = if (seekable) 1f else 0.55f
        progress.text = if (duration != null) {
            "${playbackTime(position)} / ${playbackTime(duration)}"
        } else {
            playbackTime(position)
        }
        timeline.progress = if (duration != null) {
            ((position.toDouble() / duration.toDouble()) * timeline.max)
                .toInt()
                .coerceIn(0, timeline.max)
        } else {
            0
        }
        progressStrip.contentDescription = if (duration != null) {
            if (seekable) {
                activity.getString(
                    R.string.native_playback_timeline_position,
                    playbackTime(position),
                    playbackTime(duration),
                )
            } else {
                activity.getString(
                    R.string.native_playback_timeline_position_loading,
                    playbackTime(position),
                    playbackTime(duration),
                )
            }
        } else {
            activity.getString(R.string.playback_timeline_loading)
        }
    }

    private fun recordAutomaticReviewWatch(active: Player) {
        val now = SystemClock.elapsedRealtime()
        if (active.isPlaying && active.playbackState == Player.STATE_READY) {
            lastWatchSampleElapsedRealtime?.let { previous ->
                watchedPlaybackMillis += (now - previous).coerceIn(0L, 1_000L)
            }
            lastWatchSampleElapsedRealtime = now
        } else {
            lastWatchSampleElapsedRealtime = null
        }
        val duration = active.duration.takeIf { it > 0L }
        if (
            !automaticReviewThresholdReported &&
            request.activityItemId != null &&
            watchedEnoughForAutomaticReview(watchedPlaybackMillis, duration)
        ) {
            automaticReviewThresholdReported = true
            onAutomaticReviewWatchThresholdReached()
        }
    }

    private fun playbackTime(milliseconds: Long): String {
        val totalSeconds = (milliseconds / 1_000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private fun retryPlayback() {
        if (closed || coordinatorOwned || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        releaseDirectPlayback()
        recordedPositionMillis = 0L
        recordedPlayWhenReady = true
        playbackEndedReported = false
        startDirectPlayback()
    }

    private fun togglePlayback() {
        val active = player ?: return
        if (active.isPlaying) {
            active.pause()
        } else {
            if (active.playbackState == Player.STATE_ENDED) active.seekTo(0L)
            active.play()
        }
        updatePlayPauseControl(active.isPlaying)
        if (active.isPlaying) scheduleChromeHide() else showChrome(requestFocus = false)
    }

    private fun toggleAudio() {
        muted = !muted
        player?.volume = if (muted) 0f else 1f
        updateControlContent(
            view = audio,
            label = if (muted) activity.getString(R.string.monitor_muted) else activity.getString(R.string.native_playback_audio_label),
            iconRes = if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_on,
            accessibilityLabel = if (muted) activity.getString(R.string.playback_mute_turn_on_audio) else activity.getString(R.string.playback_mute_audio),
        )
        updateDiagnostics()
    }

    private fun updatePlayPauseControl(isPlaying: Boolean) {
        updateControlContent(
            view = playPause,
            label = if (isPlaying) activity.getString(R.string.playback_controls_pause) else activity.getString(R.string.playback_controls_play),
            iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
            accessibilityLabel = if (isPlaying) activity.getString(R.string.native_playback_pause_playback) else activity.getString(R.string.native_playback_resume_playback),
        )
    }

    private fun updateControlContent(
        view: TextView,
        label: String,
        iconRes: Int?,
        accessibilityLabel: String,
    ) {
        val labeled = view in labeledControlButtons
        view.text = if (iconRes == null || labeled) label else ""
        view.contentDescription = accessibilityLabel
        if (labeled) {
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(0, iconRes ?: 0, 0, 0)
            view.compoundDrawablePadding = activity.dp(2)
        } else {
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(iconRes ?: 0, 0, 0, 0)
            view.compoundDrawablePadding = 0
        }
        // Re-applying the stateful tint list (not a fixed white tint) so a
        // focused button keeps its dark icon on the white plate.
        view.compoundDrawableTintList = nativeFocusAwareTintList(Color.WHITE)
        if (view.hasFocus()) controlHint.text = accessibilityLabel
    }

    private fun View.isAncestorOf(descendant: View): Boolean {
        var parent = descendant.parent
        while (parent is View) {
            if (parent === this) return true
            parent = parent.parent
        }
        return false
    }

    private fun LinearLayout.firstEnabledFocusableChild(): View? =
        (0 until childCount)
            .map(::getChildAt)
            .firstOrNull { it.isEnabled && it.isFocusable && it.isVisible }

    private fun updateDiagnostics() {
        if (!diagnosticsEnabled) return
        val active = player
        val playbackState = when (active?.playbackState) {
            Player.STATE_BUFFERING -> activity.getString(R.string.playback_state_buffering)
            Player.STATE_READY -> if (active.isPlaying) activity.getString(R.string.activity_playing) else activity.getString(R.string.settings_ready)
            Player.STATE_ENDED -> activity.getString(R.string.native_playback_finished_state)
            else -> activity.getString(R.string.native_playback_starting_state)
        }
        val video = active?.videoFormat
        val audioFormat = active?.audioFormat
        diagnostics.text = buildList {
            add(activity.getString(
                R.string.native_playback_diag_state_kind,
                playbackState,
                activity.getString(if (request.kind == PlaybackKind.LIVE) R.string.playback_context_live else R.string.playback_context_recording),
            ))
            if (request.kind == PlaybackKind.LIVE) {
                add(if (preferRtpTcp) activity.getString(R.string.native_playback_reliable_tcp) else activity.getString(R.string.native_playback_auto_transport))
                liveDiagnostics?.let { diag ->
                    add(activity.getString(R.string.native_playback_diag_rtsp_route, diag.rtspRoute))
                    add(activity.getString(R.string.native_playback_diag_configured_route, diag.configuredRoute))
                    add(activity.getString(
                        R.string.native_playback_diag_mse,
                        diag.mseUrl ?: activity.getString(R.string.native_playback_diag_mse_unavailable),
                    ))
                    if (diag.streamDetails.isEmpty()) {
                        add(activity.getString(R.string.native_playback_diag_stream_details_missing))
                    } else {
                        diag.streamDetails.forEach { add(activity.getString(R.string.native_playback_diag_stream, it)) }
                    }
                }
                lastAttemptLabel?.let { add(activity.getString(R.string.native_playback_diag_last_tried, it)) }
                lastCompatibilityFailure?.let { add(activity.getString(R.string.native_playback_diag_last_error, it)) }
                lastHttpsFailure?.let { add(activity.getString(R.string.native_playback_diag_conn_error, it)) }
                lastPlayerError?.let { add(activity.getString(R.string.native_playback_diag_player_error, it)) }
            }
            video?.let { format ->
                val size = if (format.width > 0 && format.height > 0) "${format.width} × ${format.height}" else activity.getString(R.string.native_playback_diag_size_pending)
                val codecs = format.codecs?.let { " ($it)" }.orEmpty()
                val mime = format.sampleMimeType ?: activity.getString(R.string.native_playback_diag_unknown)
                add(activity.getString(R.string.native_playback_diag_video, "$mime$codecs", size))
            }
            audioFormat?.let { format ->
                val mime = format.sampleMimeType ?: activity.getString(R.string.native_playback_diag_unknown)
                add(if (muted) activity.getString(R.string.native_playback_diag_audio_muted, mime) else activity.getString(R.string.native_audio, mime))
            }
        }.joinToString("\n")
    }

    private fun enterPictureInPicture() {
        if (!pictureInPictureReady || automaticConnectionActive) return
        val videoSize = player?.videoSize
        val sourceRect = Rect().takeIf { playerView.getGlobalVisibleRect(it) }
        setPictureInPictureActive(true)
        val entered = onEnterPictureInPicture(
            PictureInPictureRequest(
                title = request.title,
                subtitle = request.detail ?: activity.getString(R.string.playback_context_live),
                aspectRatio = videoSize?.let { pipAspectRatio(it.width, it.height) },
                sourceRectHint = sourceRect,
            ),
        )
        if (!entered) {
            setPictureInPictureActive(false)
            setStatusText(R.string.native_picture_in_picture_unavailable)
        }
    }
}

internal fun nativeCompatibilityTestComplete(state: PlaybackCompatibilityState): Boolean = when (state) {
    is PlaybackCompatibilityState.Verified,
    is PlaybackCompatibilityState.UnpersistedLive,
    -> true
    is PlaybackCompatibilityState.Finished -> nativeCompatibilityTestResultComplete(state.result)
    else -> false
}

internal fun nativePlaybackSizeRejected(result: PlaybackResult): Boolean {
    val cause = when (result) {
        is PlaybackResult.Failed -> result.cause
        is PlaybackResult.DegradedSnapshot -> result.cause
        is PlaybackResult.SnapshotUnavailable -> result.cause
        else -> null
    }
    return (cause as? PlaybackTerminalCause.CandidateLadderExhausted)
        ?.lastFailure?.category == FailureCategory.UNSUPPORTED_VIDEO_SIZE
}

internal fun nativePlaybackMissingSetup(result: PlaybackResult): PlaybackDiagnosticCode? {
    if (result is PlaybackResult.SnapshotUnavailable &&
        result.presentationOutcome == PlaybackSnapshotPresentationOutcome.DENIED
    ) return null
    val cause = when (result) {
        is PlaybackResult.Failed -> result.cause
        is PlaybackResult.DegradedSnapshot -> result.cause
        is PlaybackResult.SnapshotUnavailable -> result.cause
        else -> null
    }
    val failure = (cause as? PlaybackTerminalCause.CandidateLadderExhausted)?.lastFailure
    return failure?.diagnosticCode?.takeIf {
        failure.category == FailureCategory.MEDIA_SOURCE_OR_SDP && it.isMissingRtspSetup
    }
}

internal fun nativePlaybackAccessDenied(result: PlaybackResult): Boolean = when (result) {
    is PlaybackResult.Blocked -> result.failure.category == FailureCategory.AUTHENTICATION ||
        result.failure.category == FailureCategory.AUTHORIZATION
    is PlaybackResult.SnapshotUnavailable -> result.presentationOutcome == PlaybackSnapshotPresentationOutcome.DENIED
    else -> false
}

private fun nativeMissingSetupMessage(code: PlaybackDiagnosticCode): Int =
    if (code == PlaybackDiagnosticCode.RTSP_MISSING_FMTP) R.string.native_live_missing_setup
    else R.string.native_live_missing_video_setup

internal fun nativeCompatibilityTestResultComplete(result: PlaybackResult): Boolean =
    result !is PlaybackResult.Cancelled

internal fun nativeCompatibilityTestStatus(
    context: Context,
    cameraName: String,
    state: PlaybackCompatibilityState,
): String? = when (state) {
    is PlaybackCompatibilityState.Attempting ->
        context.getString(
            R.string.playback_compat_trying_choice,
            cameraName,
            state.run.attemptsStarted.coerceAtLeast(1),
            state.plan.budget.maxAttempts + state.plan.budget.maxRecoveryCycles,
            nativeCompatibilityChoiceLabel(context, state.attempt.candidate),
        )
    is PlaybackCompatibilityState.Recovering ->
        context.getString(R.string.playback_compat_reconnecting, cameraName)
    is PlaybackCompatibilityState.Verified ->
        context.getString(R.string.playback_compat_choice_saved, cameraName, nativeCompatibilityChoiceLabel(context, state.result.strategy.candidate))
    is PlaybackCompatibilityState.UnpersistedLive ->
        context.getString(R.string.playback_compat_works_unsaved, cameraName)
    is PlaybackCompatibilityState.Persisting ->
        context.getString(R.string.playback_compat_saving, cameraName, nativeCompatibilityChoiceLabel(context, state.strategy.candidate))
    is PlaybackCompatibilityState.Finished -> when (val result = state.result) {
        is PlaybackResult.VerifiedLive ->
            context.getString(R.string.playback_compat_choice_saved, cameraName, nativeCompatibilityChoiceLabel(context, result.strategy.candidate))
        is PlaybackResult.UnpersistedLive ->
            context.getString(R.string.playback_compat_works_unsaved, cameraName)
        is PlaybackResult.Cancelled -> null
        else -> context.getString(R.string.playback_compat_not_confirmed, cameraName)
    }
    is PlaybackCompatibilityState.Idle -> context.getString(R.string.playback_compat_preparing_first, cameraName)
    is PlaybackCompatibilityState.Releasing -> context.getString(R.string.playback_compat_moving_next, cameraName)
    is PlaybackCompatibilityState.ReleasedAwaitingPersistence -> context.getString(R.string.playback_compat_saving_working, cameraName)
    is PlaybackCompatibilityState.PresentingSnapshot -> context.getString(R.string.playback_compat_preparing_video, cameraName)
}

private fun nativeCompatibilityChoiceLabel(context: Context, candidate: PlaybackCandidate): String = buildList {
    add(if (candidate.transportMode == TransportMode.FORCE_RTP_TCP) context.getString(R.string.playback_compat_reliable_connection) else context.getString(R.string.playback_compat_standard_connection))
    add(if (candidate.audioMode == AudioMode.VIDEO_ONLY) context.getString(R.string.playback_compat_video_only) else context.getString(R.string.playback_compat_video_and_sound))
    add(
        when (candidate.decoderMode) {
            DecoderMode.PLATFORM_DEFAULT -> context.getString(R.string.playback_compat_auto_decoder)
            DecoderMode.PREFER_HARDWARE -> context.getString(R.string.playback_compat_tv_decoder)
            DecoderMode.ALLOW_SOFTWARE -> context.getString(R.string.playback_compat_compat_decoder)
        },
    )
}.joinToString(" • ")

/** One-line summary of the last compatibility failure, for the Info overlay. */
private fun playbackFailureSummary(context: Context, result: PlaybackResult): String? {
    val classified = when (result) {
        is PlaybackResult.Failed -> (result.cause as? PlaybackTerminalCause.CandidateLadderExhausted)?.lastFailure
        is PlaybackResult.DegradedSnapshot -> (result.cause as? PlaybackTerminalCause.CandidateLadderExhausted)?.lastFailure
        is PlaybackResult.SnapshotUnavailable -> (result.cause as? PlaybackTerminalCause.CandidateLadderExhausted)?.lastFailure
        is PlaybackResult.Blocked -> result.failure
        else -> null
    }
    if (classified != null) return playbackFailureSummary(classified)
    return when (result) {
        is PlaybackResult.Failed -> context.getString(R.string.native_playback_failure_failed, playbackTerminalCauseLabel(context, result.cause))
        is PlaybackResult.DegradedSnapshot -> context.getString(R.string.native_playback_failure_degraded, playbackTerminalCauseLabel(context, result.cause))
        is PlaybackResult.SnapshotUnavailable -> context.getString(R.string.native_playback_failure_snapshot_unavailable, playbackTerminalCauseLabel(context, result.cause))
        else -> null
    }
}

private fun playbackFailureSummary(failure: ClassifiedPlaybackFailure): String =
    "${failure.category} • ${failure.phase} • ${failure.diagnosticCode}"

private fun playbackTerminalCauseLabel(context: Context, cause: PlaybackTerminalCause): String = when (cause) {
    PlaybackTerminalCause.NoSafeCandidates -> context.getString(R.string.native_playback_cause_no_candidates)
    PlaybackTerminalCause.AttemptBudgetExhausted -> context.getString(R.string.native_playback_cause_attempt_budget)
    PlaybackTerminalCause.TimeBudgetExhausted -> context.getString(R.string.native_playback_cause_time_budget)
    PlaybackTerminalCause.AttemptReleaseFailed -> context.getString(R.string.native_playback_cause_release_failed)
    is PlaybackTerminalCause.CandidateLadderExhausted -> context.getString(R.string.native_playback_cause_ladder_exhausted)
}

private const val COMPATIBILITY_TEST_RESULT_DISPLAY_MILLIS = 1_200L
