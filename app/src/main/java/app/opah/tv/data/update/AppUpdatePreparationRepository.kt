package app.opah.tv.data.update

import java.io.File

class AppUpdatePreparationRepository(
    private val downloadClient: AppUpdateDownloadClient,
    private val packageVerifier: AppUpdatePackageVerifier,
    private val updateDirectory: File,
) {
    /**
     * Downloads, verifies and prepares the APK for [release].
     * [onProgress] is forwarded to the download client (bytes downloaded
     * so far and the expected total, throttled to whole percentage-point
     * changes) so the UI can show the download progress (build 40).
     */
    suspend fun prepare(
        release: AppRelease,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): PreparedAppUpdate {
        val apk = downloadClient.downloadAndVerify(release, updateDirectory, onProgress)
        return try {
            packageVerifier.verify(apk, release.version)
            PreparedAppUpdate(apk.absolutePath, release.version)
        } catch (error: Throwable) {
            apk.delete()
            throw error
        }
    }
}
