package net.thunderbird.feature.ai.internal.attachment

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.LocalDate
import java.time.ZoneId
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
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.attachment.BoletoInfo
import net.thunderbird.feature.ai.attachment.BoletoKind
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Event
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Phase
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Warning
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageEntry
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageTotals

@OptIn(ExperimentalCoroutinesApi::class)
class AiAttachmentViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val mainDispatcher = MainDispatcherHelper(dispatcher)
    private val textGenerator = FakeAiTextGenerator()
    private val usageRepository = FakeAiUsageRepository()
    private val extractor = FakeAttachmentTextExtractor()
    private val boleto = BoletoInfo(
        kind = BoletoKind.BankSlip,
        beneficiary = "Enel",
        amountCents = 123456,
        dueDate = LocalDate.of(2026, 1, 10),
        linhaDigitavel = "34191234546789012345767890123457613220000123456",
        barcode = "34196132200001234561234567890123456789012345",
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
    fun `should send only the extracted text with the attachment purpose`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta("• resumo"), AiTextResult.Completed)
        val testSubject = createTestSubject(consentRepository = FakeAiConsentRepository(isGranted = true))

        testSubject.event(summarizeClick())

        val request = textGenerator.requests.single()
        assertThat(request.purpose).isEqualTo(AiPurpose.Attachment)
        assertThat(request.content).isEqualTo("texto extraído")
        assertThat(request.instruction).contains("attachment")
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
        assertThat(testSubject.state.value.summary).isEqualTo("• resumo")
    }

    @Test
    fun `should not call the AI when the attachment has no text`() = runTest {
        extractor.result = ExtractionResult.Empty
        val testSubject = createTestSubject(consentRepository = FakeAiConsentRepository(isGranted = true))

        testSubject.event(summarizeClick())

        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
        assertThat(testSubject.state.value.warning).isEqualTo(Warning.NoText)
    }

    @Test
    fun `should show the boleto even when the assistant is unavailable`() = runTest {
        val testSubject = createTestSubject(
            availability = FakeAiFeatureAvailability(isAvailable = false),
            consentRepository = FakeAiConsentRepository(isGranted = true),
        )

        testSubject.event(summarizeClick())

        assertThat(testSubject.state.value.boleto).isEqualTo(boleto)
        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
        assertThat(testSubject.state.value.isAvailable).isFalse()
        assertThat(testSubject.state.value.warning).isEqualTo(Warning.NotConfigured)
    }

    @Test
    fun `should ask for consent before summarizing`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta("resumo"), AiTextResult.Completed)
        val consentRepository = FakeAiConsentRepository(isGranted = false)
        val testSubject = createTestSubject(consentRepository = consentRepository)

        testSubject.event(summarizeClick())

        assertThat(testSubject.state.value.isConsentDialogVisible).isTrue()
        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())

        testSubject.event(Event.OnConsentAccept)

        assertThat(consentRepository.grantedAccountIds).isEqualTo(mutableSetOf<String>().apply { add(ACCOUNT_ID) })
        assertThat(textGenerator.requests).hasSize(1)
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Done)
    }

    @Test
    fun `should not call the AI when the monthly limit was reached`() = runTest {
        val settings = AiSettings(isEnabled = true, apiKey = "key", monthlyLimitUsd = 5.0)
        usageRepository.nextTotals = AiUsageTotals(totalUsd = 5.0, byPurpose = emptyList(), byDay = emptyList())
        val testSubject = createTestSubject(
            settings = settings,
            consentRepository = FakeAiConsentRepository(isGranted = true),
        )

        testSubject.event(summarizeClick())

        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
        assertThat(testSubject.state.value.warning).isEqualTo(Warning.MonthlyLimitReached)
        assertThat(testSubject.state.value.boleto).isEqualTo(boleto)
    }

    @Test
    fun `should fail when the content cannot be read`() = runTest {
        val testSubject = createTestSubject(
            consentRepository = FakeAiConsentRepository(isGranted = true),
        )

        testSubject.event(summarizeClick(content = null))

        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.Unknown))
        assertThat(testSubject.state.value.warning).isEqualTo(Warning.Failed)
    }

    @Test
    fun `should turn an unexpected failure into unknown`() = runTest {
        extractor.error = IllegalStateException("boom")
        val testSubject = createTestSubject(
            consentRepository = FakeAiConsentRepository(isGranted = true),
        )

        testSubject.event(summarizeClick())

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Failed(AiError.Unknown))
        assertThat(testSubject.state.value.errorDetail).isEqualTo("IllegalStateException")
        assertThat(textGenerator.requests).isEqualTo(emptyList<AiTextRequest>())
    }

    @Test
    fun `should clear the card on close`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta("resumo"), AiTextResult.Completed)
        val testSubject = createTestSubject(consentRepository = FakeAiConsentRepository(isGranted = true))
        testSubject.event(summarizeClick())

        testSubject.event(Event.OnClose)

        assertThat(testSubject.state.value.phase).isEqualTo(Phase.Idle)
        assertThat(testSubject.state.value.summary).isEqualTo("")
        assertThat(testSubject.state.value.boleto).isNull()
    }

    private fun summarizeClick(content: ByteArray? = byteArrayOf(1)) = Event.OnSummarizeClick(
        accountId = ACCOUNT_ID,
        fileName = "boleto.pdf",
        mimeType = "application/pdf",
        contentProvider = { content },
    )

    private fun createTestSubject(
        availability: FakeAiFeatureAvailability = FakeAiFeatureAvailability(isAvailable = true),
        settings: AiSettings = AiSettings(isEnabled = true, apiKey = "key"),
        consentRepository: FakeAiConsentRepository,
    ): AiAttachmentContract.ViewModel {
        return AiAttachmentViewModel(
            availability = availability,
            settingsRepository = FakeAiSettingsRepository(settings),
            consentRepository = consentRepository,
            usageRepository = usageRepository,
            textGenerator = textGenerator,
            textExtractor = extractor,
            boletoParser = { _, _ -> boleto },
            backgroundDispatcher = dispatcher,
            clock = { NOW },
            zoneId = { ZoneId.of("UTC") },
        )
    }

    private companion object {
        const val ACCOUNT_ID = "account"
        const val NOW = 1_767_225_600_000L
    }
}

private class FakeAiTextGenerator : AiTextGenerator {
    var results: List<AiTextResult> = listOf(AiTextResult.Completed)
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}

private class FakeAiUsageRepository : AiUsageRepository {
    var nextTotals: AiUsageTotals = AiUsageTotals(totalUsd = 0.0, byPurpose = emptyList(), byDay = emptyList())

    override suspend fun record(entry: AiUsageEntry) = Unit

    override suspend fun totals(nowMillis: Long, zoneId: ZoneId): AiUsageTotals = nextTotals

    override suspend fun clear() = Unit

    override suspend fun warnedMonth(): String? = null

    override suspend fun markWarnedMonth(month: String) = Unit
}

private class FakeAttachmentTextExtractor : AttachmentTextExtractor {
    var result: ExtractionResult = ExtractionResult.Success(
        ExtractedAttachmentText(text = "texto extraído", isTruncated = false),
    )
    var error: RuntimeException? = null
    val calls = mutableListOf<ByteArray>()

    override suspend fun extract(displayName: String?, mimeType: String?, bytes: ByteArray): ExtractionResult {
        calls.add(bytes)
        error?.let { throw it }
        return result
    }
}

private class FakeAiConsentRepository(isGranted: Boolean) : AiConsentRepository {
    val grantedAccountIds = mutableSetOf<String>().apply { if (isGranted) add("account") }

    override suspend fun hasConsent(accountId: String): Boolean = accountId in grantedAccountIds

    override suspend fun grantConsent(accountId: String) {
        grantedAccountIds.add(accountId)
    }
}
