package net.thunderbird.feature.mail.message.rule

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThanOrEqualTo
import java.util.concurrent.TimeUnit
import kotlin.test.Test

class RuleScanPlanTest {

    private val now = TimeUnit.DAYS.toMillis(100)

    @Test
    fun `should look at the last two days on the first run`() {
        val expected = now - TimeUnit.DAYS.toMillis(2)

        assertThat(RuleScanPlan.sinceMillis(cursorMillis = null, nowMillis = now)).isEqualTo(expected)
    }

    @Test
    fun `should never look further back than seven days`() {
        val expected = now - TimeUnit.DAYS.toMillis(7)

        assertThat(RuleScanPlan.sinceMillis(cursorMillis = 1L, nowMillis = now)).isEqualTo(expected)
    }

    @Test
    fun `should restart from the first interval when the clock goes backwards`() {
        val expected = now - TimeUnit.DAYS.toMillis(2)

        assertThat(RuleScanPlan.sinceMillis(cursorMillis = now + 1, nowMillis = now)).isEqualTo(expected)
    }

    @Test
    fun `should continue from the last message when the run hit the limit`() {
        val since = now - TimeUnit.DAYS.toMillis(1)

        assertThat(
            RuleScanPlan.nextCursor(since, now, lastProcessedMillis = now - 1000, hitLimit = true),
        ).isEqualTo(now - 1000)
    }

    @Test
    fun `should keep an overlap when the run finished the batch`() {
        val since = now - TimeUnit.DAYS.toMillis(1)

        assertThat(
            RuleScanPlan.nextCursor(since, now, lastProcessedMillis = now - 1000, hitLimit = false),
        ).isEqualTo(now - RuleScanPlan.OVERLAP_MILLIS)
    }

    @Test
    fun `should split the budget between accounts with a minimum`() {
        assertThat(RuleScanPlan.budgetPerAccount(maxMessages = 50, accountCount = 2)).isEqualTo(25)
        assertThat(RuleScanPlan.budgetPerAccount(maxMessages = 50, accountCount = 10)).isEqualTo(10)
    }

    @Test
    fun `should not wake up more often than every thirty minutes`() {
        assertThat(RuleScanPlan.INTERVAL_MINUTES).isGreaterThanOrEqualTo(30L)
    }
}
