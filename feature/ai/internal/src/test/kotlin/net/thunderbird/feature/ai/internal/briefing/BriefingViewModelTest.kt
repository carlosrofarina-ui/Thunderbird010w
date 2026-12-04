package net.thunderbird.feature.ai.internal.briefing

import android.content.Context
import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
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
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.copilot.CopilotNewsletterSender
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.briefing.BriefingContract.Event
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

@OptIn(ExperimentalCoroutinesApi::class)
class BriefingViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val now = Instant.parse("2026-12-01T12:00:00Z")
    private val today = LocalDate.of(2026, 12, 1)

    private val entryStore = FakeBriefingEntryStore(listOf(meeting()))
    private val mailbox = FakeBriefingMailbox()
    private val followUpStore = FakeBriefingFollowUpStore(listOf(reminder()))
    private val taskStore = FakeBriefingTaskStore(listOf(task()))
    private val textGenerator = FakeBriefingTextGenerator()
    private val consent = FakeBriefingConsent()

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should load the data and ask for the summary`() = runTest {
        val testSubject = createTestSubject()

        val state = testSubject.state.value

        assertThat(state.isLoading).isFalse()
        assertThat(state.content.meetings).hasSize(1)
        assertThat(state.content.importantUnread).hasSize(1)
        assertThat(state.content.overdueFollowUps).hasSize(1)
        assertThat(state.content.tasks).hasSize(1)
        assertThat(state.summary).isEqualTo("Resumo curto")
        assertThat(state.isSummaryLoading).isFalse()
        assertThat(textGenerator.requests).hasSize(1)
    }

    @Test
    fun `should not ask for the summary when the assistant is unavailable`() = runTest {
        val testSubject = createTestSubject(availability = FakeAiFeatureAvailability(false))

        assertThat(testSubject.state.value.content.meetings).hasSize(1)
        assertThat(testSubject.state.value.summary).isEqualTo("")
        assertThat(textGenerator.requests).hasSize(0)
    }

    @Test
    fun `should not ask for the summary when there is nothing to show`() = runTest {
        entryStore.entries = emptyList()
        followUpStore.reminders = emptyList()
        taskStore.tasks = emptyList()
        mailbox.messages = emptyList()

        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.content.isEmpty).isTrue()
        assertThat(textGenerator.requests).hasSize(0)
    }

    @Test
    fun `should keep the briefing without a summary when the AI fails`() = runTest {
        textGenerator.results = listOf(AiTextResult.Failed(AiError.Network))

        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.content.meetings).hasSize(1)
        assertThat(testSubject.state.value.summaryFailed).isTrue()
        assertThat(testSubject.state.value.summary).isEqualTo("")
        assertThat(testSubject.state.value.isSummaryLoading).isFalse()
    }

    @Test
    fun `should not send anything when no account has consent but still show the briefing`() = runTest {
        consent.allowed = emptySet()

        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.content.meetings).hasSize(1)
        assertThat(testSubject.state.value.content.tasks).hasSize(1)
        assertThat(testSubject.state.value.summary).isEqualTo("")
        assertThat(testSubject.state.value.isSummaryLoading).isFalse()
        assertThat(textGenerator.requests).hasSize(0)
    }

    @Test
    fun `should send only the items of accounts with consent`() = runTest {
        followUpStore.reminders = listOf(
            reminder(),
            reminder().copy(key = "other", accountId = "other", subject = "Segredo"),
        )
        consent.allowed = setOf("account")

        createTestSubject()

        assertThat(textGenerator.requests).hasSize(1)
        val sent = textGenerator.requests.single().content.orEmpty()
        assertThat(sent.contains("Proposta")).isTrue()
        assertThat(sent.contains("Segredo")).isFalse()
    }

    @Test
    fun `should ask for the summary again on retry`() = runTest {
        textGenerator.results = listOf(AiTextResult.Failed(AiError.Network))
        val testSubject = createTestSubject()

        testSubject.event(Event.OnRetrySummary)

        assertThat(textGenerator.requests).hasSize(2)
    }

    private fun createTestSubject(
        availability: FakeAiFeatureAvailability = FakeAiFeatureAvailability(true),
    ) = BriefingViewModel(
        entryStore = entryStore,
        mailbox = mailbox,
        followUpStore = followUpStore,
        taskStore = taskStore,
        textGenerator = textGenerator,
        availability = availability,
        consentRepository = consent,
        clock = FakeBriefingClock(nowMillis = now.toEpochMilli(), zoneId = ZoneOffset.UTC),
    )

    private fun meeting(): AutoCalendarEntry = AutoCalendarEntry(
        candidate = AutoCalendarCandidate(
            accountUuid = "account",
            messageId = "account|folder|1|meeting",
            category = AutoCalendarCategory.Meetings,
            dueDate = today,
            amountCents = null,
            issuer = "Reunião",
            meeting = MeetingDetails(startTime = LocalTime.of(9, 0)),
        ),
        status = AutoCalendarEntryStatus.Suggested,
        updatedAtMillis = 0,
    )

    private fun reminder(): FollowUpReminder = FollowUpReminder(
        key = "follow-up",
        accountId = "account",
        messageIdHeader = "header",
        subject = "Proposta",
        dueMillis = now.toEpochMilli() - 60_000,
    )

    private fun task(): EmailTask = EmailTask(
        id = "task",
        accountUuid = "account",
        messageId = "account|folder|1",
        description = "Enviar contrato",
        dueDate = today,
        sender = "Ana",
        subject = "Assunto",
        status = EmailTaskStatus.Open,
        createdAtMillis = 0,
    )
}

private class FakeBriefingConsent : AiConsentRepository {
    /** `null` means every account has consent. */
    var allowed: Set<String>? = null

    override suspend fun hasConsent(accountId: String): Boolean = allowed?.contains(accountId) ?: true

    override suspend fun grantConsent(accountId: String) = Unit
}

private class FakeBriefingClock(
    private val nowMillis: Long,
    private val zoneId: java.time.ZoneId,
) : BriefingClock {
    override fun nowMillis(): Long = nowMillis

    override fun zoneId(): java.time.ZoneId = zoneId
}

private class FakeBriefingEntryStore(
    var entries: List<AutoCalendarEntry>,
) : AutoCalendarEntryStore {
    override suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry? =
        entries.firstOrNull {
            it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId
        }

    override suspend fun getAll(): List<AutoCalendarEntry> = entries

    override suspend fun put(entry: AutoCalendarEntry) {
        entries = entries.filterNot { it.candidate.messageId == entry.candidate.messageId } + entry
    }

    override suspend fun remove(accountUuid: String, messageId: String) {
        entries = entries.filterNot {
            it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId
        }
    }
}

private class FakeBriefingMailbox(
    var messages: List<CopilotMessage> = listOf(
        CopilotMessage("key", "Work", "Ana", "Orçamento", "preview", 1_000),
    ),
) : CopilotMailbox {
    override suspend fun findImportantUnread(limit: Int): List<CopilotMessage> = messages.take(limit)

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

private class FakeBriefingFollowUpStore(
    var reminders: List<FollowUpReminder>,
) : FollowUpReminderStore {
    override fun add(reminder: FollowUpReminder) {
        reminders = reminders + reminder
    }

    override fun get(key: String): FollowUpReminder? = reminders.firstOrNull { it.key == key }

    override fun getAll(): List<FollowUpReminder> = reminders

    override fun remove(key: String) {
        reminders = reminders.filterNot { it.key == key }
    }
}

private class FakeBriefingTaskStore(
    var tasks: List<EmailTask>,
) : EmailTaskStore {
    override suspend fun getAll(): List<EmailTask> = tasks

    override suspend fun get(id: String): EmailTask? = tasks.firstOrNull { it.id == id }

    override suspend fun putAll(tasks: List<EmailTask>) {
        this.tasks = tasks
    }

    override suspend fun updateStatus(id: String, status: EmailTaskStatus) {
        tasks = tasks.map { if (it.id == id) it.copy(status = status) else it }
    }

    override suspend fun markNotified(ids: Collection<String>, dueDate: LocalDate) = Unit

    override suspend fun remove(id: String) {
        tasks = tasks.filterNot { it.id == id }
    }
}

private class FakeBriefingTextGenerator : AiTextGenerator {
    val requests = mutableListOf<AiTextRequest>()
    var results: List<AiTextResult> = listOf(
        AiTextResult.Delta("Resumo"),
        AiTextResult.Delta(" curto"),
        AiTextResult.Completed,
    )

    override fun generate(request: AiTextRequest): Flow<AiTextResult> {
        requests.add(request)
        return results.asFlow()
    }
}
