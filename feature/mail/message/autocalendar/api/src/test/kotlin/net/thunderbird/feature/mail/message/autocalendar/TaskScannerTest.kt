package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TaskScannerTest {

    private val now = 1_800_000_000_000L
    private val hour = TimeUnit.HOURS.toMillis(1)

    private val mailbox = FakeTaskMailbox()
    private val scanStore = FakeTaskScanStore()
    private val testSubject = TaskScanner(mailbox, scanStore)

    private fun message(
        id: String,
        subject: String,
        account: String = "acc",
        date: Long = now - hour,
        email: String = "x@empresa.com.br",
    ) = ScannedMessage(account, id, "Empresa", email, subject, "", date)

    @Test
    fun `should record only the messages that pass the pre-filter`() = runTest {
        mailbox.messages += message("1", "Por favor, envie o relatório")
        mailbox.messages += message("2", "Almoço amanhã?")

        val summary = testSubject.scan(TaskSettings(), now)

        assertThat(summary).isEqualTo(TaskScanSummary(scanned = 2, candidates = 1))
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1")
        assertThat(scanStore.getPending().single().reason).isEqualTo(BillPrefilterReason.Keywords)
    }

    @Test
    fun `should not record the same message twice`() = runTest {
        mailbox.messages += message("1", "Por favor, envie o relatório")

        testSubject.scan(TaskSettings(), now)
        val second = testSubject.scan(TaskSettings(), now + hour)

        assertThat(scanStore.getPending().size).isEqualTo(1)
        assertThat(second.candidates).isEqualTo(0)
    }

    @Test
    fun `should advance the cursor of every account`() = runTest {
        mailbox.accounts = listOf("a", "b")

        testSubject.scan(TaskSettings(), now)

        assertThat(scanStore.getCursor("a")).isEqualTo(now - 24 * hour)
        assertThat(scanStore.getCursor("b")).isEqualTo(now - 24 * hour)
    }

    @Test
    fun `should start from the stored cursor`() = runTest {
        scanStore.setCursor("acc", now - 3 * hour)
        mailbox.messages += message("old", "Por favor, envie o relatório", date = now - 4 * hour)
        mailbox.messages += message("new", "Por favor, envie o relatório", date = now - 2 * hour)

        testSubject.scan(TaskSettings(), now)

        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("new")
    }

    @Test
    fun `should keep the run inside the message budget`() = runTest {
        (1..25).forEach { mailbox.messages += message("m$it", "Tarefa $it", date = now - (40 - it) * hour) }

        val summary = testSubject.scan(TaskSettings(), now, maxMessages = 10)

        assertThat(summary.scanned).isEqualTo(10)
        assertThat(scanStore.getPending().size).isEqualTo(10)
    }

    @Test
    fun `should skip a message already evaluated`() = runTest {
        scanStore.markEvaluated("acc", listOf("1"), now)
        mailbox.messages += message("1", "Tarefa importante")

        testSubject.scan(TaskSettings(), now)

        assertThat(scanStore.getPending()).isEmpty()
    }
}
