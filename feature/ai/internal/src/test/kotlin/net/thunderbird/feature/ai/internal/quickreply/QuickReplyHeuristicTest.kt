package net.thunderbird.feature.ai.internal.quickreply

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.Test

class QuickReplyHeuristicTest {

    @Test
    fun `should suggest when the message has a question mark`() {
        val result = QuickReplyHeuristic.shouldSuggest(
            subject = "Reunião",
            text = "Você consegue revisar o contrato?",
            senderAddress = "ana@example.com",
            selfAddresses = listOf("me@example.com"),
        )

        assertThat(result).isTrue()
    }

    @Test
    fun `should suggest when the message contains a request phrase`() {
        val result = QuickReplyHeuristic.shouldSuggest(
            subject = "Orçamento",
            text = "Por favor confirme o valor até amanhã.",
            senderAddress = "ana@example.com",
            selfAddresses = listOf("me@example.com"),
        )

        assertThat(result).isTrue()
    }

    @Test
    fun `should suggest when only the subject has a question`() {
        val result = QuickReplyHeuristic.shouldSuggest(
            subject = "Podemos fechar hoje?",
            text = "Segue a proposta em anexo.",
            senderAddress = "ana@example.com",
            selfAddresses = listOf("me@example.com"),
        )

        assertThat(result).isTrue()
    }

    @Test
    fun `should not suggest for a neutral statement`() {
        val result = QuickReplyHeuristic.shouldSuggest(
            subject = "Relatório mensal",
            text = "Segue o relatório em anexo.",
            senderAddress = "ana@example.com",
            selfAddresses = listOf("me@example.com"),
        )

        assertThat(result).isFalse()
    }

    @Test
    fun `should not suggest for a blank message`() {
        val result = QuickReplyHeuristic.shouldSuggest(
            subject = null,
            text = "   ",
            senderAddress = "ana@example.com",
            selfAddresses = emptyList(),
        )

        assertThat(result).isFalse()
    }

    @Test
    fun `should not suggest for an automated sender`() {
        val result = QuickReplyHeuristic.shouldSuggest(
            subject = "Sua fatura chegou?",
            text = "Confirme o pagamento da fatura?",
            senderAddress = "no-reply@example.com",
            selfAddresses = listOf("me@example.com"),
        )

        assertThat(result).isFalse()
    }

    @Test
    fun `should not suggest when the sender is the user`() {
        val result = QuickReplyHeuristic.shouldSuggest(
            subject = "Enviado",
            text = "Você recebeu?",
            senderAddress = "me@example.com",
            selfAddresses = listOf("ME@example.com"),
        )

        assertThat(result).isFalse()
    }
}
