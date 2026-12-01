package net.thunderbird.feature.ai.internal.signature

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import net.thunderbird.feature.mail.message.signature.SignatureOption
import org.junit.Test

class SignatureSuggestionParserTest {

    private val options = listOf(
        SignatureOption("padrao", "Padrão"),
        SignatureOption("curta", "Curta"),
        SignatureOption("interna", "Interna"),
    )

    @Test
    fun `should accept the exact id`() {
        assertThat(SignatureSuggestionParser.parse("interna", options)).isEqualTo(options[2])
    }

    @Test
    fun `should accept the exact name`() {
        assertThat(SignatureSuggestionParser.parse("Curta", options)).isEqualTo(options[1])
    }

    @Test
    fun `should accept a name inside a code block`() {
        assertThat(SignatureSuggestionParser.parse("```text\nInterna\n```", options)).isEqualTo(options[2])
    }

    @Test
    fun `should accept the name in a different case inside a sentence`() {
        assertThat(SignatureSuggestionParser.parse("A melhor opção é a CURTA.", options)).isEqualTo(options[1])
    }

    @Test
    fun `should prefer the longest name when one contains the other`() {
        val long = listOf(SignatureOption("a", "Curta"), SignatureOption("b", "Curta interna"))
        assertThat(SignatureSuggestionParser.parse("Curta interna", long)).isEqualTo(long[1])
    }

    @Test
    fun `should return null for an unknown or empty answer`() {
        assertThat(SignatureSuggestionParser.parse("não sei", options)).isNull()
        assertThat(SignatureSuggestionParser.parse("", options)).isNull()
    }

    @Test
    fun `should return null when there are no options`() {
        assertThat(SignatureSuggestionParser.parse("interna", emptyList())).isNull()
    }
}
