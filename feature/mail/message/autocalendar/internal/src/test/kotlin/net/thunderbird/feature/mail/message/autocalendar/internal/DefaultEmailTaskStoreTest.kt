package net.thunderbird.feature.mail.message.autocalendar.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTasks
import org.junit.Test

class DefaultEmailTaskStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultEmailTaskStore(
        configStore = DefaultEmailTaskConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
        clock = { NOW },
    )

    private companion object {
        const val NOW = 1_000L
    }

    private fun task(
        description: String,
        dueDate: LocalDate? = LocalDate.of(2026, 12, 10),
        status: EmailTaskStatus = EmailTaskStatus.Open,
        createdAtMillis: Long = 1,
    ) = EmailTask(
        id = EmailTasks.id("acc", "m1", description),
        accountUuid = "acc",
        messageId = "m1",
        description = description,
        dueDate = dueDate,
        sender = "Ana \"Comercial\"\nlinha 2",
        subject = "Assunto",
        status = status,
        createdAtMillis = createdAtMillis,
    )

    @Test
    fun `should return nothing at first`() = runTest {
        assertThat(testSubject.getAll()).isEqualTo(emptyList())
        assertThat(testSubject.get("missing")).isNull()
    }

    @Test
    fun `should keep what was stored, with special characters`() = runTest {
        val stored = task("Revisar relatório")

        testSubject.putAll(listOf(stored))

        assertThat(testSubject.getAll()).containsExactly(stored)
        assertThat(testSubject.get(stored.id)).isEqualTo(stored)
    }

    @Test
    fun `should merge a repeated task instead of duplicating it`() = runTest {
        testSubject.putAll(listOf(task("Enviar proposta", createdAtMillis = 10)))
        testSubject.putAll(listOf(task("Enviar proposta", createdAtMillis = 99)))

        assertThat(testSubject.getAll()).hasSize(1)
        assertThat(testSubject.getAll().single().createdAtMillis).isEqualTo(10)
    }

    @Test
    fun `should change the status`() = runTest {
        val stored = task("Enviar proposta")
        testSubject.putAll(listOf(stored))

        testSubject.updateStatus(stored.id, EmailTaskStatus.Done)

        assertThat(testSubject.get(stored.id)?.status).isEqualTo(EmailTaskStatus.Done)
    }

    @Test
    fun `should record when a task is completed and clear it on reopening`() = runTest {
        val stored = task("Pagar boleto")
        testSubject.putAll(listOf(stored))

        testSubject.updateStatus(stored.id, EmailTaskStatus.Done)
        assertThat(testSubject.get(stored.id)?.completedAtMillis).isEqualTo(NOW)

        testSubject.updateStatus(stored.id, EmailTaskStatus.Open)
        assertThat(testSubject.get(stored.id)?.completedAtMillis).isNull()
    }

    @Test
    fun `should keep the completion time when the same task is found again`() = runTest {
        val stored = task("Pagar boleto")
        testSubject.putAll(listOf(stored))
        testSubject.updateStatus(stored.id, EmailTaskStatus.Done)

        testSubject.putAll(listOf(stored))

        assertThat(testSubject.get(stored.id)?.completedAtMillis).isEqualTo(NOW)
    }

    @Test
    fun `should read tasks stored before the completion time existed`() {
        val raw = """[{"id":"a","account":"x","message":"m","description":"d","status":"Done","created":5}]"""

        val tasks = EmailTaskCodec.decode(raw)

        assertThat(tasks.single().completedAtMillis).isNull()
    }

    @Test
    fun `should round trip the completion time`() {
        val done = task("Enviar").copy(status = EmailTaskStatus.Done, completedAtMillis = 42L)

        assertThat(EmailTaskCodec.decode(EmailTaskCodec.encode(listOf(done))).single().completedAtMillis)
            .isEqualTo(42L)
    }

    @Test
    fun `should only mark the tasks of the given due date as notified`() = runTest {
        val due = LocalDate.of(2026, 12, 10)
        val first = task("Hoje", dueDate = due)
        val second = task("Amanhã", dueDate = due.plusDays(1))
        testSubject.putAll(listOf(first, second))

        testSubject.markNotified(listOf(first.id, second.id), due)

        assertThat(testSubject.get(first.id)?.notifiedForDueDate).isEqualTo(due)
        assertThat(testSubject.get(second.id)?.notifiedForDueDate).isNull()
    }

    @Test
    fun `should remove only the given task`() = runTest {
        val first = task("Enviar proposta")
        val second = task("Revisar contrato")
        testSubject.putAll(listOf(first, second))

        testSubject.remove(first.id)

        assertThat(testSubject.getAll().map { it.description }).containsExactly("Revisar contrato")
    }
}
