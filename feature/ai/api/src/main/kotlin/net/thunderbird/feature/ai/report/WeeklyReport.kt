package net.thunderbird.feature.ai.report

/**
 * One message of the week, reduced to what the numbers need. It never carries subject or body.
 *
 * @property parentArrivalMillis for a sent message that answers a received one: when that one arrived.
 */
data class WeeklyMessageRow(
    val accountId: String,
    val isSent: Boolean,
    val dateMillis: Long,
    val sender: String,
    val parentArrivalMillis: Long? = null,
)

data class TopSender(val address: String, val count: Int)

data class WeeklyAccountMetrics(
    val received: Int = 0,
    val sent: Int = 0,
    /** Received messages per day, Monday first. */
    val receivedPerDay: List<Int> = List(WeeklyWindows.DAYS_IN_WEEK.toInt()) { 0 },
    val topSenders: List<TopSender> = emptyList(),
    /** `null` when no reply was sent to a message that arrived in the same window. */
    val averageResponseMillis: Long? = null,
    val unanswered: Int = 0,
)

data class WeeklyReport(
    val window: WeeklyWindow,
    val total: WeeklyAccountMetrics,
    val perAccount: Map<String, WeeklyAccountMetrics>,
    val previousTotal: WeeklyAccountMetrics,
    val tasksCreated: Int,
    val previousTasksCreated: Int,
    val tasksCompleted: Int,
    val previousTasksCompleted: Int,
    val newslettersCancelled: Int,
    val previousNewslettersCancelled: Int,
    val rulesApplied: Int,
    val previousRulesApplied: Int,
    val aiCostUsd: Double,
    val previousAiCostUsd: Double,
) {
    val isEmpty: Boolean
        get() = total.received == 0 && total.sent == 0 && tasksCreated == 0 && tasksCompleted == 0 &&
            newslettersCancelled == 0 && rulesApplied == 0 && aiCostUsd == 0.0
}
