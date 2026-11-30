package net.thunderbird.feature.mail.message.followup.internal

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import org.junit.Test

class DefaultFollowUpReminderStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultFollowUpReminderStore(
        configStore = DefaultFollowUpConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    private fun reminder(id: Int, subject: String = "Subject $id") = FollowUpReminder(
        key = "a|<$id@x>",
        accountId = "a",
        messageIdHeader = "<$id@x>",
        subject = subject,
        dueMillis = 5_000L + id,
    )

    @Test
    fun `should not know unknown reminders`() {
        assertThat(testSubject.get("a|<1@x>")).isNull()
    }

    @Test
    fun `should store and return a reminder`() {
        testSubject.add(reminder(1))

        assertThat(testSubject.get("a|<1@x>")).isEqualTo(reminder(1))
    }

    @Test
    fun `should remove only the given reminder`() {
        testSubject.add(reminder(1))
        testSubject.add(reminder(2))

        testSubject.remove("a|<1@x>")

        assertThat(testSubject.get("a|<1@x>")).isNull()
        assertThat(testSubject.get("a|<2@x>")).isNotNull()
    }

    @Test
    fun `should keep a subject with line breaks and tabs on one line`() {
        testSubject.add(reminder(1, subject = "Line one\nline\ttwo"))
        testSubject.add(reminder(2))

        assertThat(testSubject.get("a|<1@x>")?.subject).isEqualTo("Line one line two")
        assertThat(testSubject.get("a|<2@x>")).isEqualTo(reminder(2))
    }

    @Test
    fun `should ignore malformed lines`() {
        assertThat(decodeFollowUpReminder("broken")).isNull()
        assertThat(decodeFollowUpReminder("k\ta\t<1@x>\tnotanumber\tsubject")).isNull()
    }
}
