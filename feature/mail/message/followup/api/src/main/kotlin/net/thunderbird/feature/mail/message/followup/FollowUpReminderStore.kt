package net.thunderbird.feature.mail.message.followup

/**
 * Remembers the follow-up reminders until they are due.
 *
 * All methods block while reading or writing storage; call them from background threads only.
 */
interface FollowUpReminderStore {
    fun add(reminder: FollowUpReminder)

    fun get(key: String): FollowUpReminder?

    /** Every reminder still waiting for its time, in no particular order. */
    fun getAll(): List<FollowUpReminder>

    fun remove(key: String)
}
