package net.thunderbird.feature.mail.message.followup

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class FollowUpPolicyTest {

    private val reminder = FollowUpReminder(
        key = "a|<1@x>",
        accountId = "a",
        messageIdHeader = "<1@x>",
        subject = "Subject",
        dueMillis = 10_000,
    )

    @Test
    fun `should notify when due and nobody answered`() {
        assertThat(FollowUpPolicy.decide(reminder, nowMillis = 10_000, hasReply = false))
            .isEqualTo(FollowUpDecision.Notify)
        assertThat(FollowUpPolicy.decide(reminder, nowMillis = 99_000, hasReply = false))
            .isEqualTo(FollowUpDecision.Notify)
    }

    @Test
    fun `should discard when somebody answered`() {
        assertThat(FollowUpPolicy.decide(reminder, nowMillis = 10_000, hasReply = true))
            .isEqualTo(FollowUpDecision.Discard)
    }

    @Test
    fun `should discard an answered reminder even before it is due`() {
        assertThat(FollowUpPolicy.decide(reminder, nowMillis = 1_000, hasReply = true))
            .isEqualTo(FollowUpDecision.Discard)
    }

    @Test
    fun `should wait while not due`() {
        assertThat(FollowUpPolicy.decide(reminder, nowMillis = 9_999, hasReply = false))
            .isEqualTo(FollowUpDecision.Wait(10_000))
    }

    @Test
    fun `should compute the due time from days`() {
        assertThat(FollowUpPolicy.dueAfterDays(nowMillis = 1_000, days = 3)).isEqualTo(1_000 + 3 * 86_400_000L)
    }

    @Test
    fun `should offer 1, 3 and 7 days`() {
        assertThat(FollowUpPolicy.PRESET_DAYS).isEqualTo(listOf(1, 3, 7))
    }

    @Test
    fun `should build a key from account and message id`() {
        assertThat(FollowUpKey.of("acc", " <a@b> ")).isEqualTo("acc|<a@b>")
        assertThat(FollowUpKey.of("acc", "  ")).isNull()
        assertThat(FollowUpKey.of("acc", null)).isNull()
    }
}
