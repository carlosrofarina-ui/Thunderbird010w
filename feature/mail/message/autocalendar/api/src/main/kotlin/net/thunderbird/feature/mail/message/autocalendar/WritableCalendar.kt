package net.thunderbird.feature.mail.message.autocalendar

/**
 * @param accountName Usually the e-mail address of the Google account that syncs this calendar.
 */
data class WritableCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val isPrimary: Boolean,
) {
    val isGoogle: Boolean get() = accountType == GOOGLE_ACCOUNT_TYPE

    companion object {
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
    }
}

object CalendarChoice {
    /**
     * The calendar to suggest first: the primary calendar of a Google account, then any other Google calendar, then
     * any primary calendar, then the first one. `null` when there is no calendar.
     */
    fun suggestDefault(calendars: List<WritableCalendar>): WritableCalendar? = calendars.minWithOrNull(
        compareBy<WritableCalendar> { if (it.isGoogle) 0 else 1 }
            .thenBy { if (it.isPrimary) 0 else 1 }
            .thenBy { it.id },
    )
}
