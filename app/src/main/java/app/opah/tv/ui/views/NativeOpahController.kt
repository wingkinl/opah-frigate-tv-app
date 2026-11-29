package app.opah.tv.ui.views

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.os.Parcelable
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.opah.tv.BuildConfig
import app.opah.tv.OpahApplication
import app.opah.tv.homeassistant.HomeAssistantConnectionPhase
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import app.opah.tv.PictureInPictureRequest
import app.opah.tv.R
import app.opah.tv.data.model.AppearanceMode
import app.opah.tv.data.model.BlurredScrimDefaults
import app.opah.tv.data.model.Camera
import app.opah.tv.data.model.CustomThemeColors
import app.opah.tv.data.model.ThemeColorPolicy
import app.opah.tv.data.model.WallpaperMode
import app.opah.tv.data.model.FrigateFeature
import app.opah.tv.data.model.FrigateCapabilityAvailability
import app.opah.tv.data.model.LanguagePreference
import app.opah.tv.data.model.ReviewItem
import app.opah.tv.data.model.RecordingExport
import app.opah.tv.data.model.StartupTarget
import app.opah.tv.data.model.StartupTargetKind
import app.opah.tv.data.model.StreamPreference
import app.opah.tv.notifications.AlertMode
import app.opah.tv.notifications.NotificationPrivacy
import app.opah.tv.notifications.android.TvAlertOverlayHorizontalPosition
import app.opah.tv.notifications.android.TvAlertOverlayImageSize
import app.opah.tv.notifications.android.TvAlertOverlayVerticalPosition
import app.opah.tv.notifications.android.TvAlertDeliveryStatus
import app.opah.tv.awareness.AwarenessReviewSeverity
import app.opah.tv.privacy.PinScope
import app.opah.tv.ui.Phase0UiState
import app.opah.tv.ui.Phase0ViewModel
import app.opah.tv.ui.AppUpdateErrorKind
import app.opah.tv.ui.ConnectionFormSubmission
import app.opah.tv.ui.PlaybackCompatibilityTestMode
import app.opah.tv.ui.ActivitySearchFilters
import app.opah.tv.ui.activitySimilaritySeed
import app.opah.tv.ui.isSimilaritySearch
import app.opah.tv.ui.searchDescription
import app.opah.tv.ui.ActivitySearchTimeRange
import app.opah.tv.ui.NativeBrowseSelections
import app.opah.tv.ui.NativeBrowseRestoreResult
import app.opah.tv.ui.nativeSelection
import app.opah.tv.ui.filters
import app.opah.tv.ui.ReviewStatusFilter
import app.opah.tv.ui.ReviewFilters
import app.opah.tv.ui.ReviewTimeRange
import app.opah.tv.ui.ReviewAction
import app.opah.tv.ui.ReviewActionError
import app.opah.tv.ui.actionErrorFor
import app.opah.tv.ui.visibleReviewItems
import app.opah.tv.ui.homeNewAlerts
import app.opah.tv.ui.hasPendingWrite
import app.opah.tv.ui.SETTINGS_PAGE_ORDER
import app.opah.tv.ui.SettingsPage
import app.opah.tv.ui.TvAlertSchedulePreset
import app.opah.tv.ui.TvAlertSnoozeChoice
import app.opah.tv.ui.TvAlertNavigationDestination
import app.opah.tv.ui.OPAH_REPOSITORY_URL
import app.opah.tv.ui.aboutOpahText
import app.opah.tv.ui.cameraTechnicalReport
import app.opah.tv.ui.adjustTvAlertOverlayDisplayDuration
import app.opah.tv.ui.canDeleteSavedRecordings
import app.opah.tv.ui.cameraNeighbors
import app.opah.tv.ui.nativeHistoryRowKey
import app.opah.tv.ui.historySlots
import app.opah.tv.ui.historyDateChoices
import app.opah.tv.ui.historyHourChoices
import app.opah.tv.ui.shiftHistoryDate
import app.opah.tv.ui.motionRegionLabel
import app.opah.tv.ui.motionRegionLabelRes
import app.opah.tv.ui.nextActivityControlState
import app.opah.tv.ui.nextReviewPlaybackItem
import app.opah.tv.ui.projectForPrivacy
import app.opah.tv.ui.resolveConfiguredStartupTarget
import app.opah.tv.ui.startupTargetLabel
import app.opah.tv.ui.themeBrightnessLabel
import app.opah.tv.ui.themeHueName
import app.opah.tv.ui.themeIntensityLabel
import app.opah.tv.ui.tvAlertOverlayDisplayDurationLabel
import app.opah.tv.ui.unreviewedShownActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class NativeHostActions(
    val onExitRequested: () -> Unit,
    val onInstallUpdate: (String) -> Unit,
    val onEnableTvAlerts: () -> Unit,
    val onTestTvAlert: (Boolean) -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onOpenOverlaySettings: () -> Unit,
    val pictureInPictureAvailable: Boolean,
    val onEnterPictureInPicture: (PictureInPictureRequest) -> Boolean,
    val onShareSnapshot: (Bitmap, String) -> Boolean,
    val onShareClip: (RecordingExport) -> Unit,
    val onFullyDrawn: () -> Unit,
)

internal fun nativeDialogListHeightDp(itemCount: Int): Int =
    (itemCount.coerceAtLeast(1) * 58).coerceIn(96, 360)

internal fun nativeReadingDialogHeightDp(characterCount: Int): Int = when {
    characterCount <= 160 -> 130
    characterCount <= 480 -> 230
    else -> 380
}

private data class PendingProtectedAction(
    val scope: PinScope,
    val title: String,
    val action: () -> Unit,
    val submitted: Boolean = false,
)

@UnstableApi
internal class NativeOpahController(
    private val activity: ComponentActivity,
    private val viewModel: Phase0ViewModel,
    private val actions: NativeHostActions,
    initialDestinationName: String? = null,
    initialSettingsPageName: String? = null,
    initialInformationTabName: String? = null,
    initialActivityPageName: String? = null,
    initialClipsPageName: String? = null,
    restoredUiState: Bundle? = null,
) {
    val root: NativeRootLayout = LayoutInflater.from(activity)
        .inflate(R.layout.native_opah_root, FrameLayout(activity), false) as NativeRootLayout

    private val contentHost: FrameLayout = root.findViewById(R.id.native_content_host)
    private val navigationRail: LinearLayout = root.findViewById(R.id.native_nav_rail)
    private val navigationItems: LinearLayout = root.findViewById(R.id.native_nav_items)
    private val wallpaperView: ImageView = root.findViewById(R.id.native_wallpaper)
    private val wallpaperDimView: View = root.findViewById(R.id.native_wallpaper_dim)
    private var appliedWallpaperMode: WallpaperMode? = null
    // Build 36: whether the currently applied wallpaper dim is the dark
    // (strong) variant — tracked alongside the mode so a theme switch
    // with the same wallpaper still re-applies the dim.
    private var appliedWallpaperDimDark: Boolean? = null
    private val navViews = linkedMapOf<NativeDestination, TextView>()
    private val focusMemory = mutableMapOf<String, String>()
    // Detail rows last pushed to the settings pane. A settings update can
    // orphan the focused detail row (it becomes disabled or is removed, e.g.
    // the Download row once the update is ready); the remembered rows let
    // showSettingsPane tell that apart from the user deliberately moving
    // back to the category list with Left.
    private var lastSettingsDetailRows: List<NativeRowModel> = emptyList()
    private var homeBookmark: NativeHomeBookmark? = null
    private var settingsPosition: NativeSettingsPosition? = null
    private var connectionsPosition: NativeSettingsPosition? = null
    private var motionBookmark: NativeMotionSearchBookmark? = null
    private var appearancePosition: NativeAppearancePosition? = null
    private var alertSection = NativeAlertSection.ACTIVITY
    private val browserBookmarks = mutableMapOf<String, NativeMediaBrowserBookmark>()
    private val listScrollMemory = mutableMapOf<String, Parcelable>()
    private val destinationLocations = mutableMapOf<NativeDestination, NativeLocation>()
    private var navigationAppearanceKey: String? = null
    // Build 39: a close animation is in flight — the collapsed rail
    // layout (labels gone, icons centred) must NOT be applied until
    // NativeRootLayout's onRailCollapseFinished fires at the end of
    // finishRailExit(); render() calls updateNavigationAppearance(false)
    // while navigationOpen is already false, so the flag guards it (see
    // updateNavigationAppearance). Cleared in the collapse callback.
    private var railCloseAnimating = false
    // Build 39: the label fade running during a close animation (label
    // text-colour alpha 255 -> 0 over the animation duration). Cancelled
    // when the collapse finishes or the rail reopens.
    private var railLabelFadeAnimator: ValueAnimator? = null
    private var openDialogCount = 0
    private val activeDialogs = mutableSetOf<Dialog>()
    private var suppressDialogFocusRestore = false
    private val handlers = mutableMapOf<String, () -> Unit>()
    private val adjustmentHandlers = mutableMapOf<String, (Int) -> Unit>()
    private var route = initialRoute(initialDestinationName, initialSettingsPageName)
    private var currentState = Phase0UiState()
    private var currentListAdapter: NativeListAdapter? = null
    private var currentRecyclerView: RecyclerView? = null
    private var activeSurfaceKey: String? = null
    private var activeHome: NativeHomeSurface? = null
    private var activeSettings: NativeSettingsSurface? = null
    private var activeConnections: NativeSettingsSurface? = null
    private var activeHomeAssistantSetup: NativeHomeAssistantSetup? = null
    private var activeGuidedSetup: NativeGuidedSetup? = null
    private val homeAssistant by lazy { (activity.application as OpahApplication).container.homeAssistantConnection }
    private var activeAppearance: NativeAppearanceSurface? = null
    private var activeAbout: NativeAboutSurface? = null
    private var activeWelcome: NativeWelcomeSurface? = null
    private var activeBrowser: NativeMediaBrowserSurface? = null
    private var activeMotionSearch: NativeMotionSearchSurface? = null
    private var activePtz: NativePtzSurface? = null
    private var activePlayback: NativePlaybackSurface? = null
    private var activeCameraGroup: NativeCameraGroupSurface? = null
    private var activeMonitor: NativeMonitorSurface? = null
    private var stateJob: Job? = null
    private var homeAssistantStateJob: Job? = null
    private var hasPresentedState = false
    private var liveActionMessageJob: Job? = null
    private var scheduledLiveActionMessage: String? = null
    private var pendingProtectedAction: PendingProtectedAction? = null
    private var playbackCompatibilityLoadKey: String? = null
    private val thumbnailJobs = mutableMapOf<String, Job>()
    private val thumbnailTargets = mutableMapOf<String, MutableList<WeakReference<ImageView>>>()
    private var fullyDrawnReported = false
    private var lastNavigationRequestId: Long? = null
    private var lastGlobalErrorMessage: String? = null
    private var activityPage = initialActivityPageName
        ?.let { name -> runCatching { NativeActivityPage.valueOf(name) }.getOrNull() }
        ?: NativeActivityPage.NEW
    private var clipsPage = initialClipsPageName
        ?.let { name -> runCatching { NativeClipsPage.valueOf(name) }.getOrNull() }
        ?: NativeClipsPage.RECORDINGS
    private var serverPage = initialInformationTabName
        ?.let { name -> runCatching { NativeServerPage.valueOf(name) }.getOrNull() }
        ?: NativeServerPage.PERFORMANCE
    /**
     * Build 33: the APK path whose installer was already opened
     * automatically after its download finished. Guards the auto-install
     * trigger in showUpdateSettings() so the installer opens once per
     * download instead of on every render. Cleared while a download runs,
     * so a fresh download auto-installs again.
     */
    private var autoInstallAttemptedApkPath: String? = null
    private var activitySearchDraftFilters: ActivitySearchFilters? = null
    private var pendingBrowseSelections: NativeBrowseSelections? = null
    private var configuredStartupApplied = initialDestinationName != null
    private var pendingDocumentationCameraChooser = BuildConfig.DOCUMENTATION_MODE &&
        initialDestinationName == "CREATE_VIEW"
    private val navigationHistory = NativeNavigationHistory(NativeLocation())

    init {
        if (restoredUiState != null) restoreUiState(restoredUiState)
        else navigationHistory.reset(currentLocation())
        viewModel.attachNativeBrowseSelections(pendingBrowseSelections)
        buildNavigation()
        styleRoot(boostRailOpacity(currentState.settings.wallpaperMode, NativeTheme.palette.background))
        root.onBackFromContent = ::handleBack
        // Build 39: on close, do NOT collapse the layout immediately —
        // the rail is still 172dp wide and sliding out, so the collapsed
        // layout (labels gone, icons centred) would jump. Instead start
        // the label fade and let the collapse-finished callback apply
        // the collapsed layout when the animation ends (in reduced
        // motion finishRailExit() runs immediately, so the callback
        // fires immediately there too). On open, apply the wide layout
        // at once — the labels are revealed as the rail widens.
        root.onNavigationStateChanged = { open ->
            if (open) {
                railCloseAnimating = false
                railLabelFadeAnimator?.cancel()
                railLabelFadeAnimator = null
                updateNavigationAppearance(true)
            } else {
                startRailLabelFade()
            }
        }
        root.onRailCollapseFinished = {
            railCloseAnimating = false
            railLabelFadeAnimator?.cancel()
            railLabelFadeAnimator = null
            updateNavigationAppearance(false, force = true)
        }
        root.onRestoreContentFocus = {
            (contentHost.findViewWithTag<View>(focusMemory[route.focusMemoryKey])?.requestFocus()
                ?: contentHost.focusSearch(View.FOCUS_DOWN)?.requestFocus()) == true
        }
    }

    fun start() {
        if (stateJob != null) return
        homeAssistantStateJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                homeAssistant.loadState()
                homeAssistant.state.map { Triple(it.phase, it.enabled, it.deviceName) }.distinctUntilChanged().collectLatest {
                    if (hasPresentedState && route.destination == NativeDestination.CONNECTIONS) render(currentState)
                }
            }
        }
        stateJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collectLatest { unprojected ->
                    val restoration = viewModel.restoreNativeBrowseSelectionsIfReady()
                    val draftReady = pendingBrowseSelections == null ||
                        (unprojected.activeProfile != null && unprojected.snapshot != null && !unprojected.privacy.loading)
                    if (draftReady) {
                        pendingBrowseSelections?.let { saved ->
                            val valid = viewModel.validatedNativeBrowseSelections(saved)
                            activitySearchDraftFilters = valid?.searchDraft?.filters()
                            if (valid == null) clearBrowseBookmarks()
                            pendingBrowseSelections = null
                        }
                    }
                    if (restoration == NativeBrowseRestoreResult.REJECTED_PROFILE) clearBrowseBookmarks()
                    val presented = if (restoration == NativeBrowseRestoreResult.APPLIED) {
                        viewModel.state.value.projectForPrivacy()
                    } else unprojected.projectForPrivacy()
                    hasPresentedState = true
                    render(if ((restoration == NativeBrowseRestoreResult.WAITING || !draftReady) &&
                        presented.activeProfile != null && presented.snapshot != null
                    ) {
                        presented.copy(snapshot = null, loading = true)
                    } else presented)
                }
            }
        }
    }

    fun stop() {
        activeGuidedSetup?.close()
        activeGuidedSetup = null
        homeAssistantStateJob?.cancel()
        homeAssistantStateJob = null
        hasPresentedState = false
        activeHomeAssistantSetup?.close()
        activeHomeAssistantSetup = null
        activeConnections = null
        stateJob?.cancel()
        stateJob = null
        liveActionMessageJob?.cancel()
        liveActionMessageJob = null
        scheduledLiveActionMessage = null
        pendingProtectedAction = null
        playbackCompatibilityLoadKey = null
        thumbnailJobs.values.forEach(Job::cancel)
        thumbnailJobs.clear()
        thumbnailTargets.clear()
        suppressDialogFocusRestore = true
        activeDialogs.toList().forEach(Dialog::dismiss)
        activeHome?.close()
        activeHome = null
        activeSettings = null
        activeBrowser = null
        activeMotionSearch?.close()
        activeMotionSearch = null
        activePtz?.close()
        activePtz = null
        activePlayback?.close()
        activePlayback = null
        activeCameraGroup?.close()
        activeCameraGroup = null
        activeMonitor?.close()
        activeMonitor = null
    }

    fun handleSystemBack(): Boolean {
        handleBack()
        return true
    }

    fun onPictureInPictureModeChanged(active: Boolean) {
        activeCameraGroup?.setPictureInPictureActive(active)
        activePlayback?.setPictureInPictureActive(active)
    }

    private fun currentLocation() = NativeLocation(route, activityPage, clipsPage, serverPage)

    fun saveUiState(): Bundle {
        captureSurfacePosition()
        destinationLocations[route.destination] = currentLocation()
        return NativeNavigationStateCodec.encode(NativeSavedNavigationState(
            location = currentLocation(),
            history = navigationHistory.snapshot(),
            perDestinationLocations = destinationLocations,
            home = homeBookmark,
            browsers = browserBookmarks,
            motion = motionBookmark,
            settingsPosition = settingsPosition,
            appearancePosition = appearancePosition,
            alertSection = alertSection,
            focus = focusMemory,
            listScroll = listScrollMemory,
            browse = viewModel.captureNativeBrowseSelections().copy(
                searchDraft = activitySearchDraftFilters?.nativeSelection() ?: pendingBrowseSelections?.searchDraft,
            ),
        ), activity)
    }

    private fun restoreUiState(saved: Bundle) {
        val restored = NativeNavigationStateCodec.decode(saved, activity)
        applyLocation(restored.location)
        navigationHistory.restore(restored.location, restored.history)
        destinationLocations.putAll(restored.perDestinationLocations)
        focusMemory.putAll(restored.focus)
        homeBookmark = restored.home
        browserBookmarks.putAll(restored.browsers)
        motionBookmark = restored.motion
        settingsPosition = restored.settingsPosition
        appearancePosition = restored.appearancePosition
        alertSection = restored.alertSection
        listScrollMemory.putAll(restored.listScroll)
        pendingBrowseSelections = restored.browse
        configuredStartupApplied = true
    }

    private fun clearBrowseBookmarks() {
        homeBookmark = null
        motionBookmark = null
        browserBookmarks.clear()
        focusMemory.clear()
        listScrollMemory.clear()
    }

    private fun applyLocation(location: NativeLocation) {
        route = location.route
        activityPage = location.activityPage
        clipsPage = location.clipsPage
        serverPage = location.serverPage
    }

    private fun createDialog(onDismiss: (() -> Unit)? = null): Dialog {
        val origin = root.findFocus()
        val originKey = origin?.tag as? String
        val originLocation = currentLocation()
        return Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            openDialogCount += 1
            activeDialogs.add(this)
            activePlayback?.setInteractionOverlayOpen(true)
            window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setDimAmount(0.45f)
            setOnDismissListener {
                onDismiss?.invoke()
                activeDialogs.remove(this)
                openDialogCount = (openDialogCount - 1).coerceAtLeast(0)
                activePlayback?.setInteractionOverlayOpen(openDialogCount > 0)
                if (!suppressDialogFocusRestore && currentLocation() == originLocation && !root.navigationOpen) {
                    val target = if (originKey != null) root.findViewWithTag<View>(originKey) else origin
                    if (target?.isAttachedToWindow == true && target.isShown && target.isEnabled && target.isFocusable) {
                        target.requestFocus()
                    }
                }
            }
        }
    }

    private fun render(state: Phase0UiState) {
        val removedCameraAccess = currentState.snapshot?.cameras.orEmpty().any { previous ->
            state.snapshot?.cameras.orEmpty().none { it.name == previous.name }
        }
        val privacyRevoked = (!currentState.privacy.guestModeActive && state.privacy.guestModeActive) ||
            !state.privacy.unlockedScopes.containsAll(currentState.privacy.unlockedScopes) ||
            (currentState.privacy.available && !state.privacy.available) || removedCameraAccess
        if (privacyRevoked || state.privacy.epoch != currentState.privacy.epoch ||
            (!currentState.tvAlertPrivacyGateOpen && state.tvAlertPrivacyGateOpen)
        ) {
            suppressDialogFocusRestore = true
            activeDialogs.toList().forEach(Dialog::dismiss)
            suppressDialogFocusRestore = false
            if (privacyRevoked) pendingProtectedAction = null
        }
        if (NativeTheme.update(activity, state.settings)) {
            val preserveSurface = activeAppearance != null || activePlayback != null ||
                activeCameraGroup != null || activeMonitor != null
            if (!preserveSurface) {
                clearActiveSurface()
                contentHost.removeAllViews()
            } else {
                activeSettings?.refreshTheme()
                activeConnections?.refreshTheme()
                activeAppearance?.refreshTheme()
            }
            styleRoot(boostRailOpacity(state.settings.wallpaperMode, NativeTheme.palette.background))
        }
        currentState = state
        applyWallpaperMode(state.settings.wallpaperMode)
        // Build 35: push the persisted Dev blur settings into BlurredScrim
        // on every state update, so a Dev-page change takes effect on the
        // next rail open (the snapshot is captured when the rail opens).
        BlurredScrim.applySettings(state.settings)
        scheduleLiveActionMessageClear(state)
        resumeProtectedActionIfReady(state)
        if (!state.tvAlertPrivacyGateOpen) {
            state.tvAlertNavigation?.let { request ->
                if (lastNavigationRequestId != request.requestId) {
                    configuredStartupApplied = true
                    lastNavigationRequestId = request.requestId
                    route = when (request.destination) {
                        TvAlertNavigationDestination.ACTIVITY -> NativeRoute(NativeDestination.ACTIVITY)
                        TvAlertNavigationDestination.TV_ALERT_SETTINGS ->
                            NativeRoute(NativeDestination.SETTINGS, SettingsPage.TV_ALERTS)
                    }
                    viewModel.consumeTvAlertNavigation(request.requestId)
                }
            }
            applyConfiguredStartupIfReady(state)
        }
        val requestedLocation = currentLocation()
        navigationHistory.visit(requestedLocation)
        when {
            state.tvAlertPrivacyGateOpen -> showTvAlertPrivacyGate(state)
            state.playback != null -> showPlayback(state)
            state.monitorMode != null -> showMonitor(state)
            state.cameraGroupView != null -> showCameraGroup(state)
            state.ptz.cameraName != null -> showPtz(state)
            route.destination == NativeDestination.CONNECTIONS -> showConnections(state)
            route.destination == NativeDestination.SETTINGS && state.privacy.available -> {
                setNavigationVisible(true)
                updateNavigationSelection()
                updateNavigationAppearance(root.navigationOpen)
                showSettings(state)
            }
            state.activeProfile != null && state.snapshot != null -> showConnected(state)
            state.connectionWorkInProgress || state.loading -> showLoading(state)
            state.savedSessionRecoveryAvailable -> showRecovery(state)
            else -> showConnectionSetup(state)
        }
        if (currentLocation() != requestedLocation) navigationHistory.replaceCurrent(currentLocation())
        destinationLocations[route.destination] = currentLocation()
        showGlobalErrorIfNeeded(state)
        if (!fullyDrawnReported && (
                state.activeProfile != null || !state.loading || state.savedSessionRecoveryAvailable
            )
        ) {
            fullyDrawnReported = true
            actions.onFullyDrawn()
        }
    }

    private fun applyConfiguredStartupIfReady(state: Phase0UiState) {
        if (configuredStartupApplied) return
        if (route.destination == NativeDestination.CONNECTIONS) {
            configuredStartupApplied = true
            return
        }
        if (
            state.playback != null ||
            state.monitorMode != null ||
            state.cameraGroupView != null ||
            state.ptz.cameraName != null
        ) {
            configuredStartupApplied = true
            return
        }
        val snapshot = state.snapshot ?: return
        if (state.activeProfile == null || !state.settingsLoaded) return

        val target = resolveConfiguredStartupTarget(state.settings, snapshot)
        configuredStartupApplied = true
        route = NativeRoute(NativeDestination.HOME)
        when (target.kind) {
            StartupTargetKind.HOME,
            StartupTargetKind.LAST_VIEWED,
            -> Unit
            StartupTargetKind.CAMERA -> snapshot.cameras
                .firstOrNull { it.name == target.value }
                ?.let(viewModel::playAutomatic)
            StartupTargetKind.SAVED_VIEW -> state.settings.savedCameraViews
                .firstOrNull { it.id == target.value }
                ?.let { view -> viewModel.openCameraGroup(view.name, view.cameraNames) }
            StartupTargetKind.CAMERA_GROUP -> snapshot.cameraGroups
                .firstOrNull { it.name == target.value }
                ?.let { group -> viewModel.openCameraGroup(group.displayName, group.cameraNames) }
            StartupTargetKind.BIRDSEYE -> viewModel.playBirdseye()
        }
    }

    private fun showGlobalErrorIfNeeded(state: Phase0UiState) {
        val message = state.errorMessage
        if (message == null) {
            lastGlobalErrorMessage = null
            return
        }
        if (state.activeProfile == null || state.snapshot == null || message == lastGlobalErrorMessage) return
        lastGlobalErrorMessage = message
        root.post {
            if (!activity.isFinishing && !activity.isDestroyed) {
                showChoiceDialog(
                    title = activity.getString(R.string.native_opah_needs_attention),
                    explanation = message,
                    choices = listOf(Triple("dismiss", activity.getString(R.string.native_dismiss), activity.getString(R.string.native_return_to_opah))),
                ) { viewModel.clearError() }
            }
        }
    }

    private fun scheduleLiveActionMessageClear(state: Phase0UiState) {
        val message = state.liveActions.errorMessage ?: state.liveActions.message
        if (message == null) {
            liveActionMessageJob?.cancel()
            liveActionMessageJob = null
            scheduledLiveActionMessage = null
            return
        }
        if (message == scheduledLiveActionMessage) return
        liveActionMessageJob?.cancel()
        scheduledLiveActionMessage = message
        liveActionMessageJob = activity.lifecycleScope.launch {
            delay(LIVE_ACTION_MESSAGE_DISPLAY_MILLIS)
            if (scheduledLiveActionMessage == message) {
                scheduledLiveActionMessage = null
                viewModel.clearLiveActionMessage()
            }
        }
    }

    private fun runProtectedAction(scope: PinScope, title: String, action: () -> Unit) {
        val privacy = currentState.privacy
        if (
            !privacy.pinConfigured ||
            scope !in privacy.protectedScopes ||
            scope in privacy.unlockedScopes
        ) {
            action()
            return
        }
        val pending = PendingProtectedAction(scope, title, action)
        pendingProtectedAction = pending
        showPinDialog(
            title = activity.getString(R.string.native_unlock, title),
            onCancelled = {
                if (pendingProtectedAction?.submitted == false) pendingProtectedAction = null
            },
        ) { pin ->
            pendingProtectedAction = pending.copy(submitted = true)
            viewModel.unlockPrivacy(pin)
        }
    }

    private fun resumeProtectedActionIfReady(state: Phase0UiState) {
        val pending = pendingProtectedAction ?: return
        if (!pending.submitted || state.privacy.busy) return
        if (pending.scope in state.privacy.unlockedScopes) {
            pendingProtectedAction = null
            root.post(pending.action)
            return
        }
        val error = state.privacy.errorMessage ?: return
        pendingProtectedAction = null
        root.post {
            if (activity.isFinishing || activity.isDestroyed) return@post
            showChoiceDialog(
                title = activity.getString(R.string.native_pin_not_accepted),
                explanation = error,
                choices = listOf(
                    Triple("retry", activity.getString(R.string.native_try_again), activity.getString(R.string.native_enter_the_pin_again)),
                    Triple("cancel", activity.getString(R.string.ha_action_cancel), activity.getString(R.string.native_do_not_continue_with, pending.title.lowercase())),
                ),
            ) { choice ->
                if (choice == "retry") runProtectedAction(pending.scope, pending.title, pending.action)
            }
        }
    }

    private fun showConnected(state: Phase0UiState) {
        setNavigationVisible(true)
        updateNavigationSelection()
        updateNavigationAppearance(root.navigationOpen)
        when (route.destination) {
            NativeDestination.HOME -> showHome(state)
            NativeDestination.ACTIVITY -> showActivity(state)
            NativeDestination.CLIPS -> showClips(state)
            NativeDestination.CONNECTIONS -> showConnections(state)
            NativeDestination.SETTINGS -> showSettings(state)
        }
        if (pendingDocumentationCameraChooser) {
            pendingDocumentationCameraChooser = false
            root.post(::showCreateCameraViewDialog)
        }
    }

    private fun showHome(state: Phase0UiState) {
        val snapshot = requireNotNull(state.snapshot)
        val cameras = orderedCameras(snapshot.cameras, state.settings.favoriteCameraNames)
            .filterNot { it.name in state.settings.hiddenHomeCameraNames }
        val availableNames = snapshot.cameras.mapTo(mutableSetOf(), Camera::name)
        val tiles = buildList {
            state.settings.savedCameraViews
                .filter { saved -> saved.cameraNames.all(availableNames::contains) }
                .forEach { saved ->
                    val key = "saved:${saved.id}"
                    add(
                        NativeHomeTile(
                            key = key,
                            title = saved.name,
                            subtitle = activity.getString(R.string.native_saved_view_cameras, saved.cameraNames.size),
                            kind = NativeHomeTileKind.SAVED_VIEW,
                            sourceId = saved.id,
                            previewCameraName = saved.cameraNames.firstOrNull(),
                            cameraNames = saved.cameraNames,
                            favorite = key in state.settings.favoriteViewIds,
                        ),
                    )
                }
            snapshot.cameraGroups.sortedBy { it.order }
                .filter { group -> group.cameraNames.size >= 2 && group.cameraNames.all(availableNames::contains) }
                .forEach { group ->
                    val key = "group:${group.name}"
                    val cameraCount = group.cameraNames.size
                    add(
                        NativeHomeTile(
                            key = key,
                            title = group.displayName,
                            subtitle = if (cameraCount <= 4) {
                                activity.getString(R.string.native_camera_group_cameras, cameraCount)
                            } else {
                                activity.getString(R.string.native_camera_group_cameras_choose_up_to_four, cameraCount)
                            },
                            kind = NativeHomeTileKind.CAMERA_GROUP,
                            sourceId = group.name,
                            previewCameraName = group.cameraNames.firstOrNull(),
                            cameraNames = group.cameraNames,
                            favorite = key in state.settings.favoriteViewIds,
                        ),
                    )
                }
            if (snapshot.birdseye.playable) {
                add(
                    NativeHomeTile(
                        key = "birdseye",
                        title = activity.getString(R.string.native_all_cameras),
                        subtitle = activity.getString(R.string.native_birdseye),
                        kind = NativeHomeTileKind.BIRDSEYE,
                        previewCameraName = cameras.firstOrNull()?.name,
                    ),
                )
            }
            cameras.forEach { camera ->
                add(
                    NativeHomeTile(
                        key = "camera:${camera.name}",
                        title = camera.displayName,
                        subtitle = state.health.messagesByCamera[camera.name] ?: "",
                        kind = NativeHomeTileKind.CAMERA,
                        sourceId = camera.name,
                        previewCameraName = camera.name,
                        cameraNames = listOf(camera.name),
                        favorite = camera.name in state.settings.favoriteCameraNames,
                    ),
                )
            }
        }
        val quickActions = buildList {
            val unreviewed = state.review.counts.unreviewedAlerts
            add(
                NativeHomeQuickAction(
                    key = "activity",
                    title = activity.getString(R.string.native_activity_title),
                    detail = if (unreviewed > 0) activity.getString(R.string.native_unreviewed_alerts_from_the_last_24_hours) else activity.getString(R.string.native_review_recent_camera_activity),
                    iconRes = R.drawable.ic_review,
                    accentColor = NativeTheme.palette.activityBadge,
                    value = if (unreviewed > 0) activity.getString(R.string.native_new, unreviewed) else activity.getString(R.string.native_caught_up),
                    badge = if (unreviewed > 0) "$unreviewed" else null,
                    onClick = { navigate(NativeDestination.ACTIVITY) },
                ),
            )
            state.briefing.summary?.let { briefing ->
                add(
                    NativeHomeQuickAction(
                        key = "briefing",
                        title = activity.getString(R.string.native_highlights),
                        detail = state.briefing.errorMessage ?: "${briefingHeadline()} • ${briefingDetail(briefing.cameraCount, briefing.capped)}",
                        iconRes = R.drawable.ic_play,
                        accentColor = NativeTheme.palette.focus,
                        value = if (state.briefing.loading) activity.getString(R.string.native_saving) else activity.getString(R.string.native_clips, briefing.entries.size),
                        enabled = !state.briefing.loading,
                        onClick = ::showBriefingActions,
                    ),
                )
            }
            if (snapshot.capabilities.supports(FrigateFeature.PROFILE_MODES)) {
                add(
                    NativeHomeQuickAction(
                        key = "mode",
                        title = activity.getString(R.string.native_mode),
                        detail = state.modes.statusMessage ?: state.modes.errorMessage ?: activity.getString(R.string.native_change_how_frigate_is_operating),
                        iconRes = R.drawable.ic_mode,
                        accentColor = NativeTheme.palette.activityBadge,
                        value = state.modes.activeMode?.humanize() ?: if (state.modes.loading) activity.getString(R.string.native_loading) else activity.getString(R.string.native_choose),
                        enabled = !state.modes.loading && !state.modes.switching,
                        onClick = ::showModeActions,
                    ),
                )
            }
            if (cameras.size >= 2) {
                add(
                    NativeHomeQuickAction(
                        key = "create-view",
                        title = activity.getString(R.string.native_new_view),
                        detail = activity.getString(R.string.native_put_two_to_four_cameras_together),
                        iconRes = R.drawable.ic_videocam,
                        accentColor = NativeTheme.palette.text,
                        value = activity.getString(R.string.native_create),
                        onClick = ::showCreateCameraViewDialog,
                    ),
                )
                add(
                    NativeHomeQuickAction(
                        key = "monitor",
                        title = activity.getString(R.string.native_monitor),
                        detail = activity.getString(R.string.native_automatically_bring_important_activity_forward),
                        iconRes = R.drawable.ic_picture_in_picture,
                        accentColor = NativeTheme.palette.focus,
                        value = activity.getString(R.string.native_start),
                        onClick = {
                            val cameraNames = cameras.map(Camera::name)
                            if (cameraNames.size <= 4) {
                                viewModel.startMonitorModeForView(activity.getString(R.string.native_all_cameras), cameraNames)
                            } else {
                                showCameraGroupChooserDialog(activity.getString(R.string.native_monitor_mode), cameraNames, preferMonitor = true)
                            }
                        },
                    ),
                )
            }
            if (state.settings.hiddenHomeCameraNames.isNotEmpty()) {
                add(
                    NativeHomeQuickAction(
                        key = "restore",
                        title = activity.getString(R.string.native_restore),
                        detail = activity.getString(R.string.native_restore_the_default_camera_layout),
                        iconRes = R.drawable.ic_retry,
                        accentColor = NativeTheme.palette.secondaryText,
                        value = activity.getString(R.string.native_cameras),
                        onClick = viewModel::restoreHomeDefaults,
                    ),
                )
            }
        }
        val homeState = NativeHomeUiState(
            subtitle = activity.getString(R.string.native_cameras_new_alerts, snapshot.cameras.size, state.review.counts.unreviewedAlerts),
            tiles = tiles.sortedBy { if (it.kind == NativeHomeTileKind.CAMERA) 0 else 1 },
            quickActions = quickActions,
            // Stage 1 hero: most recent unreviewed alert camera, else the first camera.
            // Build 46: an explicit Prev/Next choice while the hero is maximised
            // (heroCameraOverride) wins until the user leaves Home.
            heroCameraName = state.heroCameraOverride
                ?: homeNewAlerts(snapshot.recentReviewItems).firstOrNull()?.camera
                ?: cameras.firstOrNull()?.name,
        )
        if (activeSurfaceKey == "home:dashboard" && activeHome != null) {
            activeHome?.update(homeState)
            activeHome?.updateHeroLive(heroLiveState(homeState.heroCameraName))
            return
        }
        clearActiveSurface()
        setContentInsets(fullScreen = false)
        activeSurfaceKey = "home:dashboard"
        val surface = NativeHomeSurface(
            activity = activity,
            initialState = homeState,
            imageLoadedAtMillis = { cameraName -> viewModel.cachedCameraImage(cameraName)?.loadedAtMillis },
            cachedBitmap = { cameraName -> viewModel.cachedCameraImage(cameraName)?.bitmap },
            refreshBitmap = { cameraName, height -> viewModel.refreshCameraImage(cameraName, height).getOrNull()?.bitmap },
            onPrimary = ::activateHomeTile,
            onOptions = ::showHomeTileOptions,
            heroLiveState = heroLiveState(homeState.heroCameraName),
            onHeroSessionFailed = viewModel::clearHeroLive,
            onHeroMaximisedChanged = { maximised ->
                setNavigationVisible(!maximised)
                setContentInsets(fullScreen = maximised)
            },
            onEnterPictureInPicture = actions.onEnterPictureInPicture,
            onLoadEventThumbnail = { thumbnailRequest, imageView ->
                loadThumbnailRequest(thumbnailRequest, imageView)
            },
        )
        activeHome = surface
        contentHost.removeAllViews()
        contentHost.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        homeBookmark?.let { surface.restoreBookmark(it, requestFocus = !root.navigationOpen) }
    }

    /**
     * Prepared hero live session for the home surface, or null when the
     * preview is off / nothing is prepared. Calls ensureHeroLive first so the
     * request id is fresh — it is idempotent (no-ops when it already matches
     * the camera), so calling it on every Home render is safe. The controls
     * reuse the fullscreen playbackControls list, but Prev/Next switch the
     * hero camera instead of opening the fullscreen player.
     */
    private fun heroLiveState(heroCameraName: String?): NativeHeroLiveState? {
        if (heroCameraName == null) return null
        if (!viewModel.state.value.settings.liveHeroPreview) return null
        viewModel.ensureHeroLive(heroCameraName)
        val hero = viewModel.state.value.heroLive?.takeIf { it.cameraName == heroCameraName } ?: return null
        val latest = viewModel.state.value
        val request = app.opah.tv.playback.PlaybackRequest(
            title = heroCameraName,
            uri = "",
            kind = app.opah.tv.playback.PlaybackKind.LIVE,
            cameraName = heroCameraName,
            liveStreamName = hero.streamName,
        )
        return NativeHeroLiveState(
            requestId = hero.requestId,
            cameraName = heroCameraName,
            previewEnabled = true,
            controls = playbackControls(latest, request, onSelectCamera = viewModel::switchHeroCamera),
            eventItems = liveEventRailItems(latest, request),
            diagnostics = livePlaybackDiagnostics(latest, request),
            autoHideControls = latest.settings.autoHidePlayerControls,
            diagnosticsEnabled = latest.settings.diagnosticsEnabled,
            pictureInPictureAvailable = actions.pictureInPictureAvailable,
        )
    }

    private fun activateHomeTile(tile: NativeHomeTile) {
        val snapshot = currentState.snapshot ?: return
        when (tile.kind) {
            NativeHomeTileKind.CAMERA -> snapshot.cameras.firstOrNull { it.name == tile.sourceId }?.let(viewModel::playAutomatic)
            NativeHomeTileKind.BIRDSEYE -> viewModel.playBirdseye()
            NativeHomeTileKind.CAMERA_GROUP -> {
                tile.sourceId?.let { id -> viewModel.rememberLastViewedTarget(StartupTarget(StartupTargetKind.CAMERA_GROUP, id)) }
                if (tile.cameraNames.size <= 4) {
                    viewModel.openCameraGroup(tile.title, tile.cameraNames)
                } else {
                    showCameraGroupChooserDialog(tile.title, tile.cameraNames)
                }
            }
            NativeHomeTileKind.SAVED_VIEW -> {
                tile.sourceId?.let { id -> viewModel.rememberLastViewedTarget(StartupTarget(StartupTargetKind.SAVED_VIEW, id)) }
                viewModel.openCameraGroup(tile.title, tile.cameraNames)
            }
        }
    }

    private fun showHomeTileOptions(tile: NativeHomeTile) {
        val state = currentState
        when (tile.kind) {
            NativeHomeTileKind.CAMERA -> {
                val cameraName = tile.sourceId ?: return
                val camera = state.snapshot?.cameras?.firstOrNull { it.name == cameraName } ?: return
                val favoriteIndex = state.settings.favoriteCameraNames.indexOf(cameraName)
                val choices = buildList {
                    if (viewModel.canPlayUsingHttps(camera)) {
                        add(Triple("https-live", activity.getString(R.string.native_play_using_another_connection),
                            if (app.opah.tv.playback.isLocalHttpLiveBase(state.activeProfile?.apiBaseUrl))
                                activity.getString(R.string.native_this_local_connection_is_not_encrypted_and_does)
                            else activity.getString(R.string.native_use_this_connection_for_this_viewing_session)))
                    }
                    add(Triple("refresh", activity.getString(R.string.native_refresh_preview), ""))
                    add(Triple("favorite", if (tile.favorite) activity.getString(R.string.native_remove_favorite) else activity.getString(R.string.native_pin_as_favorite), ""))
                    if (favoriteIndex > 0) add(Triple("earlier", activity.getString(R.string.native_move_favorite_earlier), ""))
                    if (favoriteIndex >= 0 && favoriteIndex < state.settings.favoriteCameraNames.lastIndex) {
                        add(Triple("later", activity.getString(R.string.native_move_favorite_later), ""))
                    }
                    if (state.snapshot.ptzCameras.containsKey(cameraName)) {
                        add(Triple("controls", activity.getString(R.string.native_camera_controls), activity.getString(R.string.native_pan_tilt_zoom_and_presets)))
                    }
                    add(Triple("hide", activity.getString(R.string.native_hide_from_cameras), activity.getString(R.string.native_you_can_restore_hidden_cameras_from_cameras)))
                }
                showChoiceDialog(camera.displayName, activity.getString(R.string.native_camera_options), choices) { choice ->
                    when (choice) {
                        "https-live" -> viewModel.playUsingHttps(camera)
                        "refresh" -> activeHome?.refreshPreview(tile.key)
                        "favorite" -> viewModel.toggleFavoriteCamera(cameraName)
                        "earlier" -> viewModel.moveFavoriteCamera(cameraName, -1)
                        "later" -> viewModel.moveFavoriteCamera(cameraName, 1)
                        "controls" -> runProtectedAction(
                            PinScope.ADMINISTRATIVE_ACTIONS,
                            activity.getString(R.string.native_camera_controls_2),
                        ) { viewModel.openPtzControls(camera) }
                        "hide" -> viewModel.hideCameraFromHome(cameraName)
                    }
                }
            }
            NativeHomeTileKind.CAMERA_GROUP,
            NativeHomeTileKind.SAVED_VIEW,
            -> {
                val favoriteIndex = state.settings.favoriteViewIds.indexOf(tile.key)
                val choices = buildList {
                    add(Triple("refresh", activity.getString(R.string.native_refresh_preview), ""))
                    add(Triple("favorite", if (tile.favorite) activity.getString(R.string.native_remove_favorite) else activity.getString(R.string.native_pin_as_favorite), ""))
                    if (favoriteIndex > 0) add(Triple("earlier", activity.getString(R.string.native_move_favorite_earlier), ""))
                    if (favoriteIndex >= 0 && favoriteIndex < state.settings.favoriteViewIds.lastIndex) {
                        add(Triple("later", activity.getString(R.string.native_move_favorite_later), ""))
                    }
                    add(Triple("monitor", activity.getString(R.string.native_start_monitor_mode), activity.getString(R.string.native_automatically_bring_important_activity_forward)))
                    if (tile.kind == NativeHomeTileKind.SAVED_VIEW) {
                        add(Triple("delete", activity.getString(R.string.native_delete_saved_view), activity.getString(R.string.native_the_cameras_themselves_are_not_changed)))
                    }
                }
                showChoiceDialog(tile.title, activity.getString(R.string.native_view_options), choices) { choice ->
                    when (choice) {
                        "refresh" -> activeHome?.refreshPreview(tile.key)
                        "favorite" -> viewModel.toggleFavoriteView(tile.key)
                        "earlier" -> viewModel.moveFavoriteView(tile.key, -1)
                        "later" -> viewModel.moveFavoriteView(tile.key, 1)
                        "monitor" -> if (tile.cameraNames.size <= 4) {
                            viewModel.startMonitorModeForView(tile.title, tile.cameraNames)
                        } else {
                            showCameraGroupChooserDialog(tile.title, tile.cameraNames, preferMonitor = true)
                        }
                        "delete" -> tile.sourceId?.let { viewId ->
                            runProtectedAction(PinScope.DESTRUCTIVE_ACTIONS, activity.getString(R.string.native_deleting_saved_views)) {
                                viewModel.deleteCameraView(viewId)
                            }
                        }
                    }
                }
            }
            NativeHomeTileKind.BIRDSEYE -> showChoiceDialog(tile.title, activity.getString(R.string.native_view_options),
                listOf(Triple("refresh", activity.getString(R.string.native_refresh_preview), ""))) { activeHome?.refreshPreview(tile.key) }
        }
    }

    /** Briefing headline/detail resolved in the current locale at render time
     *  (never cached in the ViewModel — see build 43). */
    private fun briefingHeadline(): String =
        activity.getString(R.string.native_briefing_headline)

    private fun briefingDetail(cameraCount: Int, capped: Boolean): String {
        val highlights = activity.resources.getQuantityString(
            R.plurals.native_briefing_highlights_cameras,
            cameraCount,
            cameraCount,
        )
        return if (capped) {
            "$highlights • ${activity.getString(R.string.native_briefing_more_available)}"
        } else {
            highlights
        }
    }

    private fun showBriefingActions() {
        if (currentState.briefing.loading) return
        val briefing = currentState.briefing.summary ?: return
        showChoiceDialog(
            title = briefingHeadline(),
            explanation = currentState.briefing.errorMessage ?: briefingDetail(briefing.cameraCount, briefing.capped),
            choices = listOf(
                Triple("play", activity.getString(R.string.native_play_highlights), activity.getString(R.string.native_clips_play_automatically, briefing.entries.size)),
                Triple("review", activity.getString(R.string.native_review_as_a_list), activity.getString(R.string.native_open_the_highlighted_activity)),
                Triple("dismiss", activity.getString(R.string.native_dismiss_this_summary), activity.getString(R.string.native_it_will_not_be_shown_again)),
            ),
        ) { choice ->
            when (choice) {
                "play" -> viewModel.playBriefingHighlights()
                "review" -> {
                    destinationLocations[route.destination] = currentLocation()
                    applyLocation(NativeLocation(NativeRoute(NativeDestination.ACTIVITY)))
                    viewModel.openBriefingReviewQueue()
                    render(viewModel.state.value)
                }
                "dismiss" -> viewModel.dismissBriefing()
            }
        }
    }

    private fun showCreateCameraViewDialog() {
        val cameras = currentState.snapshot?.cameras.orEmpty()
        if (cameras.size < 2) return
        showNativeCameraViewDialog(activity, createDialog(), cameras) { name, selected ->
            viewModel.saveCameraView(name, selected)
        }
    }

    private fun showCameraGroupChooserDialog(
        title: String,
        cameraNames: List<String>,
        preferMonitor: Boolean = false,
    ) {
        val cameras = currentState.snapshot?.cameras.orEmpty()
            .filter { it.name in cameraNames }
        if (cameras.size < 2) return
        val dialog = createDialog()
        val selected = linkedSetOf<String>()
        val explanation = TextView(activity).apply {
            textSize = 14f
            setTextColor(NativeTheme.palette.secondaryText)
            setPadding(0, activity.dp(4), 0, activity.dp(10))
        }
        val recycler = RecyclerView(activity).apply {
            layoutManager = NativeLinearLayoutManager(activity)
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val watchButton = dialogButton(activity.getString(R.string.native_watch)) {
            if (selected.size in 2..4) {
                dialog.dismiss()
                viewModel.openCameraGroup(title, selected.toList())
            }
        }
        val monitorButton = dialogButton(activity.getString(R.string.native_start_monitor_mode)) {
            if (selected.size in 2..4) {
                dialog.dismiss()
                viewModel.startMonitorModeForView(title, selected.toList())
            }
        }
        lateinit var adapter: NativeListAdapter
        fun updateChoices(restoreKey: String? = null) {
            explanation.text = activity.resources.getQuantityString(
                R.plurals.native_camera_selection_count,
                selected.size,
                selected.size,
            )
            val valid = selected.size in 2..4
            watchButton.isEnabled = valid
            watchButton.alpha = if (valid) 1f else 0.42f
            monitorButton.isEnabled = valid
            monitorButton.alpha = if (valid) 1f else 0.42f
            val models = cameras.map { camera ->
                val chosen = camera.name in selected
                NativeRowModel(
                    key = "camera:${camera.name}",
                    title = camera.displayName,
                    description = if (chosen) activity.getString(R.string.native_included_in_this_view) else activity.getString(R.string.native_not_included),
                    kind = NativeRowKind.CHOICE,
                    enabled = chosen || selected.size < 4,
                    selected = chosen,
                )
            }
            adapter.submitList(models) {
                val position = models.indexOfFirst { it.key == restoreKey }.takeIf { it >= 0 } ?: 0
                recycler.post {
                    recycler.scrollToPosition(position)
                    recycler.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
                }
            }
        }
        adapter = NativeListAdapter(
            onActivate = { key ->
                val cameraName = key.removePrefix("camera:")
                if (cameraName in selected) selected.remove(cameraName) else if (selected.size < 4) selected.add(cameraName)
                updateChoices(key)
            },
            onFocused = { _, _ -> Unit },
        )
        recycler.addNativeFlatDividers()
        recycler.adapter = adapter
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                text = title
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
            })
            addView(explanation)
            addView(
                recycler,
                LinearLayout.LayoutParams(
                    activity.dp(680),
                    activity.dp(nativeDialogListHeightDp(cameras.size)),
                ),
            )
            addView(
                LinearLayout(activity).apply {
                    gravity = Gravity.END
                    addView(dialogButton(activity.getString(R.string.ha_action_cancel)) { dialog.dismiss() })
                    addView(watchButton)
                    addView(monitorButton)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(58)).apply {
                    topMargin = activity.dp(10)
                },
            )
        }
        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        dialog.setOnShowListener {
            dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            updateChoices()
            if (preferMonitor) monitorButton.contentDescription = activity.getString(R.string.native_start_monitor_mode_after_choosing_two_to_four_ca)
        }
        dialog.show()
    }

    private fun showModeActions() {
        val modes = currentState.modes
        if (!modes.loadedOnce) {
            viewModel.loadModes()
            return
        }
        val canSwitch = currentState.snapshot?.capabilities?.supports(FrigateFeature.PROFILE_MODE_SWITCH) == true
        if (!canSwitch || modes.switching) return
        val choices = buildList {
            add(Triple("__default__", activity.getString(R.string.native_default), if (modes.activeMode == null) activity.getString(R.string.native_selected) else ""))
            modes.modes.forEach { mode ->
                add(Triple(mode.name, mode.displayName, if (modes.activeMode == mode.name) activity.getString(R.string.native_selected) else ""))
            }
            if (modes.undoAvailable) add(Triple("__undo__", activity.getString(R.string.native_undo_last_mode_change), ""))
        }
        showChoiceDialog(activity.getString(R.string.native_choose_a_mode), activity.getString(R.string.native_modes_change_frigate_behavior), choices) { choice ->
            when (choice) {
                "__default__" -> runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_mode_changes)) {
                    viewModel.switchMode(null)
                }
                "__undo__" -> runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_mode_changes)) {
                    viewModel.undoModeSwitch()
                }
                else -> runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_mode_changes)) {
                    viewModel.switchMode(choice)
                }
            }
        }
    }

    private fun showActivity(state: Phase0UiState) {
        if (
            state.privacy.pinConfigured &&
            PinScope.ACTIVITY_HISTORY_SEARCH in state.privacy.protectedScopes &&
            PinScope.ACTIVITY_HISTORY_SEARCH !in state.privacy.unlockedScopes
        ) {
            showProtectedContentGate(
                surfaceKey = "activity-tools",
                title = activity.getString(R.string.native_activity_tools_are_locked),
                description = activity.getString(R.string.native_enter_the_opah_pin_to_use_history_and_search_on),
            )
            return
        }
        if (
            activityPage == NativeActivityPage.MOTION &&
            state.snapshot?.capabilities?.supports(FrigateFeature.MOTION_SEARCH) != true
        ) {
            activityPage = NativeActivityPage.NEW
        }
        when (activityPage) {
            NativeActivityPage.NEW -> showReviewActivity(state, reviewed = false)
            NativeActivityPage.REVIEWED -> showReviewActivity(state, reviewed = true)
            NativeActivityPage.HISTORY -> showActivityHistory(state)
            NativeActivityPage.SEARCH -> showActivitySearch(state)
            NativeActivityPage.MOTION -> showMotionSearch(state)
        }
    }

    private fun showReviewActivity(state: Phase0UiState, reviewed: Boolean) {
        if (!state.review.loadedOnce && !state.review.loading) viewModel.loadReview()
        val visibleItems = state.review.visibleReviewItems(reviewed)
        val visibleItemIds = visibleItems.map(ReviewItem::id)
        val rows = buildList {
            visibleItems.forEach { item -> add(reviewRow("activity:item", item, state, visibleItemIds)) }
            if (!state.review.queueActive && (state.review.hasMore || state.review.loadingMore)) {
                add(action("activity:load-more", if (state.review.loadingMore) activity.getString(R.string.native_loading_more_activity) else activity.getString(R.string.native_load_more_activity),
                    enabled = !state.review.loadingMore) { viewModel.loadMoreReview() })
            }
        }
        val details = visibleItems.associate { item ->
            val objectLabel = (item.objects + item.audio).distinct().take(4)
                .joinToString(", ") { it.replace('_', ' ').replaceFirstChar(Char::uppercase) }
                .ifBlank { activity.getString(R.string.native_camera_activity) }
            val relative = DateUtils.getRelativeTimeSpanString(
                (item.startTime * 1_000.0).toLong(),
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            ).toString()
            val actions = buildList {
                state.review.actionErrorFor(item.id)?.takeIf { it.canRetry }?.let { failure ->
                    add(action("activity:detail:retry:${item.id}", activity.getString(R.string.native_retry), failure.message,
                        enabled = !state.review.hasPendingWrite()) {
                        retryReviewAction(item, failure)
                    })
                }
                add(
                    action(
                        "activity:detail:play:${item.id}",
                        activity.getString(R.string.native_play_recording),
                        enabled = item.recordingAvailable != false,
                    ) { viewModel.playReview(item, visibleActivityItemIds = visibleItemIds) },
                )
                add(
                    action(
                        "activity:detail:reviewed:${item.id}",
                        if (item.hasBeenReviewed) activity.getString(R.string.native_mark_unreviewed) else activity.getString(R.string.native_mark_reviewed),
                        value = if (item.hasBeenReviewed) activity.getString(R.string.native_reviewed) else activity.getString(R.string.native_new_2),
                        enabled = !state.review.hasPendingWrite(),
                    ) { viewModel.setReviewReviewed(item, !item.hasBeenReviewed) },
                )
                if (item.recordingAvailable != false) {
                    val saved = item.id in state.review.savedClipItemIds
                    add(
                        action(
                            "activity:detail:save:${item.id}",
                            if (saved) activity.getString(R.string.native_recording_saved) else activity.getString(R.string.native_save_recording),
                            enabled = !saved && !state.review.hasPendingWrite(),
                            selected = saved,
                        ) {
                            runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_saving_recordings)) {
                                viewModel.saveReviewClip(item)
                            }
                        },
                    )
                    if (
                        state.snapshot?.capabilities?.supports(FrigateFeature.MULTI_CAMERA_EXPORT) == true &&
                        state.snapshot.cameras.size > 1
                    ) {
                        add(
                            action(
                                "activity:detail:save-all:${item.id}",
                                activity.getString(R.string.native_save_all_camera_angles),
                                activity.getString(R.string.native_choose_cameras_covering_the_same_moment),
                                enabled = !state.review.hasPendingWrite(),
                            ) { showSaveAllAnglesDialog(item) },
                        )
                    }
                }
                if (state.snapshot?.capabilities?.supports(FrigateFeature.SEMANTIC_SEARCH) == true &&
                    item.activitySimilaritySeed() != null) {
                    add(action("activity:detail:similar:${item.id}", activity.getString(R.string.native_find_similar_activity)) {
                        if (viewModel.findSimilarActivity(item)) {
                            activitySearchDraftFilters = null
                            activityPage = NativeActivityPage.SEARCH
                            render(viewModel.state.value.projectForPrivacy())
                        }
                    })
                }
            }
            val body = buildList {
                item.zones.takeIf(List<String>::isNotEmpty)?.let { add(activity.getString(R.string.native_zones, it.joinToString { zone -> zone.humanize() })) }
                item.summary?.shortSummary?.takeIf(String::isNotBlank)?.let(::add)
                add(if (item.hasBeenReviewed) activity.getString(R.string.native_reviewed) else activity.getString(R.string.native_not_reviewed))
            }.joinToString(" • ")
            "activity:item:${item.id}" to NativeBrowserDetail(
                key = item.id,
                title = cameraDisplayName(item.camera, state),
                subtitle = "$objectLabel • $relative",
                body = body,
                errorMessage = state.review.actionErrorFor(item.id)?.message,
                thumbnail = NativeThumbnailRequest(NativeThumbnailKind.REVIEW, item.id),
                actions = actions,
            )
        }
        val pageLabel = if (reviewed) activity.getString(R.string.native_reviewed) else activity.getString(R.string.native_new_2)
        val count = visibleItems.size
        showMediaBrowser(
            surfaceKey = "activity:${if (reviewed) "reviewed" else "new"}",
            state = NativeBrowserUiState(
                title = activity.getString(R.string.native_activity_title),
                subtitle = when {
                    state.review.loading -> activity.getString(R.string.native_loading_activity)
                    state.review.errorMessage != null -> state.review.errorMessage
                    state.review.queueActive -> activity.getString(R.string.native_in_this_review, state.review.queueTitle, count, if (count == 1) activity.getString(R.string.native_item) else activity.getString(R.string.native_items))
                    state.review.queueCompleted -> activity.getString(R.string.native_review_complete)
                    else -> "$count ${pageLabel.lowercase()} ${if (count == 1) activity.getString(R.string.native_item) else activity.getString(R.string.native_items)} • ${activity.getString(state.review.filters.timeRange.displayNameRes)}"
                },
                tabs = activityTabs(state),
                tools = activityTools(state),
                rows = rows,
                details = details,
                preferredSelectionKey = state.review.selectedItemId?.takeIf { state.review.queueActive }?.let { "activity:item:$it" },
                // The first load may begin after this render's state snapshot was collected.
                loading = state.review.loading || (!state.review.loadedOnce &&
                    (viewModel.state.value.review.loading || viewModel.state.value.review.loadedOnce)),
                emptyTitle = if (state.review.loading) activity.getString(R.string.native_loading_activity) else activity.getString(R.string.native_no_activity, pageLabel.lowercase()),
                emptyBody = if (reviewed) {
                    activity.getString(R.string.native_activity_you_review_or_finish_playing_will_appea)
                } else {
                    activity.getString(R.string.native_new_camera_activity_will_appear_here)
                },
            ),
        )
    }

    private fun retryReviewAction(item: ReviewItem, error: ReviewActionError) {
        if (error.itemId != item.id) return
        when (error.action) {
            ReviewAction.MARK_REVIEWED -> viewModel.setReviewReviewed(item, error.reviewed)
            ReviewAction.SAVE_CLIP -> runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_saving_recordings)) {
                viewModel.saveReviewClip(item)
            }
            ReviewAction.SAVE_ALL_ANGLES -> if (error.cameraNames.isEmpty()) showSaveAllAnglesDialog(item) else {
                runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_saving_recordings)) {
                    viewModel.saveReviewAllAngles(item, error.cameraNames)
                }
            }
        }
    }

    private fun activityTabs(state: Phase0UiState): List<NativeBrowserTab> {
        fun page(key: String, label: String, page: NativeActivityPage, enabled: Boolean = true): NativeBrowserTab {
            handlers[key] = {
                activityPage = page
                when (page) {
                    NativeActivityPage.NEW,
                    NativeActivityPage.REVIEWED,
                    -> viewModel.loadReview()
                    NativeActivityPage.HISTORY -> if (!currentState.history.loadedOnce) viewModel.loadHistory()
                    NativeActivityPage.SEARCH,
                    NativeActivityPage.MOTION,
                    -> Unit
                }
                render(currentState)
            }
            return NativeBrowserTab(key, label, activityPage == page, enabled)
        }
        handlers["activity:refresh"] = {
            when (activityPage) {
                NativeActivityPage.NEW,
                NativeActivityPage.REVIEWED,
                -> viewModel.loadReview()
                NativeActivityPage.HISTORY -> viewModel.loadHistory()
                NativeActivityPage.SEARCH -> viewModel.repeatActivitySearch(
                    activitySearchDraftFilters ?: state.activitySearch.filters,
                )
                NativeActivityPage.MOTION -> Unit
            }
        }
        handlers["activity:filter"] = ::showActivityFilterActions
        return buildList {
            add(page("activity:page:new", activity.getString(R.string.native_new_2), NativeActivityPage.NEW))
            add(page("activity:page:reviewed", activity.getString(R.string.native_reviewed), NativeActivityPage.REVIEWED))
            add(page("activity:page:history", activity.getString(R.string.native_history), NativeActivityPage.HISTORY))
            add(page("activity:page:search", activity.getString(R.string.native_search), NativeActivityPage.SEARCH))
            add(page(
                "activity:page:motion",
                activity.getString(R.string.native_motion),
                NativeActivityPage.MOTION,
                state.snapshot?.capabilities?.supports(FrigateFeature.MOTION_SEARCH) == true,
            ))
        }
    }

    private fun activityTools(state: Phase0UiState): List<NativeBrowserTool> = when {
        state.review.queueActive && activityPage in listOf(NativeActivityPage.NEW, NativeActivityPage.REVIEWED) -> {
            handlers["activity:leave-queue"] = { viewModel.endReviewQueue(); viewModel.loadReview() }
            listOf(NativeBrowserTool("activity:leave-queue", activity.getString(R.string.native_all_activity), activity.getString(R.string.native_leave_this_review)))
        }
        else -> when (activityPage) {
        NativeActivityPage.NEW -> {
            val count = state.review.unreviewedShownActivity().size
            handlers["activity:mark-all"] = { showMarkShownActivityReviewedConfirmation(count) }
            listOf(
                NativeBrowserTool("activity:filter", activity.getString(R.string.native_filter), state.review.filters.summaryWithoutStatus()),
                NativeBrowserTool(
                    "activity:mark-all",
                    if (state.review.markingAllReviewed) activity.getString(R.string.native_saving) else activity.getString(R.string.native_mark_all_reviewed),
                    if (count > 0) activity.getString(R.string.native_new, count) else activity.getString(R.string.native_caught_up),
                    enabled = count > 0 && !state.review.hasPendingWrite(),
                    primary = true,
                ),
                NativeBrowserTool("activity:refresh", activity.getString(R.string.native_refresh), enabled = !state.review.loading),
            )
        }
        NativeActivityPage.REVIEWED -> listOf(
            NativeBrowserTool("activity:filter", activity.getString(R.string.native_filter), state.review.filters.summaryWithoutStatus()),
            NativeBrowserTool("activity:refresh", activity.getString(R.string.native_refresh), enabled = !state.review.loading),
        )
        NativeActivityPage.HISTORY -> listOf(
            NativeBrowserTool("activity:refresh", activity.getString(R.string.native_refresh), enabled = !state.history.loading),
        )
        NativeActivityPage.SEARCH -> emptyList()
        NativeActivityPage.MOTION -> emptyList()
        }
    }

    private fun showActivityFilterActions() {
        val filters = currentState.review.filters
        val selected = filters.severity
        val unreviewedShownCount = currentState.review.unreviewedShownActivity().size
        showChoiceDialog(
            activity.getString(R.string.native_show_activity),
            activity.getString(R.string.native_choose_the_activity_type_camera_object_area_and),
            buildList {
                add(Triple("alerts", activity.getString(R.string.native_alerts), if (selected == app.opah.tv.data.model.ReviewSeverity.ALERT) activity.getString(R.string.native_selected) else ""))
                add(Triple("detections", activity.getString(R.string.native_detections), if (selected == app.opah.tv.data.model.ReviewSeverity.DETECTION) activity.getString(R.string.native_selected) else ""))
                add(Triple("motion", activity.getString(R.string.native_significant_motion), if (selected == app.opah.tv.data.model.ReviewSeverity.SIGNIFICANT_MOTION) activity.getString(R.string.native_selected) else ""))
                add(Triple("all", activity.getString(R.string.native_all_activity), if (selected == null) activity.getString(R.string.native_selected) else ""))
                add(Triple("camera", activity.getString(R.string.native_camera), filters.camera?.let { cameraDisplayName(it, currentState) } ?: activity.getString(R.string.native_all_cameras)))
                add(Triple("label", activity.getString(R.string.native_object), filters.label?.humanize() ?: activity.getString(R.string.native_all_objects)))
                add(Triple("zone", activity.getString(R.string.native_area), filters.zone?.humanize() ?: activity.getString(R.string.native_all_areas)))
                add(Triple("time", activity.getString(R.string.native_time), activity.getString(filters.timeRange.displayNameRes)))
                add(Triple("clear", activity.getString(R.string.native_clear_detailed_filters), activity.getString(R.string.native_keep_the_selected_activity_type)))
                if (unreviewedShownCount > 0 && !currentState.review.queueActive) {
                    add(Triple("queue", activity.getString(R.string.native_review_all_new_activity), activity.getString(R.string.native_items_2, unreviewedShownCount)))
                }
                if (currentState.review.hasMore && !currentState.review.loadingMore) {
                    add(Triple("more", activity.getString(R.string.native_load_more), activity.getString(R.string.native_more_activity_is_available)))
                }
            },
        ) { choice ->
            when (choice) {
                "alerts" -> viewModel.updateReviewSeverity(app.opah.tv.data.model.ReviewSeverity.ALERT)
                "detections" -> viewModel.updateReviewSeverity(app.opah.tv.data.model.ReviewSeverity.DETECTION)
                "motion" -> viewModel.updateReviewSeverity(app.opah.tv.data.model.ReviewSeverity.SIGNIFICANT_MOTION)
                "all" -> viewModel.updateReviewSeverity(null)
                "camera" -> showReviewCameraFilter()
                "label" -> showReviewLabelFilter()
                "zone" -> showReviewZoneFilter()
                "time" -> showReviewTimeFilter()
                "clear" -> viewModel.applyReviewFilters(
                    filters.copy(
                        camera = null,
                        label = null,
                        zone = null,
                        timeRange = ReviewTimeRange.LAST_DAY,
                        reviewStatus = ReviewStatusFilter.ALL,
                    ),
                )
                "queue" -> {
                    activityPage = NativeActivityPage.NEW
                    viewModel.startReviewQueue()
                    render(viewModel.state.value)
                }
                "more" -> viewModel.loadMoreReview()
            }
        }
    }

    private fun showMarkShownActivityReviewedConfirmation(count: Int) {
        if (count <= 0 || currentState.review.hasPendingWrite()) return
        showChoiceDialog(
            title = activity.getString(R.string.native_mark_reviewed_2, count, if (count == 1) activity.getString(R.string.native_item) else activity.getString(R.string.native_items)),
            explanation = activity.getString(R.string.native_this_updates_the_new_activity_currently_shown_in),
            choices = listOf(
                Triple("cancel", activity.getString(R.string.native_keep_as_new), activity.getString(R.string.native_nothing_changes)),
                Triple("confirm", activity.getString(R.string.native_mark_reviewed), activity.getString(R.string.native_you_can_change_individual_items_later)),
            ),
        ) { choice ->
            if (choice == "confirm") viewModel.markAllShownActivityReviewed()
        }
    }

    private fun showReviewCameraFilter() {
        val selected = currentState.review.filters.camera
        val choices = listOf(Triple("__all__", activity.getString(R.string.native_all_cameras), if (selected == null) activity.getString(R.string.native_selected) else "")) +
            currentState.snapshot?.cameras.orEmpty().map { camera ->
                Triple(camera.name, camera.displayName, if (selected == camera.name) activity.getString(R.string.native_selected) else "")
            }
        showChoiceDialog(activity.getString(R.string.native_choose_camera), activity.getString(R.string.native_only_show_activity_from_one_camera), choices) { value ->
            viewModel.applyReviewFilters(currentState.review.filters.copy(camera = value.takeUnless { it == "__all__" }))
        }
    }

    private fun showReviewLabelFilter() {
        val selected = currentState.review.filters.label
        val choices = listOf(Triple("__all__", activity.getString(R.string.native_all_objects), if (selected == null) activity.getString(R.string.native_selected) else "")) +
            currentState.review.knownLabels.sorted().map { label ->
                Triple(label, label.humanize(), if (selected == label) activity.getString(R.string.native_selected) else "")
            }
        showChoiceDialog(activity.getString(R.string.native_choose_object), activity.getString(R.string.native_filter_using_object_labels_already_seen_by_this), choices) { value ->
            viewModel.applyReviewFilters(currentState.review.filters.copy(label = value.takeUnless { it == "__all__" }))
        }
    }

    private fun showReviewZoneFilter() {
        val selected = currentState.review.filters.zone
        val choices = listOf(Triple("__all__", activity.getString(R.string.native_all_areas), if (selected == null) activity.getString(R.string.native_selected) else "")) +
            currentState.review.knownZones.sorted().map { zone ->
                Triple(zone, zone.humanize(), if (selected == zone) activity.getString(R.string.native_selected) else "")
            }
        showChoiceDialog(activity.getString(R.string.native_choose_area), activity.getString(R.string.native_filter_using_frigate_zones_already_seen_by_this), choices) { value ->
            viewModel.applyReviewFilters(currentState.review.filters.copy(zone = value.takeUnless { it == "__all__" }))
        }
    }

    private fun showReviewTimeFilter() {
        val selected = currentState.review.filters.timeRange
        showChoiceDialog(
            activity.getString(R.string.native_choose_recent_period),
            activity.getString(R.string.native_how_far_back_activity_should_look),
            ReviewTimeRange.entries.map { range ->
                Triple(range.name, activity.getString(range.displayNameRes), if (selected == range) activity.getString(R.string.native_selected) else "")
            },
        ) { value ->
            viewModel.applyReviewFilters(currentState.review.filters.copy(timeRange = ReviewTimeRange.valueOf(value)))
        }
    }

    private fun showSaveAllAnglesDialog(item: ReviewItem, selectedCameraNames: Set<String> = setOf(item.camera)) {
        val cameras = currentState.snapshot?.cameras.orEmpty()
        if (cameras.isEmpty()) return
        val selected = selectedCameraNames.intersect(cameras.mapTo(linkedSetOf(), Camera::name)) + item.camera
        val displayNames = cameras.associate { it.name to it.displayName }
        val choices = buildList {
            add(
                Triple(
                    "__save__",
                    activity.getString(R.string.native_save, selected.size, if (selected.size == 1) activity.getString(R.string.native_angle) else activity.getString(R.string.native_angles)),
                    selected.joinToString(" • ") { displayNames[it] ?: it },
                ),
            )
            cameras.forEach { camera ->
                if (camera.name == item.camera) {
                    add(Triple("required:${camera.name}", camera.displayName, activity.getString(R.string.native_current_camera_always_included)))
                } else {
                    add(
                        Triple(
                            "camera:${camera.name}",
                            camera.displayName,
                            if (camera.name in selected) activity.getString(R.string.native_included_select_to_remove) else activity.getString(R.string.native_not_included_select_to_add),
                        ),
                    )
                }
            }
        }
        showChoiceDialog(
            activity.getString(R.string.native_save_all_angles),
            activity.getString(R.string.native_choose_cameras_covering_the_same_moment),
            choices,
        ) { choice ->
            when {
                choice == "__save__" -> runProtectedAction(
                    PinScope.ADMINISTRATIVE_ACTIONS,
                    activity.getString(R.string.native_saving_recordings),
                ) { viewModel.saveReviewAllAngles(item, selected) }
                choice.startsWith("camera:") -> {
                    val cameraName = choice.removePrefix("camera:")
                    showSaveAllAnglesDialog(
                        item,
                        if (cameraName in selected) selected - cameraName else selected + cameraName,
                    )
                }
                choice.startsWith("required:") -> showSaveAllAnglesDialog(item, selected)
            }
        }
    }

    private fun showActivityHistory(state: Phase0UiState) {
        if (!state.history.loadedOnce && !state.history.loading) viewModel.loadHistory()
        val cameraName = state.history.cameraName
        val cameraLabel = cameraName?.let { cameraDisplayName(it, state) } ?: activity.getString(R.string.native_camera)
        val hourStart = state.history.hourStartSeconds
        val slots = if (hourStart != null) {
            historySlots(hourStart, state.history.segments, System.currentTimeMillis() / 1_000.0)
        } else {
            emptyList()
        }
        val rows = slots.map { slot ->
            val key = nativeHistoryRowKey(cameraName, slot)
            action(
                key = key,
                title = "${formatTime(slot.startTime)}–${formatTime(slot.endTime)}",
                description = if (slot.available) activity.getString(R.string.native_recording_available) else activity.getString(R.string.native_no_recording_in_this_period),
                value = if (slot.available) activity.getString(R.string.native_play) else activity.getString(R.string.native_unavailable),
                enabled = slot.available,
            ) { viewModel.playHistorySlot(slot) }
        }
        val details = slots.map { slot ->
            val key = nativeHistoryRowKey(cameraName, slot)
            val motion = state.history.motion
                .filter { it.startTime >= slot.startTime && it.startTime < slot.endTime }
                .sumOf { it.motion }
            key to NativeBrowserDetail(
                key = key,
                title = cameraLabel,
                subtitle = "${formatDate(slot.startTime)} • ${formatTime(slot.startTime)}–${formatTime(slot.endTime)}",
                body = if (slot.available) activity.getString(R.string.native_recording_available_motion_points, motion.toInt()) else activity.getString(R.string.native_frigate_reported_no_recording_for_this_period),
                actions = buildList {
                    add(action("$key:play", activity.getString(R.string.native_play_this_period), enabled = slot.available) { viewModel.playHistorySlot(slot) })
                    if (cameraName != null && slot.available) {
                        add(action("$key:motion", activity.getString(R.string.native_find_motion_near_here)) {
                            viewModel.startMotionSearch(cameraName, slot.startTime)
                            activityPage = NativeActivityPage.MOTION
                            render(currentState)
                        })
                    }
                },
            )
        }.toMap()
        handlers["activity:history:camera"] = ::showHistoryCameraChoices
        handlers["activity:history:date"] = { showHistoryDateChoices() }
        handlers["activity:history:earlier"] = { viewModel.moveHistoryHour(-1) }
        handlers["activity:history:later"] = { viewModel.moveHistoryHour(1) }
        showMediaBrowser(
            "activity:history",
            NativeBrowserUiState(
                title = activity.getString(R.string.native_activity_title),
                subtitle = when {
                    state.history.loading -> activity.getString(R.string.native_loading_recording_history)
                    state.history.errorMessage != null -> state.history.errorMessage
                    hourStart != null -> "$cameraLabel • ${formatDate(hourStart)} • ${formatTime(hourStart)}"
                    else -> activity.getString(R.string.native_choose_a_camera_to_browse_recordings)
                },
                tabs = activityTabs(state),
                tools = listOf(
                    NativeBrowserTool("activity:history:camera", activity.getString(R.string.native_camera), cameraLabel, field = true),
                    NativeBrowserTool("activity:history:date", activity.getString(R.string.native_date_time), enabled = !state.history.loading),
                    NativeBrowserTool("activity:history:earlier", activity.getString(R.string.native_earlier), enabled = !state.history.loading),
                    NativeBrowserTool("activity:history:later", activity.getString(R.string.native_later), enabled = !state.history.loading &&
                        hourStart != null && hourStart + 3_600.0 <= System.currentTimeMillis() / 1_000.0),
                    NativeBrowserTool("activity:refresh", activity.getString(R.string.native_refresh), enabled = !state.history.loading),
                ),
                rows = rows,
                details = details,
                loading = state.history.loading || (!state.history.loadedOnce &&
                    (viewModel.state.value.history.loading || viewModel.state.value.history.loadedOnce)),
                emptyTitle = if (state.history.loading) activity.getString(R.string.native_loading_history) else activity.getString(R.string.native_no_recording_periods_found),
                emptyBody = activity.getString(R.string.native_choose_another_camera_or_hour),
            ),
        )
    }

    private fun showHistoryCameraChoices() {
        val cameras = currentState.snapshot?.cameras.orEmpty()
        showChoiceDialog(
            activity.getString(R.string.native_history_camera),
            activity.getString(R.string.native_choose_which_camera_recording_history_to_browse),
            cameras.map { camera -> Triple(camera.name, camera.displayName, if (camera.name == currentState.history.cameraName) activity.getString(R.string.native_selected) else "") },
        ) { cameraName -> viewModel.loadHistory(cameraName) }
    }

    private fun showHistoryDateChoices(
        anchorMillis: Long = currentState.history.hourStartSeconds?.let { (it * 1_000).toLong() }
            ?: System.currentTimeMillis(),
    ) {
        val now = System.currentTimeMillis()
        val zone = java.util.TimeZone.getDefault()
        val dates = historyDateChoices(anchorMillis, now, zone)
        if (dates.isEmpty()) return
        val today = historyDateChoices(now, now, zone).first()
        val yesterday = shiftHistoryDate(today, -1, zone)
        val selectedDate = currentState.history.hourStartSeconds?.let {
            historyDateChoices((it * 1_000).toLong(), now, zone).firstOrNull()
        }
        val choices = buildList {
            if (dates.first() != today) add(Triple("today", activity.getString(R.string.native_today), activity.getString(R.string.native_jump_to_today_s_recordings)))
            dates.forEach { day ->
                val label = when (day) {
                    today -> activity.getString(R.string.native_today)
                    yesterday -> activity.getString(R.string.native_yesterday)
                    else -> DateFormat.getDateInstance(DateFormat.FULL).apply { timeZone = zone }.format(Date(day))
                }
                add(Triple("history:date:$day", label, if (day == selectedDate) activity.getString(R.string.native_selected_date) else activity.getString(R.string.native_choose_an_hour)))
            }
            if (shiftHistoryDate(dates.last(), -1, zone) >= 0L) {
                add(Triple("older", activity.getString(R.string.native_earlier_dates), activity.getString(R.string.native_previous_seven_days)))
            }
            if (dates.first() != today) add(Triple("newer", activity.getString(R.string.native_more_recent_dates), activity.getString(R.string.native_next_seven_days)))
        }
        showChoiceDialog(activity.getString(R.string.native_recording_date), activity.getString(R.string.native_choose_a_date_in, zone.id.replace('_', ' ')), choices) { choice ->
            when (choice) {
                "today" -> showHistoryHourChoices(today)
                "older" -> showHistoryDateChoices(shiftHistoryDate(dates.last(), -1, zone))
                "newer" -> showHistoryDateChoices(shiftHistoryDate(dates.first(), 7, zone))
                else -> choice.removePrefix("history:date:").toLongOrNull()?.let(::showHistoryHourChoices)
            }
        }
    }

    private fun showHistoryHourChoices(dayMillis: Long) {
        val zone = java.util.TimeZone.getDefault()
        val hours = historyHourChoices(dayMillis, System.currentTimeMillis(), zone)
        val date = DateFormat.getDateInstance(DateFormat.FULL).apply { timeZone = zone }.format(Date(dayMillis))
        showChoiceDialog(
            activity.getString(R.string.native_recording_time),
            "$date • ${zone.id.replace('_', ' ')}",
            hours.map { hour -> Triple("history:hour:${hour.startMillis}", hour.label, hour.zoneLabel) } +
                Triple("date", activity.getString(R.string.native_choose_another_date), activity.getString(R.string.native_return_to_dates)),
        ) { choice ->
            if (choice == "date") {
                showHistoryDateChoices(dayMillis)
            } else {
                choice.removePrefix("history:hour:").toLongOrNull()?.let { selected ->
                    // Recheck against the current clock before asking the existing history loader.
                    if (selected <= System.currentTimeMillis()) {
                        viewModel.loadHistory(currentState.history.cameraName, selected / 1_000.0)
                    }
                }
            }
        }
    }

    private fun showActivitySearch(state: Phase0UiState) {
        val search = state.activitySearch
        val filters = activitySearchDraftFilters ?: search.filters
        val capability = state.snapshot?.capabilities?.get(FrigateFeature.SEMANTIC_SEARCH)
        val available = capability?.available == true
        val resultRows = search.results.map { event ->
            val key = "activity:search:event:${event.id}"
            action(
                key = key,
                title = cameraDisplayName(event.camera, state),
                description = "${event.label.humanize()} • ${formatDateTime(event.startTime)}",
                value = if (event.hasClip) activity.getString(R.string.native_play) else activity.getString(R.string.native_details),
                thumbnail = NativeThumbnailRequest(NativeThumbnailKind.SEARCH, event.id),
            ) {
                if (event.hasClip) viewModel.playSearchEvent(event) else activeBrowser?.focusDetailActions()
            }
        }
        val resultDetails = search.results.associate { event ->
            val key = "activity:search:event:${event.id}"
            key to NativeBrowserDetail(
                key = event.id,
                title = event.label.humanize(),
                subtitle = "${cameraDisplayName(event.camera, state)} • ${formatDateTime(event.startTime)}",
                body = buildList {
                    event.subLabel?.takeIf(String::isNotBlank)?.let { add(it.humanize()) }
                    event.description?.takeIf(String::isNotBlank)?.let(::add)
                    if (event.zones.isNotEmpty()) add(activity.getString(R.string.native_zones, event.zones.joinToString { it.humanize() }))
                    event.recognizedLicensePlate?.let { add(activity.getString(R.string.native_plate, it)) }
                }.joinToString(" • "),
                thumbnail = NativeThumbnailRequest(NativeThumbnailKind.SEARCH, event.id),
                actions = listOf(
                    action("$key:play", activity.getString(R.string.native_play_recording), enabled = event.hasClip) { viewModel.playSearchEvent(event) },
                    action("$key:history", activity.getString(R.string.native_open_recording_history)) {
                        viewModel.openHistoryAt(event.camera, event.startTime)
                        activityPage = NativeActivityPage.HISTORY
                        render(currentState)
                    },
                ),
            )
        }
        handlers["activity:search:query"] = { showSearchTextDialog(search.query) }
        handlers["activity:search:filters"] = ::showActivitySearchFilters
        handlers["activity:search:suggestions"] = ::showSearchSuggestions
        handlers["activity:search:recent"] = ::showRecentActivitySearches
        handlers["activity:search:more"] = { viewModel.loadMoreActivitySearch() }
        val filterCount = filters.activeFilterCount()
        val tools = if (available) buildList {
            add(
                NativeBrowserTool(
                    key = "activity:search:query",
                    label = activity.getString(R.string.native_search_activity),
                    value = search.searchDescription(activity).ifBlank { activity.getString(R.string.native_describe_what_you_want_to_find) },
                    field = true,
                    primary = true,
                ),
            )
            add(
                NativeBrowserTool(
                    "activity:search:filters",
                    if (filterCount == 0) activity.getString(R.string.native_filters) else activity.getString(R.string.native_filters_2, filterCount),
                ),
            )
            add(NativeBrowserTool("activity:search:suggestions", activity.getString(R.string.native_ideas)))
            if (state.settings.recentActivitySearches.isNotEmpty()) {
                add(NativeBrowserTool("activity:search:recent", activity.getString(R.string.native_recent)))
            }
        } else {
            emptyList()
        }
        val moreRow = if (available && (search.hasMore || search.loadingMore)) {
            listOf(
                action(
                    "activity:search:more",
                    if (search.loadingMore) activity.getString(R.string.native_loading_more_results) else activity.getString(R.string.native_load_more_results),
                    activity.getString(R.string.native_continue_this_search),
                    enabled = !search.loadingMore,
                ) { viewModel.loadMoreActivitySearch() },
            )
        } else {
            emptyList()
        }
        val rows = resultRows + moreRow
        val details = resultDetails + if (moreRow.isNotEmpty()) {
            mapOf(
                "activity:search:more" to NativeBrowserDetail(
                    key = "search-more",
                    title = activity.getString(R.string.native_more_results),
                    subtitle = activity.getString(R.string.native_continue_the_current_search),
                ),
            )
        } else {
            emptyMap()
        }
        val unavailableMessage = when (capability?.availability) {
            FrigateCapabilityAvailability.NOT_CONFIGURED -> activity.getString(R.string.native_activity_search_is_not_turned_on_in_frigate)
            FrigateCapabilityAvailability.NOT_PERMITTED -> activity.getString(R.string.native_this_frigate_account_cannot_use_activity_search)
            FrigateCapabilityAvailability.NOT_SUPPORTED -> activity.getString(R.string.native_this_frigate_server_does_not_offer_activity_sear)
            else -> activity.getString(R.string.native_activity_search_is_not_available_from_this_serve)
        }
        showMediaBrowser(
            "activity:search",
            NativeBrowserUiState(
                title = activity.getString(R.string.native_activity_title),
                subtitle = when {
                    !available -> unavailableMessage
                    search.searching -> if (search.isSimilaritySearch) activity.getString(R.string.native_finding_similar_activity) else activity.getString(R.string.native_searching_frigate)
                    search.errorMessage != null -> search.errorMessage
                    search.searchedOnce -> buildString {
                        append("${search.results.size} ${if (search.results.size == 1) activity.getString(R.string.native_result) else activity.getString(R.string.native_results)}")
                        append(if (search.isSimilaritySearch) " • ${search.searchDescription(activity)}" else " " + activity.getString(R.string.native_search_for_query, search.query.ifBlank { activity.getString(R.string.native_activity) }))
                        filters.summary(state).takeIf(String::isNotBlank)?.let { append(" • $it") }
                    }
                    else -> activity.getString(R.string.native_search_descriptions_objects_people_plates_and_mo)
                },
                tabs = activityTabs(state),
                tools = tools,
                rows = rows,
                details = details,
                loading = available && search.searching,
                emptyTitle = when {
                    !available -> activity.getString(R.string.native_search_unavailable)
                    search.searching -> activity.getString(R.string.native_searching)
                    search.searchedOnce -> if (search.isSimilaritySearch) activity.getString(R.string.native_no_similar_activity) else activity.getString(R.string.native_no_matching_activity)
                    else -> activity.getString(R.string.native_start_a_search)
                },
                emptyBody = if (available) {
                    if (search.isSimilaritySearch) activity.getString(R.string.native_try_another_activity_item_or_change_the_filters)
                    else activity.getString(R.string.native_enter_a_search_or_choose_a_suggestion)
                } else {
                    unavailableMessage
                },
            ),
        )
    }

    private fun showSearchTextDialog(initial: String) {
        showTextEntryDialog(activity.getString(R.string.native_search_activity), activity.getString(R.string.native_describe_what_you_want_to_find), initial) { query ->
            if (query.isNotBlank()) {
                val filters = activitySearchDraftFilters ?: currentState.activitySearch.filters
                activitySearchDraftFilters = filters
                viewModel.searchActivity(query, filters)
            }
        }
    }

    private fun showSearchSuggestions() {
        showChoiceDialog(
            activity.getString(R.string.native_search_suggestions),
            activity.getString(R.string.native_choose_a_common_search_or_enter_your_own_words),
            listOf("person", "car", "package", "animal", "activity").map { query -> Triple(query, query.humanize(), "") } +
                Triple("__custom__", activity.getString(R.string.native_enter_my_own_search), ""),
        ) { choice ->
            if (choice == "__custom__") showSearchTextDialog("")
            else {
                val filters = activitySearchDraftFilters ?: currentState.activitySearch.filters
                activitySearchDraftFilters = filters
                viewModel.searchActivity(choice, filters)
            }
        }
    }

    private fun showRecentActivitySearches() {
        val searches = currentState.settings.recentActivitySearches
        if (searches.isEmpty()) return
        showChoiceDialog(
            activity.getString(R.string.native_recent_searches),
            activity.getString(R.string.native_choose_a_previous_search),
            searches.mapIndexed { index, query -> Triple(index.toString(), query, activity.getString(R.string.native_search_again)) },
        ) { index ->
            val query = searches.getOrNull(index.toIntOrNull() ?: -1) ?: return@showChoiceDialog
            val filters = activitySearchDraftFilters ?: currentState.activitySearch.filters
            activitySearchDraftFilters = filters
            viewModel.searchActivity(query, filters)
        }
    }

    private fun showActivitySearchFilters() {
        val filters = activitySearchDraftFilters ?: currentState.activitySearch.filters
        val results = currentState.activitySearch.results
        val labels = (currentState.review.knownLabels + results.map { it.label }).distinct().sorted()
        val subLabels = results.mapNotNull { it.subLabel?.takeIf(String::isNotBlank) }.distinct().sorted()
        val zones = (currentState.review.knownZones + results.flatMap { it.zones }).distinct().sorted()
        val plates = results.mapNotNull { it.recognizedLicensePlate?.trim()?.takeIf(String::isNotBlank) }.distinct().sorted()
        val choices = buildList {
            add(Triple("camera", activity.getString(R.string.native_camera), filters.cameraName?.let { cameraDisplayName(it, currentState) } ?: activity.getString(R.string.native_all_cameras)))
            if (labels.isNotEmpty()) add(Triple("label", activity.getString(R.string.native_object), filters.label?.humanize() ?: activity.getString(R.string.native_all_objects)))
            if (subLabels.isNotEmpty()) add(Triple("recognized", activity.getString(R.string.native_recognized), filters.subLabel?.humanize() ?: activity.getString(R.string.native_all)))
            if (zones.isNotEmpty()) add(Triple("zone", activity.getString(R.string.native_area), filters.zone?.humanize() ?: activity.getString(R.string.native_all_areas)))
            if (plates.isNotEmpty()) add(Triple("plate", activity.getString(R.string.native_license_plate), filters.recognizedLicensePlate ?: activity.getString(R.string.native_all)))
            add(Triple("time", activity.getString(R.string.native_time), activity.getString(filters.timeRange.displayNameRes)))
            add(Triple("clear", activity.getString(R.string.native_clear_filters), activity.getString(R.string.native_show_activity_from_every_camera_and_time)))
            if (currentState.activitySearch.query.isNotBlank() || currentState.activitySearch.isSimilaritySearch) {
                add(Triple("apply", activity.getString(R.string.native_search_with_these_filters), filters.summary(currentState).ifBlank { activity.getString(R.string.native_no_filters_selected) }))
            }
        }
        showChoiceDialog(activity.getString(R.string.native_search_filters), activity.getString(R.string.native_choose_only_the_details_that_matter_for_this_sea), choices) { choice ->
            when (choice) {
                "camera" -> showActivitySearchFilterChoice(
                    title = activity.getString(R.string.native_camera),
                    allLabel = activity.getString(R.string.native_all_cameras),
                    current = filters.cameraName,
                    values = currentState.snapshot?.cameras.orEmpty().map { it.name to it.displayName },
                ) { updateActivitySearchDraft(filters.copy(cameraName = it)) }
                "label" -> showActivitySearchFilterChoice(
                    activity.getString(R.string.native_object),
                    activity.getString(R.string.native_all_objects),
                    filters.label,
                    labels.map { it to it.humanize() },
                ) { updateActivitySearchDraft(filters.copy(label = it)) }
                "recognized" -> showActivitySearchFilterChoice(
                    activity.getString(R.string.native_recognized),
                    activity.getString(R.string.native_all),
                    filters.subLabel,
                    subLabels.map { it to it.humanize() },
                ) { updateActivitySearchDraft(filters.copy(subLabel = it)) }
                "zone" -> showActivitySearchFilterChoice(
                    activity.getString(R.string.native_area),
                    activity.getString(R.string.native_all_areas),
                    filters.zone,
                    zones.map { it to it.humanize() },
                ) { updateActivitySearchDraft(filters.copy(zone = it)) }
                "plate" -> showActivitySearchFilterChoice(
                    activity.getString(R.string.native_license_plate),
                    activity.getString(R.string.native_all_plates),
                    filters.recognizedLicensePlate,
                    plates.map { it to it },
                ) { updateActivitySearchDraft(filters.copy(recognizedLicensePlate = it)) }
                "time" -> showChoiceDialog(
                    activity.getString(R.string.native_time),
                    activity.getString(R.string.native_choose_when_activity_happened),
                    ActivitySearchTimeRange.entries.map { range ->
                        Triple(range.name, activity.getString(range.displayNameRes), if (range == filters.timeRange) activity.getString(R.string.native_selected) else "")
                    },
                ) { value -> updateActivitySearchDraft(filters.copy(timeRange = ActivitySearchTimeRange.valueOf(value))) }
                "clear" -> updateActivitySearchDraft(ActivitySearchFilters())
                "apply" -> viewModel.repeatActivitySearch(filters)
            }
        }
    }

    private fun showActivitySearchFilterChoice(
        title: String,
        allLabel: String,
        current: String?,
        values: List<Pair<String, String>>,
        onSelected: (String?) -> Unit,
    ) {
        showChoiceDialog(
            title,
            activity.getString(R.string.native_choose_one_option),
            listOf(Triple("__all__", allLabel, if (current == null) activity.getString(R.string.native_selected) else "")) +
                values.map { (value, label) -> Triple(value, label, if (value == current) activity.getString(R.string.native_selected) else "") },
        ) { value -> onSelected(value.takeUnless { it == "__all__" }) }
    }

    private fun updateActivitySearchDraft(filters: ActivitySearchFilters) {
        activitySearchDraftFilters = filters
        render(currentState)
    }

    private fun showMotionSearch(state: Phase0UiState) {
        val motion = state.motionReview
        val cameraName = motion.cameraName ?: state.snapshot?.cameras?.firstOrNull()?.name
        val rows = motion.results.map { result ->
            val key = "activity:motion:result:$cameraName:${motion.regionIndex}:${result.timestamp}"
            action(
                key = key,
                title = formatDateTime(result.timestamp),
                description = activity.getString(R.string.native_of_changed, result.changedAreaPercent.toInt(), activity.getString(motionRegionLabelRes(motion.regionIndex)).lowercase(Locale.US)),
                value = activity.getString(R.string.native_open_history),
            ) {
                cameraName?.let { viewModel.openHistoryAt(it, result.timestamp) }
                activityPage = NativeActivityPage.HISTORY
                render(currentState)
            }
        }
        val uiState = NativeMotionSearchUiState(
            subtitle = when {
                motion.searching -> activity.getString(R.string.native_searching_recordings, motion.progress?.let { " • ${(it * 100).toInt()}%" }.orEmpty())
                motion.errorMessage != null -> motion.errorMessage
                motion.searchedOnce -> activity.getString(R.string.native_motion_matches, motion.results.size)
                else -> activity.getString(R.string.native_choose_a_camera_and_an_area_directly_on_the_pict)
            },
            tabs = activityTabs(state),
            cameras = state.snapshot?.cameras.orEmpty().map { camera ->
                NativeMotionCamera(camera.name, camera.displayName)
            },
            selectedCameraName = cameraName,
            regionIndex = motion.regionIndex,
            searching = motion.searching,
            progress = motion.progress,
            resultRows = rows,
            emptyMessage = when {
                motion.searching -> activity.getString(R.string.native_searching_the_selected_area)
                motion.searchedOnce -> activity.getString(R.string.native_no_motion_was_found_in_this_area)
                else -> activity.getString(R.string.native_results_will_appear_here)
            },
        )
        if (activeSurfaceKey == "activity:motion:visual" && activeMotionSearch != null) {
            activeMotionSearch?.update(uiState)
            return
        }
        clearActiveSurface()
        setContentInsets(fullScreen = false)
        activeSurfaceKey = "activity:motion:visual"
        val surface = NativeMotionSearchSurface(
            activity = activity,
            initialState = uiState,
            cachedBitmap = { name -> viewModel.cachedCameraImage(name)?.bitmap },
            refreshBitmap = { name, height -> viewModel.refreshCameraImage(name, height).getOrNull()?.bitmap },
            onActivate = { key -> handlers[key]?.invoke() },
            onCamera = viewModel::chooseMotionSearchCamera,
            onRegion = viewModel::chooseMotionSearchRegion,
            onSearch = {
                if (currentState.motionReview.searching) viewModel.cancelMotionSearch()
                else viewModel.startMotionSearch()
            },
            onFocused = { key, view ->
                focusMemory[route.focusMemoryKey] = key
                root.rememberContentFocus(view)
            },
            onNavigateOutLeft = root::openNavigation,
            initialBookmark = motionBookmark,
        )
        activeMotionSearch = surface
        contentHost.removeAllViews()
        contentHost.addView(
            surface,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    @Suppress("unused")
    private fun showMotionSearchLegacy(state: Phase0UiState) {
        val motion = state.motionReview
        val cameraName = motion.cameraName ?: state.snapshot?.cameras?.firstOrNull()?.name
        val cameraLabel = cameraName?.let { cameraDisplayName(it, state) } ?: activity.getString(R.string.native_choose_camera)
        val rows = motion.results.mapIndexed { index, result ->
            val key = "activity:motion:result:$index"
            action(
                key,
                formatDateTime(result.timestamp),
                activity.getString(R.string.native_of_the_selected_area_changed, result.changedAreaPercent.toInt()),
                activity.getString(R.string.native_open),
            ) {
                cameraName?.let { viewModel.openHistoryAt(it, result.timestamp) }
                activityPage = NativeActivityPage.HISTORY
                render(currentState)
            }
        }
        val details = motion.results.mapIndexed { index, result ->
            val key = "activity:motion:result:$index"
            key to NativeBrowserDetail(
                key = key,
                title = cameraLabel,
                subtitle = formatDateTime(result.timestamp),
                body = activity.getString(R.string.native_of_changed, result.changedAreaPercent.toInt(), activity.getString(motionRegionLabelRes(motion.regionIndex)).lowercase(Locale.US)),
                actions = listOf(
                    action("$key:open", activity.getString(R.string.native_open_recording_history)) {
                        cameraName?.let { viewModel.openHistoryAt(it, result.timestamp) }
                        activityPage = NativeActivityPage.HISTORY
                        render(currentState)
                    },
                ),
            )
        }.toMap()
        handlers["activity:motion:camera"] = ::showMotionCameraChoices
        handlers["activity:motion:region"] = ::showMotionRegionChoices
        handlers["activity:motion:start"] = {
            if (motion.searching) viewModel.cancelMotionSearch() else viewModel.startMotionSearch()
        }
        showMediaBrowser(
            "activity:motion",
            NativeBrowserUiState(
                title = activity.getString(R.string.native_activity_title),
                subtitle = when {
                    motion.searching -> activity.getString(R.string.native_searching_recordings, motion.progress?.let { " • ${(it * 100).toInt()}%" }.orEmpty())
                    motion.errorMessage != null -> motion.errorMessage
                    motion.searchedOnce -> activity.getString(R.string.native_motion_matches_2, motion.results.size, activity.getString(motionRegionLabelRes(motion.regionIndex)))
                    else -> activity.getString(R.string.native_choose_a_camera_and_screen_area_then_search_reco)
                },
                tabs = activityTabs(state),
                tools = listOf(
                    NativeBrowserTool("activity:motion:camera", activity.getString(R.string.native_camera), cameraLabel, enabled = !motion.searching, field = true),
                    NativeBrowserTool("activity:motion:region", activity.getString(R.string.native_area), activity.getString(motionRegionLabelRes(motion.regionIndex)), enabled = !motion.searching),
                    NativeBrowserTool(
                        "activity:motion:start",
                        if (motion.searching) activity.getString(R.string.native_motion_cancel_search) else activity.getString(R.string.native_motion_find),
                        primary = true,
                    ),
                ),
                rows = rows,
                details = details,
                loading = motion.searching,
                emptyTitle = if (motion.searching) activity.getString(R.string.native_searching_for_motion) else if (motion.searchedOnce) activity.getString(R.string.native_no_motion_matches) else activity.getString(R.string.native_motion_search),
                emptyBody = activity.getString(R.string.native_use_the_controls_above_to_search_a_selected_area),
            ),
        )
    }

    private fun showMotionCameraChoices() {
        val cameras = currentState.snapshot?.cameras.orEmpty()
        showChoiceDialog(
            activity.getString(R.string.native_motion_search_camera),
            activity.getString(R.string.native_choose_a_camera),
            cameras.map { Triple(it.name, it.displayName, if (it.name == currentState.motionReview.cameraName) activity.getString(R.string.native_selected) else "") },
        ) { viewModel.chooseMotionSearchCamera(it) }
    }

    private fun showMotionRegionChoices() {
        showChoiceDialog(
            activity.getString(R.string.native_screen_area),
            activity.getString(R.string.native_choose_which_part_of_the_picture_should_be_check),
            (0..8).map { Triple(it.toString(), activity.getString(motionRegionLabelRes(it)), if (it == currentState.motionReview.regionIndex) activity.getString(R.string.native_selected) else "") },
        ) { viewModel.chooseMotionSearchRegion(it.toInt()) }
    }

    private fun showMediaBrowser(surfaceKey: String, state: NativeBrowserUiState) {
        if (activeSurfaceKey == surfaceKey && activeBrowser != null) {
            activeBrowser?.update(state)
            return
        }
        clearActiveSurface()
        setContentInsets(fullScreen = false)
        activeSurfaceKey = surfaceKey
        val surface = NativeMediaBrowserSurface(
            activity = activity,
            initialState = state,
            onActivate = { key -> handlers[key]?.invoke() },
            onFocused = { key, view ->
                focusMemory[route.focusMemoryKey] = key
                root.rememberContentFocus(view)
            },
            onThumbnailRequested = ::loadThumbnail,
            onNavigateOutLeft = root::openNavigation,
            initialBookmark = browserBookmarks[surfaceKey],
        )
        activeBrowser = surface
        contentHost.removeAllViews()
        contentHost.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun showClips(state: Phase0UiState) {
        if (
            state.privacy.pinConfigured &&
            PinScope.CLIPS_AND_INCIDENTS in state.privacy.protectedScopes &&
            PinScope.CLIPS_AND_INCIDENTS !in state.privacy.unlockedScopes
        ) {
            showProtectedContentGate(
                surfaceKey = "clips",
                title = activity.getString(R.string.native_clips_are_locked),
                description = activity.getString(R.string.native_enter_the_opah_pin_to_open_saved_recordings_and),
            )
            return
        }
        if (!state.exports.loadedOnce && !state.exports.loading) viewModel.loadExports()
        if (
            clipsPage == NativeClipsPage.INCIDENTS &&
            state.snapshot?.capabilities?.supports(FrigateFeature.EXPORT_CASES) != true
        ) {
            clipsPage = NativeClipsPage.RECORDINGS
        }
        when (clipsPage) {
            NativeClipsPage.RECORDINGS -> showRecordings(state)
            NativeClipsPage.INCIDENTS -> showIncidents(state)
        }
    }

    private fun clipsTabs(state: Phase0UiState): List<NativeBrowserTab> {
        val incidentsAvailable = state.snapshot?.capabilities?.supports(FrigateFeature.EXPORT_CASES) == true
        val mutationsAvailable = state.snapshot?.capabilities?.supports(FrigateFeature.INCIDENT_MUTATION) == true
        handlers["clips:page:recordings"] = { clipsPage = NativeClipsPage.RECORDINGS; render(currentState) }
        handlers["clips:refresh"] = { viewModel.loadExports(force = true) }
        return buildList {
            add(NativeBrowserTab("clips:page:recordings", activity.getString(R.string.native_recordings), clipsPage == NativeClipsPage.RECORDINGS))
            if (incidentsAvailable) {
                handlers["clips:page:incidents"] = { clipsPage = NativeClipsPage.INCIDENTS; render(currentState) }
                add(NativeBrowserTab("clips:page:incidents", activity.getString(R.string.native_incidents), clipsPage == NativeClipsPage.INCIDENTS))
                if (mutationsAvailable) {
                    handlers["clips:create-incident"] = { showCreateIncidentDialog() }
                    add(
                        NativeBrowserTab(
                            "clips:create-incident",
                            activity.getString(R.string.native_new_incident),
                            selected = false,
                            enabled = !state.exports.operationBusy,
                        ),
                    )
                }
            }
            add(
                NativeBrowserTab(
                    "clips:refresh",
                    activity.getString(R.string.native_refresh),
                    selected = false,
                    enabled = !state.exports.loading && !state.exports.operationBusy,
                ),
            )
        }
    }

    private fun showRecordings(state: Phase0UiState) {
        val snapshot = requireNotNull(state.snapshot)
        val mutationsAvailable = snapshot.capabilities.supports(FrigateFeature.INCIDENT_MUTATION)
        val canDelete = mutationsAvailable && canDeleteSavedRecordings(snapshot.user.role)
        val rows = state.exports.items.map { clip ->
            action(
                "clips:item:${clip.id}",
                clip.name.replace('_', ' '),
                "${cameraDisplayName(clip.camera, state)} • ${formatDateTime(clip.createdAt)}",
                if (clip.inProgress) activity.getString(R.string.native_saving) else activity.getString(R.string.native_play),
                enabled = !clip.inProgress,
                thumbnail = NativeThumbnailRequest(NativeThumbnailKind.CLIP, clip.id),
            ) { viewModel.playExport(clip) }
        }
        val details = state.exports.items.associate { clip ->
            val key = "clips:item:${clip.id}"
            val incident = state.exports.incidents.firstOrNull { it.id == clip.incidentId }
            key to NativeBrowserDetail(
                key = clip.id,
                title = clip.name.replace('_', ' '),
                subtitle = "${cameraDisplayName(clip.camera, state)} • ${formatDateTime(clip.createdAt)}",
                body = buildList {
                    add(if (clip.inProgress) activity.getString(R.string.native_frigate_is_still_saving_this_recording) else activity.getString(R.string.native_saved_in_frigate))
                    incident?.let { add(activity.getString(R.string.native_incident, it.name)) }
                    state.exports.operationMessage?.let(::add)
                }.joinToString(" • "),
                thumbnail = NativeThumbnailRequest(NativeThumbnailKind.CLIP, clip.id),
                actions = buildList {
                    add(action("$key:play", activity.getString(R.string.native_play_recording), enabled = !clip.inProgress) { viewModel.playExport(clip) })
                    if (mutationsAvailable) {
                        add(action("$key:rename", activity.getString(R.string.native_rename), enabled = !state.exports.operationBusy) { showRenameClipDialog(clip) })
                        add(action(
                            "$key:incident",
                            if (incident == null) activity.getString(R.string.native_add_to_incident) else activity.getString(R.string.native_change_incident),
                            enabled = !state.exports.operationBusy,
                        ) {
                            showAssignIncidentDialog(clip)
                        })
                    }
                    add(
                        action(
                            "$key:share",
                            activity.getString(R.string.native_share_recording),
                            enabled = !clip.inProgress && !state.exports.operationBusy,
                        ) { actions.onShareClip(clip) },
                    )
                    if (canDelete) {
                        add(
                            action(
                                "$key:delete",
                                if (state.exports.deletingItemId == clip.id) activity.getString(R.string.native_deleting_recording) else activity.getString(R.string.native_delete_recording),
                                enabled = state.exports.deletingItemId == null && !state.exports.operationBusy,
                            ) { showDeleteClipDialog(clip) },
                        )
                    }
                },
            )
        }
        showMediaBrowser(
            "clips:recordings",
            NativeBrowserUiState(
                title = activity.getString(R.string.native_clips_2),
                subtitle = when {
                    state.exports.loading -> activity.getString(R.string.native_loading_saved_recordings)
                    state.exports.errorMessage != null -> state.exports.errorMessage
                    else -> activity.getString(R.string.native_saved_recordings, state.exports.items.size)
                },
                tabs = clipsTabs(state),
                rows = rows,
                details = details,
                loading = state.exports.loading || (!state.exports.loadedOnce &&
                    (viewModel.state.value.exports.loading || viewModel.state.value.exports.loadedOnce)),
                emptyTitle = if (state.exports.loading) activity.getString(R.string.native_loading_clips) else activity.getString(R.string.native_no_saved_recordings),
                emptyBody = activity.getString(R.string.native_recordings_saved_from_activity_or_live_video_wil),
            ),
        )
    }

    private fun showIncidents(state: Phase0UiState) {
        val mutationsAvailable = state.snapshot?.capabilities?.supports(FrigateFeature.INCIDENT_MUTATION) == true
        val rows = state.exports.incidents.map { incident ->
            val clipCount = state.exports.items.count { it.incidentId == incident.id }
            action(
                "clips:incident:${incident.id}",
                incident.name,
                incident.description ?: activity.getString(R.string.native_group_related_saved_recordings),
                "$clipCount ${if (clipCount == 1) activity.getString(R.string.native_clip) else activity.getString(R.string.native_clips_3)}",
            ) {
                activeBrowser?.focusDetailActions()
            }
        }
        val details = state.exports.incidents.associate { incident ->
            val key = "clips:incident:${incident.id}"
            val assigned = state.exports.items.filter { it.incidentId == incident.id }
            key to NativeBrowserDetail(
                key = incident.id,
                title = incident.name,
                subtitle = state.exports.incidentsErrorMessage
                    ?: "${assigned.size} ${if (assigned.size == 1) activity.getString(R.string.native_recording) else activity.getString(R.string.native_recordings_2)}",
                body = incident.description ?: activity.getString(R.string.native_group_related_recordings_together),
                thumbnail = assigned.firstOrNull()?.let { NativeThumbnailRequest(NativeThumbnailKind.CLIP, it.id) },
                actions = buildList {
                    assigned.forEachIndexed { index, clip ->
                        add(
                            action(
                                "$key:play:$index:${clip.id}",
                                activity.getString(R.string.native_play_2, clip.name.replace('_', ' ')),
                                "${cameraDisplayName(clip.camera, state)} • ${formatDateTime(clip.createdAt)}",
                                enabled = !clip.inProgress,
                                thumbnail = NativeThumbnailRequest(NativeThumbnailKind.CLIP, clip.id),
                            ) { viewModel.playExport(clip) },
                        )
                    }
                    if (mutationsAvailable) {
                        add(
                            action(
                                "$key:edit",
                                activity.getString(R.string.native_edit_incident),
                                activity.getString(R.string.native_change_its_name_or_description),
                                enabled = !state.exports.operationBusy,
                            ) { showEditIncidentDialog(incident) },
                        )
                        add(
                            action(
                                "$key:delete",
                                activity.getString(R.string.native_delete_incident),
                                enabled = !state.exports.operationBusy,
                            ) { showDeleteIncidentDialog(incident, assigned.isNotEmpty()) },
                        )
                    }
                    if (isEmpty()) {
                        add(info("$key:empty", activity.getString(R.string.native_no_recordings_in_this_incident), activity.getString(R.string.native_add_a_saved_recording_from_the_recordings_tab)))
                    }
                },
            )
        }
        showMediaBrowser(
            "clips:incidents",
            NativeBrowserUiState(
                title = activity.getString(R.string.native_clips_2),
                subtitle = state.exports.incidentsErrorMessage
                    ?: activity.getString(R.string.native_organize_related_recordings, state.exports.incidents.size, if (state.exports.incidents.size == 1) activity.getString(R.string.native_incident_2) else activity.getString(R.string.native_incidents_2)),
                tabs = clipsTabs(state),
                rows = rows,
                details = details,
                loading = state.exports.loading || (!state.exports.loadedOnce &&
                    (viewModel.state.value.exports.loading || viewModel.state.value.exports.loadedOnce)),
                emptyTitle = activity.getString(R.string.native_no_incidents),
                emptyBody = activity.getString(R.string.native_create_an_incident_to_group_related_recordings),
            ),
        )
    }

    private fun showRenameClipDialog(clip: RecordingExport) {
        showTextEntryDialog(activity.getString(R.string.native_rename_recording), activity.getString(R.string.native_choose_a_short_name), clip.name.replace('_', ' ')) { name ->
            if (name.isNotBlank()) {
                runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_renaming_recordings)) {
                    viewModel.renameExport(clip, name)
                }
            }
        }
    }

    private fun showAssignIncidentDialog(clip: RecordingExport) {
        val choices = listOf(Triple("__none__", activity.getString(R.string.native_no_incident), if (clip.incidentId == null) activity.getString(R.string.native_selected) else "")) +
            currentState.exports.incidents.map { incident ->
                Triple(incident.id, incident.name, if (clip.incidentId == incident.id) activity.getString(R.string.native_selected) else "")
            } + Triple("__new__", activity.getString(R.string.native_create_a_new_incident), "")
        showChoiceDialog(activity.getString(R.string.native_assign_incident), clip.name.replace('_', ' '), choices) { choice ->
            when (choice) {
                "__none__" -> runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_moving_recordings)) {
                    viewModel.assignExportToIncident(clip, null)
                }
                "__new__" -> showCreateIncidentDialog()
                else -> runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_moving_recordings)) {
                    viewModel.assignExportToIncident(clip, choice)
                }
            }
        }
    }

    private fun showDeleteClipDialog(clip: RecordingExport) {
        showChoiceDialog(
            activity.getString(R.string.native_delete_recording_2),
            activity.getString(R.string.native_will_be_removed_from_frigate, clip.name.replace('_', ' ')),
            listOf(Triple("cancel", activity.getString(R.string.native_keep_recording), ""), Triple("delete", activity.getString(R.string.native_delete_permanently), activity.getString(R.string.native_this_cannot_be_undone))),
        ) { choice ->
            if (choice == "delete") {
                runProtectedAction(PinScope.DESTRUCTIVE_ACTIONS, activity.getString(R.string.native_deleting_recordings)) {
                    viewModel.deleteExport(clip)
                }
            }
        }
    }

    private fun showCreateIncidentDialog() {
        showTextEntryDialog(activity.getString(R.string.native_new_incident), activity.getString(R.string.native_name_this_group_of_related_recordings), "") { name ->
            if (name.isNotBlank()) {
                showTextEntryDialog(
                    activity.getString(R.string.native_incident_description),
                    activity.getString(R.string.native_optional_add_a_short_note_explaining_what_happen),
                    "",
                    multiline = true,
                ) { description ->
                    runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_creating_incidents)) {
                        viewModel.createIncident(name, description.takeIf(String::isNotBlank))
                    }
                }
            }
        }
    }

    private fun showEditIncidentDialog(incident: app.opah.tv.data.model.ExportIncident) {
        showTextEntryDialog(activity.getString(R.string.native_incident_name), activity.getString(R.string.native_choose_a_short_recognizable_name), incident.name) { name ->
            if (name.isNotBlank()) {
                showTextEntryDialog(
                    activity.getString(R.string.native_incident_description),
                    activity.getString(R.string.native_optional_add_a_short_note_explaining_what_happen),
                    incident.description.orEmpty(),
                    multiline = true,
                ) { description ->
                    runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_updating_incidents)) {
                        viewModel.updateIncident(incident, name, description.takeIf(String::isNotBlank))
                    }
                }
            }
        }
    }

    private fun showDeleteIncidentDialog(incident: app.opah.tv.data.model.ExportIncident, hasClips: Boolean) {
        val choices = buildList {
            add(Triple("cancel", activity.getString(R.string.native_keep_incident), ""))
            add(Triple("incident", activity.getString(R.string.native_delete_incident_only), if (hasClips) activity.getString(R.string.native_recordings_remain_saved) else ""))
            if (hasClips) add(Triple("all", activity.getString(R.string.native_delete_incident_and_recordings), activity.getString(R.string.native_this_cannot_be_undone)))
        }
        showChoiceDialog(activity.getString(R.string.native_delete, incident.name), activity.getString(R.string.native_choose_what_happens_to_its_recordings), choices) { choice ->
            when (choice) {
                "incident" -> runProtectedAction(PinScope.DESTRUCTIVE_ACTIONS, activity.getString(R.string.native_deleting_incidents)) {
                    viewModel.deleteIncident(incident, false)
                }
                "all" -> runProtectedAction(PinScope.DESTRUCTIVE_ACTIONS, activity.getString(R.string.native_deleting_incidents)) {
                    viewModel.deleteIncident(incident, true)
                }
            }
        }
    }

    private fun showSettings(state: Phase0UiState) {
        if (
            state.privacy.pinConfigured &&
            PinScope.SETTINGS in state.privacy.protectedScopes &&
            PinScope.SETTINGS !in state.privacy.unlockedScopes
        ) {
            val rows = listOf(
                info(
                    "settings:locked:info",
                    activity.getString(R.string.native_settings_are_locked),
                    activity.getString(R.string.native_enter_the_opah_pin_to_open_settings_on_this_tv),
                ),
                action("settings:locked:unlock", activity.getString(R.string.native_unlock_settings), value = activity.getString(R.string.native_enter_pin)) {
                    showPinDialog(activity.getString(R.string.native_unlock_settings)) { pin -> viewModel.unlockPrivacy(pin) }
                },
            )
            showList("settings:locked", activity.getString(R.string.native_settings), activity.getString(R.string.native_protected_with_your_opah_pin), rows)
            return
        }
        when (route.settingsPage) {
            SettingsPage.MAIN -> showSettingsHub(state)
            SettingsPage.UPDATE -> showUpdateSettings(state)
            SettingsPage.APPEARANCE -> showAppearanceSettings(state)
            SettingsPage.LANGUAGE -> showLanguageSettings(state)
            SettingsPage.PLAYBACK -> showPlaybackSettings(state)
            SettingsPage.PLAYBACK_TEST -> showPlaybackTest(state)
            SettingsPage.CAMERA_DIAGNOSTICS -> showCameraDiagnostics(state)
            SettingsPage.TV_ALERTS -> showTvAlerts(state)
            SettingsPage.PRIVACY -> showPrivacy(state)
            SettingsPage.STARTUP -> showStartup(state)
            SettingsPage.CONNECTION -> {
                openConnections(NativeConnectionPage.FRIGATE)
            }
            SettingsPage.SYSTEM -> showServer(state)
            SettingsPage.ADVANCED -> showAdvanced(state)
            SettingsPage.ABOUT -> showAbout(state)
            // DEV-ONLY DEBUG SECTION — gated by the DEV_SECTION_ENABLED
            // build flag (build.gradle.kts): set it to true to bring the
            // Dev section back. When the flag is false the Dev page can
            // never be opened (it is not in SETTINGS_PAGE_ORDER); a stale
            // route falls back to the hub.
            SettingsPage.DEV -> if (BuildConfig.DEV_SECTION_ENABLED) showDevSettings(state) else showSettingsHub(state)
        }
    }

    private fun showProtectedContentGate(surfaceKey: String, title: String, description: String) {
        val rows = listOf(
            info("protected:$surfaceKey:info", title, description),
            action("protected:$surfaceKey:unlock", activity.getString(R.string.native_unlock_2), activity.getString(R.string.native_use_the_pin_configured_on_this_tv), activity.getString(R.string.native_enter_pin)) {
                showPinDialog(activity.getString(R.string.native_unlock, surfaceKey)) { pin -> viewModel.unlockPrivacy(pin) }
            },
        )
        showList("protected:$surfaceKey", title, description, rows)
    }

    private fun showTvAlertPrivacyGate(state: Phase0UiState) {
        setNavigationVisible(true)
        updateNavigationSelection()
        updateNavigationAppearance(root.navigationOpen)
        val privacy = state.privacy
        val rows = buildList {
            add(
                info(
                    "alert:privacy-gate:explanation",
                    activity.getString(R.string.native_this_alert_is_protected),
                    activity.getString(R.string.native_enter_the_opah_pin_before_activity_from_a_protec),
                ),
            )
            privacy.errorMessage?.let { message ->
                add(info("alert:privacy-gate:error", activity.getString(R.string.native_the_pin_did_not_work), message))
            }
            if (privacy.pinConfigured) {
                add(
                    action(
                        "alert:privacy-gate:unlock",
                        if (privacy.busy) activity.getString(R.string.native_checking_pin) else activity.getString(R.string.native_enter_pin),
                        activity.getString(R.string.native_use_the_pin_configured_on_this_tv),
                        if (privacy.busy) activity.getString(R.string.native_please_wait) else activity.getString(R.string.native_open_keypad),
                        enabled = !privacy.busy,
                    ) {
                        showPinDialog(activity.getString(R.string.native_open_protected_alert)) { pin -> viewModel.unlockTvAlert(pin) }
                    },
                )
            } else {
                add(
                    info(
                        "alert:privacy-gate:no-pin",
                        activity.getString(R.string.native_no_pin_is_configured),
                        activity.getString(R.string.native_return_to_opah_and_review_the_privacy_settings_b),
                    ),
                )
            }
            add(
                action(
                    "alert:privacy-gate:cancel",
                    activity.getString(R.string.native_return_to_opah),
                    activity.getString(R.string.native_leave_the_protected_alert_closed),
                    activity.getString(R.string.ha_action_cancel),
                    enabled = !privacy.busy,
                ) { viewModel.cancelTvAlertPrivacyGate() },
            )
        }
        showList(
            surfaceKey = "alert:privacy-gate",
            title = activity.getString(R.string.native_pin_required),
            subtitle = activity.getString(R.string.native_protected_camera_activity_stays_hidden_until_it),
            rows = rows,
        )
    }

    private fun showSettingsHub(state: Phase0UiState) {
        val rows = buildList {
            add(section("settings:overview:status", activity.getString(R.string.native_at_a_glance), activity.getString(R.string.native_choose_a_category_on_the_left_to_make_changes)))
            add(info("settings:overview:server", activity.getString(R.string.native_server), state.activeProfile?.apiBaseUrl ?: activity.getString(R.string.native_not_connected), state.snapshot?.frigateVersion.orEmpty()))
            add(info("settings:overview:cameras", activity.getString(R.string.native_cameras), activity.getString(R.string.native_available, state.snapshot?.cameras?.size ?: 0)))
            add(info("settings:overview:alerts", activity.getString(R.string.native_tv_alerts), if (state.tvAlerts.enabled) activity.getString(R.string.native_state_on) else activity.getString(R.string.native_state_off)))
            add(info("settings:overview:privacy", activity.getString(R.string.native_privacy_pin), if (state.privacy.pinConfigured) activity.getString(R.string.native_configured) else activity.getString(R.string.native_not_configured)))
            add(action("settings:connections", activity.getString(R.string.native_connections), activity.getString(R.string.native_manage_frigate_and_home_assistant), activity.getString(R.string.native_open)) {
                openConnections(NativeConnectionPage.FRIGATE)
            })
            if (state.appUpdate.updateAvailable) {
                add(action("settings:overview:update", activity.getString(R.string.native_opah_update_ready), activity.getString(R.string.native_a_newer_version_is_ready_to_download), activity.getString(R.string.native_open)) {
                    openSettingsPage(SettingsPage.UPDATE)
                })
            }
        }
        showSettingsPane(activity.getString(R.string.native_settings), activity.getString(R.string.native_make_opah_work_the_way_you_want), rows, state)
    }

    private fun showUpdateSettings(state: Phase0UiState) {
        val update = state.appUpdate
        // Build 33: one tap downloads AND installs. When a download
        // finishes, open the system installer automatically — no second
        // tap in the app. Android still shows the system installer, which
        // asks the user to tap Install once (no silent install); the
        // change is only that the app opens it on its own. The guard makes
        // this fire once per downloaded APK; the "Install update" row
        // below stays as a manual fallback (e.g. the installer was
        // dismissed, or opening it failed).
        if (update.downloading) autoInstallAttemptedApkPath = null
        val preparedPath = update.preparedApkPath
        if (preparedPath != null && preparedPath != autoInstallAttemptedApkPath) {
            autoInstallAttemptedApkPath = preparedPath
            actions.onInstallUpdate(preparedPath)
        }
        val rows = buildList {
            add(
                info(
                    "update:version",
                    activity.getString(R.string.native_installed_version),
                    // Build 31: show the release date next to the installed
                    // version. The build date IS the release date: the
                    // GitHub Release is published by the same workflow run
                    // minutes after the build (BuildConfig.BUILD_DATE, in
                    // Asia/Shanghai). Local builds show their local date.
                    installedVersionDetail(),
                    if (update.updateAvailable) activity.getString(R.string.native_update_ready) else activity.getString(R.string.native_current),
                ),
            )
            add(
                action(
                    "update:check",
                    if (update.checking) activity.getString(R.string.native_checking_for_updates) else activity.getString(R.string.native_check_again),
                    activity.getString(R.string.native_stay_on_this_page_while_opah_checks),
                ) {
                    // The row deliberately stays enabled while a check runs.
                    // Disabling the focused row makes Android drop focus from
                    // it, and the framework's fallback lands on the first
                    // category row (Appearance) instead of staying in the
                    // detail pane, so a repeat tap is ignored instead.
                    if (!update.checking) viewModel.checkForUpdates(forceRefresh = true)
                },
            )
            // Build 43: the status text is derived here from the state
            // (checking / updateAvailable / latestVersion) in the current
            // language, instead of a resolved string stored in the
            // ViewModel — a stored string keeps the language it was
            // resolved in across activity.recreate() on a language change.
            val statusText = when {
                update.checking -> activity.getString(R.string.native_update_checking_for_update)
                update.checkedOnce && update.errorKind != AppUpdateErrorKind.CHECK_FAILED ->
                    if (update.updateAvailable) {
                        activity.getString(
                            R.string.native_update_check_complete_available,
                            update.latestVersion.orEmpty(),
                        )
                    } else {
                        activity.getString(R.string.native_update_check_complete_up_to_date)
                    }
                else -> null
            }
            statusText?.let { message ->
                add(
                    info(
                        "update:status",
                        if (update.checking) activity.getString(R.string.native_checking_now) else activity.getString(R.string.native_update_check_finished),
                        message,
                    ),
                )
            }
            add(toggle("update:auto", activity.getString(R.string.native_check_automatically), state.settings.automaticUpdateChecksEnabled) {
                viewModel.updateAutomaticUpdateChecks(!state.settings.automaticUpdateChecksEnabled)
            })
            update.errorKind?.let { kind ->
                add(
                    info(
                        "update:error",
                        activity.getString(R.string.native_update_check),
                        activity.getString(kind.stringRes),
                    ),
                )
            }
            if (update.updateAvailable) {
                add(info("update:available", activity.getString(R.string.native_version, update.latestVersion ?: activity.getString(R.string.native_available_2)), update.releaseNotes))
                when {
                    update.preparedApkPath != null -> add(
                        action("update:download", activity.getString(R.string.native_install_update), value = activity.getString(R.string.native_open_installer)) {
                            actions.onInstallUpdate(update.preparedApkPath)
                        },
                    )
                    update.downloading -> add(
                        action(
                            "update:download",
                            // Build 40: the percentage lives in the row
                            // title ("Downloading… 42%"), and the same
                            // progress drives the thin bar under the row's
                            // text (NativeRowModel.progress). The row keeps
                            // its single focusable identity (update:download)
                            // and the repeat-tap guard.
                            activity.getString(
                                R.string.native_downloading_update_percent,
                                ((update.downloadProgress ?: 0f) * 100).toInt().coerceIn(0, 100),
                            ),
                            value = activity.getString(R.string.native_download_in_progress),
                            progress = update.downloadProgress,
                        ) {
                            // The row deliberately stays enabled while a download runs.
                            // Disabling it (or swapping it for an info row) makes
                            // Android drop focus from it, and the framework's
                            // fallback lands on the first item instead of staying
                            // on this row, so a repeat tap is ignored instead.
                        },
                    )
                    else -> add(action("update:download", activity.getString(R.string.native_download_and_install_update)) {
                        viewModel.downloadUpdate()
                    })
                }
            }
        }
        showSettingsList("update", activity.getString(R.string.native_update), activity.getString(R.string.native_see_whether_a_newer_version_of_opah_is_ready), rows)
    }

    private fun showAppearanceSettings(state: Phase0UiState) {
        val uiState = NativeAppearanceUiState(
            mode = state.settings.appearanceMode,
            colors = ThemeColorPolicy.sanitize(state.settings.customThemeColors),
            reducedMotion = state.settings.reducedMotion,
            highContrast = state.settings.highContrast,
            subtleRoundedCorners = state.settings.subtleRoundedCorners,
            reducedTransparency = state.settings.reducedTransparency,
            wallpaperMode = state.settings.wallpaperMode,
        )
        val surface = activeAppearance ?: NativeAppearanceSurface(
            activity = activity,
            initialState = uiState,
            onMode = viewModel::updateAppearance,
            onReducedMotion = viewModel::updateReducedMotion,
            onHighContrast = viewModel::updateHighContrast,
            onSubtleRoundedCorners = viewModel::updateSubtleRoundedCorners,
            onReducedTransparency = viewModel::updateReducedTransparency,
            onWallpaper = viewModel::updateWallpaperMode,
            onFocused = { key, view ->
                focusMemory[route.focusMemoryKey] = key
                root.rememberContentFocus(view)
            },
        )
        surface.update(uiState)
        showSettingsPane(
            title = activity.getString(R.string.native_appearance),
            subtitle = activity.getString(R.string.native_preview_and_tune_the_look_directly),
            rows = emptyList(),
            state = state,
            detailContent = surface,
        )
        activeAppearance = surface
        appearancePosition?.let { position -> surface.restorePosition(position); appearancePosition = null }
    }

    @Suppress("unused")
    @Composable
    private fun showAppearanceSettingsLegacy(state: Phase0UiState) {
        val rows = buildList {
            add(
                NativeRowModel(
                    key = "appearance:preview",
                    title = activity.getString(R.string.native_live_preview),
                    kind = NativeRowKind.THEME_PREVIEW,
                    enabled = false,
                    previewAccent = NativeTheme.palette.focus,
                    previewBackground = NativeTheme.palette.background,
                ),
            )
            add(section("appearance:theme", activity.getString(R.string.native_color_theme), activity.getString(R.string.native_choose_a_comfortable_look_for_this_tv)))
            AppearanceMode.entries.forEach { mode ->
                add(
                    choice(
                        "appearance:mode:${mode.name}",
                        if (mode == AppearanceMode.CUSTOM) {
                            activity.getString(R.string.native_custom_colors)
                        } else {
                            mode.name.lowercase().replaceFirstChar(Char::uppercase)
                        },
                        selected = state.settings.appearanceMode == mode,
                        description = if (mode == AppearanceMode.CUSTOM) {
                            activity.getString(R.string.native_adjust_the_accent_and_background_yourself)
                        } else {
                            ""
                        },
                    ) { viewModel.updateAppearance(mode) },
                )
            }
            if (state.settings.appearanceMode == AppearanceMode.CUSTOM) {
                val safeColors = ThemeColorPolicy.sanitize(state.settings.customThemeColors)
                val presets = listOf(
                    activity.getString(R.string.native_coral) to CustomThemeColors(0xFFFF7048.toInt(), 0xFF07111F.toInt()),
                    activity.getString(R.string.native_ocean) to CustomThemeColors(0xFF53B7FF.toInt(), 0xFF071522.toInt()),
                    activity.getString(R.string.native_forest) to CustomThemeColors(0xFF65D68A.toInt(), 0xFF08170F.toInt()),
                    activity.getString(R.string.native_plum) to CustomThemeColors(0xFFD29BFF.toInt(), 0xFF180D20.toInt()),
                    activity.getString(R.string.native_sunset) to CustomThemeColors(0xFFFFB454.toInt(), 0xFF211108.toInt()),
                    activity.getString(R.string.native_slate) to CustomThemeColors(0xFF7DD8D2.toInt(), 0xFF11171A.toInt()),
                )
                val accentHsl = ThemeColorPolicy.toHsl(safeColors.accentArgb)
                val backgroundHsl = ThemeColorPolicy.toHsl(safeColors.backgroundArgb)
                add(section("appearance:adjust", activity.getString(R.string.native_customize_colors), activity.getString(R.string.native_use_left_and_right_to_see_each_change_immediatel)))
                add(adjustment(
                    key = "appearance:adjust:accent-hue",
                    title = activity.getString(R.string.native_accent_color),
                    value = themeHueName(accentHsl.hue),
                    adjustmentRange = NativeAdjustmentRange(0f, 359f, accentHsl.hue.toFloat(), wraps = true),
                    indicatorColor = safeColors.accentArgb,
                    decrease = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(accentArgb = ThemeColorPolicy.adjustHue(safeColors.accentArgb, -10)),
                        )
                    },
                    increase = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(accentArgb = ThemeColorPolicy.adjustHue(safeColors.accentArgb, 10)),
                        )
                    },
                ))
                add(adjustment(
                    key = "appearance:adjust:accent-strength",
                    title = activity.getString(R.string.native_accent_intensity),
                    value = themeIntensityLabel(accentHsl.saturation),
                    adjustmentRange = NativeAdjustmentRange(0f, 100f, accentHsl.saturation.toFloat()),
                    indicatorColor = safeColors.accentArgb,
                    decrease = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(accentArgb = ThemeColorPolicy.adjustSaturation(safeColors.accentArgb, -5)),
                        )
                    },
                    increase = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(accentArgb = ThemeColorPolicy.adjustSaturation(safeColors.accentArgb, 5)),
                        )
                    },
                ))
                add(adjustment(
                    key = "appearance:adjust:accent-brightness",
                    title = activity.getString(R.string.native_accent_brightness),
                    value = themeBrightnessLabel(accentHsl.lightness),
                    adjustmentRange = NativeAdjustmentRange(minOf(5f, accentHsl.lightness.toFloat()), maxOf(95f, accentHsl.lightness.toFloat()), accentHsl.lightness.toFloat()),
                    indicatorColor = safeColors.accentArgb,
                    decrease = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(accentArgb = ThemeColorPolicy.adjustLightness(safeColors.accentArgb, -5)),
                        )
                    },
                    increase = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(accentArgb = ThemeColorPolicy.adjustLightness(safeColors.accentArgb, 5)),
                        )
                    },
                ))
                add(adjustment(
                    key = "appearance:adjust:background-hue",
                    title = activity.getString(R.string.native_background_tint),
                    value = themeHueName(backgroundHsl.hue),
                    adjustmentRange = NativeAdjustmentRange(0f, 359f, backgroundHsl.hue.toFloat(), wraps = true),
                    indicatorColor = safeColors.backgroundArgb,
                    decrease = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustHue(safeColors.backgroundArgb, -10)),
                        )
                    },
                    increase = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustHue(safeColors.backgroundArgb, 10)),
                        )
                    },
                ))
                add(adjustment(
                    key = "appearance:adjust:background-strength",
                    title = activity.getString(R.string.native_background_intensity),
                    value = themeIntensityLabel(backgroundHsl.saturation),
                    adjustmentRange = NativeAdjustmentRange(0f, 100f, backgroundHsl.saturation.toFloat()),
                    indicatorColor = safeColors.backgroundArgb,
                    decrease = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustSaturation(safeColors.backgroundArgb, -5)),
                        )
                    },
                    increase = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustSaturation(safeColors.backgroundArgb, 5)),
                        )
                    },
                ))
                add(adjustment(
                    key = "appearance:adjust:background-brightness",
                    title = activity.getString(R.string.native_background_brightness),
                    value = themeBrightnessLabel(backgroundHsl.lightness),
                    adjustmentRange = NativeAdjustmentRange(minOf(5f, backgroundHsl.lightness.toFloat()), maxOf(95f, backgroundHsl.lightness.toFloat()), backgroundHsl.lightness.toFloat()),
                    indicatorColor = safeColors.backgroundArgb,
                    decrease = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustLightness(safeColors.backgroundArgb, -3)),
                        )
                    },
                    increase = {
                        viewModel.updateCustomTheme(
                            safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustLightness(safeColors.backgroundArgb, 3)),
                        )
                    },
                ))
                add(section("appearance:presets", activity.getString(R.string.native_optional_starting_styles), activity.getString(R.string.native_choose_one_only_if_you_want_a_ready_made_combina)))
                presets.forEach { (name, colors) ->
                    val sanitizedPreset = ThemeColorPolicy.sanitize(colors)
                    add(
                        choice(
                            "appearance:preset:${name.lowercase()}",
                            name,
                            selected = safeColors == sanitizedPreset,
                            description = activity.getString(R.string.native_ready_made_custom_colors),
                        ) { viewModel.updateCustomTheme(sanitizedPreset) },
                    )
                }
            }
            add(section("appearance:accessibility", activity.getString(R.string.native_accessibility)))
            add(toggle("appearance:motion", activity.getString(R.string.native_reduce_motion), state.settings.reducedMotion) {
                viewModel.updateReducedMotion(!state.settings.reducedMotion)
            })
            add(toggle("appearance:contrast", activity.getString(R.string.native_high_contrast), state.settings.highContrast) {
                viewModel.updateHighContrast(!state.settings.highContrast)
            })
        }
        showSettingsList("appearance", activity.getString(R.string.native_appearance), activity.getString(R.string.native_choose_how_opah_looks), rows)
    }

    private fun showPlaybackSettings(state: Phase0UiState) {
        val rows = buildList {
            add(section("playback:quality", activity.getString(R.string.native_default_live_video), activity.getString(R.string.native_automatic_works_best_for_most_people)))
            StreamPreference.entries.forEach { preference ->
                val label = when (preference) {
                    StreamPreference.AUTOMATIC -> activity.getString(R.string.native_automatic)
                    StreamPreference.MAIN -> activity.getString(R.string.native_best_quality)
                    StreamPreference.LOW_BANDWIDTH -> activity.getString(R.string.native_low_bandwidth)
                }
                add(
                    choice(
                        "playback:stream:${preference.name}",
                        label,
                        selected = state.settings.streamPreference == preference,
                    ) { viewModel.updateStreamPreference(preference) },
                )
            }
            add(section("playback:opening", activity.getString(R.string.native_when_video_opens), activity.getString(R.string.native_these_choices_apply_next_time_video_opens)))
            // The toggle is shown whenever this server can offer automatic
            // recovery, without waiting for the snapshot version. The version
            // is still enforced where the fallback is actually used (the
            // playback planner and the authenticated-live preparation both
            // require a known Frigate 0.18.2+), so showing the toggle early
            // cannot enable an unsupported fallback. Gating visibility on the
            // snapshot hid the toggle exactly when it was needed most: until
            // background enrichment finishes, the snapshot reports version
            // "Loading" with no stream metadata, so on a device where the
            // connection is already struggling (e.g. the emulator, where
            // RTSP cannot work) the user could never turn the fallback on.
            if (state.savedProfile != null && state.savedProfile == state.activeProfile &&
                app.opah.tv.data.automaticLiveRecoveryBinding(state.savedProfile) != null) {
                add(toggle("playback:automatic-connection", activity.getString(R.string.native_try_another_connection_automatically),
                    state.automaticLiveRecovery.enabledFor(state.savedProfile),
                    description = activity.getString(R.string.native_for_this_server_when_supported_try_another_conne)) {
                    viewModel.updateAutomaticLiveRecovery(!state.automaticLiveRecovery.enabledFor(state.savedProfile))
                })
            }
            add(toggle("playback:tcp", activity.getString(R.string.native_prefer_a_reliable_connection), state.settings.preferRtpTcp) {
                viewModel.updatePreferRtpTcp(!state.settings.preferRtpTcp)
            })
            add(toggle("playback:muted", activity.getString(R.string.native_start_live_video_muted), state.settings.startLiveMuted) {
                viewModel.updateStartLiveMuted(!state.settings.startLiveMuted)
            })
            add(toggle("playback:details", activity.getString(R.string.native_show_playback_details), state.settings.diagnosticsEnabled) {
                viewModel.updateDiagnosticsEnabled(!state.settings.diagnosticsEnabled)
            })
            add(toggle("playback:reviewed", activity.getString(R.string.native_mark_activity_reviewed_after_playback), state.settings.autoMarkReviewedAfterPlayback) {
                viewModel.updateAutoMarkReviewedAfterPlayback(!state.settings.autoMarkReviewedAfterPlayback)
            })
            add(toggle("playback:autohide", activity.getString(R.string.native_auto_hide_player_control), state.settings.autoHidePlayerControls) {
                viewModel.updateAutoHidePlayerControls(!state.settings.autoHidePlayerControls)
            })
            // Build 46: the Home hero plays the live feed (muted) instead of
            // a still snapshot. Turning it off restores the snapshot hero.
            add(toggle("playback:hero-live", activity.getString(R.string.native_live_hero_preview), state.settings.liveHeroPreview) {
                viewModel.updateLiveHeroPreview(!state.settings.liveHeroPreview)
            })
            add(section("playback:tools", activity.getString(R.string.native_camera_tools)))
            add(
                action(
                    "playback:test",
                    activity.getString(R.string.native_check_camera_compatibility),
                    activity.getString(R.string.native_opah_safely_tries_playback_choices_and_remembers),
                    activity.getString(R.string.native_open),
                ) { openSettingsPage(SettingsPage.PLAYBACK_TEST) },
            )
            add(
                action(
                    "playback:diagnostics",
                    activity.getString(R.string.native_diagnostic_data),
                    activity.getString(R.string.native_technical_camera_and_decoder_details_for_advance),
                    activity.getString(R.string.native_open),
                ) { openSettingsPage(SettingsPage.CAMERA_DIAGNOSTICS) },
            )
        }
        showSettingsList("playback", activity.getString(R.string.native_cameras_and_playback), activity.getString(R.string.native_choose_how_cameras_and_video_start_and_play), rows)
    }

    private fun showLanguageSettings(state: Phase0UiState) {
        val rows = buildList {
            add(section("language:mode", activity.getString(R.string.native_language_section)))
            LanguagePreference.entries.forEach { preference ->
                val label = when (preference) {
                    LanguagePreference.SYSTEM -> activity.getString(R.string.native_language_system)
                    LanguagePreference.ENGLISH -> activity.getString(R.string.native_language_english)
                    LanguagePreference.CHINESE -> activity.getString(R.string.native_language_chinese)
                }
                add(
                    choice(
                        "language:mode:${preference.name}",
                        label,
                        selected = state.settings.languagePreference == preference,
                    ) {
                        if (state.settings.languagePreference != preference) {
                            viewModel.updateLanguagePreference(preference)
                            // The DataStore write is async; delay the recreate
                            // briefly so the new value is persisted before the
                            // activity restarts and re-reads it in attachBaseContext.
                            activity.window.decorView.postDelayed({ activity.recreate() }, 300)
                        }
                    },
                )
            }
        }
        showSettingsList("language", activity.getString(R.string.native_language_title), activity.getString(R.string.native_language_subtitle), rows)
    }

    // DEV-ONLY DEBUG SECTION — remove before final release (see the
    // removal steps in the build-35 report). Tunes the blurred-snapshot
    // nav scrim (BlurredScrim.kt): every control writes through the
    // ViewModel to DataStore, and the blur reads the persisted values on
    // the next rail open. The info row is INFORMATION kind, so it is
    // never focusable (read-only rows must not take focus); the section
    // header is SECTION kind, also never focusable.
    private fun showDevSettings(state: Phase0UiState) {
        val settings = state.settings
        // Defensive clamp: values are clamped at write time (ViewModel),
        // but NativeAdjustmentRange requires current in minimum..maximum,
        // so never trust a stored value blindly here.
        val radius = settings.devBlurRadius.coerceIn(
            BlurredScrimDefaults.MIN_RADIUS,
            BlurredScrimDefaults.MAX_RADIUS,
        )
        val tintPercent = settings.devBlurTintPercent.coerceIn(
            BlurredScrimDefaults.MIN_TINT_PERCENT,
            BlurredScrimDefaults.MAX_TINT_PERCENT,
        )
        val rows = buildList {
            add(
                info(
                    "dev:info",
                    activity.getString(R.string.settings_page_dev),
                    activity.getString(R.string.dev_blur_info),
                ),
            )
            add(
                toggle(
                    "dev:blur-enabled",
                    activity.getString(R.string.dev_blur_enabled),
                    settings.devBlurredScrimEnabled,
                    description = activity.getString(R.string.dev_blur_enabled_desc),
                ) {
                    viewModel.updateDevBlurredScrimEnabled(!settings.devBlurredScrimEnabled)
                },
            )
            add(
                adjustment(
                    key = "dev:blur-radius",
                    title = activity.getString(R.string.dev_blur_radius),
                    value = radius.toString(),
                    adjustmentRange = NativeAdjustmentRange(
                        BlurredScrimDefaults.MIN_RADIUS.toFloat(),
                        BlurredScrimDefaults.MAX_RADIUS.toFloat(),
                        radius.toFloat(),
                    ),
                    decrease = { viewModel.updateDevBlurRadius(radius - 1) },
                    increase = { viewModel.updateDevBlurRadius(radius + 1) },
                ),
            )
            add(
                section(
                    "dev:downscale",
                    activity.getString(R.string.dev_blur_downscale),
                    activity.getString(R.string.dev_blur_downscale_desc),
                ),
            )
            BlurredScrimDefaults.CAPTURE_DOWNSCALE_OPTIONS.forEach { downscale ->
                add(
                    choice(
                        "dev:blur-downscale:$downscale",
                        "×$downscale",
                        selected = settings.devBlurCaptureDownscale == downscale,
                    ) { viewModel.updateDevBlurCaptureDownscale(downscale) },
                )
            }
            add(
                adjustment(
                    key = "dev:blur-tint",
                    title = activity.getString(R.string.dev_blur_tint),
                    value = "$tintPercent%",
                    adjustmentRange = NativeAdjustmentRange(
                        BlurredScrimDefaults.MIN_TINT_PERCENT.toFloat(),
                        BlurredScrimDefaults.MAX_TINT_PERCENT.toFloat(),
                        tintPercent.toFloat(),
                    ),
                    decrease = {
                        viewModel.updateDevBlurTintPercent(tintPercent - BlurredScrimDefaults.TINT_PERCENT_STEP)
                    },
                    increase = {
                        viewModel.updateDevBlurTintPercent(tintPercent + BlurredScrimDefaults.TINT_PERCENT_STEP)
                    },
                ),
            )
        }
        showSettingsList(
            "dev",
            activity.getString(R.string.settings_page_dev),
            activity.getString(R.string.dev_blur_subtitle),
            rows,
        )
    }

    private fun showPlaybackTest(state: Phase0UiState) {
        ensurePlaybackCompatibilityChoicesLoaded(state)
        val cameras = state.snapshot?.cameras.orEmpty()
        val rows = buildList {
            add(
                info(
                    "playback-test:explanation",
                    activity.getString(R.string.native_what_the_check_does),
                    activity.getString(R.string.native_opah_opens_the_camera_tries_safe_transport_audio),
                ),
            )
            state.playbackCompatibilityMessage?.let { add(info("playback-test:status", activity.getString(R.string.native_last_check), it)) }
            if (cameras.isEmpty()) {
                add(info("playback-test:empty", activity.getString(R.string.native_no_cameras_available), activity.getString(R.string.native_this_account_does_not_currently_have_access_to_a)))
            }
            cameras.forEach { camera ->
                val saved = state.playbackCompatibilityChoices[camera.name]
                val resetKey = "playback-test:reset:${camera.name}"
                if (saved != null) {
                    handlers[resetKey] = { viewModel.resetCameraPlaybackCompatibility(camera.name) }
                } else {
                    handlers.remove(resetKey)
                }
                add(
                    action(
                        "playback-test:camera:${camera.name}",
                        camera.displayName,
                        saved?.let { activity.getString(R.string.native_saved_choice, it) } ?: activity.getString(R.string.native_no_saved_choice_yet),
                        activity.getString(R.string.native_check),
                    ) { showCompatibilityModeDialog(camera) }.copy(
                        secondaryActionKey = resetKey.takeIf { saved != null },
                        secondaryActionLabel = if (saved != null) activity.getString(R.string.native_reset) else "",
                    ),
                )
            }
        }
        showSettingsList(
            "playback-test",
            activity.getString(R.string.native_check_camera_compatibility),
            activity.getString(R.string.native_choose_a_camera_to_inspect_or_change_the_playbac),
            rows,
        )
    }

    private fun showCameraDiagnostics(state: Phase0UiState) {
        ensurePlaybackCompatibilityChoicesLoaded(state)
        val rows = buildList {
            add(
                info(
                    "camera-diagnostics:notice",
                    activity.getString(R.string.native_technical_support_data),
                    activity.getString(R.string.native_this_page_shows_what_the_server_and_this_tv_repo),
                ),
            )
            state.snapshot?.cameras.orEmpty().forEach { camera ->
                val report = cameraTechnicalReport(
                    camera = camera,
                    metadataByStream = state.snapshot?.streamMetadata.orEmpty(),
                    device = state.device,
                    settings = state.settings,
                    savedPlaybackChoice = state.playbackCompatibilityChoices[camera.name],
                )
                add(section("camera-diagnostics:${camera.name}", camera.displayName, activity.getString(R.string.native_camera_id, report.cameraId)))
                add(
                    info(
                        "camera-diagnostics:${camera.name}:defaults",
                        activity.getString(R.string.native_playback_configuration),
                        activity.getString(R.string.native_configured_streams, report.configuredStreamCount, report.defaultStreamPreference, report.defaultConnection),
                        activity.getString(R.string.native_saved_choice, report.savedPlaybackChoice),
                    ),
                )
                if (report.streams.isEmpty()) {
                    add(info("camera-diagnostics:${camera.name}:none", activity.getString(R.string.native_live_streams), activity.getString(R.string.native_none_reported)))
                }
                report.streams.forEachIndexed { index, stream ->
                    add(
                        info(
                            "camera-diagnostics:${camera.name}:stream:$index",
                            stream.optionLabel,
                            buildList {
                                add(activity.getString(R.string.native_stream_id, stream.streamId))
                                add(activity.getString(R.string.native_frigate, stream.frigateStatus))
                                add(activity.getString(R.string.native_video, stream.videoFormat))
                                add(activity.getString(R.string.native_resolution, stream.resolution))
                                add(stream.videoDecoderSupport)
                                add(activity.getString(R.string.native_audio, stream.audioFormat))
                                add(stream.audioDecoderSupport)
                            }.joinToString(" • "),
                            activity.getString(R.string.native_video_decoders_audio_decoders, stream.videoDecoderNames, stream.audioDecoderNames),
                        ),
                    )
                }
            }
            state.device?.let { device ->
                add(section("camera-diagnostics:device", activity.getString(R.string.native_this_tv), "${device.manufacturer} ${device.model}"))
                device.codecs.forEachIndexed { index, codec ->
                    add(
                        info(
                            "camera-diagnostics:codec:$index",
                            codec.mimeType,
                            activity.getString(R.string.native_decoder_choices, codec.decoders.size, if (codec.hasHardwareDecoder) " • " + activity.getString(R.string.native_hardware_available) else ""),
                            codec.decoders.joinToString("\n") { decoder ->
                                buildList {
                                    add(decoder.name)
                                    when {
                                        decoder.hardwareAccelerated == true -> add(activity.getString(R.string.native_hardware))
                                        decoder.softwareOnly == true -> add(activity.getString(R.string.native_software))
                                    }
                                    if (decoder.adaptivePlayback) add(activity.getString(R.string.native_adaptive))
                                    decoder.maxSupportedInstances?.let { add(activity.getString(R.string.native_up_to_instances, it)) }
                                }.joinToString(" • ")
                            }.ifBlank { activity.getString(R.string.native_no_decoder_names_advertised) },
                        ),
                    )
                }
            }
        }
        showSettingsList("camera-diagnostics", activity.getString(R.string.native_diagnostic_data), activity.getString(R.string.native_camera_stream_and_tv_playback_details), rows)
    }

    private fun showTvAlerts(state: Phase0UiState) {
        val alerts = state.tvAlerts
        if (alerts.loading) {
            showSettingsList(
                "tv-alerts",
                activity.getString(R.string.native_tv_alerts),
                activity.getString(R.string.native_see_camera_activity_while_another_tv_app_is_open),
                listOf(info("alerts:loading", activity.getString(R.string.native_loading_tv_alert_settings), activity.getString(R.string.native_this_should_take_only_a_moment))),
            )
            return
        }
        if (!alerts.available) {
            showSettingsList(
                "tv-alerts",
                activity.getString(R.string.native_tv_alerts),
                activity.getString(R.string.native_see_camera_activity_while_another_tv_app_is_open),
                listOf(
                    info("alerts:unavailable", activity.getString(R.string.native_tv_alerts_are_unavailable), alerts.errorMessage ?: activity.getString(R.string.native_opah_could_not_load_alert_settings)),
                    action("alerts:retry", activity.getString(R.string.native_try_again), value = activity.getString(R.string.native_retry)) { viewModel.refresh() },
                ),
            )
            return
        }
        if (!state.modes.loadedOnce && !state.modes.loading) viewModel.loadModes()
        val recentItems = (state.review.items + state.snapshot?.recentReviewItems.orEmpty()).distinctBy(ReviewItem::id)
        val labelOptions = recentItems.flatMap(ReviewItem::objects).distinct().sorted().take(20)
        val zoneOptions = recentItems.flatMap(ReviewItem::zones).distinct().sorted().take(20)
        val identityOptions = recentItems.flatMap(ReviewItem::subLabels).distinct().sorted().take(20)
        val plateOptions = recentItems.flatMap { item ->
            item.linkedEvents.mapNotNull { it.recognizedLicensePlate }
        }.distinct().sorted().take(20)
        val rows = buildList {
            if (alerts.busy) {
                add(info("alerts:saving", activity.getString(R.string.native_saving_tv_alert_settings), activity.getString(R.string.native_controls_will_be_ready_again_in_a_moment)))
            }
            alerts.statusMessage?.let { add(info("alerts:status", activity.getString(R.string.native_tv_alerts), it)) }
            add(action("alerts:shared-pause", activity.getString(R.string.native_pause_all_tv_notifications), notificationPauseLabel(activity, state.notificationPause)) {
                openConnections(NativeConnectionPage.NOTIFICATIONS)
            })
            alerts.errorMessage?.let { add(info("alerts:error", activity.getString(R.string.native_tv_alerts_need_attention), it)) }
            add(
                toggle(
                    "alerts:enabled",
                    activity.getString(R.string.native_tv_alerts),
                    alerts.enabled,
                    activity.getString(R.string.native_show_important_activity_while_another_tv_app_is),
                ) {
                    if (alerts.enabled) viewModel.disableTvAlerts() else actions.onEnableTvAlerts()
                },
            )
            add(section("alerts:which", activity.getString(R.string.native_which_activity), activity.getString(R.string.native_choose_how_much_activity_should_appear)))
            listOf(
                AlertMode.IMPORTANT_ACTIVITY to activity.getString(R.string.native_important_activity),
                AlertMode.ALL_DETECTED_ACTIVITY to activity.getString(R.string.native_all_detected_activity),
                AlertMode.CUSTOM to activity.getString(R.string.native_custom),
            ).forEach { (mode, label) ->
                add(
                    choice(
                        "alerts:mode:${mode.name}",
                        label,
                        selected = alerts.mode == mode,
                    ) { viewModel.setTvAlertMode(mode) },
                )
            }
            if (alerts.mode == AlertMode.ALL_DETECTED_ACTIVITY || alerts.mode == AlertMode.CUSTOM) {
                add(section("alerts:motion", activity.getString(R.string.native_significant_motion), activity.getString(R.string.native_off_by_default_because_ordinary_motion_can_be_fr)))
                add(toggle("alerts:motion:enabled", activity.getString(R.string.native_include_significant_motion), alerts.significantMotionEnabled) {
                    viewModel.setTvAlertSignificantMotion(!alerts.significantMotionEnabled)
                })
            }
            if (alerts.mode == AlertMode.CUSTOM) {
                add(section("alerts:severity", activity.getString(R.string.native_custom_activity), activity.getString(R.string.native_choose_the_activity_you_want_to_see)))
                add(toggle(
                    "alerts:severity:alert",
                    activity.getString(R.string.native_important_alerts),
                    AwarenessReviewSeverity.ALERT in alerts.customSeverities,
                ) {
                    viewModel.setTvAlertCustomSeverity(
                        AwarenessReviewSeverity.ALERT,
                        AwarenessReviewSeverity.ALERT !in alerts.customSeverities,
                    )
                })
                add(toggle(
                    "alerts:severity:detection",
                    activity.getString(R.string.native_detections),
                    AwarenessReviewSeverity.DETECTION in alerts.customSeverities,
                ) {
                    viewModel.setTvAlertCustomSeverity(
                        AwarenessReviewSeverity.DETECTION,
                        AwarenessReviewSeverity.DETECTION !in alerts.customSeverities,
                    )
                })
                state.snapshot?.cameras.orEmpty().takeIf(List<Camera>::isNotEmpty)?.let { cameras ->
                    add(section("alerts:cameras", activity.getString(R.string.native_cameras), activity.getString(R.string.native_all_cameras_are_included_until_you_choose_specif)))
                    add(choice("alerts:camera:any", activity.getString(R.string.native_all_cameras), selected = alerts.cameraIds.isEmpty()) {
                        viewModel.setTvAlertAllCameras()
                    })
                    cameras.forEach { camera ->
                        add(toggle("alerts:camera:${camera.name}", camera.displayName, camera.name in alerts.cameraIds) {
                            viewModel.setTvAlertCamera(camera.name, camera.name !in alerts.cameraIds)
                        })
                    }
                }
                if (labelOptions.isNotEmpty()) {
                    add(section("alerts:labels", activity.getString(R.string.native_object_labels), activity.getString(R.string.native_uses_labels_already_seen_by_this_tv)))
                    add(choice("alerts:label:any", activity.getString(R.string.native_any_object), selected = alerts.labels.isEmpty()) {
                        viewModel.clearTvAlertLabels()
                    })
                    labelOptions.forEach { label ->
                        add(toggle("alerts:label:$label", label.humanize(), label in alerts.labels) {
                            viewModel.setTvAlertLabel(label, label !in alerts.labels)
                        })
                    }
                }
                if (zoneOptions.isNotEmpty()) {
                    add(section("alerts:zones", activity.getString(R.string.native_zones_2), activity.getString(R.string.native_uses_zones_already_seen_by_this_tv)))
                    add(choice("alerts:zone:any", activity.getString(R.string.native_any_zone), selected = alerts.zones.isEmpty()) {
                        viewModel.clearTvAlertZones()
                    })
                    zoneOptions.forEach { zone ->
                        add(toggle("alerts:zone:$zone", zone.humanize(), zone in alerts.zones) {
                            viewModel.setTvAlertZone(zone, zone !in alerts.zones)
                        })
                    }
                }
                if (identityOptions.isNotEmpty()) {
                    add(section("alerts:identities", activity.getString(R.string.native_recognized_identities), activity.getString(R.string.native_uses_identities_already_seen_by_this_tv)))
                    add(choice("alerts:identity:any", activity.getString(R.string.native_any_identity), selected = alerts.subLabels.isEmpty()) {
                        viewModel.clearTvAlertIdentities()
                    })
                    identityOptions.forEach { identity ->
                        add(toggle("alerts:identity:$identity", identity, identity in alerts.subLabels) {
                            viewModel.setTvAlertIdentity(identity, identity !in alerts.subLabels)
                        })
                    }
                }
                if (plateOptions.isNotEmpty()) {
                    add(section("alerts:plates", activity.getString(R.string.native_recognized_license_plates), activity.getString(R.string.native_uses_plates_already_seen_by_this_tv)))
                    add(choice("alerts:plate:any", activity.getString(R.string.native_any_plate), selected = alerts.plateLabels.isEmpty()) {
                        viewModel.clearTvAlertPlates()
                    })
                    plateOptions.forEach { plate ->
                        add(toggle("alerts:plate:$plate", plate, plate in alerts.plateLabels) {
                            viewModel.setTvAlertPlate(plate, plate !in alerts.plateLabels)
                        })
                    }
                }
                if (state.modes.modes.isNotEmpty()) {
                    add(section("alerts:modes", activity.getString(R.string.native_frigate_mode), activity.getString(R.string.native_only_notify_in_the_modes_you_choose)))
                    add(choice("alerts:mode-filter:any", activity.getString(R.string.native_any_mode), selected = alerts.frigateModes.isEmpty()) {
                        viewModel.clearTvAlertModes()
                    })
                    state.modes.modes.forEach { mode ->
                        add(toggle("alerts:mode-filter:${mode.name}", mode.displayName, mode.name in alerts.frigateModes) {
                            viewModel.setTvAlertModeFilter(mode.name, mode.name !in alerts.frigateModes)
                        })
                    }
                }
                add(section("alerts:threat", activity.getString(R.string.native_ai_threat_level), activity.getString(R.string.native_requires_frigate_ai_review_summaries)))
                listOf(
                    null to activity.getString(R.string.native_any_threat_level),
                    1 to activity.getString(R.string.native_suspicious_or_critical),
                    2 to activity.getString(R.string.native_critical_only),
                ).forEach { (level, label) ->
                    add(choice(
                        "alerts:threat:${level ?: 0}",
                        label,
                        selected = alerts.minimumThreatLevel == level,
                    ) { viewModel.setTvAlertMinimumThreatLevel(level) })
                }
            }
            add(section("alerts:privacy", activity.getString(R.string.native_alert_preview), activity.getString(R.string.native_choose_how_much_an_alert_can_show)))
            NotificationPrivacy.entries.filterNot { it == NotificationPrivacy.NEVER_NOTIFY }.forEach { privacy ->
                val label = when (privacy) {
                    NotificationPrivacy.FULL_PREVIEW -> activity.getString(R.string.native_photo_and_details)
                    NotificationPrivacy.BLURRED_PREVIEW -> activity.getString(R.string.native_blurred_photo)
                    NotificationPrivacy.TEXT_ONLY -> activity.getString(R.string.native_text_only)
                    NotificationPrivacy.NEVER_NOTIFY -> activity.getString(R.string.native_never_notify)
                }
                add(
                    choice(
                        "alerts:privacy:${privacy.name}",
                        label,
                        selected = alerts.notificationPrivacy == privacy,
                    ) { viewModel.setTvAlertPrivacy(privacy) },
                )
            }
            add(section("alerts:when", activity.getString(R.string.native_when), activity.getString(R.string.native_always_or_a_precise_daily_start_and_end_time)))
            add(
                choice(
                    "alerts:schedule:always",
                    activity.getString(R.string.native_always),
                    selected = alerts.schedulePreset == TvAlertSchedulePreset.ALWAYS,
                ) { viewModel.setTvAlertSchedulePreset(TvAlertSchedulePreset.ALWAYS) },
            )
            add(
                choice(
                    "alerts:schedule:custom",
                    activity.getString(R.string.native_custom_daily_time),
                    selected = alerts.schedulePreset == TvAlertSchedulePreset.CUSTOM,
                    description = if (alerts.schedulePreset == TvAlertSchedulePreset.CUSTOM) {
                        activity.getString(R.string.native_to, minuteLabel(alerts.scheduleStartMinute), minuteLabel(alerts.scheduleEndMinute))
                    } else {
                        activity.getString(R.string.native_choose_exact_start_and_end_times)
                    },
                ) { showScheduleDialog(alerts.scheduleStartMinute, alerts.scheduleEndMinute) },
            )
            add(section("alerts:snooze", activity.getString(R.string.native_snooze), activity.getString(R.string.native_temporarily_pause_alerts)))
            listOf(
                "alerts:snooze:15" to (activity.getString(R.string.native_15_minutes) to { viewModel.snoozeTvAlerts(15) }),
                "alerts:snooze:60" to (activity.getString(R.string.native_1_hour) to { viewModel.snoozeTvAlerts(60) }),
                "alerts:snooze:tomorrow" to (activity.getString(R.string.native_until_tomorrow) to { viewModel.snoozeTvAlertsUntilTomorrow() }),
                "alerts:snooze:mode" to (activity.getString(R.string.native_until_mode_changes) to { viewModel.snoozeTvAlertsUntilModeChanges() }),
            ).forEach { (key, pair) ->
                val selected = when (key) {
                    "alerts:snooze:15" -> alerts.snoozeChoice == TvAlertSnoozeChoice.FIFTEEN_MINUTES
                    "alerts:snooze:60" -> alerts.snoozeChoice == TvAlertSnoozeChoice.ONE_HOUR
                    "alerts:snooze:tomorrow" -> alerts.snoozeChoice == TvAlertSnoozeChoice.UNTIL_TOMORROW
                    else -> alerts.snoozeChoice == TvAlertSnoozeChoice.UNTIL_MODE_CHANGES
                }
                val modeAvailable = key != "alerts:snooze:mode" || state.modes.activeMode != null
                add(
                    choice(
                        key,
                        pair.first,
                        selected = selected,
                        description = if (modeAvailable) "" else activity.getString(R.string.native_choose_a_frigate_mode_before_using_this_snooze),
                        enabled = modeAvailable,
                        action = pair.second,
                    ),
                )
            }
            if (alerts.snoozeChoice != TvAlertSnoozeChoice.NONE) {
                add(action("alerts:snooze:clear", activity.getString(R.string.native_clear_snooze), value = activity.getString(R.string.native_resume)) { viewModel.clearTvAlertSnoozes() })
            }
            add(section("alerts:display", activity.getString(R.string.native_on_screen_alert), activity.getString(R.string.native_controls_the_compact_alert_shown_over_other_tv_a)))
            add(toggle("alerts:interactive", activity.getString(R.string.native_interactive_frigate_alerts), alerts.overlaySettings.interactiveFrigateAlerts,
                activity.getString(R.string.native_use_the_remote_to_act_on_alerts_remote_control_m)) {
                if (alerts.overlaySettings.interactiveFrigateAlerts) viewModel.setInteractiveFrigateAlerts(false)
                else showChoiceDialog(activity.getString(R.string.native_interactive_frigate_alerts), activity.getString(R.string.native_remote_control_moves_temporarily_from_your_curre),
                    listOf(Triple("passive", activity.getString(R.string.native_keep_passive_alerts), activity.getString(R.string.native_your_current_app_keeps_remote_control)),
                        Triple("interactive", activity.getString(R.string.native_enable_interactive_alerts), activity.getString(R.string.native_choose_an_action_or_press_back_to_close)))) { selected ->
                    if (selected == "interactive") viewModel.setInteractiveFrigateAlerts(true)
                }
            })
            if (alerts.overlaySettings.interactiveFrigateAlerts) add(toggle("alerts:inline-recording", activity.getString(R.string.native_recording_previews_in_alerts),
                alerts.overlaySettings.inlineRecordingPreviews, activity.getString(R.string.native_choose_preview_recording_to_watch_here_previews)) {
                viewModel.setInlineRecordingPreviews(!alerts.overlaySettings.inlineRecordingPreviews)
            })
            val displaySeconds = alerts.overlaySettings.displayDurationSeconds
            add(adjustment(
                key = "alerts:duration",
                title = activity.getString(R.string.native_notification_display_time),
                description = if (displaySeconds == 0) {
                    activity.getString(R.string.native_off_skips_the_on_screen_pop_up_the_android_notif)
                } else {
                    activity.getString(R.string.native_the_compact_pop_up_closes_automatically_after_th)
                },
                value = tvAlertOverlayDisplayDurationLabel(activity, displaySeconds),
                adjustmentRange = NativeAdjustmentRange(
                    app.opah.tv.notifications.android.TV_ALERT_OVERLAY_MIN_DISPLAY_SECONDS.toFloat(),
                    app.opah.tv.notifications.android.TV_ALERT_OVERLAY_MAX_DISPLAY_SECONDS.toFloat(),
                    displaySeconds.toFloat(),
                ),
                decrease = {
                    viewModel.setTvAlertOverlayDisplayDurationSeconds(
                        adjustTvAlertOverlayDisplayDuration(displaySeconds, -1),
                    )
                },
                increase = {
                    viewModel.setTvAlertOverlayDisplayDurationSeconds(
                        adjustTvAlertOverlayDisplayDuration(displaySeconds, 1),
                    )
                },
            ))
            add(
                action(
                    "alerts:vertical",
                    activity.getString(R.string.native_vertical_location),
                    activity.getString(R.string.native_choose_where_the_alert_appears_from_top_to_botto),
                    alerts.overlaySettings.verticalPosition.name.humanize(),
                ) {
                    showChoiceDialog(
                        activity.getString(R.string.native_vertical_location),
                        activity.getString(R.string.native_current_2, alerts.overlaySettings.verticalPosition.name.humanize()),
                        TvAlertOverlayVerticalPosition.entries.map { position ->
                            Triple(
                                position.name,
                                position.name.humanize(),
                                if (position == alerts.overlaySettings.verticalPosition) activity.getString(R.string.native_selected) else "",
                            )
                        },
                    ) { selected ->
                        viewModel.setTvAlertOverlayVerticalPosition(TvAlertOverlayVerticalPosition.valueOf(selected))
                    }
                },
            )
            add(
                action(
                    "alerts:horizontal",
                    activity.getString(R.string.native_horizontal_location),
                    activity.getString(R.string.native_choose_where_the_alert_appears_from_left_to_righ),
                    alerts.overlaySettings.horizontalPosition.name.humanize(),
                ) {
                    showChoiceDialog(
                        activity.getString(R.string.native_horizontal_location),
                        activity.getString(R.string.native_current_2, alerts.overlaySettings.horizontalPosition.name.humanize()),
                        TvAlertOverlayHorizontalPosition.entries.map { position ->
                            Triple(
                                position.name,
                                position.name.humanize(),
                                if (position == alerts.overlaySettings.horizontalPosition) activity.getString(R.string.native_selected) else "",
                            )
                        },
                    ) { selected ->
                        viewModel.setTvAlertOverlayHorizontalPosition(TvAlertOverlayHorizontalPosition.valueOf(selected))
                    }
                },
            )
            add(
                action(
                    "alerts:image",
                    activity.getString(R.string.native_photo_size),
                    activity.getString(R.string.native_choose_how_much_screen_space_the_camera_photo_us),
                    alerts.overlaySettings.imageSize.name.humanize(),
                ) {
                    showChoiceDialog(
                        activity.getString(R.string.native_photo_size),
                        activity.getString(R.string.native_current_2, alerts.overlaySettings.imageSize.name.humanize()),
                        TvAlertOverlayImageSize.entries.map { size ->
                            Triple(
                                size.name,
                                size.name.humanize(),
                                if (size == alerts.overlaySettings.imageSize) activity.getString(R.string.native_selected) else "",
                            )
                        },
                    ) { selected ->
                        viewModel.setTvAlertOverlayImageSize(TvAlertOverlayImageSize.valueOf(selected))
                    }
                },
            )
            add(action("alerts:test:text", activity.getString(R.string.native_send_test_without_photo), value = activity.getString(R.string.native_test)) { actions.onTestTvAlert(false) })
            add(action("alerts:test:image", activity.getString(R.string.native_send_test_with_photo), value = activity.getString(R.string.native_test)) { actions.onTestTvAlert(true) })
            add(action("alerts:android", activity.getString(R.string.native_android_notification_settings), value = activity.getString(R.string.native_open)) {
                actions.onOpenNotificationSettings()
            })
            add(action("alerts:overlay", activity.getString(R.string.native_permission_to_appear_over_other_apps), value = if (alerts.overlayPermissionGranted) activity.getString(R.string.native_allowed) else activity.getString(R.string.native_open)) {
                actions.onOpenOverlaySettings()
            })
            if (alerts.enabled && alerts.deliveryStatus != TvAlertDeliveryStatus.AVAILABLE) {
                val deliveryMessage = when (alerts.deliveryStatus) {
                    TvAlertDeliveryStatus.NOTIFICATION_PERMISSION_REQUIRED -> activity.getString(R.string.native_android_notification_permission_is_required)
                    TvAlertDeliveryStatus.PARTIALLY_BLOCKED -> activity.getString(R.string.native_one_tv_alert_channel_is_blocked)
                    TvAlertDeliveryStatus.BLOCKED -> activity.getString(R.string.native_tv_alerts_are_blocked_in_android_settings)
                    TvAlertDeliveryStatus.AVAILABLE -> activity.getString(R.string.native_available_3)
                }
                add(info("alerts:delivery", activity.getString(R.string.native_notification_delivery), deliveryMessage))
                add(action("alerts:delivery:refresh", activity.getString(R.string.native_check_notification_permission_again), value = activity.getString(R.string.native_check)) {
                    viewModel.refreshTvAlertDeliveryStatus()
                })
            }
        }
        val tabs = NativeAlertSection.entries.map { section ->
            val key = "alerts:section:${section.name}"
            handlers[key] = { alertSection = section; render(currentState) }
            NativeBrowserTab(key, activity.getString(section.labelRes), alertSection == section)
        }
        showSettingsList(
            "tv-alerts", activity.getString(R.string.native_tv_alerts), activity.getString(R.string.native_see_important_activity_while_watching_tv),
            rows.filter { alertSectionForKey(it.key)?.let { section -> section == alertSection } ?: true },
            tabs,
        )
    }

    private fun showPrivacy(state: Phase0UiState) {
        val privacy = state.privacy
        if (privacy.loading) {
            showSettingsList(
                "privacy",
                activity.getString(R.string.native_privacy),
                activity.getString(R.string.native_protect_selected_cameras_and_app_areas_with_a_pi),
                listOf(info("privacy:loading", activity.getString(R.string.native_loading_privacy_settings), activity.getString(R.string.native_this_should_take_only_a_moment))),
            )
            return
        }
        if (!privacy.available) {
            showSettingsList(
                "privacy",
                activity.getString(R.string.native_privacy),
                activity.getString(R.string.native_protect_selected_cameras_and_app_areas_with_a_pi),
                listOf(
                    info("privacy:unavailable", activity.getString(R.string.native_privacy_settings_are_unavailable), privacy.errorMessage ?: activity.getString(R.string.native_opah_could_not_load_privacy_settings)),
                    action("privacy:retry", activity.getString(R.string.native_try_again), value = activity.getString(R.string.native_retry)) { viewModel.refresh() },
                ),
            )
            return
        }
        val rows = buildList {
            privacy.statusMessage?.let { add(info("privacy:status", activity.getString(R.string.native_privacy), it)) }
            privacy.errorMessage?.let { add(info("privacy:error", activity.getString(R.string.native_privacy_needs_attention), it)) }
            if (!privacy.pinConfigured) {
                add(
                    info(
                        "privacy:intro",
                        activity.getString(R.string.native_protect_selected_areas),
                        activity.getString(R.string.native_create_a_4_to_8_digit_pin_then_choose_which_came),
                    ),
                )
                add(action("privacy:create", activity.getString(R.string.native_create_pin), value = activity.getString(R.string.native_open_keypad)) { showCreatePinFlow() })
            } else {
                add(
                    action(
                        "privacy:selection-lock",
                        if (privacy.pinSelectionsUnlocked) activity.getString(R.string.native_lock_selections) else activity.getString(R.string.native_unlock_selections),
                        if (privacy.pinSelectionsUnlocked) {
                            activity.getString(R.string.native_stop_changes_to_the_choices_below)
                        } else {
                            activity.getString(R.string.native_enter_the_pin_before_changing_protected_choices)
                        },
                        if (privacy.pinSelectionsUnlocked) activity.getString(R.string.native_lock) else activity.getString(R.string.native_unlock_2),
                    ) {
                        if (privacy.pinSelectionsUnlocked) {
                            viewModel.lockPrivacyNow()
                        } else {
                            showPinDialog(activity.getString(R.string.native_unlock_selections)) { pin -> viewModel.unlockPrivacy(pin) }
                        }
                    },
                )
                add(section("privacy:areas", activity.getString(R.string.native_protected_app_areas), activity.getString(R.string.native_choose_what_requires_the_pin)))
                listOf(
                    PinScope.SETTINGS to activity.getString(R.string.native_settings_and_connection),
                    PinScope.ADMINISTRATIVE_ACTIONS to activity.getString(R.string.native_administrative_changes),
                    PinScope.DESTRUCTIVE_ACTIONS to activity.getString(R.string.native_delete_and_destructive_actions),
                    PinScope.CLIPS_AND_INCIDENTS to activity.getString(R.string.native_clips_and_incidents),
                    PinScope.ACTIVITY_HISTORY_SEARCH to activity.getString(R.string.native_activity_history_and_search),
                    PinScope.PRIVATE_CAMERAS to activity.getString(R.string.native_private_cameras),
                    PinScope.HOME_ASSISTANT_ACTIONS to activity.getString(R.string.native_home_assistant_actions),
                ).forEach { (scope, label) ->
                    add(
                        toggle(
                            "privacy:scope:${scope.name}",
                            label,
                            scope in privacy.protectedScopes,
                            enabled = privacy.pinSelectionsUnlocked && !privacy.busy,
                        ) { viewModel.setPinScope(scope, scope !in privacy.protectedScopes) },
                    )
                }
                add(section("privacy:cameras", activity.getString(R.string.native_private_cameras), activity.getString(R.string.native_private_cameras_are_hidden_whenever_the_camera_l)))
                state.snapshot?.cameras.orEmpty().forEach { camera ->
                    add(
                        toggle(
                            "privacy:camera:${camera.name}",
                            camera.displayName,
                            camera.name in privacy.privateCameraIds,
                            enabled = privacy.pinSelectionsUnlocked && !privacy.busy,
                        ) { viewModel.setCameraPrivate(camera.name, camera.name !in privacy.privateCameraIds) },
                    )
                }
                add(section("privacy:remove", activity.getString(R.string.native_remove_pin)))
                add(action("privacy:remove-pin", activity.getString(R.string.native_remove_pin), activity.getString(R.string.native_this_removes_all_local_pin_locks), activity.getString(R.string.native_remove)) {
                    showPinDialog(activity.getString(R.string.native_confirm_pin_to_remove_it)) { pin -> viewModel.removeLocalPin(pin) }
                })
            }
        }
        showSettingsList("privacy", activity.getString(R.string.native_privacy), activity.getString(R.string.native_protect_selected_cameras_and_app_areas_with_a_pi), rows)
    }

    private fun showStartup(state: Phase0UiState) {
        val rows = buildList {
            add(section("startup:main", activity.getString(R.string.native_when_opah_opens)))
            add(startupChoice("startup:home", activity.getString(R.string.native_cameras), StartupTarget(StartupTargetKind.HOME), state))
            add(startupChoice("startup:last", activity.getString(R.string.native_last_viewed), StartupTarget(StartupTargetKind.LAST_VIEWED), state))
            state.snapshot?.cameras.orEmpty().forEach { camera ->
                add(startupChoice("startup:camera:${camera.name}", camera.displayName, StartupTarget(StartupTargetKind.CAMERA, camera.name), state))
            }
            state.settings.savedCameraViews.forEach { view ->
                add(startupChoice("startup:view:${view.id}", view.name, StartupTarget(StartupTargetKind.SAVED_VIEW, view.id), state))
            }
            state.snapshot?.cameraGroups.orEmpty().forEach { group ->
                add(startupChoice("startup:group:${group.name}", group.displayName, StartupTarget(StartupTargetKind.CAMERA_GROUP, group.name), state))
            }
            if (state.snapshot?.birdseye?.playable == true) {
                add(startupChoice("startup:birdseye", activity.getString(R.string.native_birdseye), StartupTarget(StartupTargetKind.BIRDSEYE), state))
            }
        }
        showSettingsList("startup", activity.getString(R.string.native_startup), activity.getString(R.string.native_choose_what_opah_opens_first), rows)
    }

    private fun showConnection(state: Phase0UiState) {
        route = NativeRoute(NativeDestination.CONNECTIONS)
        showConnections(state)
    }

    private fun openConnections(page: NativeConnectionPage) {
        route = NativeRoute(NativeDestination.CONNECTIONS, connectionPage = page)
        configuredStartupApplied = true
        render(currentState)
    }

    private fun showConnections(state: Phase0UiState) {
        setNavigationVisible(true)
        updateNavigationSelection()
        updateNavigationAppearance(root.navigationOpen)
        when (connectionsAccess(state.privacy)) {
            ConnectionsAccess.UNAVAILABLE -> {
                showList("connections:unavailable", activity.getString(R.string.native_connections), activity.getString(R.string.native_your_connections_stay_protected), listOf(
                    info("connections:waiting", activity.getString(R.string.native_connection_settings_are_unavailable), activity.getString(R.string.native_wait_for_privacy_settings_to_load_or_reopen_opah)),
                ))
                return
            }
            ConnectionsAccess.LOCKED -> {
                showProtectedContentGate("connections", activity.getString(R.string.native_connections), activity.getString(R.string.native_enter_the_opah_pin_to_manage_connections_on_this))
                return
            }
            ConnectionsAccess.ALLOWED -> Unit
        }
        val selected = route.connectionPage
        val ha = homeAssistant.state.value
        val haStatus = when {
            ha.phase == HomeAssistantConnectionPhase.SIGN_IN_REQUIRED -> activity.getString(R.string.native_sign_in_again)
            ha.phase == HomeAssistantConnectionPhase.ERROR -> activity.getString(R.string.native_needs_attention)
            ha.phase == HomeAssistantConnectionPhase.DISCONNECTED -> activity.getString(R.string.native_not_connected)
            !ha.enabled -> activity.getString(R.string.native_notifications_off)
            ha.phase == HomeAssistantConnectionPhase.CONNECTED -> activity.getString(R.string.native_connected)
            else -> activity.getString(R.string.native_connecting)
        }
        val categories = NativeConnectionPage.entries.map { page ->
            action("connections:category:${page.name}", activity.getString(page.labelRes),
                if (page == NativeConnectionPage.NOTIFICATIONS) notificationPauseLabel(activity, state.notificationPause)
                else if (page == NativeConnectionPage.SETUP) activity.getString(R.string.native_guided_setup_and_checks)
                else if (page == NativeConnectionPage.HOME_ASSISTANT) haStatus
                else if (state.activeProfile != null && state.snapshot != null) activity.getString(R.string.native_connected) else activity.getString(R.string.native_not_connected),
                selected = page == selected) { openConnections(page) }
        }
        if (activeSurfaceKey != "connections:pane") {
            clearActiveSurface()
            setContentInsets(fullScreen = false)
            activeSurfaceKey = "connections:pane"
        }
        val detailRows = when (selected) {
            NativeConnectionPage.FRIGATE -> connectionRows(state)
            NativeConnectionPage.NOTIFICATIONS -> notificationPauseRows(activity, state.notificationPause, state.notificationPauseBusy, state.notificationPauseError).also {
                handlers["pause:15"] = { viewModel.changeSharedNotificationPause(15) }
                handlers["pause:60"] = { viewModel.changeSharedNotificationPause(60) }
                handlers["pause:resume"] = { viewModel.changeSharedNotificationPause(null) }
            }
            else -> emptyList()
        }
        if (selected != NativeConnectionPage.HOME_ASSISTANT) {
            activeHomeAssistantSetup?.close()
            activeHomeAssistantSetup = null
        } else if (activeHomeAssistantSetup == null) {
            activeHomeAssistantSetup = NativeHomeAssistantSetup(
                activity = activity,
                canManage = { connectionsAccess(currentState.privacy) == ConnectionsAccess.ALLOWED },
                changePopupDuration = { changed ->
                    val seconds = app.opah.tv.notifications.android.TvAlertOverlaySettingsStore(activity).load().displayDurationSeconds
                    showChoiceDialog(activity.getString(R.string.native_tv_pop_up_duration), activity.getString(R.string.native_used_for_both_frigate_and_home_assistant_message),
                        (listOf(0, 5, 10, 15, 20, 30, 60) + seconds).distinct().sorted().map {
                            Triple(it.toString(), if (it == 0) activity.getString(R.string.native_state_off) else activity.getString(R.string.native_seconds, it), if (it == seconds) activity.getString(R.string.native_current) else "")
                        }) { selectedDuration ->
                        if (connectionsAccess(currentState.privacy) == ConnectionsAccess.ALLOWED) {
                            viewModel.setTvAlertOverlayDisplayDurationSeconds(selectedDuration.toInt())
                            changed()
                        }
                    }
                },
                manageNotificationPause = { openConnections(NativeConnectionPage.NOTIFICATIONS) },
                confirmDisconnect = { disconnect ->
                    showChoiceDialog(activity.getString(R.string.native_disconnect_home_assistant), activity.getString(R.string.native_messages_will_stop_on_this_tv), listOf(
                        Triple("keep", activity.getString(R.string.native_keep_connection), ""), Triple("disconnect", activity.getString(R.string.native_disconnect), activity.getString(R.string.native_remove_the_saved_home_assistant_sign_in)),
                    )) { choice ->
                        if (choice == "disconnect") runProtectedAction(PinScope.DESTRUCTIVE_ACTIONS, activity.getString(R.string.native_disconnecting_home_assistant), disconnect)
                    }
                },
            ).also { it.createContent() }
        }
        if (selected != NativeConnectionPage.SETUP) {
            activeGuidedSetup?.close(); activeGuidedSetup = null
        } else if (activeGuidedSetup == null) {
            activeGuidedSetup = NativeGuidedSetup(activity, LiveGuidedSetupActions(activity, viewModel,
                pin = {
                    showPinDialog(activity.getString(R.string.native_create_a_pin_for_settings)) { first ->
                        showPinDialog(activity.getString(R.string.native_enter_the_pin_again), onCancelled = { first.fill('\u0000') }) { second ->
                            viewModel.setupLocalPin(first, second, setOf(PinScope.SETTINGS))
                        }
                    }
                }, privacy = {
                    route = NativeRoute(NativeDestination.SETTINGS, SettingsPage.PRIVACY)
                    render(currentState)
                }, finished = { progress, completed ->
                    configuredStartupApplied = true
                    route = if (completed && progress.services?.frigate == true && currentState.activeProfile != null && currentState.snapshot != null)
                        NativeRoute(NativeDestination.HOME)
                    else NativeRoute(NativeDestination.CONNECTIONS, connectionPage =
                        if (progress.services?.homeAssistant == true) NativeConnectionPage.HOME_ASSISTANT else NativeConnectionPage.FRIGATE)
                    render(currentState)
                }))
        }
        val paneState = NativeSettingsUiState(
            title = activity.getString(selected.labelRes),
            subtitle = when (selected) { NativeConnectionPage.FRIGATE -> activity.getString(R.string.native_connect_your_cameras_and_recordings)
                NativeConnectionPage.HOME_ASSISTANT -> activity.getString(R.string.native_receive_messages_from_your_home_automations)
                NativeConnectionPage.SETUP -> activity.getString(R.string.native_choose_services_and_check_what_is_ready)
                NativeConnectionPage.NOTIFICATIONS -> activity.getString(R.string.native_pause_frigate_and_home_assistant_together) },
            categories = categories,
            detailRows = detailRows,
            selectedCategoryKey = "connections:category:${selected.name}",
            preferredDetailFocusKey = focusMemory[route.focusMemoryKey],
            detailContent = if (selected == NativeConnectionPage.SETUP) activeGuidedSetup?.view else activeHomeAssistantSetup?.view,
        )
        if (activeConnections != null) {
            activeConnections?.update(paneState)
            return
        }
        val surface = NativeSettingsSurface(activity, paneState,
            onActivate = { handlers[it]?.invoke() }, onAdjust = { _, _ -> },
            onFocused = { key, view -> focusMemory[route.focusMemoryKey] = key; root.rememberContentFocus(view) },
            onRequestOpenNavigation = { root.openNavigation() },
            initialPosition = connectionsPosition, sectionTitle = activity.getString(R.string.native_connections))
        activeConnections = surface
        contentHost.removeAllViews()
        contentHost.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun connectionRows(state: Phase0UiState): List<NativeRowModel> {
        val profile = state.activeProfile ?: state.savedProfile
        return buildList {
            if (profile == null) {
                add(info("connection:welcome", activity.getString(R.string.native_connect_frigate), activity.getString(R.string.native_watch_cameras_and_recordings_from_your_frigate_s)))
                state.errorMessage?.let { add(info("connection:error", activity.getString(R.string.native_connection_needs_attention), it)) }
                add(action("connection:connect", activity.getString(R.string.native_connect_frigate), value = activity.getString(R.string.native_sign_in)) {
                    showConnectionDialog("", "", "", "8554")
                })
                return@buildList
            }
            add(section("connection:heading", activity.getString(R.string.native_frigate_connection)))
            add(info("connection:server", activity.getString(R.string.native_server), profile.apiBaseUrl))
            add(
                info(
                    "connection:user",
                    activity.getString(R.string.native_access),
                    when {
                        profile.usesUnauthenticatedFrigatePort -> activity.getString(R.string.native_no_account_full_frigate_access)
                        else -> profile.username
                    },
                ),
            )
            add(
                info(
                    "connection:rtsp",
                    activity.getString(R.string.native_live_video_route_2),
                    "${profile.rtspHostOverride ?: activity.getString(R.string.native_use_server_host)}:${profile.rtspPort}",
                ),
            )
            if (state.savedSessionRecoveryAvailable) {
                add(info("connection:unavailable", activity.getString(R.string.native_frigate_is_unavailable), state.errorMessage ?: activity.getString(R.string.native_try_the_saved_connection_again)))
                add(action("connection:retry", activity.getString(R.string.native_try_again), value = activity.getString(R.string.native_reconnect)) { viewModel.retrySavedSession() })
            }
            add(action("connection:edit", activity.getString(R.string.native_change_connection), activity.getString(R.string.native_enter_a_different_server_or_account), activity.getString(R.string.native_open)) {
                showConnectionDialog(
                    profile.apiBaseUrl,
                    profile.username,
                    profile.rtspHostOverride.orEmpty(),
                    profile.rtspPort.toString(),
                )
            })
            add(action("connection:rtsp:edit", activity.getString(R.string.native_change_live_video_route), activity.getString(R.string.native_does_not_sign_out_or_change_the_frigate_account), activity.getString(R.string.native_open)) {
                showRtspRouteDialog(profile.rtspHostOverride.orEmpty(), profile.rtspPort.toString())
            })
            if (state.activeProfile != null) add(action("connection:signout", activity.getString(R.string.native_sign_out), activity.getString(R.string.native_keep_the_server_address_on_this_tv), activity.getString(R.string.native_sign_out)) {
                viewModel.logout(forgetServer = false)
            })
            add(action("connection:forget", activity.getString(R.string.native_forget_this_server), activity.getString(R.string.native_remove_the_saved_server_and_sign_in), activity.getString(R.string.native_forget)) {
                runProtectedAction(PinScope.DESTRUCTIVE_ACTIONS, activity.getString(R.string.native_forgetting_this_server)) {
                    viewModel.logout(forgetServer = true)
                }
            })
        }
    }

    private fun showServer(state: Phase0UiState) {
        if (serverPage == NativeServerPage.CONNECTION) {
            openConnections(NativeConnectionPage.FRIGATE)
            return
        }
        if (!state.information.loadedOnce && !state.information.loading) {
            viewModel.loadInformation()
        }
        val summary = state.information.summary
        val tabs = NativeServerPage.entries.filter { it != NativeServerPage.CONNECTION }.map { page ->
            val key = "server:tab:${page.name}"
            handlers[key] = {
                if (page == NativeServerPage.CONNECTION) openConnections(NativeConnectionPage.FRIGATE)
                else {
                    serverPage = page
                    render(currentState)
                }
            }
            NativeBrowserTab(
                key = key,
                label = activity.getString(page.labelRes),
                selected = serverPage == page,
            )
        }
        val rows = buildList {
            if (serverPage != NativeServerPage.CONNECTION) {
                state.information.errorMessage?.let { add(info("server:error", activity.getString(R.string.native_server_information), it)) }
            }
            when (serverPage) {
                NativeServerPage.CONNECTION -> addAll(connectionRows(state))
                NativeServerPage.PERFORMANCE -> {
                    add(section("server:performance", activity.getString(R.string.native_performance), activity.getString(R.string.native_current_server_and_camera_workload)))
                    summary?.performance?.let { performance ->
                        val detectorSpeeds = performance.detectors.mapNotNull { it.inferenceSpeedMs }
                        val inferenceValue = when (detectorSpeeds.size) {
                            0 -> "—"
                            1 -> activity.getString(R.string.native_ms, String.format(Locale.US, "%.1f", detectorSpeeds.single()))
                            else -> activity.getString(R.string.native_ms_2, String.format(Locale.US, "%.1f", detectorSpeeds.min()), String.format(Locale.US, "%.1f", detectorSpeeds.max()))
                        }
                        add(
                            dashboard(
                                "server:performance:overview",
                                NativeDashboardMetric(activity.getString(R.string.native_uptime), performance.uptimeSeconds?.let(::durationLabel) ?: "—", NativeTheme.palette.focus),
                                NativeDashboardMetric(activity.getString(R.string.native_system_cpu), performance.systemCpuPercent.metric("%"), 0xFFFFB454.toInt()),
                                NativeDashboardMetric(activity.getString(R.string.native_memory), performance.frigateMemoryPercent.metric("%"), 0xFFD29BFF.toInt()),
                                NativeDashboardMetric(activity.getString(R.string.native_detection), performance.detectionFps.metric("fps"), 0xFF65D68A.toInt()),
                                NativeDashboardMetric(activity.getString(R.string.native_inference), inferenceValue, NativeTheme.palette.activityBadge),
                            ),
                        )
                        add(
                            info(
                                "server:fps",
                                activity.getString(R.string.native_frame_rates),
                                activity.getString(R.string.native_camera_process_detection, performance.cameraFps.metric("fps"), performance.processFps.metric("fps"), performance.detectionFps.metric("fps")),
                                activity.getString(R.string.native_skipped, performance.skippedFps.metric("fps")),
                            ),
                        )
                        add(
                            visual(
                                key = "server:cpu",
                                title = activity.getString(R.string.native_cpu_use),
                                description = activity.getString(R.string.native_system_frigate, performance.systemCpuPercent.metric("%"), performance.frigateCpuPercent.metric("%")),
                                value = activity.getString(R.string.native_a_full_bar_represents_100),
                                segments = listOf(
                                    NativeMeterSegment(performance.frigateCpuPercent ?: 0.0, NativeTheme.palette.focus),
                                    NativeMeterSegment((100.0 - (performance.frigateCpuPercent ?: 0.0)).coerceAtLeast(0.0), NativeTheme.palette.panelSelected),
                                ),
                            ),
                        )
                        if (performance.detectors.isNotEmpty()) {
                            add(section("server:detectors", activity.getString(R.string.native_detectors), activity.getString(R.string.native_lower_inference_time_is_faster)))
                        }
                        performance.detectors.forEach { detector ->
                            add(
                                info(
                                    "server:detector:${detector.name}",
                                    activity.getString(R.string.native_detector, detector.name),
                                    detector.inferenceSpeedMs?.let { activity.getString(R.string.native_ms_inference, String.format(Locale.US, "%.1f", it)) }
                                        ?: activity.getString(R.string.native_inference_speed_not_reported),
                                ),
                            )
                        }
                        performance.accelerators.forEach { accelerator ->
                            add(
                                info(
                                    "server:accelerator:${accelerator.name}",
                                    accelerator.name,
                                    accelerator.kind,
                                    activity.getString(R.string.native_usage_memory, accelerator.usagePercent.metric("%"), accelerator.memoryPercent.metric("%")),
                                ),
                            )
                        }
                        performance.temperatures.forEach { temperature ->
                            add(info("server:temperature:${temperature.name}", temperature.name, "${String.format(Locale.US, "%.1f", temperature.celsius)} °C"))
                        }
                        if (performance.cameras.isNotEmpty()) {
                            add(section("server:camera-performance", activity.getString(R.string.native_cameras), activity.getString(R.string.native_per_camera_processing_rates)))
                        }
                        performance.cameras.forEach { camera ->
                            add(
                                info(
                                    "server:camera:${camera.cameraName}",
                                    camera.displayName,
                                    activity.getString(R.string.native_camera_process_detection, camera.cameraFps.metric("fps"), camera.processFps.metric("fps"), camera.detectionFps.metric("fps")),
                                    activity.getString(R.string.native_skipped, camera.skippedFps.metric("fps")),
                                ),
                            )
                        }
                    } ?: add(info("server:performance:loading", activity.getString(R.string.native_performance_data), if (state.information.loading) activity.getString(R.string.native_loading) else activity.getString(R.string.native_not_reported_by_this_server)))
                }
                NativeServerPage.STORAGE -> {
                    add(section("server:storage", activity.getString(R.string.native_storage), activity.getString(R.string.native_recording_space_reported_by_frigate)))
                    summary?.storage?.let { storage ->
                        val visibleCameraUsage = storage.cameras.sumOf { it.usageMiB }
                        val otherUsed = (storage.volume.usedMiB - visibleCameraUsage).coerceAtLeast(0.0)
                        add(
                            dashboard(
                                "server:storage:overview",
                                NativeDashboardMetric(activity.getString(R.string.native_used), storage.volume.usedMiB.storageAmount(), NativeTheme.palette.focus),
                                NativeDashboardMetric(activity.getString(R.string.native_available_3), storage.volume.freeMiB.storageAmount(), 0xFF65D68A.toInt()),
                                NativeDashboardMetric(activity.getString(R.string.native_total), storage.volume.totalMiB.storageAmount(), 0xFF53B7FF.toInt()),
                                NativeDashboardMetric(activity.getString(R.string.native_cameras), visibleCameraUsage.storageAmount(), 0xFFFFB454.toInt()),
                            ),
                        )
                        add(
                            visual(
                                key = "server:storage:used",
                                title = activity.getString(R.string.native_recording_storage),
                                description = activity.getString(R.string.native_used_available, storage.volume.usedMiB.storageAmount(), storage.volume.freeMiB.storageAmount()),
                                value = activity.getString(R.string.native_cameras_other_total, visibleCameraUsage.storageAmount(), otherUsed.storageAmount(), storage.volume.totalMiB.storageAmount()),
                                segments = storage.cameras.mapIndexed { index, camera ->
                                    NativeMeterSegment(camera.usageMiB, storageColor(index))
                                } + listOf(
                                    NativeMeterSegment(otherUsed, NativeTheme.palette.secondaryText),
                                    NativeMeterSegment(storage.unusedMiB, NativeTheme.palette.panelSelected),
                                ),
                            ),
                        )
                        add(section("server:storage:cameras", activity.getString(R.string.native_cameras), activity.getString(R.string.native_color_matches_each_camera_s_share_of_the_storage)))
                        storage.cameras.forEachIndexed { index, camera ->
                            add(
                                info(
                                    "server:storage:${camera.cameraName}",
                                    camera.displayName,
                                    activity.getString(R.string.native_of_camera_storage, camera.usageMiB.storageAmount(), String.format(Locale.US, "%.1f", camera.percentageOfTotal)),
                                    activity.getString(R.string.native_recording_rate_hour, camera.bandwidthMiBPerHour.storageAmount()),
                                    indicatorColor = storageColor(index),
                                ),
                            )
                        }
                    } ?: add(info("server:storage:loading", activity.getString(R.string.native_storage_data), if (state.information.loading) activity.getString(R.string.native_loading) else activity.getString(R.string.native_not_reported_by_this_server)))
                }
            }
            if (serverPage != NativeServerPage.CONNECTION) {
                add(action("server:refresh", activity.getString(R.string.native_refresh_server_data), value = activity.getString(R.string.native_refresh)) { viewModel.loadInformation(force = true) })
            }
        }
        showSettingsList("server", activity.getString(R.string.native_server), activity.getString(R.string.native_connection_performance_and_recording_space), rows, tabs)
    }

    private fun showAdvanced(state: Phase0UiState) {
        val device = state.device
        val rows = buildList {
            add(
                info(
                    "advanced:device",
                    activity.getString(R.string.native_this_tv),
                    device?.let { activity.getString(R.string.native_android_api, it.manufacturer, it.model, it.androidRelease, it.apiLevel) }
                        ?: activity.getString(R.string.native_device_details_are_still_loading),
                ),
            )
            add(section("advanced:decoders", activity.getString(R.string.native_video_decoders), activity.getString(R.string.native_technical_device_capabilities_used_for_playback)))
            device?.codecs.orEmpty().forEachIndexed { index, codec ->
                add(
                    info(
                        "advanced:codec:$index",
                        codec.label,
                        "${codec.mimeType} • ${codec.decoders.size} ${if (codec.decoders.size == 1) activity.getString(R.string.native_decoder) else activity.getString(R.string.native_decoders)}${if (codec.hasHardwareDecoder) " • " + activity.getString(R.string.native_hardware_available) else ""}",
                        codec.decoders.joinToString("\n") { decoder ->
                            buildList {
                                add(decoder.name)
                                when {
                                    decoder.hardwareAccelerated == true -> add(activity.getString(R.string.native_hardware))
                                    decoder.softwareOnly == true -> add(activity.getString(R.string.native_software))
                                }
                                if (decoder.vendor == true) add(activity.getString(R.string.native_vendor))
                                if (decoder.adaptivePlayback) add(activity.getString(R.string.native_adaptive_playback))
                                decoder.maxSupportedInstances?.let { add(activity.getString(R.string.native_up_to_instances, it)) }
                            }.joinToString(" • ")
                        }.ifBlank { activity.getString(R.string.native_no_decoder_names_advertised) },
                    ),
                )
            }
            state.snapshot?.warnings.orEmpty().forEachIndexed { index, warning ->
                add(info("advanced:warning:$index", activity.getString(R.string.native_server_warning), warning))
            }
            add(
                action(
                    "advanced:refresh",
                    if (state.loading) activity.getString(R.string.native_refreshing_device_data) else activity.getString(R.string.native_refresh_device_data),
                    enabled = !state.loading,
                    value = activity.getString(R.string.native_refresh),
                ) { viewModel.refresh() },
            )
        }
        showSettingsList("advanced", activity.getString(R.string.native_device_info), activity.getString(R.string.native_tv_and_decoder_details_for_troubleshooting), rows)
    }

    private fun showAbout(state: Phase0UiState) {
        val aboutText = aboutOpahText(activity, displayedVersionName(), state.snapshot?.frigateVersion)
        val versionLabel = activity.getString(R.string.native_version, displayedVersionName())
        val surface = activeAbout ?: NativeAboutSurface(
            activity, aboutText, versionLabel,
            onOpenProject = {
                runCatching {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, OPAH_REPOSITORY_URL.toUri()))
                }.onFailure {
                    showReadingDialog(activity.getString(R.string.native_project_address), activity.getString(R.string.native_open_this_address_in_a_browser), OPAH_REPOSITORY_URL)
                }
            },
            onNavigateOutLeft = { activeSettings?.focusSelectedCategory("settings:category:ABOUT") },
        )
        surface.update(aboutText, versionLabel)
        showSettingsPane(activity.getString(R.string.native_about_opah), activity.getString(R.string.native_project_information), emptyList(), state, detailContent = surface)
        activeAbout = surface
    }

    private fun showLoading(state: Phase0UiState) {
        setNavigationVisible(false)
        showWelcome(
            "system:loading",
            "Opah",
            state.statusMessage,
            listOf(info("system:loading:status", activity.getString(R.string.native_getting_things_ready), state.errorMessage ?: state.statusMessage)),
            loading = true,
        )
    }

    private fun showRecovery(state: Phase0UiState) {
        route = NativeRoute(NativeDestination.CONNECTIONS)
        configuredStartupApplied = true
        showConnections(state)
    }

    private fun showConnectionSetup(state: Phase0UiState) {
        route = NativeRoute(NativeDestination.CONNECTIONS, connectionPage = when {
            homeAssistant.hasSession() -> NativeConnectionPage.HOME_ASSISTANT
            state.savedProfile != null -> NativeConnectionPage.FRIGATE
            else -> NativeConnectionPage.SETUP
        })
        configuredStartupApplied = true
        showConnections(state)
    }

    private fun showWelcome(
        surfaceKey: String,
        title: String,
        subtitle: String,
        rows: List<NativeRowModel>,
        loading: Boolean = false,
    ) {
        if (activeSurfaceKey == surfaceKey && activeWelcome != null) {
            activeWelcome?.update(title, subtitle, rows, loading)
            return
        }
        clearActiveSurface()
        setContentInsets(fullScreen = true)
        activeSurfaceKey = surfaceKey
        val surface = NativeWelcomeSurface(
            activity, title, subtitle, rows,
            onActivate = { key -> handlers[key]?.invoke() },
            onFocused = { key, view ->
                focusMemory[route.focusMemoryKey] = key
                root.rememberContentFocus(view)
            },
            loading = loading,
        )
        activeWelcome = surface
        contentHost.removeAllViews()
        contentHost.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        surface.post { if (!root.navigationOpen) surface.focusPrimaryAction() }
    }

    private fun showCameraGroup(state: Phase0UiState) {
        val group = requireNotNull(state.cameraGroupView)
        val surfaceKey = "surface:group:${group.title}:${group.streams.joinToString { it.camera.name }}"
        if (activeSurfaceKey == surfaceKey && activeCameraGroup != null) return
        clearActiveSurface()
        setNavigationVisible(false)
        setContentInsets(fullScreen = true)
        activeSurfaceKey = surfaceKey
        val surface = NativeCameraGroupSurface(
            activity = activity,
            state = group,
            imageLoadedAtMillis = { cameraName -> viewModel.cachedCameraImage(cameraName)?.loadedAtMillis },
            preferRtpTcp = state.settings.preferRtpTcp,
            stretchedCameraNames = state.settings.stretchedCameraNames,
            cachedBitmap = { cameraName -> viewModel.cachedCameraImage(cameraName)?.bitmap },
            refreshBitmap = { cameraName, height ->
                viewModel.refreshCameraImage(cameraName, height).getOrNull()?.bitmap
            },
            pictureInPictureAvailable = actions.pictureInPictureAvailable,
            onEnterPictureInPicture = actions.onEnterPictureInPicture,
            onStartMonitor = viewModel::startMonitorMode,
            onBack = viewModel::closeCameraGroup,
        )
        activeCameraGroup = surface
        contentHost.removeAllViews()
        contentHost.addView(
            surface,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    private fun showMonitor(state: Phase0UiState) {
        val monitor = requireNotNull(state.monitorMode)
        val surfaceKey = "surface:monitor:${monitor.title}"
        if (activeSurfaceKey == surfaceKey && activeMonitor != null) {
            activeMonitor?.update(monitor, state.settings.stretchedCameraNames)
            return
        }
        clearActiveSurface()
        setNavigationVisible(false)
        setContentInsets(fullScreen = true)
        activeSurfaceKey = surfaceKey
        val surface = NativeMonitorSurface(
            activity = activity,
            initialState = monitor,
            initialStretchedCameraNames = state.settings.stretchedCameraNames,
            imageLoadedAtMillis = { cameraName -> viewModel.cachedCameraImage(cameraName)?.loadedAtMillis },
            cachedBitmap = { cameraName -> viewModel.cachedCameraImage(cameraName)?.bitmap },
            refreshBitmap = { cameraName, height ->
                viewModel.refreshCameraImage(cameraName, height).getOrNull()?.bitmap
            },
            onPreset = viewModel::setMonitorPreset,
            onManualCamera = viewModel::selectMonitorCamera,
            onPlaybackReady = viewModel::monitorPlaybackReady,
            onPlaybackFailed = viewModel::monitorPlaybackFailed,
            onKeepScreenAwake = viewModel::setMonitorKeepScreenAwake,
            onAudioEnabled = viewModel::setMonitorAudioEnabled,
            onExitMinutes = viewModel::setMonitorExitMinutes,
            onBack = viewModel::closeMonitorMode,
        )
        activeMonitor = surface
        contentHost.removeAllViews()
        contentHost.addView(
            surface,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    private fun showPlayback(state: Phase0UiState) {
        val request = requireNotNull(state.playback)
        val surfaceKey = app.opah.tv.playback.playbackSurfaceKey(request)
        val controls = playbackControls(state, request)
        val actionMessage = state.review.actionErrorFor(request.activityItemId)?.message
            ?: state.review.playbackNavigationMessage
            ?: state.liveActions.errorMessage
            ?: state.liveActions.message
            ?: state.review.savedClipMessage.takeIf { state.review.savedClipItemId == request.activityItemId }
            ?: state.history.savedMessage.takeIf { request.recordingSaveKey != null }
        // Keep an unresolved write error readable instead of auto-hiding its recovery action.
        val feedbackPending = state.review.actionErrorFor(request.activityItemId) != null ||
            state.liveActions.recordingBusy || state.review.advancingPlayback ||
            (request.activityItemId != null && state.review.savingClipItemId == request.activityItemId) ||
            (request.recordingStartTime != null && state.history.savingSlotStartTime == request.recordingStartTime)
        if (activeSurfaceKey == surfaceKey && activePlayback != null) {
            activePlayback?.updateLiveRecoveryActions(liveRecoveryActions(state, request))
            activePlayback?.updateControls(controls, actionMessage, feedbackPending)
            activePlayback?.updateLiveEventRail(liveEventRailItems(state, request))
            return
        }
        clearActiveSurface()
        setNavigationVisible(false)
        setContentInsets(fullScreen = true)
        activeSurfaceKey = surfaceKey
        val queueIndex = request.activityItemId?.let { request.activityContextItemIds.indexOf(it) }
            ?.takeIf { it >= 0 }
        val displayRequest = if (queueIndex != null) {
            val total = request.activityContextItemIds.size
            val sequence = if (request.briefingHighlight) {
                activity.getString(R.string.native_highlight_of, queueIndex + 1, total)
            } else {
                activity.getString(R.string.native_activity_of, queueIndex + 1, total)
            }
            val whenRecorded = request.recordingStartTime?.let(::formatCompactDateTime)
            request.copy(
                title = listOfNotNull(sequence, whenRecorded).joinToString(" • "),
                detail = buildList {
                    add(request.title)
                    if (request.briefingHighlight) add(activity.getString(R.string.native_remaining, total - queueIndex - 1))
                }.joinToString(" • "),
            )
        } else if (
            request.kind == app.opah.tv.playback.PlaybackKind.RECORDED &&
            request.recordingStartTime != null
        ) {
            request.copy(
                title = "${formatCompactDateTime(request.recordingStartTime)} • ${request.title}",
            )
        } else {
            request
        }
        val surface = NativePlaybackSurface(
            activity = activity,
            request = displayRequest,
            preferRtpTcp = state.settings.preferRtpTcp,
            startMuted = state.settings.startLiveMuted,
            diagnosticsEnabled = state.settings.diagnosticsEnabled,
            autoHidePlayerControls = state.settings.autoHidePlayerControls,
            liveDiagnostics = livePlaybackDiagnostics(state, request),
            initialControls = controls,
            initialActionMessage = actionMessage,
            initialFeedbackPending = feedbackPending,
            initialLiveRecoveryActions = liveRecoveryActions(state, request),
            prepareHttpLive = viewModel::prepareAuthenticatedHttpLive,
            pictureInPictureAvailable = actions.pictureInPictureAvailable && !request.compatibilityTest && request.httpsLiveRequestId == null,
            onEnterPictureInPicture = actions.onEnterPictureInPicture,
            onCompatibilityTestStatus = viewModel::reportPlaybackCompatibilityStatus,
            onClose = {
                closePlaybackOrReturnToLive()
                if (request.compatibilityTest) viewModel.loadCameraPlaybackCompatibilityChoices()
            },
            onLoadEventThumbnail = { thumbnailRequest, imageView ->
                loadThumbnailRequest(thumbnailRequest, imageView)
            },
            onAutomaticReviewWatchThresholdReached = {
                val item = request.activityItemId?.let { id ->
                    playbackItems(viewModel.state.value).firstOrNull { it.id == id }
                }
                if (item != null) viewModel.onReviewPlaybackWatchThresholdReached(item)
            },
            onPlaybackEnded = {
                val latestState = viewModel.state.value
                val item = request.activityItemId?.let { id -> playbackItems(latestState).firstOrNull { it.id == id } }
                if (item != null) viewModel.onReviewPlaybackCompleted(item)
                request.returnToLiveCameraName?.let { cameraName ->
                    latestState.snapshot?.cameras?.firstOrNull { it.name == cameraName }?.let(viewModel::playAutomatic)
                }
            },
        )
        activePlayback = surface
        surface.updateLiveEventRail(liveEventRailItems(state, request))
        contentHost.removeAllViews()
        contentHost.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Recent events for the live camera, for the playback event rail. */
    private fun liveEventRailItems(
        state: Phase0UiState,
        request: app.opah.tv.playback.PlaybackRequest,
    ): List<NativeLiveEventItem> {
        val cameraName = request.cameraName ?: return emptyList()
        if (request.kind != app.opah.tv.playback.PlaybackKind.LIVE || request.compatibilityTest) return emptyList()
        return playbackItems(state)
            .filter { it.camera == cameraName }
            .sortedByDescending { it.startTime }
            .take(20)
            .map { item ->
                NativeLiveEventItem(
                    id = item.id,
                    timeLabel = formatEventTime(item.startTime),
                    label = item.objects.firstOrNull()?.humanize() ?: activity.getString(R.string.native_motion),
                    thumbnail = NativeThumbnailRequest(NativeThumbnailKind.REVIEW, item.id),
                ) { viewModel.playReview(item, returnToLiveCameraName = cameraName) }
            }
    }

    /** Route and stream facts for the live diagnostics overlay (Info button).
     *  Computed once when the surface opens; the RTSP route cannot change
     *  while live is open, so it stays fresh for the session. */
    private fun livePlaybackDiagnostics(
        state: Phase0UiState,
        request: app.opah.tv.playback.PlaybackRequest,
    ): NativeLivePlaybackDiagnostics? {
        if (request.kind != app.opah.tv.playback.PlaybackKind.LIVE) return null
        val profile = state.activeProfile ?: state.savedProfile ?: return null
        val streamName = request.liveStreamName ?: request.cameraName ?: return null
        val host = profile.rtspHostOverride
            ?: profile.apiBaseUrl.toUri().host
            ?: return null
        val camera = state.snapshot?.cameras?.firstOrNull { it.name == request.cameraName }
        val details = camera?.streams?.map { option ->
            val metadata = option.metadata
            val codec = metadata?.videoCodec?.displayName ?: activity.getString(R.string.native_unknown_codec)
            val size = if (metadata?.width != null && metadata.height != null) {
                " " + activity.getString(R.string.native_stream_size_format, metadata.width, metadata.height)
            } else {
                ""
            }
            val unavailable = if (metadata?.available == false) " " + activity.getString(R.string.native_stream_unavailable) else ""
            "${option.streamName}: $codec$size$unavailable"
        }.orEmpty()
        return NativeLivePlaybackDiagnostics(
            rtspRoute = "rtsp://$host:${profile.rtspPort}/$streamName",
            configuredRoute = "${profile.rtspHostOverride ?: activity.getString(R.string.native_use_server_host)}:${profile.rtspPort}",
            mseUrl = app.opah.tv.playback.httpLiveUri(profile.apiBaseUrl, streamName),
            streamDetails = details,
        )
    }

    private fun formatEventTime(epochSeconds: Double): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date((epochSeconds * 1_000).toLong()))

    private fun showPtz(state: Phase0UiState) {
        val cameraName = state.ptz.cameraName ?: return
        val camera = state.snapshot?.cameras?.firstOrNull { it.name == cameraName } ?: run {
            viewModel.closePtzControls()
            return
        }
        val info = state.snapshot.ptzCameras[cameraName] ?: run {
            viewModel.closePtzControls()
            return
        }
        val key = "ptz:$cameraName"
        if (activeSurfaceKey == key && activePtz != null) {
            activePtz?.update(state.ptz.connection, state.ptz.errorMessage)
            return
        }
        clearActiveSurface()
        setNavigationVisible(false)
        setContentInsets(fullScreen = true)
        activeSurfaceKey = key
        val surface = NativePtzSurface(
            activity = activity,
            cameraTitle = camera.displayName,
            cameraName = cameraName,
            info = info,
            initialConnection = state.ptz.connection,
            initialError = state.ptz.errorMessage,
            cachedBitmap = viewModel.cachedCameraImage(cameraName)?.bitmap,
            refreshBitmap = { viewModel.refreshCameraImage(cameraName, 500).getOrNull()?.bitmap },
            onCommand = { command ->
                runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_camera_controls_2)) {
                    viewModel.sendPtzCommand(command)
                }
            },
            onRetry = {
                runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_camera_controls_2)) {
                    viewModel.retryPtzControls()
                }
            },
            onClose = viewModel::closePtzControls,
        )
        activePtz = surface
        contentHost.removeAllViews()
        contentHost.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun liveRecoveryActions(
        state: Phase0UiState,
        request: app.opah.tv.playback.PlaybackRequest,
    ): NativeLiveRecoveryActions {
        val requestId = request.httpsLiveRequestId ?: request.liveCompatibilityRequestId ?: return NativeLiveRecoveryActions()
        if (request.compatibilityTest) return NativeLiveRecoveryActions()
        val options = liveRecoveryOptions(state, request)
        val camera = state.snapshot?.cameras?.firstOrNull { it.name == request.cameraName }
        val https = request.httpsLiveRequestId != null
        return NativeLiveRecoveryActions(
            retry = if (options.any { it.streamName == request.liveStreamName }) {
                { if (https) viewModel.recoverHttpsPlayback(requestId) else viewModel.recoverLivePlayback(requestId) }
            } else null,
            tryHttps = if (!https && camera != null && request.liveStreamName != null &&
                viewModel.canPlayUsingHttps(camera, request.liveStreamName)) {
                { viewModel.recoverLiveUsingHttps(requestId) }
            } else null,
            chooseConnection = if (https && camera != null) {
                { showChoiceDialog(activity.getString(R.string.native_choose_a_connection), activity.getString(R.string.native_use_the_standard_connection_for_this_camera),
                    listOf(Triple("standard", activity.getString(R.string.native_standard_connection), ""))) { viewModel.recoverHttpsPlayback(requestId, standardConnection = true) } }
            } else null,
            chooseStream = if (options.any { it.streamName != request.liveStreamName }) {
                { showLiveStreamRecovery(requestId) }
            } else null,
        )
    }

    private fun liveRecoveryOptions(state: Phase0UiState, request: app.opah.tv.playback.PlaybackRequest) =
        state.snapshot?.cameras?.firstOrNull {
            it.name == request.cameraName && it.name in state.snapshot.user.allowedCameras
        }?.streams.orEmpty().filter {
            it.metadata?.available != false && (request.httpsLiveRequestId == null ||
                app.opah.tv.playback.httpLiveUri(state.activeProfile?.apiBaseUrl.orEmpty(), it.streamName) != null)
        }.distinctBy { it.streamName }

    private fun showLiveStreamRecovery(requestId: String) {
        val state = viewModel.state.value
        val request = state.playback?.takeIf { (it.httpsLiveRequestId ?: it.liveCompatibilityRequestId) == requestId } ?: return
        val options = liveRecoveryOptions(state, request).filter { it.streamName != request.liveStreamName }
        if (options.isEmpty()) return
        showChoiceDialog(activity.getString(R.string.native_choose_another_stream), activity.getString(R.string.native_use_a_different_configured_stream_for_this_viewi),
            options.map { Triple(it.streamName, it.label, "") },
        ) { name ->
            if (request.httpsLiveRequestId != null) {
                viewModel.recoverHttpsPlayback(requestId, name)
            } else viewModel.recoverLivePlayback(requestId, name)
        }
    }

    private fun playbackControls(state: Phase0UiState, request: app.opah.tv.playback.PlaybackRequest,
        onSelectCamera: ((Camera) -> Unit)? = null): List<NativePlaybackControl> {
        if (request.compatibilityTest) return emptyList()
        val snapshot = state.snapshot
        val cameras = snapshot?.cameras.orEmpty()
        // Build 46: the hero passes switchHeroCamera so Prev/Next switch the
        // hero camera instead of opening the fullscreen player. Every other
        // caller leaves this null and gets playAutomatic, as before.
        val selectCamera = onSelectCamera ?: viewModel::playAutomatic
        val controls = mutableListOf<NativePlaybackControl>()
        if (request.kind == app.opah.tv.playback.PlaybackKind.LIVE) {
            val (previous, next) = cameraNeighbors(cameras, request.cameraName ?: state.activeCameraName)
            previous?.let { camera ->
                controls += NativePlaybackControl("previous", activity.getString(R.string.native_previous, camera.displayName)) {
                    selectCamera(camera)
                }
            }
            request.cameraName?.takeIf { cameraName -> cameras.any { it.name == cameraName } }?.let { cameraName ->
                controls += NativePlaybackControl("rewind", activity.getString(R.string.native_30_seconds_earlier)) {
                    viewModel.playInstantRewind(cameraName)
                }
            }
            next?.let { camera ->
                controls += NativePlaybackControl("next", activity.getString(R.string.native_next, camera.displayName)) {
                    selectCamera(camera)
                }
            }
            request.cameraName
                ?.takeIf { snapshot?.capabilities?.supports(FrigateFeature.INSTANT_SNAPSHOT) == true }
                ?.let { cameraName ->
                    controls += NativePlaybackControl(
                        key = "snapshot",
                        label = if (state.liveActions.snapshotCapturing) activity.getString(R.string.native_taking_snapshot) else activity.getString(R.string.native_share_snapshot),
                        enabled = !state.liveActions.snapshotCapturing,
                    ) { viewModel.captureInstantSnapshot(cameraName, actions.onShareSnapshot) }
                }
            request.cameraName
                ?.takeIf { snapshot?.capabilities?.supports(FrigateFeature.ON_DEMAND_RECORDING) == true }
                ?.let { cameraName ->
                    val recording = state.liveActions.recordingEventId != null
                    controls += NativePlaybackControl(
                        key = "recording",
                        label = when {
                            state.liveActions.recordingBusy -> activity.getString(R.string.native_updating_recording)
                            recording -> activity.getString(R.string.native_stop_recording)
                            else -> activity.getString(R.string.native_start_recording)
                        },
                        enabled = !state.liveActions.recordingBusy,
                        selected = recording,
                    ) {
                        runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_recording_controls)) {
                            if (viewModel.state.value.liveActions.recordingEventId == null) {
                                viewModel.startOnDemandRecording(cameraName)
                            } else {
                                viewModel.stopOnDemandRecording()
                            }
                        }
                    }
                }
        } else {
            request.returnToLiveCameraName?.let { cameraName ->
                cameras.firstOrNull { it.name == cameraName }?.let { camera ->
                    controls += NativePlaybackControl("return-live", activity.getString(R.string.native_return_to_live)) {
                        viewModel.playAutomatic(camera)
                    }
                }
            }
            val activityItems = playbackItems(state)
            val activityItem = request.activityItemId?.let { id -> activityItems.firstOrNull { it.id == id } }
            activityItem?.let { item ->
                state.review.actionErrorFor(item.id)?.takeIf { it.canRetry }?.let { failure ->
                    controls += NativePlaybackControl("retry-activity", activity.getString(R.string.native_retry),
                        enabled = !state.review.hasPendingWrite()) {
                        retryReviewAction(item, failure)
                    }
                }
                controls += NativePlaybackControl(
                    key = "reviewed",
                    label = when {
                        state.review.markingReviewedItemId == item.id -> activity.getString(R.string.native_updating_activity)
                        item.hasBeenReviewed -> activity.getString(R.string.native_mark_unreviewed)
                        else -> activity.getString(R.string.native_mark_reviewed)
                    },
                    enabled = !state.review.hasPendingWrite(),
                    selected = item.hasBeenReviewed,
                ) { viewModel.setReviewReviewed(item, !item.hasBeenReviewed) }
            }
            val historySaveKey = request.recordingSaveKey
            if (activityItem != null || historySaveKey != null) {
                val saving = if (activityItem != null) {
                    state.review.savingClipItemId == activityItem.id
                } else {
                    state.history.savingSlotStartTime == request.recordingStartTime
                }
                val saved = if (activityItem != null) {
                    activityItem.id in state.review.savedClipItemIds
                } else {
                    historySaveKey in state.history.savedSlotKeys
                }
                controls += NativePlaybackControl(
                    key = "save",
                    label = when {
                        saving -> activity.getString(R.string.native_saving_recording)
                        saved -> activity.getString(R.string.native_recording_saved)
                        else -> activity.getString(R.string.native_save_recording)
                    },
                    enabled = !saving && !saved && (activityItem == null || !state.review.hasPendingWrite()),
                    selected = saved,
                ) {
                    runProtectedAction(PinScope.ADMINISTRATIVE_ACTIONS, activity.getString(R.string.native_saving_recordings)) {
                        if (activityItem != null) {
                            viewModel.saveReviewClip(activityItem)
                        } else {
                            viewModel.saveHistoryClip(request)
                        }
                    }
                }
            }
            val nextItem = nextReviewPlaybackItem(
                currentItemId = request.activityItemId,
                contextItemIds = request.activityContextItemIds,
                availableItems = activityItems,
            )
            val nextState = nextActivityControlState(
                hasContext = request.activityContextItemIds.isNotEmpty(),
                hasNextActivity = nextItem != null,
                queueContext = request.activityQueueContext,
                loading = state.review.advancingPlayback,
            )
            nextState?.let { nextControl ->
                val index = request.activityContextItemIds.indexOf(request.activityItemId).coerceAtLeast(0)
                val remaining = (request.activityContextItemIds.size - index - 1).coerceAtLeast(0)
                val label = if (request.briefingHighlight && nextControl.labelRes == R.string.review_next_activity) {
                    activity.getString(R.string.native_next_highlight_remaining, remaining)
                } else {
                    activity.getString(nextControl.labelRes)
                }
                controls += NativePlaybackControl(
                    key = "next-activity",
                    label = label,
                    enabled = nextControl.enabled,
                ) { viewModel.playNextReviewActivity() }
            }
        }
        request.stretchPreferenceKey?.let { preferenceKey ->
            val stretched = preferenceKey in state.settings.stretchedCameraNames
            controls += NativePlaybackControl(
                key = "stretch",
                label = if (stretched) activity.getString(R.string.native_fit_video_to_screen) else activity.getString(R.string.native_stretch_video_to_screen),
                selected = stretched,
            ) { viewModel.updateCameraStretch(preferenceKey, !stretched) }
        }
        return controls
    }

    private fun showList(
        surfaceKey: String,
        title: String,
        subtitle: String,
        rows: List<NativeRowModel>,
    ) {
        val recreate = activeSurfaceKey != surfaceKey || currentListAdapter == null
        if (recreate) {
            clearActiveSurface()
            setContentInsets(fullScreen = false)
            activeSurfaceKey = surfaceKey
            val page = LayoutInflater.from(activity).inflate(R.layout.native_content_list, contentHost, false)
            page.findViewById<TextView>(R.id.native_page_title).apply {
                text = title
                setTextColor(NativeTheme.palette.glassText)
            }
            page.findViewById<TextView>(R.id.native_page_subtitle).apply {
                text = subtitle
                setTextColor(NativeTheme.palette.glassSecondaryText)
            }
            val recycler = page.findViewById<RecyclerView>(R.id.native_page_list)
            recycler.layoutManager = NativeLinearLayoutManager(activity)
            recycler.itemAnimator = null
            val adapter = NativeListAdapter(
                onActivate = { key -> handlers[key]?.invoke() },
                onFocused = { key, view ->
                    focusMemory[route.focusMemoryKey] = key
                    root.rememberContentFocus(view)
                },
                onThumbnailRequested = ::loadThumbnail,
            )
            recycler.addNativeFlatDividers()
            recycler.adapter = adapter
            currentRecyclerView = recycler
            currentListAdapter = adapter
            contentHost.removeAllViews()
            contentHost.addView(page)
        } else {
            val page = contentHost.getChildAt(0)
            page.findViewById<TextView>(R.id.native_page_title).text = title
            page.findViewById<TextView>(R.id.native_page_subtitle).text = subtitle
        }
        currentListAdapter?.submitList(rows) {
            if (recreate) {
                listScrollMemory[surfaceKey]?.let { currentRecyclerView?.layoutManager?.onRestoreInstanceState(it) }
                currentRecyclerView?.doOnPreDraw { requestRememberedOrFirstFocus(rows) }
            }
        }
    }

    private fun showSettingsList(
        key: String,
        title: String,
        subtitle: String,
        rows: List<NativeRowModel>,
        detailTabs: List<NativeBrowserTab> = emptyList(),
    ) {
        showSettingsPane(title, subtitle, rows, currentState, detailTabs)
    }

    private fun showSettingsPane(
        title: String,
        subtitle: String,
        rows: List<NativeRowModel>,
        state: Phase0UiState,
        detailTabs: List<NativeBrowserTab> = emptyList(),
        detailContent: View? = null,
    ) {
        activeAppearance?.takeIf { it !== detailContent }?.let {
            appearancePosition = it.capturePosition()
            activeAppearance = null
        }
        if (activeAbout !== detailContent) activeAbout = null
        val selectedPage = when (route.settingsPage) {
            SettingsPage.PLAYBACK_TEST,
            SettingsPage.CAMERA_DIAGNOSTICS,
            -> SettingsPage.PLAYBACK
            SettingsPage.CONNECTION -> SettingsPage.SYSTEM
            SettingsPage.MAIN -> null
            else -> route.settingsPage
        }
        val categories = SETTINGS_PAGE_ORDER.map { page ->
            action(
                key = "settings:category:${page.name}",
                title = activity.getString(page.labelRes),
                description = settingsPageValue(page, state),
                value = "",
                selected = page == selectedPage,
            ) { openSettingsPage(page) }
        }
        val paneState = NativeSettingsUiState(
            title = title,
            subtitle = subtitle,
            categories = categories,
            detailRows = rows,
            selectedCategoryKey = selectedPage?.let { "settings:category:${it.name}" },
            detailTabs = detailTabs,
            preferredDetailFocusKey = focusMemory[route.focusMemoryKey],
            detailContent = detailContent,
        )
        if (activeSurfaceKey == "settings:pane" && activeSettings != null) {
            val surface = activeSettings
            // If this update itself orphans the focused detail row, the
            // framework drops focus onto the first category row and the
            // surface's own restore declines to take it back (it bails out
            // once the category list has focus). Put it back in the detail
            // pane once the new list has landed.
            val orphanedDetailKey = orphanedSettingsDetailFocus(rows)
            surface?.update(paneState)
            lastSettingsDetailRows = rows
            if (orphanedDetailKey != null && surface != null) {
                restoreOrphanedSettingsDetailFocus(surface, orphanedDetailKey)
            }
            return
        }
        lastSettingsDetailRows = rows
        clearActiveSurface()
        setContentInsets(fullScreen = false)
        activeSurfaceKey = "settings:pane"
        val surface = NativeSettingsSurface(
            activity = activity,
            initialState = paneState,
            onActivate = { key -> handlers[key]?.invoke() },
            onAdjust = { key, direction -> adjustmentHandlers[key]?.invoke(direction) },
            onFocused = { key, view ->
                focusMemory[route.focusMemoryKey] = key
                root.rememberContentFocus(view)
            },
            onRequestOpenNavigation = { root.openNavigation() },
            initialPosition = settingsPosition,
        )
        activeSettings = surface
        contentHost.removeAllViews()
        contentHost.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /**
     * The key of the detail row that held focus before this settings update,
     * if the update itself makes that row unfocusable or removes it. Returns
     * null when focus was already in the category list (an explicit Left
     * move, which must never be undone), when focus was on a tab or custom
     * detail content rather than a detail row, or when the focused row
     * survives the update unchanged.
     */
    private fun orphanedSettingsDetailFocus(newRows: List<NativeRowModel>): String? {
        val focusedKey = contentHost.findFocus()?.tag as? String ?: return null
        if (focusedKey.startsWith("settings:category:")) return null
        if (lastSettingsDetailRows.none { it.key == focusedKey }) return null
        val replacement = newRows.firstOrNull { it.key == focusedKey }
        if (replacement != null && isSettingsDetailFocusable(replacement)) return null
        return focusedKey
    }

    /** Mirrors the detail list's focusability: rows plus readable rows. */
    private fun isSettingsDetailFocusable(row: NativeRowModel): Boolean =
        row.focusable || (row.enabled && row.kind in setOf(
            NativeRowKind.INFORMATION,
            NativeRowKind.VISUAL,
            NativeRowKind.DASHBOARD,
            NativeRowKind.SECTION,
        ))

    /**
     * Returns focus to the detail pane after a settings update orphaned it.
     * Only fires while focus is still sitting on a category row (i.e. the
     * update really did steal it); if the user has since moved focus
     * somewhere sensible, or left this settings page, nothing happens. The
     * delay lets the list's async diff land first, with one retry if the
     * replacement row is not focusable yet.
     */
    private fun restoreOrphanedSettingsDetailFocus(
        surface: NativeSettingsSurface,
        orphanedKey: String,
        attempt: Int = 0,
    ) {
        val expectedRoute = route
        contentHost.postDelayed({
            if (activeSettings !== surface || route != expectedRoute) return@postDelayed
            val focusedKey = contentHost.findFocus()?.tag as? String
            if (focusedKey == null || !focusedKey.startsWith("settings:category:")) return@postDelayed
            val currentRows = lastSettingsDetailRows
            val targetKey = currentRows.firstOrNull { it.key == orphanedKey }
                ?.takeIf(::isSettingsDetailFocusable)?.key
                ?: currentRows.firstOrNull(::isSettingsDetailFocusable)?.key
                ?: return@postDelayed
            val target = contentHost.findViewWithTag<View>(targetKey)
            if (target?.isFocusable == true && target.isEnabled) {
                target.requestFocus()
            } else if (attempt == 0) {
                restoreOrphanedSettingsDetailFocus(surface, orphanedKey, attempt = 1)
            }
        }, if (attempt == 0) 150L else 250L)
    }

    private fun requestRememberedOrFirstFocus(rows: List<NativeRowModel>) {
        val targetKey = focusMemory[route.focusMemoryKey]
            ?.takeIf { remembered -> rows.any { it.key == remembered && it.focusable } }
            ?: rows.firstOrNull { it.focusable }?.key
            ?: return
        currentRecyclerView?.post {
            if (root.navigationOpen) return@post
            val adapter = currentListAdapter ?: return@post
            val position = rows.indexOfFirst { it.key == targetKey }
            if (position >= 0) {
                val visible = currentRecyclerView?.findViewHolderForAdapterPosition(position)?.itemView
                if (visible?.requestFocus() == true) return@post
                currentRecyclerView?.scrollToPosition(position)
                currentRecyclerView?.doOnPreDraw {
                    if (root.navigationOpen) return@doOnPreDraw
                    currentRecyclerView?.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
                        ?: adapter.viewIdForKey(targetKey)?.let { id -> contentHost.findViewById<View>(id)?.requestFocus() }
                }
            }
        }
    }

    private fun clearActiveSurface() {
        activeGuidedSetup?.close()
        activeGuidedSetup = null
        captureSurfacePosition()
        activeHomeAssistantSetup?.close()
        activeHomeAssistantSetup = null
        activeConnections = null
        activeHome?.close()
        activeHome = null
        // Build 46: leaving Home drops the explicit hero camera (Prev/Next
        // while maximised), so the hero resets to the default camera next time.
        viewModel.clearHeroCameraOverride()
        activeSettings = null
        activeAppearance = null
        activeAbout = null
        activeWelcome = null
        activeBrowser = null
        activeMotionSearch?.close()
        activeMotionSearch = null
        activePtz?.close()
        activePtz = null
        activePlayback?.close()
        activePlayback = null
        activeCameraGroup?.close()
        activeCameraGroup = null
        activeMonitor?.close()
        activeMonitor = null
        currentListAdapter = null
        currentRecyclerView = null
        activeSurfaceKey = null
    }

    private fun captureSurfacePosition() {
        activeHome?.let { homeBookmark = it.captureBookmark() }
        activeSettings?.let { settingsPosition = it.capturePosition() }
        activeConnections?.let { connectionsPosition = it.capturePosition() }
        activeAppearance?.let { appearancePosition = it.capturePosition() }
        activeMotionSearch?.let { motionBookmark = it.captureBookmark() }
        activeSurfaceKey?.let { key ->
            activeBrowser?.let { browserBookmarks[key] = it.captureBookmark() }
            currentRecyclerView?.layoutManager?.onSaveInstanceState()?.let { listScrollMemory[key] = it }
        }
    }

    private fun setContentInsets(fullScreen: Boolean) {
        val params = contentHost.layoutParams as FrameLayout.LayoutParams
        params.marginStart = if (fullScreen) 0 else activity.dp(88)
        contentHost.layoutParams = params
        contentHost.setPadding(
            if (fullScreen) 0 else activity.dp(16),
            if (fullScreen) 0 else activity.dp(28),
            if (fullScreen) 0 else activity.dp(36),
            if (fullScreen) 0 else activity.dp(28),
        )
    }

    private fun buildNavigation() {
        NativeDestination.entries.forEach { destination ->
            val item = TextView(activity).apply {
                id = View.generateViewId()
                gravity = Gravity.CENTER
                textSize = 16f
                // Build 40: single-line, clipped — never wrap. At
                // intermediate rail widths during the open/close
                // animation the label briefly wrapped to two lines; now
                // it is cut off at the rail's right edge instead (no
                // ellipsis — the "..." would be a visual artifact while
                // the label fades/grows). The open-state gravity is
                // START (set in updateNavigationAppearance), so the icon
                // stays anchored at the left and the text reveals
                // left-to-right as the rail widens.
                maxLines = 1
                // Build 28: the focused rail item is a white plate, so its
                // label must turn dark with it (stateful colours). The icon
                // tint is re-applied focus-aware in
                // updateNavigationAppearance; this listener forces that
                // refresh whenever focus moves.
                setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
                background = activity.nativeFlatFocusableBackground()
                isFocusable = true
                isClickable = true
                contentDescription = activity.getString(destination.labelRes)
                setCompoundDrawablesRelativeWithIntrinsicBounds(destination.iconRes, 0, 0, 0)
                compoundDrawableTintList = nativeFocusAwareTintList(NativeTheme.palette.glassText)
                compoundDrawablePadding = activity.dp(14)
                setPadding(activity.dp(11), activity.dp(8), activity.dp(11), activity.dp(8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(50)).apply {
                    bottomMargin = activity.dp(6)
                }
                // Build 41: the section bar (this item's background —
                // the white focus plate when focused, the selected fill
                // when selected) is pinned by this MATCH_PARENT layout.
                // The item's left edge is the rail's left edge + the
                // rail's fixed 6dp paddingStart, and the background
                // drawables fill the item bounds with no insets, so the
                // bar's left edge cannot move while the rail width
                // animates — only its width changes, growing/shrinking
                // to the right. The movement previously visible on the
                // row was the icon's 3dp jump at the open/close layout
                // switch (see the padding anchor in
                // updateNavigationAppearance), not the bar.
                onFocusChangeListener = View.OnFocusChangeListener { _, _ ->
                    updateNavigationAppearance(root.navigationOpen, force = true)
                }
                setOnClickListener {
                    root.closeNavigation(restoreContentFocus = true)
                    navigate(destination)
                }
            }
            navViews[destination] = item
            navigationItems.addView(item)
        }
        navViews.values.toList().forEachIndexed { index, view ->
            view.nextFocusUpId = navViews.values.elementAtOrNull(index - 1)?.id ?: view.id
            view.nextFocusDownId = navViews.values.elementAtOrNull(index + 1)?.id ?: view.id
            view.nextFocusRightId = view.id
        }
        val exit = TextView(activity).apply {
            id = View.generateViewId()
            gravity = Gravity.CENTER
            textSize = 16f
            // Build 40: single-line, clipped — same as the nav items
            // above, so "退出 Opah" never wraps at intermediate widths.
            maxLines = 1
            setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
            background = activity.nativeFlatFocusableBackground()
            isFocusable = true
            isClickable = true
            contentDescription = activity.getString(R.string.native_exit_opah)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_chevron_left, 0, 0, 0)
            compoundDrawableTintList = nativeFocusAwareTintList(NativeTheme.palette.glassText)
            compoundDrawablePadding = activity.dp(14)
            setPadding(activity.dp(11), activity.dp(8), activity.dp(11), activity.dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(50)).apply {
                bottomMargin = activity.dp(6)
            }
            onFocusChangeListener = View.OnFocusChangeListener { _, _ ->
                updateNavigationAppearance(root.navigationOpen, force = true)
            }
            setOnClickListener { actions.onExitRequested() }
        }
        val lastNavigation = navViews.values.last()
        lastNavigation.nextFocusDownId = exit.id
        exit.nextFocusUpId = lastNavigation.id
        exit.nextFocusDownId = exit.id
        exit.nextFocusRightId = exit.id
        exit.tag = "native:exit"
        navigationItems.addView(exit)
        navigationRail.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        updateNavigationSelection()
        updateNavigationAppearance(false)
    }

    // Build 39: Opaque glass is the only rail style now (the Dev
    // rail-style picker is gone), so there is no per-style text colour:
    // labels and icons always use palette.glassText (near-white over a
    // wallpaper, palette text when the wallpaper is Off). Focused text
    // is unaffected: the stateful lists still flip to palette.onFocus
    // (dark) on the white focus plate.
    //
    // Whether the opaque-glass rail gets its opacity boost — Light
    // mode with the wallpaper OFF, the case where the rail is hardest
    // to read over the light-grey canvas. The luminance gate is the
    // same one NativeTheme.snapshot() uses for lightCanvas (> 0.5; the
    // light canvas 0xFFECECF0 is 0.84, the dark canvas 0xFF0A0E14 is
    // 0.00; a custom palette resolves the same way from its own
    // background). Takes the wallpaper mode and background as arguments
    // because styleRoot can run while currentState still holds the
    // previous settings — callers pass the fresh values.
    private fun boostRailOpacity(wallpaperMode: WallpaperMode, background: Int): Boolean =
        wallpaperMode == WallpaperMode.OFF &&
            ColorUtils.calculateLuminance(background) > 0.5f

    private fun styleRoot(boostOpacity: Boolean) {
        root.background = activity.nativeCanvasBackground()
        // The rail is palette-independent frosted glass in every appearance
        // mode: the light palette's white panel made the whole left bar white
        // in build 24. Its labels and icons use palette.glassText
        // (near-white over a wallpaper, palette text when the wallpaper is
        // Off; the glass tokens are resolved in NativeTheme.snapshot).
        // Build 40: the rail background is conditional — the opaque bar
        // ONLY in Light mode with the wallpaper OFF (see
        // nativeRailBackground and boostRailOpacity); with a wallpaper
        // ON, or in Dark mode, it is the transparent liquid glass. The
        // rail is ALWAYS lifted 8dp so it casts the soft drop shadow
        // from mockup C in the opaque case.
        navigationRail.background = activity.nativeRailBackground(boostOpacity)
        navigationRail.elevation = activity.dp(8).toFloat()
        navigationAppearanceKey = null
        applyWallpaperMode(currentState.settings.wallpaperMode)
        navViews.values.forEach { view ->
            // Stateful colours: the label flips to dark on the white focus
            // plate and back on the frosted rail.
            view.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
            // Build 39: the item background is transparent at rest, so no
            // glass pill shows on any row over the milky rail (transparent
            // for every style while the Light + wallpaper-OFF opacity
            // boost is active, too — the glassFill rest would pill on the
            // near-white boosted rail).
            view.background = activity.nativeRailItemFocusableBackground(boostOpacity)
        }
        navigationItems.findViewWithTag<TextView>("native:exit")?.let { exit ->
            exit.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
            exit.background = activity.nativeRailItemFocusableBackground(boostOpacity)
        }
    }

    /**
     * Drives the wallpaper layer from settings. OFF hides both the image and
     * its dim, so the opaque canvas gradient underneath is the whole
     * background again — exactly the pre-wallpaper look. Any other mode shows
     * the matching bundled drawable with the dim over it.
     *
     * Build 36: the dim is theme-aware, so Light and Dark look different
     * over the same wallpaper (previously the dim and every glass fill
     * were palette-independent, so the theme did nothing with a wallpaper
     * on). Light keeps the aerial dim from native_wallpaper_dim.xml
     * (vertical 12% → 4% → 50% black, left edge 20% black). Dark uses a
     * stronger programmatic dim with the same shape (vertical 25% → 15%
     * → 70% black, left edge 35% black), so the picture reads darker
     * behind the dark glass (palette.glassFill / glassFillStrong, also
     * theme-aware in NativeTheme.snapshot). Idempotent: render() calls
     * this on every state update, but nothing is touched unless the mode
     * or the dim variant actually changed — the variant is tracked
     * separately because a theme switch leaves the mode unchanged.
     */
    private fun applyWallpaperMode(mode: WallpaperMode) {
        // NativeTheme.palette is already updated by render() (NativeTheme
        // .update runs before styleRoot()/applyWallpaperMode), so the
        // background luminance reflects the current theme here.
        val dimDark = ColorUtils.calculateLuminance(NativeTheme.palette.background) < 0.5f
        if (appliedWallpaperMode == mode && appliedWallpaperDimDark == dimDark) return
        appliedWallpaperMode = mode
        appliedWallpaperDimDark = dimDark
        if (mode == WallpaperMode.OFF) {
            wallpaperView.visibility = View.GONE
            wallpaperDimView.visibility = View.GONE
        } else {
            wallpaperView.setImageResource(
                when (mode) {
                    WallpaperMode.CINEMATIC -> R.drawable.app_wallpaper
                    WallpaperMode.MOONLIT -> R.drawable.app_wallpaper_moonlit
                    WallpaperMode.DUSK -> R.drawable.app_wallpaper_dusk
                    WallpaperMode.AERIAL_HILLS_DAWN -> R.drawable.app_wallpaper_aerial_hills_dawn
                    WallpaperMode.AERIAL_HILLS_DUSK -> R.drawable.app_wallpaper_aerial_hills_dusk
                    WallpaperMode.AERIAL_HILLS_MIST -> R.drawable.app_wallpaper_aerial_hills_mist
                    WallpaperMode.AERIAL_HILLS_NIGHT -> R.drawable.app_wallpaper_aerial_hills_night
                    WallpaperMode.AERIAL_DUNES_GOLD -> R.drawable.app_wallpaper_aerial_dunes_gold
                    WallpaperMode.AERIAL_DUNES_MOON -> R.drawable.app_wallpaper_aerial_dunes_moon
                    WallpaperMode.AERIAL_SEA_SUNSET -> R.drawable.app_wallpaper_aerial_sea_sunset
                    WallpaperMode.AERIAL_SEA_CLEAR -> R.drawable.app_wallpaper_aerial_sea_clear
                    WallpaperMode.AERIAL_WAVES_BLUE -> R.drawable.app_wallpaper_aerial_waves_blue
                    WallpaperMode.AERIAL_WAVES_CORAL -> R.drawable.app_wallpaper_aerial_waves_coral
                    WallpaperMode.AERIAL_WAVES_VIOLET -> R.drawable.app_wallpaper_aerial_waves_violet
                    WallpaperMode.AERIAL_GLOW_PINK -> R.drawable.app_wallpaper_aerial_glow_pink
                    WallpaperMode.AERIAL_AURORA -> R.drawable.app_wallpaper_aerial_aurora
                    WallpaperMode.AERIAL_GLOW_LIME -> R.drawable.app_wallpaper_aerial_glow_lime
                    WallpaperMode.OFF -> R.drawable.app_wallpaper
                },
            )
            wallpaperDimView.background = if (!dimDark) {
                activity.getDrawable(R.drawable.native_wallpaper_dim)
            } else {
                LayerDrawable(
                    arrayOf(
                        GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            intArrayOf(0x40000000, 0x26000000, 0xB3000000.toInt()),
                        ),
                        GradientDrawable(
                            GradientDrawable.Orientation.LEFT_RIGHT,
                            intArrayOf(0x59000000, 0x00000000, 0x00000000),
                        ),
                    ),
                )
            }
            wallpaperView.visibility = View.VISIBLE
            wallpaperDimView.visibility = View.VISIBLE
        }
    }

    private fun navigate(destination: NativeDestination) {
        destinationLocations[route.destination] = currentLocation()
        applyLocation(destinationLocations[destination] ?: NativeLocation(NativeRoute(destination)))
        if (destination == NativeDestination.ACTIVITY) viewModel.loadReview()
        if (destination == NativeDestination.CLIPS) viewModel.loadExports()
        if (currentState.tvAlertPrivacyGateOpen) {
            viewModel.cancelTvAlertPrivacyGate()
            return
        }
        render(currentState)
    }

    private fun openSettingsPage(page: SettingsPage) {
        if (page == SettingsPage.CONNECTION) {
            openConnections(NativeConnectionPage.FRIGATE)
            return
        }
        route = NativeRoute(NativeDestination.SETTINGS, page)
        render(currentState)
    }

    /** Close the current playback. A review opened from the live event rail
     *  returns to that camera's live stream instead of home — the user was
     *  watching live when they tapped the event. Any other playback (live
     *  itself, or a review opened from Activity/home) closes to home. */
    private fun closePlaybackOrReturnToLive() {
        val request = currentState.playback
        val cameraName = request?.returnToLiveCameraName
        if (request?.kind == app.opah.tv.playback.PlaybackKind.RECORDED && cameraName != null) {
            val camera = viewModel.state.value.snapshot?.cameras?.firstOrNull { it.name == cameraName }
            if (camera != null) {
                viewModel.playAutomatic(camera)
                return
            }
        }
        viewModel.closePlayback()
    }

    private fun handleBack() {
        when {
            root.navigationOpen -> root.closeNavigation()
            currentState.tvAlertPrivacyGateOpen -> viewModel.cancelTvAlertPrivacyGate()
            currentState.playback != null -> if (activePlayback?.dismissPlaybackOsd() != true) closePlaybackOrReturnToLive()
            currentState.monitorMode != null -> if (activeMonitor?.dismissPlaybackOsd() != true) viewModel.closeMonitorMode()
            currentState.cameraGroupView != null -> if (activeCameraGroup?.dismissPlaybackOsd() != true) viewModel.closeCameraGroup()
            currentState.ptz.cameraName != null -> viewModel.closePtzControls()
            activeHomeAssistantSetup?.handleBack() == true -> Unit
            activeGuidedSetup?.handleBack() == true -> Unit
            else -> {
                val previous = navigationHistory.back()
                if (previous != null) {
                    applyLocation(previous)
                    render(currentState)
                } else if (route != NativeRoute()) {
                    route = NativeRoute()
                    navigationHistory.reset(currentLocation())
                    render(currentState)
                } else {
                    actions.onExitRequested()
                }
            }
        }
    }

    private fun updateNavigationSelection() {
        navViews.forEach { (destination, view) -> view.isSelected = destination == route.destination }
        root.setSelectedNavigationView(navViews[route.destination])
    }

    /**
     * Build 39 (issue 3): start of a rail close — the collapsed layout
     * is deferred until the collapse-finished callback, but the labels
     * must not sit at full opacity on the narrowing rail. Fade only the
     * label text-colour alpha 255 -> 0 over the close-animation
     * duration (RAIL_ANIMATION_DURATION_MS, the same duration the
     * width animator uses). The colour is set directly via setTextColor,
     * so the compound-drawable icon is unaffected by the text-colour
     * alpha — icons stay full-opacity and left-aligned next to the
     * fading labels. At the end the collapse callback calls
     * updateNavigationAppearance(false), which sets text "" and restores
     * the layout (and the stateful colours). In reduced motion the
     * collapse callback fires immediately from animateRailExit, so the
     * flag is set here and cleared there with no visible fade.
     */
    private fun startRailLabelFade() {
        railLabelFadeAnimator?.cancel()
        railLabelFadeAnimator = null
        railCloseAnimating = true
        if (NativeTheme.reducedMotion) return
        val baseTextColor = NativeTheme.palette.glassText and 0x00FFFFFF
        railLabelFadeAnimator = ValueAnimator.ofInt(255, 0).apply {
            duration = RAIL_ANIMATION_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val alpha = animator.animatedValue as Int
                val faded = baseTextColor or (alpha shl 24)
                navViews.values.forEach { it.setTextColor(faded) }
                navigationItems.findViewWithTag<TextView>("native:exit")?.setTextColor(faded)
            }
            start()
        }
    }

    private fun updateNavigationAppearance(open: Boolean, force: Boolean = false) {
        // Build 39: while a close animation is running, a render must
        // NOT collapse the layout early — navigationOpen is already
        // false, so without this guard a render mid-animation would set
        // text "" and centre the icons while the rail is still wide.
        // The collapsed layout is applied by the collapse-finished
        // callback instead (see railCloseAnimating).
        if (!open && railCloseAnimating) return
        val activityCount = currentState.review.counts.unreviewedAlerts
        val activityChecking = currentState.review.countsLoading && !currentState.review.loadedOnce
        val camerasReady = currentState.activeProfile != null && currentState.snapshot != null
        val appearanceKey = "$open:$camerasReady:$activityCount:$activityChecking:${currentState.appUpdate.updateAvailable}:${NativeTheme.palette.hashCode()}"
        if (!force && navigationAppearanceKey == appearanceKey) return
        navigationAppearanceKey = appearanceKey
        val countLabel = when {
            activityChecking -> "…"
            activityCount > 99 -> "99+"
            activityCount > 0 -> activityCount.toString()
            else -> ""
        }
        navViews.forEach { (destination, view) ->
            view.isEnabled = camerasReady || destination in setOf(NativeDestination.CONNECTIONS, NativeDestination.SETTINGS)
            view.alpha = if (view.isEnabled) 1f else 0.45f
            view.text = if (open) activity.getString(destination.labelRes) else ""
            view.gravity = if (open) Gravity.CENTER_VERTICAL or Gravity.START else Gravity.CENTER
            // Build 28: the focused rail item is a white plate, so its icon
            // must turn dark with it — in both rail states. The open-state
            // icon is a compound drawable and the closed-state icon is the
            // foreground, so both are re-tinted here from hasFocus(); the
            // label flips via its stateful colours, and the focus listener
            // in buildNavigation forces this refresh on focus change.
            val iconTint = if (view.hasFocus()) NativeTheme.palette.onFocus else NativeTheme.palette.glassText
            // Build 30: set the label colour directly too, like the icon
            // tint — the stateful colours alone proved unreliable on the
            // settings rows (build-29 caveat), and a white label on the
            // white focus plate would be invisible.
            view.setTextColor(iconTint)
            val icon = activity.nativeNavigationIcon(
                iconRes = destination.iconRes,
                badgeText = countLabel.takeIf { destination == NativeDestination.ACTIVITY }.orEmpty(),
                centerDot = destination == NativeDestination.SETTINGS && currentState.appUpdate.updateAvailable,
                tint = iconTint,
            )
            if (open) {
                view.foreground = null
                view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
            } else {
                // Foreground positioning is independent of TextView font metrics, so
                // the icon sits in the exact center of its selection outline.
                view.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
                view.foregroundGravity = Gravity.CENTER
                view.foreground = icon
            }
            // Build 39 (issue 1): refresh the compound-drawable tint
            // list with the CURRENT tint. buildNavigation() captures the
            // tint list at build time — before the first
            // NativeTheme.update, so while the palette is still the dark
            // default (near-white glassText) — and it is never refreshed
            // afterwards, so a stale near-white list would re-tint the
            // freshly built dark icon drawable back to near-white on the
            // near-white rail. The focused state still flips to onFocus
            // (iconTint already equals onFocus when focused).
            view.compoundDrawableTintList = nativeFocusAwareTintList(iconTint)
            view.compoundDrawablePadding = activity.dp(if (open) 12 else 0)
            // Build 41 (issue 1): anchor the icon at the closed-rail
            // centre so it never moves during the open/close animation.
            // Closed, the icon is a foreground centred in the 56dp rail
            // (centre 28dp from the rail's left edge). Open, it is a
            // compound drawable whose left edge is the TextView's
            // paddingStart, and the TextView starts 6dp inside the rail
            // (the rail's paddingStart). So paddingStart must be
            // 28dp - iconWidth/2 - 6dp for the centres to coincide
            // (10dp for the 24dp icons); the label then starts at
            // paddingStart + iconWidth + compoundDrawablePadding. The
            // closed-state padding is untouched — the closed icon is a
            // centred foreground and ignores padding.
            val iconWidth = icon.intrinsicWidth.takeIf { it > 0 } ?: activity.dp(24)
            val openPaddingStart = (activity.dp(28) - iconWidth / 2 - activity.dp(6)).coerceAtLeast(0)
            view.setPadding(
                if (open) openPaddingStart else activity.dp(5),
                activity.dp(8),
                activity.dp(if (open) 13 else 5),
                activity.dp(8),
            )
            view.contentDescription = when {
                destination == NativeDestination.ACTIVITY && activityChecking -> activity.getString(R.string.native_activity_checking_for_new_alerts)
                destination == NativeDestination.ACTIVITY && activityCount > 0 ->
                    activity.getString(R.string.native_activity_new, activityCount, if (activityCount == 1) activity.getString(R.string.native_alert) else activity.getString(R.string.native_alerts_2))
                destination == NativeDestination.SETTINGS && currentState.appUpdate.updateAvailable ->
                    activity.getString(R.string.native_settings_update_available)
                else -> activity.getString(destination.labelRes)
            }
        }
        navigationItems.findViewWithTag<TextView>("native:exit")?.let { exit ->
            exit.text = if (open) activity.getString(R.string.native_exit_opah) else ""
            exit.gravity = if (open) Gravity.CENTER_VERTICAL or Gravity.START else Gravity.CENTER
            // Same focus-aware icon tint as the rail items above, and the
            // same direct label colour (build 30).
            val exitIconTint = if (exit.hasFocus()) NativeTheme.palette.onFocus else NativeTheme.palette.glassText
            exit.setTextColor(exitIconTint)
            val exitIcon = activity.nativeNavigationIcon(
                R.drawable.ic_chevron_left,
                tint = exitIconTint,
            )
            if (open) {
                exit.foreground = null
                exit.setCompoundDrawablesRelativeWithIntrinsicBounds(exitIcon, null, null, null)
            } else {
                exit.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
                exit.foregroundGravity = Gravity.CENTER
                exit.foreground = exitIcon
            }
            // Build 39 (issue 1): same tint-list refresh as the rail
            // items above — the build-time list would otherwise stay
            // near-white on the near-white rail.
            exit.compoundDrawableTintList = nativeFocusAwareTintList(exitIconTint)
            exit.compoundDrawablePadding = activity.dp(if (open) 12 else 0)
            // Build 41 (issue 1): same icon anchor as the rail items
            // above — the chevron's centre stays at 28dp from the rail's
            // left edge in both states.
            val exitIconWidth = exitIcon.intrinsicWidth.takeIf { it > 0 } ?: activity.dp(24)
            val exitOpenPaddingStart = (activity.dp(28) - exitIconWidth / 2 - activity.dp(6)).coerceAtLeast(0)
            exit.setPadding(
                if (open) exitOpenPaddingStart else activity.dp(5),
                activity.dp(8),
                activity.dp(if (open) 13 else 5),
                activity.dp(8),
            )
        }
    }

    private fun setNavigationVisible(visible: Boolean) {
        navigationRail.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible && root.navigationOpen) root.closeNavigation(restoreContentFocus = false)
    }

    private fun reviewRow(
        prefix: String,
        item: ReviewItem,
        state: Phase0UiState,
        visibleItemIds: List<String>,
    ): NativeRowModel {
        val objectLabel = (item.objects + item.audio).distinct().take(3)
            .joinToString(", ") { it.replace('_', ' ').replaceFirstChar(Char::uppercase) }
            .ifBlank { activity.getString(R.string.native_camera_activity) }
        val relative = DateUtils.getRelativeTimeSpanString(
            (item.startTime * 1_000.0).toLong(),
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        ).toString()
        return action(
            "$prefix:${item.id}",
            cameraDisplayName(item.camera, state),
            "$objectLabel • $relative${if (item.hasBeenReviewed) " • " + activity.getString(R.string.native_reviewed) else ""}",
            if (item.recordingAvailable == false) activity.getString(R.string.native_details) else activity.getString(R.string.native_play),
            thumbnail = NativeThumbnailRequest(NativeThumbnailKind.REVIEW, item.id),
        ) {
            if (item.recordingAvailable == false) {
                viewModel.selectReviewItem(item)
            } else {
                viewModel.playReview(item, visibleActivityItemIds = visibleItemIds)
            }
        }
    }

    private fun cameraDisplayName(cameraName: String, state: Phase0UiState): String =
        state.snapshot?.authorizedCameraNames?.get(cameraName)
            ?: state.snapshot?.cameras?.firstOrNull { it.name == cameraName }?.displayName
            ?: cameraName.replace('_', ' ').replaceFirstChar(Char::uppercase)

    private fun settingsPageValue(page: SettingsPage, state: Phase0UiState): String = when (page) {
        SettingsPage.UPDATE -> if (state.appUpdate.updateAvailable) activity.getString(R.string.native_update_ready) else displayedVersionName()
        SettingsPage.APPEARANCE -> when (state.settings.appearanceMode) {
            AppearanceMode.SYSTEM -> activity.getString(R.string.native_appearance_mode_system)
            AppearanceMode.DARK -> activity.getString(R.string.native_appearance_mode_dark)
            AppearanceMode.LIGHT -> activity.getString(R.string.native_appearance_mode_light)
            AppearanceMode.CUSTOM -> activity.getString(R.string.native_custom)
        }
        SettingsPage.LANGUAGE -> when (state.settings.languagePreference) {
            LanguagePreference.SYSTEM -> activity.getString(R.string.native_language_system)
            LanguagePreference.ENGLISH -> activity.getString(R.string.native_language_english)
            LanguagePreference.CHINESE -> activity.getString(R.string.native_language_chinese)
        }
        SettingsPage.PLAYBACK -> when (state.settings.streamPreference) {
            StreamPreference.AUTOMATIC -> activity.getString(R.string.home_stream_automatic)
            StreamPreference.MAIN -> activity.getString(R.string.home_stream_main)
            StreamPreference.LOW_BANDWIDTH -> activity.getString(R.string.home_stream_low_bandwidth)
        }
        SettingsPage.TV_ALERTS -> if (state.tvAlerts.enabled) activity.getString(R.string.native_state_on) else activity.getString(R.string.native_state_off)
        SettingsPage.PRIVACY -> if (state.privacy.pinConfigured) activity.getString(R.string.native_pin_set) else activity.getString(R.string.native_no_pin)
        SettingsPage.STARTUP -> startupTargetLabel(activity, state.settings.startupTarget, state.settings)
        SettingsPage.CONNECTION -> state.activeProfile?.username.orEmpty()
        SettingsPage.SYSTEM -> state.snapshot?.frigateVersion.orEmpty()
        SettingsPage.ADVANCED -> state.device?.model.orEmpty()
        SettingsPage.ABOUT -> displayedVersionName()
        // DEV-ONLY DEBUG SECTION — gated by DEV_SECTION_ENABLED; only
        // reachable when the flag is true (DEV is not in
        // SETTINGS_PAGE_ORDER otherwise).
        SettingsPage.DEV -> if (state.settings.devBlurredScrimEnabled) activity.getString(R.string.native_state_on) else activity.getString(R.string.native_state_off)
        SettingsPage.MAIN,
        SettingsPage.PLAYBACK_TEST,
        SettingsPage.CAMERA_DIAGNOSTICS,
        -> ""
    }

    private fun displayedVersionName(): String =
        if (BuildConfig.DOCUMENTATION_MODE) BuildConfig.VERSION_NAME.removeSuffix("-documentation")
        else BuildConfig.VERSION_NAME

    /** Installed version with its release (build) date, e.g. "0.7.5 (build 30) • Released 2026-11-28". */
    private fun installedVersionDetail(): String =
        if (BuildConfig.GITHUB_RUN_NUMBER > 0) {
            activity.getString(
                R.string.native_update_installed_detail_build,
                displayedVersionName(),
                BuildConfig.GITHUB_RUN_NUMBER,
                BuildConfig.BUILD_DATE,
            )
        } else {
            activity.getString(
                R.string.native_update_installed_detail,
                displayedVersionName(),
                BuildConfig.BUILD_DATE,
            )
        }

    private fun ensurePlaybackCompatibilityChoicesLoaded(state: Phase0UiState) {
        val profile = state.activeProfile ?: return
        val device = state.device ?: return
        val loadKey = "${profile.apiBaseUrl}|${profile.username}|${device.manufacturer}|${device.model}|${device.device}"
        if (playbackCompatibilityLoadKey == loadKey) return
        playbackCompatibilityLoadKey = loadKey
        viewModel.loadCameraPlaybackCompatibilityChoices()
    }

    private fun startupChoice(key: String, title: String, target: StartupTarget, state: Phase0UiState): NativeRowModel {
        val selected = state.settings.startupTarget == target
        return choice(key, title, selected = selected) {
            viewModel.updateStartupTarget(target)
        }
    }

    private fun showCreatePinFlow() {
        showPinDialog(activity.getString(R.string.native_create_a_pin)) { first ->
            showPinDialog(activity.getString(R.string.native_enter_the_pin_again)) { confirmation ->
                viewModel.setupLocalPin(first, confirmation, emptySet())
            }
        }
    }

    private fun showPinDialog(
        title: String,
        onCancelled: () -> Unit = {},
        onComplete: (CharArray) -> Unit,
    ) {
        val pinContainer = (activity.application as app.opah.tv.OpahApplication).container
        var protecting = false
        val dialog = createDialog(onDismiss = {
            if (protecting) { protecting = false; pinContainer.onProtectedPinPromptStopped() }
        })
        val entered = StringBuilder()
        val value = TextView(activity).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(NativeTheme.palette.text)
            setPadding(0, activity.dp(6), 0, activity.dp(8))
        }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(20), activity.dp(16), activity.dp(20), activity.dp(16))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                text = title
                textSize = 21f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
                gravity = Gravity.CENTER
            })
            addView(TextView(activity).apply {
                setText(R.string.native_pin_length_help)
                textSize = 13f
                setTextColor(NativeTheme.palette.secondaryText)
                gravity = Gravity.CENTER
                setPadding(0, activity.dp(2), 0, 0)
            })
            addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val grid = android.widget.GridLayout(activity).apply {
            columnCount = 3
            alignmentMode = android.widget.GridLayout.ALIGN_BOUNDS
        }
        var deleteButton: TextView? = null
        var doneButton: TextView? = null
        fun updateValue() {
            value.text = buildString {
                repeat(entered.length) { append("● ") }
                repeat((4 - entered.length).coerceAtLeast(0)) { append("○ ") }
            }.trim()
            deleteButton?.let { button ->
                button.isEnabled = entered.isNotEmpty()
                button.alpha = if (button.isEnabled) 1f else 0.42f
            }
            doneButton?.let { button ->
                button.isEnabled = entered.length in 4..8
                button.alpha = if (button.isEnabled) 1f else 0.42f
            }
        }
        (listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", activity.getString(R.string.ha_action_delete), "0", activity.getString(R.string.native_done))).forEach { label ->
            val button = dialogButton(label) {
                when (label) {
                    activity.getString(R.string.ha_action_delete) -> if (entered.isNotEmpty()) entered.deleteCharAt(entered.lastIndex)
                    activity.getString(R.string.native_done) -> if (entered.length in 4..8) {
                        val result = entered.toString().toCharArray()
                        entered.clear()
                        dialog.dismiss()
                        onComplete(result)
                    }
                    else -> if (entered.length < 8) entered.append(label)
                }
                updateValue()
            }
            if (label == activity.getString(R.string.ha_action_delete)) deleteButton = button
            if (label == activity.getString(R.string.native_done)) doneButton = button
            grid.addView(button, android.widget.GridLayout.LayoutParams().apply {
                width = activity.dp(86)
                height = activity.dp(44)
                setMargins(activity.dp(2), activity.dp(2), activity.dp(2), activity.dp(2))
            })
        }
        updateValue()
        column.addView(grid)
        dialog.setContentView(column)
        dialog.window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.setOnShowListener {
            dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            grid.getChildAt(0)?.requestFocus()
        }
        dialog.setOnCancelListener { onCancelled() }
        pinContainer.onProtectedPinPromptStarted()
        protecting = true
        dialog.show()
    }

    private fun showCompatibilityModeDialog(camera: Camera) {
        val options = listOf(
            PlaybackCompatibilityTestMode.AUTOMATIC to (activity.getString(R.string.native_automatic) to activity.getString(R.string.native_recommended_tries_safe_choices_and_saves_the_fir)),
            PlaybackCompatibilityTestMode.STANDARD_CONNECTION to (activity.getString(R.string.native_standard_connection) to activity.getString(R.string.native_udp_transport_video_and_sound_automatic_decoder)),
            PlaybackCompatibilityTestMode.RELIABLE_CONNECTION to (activity.getString(R.string.native_reliable_connection) to activity.getString(R.string.native_tcp_transport_video_and_sound_automatic_decoder)),
            PlaybackCompatibilityTestMode.VIDEO_ONLY to (activity.getString(R.string.native_video_only) to activity.getString(R.string.native_no_audio_pipeline_current_transport_preference)),
            PlaybackCompatibilityTestMode.RELIABLE_VIDEO_ONLY to (activity.getString(R.string.native_reliable_video_only) to activity.getString(R.string.native_tcp_transport_no_audio_pipeline)),
        )
        showChoiceDialog(
            title = activity.getString(R.string.native_check_2, camera.displayName),
            explanation = activity.getString(R.string.native_the_player_closes_automatically_after_opah_verif),
            choices = options.map { (mode, pair) -> Triple(mode.name, pair.first, pair.second) },
        ) { value -> viewModel.testCameraPlayback(camera.name, PlaybackCompatibilityTestMode.valueOf(value)) }
    }

    private fun showScheduleDialog(start: Int, end: Int) {
        showTimeDialog(activity.getString(R.string.native_alert_start_time), start) { selectedStart ->
            showTimeDialog(activity.getString(R.string.native_alert_end_time), end) { selectedEnd ->
                if (selectedStart == selectedEnd) {
                    showChoiceDialog(
                        activity.getString(R.string.native_choose_different_times),
                        activity.getString(R.string.native_the_start_and_end_time_cannot_be_the_same),
                        listOf(Triple("again", activity.getString(R.string.native_choose_again), activity.getString(R.string.native_return_to_the_time_picker))),
                    ) { showScheduleDialog(selectedStart, selectedEnd) }
                } else {
                    viewModel.setTvAlertScheduleWindow(selectedStart, selectedEnd)
                }
            }
        }
    }

    private fun showTimeDialog(title: String, current: Int, onComplete: (Int) -> Unit) {
        val normalized = current.coerceIn(0, 1439)
        var hour = when (val hour24 = normalized / 60) {
            0, 12 -> 12
            else -> hour24 % 12
        }
        var minute = normalized % 60
        var afternoon = normalized / 60 >= 12
        val dialog = createDialog()
        val selectedTime = TextView(activity).apply {
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(NativeTheme.palette.text)
            setPadding(0, activity.dp(8), 0, activity.dp(10))
        }
        val adjustmentRows = mutableListOf<TextView>()
        fun refresh() {
            selectedTime.text = activity.getString(
                R.string.native_time_picker_selected_time,
                hour,
                minute,
                activity.getString(if (afternoon) R.string.native_time_pm else R.string.native_time_am),
            )
            adjustmentRows.getOrNull(0)?.text = activity.getString(R.string.native_time_picker_hour, hour)
            adjustmentRows.getOrNull(1)?.text = activity.getString(R.string.native_time_picker_minute, minute)
            adjustmentRows.getOrNull(2)?.text = activity.getString(
                R.string.native_time_picker_time_of_day,
                activity.getString(if (afternoon) R.string.native_time_pm else R.string.native_time_am),
            )
        }
        fun adjustmentRow(
            accessibilityLabel: String,
            decrease: () -> Unit,
            increase: () -> Unit,
        ): TextView = TextView(activity).apply {
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            // Build 28: a focused row is a white plate, so its label must
            // turn dark with it (stateful colours).
            setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.text))
            background = activity.nativeFlatFocusableBackground()
            isFocusable = true
            isClickable = true
            setPadding(activity.dp(12), activity.dp(6), activity.dp(12), activity.dp(6))
            contentDescription = activity.getString(R.string.native_press_left_to_decrease_right_or_select_to_increa, accessibilityLabel)
            setOnClickListener { increase(); refresh() }
            setOnKeyListener { _, keyCode, event ->
                if (event.action != android.view.KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                when (keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                        decrease()
                        refresh()
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        increase()
                        refresh()
                        true
                    }
                    else -> false
                }
            }
        }
        adjustmentRows += adjustmentRow(
            accessibilityLabel = activity.getString(R.string.native_hour),
            decrease = { hour = if (hour == 1) 12 else hour - 1 },
            increase = { hour = if (hour == 12) 1 else hour + 1 },
        )
        adjustmentRows += adjustmentRow(
            accessibilityLabel = activity.getString(R.string.native_minute),
            decrease = { minute = if (minute == 0) 59 else minute - 1 },
            increase = { minute = if (minute == 59) 0 else minute + 1 },
        )
        adjustmentRows += adjustmentRow(
            accessibilityLabel = activity.getString(R.string.native_am_or_pm),
            decrease = { afternoon = !afternoon },
            increase = { afternoon = !afternoon },
        )
        refresh()
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                text = title
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
            })
            addView(TextView(activity).apply {
                setText(R.string.native_time_picker_help)
                textSize = 14f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(0, activity.dp(4), 0, 0)
            })
            addView(selectedTime, LinearLayout.LayoutParams(activity.dp(520), ViewGroup.LayoutParams.WRAP_CONTENT))
            adjustmentRows.forEach { row ->
                addView(
                    row,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(44)).apply {
                        topMargin = activity.dp(1)
                    },
                )
            }
            addView(
                LinearLayout(activity).apply {
                    gravity = Gravity.END
                    addView(dialogButton(activity.getString(R.string.ha_action_cancel)) { dialog.dismiss() })
                    addView(dialogButton(activity.getString(R.string.native_save_time)) {
                        val hour24 = when {
                            afternoon && hour != 12 -> hour + 12
                            !afternoon && hour == 12 -> 0
                            else -> hour
                        }
                        dialog.dismiss()
                        onComplete(hour24 * 60 + minute)
                    })
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(58)).apply {
                    topMargin = activity.dp(10)
                },
            )
        }
        dialog.setContentView(column)
        dialog.window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        dialog.setOnShowListener {
            dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            adjustmentRows.first().requestFocus()
        }
        dialog.show()
    }

    private fun showChoiceDialog(
        title: String,
        explanation: String,
        choices: List<Triple<String, String, String>>,
        onComplete: (String) -> Unit,
    ) {
        val dialog = createDialog()
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                text = title
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
            })
            addView(TextView(activity).apply {
                text = explanation
                textSize = 14f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(0, activity.dp(4), 0, activity.dp(10))
            })
        }
        val recycler = RecyclerView(activity).apply {
            layoutManager = NativeLinearLayoutManager(activity)
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val choiceHandlers = choices.associate { choice -> "choice:${choice.first}" to {
            dialog.dismiss()
            onComplete(choice.first)
        } }
        val adapter = NativeListAdapter(
            onActivate = { key -> choiceHandlers[key]?.invoke() },
            onFocused = { _, _ -> Unit },
        )
        recycler.addNativeFlatDividers()
        recycler.adapter = adapter
        adapter.submitList(choices.map { choice -> actionModel("choice:${choice.first}", choice.second, choice.third) }) {
            recycler.post { recycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
        }
        container.addView(
            recycler,
            LinearLayout.LayoutParams(
                activity.dp(650),
                activity.dp(nativeDialogListHeightDp(choices.size)),
            ),
        )
        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showReadingDialog(title: String, description: String, value: String) {
        val dialog = createDialog()
        val body = buildList {
            value.takeIf(String::isNotBlank)?.let(::add)
            description.takeIf(String::isNotBlank)?.let(::add)
        }.joinToString("\n\n").ifBlank { title }
        val scroll = ScrollView(activity).apply {
            isFocusable = true
            isClickable = true
            isFillViewport = true
            background = activity.nativeFlatReadingBackground()
            setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12))
            contentDescription = activity.getString(R.string.native_use_up_and_down_to_read, title, body)
            addView(
                TextView(activity).apply {
                    text = body
                    textSize = 16f
                    setTextColor(NativeTheme.palette.text)
                    setLineSpacing(activity.dp(3).toFloat(), 1f)
                },
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            setOnKeyListener { _, keyCode, event ->
                if (event.action != android.view.KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                val step = activity.dp(210)
                when (keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> if (canScrollVertically(1)) {
                        smoothScrollBy(0, step)
                        true
                    } else {
                        false
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> if (canScrollVertically(-1)) {
                        smoothScrollBy(0, -step)
                        true
                    } else {
                        false
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER,
                    -> {
                        if (canScrollVertically(1)) smoothScrollBy(0, step) else smoothScrollTo(0, 0)
                        true
                    }
                    else -> false
                }
            }
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                text = title
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
            })
            addView(TextView(activity).apply {
                setText(R.string.native_reading_help)
                textSize = 13f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(0, activity.dp(4), 0, activity.dp(10))
            })
            addView(
                scroll,
                LinearLayout.LayoutParams(
                    activity.dp(720),
                    activity.dp(nativeReadingDialogHeightDp(body.length)),
                ),
            )
            addView(
                LinearLayout(activity).apply {
                    gravity = Gravity.END
                    addView(dialogButton(activity.getString(R.string.native_close)) { dialog.dismiss() })
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = activity.dp(12) },
            )
        }
        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        dialog.setOnShowListener {
            dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            scroll.requestFocus()
        }
        dialog.show()
    }

    private fun showTextEntryDialog(
        title: String,
        explanation: String,
        initial: String,
        multiline: Boolean = false,
        onComplete: (String) -> Unit,
    ) {
        val dialog = createDialog()
        val input = EditText(activity).apply {
            setText(initial)
            setSelection(text.length)
            hint = title
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
            setTextColor(NativeTheme.palette.text)
            setHintTextColor(NativeTheme.palette.secondaryText)
            setSingleLine(!multiline)
            maxLines = if (multiline) 3 else 1
            gravity = if (multiline) Gravity.TOP or Gravity.START else Gravity.CENTER_VERTICAL
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            background = activity.nativeFlatFieldBackground()
            setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(8))
        }
        val complete = {
            val value = input.text.toString().trim()
            dialog.dismiss()
            onComplete(value)
        }
        input.setOnEditorActionListener { _, actionId, event ->
            val submitted = actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                    event.action == android.view.KeyEvent.ACTION_UP)
            if (submitted) complete()
            submitted
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                text = title
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
            })
            addView(TextView(activity).apply {
                text = explanation
                textSize = 14f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(0, activity.dp(4), 0, activity.dp(12))
            })
            addView(
                input,
                LinearLayout.LayoutParams(
                    activity.dp(650),
                    activity.dp(if (multiline) 112 else 50),
                ),
            )
            addView(
                LinearLayout(activity).apply {
                    gravity = Gravity.END
                    addView(dialogButton(activity.getString(R.string.ha_action_cancel)) { dialog.dismiss() })
                    addView(dialogButton(activity.getString(R.string.native_continue)) {
                        complete()
                    })
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = activity.dp(14) },
            )
        }
        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        prepareDialogKeyboard(dialog, input)
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        requestDialogKeyboard(dialog, input)
    }

    private fun showConnectionDialog(
        initialUrl: String,
        initialUsername: String,
        initialRtspHost: String,
        initialRtspPort: String,
    ) {
        var submission: ConnectionFormSubmission? = null
        var clearPassword: (() -> Unit)? = null
        val dialog = createDialog {
            submission?.close()
            clearPassword?.invoke()
        }
        // Fork change (2026-11-26): "anonymous" is the stored marker for a
        // no-login profile on any port; show it as a blank username field.
        val initialAccountUsername = initialUsername.takeUnless { it == "anonymous" }.orEmpty()
        val fields = listOf(
            dialogTextField(
                "https://frigate.example:8971",
                initialUrl,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            ),
            dialogTextField(activity.getString(R.string.native_optional), initialAccountUsername),
            dialogTextField(
                activity.getString(R.string.native_optional),
                "",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            ),
            dialogTextField(
                "video.example.local",
                initialRtspHost,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            ),
            dialogTextField("8554", initialRtspPort, InputType.TYPE_CLASS_NUMBER),
        )
        clearPassword = { fields[2].text?.clear() }
        fields.forEachIndexed { index, field -> field.tag = "connection:field:$index" }
        fields.forEachIndexed { index, field ->
            field.imeOptions = if (index == 0 || index == 1 || index == 3) {
                android.view.inputmethod.EditorInfo.IME_ACTION_NEXT
            } else {
                android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            }
            field.setOnEditorActionListener { _, actionId, _ ->
                when {
                    actionId == android.view.inputmethod.EditorInfo.IME_ACTION_NEXT &&
                        (index == 0 || index == 1 || index == 3) -> {
                        requestDialogKeyboard(dialog, fields[index + 1])
                        true
                    }
                    else -> false
                }
            }
            prepareDialogKeyboard(dialog, field)
        }
        val unauthenticatedPortNotice = TextView(activity).apply {
            setText(R.string.native_unauthenticated_port_warning)
            textSize = 12.5f
            setTextColor(NativeTheme.palette.secondaryText)
            setPadding(activity.dp(2), activity.dp(3), 0, activity.dp(5))
            visibility = View.GONE
        }
        fun updateCredentialFields() {
            // Fork change (2026-11-26): credential fields stay enabled on
            // every port. The warning follows a blank/"anonymous" username —
            // i.e. a no-login connection — instead of port 5000.
            val noAccount = fields[1].text.toString().trim().let { it.isEmpty() || it == "anonymous" }
            unauthenticatedPortNotice.visibility = if (noAccount) View.VISIBLE else View.GONE
        }
        fields[0].addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable?) = updateCredentialFields()
        })
        fields[1].addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable?) = updateCredentialFields()
        })
        var differentLiveVideoAddress = initialRtspHost.isNotBlank() ||
            initialRtspPort.trim().let { it.isNotEmpty() && it != "8554" }
        val liveVideoFields = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                TextView(activity).apply {
                    setText(R.string.native_separate_live_video_help)
                    textSize = 12.5f
                    setTextColor(NativeTheme.palette.secondaryText)
                    setPadding(activity.dp(2), activity.dp(4), 0, activity.dp(2))
                },
            )
            addView(
                labeledDialogField(
                    activity.getString(R.string.native_live_video_host),
                    fields[3],
                    activity.getString(R.string.native_enter_a_host_name_or_ip_address_not_a_full_web_a),
                ),
            )
            addView(labeledDialogField(activity.getString(R.string.native_live_video_port), fields[4]))
        }
        lateinit var liveVideoChoice: TextView
        fun updateLiveVideoAddressChoice(openKeyboard: Boolean = false) {
            liveVideoChoice.text = if (differentLiveVideoAddress) {
                activity.getString(R.string.native_live_video_address_different_address)
            } else {
                activity.getString(R.string.native_live_video_address_same_as_frigate_recommended)
            }
            liveVideoFields.visibility = if (differentLiveVideoAddress) View.VISIBLE else View.GONE
            liveVideoChoice.contentDescription = if (differentLiveVideoAddress) {
                activity.getString(R.string.native_live_video_uses_a_different_address_select_to_us)
            } else {
                activity.getString(R.string.native_live_video_uses_the_frigate_address_select_to_en)
            }
            if (differentLiveVideoAddress && openKeyboard) requestDialogKeyboard(dialog, fields[3])
        }
        liveVideoChoice = dialogButton("") {
            differentLiveVideoAddress = !differentLiveVideoAddress
            if (!differentLiveVideoAddress) {
                fields[3].setText("")
                fields[4].setText(R.string.native_default_rtsp_port)
            }
            updateLiveVideoAddressChoice(openKeyboard = differentLiveVideoAddress)
        }.apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(44)).apply {
                topMargin = activity.dp(8)
            }
        }
        val form = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                labeledDialogField(
                    activity.getString(R.string.native_frigate_address),
                    fields[0],
                    activity.getString(R.string.native_use_the_address_you_would_open_to_view_frigate_i),
                ),
            )
            addView(unauthenticatedPortNotice)
            addView(labeledDialogField(activity.getString(R.string.native_username_optional_leave_blank_if_no_login), fields[1]))
            addView(labeledDialogField(activity.getString(R.string.native_password_optional_leave_blank_if_no_login), fields[2]))
            addView(liveVideoChoice)
            addView(liveVideoFields)
        }
        updateCredentialFields()
        updateLiveVideoAddressChoice()
        val formScroll = ScrollView(activity).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(form, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val feedback = TextView(activity).apply {
            tag = "connection:feedback"
            textSize = 14f
            setTextColor(NativeTheme.palette.text)
            setPadding(0, activity.dp(4), 0, activity.dp(4))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        val cancel = dialogButton(activity.getString(R.string.ha_action_cancel)) { dialog.dismiss() }
        lateinit var test: TextView
        lateinit var connect: TextView
        fun submit(testOnly: Boolean) {
            submission?.submit(testOnly) { result ->
                val arguments = fields.map { it.text.toString() }
                if (testOnly) {
                    viewModel.testConnection(arguments[0], arguments[1], arguments[2], arguments[3], arguments[4], result)
                } else {
                    viewModel.connect(arguments[0], arguments[1], arguments[2], arguments[3], arguments[4], result)
                }
            }
        }
        test = dialogButton(activity.getString(R.string.native_test_connection)) { submit(testOnly = true) }.apply { tag = "connection:test" }
        connect = dialogButton(activity.getString(R.string.native_connect)) { submit(testOnly = false) }.apply { tag = "connection:connect" }
        var lastAction: View? = null
        submission = ConnectionFormSubmission(
            onStatus = { busy, message ->
                if (busy) lastAction = dialog.currentFocus
                fields.forEach { field -> field.isEnabled = !busy }
                listOf(liveVideoChoice, test, connect).forEach { control ->
                    control.isEnabled = !busy
                    control.isFocusable = !busy
                    control.alpha = if (busy) 0.5f else 1f
                }
                if (!busy) updateCredentialFields()
                feedback.text = message
                feedback.visibility = View.VISIBLE
                if (busy) cancel.requestFocus() else lastAction?.requestFocus()
            },
            onConnected = { dialog.dismiss() },
        )
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                setText(R.string.native_frigate_connection)
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
            })
            addView(TextView(activity).apply {
                setText(R.string.native_connection_privacy_help)
                textSize = 13f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(0, activity.dp(3), 0, activity.dp(6))
            })
            addView(feedback, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(formScroll, LinearLayout.LayoutParams(activity.dp(640), 0, 1f))
            addView(
                LinearLayout(activity).apply {
                    gravity = Gravity.END
                    addView(cancel)
                    addView(test)
                    addView(connect)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(58)).apply { topMargin = activity.dp(12) },
            )
        }
        dialog.setContentView(column)
        dialog.window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            minOf(activity.dp(480), activity.resources.displayMetrics.heightPixels - activity.dp(48)),
        )
        requestDialogKeyboard(dialog, fields.first())
    }

    private fun showRtspRouteDialog(initialHost: String, initialPort: String) {
        val dialog = createDialog()
        val host = dialogTextField(
            activity.getString(R.string.native_optional),
            initialHost,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
        )
        val port = dialogTextField("8554", initialPort, InputType.TYPE_CLASS_NUMBER)
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.nativeGlassPanelBackground(strong = true)
            addView(TextView(activity).apply {
                setText(R.string.native_live_video_route)
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(NativeTheme.palette.text)
            })
            addView(TextView(activity).apply {
                setText(R.string.native_live_video_route_help)
                textSize = 14f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(0, activity.dp(4), 0, activity.dp(10))
            })
            addView(
                labeledDialogField(
                    activity.getString(R.string.native_live_video_host),
                    host,
                    activity.getString(R.string.native_enter_a_host_name_or_ip_address_not_a_full_web_a),
                ),
                LinearLayout.LayoutParams(activity.dp(620), ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            addView(
                labeledDialogField(activity.getString(R.string.native_live_video_port), port),
                LinearLayout.LayoutParams(activity.dp(620), ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            addView(
                LinearLayout(activity).apply {
                    gravity = Gravity.END
                    addView(dialogButton(activity.getString(R.string.ha_action_cancel)) { dialog.dismiss() })
                    addView(dialogButton(activity.getString(R.string.native_save_address)) {
                        dialog.dismiss()
                        viewModel.updateRtspRoute(host.text.toString(), port.text.toString())
                    })
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(58)).apply { topMargin = activity.dp(12) },
            )
        }
        dialog.setContentView(column)
        dialog.window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        prepareDialogKeyboard(dialog, host)
        prepareDialogKeyboard(dialog, port)
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        requestDialogKeyboard(dialog, host)
    }

    private fun dialogTextField(
        hint: String,
        initial: String,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
    ): EditText = EditText(activity).apply {
        this.hint = hint
        setText(initial)
        setSingleLine(true)
        this.inputType = inputType
        setTextColor(NativeTheme.palette.text)
        setHintTextColor(NativeTheme.palette.secondaryText)
        background = activity.nativeFlatFieldBackground()
        setPadding(activity.dp(12), activity.dp(7), activity.dp(12), activity.dp(7))
    }

    private fun labeledDialogField(
        label: String,
        field: EditText,
        help: String? = null,
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply {
            text = label
            textSize = 12.5f
            setTextColor(NativeTheme.palette.secondaryText)
            setPadding(activity.dp(2), activity.dp(6), 0, activity.dp(3))
        })
        help?.let { message ->
            addView(TextView(activity).apply {
                text = message
                textSize = 11.5f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(activity.dp(2), 0, 0, activity.dp(3))
            })
        }
        addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(46)))
    }

    private fun prepareDialogKeyboard(dialog: Dialog, field: EditText) {
        field.setOnClickListener { requestDialogKeyboard(dialog, field) }
        field.showSoftInputOnFocus = true
    }

    private fun requestDialogKeyboard(dialog: Dialog, field: EditText) {
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE,
        )
        field.requestFocus()
        field.setSelection(field.text.length)
        field.post {
            if (!dialog.isShowing) return@post
            field.requestFocus()
            val keyboard = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            keyboard.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
            field.postDelayed({
                if (dialog.isShowing && field.hasFocus()) {
                    keyboard.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
                }
            }, 180L)
        }
    }

    private fun dialogButton(label: String, action: () -> Unit): TextView = TextView(activity).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        // Build 28: a focused button is a white plate, so its label must
        // turn dark with it (stateful colours).
        setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.text))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        background = activity.nativeFlatFocusableBackground()
        isFocusable = true
        isClickable = true
        setPadding(activity.dp(12), activity.dp(5), activity.dp(12), activity.dp(5))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, activity.dp(40)).apply {
            marginStart = activity.dp(4)
        }
        setOnClickListener { action() }
    }

    private fun loadThumbnail(row: NativeRowModel, imageView: ImageView) {
        row.thumbnail?.let { loadThumbnailRequest(it, imageView) }
    }

    private fun loadThumbnailRequest(request: NativeThumbnailRequest, imageView: ImageView) {
        val cacheKey = request.cacheKey
        imageView.tag = cacheKey
        cachedThumbnail(request)?.let { bitmap ->
            imageView.setImageBitmap(bitmap)
            return
        }
        thumbnailTargets.getOrPut(cacheKey, ::mutableListOf).add(WeakReference(imageView))
        if (thumbnailJobs[cacheKey]?.isActive == true) return
        thumbnailJobs[cacheKey] = activity.lifecycleScope.launch {
            val bitmap = refreshThumbnail(request)
            val targets = thumbnailTargets.remove(cacheKey).orEmpty()
            if (bitmap != null) {
                targets.forEach { reference ->
                    reference.get()?.takeIf { it.tag == cacheKey }?.setImageBitmap(bitmap)
                }
            }
            thumbnailJobs.remove(cacheKey)
        }
    }

    private fun cachedThumbnail(request: NativeThumbnailRequest): Bitmap? = when (request.kind) {
        NativeThumbnailKind.CAMERA -> viewModel.cachedCameraImage(request.sourceId)?.bitmap
        NativeThumbnailKind.REVIEW -> playbackItems(currentState)
            .firstOrNull { it.id == request.sourceId }
            ?.let(viewModel::cachedReviewImage)
            ?.bitmap
        NativeThumbnailKind.CLIP -> currentState.exports.items
            .firstOrNull { it.id == request.sourceId }
            ?.let(viewModel::cachedExportImage)
            ?.bitmap
        NativeThumbnailKind.SEARCH -> currentState.activitySearch.results
            .firstOrNull { it.id == request.sourceId }
            ?.let(viewModel::cachedSearchImage)
            ?.bitmap
    }

    private suspend fun refreshThumbnail(request: NativeThumbnailRequest): Bitmap? = when (request.kind) {
        NativeThumbnailKind.CAMERA -> viewModel.refreshCameraImage(request.sourceId, THUMBNAIL_HEIGHT_PX)
            .getOrNull()
            ?.bitmap
        NativeThumbnailKind.REVIEW -> playbackItems(currentState)
            .firstOrNull { it.id == request.sourceId }
            ?.let { viewModel.refreshReviewImage(it, THUMBNAIL_HEIGHT_PX).getOrNull()?.bitmap }
        NativeThumbnailKind.CLIP -> currentState.exports.items
            .firstOrNull { it.id == request.sourceId }
            ?.let { viewModel.refreshExportImage(it, THUMBNAIL_HEIGHT_PX).getOrNull()?.bitmap }
        NativeThumbnailKind.SEARCH -> currentState.activitySearch.results
            .firstOrNull { it.id == request.sourceId }
            ?.let { viewModel.refreshSearchImage(it, THUMBNAIL_HEIGHT_PX).getOrNull()?.bitmap }
    }

    private fun action(
        key: String,
        title: String,
        description: String = "",
        value: String = "",
        enabled: Boolean = true,
        selected: Boolean = false,
        thumbnail: NativeThumbnailRequest? = null,
        // Build 40: determinate progress (0f..1f) shown as a thin bar
        // under the row's text; null hides the bar. Only the Update
        // page's download row sets it.
        progress: Float? = null,
        action: () -> Unit,
    ): NativeRowModel {
        val effectiveEnabled = interactionEnabled(key, enabled)
        adjustmentHandlers.remove(key)
        handlers[key] = action
        return actionModel(key, title, description, value, effectiveEnabled, selected, thumbnail, progress)
    }

    private fun actionModel(
        key: String,
        title: String,
        description: String = "",
        value: String = "",
        enabled: Boolean = true,
        selected: Boolean = false,
        thumbnail: NativeThumbnailRequest? = null,
        progress: Float? = null,
    ) = NativeRowModel(
        key,
        title,
        description,
        value,
        NativeRowKind.ACTION,
        enabled,
        selected,
        thumbnail,
        progress = progress,
    )

    private fun toggle(
        key: String,
        title: String,
        checked: Boolean,
        description: String = "",
        enabled: Boolean = true,
        action: () -> Unit,
    ): NativeRowModel {
        val effectiveEnabled = interactionEnabled(key, enabled)
        adjustmentHandlers.remove(key)
        handlers[key] = action
        return NativeRowModel(
            key,
            title,
            description,
            if (checked) activity.getString(R.string.native_state_on) else activity.getString(R.string.native_state_off),
            NativeRowKind.TOGGLE,
            effectiveEnabled,
            checked,
        )
    }

    private fun choice(
        key: String,
        title: String,
        selected: Boolean,
        description: String = "",
        value: String = "",
        enabled: Boolean = true,
        action: () -> Unit,
    ): NativeRowModel {
        val effectiveEnabled = interactionEnabled(key, enabled)
        adjustmentHandlers.remove(key)
        handlers[key] = action
        return NativeRowModel(
            key = key,
            title = title,
            description = description,
            value = value,
            kind = NativeRowKind.CHOICE,
            enabled = effectiveEnabled,
            selected = selected,
        )
    }

    private fun cycleRow(key: String, title: String, value: String, action: () -> Unit): NativeRowModel =
        action(key, title, activity.getString(R.string.native_press_to_choose_the_next_option), value.humanize(), action = action)

    private fun adjustment(
        key: String,
        title: String,
        value: String,
        description: String = "",
        indicatorColor: Int? = null,
        adjustmentRange: NativeAdjustmentRange? = null,
        decrease: () -> Unit,
        increase: () -> Unit,
    ): NativeRowModel {
        handlers[key] = increase
        adjustmentHandlers[key] = { direction -> if (direction < 0) decrease() else increase() }
        return NativeRowModel(
            key = key,
            title = title,
            description = description.ifBlank { activity.getString(R.string.native_use_left_and_right_to_change) },
            value = value,
            kind = NativeRowKind.ADJUSTMENT,
            adjustmentRange = adjustmentRange,
            enabled = interactionEnabled(key, true),
            indicatorColor = indicatorColor,
        )
    }

    private fun interactionEnabled(key: String, requested: Boolean): Boolean = requested && when {
        key.startsWith("alerts:") -> !currentState.tvAlerts.busy
        key.startsWith("privacy:") -> !currentState.privacy.busy
        else -> true
    }

    private fun info(
        key: String,
        title: String,
        description: String = "",
        value: String = "",
        indicatorColor: Int? = null,
    ): NativeRowModel {
        handlers.remove(key)
        adjustmentHandlers.remove(key)
        return NativeRowModel(
            key = key,
            title = title,
            description = description,
            value = value,
            kind = NativeRowKind.INFORMATION,
            enabled = true,
            indicatorColor = indicatorColor,
        )
    }

    private fun visual(
        key: String,
        title: String,
        description: String,
        value: String,
        segments: List<NativeMeterSegment>,
    ): NativeRowModel {
        handlers.remove(key)
        adjustmentHandlers.remove(key)
        return NativeRowModel(
            key = key,
            title = title,
            description = description,
            value = value,
            kind = NativeRowKind.VISUAL,
            enabled = true,
            meterSegments = segments,
        )
    }

    private fun dashboard(key: String, vararg metrics: NativeDashboardMetric): NativeRowModel {
        handlers.remove(key)
        adjustmentHandlers.remove(key)
        return NativeRowModel(
            key = key,
            title = activity.getString(R.string.native_dashboard),
            kind = NativeRowKind.DASHBOARD,
            enabled = false,
            dashboardMetrics = metrics.toList(),
        )
    }

    private fun reading(key: String, title: String, description: String = "", value: String = ""): NativeRowModel {
        handlers[key] = { showReadingDialog(title, description, value) }
        return NativeRowModel(key, title, description, value, NativeRowKind.READING, enabled = true)
    }

    private fun section(key: String, title: String, description: String = "") =
        NativeRowModel(key, title, description, kind = NativeRowKind.SECTION, enabled = false)

    private fun initialRoute(destinationName: String?, settingsPageName: String?): NativeRoute {
        val destination = when (destinationName) {
            "REVIEW", "ACTIVITY" -> NativeDestination.ACTIVITY
            "SAVED", "CLIPS" -> NativeDestination.CLIPS
            "CONNECTIONS" -> NativeDestination.CONNECTIONS
            "SETTINGS", "INFORMATION", "ABOUT" -> NativeDestination.SETTINGS
            else -> NativeDestination.HOME
        }
        val settingsPage = if (destination == NativeDestination.SETTINGS) {
            when (destinationName) {
                "INFORMATION" -> SettingsPage.SYSTEM
                "ABOUT" -> SettingsPage.ABOUT
                else -> settingsPageName?.let { name ->
                    runCatching { SettingsPage.valueOf(name) }.getOrNull()
                } ?: SettingsPage.MAIN
            }
        } else {
            SettingsPage.MAIN
        }
        return NativeRoute(destination, settingsPage)
    }

    private fun orderedCameras(cameras: List<Camera>, favorites: List<String>): List<Camera> {
        val favoriteOrder = favorites.withIndex().associate { it.value to it.index }
        return cameras.sortedWith(compareBy<Camera>({ favoriteOrder[it.name] ?: Int.MAX_VALUE }, { it.order }))
    }

    private fun playbackItems(state: Phase0UiState): List<ReviewItem> = (
        listOfNotNull(state.review.playbackItem) +
            state.review.items +
            state.snapshot?.recentReviewItems.orEmpty() +
            state.briefing.summary?.entries.orEmpty().map { it.item }
        ).distinctBy(ReviewItem::id)

    private fun minuteLabel(minute: Int): String {
        val normalized = minute.coerceIn(0, 1439)
        val hour = normalized / 60
        val minutePart = normalized % 60
        val displayHour = when (hour % 12) { 0 -> 12 else -> hour % 12 }
        return activity.getString(R.string.native_time_picker_selected_time, displayHour, minutePart, activity.getString(if (hour < 12) R.string.native_time_am else R.string.native_time_pm))
    }

    private fun durationLabel(seconds: Double): String {
        val hours = (seconds / 3600).toLong()
        val days = hours / 24
        return if (days > 0) activity.getString(R.string.native_days, days) else activity.getString(R.string.native_hours, hours)
    }

    private fun ReviewFilters.summaryWithoutStatus(): String = buildList {
        camera?.let { add(cameraDisplayName(it, currentState)) }
        label?.let { add(it.humanize()) }
        zone?.let { add(it.humanize()) }
        timeRange.takeUnless { it == ReviewTimeRange.LAST_DAY }?.let { add(activity.getString(it.displayNameRes)) }
    }.joinToString(" • ").ifBlank { activity.getString(R.string.native_all_cameras) }

    private fun ActivitySearchFilters.activeFilterCount(): Int = listOfNotNull(
        cameraName,
        label,
        subLabel,
        zone,
        recognizedLicensePlate,
        timeRange.takeUnless { it == ActivitySearchTimeRange.ALL },
    ).size

    private fun ActivitySearchFilters.summary(state: Phase0UiState): String = buildList {
        cameraName?.let { add(cameraDisplayName(it, state)) }
        label?.let { add(it.humanize()) }
        subLabel?.let { add(it.humanize()) }
        zone?.let { add(it.humanize()) }
        recognizedLicensePlate?.let(::add)
        timeRange.takeUnless { it == ActivitySearchTimeRange.ALL }?.let { add(activity.getString(it.displayNameRes)) }
    }.joinToString(" • ")

    private fun Double?.metric(unit: String): String = this?.let { value ->
        "${String.format(Locale.US, "%.1f", value)} $unit"
    } ?: activity.getString(R.string.native_not_reported)

    private fun Double.storageAmount(): String = when {
        this >= 1024.0 -> activity.getString(R.string.native_gib, String.format(Locale.US, "%.1f", this / 1024.0))
        else -> activity.getString(R.string.native_mib, String.format(Locale.US, "%.0f", this))
    }

    private fun storageColor(index: Int): Int = STORAGE_COLORS[index.mod(STORAGE_COLORS.size)]

    private fun formatTime(epochSeconds: Double): String =
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date((epochSeconds * 1_000).toLong()))

    private fun formatDate(epochSeconds: Double): String =
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date((epochSeconds * 1_000).toLong()))

    private fun formatDateTime(epochSeconds: Double): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date((epochSeconds * 1_000).toLong()))

    private fun formatCompactDateTime(epochSeconds: Double): String =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date((epochSeconds * 1_000).toLong()))

    private fun String.humanize(): String = lowercase(Locale.US)
        .replace('_', ' ')
        .replaceFirstChar(Char::uppercase)

    private inline fun <reified T : Enum<T>> T.next(): T {
        val values = enumValues<T>()
        return values[(ordinal + 1) % values.size]
    }

    private companion object {
        const val THUMBNAIL_HEIGHT_PX = 180
        const val LIVE_ACTION_MESSAGE_DISPLAY_MILLIS = 6_000L
        val STORAGE_COLORS = intArrayOf(
            0xFFFF7048.toInt(),
            0xFF53B7FF.toInt(),
            0xFF65D68A.toInt(),
            0xFFD29BFF.toInt(),
            0xFFFFB454.toInt(),
            0xFF7DD8D2.toInt(),
            0xFFFF7FA8.toInt(),
            0xFF8FA8FF.toInt(),
        )
    }
}

internal class NativeLinearLayoutManager(context: android.content.Context) : LinearLayoutManager(context) {
    override fun onFocusSearchFailed(
        focused: View,
        focusDirection: Int,
        recycler: RecyclerView.Recycler,
        state: RecyclerView.State,
    ): View? {
        val candidate = super.onFocusSearchFailed(focused, focusDirection, recycler, state)
        return candidate ?: focused
    }
}
