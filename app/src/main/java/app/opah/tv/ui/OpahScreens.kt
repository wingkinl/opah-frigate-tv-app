package app.opah.tv.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.opah.tv.BuildConfig
import app.opah.tv.R
import app.opah.tv.data.model.ConnectionProfile
import app.opah.tv.data.model.AppearanceMode
import app.opah.tv.data.model.Camera
import app.opah.tv.data.model.CameraGroup
import app.opah.tv.data.model.CameraPtzInfo
import app.opah.tv.data.model.CameraStorageUsage
import app.opah.tv.data.model.CustomThemeColors
import app.opah.tv.data.model.DiscoverySnapshot
import app.opah.tv.data.model.FrigateFeature
import app.opah.tv.data.model.FrigateMode
import app.opah.tv.data.model.FrigatePerformanceSummary
import app.opah.tv.data.network.PtzCommand
import app.opah.tv.data.network.PtzConnectionStatus
import app.opah.tv.data.model.ReviewItem
import app.opah.tv.data.model.ReviewSeverity
import app.opah.tv.data.model.RecordingStorageSummary
import app.opah.tv.data.model.RecordingExport
import app.opah.tv.data.model.SavedCameraView
import app.opah.tv.data.model.StreamPreference
import app.opah.tv.data.model.ThemeColorPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal enum class InformationTab(@StringRes val labelRes: Int) {
    CONNECTION(R.string.home_tab_connection),
    CONFIG(R.string.home_tab_config),
    PERFORMANCE(R.string.home_tab_performance),
    STORAGE(R.string.home_tab_storage),
}

internal fun informationTabInitialFocusRequester(
    candidate: InformationTab,
    selected: InformationTab,
    requester: FocusRequester?,
): FocusRequester? = requester?.takeIf { candidate == selected }
private const val SETUP_ADDRESS_INPUT = "setup:address"
private const val SETUP_USERNAME_INPUT = "setup:username"
private const val SETUP_PASSWORD_INPUT = "setup:password"
private const val SETUP_RTSP_HOST_INPUT = "setup:rtsp-host"
private const val SETUP_RTSP_PORT_INPUT = "setup:rtsp-port"
private const val SETTINGS_RTSP_HOST_INPUT = "settings:rtsp-host"
private const val SETTINGS_RTSP_PORT_INPUT = "settings:rtsp-port"
private const val MIN_CAMERA_GROUP_SIZE = 2
private const val MAX_CAMERA_GROUP_SIZE = 4
private val CAMERA_GROUP_CARD_WIDTH = 230.dp

internal const val OPAH_REPOSITORY_URL = "https://github.com/VibeCodingAntagonist/opah-frigate-tv-app"

internal fun aboutOpahText(context: Context, versionName: String, connectedServerVersion: String?): String = buildString {
    append(context.getString(R.string.about_opah_intro, versionName))
    appendLine(context.getString(R.string.about_opah_privacy_notice))
    appendLine()
    append(context.getString(R.string.about_opah_independence_notice))
    append(' ')
    appendLine(context.getString(R.string.about_opah_trademark_notice))
    appendLine()
    if (connectedServerVersion == null) {
        append(context.getString(R.string.about_opah_not_connected))
    } else {
        append(context.getString(R.string.about_opah_connected, connectedServerVersion))
    }
    append(context.getString(R.string.about_opah_source_link))
    append(context.getString(R.string.about_opah_license))
    append(context.getString(R.string.about_opah_aerial_wallpapers))
    append(context.getString(R.string.about_opah_copyright))
}

@Composable
internal fun StartupLoadingScreen(message: String) {
    val spinnerColor = MaterialTheme.colorScheme.primary
    val loadingContentDescription = stringResource(R.string.home_loading)
    val transition = rememberInfiniteTransition(label = "startup loading")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 850, easing = LinearEasing)),
        label = "loading spinner rotation",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.opah_brand_mark),
                contentDescription = null,
                modifier = Modifier.size(116.dp),
            )
            Text(
                text = "Opah",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Canvas(
                modifier = Modifier
                    .size(48.dp)
                    .clearAndSetSemantics { contentDescription = loadingContentDescription },
            ) {
                drawArc(
                    color = spinnerColor,
                    startAngle = rotation,
                    sweepAngle = 270f,
                    useCenter = false,
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Text(
                text = message.takeIf { it.isNotBlank() } ?: stringResource(R.string.home_loading_opah),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.home_please_wait),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun StartupRecoveryScreen(
    message: String?,
    onRetry: () -> Unit,
    onConnectionSettings: () -> Unit,
) {
    val retryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        retryFocusRequester.requestFocus()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.opah_brand_mark),
                contentDescription = null,
                modifier = Modifier.size(104.dp),
            )
            Text(
                text = stringResource(R.string.home_cant_reach_frigate),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.home_cant_reach_frigate_help),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
            message?.let { ScreenMessage(it, isError = true) }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.focusRequester(retryFocusRequester),
                ) { Text(stringResource(R.string.home_retry)) }
                Button(onClick = onConnectionSettings) { Text(stringResource(R.string.home_connection_settings)) }
            }
        }
    }
}

@Composable
internal fun ConnectionSetupScreen(
    state: Phase0UiState,
    onDismissError: () -> Unit,
    onTestConnection: (String, String, String, String, String) -> Unit,
    onConnect: (String, String, String, String, String) -> Unit,
    onForget: () -> Unit,
    onExitRequested: () -> Unit,
) {
    val saved = state.savedProfile
    val savedUsername = saved?.username?.takeUnless {
        saved.usesUnauthenticatedFrigatePort
    }.orEmpty()
    var serverUrl by rememberSaveable { mutableStateOf(saved?.apiBaseUrl.orEmpty()) }
    var username by rememberSaveable { mutableStateOf(savedUsername) }
    var password by remember { mutableStateOf("") }
    var advanced by rememberSaveable {
        mutableStateOf(saved?.let { it.rtspHostOverride != null || it.rtspPort != 8554 } ?: false)
    }
    var rtspHost by rememberSaveable { mutableStateOf(saved?.rtspHostOverride.orEmpty()) }
    var rtspPort by rememberSaveable { mutableStateOf((saved?.rtspPort ?: 8554).toString()) }
    var showExitConfirmation by rememberSaveable { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val keepEditingFocusRequester = remember { FocusRequester() }
    val inputFocusCoordinator = remember { TvInputFocusCoordinator() }
    val testConnectionFocusRequester = remember { FocusRequester() }
    val hasDraft = password.isNotEmpty() ||
        serverUrl != saved?.apiBaseUrl.orEmpty() ||
        username != savedUsername ||
        rtspHost != saved?.rtspHostOverride.orEmpty() ||
        rtspPort != (saved?.rtspPort ?: 8554).toString()

    BackHandler(enabled = state.loading || hasDraft) {
        if (!state.loading) showExitConfirmation = true
    }
    LaunchedEffect(showExitConfirmation) {
        if (showExitConfirmation) {
            delay(50)
            keepEditingFocusRequester.requestFocus()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) password = ""
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            password = ""
        }
    }
    LaunchedEffect(saved) {
        saved ?: return@LaunchedEffect
        serverUrl = saved.apiBaseUrl
        username = saved.username.takeUnless { saved.usesUnauthenticatedFrigatePort }.orEmpty()
        rtspHost = saved.rtspHostOverride.orEmpty()
        rtspPort = saved.rtspPort.toString()
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 48.dp, vertical = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(42.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(0.72f),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.opah_brand_mark),
                    contentDescription = null,
                    modifier = Modifier.size(104.dp),
                )
                Column {
                    Text(
                        text = "Opah",
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = stringResource(R.string.home_setup_tagline),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = stringResource(R.string.home_setup_intro),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1.28f)
                .fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(stringResource(R.string.home_connect_to_frigate), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
            item {
                ProductionTvInput(
                    label = stringResource(R.string.home_frigate_address),
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    placeholder = "https://frigate.example:8971",
                    enabled = !state.loading,
                    keyboardType = KeyboardType.Uri,
                    requestInitialFocus = true,
                    inputKey = SETUP_ADDRESS_INPUT,
                    focusCoordinator = inputFocusCoordinator,
                    nextInputKey = SETUP_USERNAME_INPUT,
                )
            }
            if (username.isBlank()) {
                item {
                    ScreenMessage(
                        message = stringResource(R.string.native_unauthenticated_port_warning),
                        isError = false,
                    )
                }
            }
            item {
                ProductionTvInput(
                    label = stringResource(R.string.home_username_optional),
                    value = username,
                    onValueChange = { username = it },
                    placeholder = stringResource(R.string.home_username_hint),
                    enabled = !state.loading,
                    inputKey = SETUP_USERNAME_INPUT,
                    focusCoordinator = inputFocusCoordinator,
                    previousInputKey = SETUP_ADDRESS_INPUT,
                    nextInputKey = SETUP_PASSWORD_INPUT,
                )
            }
            item {
                ProductionTvInput(
                    label = stringResource(R.string.home_password_optional),
                    value = password,
                    onValueChange = { password = it },
                    placeholder = stringResource(R.string.home_password_saved_hint),
                    enabled = !state.loading,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardType = KeyboardType.Password,
                    imeAction = if (advanced) ImeAction.Next else ImeAction.Done,
                    inputKey = SETUP_PASSWORD_INPUT,
                    focusCoordinator = inputFocusCoordinator,
                    previousInputKey = SETUP_USERNAME_INPUT,
                    nextInputKey = if (advanced) SETUP_RTSP_HOST_INPUT else null,
                    nextFocusRequester = if (advanced) null else testConnectionFocusRequester,
                )
            }
            if (serverUrl.trim().startsWith("http://", ignoreCase = true)) {
                item {
                    ScreenMessage(
                        message = stringResource(R.string.home_http_warning),
                        isError = false,
                    )
                }
            }
            item {
                Button(onClick = { advanced = !advanced }, enabled = !state.loading) {
                    Text(if (advanced) stringResource(R.string.home_hide_rtsp_routing) else stringResource(R.string.home_rtsp_routing))
                }
            }
            if (advanced) {
                item {
                    ProductionTvInput(
                        label = stringResource(R.string.home_rtsp_host_override),
                        value = rtspHost,
                        onValueChange = { rtspHost = it },
                        placeholder = stringResource(R.string.home_rtsp_host_default_hint),
                        enabled = !state.loading,
                        inputKey = SETUP_RTSP_HOST_INPUT,
                        focusCoordinator = inputFocusCoordinator,
                        previousInputKey = SETUP_PASSWORD_INPUT,
                        nextInputKey = SETUP_RTSP_PORT_INPUT,
                    )
                }
                item {
                    ProductionTvInput(
                        label = stringResource(R.string.home_rtsp_port),
                        value = rtspPort,
                        onValueChange = { rtspPort = it.filter(Char::isDigit) },
                        placeholder = "8554",
                        enabled = !state.loading,
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                        inputKey = SETUP_RTSP_PORT_INPUT,
                        focusCoordinator = inputFocusCoordinator,
                        previousInputKey = SETUP_RTSP_HOST_INPUT,
                        nextFocusRequester = testConnectionFocusRequester,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Button(
                        onClick = { onTestConnection(serverUrl, username, password, rtspHost, rtspPort) },
                        enabled = !state.loading,
                        modifier = Modifier.focusRequester(testConnectionFocusRequester),
                    ) { Text(stringResource(R.string.home_test_connection)) }
                    Button(
                        onClick = { onConnect(serverUrl, username, password, rtspHost, rtspPort) },
                        enabled = !state.loading,
                    ) { Text(stringResource(R.string.home_connect)) }
                    if (saved != null) {
                        Button(onClick = onForget, enabled = !state.loading) { Text(stringResource(R.string.home_forget_server)) }
                    }
                }
            }
            item {
                Text(
                    text = state.statusMessage,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.errorMessage?.let { message ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScreenMessage(message, isError = true)
                        Button(onClick = onDismissError) { Text(stringResource(R.string.home_dismiss)) }
                    }
                }
            }
        }
    }

    if (showExitConfirmation) {
        Dialog(onDismissRequest = { showExitConfirmation = false }) {
            Column(
                modifier = Modifier
                    .widthIn(min = 420.dp, max = 560.dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        RoundedCornerShape(14.dp),
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(stringResource(R.string.home_leave_setup), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.home_leave_setup_message),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { showExitConfirmation = false },
                        modifier = Modifier.focusRequester(keepEditingFocusRequester),
                    ) { Text(stringResource(R.string.home_keep_editing)) }
                    Button(
                        onClick = {
                            password = ""
                            onExitRequested()
                        },
                    ) { Text(stringResource(R.string.home_leave_opah)) }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroPreview(
    cameras: List<Camera>,
    previewState: HomePreviewState,
    previewUpdate: HomePreviewUpdate,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    initialCameraFocusRequester: FocusRequester,
    onMoveUp: (() -> Unit)?,
    onMoveDown: () -> Unit,
    onFocusKeyChanged: (String) -> Unit,
    onPlayCamera: (Camera, String) -> Unit,
    onOpenActions: (String) -> Unit,
    cachedBitmap: (String) -> Bitmap?,
    refreshBitmap: suspend (String, Int) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    val previewCameraName by previewState.cameraName
    val previewCamera = cameras.firstOrNull { it.name == previewCameraName } ?: cameras.first()
    val focusKey = "home:hero"
    MediaTile(
        focusKey = focusKey,
        restoreFocusKey = restoreFocusKey,
        onFocusRestored = onFocusRestored,
        onClick = { onPlayCamera(previewCamera, focusKey) },
        onLongClick = { onOpenActions(previewCamera.name) },
        accessibilityLabel = stringResource(R.string.home_watch_camera, previewCamera.displayName),
        externalFocusRequester = initialCameraFocusRequester,
        onFocused = {
            previewUpdate.job?.cancel()
            previewUpdate.pendingCameraName?.let { pending ->
                if (cameras.any { camera -> camera.name == pending }) previewState.cameraName.value = pending
            }
            onFocusKeyChanged(it)
        },
        modifier = modifier
            .then(
                onMoveUp?.let { action ->
                    Modifier.redirectDirectionalFocus(Key.DirectionUp, action)
                } ?: Modifier,
            )
            .redirectDirectionalFocus(Key.DirectionDown, onMoveDown),
    ) {
        CameraSnapshot(
            cameraName = previewCamera.name,
            cachedBitmap = { cachedBitmap(previewCamera.name) },
            refreshBitmap = { refreshBitmap(previewCamera.name, HOME_HERO_IMAGE_HEIGHT) },
            minimumCachedHeight = HOME_HERO_MINIMUM_CACHED_HEIGHT,
            contentScale = ContentScale.Fit,
            containerColor = Color.Black,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeScreen(
    state: Phase0UiState,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onFocusKeyChanged: (String) -> Unit,
    initialCameraFocusRequester: FocusRequester,
    onOpenReview: () -> Unit,
    onPlayBriefing: () -> Unit,
    onReviewBriefing: () -> Unit,
    onDismissBriefing: () -> Unit,
    onOpenCameras: (String) -> Unit,
    onOpenBirdseye: (String) -> Unit,
    onOpenCameraGroup: (String, List<String>, String) -> Unit,
    onStartMonitor: (String, List<String>, String) -> Unit,
    onToggleFavoriteCamera: (String) -> Unit,
    onMoveFavoriteCamera: (String, Int) -> Unit,
    onHideCamera: (String) -> Unit,
    onOpenCameraControls: (Camera) -> Unit,
    onToggleFavoriteView: (String) -> Unit,
    onMoveFavoriteView: (String, Int) -> Unit,
    onRestoreHomeDefaults: () -> Unit,
    onLoadModes: () -> Unit,
    onSwitchMode: (String?) -> Unit,
    onUndoMode: () -> Unit,
    onClearModeMessage: () -> Unit,
    onPlayCamera: (Camera, String) -> Unit,
    onPlayReview: (ReviewItem, String) -> Unit,
    cachedBitmap: (String) -> Bitmap?,
    refreshBitmap: suspend (String, Int) -> Bitmap?,
    cachedReviewBitmap: (ReviewItem) -> Bitmap?,
    refreshReviewBitmap: suspend (ReviewItem, Int) -> Bitmap?,
) {
    val snapshot = state.snapshot ?: return
    val cameras = orderedHomeCameras(
        cameras = snapshot.cameras,
        favoriteCameraNames = state.settings.favoriteCameraNames,
        hiddenCameraNames = state.settings.hiddenHomeCameraNames,
    )
    val alerts = homeNewAlerts(snapshot.recentReviewItems)
    val recentActivity = homeRecentActivity(snapshot.recentReviewItems)
    val previewState = rememberSaveable(cameras, saver = HomePreviewState.Saver) {
        HomePreviewState(cameras.firstOrNull()?.name)
    }
    val previewUpdateScope = rememberCoroutineScope()
    val previewUpdate = remember(cameras) { HomePreviewUpdate(previewState.cameraName.value) }
    val firstCameraFocusRequester = remember(cameras.firstOrNull()?.name) { FocusRequester() }
    val savedViews = state.settings.savedCameraViews.filter { view ->
        view.cameraNames.all { cameraName -> snapshot.cameras.any { it.name == cameraName } }
    }
    val frigateViews = availableHomeCameraGroups(snapshot.cameraGroups, snapshot.cameras)
    val camerasCountFormat = stringResource(R.string.home_cameras_count)
    val frigateGroupCamerasFormat = stringResource(R.string.home_frigate_group_cameras)
    val frigateGroupCamerasChooseFormat = stringResource(R.string.home_frigate_group_cameras_choose)
    val allCamerasTitle = stringResource(R.string.home_all_cameras_title)
    val birdseyeLabel = stringResource(R.string.home_birdseye)
    val views = buildList {
        savedViews.forEach { view ->
            add(
                HomeViewChoice(
                    key = "saved:${view.id}",
                    title = view.name,
                    detail = String.format(Locale.getDefault(), camerasCountFormat, view.cameraNames.size),
                    cameraNames = view.cameraNames,
                ),
            )
        }
        frigateViews.forEach { group ->
            add(
                HomeViewChoice(
                    key = "group:${group.name}",
                    title = group.displayName,
                    detail = if (group.cameraNames.size <= MAX_CAMERA_GROUP_SIZE) {
                        String.format(Locale.getDefault(), frigateGroupCamerasFormat, group.cameraNames.size)
                    } else {
                        String.format(Locale.getDefault(), frigateGroupCamerasChooseFormat, group.cameraNames.size)
                    },
                    cameraNames = group.cameraNames,
                ),
            )
        }
        if (snapshot.birdseye.enabled) {
            add(HomeViewChoice("birdseye", allCamerasTitle, birdseyeLabel, emptyList(), birdseye = true))
        }
    }.let { choices -> orderedHomeViews(choices, state.settings.favoriteViewIds) }
    val hasViews = views.isNotEmpty()
    val firstViewFocusRequester = remember(views.firstOrNull()?.key) { FocusRequester() }
    var cameraActionsName by rememberSaveable { mutableStateOf<String?>(null) }
    var viewActionsKey by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraGroupChoice by remember { mutableStateOf<CameraGroupChoice?>(null) }
    var modeChooserVisible by rememberSaveable { mutableStateOf(false) }
    var pendingMode by remember { mutableStateOf<PendingMode?>(null) }
    val modesAvailable = snapshot.capabilities.supports(FrigateFeature.PROFILE_MODES)
    val modeSwitchAvailable = snapshot.capabilities.supports(FrigateFeature.PROFILE_MODE_SWITCH)
    val viewportHeightDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp().value.toInt()
    }
    val homeHeroMaxHeight = homeHeroMaxHeightDp(viewportHeightDp).dp
    val homeListState = rememberLazyListState()
    val briefingFocusRequester = remember { FocusRequester() }
    val focusNavigationScope = rememberCoroutineScope()
    val leadingMessageItemCount = listOf(
        state.modes.errorMessage,
        state.modes.statusMessage,
        state.health.messages.takeIf(List<String>::isNotEmpty),
    ).count { it != null }
    val briefingItemCount = if (state.briefing.summary != null) 1 else 0
    val heroItemIndex = leadingMessageItemCount + briefingItemCount
    val cameraRowItemIndex = leadingMessageItemCount + briefingItemCount + 2
    val viewsRowItemIndex = leadingMessageItemCount + briefingItemCount + 4
    val focusFirstView = {
        if (hasViews) {
            focusNavigationScope.launch {
                scrollThenFocus(homeListState, viewsRowItemIndex, firstViewFocusRequester)
            }
        }
    }
    val focusFirstCamera = {
        if (cameras.isNotEmpty()) {
            focusNavigationScope.launch {
                scrollThenFocus(homeListState, cameraRowItemIndex, firstCameraFocusRequester)
            }
        }
    }
    val focusHero = {
        if (cameras.isNotEmpty()) {
            focusNavigationScope.launch {
                scrollThenFocus(homeListState, heroItemIndex, initialCameraFocusRequester)
            }
        }
    }
    val focusBriefing = state.briefing.summary?.let {
        {
            focusNavigationScope.launch {
                scrollThenFocus(homeListState, leadingMessageItemCount, briefingFocusRequester)
            }
            Unit
        }
    }
    LaunchedEffect(modesAvailable, state.modes.loadedOnce) {
        if (modesAvailable && !state.modes.loadedOnce) onLoadModes()
    }
    LaunchedEffect(state.modes.statusMessage) {
        if (state.modes.statusMessage != null) {
            delay(5_000)
            onClearModeMessage()
        }
    }
    LaunchedEffect(restoreFocusKey, hasViews, viewsRowItemIndex) {
        if (hasViews && restoreFocusKey?.startsWith("home:view:") == true) {
            homeListState.scrollToItem(viewsRowItemIndex)
        }
    }
    val briefingKey = state.briefing.summary?.entries?.joinToString(separator = ":") {
        it.item.id
    }
    LaunchedEffect(briefingKey) {
        if (briefingKey != null && homeListState.firstVisibleItemIndex <= heroItemIndex) {
            scrollThenFocus(
                homeListState,
                leadingMessageItemCount,
                briefingFocusRequester,
            )
        }
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides KeepVisibleBringIntoViewSpec) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = OpahDesignTokens.ScreenHorizontalMargin,
                vertical = OpahDesignTokens.ScreenVerticalMargin,
            ),
            verticalArrangement = Arrangement.spacedBy(OpahDesignTokens.SpaceMd),
        ) {
        state.modes.errorMessage?.let { message ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ScreenMessage(message, isError = true, modifier = Modifier.weight(1f))
                    SecondaryAction(
                        focusKey = "home:mode-dismiss",
                        label = stringResource(R.string.home_dismiss),
                        onClick = onClearModeMessage,
                    )
                }
            }
        }
        state.modes.statusMessage?.let { message ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ScreenMessage(message, isError = false, modifier = Modifier.weight(1f))
                    if (state.modes.undoAvailable) {
                        SecondaryAction(
                            focusKey = "home:mode-undo",
                            label = stringResource(R.string.home_undo),
                            onClick = onUndoMode,
                            enabled = !state.modes.switching,
                        )
                    }
                }
            }
        }
        if (state.health.messages.isNotEmpty()) {
            item(key = "home-health-exceptions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.health.messages.forEach { message ->
                        ScreenMessage(message, isError = true)
                    }
                }
            }
        }
        state.briefing.summary?.let { briefing ->
            item(key = "home-briefing") {
                // Headline/detail resolved in the current locale at render time
                // (never cached in the ViewModel — see build 43).
                val highlights = pluralStringResource(
                    R.plurals.native_briefing_highlights_cameras,
                    briefing.cameraCount,
                    briefing.cameraCount,
                )
                val briefingDetail = if (briefing.capped) {
                    "$highlights • ${stringResource(R.string.native_briefing_more_available)}"
                } else {
                    highlights
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            RoundedCornerShape(OpahDesignTokens.MediaCornerRadius),
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.native_briefing_headline),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        briefingDetail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PrimaryAction(
                            focusKey = "home:briefing-play",
                            label = stringResource(R.string.home_play_highlights),
                            onClick = onPlayBriefing,
                            enabled = !state.briefing.loading,
                            externalFocusRequester = briefingFocusRequester,
                            onFocused = { onFocusKeyChanged("home:briefing-play") },
                        )
                        SecondaryAction(
                            focusKey = "home:briefing-review",
                            label = stringResource(R.string.home_open_activity),
                            onClick = onReviewBriefing,
                            enabled = !state.briefing.loading,
                            onFocused = { onFocusKeyChanged("home:briefing-review") },
                        )
                        SecondaryAction(
                            focusKey = "home:briefing-dismiss",
                            label = if (state.briefing.loading) stringResource(R.string.home_briefing_saving) else stringResource(R.string.home_dismiss),
                            onClick = onDismissBriefing,
                            enabled = !state.briefing.loading,
                            onFocused = { onFocusKeyChanged("home:briefing-dismiss") },
                        )
                    }
                    state.briefing.errorMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (cameras.isNotEmpty()) {
            item(key = "home-preview") {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    HomeHeroPreview(
                        cameras = cameras,
                        previewState = previewState,
                        previewUpdate = previewUpdate,
                        restoreFocusKey = restoreFocusKey,
                        onFocusRestored = onFocusRestored,
                        initialCameraFocusRequester = initialCameraFocusRequester,
                        onMoveUp = focusBriefing,
                        onMoveDown = focusFirstCamera,
                        onFocusKeyChanged = onFocusKeyChanged,
                        onPlayCamera = onPlayCamera,
                        onOpenActions = { cameraActionsName = it },
                        cachedBitmap = cachedBitmap,
                        refreshBitmap = refreshBitmap,
                        modifier = Modifier
                            .widthIn(max = HOME_HERO_MAX_WIDTH)
                            .heightIn(max = homeHeroMaxHeight)
                            .aspectRatio(16f / 9f),
                    )
                    if (
                        modesAvailable &&
                        modeSwitchAvailable &&
                        state.modes.loadedOnce &&
                        state.modes.errorMessage == null
                    ) {
                        HomeModeAction(
                            activeMode = modeDisplayName(state.modes.activeMode, state.modes.modes),
                            enabled = !state.modes.switching,
                            onClick = { modeChooserVisible = true },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .focusProperties { down = initialCameraFocusRequester },
                        )
                    }
                }
            }
        }
        if (cameras.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 80.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.home_no_cameras), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PrimaryAction(
                        focusKey = "home:restore-cameras",
                        label = stringResource(R.string.home_restore_cameras),
                        onClick = onRestoreHomeDefaults,
                    )
                }
            }
        }
        item(key = "home-cameras-title") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.home_cameras), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                SecondaryAction(
                    focusKey = "home:cameras:view-all",
                    label = stringResource(R.string.home_view_all),
                    onClick = { onOpenCameras("home:cameras:view-all") },
                    onFocused = { onFocusKeyChanged("home:cameras:view-all") },
                )
            }
        }
        item(key = "home-camera-row") {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cardWidth = (maxWidth - 48.dp) / 4
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 3.dp,
                        top = 5.dp,
                        end = 3.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(cameras, key = { _, camera -> camera.name }) { index, camera ->
                        val focusKey = "home:camera:${camera.name}"
                        MediaTile(
                            focusKey = focusKey,
                            restoreFocusKey = restoreFocusKey,
                            onFocusRestored = onFocusRestored,
                            onClick = { onPlayCamera(camera, focusKey) },
                            onLongClick = { cameraActionsName = camera.name },
                            selected = previewState.cameraName.value == camera.name,
                            accessibilityLabel = stringResource(R.string.home_watch_camera, camera.displayName),
                            externalFocusRequester = firstCameraFocusRequester.takeIf { index == 0 },
                            onFocused = {
                                previewUpdate.pendingCameraName = camera.name
                                previewUpdate.job?.cancel()
                                if (previewState.cameraName.value != camera.name) {
                                    previewUpdate.job = previewUpdateScope.launch {
                                        delay(HOME_PREVIEW_SETTLE_MILLIS)
                                        previewState.cameraName.value = camera.name
                                    }
                                }
                                onFocusKeyChanged(it)
                            },
                            modifier = Modifier
                                .width(cardWidth)
                                .redirectDirectionalFocus(Key.DirectionUp, focusHero)
                                .redirectDirectionalFocus(Key.DirectionDown, focusFirstView),
                        ) {
                            Column {
                                CameraSnapshot(
                                    cameraName = camera.name,
                                    cachedBitmap = { cachedBitmap(camera.name) },
                                    refreshBitmap = { refreshBitmap(camera.name, 240) },
                                    refreshMillis = 30_000L,
                                    initialRefreshDelayMillis = index * CAMERA_REFRESH_STAGGER_MS,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                                )
                                Text(
                                    camera.displayName,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (hasViews) {
            item(key = "home-views-title") {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(R.string.home_views_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.home_views_subtitle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item(key = "home-views-row") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 3.dp,
                        top = 5.dp,
                        end = 3.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(views, key = { _, view -> view.key }) { index, view ->
                        val key = "home:view:${view.key}"
                        Column(
                            modifier = Modifier.width(270.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            HomeViewTile(
                                title = view.title,
                                detail = view.detail,
                                focusKey = key,
                                cameraName = view.cameraNames.firstOrNull() ?: cameras.firstOrNull()?.name,
                                onClick = {
                                    when {
                                        view.birdseye -> onOpenBirdseye(key)
                                        view.cameraNames.size <= MAX_CAMERA_GROUP_SIZE ->
                                            onOpenCameraGroup(view.title, view.cameraNames, key)
                                        else -> cameraGroupChoice = CameraGroupChoice(
                                            view.title,
                                            view.cameraNames.toSet(),
                                            key,
                                        )
                                    }
                                },
                                onLongClick = { viewActionsKey = view.key },
                                onFocused = onFocusKeyChanged,
                                restoreFocusKey = restoreFocusKey,
                                onFocusRestored = onFocusRestored,
                                externalFocusRequester = firstViewFocusRequester.takeIf { index == 0 },
                                onMoveUp = focusFirstCamera,
                                cachedBitmap = cachedBitmap,
                                refreshBitmap = refreshBitmap,
                            )
                            if (!view.birdseye) {
                                CameraAction(
                                    label = stringResource(R.string.home_start_monitor_mode),
                                    focusKey = "$key:monitor",
                                    restoreFocusKey = restoreFocusKey,
                                    onFocusRestored = onFocusRestored,
                                    onClick = {
                                        if (view.cameraNames.size <= MAX_CAMERA_GROUP_SIZE) {
                                            onStartMonitor(view.title, view.cameraNames, "$key:monitor")
                                        } else {
                                            cameraGroupChoice = CameraGroupChoice(
                                                view.title,
                                                view.cameraNames.toSet(),
                                                "$key:monitor",
                                            )
                                        }
                                    },
                                    accessibilityLabel = stringResource(R.string.home_start_monitor_with, view.title),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (alerts.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.home_new_alerts), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    SecondaryAction(
                        focusKey = "home:open-alerts",
                        label = stringResource(R.string.home_view_all),
                        onClick = onOpenReview,
                    )
                }
            }
            item {
                ReviewRow(
                    prefix = "home:alert",
                    items = alerts,
                    restoreFocusKey = restoreFocusKey,
                    onFocusRestored = onFocusRestored,
                    onFocused = onFocusKeyChanged,
                    onPlay = onPlayReview,
                    cachedBitmap = cachedReviewBitmap,
                    refreshBitmap = refreshReviewBitmap,
                )
            }
        }
        if (recentActivity.isNotEmpty()) {
            item {
                Text(stringResource(R.string.home_recent_activity), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            item {
                ReviewRow(
                    prefix = "home:detection",
                    items = recentActivity,
                    restoreFocusKey = restoreFocusKey,
                    onFocusRestored = onFocusRestored,
                    onFocused = onFocusKeyChanged,
                    onPlay = onPlayReview,
                    cachedBitmap = cachedReviewBitmap,
                    refreshBitmap = refreshReviewBitmap,
                )
            }
        }
        if (shouldShowHomeRecentActivityEmptyState(state.recentActivityLoaded, alerts.size + recentActivity.size)) {
            item { ScreenMessage(stringResource(R.string.home_no_recent_activity), isError = false) }
        }
        }
    }

    cameraGroupChoice?.let { choice ->
        CameraGroupChooserDialog(
            title = choice.title,
            cameras = snapshot.cameras.filter { it.name in choice.cameraNames },
            onDismiss = { cameraGroupChoice = null },
            onWatch = { selected ->
                cameraGroupChoice = null
                onOpenCameraGroup(choice.title, selected, choice.returnFocusKey)
            },
            onMonitor = { selected ->
                cameraGroupChoice = null
                onStartMonitor(choice.title, selected, choice.returnFocusKey)
            },
            onSave = null,
        )
    }
    cameraActionsName?.let { cameraName ->
        val camera = snapshot.cameras.firstOrNull { it.name == cameraName }
        if (camera == null) {
            cameraActionsName = null
        } else {
            val favoriteIndex = state.settings.favoriteCameraNames.indexOf(camera.name)
            HomeCameraActionsDialog(
                camera = camera,
                favorite = favoriteIndex >= 0,
                canMoveEarlier = favoriteIndex > 0,
                canMoveLater = favoriteIndex >= 0 && favoriteIndex < state.settings.favoriteCameraNames.lastIndex,
                hasControls = snapshot.ptzCameras[camera.name]?.hasControls == true,
                onToggleFavorite = {
                    onToggleFavoriteCamera(camera.name)
                    cameraActionsName = null
                },
                onMove = { direction ->
                    onMoveFavoriteCamera(camera.name, direction)
                    cameraActionsName = null
                },
                onHide = {
                    onHideCamera(camera.name)
                    cameraActionsName = null
                },
                onControls = {
                    cameraActionsName = null
                    onOpenCameraControls(camera)
                },
                onDismiss = { cameraActionsName = null },
            )
        }
    }
    viewActionsKey?.let { viewKey ->
        val favoriteIndex = state.settings.favoriteViewIds.indexOf(viewKey)
        HomeViewActionsDialog(
            title = views.firstOrNull { it.key == viewKey }?.title ?: stringResource(R.string.home_view_fallback),
            favorite = favoriteIndex >= 0,
            canMoveEarlier = favoriteIndex > 0,
            canMoveLater = favoriteIndex >= 0 && favoriteIndex < state.settings.favoriteViewIds.lastIndex,
            onToggleFavorite = {
                onToggleFavoriteView(viewKey)
                viewActionsKey = null
            },
            onMove = { direction ->
                onMoveFavoriteView(viewKey, direction)
                viewActionsKey = null
            },
            onDismiss = { viewActionsKey = null },
        )
    }
    if (modeChooserVisible) {
        ModeChooserDialog(
            modes = state.modes.modes,
            activeMode = state.modes.activeMode,
            onChoose = { name, displayName ->
                modeChooserVisible = false
                if (name != state.modes.activeMode) pendingMode = PendingMode(name, displayName)
            },
            onDismiss = { modeChooserVisible = false },
        )
    }
    pendingMode?.let { mode ->
        ConfirmModeDialog(
            mode = mode,
            switching = state.modes.switching,
            onConfirm = {
                pendingMode = null
                onSwitchMode(mode.name)
            },
            onDismiss = { pendingMode = null },
        )
    }
}

private data class PendingMode(val name: String?, val displayName: String)

@Composable
private fun ModeChooserDialog(
    modes: List<FrigateMode>,
    activeMode: String?,
    onChoose: (String?, String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(modifier = Modifier.width(520.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.home_choose_mode), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_modes_change_behavior), color = MaterialTheme.colorScheme.onSurfaceVariant)
                val defaultModeLabel = stringResource(R.string.home_mode_default)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item(key = "default") {
                        ChoiceRow(
                            focusKey = "home:mode:default",
                            title = defaultModeLabel,
                            selected = activeMode == null,
                            onClick = { onChoose(null, defaultModeLabel) },
                        )
                    }
                    items(modes, key = FrigateMode::name) { mode ->
                        ChoiceRow(
                            focusKey = "home:mode:${mode.name}",
                            title = mode.displayName,
                            selected = activeMode == mode.name,
                            onClick = { onChoose(mode.name, mode.displayName) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmModeDialog(
    mode: PendingMode,
    switching: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(modifier = Modifier.width(520.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.home_switch_to_mode, mode.displayName), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_switch_mode_message), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryAction(
                        focusKey = "home:mode-confirm",
                        label = if (switching) stringResource(R.string.home_switching) else stringResource(R.string.home_switch_mode),
                        onClick = onConfirm,
                        enabled = !switching,
                    )
                    SecondaryAction(
                        focusKey = "home:mode-cancel",
                        label = stringResource(R.string.ha_action_cancel),
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

private data class HomeViewChoice(
    val key: String,
    val title: String,
    val detail: String,
    val cameraNames: List<String>,
    val birdseye: Boolean = false,
)

internal fun homeNewAlerts(items: List<ReviewItem>): List<ReviewItem> =
    items.asSequence()
        .filter { item -> item.severity == ReviewSeverity.ALERT && !item.hasBeenReviewed }
        .take(HOME_ROW_ITEM_LIMIT)
        .toList()

internal fun homeRecentActivity(items: List<ReviewItem>): List<ReviewItem> =
    items.asSequence()
        .filter { item ->
            item.severity == ReviewSeverity.DETECTION ||
                (item.severity == ReviewSeverity.ALERT && item.hasBeenReviewed)
        }
        .take(HOME_ROW_ITEM_LIMIT)
        .toList()

internal fun availableHomeCameraGroups(
    groups: List<CameraGroup>,
    cameras: List<Camera>,
): List<CameraGroup> {
    val availableCameraNames = cameras.mapTo(hashSetOf(), Camera::name)
    return groups.filter { group ->
        group.cameraNames.size >= MIN_CAMERA_GROUP_SIZE &&
            group.cameraNames.all(availableCameraNames::contains)
    }
}

internal fun orderedHomeCameras(
    cameras: List<Camera>,
    favoriteCameraNames: List<String>,
    hiddenCameraNames: Set<String>,
): List<Camera> {
    val favoriteRank = favoriteCameraNames.withIndex().associate { it.value to it.index }
    return cameras.filterNot { it.name in hiddenCameraNames }
        .sortedWith(compareBy<Camera> { favoriteRank[it.name] ?: Int.MAX_VALUE }.thenBy(Camera::order))
}

private fun orderedHomeViews(
    views: List<HomeViewChoice>,
    favoriteViewIds: List<String>,
): List<HomeViewChoice> {
    val favoriteRank = favoriteViewIds.withIndex().associate { it.value to it.index }
    return views.withIndex()
        .sortedWith(
            compareBy<IndexedValue<HomeViewChoice>> { favoriteRank[it.value.key] ?: Int.MAX_VALUE }
                .thenBy(IndexedValue<HomeViewChoice>::index),
        )
        .map(IndexedValue<HomeViewChoice>::value)
}

@Composable
private fun HomeViewTile(
    title: String,
    detail: String,
    focusKey: String,
    cameraName: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: (String) -> Unit,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    externalFocusRequester: FocusRequester?,
    onMoveUp: () -> Unit,
    cachedBitmap: (String) -> Bitmap?,
    refreshBitmap: suspend (String, Int) -> Bitmap?,
) {
    MediaTile(
        focusKey = focusKey,
        accessibilityLabel = "$title, $detail",
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = onFocused,
        restoreFocusKey = restoreFocusKey,
        onFocusRestored = onFocusRestored,
        externalFocusRequester = externalFocusRequester,
        modifier = Modifier
            .width(270.dp)
            .redirectDirectionalFocus(Key.DirectionUp, onMoveUp),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(108.dp)) {
            cameraName?.let { name ->
                CameraSnapshot(
                    cameraName = name,
                    cachedBitmap = { cachedBitmap(name) },
                    refreshBitmap = { refreshBitmap(name, 220) },
                    refreshMillis = 30_000L,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = OpahDesignTokens.MediaOverlayOpacity))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    detail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeModeAction(
    activeMode: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusableSurface(
        focusKey = "home:mode",
        restoreFocusKey = null,
        onFocusRestored = {},
        onClick = onClick,
        enabled = enabled,
        accessibilityLabel = stringResource(R.string.home_change_mode_current, activeMode),
        style = FocusableSurfaceStyle.SECONDARY_ACTION,
        modifier = modifier.size(48.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.ic_mode),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun HomeCameraActionsDialog(
    camera: Camera,
    favorite: Boolean,
    canMoveEarlier: Boolean,
    canMoveLater: Boolean,
    hasControls: Boolean,
    onToggleFavorite: () -> Unit,
    onMove: (Int) -> Unit,
    onHide: () -> Unit,
    onControls: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(modifier = Modifier.width(520.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(camera.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_home_options), color = MaterialTheme.colorScheme.onSurfaceVariant)
                SecondaryAction(
                    focusKey = "home:camera-actions:favorite",
                    label = if (favorite) stringResource(R.string.home_remove_favorite) else stringResource(R.string.home_pin_favorite),
                    onClick = onToggleFavorite,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (favorite) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryAction(
                            focusKey = "home:camera-actions:earlier",
                            label = stringResource(R.string.home_move_earlier),
                            onClick = { onMove(-1) },
                            enabled = canMoveEarlier,
                        )
                        SecondaryAction(
                            focusKey = "home:camera-actions:later",
                            label = stringResource(R.string.home_move_later),
                            onClick = { onMove(1) },
                            enabled = canMoveLater,
                        )
                    }
                }
                if (hasControls) {
                    SecondaryAction(
                        focusKey = "home:camera-actions:controls",
                        label = stringResource(R.string.home_camera_controls),
                        onClick = onControls,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                SecondaryAction(
                    focusKey = "home:camera-actions:hide",
                    label = stringResource(R.string.home_hide_from_home),
                    onClick = onHide,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun HomeViewActionsDialog(
    title: String,
    favorite: Boolean,
    canMoveEarlier: Boolean,
    canMoveLater: Boolean,
    onToggleFavorite: () -> Unit,
    onMove: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(modifier = Modifier.width(480.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_home_options), color = MaterialTheme.colorScheme.onSurfaceVariant)
                SecondaryAction(
                    focusKey = "home:view-actions:favorite",
                    label = if (favorite) stringResource(R.string.home_remove_favorite) else stringResource(R.string.home_pin_favorite),
                    onClick = onToggleFavorite,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (favorite) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryAction(
                            focusKey = "home:view-actions:earlier",
                            label = stringResource(R.string.home_move_earlier),
                            onClick = { onMove(-1) },
                            enabled = canMoveEarlier,
                        )
                        SecondaryAction(
                            focusKey = "home:view-actions:later",
                            label = stringResource(R.string.home_move_later),
                            onClick = { onMove(1) },
                            enabled = canMoveLater,
                        )
                    }
                }
            }
        }
    }
}

internal fun shouldShowHomeRecentActivityEmptyState(loaded: Boolean, itemCount: Int): Boolean =
    loaded && itemCount == 0

@Composable
internal fun CamerasScreen(
    state: Phase0UiState,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onPlayCamera: (Camera, String) -> Unit,
    onOpenControls: (Camera) -> Unit,
    onRetryControls: () -> Unit,
    onCloseControls: () -> Unit,
    onPtzCommand: (PtzCommand) -> Unit,
    onOpenCameraGroup: (String, List<String>, String) -> Unit,
    onStartMonitor: (String, List<String>, String) -> Unit,
    onSaveCameraView: (String, List<String>) -> Unit,
    onDeleteCameraView: (String) -> Unit,
    cachedBitmap: (String) -> Bitmap?,
    refreshBitmap: suspend (String, Int) -> Bitmap?,
) {
    val snapshot = state.snapshot ?: return
    val cameras = snapshot.cameras
    var chooser by remember { mutableStateOf<CameraGroupChoice?>(null) }
    var saveSelection by remember { mutableStateOf<List<String>?>(null) }
    var deleteView by remember { mutableStateOf<SavedCameraView?>(null) }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(stringResource(R.string.home_cameras), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = stringResource(R.string.home_watch_one_or_several),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (cameras.size >= MIN_CAMERA_GROUP_SIZE) {
            Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                Text(
                    text = stringResource(R.string.home_camera_groups),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.home_camera_groups_subtitle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            CameraGroupRow(
                cameras = cameras,
                frigateGroups = snapshot.cameraGroups,
                savedViews = state.settings.savedCameraViews,
                restoreFocusKey = restoreFocusKey,
                onFocusRestored = onFocusRestored,
                onChoose = { chooser = it },
                onOpen = onOpenCameraGroup,
                onMonitor = onStartMonitor,
                onDelete = { deleteView = it },
            )
        }
        Text(
            text = stringResource(R.string.home_all_cameras_section),
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 6.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Box(modifier = Modifier.weight(1f)) {
            CameraGrid(
                cameras = cameras,
                ptzCameras = snapshot.ptzCameras,
                restoreFocusKey = restoreFocusKey,
                onFocusRestored = onFocusRestored,
                onPlayCamera = onPlayCamera,
                onOpenControls = onOpenControls,
                cachedBitmap = cachedBitmap,
                refreshBitmap = refreshBitmap,
            )
        }
    }

    chooser?.let { choice ->
        CameraGroupChooserDialog(
            title = choice.title,
            cameras = cameras.filter { it.name in choice.cameraNames },
            onDismiss = { chooser = null },
            onWatch = { selected ->
                chooser = null
                onOpenCameraGroup(choice.title, selected, choice.returnFocusKey)
            },
            onMonitor = { selected ->
                chooser = null
                onStartMonitor(choice.title, selected, choice.returnFocusKey)
            },
            onSave = { selected ->
                chooser = null
                saveSelection = selected
            },
        )
    }
    saveSelection?.let { selected ->
        SaveCameraViewDialog(
            cameras = cameras,
            selectedCameraNames = selected,
            onDismiss = { saveSelection = null },
            onSave = { name ->
                onSaveCameraView(name, selected)
                saveSelection = null
                chooser = null
            },
        )
    }
    deleteView?.let { view ->
        DeleteCameraViewDialog(
            view = view,
            onDismiss = { deleteView = null },
            onDelete = {
                onDeleteCameraView(view.id)
                deleteView = null
            },
        )
    }

    val controlledCamera = state.ptz.cameraName?.let { cameraName ->
        cameras.firstOrNull { it.name == cameraName }
    }
    val ptzInfo = controlledCamera?.let { snapshot.ptzCameras[it.name] }
    if (controlledCamera != null && ptzInfo != null) {
        PtzControlsDialog(
            camera = controlledCamera,
            info = ptzInfo,
            state = state.ptz,
            onRetry = onRetryControls,
            onClose = onCloseControls,
            onCommand = onPtzCommand,
            cachedBitmap = cachedBitmap,
            refreshBitmap = refreshBitmap,
        )
    }
}

private data class CameraGroupChoice(
    val title: String,
    val cameraNames: Set<String>,
    val returnFocusKey: String,
)

@Composable
private fun CameraGroupRow(
    cameras: List<Camera>,
    frigateGroups: List<CameraGroup>,
    savedViews: List<SavedCameraView>,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onChoose: (CameraGroupChoice) -> Unit,
    onOpen: (String, List<String>, String) -> Unit,
    onMonitor: (String, List<String>, String) -> Unit,
    onDelete: (SavedCameraView) -> Unit,
) {
    val availableNames = cameras.mapTo(mutableSetOf(), Camera::name)
    val cameraLabels = cameras.associate { it.name to it.displayName }
    val availableSavedViews = savedViews.filter { view -> view.cameraNames.all { it in availableNames } }
    val cameraGroupLabel = stringResource(R.string.home_camera_group)
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "dual:create") {
            CameraGroupCard(
                focusKey = "dual:create",
                title = stringResource(R.string.home_watch_together),
                subtitle = stringResource(R.string.home_choose_two_to_four),
                restoreFocusKey = restoreFocusKey,
                onFocusRestored = onFocusRestored,
                onClick = {
                    onChoose(CameraGroupChoice(cameraGroupLabel, availableNames, "dual:create"))
                },
            )
        }
        items(availableSavedViews, key = { "dual:saved:${it.id}" }) { view ->
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                CameraGroupCard(
                    focusKey = "dual:saved:${view.id}",
                    title = view.name,
                    subtitle = view.cameraNames.joinToString(" • ") { cameraLabels[it] ?: it },
                    restoreFocusKey = restoreFocusKey,
                    onFocusRestored = onFocusRestored,
                    onClick = { onOpen(view.name, view.cameraNames, "dual:saved:${view.id}") },
                )
                Row(
                    modifier = Modifier.width(CAMERA_GROUP_CARD_WIDTH),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CameraAction(
                        label = stringResource(R.string.home_monitor_mode),
                        focusKey = "dual:monitor:${view.id}",
                        restoreFocusKey = restoreFocusKey,
                        onFocusRestored = onFocusRestored,
                        onClick = {
                            onMonitor(view.name, view.cameraNames, "dual:monitor:${view.id}")
                        },
                        accessibilityLabel = stringResource(R.string.home_start_monitor_with, view.name),
                        modifier = Modifier.weight(1f),
                    )
                    CameraAction(
                        label = stringResource(R.string.home_remove),
                        focusKey = "dual:remove:${view.id}",
                        restoreFocusKey = restoreFocusKey,
                        onFocusRestored = onFocusRestored,
                        onClick = { onDelete(view) },
                        accessibilityLabel = stringResource(R.string.home_remove_view, view.name),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        items(frigateGroups, key = { "dual:frigate:${it.name}" }) { group ->
            val names = group.cameraNames.filter { it in availableNames }
            if (names.size >= MIN_CAMERA_GROUP_SIZE) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    CameraGroupCard(
                        focusKey = "dual:frigate:${group.name}",
                        title = group.displayName,
                        subtitle = if (names.size <= MAX_CAMERA_GROUP_SIZE) {
                            names.joinToString(" • ") { cameraLabels[it] ?: it }
                        } else {
                            stringResource(R.string.home_cameras_choose_up_to_four, names.size)
                        },
                        restoreFocusKey = restoreFocusKey,
                        onFocusRestored = onFocusRestored,
                        onClick = {
                            if (names.size <= MAX_CAMERA_GROUP_SIZE) {
                                onOpen(group.displayName, names, "dual:frigate:${group.name}")
                            } else {
                                onChoose(
                                    CameraGroupChoice(
                                        group.displayName,
                                        names.toSet(),
                                        "dual:frigate:${group.name}",
                                    ),
                                )
                            }
                        },
                    )
                    CameraAction(
                        label = stringResource(R.string.home_start_monitor_mode),
                        focusKey = "dual:monitor:${group.name}",
                        restoreFocusKey = restoreFocusKey,
                        onFocusRestored = onFocusRestored,
                        onClick = {
                            if (names.size <= MAX_CAMERA_GROUP_SIZE) {
                                onMonitor(
                                    group.displayName,
                                    names,
                                    "dual:monitor:${group.name}",
                                )
                            } else {
                                onChoose(
                                    CameraGroupChoice(
                                        group.displayName,
                                        names.toSet(),
                                        "dual:monitor:${group.name}",
                                    ),
                                )
                            }
                        },
                        accessibilityLabel = stringResource(R.string.home_start_monitor_with, group.displayName),
                        modifier = Modifier.width(CAMERA_GROUP_CARD_WIDTH),
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraGroupCard(
    focusKey: String,
    title: String,
    subtitle: String,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onClick: () -> Unit,
) {
    FocusCard(
        focusKey = focusKey,
        restoreFocusKey = restoreFocusKey,
        onFocusRestored = onFocusRestored,
        onClick = onClick,
        accessibilityLabel = "$title, $subtitle",
        modifier = Modifier
            .width(CAMERA_GROUP_CARD_WIDTH)
            .height(72.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun CameraGroupChooserDialog(
    title: String,
    cameras: List<Camera>,
    onDismiss: () -> Unit,
    onWatch: (List<String>) -> Unit,
    onMonitor: (List<String>) -> Unit,
    onSave: ((List<String>) -> Unit)?,
) {
    var selected by remember(title, cameras) { mutableStateOf(emptyList<String>()) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(760.dp)
                .fillMaxHeight(0.84f)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                text = pluralStringResource(R.plurals.native_camera_selection_count, selected.size, selected.size),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(cameras, key = Camera::name) { camera ->
                    val isSelected = camera.name in selected
                    FocusCard(
                        focusKey = "dual:choose:${camera.name}",
                        restoreFocusKey = null,
                        onFocusRestored = {},
                        onClick = { selected = toggleCameraGroupSelection(selected, camera.name) },
                        selected = isSelected,
                        accessibilityLabel = if (isSelected) {
                            stringResource(R.string.home_camera_selected, camera.displayName)
                        } else {
                            stringResource(R.string.home_camera_not_selected, camera.displayName)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(camera.displayName, fontWeight = FontWeight.Bold)
                            if (isSelected) {
                                Text(stringResource(R.string.home_selected), color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onDismiss) { Text(stringResource(R.string.ha_action_cancel)) }
                Button(
                    onClick = { onWatch(selected) },
                    enabled = selected.size in MIN_CAMERA_GROUP_SIZE..MAX_CAMERA_GROUP_SIZE,
                ) { Text(stringResource(R.string.home_watch)) }
                Button(
                    onClick = { onMonitor(selected) },
                    enabled = selected.size in MIN_CAMERA_GROUP_SIZE..MAX_CAMERA_GROUP_SIZE,
                ) { Text(stringResource(R.string.home_start_monitor_mode)) }
                onSave?.let { save ->
                    Button(
                        onClick = { save(selected) },
                        enabled = selected.size in MIN_CAMERA_GROUP_SIZE..MAX_CAMERA_GROUP_SIZE,
                    ) { Text(stringResource(R.string.home_save_view)) }
                }
            }
        }
    }
}

internal fun toggleCameraGroupSelection(selected: List<String>, cameraName: String): List<String> = when {
    cameraName in selected -> selected - cameraName
    selected.size < MAX_CAMERA_GROUP_SIZE -> selected + cameraName
    else -> selected
}

@Composable
private fun SaveCameraViewDialog(
    cameras: List<Camera>,
    selectedCameraNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val labels = cameras.associate { it.name to it.displayName }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.home_save_camera_view), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                selectedCameraNames.joinToString(" • ") { labels[it] ?: it },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ProductionTvInput(
                label = stringResource(R.string.home_view_name),
                value = name,
                onValueChange = { name = it.take(40) },
                placeholder = stringResource(R.string.home_view_name_hint),
                enabled = true,
                imeAction = ImeAction.Done,
                requestInitialFocus = true,
                inputKey = "dual:view-name",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onDismiss) { Text(stringResource(R.string.ha_action_cancel)) }
                Button(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.home_save)) }
            }
        }
    }
}

@Composable
private fun DeleteCameraViewDialog(
    view: SavedCameraView,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.home_remove_view_title, view.name), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.home_remove_view_message), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onDismiss) { Text(stringResource(R.string.home_keep)) }
                Button(onClick = onDelete) { Text(stringResource(R.string.home_remove)) }
            }
        }
    }
}

@Composable
private fun CameraGrid(
    cameras: List<Camera>,
    ptzCameras: Map<String, CameraPtzInfo>,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onPlayCamera: (Camera, String) -> Unit,
    onOpenControls: (Camera) -> Unit,
    cachedBitmap: (String) -> Bitmap?,
    refreshBitmap: suspend (String, Int) -> Bitmap?,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val cardWidth = (maxWidth - 76.dp) / 3
        LazyRow(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(cameras, key = { _, camera -> camera.name }) { index, camera ->
                Column(
                    modifier = Modifier.width(cardWidth),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val automaticKey = "cameras:auto:${camera.name}"
                    CameraCard(
                        camera = camera,
                        focusKey = automaticKey,
                        restoreFocusKey = restoreFocusKey,
                        onFocusRestored = onFocusRestored,
                        onClick = { onPlayCamera(camera, automaticKey) },
                        cachedBitmap = cachedBitmap,
                        refreshBitmap = refreshBitmap,
                        initialRefreshDelayMillis = index * CAMERA_REFRESH_STAGGER_MS,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (ptzCameras[camera.name]?.hasControls == true) {
                        CameraAction(
                            label = stringResource(R.string.home_controls),
                            focusKey = "cameras:controls:${camera.name}",
                            restoreFocusKey = restoreFocusKey,
                            onFocusRestored = onFocusRestored,
                            onClick = { onOpenControls(camera) },
                            accessibilityLabel = stringResource(R.string.home_control_camera, camera.displayName),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraAction(
    label: String,
    focusKey: String,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onClick: () -> Unit,
    accessibilityLabel: String,
    modifier: Modifier,
) {
    FocusCard(
        focusKey = focusKey,
        restoreFocusKey = restoreFocusKey,
        onFocusRestored = onFocusRestored,
        onClick = onClick,
        accessibilityLabel = accessibilityLabel,
        modifier = modifier,
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            maxLines = 1,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun PtzControlsDialog(
    camera: Camera,
    info: CameraPtzInfo,
    state: PtzUiState,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onCommand: (PtzCommand) -> Unit,
    cachedBitmap: (String) -> Bitmap?,
    refreshBitmap: suspend (String, Int) -> Bitmap?,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val directControlFocusRequester = remember(camera.name) { FocusRequester() }
    val shelfFocusRequester = remember(camera.name) { FocusRequester() }
    var directControlFocused by remember(camera.name) { mutableStateOf(false) }
    var movingCommand by remember(camera.name) { mutableStateOf<PtzCommand?>(null) }
    val connected = state.connection.status == PtzConnectionStatus.CONNECTED
    val ptzInstructions = stringResource(R.string.home_ptz_instructions)
    fun stopMovement() {
        if (movingCommand != null) {
            movingCommand = null
            onCommand(PtzCommand.Stop)
        }
    }
    BackHandler {
        stopMovement()
        onClose()
    }
    DisposableEffect(lifecycleOwner, camera.name, connected) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && connected) onCommand(PtzCommand.Stop)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (connected) onCommand(PtzCommand.Stop)
        }
    }
    LaunchedEffect(camera.name, connected) {
        if (connected) {
            withFrameNanos { }
            directControlFocusRequester.requestFocus()
        }
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.98f))
                .focusRequester(directControlFocusRequester)
                .onFocusChanged { directControlFocused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (!connected || !directControlFocused || !info.canMove) return@onPreviewKeyEvent false
                    val command = when (event.key) {
                        Key.DirectionUp -> PtzCommand.MoveUp
                        Key.DirectionDown -> PtzCommand.MoveDown
                        Key.DirectionLeft -> PtzCommand.MoveLeft
                        Key.DirectionRight -> PtzCommand.MoveRight
                        else -> null
                    }
                    if (command != null) {
                        when (event.type) {
                            KeyEventType.KeyDown -> if (movingCommand == null) {
                                movingCommand = command
                                onCommand(command)
                            }
                            KeyEventType.KeyUp -> stopMovement()
                            else -> Unit
                        }
                        true
                    } else if (
                        event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter)
                    ) {
                        if (movingCommand != null) stopMovement() else shelfFocusRequester.requestFocus()
                        true
                    } else {
                        event.key == Key.DirectionCenter || event.key == Key.Enter
                    }
                }
                .semantics {
                    contentDescription = ptzInstructions
                }
                .focusable(enabled = connected && info.canMove)
                .padding(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 1180.dp),
                horizontalArrangement = Arrangement.spacedBy(30.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1.45f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(camera.displayName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    CameraSnapshot(
                        cameraName = camera.name,
                        cachedBitmap = { cachedBitmap(camera.name) },
                        refreshBitmap = { refreshBitmap(camera.name, 540) },
                        refreshMillis = 1_000L,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                    Text(
                        stringResource(R.string.home_ptz_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (state.connection.status) {
                        PtzConnectionStatus.CONNECTING, PtzConnectionStatus.DISCONNECTED -> {
                            Text(stringResource(R.string.home_getting_controls_ready))
                            Button(onClick = onClose) { Text(stringResource(R.string.home_close)) }
                        }
                        PtzConnectionStatus.FAILED -> {
                            Text(state.connection.message ?: stringResource(R.string.home_ptz_connect_failed))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = onRetry) { Text(stringResource(R.string.home_try_again)) }
                                Button(onClick = onClose) { Text(stringResource(R.string.home_close)) }
                            }
                        }
                        PtzConnectionStatus.CONNECTED -> {
                            PtzConnectedControls(
                                info,
                                state.errorMessage,
                                shelfFocusRequester,
                                onCommand,
                                onClose,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PtzConnectedControls(
    info: CameraPtzInfo,
    errorMessage: String?,
    initialFocusRequester: FocusRequester,
    onCommand: (PtzCommand) -> Unit,
    onClose: () -> Unit,
) {
    Text(stringResource(R.string.home_camera_controls), fontWeight = FontWeight.Bold)
    Button(
        onClick = { onCommand(PtzCommand.Stop) },
        modifier = Modifier.focusRequester(initialFocusRequester),
    ) { Text(stringResource(R.string.home_stop)) }
    if (info.canMove) {
        PtzHoldButton(stringResource(R.string.home_ptz_up), "↑", PtzCommand.MoveUp, onCommand)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PtzHoldButton(stringResource(R.string.home_ptz_left), "←", PtzCommand.MoveLeft, onCommand)
            PtzHoldButton(stringResource(R.string.home_ptz_right), "→", PtzCommand.MoveRight, onCommand)
        }
        PtzHoldButton(stringResource(R.string.home_ptz_down), "↓", PtzCommand.MoveDown, onCommand)
    }
    if (info.canZoom) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PtzHoldButton(stringResource(R.string.home_ptz_zoom_out), stringResource(R.string.home_ptz_zoom_out_label), PtzCommand.ZoomOut, onCommand)
            PtzHoldButton(stringResource(R.string.home_ptz_zoom_in), stringResource(R.string.home_ptz_zoom_in_label), PtzCommand.ZoomIn, onCommand)
        }
    }
    if (info.canFocus) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PtzHoldButton(stringResource(R.string.home_ptz_focus_nearer), stringResource(R.string.home_ptz_focus_out_label), PtzCommand.FocusOut, onCommand)
            PtzHoldButton(stringResource(R.string.home_ptz_focus_farther), stringResource(R.string.home_ptz_focus_in_label), PtzCommand.FocusIn, onCommand)
        }
    }
    if (info.presets.isNotEmpty()) {
        Text(stringResource(R.string.home_saved_positions), fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(info.presets, key = { "preset:$it" }) { preset ->
                Button(onClick = { onCommand(PtzCommand.Preset(preset)) }) {
                    Text(preset.replace('_', ' ').replaceFirstChar(Char::uppercase))
                }
            }
        }
    }
    errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(onClick = onClose) { Text(stringResource(R.string.home_close)) }
}

@Composable
private fun PtzHoldButton(
    accessibilityLabel: String,
    label: String,
    command: PtzCommand,
    onCommand: (PtzCommand) -> Unit,
) {
    var held by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        onDispose {
            if (held) onCommand(PtzCommand.Stop)
        }
    }
    Button(
        onClick = {
            scope.launch {
                onCommand(command)
                delay(PTZ_STEP_MILLIS)
                onCommand(PtzCommand.Stop)
            }
        },
        modifier = Modifier
            .onFocusChanged { focus ->
                if (!focus.isFocused && held) {
                    held = false
                    onCommand(PtzCommand.Stop)
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.key != Key.DirectionCenter && event.key != Key.Enter) return@onPreviewKeyEvent false
                when (event.type) {
                    KeyEventType.KeyDown -> if (!held) {
                        held = true
                        onCommand(command)
                    }
                    KeyEventType.KeyUp -> if (held) {
                        held = false
                        onCommand(PtzCommand.Stop)
                    }
                    else -> Unit
                }
                true
            }
            .semantics { contentDescription = accessibilityLabel },
    ) {
        Text(label)
    }
}

@Composable
private fun CameraCard(
    camera: Camera,
    focusKey: String,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onClick: () -> Unit,
    cachedBitmap: (String) -> Bitmap?,
    refreshBitmap: suspend (String, Int) -> Bitmap?,
    initialRefreshDelayMillis: Long = 0L,
    externalFocusRequester: FocusRequester? = null,
    onFocused: (String) -> Unit = {},
    modifier: Modifier,
) {
    FocusCard(
        focusKey = focusKey,
        restoreFocusKey = restoreFocusKey,
        onFocusRestored = onFocusRestored,
        onClick = onClick,
        accessibilityLabel = stringResource(R.string.home_watch_camera, camera.displayName),
        externalFocusRequester = externalFocusRequester,
        onFocused = onFocused,
        modifier = modifier,
    ) {
        Column {
            CameraSnapshot(
                cameraName = camera.name,
                cachedBitmap = { cachedBitmap(camera.name) },
                refreshBitmap = { refreshBitmap(camera.name, 360) },
                initialRefreshDelayMillis = initialRefreshDelayMillis,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(camera.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.home_watch), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private const val CAMERA_REFRESH_STAGGER_MS = 140L
private const val HOME_PREVIEW_SETTLE_MILLIS = 300L
private const val HOME_HERO_IMAGE_HEIGHT = 720
private const val HOME_HERO_MINIMUM_CACHED_HEIGHT = 600
private val HOME_HERO_MAX_WIDTH = 680.dp
private const val HOME_INITIAL_SHELF_RESERVE_DP = 236
private const val HOME_ROW_ITEM_LIMIT = 8
private const val PTZ_STEP_MILLIS = 350L
private val KeepVisibleBringIntoViewSpec = object : BringIntoViewSpec {}

internal fun homeHeroMaxHeightDp(viewportHeightDp: Int): Int =
    (viewportHeightDp - HOME_INITIAL_SHELF_RESERVE_DP).coerceIn(240, 360)

private fun Modifier.redirectDirectionalFocus(direction: Key, onMove: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.key != direction) return@onPreviewKeyEvent false
        when (event.type) {
            KeyEventType.KeyDown -> {
                if (event.nativeKeyEvent.repeatCount == 0) onMove()
                true
            }
            KeyEventType.KeyUp -> true
            else -> false
        }
    }

private suspend fun scrollThenFocus(
    listState: LazyListState,
    itemIndex: Int,
    focusRequester: FocusRequester,
) {
    listState.scrollToItem(itemIndex)
    repeat(8) {
        withFrameNanos { }
        if (runCatching(focusRequester::requestFocus).getOrDefault(false)) {
            withFrameNanos { }
            listState.scrollToItem(itemIndex)
            return
        }
    }
}

private class HomePreviewUpdate(initialCameraName: String?) {
    var pendingCameraName: String? = initialCameraName
    var job: Job? = null
}

private class HomePreviewState(initialCameraName: String?) {
    val cameraName = mutableStateOf(initialCameraName)

    companion object {
        val Saver = Saver<HomePreviewState, String>(
            save = { state -> state.cameraName.value.orEmpty() },
            restore = { saved -> HomePreviewState(saved.takeIf(String::isNotEmpty)) },
        )
    }
}

@Composable
private fun ReviewRow(
    prefix: String,
    items: List<ReviewItem>,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onFocused: (String) -> Unit = {},
    onPlay: (ReviewItem, String) -> Unit,
    cachedBitmap: (ReviewItem) -> Bitmap?,
    refreshBitmap: suspend (ReviewItem, Int) -> Bitmap?,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cardWidth = (maxWidth - 36.dp) / 3
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(items, key = ReviewItem::id) { item ->
                val focusKey = "$prefix:${item.id}"
                FocusCard(
                    focusKey = focusKey,
                    restoreFocusKey = restoreFocusKey,
                    onFocusRestored = onFocusRestored,
                    onFocused = onFocused,
                    onClick = { onPlay(item, focusKey) },
                    enabled = item.recordingAvailable != false,
                    accessibilityLabel = stringResource(R.string.home_review_accessibility, item.severity.name.lowercase(), item.camera.replace('_', ' ')),
                    modifier = Modifier.width(cardWidth),
                ) {
                    Column {
                        ReviewThumbnail(
                            item = item,
                            imageRevision = 0L,
                            cachedBitmap = { cachedBitmap(item) },
                            refreshBitmap = { refreshBitmap(item, 240) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = item.camera.replace('_', ' ').replaceFirstChar(Char::uppercase),
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = formatReviewTime(item.startTime),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            val description = (item.objects + item.zones).distinct().joinToString(" • ")
                            if (description.isNotBlank()) {
                                Text(
                                    text = description,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    state: Phase0UiState,
    onAppearance: (AppearanceMode) -> Unit,
    onCustomTheme: (CustomThemeColors) -> Unit,
    onStreamPreference: (StreamPreference) -> Unit,
    onPreferRtpTcp: (Boolean) -> Unit,
    onStartMuted: (Boolean) -> Unit,
    onDiagnostics: (Boolean) -> Unit,
    onUpdateRtspRoute: (String, String) -> Unit,
    onOpenDiagnostics: () -> Unit,
    diagnosticsFocusRequester: FocusRequester,
    restoreDiagnosticsFocus: Boolean,
    onDiagnosticsFocusRestored: () -> Unit,
    onSignOut: () -> Unit,
    onForgetServer: () -> Unit,
) {
    val profile = state.activeProfile ?: return
    var rtspHost by rememberSaveable(profile) { mutableStateOf(profile.rtspHostOverride.orEmpty()) }
    var rtspPort by rememberSaveable(profile) { mutableStateOf(profile.rtspPort.toString()) }
    val inputFocusCoordinator = remember { TvInputFocusCoordinator() }
    val saveRtspFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val customThemeVisible = state.settings.appearanceMode == AppearanceMode.CUSTOM
    val supportIndex = if (customThemeVisible) 5 else 4
    LaunchedEffect(restoreDiagnosticsFocus, supportIndex) {
        if (!restoreDiagnosticsFocus) return@LaunchedEffect
        listState.scrollToItem(supportIndex)
        for (attempt in 0 until 8) {
            // LazyColumn may need more than one frame to compose the Support item
            // after returning from the separate Diagnostics page.
            withFrameNanos { }
            if (diagnosticsFocusRequester.requestFocus()) {
                onDiagnosticsFocusRestored()
                break
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.home_settings), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.home_settings_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            SettingsSection(stringResource(R.string.home_appearance), stringResource(R.string.home_appearance_subtitle)) {
                ChoiceRow(
                    values = AppearanceMode.entries,
                    selected = state.settings.appearanceMode,
                    label = { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                    keyPrefix = "settings:appearance",
                    onSelect = onAppearance,
                )
            }
        }
        if (customThemeVisible) {
            item {
                SettingsSection(
                    stringResource(R.string.home_custom_colors),
                    stringResource(R.string.home_custom_colors_subtitle),
                ) {
                    ThemeColorEditor(
                        colors = state.settings.customThemeColors,
                        onChange = onCustomTheme,
                    )
                }
            }
        }
        item {
            SettingsSection(stringResource(R.string.home_default_live_video), stringResource(R.string.home_default_live_video_subtitle)) {
                val automaticLabel = stringResource(R.string.home_stream_automatic)
                val mainLabel = stringResource(R.string.home_stream_main)
                val lowBandwidthLabel = stringResource(R.string.home_stream_low_bandwidth)
                ChoiceRow(
                    values = StreamPreference.entries,
                    selected = state.settings.streamPreference,
                    label = {
                        when (it) {
                            StreamPreference.AUTOMATIC -> automaticLabel
                            StreamPreference.MAIN -> mainLabel
                            StreamPreference.LOW_BANDWIDTH -> lowBandwidthLabel
                        }
                    },
                    keyPrefix = "settings:stream",
                    onSelect = onStreamPreference,
                )
            }
        }
        item {
            SettingsSection(stringResource(R.string.home_live_playback), stringResource(R.string.home_live_playback_subtitle)) {
                SettingToggle(stringResource(R.string.home_prefer_rtp_tcp), state.settings.preferRtpTcp, onPreferRtpTcp)
                SettingToggle(stringResource(R.string.home_start_muted), state.settings.startLiveMuted, onStartMuted)
                SettingToggle(stringResource(R.string.home_show_info_control), state.settings.diagnosticsEnabled, onDiagnostics)
            }
        }
        item {
            SettingsSection(stringResource(R.string.home_support), stringResource(R.string.home_support_subtitle)) {
                FocusCard(
                    focusKey = "settings:diagnostics",
                    restoreFocusKey = null,
                    onFocusRestored = {},
                    onClick = onOpenDiagnostics,
                    selected = false,
                    accessibilityLabel = stringResource(R.string.home_open_diagnostics),
                    externalFocusRequester = diagnosticsFocusRequester,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(stringResource(R.string.home_diagnostics), fontWeight = FontWeight.Bold)
                            Text(
                                stringResource(R.string.home_diagnostics_subtitle),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(stringResource(R.string.home_open), color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }
        item {
            SettingsSection(stringResource(R.string.home_frigate_account), stringResource(R.string.home_frigate_account_subtitle)) {
                ReadOnlyValue(stringResource(R.string.home_server), profile.apiBaseUrl)
                ReadOnlyValue(stringResource(R.string.home_username), profile.username)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onSignOut) { Text(stringResource(R.string.home_sign_out)) }
                    Button(onClick = onForgetServer) { Text(stringResource(R.string.home_forget_server_password)) }
                }
            }
        }
        item {
            SettingsSection(stringResource(R.string.home_rtsp_routing), stringResource(R.string.home_rtsp_routing_settings_subtitle)) {
                ProductionTvInput(
                    label = stringResource(R.string.home_rtsp_host_override),
                    value = rtspHost,
                    onValueChange = { rtspHost = it },
                    placeholder = stringResource(R.string.home_rtsp_host_default_hint),
                    enabled = true,
                    inputKey = SETTINGS_RTSP_HOST_INPUT,
                    focusCoordinator = inputFocusCoordinator,
                    nextInputKey = SETTINGS_RTSP_PORT_INPUT,
                )
                ProductionTvInput(
                    label = stringResource(R.string.home_rtsp_port),
                    value = rtspPort,
                    onValueChange = { rtspPort = it.filter(Char::isDigit) },
                    placeholder = "8554",
                    enabled = true,
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                    inputKey = SETTINGS_RTSP_PORT_INPUT,
                    focusCoordinator = inputFocusCoordinator,
                    previousInputKey = SETTINGS_RTSP_HOST_INPUT,
                    nextFocusRequester = saveRtspFocusRequester,
                )
                Button(
                    onClick = { onUpdateRtspRoute(rtspHost, rtspPort) },
                    modifier = Modifier.focusRequester(saveRtspFocusRequester),
                ) { Text(stringResource(R.string.home_save_rtsp_route)) }
            }
        }
    }
}

@Composable
internal fun AboutScreen(
    connectedServerVersion: String? = null,
    onBack: (() -> Unit)? = null,
    initialFocusRequester: FocusRequester? = null,
) {
    val uriHandler = LocalUriHandler.current
    var repositoryButtonFocused by remember { mutableStateOf(false) }
    var repositoryButtonArmed by remember { mutableStateOf(false) }
    LaunchedEffect(repositoryButtonFocused) {
        repositoryButtonArmed = false
        if (repositoryButtonFocused) {
            // Prevent the D-pad release that selected About from activating the
            // first actionable control as focus moves into the new destination.
            delay(400)
            repositoryButtonArmed = true
        }
    }
    FlatSettingsDetailColumn(
        title = stringResource(R.string.home_about_opah),
        subtitle = stringResource(R.string.home_about_subtitle),
        onBack = onBack,
    ) {
        item(key = "about:text") {
            Text(
                aboutOpahText(LocalContext.current, installedAppVersionLabel(), connectedServerVersion),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "about:open-project") {
            FlatSettingsRow(
                focusKey = "settings:about:open-project",
                title = stringResource(R.string.home_open_project_github),
                value = null,
                enabled = repositoryButtonArmed,
                focusable = true,
                externalFocusRequester = initialFocusRequester,
                onFocusStateChanged = { repositoryButtonFocused = it },
                onClick = { runCatching { uriHandler.openUri(OPAH_REPOSITORY_URL) } },
            )
        }
    }
}

@Composable
internal fun DiagnosticsScreen(
    state: Phase0UiState,
    onRefresh: () -> Unit,
    onBack: (() -> Unit)? = null,
    initialFocusRequester: FocusRequester? = null,
) {
    val snapshot = state.snapshot ?: return
    val device = state.device
    FlatSettingsDetailColumn(
        title = stringResource(R.string.home_device_info),
        subtitle = stringResource(R.string.home_device_info_subtitle),
        onBack = onBack,
    ) {
        item(key = "diagnostics-refresh") {
            FlatSettingsRow(
                focusKey = "settings:advanced:refresh",
                title = if (state.loading) stringResource(R.string.home_refreshing) else stringResource(R.string.home_refresh_device_data),
                value = null,
                enabled = !state.loading,
                focusable = true,
                externalFocusRequester = initialFocusRequester,
                onClick = onRefresh,
            )
        }
        item(key = "diagnostics-device") {
            SettingsSection(
                stringResource(R.string.home_device),
                isFocusable = true,
            ) {
                if (device == null) {
                    Text(stringResource(R.string.home_device_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ReadOnlyValue(stringResource(R.string.home_model), "${device.manufacturer} ${device.model}")
                    ReadOnlyValue(stringResource(R.string.home_android), "${device.androidRelease} (API ${device.apiLevel})")
                    val hardwareDecoderLabel = stringResource(R.string.home_hardware_decoder)
                    val softwareDecoderLabel = stringResource(R.string.home_software_decoder)
                    val noDecoderLabel = stringResource(R.string.home_no_decoder)
                    device.codecs.forEach { codec ->
                        val decoders = codec.decoders.joinToString { decoder ->
                            buildString {
                                append(decoder.name)
                                if (decoder.hardwareAccelerated == true) append(hardwareDecoderLabel)
                                else if (decoder.softwareOnly == true) append(softwareDecoderLabel)
                            }
                        }.ifBlank { noDecoderLabel }
                        ReadOnlyValue(codec.label, decoders)
                    }
                }
            }
        }
        if (snapshot.warnings.isNotEmpty()) {
            item(key = "diagnostics-warnings") {
                SettingsSection(stringResource(R.string.home_warnings), isFocusable = true) {
                    snapshot.warnings.forEach { warning -> ScreenMessage(warning, isError = false) }
                }
            }
        }
    }
}

@Composable
internal fun InformationScreen(
    state: Phase0UiState,
    onLoad: () -> Unit,
    onRefresh: () -> Unit,
    onUpdateLiveRoute: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onForgetServer: () -> Unit,
    onBack: (() -> Unit)? = null,
    initialFocusRequester: FocusRequester? = null,
    initialTabName: String? = null,
) {
    val information = state.information
    val summary = information.summary
    var tabName by rememberSaveable(initialTabName) {
        mutableStateOf(initialTabName ?: InformationTab.PERFORMANCE.name)
    }
    val tab = runCatching { InformationTab.valueOf(tabName) }.getOrDefault(InformationTab.PERFORMANCE)
    val profile = state.activeProfile
    var liveHost by rememberSaveable(profile) { mutableStateOf(profile?.rtspHostOverride.orEmpty()) }
    var livePort by rememberSaveable(profile) { mutableStateOf(profile?.rtspPort?.toString() ?: "8554") }
    val inputFocusCoordinator = remember { TvInputFocusCoordinator() }
    val saveFocusRequester = remember { FocusRequester() }
    LaunchedEffect(state.activeProfile, tab) {
        if (tab != InformationTab.CONNECTION) onLoad()
    }
    FlatSettingsDetailColumn(
        title = stringResource(R.string.home_server),
        subtitle = stringResource(R.string.home_server_subtitle),
        onBack = onBack,
    ) {
        if (tab != InformationTab.CONNECTION) {
            item(key = "information-refresh") {
                FlatSettingsRow(
                    focusKey = "settings:server:refresh",
                    title = if (information.loading) stringResource(R.string.home_refreshing) else stringResource(R.string.home_refresh_server_data),
                    value = null,
                    enabled = !information.loading,
                    focusable = true,
                    onClick = onRefresh,
                )
            }
        }
        item(key = "information-tabs") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InformationTab.entries.forEach { item ->
                    FocusCard(
                        focusKey = "information:tab:${item.name.lowercase()}",
                        restoreFocusKey = null,
                        onFocusRestored = {},
                        onClick = { tabName = item.name },
                        selected = item == tab,
                        accessibilityLabel = stringResource(item.labelRes),
                        modifier = Modifier.width(170.dp),
                        externalFocusRequester = informationTabInitialFocusRequester(
                            candidate = item,
                            selected = tab,
                            requester = initialFocusRequester,
                        ),
                    ) {
                        Text(
                            stringResource(item.labelRes),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                            fontWeight = if (item == tab) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
        when (tab) {
            InformationTab.CONNECTION -> {
                if (profile == null) {
                    item(key = "server-connection-unavailable") {
                        SettingsSection(stringResource(R.string.home_tab_connection), isFocusable = true) {
                            ScreenMessage(stringResource(R.string.home_no_active_connection), isError = false)
                        }
                    }
                } else {
                    item(key = "server-connection-account") {
                        SettingsSection(stringResource(R.string.home_account), stringResource(R.string.home_account_subtitle)) {
                            ReadOnlyValue(stringResource(R.string.home_server), profile.apiBaseUrl)
                            ReadOnlyValue(stringResource(R.string.home_account), profile.username)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                SecondaryAction(
                                    focusKey = "settings:server:connection:sign-out",
                                    label = stringResource(R.string.home_sign_out),
                                    onClick = onSignOut,
                                )
                                SecondaryAction(
                                    focusKey = "settings:server:connection:forget",
                                    label = stringResource(R.string.home_forget_connection),
                                    onClick = onForgetServer,
                                )
                            }
                        }
                    }
                    item(key = "server-connection-live-route") {
                        SettingsSection(stringResource(R.string.home_live_video_route), stringResource(R.string.home_live_video_route_subtitle)) {
                            ProductionTvInput(
                                label = stringResource(R.string.home_live_video_host),
                                value = liveHost,
                                onValueChange = { liveHost = it },
                                placeholder = stringResource(R.string.home_use_same_server),
                                enabled = true,
                                inputKey = "settings:server:live-host",
                                focusCoordinator = inputFocusCoordinator,
                                nextInputKey = "settings:server:live-port",
                            )
                            ProductionTvInput(
                                label = stringResource(R.string.home_live_video_port),
                                value = livePort,
                                onValueChange = { livePort = it.filter(Char::isDigit) },
                                placeholder = "8554",
                                enabled = true,
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                                inputKey = "settings:server:live-port",
                                focusCoordinator = inputFocusCoordinator,
                                previousInputKey = "settings:server:live-host",
                                nextFocusRequester = saveFocusRequester,
                            )
                            Button(
                                onClick = { onUpdateLiveRoute(liveHost, livePort) },
                                modifier = Modifier.focusRequester(saveFocusRequester),
                            ) { Text(stringResource(R.string.home_save_live_video_route)) }
                        }
                    }
                }
            }

            InformationTab.CONFIG -> {
                val configSnapshot = state.snapshot
                if (configSnapshot == null) {
                    item(key = "server-config-unavailable") {
                        SettingsSection(stringResource(R.string.home_tab_config), isFocusable = true) {
                            ScreenMessage(stringResource(R.string.home_server_config_unavailable), isError = false)
                        }
                    }
                } else {
                    item(key = "server-config-frigate") {
                        ServerFrigateConfig(configSnapshot)
                    }
                    item(key = "server-config-birdseye") {
                        ServerBirdseyeConfig(configSnapshot)
                    }
                }
            }

            InformationTab.PERFORMANCE -> {
                item(key = "performance-overview") {
                    PerformanceOverview(
                        summary = summary?.performance,
                        loading = information.loading,
                        errorMessage = information.errorMessage,
                    )
                }
                summary?.performance?.let { performance ->
                    if (performance.accelerators.isNotEmpty()) {
                        item { PerformanceAccelerators(performance) }
                    }
                    if (performance.detectors.isNotEmpty()) {
                        item { PerformanceDetectors(performance) }
                    }
                    if (performance.cameras.isNotEmpty()) {
                        item { PerformanceCameraHeader() }
                        itemsIndexed(
                            items = performance.cameras,
                            key = { _, camera -> camera.cameraName },
                        ) { index, camera -> PerformanceCameraRow(camera, index) }
                    }
                }
            }

            InformationTab.STORAGE -> {
                item(key = "storage-overview") {
                    StorageOverview(
                        summary = summary?.storage,
                        loading = information.loading,
                        errorMessage = information.errorMessage,
                    )
                }
                summary?.storage?.let { storage ->
                    item { CameraStorageHeader() }
                    itemsIndexed(
                        items = storage.cameras,
                        key = { _, camera -> camera.cameraName },
                    ) { index, camera -> CameraStorageRow(camera, index) }
                    if (storage.cameras.isEmpty()) {
                        item { InformationFocusRow(stringResource(R.string.home_no_storage_cameras)) }
                    }
                }
            }

        }
    }
}

@Composable
private fun ServerFrigateConfig(snapshot: DiscoverySnapshot) {
    SettingsSection("Frigate", isFocusable = true) {
        ReadOnlyValue(stringResource(R.string.home_version), snapshot.frigateVersion)
        ReadOnlyValue(stringResource(R.string.home_compatibility), snapshot.versionCompatibility.name.replace('_', ' '))
        ReadOnlyValue(stringResource(R.string.home_role), snapshot.user.role)
        ReadOnlyValue(stringResource(R.string.home_authorized_cameras), snapshot.cameras.size.toString())
    }
}

@Composable
private fun ServerBirdseyeConfig(snapshot: DiscoverySnapshot) {
    val birdseye = snapshot.birdseye
    val birdseyeMetadata = birdseye.streamName?.let(snapshot.streamMetadata::get)
    SettingsSection(
        stringResource(R.string.home_birdseye),
        stringResource(R.string.home_birdseye_subtitle),
        isFocusable = true,
    ) {
        ReadOnlyValue(
            stringResource(R.string.home_birdseye_availability),
            when {
                birdseye.playable -> stringResource(R.string.home_birdseye_ready)
                !birdseye.enabled -> stringResource(R.string.home_birdseye_disabled)
                !birdseye.restreamConfigured -> stringResource(R.string.home_birdseye_restream_disabled)
                birdseye.streamName == null -> stringResource(R.string.home_birdseye_source_not_discovered)
                else -> stringResource(R.string.home_birdseye_source_unavailable)
            },
        )
        ReadOnlyValue(stringResource(R.string.home_birdseye_enabled), if (birdseye.enabled) stringResource(R.string.home_yes) else stringResource(R.string.home_no))
        ReadOnlyValue(stringResource(R.string.home_rtsp_restream), if (birdseye.restreamConfigured) stringResource(R.string.home_configured) else stringResource(R.string.home_not_configured))
        ReadOnlyValue(stringResource(R.string.home_stream_label), birdseye.streamName ?: stringResource(R.string.home_stream_not_discovered))
        birdseyeMetadata?.let { metadata ->
            val video = buildString {
                append(metadata.videoCodec.displayName)
                if (metadata.width != null && metadata.height != null) {
                    append(" ${metadata.width}×${metadata.height}")
                }
            }
            ReadOnlyValue(stringResource(R.string.home_server_video), video)
            ReadOnlyValue(stringResource(R.string.home_server_audio), metadata.audioCodec.displayName)
        }
        Text(
            if (birdseye.playable) {
                stringResource(R.string.home_birdseye_ready_note)
            } else {
                stringResource(R.string.home_birdseye_not_ready_note)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun SavedRecordingsScreen(
    state: Phase0UiState,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onLoad: () -> Unit,
    onSelect: (RecordingExport, String) -> Unit,
    onClose: () -> Unit,
    onPlay: (RecordingExport) -> Unit,
    onDelete: (RecordingExport) -> Unit,
    cachedBitmap: (RecordingExport) -> Bitmap?,
    refreshBitmap: suspend (RecordingExport, Int) -> Bitmap?,
) {
    val snapshot = state.snapshot ?: return
    LaunchedEffect(state.activeProfile, state.exports.loadedOnce) {
        if (!state.exports.loadedOnce) onLoad()
    }
    val selected = state.exports.selectedItemId?.let { selectedId ->
        state.exports.items.firstOrNull { it.id == selectedId }
    }
    if (selected != null) {
        SavedRecordingDetail(
            export = selected,
            cameraLabel = snapshot.authorizedCameraNames[selected.camera]
                ?: snapshot.cameras.firstOrNull { it.name == selected.camera }?.displayName
                ?: selected.camera.replace('_', ' '),
            canDelete = canDeleteSavedRecordings(snapshot.user.role),
            deleting = state.exports.deletingItemId == selected.id,
            errorMessage = state.exports.errorMessage,
            onBack = onClose,
            onPlay = { onPlay(selected) },
            onDelete = { onDelete(selected) },
            cachedBitmap = { cachedBitmap(selected) },
            refreshBitmap = { refreshBitmap(selected, 720) },
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.home_saved), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_saved_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        state.exports.errorMessage?.let { message ->
            item { ScreenMessage(message, isError = true) }
        }
        when {
            state.exports.loading && state.exports.items.isEmpty() ->
                item { ScreenMessage(stringResource(R.string.home_loading_saved), isError = false) }
            state.exports.loadedOnce && state.exports.items.isEmpty() ->
                item { ScreenMessage(stringResource(R.string.home_no_saved_recordings), isError = false) }
            else -> items(state.exports.items, key = RecordingExport::id) { export ->
                val focusKey = "saved:recording:${export.id}"
                SavedRecordingRow(
                    export = export,
                    cameraLabel = snapshot.authorizedCameraNames[export.camera]
                        ?: snapshot.cameras.firstOrNull { it.name == export.camera }?.displayName
                        ?: export.camera.replace('_', ' '),
                    focusKey = focusKey,
                    restoreFocusKey = restoreFocusKey,
                    onFocusRestored = onFocusRestored,
                    onOpen = { onSelect(export, focusKey) },
                    cachedBitmap = { cachedBitmap(export) },
                    refreshBitmap = { refreshBitmap(export, 240) },
                )
            }
        }
    }
}

internal fun canDeleteSavedRecordings(role: String): Boolean = role.equals("admin", ignoreCase = true)

@Composable
private fun SavedRecordingRow(
    export: RecordingExport,
    cameraLabel: String,
    focusKey: String,
    restoreFocusKey: String?,
    onFocusRestored: () -> Unit,
    onOpen: () -> Unit,
    cachedBitmap: () -> Bitmap?,
    refreshBitmap: suspend () -> Bitmap?,
) {
    val title = export.name.replace('_', ' ')
    val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date((export.createdAt * 1_000).toLong()))
    FocusCard(
        focusKey = focusKey,
        restoreFocusKey = restoreFocusKey,
        onFocusRestored = onFocusRestored,
        onClick = onOpen,
        accessibilityLabel = stringResource(R.string.home_recording_details_a11y, title),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SavedRecordingThumbnail(
                export = export,
                cachedBitmap = cachedBitmap,
                refreshBitmap = refreshBitmap,
                modifier = Modifier.size(width = 160.dp, height = 90.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "$cameraLabel • $date",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                if (export.inProgress) stringResource(R.string.home_saving) else stringResource(R.string.home_details),
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SavedRecordingDetail(
    export: RecordingExport,
    cameraLabel: String,
    canDelete: Boolean,
    deleting: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    cachedBitmap: () -> Bitmap?,
    refreshBitmap: suspend () -> Bitmap?,
) {
    var showDeleteConfirmation by rememberSaveable(export.id) { mutableStateOf(false) }
    val initialFocusRequester = remember(export.id) { FocusRequester() }
    BackHandler(onBack = onBack)
    LaunchedEffect(export.id) {
        withFrameNanos { }
        initialFocusRequester.requestFocus()
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.home_recording_details), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(export.name.replace('_', ' '), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            SavedRecordingThumbnail(
                export = export,
                cachedBitmap = cachedBitmap,
                refreshBitmap = refreshBitmap,
                modifier = Modifier.weight(1.65f).aspectRatio(16f / 9f),
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SavedRecordingDetailLine(stringResource(R.string.home_camera), cameraLabel)
                SavedRecordingDetailLine(
                    stringResource(R.string.home_saved),
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(Date((export.createdAt * 1_000).toLong())),
                )
                SavedRecordingDetailLine(stringResource(R.string.home_video), if (export.inProgress) stringResource(R.string.home_still_saving) else stringResource(R.string.home_ready_to_play))
                errorMessage?.let { ScreenMessage(it, isError = true) }
                Spacer(Modifier.weight(1f))
                SafeBackButton(
                    onClick = onBack,
                    initialFocusRequester = initialFocusRequester,
                    label = stringResource(R.string.home_back_to_saved),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = onPlay,
                    enabled = !export.inProgress && !deleting,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.home_play_recording)) }
                if (canDelete && !export.inProgress) {
                    Button(
                        onClick = { showDeleteConfirmation = true },
                        enabled = !deleting,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (deleting) stringResource(R.string.home_deleting) else stringResource(R.string.home_delete_recording)) }
                }
            }
        }
    }
    if (showDeleteConfirmation) {
        DeleteSavedRecordingDialog(
            export = export,
            onDismiss = { showDeleteConfirmation = false },
            onConfirm = {
                showDeleteConfirmation = false
                onDelete()
            },
        )
    }
}

@Composable
internal fun SavedRecordingThumbnail(
    export: RecordingExport,
    cachedBitmap: () -> Bitmap?,
    refreshBitmap: suspend () -> Bitmap?,
    modifier: Modifier,
) {
    var bitmap by remember(export.id, export.thumbnailPath) { mutableStateOf(cachedBitmap()) }
    var unavailable by remember(export.id, export.thumbnailPath) {
        mutableStateOf(export.thumbnailPath == null)
    }
    LaunchedEffect(export.id, export.thumbnailPath) {
        if (export.thumbnailPath != null) {
            val loaded = refreshBitmap()
            if (loaded == null) unavailable = true else bitmap = loaded
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { current ->
            Image(
                bitmap = remember(current) { current.asImageBitmap() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } ?: Text(
            when {
                export.inProgress -> stringResource(R.string.home_preview_preparing)
                unavailable -> stringResource(R.string.home_preview_unavailable)
                else -> stringResource(R.string.home_loading_preview)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SavedRecordingDetailLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DeleteSavedRecordingDialog(
    export: RecordingExport,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val keepRecordingFocusRequester = remember(export.id) { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 440.dp, max = 620.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.error.copy(alpha = 0.55f),
                    RoundedCornerShape(14.dp),
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.home_delete_saved_recording), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.home_delete_recording_warning, export.name.replace('_', ' ')),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(keepRecordingFocusRequester),
                ) { Text(stringResource(R.string.home_keep_recording)) }
                Button(onClick = onConfirm) { Text(stringResource(R.string.home_delete_recording)) }
            }
        }
    }
    LaunchedEffect(export.id) {
        withFrameNanos { }
        keepRecordingFocusRequester.requestFocus()
    }
}

@Composable
private fun PerformanceOverview(
    summary: FrigatePerformanceSummary?,
    loading: Boolean,
    errorMessage: String?,
) {
    val performanceSubtitle = if (summary == null) {
        null
    } else {
        stringResource(R.string.home_performance_subtitle, summary.version, formatUptime(summary.uptimeSeconds))
    }
    SettingsSection(
        title = stringResource(R.string.home_tab_performance),
        subtitle = performanceSubtitle,
        isFocusable = true,
    ) {
        if (summary == null) {
            if (loading) {
                Text(stringResource(R.string.home_loading_performance), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                ScreenMessage(
                    errorMessage ?: stringResource(R.string.home_performance_unavailable),
                    isError = errorMessage != null,
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                InformationMetric(stringResource(R.string.home_camera_fps), formatNumber(summary.cameraFps), Modifier.weight(1f))
                InformationMetric(stringResource(R.string.home_process_fps), formatNumber(summary.processFps), Modifier.weight(1f))
                InformationMetric(stringResource(R.string.home_detection_fps), formatNumber(summary.detectionFps), Modifier.weight(1f))
                InformationMetric(stringResource(R.string.home_skipped_fps), formatNumber(summary.skippedFps), Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                InformationMetric(stringResource(R.string.home_system_cpu), formatPercentOptional(summary.systemCpuPercent), Modifier.weight(1f))
                InformationMetric(stringResource(R.string.home_frigate_workload), formatCpuWorkload(summary.frigateCpuPercent), Modifier.weight(1f))
                InformationMetric(stringResource(R.string.home_frigate_memory), formatPercentOptional(summary.frigateMemoryPercent), Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                InformationMetric(stringResource(R.string.home_detectors), summary.detectors.size.toString(), Modifier.weight(1f))
                InformationMetric(stringResource(R.string.home_accelerators), summary.accelerators.size.toString(), Modifier.weight(1f))
            }
            if (summary.temperatures.isNotEmpty()) {
                Text(
                    summary.temperatures.joinToString("  •  ") {
                        "${it.name}: ${String.format(Locale.getDefault(), "%.1f °C", it.celsius)}"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PerformanceAccelerators(summary: FrigatePerformanceSummary) {
    SettingsSection(stringResource(R.string.home_hardware_acceleration), stringResource(R.string.home_hardware_acceleration_subtitle), isFocusable = true) {
        summary.accelerators.forEach { accelerator ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("${accelerator.kind} • ${accelerator.name}", modifier = Modifier.weight(1.6f), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_accelerator_load, formatPercentOptional(accelerator.usagePercent)), modifier = Modifier.weight(1f))
                Text(stringResource(R.string.home_accelerator_memory, formatPercentOptional(accelerator.memoryPercent)), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PerformanceDetectors(summary: FrigatePerformanceSummary) {
    SettingsSection(stringResource(R.string.home_detectors), stringResource(R.string.home_detectors_subtitle), isFocusable = true) {
        summary.detectors.forEach { detector ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(detector.name, fontWeight = FontWeight.Bold)
                Text(
                    detector.inferenceSpeedMs?.let { String.format(Locale.getDefault(), "%.2f ms", it) }
                        ?: stringResource(R.string.home_not_reported),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PerformanceCameraHeader() {
    SettingsSection(stringResource(R.string.home_cameras), stringResource(R.string.home_cameras_performance_subtitle)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(stringResource(R.string.home_camera), modifier = Modifier.weight(1.8f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_camera_fps), modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_process_fps), modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_detection_fps), modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_skipped_fps), modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PerformanceCameraRow(camera: app.opah.tv.data.model.CameraPerformance, index: Int) {
    var focused by remember(camera.cameraName) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (index % 2 == 0) 0.28f else 0.12f), shape)
            .border(
                if (focused) 3.dp else 1.dp,
                if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f),
                shape,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(camera.displayName, modifier = Modifier.weight(1.8f), fontWeight = FontWeight.Bold)
        Text(formatNumber(camera.cameraFps), modifier = Modifier.weight(1f))
        Text(formatNumber(camera.processFps), modifier = Modifier.weight(1f))
        Text(formatNumber(camera.detectionFps), modifier = Modifier.weight(1f))
        Text(formatNumber(camera.skippedFps), modifier = Modifier.weight(1f))
    }
}

@Composable
private fun InformationMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun StorageOverview(
    summary: RecordingStorageSummary?,
    loading: Boolean,
    errorMessage: String?,
) {
    val volume = summary?.volume
    val visibleUsage = summary?.cameras?.sumOf { it.usageMiB } ?: 0.0
    val remainingUsed = (volume?.usedMiB?.minus(visibleUsage) ?: 0.0).coerceAtLeast(0.0)
    val storageTitle = if (summary == null) {
        stringResource(R.string.home_tab_storage)
    } else {
        stringResource(R.string.home_recording_volume)
    }
    val storageSubtitle = if (volume == null) {
        null
    } else {
        stringResource(
            R.string.home_storage_used_of,
            formatStorage(volume.usedMiB),
            formatStorage(volume.totalMiB),
        )
    }
    SettingsSection(
        title = storageTitle,
        subtitle = storageSubtitle,
        isFocusable = true,
    ) {
        if (summary == null) {
            if (loading) {
                Text(stringResource(R.string.home_loading_storage), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                ScreenMessage(
                    errorMessage ?: stringResource(R.string.home_storage_unavailable),
                    isError = errorMessage != null,
                )
            }
        } else {
            StorageUsageBar(summary, remainingUsed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                StorageMetric(stringResource(R.string.home_camera_recordings), formatStorage(visibleUsage), Modifier.weight(1f))
                StorageMetric(stringResource(R.string.home_other_used), formatStorage(remainingUsed), Modifier.weight(1f))
                StorageMetric(stringResource(R.string.home_available), formatStorage(summary.unusedMiB), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StorageUsageBar(summary: RecordingStorageSummary, remainingUsed: Double) {
    val total = summary.volume.totalMiB.coerceAtLeast(1.0)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        summary.cameras.forEachIndexed { index, camera ->
            if (camera.usageMiB > 0.0) {
                Box(
                    Modifier
                        .weight((camera.usageMiB / total).toFloat().coerceAtLeast(0.0001f))
                        .fillMaxSize()
                        .background(storageColor(index)),
                )
            }
        }
        if (remainingUsed > 0.0) {
            Box(
                Modifier
                    .weight((remainingUsed / total).toFloat().coerceAtLeast(0.0001f))
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)),
            )
        }
        if (summary.unusedMiB > 0.0) {
            Box(
                Modifier
                    .weight((summary.unusedMiB / total).toFloat().coerceAtLeast(0.0001f))
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

@Composable
private fun StorageMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun CameraStorageHeader() {
    SettingsSection(stringResource(R.string.home_cameras), stringResource(R.string.home_storage_subtitle)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(stringResource(R.string.home_camera), modifier = Modifier.weight(1.8f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_tab_storage), modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_total), modifier = Modifier.weight(0.8f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_bandwidth), modifier = Modifier.weight(1.2f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CameraStorageRow(camera: CameraStorageUsage, index: Int) {
    var focused by remember(camera.cameraName) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clip(shape)
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (index % 2 == 0) 0.28f else 0.12f),
                shape,
            )
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
                },
                shape = shape,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1.8f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(11.dp).background(storageColor(index), CircleShape))
            Text(camera.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(formatStorage(camera.usageMiB), modifier = Modifier.weight(1f))
        Text(formatPercent(camera.percentageOfTotal), modifier = Modifier.weight(0.8f))
        Text(stringResource(R.string.home_bandwidth_per_hour, formatStorage(camera.bandwidthMiBPerHour)), modifier = Modifier.weight(1.2f))
    }
}

@Composable
private fun InformationFocusRow(message: String) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(
                if (focused) 3.dp else 1.dp,
                if (focused) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
                shape,
            )
            .padding(14.dp),
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatStorage(valueMiB: Double): String = if (valueMiB >= 1024.0) {
    String.format(Locale.getDefault(), "%.2f GiB", valueMiB / 1024.0)
} else {
    String.format(Locale.getDefault(), "%.0f MiB", valueMiB)
}

private fun formatPercent(value: Double): String =
    String.format(Locale.getDefault(), "%.2f%%", value)

@Composable
private fun formatPercentOptional(value: Double?): String {
    if (value == null) return stringResource(R.string.home_not_reported)
    return String.format(Locale.getDefault(), "%.1f%%", value)
}

@Composable
private fun formatCpuWorkload(value: Double?): String {
    if (value == null) return stringResource(R.string.home_not_reported)
    val coreEquivalents = value / 100.0
    val coreLabel = if (coreEquivalents in 0.995..1.005) {
        stringResource(R.string.home_cpu_core)
    } else {
        stringResource(R.string.home_cpu_cores)
    }
    return String.format(Locale.getDefault(), "%.1f%% • %.2f %s", value, coreEquivalents, coreLabel)
}

private fun formatNumber(value: Double?): String = value?.let {
    String.format(Locale.getDefault(), "%.1f", it)
} ?: "—"

@Composable
private fun formatUptime(seconds: Double?): String {
    if (seconds == null || seconds < 0) return stringResource(R.string.home_uptime_not_reported)
    val totalMinutes = (seconds / 60).toLong()
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes % (24 * 60)) / 60
    val minutes = totalMinutes % 60
    val daysText = if (days > 0) stringResource(R.string.home_uptime_days, days) else null
    val hoursText = if (hours > 0 || days > 0) stringResource(R.string.home_uptime_hours, hours) else null
    val minutesText = stringResource(R.string.home_uptime_minutes, minutes)
    return listOfNotNull(daysText, hoursText, minutesText).joinToString(" ")
}

private fun storageColor(index: Int): Color = STORAGE_COLORS[index % STORAGE_COLORS.size]

private val STORAGE_COLORS = listOf(
    Color(0xFFFF6A45),
    Color(0xFFFFB12E),
    Color(0xFF20D6A4),
    Color(0xFF35A7FF),
    Color(0xFF8B6FE8),
    Color(0xFFFF4F78),
)

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.invoke()
    }
}

@Composable
internal fun SettingsSection(
    title: String,
    subtitle: String? = null,
    isFocusable: Boolean = false,
    initialFocusRequester: FocusRequester? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isFocusable) {
                    Modifier
                        .then(
                            if (initialFocusRequester == null) {
                                Modifier
                            } else {
                                Modifier.focusRequester(initialFocusRequester)
                            },
                        )
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                } else {
                    Modifier
                },
            )
            .background(
                if (focused) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11f)
                else Color.Transparent,
                RoundedCornerShape(8.dp),
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FlatSettingsSectionHeader(title = title, subtitle = subtitle)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

@Composable
internal fun <T> ChoiceRow(
    values: List<T>,
    selected: T,
    label: (T) -> String,
    keyPrefix: String,
    onSelect: (T) -> Unit,
    externalFocusRequester: FocusRequester? = null,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        values.forEachIndexed { index, value ->
            app.opah.tv.ui.ChoiceRow(
                focusKey = "$keyPrefix:$value",
                title = label(value),
                selected = value == selected,
                onClick = { onSelect(value) },
                modifier = Modifier.fillMaxWidth(),
                externalFocusRequester = externalFocusRequester.takeIf { index == 0 },
            )
        }
    }
}

@Composable
internal fun ThemeColorEditor(
    colors: CustomThemeColors,
    onChange: (CustomThemeColors) -> Unit,
) {
    val safeColors = ThemeColorPolicy.sanitize(colors)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.home_quick_styles), fontWeight = FontWeight.Bold)
        CUSTOM_THEME_PRESETS.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { preset ->
                    val presetColors = ThemeColorPolicy.sanitize(preset.colors)
                    ThemePresetCard(
                        preset = preset.copy(colors = presetColors),
                        selected = safeColors == presetColors,
                        onClick = { onChange(presetColors) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(stringResource(R.string.home_make_it_yours), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        ThemeAdjustmentRow(
            focusKey = "settings:theme-adjust:accent-hue",
            label = stringResource(R.string.home_accent_color),
            value = themeHueName(ThemeColorPolicy.toHsl(safeColors.accentArgb).hue),
            swatchArgb = safeColors.accentArgb,
            onDecrease = {
                onChange(safeColors.copy(accentArgb = ThemeColorPolicy.adjustHue(safeColors.accentArgb, -10)))
            },
            onIncrease = {
                onChange(safeColors.copy(accentArgb = ThemeColorPolicy.adjustHue(safeColors.accentArgb, 10)))
            },
        )
        ThemeAdjustmentRow(
            focusKey = "settings:theme-adjust:accent-strength",
            label = stringResource(R.string.home_accent_intensity),
            value = themeIntensityLabel(ThemeColorPolicy.toHsl(safeColors.accentArgb).saturation),
            swatchArgb = safeColors.accentArgb,
            onDecrease = {
                onChange(safeColors.copy(accentArgb = ThemeColorPolicy.adjustSaturation(safeColors.accentArgb, -5)))
            },
            onIncrease = {
                onChange(safeColors.copy(accentArgb = ThemeColorPolicy.adjustSaturation(safeColors.accentArgb, 5)))
            },
        )
        ThemeAdjustmentRow(
            focusKey = "settings:theme-adjust:accent-brightness",
            label = stringResource(R.string.home_accent_brightness),
            value = themeBrightnessLabel(ThemeColorPolicy.toHsl(safeColors.accentArgb).lightness),
            swatchArgb = safeColors.accentArgb,
            onDecrease = {
                onChange(safeColors.copy(accentArgb = ThemeColorPolicy.adjustLightness(safeColors.accentArgb, -5)))
            },
            onIncrease = {
                onChange(safeColors.copy(accentArgb = ThemeColorPolicy.adjustLightness(safeColors.accentArgb, 5)))
            },
        )
        ThemeAdjustmentRow(
            focusKey = "settings:theme-adjust:background-hue",
            label = stringResource(R.string.home_background_tint),
            value = themeHueName(ThemeColorPolicy.toHsl(safeColors.backgroundArgb).hue),
            swatchArgb = safeColors.backgroundArgb,
            onDecrease = {
                onChange(safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustHue(safeColors.backgroundArgb, -10)))
            },
            onIncrease = {
                onChange(safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustHue(safeColors.backgroundArgb, 10)))
            },
        )
        ThemeAdjustmentRow(
            focusKey = "settings:theme-adjust:background-strength",
            label = stringResource(R.string.home_background_intensity),
            value = themeIntensityLabel(ThemeColorPolicy.toHsl(safeColors.backgroundArgb).saturation),
            swatchArgb = safeColors.backgroundArgb,
            onDecrease = {
                onChange(safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustSaturation(safeColors.backgroundArgb, -5)))
            },
            onIncrease = {
                onChange(safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustSaturation(safeColors.backgroundArgb, 5)))
            },
        )
        ThemeAdjustmentRow(
            focusKey = "settings:theme-adjust:background-brightness",
            label = stringResource(R.string.home_background_brightness),
            value = themeBrightnessLabel(ThemeColorPolicy.toHsl(safeColors.backgroundArgb).lightness),
            swatchArgb = safeColors.backgroundArgb,
            onDecrease = {
                onChange(safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustLightness(safeColors.backgroundArgb, -3)))
            },
            onIncrease = {
                onChange(safeColors.copy(backgroundArgb = ThemeColorPolicy.adjustLightness(safeColors.backgroundArgb, 3)))
            },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(safeColors.backgroundArgb), RoundedCornerShape(10.dp))
                .border(
                    1.dp,
                    Color(ThemeColorPolicy.readableForeground(safeColors.backgroundArgb)).copy(alpha = 0.28f),
                    RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.home_preview),
                color = Color(ThemeColorPolicy.readableForeground(safeColors.backgroundArgb)),
                fontWeight = FontWeight.Bold,
            )
            Box(
                modifier = Modifier
                    .background(Color(safeColors.accentArgb), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    stringResource(R.string.home_selected_color),
                    color = Color(ThemeColorPolicy.readableForeground(safeColors.accentArgb)),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun ThemeAdjustmentRow(
    focusKey: String,
    label: String,
    value: String,
    swatchArgb: Int,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    FocusCard(
        focusKey = focusKey,
        restoreFocusKey = null,
        onFocusRestored = {},
        onClick = onIncrease,
        accessibilityLabel = stringResource(R.string.home_theme_change_a11y, label, value),
        modifier = Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onDecrease()
                        true
                    }
                    Key.DirectionRight -> {
                        onIncrease()
                        true
                    }
                    else -> false
                }
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(Color(swatchArgb), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), CircleShape),
            )
            Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.home_theme_change), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun themeHueName(hue: Int): String = when (hue.coerceIn(0, 359)) {
    in 0..14, in 345..359 -> stringResource(R.string.home_hue_red)
    in 15..44 -> stringResource(R.string.home_hue_orange)
    in 45..74 -> stringResource(R.string.home_hue_yellow)
    in 75..104 -> stringResource(R.string.home_hue_lime)
    in 105..149 -> stringResource(R.string.home_hue_green)
    in 150..189 -> stringResource(R.string.home_hue_teal)
    in 190..214 -> stringResource(R.string.home_hue_cyan)
    in 215..254 -> stringResource(R.string.home_hue_blue)
    in 255..284 -> stringResource(R.string.home_hue_indigo)
    in 285..319 -> stringResource(R.string.home_hue_purple)
    else -> stringResource(R.string.home_hue_pink)
}

@Composable
internal fun themeIntensityLabel(saturation: Int): String = when (saturation.coerceIn(0, 100)) {
    in 0..24 -> stringResource(R.string.home_intensity_muted)
    in 25..69 -> stringResource(R.string.home_intensity_balanced)
    else -> stringResource(R.string.home_intensity_vivid)
}

@Composable
internal fun themeBrightnessLabel(lightness: Int): String = when (lightness.coerceIn(0, 100)) {
    in 0..19 -> stringResource(R.string.home_brightness_very_dark)
    in 20..39 -> stringResource(R.string.home_brightness_dark)
    in 40..59 -> stringResource(R.string.home_brightness_medium)
    in 60..79 -> stringResource(R.string.home_brightness_bright)
    else -> stringResource(R.string.home_brightness_very_bright)
}

private data class ThemePreset(
    val label: String,
    @StringRes val labelRes: Int,
    val colors: CustomThemeColors,
)

private val CUSTOM_THEME_PRESETS = listOf(
    ThemePreset("Coral", R.string.home_preset_coral, CustomThemeColors(0xFFFF7048.toInt(), 0xFF07111F.toInt())),
    ThemePreset("Ocean", R.string.home_preset_ocean, CustomThemeColors(0xFF53B7FF.toInt(), 0xFF071522.toInt())),
    ThemePreset("Forest", R.string.home_preset_forest, CustomThemeColors(0xFF65D68A.toInt(), 0xFF08170F.toInt())),
    ThemePreset("Plum", R.string.home_preset_plum, CustomThemeColors(0xFFD29BFF.toInt(), 0xFF180D20.toInt())),
    ThemePreset("Sunset", R.string.home_preset_sunset, CustomThemeColors(0xFFFFB454.toInt(), 0xFF211108.toInt())),
    ThemePreset("Slate", R.string.home_preset_slate, CustomThemeColors(0xFF7DD8D2.toInt(), 0xFF11171A.toInt())),
)

@Composable
private fun ThemePresetCard(
    preset: ThemePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    FocusCard(
        focusKey = "settings:theme-preset:${preset.label.lowercase()}",
        restoreFocusKey = null,
        onFocusRestored = {},
        onClick = onClick,
        selected = selected,
        accessibilityLabel = stringResource(R.string.home_preset_colors_a11y, stringResource(preset.labelRes)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(Color(preset.colors.backgroundArgb), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(Color(preset.colors.accentArgb), CircleShape),
                )
            }
            Text(
                stringResource(preset.labelRes),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

@Composable
internal fun SettingToggle(
    label: String,
    value: Boolean,
    onChange: (Boolean) -> Unit,
    externalFocusRequester: FocusRequester? = null,
    enabled: Boolean = true,
) {
    SettingsRow(
        focusKey = "settings:toggle:$label",
        title = label,
        value = if (value) stringResource(R.string.native_state_on) else stringResource(R.string.native_state_off),
        onClick = { onChange(!value) },
        enabled = enabled,
        selected = value,
        externalFocusRequester = externalFocusRequester,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ReadOnlyValue(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(140.dp))
        Text(value, modifier = Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatReviewTime(epochSeconds: Double): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        .format(Date((epochSeconds * 1_000.0).toLong()))
