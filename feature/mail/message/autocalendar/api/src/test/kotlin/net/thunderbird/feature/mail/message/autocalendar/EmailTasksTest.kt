package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import org.junit.Test

class EmailTasksTest {

    private val due = LocalDate.of(2026, 12, 10)

    private fun task(
        description: String,
        dueDate: LocalDate? = null,
        status: EmailTaskStatus = EmailTaskStatus.Open,
        messageId: String = "message",
        createdAtMillis: Long = 1_000L,
        notifiedForDueDate: LocalDate? = null,
    ) = EmailTask(
        id = EmailTasks.id(ACCOUNT, messageId, description),
        accountUuid = ACCOUNT,
        messageId = messageId,
        description = description,
        dueDate = dueDate,
        sender = "Ana",
        subject = "Assunto",
        status = status,
        createdAtMillis = createdAtMillis,
        notifiedForDueDate = notifiedForDueDate,
    )

    @Test
    fun `should build the same id for the same task ignoring case and accents`() {
        val first = EmailTasks.id(ACCOUNT, "message", "Revisar relatório")
        val second = EmailTasks.id(ACCOUNT, "message", "  revisar   RELATORIO ")

        assertThat(first).isEqualTo(second)
    }

    @Test
    fun `should build different ids for different messages or descriptions`() {
        val base = EmailTasks.id(ACCOUNT, "message", "Enviar proposta")

        assertThat(EmailTasks.id(ACCOUNT, "other", "Enviar proposta")).isNotEqualTo(base)
    }

    @Test
    fun `should keep the done status when the same task is found again`() {
        val done = task("Enviar proposta", status = EmailTaskStatus.Done)
        val foundAgain = task("Enviar proposta")

        val merged = EmailTasks.merge(existing = listOf(done), incoming = listOf(foundAgain))

        assertThat(merged).hasSize(1)
        assertThat(merged.single().status).isEqualTo(EmailTaskStatus.Done)
    }

    @Test
    fun `should clear the notification when the due date changes`() {
        val old = task("Enviar proposta", dueDate = due, notifiedForDueDate = due)
        val changed = task("Enviar proposta", dueDate = due.plusDays(1))

        val merged = EmailTasks.merge(existing = listOf(old), incoming = listOf(changed))

        assertThat(merged.single().dueDate).isEqualTo(due.plusDays(1))
        assertThat(merged.single().notifiedForDueDate).isNull()
    }

    @Test
    fun `should keep the original creation time when the same task is found again`() {
        val old = task("Enviar proposta", createdAtMillis = 10L)
        val foundAgain = task("Enviar proposta", createdAtMillis = 99L)

        val merged = EmailTasks.merge(existing = listOf(old), incoming = listOf(foundAgain))

        assertThat(merged.single().createdAtMillis).isEqualTo(10L)
    }

    @Test
    fun `should sort open tasks first and the nearest due date on top`() {
        val done = task("Feita", dueDate = due.minusDays(1), status = EmailTaskStatus.Done)
        val noDue = task("Sem prazo")
        val later = task("Depois", dueDate = due.plusDays(5))
        val sooner = task("Antes", dueDate = due)

        val sorted = EmailTasks.sorted(listOf(done, noDue, later, sooner))

        assertThat(sorted.map { it.description }).isEqualTo(listOf("Antes", "Depois", "Sem prazo", "Feita"))
    }

    @Test
    fun `should keep at most five hundred tasks, newest first`() {
        val tasks = (1..501).map { index -> task("Tarefa $index", createdAtMillis = index.toLong()) }

        val merged = EmailTasks.merge(existing = tasks, incoming = emptyList())

        assertThat(merged).hasSize(EmailTasks.MAX_TASKS)
        assertThat(merged.any { it.description == "Tarefa 1" }).isEqualTo(false)
        assertThat(merged.any { it.description == "Tarefa 501" }).isEqualTo(true)
    }

    private companion object {
        const val ACCOUNT = "account-uuid"
    }
}
