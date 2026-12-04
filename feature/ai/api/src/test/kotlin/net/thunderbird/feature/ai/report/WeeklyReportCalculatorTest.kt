package net.thunderbird.feature.ai.report

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Test

class WeeklyReportCalculatorTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val window = WeeklyWindows.current(at(2026, 12, 4), zone)
    private val previousWindow = WeeklyWindows.previous(window, zone)

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    private fun received(day: Int, sender: String = "a@x.com", account: String = "acc1", month: Int = 12) =
        WeeklyMessageRow(account, isSent = false, dateMillis = at(2026, month, day), sender = sender)

    private fun sent(day: Int, arrival: Long?, account: String = "acc1") = WeeklyMessageRow(
        account,
        isSent = true,
        dateMillis = at(2026, 12, day),
        sender = "me@x.com",
        parentArrivalMillis = arrival,
    )

    private fun build(
        rows: List<WeeklyMessageRow> = emptyList(),
        unanswered: Map<String, Int> = emptyMap(),
        tasksCreated: List<Long> = emptyList(),
        tasksCompleted: List<Long> = emptyList(),
        cancelled: List<Long> = emptyList(),
        rules: List<Long> = emptyList(),
        ai: List<Pair<Long, Double>> = emptyList(),
    ) = WeeklyReportCalculator.build(
        window, previousWindow, zone, rows, unanswered, tasksCreated, tasksCompleted, cancelled, rules, ai,
    )

    @Test
    fun `empty week yields zeros without dividing by zero`() {
        val report = build()

        assertThat(report.total.received).isEqualTo(0)
        assertThat(report.total.sent).isEqualTo(0)
        assertThat(report.total.averageResponseMillis).isNull()
        assertThat(report.total.receivedPerDay).isEqualTo(List(7) { 0 })
        assertThat(report.total.topSenders).isEqualTo(emptyList())
        assertThat(report.aiCostUsd).isEqualTo(0.0)
    }

    @Test
    fun `counts received and sent per account and in total`() {
        val report = build(
            rows = listOf(
                received(1),
                received(2),
                received(2, account = "acc2"),
                sent(3, null),
                sent(3, null, account = "acc2"),
            ),
        )

        assertThat(report.total.received).isEqualTo(3)
        assertThat(report.total.sent).isEqualTo(2)
        assertThat(report.perAccount.getValue("acc1").received).isEqualTo(2)
        assertThat(report.perAccount.getValue("acc2").sent).isEqualTo(1)
    }

    @Test
    fun `received per day is indexed from monday`() {
        val report = build(rows = listOf(received(1), received(1), received(4), received(6)))

        // Dec 1 Tue, Dec 4 Fri, Dec 6 Sun.
        assertThat(report.total.receivedPerDay).containsExactly(0, 2, 0, 0, 1, 0, 1)
    }

    @Test
    fun `messages outside the window go to the previous week or nowhere`() {
        val report = build(rows = listOf(received(25, month = 11), received(1), received(1, month = 10)))

        assertThat(report.total.received).isEqualTo(1)
        assertThat(report.previousTotal.received).isEqualTo(1)
    }

    @Test
    fun `top senders merge case and keep five by count then address`() {
        val rows = listOf(
            "B@x.com" to 3,
            "b@X.com" to 1,
            "a@x.com" to 4,
            "c@x.com" to 1,
            "d@x.com" to 1,
            "e@x.com" to 1,
            "f@x.com" to 1,
        )
            .flatMap { (s, n) -> List(n) { received(2, sender = s) } }

        val top = build(rows = rows).total.topSenders

        assertThat(top.map { it.address to it.count })
            .containsExactly("a@x.com" to 4, "b@x.com" to 4, "c@x.com" to 1, "d@x.com" to 1, "e@x.com" to 1)
    }

    @Test
    fun `average response time uses only replies with a parent inside the week`() {
        val hour = 3_600_000L
        val report = build(
            rows = listOf(
                sent(2, at(2026, 12, 2) - 2 * hour),
                sent(3, at(2026, 12, 3) - 4 * hour),
                sent(3, null),
            ),
        )

        assertThat(report.total.averageResponseMillis).isEqualTo(3 * hour)
    }

    @Test
    fun `reply sent before it arrived is ignored`() {
        val report = build(rows = listOf(sent(2, at(2026, 12, 3))))

        assertThat(report.total.averageResponseMillis).isNull()
    }

    @Test
    fun `unanswered conversations are summed over accounts`() {
        val report = build(unanswered = mapOf("acc1" to 2, "acc2" to 1))

        assertThat(report.total.unanswered).isEqualTo(3)
        assertThat(report.perAccount.keys.toList()).containsExactly("acc1", "acc2")
    }

    @Test
    fun `counts tasks, cancelled newsletters, rules and ai cost inside the window`() {
        val inside = at(2026, 12, 2)
        val before = at(2026, 11, 25)
        val old = at(2026, 10, 1)
        val report = build(
            tasksCreated = listOf(inside, inside, before, old),
            tasksCompleted = listOf(inside, old),
            cancelled = listOf(inside, before),
            rules = listOf(inside, inside, inside),
            ai = listOf(inside to 0.25, inside to 0.5, before to 1.0, old to 9.0),
        )

        assertThat(report.tasksCreated).isEqualTo(2)
        assertThat(report.previousTasksCreated).isEqualTo(1)
        assertThat(report.tasksCompleted).isEqualTo(1)
        assertThat(report.newslettersCancelled).isEqualTo(1)
        assertThat(report.rulesApplied).isEqualTo(3)
        assertThat(report.aiCostUsd).isEqualTo(0.75)
        assertThat(report.previousAiCostUsd).isEqualTo(1.0)
    }
}
