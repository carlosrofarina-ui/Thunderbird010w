package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Test

class MeetingEventsTest {

    private val zone = ZoneId.of("America/Sao_Paulo")
    private val now = Instant.parse("2026-11-30T12:00:00Z")

    private fun entry(time: LocalTime = LocalTime.of(14, 30), duration: Int = 90, location: String? = "Sala 2") =
        AutoCalendarEntry(
            candidate = AutoCalendarCandidate(
                accountUuid = "acc",
                messageId = MeetingKeys.entryKey("m1"),
                category = AutoCalendarCategory.Meetings,
                dueDate = LocalDate.of(2026, 12, 3),
                amountCents = null,
                issuer = "Alinhamento semanal",
                meeting = MeetingDetails(startTime = time, durationMinutes = duration, location = location),
            ),
            status = AutoCalendarEntryStatus.Suggested,
            updatedAtMillis = 1,
            sender = "Ana",
            subject = "Convite",
        )

    @Test
    fun `should start at the real time, not at the reminder hour of the bills`() {
        val event = AutoCalendarEvents.build(entry(), AutoCalendarSettings(reminderHour = 9), now, zone)

        assertThat(event.startHour).isEqualTo(14)
        assertThat(event.startMinute).isEqualTo(30)
        assertThat(event.dueDate).isEqualTo(LocalDate.of(2026, 12, 3))
        assertThat(event.zoneId).isEqualTo("America/Sao_Paulo")
    }

    @Test
    fun `should use the title of the meeting, its duration and its location`() {
        val event = AutoCalendarEvents.build(entry(), AutoCalendarSettings(), now, zone)

        assertThat(event.title).isEqualTo("Alinhamento semanal")
        assertThat(event.durationMinutes).isEqualTo(90L)
        assertThat(event.location).isEqualTo("Sala 2")
        assertThat(event.showAsBusy).isEqualTo(true)
        assertThat(event.description).contains("Local: Sala 2")
    }

    @Test
    fun `should leave the location out when there is none`() {
        val event = AutoCalendarEvents.build(entry(location = null), AutoCalendarSettings(), now, zone)

        assertThat(event.location).isNull()
        assertThat(event.description).doesNotContain("Local:")
    }

    @Test
    fun `should use the meeting reminders and not the ones of the bills`() {
        val settings = AutoCalendarSettings(reminderMinutes = listOf(1440), meetingReminderMinutes = listOf(30, 10))

        val event = AutoCalendarEvents.build(entry(), settings, now, zone)

        assertThat(event.reminderMinutes).containsExactly(30, 10)
    }

    @Test
    fun `the default meeting reminder is 15 minutes before`() {
        val event = AutoCalendarEvents.build(entry(), AutoCalendarSettings(), now, zone)

        assertThat(event.reminderMinutes).containsExactly(15)
    }

    @Test
    fun `should drop reminders that already passed`() {
        val soon = Instant.parse("2026-12-03T17:20:00Z") // 14:20 in Sao Paulo, ten minutes before 14:30

        val event = AutoCalendarEvents.build(
            entry(),
            AutoCalendarSettings(meetingReminderMinutes = listOf(60, 15, 0)),
            soon,
            zone,
        )

        assertThat(event.reminderMinutes).containsExactly(0)
    }

    @Test
    fun `no meeting reminder at all gives no reminders`() {
        val settings = AutoCalendarSettings(meetingReminderMinutes = emptyList())

        val event = AutoCalendarEvents.build(entry(), settings, now, zone)

        assertThat(event.reminderMinutes).isEmpty()
    }

    @Test
    fun `a bill still starts at the reminder hour and lasts 30 minutes`() {
        val bill = AutoCalendarEntry(
            candidate = AutoCalendarCandidate(
                accountUuid = "acc",
                messageId = "b1",
                category = AutoCalendarCategory.BillsAndInvoices,
                dueDate = LocalDate.of(2026, 12, 10),
                amountCents = 1000,
                issuer = "Enel",
            ),
            status = AutoCalendarEntryStatus.Suggested,
            updatedAtMillis = 1,
        )

        val event = AutoCalendarEvents.build(bill, AutoCalendarSettings(reminderHour = 8), now, zone)

        assertThat(event.startHour).isEqualTo(8)
        assertThat(event.startMinute).isEqualTo(0)
        assertThat(event.durationMinutes).isEqualTo(AutoCalendarEvent.DURATION_MINUTES)
        assertThat(event.showAsBusy).isEqualTo(false)
    }

    @Test
    fun `the meeting fingerprint uses the uid, or the title and the start`() {
        val withUid = entry().candidate.copy(meeting = entry().candidate.meeting!!.copy(uid = "u1"))
        val sameUidOtherTitle = withUid.copy(issuer = "Outro")
        val noUid = entry().candidate
        val noUidSameTitleUpperCase = noUid.copy(issuer = "ALINHAMENTO SEMANAL")

        assertThat(withUid.fingerprint).isEqualTo(sameUidOtherTitle.fingerprint)
        assertThat(noUid.fingerprint).isEqualTo(noUidSameTitleUpperCase.fingerprint)
        assertThat(noUid.fingerprint == withUid.fingerprint).isEqualTo(false)
    }
}
