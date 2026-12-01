package com.fsck.k9.ui.subscription

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import com.fsck.k9.mail.Header
import net.thunderbird.feature.mail.message.subscription.UnsubscribeMethod
import org.junit.Test

class LegacySubscriptionRepositoryTest {

    @Test
    fun `should read the headers regardless of case`() {
        val result = SubscriptionHeaders.methodOf(
            listOf(
                Header("list-unsubscribe", "<mailto:unsubscribe@example.com>"),
                Header("LIST-UNSUBSCRIBE-POST", "List-Unsubscribe=One-Click"),
            ),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.Mailto("mailto:unsubscribe@example.com"))
    }

    @Test
    fun `should use one-click when the post header and an HTTPS URL are present`() {
        val result = SubscriptionHeaders.methodOf(
            listOf(
                Header("List-Unsubscribe", "<https://example.com/unsubscribe>"),
                Header("List-Unsubscribe-Post", "List-Unsubscribe=One-Click"),
            ),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.OneClick("https://example.com/unsubscribe"))
    }

    @Test
    fun `should return null without the unsubscribe header`() {
        val result = SubscriptionHeaders.methodOf(listOf(Header("Subject", "Hello")))

        assertThat(result).isNull()
    }
}
