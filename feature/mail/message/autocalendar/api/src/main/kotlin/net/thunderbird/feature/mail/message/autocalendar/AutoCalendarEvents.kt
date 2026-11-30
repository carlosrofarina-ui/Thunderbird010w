package net.thunderbird.feature.mail.message.autocalendar

import java.time.Instant
import java.time.ZoneId

/** Builds the calendar event of an entry, with the title, description and reminders the settings ask for. */
object AutoCalendarEvents {
    fun build(entry: AutoCalendarEntry, settings: AutoCalendarSettings, now: Instant, zone: ZoneId): AutoCalendarEvent {
        val candidate = entry.candidate
        val meeting = candidate.meeting
        if (meeting != null) return buildMeeting(entry, meeting, settings, now, zone)
        val amountText = candidate.amountCents?.let(AutoCalendarEventText::amount)
        return AutoCalendarEvent(
            title = AutoCalendarEventText.title(candidate.category, candidate.issuer, amountText),
            dueDate = candidate.dueDate,
            startHour = settings.reminderHour,
            zoneId = zone.id,
            description = AutoCalendarEventText.description(
                sender = entry.sender.ifBlank { candidate.issuer },
                subject = entry.subject,
                amountText = amountText,
                paymentCode = entry.paymentCode,
                includePaymentCode = settings.includePaymentCode,
            ),
            reminderMinutes = ReminderPlanner.plan(
                dueDate = candidate.dueDate,
                now = now,
                zone = zone,
                reminderMinutes = settings.reminderMinutes,
                reminderHour = settings.reminderHour,
            ),
        )
    }

    private fun buildMeeting(
        entry: AutoCalendarEntry,
        meeting: MeetingDetails,
        settings: AutoCalendarSettings,
        now: Instant,
        zone: ZoneId,
    ): AutoCalendarEvent {
        val candidate = entry.candidate
        return AutoCalendarEvent(
            title = AutoCalendarEventText.title(candidate.category, candidate.issuer, null),
            dueDate = candidate.dueDate,
            startHour = meeting.startTime.hour,
            startMinute = meeting.startTime.minute,
            durationMinutes = meeting.durationMinutes.toLong(),
            location = meeting.location,
            showAsBusy = true,
            zoneId = zone.id,
            description = AutoCalendarEventText.meetingDescription(
                sender = entry.sender.ifBlank { candidate.issuer },
                subject = entry.subject,
                location = meeting.location,
            ),
            reminderMinutes = ReminderPlanner.plan(
                dueDate = candidate.dueDate,
                now = now,
                zone = zone,
                reminderMinutes = settings.meetingReminderMinutes,
                reminderHour = meeting.startTime.hour,
                startMinute = meeting.startTime.minute,
            ),
        )
    }
}
