package net.thunderbird.feature.mail.message.signature

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test

class SignatureSendIdentityTest {

    @Test
    fun `should send the resolved html signature`() {
        val result = SignatureSendIdentity.apply(
            SignatureResolution.Resolved(
                Signature("a", "Interna", "<b>Ana</b>", isHtml = true),
                SignatureSource.DomainRule,
            ),
        )

        assertThat(result).isEqualTo(SignatureSendState(useSignature = true, isHtml = true))
    }

    @Test
    fun `should send the resolved plain text signature`() {
        val result = SignatureSendIdentity.apply(
            SignatureResolution.Resolved(Signature("a", "Curta", "Ana"), SignatureSource.ReplyDefault),
        )

        assertThat(result).isEqualTo(SignatureSendState(useSignature = true, isHtml = false))
    }

    @Test
    fun `should not send a signature when there is none`() {
        assertThat(SignatureSendIdentity.apply(SignatureResolution.None).useSignature).isFalse()
    }
}

class SignatureChipStateFactoryTest {

    private val catalog = SignatureCatalog(
        signatures = listOf(
            Signature("a", "Padrão", "Ana"),
            Signature("b", "Curta", "Ana"),
        ),
    )

    @Test
    fun `should mark an ai suggestion`() {
        val state = SignatureChipStateFactory.from(
            resolution = SignatureResolution.Resolved(catalog.signatures[1], SignatureSource.AiSuggestion),
            catalog = catalog,
            canSuggest = true,
            isSuggesting = false,
        )

        assertThat(state.currentName).isEqualTo("Curta")
        assertThat(state.isAiSuggested).isTrue()
        assertThat(state.options.map { it.name }).isEqualTo(listOf("Padrão", "Curta"))
        assertThat(state.canSuggest).isTrue()
    }

    @Test
    fun `should mark a contextual choice as automatic`() {
        val state = SignatureChipStateFactory.from(
            resolution = SignatureResolution.Resolved(catalog.signatures[0], SignatureSource.IdentityDefault),
            catalog = catalog,
            canSuggest = false,
            isSuggesting = false,
        )

        assertThat(state.isAutomatic).isTrue()
        assertThat(state.isAiSuggested).isFalse()
    }

    @Test
    fun `should show no current signature when none resolves`() {
        val state = SignatureChipStateFactory.from(
            SignatureResolution.None,
            catalog,
            canSuggest = false,
            isSuggesting = false,
        )

        assertThat(state.currentName).isNull()
        assertThat(state.isAutomatic).isFalse()
        assertThat(state.options.size).isEqualTo(2)
    }
}
