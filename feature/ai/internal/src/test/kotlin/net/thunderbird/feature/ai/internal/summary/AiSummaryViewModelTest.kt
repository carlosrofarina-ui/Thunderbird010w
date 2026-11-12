package net.thunderbird.feature.ai.internal.summary

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEmpty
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
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.Event
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.Phase

@OptIn(ExperimentalCoroutinesApi::class)
class AiSummaryViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val mainDispatcher = MainDispatcherHelper(dispatcher)
    private val completeSettings = AiSettings(isEnabled = true, apiKey = "key")
    private val textGenerator = FakeAiTextGenerator()
    private val consentRepository = FakeAiConsentRepository()
    private val summarize = Event.OnSummarizeClick(
        accountId = "account-1",
        subject = "Budget",
        textProvider = { "Please approve the budget." },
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
    fun `should be available when the feature is on and the assistant is configured`() = runTest {
        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.isAvailable).isTrue()
    }

    @Test
    fun `should be unavailable when the user has not enabled the assistant`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings.copy(isEnabled = false))

        assertThat(testSubject.state.value.isAvailable).isFalse()
    }

    @Test
    fun `should be unavailable when the feature is off`() = runTest {
        val testSubject = createTestSubject(isFeatureAvailable = false)

        assertThat(testSubject.state.value.isAvailable).isFalse()
    }

    @Test
    fun `should ask for consent and send nothing on the first request for an account`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        testSubject.event(summarize)

        // Assert
        assertThat(testSubject.state.value.isConsentDialogVisible).isTrue()
        assertThat(textGenerator.requests).isEmpty()
    }

    @Test
    fun `should send nothing and remember nothing when consent is declined`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(summarize)

        // Act
        testSubject.event(Event.OnConsentDecline)

        // Assert
        assertThat(testSubject.state.value.isConsentDialogVisible).isFalse()
        assertThat(textGenerator.requests).isEmpty()
        assertThat(consentRepository.hasConsent("account-1")).isFalse()
    }

    @Test
    fun `should remember consent and summarize when consent is accepted`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(summarize)

        // Act
        testSubject.event(Event.OnConsentAccept)

        // Assert
        assertThat(consentRepository.hasConsent("account-1")).isTrue()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
        assertThat(testSubject.state.value.summary).isEqualTo("• Approve budget")
    }

    @Test
    fun `should summarize without asking when the account already consented`() = runTest {
        // Arrange
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()

        // Act
        testSubject.event(summarize)

        // Assert
        assertThat(testSubject.state.value.isConsentDialogVisible).isFalse()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
        assertThat(textGenerator.requests.single().content.orEmpty()).contains("Subject: Budget")
        assertThat(textGenerator.requests.single().content.orEmpty()).contains("Please approve the budget.")
    }

    @Test
    fun `should report the error when the provider fails`() = runTest {
        // Arrange
        consentRepository.grantConsent("account-1")
        textGenerator.results = listOf(AiTextResult.Failed(AiError.RateLimited))
        val testSubject = createTestSubject()

        // Act
        testSubject.event(summarize)

        // Assert
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.RateLimited))
    }

    @Test
    fun `should send nothing when the message has no text`() = runTest {
        // Arrange
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()

        // Act
        testSubject.event(summarize.copy(textProvider = { "  " }))

        // Assert
        assertThat(textGenerator.requests).isEmpty()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.InvalidResponse))
    }

    @Test
    fun `should show an error instead of crashing when something unexpected fails`() = runTest {
        // Arrange
        consentRepository.failure = IllegalStateException("boom")
        val testSubject = createTestSubject()

        // Act
        testSubject.event(summarize)

        // Assert
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.Unknown))
        assertThat(testSubject.state.value.errorDetail).isEqualTo("IllegalStateException")
        assertThat(textGenerator.requests).isEmpty()
    }

    @Test
    fun `should clear the summary when closed`() = runTest {
        // Arrange
        consentRepository.grantConsent("account-1")
        val testSubject = createTestSubject()
        testSubject.event(summarize)

        // Act
        testSubject.event(Event.OnCloseClick)

        // Assert
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Idle)
        assertThat(testSubject.state.value.summary).isEmpty()
    }

    private fun createTestSubject(
        settings: AiSettings = completeSettings,
        isFeatureAvailable: Boolean = true,
    ) = AiSummaryViewModel(
        availability = FakeAiFeatureAvailability(isFeatureAvailable),
        settingsRepository = FakeAiSettingsRepository(settings),
        consentRepository = consentRepository,
        textGenerator = textGenerator,
        backgroundDispatcher = dispatcher,
    )
}

private class FakeAiTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(
        AiTextResult.Delta("• Approve"),
        AiTextResult.Delta(" budget"),
        AiTextResult.Completed,
    )
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}

private class FakeAiConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()
    var failure: Throwable? = null

    override suspend fun hasConsent(accountId: String): Boolean {
        failure?.let { throw it }
        return accountId in accountIds
    }

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
