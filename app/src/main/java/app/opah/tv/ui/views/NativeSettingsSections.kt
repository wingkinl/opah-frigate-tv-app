package app.opah.tv.ui.views

import androidx.annotation.StringRes
import app.opah.tv.R

internal enum class NativeAlertSection(@StringRes val labelRes: Int) {
    ACTIVITY(R.string.native_activity_title),
    SCHEDULE(R.string.native_alert_tab_schedule),
    PREVIEW(R.string.home_preview),
    DELIVERY(R.string.native_alert_tab_delivery),
}

/** Existing controls are grouped without changing their actions or availability policies. */
internal fun alertSectionForKey(key: String): NativeAlertSection? = when {
    key in setOf("alerts:saving", "alerts:status", "alerts:error", "alerts:enabled") -> null
    key == "alerts:when" || key.startsWith("alerts:schedule:") || key.startsWith("alerts:snooze") ->
        NativeAlertSection.SCHEDULE
    key.startsWith("alerts:privacy") || key in setOf(
        "alerts:display", "alerts:duration", "alerts:vertical", "alerts:horizontal", "alerts:image", "alerts:interactive",
    ) -> NativeAlertSection.PREVIEW
    key.startsWith("alerts:test:") || key.startsWith("alerts:delivery") ||
        key in setOf("alerts:android", "alerts:overlay") -> NativeAlertSection.DELIVERY
    else -> NativeAlertSection.ACTIVITY
}
