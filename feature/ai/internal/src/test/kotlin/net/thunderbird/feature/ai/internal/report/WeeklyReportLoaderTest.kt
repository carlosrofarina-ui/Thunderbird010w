package net.thunderbird.feature.ai.internal.report

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.internal.usage.AiUsageEntry
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageTotals
import net.thunderbird.feature.ai.report.WeeklyMailData
import net.thunderbird.feature.ai.report.WeeklyMailSource
import net.thunderbird.feature.ai.report.WeeklyMessageRow
import net.thunderbird.feature.ai.report.WeeklyWindow
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import org.junit.Test

class WeeklyReportLoaderTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private fun at(d: Int) = LocalDateTime.of(2026, 12, d, 12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun task(id: String, created: Long, completed: Long?) = EmailTask(
        id = id, accountUuid = "a", messageId = "m", description = id, dueDate = null, sender = "", subject = "",
        status = if (completed == null) EmailTaskStatus.Open else EmailTaskStatus.Done,
        createdAtMillis = created, completedAtMillis = completed,
    )

    @Test
    fun `gathers every source into one report for the current week`() = runTest {
        val source = object : WeeklyMailSource {
            var seen: Pair<WeeklyWindow, WeeklyWindow>? = null
            override suspend fun load(current: WeeklyWindow, previous: WeeklyWindow): WeeklyMailData {
                seen = current to previous
                return WeeklyMailData(
                    rows = listOf(WeeklyMessageRow("a", isSent = false, dateMillis = at(2), sender = "x@y.com")),
                    unansweredByAccount = mapOf("a" to 1),
                    accountNames = mapOf("a" to "Trabalho"),
                )
            }
        }
        val loader = WeeklyReportLoader(
            mailSource = source,
            taskStore = object : EmailTaskStore by NoTasks {
                override suspend fun getAll() = listOf(task("t1", at(2), at(3)), task("t2", at(1), null))
            },
            subscriptionHistory = object : SubscriptionHistoryStore {
                override fun all() = listOf(CancelledSubscription("k", "a", "n@x.com", at(2)))
                override fun record(accountId: String, address: String, cancelledAtMillis: Long) = Unit
                override fun clear() = Unit
            },
            ruleHistory = object : RuleHistoryStore {
                override suspend fun getAll() = listOf(rule(at(2)), rule(at(2)).copy(undoneAtMillis = at(3)))
                override suspend fun add(entry: RuleHistoryEntry) = Unit
                override suspend fun markUndone(id: String, atMillis: Long) = Unit
            },
            usageRepository = object : AiUsageRepository {
                override suspend fun record(entry: AiUsageEntry) = Unit
                override suspend fun totals(nowMillis: Long, zoneId: ZoneId) = AiUsageTotals()
                override suspend fun clear() = Unit
                override suspend fun warnedMonth(): String? = null
                override suspend fun markWarnedMonth(month: String) = Unit
                override suspend fun entries() = listOf(
                    AiUsageEntry(at(2), AiPurpose.Summary, "m", 1, 1, 0.5, false),
                )
            },
        )

        val loaded = loader.load(nowMillis = at(4), zoneId = zone)

        assertThat(loaded.report.total.received).isEqualTo(1)
        assertThat(loaded.report.total.unanswered).isEqualTo(1)
        assertThat(loaded.report.tasksCreated).isEqualTo(2)
        assertThat(loaded.report.tasksCompleted).isEqualTo(1)
        assertThat(loaded.report.newslettersCancelled).isEqualTo(1)
        assertThat(loaded.report.rulesApplied).isEqualTo(1)
        assertThat(loaded.report.aiCostUsd).isEqualTo(0.5)
        assertThat(loaded.accountNames).isEqualTo(mapOf("a" to "Trabalho"))
        assertThat(source.seen!!.first.startMillis)
            .isEqualTo(LocalDate.of(2026, 11, 30).atStartOfDay(zone).toInstant().toEpochMilli())
    }

    private fun rule(applied: Long) = RuleHistoryEntry(
        id = "r$applied", ruleId = "r", ruleTitle = "t", accountUuid = "a", messageId = "m", messageSubject = "s",
        sender = "x", action = RuleAction.MarkAsRead, sourceFolderId = 1, appliedAtMillis = applied,
    )
}

private object NoTasks : EmailTaskStore {
    override suspend fun getAll(): List<EmailTask> = emptyList()
    override suspend fun get(id: String): EmailTask? = null
    override suspend fun putAll(tasks: List<EmailTask>) = Unit
    override suspend fun updateStatus(id: String, status: EmailTaskStatus) = Unit
    override suspend fun markNotified(ids: Collection<String>, dueDate: LocalDate) = Unit
    override suspend fun remove(id: String) = Unit
}
