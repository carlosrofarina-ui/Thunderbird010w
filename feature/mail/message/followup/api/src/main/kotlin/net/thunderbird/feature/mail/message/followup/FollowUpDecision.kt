package net.thunderbird.feature.mail.message.followup

/**
 * What to do with a reminder when its worker runs.
 */
sealed interface FollowUpDecision {
    /** The time has not come yet; check again at [dueMillis]. */
    data class Wait(val dueMillis: Long) : FollowUpDecision

    /** Somebody answered; forget the reminder without telling the user. */
    data object Discard : FollowUpDecision

    /** Nobody answered in time; tell the user. */
    data object Notify : FollowUpDecision
}

object FollowUpPolicy {
    /**
     * Decides what to do with [reminder] at [nowMillis].
     *
     * @param hasReply whether a received message answers the sent message. An answer always discards the reminder,
     * even before the due time.
     */
    fun decide(reminder: FollowUpReminder, nowMillis: Long, hasReply: Boolean): FollowUpDecision = when {
        hasReply -> FollowUpDecision.Discard
        nowMillis < reminder.dueMillis -> FollowUpDecision.Wait(reminder.dueMillis)
        else -> FollowUpDecision.Notify
    }

    /** Presets offered in the composer, in days. */
    val PRESET_DAYS: List<Int> = listOf(1, 3, 7)

    fun dueAfterDays(nowMillis: Long, days: Int): Long = nowMillis + days * MILLIS_PER_DAY

    private const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
}
