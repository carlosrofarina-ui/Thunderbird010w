package net.thunderbird.feature.mail.message.rule

import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanPlan

/**
 * Pure rules for the periodic check. Reuses the plan of the automatic calendar (PR-62): first run looks at the last
 * two days, never further back than seven days, and the cursor advances with a small overlap.
 */
object RuleScanPlan {
    const val MAX_MESSAGES_PER_RUN = AutoCalendarScanPlan.MAX_MESSAGES_PER_RUN
    const val MIN_MESSAGES_PER_ACCOUNT = AutoCalendarScanPlan.MIN_MESSAGES_PER_ACCOUNT
    const val PREVIEW_LIMIT = 50

    /** How often the periodic check runs. WorkManager does not allow less than 15; 30 halves the wake-ups. */
    const val INTERVAL_MINUTES = 30L

    val FIRST_RUN_LOOK_BACK_MILLIS: Long = AutoCalendarScanPlan.FIRST_RUN_LOOK_BACK_MILLIS
    val MAX_LOOK_BACK_MILLIS: Long = AutoCalendarScanPlan.MAX_LOOK_BACK_MILLIS
    val OVERLAP_MILLIS: Long = AutoCalendarScanPlan.OVERLAP_MILLIS

    fun budgetPerAccount(maxMessages: Int, accountCount: Int): Int =
        AutoCalendarScanPlan.budgetPerAccount(maxMessages, accountCount)

    fun sinceMillis(cursorMillis: Long?, nowMillis: Long): Long =
        AutoCalendarScanPlan.sinceMillis(cursorMillis, nowMillis)

    fun nextCursor(sinceMillis: Long, nowMillis: Long, lastProcessedMillis: Long?, hitLimit: Boolean): Long =
        AutoCalendarScanPlan.nextCursor(sinceMillis, nowMillis, lastProcessedMillis, hitLimit)
}
