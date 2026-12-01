package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TaskProcessorTest {

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-30T12:00:00Z")
    private val today = LocalDate.of(2026, 11, 30)
    private val nowMillis = now.toEpochMilli()

    private val scanStore = FakeTaskScanStore()
    private val taskStore = FakeEmailTaskStore()
    private val source = FakeTaskMessageSource()
    private val extractor = FakeTaskExtractor()
    private val testSubject = TaskProcessor(scanStore, taskStore, source, extractor)

    private fun extracted(
        description: String,
        dueDate: LocalDate? = null,
        confidence: Double = 0.9,
    ) = ExtractedTask(description = description, dueDate = dueDate, confidence = confidence)

    private suspend fun pending(id: String, date: Long = nowMillis - 1000) {
        scanStore.addPending(PendingBillMessage("acc", id, date, BillPrefilterReason.Keywords, nowMillis - 1000))
        source.loads[id] = BillMessageLoad.Loaded(BillMessage("Ana", "Assunto", id))
    }

    private suspend fun run(maxExtractions: Int = TaskProcessor.MAX_EXTRACTIONS_PER_RUN) =
        testSubject.process(now, zone, maxExtractions)

    @Test
    fun `should save the tasks found in the message`() = runTest {
        pending("1")
        extractor.results["1"] = TaskExtraction.Found(
            listOf(extracted("Enviar proposta", dueDate = today.plusDays(2))),
        )

        val summary = run()

        assertThat(summary.added).isEqualTo(1)
        assertThat(summary.processed).isEqualTo(1)
        val task = taskStore.getAll().single()
        assertThat(task.description).isEqualTo("Enviar proposta")
        assertThat(task.dueDate).isEqualTo(today.plusDays(2))
        assertThat(task.status).isEqualTo(EmailTaskStatus.Open)
        assertThat(task.accountUuid).isEqualTo("acc")
        assertThat(task.messageId).isEqualTo("1")
        assertThat(task.notifiedForDueDate).isNull()
        assertThat(scanStore.getPending()).isEmpty()
        assertThat(scanStore.getEvaluated().map { it.messageId }).containsExactly("1")
    }

    @Test
    fun `should save more than one task of the same message`() = runTest {
        pending("1")
        extractor.results["1"] = TaskExtraction.Found(
            listOf(extracted("Revisar contrato"), extracted("Assinar termo")),
        )

        run()

        assertThat(taskStore.getAll().map { it.description })
            .containsExactlyInAnyOrder("Revisar contrato", "Assinar termo")
    }

    @Test
    fun `should discard a message with no tasks and mark it evaluated`() = runTest {
        pending("1")
        extractor.results["1"] = TaskExtraction.NoTasks

        val summary = run()

        assertThat(summary.discarded).isEqualTo(1)
        assertThat(taskStore.getAll()).isEmpty()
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
        extractor.results["1"] = TaskExtraction.NoConsent

        run()

        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1")
        assertThat(scanStore.getEvaluated()).isEmpty()
    }

    @Test
    fun `should stop the run when the assistant is not configured and keep the rest pending`() = runTest {
        pending("1", date = 1L)
        pending("2", date = 2L)
        extractor.results["1"] = TaskExtraction.NotConfigured

        run()

        assertThat(extractor.calls).containsExactly("1")
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1", "2")
    }

    @Test
    fun `should stop the run on provider failure and keep the rest pending`() = runTest {
        pending("1", date = 1L)
        pending("2", date = 2L)
        extractor.results["1"] = TaskExtraction.Failed

        run()

        assertThat(extractor.calls).containsExactly("1")
        assertThat(scanStore.getPending().map { it.messageId }).containsExactly("1", "2")
    }

    @Test
    fun `should respect the extraction limit per run`() = runTest {
        for (i in 1..5) {
            pending("$i", date = i.toLong())
            extractor.results["$i"] = TaskExtraction.NoTasks
        }

        run(maxExtractions = 2)

        assertThat(extractor.calls).containsExactly("1", "2")
    }

    @Test
    fun `should not duplicate a task that was already saved`() = runTest {
        pending("1")
        extractor.results["1"] = TaskExtraction.Found(listOf(extracted("Enviar proposta")))

        run()
        toPendingAgain("1")
        run()

        assertThat(taskStore.getAll()).hasSize(1)
    }

    private suspend fun toPendingAgain(id: String) {
        scanStore.markEvaluated("acc", listOf(id), 0L)
        scanStore.addPending(PendingBillMessage("acc", id, nowMillis - 1000, BillPrefilterReason.Keywords, 0L))
    }
}
