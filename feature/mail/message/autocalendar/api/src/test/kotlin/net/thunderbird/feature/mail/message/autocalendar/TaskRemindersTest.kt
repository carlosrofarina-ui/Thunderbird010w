package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import java.time.LocalDate
import org.junit.Test

class TaskRemindersTest {

    private val today = LocalDate.of(2026, 12, 1)

    private fun task(
        description: String,
        dueDate: LocalDate?,
        status: EmailTaskStatus = EmailTaskStatus.Open,
        notifiedForDueDate: LocalDate? = null,
    ) = EmailTask(
        id = EmailTasks.id("acc", description, description),
        accountUuid = "acc",
        messageId = description,
        description = description,
        dueDate = dueDate,
        sender = "Ana",
        subject = "Assunto",
        status = status,
        createdAtMillis = 1L,
        notifiedForDueDate = notifiedForDueDate,
    )

    private fun descriptions(tasks: List<EmailTask>) = tasks.map { it.description }

    @Test
    fun `should remind tasks due today or tomorrow`() {
        val tasks = listOf(
            task("Hoje", today),
            task("Amanhã", today.plusDays(1)),
            task("Semana que vem", today.plusDays(7)),
        )

        val due = TaskReminders.dueForReminder(tasks, today)

        assertThat(descriptions(due)).containsExactly("Hoje", "Amanhã")
    }

    @Test
    fun `should not remind a task that has no due date`() {
        assertThat(TaskReminders.dueForReminder(listOf(task("Sem prazo", null)), today)).isEmpty()
    }

    @Test
    fun `should not remind a task that is done`() {
        val tasks = listOf(task("Feita", today, status = EmailTaskStatus.Done))

        assertThat(TaskReminders.dueForReminder(tasks, today)).isEmpty()
    }

    @Test
    fun `should not remind the same due date twice`() {
        val tasks = listOf(task("Hoje", today, notifiedForDueDate = today))

        assertThat(TaskReminders.dueForReminder(tasks, today)).isEmpty()
    }

    @Test
    fun `should remind again when the due date moved`() {
        val tasks = listOf(task("Hoje", today, notifiedForDueDate = today.minusDays(1)))

        assertThat(descriptions(TaskReminders.dueForReminder(tasks, today))).containsExactly("Hoje")
    }

    @Test
    fun `should not remind an overdue task`() {
        val tasks = listOf(task("Atrasada", today.minusDays(2)))

        assertThat(TaskReminders.dueForReminder(tasks, today)).isEmpty()
    }
}
