package net.thunderbird.feature.mail.message.composer.review

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import net.thunderbird.feature.mail.message.composer.review.SendReviewChecker.Issue
import org.junit.Test

class SendReviewCheckerTest {

    @Test
    fun `should flag forgotten attachment in portuguese`() {
        val result = SendReviewChecker.review("Oi", "Segue em anexo o relatório.", hasAttachments = false)
        assertThat(result).containsExactly(Issue.FORGOTTEN_ATTACHMENT)
    }

    @Test
    fun `should flag forgotten attachment in english`() {
        val result = SendReviewChecker.review("Hi", "Please find the file Attached below.", hasAttachments = false)
        assertThat(result).containsExactly(Issue.FORGOTTEN_ATTACHMENT)
    }

    @Test
    fun `should ignore accents and case`() {
        val result = SendReviewChecker.review("Oi", "ANEXÓ? não. mas ANEXADO sim", hasAttachments = false)
        assertThat(result).containsExactly(Issue.FORGOTTEN_ATTACHMENT)
    }

    @Test
    fun `should not flag when there is an attachment`() {
        assertThat(SendReviewChecker.review("Oi", "Segue anexo.", hasAttachments = true)).isEmpty()
    }

    @Test
    fun `should ignore attachment word inside quoted lines`() {
        val body = "Ok, obrigado.\n\n> Segue anexo o contrato\n> abraço"
        assertThat(SendReviewChecker.review("Re: x", body, hasAttachments = false)).isEmpty()
    }

    @Test
    fun `should ignore text after wrote header`() {
        val body = "Thanks!\n\nOn Mon, 3 Nov 2025, Ana wrote:\nsee attached file"
        assertThat(SendReviewChecker.review("Re: x", body, hasAttachments = false)).isEmpty()
    }

    @Test
    fun `should ignore text after escreveu header`() {
        val body = "Valeu!\nEm seg., 3 de nov. de 2025, Ana escreveu:\nsegue em anexo"
        assertThat(SendReviewChecker.review("Re: x", body, hasAttachments = false)).isEmpty()
    }

    @Test
    fun `should not match words that only contain the term`() {
        assertThat(SendReviewChecker.review("Oi", "Vamos anexar depois? Reanexo nada.", false)).isEmpty()
    }

    @Test
    fun `should flag empty subject`() {
        assertThat(SendReviewChecker.review("  ", "Olá", false)).containsExactly(Issue.EMPTY_SUBJECT)
        assertThat(SendReviewChecker.review(null, "Olá", false)).containsExactly(Issue.EMPTY_SUBJECT)
    }

    @Test
    fun `should flag empty body`() {
        assertThat(SendReviewChecker.review("Oi", " \n ", false)).containsExactly(Issue.EMPTY_BODY)
        assertThat(SendReviewChecker.review("Oi", "> só citação", false)).containsExactly(Issue.EMPTY_BODY)
    }

    @Test
    fun `should report several problems at once`() {
        val result = SendReviewChecker.review("", "", false)
        assertThat(result).containsExactly(Issue.EMPTY_SUBJECT, Issue.EMPTY_BODY)
    }
}
