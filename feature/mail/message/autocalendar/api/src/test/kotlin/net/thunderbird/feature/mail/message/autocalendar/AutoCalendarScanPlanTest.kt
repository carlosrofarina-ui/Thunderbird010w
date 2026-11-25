package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.util.concurrent.TimeUnit
import org.junit.Test

class AutoCalendarScanPlanTest {

    private val now = 1_800_000_000_000L
    private val day = TimeUnit.DAYS.toMillis(1)
    private val hour = TimeUnit.HOURS.toMillis(1)

    @Test
    fun `first run should look back two days`() {
        assertThat(AutoCalendarScanPlan.sinceMillis(null, now)).isEqualTo(now - 2 * day)
    }

    @Test
    fun `later run should start at the cursor`() {
        assertThat(AutoCalendarScanPlan.sinceMillis(now - hour, now)).isEqualTo(now - hour)
    }

    @Test
    fun `an old cursor should be capped at seven days`() {
        assertThat(AutoCalendarScanPlan.sinceMillis(now - 30 * day, now)).isEqualTo(now - 7 * day)
    }

    @Test
    fun `a cursor in the future should restart like a first run`() {
        assertThat(AutoCalendarScanPlan.sinceMillis(now + day, now)).isEqualTo(now - 2 * day)
    }

    @Test
    fun `next cursor without hitting the limit should keep a one day overlap before now`() {
        val result = AutoCalendarScanPlan.nextCursor(
            sinceMillis = now - day,
            nowMillis = now,
            lastProcessedMillis = now - 2 * hour,
            hitLimit = false,
        )

        assertThat(result).isEqualTo(now - 24 * hour)
    }

    @Test
    fun `next cursor when the limit was hit should continue from the last message`() {
        val result = AutoCalendarScanPlan.nextCursor(
            sinceMillis = now - day,
            nowMillis = now,
            lastProcessedMillis = now - 20 * hour,
            hitLimit = true,
        )

        assertThat(result).isEqualTo(now - 20 * hour)
    }

    @Test
    fun `next cursor should never go before the start of the run`() {
        val result = AutoCalendarScanPlan.nextCursor(
            sinceMillis = now - hour,
            nowMillis = now,
            lastProcessedMillis = null,
            hitLimit = false,
        )

        assertThat(result).isEqualTo(now - hour)
    }

    @Test
    fun `should schedule with the sanitized interval when available and enabled`() {
        val decision = AutoCalendarScanPlan.scheduleFor(
            featureAvailable = true,
            settings = AutoCalendarSettings(enabled = true, intervalMinutes = 5),
        )

        assertThat(decision).isEqualTo(ScheduleDecision.Schedule(15))
    }

    @Test
    fun `should use the default interval of one hour`() {
        val decision = AutoCalendarScanPlan.scheduleFor(true, AutoCalendarSettings(enabled = true))

        assertThat(decision).isEqualTo(ScheduleDecision.Schedule(60))
    }

    @Test
    fun `should cancel when the feature is not available`() {
        val decision = AutoCalendarScanPlan.scheduleFor(false, AutoCalendarSettings(enabled = true))

        assertThat(decision).isEqualTo(ScheduleDecision.Cancel)
    }

    @Test
    fun `should cancel when the user did not enable it`() {
        val decision = AutoCalendarScanPlan.scheduleFor(true, AutoCalendarSettings(enabled = false))

        assertThat(decision).isEqualTo(ScheduleDecision.Cancel)
    }

    @Test
    fun `next cursor should move one millisecond when the limit was hit without progress`() {
        val result = AutoCalendarScanPlan.nextCursor(
            sinceMillis = now - hour,
            nowMillis = now,
            lastProcessedMillis = now - hour,
            hitLimit = true,
        )

        assertThat(result).isEqualTo(now - hour + 1)
    }

    @Test
    fun `budget should be shared among accounts with a minimum`() {
        assertThat(AutoCalendarScanPlan.budgetPerAccount(maxMessages = 50, accountCount = 1)).isEqualTo(50)
        assertThat(AutoCalendarScanPlan.budgetPerAccount(maxMessages = 50, accountCount = 2)).isEqualTo(25)
        assertThat(AutoCalendarScanPlan.budgetPerAccount(maxMessages = 50, accountCount = 10)).isEqualTo(10)
        assertThat(AutoCalendarScanPlan.budgetPerAccount(maxMessages = 50, accountCount = 0)).isEqualTo(50)
    }
}
