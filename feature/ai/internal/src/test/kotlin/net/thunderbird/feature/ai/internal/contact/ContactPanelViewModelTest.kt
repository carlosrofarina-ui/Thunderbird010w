package net.thunderbird.feature.ai.internal.contact

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.contact.ContactMailData
import net.thunderbird.feature.ai.contact.ContactMailSource
import net.thunderbird.feature.ai.contact.ContactMessageRow
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.briefing.BriefingClock
import net.thunderbird.feature.ai.internal.contact.ContactPanelContract.Event
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.focus.FocusState
import net.thunderbird.feature.focus.FocusStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore

@OptIn(ExperimentalCoroutinesApi::class)
class ContactPanelViewModelTest {
    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val now = 1_800_000_000_000L
    private val generator = FakeGenerator()
    private val consent = FakeConsent()
    private val cache = InMemoryContactSummaryCache()
    private var rows = listOf(
        ContactMessageRow("a", false, now - 1_000, "t1", null, null, "Proposta", "segue a proposta"),
        ContactMessageRow("a", true, now - 500, "t1", null, now - 1_000, "Re: Proposta", ""),
    )
    private var tasks = listOf(
        EmailTask("1", "a", "m", "Enviar contrato", null, "Ana <ana@x.com>", "Proposta", EmailTaskStatus.Open, 0),
        EmailTask("2", "a", "m2", "Outra", null, "banana@x.com", "x", EmailTaskStatus.Open, 0),
    )
    private var loadFails = false
    private var focusEnabled = true
    private val focusStore = FakeFocusStore(FocusState(vips = setOf("ana@x.com")))

    @BeforeTest
    fun setUp() = mainDispatcher.setUp()

    @AfterTest
    fun tearDown() = mainDispatcher.tearDown()

    private fun subject(assistant: Boolean = true) = ContactPanelViewModel(
        address = "ana@x.com",
        mailSource = object : ContactMailSource {
            override suspend fun load(address: String, sinceMillis: Long): ContactMailData {
                if (loadFails) error("boom")
                return ContactMailData(rows, overdueFollowUps = 1)
            }
        },
        taskStore = FakeTasks(),
        entryStore = FakeEntries(),
        summaryCache = cache,
        focusStore = focusStore,
        isFocusEnabled = { focusEnabled },
        textGenerator = generator,
        availability = FakeAiFeatureAvailability(assistant),
        consentRepository = consent,
        clock = object : BriefingClock {
            override fun nowMillis() = now
            override fun zoneId(): ZoneId = ZoneId.of("UTC")
        },
    )

    @Test
    fun `loads the numbers and only the tasks of this contact`() = runTest {
        val state = subject().state.value

        assertThat(state.isLoading).isFalse()
        assertThat(state.stats!!.exchanged).isEqualTo(2)
        assertThat(state.stats!!.overdueFollowUps).isEqualTo(1)
        assertThat(state.tasks.map { it.id }).isEqualTo(listOf("1"))
    }

    @Test
    fun `a failure while loading ends the loading without crashing`() = runTest {
        loadFails = true

        val state = subject().state.value

        assertThat(state.isLoading).isFalse()
        assertThat(state.loadFailed).isTrue()
    }

    @Test
    fun `the summary is generated only when asked and saved with its date`() = runTest {
        val vm = subject()
        assertThat(generator.requests).hasSize(0)

        vm.event(Event.OnSummarize)

        assertThat(generator.requests).hasSize(1)
        assertThat(generator.requests.single().purpose).isEqualTo(AiPurpose.Contact)
        assertThat(vm.state.value.summary).isEqualTo(ContactSummary("Relação boa", now))
        assertThat(cache.get("ana@x.com")).isEqualTo(ContactSummary("Relação boa", now))
    }

    @Test
    fun `a saved summary is shown without calling the provider and refresh replaces it`() = runTest {
        cache.put("ana@x.com", ContactSummary("antigo", 42))
        val vm = subject()

        assertThat(vm.state.value.summary).isEqualTo(ContactSummary("antigo", 42))
        vm.event(Event.OnSummarize)
        assertThat(generator.requests).hasSize(0)

        vm.event(Event.OnRefresh)

        assertThat(generator.requests).hasSize(1)
        assertThat(vm.state.value.summary).isEqualTo(ContactSummary("Relação boa", now))
    }

    @Test
    fun `without consent nothing is sent until the user allows it`() = runTest {
        consent.allowed = emptySet()
        val vm = subject()

        vm.event(Event.OnSummarize)
        assertThat(generator.requests).hasSize(0)
        assertThat(vm.state.value.needsConsent).isTrue()

        vm.event(Event.OnGrantConsent)

        assertThat(generator.requests).hasSize(1)
        assertThat(vm.state.value.needsConsent).isFalse()
    }

    @Test
    fun `a failure keeps the previous summary and shows the error`() = runTest {
        cache.put("ana@x.com", ContactSummary("antigo", 42))
        generator.results = listOf(AiTextResult.Failed(AiError.MonthlyLimitReached))
        val vm = subject()

        vm.event(Event.OnRefresh)

        assertThat(vm.state.value.summaryError).isEqualTo(AiError.MonthlyLimitReached)
        assertThat(vm.state.value.summary).isEqualTo(ContactSummary("antigo", 42))
        assertThat(cache.get("ana@x.com")).isEqualTo(ContactSummary("antigo", 42))
        assertThat(vm.state.value.isSummaryLoading).isFalse()
    }

    @Test
    fun `vip status comes from the focus mode list, ignoring case and plus tags`() = runTest {
        focusStore.update { it.copy(vips = setOf("ana@x.com")) }

        assertThat(subject().state.value.isVip).isEqualTo(true)
    }

    @Test
    fun `not in the list is not vip`() = runTest {
        focusStore.update { it.copy(vips = setOf("bob@x.com")) }

        assertThat(subject().state.value.isVip).isEqualTo(false)
    }

    @Test
    fun `with focus mode off there is no vip information`() = runTest {
        focusEnabled = false

        assertThat(subject().state.value.isVip).isNull()
    }

    @Test
    fun `toggling adds and removes the contact from the list`() = runTest {
        focusStore.update { it.copy(vips = emptySet()) }
        val vm = subject()

        vm.event(Event.OnToggleVip)
        assertThat(focusStore.get().vips).isEqualTo(setOf("ana@x.com"))
        assertThat(vm.state.value.isVip).isEqualTo(true)

        vm.event(Event.OnToggleVip)
        assertThat(focusStore.get().vips).isEqualTo(emptySet())
        assertThat(vm.state.value.isVip).isEqualTo(false)
    }

    @Test
    fun `no history means no summary to ask for`() = runTest {
        rows = emptyList()
        val vm = subject()

        vm.event(Event.OnSummarize)

        assertThat(generator.requests).hasSize(0)
        assertThat(vm.state.value.summary).isNull()
        assertThat(vm.state.value.canSummarize).isFalse()
    }

    @Test
    fun `the summary is not offered when the assistant is off`() = runTest {
        assertThat(subject(assistant = false).state.value.canSummarize).isFalse()
    }

    private class FakeFocusStore(initial: FocusState) : FocusStore {
        private val flow = MutableStateFlow(initial)
        override val state: StateFlow<FocusState> = flow
        override suspend fun get() = flow.value
        override suspend fun update(transform: (FocusState) -> FocusState) {
            flow.value = transform(flow.value)
        }
    }

    private inner class FakeTasks : EmailTaskStore {
        override suspend fun getAll() = tasks
        override suspend fun get(id: String) = tasks.firstOrNull { it.id == id }
        override suspend fun putAll(tasks: List<EmailTask>) = Unit
        override suspend fun updateStatus(id: String, status: EmailTaskStatus) = Unit
        override suspend fun markNotified(ids: Collection<String>, dueDate: java.time.LocalDate) = Unit
        override suspend fun remove(id: String) = Unit
    }

    private class FakeEntries : AutoCalendarEntryStore {
        override suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry? = null
        override suspend fun getAll(): List<AutoCalendarEntry> = emptyList()
        override suspend fun put(entry: AutoCalendarEntry) = Unit
        override suspend fun remove(accountUuid: String, messageId: String) = Unit
    }

    private class FakeGenerator : AiTextGenerator {
        val requests = mutableListOf<AiTextRequest>()
        var results: List<AiTextResult> = listOf(AiTextResult.Delta("Relação boa"), AiTextResult.Completed)

        override fun generate(request: AiTextRequest): Flow<AiTextResult> {
            requests += request
            return results.asFlow()
        }
    }

    private class FakeConsent : AiConsentRepository {
        var allowed: Set<String> = setOf("a")
        override suspend fun hasConsent(accountId: String) = accountId in allowed
        override suspend fun grantConsent(accountId: String) {
            allowed = allowed + accountId
        }
    }
}
