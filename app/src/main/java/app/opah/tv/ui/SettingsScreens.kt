package app.opah.tv.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.opah.tv.BuildConfig
import app.opah.tv.data.model.AppearanceMode
import app.opah.tv.data.model.WallpaperMode
import app.opah.tv.data.model.CustomThemeColors
import app.opah.tv.data.model.StreamPreference
import app.opah.tv.data.model.AppSettings
import app.opah.tv.data.model.BlurredScrimDefaults
import android.app.Activity
import app.opah.tv.R
import app.opah.tv.data.model.LanguagePreference
import app.opah.tv.data.model.StartupTarget
import app.opah.tv.data.model.StartupTargetKind
import app.opah.tv.data.update.AppVersion
import app.opah.tv.privacy.PinScope
import app.opah.tv.notifications.AlertMode
import app.opah.tv.notifications.NotificationPrivacy
import app.opah.tv.notifications.android.TvAlertDeliveryStatus
import app.opah.tv.notifications.android.TvAlertOverlayHorizontalPosition
import app.opah.tv.notifications.android.TvAlertOverlayImageSize
import app.opah.tv.notifications.android.TvAlertOverlayVerticalPosition
import app.opah.tv.notifications.android.TV_ALERT_OVERLAY_MAX_DISPLAY_SECONDS
import app.opah.tv.notifications.android.TV_ALERT_OVERLAY_MIN_DISPLAY_SECONDS
import app.opah.tv.awareness.AwarenessReviewSeverity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class SettingsPage(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
) {
    MAIN(R.string.settings_page_main, R.string.settings_page_main_desc),
    UPDATE(R.string.settings_page_update, R.string.settings_page_update_desc),
    APPEARANCE(R.string.settings_page_appearance, R.string.settings_page_appearance_desc),
    LANGUAGE(R.string.settings_page_language, R.string.settings_page_language_desc),
    PLAYBACK(R.string.settings_page_playback, R.string.settings_page_playback_desc),
    PLAYBACK_TEST(R.string.settings_page_playback_test, R.string.settings_page_playback_test_desc),
    CAMERA_DIAGNOSTICS(R.string.settings_page_camera_diagnostics, R.string.settings_page_camera_diagnostics_desc),
    TV_ALERTS(R.string.settings_page_tv_alerts, R.string.settings_page_tv_alerts_desc),
    PRIVACY(R.string.settings_page_privacy, R.string.settings_page_privacy_desc),
    STARTUP(R.string.settings_page_startup, R.string.settings_page_startup_desc),
    CONNECTION(R.string.settings_page_connection, R.string.settings_page_connection_desc),
    SYSTEM(R.string.settings_page_system, R.string.settings_page_system_desc),
    ADVANCED(R.string.settings_page_advanced, R.string.settings_page_advanced_desc),
    ABOUT(R.string.settings_page_about, R.string.settings_page_about_desc),
    // DEV-ONLY DEBUG SECTION — remove before final release.
    DEV(R.string.settings_page_dev, R.string.settings_page_dev_desc),
}

internal val SETTINGS_PAGE_ORDER = listOf(
    SettingsPage.APPEARANCE,
    SettingsPage.LANGUAGE,
    SettingsPage.PLAYBACK,
    SettingsPage.TV_ALERTS,
    SettingsPage.PRIVACY,
    SettingsPage.STARTUP,
    SettingsPage.SYSTEM,
    SettingsPage.UPDATE,
    SettingsPage.ADVANCED,
    SettingsPage.ABOUT,
) + if (BuildConfig.DEV_SECTION_ENABLED) {
    // DEV-ONLY DEBUG SECTION — gated by the DEV_SECTION_ENABLED build
    // flag (build.gradle.kts): set it to true to bring the Dev section
    // back. Dev stays last so it never displaces a shipping category.
    listOf(SettingsPage.DEV)
} else {
    emptyList()
}

@Composable
internal fun SettingsHubScreen(
    update: AppUpdateUiState,
    settings: AppSettings,
    privacy: PrivacyUiState,
    tvAlerts: TvAlertsUiState,
    restorePage: SettingsPage?,
    initialFocusRequester: FocusRequester,
    onFocusRestored: () -> Unit,
    onOpen: (SettingsPage) -> Unit,
) {
    FlatSettingsDetailColumn(
        title = stringResource(R.string.native_settings),
        subtitle = stringResource(R.string.native_make_opah_work_the_way_you_want),
        onBack = null,
    ) {
        items(SETTINGS_PAGE_ORDER, key = SettingsPage::name) { page ->
            val focusKey = "settings:${page.name.lowercase()}"
            FlatSettingsRow(
                focusKey = focusKey,
                title = stringResource(page.labelRes),
                value = settingsPageValue(page, update, settings, privacy, tvAlerts),
                restoreFocusKey = restorePage?.let { "settings:${it.name.lowercase()}" },
                onFocusRestored = onFocusRestored,
                onClick = { onOpen(page) },
                accessibilityLabel = settingsPageAccessibilityLabel(page, update.updateAvailable),
                externalFocusRequester = initialFocusRequester.takeIf { page == SettingsPage.UPDATE },
            )
        }
    }
}

@Composable
private fun settingsPageValue(
    page: SettingsPage,
    update: AppUpdateUiState,
    settings: AppSettings,
    privacy: PrivacyUiState,
    tvAlerts: TvAlertsUiState,
): String? = when (page) {
    SettingsPage.UPDATE -> when {
        update.updateAvailable -> stringResource(R.string.settings_ready)
        update.checking -> stringResource(R.string.settings_checking)
        update.errorKind != null -> stringResource(R.string.settings_check_failed)
        update.checkedOnce -> stringResource(R.string.native_current)
        settings.automaticUpdateChecksEnabled -> stringResource(R.string.settings_will_check)
        else -> stringResource(R.string.settings_manual)
    }
    SettingsPage.APPEARANCE -> when (settings.appearanceMode) {
        AppearanceMode.SYSTEM -> stringResource(R.string.native_appearance_mode_system)
        AppearanceMode.DARK -> stringResource(R.string.native_appearance_mode_dark)
        AppearanceMode.LIGHT -> stringResource(R.string.native_appearance_mode_light)
        AppearanceMode.CUSTOM -> stringResource(R.string.native_custom)
    }
    SettingsPage.LANGUAGE -> when (settings.languagePreference) {
        LanguagePreference.SYSTEM -> stringResource(R.string.native_language_system)
        LanguagePreference.ENGLISH -> stringResource(R.string.native_language_english)
        LanguagePreference.CHINESE -> stringResource(R.string.native_language_chinese)
    }
    SettingsPage.PLAYBACK -> when (settings.streamPreference) {
        StreamPreference.AUTOMATIC -> stringResource(R.string.home_stream_automatic)
        StreamPreference.MAIN -> stringResource(R.string.home_stream_main)
        StreamPreference.LOW_BANDWIDTH -> stringResource(R.string.home_stream_low_bandwidth)
    }
    SettingsPage.TV_ALERTS -> when {
        tvAlerts.loading -> stringResource(R.string.native_loading)
        !tvAlerts.available -> stringResource(R.string.native_unavailable)
        tvAlerts.enabled -> stringResource(R.string.native_state_on)
        else -> stringResource(R.string.native_state_off)
    }
    SettingsPage.PRIVACY -> when {
        privacy.loading -> stringResource(R.string.native_loading)
        !privacy.available -> stringResource(R.string.native_unavailable)
        privacy.pinConfigured -> stringResource(R.string.settings_pin_on)
        else -> stringResource(R.string.native_state_off)
    }
    SettingsPage.STARTUP -> startupTargetLabel(LocalContext.current, settings.startupTarget, settings)
    SettingsPage.CONNECTION -> stringResource(R.string.native_connected)
    SettingsPage.SYSTEM -> stringResource(R.string.settings_status)
    SettingsPage.ADVANCED,
    SettingsPage.ABOUT,
    SettingsPage.MAIN,
    SettingsPage.PLAYBACK_TEST,
    SettingsPage.CAMERA_DIAGNOSTICS,
    // DEV-ONLY DEBUG SECTION — gated by DEV_SECTION_ENABLED; only
    // reachable when the flag is true (DEV is not in
    // SETTINGS_PAGE_ORDER otherwise).
    SettingsPage.DEV,
    -> null
}

@Composable
internal fun TvAlertsSettingsScreen(
    state: Phase0UiState,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onMode: (AlertMode) -> Unit,
    onPrivacy: (NotificationPrivacy) -> Unit,
    onSignificantMotion: (Boolean) -> Unit,
    onCustomSeverity: (AwarenessReviewSeverity, Boolean) -> Unit,
    onAllCameras: () -> Unit,
    onCamera: (String, Boolean) -> Unit,
    onAnyLabel: () -> Unit,
    onLabel: (String, Boolean) -> Unit,
    onAnyZone: () -> Unit,
    onZone: (String, Boolean) -> Unit,
    onAnyIdentity: () -> Unit,
    onIdentity: (String, Boolean) -> Unit,
    onAnyPlate: () -> Unit,
    onPlate: (String, Boolean) -> Unit,
    onSchedule: (TvAlertSchedulePreset) -> Unit,
    onScheduleWindow: (Int, Int) -> Unit,
    onAnyMode: () -> Unit,
    onModeFilter: (String, Boolean) -> Unit,
    onMinimumThreatLevel: (Int?) -> Unit,
    onSnooze: (Int) -> Unit,
    onSnoozeUntilTomorrow: () -> Unit,
    onSnoozeUntilModeChanges: () -> Unit,
    onClearSnooze: () -> Unit,
    onTestAlert: (Boolean) -> Unit,
    onOverlayVerticalPosition: (TvAlertOverlayVerticalPosition) -> Unit,
    onOverlayHorizontalPosition: (TvAlertOverlayHorizontalPosition) -> Unit,
    onOverlayImageSize: (TvAlertOverlayImageSize) -> Unit,
    onOverlayDisplayDurationSeconds: (Int) -> Unit,
    onInteractiveFrigateAlerts: (Boolean) -> Unit,
    onOpenAndroidSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onLoadModes: () -> Unit,
    onRefreshDeliveryStatus: () -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    LaunchedEffect(Unit) { onLoadModes() }
    val alerts = state.tvAlerts
    val onScreenAlertsEnabled = alerts.overlaySettings.displayDurationSeconds > 0
    var editingScheduleTime by rememberSaveable { mutableStateOf<AlertScheduleTime?>(null) }
    LaunchedEffect(alerts.available, alerts.enabled) {
        if (alerts.available && alerts.enabled) onRefreshDeliveryStatus()
    }
    val recentItems = (state.review.items + state.snapshot?.recentReviewItems.orEmpty())
        .distinctBy { it.id }
    val labelOptions = recentItems.flatMap { it.objects }
        .distinct().sorted().take(MAX_ALERT_FILTER_OPTIONS)
    val zoneOptions = recentItems.flatMap { it.zones }
        .distinct().sorted().take(MAX_ALERT_FILTER_OPTIONS)
    val identityOptions = recentItems.flatMap { it.subLabels }
        .distinct().sorted().take(MAX_ALERT_FILTER_OPTIONS)
    val plateOptions = recentItems.flatMap { item ->
        item.linkedEvents.mapNotNull { event -> event.recognizedLicensePlate }
    }.distinct().sorted().take(MAX_ALERT_FILTER_OPTIONS)
    SettingsDetailColumn(
        title = stringResource(R.string.native_tv_alerts),
        subtitle = stringResource(R.string.settings_see_selected_frigate_activity_while_another_tv_a),
        onBack = onBack,
    ) {
        SettingsSection(
            title = stringResource(R.string.settings_how_it_works),
            subtitle = stringResource(R.string.settings_opah_connects_directly_to_frigate_without_a_clou),
        ) {
            Text(
                stringResource(R.string.settings_opah_shows_a_small_alert_card),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when {
            alerts.loading -> SettingsItem {
                ScreenMessage(stringResource(R.string.native_loading_tv_alert_settings), isError = false)
            }
            !alerts.available -> SettingsItem {
                ScreenMessage(
                    alerts.errorMessage ?: stringResource(R.string.native_tv_alerts_are_unavailable),
                    isError = true,
                )
            }
            else -> {
                SettingsSection(
                    stringResource(R.string.settings_on_screen_alerts),
                    when {
                        !onScreenAlertsEnabled -> stringResource(R.string.native_state_off)
                        alerts.overlayPermissionGranted -> stringResource(R.string.settings_allowed_by_android)
                        else -> stringResource(R.string.settings_permission_required)
                    },
                ) {
                    SettingToggle(label = stringResource(R.string.native_interactive_frigate_alerts), value = alerts.overlaySettings.interactiveFrigateAlerts,
                        onChange = onInteractiveFrigateAlerts)
                    Text(stringResource(R.string.native_use_the_remote_to_act_on_alerts_remote_control_m),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        stringResource(R.string.settings_choose_how_long_each_alert_stays_on_screen),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AlertTimePartRow(
                        focusKey = "settings:tv-alerts:overlay-display-time",
                        label = stringResource(R.string.native_notification_display_time),
                        value = tvAlertOverlayDisplayDurationLabel(
                            LocalContext.current,
                            alerts.overlaySettings.displayDurationSeconds,
                        ),
                        onPrevious = {
                            onOverlayDisplayDurationSeconds(
                                adjustTvAlertOverlayDisplayDuration(
                                    alerts.overlaySettings.displayDurationSeconds,
                                    -1,
                                ),
                            )
                        },
                        onNext = {
                            onOverlayDisplayDurationSeconds(
                                adjustTvAlertOverlayDisplayDuration(
                                    alerts.overlaySettings.displayDurationSeconds,
                                    1,
                                ),
                            )
                        },
                        externalFocusRequester = initialFocusRequester.takeIf {
                            !onScreenAlertsEnabled && !alerts.overlayPermissionGranted
                        },
                    )
                    Text(
                        stringResource(R.string.settings_at_0_seconds_opah_skips_the_on_screen_alert_but),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (onScreenAlertsEnabled && alerts.overlayPermissionGranted) {
                        Text(
                            stringResource(R.string.settings_opah_can_show_a_compact_alert_without_taking_con),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (onScreenAlertsEnabled) {
                        Text(
                            stringResource(R.string.settings_android_opens_a_list_of_apps_choose_opah_then_al),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SecondaryAction(
                            focusKey = "settings:tv-alerts:overlay",
                            label = stringResource(R.string.settings_open_android_display_settings),
                            onClick = onOpenOverlaySettings,
                            externalFocusRequester = initialFocusRequester.takeIf {
                                onScreenAlertsEnabled && !alerts.overlayPermissionGranted
                            },
                        )
                    }
                    // ChoiceRow's label is a plain (T) -> String lambda, so resolve
                    // the option labels here in the composable body first.
                    val overlayTopLabel = stringResource(R.string.tv_alert_overlay_top)
                    val overlayBottomLabel = stringResource(R.string.tv_alert_overlay_bottom)
                    val overlayLeftLabel = stringResource(R.string.tv_alert_overlay_left)
                    val overlayCenterLabel = stringResource(R.string.tv_alert_overlay_center)
                    val overlayRightLabel = stringResource(R.string.tv_alert_overlay_right)
                    val overlaySmallLabel = stringResource(R.string.tv_alert_overlay_small)
                    val overlayMediumLabel = stringResource(R.string.tv_alert_overlay_medium)
                    val overlayLargeLabel = stringResource(R.string.tv_alert_overlay_large)
                    Text(stringResource(R.string.settings_location), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    ChoiceRow(
                        values = TvAlertOverlayVerticalPosition.entries,
                        selected = alerts.overlaySettings.verticalPosition,
                        label = { position ->
                            when (position) {
                                TvAlertOverlayVerticalPosition.TOP -> overlayTopLabel
                                TvAlertOverlayVerticalPosition.BOTTOM -> overlayBottomLabel
                            }
                        },
                        keyPrefix = "settings:tv-alerts:overlay-vertical",
                        onSelect = onOverlayVerticalPosition,
                    )
                    ChoiceRow(
                        values = TvAlertOverlayHorizontalPosition.entries,
                        selected = alerts.overlaySettings.horizontalPosition,
                        label = { position ->
                            when (position) {
                                TvAlertOverlayHorizontalPosition.LEFT -> overlayLeftLabel
                                TvAlertOverlayHorizontalPosition.CENTER -> overlayCenterLabel
                                TvAlertOverlayHorizontalPosition.RIGHT -> overlayRightLabel
                            }
                        },
                        keyPrefix = "settings:tv-alerts:overlay-horizontal",
                        onSelect = onOverlayHorizontalPosition,
                    )
                    Text(stringResource(R.string.settings_image_size), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    ChoiceRow(
                        values = TvAlertOverlayImageSize.entries,
                        selected = alerts.overlaySettings.imageSize,
                        label = { size ->
                            when (size) {
                                TvAlertOverlayImageSize.SMALL -> overlaySmallLabel
                                TvAlertOverlayImageSize.MEDIUM -> overlayMediumLabel
                                TvAlertOverlayImageSize.LARGE -> overlayLargeLabel
                            }
                        },
                        keyPrefix = "settings:tv-alerts:overlay-image-size",
                        onSelect = onOverlayImageSize,
                    )
                    Text(
                        stringResource(R.string.settings_image_size_applies_only_when_an_alert_includes_a),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                SettingsSection(stringResource(R.string.settings_status), if (alerts.enabled) stringResource(R.string.settings_tv_alerts_are_on) else stringResource(R.string.settings_tv_alerts_are_off)) {
                    SettingToggle(
                        label = stringResource(R.string.native_tv_alerts),
                        value = alerts.enabled,
                        onChange = { enabled -> if (enabled) onEnable() else onDisable() },
                        externalFocusRequester = initialFocusRequester.takeIf {
                            alerts.overlayPermissionGranted
                        },
                    )
                }

                SettingsSection(stringResource(R.string.native_activity_title), stringResource(R.string.settings_important_activity_is_the_recommended_starting_p)) {
                    AlertMode.entries.forEach { mode ->
                        ChoiceRow(
                            focusKey = "settings:tv-alerts:mode:${mode.name}",
                            title = alertModeLabel(mode),
                            selected = if (alerts.enabled) alerts.mode == mode else mode == AlertMode.OFF,
                            onClick = { onMode(mode) },
                        )
                    }
                }

                if (alerts.mode == AlertMode.ALL_DETECTED_ACTIVITY || alerts.mode == AlertMode.CUSTOM) {
                    SettingsSection(
                        stringResource(R.string.native_significant_motion),
                        stringResource(R.string.native_off_by_default_because_ordinary_motion_can_be_fr),
                    ) {
                        SettingToggle(
                            label = stringResource(R.string.native_include_significant_motion),
                            value = alerts.significantMotionEnabled,
                            onChange = onSignificantMotion,
                        )
                    }
                }

                if (alerts.mode == AlertMode.CUSTOM) {
                    SettingsSection(stringResource(R.string.settings_custom_severity), stringResource(R.string.native_choose_the_activity_you_want_to_see)) {
                        SettingToggle(
                            label = stringResource(R.string.native_important_alerts),
                            value = AwarenessReviewSeverity.ALERT in alerts.customSeverities,
                            onChange = { onCustomSeverity(AwarenessReviewSeverity.ALERT, it) },
                        )
                        SettingToggle(
                            label = stringResource(R.string.native_detections),
                            value = AwarenessReviewSeverity.DETECTION in alerts.customSeverities,
                            onChange = { onCustomSeverity(AwarenessReviewSeverity.DETECTION, it) },
                        )
                    }

                    state.snapshot?.cameras?.takeIf(List<*>::isNotEmpty)?.let { cameras ->
                        SettingsSection(stringResource(R.string.native_cameras), stringResource(R.string.native_all_cameras_are_included_until_you_choose_specif)) {
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:camera:any",
                                title = stringResource(R.string.native_all_cameras),
                                selected = alerts.cameraIds.isEmpty(),
                                onClick = onAllCameras,
                            )
                            cameras.forEach { camera ->
                                SettingToggle(
                                    label = camera.displayName,
                                    value = camera.name in alerts.cameraIds,
                                    onChange = { onCamera(camera.name, it) },
                                )
                            }
                        }
                    }

                    if (labelOptions.isNotEmpty()) {
                        SettingsSection(stringResource(R.string.native_object_labels), stringResource(R.string.settings_uses_literal_labels_already_seen_by_this_tv)) {
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:label:any",
                                title = stringResource(R.string.native_any_object),
                                selected = alerts.labels.isEmpty(),
                                onClick = onAnyLabel,
                            )
                            labelOptions.forEach { label ->
                                SettingToggle(
                                    label = label.replace('_', ' '),
                                    value = label in alerts.labels,
                                    onChange = { onLabel(label, it) },
                                )
                            }
                        }
                    }

                    if (zoneOptions.isNotEmpty()) {
                        SettingsSection(stringResource(R.string.native_zones_2), stringResource(R.string.settings_uses_literal_zones_already_seen_by_this_tv)) {
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:zone:any",
                                title = stringResource(R.string.native_any_zone),
                                selected = alerts.zones.isEmpty(),
                                onClick = onAnyZone,
                            )
                            zoneOptions.forEach { zone ->
                                SettingToggle(
                                    label = zone.replace('_', ' '),
                                    value = zone in alerts.zones,
                                    onChange = { onZone(zone, it) },
                                )
                            }
                        }
                    }

                    if (identityOptions.isNotEmpty()) {
                        SettingsSection(
                            stringResource(R.string.native_recognized_identities),
                            stringResource(R.string.settings_uses_literal_identities_already_seen_by_this_tv),
                        ) {
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:identity:any",
                                title = stringResource(R.string.native_any_identity),
                                selected = alerts.subLabels.isEmpty(),
                                onClick = onAnyIdentity,
                            )
                            identityOptions.forEach { identity ->
                                SettingToggle(
                                    label = identity,
                                    value = identity in alerts.subLabels,
                                    onChange = { onIdentity(identity, it) },
                                )
                            }
                        }
                    }

                    if (plateOptions.isNotEmpty()) {
                        SettingsSection(
                            stringResource(R.string.native_recognized_license_plates),
                            stringResource(R.string.settings_uses_literal_plates_already_seen_by_this_tv),
                        ) {
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:plate:any",
                                title = stringResource(R.string.native_any_plate),
                                selected = alerts.plateLabels.isEmpty(),
                                onClick = onAnyPlate,
                            )
                            plateOptions.forEach { plate ->
                                SettingToggle(
                                    label = plate,
                                    value = plate in alerts.plateLabels,
                                    onChange = { onPlate(plate, it) },
                                )
                            }
                        }
                    }

                    if (state.modes.modes.isNotEmpty()) {
                        SettingsSection(stringResource(R.string.native_frigate_mode), stringResource(R.string.native_only_notify_in_the_modes_you_choose)) {
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:mode-filter:any",
                                title = stringResource(R.string.native_any_mode),
                                selected = alerts.frigateModes.isEmpty(),
                                onClick = onAnyMode,
                            )
                            state.modes.modes.forEach { mode ->
                                SettingToggle(
                                    label = mode.displayName,
                                    value = mode.name in alerts.frigateModes,
                                    onChange = { onModeFilter(mode.name, it) },
                                )
                            }
                        }
                    }

                    SettingsSection(
                        stringResource(R.string.native_ai_threat_level),
                        stringResource(R.string.settings_requires_frigate_ai_review_summaries_missing_lev),
                    ) {
                        listOf(
                            null to stringResource(R.string.native_any_threat_level),
                            1 to stringResource(R.string.native_suspicious_or_critical),
                            2 to stringResource(R.string.native_critical_only),
                        ).forEach { (level, label) ->
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:threat:${level ?: 0}",
                                title = label,
                                selected = alerts.minimumThreatLevel == level,
                                onClick = { onMinimumThreatLevel(level) },
                            )
                        }
                    }
                }

                SettingsSection(stringResource(R.string.native_when), stringResource(R.string.settings_uses_this_tv_s_local_time)) {
                    ChoiceRow(
                        focusKey = "settings:tv-alerts:schedule:any",
                        title = stringResource(R.string.settings_any_time),
                        selected = alerts.schedulePreset == TvAlertSchedulePreset.ALWAYS,
                        onClick = { onSchedule(TvAlertSchedulePreset.ALWAYS) },
                    )
                    ChoiceRow(
                        focusKey = "settings:tv-alerts:schedule:custom",
                        title = stringResource(R.string.settings_only_during_chosen_hours),
                        selected = alerts.schedulePreset == TvAlertSchedulePreset.CUSTOM,
                        onClick = { onSchedule(TvAlertSchedulePreset.CUSTOM) },
                    )
                    if (alerts.schedulePreset == TvAlertSchedulePreset.CUSTOM) {
                        AlertTimeChoiceRow(
                            focusKey = "settings:tv-alerts:schedule:start",
                            label = stringResource(R.string.settings_start_alerts),
                            minuteOfDay = alerts.scheduleStartMinute,
                            onClick = { editingScheduleTime = AlertScheduleTime.START },
                        )
                        AlertTimeChoiceRow(
                            focusKey = "settings:tv-alerts:schedule:end",
                            label = stringResource(R.string.settings_stop_alerts),
                            minuteOfDay = alerts.scheduleEndMinute,
                            onClick = { editingScheduleTime = AlertScheduleTime.STOP },
                        )
                        Text(
                            stringResource(R.string.settings_select_start_or_stop_to_choose_an_exact_time),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                SettingsSection(stringResource(R.string.native_privacy), stringResource(R.string.settings_this_follows_private_camera_and_pin_lock_rules)) {
                    ALERT_PRIVACY_CHOICES.forEach { privacy ->
                        ChoiceRow(
                            focusKey = "settings:tv-alerts:privacy:${privacy.name}",
                            title = alertPrivacyLabel(privacy),
                            selected = alerts.notificationPrivacy == privacy,
                            onClick = { onPrivacy(privacy) },
                        )
                    }
                }


                if (alerts.enabled) {
                    SettingsSection(stringResource(R.string.native_snooze), stringResource(R.string.settings_snoozing_changes_only_opah_on_this_tv)) {
                        ChoiceRow(
                            focusKey = "settings:tv-alerts:snooze-15",
                            title = stringResource(R.string.settings_snooze_for_15_minutes),
                            selected = alerts.snoozeChoice == TvAlertSnoozeChoice.FIFTEEN_MINUTES,
                            onClick = { onSnooze(15) },
                        )
                        ChoiceRow(
                            focusKey = "settings:tv-alerts:snooze-60",
                            title = stringResource(R.string.settings_snooze_for_1_hour),
                            selected = alerts.snoozeChoice == TvAlertSnoozeChoice.ONE_HOUR,
                            onClick = { onSnooze(60) },
                        )
                        ChoiceRow(
                            focusKey = "settings:tv-alerts:snooze-tomorrow",
                            title = stringResource(R.string.settings_snooze_until_tomorrow),
                            selected = alerts.snoozeChoice == TvAlertSnoozeChoice.UNTIL_TOMORROW,
                            onClick = onSnoozeUntilTomorrow,
                        )
                        if (state.modes.activeMode != null) {
                            ChoiceRow(
                                focusKey = "settings:tv-alerts:snooze-mode",
                                title = stringResource(R.string.settings_snooze_until_frigate_mode_changes),
                                selected = alerts.snoozeChoice == TvAlertSnoozeChoice.UNTIL_MODE_CHANGES,
                                onClick = onSnoozeUntilModeChanges,
                            )
                        }
                        if (alerts.snoozeCount > 0) {
                            SecondaryAction(
                                focusKey = "settings:tv-alerts:snooze-clear",
                                label = stringResource(R.string.settings_end_snooze),
                                enabled = !alerts.busy,
                                focusable = true,
                                onClick = onClearSnooze,
                            )
                        }
                    }

                }

                SettingsSection(
                    stringResource(R.string.native_test),
                    stringResource(R.string.settings_opah_returns_to_the_tv_home_screen_then_shows_th),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryAction(
                            focusKey = "settings:tv-alerts:test-without-image",
                            label = if (alerts.busy) stringResource(R.string.settings_sending) else stringResource(R.string.settings_test_without_image),
                            enabled = !alerts.busy,
                            focusable = true,
                            onClick = { onTestAlert(false) },
                        )
                        SecondaryAction(
                            focusKey = "settings:tv-alerts:test-with-image",
                            label = if (alerts.busy) stringResource(R.string.settings_sending) else stringResource(R.string.settings_test_with_image),
                            enabled = !alerts.busy,
                            focusable = true,
                            onClick = { onTestAlert(true) },
                        )
                    }
                }

                alerts.statusMessage?.let { message ->
                    SettingsItem { ScreenMessage(message, isError = false) }
                }
                if (alerts.enabled && alerts.deliveryStatus != TvAlertDeliveryStatus.AVAILABLE) {
                    SettingsItem {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScreenMessage(
                                when (alerts.deliveryStatus) {
                                    TvAlertDeliveryStatus.NOTIFICATION_PERMISSION_REQUIRED ->
                                        stringResource(R.string.settings_android_no_longer_allows_opah_notifications)
                                    TvAlertDeliveryStatus.PARTIALLY_BLOCKED ->
                                        stringResource(R.string.settings_one_tv_alert_channel_is_blocked_in_android_setti)
                                    TvAlertDeliveryStatus.BLOCKED ->
                                        stringResource(R.string.native_tv_alerts_are_blocked_in_android_settings)
                                    TvAlertDeliveryStatus.AVAILABLE -> ""
                                },
                                isError = true,
                            )
                            SecondaryAction(
                                focusKey = "settings:tv-alerts:delivery-android",
                                label = stringResource(R.string.settings_open_android_notification_settings),
                                onClick = onOpenAndroidSettings,
                            )
                        }
                    }
                }
                alerts.errorMessage?.let { message ->
                    SettingsItem {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScreenMessage(message, isError = true)
                            if (message.contains(stringResource(R.string.settings_on_screen_alerts_2), ignoreCase = true) ||
                                message.contains(stringResource(R.string.settings_display_settings), ignoreCase = true)
                            ) {
                                SecondaryAction(
                                    focusKey = "settings:tv-alerts:overlay-error",
                                    label = stringResource(R.string.settings_open_android_display_settings),
                                    onClick = onOpenOverlaySettings,
                                )
                            } else if (message.contains(stringResource(R.string.settings_android_settings), ignoreCase = true) ||
                                message.contains(stringResource(R.string.settings_allow_notifications), ignoreCase = true)
                            ) {
                                SecondaryAction(
                                    focusKey = "settings:tv-alerts:android",
                                    label = stringResource(R.string.settings_open_android_notification_settings),
                                    onClick = onOpenAndroidSettings,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingScheduleTime?.let { choice ->
        val currentMinute = if (choice == AlertScheduleTime.START) {
            alerts.scheduleStartMinute
        } else {
            alerts.scheduleEndMinute
        }
        val otherMinute = if (choice == AlertScheduleTime.START) {
            alerts.scheduleEndMinute
        } else {
            alerts.scheduleStartMinute
        }
        AlertTimePickerDialog(
            label = if (choice == AlertScheduleTime.START) stringResource(R.string.settings_start_alerts) else stringResource(R.string.settings_stop_alerts),
            initialMinuteOfDay = currentMinute,
            unavailableMinuteOfDay = otherMinute,
            onDismiss = { editingScheduleTime = null },
            onSave = { minute ->
                editingScheduleTime = null
                if (choice == AlertScheduleTime.START) {
                    onScheduleWindow(minute, alerts.scheduleEndMinute)
                } else {
                    onScheduleWindow(alerts.scheduleStartMinute, minute)
                }
            },
        )
    }
}

@Composable
private fun AlertTimeChoiceRow(
    focusKey: String,
    label: String,
    minuteOfDay: Int,
    onClick: () -> Unit,
) {
    FocusCard(
        focusKey = focusKey,
        restoreFocusKey = null,
        onFocusRestored = {},
        onClick = onClick,
        accessibilityLabel = stringResource(R.string.settings_select_to_change, label, formatAlertMinute(minuteOfDay)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, modifier = Modifier.weight(1f))
            Text(formatAlertMinute(minuteOfDay), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.settings_change), style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal fun adjustTvAlertOverlayDisplayDuration(seconds: Int, delta: Int): Int =
    (seconds.toLong() + delta.toLong()).coerceIn(
        TV_ALERT_OVERLAY_MIN_DISPLAY_SECONDS.toLong(),
        TV_ALERT_OVERLAY_MAX_DISPLAY_SECONDS.toLong(),
    ).toInt()

internal fun tvAlertOverlayDisplayDurationLabel(context: Context, seconds: Int): String = when (seconds) {
    0 -> context.getString(R.string.tv_alert_overlay_duration_off)
    1 -> context.getString(R.string.tv_alert_overlay_duration_1s)
    else -> context.getString(R.string.tv_alert_overlay_duration_seconds, seconds)
}

private enum class AlertScheduleTime { START, STOP }

@Composable
private fun AlertTimePickerDialog(
    label: String,
    initialMinuteOfDay: Int,
    unavailableMinuteOfDay: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var draftMinute by rememberSaveable(label, initialMinuteOfDay) {
        mutableIntStateOf(Math.floorMod(initialMinuteOfDay, MINUTES_PER_DAY))
    }
    val hourFocusRequester = remember { FocusRequester() }
    val valid = draftMinute != Math.floorMod(unavailableMinuteOfDay, MINUTES_PER_DAY)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 440.dp, max = 620.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                formatAlertMinute(draftMinute),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(R.string.settings_use_left_and_right_hold_a_button_to_move_quickly),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AlertTimePartRow(
                focusKey = "settings:tv-alerts:time:hour",
                label = stringResource(R.string.native_hour),
                value = alertHourLabel(draftMinute),
                onPrevious = { draftMinute = adjustAlertMinute(draftMinute, -60) },
                onNext = { draftMinute = adjustAlertMinute(draftMinute, 60) },
                externalFocusRequester = hourFocusRequester,
            )
            AlertTimePartRow(
                focusKey = "settings:tv-alerts:time:minute",
                label = stringResource(R.string.native_minute),
                value = "%02d".format(Math.floorMod(draftMinute, 60)),
                onPrevious = { draftMinute = adjustAlertMinute(draftMinute, -1) },
                onNext = { draftMinute = adjustAlertMinute(draftMinute, 1) },
            )
            AlertTimePartRow(
                focusKey = "settings:tv-alerts:time:period",
                label = stringResource(R.string.native_am_or_pm),
                value = stringResource(if (Math.floorMod(draftMinute, MINUTES_PER_DAY) < 12 * 60) R.string.native_time_am else R.string.native_time_pm),
                onPrevious = { draftMinute = adjustAlertMinute(draftMinute, -12 * 60) },
                onNext = { draftMinute = adjustAlertMinute(draftMinute, 12 * 60) },
            )
            if (!valid) {
                Text(stringResource(R.string.settings_start_and_stop_times_must_be_different), color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onDismiss) { Text(stringResource(R.string.ha_action_cancel)) }
                Button(onClick = { onSave(draftMinute) }, enabled = valid) { Text(stringResource(R.string.native_save_time)) }
            }
        }
    }
    LaunchedEffect(Unit) {
        repeat(3) {
            androidx.compose.runtime.withFrameNanos { }
            if (hourFocusRequester.requestFocus()) return@LaunchedEffect
        }
    }
}

@Composable
private fun AlertTimePartRow(
    focusKey: String,
    label: String,
    value: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    externalFocusRequester: FocusRequester? = null,
) {
    FocusCard(
        focusKey = focusKey,
        restoreFocusKey = null,
        onFocusRestored = {},
        onClick = onNext,
        accessibilityLabel = stringResource(R.string.settings_use_left_and_right_to_change, label, value),
        externalFocusRequester = externalFocusRequester,
        modifier = Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onPrevious()
                        true
                    }
                    Key.DirectionRight -> {
                        onNext()
                        true
                    }
                    else -> false
                }
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, modifier = Modifier.weight(1f))
            Text("◀  $value  ▶", fontWeight = FontWeight.Bold)
        }
    }
}

internal fun adjustAlertMinute(minuteOfDay: Int, delta: Int): Int =
    Math.floorMod(minuteOfDay + delta, MINUTES_PER_DAY)

@Composable
internal fun formatAlertMinute(minuteOfDay: Int): String {
    val normalized = Math.floorMod(minuteOfDay, MINUTES_PER_DAY)
    val hour24 = normalized / 60
    val minute = normalized % 60
    val hour12 = when (val value = hour24 % 12) {
        0 -> 12
        else -> value
    }
    return "%d:%02d %s".format(hour12, minute, stringResource(if (hour24 < 12) R.string.native_time_am else R.string.native_time_pm))
}

internal fun alertHourLabel(minuteOfDay: Int): String {
    val hour24 = Math.floorMod(minuteOfDay, MINUTES_PER_DAY) / 60
    return when (val hour12 = hour24 % 12) {
        0 -> "12"
        else -> hour12.toString()
    }
}

private const val MINUTES_PER_DAY = 24 * 60

@Composable
private fun alertModeLabel(mode: AlertMode): String = when (mode) {
    AlertMode.OFF -> stringResource(R.string.native_state_off)
    AlertMode.IMPORTANT_ACTIVITY -> stringResource(R.string.native_important_activity)
    AlertMode.ALL_DETECTED_ACTIVITY -> stringResource(R.string.native_all_detected_activity)
    AlertMode.CUSTOM -> stringResource(R.string.native_custom)
}

@Composable
private fun alertPrivacyLabel(privacy: NotificationPrivacy): String = when (privacy) {
    NotificationPrivacy.FULL_PREVIEW -> stringResource(R.string.settings_full_preview)
    NotificationPrivacy.BLURRED_PREVIEW -> stringResource(R.string.settings_blurred_preview)
    NotificationPrivacy.TEXT_ONLY -> stringResource(R.string.native_text_only)
    NotificationPrivacy.NEVER_NOTIFY -> stringResource(R.string.settings_hidden)
}

private val ALERT_PRIVACY_CHOICES = listOf(
    NotificationPrivacy.FULL_PREVIEW,
    NotificationPrivacy.BLURRED_PREVIEW,
    NotificationPrivacy.TEXT_ONLY,
)

private const val MAX_ALERT_FILTER_OPTIONS = 24

@Composable
internal fun PrivacySettingsScreen(
    state: Phase0UiState,
    onSetupPin: (CharArray, CharArray, Set<PinScope>) -> Unit,
    onUnlockPinChoices: (CharArray) -> Unit,
    onPinScope: (PinScope, Boolean) -> Unit,
    onRemovePin: (CharArray) -> Unit,
    onCameraPrivate: (String, Boolean) -> Unit,
    onLockNow: () -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    val privacy = state.privacy
    var unlockSelectionsVisible by rememberSaveable { mutableStateOf(false) }
    var removePinVisible by rememberSaveable { mutableStateOf(false) }
    val selectionsUnlocked = privacy.pinSelectionsUnlocked
    LaunchedEffect(selectionsUnlocked, privacy.pinConfigured) {
        if (selectionsUnlocked) unlockSelectionsVisible = false
        if (!privacy.pinConfigured) removePinVisible = false
    }
    if (!privacy.loading && privacy.available && !privacy.pinConfigured) {
        PrivacyPinSetupScreen(
            privacy = privacy,
            onSetupPin = onSetupPin,
            onBack = onBack,
            initialFocusRequester = initialFocusRequester,
        )
        return
    }
    FlatSettingsDetailColumn(
        title = stringResource(R.string.native_privacy),
        subtitle = stringResource(R.string.settings_choose_what_people_can_see_on_this_tv),
        onBack = onBack,
    ) {
        when {
            privacy.loading -> item(key = "privacy:loading") {
                ScreenMessage(stringResource(R.string.settings_loading_privacy_controls), isError = false)
            }
            !privacy.available -> item(key = "privacy:unavailable") {
                ScreenMessage(
                    privacy.errorMessage ?: stringResource(R.string.settings_privacy_controls_are_unavailable),
                    isError = true,
                )
            }
            else -> {
                item(key = "privacy:heading:selections") {
                    FlatSettingsSectionHeader(
                        title = stringResource(R.string.settings_pin_selections),
                        subtitle = if (selectionsUnlocked) {
                            stringResource(R.string.settings_choose_which_areas_need_the_pin)
                        } else {
                            stringResource(R.string.settings_unlock_selections_before_making_changes)
                        },
                    )
                }
                item(key = "privacy:selection-access") {
                    FlatSettingsRow(
                        focusKey = "settings:privacy:selection-access",
                        title = privacySelectionAccessLabel(selectionsUnlocked),
                        value = if (selectionsUnlocked) stringResource(R.string.settings_unlocked) else stringResource(R.string.settings_locked),
                        enabled = !privacy.busy && !privacy.pinRecordCorrupt,
                        focusable = !privacy.pinRecordCorrupt,
                        externalFocusRequester = initialFocusRequester,
                        onClick = {
                            if (selectionsUnlocked) onLockNow() else unlockSelectionsVisible = true
                        },
                    )
                }
                items(
                    items = PIN_OPTIONAL_SCOPES,
                    key = { scope -> "privacy:scope:${scope.name}" },
                ) { scope ->
                    FlatSettingsToggleRow(
                        focusKey = "settings:privacy:scope:${scope.name.lowercase()}",
                        label = pinScopeLabel(scope),
                        value = scope in privacy.protectedScopes,
                        enabled = selectionsUnlocked && !privacy.busy,
                        focusable = selectionsUnlocked,
                        onChange = { enabled -> onPinScope(scope, enabled) },
                    )
                }

                item(key = "privacy:heading:pin") {
                    FlatSettingsSectionHeader(
                        title = "PIN",
                        subtitle = if (privacy.pinRecordCorrupt) {
                            stringResource(R.string.settings_pin_protection_needs_recovery)
                        } else {
                            stringResource(R.string.settings_manage_the_local_pin_stored_on_this_tv)
                        },
                    )
                }
                item(key = "privacy:remove-pin") {
                    FlatSettingsRow(
                        focusKey = "settings:privacy:remove-pin",
                        title = stringResource(R.string.native_remove_pin),
                        value = null,
                        enabled = !privacy.busy && !privacy.pinRecordCorrupt,
                        focusable = !privacy.pinRecordCorrupt,
                        onClick = { removePinVisible = true },
                    )
                }

                state.snapshot?.cameras?.takeIf(List<*>::isNotEmpty)?.let { cameras ->
                    item(key = "privacy:heading:cameras") {
                        FlatSettingsSectionHeader(
                            title = stringResource(R.string.native_private_cameras),
                            subtitle = stringResource(R.string.settings_choose_cameras_that_need_the_pin_when_private_ca),
                        )
                    }
                    items(
                        items = cameras,
                        key = { camera -> "privacy:camera:${camera.name}" },
                    ) { camera ->
                        FlatSettingsToggleRow(
                            focusKey = "settings:privacy:camera:${camera.name}",
                            label = camera.displayName,
                            value = camera.name in privacy.privateCameraIds,
                            enabled = !privacy.busy,
                            focusable = true,
                            onChange = { private -> onCameraPrivate(camera.name, private) },
                        )
                    }
                }

                privacy.statusMessage?.let { message ->
                    item(key = "privacy:status") { ScreenMessage(message, isError = false) }
                }
                privacy.errorMessage?.let { message ->
                    item(key = "privacy:error") { ScreenMessage(message, isError = true) }
                }
            }
        }
    }
    if (unlockSelectionsVisible) {
        PrivacyPinDialog(
            title = stringResource(R.string.settings_unlock_selections),
            explanation = stringResource(R.string.settings_enter_the_current_pin_to_change_the_selections_o),
            actionLabel = stringResource(R.string.settings_unlock_selections),
            busy = privacy.busy,
            message = privacy.errorMessage,
            onSubmit = onUnlockPinChoices,
            onDismiss = { if (!privacy.busy) unlockSelectionsVisible = false },
        )
    }
    if (removePinVisible) {
        PrivacyPinDialog(
            title = stringResource(R.string.native_remove_pin),
            explanation = stringResource(R.string.settings_every_pin_lock_will_be_removed_from_this_tv),
            actionLabel = stringResource(R.string.native_remove_pin),
            busy = privacy.busy,
            message = privacy.errorMessage,
            onSubmit = onRemovePin,
            onDismiss = { if (!privacy.busy) removePinVisible = false },
        )
    }
}

@Composable
private fun PrivacyPinSetupScreen(
    privacy: PrivacyUiState,
    onSetupPin: (CharArray, CharArray, Set<PinScope>) -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    val confirmationFocusRequester = remember { FocusRequester() }
    var scopes by remember {
        mutableStateOf(emptySet<PinScope>())
    }
    val guidance = pinSetupGuidance(pin, confirmation)
    val readyToCreate = pin.length in 4..8 && confirmation.length in 4..8 && pin == confirmation
    DisposableEffect(Unit) {
        onDispose {
            pin = ""
            confirmation = ""
            confirming = false
        }
    }
    LaunchedEffect(confirming) {
        if (!confirming) return@LaunchedEffect
        repeat(PRIVACY_GATE_FOCUS_ATTEMPTS) {
            androidx.compose.runtime.withFrameNanos { }
            if (confirmationFocusRequester.requestFocus()) return@LaunchedEffect
        }
    }
    FlatSettingsDetailColumn(
        title = stringResource(R.string.native_privacy),
        subtitle = stringResource(R.string.settings_choose_what_people_can_see_on_this_tv),
        onBack = onBack,
    ) {
        item(key = "privacy:setup:heading:pin") {
            FlatSettingsSectionHeader(
                title = stringResource(R.string.settings_create_a_local_pin),
                subtitle = stringResource(R.string.settings_enter_the_same_4_8_digit_pin_twice),
            )
        }
        item(key = "privacy:setup:pad:${if (confirming) "confirm" else "new"}") {
            TvPinPad(
                label = if (confirming) stringResource(R.string.settings_confirm_pin) else stringResource(R.string.settings_new_pin),
                value = if (confirming) confirmation else pin,
                onValueChange = { value ->
                    if (confirming) confirmation = value else pin = value
                },
                enabled = !privacy.busy,
                focusKeyPrefix = if (confirming) "privacy:confirm-pin" else "privacy:new-pin",
                externalFocusRequester = if (confirming) {
                    confirmationFocusRequester
                } else {
                    initialFocusRequester
                },
            )
        }
        item(key = "privacy:setup:guidance") {
            Text(
                guidance,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                color = if (readyToCreate) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item(key = "privacy:setup:heading:selections") {
            FlatSettingsSectionHeader(
                title = stringResource(R.string.settings_optional_pin_selections),
                subtitle = stringResource(R.string.settings_choose_the_cameras_and_app_areas_that_should_nee),
            )
        }
        items(
            items = PIN_OPTIONAL_SCOPES,
            key = { scope -> "privacy:setup:scope:${scope.name}" },
        ) { scope ->
            FlatSettingsToggleRow(
                focusKey = "settings:privacy:setup:scope:${scope.name.lowercase()}",
                label = pinScopeLabel(scope),
                value = scope in scopes,
                enabled = !privacy.busy,
                onChange = { enabled -> scopes = if (enabled) scopes + scope else scopes - scope },
            )
        }
        if (!confirming) {
            item(key = "privacy:setup:continue") {
                FlatSettingsRow(
                    focusKey = "settings:privacy:confirm-pin",
                    title = stringResource(R.string.native_continue),
                    value = null,
                    enabled = !privacy.busy && pin.length in 4..8,
                    onClick = {
                        confirmation = ""
                        confirming = true
                    },
                )
            }
        } else {
            item(key = "privacy:setup:start-over") {
                FlatSettingsRow(
                    focusKey = "settings:privacy:start-pin-over",
                    title = stringResource(R.string.settings_start_over),
                    value = null,
                    enabled = !privacy.busy,
                    onClick = {
                        pin = ""
                        confirmation = ""
                        confirming = false
                    },
                )
            }
            item(key = "privacy:setup:save") {
                FlatSettingsRow(
                    focusKey = "settings:privacy:save-pin",
                    title = if (privacy.busy) stringResource(R.string.settings_saving) else stringResource(R.string.settings_save_pin),
                    value = null,
                    enabled = !privacy.busy && readyToCreate,
                    onClick = {
                        val submittedPin = pin.toCharArray()
                        val submittedConfirmation = confirmation.toCharArray()
                        pin = ""
                        confirmation = ""
                        confirming = false
                        onSetupPin(submittedPin, submittedConfirmation, scopes)
                    },
                )
            }
        }
        privacy.statusMessage?.let { message ->
            item(key = "privacy:setup:status") { ScreenMessage(message, isError = false) }
        }
        privacy.errorMessage?.let { message ->
            item(key = "privacy:setup:error") { ScreenMessage(message, isError = true) }
        }
    }
}

@Composable
internal fun pinSetupGuidance(pin: String, confirmation: String): String = when {
    pin.isEmpty() && confirmation.isEmpty() -> stringResource(R.string.settings_enter_a_pin_then_enter_it_again_to_confirm)
    pin.length !in 4..8 -> stringResource(R.string.settings_the_pin_must_contain_4_to_8_numbers)
    confirmation.isEmpty() -> stringResource(R.string.settings_enter_the_pin_again_in_confirm_pin)
    confirmation.length !in 4..8 -> stringResource(R.string.settings_the_confirmation_must_contain_4_to_8_numbers)
    pin != confirmation -> stringResource(R.string.settings_the_two_pins_do_not_match)
    else -> stringResource(R.string.settings_ready_to_create)
}

@Composable
internal fun privacySelectionAccessLabel(unlocked: Boolean): String =
    if (unlocked) stringResource(R.string.settings_lock_selections) else stringResource(R.string.settings_unlock_selections)

@Composable
internal fun PrivacyPinGateScreen(
    pinConfigured: Boolean,
    busy: Boolean,
    message: String?,
    protectedContentLabel: String = stringResource(R.string.native_settings),
    initialFocusRequester: FocusRequester? = null,
    onSubmit: (CharArray) -> Unit,
    onBack: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    val gateFocusRequester = initialFocusRequester ?: remember { FocusRequester() }
    DisposableEffect(Unit) { onDispose { pin = "" } }
    LaunchedEffect(pinConfigured, busy) {
        if (busy) return@LaunchedEffect
        repeat(PRIVACY_GATE_FOCUS_ATTEMPTS) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { gateFocusRequester.requestFocus() }.getOrDefault(false)) {
                return@LaunchedEffect
            }
        }
    }
    SettingsDetailColumn(
        title = stringResource(R.string.native_pin_required),
        subtitle = stringResource(R.string.settings_enter_the_pin_to_open, protectedContentLabel),
        onBack = onBack,
    ) {
        SettingsItem {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pinConfigured) {
                    TvPinPad(
                        label = "PIN",
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                        enabled = !busy,
                        focusKeyPrefix = "privacy:gate-pin",
                        externalFocusRequester = gateFocusRequester,
                    )
                    PrimaryAction(
                        focusKey = "privacy:gate:unlock",
                        label = if (busy) stringResource(R.string.settings_checking_2) else stringResource(R.string.native_unlock, protectedContentLabel),
                        enabled = !busy && pin.length in 4..8,
                        onClick = {
                            val submitted = pin.toCharArray()
                            pin = ""
                            onSubmit(submitted)
                        },
                    )
                }
                message?.let { ScreenMessage(it, isError = true) }
            }
        }
    }
}

@Composable
private fun TvPinPad(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    focusKeyPrefix: String,
    externalFocusRequester: FocusRequester? = null,
) {
    Column(
        modifier = Modifier.widthIn(max = 188.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(
            pinPadDisplay(value),
            modifier = Modifier.heightIn(min = 24.dp),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
        )
        PIN_PAD_KEYS.chunked(3).forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                rowKeys.forEach { key ->
                    FocusCard(
                        focusKey = "$focusKeyPrefix:$key",
                        restoreFocusKey = null,
                        onFocusRestored = {},
                        onClick = {
                            when (key) {
                                PIN_PAD_CLEAR -> onValueChange("")
                                PIN_PAD_DELETE -> onValueChange(removePinDigit(value))
                                else -> onValueChange(appendPinDigit(value, key.single()))
                            }
                        },
                        enabled = enabled && when (key) {
                            PIN_PAD_CLEAR, PIN_PAD_DELETE -> value.isNotEmpty()
                            else -> value.length < MAX_PIN_DIGITS
                        },
                        accessibilityLabel = when (key) {
                            PIN_PAD_DELETE -> stringResource(R.string.settings_delete_last_number)
                            else -> key
                        },
                        externalFocusRequester = externalFocusRequester.takeIf { key == "1" },
                        modifier = Modifier.size(width = 58.dp, height = 38.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (key == PIN_PAD_DELETE) "⌫" else key,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        Text(
            stringResource(R.string.settings_use_the_remote_to_enter_4_8_numbers),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun PrivacyPinDialog(
    title: String,
    explanation: String,
    actionLabel: String,
    busy: Boolean,
    message: String?,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    val firstKeyFocusRequester = remember { FocusRequester() }
    DisposableEffect(Unit) { onDispose { pin = "" } }
    LaunchedEffect(busy) {
        if (busy) return@LaunchedEffect
        repeat(PRIVACY_GATE_FOCUS_ATTEMPTS) {
            androidx.compose.runtime.withFrameNanos { }
            if (firstKeyFocusRequester.requestFocus()) return@LaunchedEffect
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(modifier = Modifier.widthIn(max = 520.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(explanation, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TvPinPad(
                    label = stringResource(R.string.settings_current_pin),
                    value = pin,
                    onValueChange = { pin = it },
                    enabled = !busy,
                    focusKeyPrefix = "privacy:dialog:$actionLabel",
                    externalFocusRequester = firstKeyFocusRequester,
                )
                message?.let { ScreenMessage(it, isError = true) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryAction(
                        focusKey = "privacy:dialog:cancel:$actionLabel",
                        label = stringResource(R.string.ha_action_cancel),
                        enabled = !busy,
                        onClick = onDismiss,
                    )
                    PrimaryAction(
                        focusKey = "privacy:dialog:submit:$actionLabel",
                        label = if (busy) stringResource(R.string.settings_checking_2) else actionLabel,
                        enabled = !busy && pin.length in 4..8,
                        onClick = {
                            val submitted = pin.toCharArray()
                            pin = ""
                            onSubmit(submitted)
                        },
                    )
                }
            }
        }
    }
}

internal fun appendPinDigit(value: String, digit: Char): String =
    if (digit.isDigit() && value.length < MAX_PIN_DIGITS) value + digit else value

internal fun removePinDigit(value: String): String = value.dropLast(1)

internal fun pinPadDisplay(value: String): String =
    if (value.isEmpty()) "○ ○ ○ ○" else "● ".repeat(value.length).trimEnd()

@Composable
private fun pinScopeLabel(scope: PinScope): String = when (scope) {
    PinScope.SETTINGS -> stringResource(R.string.native_settings_and_connection)
    PinScope.ADMINISTRATIVE_ACTIONS -> stringResource(R.string.settings_administrator_actions)
    PinScope.DESTRUCTIVE_ACTIONS -> stringResource(R.string.native_delete_and_destructive_actions)
    PinScope.CLIPS_AND_INCIDENTS -> stringResource(R.string.settings_clips_and_incidents)
    PinScope.ACTIVITY_HISTORY_SEARCH -> stringResource(R.string.settings_activity_history_and_search)
    PinScope.PRIVATE_CAMERAS -> stringResource(R.string.native_private_cameras)
    PinScope.HOME_ASSISTANT_ACTIONS -> stringResource(R.string.native_home_assistant_actions)
    PinScope.EXIT_GUEST_MODE -> stringResource(R.string.settings_legacy_protection)
}

private val PIN_OPTIONAL_SCOPES = listOf(
    PinScope.SETTINGS,
    PinScope.ADMINISTRATIVE_ACTIONS,
    PinScope.DESTRUCTIVE_ACTIONS,
    PinScope.CLIPS_AND_INCIDENTS,
    PinScope.ACTIVITY_HISTORY_SEARCH,
    PinScope.PRIVATE_CAMERAS,
    PinScope.HOME_ASSISTANT_ACTIONS,
)

private const val MAX_PIN_DIGITS = 8
private const val PIN_PAD_CLEAR = "Clear"
private const val PIN_PAD_DELETE = "Delete"
private val PIN_PAD_KEYS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", PIN_PAD_CLEAR, "0", PIN_PAD_DELETE)

private const val PRIVACY_GATE_FOCUS_ATTEMPTS = 8

internal fun startupTargetLabel(context: Context, target: StartupTarget, settings: AppSettings): String = when (target.kind) {
    StartupTargetKind.HOME -> context.getString(R.string.startup_target_cameras)
    StartupTargetKind.LAST_VIEWED -> context.getString(R.string.startup_target_last_viewed)
    StartupTargetKind.BIRDSEYE -> context.getString(R.string.startup_target_all_cameras)
    StartupTargetKind.CAMERA -> target.value ?: context.getString(R.string.startup_target_home)
    StartupTargetKind.SAVED_VIEW -> settings.savedCameraViews
        .firstOrNull { it.id == target.value }
        ?.name
        ?: context.getString(R.string.startup_target_home)
    StartupTargetKind.CAMERA_GROUP -> target.value ?: context.getString(R.string.startup_target_home)
}

@Composable
internal fun StartupSettingsScreen(
    state: Phase0UiState,
    onTarget: (StartupTarget) -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    val settings = state.settings
    val snapshot = state.snapshot
    SettingsDetailColumn(
        title = stringResource(R.string.native_startup),
        subtitle = stringResource(R.string.settings_choose_what_opah_opens_after_connecting),
        onBack = onBack,
    ) {
        SettingsSection(stringResource(R.string.settings_start_with), stringResource(R.string.settings_camera_shortcuts_and_deep_links_still_take_prior)) {
            ChoiceRow(
                focusKey = "settings:startup:home",
                title = stringResource(R.string.settings_home),
                selected = settings.startupTarget.kind == StartupTargetKind.HOME,
                onClick = { onTarget(StartupTarget()) },
                externalFocusRequester = initialFocusRequester,
            )
            ChoiceRow(
                focusKey = "settings:startup:last",
                title = stringResource(R.string.settings_last_viewed_camera_or_view),
                selected = settings.startupTarget.kind == StartupTargetKind.LAST_VIEWED,
                onClick = { onTarget(StartupTarget(StartupTargetKind.LAST_VIEWED)) },
            )
            if (snapshot?.birdseye?.playable == true) {
                ChoiceRow(
                    focusKey = "settings:startup:birdseye",
                    title = stringResource(R.string.settings_all_cameras_2),
                    selected = settings.startupTarget.kind == StartupTargetKind.BIRDSEYE,
                    onClick = { onTarget(StartupTarget(StartupTargetKind.BIRDSEYE)) },
                )
            }
        }
        if (snapshot?.cameras?.isNotEmpty() == true) {
            SettingsSection(stringResource(R.string.native_camera), stringResource(R.string.settings_open_one_camera_immediately)) {
                snapshot.cameras.forEach { camera ->
                    val target = StartupTarget(StartupTargetKind.CAMERA, camera.name)
                    ChoiceRow(
                        focusKey = "settings:startup:camera:${camera.name}",
                        title = camera.displayName,
                        selected = settings.startupTarget == target,
                        onClick = { onTarget(target) },
                    )
                }
            }
        }
        val savedViews = settings.savedCameraViews
        val groups = snapshot?.cameraGroups.orEmpty()
        if (savedViews.isNotEmpty() || groups.isNotEmpty()) {
            SettingsSection(stringResource(R.string.settings_view), stringResource(R.string.settings_open_a_saved_view_or_frigate_camera_group)) {
                savedViews.forEach { view ->
                    val target = StartupTarget(StartupTargetKind.SAVED_VIEW, view.id)
                    ChoiceRow(
                        focusKey = "settings:startup:view:${view.id}",
                        title = view.name,
                        selected = settings.startupTarget == target,
                        onClick = { onTarget(target) },
                    )
                }
                groups.forEach { group ->
                    val target = StartupTarget(StartupTargetKind.CAMERA_GROUP, group.name)
                    ChoiceRow(
                        focusKey = "settings:startup:group:${group.name}",
                        title = group.displayName,
                        selected = settings.startupTarget == target,
                        onClick = { onTarget(target) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun settingsPageAccessibilityLabel(page: SettingsPage, updateAvailable: Boolean): String =
    if (page == SettingsPage.UPDATE && updateAvailable) {
        stringResource(R.string.settings_update_update_available)
    } else {
        stringResource(page.labelRes)
    }

internal enum class UpdateInitialFocusTarget { INSTALL, DOWNLOAD, CHECK, AUTOMATIC }

internal fun updateInitialFocusTarget(update: AppUpdateUiState): UpdateInitialFocusTarget = when {
    update.preparedApkPath != null -> UpdateInitialFocusTarget.INSTALL
    update.updateAvailable && !update.downloading -> UpdateInitialFocusTarget.DOWNLOAD
    !update.checking && !update.downloading -> UpdateInitialFocusTarget.CHECK
    else -> UpdateInitialFocusTarget.AUTOMATIC
}

@Composable
internal fun UpdateSettingsScreen(
    update: AppUpdateUiState,
    automaticChecksEnabled: Boolean,
    onBack: () -> Unit,
    onCheckAgain: () -> Unit,
    onAutomaticChecks: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onInstall: (String) -> Unit,
    initialFocusRequester: FocusRequester,
) {
    val initialFocusTarget = updateInitialFocusTarget(update)
    SettingsDetailColumn(
        title = stringResource(R.string.native_update),
        subtitle = stringResource(R.string.settings_keep_opah_up_to_date),
        onBack = onBack,
    ) {
        SettingsSection(
            title = appUpdateStatusTitle(update),
            subtitle = stringResource(R.string.settings_nothing_downloads_or_installs_automatically),
        ) {
            ReadOnlyValue(stringResource(R.string.settings_installed), installedAppVersionDetail())
            update.latestVersion?.let { ReadOnlyValue(stringResource(R.string.native_available_3), it) }
            appUpdateStatusMessage(update)?.let { ScreenMessage(it, isError = false) }
            update.errorKind?.let { ScreenMessage(stringResource(it.stringRes), isError = true) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (update.preparedApkPath != null) {
                    PrimaryAction(
                        focusKey = "settings:update:install",
                        label = stringResource(R.string.settings_install_now),
                        onClick = { onInstall(update.preparedApkPath) },
                        externalFocusRequester = initialFocusRequester.takeIf {
                            initialFocusTarget == UpdateInitialFocusTarget.INSTALL
                        },
                    )
                } else if (update.updateAvailable) {
                    PrimaryAction(
                        focusKey = "settings:update:download",
                        // Build 40: show the percentage while downloading,
                        // mirroring the native Update row.
                        label = if (update.downloading) {
                            stringResource(
                                R.string.native_downloading_update_percent,
                                ((update.downloadProgress ?: 0f) * 100).toInt().coerceIn(0, 100),
                            )
                        } else {
                            stringResource(R.string.native_download_update)
                        },
                        onClick = onDownload,
                        enabled = !update.downloading,
                        focusable = true,
                        externalFocusRequester = initialFocusRequester.takeIf {
                            initialFocusTarget == UpdateInitialFocusTarget.DOWNLOAD
                        },
                    )
                }
                SecondaryAction(
                    focusKey = "settings:update:check",
                    label = if (update.checking) stringResource(R.string.settings_checking_2) else stringResource(R.string.native_check_again),
                    onClick = onCheckAgain,
                    enabled = !update.checking,
                    focusable = true,
                    externalFocusRequester = initialFocusRequester.takeIf {
                        initialFocusTarget == UpdateInitialFocusTarget.CHECK
                    },
                )
            }
        }
        if (update.preparedApkPath != null) {
            SettingsItem {
                Text(
                    stringResource(R.string.settings_android_will_ask_you_to_confirm_the_update_if_pr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (automaticChecksEnabled && !update.checkedOnce && !update.checking) {
            SettingsItem {
                Text(
                    stringResource(R.string.settings_opah_will_check_quietly_after_it_finishes_starti),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SettingsSection(
            title = stringResource(R.string.settings_automatic_checks),
            subtitle = stringResource(R.string.settings_choose_whether_opah_checks_after_it_starts),
        ) {
            SettingToggle(
                label = stringResource(R.string.native_check_automatically),
                value = automaticChecksEnabled,
                onChange = onAutomaticChecks,
                externalFocusRequester = initialFocusRequester.takeIf {
                    initialFocusTarget == UpdateInitialFocusTarget.AUTOMATIC
                },
            )
        }
        releaseNotesForDisplay(update.releaseNotes)?.let { notes ->
            SettingsSection(
                title = stringResource(R.string.settings_what_s_new),
                subtitle = update.latestVersion?.let { stringResource(R.string.settings_opah, it) },
            ) {
                ScrollableReleaseNotes(notes)
            }
        }
    }
}

@Composable
private fun ScrollableReleaseNotes(notes: String) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val scrollStep = with(LocalDensity.current) { 180.dp.roundToPx() }
    FocusCard(
        focusKey = "settings:update:release-notes",
        restoreFocusKey = null,
        onFocusRestored = {},
        onClick = {
            if (scrollState.value < scrollState.maxValue) {
                scope.launch {
                    scrollState.scrollTo((scrollState.value + scrollStep).coerceAtMost(scrollState.maxValue))
                }
            }
        },
        accessibilityLabel = stringResource(R.string.settings_release_notes_use_up_and_down_to_read),
        modifier = Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val target = when (event.key) {
                    Key.DirectionDown -> (scrollState.value + scrollStep).coerceAtMost(scrollState.maxValue)
                    Key.DirectionUp -> (scrollState.value - scrollStep).coerceAtLeast(0)
                    else -> return@onPreviewKeyEvent false
                }
                if (target == scrollState.value) return@onPreviewKeyEvent false
                scope.launch { scrollState.scrollTo(target) }
                true
            },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                notes,
                modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(scrollState),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (scrollState.maxValue > 0) {
                Text(
                    stringResource(R.string.settings_use_up_and_down_to_read),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

internal fun releaseNotesForDisplay(rawNotes: String): String? {
    val markdownLink = Regex("""!?\[([^]]+)]\([^)]+\)""")
    val simpleFormatting = Regex("""[*_`]""")
    val htmlTag = Regex("""<[^>]+>""")
    val cleanedLines = rawNotes
        .lineSequence()
        .map { line ->
            line.trim()
                .replace(Regex("""^#{1,6}\s+"""), "")
                .replace(Regex("""^[-+*]\s+"""), "• ")
                .replace(markdownLink, "$1")
                .replace(simpleFormatting, "")
                .replace(htmlTag, "")
                .trim()
        }
        .fold(mutableListOf<String>()) { lines, line ->
            if (line.isNotEmpty() || lines.lastOrNull()?.isNotEmpty() == true) lines += line
            lines
        }
        .dropLastWhile(String::isEmpty)
        .take(MAX_RELEASE_NOTE_LINES)
        .joinToString("\n")
        .take(MAX_RELEASE_NOTE_DISPLAY_LENGTH)
        .trim()
    return cleanedLines.takeIf(String::isNotEmpty)
}

private const val MAX_RELEASE_NOTE_LINES = 160
private const val MAX_RELEASE_NOTE_DISPLAY_LENGTH = 16_000

internal fun installedAppVersionLabel(versionName: String = BuildConfig.VERSION_NAME): String =
    AppVersion.parse(versionName)?.canonical ?: versionName

/** Installed version with its release (build) date — the build date IS the
 * release date, since the GitHub Release is published by the same workflow
 * run minutes after the build (BuildConfig.BUILD_DATE, Asia/Shanghai). */
@Composable
internal fun installedAppVersionDetail(versionName: String = BuildConfig.VERSION_NAME): String {
    val version = installedAppVersionLabel(versionName)
    return if (BuildConfig.GITHUB_RUN_NUMBER > 0) {
        stringResource(
            R.string.native_update_installed_detail_build,
            version,
            BuildConfig.GITHUB_RUN_NUMBER,
            BuildConfig.BUILD_DATE,
        )
    } else {
        stringResource(R.string.native_update_installed_detail, version, BuildConfig.BUILD_DATE)
    }
}

@Composable
internal fun appUpdateStatusTitle(update: AppUpdateUiState): String = when {
    update.updateAvailable -> stringResource(R.string.settings_update_available)
    update.checking -> stringResource(R.string.settings_checking_for_an_update)
    update.errorKind != null -> stringResource(R.string.settings_couldn_t_check_for_an_update)
    update.checkedOnce -> stringResource(R.string.settings_opah_is_up_to_date)
    else -> stringResource(R.string.settings_check_for_an_update)
}

/**
 * Build 43: the update status text, resolved here in the current language
 * from the state — not a resolved string stored in the ViewModel (a stored
 * string keeps the language it was resolved in across activity.recreate()
 * on a language change). Null when no status row should show: never
 * checked, or the last check failed (then the error row shows instead).
 * A download/install failure keeps the last successful check's status
 * visible, matching the previous behaviour.
 */
@Composable
internal fun appUpdateStatusMessage(update: AppUpdateUiState): String? = when {
    update.checking -> stringResource(R.string.native_update_checking_for_update)
    update.checkedOnce && update.errorKind != AppUpdateErrorKind.CHECK_FAILED ->
        if (update.updateAvailable) {
            stringResource(
                R.string.native_update_check_complete_available,
                update.latestVersion.orEmpty(),
            )
        } else {
            stringResource(R.string.native_update_check_complete_up_to_date)
        }
    else -> null
}

@Composable
internal fun AppearanceSettingsScreen(
    state: Phase0UiState,
    onAppearance: (AppearanceMode) -> Unit,
    onCustomTheme: (CustomThemeColors) -> Unit,
    onReducedMotion: (Boolean) -> Unit,
    onHighContrast: (Boolean) -> Unit,
    onWallpaper: (WallpaperMode) -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    SettingsDetailColumn(
        title = stringResource(R.string.native_appearance),
        subtitle = stringResource(R.string.native_choose_how_opah_looks),
        onBack = onBack,
    ) {
        SettingsSection(stringResource(R.string.settings_theme), stringResource(R.string.settings_use_the_device_setting_or_choose_light_or_dark)) {
            ChoiceRow(
                // Build 31: only System / Light / Dark are offered; the
                // custom-colour section below was removed with them.
                values = listOf(AppearanceMode.SYSTEM, AppearanceMode.LIGHT, AppearanceMode.DARK),
                selected = state.settings.appearanceMode,
                label = { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                keyPrefix = "settings:appearance",
                onSelect = onAppearance,
                externalFocusRequester = initialFocusRequester,
            )
        }
        // ChoiceRow's label is a plain (T) -> String lambda, so resolve the
        // option labels here in the composable body first.
        val wallpaperOffLabel = stringResource(R.string.native_state_off)
        val wallpaperCinematicLabel = stringResource(R.string.native_wallpaper_cinematic)
        val wallpaperMoonlitLabel = stringResource(R.string.native_wallpaper_moonlit)
        val wallpaperDuskLabel = stringResource(R.string.native_wallpaper_dusk)
        val wallpaperAerialHillsDawnLabel = stringResource(R.string.native_wallpaper_aerial_hills_dawn)
        val wallpaperAerialHillsDuskLabel = stringResource(R.string.native_wallpaper_aerial_hills_dusk)
        val wallpaperAerialHillsMistLabel = stringResource(R.string.native_wallpaper_aerial_hills_mist)
        val wallpaperAerialHillsNightLabel = stringResource(R.string.native_wallpaper_aerial_hills_night)
        val wallpaperAerialDunesGoldLabel = stringResource(R.string.native_wallpaper_aerial_dunes_gold)
        val wallpaperAerialDunesMoonLabel = stringResource(R.string.native_wallpaper_aerial_dunes_moon)
        val wallpaperAerialSeaSunsetLabel = stringResource(R.string.native_wallpaper_aerial_sea_sunset)
        val wallpaperAerialSeaClearLabel = stringResource(R.string.native_wallpaper_aerial_sea_clear)
        val wallpaperAerialWavesBlueLabel = stringResource(R.string.native_wallpaper_aerial_waves_blue)
        val wallpaperAerialWavesCoralLabel = stringResource(R.string.native_wallpaper_aerial_waves_coral)
        val wallpaperAerialWavesVioletLabel = stringResource(R.string.native_wallpaper_aerial_waves_violet)
        val wallpaperAerialGlowPinkLabel = stringResource(R.string.native_wallpaper_aerial_glow_pink)
        val wallpaperAerialAuroraLabel = stringResource(R.string.native_wallpaper_aerial_aurora)
        val wallpaperAerialGlowLimeLabel = stringResource(R.string.native_wallpaper_aerial_glow_lime)
        SettingsSection(stringResource(R.string.native_wallpaper)) {
            ChoiceRow(
                values = WallpaperMode.entries,
                selected = state.settings.wallpaperMode,
                label = { mode ->
                    when (mode) {
                        WallpaperMode.OFF -> wallpaperOffLabel
                        WallpaperMode.CINEMATIC -> wallpaperCinematicLabel
                        WallpaperMode.MOONLIT -> wallpaperMoonlitLabel
                        WallpaperMode.DUSK -> wallpaperDuskLabel
                        WallpaperMode.AERIAL_HILLS_DAWN -> wallpaperAerialHillsDawnLabel
                        WallpaperMode.AERIAL_HILLS_DUSK -> wallpaperAerialHillsDuskLabel
                        WallpaperMode.AERIAL_HILLS_MIST -> wallpaperAerialHillsMistLabel
                        WallpaperMode.AERIAL_HILLS_NIGHT -> wallpaperAerialHillsNightLabel
                        WallpaperMode.AERIAL_DUNES_GOLD -> wallpaperAerialDunesGoldLabel
                        WallpaperMode.AERIAL_DUNES_MOON -> wallpaperAerialDunesMoonLabel
                        WallpaperMode.AERIAL_SEA_SUNSET -> wallpaperAerialSeaSunsetLabel
                        WallpaperMode.AERIAL_SEA_CLEAR -> wallpaperAerialSeaClearLabel
                        WallpaperMode.AERIAL_WAVES_BLUE -> wallpaperAerialWavesBlueLabel
                        WallpaperMode.AERIAL_WAVES_CORAL -> wallpaperAerialWavesCoralLabel
                        WallpaperMode.AERIAL_WAVES_VIOLET -> wallpaperAerialWavesVioletLabel
                        WallpaperMode.AERIAL_GLOW_PINK -> wallpaperAerialGlowPinkLabel
                        WallpaperMode.AERIAL_AURORA -> wallpaperAerialAuroraLabel
                        WallpaperMode.AERIAL_GLOW_LIME -> wallpaperAerialGlowLimeLabel
                    }
                },
                keyPrefix = "settings:wallpaper",
                onSelect = onWallpaper,
            )
        }
        SettingsSection(stringResource(R.string.native_accessibility), stringResource(R.string.settings_adjust_motion_and_visual_contrast)) {
            SettingToggle(stringResource(R.string.native_reduce_motion), state.settings.reducedMotion, onReducedMotion)
            SettingToggle(stringResource(R.string.native_high_contrast), state.settings.highContrast, onHighContrast)
        }
    }
}

@Composable
internal fun LanguageSettingsScreen(
    state: Phase0UiState,
    onLanguage: (LanguagePreference) -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    val context = LocalContext.current
    // ChoiceRow's label is a plain (T) -> String lambda, so resolve the
    // three labels here in the composable body first.
    val systemLabel = stringResource(R.string.native_language_system)
    val englishLabel = stringResource(R.string.native_language_english)
    val chineseLabel = stringResource(R.string.native_language_chinese)
    SettingsDetailColumn(
        title = stringResource(R.string.native_language_title),
        subtitle = stringResource(R.string.native_language_subtitle),
        onBack = onBack,
    ) {
        SettingsSection(stringResource(R.string.native_language_section)) {
            ChoiceRow(
                values = LanguagePreference.entries,
                selected = state.settings.languagePreference,
                label = { preference ->
                    when (preference) {
                        LanguagePreference.SYSTEM -> systemLabel
                        LanguagePreference.ENGLISH -> englishLabel
                        LanguagePreference.CHINESE -> chineseLabel
                    }
                },
                keyPrefix = "settings:language",
                onSelect = { preference ->
                    if (state.settings.languagePreference != preference) {
                        onLanguage(preference)
                        // The DataStore write is async; delay the recreate
                        // briefly so the new value is persisted before the
                        // activity restarts and re-reads it in attachBaseContext.
                        val activity = context as? Activity
                        activity?.window?.decorView?.postDelayed({ activity.recreate() }, 300)
                    }
                },
                externalFocusRequester = initialFocusRequester,
            )
        }
    }
}

@Composable
// DEV-ONLY DEBUG SECTION — remove before final release, together with
// the SettingsPage.DEV entry, the SETTINGS_PAGE_ORDER entry, the
// settingsPageValue branch, and the OpahApp route branch. Mirrors the
// native Dev page (NativeOpahController.showDevSettings) with the same
// controls, ranges, and defaults; both write through the same
// ViewModel updaters, so a value tuned here drives the native blur too.
internal fun DevSettingsScreen(
    state: Phase0UiState,
    onBlurRadius: (Int) -> Unit,
    onBlurCaptureDownscale: (Int) -> Unit,
    onBlurTintPercent: (Int) -> Unit,
    onBlurredScrimEnabled: (Boolean) -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    val settings = state.settings
    SettingsDetailColumn(
        title = stringResource(R.string.settings_page_dev),
        subtitle = stringResource(R.string.dev_blur_subtitle),
        onBack = onBack,
    ) {
        SettingsSection(stringResource(R.string.dev_blur_enabled)) {
            Text(
                stringResource(R.string.dev_blur_info),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            SettingToggle(
                stringResource(R.string.dev_blur_enabled),
                settings.devBlurredScrimEnabled,
                onBlurredScrimEnabled,
            )
            AlertTimePartRow(
                focusKey = "settings:dev:blur-radius",
                label = stringResource(R.string.dev_blur_radius),
                value = settings.devBlurRadius.toString(),
                onPrevious = { onBlurRadius(adjustDevBlurRadius(settings.devBlurRadius, -1)) },
                onNext = { onBlurRadius(adjustDevBlurRadius(settings.devBlurRadius, 1)) },
                externalFocusRequester = initialFocusRequester,
            )
            AlertTimePartRow(
                focusKey = "settings:dev:blur-tint",
                label = stringResource(R.string.dev_blur_tint),
                value = "${settings.devBlurTintPercent}%",
                onPrevious = {
                    onBlurTintPercent(adjustDevBlurTintPercent(settings.devBlurTintPercent, -BlurredScrimDefaults.TINT_PERCENT_STEP))
                },
                onNext = {
                    onBlurTintPercent(adjustDevBlurTintPercent(settings.devBlurTintPercent, BlurredScrimDefaults.TINT_PERCENT_STEP))
                },
            )
        }
        SettingsSection(
            stringResource(R.string.dev_blur_downscale),
            stringResource(R.string.dev_blur_downscale_desc),
        ) {
            ChoiceRow(
                values = BlurredScrimDefaults.CAPTURE_DOWNSCALE_OPTIONS,
                selected = settings.devBlurCaptureDownscale,
                label = { downscale -> "×$downscale" },
                keyPrefix = "settings:dev:blur-downscale",
                onSelect = onBlurCaptureDownscale,
            )
        }
    }
}

private fun adjustDevBlurRadius(radius: Int, delta: Int): Int =
    (radius + delta).coerceIn(BlurredScrimDefaults.MIN_RADIUS, BlurredScrimDefaults.MAX_RADIUS)

private fun adjustDevBlurTintPercent(percent: Int, delta: Int): Int =
    (percent + delta).coerceIn(BlurredScrimDefaults.MIN_TINT_PERCENT, BlurredScrimDefaults.MAX_TINT_PERCENT)

@Composable
internal fun PlaybackSettingsScreen(
    state: Phase0UiState,
    onStreamPreference: (StreamPreference) -> Unit,
    onCompatibilityMode: (Boolean) -> Unit,
    onStartMuted: (Boolean) -> Unit,
    onPlaybackDetails: (Boolean) -> Unit,
    onAutoMarkReviewed: (Boolean) -> Unit,
    onAutoHidePlayerControls: (Boolean) -> Unit,
    onLiveHeroPreview: (Boolean) -> Unit,
    onTestCamera: () -> Unit,
    onDiagnosticData: () -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    SettingsDetailColumn(
        title = stringResource(R.string.native_cameras_and_playback),
        subtitle = stringResource(R.string.native_choose_how_cameras_and_video_start_and_play),
        onBack = onBack,
    ) {
        SettingsSection(stringResource(R.string.native_default_live_video), stringResource(R.string.native_automatic_works_best_for_most_people)) {
            // ChoiceRow's label is a plain (T) -> String lambda, so resolve
            // the option labels here in the composable body first.
            val automaticLabel = stringResource(R.string.native_automatic)
            val bestQualityLabel = stringResource(R.string.native_best_quality)
            val lowBandwidthLabel = stringResource(R.string.native_low_bandwidth)
            ChoiceRow(
                values = StreamPreference.entries,
                selected = state.settings.streamPreference,
                label = {
                    when (it) {
                        StreamPreference.AUTOMATIC -> automaticLabel
                        StreamPreference.MAIN -> bestQualityLabel
                        StreamPreference.LOW_BANDWIDTH -> lowBandwidthLabel
                    }
                },
                keyPrefix = "settings:stream",
                onSelect = onStreamPreference,
                externalFocusRequester = initialFocusRequester,
            )
        }
        SettingsSection(stringResource(R.string.native_when_video_opens), stringResource(R.string.settings_these_choices_apply_the_next_time_video_opens)) {
            SettingToggle(stringResource(R.string.settings_prefer_rtp_over_tcp), state.settings.preferRtpTcp, onCompatibilityMode)
            SettingToggle(stringResource(R.string.native_start_live_video_muted), state.settings.startLiveMuted, onStartMuted)
            SettingToggle(stringResource(R.string.native_show_playback_details), state.settings.diagnosticsEnabled, onPlaybackDetails)
            SettingToggle(
                stringResource(R.string.native_mark_activity_reviewed_after_playback),
                state.settings.autoMarkReviewedAfterPlayback,
                onAutoMarkReviewed,
            )
            SettingToggle(
                stringResource(R.string.native_auto_hide_player_control),
                state.settings.autoHidePlayerControls,
                onAutoHidePlayerControls,
            )
            SettingToggle(
                stringResource(R.string.native_live_hero_preview),
                state.settings.liveHeroPreview,
                onLiveHeroPreview,
            )
        }
        SettingsSection(
            stringResource(R.string.settings_camera_compatibility),
            stringResource(R.string.settings_if_a_camera_has_trouble_opah_can_try_safe_playba),
        ) {
            SecondaryAction(
                focusKey = "settings:playback:test-camera",
                label = stringResource(R.string.native_check_camera_compatibility),
                onClick = onTestCamera,
            )
        }
        SettingsSection(
            stringResource(R.string.settings_troubleshooting),
            stringResource(R.string.settings_technical_camera_and_decoder_information_for_adv),
        ) {
            SecondaryAction(
                focusKey = "settings:playback:diagnostic-data",
                label = stringResource(R.string.native_diagnostic_data),
                onClick = onDiagnosticData,
            )
        }
    }
}

@Composable
internal fun PlaybackTestCameraScreen(
    state: Phase0UiState,
    onTestCamera: (String, PlaybackCompatibilityTestMode) -> Unit,
    onResetCamera: (String) -> Unit,
    onLoadChoices: () -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    LaunchedEffect(Unit) { onLoadChoices() }
    val cameras = state.snapshot?.cameras.orEmpty()
    var pendingCameraName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedModeName by rememberSaveable {
        mutableStateOf(PlaybackCompatibilityTestMode.AUTOMATIC.name)
    }
    FlatSettingsDetailColumn(
        title = stringResource(R.string.native_check_camera_compatibility),
        subtitle = stringResource(R.string.settings_choose_a_camera_to_see_or_change_the_playback_ch),
        onBack = onBack,
    ) {
        if (cameras.isEmpty()) {
            item(key = "settings:playback-test:empty") {
                SettingsSection(
                    title = stringResource(R.string.native_cameras),
                    isFocusable = true,
                    initialFocusRequester = initialFocusRequester,
                ) {
                    Text(
                        stringResource(R.string.settings_no_permitted_cameras_are_available),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            state.playbackCompatibilityMessage?.let { message ->
                item {
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            itemsIndexed(
                items = cameras,
                key = { _, camera -> "settings:playback-test:${camera.name}" },
            ) { index, camera ->
                SettingsSection(camera.displayName) {
                    val savedChoice = state.playbackCompatibilityChoices[camera.name]
                    Text(
                        if (state.playbackCompatibilityMessage?.startsWith(camera.displayName) == true) {
                            state.playbackCompatibilityMessage
                        } else if (savedChoice != null) {
                            stringResource(R.string.settings_saved_choice_used_automatically_whenever_this_ca, savedChoice)
                        } else {
                            stringResource(R.string.settings_no_saved_choice_yet_opah_chooses_automatically_w)
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PrimaryAction(
                            focusKey = "settings:playback-test:${camera.name}",
                            label = stringResource(R.string.settings_check_playback),
                            onClick = {
                                selectedModeName = PlaybackCompatibilityTestMode.AUTOMATIC.name
                                pendingCameraName = camera.name
                            },
                            externalFocusRequester = initialFocusRequester.takeIf { index == 0 },
                        )
                        if (savedChoice != null) {
                            SecondaryAction(
                                focusKey = "settings:playback-reset:${camera.name}",
                                label = stringResource(R.string.settings_reset_saved_choice),
                                onClick = { onResetCamera(camera.name) },
                            )
                        }
                    }
                }
            }
        }
    }
    pendingCameraName?.let { cameraName ->
        val camera = cameras.firstOrNull { it.name == cameraName }
        if (camera != null) {
            PlaybackCompatibilityDialog(
                cameraName = camera.displayName,
                selectedMode = PlaybackCompatibilityTestMode.valueOf(selectedModeName),
                onSelectedMode = { selectedModeName = it.name },
                onDismiss = { pendingCameraName = null },
                onStart = {
                    val mode = PlaybackCompatibilityTestMode.valueOf(selectedModeName)
                    pendingCameraName = null
                    onTestCamera(cameraName, mode)
                },
            )
        }
    }
}

@Composable
private fun PlaybackCompatibilityDialog(
    cameraName: String,
    selectedMode: PlaybackCompatibilityTestMode,
    onSelectedMode: (PlaybackCompatibilityTestMode) -> Unit,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .widthIn(min = 520.dp, max = 720.dp)
                .heightIn(max = 660.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp)),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.native_check_2, cameraName),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.settings_opah_will_briefly_open_live_video),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.settings_that_saved_choice_is_used_everywhere_this_camera),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            items(PlaybackCompatibilityTestMode.entries, key = { it.name }) { mode ->
                val label = compatibilityTestModeLabel(mode)
                val description = compatibilityTestModeDescription(mode)
                val technicalDetails = compatibilityTestModeTechnicalDetails(mode)
                FocusCard(
                    focusKey = "settings:playback-test-mode:${mode.name}",
                    restoreFocusKey = null,
                    onFocusRestored = {},
                    selected = selectedMode == mode,
                    onClick = { onSelectedMode(mode) },
                    modifier = Modifier.fillMaxWidth(),
                    accessibilityLabel = listOf(
                        label,
                        description,
                        technicalDetails,
                        if (selectedMode == mode) stringResource(R.string.design_selected_lower) else stringResource(R.string.settings_not_selected),
                    ).joinToString(", "),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (selectedMode == mode) {
                                Text(
                                    stringResource(R.string.native_selected),
                                    color = LocalOpahSemanticColors.current.selection,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Text(
                            description,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            stringResource(R.string.settings_technical_details),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            technicalDetails,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SecondaryAction(
                        focusKey = "settings:playback-test-mode:cancel",
                        label = stringResource(R.string.ha_action_cancel),
                        onClick = onDismiss,
                    )
                    PrimaryAction(
                        focusKey = "settings:playback-test-mode:start",
                        label = stringResource(R.string.settings_start_check),
                        onClick = onStart,
                    )
                }
            }
        }
    }
}

@Composable
internal fun compatibilityTestModeLabel(mode: PlaybackCompatibilityTestMode): String = when (mode) {
    PlaybackCompatibilityTestMode.AUTOMATIC -> stringResource(R.string.settings_automatic_recommended)
    PlaybackCompatibilityTestMode.STANDARD_CONNECTION -> stringResource(R.string.native_standard_connection)
    PlaybackCompatibilityTestMode.RELIABLE_CONNECTION -> stringResource(R.string.native_reliable_connection)
    PlaybackCompatibilityTestMode.VIDEO_ONLY -> stringResource(R.string.native_video_only)
    PlaybackCompatibilityTestMode.RELIABLE_VIDEO_ONLY -> stringResource(R.string.native_reliable_video_only)
}

@Composable
internal fun compatibilityTestModeDescription(mode: PlaybackCompatibilityTestMode): String = when (mode) {
    PlaybackCompatibilityTestMode.AUTOMATIC ->
        stringResource(R.string.settings_uses_your_live_video_settings_and_saves_the_firs)
    PlaybackCompatibilityTestMode.STANDARD_CONNECTION ->
        stringResource(R.string.settings_tries_the_tv_s_standard_connection_first)
    PlaybackCompatibilityTestMode.RELIABLE_CONNECTION ->
        stringResource(R.string.settings_tries_the_more_reliable_network_connection_first)
    PlaybackCompatibilityTestMode.VIDEO_ONLY ->
        stringResource(R.string.settings_skips_camera_sound)
    PlaybackCompatibilityTestMode.RELIABLE_VIDEO_ONLY ->
        stringResource(R.string.settings_uses_the_reliable_connection_and_skips_camera_so)
}

@Composable
internal fun compatibilityTestModeTechnicalDetails(mode: PlaybackCompatibilityTestMode): String = when (mode) {
    PlaybackCompatibilityTestMode.AUTOMATIC ->
        stringResource(R.string.settings_saved_choice_first_otherwise_follows_prefer_rtp)
    PlaybackCompatibilityTestMode.STANDARD_CONNECTION ->
        stringResource(R.string.settings_default_rtsp_transport_first_audio_enabled_hardw)
    PlaybackCompatibilityTestMode.RELIABLE_CONNECTION ->
        stringResource(R.string.settings_rtp_over_tcp_first_audio_enabled_hardware_platfo)
    PlaybackCompatibilityTestMode.VIDEO_ONLY ->
        stringResource(R.string.settings_transport_follows_prefer_rtp_over_tcp_audio_trac)
    PlaybackCompatibilityTestMode.RELIABLE_VIDEO_ONLY ->
        stringResource(R.string.settings_rtp_over_tcp_first_audio_track_disabled_decoder)
}

@Composable
internal fun ConnectionSettingsScreen(
    state: Phase0UiState,
    onUpdateLiveRoute: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onForgetServer: () -> Unit,
    onBack: () -> Unit,
    initialFocusRequester: FocusRequester,
) {
    val profile = state.activeProfile ?: return
    var liveHost by rememberSaveable(profile) { mutableStateOf(profile.rtspHostOverride.orEmpty()) }
    var livePort by rememberSaveable(profile) { mutableStateOf(profile.rtspPort.toString()) }
    val inputFocusCoordinator = remember { TvInputFocusCoordinator() }
    val saveFocusRequester = remember { FocusRequester() }
    SettingsDetailColumn(
        title = stringResource(R.string.settings_connection),
        subtitle = stringResource(R.string.settings_manage_this_device_s_connection),
        onBack = onBack,
    ) {
        SettingsSection(stringResource(R.string.settings_account), stringResource(R.string.settings_the_server_and_account_opah_uses_on_this_device)) {
            ReadOnlyValue(stringResource(R.string.native_server), profile.apiBaseUrl)
            ReadOnlyValue(stringResource(R.string.settings_account), profile.username)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryAction(
                    focusKey = "settings:connection:sign-out",
                    label = stringResource(R.string.native_sign_out),
                    onClick = onSignOut,
                    externalFocusRequester = initialFocusRequester,
                )
                SecondaryAction(
                    focusKey = "settings:connection:forget",
                    label = stringResource(R.string.settings_forget_connection),
                    onClick = onForgetServer,
                )
            }
        }
        SettingsSection(stringResource(R.string.native_live_video_route_2), stringResource(R.string.settings_only_change_this_if_live_video_cannot_connect)) {
            ProductionTvInput(
                label = stringResource(R.string.settings_live_video_host_optional),
                value = liveHost,
                onValueChange = { liveHost = it },
                placeholder = stringResource(R.string.settings_use_the_same_server),
                enabled = true,
                inputKey = "settings:live-host",
                focusCoordinator = inputFocusCoordinator,
                nextInputKey = "settings:live-port",
            )
            ProductionTvInput(
                label = stringResource(R.string.native_live_video_port),
                value = livePort,
                onValueChange = { livePort = it.filter(Char::isDigit) },
                placeholder = "8554",
                enabled = true,
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
                inputKey = "settings:live-port",
                focusCoordinator = inputFocusCoordinator,
                previousInputKey = "settings:live-host",
                nextFocusRequester = saveFocusRequester,
            )
            Button(
                onClick = { onUpdateLiveRoute(liveHost, livePort) },
                modifier = Modifier.focusRequester(saveFocusRequester),
            ) { Text(stringResource(R.string.settings_save_live_video_route)) }
        }
    }
}

@Composable
internal fun FlatSettingsDetailColumn(
    title: String,
    subtitle: String,
    onBack: (() -> Unit)?,
    content: LazyListScope.() -> Unit,
) {
    onBack?.let { BackHandler(onBack = it) }
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(
                start = 24.dp,
                top = 18.dp,
                end = 24.dp,
                bottom = 10.dp,
            ),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

@Composable
internal fun FlatSettingsSectionHeader(
    title: String,
    subtitle: String? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(
            start = 10.dp,
            top = 14.dp,
            end = 10.dp,
            bottom = 6.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        subtitle?.let { value ->
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun FlatSettingsRow(
    focusKey: String,
    title: String,
    value: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    focusable: Boolean = enabled,
    selected: Boolean = false,
    restoreFocusKey: String? = null,
    onFocusRestored: () -> Unit = {},
    externalFocusRequester: FocusRequester? = null,
    onFocusStateChanged: (Boolean) -> Unit = {},
    accessibilityLabel: String = listOfNotNull(title, value).joinToString(", "),
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsRow(
            focusKey = focusKey,
            title = title,
            value = value,
            onClick = onClick,
            enabled = enabled,
            focusable = focusable,
            selected = selected,
            restoreFocusKey = restoreFocusKey,
            onFocusRestored = onFocusRestored,
            externalFocusRequester = externalFocusRequester,
            onFocusStateChanged = onFocusStateChanged,
            accessibilityLabel = accessibilityLabel,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)),
        )
    }
}

@Composable
internal fun FlatSettingsToggleRow(
    focusKey: String,
    label: String,
    value: Boolean,
    enabled: Boolean,
    focusable: Boolean = enabled,
    onChange: (Boolean) -> Unit,
) {
    FlatSettingsRow(
        focusKey = focusKey,
        title = label,
        value = if (value) stringResource(R.string.native_state_on) else stringResource(R.string.native_state_off),
        enabled = enabled,
        focusable = focusable,
        selected = value,
        onClick = { onChange(!value) },
    )
}

@Composable
private fun SettingsDetailColumn(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    // The content lambda resolves strings (stringResource) and calls
    // @Composable helpers (e.g. appUpdateStatusTitle), so it must run in a
    // @Composable scope. It is invoked directly below instead of via
    // apply(), which only accepts a plain lambda.
    content: @Composable SettingsDetailScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = SettingsDetailScope()
    scope.content()
    val entries = scope.entries
    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(
                start = 24.dp,
                top = 18.dp,
                end = 24.dp,
                bottom = 10.dp,
            ),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(entries, key = SettingsDetailEntry::key) { entry -> entry.content() }
        }
    }
}

private class SettingsDetailScope {
    val entries = mutableListOf<SettingsDetailEntry>()
    private val sectionOccurrences = mutableMapOf<String, Int>()
    private var itemCount = 0

    fun SettingsSection(
        title: String,
        subtitle: String? = null,
        content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
    ) {
        val occurrence = sectionOccurrences.getOrDefault(title, 0)
        sectionOccurrences[title] = occurrence + 1
        entries += SettingsDetailEntry("section:$title:$occurrence:heading") {
            FlatSettingsSectionHeader(title = title, subtitle = subtitle)
        }
        entries += SettingsDetailEntry("section:$title:$occurrence:content") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content,
            )
        }
    }

    fun SettingsItem(content: @Composable () -> Unit) {
        entries += SettingsDetailEntry("item:${itemCount++}", content)
    }
}

private data class SettingsDetailEntry(
    val key: String,
    val content: @Composable () -> Unit,
)

@Composable
internal fun SafeBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    initialFocusRequester: FocusRequester? = null,
    label: String = stringResource(R.string.settings_back),
) {
    var focused by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        armed = false
        if (focused) {
            delay(400)
            armed = true
        }
    }
    Button(
        onClick = { if (armed) onClick() },
        modifier = modifier
            .then(
                if (initialFocusRequester == null) Modifier else Modifier.focusRequester(initialFocusRequester),
            )
            .onFocusChanged { focused = it.isFocused },
    ) { Text(label) }
}
