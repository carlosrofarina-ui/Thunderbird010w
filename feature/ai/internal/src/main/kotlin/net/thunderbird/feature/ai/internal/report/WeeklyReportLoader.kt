package net.thunderbird.feature.ai.internal.report

import java.time.ZoneId
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository
import net.thunderbird.feature.ai.report.WeeklyMailSource
import net.thunderbird.feature.ai.report.WeeklyReport
import net.thunderbird.feature.ai.report.WeeklyReportCalculator
import net.thunderbird.feature.ai.report.WeeklyWindows
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore

internal data class LoadedWeeklyReport(
    val report: WeeklyReport,
    /** Names for the screen only; they never go to the AI. */
    val accountNames: Map<String, String>,
)

/** What the screen needs from the loader; a seam for tests. */
internal fun interface WeeklyReportLoading {
    suspend fun load(nowMillis: Long, zoneId: ZoneId): LoadedWeeklyReport
}

/** Gathers the local sources of the weekly report and hands them to [WeeklyReportCalculator]. */
internal class WeeklyReportLoader(
    private val mailSource: WeeklyMailSource,
    private val taskStore: EmailTaskStore,
    private val subscriptionHistory: SubscriptionHistoryStore,
    private val ruleHistory: RuleHistoryStore,
    private val usageRepository: AiUsageRepository,
) : WeeklyReportLoading {
    override suspend fun load(nowMillis: Long, zoneId: ZoneId): LoadedWeeklyReport {
        val window = WeeklyWindows.current(nowMillis, zoneId)
        val previous = WeeklyWindows.previous(window, zoneId)
        val mail = mailSource.load(window, previous)
        val tasks = taskStore.getAll()

        val report = WeeklyReportCalculator.build(
            window = window,
            previousWindow = previous,
            zoneId = zoneId,
            rows = mail.rows,
            unansweredByAccount = mail.unansweredByAccount,
            tasksCreatedAtMillis = tasks.map { it.createdAtMillis },
            tasksCompletedAtMillis = tasks.mapNotNull { it.completedAtMillis },
            cancelledAtMillis = subscriptionHistory.all().map { it.cancelledAtMillis },
            rulesAppliedAtMillis = ruleHistory.getAll().filter { it.undoneAtMillis == null }.map { it.appliedAtMillis },
            aiEntries = usageRepository.entries().map { it.timestampMillis to it.costUsd },
        )
        return LoadedWeeklyReport(report = report, accountNames = mail.accountNames)
    }
}
