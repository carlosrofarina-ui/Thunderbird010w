package net.thunderbird.feature.mail.message.signature.internal

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureAiRequest
import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureIdentity
import net.thunderbird.feature.mail.message.signature.SignatureOption
import net.thunderbird.feature.mail.message.signature.SignatureResolution
import net.thunderbird.feature.mail.message.signature.SignatureRule
import net.thunderbird.feature.mail.message.signature.SignatureSource
import net.thunderbird.feature.mail.message.signature.SignatureStore
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSignatureComposerTest {

    private val short = Signature("curta", "Curta", "Ana")
    private val internal = Signature("interna", "Interna", "Ana - Empresa")
    private val identity = Signature("padrao", "Padrão", "Ana", sourceIdentityEmail = "ana@x.com")
    private val store = FakeSignatureStore(
        SignatureCatalog(
            signatures = listOf(identity, short, internal),
            rules = listOf(SignatureRule("rule", "empresa.com.br", internal.id)),
            replySignatureId = short.id,
            newMessageSignatureId = short.id,
            aiSuggestEnabled = true,
        ),
    )
    private val suggester = FakeSignatureAiSuggester()
    private val testSubject = DefaultSignatureComposer(
        store = store,
        aiSuggester = suggester,
        scope = TestScope(UnconfinedTestDispatcher()),
    )

    @Test
    fun `should migrate the identities when preparing`() {
        testSubject.prepare("account", listOf(SignatureIdentity("bia@x.com", "Bia", false)))

        val signatures = store.catalog.signatures
        assertThat(signatures.any { it.body == "Bia" && it.sourceIdentityEmail == "bia@x.com" }).isEqualTo(true)
    }

    @Test
    fun `should resolve the domain rule without calling the ai`() {
        val result = testSubject.resolve(
            accountId = "account",
            identityEmail = "ana@x.com",
            isReply = false,
            recipients = listOf("fulano@empresa.com.br"),
            subject = "Olá",
        ) as SignatureResolution.Resolved

        assertThat(result.signature).isEqualTo(internal)
        assertThat(result.source).isEqualTo(SignatureSource.DomainRule)
    }

    @Test
    fun `should not ask the ai when a domain rule already matches`() {
        var result: SignatureResolution? = null

        testSubject.requestSuggestion(
            "account",
            "ana@x.com",
            isReply = false,
            recipients = listOf("fulano@empresa.com.br"),
            subject = "Olá",
        ) {
            result = it
        }

        assertThat(result).isEqualTo(SignatureResolution.None)
        assertThat(suggester.calls).isEqualTo(0)
    }

    @Test
    fun `should ask the ai only with domains and subject`() {
        var result: SignatureResolution? = null
        suggester.suggestion = SignatureOption(internal.id, internal.name)

        testSubject.requestSuggestion("account", "ana@x.com", false, listOf("fulano@gmail.com"), "Orçamento") {
            result = it
        }

        val resolved = result as SignatureResolution.Resolved
        assertThat(resolved.signature).isEqualTo(internal)
        assertThat(resolved.source).isEqualTo(SignatureSource.AiSuggestion)
        assertThat(suggester.lastRequest?.domains).isEqualTo(listOf("gmail.com"))
        assertThat(suggester.lastRequest?.subject).isEqualTo("Orçamento")
        assertThat(suggester.lastRequest?.options?.map { it.name }).isEqualTo(listOf("Padrão", "Curta", "Interna"))
    }

    @Test
    fun `should keep the default when the ai answers an unknown signature`() {
        var result: SignatureResolution? = null
        suggester.suggestion = SignatureOption("nope", "Inexistente")

        testSubject.requestSuggestion("account", "ana@x.com", false, listOf("a@gmail.com"), "Olá") {
            result = it
        }

        assertThat(result).isEqualTo(SignatureResolution.None)
    }

    @Test
    fun `should keep the default when the ai fails`() {
        var result: SignatureResolution? = null
        suggester.failure = IllegalStateException("boom")
        suggester.suggestion = SignatureOption(internal.id, internal.name)

        testSubject.requestSuggestion("account", "ana@x.com", false, listOf("a@gmail.com"), "Olá") {
            result = it
        }

        assertThat(result).isEqualTo(SignatureResolution.None)
    }

    @Test
    fun `should not ask the ai without consent`() {
        suggester.consent = false
        var result: SignatureResolution? = null

        assertThat(testSubject.canSuggest("account")).isEqualTo(false)
        testSubject.requestSuggestion("account", "ana@x.com", false, listOf("a@gmail.com"), "Olá") {
            result = it
        }

        assertThat(result).isEqualTo(SignatureResolution.None)
        assertThat(suggester.calls).isEqualTo(0)
    }

    private class FakeSignatureStore(var catalog: SignatureCatalog) : SignatureStore {
        private var nextId = 0
        override fun getCatalog(accountId: String): SignatureCatalog = catalog
        override fun saveCatalog(accountId: String, catalog: SignatureCatalog) {
            this.catalog = catalog
        }

        override fun newId(): String = "new-${nextId++}"
    }

    private class FakeSignatureAiSuggester : SignatureAiSuggester {
        var consent = true
        var suggestion: SignatureOption? = null
        var failure: Throwable? = null
        var calls = 0
        var lastRequest: SignatureAiRequest? = null

        override suspend fun hasConsent(accountId: String): Boolean = consent

        override suspend fun grantConsent(accountId: String) {
            consent = true
        }

        override suspend fun suggest(accountId: String, request: SignatureAiRequest): SignatureOption? {
            calls++
            lastRequest = request
            failure?.let { throw it }
            return suggestion
        }
    }
}
