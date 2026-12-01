package net.thunderbird.feature.ai.internal.signature

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.mail.message.signature.SignatureAiRequest
import net.thunderbird.feature.mail.message.signature.SignatureOption
import org.junit.Test

class DefaultSignatureAiSuggesterTest {

    private val generator = FakeAiTextGenerator()
    private val consent = FakeAiConsentRepository()
    private val testSubject = DefaultSignatureAiSuggester(generator, consent)
    private val request = SignatureAiRequest(
        domains = listOf("empresa.com.br"),
        subject = "Orçamento para amanhã",
        options = listOf(
            SignatureOption("padrao", "Padrão"),
            SignatureOption("curta", "Curta"),
            SignatureOption("interna", "Interna"),
        ),
    )

    @Test
    fun `should not call the generator without consent`() = runTest {
        consent.granted = false

        val result = testSubject.suggest("account", request)

        assertThat(result).isNull()
        assertThat(generator.calls).isEqualTo(0)
    }

    @Test
    fun `should send only domains subject and option names with the signature purpose`() = runTest {
        generator.answer = "interna"

        val result = testSubject.suggest("account", request)

        assertThat(result).isEqualTo(request.options[2])
        val sent = generator.lastRequest!!
        assertThat(sent.purpose).isEqualTo(AiPurpose.Signature)
        assertThat(sent.purpose.isAutomatic).isTrue()
        assertThat(sent.content!!.contains("empresa.com.br")).isTrue()
        assertThat(sent.content!!.contains("Orçamento para amanhã")).isTrue()
        assertThat(sent.content!!.contains("Padrão")).isTrue()
        assertThat(sent.content!!.contains("@")).isFalse()
    }

    @Test
    fun `should truncate a very long subject`() = runTest {
        generator.answer = "curta"
        val longSubject = "A".repeat(500)

        testSubject.suggest("account", request.copy(subject = longSubject))

        val content = generator.lastRequest!!.content!!
        assertThat(content.contains("A".repeat(200))).isTrue()
        assertThat(content.contains("A".repeat(201))).isFalse()
    }

    @Test
    fun `should return null when the generator fails`() = runTest {
        generator.failure = true

        assertThat(testSubject.suggest("account", request)).isNull()
    }

    @Test
    fun `should return null when the generator throws`() = runTest {
        generator.throwError = true

        assertThat(testSubject.suggest("account", request)).isNull()
    }

    @Test
    fun `should return null with fewer than two options`() = runTest {
        val result = testSubject.suggest("account", request.copy(options = request.options.take(1)))

        assertThat(result).isNull()
        assertThat(generator.calls).isEqualTo(0)
    }

    @Test
    fun `should delegate consent and grant it`() = runTest {
        consent.granted = false

        assertThat(testSubject.hasConsent("account")).isFalse()

        testSubject.grantConsent("account")

        assertThat(testSubject.hasConsent("account")).isTrue()
        assertThat(consent.grantedAccount).isEqualTo("account")
    }

    private class FakeAiTextGenerator : AiTextGenerator {
        var answer = ""
        var failure = false
        var throwError = false
        var calls = 0
        var lastRequest: AiTextRequest? = null

        override fun generate(request: AiTextRequest): Flow<AiTextResult> = flow {
            calls++
            lastRequest = request
            if (throwError) throw IllegalStateException("boom")
            if (failure) {
                emit(AiTextResult.Failed(AiError.Server))
                return@flow
            }
            emit(AiTextResult.Delta(answer))
            emit(AiTextResult.Completed)
        }
    }

    private class FakeAiConsentRepository : AiConsentRepository {
        var granted = true
        var grantedAccount: String? = null

        override suspend fun hasConsent(accountId: String): Boolean = granted

        override suspend fun grantConsent(accountId: String) {
            granted = true
            grantedAccount = accountId
        }
    }
}
