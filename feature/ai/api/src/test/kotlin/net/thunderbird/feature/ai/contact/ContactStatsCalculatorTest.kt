package net.thunderbird.feature.ai.contact

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class ContactStatsCalculatorTest {
    private val day = 24 * 60 * 60 * 1000L
    private val hour = 60 * 60 * 1000L
    private val now = 1_000 * day

    private fun row(
        agoDays: Long,
        isSent: Boolean,
        thread: String = "t$agoDays",
        parentAgo: Long? = null,
        extraMillis: Long = 0,
    ) = ContactMessageRow(
        accountId = "acc",
        isSent = isSent,
        dateMillis = now - agoDays * day + extraMillis,
        threadKey = thread,
        messageIdHeader = null,
        parentDateMillis = parentAgo?.let { now - it * day },
        subject = "s",
        snippet = "x",
    )

    private fun build(rows: List<ContactMessageRow>, overdue: Int = 0) =
        ContactStatsCalculator.build(now, rows, overdue)

    @Test
    fun `no messages gives zeros and nulls`() {
        val stats = build(emptyList())

        assertThat(stats.exchanged).isEqualTo(0)
        assertThat(stats.lastContactMillis).isNull()
        assertThat(stats.myAverageResponseMillis).isNull()
        assertThat(stats.theirAverageResponseMillis).isNull()
        assertThat(stats.waitingOnThem).isEqualTo(0)
        assertThat(stats.waitingOnMe).isEqualTo(0)
    }

    @Test
    fun `message older than 90 days is outside the count but still the last contact`() {
        val stats = build(listOf(row(91, isSent = false)))

        assertThat(stats.exchanged).isEqualTo(0)
        assertThat(stats.lastContactMillis).isEqualTo(now - 91 * day)
        assertThat(stats.waitingOnMe).isEqualTo(0)
    }

    @Test
    fun `exchanged counts both directions inside the window and last contact is the newest`() {
        val stats = build(listOf(row(10, false), row(3, true), row(89, false)))

        assertThat(stats.exchanged).isEqualTo(3)
        assertThat(stats.lastContactMillis).isEqualTo(now - 3 * day)
    }

    @Test
    fun `response averages use only rows with a parent, per side`() {
        val mine = listOf(
            row(5, isSent = true, parentAgo = 6),
            row(8, isSent = true, parentAgo = 8, extraMillis = 3 * hour),
            row(9, isSent = true, parentAgo = null),
        )
        val theirs = listOf(row(2, isSent = false, parentAgo = 2, extraMillis = 2 * hour))

        val stats = build(mine + theirs)

        assertThat(stats.myAverageResponseMillis).isEqualTo((day + 3 * hour) / 2)
        assertThat(stats.theirAverageResponseMillis).isEqualTo(2 * hour)
    }

    @Test
    fun `threads are waiting on whoever did not write last`() {
        val rows = listOf(
            row(10, false, thread = "a"),
            row(9, true, thread = "a"),
            row(8, true, thread = "b"),
            row(7, false, thread = "b"),
            row(6, false, thread = "c"),
        )

        val stats = build(rows)

        assertThat(stats.waitingOnThem).isEqualTo(1)
        assertThat(stats.waitingOnMe).isEqualTo(2)
    }

    @Test
    fun `overdue follow ups are passed through`() {
        assertThat(build(emptyList(), overdue = 2).overdueFollowUps).isEqualTo(2)
    }
}
