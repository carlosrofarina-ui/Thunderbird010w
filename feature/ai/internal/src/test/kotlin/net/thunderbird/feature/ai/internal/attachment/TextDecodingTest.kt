package net.thunderbird.feature.ai.internal.attachment

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class TextDecodingTest {

    @Test
    fun `should decode UTF-8 text with accents`() {
        assertThat(TextDecoding.decode("Ação".toByteArray(Charsets.UTF_8))).isEqualTo("Ação")
    }

    @Test
    fun `should fall back to Windows-1252 when the bytes are not UTF-8`() {
        assertThat(TextDecoding.decode(byteArrayOf(0xE7.toByte()))).isEqualTo("ç")
    }

    @Test
    fun `should remove the UTF-8 byte order mark`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Nota".toByteArray(Charsets.UTF_8)

        assertThat(TextDecoding.decode(bytes)).isEqualTo("Nota")
    }
}
