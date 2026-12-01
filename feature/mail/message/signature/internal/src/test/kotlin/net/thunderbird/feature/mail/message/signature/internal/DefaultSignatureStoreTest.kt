package net.thunderbird.feature.mail.message.signature.internal

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureRule
import org.junit.Test

class DefaultSignatureStoreTest {

    private val backend = TestConfigBackend()
    private var nextId = 0
    private val testSubject = DefaultSignatureStore(
        configStore = DefaultSignatureConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
        idGenerator = { "id-${nextId++}" },
    )

    @Test
    fun `should keep the catalog of each account apart`() {
        val first = catalog(name = "Completa")
        val second = catalog(name = "Interna")

        testSubject.saveCatalog("account-1", first)
        testSubject.saveCatalog("account-2", second)

        assertThat(testSubject.getCatalog("account-1")).isEqualTo(first)
        assertThat(testSubject.getCatalog("account-2")).isEqualTo(second)
        assertThat(testSubject.getCatalog("account-3")).isEqualTo(SignatureCatalog())
    }

    @Test
    fun `should preserve html, rules and defaults`() {
        val catalog = SignatureCatalog(
            signatures = listOf(Signature(id = "a", name = "Completa", body = "<b>Ana</b>", isHtml = true)),
            rules = listOf(SignatureRule(id = "r", domain = "empresa.com.br", signatureId = "a")),
            newMessageSignatureId = "a",
            replySignatureId = "a",
            aiSuggestEnabled = true,
            migratedIdentityEmails = setOf("ana@x.com"),
        )

        testSubject.saveCatalog("account-1", catalog)

        assertThat(testSubject.getCatalog("account-1")).isEqualTo(catalog)
    }

    @Test
    fun `should generate a new id each time`() {
        val first = testSubject.newId()
        val second = testSubject.newId()

        assertThat(first).isNotNull()
        assertThat(second).isNotNull()
        assertThat(first).isEqualTo("id-0")
        assertThat(second).isEqualTo("id-1")
    }

    private fun catalog(name: String) = SignatureCatalog(
        signatures = listOf(Signature(id = "a", name = name, body = "Ana")),
    )
}

class SignatureConfigCodecTest {

    @Test
    fun `should survive accents, line breaks and html`() {
        val body = "<p>Olá, João!</p>\n<p>Atenciosamente,<br>Ana</p>"
        val catalogs = mapOf(
            "account-1" to SignatureCatalog(
                signatures = listOf(Signature("a", "Completa", body, isHtml = true, sourceIdentityEmail = "ana@x.com")),
                rules = listOf(SignatureRule("r", "empresa.com.br", "a")),
                newMessageSignatureId = "a",
                aiSuggestEnabled = true,
                migratedIdentityEmails = setOf("ana@x.com"),
            ),
        )

        val decoded = SignatureCatalogCodec.decode(SignatureCatalogCodec.encode(catalogs))

        assertThat(decoded).isEqualTo(catalogs)
        assertThat(decoded.getValue("account-1").signatures.single().body).isEqualTo(body)
    }

    @Test
    fun `should ignore invalid json without throwing`() {
        assertThat(SignatureCatalogCodec.decode("not json")).isEqualTo(emptyMap())
        assertThat(SignatureCatalogCodec.decode("""{"accounts":{"a":{"signatures":"x"}}}"""))
            .isEqualTo(mapOf("a" to SignatureCatalog()))
    }

    @Test
    fun `should ignore a signature without an id`() {
        val decoded = SignatureCatalogCodec.decode(
            """{"accounts":{"a":{"signatures":[{"name":"X","body":"y"}],"rules":[]}}}""",
        )

        assertThat(decoded.getValue("a").signatures).isEqualTo(emptyList<Signature>())
    }

    @Test
    fun `should keep the account id as a key`() {
        val decoded = SignatureCatalogCodec.decode(SignatureCatalogCodec.encode(mapOf("a@b.com" to SignatureCatalog())))

        assertThat(decoded.keys).contains("a@b.com")
    }
}
