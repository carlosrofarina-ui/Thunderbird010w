package net.thunderbird.feature.mail.message.autocalendar

/**
 * The kinds of messages the automatic calendar looks for. New kinds (taxes, meetings, trips) are added here, each with
 * its own stable [key] because the key is what gets stored.
 */
enum class AutoCalendarCategory(val key: String) {
    /** Bills and invoices ("boletos e faturas") with a due date. */
    BillsAndInvoices("bills"),

    /** Meetings and appointments with a start date and time, from `.ics` invitations or from the text. */
    Meetings("meetings"),
    ;

    companion object {
        fun fromKey(key: String): AutoCalendarCategory? = entries.firstOrNull { it.key == key }
    }
}
