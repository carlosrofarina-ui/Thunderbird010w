package net.thunderbird.feature.ai.internal.thread

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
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
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.AiThreadMessage
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.Event
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.Phase

@OptIn(ExperimentalCoroutinesApi::class)
class AiThreadSummaryViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val mainDispatcher = MainDispatcherHelper(dispatcher)
    private val completeSettings = AiSettings(isEnabled = true, apiKey = "key")
    private val textGenerator = FakeThreadTextGenerator()
    private val consentRepository = FakeThreadConsentRepository()
    private var messages = listOf(
        AiThreadMessage(sender = "Ana", date = 1_000L, subject = "Projeto", text = "Segue o orçamento."),
        AiThreadMessage(sender = "Bruno", date = 2_000L, subject = "Re: Projeto", text = "Aprovo o orçamento."),
    )
    private val summarize = Event.OnSummarizeClick(
        accountId = "account-1",
        threadKey = "thread-1",
        messagesProvider = { messages },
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
    fun `should be available when the feature and the user switch are on and the assistant is configured`() = runTest {
        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.isAvailable).isTrue()
    }

    @Test
    fun `should be unavailable when the user turned conversation summaries off`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings.copy(isThreadSummaryEnabled = false))

        assertThat(testSubject.state.value.isAvailable).isFalse()
    }

    @Test
    fun `should be unavailable when the feature flag is off`() = runTest {
        val testSubject = createTestSubject(isFeatureAvailable = false)

        assertThat(testSubject.state.value.isAvailable).isFalse()
    }

    @Test
    fun `should ask for consent before sending the conversation`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(summarize)

        assertThat(testSubject.state.value.isConsentDialogVisible).isTrue()
        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
    }

    @Test
    fun `should send every message and show the parsed sections after consent`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(summarize)
        testSubject.event(Event.OnConsentAccept)

        assertThat(consentRepository.hasConsent("account-1")).isTrue()
        val content = textGenerator.requests.single().content.orEmpty()
        assertThat(content).contains("Segue o orçamento.")
        assertThat(content).contains("Aprovo o orçamento.")
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
        assertThat(testSubject.state.value.summary?.summary).isEqualTo("A equipe aprovou o orçamento.")
        assertThat(testSubject.state.value.summary?.decisions).isEqualTo("- Lançar na sexta")
        assertThat(testSubject.state.value.summary?.pending).isEqualTo("- Enviar as notas")
        assertThat(testSubject.state.value.summary?.owners).isEqualTo("- Ana: notas")
    }

    @Test
    fun `should reuse the cached summary while the conversation has no new message`() = runTest {
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(summarize)
        testSubject.event(Event.OnCloseClick)
        testSubject.event(summarize)

        assertThat(textGenerator.requests.size).isEqualTo(1)
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
        assertThat(testSubject.state.value.isFromCache).isTrue()
    }

    @Test
    fun `should ask again when a new message arrives`() = runTest {
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()
        testSubject.event(summarize)

        messages = messages + AiThreadMessage(
            sender = "Carla",
            date = 3_000L,
            subject = "Re: Projeto",
            text = "Podemos fechar.",
        )
        testSubject.event(summarize)

        assertThat(textGenerator.requests.size).isEqualTo(2)
        assertThat(textGenerator.requests.last().content.orEmpty()).contains("Podemos fechar.")
        assertThat(testSubject.state.value.isFromCache).isFalse()
    }

    @Test
    fun `should report the provider error`() = runTest {
        consentRepository.grantConsent("account-1")
        textGenerator.results = listOf(AiTextResult.Failed(AiError.RateLimited))
        val testSubject = createTestSubject()

        testSubject.event(summarize)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.RateLimited))
    }

    @Test
    fun `should send nothing when the conversation has no text`() = runTest {
        consentRepository.grantConsent("account-1")
        messages = listOf(AiThreadMessage(sender = "Ana", date = 1_000L, subject = "Vazio", text = "  "))
        val testSubject = createTestSubject()

        testSubject.event(summarize)

        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.InvalidResponse))
    }

    @Test
    fun `should show an error instead of crashing when the provider of messages fails`() = runTest {
        consentRepository.grantConsent("account-1")
        val failing = AiThreadSummaryContract.Event.OnSummarizeClick(
            accountId = "account-1",
            threadKey = "thread-1",
            messagesProvider = { throw IllegalStateException("boom") },
        )
        val testSubject = createTestSubject()

        testSubject.event(failing)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.Unknown))
        assertThat(testSubject.state.value.errorDetail).isEqualTo("IllegalStateException")
        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
    }

    @Test
    fun `should clear the card when closed`() = runTest {
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()
        testSubject.event(summarize)

        testSubject.event(Event.OnCloseClick)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Idle)
        assertThat(testSubject.state.value.summary).isNull()
        assertThat(testSubject.state.value.isFromCache).isFalse()
    }

    @Test
    fun `should not show the card when unavailable`() = runTest {
        val testSubject = createTestSubject(isFeatureAvailable = false)

        assertThat(testSubject.state.value.isAvailable).isFalse()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Idle)
    }

    private fun createTestSubject(
        settings: AiSettings = completeSettings,
        isFeatureAvailable: Boolean = true,
    ) = AiThreadSummaryViewModel(
        availability = FakeAiFeatureAvailability(isFeatureAvailable),
        settingsRepository = FakeAiSettingsRepository(settings),
        consentRepository = consentRepository,
        textGenerator = textGenerator,
        cache = InMemoryAiThreadSummaryCache(),
        backgroundDispatcher = dispatcher,
    )
}

private class FakeThreadTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(
        AiTextResult.Delta("[SUMMARY]\nA equipe aprovou o orçamento.\n"),
        AiTextResult.Delta("[DECISIONS]\n- Lançar na sexta\n[PENDING]\n- Enviar as notas\n"),
        AiTextResult.Delta("[OWNERS]\n- Ana: notas"),
        AiTextResult.Completed,
    )
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}

private class FakeThreadConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()

    override suspend fun hasConsent(accountId: String): Boolean = accountId in accountIds

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
