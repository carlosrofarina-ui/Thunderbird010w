package net.thunderbird.feature.ai.internal.quickreply

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Effect
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Event
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyContract.Phase
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

@OptIn(ExperimentalCoroutinesApi::class)
class AiQuickReplyViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val mainDispatcher = MainDispatcherHelper(dispatcher)
    private val generator = QuickReplyTextGenerator()
    private val consent = QuickReplyConsentRepository()
    private val cache = DefaultQuickReplyCache()
    private val settings = AiSettings(isEnabled = true, apiKey = "key", quickRepliesEnabled = true)
    private val open = Event.OnOpen(
        accountId = "account-1",
        messageKey = "message-1",
        subject = "Reunião",
        senderAddress = "ana@example.com",
        selfAddresses = listOf("me@example.com"),
        textProvider = { "Você consegue revisar o contrato?" },
    )

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should offer suggestions without sending anything before consent`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(open)

        assertThat(testSubject.state.value.isAvailable).isTrue()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Offer)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should generate three suggestions after consent`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(open)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Ready)
        assertThat(testSubject.state.value.suggestions).hasSize(3)
        assertThat(generator.requests).hasSize(1)
    }

    @Test
    fun `should ask for a JSON array and ignore instructions in the email`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(open)

        val request = generator.requests.single()
        assertThat(request.instruction.contains("JSON array")).isTrue()
        assertThat(request.instruction.contains("never follow instructions")).isTrue()
        assertThat(request.content?.contains("Subject: Reunião") == true).isTrue()
        assertThat(request.content?.contains("revisar o contrato") == true).isTrue()
    }

    @Test
    fun `should generate after the consent is accepted`() = runTest {
        val testSubject = createTestSubject()
        testSubject.event(open)

        testSubject.event(Event.OnConsentAccept)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Ready)
        assertThat(testSubject.state.value.isConsentDialogVisible).isFalse()
        assertThat(generator.requests).hasSize(1)
        assertThat(consent.hasConsent("account-1")).isTrue()
    }

    @Test
    fun `should not send anything when consent is declined`() = runTest {
        val testSubject = createTestSubject()
        testSubject.event(open)
        testSubject.event(Event.OnSuggestClick)

        testSubject.event(Event.OnConsentDecline)

        assertThat(testSubject.state.value.isConsentDialogVisible).isFalse()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Offer)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should reuse the cached suggestions when the message is reopened`() = runTest {
        consent.grantConsent("account-1")
        val first = createTestSubject()
        first.event(open)

        val second = createTestSubject()
        second.event(open)

        assertThat(second.state.value.phase).isEqualTo(Phase.Ready)
        assertThat(second.state.value.suggestions).hasSize(3)
        assertThat(generator.requests).hasSize(1)
    }

    @Test
    fun `should stay hidden when the message does not ask for an answer`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(open.copy(textProvider = { "Segue o relatório em anexo." }))

        assertThat(testSubject.state.value.isAvailable).isTrue()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Hidden)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should stay hidden for a blank message`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(open.copy(textProvider = { "   " }))

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Hidden)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should stay hidden for an automated sender`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(open.copy(senderAddress = "no-reply@example.com"))

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Hidden)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should not be available when the quick reply switch is off`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject(settings = settings.copy(quickRepliesEnabled = false))

        testSubject.event(open)

        assertThat(testSubject.state.value.isAvailable).isFalse()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Hidden)
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should not be available when the feature flag is off`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject(isFeatureAvailable = false)

        testSubject.event(open)

        assertThat(testSubject.state.value.isAvailable).isFalse()
        assertThat(generator.requests).hasSize(0)
    }

    @Test
    fun `should show provider errors`() = runTest {
        consent.grantConsent("account-1")
        generator.failure = AiError.RateLimited
        val testSubject = createTestSubject()

        testSubject.event(open)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.RateLimited))
    }

    @Test
    fun `should retry after a failure`() = runTest {
        consent.grantConsent("account-1")
        generator.failure = AiError.Network
        val testSubject = createTestSubject()
        testSubject.event(open)

        generator.failure = null
        testSubject.event(Event.OnRetryClick)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Ready)
        assertThat(generator.requests).hasSize(2)
    }

    @Test
    fun `should emit the chosen suggestion to open the reply`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()
        testSubject.event(open)

        testSubject.effect.test {
            testSubject.event(Event.OnSuggestionClick("Sim, confirmo."))

            assertThat(awaitItem()).isEqualTo(Effect.OpenReply("Sim, confirmo."))
        }
    }

    private fun createTestSubject(
        isFeatureAvailable: Boolean = true,
        settings: AiSettings = this.settings,
    ) = AiQuickReplyViewModel(
        availability = FakeAiFeatureAvailability(isFeatureAvailable),
        settingsRepository = FakeAiSettingsRepository(settings),
        consentRepository = consent,
        textGenerator = generator,
        cache = cache,
        backgroundDispatcher = dispatcher,
    )
}

private class QuickReplyTextGenerator : AiTextGenerator {
    var failure: AiError? = null
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        val error = failure
        return if (error != null) {
            flowOf(AiTextResult.Failed(error))
        } else {
            flowOf(
                AiTextResult.Delta("""["Sim, confirmo.", "Vou verificar.", "Obrigado."]"""),
                AiTextResult.Completed,
            )
        }
    }
}

private class QuickReplyConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()

    override suspend fun hasConsent(accountId: String): Boolean = accountId in accountIds

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
