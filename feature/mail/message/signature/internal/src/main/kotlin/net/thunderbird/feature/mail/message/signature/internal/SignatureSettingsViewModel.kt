package net.thunderbird.feature.mail.message.signature.internal

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureAccount
import net.thunderbird.feature.mail.message.signature.SignatureAccountSource
import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureResolver
import net.thunderbird.feature.mail.message.signature.SignatureRule
import net.thunderbird.feature.mail.message.signature.SignatureStore

@Suppress("TooManyFunctions")
internal class SignatureSettingsViewModel(
    private val accountSource: SignatureAccountSource,
    private val store: SignatureStore,
    private val aiSuggester: SignatureAiSuggester?,
) : SignatureSettingsContract.ViewModel(initialState = SignatureSettingsContract.State()) {

    init {
        load()
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    override fun event(event: SignatureSettingsContract.Event) {
        when (event) {
            SignatureSettingsContract.Event.OnLoad -> load()

            is SignatureSettingsContract.Event.OnSelectAccount -> load(event.accountId)

            SignatureSettingsContract.Event.OnNewSignature -> updateState {
                it.copy(
                    signatureDraft = SignatureSettingsContract.SignatureDraft(
                        id = null,
                        name = "",
                        body = "",
                        isHtml = false,
                    ),
                    message = null,
                )
            }

            is SignatureSettingsContract.Event.OnEditSignature -> {
                val signature = state.value.catalog.signatures.firstOrNull { it.id == event.id } ?: return
                updateState {
                    it.copy(
                        signatureDraft = SignatureSettingsContract.SignatureDraft(
                            id = signature.id,
                            name = signature.name,
                            body = signature.body,
                            isHtml = signature.isHtml,
                        ),
                        message = null,
                    )
                }
            }

            is SignatureSettingsContract.Event.OnDraftNameChange -> updateDraft { it.copy(name = event.name) }

            is SignatureSettingsContract.Event.OnDraftBodyChange -> updateDraft { it.copy(body = event.body) }

            is SignatureSettingsContract.Event.OnDraftHtmlChange -> updateDraft { it.copy(isHtml = event.isHtml) }

            SignatureSettingsContract.Event.OnSaveDraft -> saveDraft()

            SignatureSettingsContract.Event.OnCancelDraft -> updateState { it.copy(signatureDraft = null) }

            is SignatureSettingsContract.Event.OnDeleteSignature -> deleteSignature(event.id)

            is SignatureSettingsContract.Event.OnSetDefaultNew -> setNewDefault(event.signatureId)

            is SignatureSettingsContract.Event.OnSetDefaultReply -> setReplyDefault(event.signatureId)

            SignatureSettingsContract.Event.OnNewRule -> updateState {
                it.copy(
                    ruleDraft = SignatureSettingsContract.RuleDraft(
                        domain = "",
                        signatureId = it.catalog.signatures.firstOrNull()?.id,
                    ),
                    message = null,
                )
            }

            is SignatureSettingsContract.Event.OnRuleDomainChange -> updateRule { it.copy(domain = event.domain) }

            is SignatureSettingsContract.Event.OnRuleSignatureChange -> updateRule {
                it.copy(signatureId = event.signatureId)
            }

            SignatureSettingsContract.Event.OnSaveRule -> saveRule()

            SignatureSettingsContract.Event.OnCancelRule -> updateState { it.copy(ruleDraft = null) }

            is SignatureSettingsContract.Event.OnDeleteRule -> {
                updateCatalog(
                    message = SignatureSettingsContract.Message.Deleted,
                    transform = { it.copy(rules = it.rules.filterNot { rule -> rule.id == event.id }) },
                )
            }

            is SignatureSettingsContract.Event.OnAiToggle -> setAiEnabled(event.enabled)

            SignatureSettingsContract.Event.OnConfirmAiConsent -> confirmAiConsent()

            SignatureSettingsContract.Event.OnDismissAiConsent -> updateState { it.copy(showAiConsent = false) }

            SignatureSettingsContract.Event.OnMessageShown -> updateState { it.copy(message = null) }
        }
    }

    private fun load(accountId: String? = null) {
        viewModelScope.launch {
            val accounts = runCatching { accountSource.accounts() }.getOrNull()
            if (accounts == null) {
                updateState { it.copy(isLoading = false, message = SignatureSettingsContract.Message.LoadFailed) }
                return@launch
            }

            val selected = accountId?.takeIf { id -> accounts.any { it.id == id } }
                ?: state.value.selectedAccountId?.takeIf { id -> accounts.any { it.id == id } }
                ?: accounts.firstOrNull()?.id
            val account = accounts.firstOrNull { it.id == selected }
            val catalog = account?.let { migratedCatalog(it) } ?: SignatureCatalog()

            updateState {
                it.copy(
                    accounts = accounts,
                    selectedAccountId = selected,
                    catalog = catalog,
                    signatureDraft = null,
                    ruleDraft = null,
                    isLoading = false,
                    message = null,
                )
            }
        }
    }

    private fun migratedCatalog(account: SignatureAccount): SignatureCatalog {
        val current = store.getCatalog(account.id)
        val migrated = SignatureMigration.migrate(current, account.identities, store::newId)
        if (migrated != current) {
            store.saveCatalog(account.id, migrated)
        }
        return migrated
    }

    private fun saveDraft() {
        val draft = state.value.signatureDraft ?: return
        val name = draft.name.trim()
        if (name.isEmpty()) {
            updateState { it.copy(message = SignatureSettingsContract.Message.InvalidSignature) }
            return
        }

        val signature = Signature(
            id = draft.id ?: store.newId(),
            name = name,
            body = draft.body,
            isHtml = draft.isHtml,
            sourceIdentityEmail = state.value.catalog.signatures.firstOrNull { it.id == draft.id }?.sourceIdentityEmail,
        )

        updateCatalog(
            message = SignatureSettingsContract.Message.Saved,
            transform = { catalog ->
                val exists = catalog.signatures.any { it.id == signature.id }
                catalog.copy(
                    signatures = if (exists) {
                        catalog.signatures.map { if (it.id == signature.id) signature else it }
                    } else {
                        catalog.signatures + signature
                    },
                )
            },
        )
        updateState { it.copy(signatureDraft = null) }
    }

    private fun deleteSignature(id: String) {
        updateCatalog(
            message = SignatureSettingsContract.Message.Deleted,
            transform = { catalog ->
                catalog.copy(
                    signatures = catalog.signatures.filterNot { it.id == id },
                    rules = catalog.rules.filterNot { it.signatureId == id },
                    newMessageSignatureId = catalog.newMessageSignatureId.takeUnless { it == id },
                    replySignatureId = catalog.replySignatureId.takeUnless { it == id },
                )
            },
        )
    }

    private fun setNewDefault(signatureId: String?) {
        updateCatalog(transform = { it.copy(newMessageSignatureId = validId(signatureId)) })
    }

    private fun setReplyDefault(signatureId: String?) {
        updateCatalog(transform = { it.copy(replySignatureId = validId(signatureId)) })
    }

    @Suppress("ReturnCount")
    private fun saveRule() {
        val draft = state.value.ruleDraft ?: return
        val domain = SignatureResolver.normalizeDomain(draft.domain)
        if (domain == null) {
            updateState { it.copy(message = SignatureSettingsContract.Message.InvalidDomain) }
            return
        }
        val signatureId = draft.signatureId
        if (signatureId == null || state.value.catalog.signatures.none { it.id == signatureId }) {
            updateState { it.copy(message = SignatureSettingsContract.Message.InvalidSignature) }
            return
        }

        updateCatalog(
            message = SignatureSettingsContract.Message.RuleSaved,
            transform = { catalog ->
                val existing = catalog.rules.firstOrNull { SignatureResolver.normalizeDomain(it.domain) == domain }
                val rules = if (existing == null) {
                    catalog.rules + SignatureRule(id = store.newId(), domain = domain, signatureId = signatureId)
                } else {
                    catalog.rules.map {
                        if (it.id == existing.id) it.copy(domain = domain, signatureId = signatureId) else it
                    }
                }
                catalog.copy(rules = rules)
            },
        )
        updateState { it.copy(ruleDraft = null) }
    }

    private fun setAiEnabled(enabled: Boolean) {
        val accountId = state.value.selectedAccountId
        if (enabled && accountId != null && aiSuggester != null) {
            viewModelScope.launch {
                val hasConsent = runCatching { aiSuggester.hasConsent(accountId) }.getOrDefault(false)
                if (hasConsent) {
                    updateAiEnabled(true)
                } else {
                    updateState { it.copy(showAiConsent = true) }
                }
            }
        } else {
            updateAiEnabled(enabled)
        }
    }

    private fun confirmAiConsent() {
        val accountId = state.value.selectedAccountId
        viewModelScope.launch {
            if (accountId != null && aiSuggester != null) {
                runCatching { aiSuggester.grantConsent(accountId) }
            }
            updateState { it.copy(showAiConsent = false) }
            updateAiEnabled(true)
        }
    }

    private fun updateAiEnabled(enabled: Boolean) {
        updateCatalog(transform = { it.copy(aiSuggestEnabled = enabled) })
    }

    private fun validId(signatureId: String?): String? =
        signatureId?.takeIf { id -> state.value.catalog.signatures.any { it.id == id } }

    private fun updateDraft(
        transform: (SignatureSettingsContract.SignatureDraft) -> SignatureSettingsContract.SignatureDraft,
    ) {
        val draft = state.value.signatureDraft ?: return
        updateState { it.copy(signatureDraft = transform(draft)) }
    }

    private fun updateRule(transform: (SignatureSettingsContract.RuleDraft) -> SignatureSettingsContract.RuleDraft) {
        val draft = state.value.ruleDraft ?: return
        updateState { it.copy(ruleDraft = transform(draft)) }
    }

    private fun updateCatalog(
        transform: (SignatureCatalog) -> SignatureCatalog,
        message: SignatureSettingsContract.Message? = null,
    ) {
        val accountId = state.value.selectedAccountId ?: return
        val updated = transform(state.value.catalog)
        store.saveCatalog(accountId, updated)
        updateState { it.copy(catalog = updated, message = message ?: it.message) }
    }
}
