package net.thunderbird.feature.mail.message.signature.internal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.button.ButtonText
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.atom.textfield.TextFieldOutlined
import net.thunderbird.components.ui.bolt.molecule.input.SelectInput
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observeWithoutEffect
import net.thunderbird.feature.mail.message.signature.SignatureAccount
import net.thunderbird.feature.mail.message.signature.SignatureOption
import org.koin.compose.viewmodel.koinViewModel
import net.thunderbird.feature.mail.message.signature.R as SignatureR

@Composable
internal fun SignatureSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SignatureSettingsContract.ViewModel = koinViewModel<SignatureSettingsViewModel>(),
) {
    val (state, dispatch) = viewModel.observeWithoutEffect()

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(SignatureR.string.signature_settings_title),
                onBackClick = onBack,
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        SignatureSettingsContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun SignatureSettingsContent(
    state: SignatureSettingsContract.State,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(BoltTheme.spacings.double),
    ) {
        when {
            state.isLoading -> TextBodyMedium(text = stringResource(R.string.signature_internal_loading))

            state.accounts.isEmpty() -> TextBodyMedium(text = stringResource(R.string.signature_internal_load_failed))

            else -> {
                TextBodySmall(text = stringResource(R.string.signature_internal_intro))
                AccountSelector(state = state, onEvent = onEvent)
                DefaultsCard(state = state, onEvent = onEvent)
                SignaturesCard(state = state, onEvent = onEvent)
                RulesCard(state = state, onEvent = onEvent)
                AiCard(state = state, onEvent = onEvent)
            }
        }

        state.message?.let { message ->
            TextBodyMedium(text = stringResource(messageText(message)))
        }

        if (state.showAiConsent) {
            AlertDialog(
                title = stringResource(R.string.signature_internal_ai_consent_title),
                text = stringResource(R.string.signature_internal_ai_consent_text),
                confirmText = stringResource(R.string.signature_internal_ai_consent_accept),
                onConfirmClick = { onEvent(SignatureSettingsContract.Event.OnConfirmAiConsent) },
                onDismissRequest = { onEvent(SignatureSettingsContract.Event.OnDismissAiConsent) },
                dismissText = stringResource(R.string.signature_internal_cancel),
                onDismissClick = { onEvent(SignatureSettingsContract.Event.OnDismissAiConsent) },
            )
        }
    }
}

@Composable
private fun AccountSelector(
    state: SignatureSettingsContract.State,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
) {
    val selected = state.selectedAccount ?: return
    if (state.accounts.size <= 1) return

    SelectInput(
        options = state.accounts.toImmutableList(),
        selectedOption = selected,
        onOptionChange = { account: SignatureAccount ->
            onEvent(SignatureSettingsContract.Event.OnSelectAccount(account.id))
        },
        optionToStringTransformation = { it.name },
        label = stringResource(R.string.signature_internal_account_label),
    )
}

@Composable
private fun DefaultsCard(
    state: SignatureSettingsContract.State,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
) {
    val identityLabel = stringResource(R.string.signature_internal_identity_default)
    val options = (
        listOf(DefaultChoice(id = null, label = identityLabel)) +
            state.catalog.signatures.map { DefaultChoice(id = it.id, label = it.name) }
        ).toImmutableList()
    val newSelection = options.firstOrNull { it.id == state.catalog.newMessageSignatureId } ?: options.first()
    val replySelection = options.firstOrNull { it.id == state.catalog.replySignatureId } ?: options.first()

    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = stringResource(R.string.signature_internal_defaults_title))
            SelectInput(
                options = options,
                selectedOption = newSelection,
                onOptionChange = { onEvent(SignatureSettingsContract.Event.OnSetDefaultNew(it.id)) },
                optionToStringTransformation = { it.label },
                label = stringResource(R.string.signature_internal_default_new),
            )
            SelectInput(
                options = options,
                selectedOption = replySelection,
                onOptionChange = { onEvent(SignatureSettingsContract.Event.OnSetDefaultReply(it.id)) },
                optionToStringTransformation = { it.label },
                label = stringResource(R.string.signature_internal_default_reply),
            )
        }
    }
}

@Composable
private fun SignaturesCard(
    state: SignatureSettingsContract.State,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
) {
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = stringResource(R.string.signature_internal_signatures_title))
            if (state.catalog.signatures.isEmpty()) {
                TextBodySmall(text = stringResource(R.string.signature_internal_no_signatures))
            }
            state.catalog.signatures.forEach { signature ->
                Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
                    TextBodyMedium(text = signature.name)
                    TextBodySmall(text = signature.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
                        ButtonText(
                            text = stringResource(R.string.signature_internal_signature_edit),
                            onClick = { onEvent(SignatureSettingsContract.Event.OnEditSignature(signature.id)) },
                        )
                        ButtonText(
                            text = stringResource(R.string.signature_internal_signature_delete),
                            onClick = { onEvent(SignatureSettingsContract.Event.OnDeleteSignature(signature.id)) },
                        )
                    }
                }
            }

            state.signatureDraft?.let { draft ->
                SignatureEditor(draft = draft, onEvent = onEvent)
            } ?: ButtonOutlined(
                text = stringResource(R.string.signature_internal_signature_new),
                onClick = { onEvent(SignatureSettingsContract.Event.OnNewSignature) },
                modifier = Modifier.testTag(SignatureTestTags.NEW_SIGNATURE),
            )
        }
    }
}

@Composable
private fun SignatureEditor(
    draft: SignatureSettingsContract.SignatureDraft,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
) {
    TextFieldOutlined(
        value = draft.name,
        onValueChange = { onEvent(SignatureSettingsContract.Event.OnDraftNameChange(it)) },
        label = stringResource(R.string.signature_internal_name_label),
    )
    TextFieldOutlined(
        value = draft.body,
        onValueChange = { onEvent(SignatureSettingsContract.Event.OnDraftBodyChange(it)) },
        label = stringResource(R.string.signature_internal_body_label),
        isSingleLine = false,
    )
    SwitchInput(
        text = stringResource(R.string.signature_internal_html_label),
        checked = draft.isHtml,
        onCheckedChange = { onEvent(SignatureSettingsContract.Event.OnDraftHtmlChange(it)) },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        ButtonOutlined(
            text = stringResource(R.string.signature_internal_save),
            onClick = { onEvent(SignatureSettingsContract.Event.OnSaveDraft) },
            modifier = Modifier.testTag(SignatureTestTags.SAVE_SIGNATURE),
        )
        ButtonText(
            text = stringResource(R.string.signature_internal_cancel),
            onClick = { onEvent(SignatureSettingsContract.Event.OnCancelDraft) },
        )
    }
}

@Composable
private fun RulesCard(
    state: SignatureSettingsContract.State,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
) {
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = stringResource(R.string.signature_internal_rules_title))
            TextBodySmall(text = stringResource(R.string.signature_internal_rules_intro))
            if (state.catalog.rules.isEmpty()) {
                TextBodySmall(text = stringResource(R.string.signature_internal_no_rules))
            }
            state.catalog.rules.forEach { rule ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TextBodyMedium(
                        text = stringResource(
                            R.string.signature_internal_rule_value,
                            rule.domain,
                            state.signatureName(rule.signatureId) ?: "",
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    ButtonText(
                        text = stringResource(R.string.signature_internal_delete),
                        onClick = { onEvent(SignatureSettingsContract.Event.OnDeleteRule(rule.id)) },
                    )
                }
            }

            state.ruleDraft?.let { draft ->
                RuleEditor(draft = draft, options = state.options.toImmutableList(), onEvent = onEvent)
            } ?: ButtonOutlined(
                text = stringResource(R.string.signature_internal_rule_add),
                onClick = { onEvent(SignatureSettingsContract.Event.OnNewRule) },
                modifier = Modifier.testTag(SignatureTestTags.NEW_RULE),
            )
        }
    }
}

@Composable
private fun RuleEditor(
    draft: SignatureSettingsContract.RuleDraft,
    options: ImmutableList<SignatureOption>,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
) {
    TextFieldOutlined(
        value = draft.domain,
        onValueChange = { onEvent(SignatureSettingsContract.Event.OnRuleDomainChange(it)) },
        label = stringResource(R.string.signature_internal_rule_domain_label),
    )
    val immutableOptions = options
    val selected = immutableOptions.firstOrNull { it.id == draft.signatureId }
    if (selected != null) {
        SelectInput(
            options = immutableOptions,
            selectedOption = selected,
            onOptionChange = {
                onEvent(SignatureSettingsContract.Event.OnRuleSignatureChange(it.id))
            },
            optionToStringTransformation = { it.name },
            label = stringResource(R.string.signature_internal_rule_signature_label),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        ButtonOutlined(
            text = stringResource(R.string.signature_internal_save),
            onClick = { onEvent(SignatureSettingsContract.Event.OnSaveRule) },
            modifier = Modifier.testTag(SignatureTestTags.SAVE_RULE),
        )
        ButtonText(
            text = stringResource(R.string.signature_internal_cancel),
            onClick = { onEvent(SignatureSettingsContract.Event.OnCancelRule) },
        )
    }
}

@Composable
private fun AiCard(
    state: SignatureSettingsContract.State,
    onEvent: (SignatureSettingsContract.Event) -> Unit,
) {
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(BoltTheme.spacings.default),
        ) {
            TextTitleMedium(text = stringResource(R.string.signature_internal_ai_title))
            SwitchInput(
                text = stringResource(R.string.signature_internal_ai_toggle),
                checked = state.catalog.aiSuggestEnabled,
                onCheckedChange = { onEvent(SignatureSettingsContract.Event.OnAiToggle(it)) },
                modifier = Modifier.testTag(SignatureTestTags.AI_SWITCH),
            )
            TextBodySmall(text = stringResource(R.string.signature_internal_ai_explanation))
        }
    }
}

private fun messageText(message: SignatureSettingsContract.Message): Int = when (message) {
    SignatureSettingsContract.Message.Saved -> R.string.signature_internal_message_saved
    SignatureSettingsContract.Message.Deleted -> R.string.signature_internal_message_deleted
    SignatureSettingsContract.Message.RuleSaved -> R.string.signature_internal_message_rule_saved
    SignatureSettingsContract.Message.InvalidSignature -> R.string.signature_internal_message_invalid_signature
    SignatureSettingsContract.Message.InvalidDomain -> R.string.signature_internal_message_invalid_domain
    SignatureSettingsContract.Message.LoadFailed -> R.string.signature_internal_message_load_failed
}

private data class DefaultChoice(
    val id: String?,
    val label: String,
)
