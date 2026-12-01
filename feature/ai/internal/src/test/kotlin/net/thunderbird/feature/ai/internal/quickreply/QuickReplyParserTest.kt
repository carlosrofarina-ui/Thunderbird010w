package net.thunderbird.feature.ai.internal.quickreply

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import kotlin.test.Test

class QuickReplyParserTest {

    @Test
    fun `should keep at most three suggestions`() {
        val output = """["Sim, confirmo.", "Vou verificar.", "Obrigado.", "Até amanhã."]"""

        val result = QuickReplyParser.parse(output)

        assertThat(result).containsExactly("Sim, confirmo.", "Vou verificar.", "Obrigado.")
    }

    @Test
    fun `should tolerate a code fence and surrounding prose`() {
        val output = """
            Claro, aqui estão as respostas:
            ```json
            ["Posso sim.", "Confirmado."]
            ```
            Espero ter ajudado.
        """.trimIndent()

        val result = QuickReplyParser.parse(output)

        assertThat(result).containsExactly("Posso sim.", "Confirmado.")
    }

    @Test
    fun `should drop non strings, blanks and duplicates`() {
        val output = """["Ok", 42, "  ", "Ok", null, "  Claro  "]"""

        val result = QuickReplyParser.parse(output)

        assertThat(result).containsExactly("Ok", "Claro")
    }

    @Test
    fun `should return empty for output without an array`() {
        assertThat(QuickReplyParser.parse("Não consigo sugerir respostas agora.")).isEmpty()
        assertThat(QuickReplyParser.parse("")).isEmpty()
        assertThat(QuickReplyParser.parse("[not json]")).isEmpty()
    }

    @Test
    fun `should cap each suggestion at three hundred characters`() {
        val long = "a".repeat(400)

        val result = QuickReplyParser.parse("""["$long"]""")

        assertThat(result.single().length).isEqualTo(300)
    }
}
