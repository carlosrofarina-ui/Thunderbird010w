package net.thunderbird.feature.ai.internal.calendar

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Opens the calendar app's "new event" screen pre-filled; the calendar app does the saving, so MandAI needs no
 * calendar permission and the user picks the calendar there. Returns `false` when no calendar app can handle it.
 */
internal fun openCalendarEvent(
    context: Context,
    title: String,
    start: LocalDateTime,
    end: LocalDateTime,
    isAllDay: Boolean,
    location: String? = null,
    description: String? = null,
): Boolean {
    val zone = ZoneId.systemDefault()
    val intent = Intent(Intent.ACTION_INSERT)
        .setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.atZone(zone).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end.atZone(zone).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, isAllDay)
    location?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
    description?.takeIf { it.isNotBlank() }?.let { intent.putExtra(CalendarContract.Events.DESCRIPTION, it) }

    return try {
        context.startActivity(intent)
        true
    } catch (expected: ActivityNotFoundException) {
        // No calendar app on the device; the caller shows a notice instead.
        false
    }
}
