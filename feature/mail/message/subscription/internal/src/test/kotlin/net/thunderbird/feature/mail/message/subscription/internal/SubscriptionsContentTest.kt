package net.thunderbird.feature.mail.message.subscription.internal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import app.k9mail.core.ui.compose.testing.ComposeTest
import app.k9mail.core.ui.compose.testing.onNodeWithTag
import app.k9mail.core.ui.compose.testing.onNodeWithText
import app.k9mail.core.ui.compose.testing.setContentWithTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import kotlin.test.Test
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey
import net.thunderbird.feature.mail.message.subscription.SubscriptionSender
import net.thunderbird.feature.mail.message.subscription.UnsubscribeMethod

internal class SubscriptionsContentTest : ComposeTest() {

    @Test
    fun `empty state explains that no list was found`() {
        setContentWithTheme {
            SubscriptionsContent(state = SubscriptionsContract.State(isLoading = false), onEvent = {})
        }

        onNodeWithTag(SubscriptionsTestTags.EMPTY).assertIsDisplayed()
    }

    @Test
    fun `sender card shows the count and dispatches the selection`() {
        val events = mutableListOf<SubscriptionsContract.Event>()
        val sender = sender()
        setContentWithTheme {
            SubscriptionsContent(
                state = SubscriptionsContract.State(isLoading = false, senders = listOf(sender)),
                onEvent = { events += it },
            )
        }

        onNodeWithText("News").assertIsDisplayed()
        onNodeWithText("3 e-mails in the last 30 days").assertIsDisplayed()
        onNodeWithTag(SubscriptionsTestTags.SENDER_PREFIX + sender.address).performClick()

        assertThat(events).containsExactly(
            SubscriptionsContract.Event.OnToggleSender(SubscriptionKey.of("account", sender.address)),
        )
    }

    @Test
    fun `select all and cancel dispatch their events`() {
        val events = mutableListOf<SubscriptionsContract.Event>()
        setContentWithTheme {
            SubscriptionsContent(
                state = SubscriptionsContract.State(
                    isLoading = false,
                    senders = listOf(sender()),
                    selectedKeys = setOf(SubscriptionKey.of("account", sender().address)),
                ),
                onEvent = { events += it },
            )
        }

        onNodeWithTag(SubscriptionsTestTags.SELECT_ALL).performClick()
        onNodeWithTag(SubscriptionsTestTags.CANCEL).performClick()

        assertThat(events).containsExactly(
            SubscriptionsContract.Event.OnSelectAll,
            SubscriptionsContract.Event.OnCancelClick,
        )
    }

    @Test
    fun `confirmation dialog explains the action and confirms it`() {
        val events = mutableListOf<SubscriptionsContract.Event>()
        setContentWithTheme {
            SubscriptionsContent(
                state = SubscriptionsContract.State(
                    isLoading = false,
                    senders = listOf(sender()),
                    selectedKeys = setOf(SubscriptionKey.of("account", sender().address)),
                    showConfirmation = true,
                ),
                onEvent = { events += it },
            )
        }

        onNodeWithTag(SubscriptionsTestTags.CONFIRMATION).assertIsDisplayed()
        onNodeWithText("Unsubscribe").performClick()

        assertThat(events).containsExactly(SubscriptionsContract.Event.OnConfirmCancel)
    }

    @Test
    fun `history card lists cancelled senders and clears the history`() {
        val events = mutableListOf<SubscriptionsContract.Event>()
        setContentWithTheme {
            SubscriptionsContent(
                state = SubscriptionsContract.State(
                    isLoading = false,
                    history = listOf(CancelledSubscription("key", "account", "old@example.com", 1)),
                ),
                onEvent = { events += it },
            )
        }

        onNodeWithText("Already cancelled").assertIsDisplayed()
        onNodeWithTag(SubscriptionsTestTags.CLEAR_HISTORY).performClick()

        assertThat(events).containsExactly(SubscriptionsContract.Event.OnClearHistory)
    }

    private fun sender() = SubscriptionSender(
        accountId = "account",
        address = "news@example.com",
        name = "News",
        messageCount = 3,
        lastMessageDateMillis = 10,
        method = UnsubscribeMethod.OneClick("https://example.com/unsubscribe"),
    )
}
