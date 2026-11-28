package app.opah.tv.ui.views

import android.content.Context
import app.opah.tv.R

/** A snapshot is never evidence that a live player is running. */
internal fun cameraPreviewStatus(
    context: Context? = null,
    loadedAtMillis: Long?,
    hasImage: Boolean,
    unavailable: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    val age = loadedAtMillis?.let { (nowMillis - it).coerceAtLeast(0) }
    val updated = when {
        age == null -> null
        age < 60_000L -> context?.getString(R.string.native_camstatus_just_now) ?: "just now"
        age < 3_600_000L -> context?.getString(R.string.native_camstatus_min_ago, (age / 60_000L).toInt()) ?: "${age / 60_000L} min ago"
        age < 86_400_000L -> context?.getString(R.string.native_camstatus_hr_ago, (age / 3_600_000L).toInt()) ?: "${age / 86_400_000L} hr ago"
        else -> context?.getString(R.string.native_camstatus_days_ago, (age / 86_400_000L).toInt()) ?: "${age / 86_400_000L} days ago"
    }
    return when {
        unavailable && hasImage && updated != null -> context?.getString(R.string.native_camstatus_preview_unavailable_last, updated) ?: "Preview unavailable · last $updated"
        unavailable -> context?.getString(R.string.review_preview_unavailable) ?: "Preview unavailable"
        !hasImage -> context?.getString(R.string.native_camstatus_loading_preview) ?: "Loading preview"
        updated != null -> context?.getString(R.string.native_camstatus_preview_checked, updated) ?: "Preview · checked $updated"
        else -> context?.getString(R.string.home_preview) ?: "Preview"
    }
}

internal fun nextNativeMonitorExitMinutes(current: Int?): Int? = when (current) {
    null -> 30
    30 -> 60
    60 -> 120
    else -> null
}
