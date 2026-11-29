package app.opah.tv.data.model

data class ConnectionProfile(
    val apiBaseUrl: String,
    val username: String,
    val rtspHostOverride: String? = null,
    val rtspPort: Int = 8554,
) {
    /**
     * Fork change (2026-11-26): no longer port-based. Upstream returned true
     * only for Frigate's direct port 5000. A profile is unauthenticated when
     * it was saved without credentials (username "anonymous"), on any port —
     * e.g. a no-login reverse proxy on :25000. Callers key login, session
     * restore and live playback off this flag, so they all follow the
     * profile instead of the port. Name kept to avoid touching call sites.
     */
    val usesUnauthenticatedFrigatePort: Boolean
        get() = username == "anonymous"
}

data class FrigateUserProfile(
    val username: String,
    val role: String,
    val allowedCameras: Set<String>,
)

data class Camera(
    val name: String,
    val displayName: String,
    val order: Int,
    val streams: List<LiveStreamOption>,
)

data class CameraGroup(
    val name: String,
    val displayName: String,
    val cameraNames: List<String>,
    val order: Int,
)

data class SavedCameraView(
    val id: String,
    val name: String,
    val firstCameraName: String,
    val secondCameraName: String,
    val thirdCameraName: String? = null,
    val fourthCameraName: String? = null,
) {
    val cameraNames: List<String>
        get() = listOfNotNull(firstCameraName, secondCameraName, thirdCameraName, fourthCameraName)
}

data class CameraPtzInfo(
    val cameraName: String,
    val features: Set<String>,
    val presets: List<String>,
) {
    val canMove: Boolean get() = "pt" in features
    val canZoom: Boolean get() = "zoom" in features
    val canFocus: Boolean get() = "focus" in features
    val hasControls: Boolean get() = canMove || canZoom || canFocus || presets.isNotEmpty()
}

data class LiveStreamOption(
    val label: String,
    val streamName: String,
    val metadata: StreamMetadata? = null,
)

data class StreamMetadata(
    val streamName: String,
    val available: Boolean,
    val videoCodec: VideoCodec = VideoCodec.UNKNOWN,
    val audioCodec: AudioCodec = AudioCodec.UNKNOWN,
    val width: Int? = null,
    val height: Int? = null,
    val evidence: List<String> = emptyList(),
)

enum class VideoCodec(val displayName: String, val mimeType: String?) {
    AVC("H.264 / AVC", "video/avc"),
    HEVC("H.265 / HEVC", "video/hevc"),
    UNKNOWN("Unknown", null),
}

enum class AudioCodec(val displayName: String, val mimeType: String?) {
    OPUS("Opus", "audio/opus"),
    AAC("AAC", "audio/mp4a-latm"),
    PCMA("G.711 A-law", "audio/g711-alaw"),
    PCMU("G.711 mu-law", "audio/g711-mlaw"),
    NONE("None reported", null),
    UNKNOWN("Unknown", null),
}

data class ReviewItem(
    val id: String,
    val camera: String,
    val startTime: Double,
    val endTime: Double?,
    val severity: ReviewSeverity,
    val thumbnailPath: String? = null,
    val objects: List<String>,
    val zones: List<String>,
    val hasBeenReviewed: Boolean,
    val recordingAvailable: Boolean? = null,
    val audio: List<String> = emptyList(),
    val detectionIds: List<String> = emptyList(),
    val subLabels: List<String> = emptyList(),
    val summary: ReviewSummaryMetadata? = null,
    val linkedEvents: List<SearchEvent> = emptyList(),
    val rawSeverity: String? = null,
    val significantMotionAreas: List<Int> = emptyList(),
)

/** A Review snapshot carried by Frigate's real-time channel, before REST reconciliation. */
data class RealtimeReviewItem(
    val id: String,
    val camera: String,
    val startTime: Double,
    val endTime: Double?,
    val severity: ReviewSeverity,
    val rawSeverity: String?,
    val thumbnailPath: String?,
    val objects: Set<String> = emptySet(),
    val zones: Set<String> = emptySet(),
    val audio: Set<String> = emptySet(),
    val detectionIds: Set<String> = emptySet(),
    val subLabels: Set<String> = emptySet(),
    val significantMotionAreas: Set<Int> = emptySet(),
    val summary: ReviewSummaryMetadata? = null,
    val hasBeenReviewed: Boolean? = null,
)

data class RealtimeReviewUpdate(
    val lifecycle: ReviewLifecycle,
    val rawLifecycle: String?,
    val before: RealtimeReviewItem?,
    val after: RealtimeReviewItem,
)

data class ReviewSummaryMetadata(
    val title: String? = null,
    val shortSummary: String? = null,
    val scene: String? = null,
    val potentialThreatLevel: Int? = null,
    val otherConcerns: List<String> = emptyList(),
)

data class ReviewCounts(
    val reviewedAlerts: Int = 0,
    val reviewedDetections: Int = 0,
    val totalAlerts: Int = 0,
    val totalDetections: Int = 0,
) {
    val unreviewedAlerts: Int get() = (totalAlerts - reviewedAlerts).coerceAtLeast(0)
    val unreviewedDetections: Int get() = (totalDetections - reviewedDetections).coerceAtLeast(0)
    val unreviewedTotal: Int get() = unreviewedAlerts + unreviewedDetections
}

data class ReviewSearchQuery(
    val cameras: Set<String>,
    val severity: ReviewSeverity? = null,
    val label: String? = null,
    val zone: String? = null,
    val reviewed: Boolean? = null,
    val after: Double? = null,
    val before: Double? = null,
    val limit: Int = 100,
)

data class EventSearchQuery(
    val text: String?,
    val cameras: Set<String>,
    val after: Double? = null,
    val before: Double? = null,
    val label: String? = null,
    val subLabel: String? = null,
    val zone: String? = null,
    val recognizedLicensePlate: String? = null,
    val eventId: String? = null,
    val limit: Int = 50,
)

private const val MAX_LITERAL_LICENSE_PLATE_FILTER_LENGTH = 32

/**
 * Keeps license-plate lookups on Frigate's literal-match path. Older supported
 * Frigate versions interpret several punctuation characters as raw regular
 * expressions, so every caller must use this policy before sending a filter.
 */
internal fun isSafeLiteralLicensePlateFilter(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.length in 1..MAX_LITERAL_LICENSE_PLATE_FILTER_LENGTH &&
        trimmed.all { character ->
            character.isLetterOrDigit() || character == ' ' || character == '-' || character == '_'
        }
}

data class SearchEvent(
    val id: String,
    val camera: String,
    val label: String,
    val subLabel: String? = null,
    val zones: List<String> = emptyList(),
    val startTime: Double,
    val endTime: Double?,
    val description: String? = null,
    val recognizedLicensePlate: String? = null,
    val recognizedLicensePlateScore: Double? = null,
    val averageEstimatedSpeed: Double? = null,
    val attributes: List<String> = emptyList(),
    val hasClip: Boolean = true,
)

data class RecordingSegment(
    val startTime: Double,
    val endTime: Double,
)

data class RecordingHourSummary(
    val day: String,
    val hour: Int,
    val durationSeconds: Int,
    val motionSeconds: Double,
    val objectSeconds: Double,
    val eventCount: Int,
)

data class MotionActivity(
    val startTime: Double,
    val motion: Double,
    val camera: String,
)

data class RecordingExport(
    val id: String,
    val camera: String,
    val name: String,
    val createdAt: Double,
    val videoPath: String,
    val thumbnailPath: String?,
    val inProgress: Boolean,
    val incidentId: String? = null,
)

data class RecordingExportStart(
    val exportId: String,
    val message: String,
)

enum class ReviewSeverity {
    ALERT,
    DETECTION,
    SIGNIFICANT_MOTION,
    UNKNOWN,
}

enum class ReviewLifecycle {
    NEW,
    UPDATE,
    END,
    GENAI,
    UNKNOWN,
}

data class BirdseyeStatus(
    val enabled: Boolean,
    val restreamConfigured: Boolean,
    val streamAvailable: Boolean,
    val streamName: String? = null,
) {
    val playable: Boolean
        get() = enabled && restreamConfigured && streamAvailable && streamName != null
}

data class DecoderCapability(
    val name: String,
    val mimeType: String,
    val hardwareAccelerated: Boolean?,
    val softwareOnly: Boolean?,
    val vendor: Boolean?,
    val adaptivePlayback: Boolean,
    val maxSupportedInstances: Int? = null,
)

data class CodecCapability(
    val label: String,
    val mimeType: String,
    val decoders: List<DecoderCapability>,
) {
    val supported: Boolean get() = decoders.isNotEmpty()
    val hasHardwareDecoder: Boolean get() = decoders.any { it.hardwareAccelerated == true }
}

data class DeviceDiagnostics(
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val apiLevel: Int,
    val codecs: List<CodecCapability>,
)

data class DiscoverySnapshot(
    val frigateVersion: String,
    val user: FrigateUserProfile,
    val cameras: List<Camera>,
    val streamMetadata: Map<String, StreamMetadata>,
    val recentReviewItems: List<ReviewItem>,
    val birdseye: BirdseyeStatus,
    val warnings: List<String> = emptyList(),
    val versionCompatibility: ServerVersionCompatibility = ServerVersionCompatibility.UNKNOWN,
    val authorizedCameraNames: Map<String, String> = cameras.associate { it.name to it.displayName },
    val capabilities: FrigateCapabilities = FrigateCapabilities.unknown(),
    val ptzCameras: Map<String, CameraPtzInfo> = emptyMap(),
    val cameraGroups: List<CameraGroup> = emptyList(),
)

data class RecordingStorageVolume(
    val totalMiB: Double,
    val usedMiB: Double,
    val freeMiB: Double,
)

data class CameraStorageUsage(
    val cameraName: String,
    val displayName: String,
    val usageMiB: Double,
    val percentageOfTotal: Double,
    val bandwidthMiBPerHour: Double,
)

data class RecordingStorageSummary(
    val volume: RecordingStorageVolume,
    val cameras: List<CameraStorageUsage>,
    val allCameraUsageMiB: Double,
    val otherUsageMiB: Double,
) {
    val unusedMiB: Double get() = volume.freeMiB.coerceAtLeast(0.0)
}

data class DetectorPerformance(
    val name: String,
    val inferenceSpeedMs: Double?,
)

data class AcceleratorPerformance(
    val name: String,
    val kind: String,
    val usagePercent: Double?,
    val memoryPercent: Double?,
)

data class CameraPerformance(
    val cameraName: String,
    val displayName: String,
    val cameraFps: Double?,
    val processFps: Double?,
    val detectionFps: Double?,
    val skippedFps: Double?,
)

data class TemperatureReading(
    val name: String,
    val celsius: Double,
)

data class FrigatePerformanceSummary(
    val version: String,
    val uptimeSeconds: Double?,
    val cameraFps: Double?,
    val processFps: Double?,
    val detectionFps: Double?,
    val skippedFps: Double?,
    val systemCpuPercent: Double?,
    val frigateCpuPercent: Double?,
    val frigateMemoryPercent: Double?,
    val detectors: List<DetectorPerformance>,
    val accelerators: List<AcceleratorPerformance>,
    val cameras: List<CameraPerformance>,
    val temperatures: List<TemperatureReading>,
)

data class FrigateInformationSummary(
    val performance: FrigatePerformanceSummary,
    val storage: RecordingStorageSummary,
)

enum class ServerVersionCompatibility {
    SUPPORTED,
    COMPATIBLE_UNVERIFIED,
    UNSUPPORTED,
    UNKNOWN,
}

enum class FrigateApiGeneration {
    V0_17,
    V0_18,
    UNKNOWN,
}

data class ServerVersionInfo(
    val rawVersion: String,
    val major: Int?,
    val minor: Int?,
    val patch: Int?,
    val compatibility: ServerVersionCompatibility,
    val warning: String? = null,
    val normalizedVersion: String = rawVersion.trim().removePrefix("v").lowercase(),
    val prerelease: String? = null,
    val apiGeneration: FrigateApiGeneration = FrigateApiGeneration.UNKNOWN,
    val validatedContract: Boolean = compatibility == ServerVersionCompatibility.SUPPORTED,
    val latestTestedBuild: String? = null,
)

enum class StreamPreference {
    AUTOMATIC,
    MAIN,
    LOW_BANDWIDTH,
}

data class StreamSelection(
    val option: LiveStreamOption,
    val reason: String,
)

data class AppSettings(
    val streamPreference: StreamPreference = StreamPreference.AUTOMATIC,
    val autoHidePlayerControls: Boolean = true,
    val wallpaperMode: WallpaperMode = WallpaperMode.CINEMATIC,
    val preferRtpTcp: Boolean = true,
    val startLiveMuted: Boolean = false,
    val diagnosticsEnabled: Boolean = true,
    val automaticUpdateChecksEnabled: Boolean = true,
    val appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
    val languagePreference: LanguagePreference = LanguagePreference.SYSTEM,
    val customThemeColors: CustomThemeColors = CustomThemeColors(),
    val stretchedCameraNames: Set<String> = emptySet(),
    val savedCameraViews: List<SavedCameraView> = emptyList(),
    val reducedMotion: Boolean = false,
    val reducedTransparency: Boolean = false,
    val highContrast: Boolean = false,
    val subtleRoundedCorners: Boolean = false,
    val favoriteCameraNames: List<String> = emptyList(),
    val hiddenHomeCameraNames: Set<String> = emptySet(),
    val favoriteViewIds: List<String> = emptyList(),
    val startupTarget: StartupTarget = StartupTarget(),
    val lastViewedTarget: StartupTarget? = null,
    val autoMarkReviewedAfterPlayback: Boolean = false,
    val recentActivitySearches: List<String> = emptyList(),
    // DEV-ONLY DEBUG SECTION — remove before final release. Blur tuning
    // for the navigation-rail scrim (BlurredScrim.kt): the values are
    // persisted like any other setting and read back on the next rail
    // open. Defaults are the user's tuned values from build-35 testing
    // (radius 2, tint 30%, blurred scrim on; downscale 4), see
    // BlurredScrimDefaults — NOT the build-34 defaults (radius 7,
    // downscale 6). These defaults are what ships when the Dev section
    // is eventually removed.
    val devBlurRadius: Int = BlurredScrimDefaults.RADIUS,
    val devBlurCaptureDownscale: Int = BlurredScrimDefaults.CAPTURE_DOWNSCALE,
    val devBlurTintPercent: Int = BlurredScrimDefaults.TINT_PERCENT,
    val devBlurredScrimEnabled: Boolean = BlurredScrimDefaults.ENABLED,
    // DEV-ONLY DEBUG SECTION — remove before final release. The
    // navigation-rail style the user is trying (build 37): the five
    // choices from the rail mockups, persisted like any other setting.
    // DEFAULT IS OPAQUE_GLASS, not CURRENT — the user picked mockup C
    // ("Opaque glass", the less transparent bar) as the style build 37
    // ships with. CURRENT stays in the list so the user can compare and
    // go back to the existing look.
    val devRailStyle: DevRailStyle = DevRailStyle.OPAQUE_GLASS,
)

/** DEV-ONLY rail styles (build 37) — remove before final release,
 *  together with the Dev section. The five choices on the Dev settings
 *  page, in list order: CURRENT is the existing transparent light
 *  frosted-glass rail + the Dev tint value; SOLID is mockup A (solid
 *  opaque white rail, dark text); DARK is mockup B (solid dark navy
 *  rail, near-white text); OPAQUE_GLASS is mockup C (milky-white
 *  frosted glass, ~70% white, hairline + drop shadow, dark text);
 *  DARKER_TINT is mockup D (current transparent glass rail, dark text,
 *  scrim tint fixed at DARKER_TINT_PERCENT, overriding the Dev tint
 *  value while active). Stored in DataStore by .name; see
 *  SettingsRepository.DEV_RAIL_STYLE. LIGHT + WALLPAPER-OFF BOOST
 *  (build 37 refinement): in Light mode with the wallpaper OFF the
 *  glass styles go near-opaque white — CURRENT / DARKER_TINT use a 90%
 *  white top/mid fading to ~95% at the bottom, OPAQUE_GLASS rises from
 *  ~70% to 90% white; SOLID and DARK are already opaque and unchanged.
 *  See NativeTheme.nativeRailBackground and
 *  NativeOpahController.boostRailOpacity. Public (not internal): the
 *  AppSettings field and the ViewModel updater are public, and Kotlin
 *  forbids a public function from exposing an internal parameter type
 *  (run #37 compile failure). */
enum class DevRailStyle {
    CURRENT,
    SOLID,
    DARK,
    OPAQUE_GLASS,
    DARKER_TINT,
    ;

    companion object {
        /** Fixed scrim tint (percent) while DARKER_TINT is active —
         *  overrides the Dev tint control; see BlurredScrim.applySettings. */
        const val DARKER_TINT_PERCENT = 55
    }
}

/** Defaults and valid ranges for the DEV-ONLY blur tuning. Single source
 *  of truth: AppSettings defaults, the ViewModel updaters, and
 *  BlurredScrim all read these — keep them in sync by construction, and
 *  delete this object together with the Dev section when it is removed.
 *  Defaults are the user's tuned values from build-35 testing (radius 2,
 *  downscale 4, tint 30%), NOT build 34's (radius 7, downscale 6):
 *  build 34 captured into a fixed 320px-wide bitmap and the content host
 *  is ~1830px wide at 1080p, i.e. ~5.7x, so 6 was the faithful build-34
 *  divisor; the user found radius 2 / downscale 4 looks better, so 4 is
 *  now the default (a ~458px capture — less downscaled, sharper, lighter
 *  blur than build 34). */
internal object BlurredScrimDefaults {
    const val RADIUS = 2
    const val MIN_RADIUS = 1
    const val MAX_RADIUS = 15
    const val CAPTURE_DOWNSCALE = 4
    val CAPTURE_DOWNSCALE_OPTIONS = listOf(4, 6, 8, 12, 16)
    const val TINT_PERCENT = 30
    const val MIN_TINT_PERCENT = 0
    const val MAX_TINT_PERCENT = 60
    const val TINT_PERCENT_STEP = 5
    const val ENABLED = true
}

data class StartupTarget(
    val kind: StartupTargetKind = StartupTargetKind.HOME,
    val value: String? = null,
)

enum class StartupTargetKind {
    HOME,
    LAST_VIEWED,
    CAMERA,
    SAVED_VIEW,
    CAMERA_GROUP,
    BIRDSEYE,
}

data class CustomThemeColors(
    val accentArgb: Int = 0xFFFF7048.toInt(),
    val backgroundArgb: Int = 0xFF07111F.toInt(),
)

enum class AppearanceMode {
    SYSTEM,
    DARK,
    LIGHT,
    CUSTOM,
}

/** Which wallpaper shows behind the app, if any. Default CINEMATIC keeps the
 * build-24 behaviour (the bundled cinematic wallpaper on); OFF restores the
 * pre-wallpaper dark canvas exactly. */
enum class WallpaperMode {
    OFF,
    CINEMATIC,
    MOONLIT,
    DUSK,
}

enum class LanguagePreference {
    SYSTEM,
    ENGLISH,
    CHINESE,
}
