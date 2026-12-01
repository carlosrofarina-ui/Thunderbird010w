package net.thunderbird.feature.ai.internal.thread

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class ThreadSummaryParserTest {

    @Test
    fun `should read the four sections`() {
        val raw = """
            [SUMMARY]
            A equipe aprovou o orçamento.
            [DECISIONS]
            - Lançar na sexta
            [PENDING]
            - Enviar as notas fiscais
            [OWNERS]
            - Ana: notas fiscais
        """.trimIndent()

        val result = ThreadSummaryParser.parse(raw)

        assertThat(result.summary).isEqualTo("A equipe aprovou o orçamento.")
        assertThat(result.decisions).isEqualTo("- Lançar na sexta")
        assertThat(result.pending).isEqualTo("- Enviar as notas fiscais")
        assertThat(result.owners).isEqualTo("- Ana: notas fiscais")
    }

    @Test
    fun `should leave missing sections empty`() {
        val result = ThreadSummaryParser.parse("[SUMMARY]\nTudo certo.")

        assertThat(result.summary).isEqualTo("Tudo certo.")
        assertThat(result.decisions).isEqualTo("")
        assertThat(result.pending).isEqualTo("")
        assertThat(result.owners).isEqualTo("")
    }

    @Test
    fun `should keep the whole answer as the summary when there are no markers`() {
        val result = ThreadSummaryParser.parse("  A conversa foi sobre o orçamento.  ")

        assertThat(result.summary).isEqualTo("A conversa foi sobre o orçamento.")
        assertThat(result.decisions).isEqualTo("")
        assertThat(result.pending).isEqualTo("")
        assertThat(result.owners).isEqualTo("")
    }

    @Test
    fun `should accept a marker with its content on the same line`() {
        val result = ThreadSummaryParser.parse("[SUMMARY] Tudo certo.\n[OWNERS] Ana: relatório")

        assertThat(result.summary).isEqualTo("Tudo certo.")
        assertThat(result.owners).isEqualTo("Ana: relatório")
    }

    @Test
    fun `should accept the section names in Portuguese`() {
        val raw = """
            [RESUMO]
            Tudo certo.
            [DECISÕES]
            - Lançar
            [PENDÊNCIAS]
            - Enviar
            [RESPONSÁVEIS]
            - Ana: enviar
        """.trimIndent()

        val result = ThreadSummaryParser.parse(raw)

        assertThat(result.summary).isEqualTo("Tudo certo.")
        assertThat(result.decisions).isEqualTo("- Lançar")
        assertThat(result.pending).isEqualTo("- Enviar")
        assertThat(result.owners).isEqualTo("- Ana: enviar")
    }
}
