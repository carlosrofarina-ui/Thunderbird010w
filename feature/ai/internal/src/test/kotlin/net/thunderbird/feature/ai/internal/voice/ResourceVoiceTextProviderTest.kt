package net.thunderbird.feature.ai.internal.voice

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import java.time.LocalDate
import java.time.LocalTime
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.briefing.BriefingContent
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
internal class ResourceVoiceTextProviderTest {

    private val context = RuntimeEnvironment.getApplication()
    private val testSubject = ResourceVoiceTextProvider(context)

    @Test
    fun `lists at most five important messages`() {
        val messages = (1..6).map { index -> message("Sender $index", "Subject $index") }

        val summary = testSubject.importantMailSummary(messages)

        assertThat(summary).contains("Sender 1")
        assertThat(summary).contains("Sender 5")
        assertThat(summary).doesNotContain("Sender 6")
    }

    @Test
    fun `explains when there is no important message`() {
        assertThat(testSubject.importantMailSummary(emptyList()))
            .isEqualTo(context.getString(R.string.ai_internal_voice_important_empty))
    }

    @Test
    fun `says the day is empty without briefing data`() {
        assertThat(testSubject.todaySummary(BriefingContent()))
            .isEqualTo(context.getString(R.string.ai_internal_voice_today_empty))
    }

    @Test
    fun `reads the meetings of today`() {
        val content = BriefingContent(
            meetings = listOf(meeting("Ana", LocalTime.of(9, 30))),
        )

        val summary = testSubject.todaySummary(content)

        assertThat(summary).contains("Ana")
    }

    @Test
    fun `confirms the created task`() {
        assertThat(testSubject.taskCreated("comprar pão")).contains("comprar pão")
    }

    private fun message(sender: String, subject: String) = CopilotMessage(
        key = "key-$subject",
        accountName = "account",
        sender = sender,
        subject = subject,
        preview = "",
        dateMillis = 0,
    )

    private fun meeting(issuer: String, startTime: LocalTime) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "account",
            messageId = "message",
            category = AutoCalendarCategory.Meetings,
            dueDate = LocalDate.of(2026, 12, 1),
            amountCents = null,
            issuer = issuer,
            meeting = MeetingDetails(startTime = startTime),
        ),
        status = AutoCalendarEntryStatus.Added,
        updatedAtMillis = 0,
    )
}
