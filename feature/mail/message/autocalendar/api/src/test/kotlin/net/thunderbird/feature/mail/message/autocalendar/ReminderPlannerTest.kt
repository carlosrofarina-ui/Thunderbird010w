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
    fun `should plan nine in the morning of the day before and of the day in a negative offset zone`() {
        val result = ReminderPlanner.plan(dueDate, farBefore, saoPaulo, reminderMinutes = listOf(1440, 0))

        // The event starts at 2026-12-10T00:00Z. 09:00 in Sao Paulo (UTC-3) is 12:00Z.
        // The day before is 12 hours before the start; the day itself is 12 hours after it.
        assertThat(result).containsExactly(720, -720)
    }

    @Test
    fun `should plan nine in the morning in UTC`() {
        val result = ReminderPlanner.plan(dueDate, farBefore, ZoneId.of("UTC"), reminderMinutes = listOf(1440, 0))

        assertThat(result).containsExactly(900, -540)
    }

    @Test
    fun `should plan nine in the morning in a positive offset zone`() {
        val result = ReminderPlanner.plan(dueDate, farBefore, ZoneId.of("Asia/Tokyo"), reminderMinutes = listOf(0))

        // 09:00 in Tokyo (UTC+9) is 00:00Z, the very start of the event.
        assertThat(result).containsExactly(0)
    }

    @Test
    fun `should drop reminders that already passed`() {
        val result = ReminderPlanner.plan(
            dueDate = dueDate,
            // 10:00 in Sao Paulo on the day before: the day-before reminder at 9:00 is gone.
            now = Instant.parse("2026-12-09T13:00:00Z"),
            zone = saoPaulo,
            reminderMinutes = listOf(1440, 0),
        )

        assertThat(result).containsExactly(-720)
    }

    @Test
    fun `should return nothing when every reminder passed`() {
        val result = ReminderPlanner.plan(
            dueDate = dueDate,
            now = Instant.parse("2026-12-11T00:00:00Z"),
            zone = saoPaulo,
            reminderMinutes = listOf(1440, 0),
        )

        assertThat(result).isEmpty()
    }

    @Test
    fun `should respect a custom hour and extra reminders`() {
        val result = ReminderPlanner.plan(
            dueDate = dueDate,
            now = farBefore,
            zone = ZoneId.of("UTC"),
            reminderMinutes = listOf(0, 4320, 1440),
            reminderHour = 8,
        )

        // Anchor is 08:00Z: 3 days before, 1 day before and the day itself, largest first.
        assertThat(result).containsExactly(4320 + 480, 1440 + 480, -480)
    }

    @Test
    fun `should not repeat the same reminder`() {
        val result = ReminderPlanner.plan(dueDate, farBefore, ZoneId.of("UTC"), reminderMinutes = listOf(0, 0))

        assertThat(result).containsExactly(-540)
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

        // Start is 03-30T00:00Z. 03-28T09:00+01:00 is 03-28T08:00Z, 40 hours before the start.
        // 03-30T09:00+02:00 is 07:00Z, 7 hours after the start.
        assertThat(result).containsExactly(2400, -420)
    }
}
