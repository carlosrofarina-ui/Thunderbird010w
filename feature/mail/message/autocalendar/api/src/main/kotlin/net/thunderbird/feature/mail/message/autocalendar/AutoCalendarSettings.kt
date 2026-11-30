package net.thunderbird.feature.mail.message.autocalendar

import kotlinx.coroutines.flow.Flow

/**
 * @param calendarId The calendar that receives the events, or `null` until the user picks one.
 * @param reminderMinutes Minutes before the start of the event, which is the due date at [reminderHour] local
 * time. The default fires one day before and on the day itself, both at that hour.
 * @param meetingReminderMinutes Minutes before the start of a meeting, which has its own real start time. The
 * default is one reminder 15 minutes before.
 * @param intervalMinutes How often new messages are checked. WorkManager does not run periodic work more often than
 * [MIN_INTERVAL_MINUTES].
 * @param includePaymentCode Whether the "linha digitavel" goes into the event description. Off by default, because
 * the calendar is often shared or synced to other apps.
 * @param enabled Master switch of the periodic check. Off by default, so nothing runs until the user opts in.
 * @param allowedSenders Addresses (`billing@example.com`) or domains (`example.com`) whose messages need fewer bill
 * keywords to pass the local pre-filter.
 * @param ignoredSenders Same format; messages from them never reach the AI.
 */
data class AutoCalendarSettings(
    val mode: AutoCalendarMode = AutoCalendarMode.Ask,
    val calendarId: Long? = null,
    val reminderMinutes: List<Int> = DEFAULT_REMINDER_MINUTES,
    val reminderHour: Int = DEFAULT_REMINDER_HOUR,
    val meetingReminderMinutes: List<Int> = DEFAULT_MEETING_REMINDER_MINUTES,
    val categories: Set<AutoCalendarCategory> = setOf(AutoCalendarCategory.BillsAndInvoices),
    val intervalMinutes: Int = DEFAULT_INTERVAL_MINUTES,
    val includePaymentCode: Boolean = false,
    val enabled: Boolean = false,
    val allowedSenders: Set<String> = emptySet(),
    val ignoredSenders: Set<String> = emptySet(),
) {
    /** Same settings with out-of-range values brought back into range. */
    fun sanitized(): AutoCalendarSettings = copy(
        reminderMinutes = reminderMinutes.filter { it in 0..MAX_REMINDER_MINUTES }.distinct().sortedDescending(),
        meetingReminderMinutes = meetingReminderMinutes.filter { it in 0..MAX_REMINDER_MINUTES }.distinct()
            .sortedDescending(),
        reminderHour = reminderHour.coerceIn(0, LAST_HOUR),
        intervalMinutes = intervalMinutes.coerceAtLeast(MIN_INTERVAL_MINUTES),
        allowedSenders = allowedSenders.cleanSenders(),
        ignoredSenders = ignoredSenders.cleanSenders(),
    )

    private fun Set<String>.cleanSenders(): Set<String> = map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .take(MAX_SENDER_RULES)
        .toSet()

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val DEFAULT_REMINDER_HOUR = 9
        const val DEFAULT_INTERVAL_MINUTES = 60
        const val MIN_INTERVAL_MINUTES = 15
        const val MAX_REMINDER_MINUTES = 28 * MINUTES_PER_DAY
        const val MAX_SENDER_RULES = 200
        private const val LAST_HOUR = 23

        /** One day before and on the day itself. */
        val DEFAULT_REMINDER_MINUTES = listOf(MINUTES_PER_DAY, 0)

        /** 15 minutes before the meeting starts. */
        val DEFAULT_MEETING_REMINDER_MINUTES = listOf(15)
    }
}

interface AutoCalendarSettingsRepository {
    val settings: Flow<AutoCalendarSettings>

    /** Saves the sanitized version of what [transform] returns. */
    suspend fun update(transform: (AutoCalendarSettings) -> AutoCalendarSettings)
}
