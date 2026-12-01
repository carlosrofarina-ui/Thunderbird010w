package net.thunderbird.feature.mail.message.signature

import androidx.compose.runtime.Composable

/** What the chip above the message body shows. */
data class SignatureChipState(
    val currentName: String?,
    val isAutomatic: Boolean,
    val isAiSuggested: Boolean,
    val options: List<SignatureOption>,
    val canSuggest: Boolean,
    val isSuggesting: Boolean,
)

/**
 * Quick signature switcher shown in the composer. [onSelect] receives a signature id, or `null` to go back to the
 * automatic choice.
 */
interface SignatureChip {
    @Composable
    fun Content(
        state: SignatureChipState,
        onSelect: (String?) -> Unit,
        onRequestSuggestion: () -> Unit,
    )
}
