package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class TaskPrefilterTest {

    private val testSubject = TaskPrefilter()

    private fun evaluate(
        subject: String,
        preview: String = "",
        email: String = "pessoa@empresa.com.br",
    ) = testSubject.evaluate(TaskPrefilterInput("Pessoa", email, subject, preview))

    @Test
    fun `should accept a polite request in Portuguese`() {
        assertThat(evaluate("Por favor, envie o relatório até sexta").isCandidate).isTrue()
    }

    @Test
    fun `should accept a request with a deadline in English`() {
        assertThat(evaluate("Could you review this document by Friday?").isCandidate).isTrue()
    }

    @Test
    fun `should accept a message that says it is a task`() {
        assertThat(evaluate("Tarefa: enviar proposta comercial").isCandidate).isTrue()
    }

    @Test
    fun `should accept a task written without accents`() {
        assertThat(evaluate("Revisao pendente: contrato do cliente").isCandidate).isTrue()
    }

    @Test
    fun `should reject marketing without a request`() {
        assertThat(evaluate("Aproveite a promoção de Natal com 50% de desconto").isCandidate).isFalse()
    }

    @Test
    fun `should reject an order confirmation without an action`() {
        assertThat(evaluate("Seu pedido foi enviado e chegará amanhã").isCandidate).isFalse()
    }

    @Test
    fun `should let an ignored sender win over everything else`() {
        val prefilter = TaskPrefilter(ignoredSenders = setOf("spam.com"))

        val result = prefilter.evaluate(
            TaskPrefilterInput("Spam", "x@spam.com", "Por favor, envie o relatório", ""),
        )

        assertThat(result.isCandidate).isFalse()
        assertThat(result.reason).isEqualTo(BillPrefilterReason.IgnoredSender)
    }

    @Test
    fun `should need fewer signals from an allowed sender`() {
        val prefilter = TaskPrefilter(allowedSenders = setOf("empresa.com.br"))

        val result = prefilter.evaluate(
            TaskPrefilterInput("Pessoa", "x@empresa.com.br", "Por favor, veja isto", ""),
        )

        assertThat(result.isCandidate).isTrue()
        assertThat(result.reason).isEqualTo(BillPrefilterReason.AllowedSender)
    }
}
