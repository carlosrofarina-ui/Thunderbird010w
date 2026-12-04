package net.thunderbird.feature.mail.message.signature.internal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.components.ui.bolt.atom.DropdownMenuBox
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.button.ButtonText
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.mail.message.signature.SignatureChip
import net.thunderbird.feature.mail.message.signature.SignatureChipState

internal object SignatureChipTestTags {
    const val CHIP = "SignatureChip"
    const val CHANGE = "SignatureChipChange"
    const val SUGGEST = "SignatureChipSuggest"
}

internal class DefaultSignatureChip : SignatureChip {

    @Composable
    override fun Content(
        state: SignatureChipState,
        onSelect: (String?) -> Unit,
        onRequestSuggestion: () -> Unit,
    ) {
        var expanded by remember { mutableStateOf(false) }
        val automatic = stringResource(R.string.signature_internal_chip_automatic)
        val options = buildList {
            add(AutomaticChoice)
            state.options.forEach { add(Choice(it.id, it.name)) }
        }.toImmutableList()
        val current = state.currentName ?: stringResource(R.string.signature_internal_chip_none)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier
                .padding(horizontal = BoltTheme.spacings.default, vertical = BoltTheme.spacings.half)
                .testTag(SignatureChipTestTags.CHIP),
        ) {
            TextBodyMedium(
                color = BoltTheme.colors.onSurfaceVariant,
                text = if (state.isAiSuggested) {
                    stringResource(R.string.signature_internal_chip_label, current) + " (" +
                        stringResource(R.string.signature_internal_chip_ai_suggested) + ")"
                } else {
                    stringResource(R.string.signature_internal_chip_label, current)
                },
            )
            DropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                options = options,
                onItemSelected = { choice ->
                    expanded = false
                    onSelect(choice.id)
                },
                optionToString = { choice -> if (choice.id == null) automatic else choice.label },
            ) {
                ButtonOutlined(
                    text = stringResource(R.string.signature_internal_chip_change),
                    onClick = { expanded = true },
                    modifier = Modifier.testTag(SignatureChipTestTags.CHANGE),
                )
            }
            if (state.canSuggest) {
                ButtonText(
                    text = if (state.isSuggesting) {
                        stringResource(R.string.signature_internal_chip_suggesting)
                    } else {
                        stringResource(R.string.signature_internal_chip_suggest)
                    },
                    onClick = onRequestSuggestion,
                    enabled = !state.isSuggesting,
                    modifier = Modifier.testTag(SignatureChipTestTags.SUGGEST),
                )
            }
        }
    }

    private data class Choice(val id: String?, val label: String)

    private companion object {
        val AutomaticChoice = Choice(id = null, label = "")
    }
}
