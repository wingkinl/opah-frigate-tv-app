package app.opah.tv.data.update

data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<AppVersion> {
    val canonical: String get() = "$major.$minor.$patch"

    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    companion object {
        private val VERSION_PATTERN = Regex(
            """^v?(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:[-+][0-9A-Za-z.-]+)?$""",
        )

        /** Build suffixes are ignored because GitHub update releases use stable X.Y.Z tags. */
        fun parse(value: String): AppVersion? {
            val match = VERSION_PATTERN.matchEntire(value.trim()) ?: return null
            return AppVersion(
                major = match.groupValues[1].toIntOrNull() ?: return null,
                minor = match.groupValues[2].toIntOrNull() ?: return null,
                patch = match.groupValues[3].toIntOrNull() ?: return null,
            )
        }
    }
}

data class AppReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    /** Lowercase hexadecimal SHA-256 reported by GitHub, when GitHub provides one. */
    val sha256Digest: String? = null,
)

data class AppRelease(
    val tagName: String,
    val version: AppVersion,
    /** CI run number from a fork tag (`opah-X.Y.Z-<run>`); 0 for upstream-style `vX.Y.Z` tags. */
    val buildNumber: Int = 0,
    val releasePageUrl: String,
    val apk: AppReleaseAsset,
    /** Null when the release publishes no `.sha256` checksum file. */
    val checksum: AppReleaseAsset?,
    val releaseNotes: String = "",
)

/**
 * Parses a release tag from this fork (`opah-X.Y.Z-<run number>`) or an
 * upstream-style stable tag (`vX.Y.Z`, build number 0). Returns the version
 * and build (run) number, or null when the tag is not accepted.
 *
 * The `opah-` prefix is stripped and the trailing `-<digits>` run number is
 * split off before parsing the version: [AppVersion.parse] would otherwise
 * swallow the run number as an ignored build suffix.
 */
internal fun parseReleaseTag(tagName: String): Pair<AppVersion, Int>? {
    if (tagName.startsWith("opah-")) {
        val rest = tagName.removePrefix("opah-")
        val separator = rest.lastIndexOf('-')
        if (separator < 0) return null
        val version = AppVersion.parse(rest.substring(0, separator)) ?: return null
        val buildNumber = rest.substring(separator + 1).toIntOrNull() ?: return null
        if (buildNumber <= 0) return null
        if (tagName != "opah-${version.canonical}-$buildNumber") return null
        return version to buildNumber
    }
    val version = AppVersion.parse(tagName) ?: return null
    if (tagName != "v${version.canonical}") return null
    return version to 0
}

enum class AppUpdateAvailability {
    UP_TO_DATE,
    UPDATE_AVAILABLE,
}

enum class UpdateCheckSource {
    NETWORK,
    CACHE,
    STALE_CACHE,
}

data class AppUpdateCheckResult(
    val availability: AppUpdateAvailability,
    val latestRelease: AppRelease,
    val checkedAtEpochMillis: Long,
    val source: UpdateCheckSource,
) {
    val availableRelease: AppRelease?
        get() = latestRelease.takeIf { availability == AppUpdateAvailability.UPDATE_AVAILABLE }
}

data class CachedAppRelease(
    val checkedAtEpochMillis: Long,
    val release: AppRelease,
)

interface AppReleaseGateway {
    suspend fun latestRelease(): AppRelease
}

interface UpdateCheckCache {
    suspend fun read(): CachedAppRelease?
    suspend fun write(value: CachedAppRelease)
}

enum class AppUpdateErrorCode {
    CONNECTION,
    RATE_LIMITED,
    NO_RELEASE,
    INVALID_RESPONSE,
    INVALID_INSTALLED_VERSION,
    DOWNLOAD_FAILED,
    VERIFICATION_FAILED,
}

data class PreparedAppUpdate(
    val apkPath: String,
    val version: AppVersion,
)

class AppUpdateException(
    val code: AppUpdateErrorCode,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
