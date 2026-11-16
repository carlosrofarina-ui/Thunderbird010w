package net.thunderbird.feature.ai.internal.calendar

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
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
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Effect
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Event
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Notice
import net.thunderbird.feature.ai.internal.compose.LocalDateTimeProvider
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

@OptIn(ExperimentalCoroutinesApi::class)
class AiCalendarViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val mainDispatcher = MainDispatcherHelper(dispatcher)
    private val generator = CalendarTextGenerator()
    private val consent = CalendarConsentRepository()
    private val click = Event.OnAddToCalendarClick(
        accountId = "account-1",
        subject = "Retirada das escoras",
        textProvider = { "As retiradas estão programadas para o dia 17." },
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
    fun `should open the calendar with the event found`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(click)

            val effect = awaitItem()
            assertThat(effect).isInstanceOf(Effect.OpenCalendar::class)
            effect as Effect.OpenCalendar
            assertThat(effect.event.title).isEqualTo("Retirada das escoras")
            assertThat(effect.event.start).isEqualTo(LocalDateTime.of(2026, 11, 17, 9, 0))
            assertThat(effect.description).isEqualTo("Retirada das escoras")
        }
    }

    @Test
    fun `should send today's date so relative dates can be resolved`() = runTest {
        consent.grantConsent("account-1")
        val testSubject = createTestSubject()

        testSubject.event(click)

        assertThat(generator.requests).hasSize(1)
        assertThat(generator.requests.single().instruction.contains("2026-11-16")).isTrue()
    }

    @Test
    fun `should ask for consent before sending the message`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(click)

        assertThat(testSubject.state.value.isConsentDialogVisible).isTrue()
        assertThat(generator.requests).hasSize(0)

        testSubject.event(Event.OnConsentAccept)

        assertThat(generator.requests).hasSize(1)
    }

    @Test
    fun `should tell the user when no date was found`() = runTest {
        consent.grantConsent("account-1")
        generator.answer = """{"found": false}"""
        val testSubject = createTestSubject()

        testSubject.event(click)

        assertThat(testSubject.state.value.notice).isEqualTo(Notice.NotFound)
    }

    @Test
    fun `should show provider errors`() = runTest {
        consent.grantConsent("account-1")
        generator.failure = AiError.RateLimited
        val testSubject = createTestSubject()

        testSubject.event(click)

        assertThat(testSubject.state.value.notice).isEqualTo(Notice.Failed(AiError.RateLimited))
    }

    private fun createTestSubject() = AiCalendarViewModel(
        availability = FakeAiFeatureAvailability(true),
        settingsRepository = FakeAiSettingsRepository(AiSettings(isEnabled = true, apiKey = "key")),
        consentRepository = consent,
        textGenerator = generator,
        localDateTimeProvider = LocalDateTimeProvider { LocalDateTime.of(2026, 11, 16, 10, 0) },
        backgroundDispatcher = dispatcher,
    )
}

private class CalendarTextGenerator : AiTextGenerator {
    var answer = """{"found": true, "title": "Retirada das escoras", "start": "2026-11-17T09:00"}"""
    var failure: AiError? = null
    val requests = mutableListOf<AiTextRequest>()

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        val error = failure
        return if (error != null) {
            listOf<AiTextResult>(AiTextResult.Failed(error)).asFlow()
        } else {
            listOf(AiTextResult.Delta(answer), AiTextResult.Completed).asFlow()
        }
    }
}

private class CalendarConsentRepository : AiConsentRepository {
    private val accountIds = mutableSetOf<String>()

    override suspend fun hasConsent(accountId: String): Boolean = accountId in accountIds

    override suspend fun grantConsent(accountId: String) {
        accountIds.add(accountId)
    }
}
