package net.thunderbird.feature.mail.message.autocalendar

/**
 * Runtime permissions of the calendar. The screen that asks for them (settings, PR-4) uses
 * `ActivityResultContracts.RequestMultiplePermissions` with [REQUIRED].
 */
interface CalendarPermission {
    fun isGranted(): Boolean

    companion object {
        const val READ_CALENDAR = "android.permission.READ_CALENDAR"
        const val WRITE_CALENDAR = "android.permission.WRITE_CALENDAR"

        /** Reading is needed to list the calendars and to find events again, writing to change them. */
        val REQUIRED: Array<String> = arrayOf(READ_CALENDAR, WRITE_CALENDAR)
    }
}
