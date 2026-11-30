package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AutoCalendarScannerTest {

    private val now = 1_800_000_000_000L
    private val hour = TimeUnit.HOURS.toMillis(1)

    private val mailbox = FakeMailbox()
    private val scanStore = FakeScanStore()
    private val entryStore = FakeEntryStore()
    private val testSubject = AutoCalendarScanner(mailbox, scanStore, entryStore)

    private fun message(
        id: String,
        subject: String,
        account: String = "acc",
        date: Long = now - hour,
        email: String = "x@empresa.com.br",
    ) = ScannedMessage(account, id, "Empresa", email, subject, "", date)

    @Test
    fun `should record only the messages that pass the pre-filter`() = runTest {
        mailbox.messages += message("1", "Seu boleto vence em 10/12")
        mailbox.messages += message("2", "Almoço amanhã?")

        val summary = testSubject.scan(AutoCalendarSettings(), now)

        assertThat(summary).isEqualTo(AutoCalendarScanSummary(scanned = 2, candidates = 1))
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1")
        assertThat(scanStore.getPending().single().reason).isEqualTo(BillPrefilterReason.Keywords)
    }

    @Test
    fun `should use the sender rules of the settings`() = runTest {
        mailbox.messages += message("1", "Sua fatura está disponível")
        mailbox.messages += message("2", "Boleto vence em 10/12", email = "x@spam.com")
        val settings = AutoCalendarSettings(
            allowedSenders = setOf("empresa.com.br"),
            ignoredSenders = setOf("spam.com"),
        )

        testSubject.scan(settings, now)

        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1")
    }

    @Test
    fun `should not record a message twice`() = runTest {
        mailbox.messages += message("1", "Seu boleto vence em 10/12")

        testSubject.scan(AutoCalendarSettings(), now)
        val second = testSubject.scan(AutoCalendarSettings(), now + hour)

        assertThat(scanStore.getPending().size).isEqualTo(1)
        assertThat(second.candidates).isEqualTo(0)
    }

    @Test
    fun `should skip a message that already has an entry`() = runTest {
        mailbox.messages += message("1", "Seu boleto vence em 10/12")
        entryStore.put(
            AutoCalendarEntry(
                candidate = AutoCalendarCandidate(
                    accountUuid = "acc",
                    messageId = "1",
                    category = AutoCalendarCategory.BillsAndInvoices,
                    dueDate = LocalDate.of(2026, 12, 10),
                    amountCents = null,
                    issuer = "Empresa",
                ),
                status = AutoCalendarEntryStatus.Added,
                eventId = 1,
                updatedAtMillis = now,
            ),
        )

        val summary = testSubject.scan(AutoCalendarSettings(), now)

        assertThat(summary.candidates).isEqualTo(0)
        assertThat(scanStore.getPending()).isEmpty()
    }

    @Test
    fun `should advance the cursor of every account`() = runTest {
        mailbox.accounts = listOf("a", "b")

        testSubject.scan(AutoCalendarSettings(), now)

        assertThat(scanStore.getCursor("a")).isEqualTo(now - 24 * hour)
        assertThat(scanStore.getCursor("b")).isEqualTo(now - 24 * hour)
    }

    @Test
    fun `should start from the stored cursor`() = runTest {
        scanStore.setCursor("acc", now - 3 * hour)
        mailbox.messages += message("old", "Boleto vence em 10/12", date = now - 4 * hour)
        mailbox.messages += message("new", "Boleto vence em 10/12", date = now - 2 * hour)

        testSubject.scan(AutoCalendarSettings(), now)

        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("new")
    }

    @Test
    fun `should stop at the cap and continue from the last message next time`() = runTest {
        (1..25).forEach { mailbox.messages += message("m$it", "Boleto vence em $it", date = now - (40 - it) * hour) }

        val first = testSubject.scan(AutoCalendarSettings(), now, maxMessages = 10)
        assertThat(first.scanned).isEqualTo(10)
        assertThat(scanStore.getCursor("acc")).isEqualTo(now - 30 * hour)

        testSubject.scan(AutoCalendarSettings(), now + hour, maxMessages = 10)
        testSubject.scan(AutoCalendarSettings(), now + 2 * hour, maxMessages = 10)

        assertThat(scanStore.getPending().size).isEqualTo(25)
    }

    @Test
    fun `should not get stuck on many messages with the same date`() = runTest {
        (1..30).forEach { mailbox.messages += message("m$it", "Boleto vence em $it", date = now - 3 * hour) }

        repeat(3) { testSubject.scan(AutoCalendarSettings(), now + it * hour, maxMessages = 10) }

        assertThat(scanStore.getPending().size).isEqualTo(30)
    }

    @Test
    fun `evaluated messages that are not candidates should not be evaluated again`() = runTest {
        mailbox.messages += message("1", "Almoço amanhã?")

        testSubject.scan(AutoCalendarSettings(), now)
        val second = testSubject.scan(AutoCalendarSettings(), now + hour)

        assertThat(scanStore.getEvaluated().map { it.messageId }).containsExactly("1")
        assertThat(second.scanned).isEqualTo(0)
    }

    @Test
    fun `a message marked as evaluated by the extraction should be skipped`() = runTest {
        mailbox.messages += message("1", "Seu boleto vence em 10/12")
        scanStore.markEvaluated("acc", listOf("1"), now)

        val summary = testSubject.scan(AutoCalendarSettings(), now)

        assertThat(summary).isEqualTo(AutoCalendarScanSummary(0, 0))
    }

    @Test
    fun `a busy account should not starve the others`() = runTest {
        mailbox.accounts = listOf("a", "b")
        (1..30).forEach { mailbox.messages += message("m$it", "Boleto vence em $it", account = "a") }
        mailbox.messages += message("b1", "Boleto vence em 10/12", account = "b")

        val summary = testSubject.scan(AutoCalendarSettings(), now, maxMessages = 20)

        assertThat(summary.scanned).isEqualTo(11)
        assertThat(scanStore.getPending().filter { it.accountUuid == "b" }.size).isEqualTo(1)
    }

    @Test
    fun `should do nothing without accounts`() = runTest {
        mailbox.accounts = emptyList()

        val summary = testSubject.scan(AutoCalendarSettings(), now)

        assertThat(summary).isEqualTo(AutoCalendarScanSummary(0, 0))
    }

    private val bothCategories = AutoCalendarSettings(
        categories = setOf(AutoCalendarCategory.BillsAndInvoices, AutoCalendarCategory.Meetings),
    )

    @Test
    fun `should record a meeting as its own pending record when meetings are on`() = runTest {
        mailbox.messages += message("1", "Reunião amanhã às 15h")

        val summary = testSubject.scan(bothCategories, now)

        assertThat(summary.candidates).isEqualTo(1)
        val pending = scanStore.getPending().single()
        assertThat(pending.messageId).isEqualTo(MeetingKeys.entryKey("1"))
        assertThat(pending.category).isEqualTo(AutoCalendarCategory.Meetings)
    }

    @Test
    fun `should not look for meetings when only bills are on`() = runTest {
        mailbox.messages += message("1", "Reunião amanhã às 15h")

        val summary = testSubject.scan(AutoCalendarSettings(), now)

        assertThat(summary.candidates).isEqualTo(0)
        assertThat(scanStore.getPending()).isEmpty()
    }

    @Test
    fun `should not look for bills when only meetings are on`() = runTest {
        mailbox.messages += message("1", "Seu boleto vence em 10/12")
        val settings = AutoCalendarSettings(categories = setOf(AutoCalendarCategory.Meetings))

        testSubject.scan(settings, now)

        assertThat(scanStore.getPending()).isEmpty()
    }

    @Test
    fun `a message can be both a bill and a meeting`() = runTest {
        mailbox.messages += message("1", "Boleto para pagamento e reunião amanhã às 15h")

        val summary = testSubject.scan(bothCategories, now)

        assertThat(summary.candidates).isEqualTo(1)
        assertThat(scanStore.getPending().map { it.category }).containsExactly(
            AutoCalendarCategory.BillsAndInvoices,
            AutoCalendarCategory.Meetings,
        )
    }

    @Test
    fun `should use the attachment flag to find an invitation`() = runTest {
        mailbox.messages += message("1", "Convite: Planejamento").copy(hasAttachments = true)

        testSubject.scan(bothCategories, now)

        assertThat(scanStore.getPending().single().category).isEqualTo(AutoCalendarCategory.Meetings)
    }

    @Test
    fun `should not record a meeting twice`() = runTest {
        mailbox.messages += message("1", "Reunião amanhã às 15h")

        testSubject.scan(bothCategories, now)
        testSubject.scan(bothCategories, now + hour)

        assertThat(scanStore.getPending().size).isEqualTo(1)
    }

    private class FakeMailbox : AutoCalendarMailbox {
        var accounts: List<String> = listOf("acc")
        val messages = mutableListOf<ScannedMessage>()

        override fun accountUuids(): List<String> = accounts

        override suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<ScannedMessage> =
            messages
                .filter { it.accountUuid == accountUuid && it.dateMillis >= sinceMillis }
                .sortedBy { it.dateMillis }
                .take(limit)
    }

    private class FakeScanStore : AutoCalendarScanStore {
        private val cursors = mutableMapOf<String, Long>()
        private val pending = mutableListOf<PendingBillMessage>()
        private val evaluated = mutableListOf<EvaluatedMessage>()

        override suspend fun getCursor(accountUuid: String): Long? = cursors[accountUuid]

        override suspend fun setCursor(accountUuid: String, cursorMillis: Long) {
            cursors[accountUuid] = cursorMillis
        }

        override suspend fun getPending(): List<PendingBillMessage> = pending.toList()

        override suspend fun addPending(message: PendingBillMessage) {
            if (pending.none { it.accountUuid == message.accountUuid && it.messageId == message.messageId }) {
                pending += message
            }
        }

        override suspend fun removePending(accountUuid: String, messageId: String) {
            pending.removeAll { it.accountUuid == accountUuid && it.messageId == messageId }
        }

        override suspend fun getEvaluated(): List<EvaluatedMessage> = evaluated.toList()

        override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
            messageIds.forEach { evaluated += EvaluatedMessage(accountUuid, it, atMillis) }
        }
    }

    private class FakeEntryStore : AutoCalendarEntryStore {
        private val entries = mutableListOf<AutoCalendarEntry>()

        override suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry? =
            entries.firstOrNull { it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId }

        override suspend fun getAll(): List<AutoCalendarEntry> = entries.toList()

        override suspend fun put(entry: AutoCalendarEntry) {
            entries += entry
        }

        override suspend fun remove(accountUuid: String, messageId: String) {
            entries.removeAll { it.candidate.accountUuid == accountUuid && it.candidate.messageId == messageId }
        }
    }
}
