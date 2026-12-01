package net.thunderbird.feature.mail.message.signature.internal

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureIdentity
import org.junit.Test

class SignatureMigrationTest {

    private var nextId = 0
    private val newId = { "signature-${nextId++}" }

    @Test
    fun `should turn the current identity signature into the default`() {
        val identity = SignatureIdentity(email = "Ana@X.com", signature = "<b>Ana</b>", isHtml = true)

        val result = SignatureMigration.migrate(SignatureCatalog(), listOf(identity), newId)

        val signature = result.signatures.single()
        assertThat(signature.name).isEqualTo("Padrão")
        assertThat(signature.body).isEqualTo("<b>Ana</b>")
        assertThat(signature.isHtml).isEqualTo(true)
        assertThat(signature.sourceIdentityEmail).isEqualTo("ana@x.com")
        assertThat(result.newMessageSignatureId).isNull()
        assertThat(result.replySignatureId).isNull()
        assertThat(result.migratedIdentityEmails).isEqualTo(setOf("ana@x.com"))
    }

    @Test
    fun `should not duplicate a signature when running twice`() {
        val identity = SignatureIdentity(email = "ana@x.com", signature = "Ana", isHtml = false)
        val first = SignatureMigration.migrate(SignatureCatalog(), listOf(identity), newId)

        val second = SignatureMigration.migrate(first, listOf(identity), newId)

        assertThat(second).isEqualTo(first)
    }

    @Test
    fun `should preserve the signature of every identity`() {
        val identities = listOf(
            SignatureIdentity(email = "ana@x.com", signature = "Ana", isHtml = false),
            SignatureIdentity(email = "bia@x.com", signature = "Bia", isHtml = false),
        )

        val result = SignatureMigration.migrate(SignatureCatalog(), identities, newId)

        assertThat(result.signatures.map { it.name }).isEqualTo(listOf("Padrão", "Padrão (bia@x.com)"))
        assertThat(result.signatures.map { it.body }).isEqualTo(listOf("Ana", "Bia"))
    }

    @Test
    fun `should mark an identity without a signature without creating an empty one`() {
        val identity = SignatureIdentity(email = "ana@x.com", signature = null, isHtml = false)

        val result = SignatureMigration.migrate(SignatureCatalog(), listOf(identity), newId)

        assertThat(result.signatures).isEqualTo(emptyList<net.thunderbird.feature.mail.message.signature.Signature>())
        assertThat(result.migratedIdentityEmails).isEqualTo(setOf("ana@x.com"))
    }

    @Test
    fun `should not turn an unused identity signature into the default`() {
        val identity = SignatureIdentity(
            email = "ana@x.com",
            signature = "Ana",
            isHtml = false,
            isUsed = false,
        )

        val result = SignatureMigration.migrate(SignatureCatalog(), listOf(identity), newId)

        assertThat(result.signatures).isEqualTo(emptyList<net.thunderbird.feature.mail.message.signature.Signature>())
        assertThat(result.migratedIdentityEmails).isEqualTo(setOf("ana@x.com"))
    }

    @Test
    fun `should keep signatures and rules that already exist`() {
        val existing = SignatureCatalog(
            signatures = listOf(net.thunderbird.feature.mail.message.signature.Signature("x", "Completa", "X")),
            rules = listOf(
                net.thunderbird.feature.mail.message.signature.SignatureRule("r", "empresa.com.br", "x"),
            ),
        )

        val result = SignatureMigration.migrate(
            existing,
            listOf(SignatureIdentity("ana@x.com", "Ana", false)),
            newId,
        )

        assertThat(result.signatures.first()).isEqualTo(existing.signatures.first())
        assertThat(result.rules).isEqualTo(existing.rules)
        assertThat(result.signatures.size).isEqualTo(2)
    }
}
