package net.thunderbird.feature.mail.message.composer.recipient

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test

class NoReplyAddressTest {

    @Test
    fun `should recognize no-reply addresses`() {
        listOf(
            "no-reply@escempreendimentos.com.br",
            "noreply@example.com",
            "NoReply@Example.com",
            "no_reply@example.com",
            "no.reply@example.com",
            "no-reply+billing@example.com",
            "donotreply@example.com",
            "do-not-reply@example.com",
            "Do.Not.Reply@example.com",
            "nao-responda@example.com.br",
            "naoresponda@example.com.br",
            "não-responda@example.com.br",
            "nao-responder@example.com.br",
        ).forEach { address ->
            assertThat(NoReplyAddress.isNoReply(address), name = address).isTrue()
        }
    }

    @Test
    fun `should not flag ordinary addresses`() {
        listOf(
            "carlos.farina@escempreendimentos.com.br",
            "reply@example.com",
            "norma@example.com",
            "nora.reply@example.com",
            "support@noreply.example.com",
            "",
            "no-reply",
        ).forEach { address ->
            assertThat(NoReplyAddress.isNoReply(address), name = address).isFalse()
        }
    }

    @Test
    fun `should not flag a missing address`() {
        assertThat(NoReplyAddress.isNoReply(null)).isFalse()
    }

    @Test
    fun `should find the first no-reply address in a list`() {
        val result = NoReplyAddress.findNoReply(
            listOf("ana@example.com", "no-reply@example.com", "noreply@other.com"),
        )

        assertThat(result).isEqualTo("no-reply@example.com")
    }

    @Test
    fun `should find nothing when every address is ordinary`() {
        assertThat(NoReplyAddress.findNoReply(listOf("ana@example.com", "bia@example.com"))).isNull()
    }
}
