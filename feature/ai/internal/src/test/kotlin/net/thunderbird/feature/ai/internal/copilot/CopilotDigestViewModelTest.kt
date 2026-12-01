package net.thunderbird.feature.ai.internal.copilot

import android.content.Context
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.copilot.CopilotDigestContract.Event
import net.thunderbird.feature.ai.internal.copilot.CopilotDigestContract.ItemPhase
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

@OptIn(ExperimentalCoroutinesApi::class)
class CopilotDigestViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val mailbox = FakeDigestMailbox()
    private val textGenerator = FakeDigestTextGenerator()
    private val consentRepository = FakeDigestConsentRepository()

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should summarize every listed message when consent was given`() = runTest {
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(Event.OnStart)

        val items = testSubject.state.value.items
        assertThat(items).hasSize(2)
        assertThat(items.map { it.phase }).containsExactly(ItemPhase.Done, ItemPhase.Done)
        assertThat(items.first().summary).isEqualTo("Short summary")
        assertThat(mailbox.requestedLimits).containsExactly(10)
        assertThat(textGenerator.requests).hasSize(2)
    }

    @Test
    fun `should ask for consent before sending anything`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(Event.OnStart)

        assertThat(testSubject.state.value.isConsentDialogVisible).isTrue()
        assertThat(textGenerator.requests).hasSize(0)

        testSubject.event(Event.OnConsentAccept)

        assertThat(testSubject.state.value.isConsentDialogVisible).isFalse()
        assertThat(textGenerator.requests).hasSize(2)
    }

    @Test
    fun `should not summarize when the assistant is not configured`() = runTest {
        val testSubject = createTestSubject(settings = AiSettings())

        testSubject.event(Event.OnStart)

        assertThat(testSubject.state.value.isAiAvailable).isFalse()
        assertThat(testSubject.state.value.items.map { it.phase })
            .containsExactly(ItemPhase.NotSummarized, ItemPhase.NotSummarized)
        assertThat(textGenerator.requests).hasSize(0)
    }

    @Test
    fun `should load the chosen number of messages and reuse earlier summaries`() = runTest {
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()
        testSubject.event(Event.OnStart)

        testSubject.event(Event.OnCountChange(20))

        assertThat(testSubject.state.value.count).isEqualTo(20)
        assertThat(mailbox.requestedLimits).containsExactly(10, 20)
        assertThat(textGenerator.requests).hasSize(2)
    }

    private fun createTestSubject(settings: AiSettings = AiSettings(isEnabled = true, apiKey = "key")) =
        CopilotDigestViewModel(
            mailbox = mailbox,
            availability = FakeAiFeatureAvailability(true),
            settingsRepository = FakeAiSettingsRepository(settings),
            consentRepository = consentRepository,
            textGenerator = textGenerator,
        )
}

private class FakeDigestMailbox : CopilotMailbox {
    val requestedLimits = mutableListOf<Int>()
    private val messages = listOf(
        CopilotMessage("key-1", "Work", "Ana", "Budget", "Please approve", 2_000L, accountId = "account-1"),
        CopilotMessage("key-2", "Work", "Bruno", "Delivery", "Truck arrives", 1_000L, accountId = "account-1"),
    )

    override suspend fun findLatestUnread(limit: Int): List<CopilotMessage> {
        requestedLimits.add(limit)
        return messages.take(limit)
    }

    override suspend fun loadMessageText(key: String): String = "Full text of $key"

    override suspend fun findImportantUnread(limit: Int) = emptyList<CopilotMessage>()
    override suspend fun findPendingReplies(limit: Int) = emptyList<CopilotMessage>()
    override suspend fun findNewsletterSenders(limit: Int) = emptyList<CopilotNewsletterSender>()
    override suspend fun findReadReceipts(limit: Int) = emptyList<CopilotMessage>()
    override suspend fun findRecentMessages(limit: Int) = emptyList<CopilotMessage>()
    override suspend fun unsubscribe(context: Context, key: String) = false
    override fun openMessage(context: Context, key: String) = Unit
    override fun reply(context: Context, key: String) = Unit

    override fun compose(context: Context, text: String) = Unit
}

private class FakeDigestTextGenerator : AiTextGenerator {
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return listOf(AiTextResult.Delta("Short"), AiTextResult.Delta(" summary"), AiTextResult.Completed).asFlow()
    }
}

private class FakeDigestConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()

    override suspend fun hasConsent(accountId: String): Boolean = accountId in accountIds

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
