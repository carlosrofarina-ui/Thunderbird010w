package net.thunderbird.feature.mail.message.autocalendar

import java.util.concurrent.TimeUnit

/**
 * Pure rules for the periodic check: from when to look, where the cursor goes next, and whether to run at all.
 */
object AutoCalendarScanPlan {
    const val MAX_MESSAGES_PER_RUN = 50

    /** First run of an account: only the last two days, so enabling the feature does not scan the whole Inbox. */
    val FIRST_RUN_LOOK_BACK_MILLIS: Long = TimeUnit.DAYS.toMillis(2)

    /** Never look further back than this, even after the device stayed off for weeks. */
    val MAX_LOOK_BACK_MILLIS: Long = TimeUnit.DAYS.toMillis(7)

    /**
     * Messages are dated by their sender, and can reach the device later. The next run starts a bit before the
     * previous one ended. Repeated messages are skipped by the stores, so the overlap is harmless.
     */
    val OVERLAP_MILLIS: Long = TimeUnit.HOURS.toMillis(6)

    fun sinceMillis(cursorMillis: Long?, nowMillis: Long): Long {
        val earliest = nowMillis - MAX_LOOK_BACK_MILLIS
        return when {
            cursorMillis == null -> nowMillis - FIRST_RUN_LOOK_BACK_MILLIS
            // The clock went backwards: do not skip messages that are still to come.
            cursorMillis > nowMillis -> nowMillis - FIRST_RUN_LOOK_BACK_MILLIS
            else -> maxOf(cursorMillis, earliest)
        }
    }

    /**
     * @param sinceMillis What [sinceMillis] returned for this run.
     * @param lastProcessedMillis Date of the last message handled, or `null` if there was none.
     * @param hitLimit Whether the run stopped because of the cap, with messages possibly left to read.
     */
    fun nextCursor(sinceMillis: Long, nowMillis: Long, lastProcessedMillis: Long?, hitLimit: Boolean): Long =
        if (hitLimit && lastProcessedMillis != null) {
            // Continue from the last message; the same-date ones are skipped by the stores.
            maxOf(sinceMillis, lastProcessedMillis)
        } else {
            maxOf(sinceMillis, nowMillis - OVERLAP_MILLIS)
        }

    /**
     * Whether the periodic work should exist, and with which interval.
     *
     * @param featureAvailable The flag `ai_calendar_auto` and the AI assistant are on.
     */
    fun scheduleFor(featureAvailable: Boolean, settings: AutoCalendarSettings): ScheduleDecision =
        if (featureAvailable && settings.enabled) {
            ScheduleDecision.Schedule(settings.sanitized().intervalMinutes)
        } else {
            ScheduleDecision.Cancel
        }
}

sealed interface ScheduleDecision {
    data class Schedule(val intervalMinutes: Int) : ScheduleDecision

    data object Cancel : ScheduleDecision
}
