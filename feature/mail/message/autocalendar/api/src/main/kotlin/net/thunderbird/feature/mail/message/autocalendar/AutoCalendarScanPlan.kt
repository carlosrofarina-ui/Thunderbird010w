package net.thunderbird.feature.mail.message.autocalendar

import java.util.concurrent.TimeUnit

/**
 * Pure rules for the periodic check: from when to look, where the cursor goes next, and whether to run at all.
 */
object AutoCalendarScanPlan {
    const val MAX_MESSAGES_PER_RUN = 50
    const val MIN_MESSAGES_PER_ACCOUNT = 10
    private const val FIRST_RUN_DAYS = 2L
    private const val MAX_LOOK_BACK_DAYS = 7L
    private const val OVERLAP_HOURS = 24L

    /** Share of the run cap for each account, so one busy Inbox does not starve the others. */
    fun budgetPerAccount(maxMessages: Int, accountCount: Int): Int =
        maxOf(MIN_MESSAGES_PER_ACCOUNT, maxMessages / maxOf(1, accountCount))

    /** First run of an account: only the last two days, so enabling the feature does not scan the whole Inbox. */
    val FIRST_RUN_LOOK_BACK_MILLIS: Long = TimeUnit.DAYS.toMillis(FIRST_RUN_DAYS)

    /** Never look further back than this, even after the device stayed off for weeks. */
    val MAX_LOOK_BACK_MILLIS: Long = TimeUnit.DAYS.toMillis(MAX_LOOK_BACK_DAYS)

    /**
     * A run starts a bit before the previous one ended, in case a message was stored late. Messages already evaluated
     * are skipped (see [AutoCalendarScanStore.getEvaluated]), so the overlap is harmless.
     */
    val OVERLAP_MILLIS: Long = TimeUnit.HOURS.toMillis(OVERLAP_HOURS)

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
            // Continue from the last message. Messages with the same date are not skipped: the ones already evaluated
            // are filtered out by the scanner, which also fetches that many more, so the run still makes progress.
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
