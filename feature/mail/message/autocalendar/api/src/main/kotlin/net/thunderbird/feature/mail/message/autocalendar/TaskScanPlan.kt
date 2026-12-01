package net.thunderbird.feature.mail.message.autocalendar

/** Pure rules for the periodic task check. */
object TaskScanPlan {
    const val INTERVAL_MINUTES = 60
    const val MAX_MESSAGES_PER_RUN = 50

    /**
     * Whether the periodic work should exist, and with which interval.
     *
     * @param featureAvailable The flag `ai_tasks` and the AI assistant are on.
     */
    fun scheduleFor(featureAvailable: Boolean, settings: TaskSettings): ScheduleDecision =
        if (featureAvailable && settings.enabled) {
            ScheduleDecision.Schedule(INTERVAL_MINUTES)
        } else {
            ScheduleDecision.Cancel
        }
}
