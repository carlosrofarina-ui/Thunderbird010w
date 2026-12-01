package net.thunderbird.feature.mail.message.signature.internal

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.mail.message.signature.SignatureAccount
import net.thunderbird.feature.mail.message.signature.SignatureAccountSource
import net.thunderbird.feature.mail.message.signature.SignatureAiRequest
import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureIdentity
import net.thunderbird.feature.mail.message.signature.SignatureOption
import net.thunderbird.feature.mail.message.signature.SignatureStore

@OptIn(ExperimentalCoroutinesApi::class)
class SignatureSettingsViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should load the accounts and migrate the current identity signature`() = runTest {
        val store = FakeSignatureStore()
        val testSubject = createTestSubject(store = store)

        assertThat(testSubject.state.value.accounts.map { it.id }).isEqualTo(listOf("account-1", "account-2"))
        assertThat(testSubject.state.value.selectedAccountId).isEqualTo("account-1")
        assertThat(testSubject.state.value.catalog.signatures.map { it.name }).isEqualTo(listOf("Padrão"))
        assertThat(store.saved["account-1"]?.signatures?.single()?.body).isEqualTo("Ana")
    }

    @Test
    fun `should create edit and delete a signature`() = runTest {
        val store = FakeSignatureStore()
        val testSubject = createTestSubject(store = store)

        testSubject.event(SignatureSettingsContract.Event.OnNewSignature)
        testSubject.event(SignatureSettingsContract.Event.OnDraftNameChange("Interna"))
        testSubject.event(SignatureSettingsContract.Event.OnDraftBodyChange("<b>Equipe</b>"))
        testSubject.event(SignatureSettingsContract.Event.OnDraftHtmlChange(true))
        testSubject.event(SignatureSettingsContract.Event.OnSaveDraft)

        val saved = testSubject.state.value.catalog.signatures.last()
        assertThat(saved.name).isEqualTo("Interna")
        assertThat(saved.isHtml).isTrue()
        assertThat(testSubject.state.value.message).isEqualTo(SignatureSettingsContract.Message.Saved)

        testSubject.event(SignatureSettingsContract.Event.OnEditSignature(saved.id))
        testSubject.event(SignatureSettingsContract.Event.OnDraftNameChange("Interna 2"))
        testSubject.event(SignatureSettingsContract.Event.OnSaveDraft)
        assertThat(testSubject.state.value.catalog.signatures.last().name).isEqualTo("Interna 2")

        testSubject.event(SignatureSettingsContract.Event.OnDeleteSignature(saved.id))
        assertThat(testSubject.state.value.catalog.signatures.none { it.id == saved.id }).isTrue()
    }

    @Test
    fun `should not save a signature without a name`() = runTest {
        val store = FakeSignatureStore()
        val testSubject = createTestSubject(store = store)
        val before = testSubject.state.value.catalog.signatures.size

        testSubject.event(SignatureSettingsContract.Event.OnNewSignature)
        testSubject.event(SignatureSettingsContract.Event.OnSaveDraft)

        assertThat(testSubject.state.value.catalog.signatures.size).isEqualTo(before)
        assertThat(testSubject.state.value.message)
            .isEqualTo(SignatureSettingsContract.Message.InvalidSignature)
    }

    @Test
    fun `should set and clear the defaults`() = runTest {
        val testSubject = createTestSubject()
        val signature = testSubject.state.value.catalog.signatures.first()

        testSubject.event(SignatureSettingsContract.Event.OnSetDefaultNew(signature.id))
        testSubject.event(SignatureSettingsContract.Event.OnSetDefaultReply(signature.id))
        assertThat(testSubject.state.value.catalog.newMessageSignatureId).isEqualTo(signature.id)
        assertThat(testSubject.state.value.catalog.replySignatureId).isEqualTo(signature.id)

        testSubject.event(SignatureSettingsContract.Event.OnSetDefaultNew(null))
        assertThat(testSubject.state.value.catalog.newMessageSignatureId).isNull()
    }

    @Test
    fun `should add a normalized domain rule and delete it`() = runTest {
        val testSubject = createTestSubject()
        val signature = testSubject.state.value.catalog.signatures.first()

        testSubject.event(SignatureSettingsContract.Event.OnNewRule)
        testSubject.event(SignatureSettingsContract.Event.OnRuleDomainChange("@Empresa.com.br"))
        testSubject.event(SignatureSettingsContract.Event.OnRuleSignatureChange(signature.id))
        testSubject.event(SignatureSettingsContract.Event.OnSaveRule)

        val rule = testSubject.state.value.catalog.rules.single()
        assertThat(rule.domain).isEqualTo("empresa.com.br")
        assertThat(rule.signatureId).isEqualTo(signature.id)
        assertThat(testSubject.state.value.message).isEqualTo(SignatureSettingsContract.Message.RuleSaved)

        testSubject.event(SignatureSettingsContract.Event.OnDeleteRule(rule.id))
        assertThat(testSubject.state.value.catalog.rules.none { it.id == rule.id }).isTrue()
    }

    @Test
    fun `should reject an invalid domain and an unknown signature`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(SignatureSettingsContract.Event.OnNewRule)
        testSubject.event(SignatureSettingsContract.Event.OnRuleDomainChange("sem-ponto"))
        testSubject.event(SignatureSettingsContract.Event.OnSaveRule)
        assertThat(testSubject.state.value.message)
            .isEqualTo(SignatureSettingsContract.Message.InvalidDomain)

        testSubject.event(SignatureSettingsContract.Event.OnRuleDomainChange("empresa.com.br"))
        testSubject.event(SignatureSettingsContract.Event.OnRuleSignatureChange("missing"))
        testSubject.event(SignatureSettingsContract.Event.OnSaveRule)
        assertThat(testSubject.state.value.message)
            .isEqualTo(SignatureSettingsContract.Message.InvalidSignature)
    }

    @Test
    fun `should update a rule with the same domain instead of duplicating it`() = runTest {
        val testSubject = createTestSubject()
        val first = testSubject.state.value.catalog.signatures.first()
        testSubject.event(SignatureSettingsContract.Event.OnNewSignature)
        testSubject.event(SignatureSettingsContract.Event.OnDraftNameChange("Interna"))
        testSubject.event(SignatureSettingsContract.Event.OnSaveDraft)
        val second = testSubject.state.value.catalog.signatures.last()

        testSubject.event(SignatureSettingsContract.Event.OnNewRule)
        testSubject.event(SignatureSettingsContract.Event.OnRuleDomainChange("empresa.com.br"))
        testSubject.event(SignatureSettingsContract.Event.OnRuleSignatureChange(first.id))
        testSubject.event(SignatureSettingsContract.Event.OnSaveRule)

        testSubject.event(SignatureSettingsContract.Event.OnNewRule)
        testSubject.event(SignatureSettingsContract.Event.OnRuleDomainChange("empresa.com.br"))
        testSubject.event(SignatureSettingsContract.Event.OnRuleSignatureChange(second.id))
        testSubject.event(SignatureSettingsContract.Event.OnSaveRule)

        assertThat(testSubject.state.value.catalog.rules.single().signatureId).isEqualTo(second.id)
    }

    @Test
    fun `should ask for consent before enabling the ai`() = runTest {
        val suggester = FakeSignatureAiSuggester(consent = false)
        val testSubject = createTestSubject(suggester = suggester)

        testSubject.event(SignatureSettingsContract.Event.OnAiToggle(true))

        assertThat(testSubject.state.value.showAiConsent).isTrue()
        assertThat(testSubject.state.value.catalog.aiSuggestEnabled).isFalse()

        testSubject.event(SignatureSettingsContract.Event.OnConfirmAiConsent)

        assertThat(testSubject.state.value.showAiConsent).isFalse()
        assertThat(testSubject.state.value.catalog.aiSuggestEnabled).isTrue()
        assertThat(suggester.grantedAccount).isEqualTo("account-1")
    }

    @Test
    fun `should disable the ai without asking for consent`() = runTest {
        val suggester = FakeSignatureAiSuggester(consent = true)
        val testSubject = createTestSubject(suggester = suggester)
        testSubject.event(SignatureSettingsContract.Event.OnAiToggle(true))
        suggester.grantedAccount = null

        testSubject.event(SignatureSettingsContract.Event.OnAiToggle(false))

        assertThat(testSubject.state.value.catalog.aiSuggestEnabled).isFalse()
        assertThat(testSubject.state.value.showAiConsent).isFalse()
        assertThat(suggester.grantedAccount).isNull()
    }

    @Test
    fun `should switch to the selected account`() = runTest {
        val testSubject = createTestSubject()

        testSubject.event(SignatureSettingsContract.Event.OnSelectAccount("account-2"))

        assertThat(testSubject.state.value.selectedAccountId).isEqualTo("account-2")
        assertThat(testSubject.state.value.catalog.signatures.map { it.body }).isEqualTo(listOf("Bia"))
    }

    private fun createTestSubject(
        store: FakeSignatureStore = FakeSignatureStore(),
        suggester: FakeSignatureAiSuggester = FakeSignatureAiSuggester(),
    ) = SignatureSettingsViewModel(
        accountSource = FakeSignatureAccountSource(),
        store = store,
        aiSuggester = suggester,
    )

    private class FakeSignatureAccountSource : SignatureAccountSource {
        override suspend fun accounts(): List<SignatureAccount> = listOf(
            SignatureAccount(
                id = "account-1",
                name = "Ana",
                identities = listOf(SignatureIdentity("ana@x.com", "Ana", false)),
            ),
            SignatureAccount(
                id = "account-2",
                name = "Bia",
                identities = listOf(SignatureIdentity("bia@x.com", "Bia", false)),
            ),
        )
    }

    private class FakeSignatureStore : SignatureStore {
        val saved = mutableMapOf<String, SignatureCatalog>()
        private var nextId = 0

        override fun getCatalog(accountId: String): SignatureCatalog = saved[accountId] ?: SignatureCatalog()

        override fun saveCatalog(accountId: String, catalog: SignatureCatalog) {
            saved[accountId] = catalog
        }

        override fun newId(): String = "id-${nextId++}"
    }

    private class FakeSignatureAiSuggester(var consent: Boolean = true) : SignatureAiSuggester {
        var grantedAccount: String? = null

        override suspend fun hasConsent(accountId: String): Boolean = consent

        override suspend fun grantConsent(accountId: String) {
            consent = true
            grantedAccount = accountId
        }

        override suspend fun suggest(accountId: String, request: SignatureAiRequest): SignatureOption? = null
    }
}
