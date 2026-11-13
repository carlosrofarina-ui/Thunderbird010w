package net.thunderbird.feature.mail.message.sendlater

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class ScheduledSendKeyTest {

    @Test
    fun `should combine account and message id`() {
        assertThat(ScheduledSendKey.of("account-1", " <abc@example.com> "))
            .isEqualTo("account-1|<abc@example.com>")
    }

    @Test
    fun `should have no key without a message id`() {
        assertThat(ScheduledSendKey.of("account-1", null)).isNull()
        assertThat(ScheduledSendKey.of("account-1", "  ")).isNull()
    }
}
