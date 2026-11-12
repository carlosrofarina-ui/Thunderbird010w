package net.thunderbird.feature.ai.internal.compose

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.time.LocalDateTime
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
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Effect
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Event
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Phase
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.QuickReply
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Refinement
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.Target
import net.thunderbird.feature.ai.internal.compose.AiComposeContract.TranslationLanguage
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

@OptIn(ExperimentalCoroutinesApi::class)
class AiComposeViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val completeSettings = AiSettings(isEnabled = true, apiKey = "key")
    private val textGenerator = FakeAiTextGenerator()
    private val consentRepository = FakeAiConsentRepository()
    private val newMessage = Target(accountId = "account-1", originalMessage = null)
    private val reply = Target(accountId = "account-1", originalMessage = "Can we meet on Monday?")
    private var now = LocalDateTime.of(2026, 11, 12, 14, 25)

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should be configured when the feature is on and the assistant is set up`() = runTest {
        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.isConfigured).isTrue()
    }

    @Test
    fun `should not be configured when the user has not enabled the assistant`() = runTest {
        val testSubject = createTestSubject(settings = completeSettings.copy(isEnabled = false))

        assertThat(testSubject.state.value.isConfigured).isFalse()
    }

    @Test
    fun `should write a new message from the request without asking for consent`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnInstructionChange("Ask for the report"))

        // Act
        testSubject.event(Event.OnGenerateClick(newMessage))

        // Assert
        assertThat(testSubject.state.value.isConsentDialogVisible).isFalse()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
        assertThat(testSubject.state.value.draft).isEqualTo("Hello there")
        assertThat(textGenerator.requests.single().content.orEmpty()).contains("Request: Ask for the report")
        assertThat(textGenerator.requests.single().content.orEmpty()).doesNotContain("Original message")
    }

    @Test
    fun `should tell the model the local time and the greeting for it`() = runTest {
        // Arrange
        now = LocalDateTime.of(2026, 11, 12, 20, 5)
        val testSubject = createTestSubject()
        testSubject.event(Event.OnInstructionChange("Ask for the report"))

        // Act
        testSubject.event(Event.OnGenerateClick(newMessage))

        // Assert
        val content = textGenerator.requests.single().content.orEmpty()
        assertThat(content).contains("Thursday, 2026-11-12 20:05")
        assertThat(content).contains("\"Boa noite\"")
    }

    @Test
    fun `should do nothing when the request is blank`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnInstructionChange("   "))

        // Act
        testSubject.event(Event.OnGenerateClick(newMessage))

        // Assert
        assertThat(textGenerator.requests).isEmpty()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Input)
    }

    @Test
    fun `should ask for consent and send nothing on the first reply for an account`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        testSubject.event(Event.OnQuickReplyClick(QuickReply.Positive, reply))

        // Assert
        assertThat(testSubject.state.value.isConsentDialogVisible).isTrue()
        assertThat(textGenerator.requests).isEmpty()
    }

    @Test
    fun `should send nothing when consent is declined`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnQuickReplyClick(QuickReply.Positive, reply))

        // Act
        testSubject.event(Event.OnConsentDecline)

        // Assert
        assertThat(textGenerator.requests).isEmpty()
        assertThat(consentRepository.hasConsent("account-1")).isFalse()
    }

    @Test
    fun `should include the original message once consent is accepted`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnQuickReplyClick(QuickReply.Negative, reply))

        // Act
        testSubject.event(Event.OnConsentAccept)

        // Assert
        assertThat(consentRepository.hasConsent("account-1")).isTrue()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
        assertThat(textGenerator.requests.single().content.orEmpty()).contains("Can we meet on Monday?")
    }

    @Test
    fun `should report the error when the provider fails`() = runTest {
        // Arrange
        textGenerator.results = listOf(AiTextResult.Failed(AiError.Network))
        val testSubject = createTestSubject()
        testSubject.event(Event.OnInstructionChange("Ask for the report"))

        // Act
        testSubject.event(Event.OnGenerateClick(newMessage))

        // Assert
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.Network))
    }

    @Test
    fun `should go back to the request and drop the draft when edit request is clicked`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnInstructionChange("Ask for the report"))
        testSubject.event(Event.OnGenerateClick(newMessage))

        // Act
        testSubject.event(Event.OnEditRequestClick)

        // Assert
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Input)
        assertThat(testSubject.state.value.draft).isEmpty()
        assertThat(testSubject.state.value.instruction).isEqualTo("Ask for the report")
    }

    @Test
    fun `should hand over the finished draft when insert is clicked`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnInstructionChange("Ask for the report"))
        testSubject.event(Event.OnGenerateClick(newMessage))

        testSubject.effect.test {
            // Act
            testSubject.event(Event.OnInsertClick)

            // Assert
            assertThat(awaitItem()).isEqualTo(Effect.Insert("Hello there"))
        }
    }

    @Test
    fun `should send the current draft with the requested change when refining`() = runTest {
        // Arrange
        val testSubject = createDraftedTestSubject()
        textGenerator.results = listOf(AiTextResult.Delta("Hi"), AiTextResult.Completed)

        // Act
        testSubject.event(Event.OnRefineClick(Refinement.Shorter))

        // Assert
        val request = textGenerator.requests.last()
        assertThat(request.content.orEmpty()).contains("Email:\nHello there")
        assertThat(request.content.orEmpty()).contains("shorter")
        assertThat(testSubject.state.value.draft).isEqualTo("Hi")
        assertThat(testSubject.state.value.previousDrafts).isEqualTo(listOf("Hello there"))
    }

    @Test
    fun `should translate into the chosen language`() = runTest {
        // Arrange
        val testSubject = createDraftedTestSubject()

        // Act
        testSubject.event(Event.OnTranslateClick)
        val pickerShown = testSubject.state.value.isLanguagePickerVisible
        testSubject.event(Event.OnTranslateLanguageClick(TranslationLanguage.Spanish))

        // Assert
        assertThat(pickerShown).isTrue()
        assertThat(testSubject.state.value.isLanguagePickerVisible).isFalse()
        assertThat(textGenerator.requests.last().content.orEmpty()).contains("Spanish")
    }

    @Test
    fun `should repeat the last request when redoing`() = runTest {
        // Arrange
        val testSubject = createDraftedTestSubject()

        // Act
        testSubject.event(Event.OnRefineClick(Refinement.Redo))

        // Assert
        assertThat(textGenerator.requests.size).isEqualTo(2)
        assertThat(textGenerator.requests.last().content.orEmpty()).contains("Request: Ask for the report")
        assertThat(testSubject.state.value.previousDrafts).isEqualTo(listOf("Hello there"))
    }

    @Test
    fun `should go back to the previous draft when undoing`() = runTest {
        // Arrange
        val testSubject = createDraftedTestSubject()
        textGenerator.results = listOf(AiTextResult.Delta("Hi"), AiTextResult.Completed)
        testSubject.event(Event.OnRefineClick(Refinement.Casual))

        // Act
        testSubject.event(Event.OnUndoClick)

        // Assert
        assertThat(testSubject.state.value.draft).isEqualTo("Hello there")
        assertThat(testSubject.state.value.previousDrafts).isEmpty()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
    }

    @Test
    fun `should keep the draft when a refinement fails`() = runTest {
        // Arrange
        val testSubject = createDraftedTestSubject()
        textGenerator.results = listOf(AiTextResult.Failed(AiError.Network))

        // Act
        testSubject.event(Event.OnRefineClick(Refinement.Formal))

        // Assert
        assertThat(testSubject.state.value.draft).isEqualTo("Hello there")
        assertThat(testSubject.state.value.previousDrafts).isEmpty()
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.Network))
    }

    @Test
    fun `should forget earlier drafts when the request is edited`() = runTest {
        // Arrange
        val testSubject = createDraftedTestSubject()
        testSubject.event(Event.OnRefineClick(Refinement.Longer))

        // Act
        testSubject.event(Event.OnEditRequestClick)

        // Assert
        assertThat(testSubject.state.value.previousDrafts).isEmpty()
    }

    @Test
    fun `should close when dismissed`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        testSubject.effect.test {
            // Act
            testSubject.event(Event.OnDismiss)

            // Assert
            assertThat(awaitItem()).isEqualTo(Effect.Dismiss)
        }
    }

    @Test
    fun `should show an error instead of crashing when something unexpected fails`() = runTest {
        // Arrange
        consentRepository.failure = IllegalStateException("boom")
        val testSubject = createTestSubject()

        // Act
        testSubject.event(Event.OnQuickReplyClick(QuickReply.Delay, reply))

        // Assert
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.Unknown))
        assertThat(testSubject.state.value.errorDetail).isEqualTo("IllegalStateException")
    }

    private fun createDraftedTestSubject(): AiComposeViewModel {
        val testSubject = createTestSubject()
        testSubject.event(Event.OnInstructionChange("Ask for the report"))
        testSubject.event(Event.OnGenerateClick(newMessage))
        return testSubject
    }

    private fun createTestSubject(settings: AiSettings = completeSettings) = AiComposeViewModel(
        availability = FakeAiFeatureAvailability(),
        settingsRepository = FakeAiSettingsRepository(settings),
        consentRepository = consentRepository,
        textGenerator = textGenerator,
        localDateTimeProvider = { now },
    )
}

private class FakeAiTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(
        AiTextResult.Delta("Hello"),
        AiTextResult.Delta(" there"),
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
