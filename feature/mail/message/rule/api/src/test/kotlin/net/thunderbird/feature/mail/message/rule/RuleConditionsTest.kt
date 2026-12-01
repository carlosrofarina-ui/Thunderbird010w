package net.thunderbird.feature.mail.message.rule

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.Test

class RuleConditionsTest {

    @Test
    fun `should match a sender address exactly`() {
        val conditions = RuleConditions(senders = listOf("billing@fornecedor.com"))

        assertThat(conditions.matches(message(senderEmail = "billing@fornecedor.com"))).isTrue()
        assertThat(conditions.matches(message(senderEmail = "other@fornecedor.com"))).isFalse()
    }

    @Test
    fun `should match a sender domain and its subdomains`() {
        val conditions = RuleConditions(senders = listOf("fornecedor.com"))

        assertThat(conditions.matches(message(senderEmail = "x@fornecedor.com"))).isTrue()
        assertThat(conditions.matches(message(senderEmail = "x@mail.fornecedor.com"))).isTrue()
        assertThat(conditions.matches(message(senderEmail = "x@other.com"))).isFalse()
    }

    @Test
    fun `should match a subject word without case or accent`() {
        val conditions = RuleConditions(subjectWords = listOf("NOTA FISCAL"))

        assertThat(conditions.matches(message(subject = "Sua nota fiscal chegou"))).isTrue()
        assertThat(conditions.matches(message(subject = "Sua nóta fiscál chegou"))).isTrue()
        assertThat(conditions.matches(message(subject = "Seu boleto chegou"))).isFalse()
    }

    @Test
    fun `should match the attachment flag only when it is set`() {
        val conditions = RuleConditions(hasAttachment = true)

        assertThat(conditions.matches(message(hasAttachments = true))).isTrue()
        assertThat(conditions.matches(message(hasAttachments = false))).isFalse()
    }

    @Test
    fun `should not be usable without any condition`() {
        assertThat(RuleConditions().isUsable).isFalse()
        assertThat(RuleConditions(senders = listOf("x@y.com")).isUsable).isTrue()
        assertThat(RuleConditions(semanticCategory = "boleto").isUsable).isTrue()
    }

    @Test
    fun `should require every set deterministic condition`() {
        val conditions = RuleConditions(
            senders = listOf("fornecedor.com"),
            subjectWords = listOf("boleto"),
            hasAttachment = true,
        )

        assertThat(conditions.matches(message(subject = "Seu boleto", hasAttachments = true))).isTrue()
        assertThat(conditions.matches(message(subject = "Seu boleto", hasAttachments = false))).isFalse()
        assertThat(conditions.matches(message(subject = "Outro assunto", hasAttachments = true))).isFalse()
    }
}
