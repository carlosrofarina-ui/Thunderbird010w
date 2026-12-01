package net.thunderbird.feature.ai.internal.copilot

import android.content.Context
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import java.time.LocalDate
import java.time.LocalTime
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
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.briefing.BriefingClock
import net.thunderbird.feature.ai.internal.briefing.BriefingContent
import net.thunderbird.feature.ai.internal.copilot.CopilotAskContract.Effect
import net.thunderbird.feature.ai.internal.copilot.CopilotAskContract.Event
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.internal.voice.VoiceCommand
import net.thunderbird.feature.ai.internal.voice.VoiceCommandExecutor
import net.thunderbird.feature.ai.internal.voice.VoiceTextProvider
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

@OptIn(ExperimentalCoroutinesApi::class)
internal class CopilotAskVoiceTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val textGenerator = FakeVoiceTextGenerator()
    private val taskStore = FakeTaskStore()
    private val voiceTextProvider = FakeVoiceTextProvider()

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `a spoken question fills the question field and does not run`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(Event.OnTranscript("qual o resumo do e-mail da Ana?"))

        assertThat(testSubject.state.value.question).isEqualTo("qual o resumo do e-mail da Ana?")
        assertThat(testSubject.state.value.pendingCommand).isNull()
        assertThat(textGenerator.requests).isEmpty()
    }

    @Test
    fun `an action waits for the confirmation`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(Event.OnTranscript("crie uma tarefa comprar pão"))

        assertThat(testSubject.state.value.pendingCommand).isEqualTo(VoiceCommand.CreateTask("comprar pão"))
        assertThat(taskStore.tasks).isEmpty()

        testSubject.event(Event.OnCommandCancel)

        assertThat(testSubject.state.value.pendingCommand).isNull()
        assertThat(taskStore.tasks).isEmpty()
    }

    @Test
    fun `confirming creates the task without an email`() = runTest {
        val testSubject = createTestSubject()
        testSubject.event(Event.OnTranscript("crie uma tarefa comprar pão"))

        testSubject.effect.test {
            testSubject.event(Event.OnCommandConfirm)

            assertThat((awaitItem() as Effect.Speak).text).isEqualTo("task:comprar pão")
        }

        assertThat(taskStore.tasks).hasSize(1)
        val task = taskStore.tasks.first()
        assertThat(task.description).isEqualTo("comprar pão")
        assertThat(task.messageId).isEmpty()
        assertThat(task.status).isEqualTo(EmailTaskStatus.Open)
    }

    @Test
    fun `reads the important mail aloud`() = runTest {
        val testSubject = createTestSubject(
            mailbox = FakeVoiceMailbox(important = listOf(message("Ana"), message("Bruno"))),
        )
        testSubject.event(Event.OnTranscript("leia meus e-mails importantes"))

        testSubject.effect.test {
            testSubject.event(Event.OnCommandConfirm)

            assertThat((awaitItem() as Effect.Speak).text).isEqualTo("important:2")
        }
        assertThat(testSubject.state.value.answer).isEqualTo("important:2")
    }

    @Test
    fun `tells the agenda of today`() = runTest {
        val testSubject = createTestSubject(
            entryStore = FakeEntryStore(entries = listOf(meeting("Ana"))),
        )
        testSubject.event(Event.OnTranscript("o que tenho hoje"))

        testSubject.effect.test {
            testSubject.event(Event.OnCommandConfirm)

            assertThat((awaitItem() as Effect.Speak).text).isEqualTo("today:1")
        }
    }

    @Test
    fun `a dictated reply uses the voice purpose and opens the composer`() = runTest {
        textGenerator.results = listOf(AiTextResult.Delta("Confirmo amanhã."), AiTextResult.Completed)
        val testSubject = createTestSubject()
        testSubject.event(Event.OnTranscript("responda que confirmo amanhã às 10"))

        testSubject.effect.test {
            testSubject.event(Event.OnCommandConfirm)

            assertThat((awaitItem() as Effect.OpenComposer).text).isEqualTo("Confirmo amanhã.")
        }
        assertThat(textGenerator.requests).hasSize(1)
        assertThat(textGenerator.requests.first().purpose).isEqualTo(AiPurpose.Voice)
        assertThat(textGenerator.requests.first().content).isEqualTo("confirmo amanhã às 10")
    }

    @Test
    fun `a dictated reply falls back to the dictated text when the AI fails`() = runTest {
        textGenerator.results = listOf(AiTextResult.Failed(AiError.Network))
        val testSubject = createTestSubject()
        testSubject.event(Event.OnTranscript("responda que confirmo amanhã às 10"))

        testSubject.effect.test {
            testSubject.event(Event.OnCommandConfirm)

            assertThat((awaitItem() as Effect.OpenComposer).text).isEqualTo("confirmo amanhã às 10")
        }
        assertThat(testSubject.state.value.isExecutingCommand).isFalse()
    }

    private fun createTestSubject(
        mailbox: CopilotMailbox = FakeVoiceMailbox(),
        entryStore: AutoCalendarEntryStore = FakeEntryStore(),
    ) = CopilotAskViewModel(
        availability = FakeAiFeatureAvailability(isAvailable = true),
        settingsRepository = FakeAiSettingsRepository(COMPLETE_SETTINGS),
        consentRepository = FakeConsentRepository(),
        textGenerator = textGenerator,
        mailbox = mailbox,
        voiceCommandExecutor = VoiceCommandExecutor(
            mailbox = mailbox,
            entryStore = entryStore,
            followUpStore = FakeReminderStore(),
            taskStore = taskStore,
            clock = FixedClock,
            voiceTextProvider = voiceTextProvider,
            textGenerator = textGenerator,
        ),
    )

    private fun message(sender: String) = CopilotMessage(
        key = sender,
        accountName = "account",
        sender = sender,
        subject = "Subject",
        preview = "",
        dateMillis = 0,
    )

    private fun meeting(issuer: String) = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "account",
            messageId = "message",
            category = AutoCalendarCategory.Meetings,
            dueDate = LocalDate.of(2026, 12, 1),
            amountCents = null,
            issuer = issuer,
            meeting = net.thunderbird.feature.mail.message.autocalendar.MeetingDetails(
                startTime = LocalTime.of(9, 30),
            ),
        ),
        status = AutoCalendarEntryStatus.Added,
        updatedAtMillis = 0,
    )

    private class FakeVoiceTextGenerator : AiTextGenerator {
        var results: List<AiTextResult> = listOf(AiTextResult.Completed)
        val requests = mutableListOf<AiTextRequest>()

        override fun generate(request: AiTextRequest): Flow<AiTextResult> {
            requests.add(request)
            return results.asFlow()
        }
    }

    private class FakeVoiceMailbox(
        private val important: List<CopilotMessage> = emptyList(),
    ) : CopilotMailbox {
        override suspend fun findImportantUnread(limit: Int): List<CopilotMessage> = important.take(limit)

        override suspend fun findLatestUnread(limit: Int): List<CopilotMessage> = emptyList()

        override suspend fun loadMessageText(key: String): String? = null

        override suspend fun findPendingReplies(limit: Int): List<CopilotMessage> = emptyList()

        override suspend fun findNewsletterSenders(limit: Int): List<CopilotNewsletterSender> = emptyList()

        override suspend fun findReadReceipts(limit: Int): List<CopilotMessage> = emptyList()

        override suspend fun findRecentMessages(limit: Int): List<CopilotMessage> = emptyList()

        override suspend fun unsubscribe(context: Context, key: String): Boolean = false

        override fun openMessage(context: Context, key: String) = Unit

        override fun reply(context: Context, key: String) = Unit

        override fun compose(context: Context, text: String) = Unit
    }

    private class FakeEntryStore(
        private val entries: List<AutoCalendarEntry> = emptyList(),
    ) : AutoCalendarEntryStore {
        override suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry? = null

        override suspend fun getAll(): List<AutoCalendarEntry> = entries

        override suspend fun put(entry: AutoCalendarEntry) = Unit

        override suspend fun remove(accountUuid: String, messageId: String) = Unit
    }

    private class FakeReminderStore : FollowUpReminderStore {
        override fun add(reminder: FollowUpReminder) = Unit

        override fun get(key: String): FollowUpReminder? = null

        override fun getAll(): List<FollowUpReminder> = emptyList()

        override fun remove(key: String) = Unit
    }

    private class FakeTaskStore : EmailTaskStore {
        val tasks = mutableListOf<EmailTask>()

        override suspend fun getAll(): List<EmailTask> = tasks

        override suspend fun get(id: String): EmailTask? = tasks.firstOrNull { it.id == id }

        override suspend fun putAll(tasks: List<EmailTask>) {
            this.tasks.addAll(tasks)
        }

        override suspend fun updateStatus(id: String, status: EmailTaskStatus) = Unit

        override suspend fun markNotified(ids: Collection<String>, dueDate: LocalDate) = Unit

        override suspend fun remove(id: String) = Unit
    }

    private class FakeConsentRepository : AiConsentRepository {
        override suspend fun hasConsent(accountId: String): Boolean = true

        override suspend fun grantConsent(accountId: String) = Unit
    }

    private class FakeVoiceTextProvider : VoiceTextProvider {
        override fun importantMailSummary(messages: List<CopilotMessage>): String = "important:${messages.size}"

        override fun todaySummary(content: BriefingContent): String = "today:${content.meetings.size}"

        override fun taskCreated(description: String): String = "task:$description"

        override fun replyReady(): String = "reply-ready"

        override fun failed(): String = "failed"
    }

    private object FixedClock : BriefingClock {
        override fun nowMillis(): Long = 1_764_547_200_000L

        override fun zoneId(): ZoneId = ZoneId.of("UTC")
    }

    private companion object {
        val COMPLETE_SETTINGS = AiSettings(
            isEnabled = true,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "model",
            apiKey = "key",
        )
    }
}
