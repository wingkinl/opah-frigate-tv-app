package app.opah.tv.data.update

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.updateCheckDataStore by preferencesDataStore(name = "opah_update_check")

class DataStoreUpdateCheckCache(
    private val context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : UpdateCheckCache {
    override suspend fun read(): CachedAppRelease? {
        val encoded = context.updateCheckDataStore.data.first()[LATEST_RELEASE] ?: return null
        return runCatching { json.decodeFromString<StoredUpdateCheck>(encoded).toModel() }
            .getOrNull()
    }

    override suspend fun write(value: CachedAppRelease) {
        val encoded = json.encodeToString(StoredUpdateCheck.from(value))
        context.updateCheckDataStore.edit { preferences ->
            preferences[LATEST_RELEASE] = encoded
        }
    }

    @Serializable
    private data class StoredUpdateCheck(
        val schema: Int,
        val checkedAtEpochMillis: Long,
        val tagName: String,
        val major: Int,
        val minor: Int,
        val patch: Int,
        // Default keeps entries cached by older builds readable.
        val buildNumber: Int = 0,
        val releasePageUrl: String,
        val releaseNotes: String = "",
        val apkName: String,
        val apkDownloadUrl: String,
        val apkSizeBytes: Long,
        val apkSha256Digest: String?,
        // Nullable with defaults: this fork's releases publish no .sha256
        // checksum file, and older cached entries have no buildNumber.
        val checksumName: String? = null,
        val checksumDownloadUrl: String? = null,
        val checksumSizeBytes: Long = 0L,
        val checksumSha256Digest: String? = null,
    ) {
        fun toModel(): CachedAppRelease {
            require(schema == CURRENT_SCHEMA)
            return CachedAppRelease(
                checkedAtEpochMillis = checkedAtEpochMillis,
                release = AppRelease(
                    tagName = tagName,
                    version = AppVersion(major, minor, patch),
                    buildNumber = buildNumber,
                    releasePageUrl = releasePageUrl,
                    releaseNotes = releaseNotes,
                    apk = AppReleaseAsset(
                        apkName,
                        apkDownloadUrl,
                        apkSizeBytes,
                        apkSha256Digest,
                    ),
                    checksum = if (checksumName != null && checksumDownloadUrl != null) {
                        AppReleaseAsset(
                            checksumName,
                            checksumDownloadUrl,
                            checksumSizeBytes,
                            checksumSha256Digest,
                        )
                    } else {
                        null
                    },
                ),
            )
        }

        companion object {
            fun from(value: CachedAppRelease): StoredUpdateCheck = StoredUpdateCheck(
                schema = CURRENT_SCHEMA,
                checkedAtEpochMillis = value.checkedAtEpochMillis,
                tagName = value.release.tagName,
                major = value.release.version.major,
                minor = value.release.version.minor,
                patch = value.release.version.patch,
                buildNumber = value.release.buildNumber,
                releasePageUrl = value.release.releasePageUrl,
                releaseNotes = value.release.releaseNotes,
                apkName = value.release.apk.name,
                apkDownloadUrl = value.release.apk.downloadUrl,
                apkSizeBytes = value.release.apk.sizeBytes,
                apkSha256Digest = value.release.apk.sha256Digest,
                checksumName = value.release.checksum?.name,
                checksumDownloadUrl = value.release.checksum?.downloadUrl,
                checksumSizeBytes = value.release.checksum?.sizeBytes ?: 0L,
                checksumSha256Digest = value.release.checksum?.sha256Digest,
            )
        }
    }

    private companion object {
        const val CURRENT_SCHEMA = 1
        val LATEST_RELEASE = stringPreferencesKey("latest_release")
    }
}
