package net.thunderbird.feature.mail.message.subscription

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import org.junit.Test

class SubscriptionGroupingTest {

    @Test
    fun `should group the same address regardless of case`() {
        val result = SubscriptionGrouping.group(
            listOf(
                message("a", "News@Example.com", "News", 10),
                message("b", "news@example.com", "Newsletter", 20),
            ),
        )

        assertThat(result).containsExactly(
            SubscriptionSenderGroup(
                accountId = "account",
                address = "news@example.com",
                name = "Newsletter",
                messageCount = 2,
                lastMessageDateMillis = 20,
            ),
        )
    }

    @Test
    fun `should keep accounts apart`() {
        val result = SubscriptionGrouping.group(
            listOf(
                message("a", "news@example.com", "News", 10, accountId = "one"),
                message("b", "news@example.com", "News", 20, accountId = "two"),
            ),
        )

        assertThat(result.map { it.accountId }).containsExactly("one", "two")
    }

    @Test
    fun `should order by message count and then by the newest message`() {
        val result = SubscriptionGrouping.group(
            listOf(
                message("a", "rare@example.com", "Rare", 100),
                message("b", "frequent@example.com", "Frequent", 10),
                message("c", "frequent@example.com", "Frequent", 30),
                message("d", "older@example.com", "Older", 5),
                message("e", "older@example.com", "Older", 6),
            ),
        )

        assertThat(result.map { it.address }).containsExactly(
            "frequent@example.com",
            "older@example.com",
            "rare@example.com",
        )
    }

    @Test
    fun `should ignore blank addresses`() {
        val result = SubscriptionGrouping.group(
            listOf(
                message("a", "", "Nobody", 10),
                message("b", "news@example.com", "News", 20),
            ),
        )

        assertThat(result.map { it.address }).containsExactly("news@example.com")
        assertThat(result.single().messageCount).isEqualTo(1)
    }

    private fun message(
        key: String,
        address: String,
        name: String?,
        dateMillis: Long,
        accountId: String = "account",
    ) = SubscriptionMessage(
        key = key,
        accountId = accountId,
        address = address,
        name = name,
        dateMillis = dateMillis,
    )
}
