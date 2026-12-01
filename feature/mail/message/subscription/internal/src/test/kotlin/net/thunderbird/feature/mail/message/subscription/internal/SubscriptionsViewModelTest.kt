package net.thunderbird.feature.mail.message.subscription.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey
import net.thunderbird.feature.mail.message.subscription.SubscriptionRepository
import net.thunderbird.feature.mail.message.subscription.SubscriptionSender
import net.thunderbird.feature.mail.message.subscription.UnsubscribeMethod
import net.thunderbird.feature.mail.message.subscription.UnsubscribeOutcome
import net.thunderbird.feature.mail.message.subscription.UnsubscribeSender

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionsViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should list senders and history on start`() = runTest {
        val repository = FakeSubscriptionRepository(senders = listOf(sender("one", "news@example.com")))
        val history = FakeSubscriptionHistoryStore(
            listOf(CancelledSubscription("key", "two", "old@example.com", 1)),
        )

        val testSubject = createTestSubject(repository = repository, history = history)

        assertThat(testSubject.state.value.senders.map { it.address }).containsExactly("news@example.com")
        assertThat(testSubject.state.value.history.map { it.address }).containsExactly("old@example.com")
        assertThat(testSubject.state.value.isLoading).isFalse()
    }

    @Test
    fun `should toggle and clear the selection`() = runTest {
        val repository = FakeSubscriptionRepository(senders = listOf(sender("one", "news@example.com")))
        val testSubject = createTestSubject(repository = repository)
        val key = SubscriptionKey.of("one", "news@example.com")

        testSubject.event(SubscriptionsContract.Event.OnToggleSender(key))
        assertThat(testSubject.state.value.selectedKeys).isEqualTo(setOf(key))

        testSubject.event(SubscriptionsContract.Event.OnClearSelection)
        assertThat(testSubject.state.value.selectedKeys).isEmpty()
    }

    @Test
    fun `should select every sender`() = runTest {
        val repository = FakeSubscriptionRepository(
            senders = listOf(sender("one", "a@example.com"), sender("two", "b@example.com")),
        )
        val testSubject = createTestSubject(repository = repository)

        testSubject.event(SubscriptionsContract.Event.OnSelectAll)

        assertThat(testSubject.state.value.selectedKeys).isEqualTo(
            setOf(
                SubscriptionKey.of("one", "a@example.com"),
                SubscriptionKey.of("two", "b@example.com"),
            ),
        )
    }

    @Test
    fun `should do nothing when confirming without a selection`() = runTest {
        val senderService = FakeUnsubscribeSender()
        val testSubject = createTestSubject(senderService = senderService)

        testSubject.event(SubscriptionsContract.Event.OnConfirmCancel)

        assertThat(senderService.calls).isEmpty()
        assertThat(testSubject.state.value.showConfirmation).isFalse()
    }

    @Test
    fun `should record a one-click cancellation and reload the list`() = runTest {
        val repository = FakeSubscriptionRepository(senders = listOf(sender("one", "news@example.com")))
        val history = FakeSubscriptionHistoryStore()
        val testSubject = createTestSubject(repository = repository, history = history)
        testSubject.event(SubscriptionsContract.Event.OnToggleSender(SubscriptionKey.of("one", "news@example.com")))

        testSubject.event(SubscriptionsContract.Event.OnConfirmCancel)

        assertThat(history.recorded.map { it.address }).containsExactly("news@example.com")
        assertThat(repository.findSendersCalls).isEqualTo(2)
        assertThat(testSubject.state.value.message).isEqualTo(SubscriptionsContract.Message.Done(1))
        assertThat(testSubject.state.value.isWorking).isFalse()
    }

    @Test
    fun `should not record a failed cancellation`() = runTest {
        val repository = FakeSubscriptionRepository(senders = listOf(sender("one", "news@example.com")))
        val history = FakeSubscriptionHistoryStore()
        val senderService = FakeUnsubscribeSender(outcome = UnsubscribeOutcome.Failed)
        val testSubject = createTestSubject(repository = repository, history = history, senderService = senderService)
        testSubject.event(SubscriptionsContract.Event.OnToggleSender(SubscriptionKey.of("one", "news@example.com")))

        testSubject.event(SubscriptionsContract.Event.OnConfirmCancel)

        assertThat(history.recorded).isEmpty()
        assertThat(testSubject.state.value.message).isEqualTo(SubscriptionsContract.Message.Failed)
    }

    @Test
    fun `should open the link and record the cancellation`() = runTest {
        val repository = FakeSubscriptionRepository(senders = listOf(sender("one", "news@example.com")))
        val history = FakeSubscriptionHistoryStore()
        val senderService = FakeUnsubscribeSender(outcome = UnsubscribeOutcome.OpenLink("https://example.com"))
        val testSubject = createTestSubject(repository = repository, history = history, senderService = senderService)
        val effects = mutableListOf<SubscriptionsContract.Effect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            testSubject.effect.collect { effects += it }
        }
        testSubject.event(SubscriptionsContract.Event.OnToggleSender(SubscriptionKey.of("one", "news@example.com")))

        testSubject.event(SubscriptionsContract.Event.OnConfirmCancel)

        assertThat(effects).containsExactly(SubscriptionsContract.Effect.OpenLink("https://example.com"))
        assertThat(history.recorded.map { it.address }).containsExactly("news@example.com")
    }

    @Test
    fun `should report a partial batch and keep the failures out of the history`() = runTest {
        val repository = FakeSubscriptionRepository(
            senders = listOf(sender("one", "a@example.com"), sender("two", "b@example.com")),
        )
        val history = FakeSubscriptionHistoryStore()
        val senderService = FakeUnsubscribeSender(
            outcomes = mapOf(
                "one" to UnsubscribeOutcome.Done,
                "two" to UnsubscribeOutcome.Failed,
            ),
        )
        val testSubject = createTestSubject(repository = repository, history = history, senderService = senderService)
        testSubject.event(SubscriptionsContract.Event.OnSelectAll)

        testSubject.event(SubscriptionsContract.Event.OnConfirmCancel)

        assertThat(history.recorded.map { it.address }).containsExactly("a@example.com")
        assertThat(
            testSubject.state.value.message,
        ).isEqualTo(SubscriptionsContract.Message.Partial(done = 1, failed = 1))
    }

    @Test
    fun `should move messages to the trash only when the option is on`() = runTest {
        val repository = FakeSubscriptionRepository(senders = listOf(sender("one", "news@example.com")))
        val testSubject = createTestSubject(repository = repository)
        testSubject.event(SubscriptionsContract.Event.OnToggleSender(SubscriptionKey.of("one", "news@example.com")))
        testSubject.event(SubscriptionsContract.Event.OnConfirmCancel)
        assertThat(repository.moved).isEmpty()

        testSubject.event(SubscriptionsContract.Event.OnMoveToTrashChange(true))
        testSubject.event(SubscriptionsContract.Event.OnToggleSender(SubscriptionKey.of("one", "news@example.com")))
        testSubject.event(SubscriptionsContract.Event.OnConfirmCancel)

        assertThat(repository.moved).containsExactly("one" to "news@example.com")
    }

    @Test
    fun `should clear the history`() = runTest {
        val history = FakeSubscriptionHistoryStore(
            listOf(CancelledSubscription("key", "one", "news@example.com", 1)),
        )
        val testSubject = createTestSubject(history = history)

        testSubject.event(SubscriptionsContract.Event.OnClearHistory)

        assertThat(history.cleared).isTrue()
        assertThat(testSubject.state.value.history).isEmpty()
    }

    private fun createTestSubject(
        repository: FakeSubscriptionRepository = FakeSubscriptionRepository(),
        history: FakeSubscriptionHistoryStore = FakeSubscriptionHistoryStore(),
        senderService: FakeUnsubscribeSender = FakeUnsubscribeSender(),
    ) = SubscriptionsViewModel(
        repository = repository,
        sender = senderService,
        historyStore = history,
        now = { 1000L },
    )

    private fun sender(accountId: String, address: String) = SubscriptionSender(
        accountId = accountId,
        address = address,
        name = "News",
        messageCount = 3,
        lastMessageDateMillis = 10,
        method = UnsubscribeMethod.OneClick("https://example.com/unsubscribe"),
    )
}

private class FakeSubscriptionRepository(
    var senders: List<SubscriptionSender> = emptyList(),
) : SubscriptionRepository {
    var findSendersCalls = 0
    val moved = mutableListOf<Pair<String, String>>()

    override suspend fun findSenders(): List<SubscriptionSender> {
        findSendersCalls++
        return senders
    }

    override suspend fun moveSenderMessagesToTrash(accountId: String, address: String) {
        moved += accountId to address
    }
}

private class FakeSubscriptionHistoryStore(
    initial: List<CancelledSubscription> = emptyList(),
) : SubscriptionHistoryStore {
    private val entries = initial.toMutableList()
    val recorded = mutableListOf<CancelledSubscription>()
    var cleared = false

    override fun all(): List<CancelledSubscription> = entries.toList()

    override fun record(accountId: String, address: String, cancelledAtMillis: Long) {
        val entry = CancelledSubscription(
            key = SubscriptionKey.of(accountId, address),
            accountId = accountId,
            address = address,
            cancelledAtMillis = cancelledAtMillis,
        )
        entries.removeAll { it.key == entry.key }
        entries.add(0, entry)
        recorded += entry
    }

    override fun clear() {
        cleared = true
        entries.clear()
    }
}

private class FakeUnsubscribeSender(
    outcome: UnsubscribeOutcome = UnsubscribeOutcome.Done,
    private val outcomes: Map<String, UnsubscribeOutcome> = emptyMap(),
) : UnsubscribeSender {
    private val defaultOutcome = outcome
    val calls = mutableListOf<String>()

    override suspend fun send(accountId: String, method: UnsubscribeMethod): UnsubscribeOutcome {
        calls += accountId
        return outcomes[accountId] ?: defaultOutcome
    }
}
