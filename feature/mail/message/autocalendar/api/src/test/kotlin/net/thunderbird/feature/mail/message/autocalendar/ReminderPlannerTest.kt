package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

class ReminderPlannerTest {

    private val dueDate = LocalDate.of(2026, 12, 10)
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")
    private val farBefore = Instant.parse("2026-12-01T12:00:00Z")

    @Test
    fun `should keep the default reminders as positive minutes before the start`() {
        val result = ReminderPlanner.plan(dueDate, farBefore, saoPaulo, reminderMinutes = listOf(1440, 0))

        assertThat(result).containsExactly(1440, 0)
    }

    @Test
    fun `should not depend on the time zone`() {
        val tokyo = ReminderPlanner.plan(dueDate, farBefore, ZoneId.of("Asia/Tokyo"), listOf(1440, 0))
        val utc = ReminderPlanner.plan(dueDate, farBefore, ZoneId.of("UTC"), listOf(1440, 0))

        assertThat(tokyo).containsExactly(1440, 0)
        assertThat(utc).containsExactly(1440, 0)
    }

    @Test
    fun `should drop reminders that already passed`() {
        val result = ReminderPlanner.plan(
            dueDate = dueDate,
            // 10:00 in Sao Paulo on the day before: the reminder of 9:00 that day is gone.
            now = Instant.parse("2026-12-09T13:00:00Z"),
            zone = saoPaulo,
            reminderMinutes = listOf(1440, 0),
        )

        assertThat(result).containsExactly(0)
    }

    @Test
    fun `should return nothing when every reminder passed`() {
        val result = ReminderPlanner.plan(
            dueDate = dueDate,
            // 10:00 in Sao Paulo on the due date, after the 9:00 start.
            now = Instant.parse("2026-12-10T13:00:00Z"),
            zone = saoPaulo,
            reminderMinutes = listOf(1440, 0),
        )

        assertThat(result).isEmpty()
    }

    @Test
    fun `should respect a custom hour when dropping passed reminders`() {
        val result = ReminderPlanner.plan(
            dueDate = dueDate,
            // 08:30 UTC on the due date: the start at 08:00 passed, the one at 10:00 did not.
            now = Instant.parse("2026-12-10T08:30:00Z"),
            zone = ZoneId.of("UTC"),
            reminderMinutes = listOf(0),
            reminderHour = 10,
        )

        assertThat(result).containsExactly(0)
    }

    @Test
    fun `should sort, drop duplicates and keep extra reminders`() {
        val result = ReminderPlanner.plan(dueDate, farBefore, ZoneId.of("UTC"), listOf(0, 4320, 1440, 0))

        assertThat(result).containsExactly(4320, 1440, 0)
    }

    @Test
    fun `should drop values out of range`() {
        val result = ReminderPlanner.plan(
            dueDate = LocalDate.of(2027, 6, 1),
            now = farBefore,
            zone = ZoneId.of("UTC"),
            reminderMinutes = listOf(-1, 60, ReminderPlanner.MAX_MINUTES, ReminderPlanner.MAX_MINUTES + 1),
        )

        assertThat(result).containsExactly(ReminderPlanner.MAX_MINUTES, 60)
    }

    @Test
    fun `should keep nine in the morning local time across a daylight saving change`() {
        // Europe/Berlin changes to summer time on 2026-03-29.
        val result = ReminderPlanner.plan(
            dueDate = LocalDate.of(2026, 3, 30),
            now = Instant.parse("2026-03-01T00:00:00Z"),
            zone = ZoneId.of("Europe/Berlin"),
            reminderMinutes = listOf(2880, 0),
        )

        // The event starts 03-30T09:00+02:00 (07:00Z). Two days before at 09:00 local time is 03-28T09:00+01:00
        // (08:00Z), which is 47 hours before the start because one hour was lost in between.
        assertThat(result).containsExactly(2820, 0)
    }
}
