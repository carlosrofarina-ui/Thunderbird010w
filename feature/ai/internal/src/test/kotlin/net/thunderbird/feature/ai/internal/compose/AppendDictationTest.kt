package net.thunderbird.feature.ai.internal.compose

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class AppendDictationTest {

    @Test
    fun `should use dictated text when the field is blank`() {
        assertThat(appendDictation("  ", "olá")).isEqualTo("olá")
    }

    @Test
    fun `should append dictated text after existing text with one space`() {
        assertThat(appendDictation("Peça desculpas ", "pelo atraso")).isEqualTo("Peça desculpas pelo atraso")
    }
}
