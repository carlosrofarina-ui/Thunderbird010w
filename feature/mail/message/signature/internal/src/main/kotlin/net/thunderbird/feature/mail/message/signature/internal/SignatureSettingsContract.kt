package net.thunderbird.feature.mail.message.signature.internal

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.mail.message.signature.SignatureAccount
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureOption

internal interface SignatureSettingsContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class SignatureDraft(
        val id: String?,
        val name: String,
        val body: String,
        val isHtml: Boolean,
    )

    data class RuleDraft(
        val domain: String,
        val signatureId: String?,
    )

    data class State(
        val accounts: List<SignatureAccount> = emptyList(),
        val selectedAccountId: String? = null,
        val catalog: SignatureCatalog = SignatureCatalog(),
        val signatureDraft: SignatureDraft? = null,
        val ruleDraft: RuleDraft? = null,
        val showAiConsent: Boolean = false,
        val isLoading: Boolean = true,
        val message: Message? = null,
    ) {
        val selectedAccount: SignatureAccount?
            get() = accounts.firstOrNull { it.id == selectedAccountId }

        val options: List<SignatureOption>
            get() = catalog.signatures.map { SignatureOption(id = it.id, name = it.name) }

        fun signatureName(id: String?): String? = catalog.signatures.firstOrNull { it.id == id }?.name
    }

    sealed interface Event {
        data object OnLoad : Event

        data class OnSelectAccount(val accountId: String) : Event

        data object OnNewSignature : Event

        data class OnEditSignature(val id: String) : Event

        data class OnDraftNameChange(val name: String) : Event

        data class OnDraftBodyChange(val body: String) : Event

        data class OnDraftHtmlChange(val isHtml: Boolean) : Event

        data object OnSaveDraft : Event

        data object OnCancelDraft : Event

        data class OnDeleteSignature(val id: String) : Event

        data class OnSetDefaultNew(val signatureId: String?) : Event

        data class OnSetDefaultReply(val signatureId: String?) : Event

        data object OnNewRule : Event

        data class OnRuleDomainChange(val domain: String) : Event

        data class OnRuleSignatureChange(val signatureId: String) : Event

        data object OnSaveRule : Event

        data object OnCancelRule : Event

        data class OnDeleteRule(val id: String) : Event

        data class OnAiToggle(val enabled: Boolean) : Event

        data object OnConfirmAiConsent : Event

        data object OnDismissAiConsent : Event

        data object OnMessageShown : Event
    }

    sealed interface Effect

    sealed interface Message {
        data object Saved : Message

        data object Deleted : Message

        data object RuleSaved : Message

        data object InvalidSignature : Message

        data object InvalidDomain : Message

        data object LoadFailed : Message
    }
}
