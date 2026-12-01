package net.thunderbird.feature.mail.message.signature

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class SignatureResolverTest {

    private val identitySignature = Signature(
        id = "padrao",
        name = "Padrão",
        body = "Ana",
        sourceIdentityEmail = "ana@x.com",
    )
    private val short = Signature(id = "curta", name = "Curta", body = "Ana")
    private val internal = Signature(id = "interna", name = "Interna", body = "Ana - Empresa")

    private val catalog = SignatureCatalog(
        signatures = listOf(identitySignature, short, internal),
        rules = listOf(SignatureRule(id = "rule", domain = "empresa.com.br", signatureId = internal.id)),
        newMessageSignatureId = short.id,
        replySignatureId = short.id,
    )

    @Test
    fun `should use the migrated identity signature for a new message without a rule`() {
        val request = SignatureRequest(
            isReply = false,
            identityEmail = "ana@x.com",
            recipients = listOf("cliente@gmail.com"),
            subject = "Olá",
        )

        val result = SignatureResolver.resolve(catalog, request) as SignatureResolution.Resolved

        assertThat(result.signature).isEqualTo(short)
        assertThat(result.source).isEqualTo(SignatureSource.NewMessageDefault)
    }

    @Test
    fun `should use the short signature when replying without a rule`() {
        val request = SignatureRequest(
            isReply = true,
            identityEmail = "ana@x.com",
            recipients = listOf("cliente@gmail.com"),
            subject = "Re: Olá",
        )

        val result = SignatureResolver.resolve(catalog, request) as SignatureResolution.Resolved

        assertThat(result.signature).isEqualTo(short)
        assertThat(result.source).isEqualTo(SignatureSource.ReplyDefault)
    }

    @Test
    fun `should use the migrated identity signature when the catalogue has no default`() {
        val request = SignatureRequest(
            isReply = false,
            identityEmail = "ana@x.com",
            recipients = emptyList(),
            subject = "",
        )

        val result = SignatureResolver.resolve(
            catalog.copy(newMessageSignatureId = null, replySignatureId = null),
            request,
        ) as SignatureResolution.Resolved

        assertThat(result.signature).isEqualTo(identitySignature)
        assertThat(result.source).isEqualTo(SignatureSource.IdentityDefault)
    }

    @Test
    fun `should use the domain rule for an address of the company`() {
        val request = SignatureRequest(
            isReply = false,
            identityEmail = "ana@x.com",
            recipients = listOf("fulano@empresa.com.br"),
            subject = "Olá",
        )

        val result = SignatureResolver.resolve(catalog, request) as SignatureResolution.Resolved

        assertThat(result.signature).isEqualTo(internal)
        assertThat(result.source).isEqualTo(SignatureSource.DomainRule)
    }

    @Test
    fun `should use the domain rule in a reply and for subdomains`() {
        val request = SignatureRequest(
            isReply = true,
            identityEmail = "ana@x.com",
            recipients = listOf("RH <rh.empresa.com.br@empresa.com.br>", "contato@sub.empresa.com.br"),
            subject = "Re: Olá",
        )

        val result = SignatureResolver.resolve(catalog, request) as SignatureResolution.Resolved

        assertThat(result.signature).isEqualTo(internal)
        assertThat(result.source).isEqualTo(SignatureSource.DomainRule)
    }

    @Test
    fun `should not match a domain that merely contains the rule`() {
        assertThat(SignatureResolver.matchesDomain("empresa.com.br", "ana@empresa.com.br.evil.com")).isEqualTo(false)
        assertThat(SignatureResolver.matchesDomain("empresa.com.br", "ana@outra.com")).isEqualTo(false)
    }

    @Test
    fun `should normalize the domain written with at sign and capitals`() {
        assertThat(SignatureResolver.matchesDomain("@EMPRESA.COM.BR", "ana@Empresa.com.BR")).isEqualTo(true)
        assertThat(SignatureResolver.domainOf("@Empresa.com.br")).isEqualTo("empresa.com.br")
    }

    @Test
    fun `should ignore a rule that points to a deleted signature`() {
        val broken = catalog.copy(rules = listOf(SignatureRule(id = "r", domain = "empresa.com.br", signatureId = "x")))

        val result = SignatureResolver.resolve(
            broken,
            SignatureRequest(false, "ana@x.com", listOf("fulano@empresa.com.br"), "Olá"),
        ) as SignatureResolution.Resolved

        assertThat(result.signature).isEqualTo(short)
    }

    @Test
    fun `should not match invalid recipient addresses`() {
        assertThat(SignatureResolver.matchesDomain("empresa.com.br", "")).isEqualTo(false)
        assertThat(SignatureResolver.matchesDomain("empresa.com.br", "sem-arroba")).isEqualTo(false)
        assertThat(SignatureResolver.domainOf("sem-arroba")).isNull()
        assertThat(SignatureResolver.domainOf("")).isNull()
    }

    @Test
    fun `should return none for an empty catalogue`() {
        val result = SignatureResolver.resolve(
            SignatureCatalog(),
            SignatureRequest(false, "ana@x.com", listOf("a@b.com"), "Olá"),
        )

        assertThat(result).isEqualTo(SignatureResolution.None)
    }
}
