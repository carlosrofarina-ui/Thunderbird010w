package net.thunderbird.feature.ai.internal.task

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import kotlin.test.Test

class TaskParserTest {

    private val today = LocalDate.of(2026, 12, 1)

    @Test
    fun `should read the tasks of the answer`() {
        val tasks = TaskParser.parse(
            """
            {"found": true, "tasks": [
              {"description": "Enviar proposta", "due_date": "2026-12-05", "confidence": 0.9},
              {"description": "Revisar contrato", "due_date": null, "confidence": 0.8}
            ]}
            """.trimIndent(),
            today,
        )

        assertThat(tasks?.map { it.description }).isEqualTo(listOf("Enviar proposta", "Revisar contrato"))
        assertThat(tasks?.first()?.dueDate).isEqualTo(LocalDate.of(2026, 12, 5))
        assertThat(tasks?.get(1)?.dueDate).isNull()
    }

    @Test
    fun `should accept a JSON block wrapped in text`() {
        val tasks = TaskParser.parse(
            "Sure:\n```json\n{\"found\": true, \"tasks\": [{\"description\": \"Assinar termo\", " +
                "\"due_date\": null, \"confidence\": 0.75}]}\n```",
            today,
        )

        assertThat(tasks).hasSize(1)
    }

    @Test
    fun `should return null when no task was found`() {
        assertThat(TaskParser.parse("""{"found": false}""", today)).isNull()
    }

    @Test
    fun `should drop a task with low confidence or without description`() {
        val tasks = TaskParser.parse(
            """
            {"found": true, "tasks": [
              {"description": "", "due_date": null, "confidence": 0.9},
              {"description": "Talvez", "due_date": null, "confidence": 0.3}
            ]}
            """.trimIndent(),
            today,
        )

        assertThat(tasks).isNull()
    }

    @Test
    fun `should keep the task but drop an implausible due date`() {
        val tasks = TaskParser.parse(
            """
            {"found": true, "tasks": [
              {"description": "Pagar boleto", "due_date": "2020-01-01", "confidence": 0.9},
              {"description": "Renovar contrato", "due_date": "2030-01-01", "confidence": 0.9}
            ]}
            """.trimIndent(),
            today,
        )

        assertThat(tasks).hasSize(2)
        assertThat(tasks?.map { it.dueDate }).isEqualTo(listOf(null, null))
    }

    @Test
    fun `should keep at most five tasks`() {
        val items = (1..8).joinToString(",") {
            """{"description": "Tarefa $it", "due_date": null, "confidence": 0.9}"""
        }

        val tasks = TaskParser.parse("""{"found": true, "tasks": [$items]}""", today)

        assertThat(tasks).hasSize(TaskParser.MAX_TASKS)
    }

    @Test
    fun `should handle an unreadable answer`() {
        assertThat(TaskParser.parse("not json", today)).isNull()
    }
}
