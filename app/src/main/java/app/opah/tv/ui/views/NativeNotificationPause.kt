package app.opah.tv.ui.views

import android.content.Context
import app.opah.tv.R
import app.opah.tv.notifications.NotificationPauseSnapshot
import java.text.DateFormat
import java.util.Date

/** Localised variant; prefer this at native-view call sites where a Context is in scope. */
internal fun notificationPauseLabel(context: Context, pause: NotificationPauseSnapshot): String = when {
    !pause.available -> context.getString(R.string.native_pause_needs_attention)
    !pause.paused -> context.getString(R.string.native_pause_not_paused)
    pause.untilEpochMillis != null -> context.getString(
        R.string.native_pause_until,
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(pause.untilEpochMillis)),
    )
    else -> context.getString(R.string.activity_paused)
}

internal fun notificationPauseRows(
    context: Context,
    pause: NotificationPauseSnapshot,
    busy: Boolean,
    error: String?,
): List<NativeRowModel> = buildList {
    add(
        NativeRowModel(
            "pause:status",
            context.getString(R.string.native_pause_status_title),
            notificationPauseLabel(context, pause),
            kind = NativeRowKind.INFORMATION,
        ),
    )
    error?.let {
        add(
            NativeRowModel(
                "pause:error",
                context.getString(R.string.native_pause_needs_attention_title),
                it,
                kind = NativeRowKind.INFORMATION,
            ),
        )
    }
    add(NativeRowModel("pause:15", context.getString(R.string.native_pause_15_minutes), enabled = pause.available && !busy))
    add(NativeRowModel("pause:60", context.getString(R.string.native_pause_1_hour), enabled = pause.available && !busy))
    if (pause.paused || !pause.available) add(NativeRowModel("pause:resume", context.getString(R.string.native_pause_resume), enabled = !busy))
    add(
        NativeRowModel(
            "pause:help",
            context.getString(R.string.native_pause_help_title),
            context.getString(R.string.native_pause_help_description),
            kind = NativeRowKind.INFORMATION,
        ),
    )
}
