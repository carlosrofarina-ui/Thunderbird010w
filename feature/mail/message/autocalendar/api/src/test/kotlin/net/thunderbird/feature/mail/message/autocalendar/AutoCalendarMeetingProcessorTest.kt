package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AutoCalendarMeetingProcessorTest {

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-30T12:00:00Z")
    private val nowMillis = now.toEpochMilli()

    private val scanStore = FakeScanStore()
    private val entryStore = FakeEntryStore()
    private val writer = FakeWriter()
    private val settingsRepo = FakeSettingsRepo(
        AutoCalendarSettings(
            mode = AutoCalendarMode.Ask,
            calendarId = 1L,
            categories = setOf(AutoCalendarCategory.BillsAndInvoices, AutoCalendarCategory.Meetings),
        ),
    )
    private val source = FakeSource()
    private val billExtractor = FakeBillExtractor()
    private val meetingExtractor = FakeMeetingExtractor()
    private val notifier = FakeNotifier()
    private val testSubject = AutoCalendarProcessor(
        scanStore,
        entryStore,
        source,
        billExtractor,
        AutoCalendarEntryActions(entryStore, writer, settingsRepo),
        notifier,
        meetingExtractor,
    )

    private fun key(id: String) = MeetingKeys.entryKey(id)

    private suspend fun pendingMeeting(id: String, invite: MeetingInvite? = null, text: String = id) {
        scanStore.addPending(
            PendingBillMessage(
                "acc",
                key(id),
                nowMillis - 1000,
                BillPrefilterReason.Keywords,
                nowMillis - 1000,
                AutoCalendarCategory.Meetings,
            ),
        )
        source.loads[id] = BillMessageLoad.Loaded(BillMessage("Ana", "Reunião", text, invite))
    }

    private fun invite(
        uid: String? = "uid-1",
        sequence: Int = 0,
        cancelled: Boolean = false,
        start: LocalDateTime = LocalDateTime.of(2026, 12, 1, 15, 0),
        title: String = "Alinhamento",
    ) = MeetingInvite(
        uid = uid,
        sequence = sequence,
        title = title,
        start = start,
        end = start.plusMinutes(45),
        isAllDay = false,
        location = "Sala 3",
        isCancelled = cancelled,
    )

    private fun meeting(confidence: Double = 0.95) = ExtractedMeeting(
        title = "Reunião com fornecedor",
        start = LocalDateTime.of(2026, 12, 2, 10, 30),
        durationMinutes = 60,
        location = "https://meet.google.com/x",
        confidence = confidence,
    )

    private suspend fun run() = testSubject.process(settingsRepo.current, now, zone)

    @Test
    fun `an invitation is suggested without calling the ai`() = runTest {
        pendingMeeting("1", invite())

        val summary = run()

        val entry = entryStore.get("acc", key("1"))!!
        assertThat(summary.suggested).isEqualTo(1)
        assertThat(entry.status).isEqualTo(AutoCalendarEntryStatus.Suggested)
        assertThat(entry.category).isEqualTo(AutoCalendarCategory.Meetings)
        assertThat(entry.candidate.meeting!!.startTime).isEqualTo(LocalTime.of(15, 0))
        assertThat(entry.candidate.meeting!!.durationMinutes).isEqualTo(45)
        assertThat(entry.candidate.meeting!!.uid).isEqualTo("uid-1")
        assertThat(notifier.suggested).containsExactly(key("1"))
        assertThat(meetingExtractor.calls).isEmpty()
        assertThat(scanStore.getPending()).isEmpty()
        assertThat(scanStore.getEvaluated().map { it.messageId }).containsExactly("1")
    }

    @Test
    fun `an invitation is added at its real time in mode auto`() = runTest {
        settingsRepo.set(settingsRepo.current.copy(mode = AutoCalendarMode.Auto))
        pendingMeeting("1", invite())

        val summary = run()

        assertThat(summary.added).isEqualTo(1)
        assertThat(writer.inserted.map { it.title }).containsExactly("Alinhamento")
        assertThat(writer.inserted.single().startHour).isEqualTo(15)
        assertThat(writer.inserted.single().durationMinutes).isEqualTo(45L)
        assertThat(notifier.added).containsExactly(key("1"))
        assertThat(entryStore.get("acc", key("1"))!!.status).isEqualTo(AutoCalendarEntryStatus.Added)
    }

    @Test
    fun `a newer version of an added meeting updates the event`() = runTest {
        settingsRepo.set(settingsRepo.current.copy(mode = AutoCalendarMode.Auto))
        pendingMeeting("1", invite())
        run()
        pendingMeeting("2", invite(sequence = 1, start = LocalDateTime.of(2026, 12, 1, 16, 0)))

        val summary = run()

        val entry = entryStore.get("acc", key("1"))!!
        assertThat(summary.added).isEqualTo(1)
        assertThat(entry.status).isEqualTo(AutoCalendarEntryStatus.Added)
        assertThat(entry.eventId).isEqualTo(100L)
        assertThat(entry.candidate.meeting!!.startTime).isEqualTo(LocalTime.of(16, 0))
        assertThat(entry.candidate.meeting!!.sequence).isEqualTo(1)
        assertThat(writer.updated.map { it.startHour }).containsExactly(16)
        assertThat(entryStore.get("acc", key("2"))).isNull()
        assertThat(notifier.updated).containsExactly(key("1"))
    }

    @Test
    fun `a cancellation removes the event and notifies`() = runTest {
        settingsRepo.set(settingsRepo.current.copy(mode = AutoCalendarMode.Auto))
        pendingMeeting("1", invite())
        run()
        pendingMeeting("2", invite(sequence = 1, cancelled = true))

        val summary = run()

        val entry = entryStore.get("acc", key("1"))!!
        assertThat(summary.cancelled).isEqualTo(1)
        assertThat(entry.status).isEqualTo(AutoCalendarEntryStatus.Cancelled)
        assertThat(entry.eventId).isNull()
        assertThat(writer.deleted).containsExactly(100L)
        assertThat(notifier.cancelledEntries).containsExactly(key("1"))
        assertThat(scanStore.getPending()).isEmpty()
    }

    @Test
    fun `a cancellation is recorded even when the event cannot be removed`() = runTest {
        settingsRepo.set(settingsRepo.current.copy(mode = AutoCalendarMode.Auto))
        pendingMeeting("1", invite())
        run()
        writer.deleteResult = CalendarWriteResult.Failed("boom")
        pendingMeeting("2", invite(sequence = 1, cancelled = true))

        run()

        val entry = entryStore.get("acc", key("1"))!!
        assertThat(entry.status).isEqualTo(AutoCalendarEntryStatus.Cancelled)
        assertThat(entry.eventId).isEqualTo(100L)
        assertThat(notifier.cancelledEntries).containsExactly(key("1"))
    }

    @Test
    fun `a cancellation of a suggestion cancels it without touching the calendar`() = runTest {
        pendingMeeting("1", invite())
        run()
        pendingMeeting("2", invite(sequence = 1, cancelled = true))

        run()

        assertThat(entryStore.get("acc", key("1"))!!.status).isEqualTo(AutoCalendarEntryStatus.Cancelled)
        assertThat(writer.deleted).isEmpty()
    }

    @Test
    fun `a cancellation of an unknown meeting is dropped silently`() = runTest {
        pendingMeeting("1", invite(cancelled = true))

        val summary = run()

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(entryStore.getAll()).isEmpty()
        assertThat(notifier.cancelledEntries).isEmpty()
    }

    @Test
    fun `a meeting in the text goes through the ai and keeps the real time`() = runTest {
        pendingMeeting("1")
        meetingExtractor.results["1"] = MeetingExtraction.Found(meeting())

        val summary = run()

        val entry = entryStore.get("acc", key("1"))!!
        assertThat(summary.suggested).isEqualTo(1)
        assertThat(entry.candidate.dueDate).isEqualTo(LocalDate.of(2026, 12, 2))
        assertThat(entry.candidate.meeting!!.startTime).isEqualTo(LocalTime.of(10, 30))
        assertThat(entry.candidate.meeting!!.location).isEqualTo("https://meet.google.com/x")
        assertThat(entry.candidate.meeting!!.uid).isNull()
        assertThat(meetingExtractor.calls).containsExactly("1")
    }

    @Test
    fun `a meeting found by the ai with low confidence is only suggested in mode auto`() = runTest {
        settingsRepo.set(settingsRepo.current.copy(mode = AutoCalendarMode.Auto))
        pendingMeeting("1")
        meetingExtractor.results["1"] = MeetingExtraction.Found(meeting(confidence = 0.7))

        run()

        assertThat(entryStore.get("acc", key("1"))!!.status).isEqualTo(AutoCalendarEntryStatus.Suggested)
        assertThat(writer.inserted).isEmpty()
    }

    @Test
    fun `a text that is not a meeting is discarded and a provider failure stops the run`() = runTest {
        pendingMeeting("1")
        pendingMeeting("2")
        meetingExtractor.results["1"] = MeetingExtraction.NotAMeeting
        meetingExtractor.results["2"] = MeetingExtraction.Failed

        val summary = run()

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly(key("2"))
    }

    @Test
    fun `the same meeting in another message is not added twice`() = runTest {
        pendingMeeting("1")
        meetingExtractor.results["1"] = MeetingExtraction.Found(meeting())
        run()
        pendingMeeting("2")
        meetingExtractor.results["2"] = MeetingExtraction.Found(meeting().copy(title = "reunião com FORNECEDOR"))

        val summary = run()

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(entryStore.getAll().map { it.candidate.messageId }).containsExactly(key("1"))
    }

    @Test
    fun `a meeting that already started is discarded`() = runTest {
        pendingMeeting("1", invite(start = LocalDateTime.of(2026, 11, 30, 9, 0)))

        val summary = run()

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(entryStore.getAll()).isEmpty()
    }

    @Test
    fun `nothing happens when meetings are turned off`() = runTest {
        settingsRepo.set(settingsRepo.current.copy(categories = setOf(AutoCalendarCategory.BillsAndInvoices)))
        pendingMeeting("1", invite())

        val summary = run()

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(entryStore.getAll()).isEmpty()
    }

    @Test
    fun `a bill and a meeting of the same message are two entries`() = runTest {
        scanStore.addPending(
            PendingBillMessage("acc", "1", nowMillis - 1000, BillPrefilterReason.Keywords, nowMillis - 1000),
        )
        pendingMeeting("1", invite())
        billExtractor.result = BillExtraction.Found(
            ExtractedBill(
                category = AutoCalendarCategory.BillsAndInvoices,
                issuer = "Enel",
                amountCents = 10_000,
                dueDate = LocalDate.of(2026, 12, 10),
                paymentCode = null,
                confidence = 0.95,
            ),
        )

        val summary = run()

        assertThat(summary.suggested).isEqualTo(2)
        assertThat(entryStore.get("acc", "1")!!.category).isEqualTo(AutoCalendarCategory.BillsAndInvoices)
        assertThat(entryStore.get("acc", key("1"))!!.category).isEqualTo(AutoCalendarCategory.Meetings)
    }

    @Test
    fun `the source is asked for the message id without the meeting suffix`() = runTest {
        pendingMeeting("1", invite())

        run()

        assertThat(source.requested).containsExactly("1")
    }

    @Test
    fun `an invitation without text does not go to the ai as a bill`() = runTest {
        scanStore.addPending(
            PendingBillMessage("acc", "9", nowMillis - 1000, BillPrefilterReason.Keywords, nowMillis - 1000),
        )
        source.loads["9"] = BillMessageLoad.Loaded(BillMessage("Ana", "Convite", "", invite()))

        run()

        assertThat(billExtractor.calls).isEmpty()
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("9")
    }

    @Test
    fun `without a meeting extractor only invitations work`() = runTest {
        val withoutAi = AutoCalendarProcessor(
            scanStore,
            entryStore,
            source,
            billExtractor,
            AutoCalendarEntryActions(entryStore, writer, settingsRepo),
            notifier,
        )
        pendingMeeting("1")

        val summary = withoutAi.process(settingsRepo.current, now, zone)

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(entryStore.getAll()).isEmpty()
        assertThat(entryStore.get("acc", key("1"))).isNull()
        assertThat(scanStore.getEvaluated().firstOrNull()).isNotNull()
    }

    private class FakeSource : BillMessageSource {
        val loads = mutableMapOf<String, BillMessageLoad>()
        val requested = mutableListOf<String>()
        override suspend fun load(accountUuid: String, messageId: String): BillMessageLoad {
            requested += messageId
            return loads[messageId] ?: BillMessageLoad.Unavailable
        }
    }

    private class FakeBillExtractor : BillExtractor {
        var result: BillExtraction = BillExtraction.NotABill
        val calls = mutableListOf<String>()
        override suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): BillExtraction {
            calls += message.text
            return result
        }
    }

    private class FakeMeetingExtractor : MeetingExtractor {
        val results = mutableMapOf<String, MeetingExtraction>()
        val calls = mutableListOf<String>()

        // The text of the message is its id, see pendingMeeting().
        override suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): MeetingExtraction {
            calls += message.text
            return results[message.text] ?: MeetingExtraction.NotAMeeting
        }
    }

    private class FakeNotifier : AutoCalendarNotifier {
        val suggested = mutableListOf<String>()
        val added = mutableListOf<String>()
        val updated = mutableListOf<String>()
        val cancelledEntries = mutableListOf<String>()
        override fun notifySuggestion(entry: AutoCalendarEntry) {
            suggested += entry.candidate.messageId
        }

        override fun notifyAdded(entry: AutoCalendarEntry) {
            added += entry.candidate.messageId
        }

        override fun notifyUpdated(entry: AutoCalendarEntry) {
            updated += entry.candidate.messageId
        }

        override fun notifyCancelled(entry: AutoCalendarEntry) {
            cancelledEntries += entry.candidate.messageId
        }

        override fun cancel(accountUuid: String, messageId: String) = Unit
    }

    private class FakeWriter : CalendarWriter {
        val inserted = mutableListOf<AutoCalendarEvent>()
        val updated = mutableListOf<AutoCalendarEvent>()
        val deleted = mutableListOf<Long>()
        var deleteResult: CalendarWriteResult<Unit> = CalendarWriteResult.Success(Unit)

        override suspend fun listWritableCalendars(): CalendarWriteResult<List<WritableCalendar>> =
            CalendarWriteResult.Success(emptyList())

        override suspend fun insertEvent(calendarId: Long, event: AutoCalendarEvent): CalendarWriteResult<Long> {
            inserted += event
            return CalendarWriteResult.Success(100L)
        }

        override suspend fun updateEvent(eventId: Long, event: AutoCalendarEvent): CalendarWriteResult<Unit> {
            updated += event
            return CalendarWriteResult.Success(Unit)
        }

        override suspend fun deleteEvent(eventId: Long): CalendarWriteResult<Unit> {
            deleted += eventId
            return deleteResult
        }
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
