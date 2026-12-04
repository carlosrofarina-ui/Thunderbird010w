package net.thunderbird.feature.ai.report

import java.time.Instant
import java.time.ZoneId

/** Pure rules of the weekly report. Everything is computed from local data. */
object WeeklyReportCalculator {
    const val MAX_TOP_SENDERS = 5

    @Suppress("LongParameterList")
    fun build(
        window: WeeklyWindow,
        previousWindow: WeeklyWindow,
        zoneId: ZoneId,
        rows: List<WeeklyMessageRow>,
        unansweredByAccount: Map<String, Int>,
        tasksCreatedAtMillis: List<Long>,
        tasksCompletedAtMillis: List<Long>,
        cancelledAtMillis: List<Long>,
        rulesAppliedAtMillis: List<Long>,
        aiEntries: List<Pair<Long, Double>>,
    ): WeeklyReport {
        val current = rows.filter { window.contains(it.dateMillis) }
        val previous = rows.filter { previousWindow.contains(it.dateMillis) }
        val accounts = (current.map { it.accountId } + unansweredByAccount.keys).toSortedSet()

        return WeeklyReport(
            window = window,
            total = metrics(current, window, zoneId, unansweredByAccount.values.sum()),
            perAccount = accounts.associateWith { id ->
                metrics(current.filter { it.accountId == id }, window, zoneId, unansweredByAccount[id] ?: 0)
            },
            previousTotal = metrics(previous, previousWindow, zoneId, 0),
            tasksCreated = tasksCreatedAtMillis.count(window::contains),
            previousTasksCreated = tasksCreatedAtMillis.count(previousWindow::contains),
            tasksCompleted = tasksCompletedAtMillis.count(window::contains),
            previousTasksCompleted = tasksCompletedAtMillis.count(previousWindow::contains),
            newslettersCancelled = cancelledAtMillis.count(window::contains),
            previousNewslettersCancelled = cancelledAtMillis.count(previousWindow::contains),
            rulesApplied = rulesAppliedAtMillis.count(window::contains),
            previousRulesApplied = rulesAppliedAtMillis.count(previousWindow::contains),
            aiCostUsd = aiEntries.filter { window.contains(it.first) }.sumOf { it.second },
            previousAiCostUsd = aiEntries.filter { previousWindow.contains(it.first) }.sumOf { it.second },
        )
    }

    private fun metrics(
        rows: List<WeeklyMessageRow>,
        window: WeeklyWindow,
        zoneId: ZoneId,
        unanswered: Int,
    ): WeeklyAccountMetrics {
        val received = rows.filter { !it.isSent }
        val sent = rows.filter { it.isSent }
        val firstDay = Instant.ofEpochMilli(window.startMillis).atZone(zoneId).toLocalDate()
        val perDay = IntArray(WeeklyWindows.DAYS_IN_WEEK.toInt())
        received.forEach { row ->
            val day = Instant.ofEpochMilli(row.dateMillis).atZone(zoneId).toLocalDate()
            val index = (day.toEpochDay() - firstDay.toEpochDay()).toInt()
            if (index in perDay.indices) perDay[index]++
        }
        val responseTimes = sent.mapNotNull { row ->
            row.parentArrivalMillis?.let { row.dateMillis - it }?.takeIf { it >= 0 }
        }
        return WeeklyAccountMetrics(
            received = received.size,
            sent = sent.size,
            receivedPerDay = perDay.toList(),
            topSenders = topSenders(received),
            averageResponseMillis = if (responseTimes.isEmpty()) null else responseTimes.sum() / responseTimes.size,
            unanswered = unanswered,
        )
    }

    private fun topSenders(received: List<WeeklyMessageRow>): List<TopSender> = received
        .map { it.sender.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .groupingBy { it }
        .eachCount()
        .map { (address, count) -> TopSender(address, count) }
        .sortedWith(compareByDescending<TopSender> { it.count }.thenBy { it.address })
        .take(MAX_TOP_SENDERS)
}
