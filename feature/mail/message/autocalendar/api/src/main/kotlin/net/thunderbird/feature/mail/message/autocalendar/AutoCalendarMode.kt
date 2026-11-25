package net.thunderbird.feature.mail.message.autocalendar

/**
 * What the app does when it finds a bill in a new message.
 */
enum class AutoCalendarMode(val key: String) {
    /** Shows a notification with "Add" and "Ignore" buttons. */
    Ask("ask"),

    /** Adds the event right away and shows a notification with an "Undo" button. */
    Auto("auto"),

    /** Only lists what was found, without notifying. */
    SuggestOnly("suggest_only"),
    ;

    companion object {
        fun fromKey(key: String?): AutoCalendarMode = entries.firstOrNull { it.key == key } ?: Ask
    }
}
