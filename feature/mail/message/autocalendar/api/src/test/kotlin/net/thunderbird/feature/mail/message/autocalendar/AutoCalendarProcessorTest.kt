package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AutoCalendarProcessorTest {

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-30T12:00:00Z")
    private val nowMillis = now.toEpochMilli()

    private val scanStore = FakeScanStore()
    private val entryStore = FakeEntryStore()
    private val writer = FakeWriter()
    private val settingsRepo = FakeSettingsRepo(AutoCalendarSettings(mode = AutoCalendarMode.Ask, calendarId = 1L))
    private val source = FakeSource()
    private val extractor = FakeExtractor()
    private val notifier = FakeNotifier()
    private val testSubject = AutoCalendarProcessor(
        scanStore,
        entryStore,
        source,
        extractor,
        AutoCalendarEntryActions(entryStore, writer, settingsRepo),
        notifier,
    )

    private fun bill(due: String = "2026-12-10", amount: Long? = 10_000, confidence: Double = 0.95) = ExtractedBill(
        category = AutoCalendarCategory.BillsAndInvoices,
        issuer = "Enel",
        amountCents = amount,
        dueDate = LocalDate.parse(due),
        paymentCode = "123",
        confidence = confidence,
    )

    private suspend fun pending(id: String, date: Long = nowMillis - 1000) {
        scanStore.addPending(PendingBillMessage("acc", id, date, BillPrefilterReason.Keywords, nowMillis - 1000))
        source.loads[id] = BillMessageLoad.Loaded(BillMessage("Enel", "Fatura", id))
    }

    private suspend fun run() = testSubject.process(settingsRepo.current, now, zone)

    @Test
    fun `should suggest and notify in mode ask`() = runTest {
        pending("1")
        extractor.results["1"] = BillExtraction.Found(bill())

        val summary = run()

        assertThat(summary.suggested).isEqualTo(1)
        assertThat(entryStore.get("acc", "1")!!.status).isEqualTo(AutoCalendarEntryStatus.Suggested)
        assertThat(notifier.suggested).containsExactly("1")
        assertThat(writer.inserted).isEmpty()
        assertThat(scanStore.getPending()).isEmpty()
        assertThat(scanStore.getEvaluated().map { it.messageId }).containsExactly("1")
    }

    @Test
    fun `should suggest silently in mode suggest only`() = runTest {
        settingsRepo.set(AutoCalendarSettings(mode = AutoCalendarMode.SuggestOnly, calendarId = 1L))
        pending("1")
        extractor.results["1"] = BillExtraction.Found(bill())

        run()

        assertThat(notifier.suggested).isEmpty()
        assertThat(entryStore.get("acc", "1")).isNotNull()
    }

    @Test
    fun `should add to the calendar in mode auto and notify with undo`() = runTest {
        settingsRepo.set(AutoCalendarSettings(mode = AutoCalendarMode.Auto, calendarId = 1L))
        pending("1")
        extractor.results["1"] = BillExtraction.Found(bill())

        val summary = run()

        assertThat(summary.added).isEqualTo(1)
        assertThat(writer.inserted).containsExactly("Vence: Enel - R$ 100,00")
        val entry = entryStore.get("acc", "1")!!
        assertThat(entry.status).isEqualTo(AutoCalendarEntryStatus.Added)
        assertThat(entry.eventId).isEqualTo(100L)
        assertThat(notifier.added).containsExactly("1")
    }

    @Test
    fun `should only suggest in mode auto when confidence is low`() = runTest {
        settingsRepo.set(AutoCalendarSettings(mode = AutoCalendarMode.Auto, calendarId = 1L))
        pending("1")
        extractor.results["1"] = BillExtraction.Found(bill(confidence = 0.7))

        run()

        assertThat(writer.inserted).isEmpty()
        assertThat(notifier.suggested).containsExactly("1")
    }

    @Test
    fun `should discard the same bill found in another message`() = runTest {
        pending("1")
        pending("2")
        extractor.results["1"] = BillExtraction.Found(bill())
        extractor.results["2"] = BillExtraction.Found(bill())

        val summary = run()

        assertThat(summary.suggested).isEqualTo(1)
        assertThat(summary.discarded).isEqualTo(1)
        assertThat(notifier.suggested).containsExactly("1")
        assertThat(scanStore.getEvaluated().map { it.messageId }.toSet()).isEqualTo(setOf("1", "2"))
    }

    @Test
    fun `should discard what is not a bill and marks it evaluated`() = runTest {
        pending("1")
        extractor.results["1"] = BillExtraction.NotABill

        val summary = run()

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(scanStore.getPending()).isEmpty()
        assertThat(scanStore.getEvaluated().map { it.messageId }).containsExactly("1")
    }

    @Test
    fun `should never send protected messages to the extractor`() = runTest {
        pending("1")
        source.loads["1"] = BillMessageLoad.Protected

        run()

        assertThat(extractor.calls).isEmpty()
        assertThat(scanStore.getPending()).isEmpty()
    }

    @Test
    fun `should keep a message without consent pending`() = runTest {
        pending("1")
        extractor.results["1"] = BillExtraction.NoConsent

        run()

        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1")
    }

    @Test
    fun `should stop the run on provider failure and keep the rest pending`() = runTest {
        pending("1", date = 1L)
        pending("2", date = 2L)
        extractor.results["1"] = BillExtraction.Failed

        run()

        assertThat(extractor.calls).containsExactly("1")
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1", "2")
    }

    @Test
    fun `should respect the extraction limit per run`() = runTest {
        for (i in 1..5) {
            pending("$i", date = i.toLong())
            extractor.results["$i"] = BillExtraction.NotABill
        }

        testSubject.process(settingsRepo.current, now, zone, maxExtractions = 2)

        assertThat(extractor.calls).containsExactly("1", "2")
    }

    @Test
    fun `should keep the bill pending and mark the entry failed when writing fails`() = runTest {
        settingsRepo.set(AutoCalendarSettings(mode = AutoCalendarMode.Auto, calendarId = 1L))
        writer.result = CalendarWriteResult.PermissionDenied
        pending("1")
        extractor.results["1"] = BillExtraction.Found(bill())

        run()

        assertThat(entryStore.get("acc", "1")!!.status).isEqualTo(AutoCalendarEntryStatus.Failed)
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1")
        assertThat(notifier.added).isEmpty()
    }

    private class FakeSource : BillMessageSource {
        val loads = mutableMapOf<String, BillMessageLoad>()
        override suspend fun load(accountUuid: String, messageId: String) =
            loads[messageId] ?: BillMessageLoad.Unavailable
    }

    private class FakeExtractor : BillExtractor {
        val results = mutableMapOf<String, BillExtraction>()
        val calls = mutableListOf<String>()

        // The text of the message is its id, see pending().
        override suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): BillExtraction {
            calls += message.text
            return results[message.text] ?: BillExtraction.NotABill
        }
    }

    private class FakeNotifier : AutoCalendarNotifier {
        val suggested = mutableListOf<String>()
        val added = mutableListOf<String>()
        override fun notifySuggestion(entry: AutoCalendarEntry) {
            suggested += entry.candidate.messageId
        }

        override fun notifyAdded(entry: AutoCalendarEntry) {
            added += entry.candidate.messageId
        }

        override fun cancel(accountUuid: String, messageId: String) = Unit
    }

    private class FakeWriter : CalendarWriter {
        val inserted = mutableListOf<String>()
        var result: CalendarWriteResult<Long> = CalendarWriteResult.Success(100L)

        override suspend fun listWritableCalendars(): CalendarWriteResult<List<WritableCalendar>> =
            CalendarWriteResult.Success(emptyList())

        override suspend fun insertEvent(calendarId: Long, event: AutoCalendarEvent): CalendarWriteResult<Long> {
            if (result is CalendarWriteResult.Success) inserted += event.title
            return result
        }

        override suspend fun updateEvent(eventId: Long, event: AutoCalendarEvent) = CalendarWriteResult.Success(Unit)

        override suspend fun deleteEvent(eventId: Long) = CalendarWriteResult.Success(Unit)
    }

    private class FakeSettingsRepo(initial: AutoCalendarSettings) : AutoCalendarSettingsRepository {
        private val state = MutableStateFlow(initial)
        val current get() = state.value
        override val settings: Flow<AutoCalendarSettings> = state

        fun set(settings: AutoCalendarSettings) {
            state.value = settings
        }

        override suspend fun update(transform: (AutoCalendarSettings) -> AutoCalendarSettings) {
            state.value = transform(state.value).sanitized()
        }
    }

    private class FakeScanStore : AutoCalendarScanStore {
        private val pending = mutableListOf<PendingBillMessage>()
        private val evaluated = mutableListOf<EvaluatedMessage>()
        override suspend fun getCursor(accountUuid: String): Long? = null
        override suspend fun setCursor(accountUuid: String, cursorMillis: Long) = Unit
        override suspend fun getPending() = pending.toList()
        override suspend fun addPending(message: PendingBillMessage) {
            pending += message
        }

        override suspend fun removePending(accountUuid: String, messageId: String) {
            pending.removeAll { it.accountUuid == accountUuid && it.messageId == messageId }
        }

        override suspend fun getEvaluated() = evaluated.toList()
        override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
            messageIds.forEach { evaluated += EvaluatedMessage(accountUuid, it, atMillis) }
        }
    }

    private class FakeEntryStore : AutoCalendarEntryStore {
        private val entries = mutableListOf<AutoCalendarEntry>()
        override suspend fun get(accountUuid: String, messageId: String) =
            entries.firstOrNull { it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId }

        override suspend fun getAll() = entries.toList()
        override suspend fun put(entry: AutoCalendarEntry) {
            entries.removeAll {
                it.candidate.accountUuid == entry.candidate.accountUuid &&
                    it.candidate.messageId == entry.candidate.messageId
            }
            entries += entry
        }

        override suspend fun remove(accountUuid: String, messageId: String) {
            entries.removeAll { it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId }
        }
    }
}
