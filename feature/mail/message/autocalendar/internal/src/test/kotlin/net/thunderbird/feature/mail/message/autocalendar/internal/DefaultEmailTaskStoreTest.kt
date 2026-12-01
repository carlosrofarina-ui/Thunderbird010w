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
    )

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
