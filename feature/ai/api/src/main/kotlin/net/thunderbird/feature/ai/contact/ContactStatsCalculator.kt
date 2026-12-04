package net.thunderbird.feature.ai.contact

/** Pure rules of the contact panel numbers. */
object ContactStatsCalculator {
    const val WINDOW_DAYS = 90
    private const val MILLIS_PER_DAY = 24 * 60 * 60 * 1000L

    fun windowStart(nowMillis: Long): Long = nowMillis - WINDOW_DAYS * MILLIS_PER_DAY

    fun build(nowMillis: Long, rows: List<ContactMessageRow>, overdueFollowUps: Int): ContactStats {
        val inWindow = rows.filter { it.dateMillis >= windowStart(nowMillis) }
        val lastByThread = inWindow.groupBy { it.accountId to it.threadKey }.values.map { thread ->
            thread.maxBy { it.dateMillis }
        }
        return ContactStats(
            exchanged = inWindow.size,
            lastContactMillis = rows.maxOfOrNull { it.dateMillis },
            myAverageResponseMillis = averageResponse(inWindow.filter { it.isSent }),
            theirAverageResponseMillis = averageResponse(inWindow.filter { !it.isSent }),
            waitingOnThem = lastByThread.count { it.isSent },
            waitingOnMe = lastByThread.count { !it.isSent },
            overdueFollowUps = overdueFollowUps,
        )
    }

    private fun averageResponse(replies: List<ContactMessageRow>): Long? {
        val times = replies.mapNotNull { row ->
            row.parentDateMillis?.let { row.dateMillis - it }?.takeIf { it >= 0 }
        }
        return if (times.isEmpty()) null else times.sum() / times.size
    }
}
