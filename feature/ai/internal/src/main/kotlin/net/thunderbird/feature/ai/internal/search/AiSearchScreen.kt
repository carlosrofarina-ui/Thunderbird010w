package net.thunderbird.feature.ai.internal.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.collections.immutable.ImmutableList
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.icon.Icon
import net.thunderbird.components.ui.bolt.atom.icon.Icons
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Event
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Phase
import net.thunderbird.feature.ai.internal.search.AiSearchContract.State
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Warning
import net.thunderbird.feature.ai.internal.ui.AiSparkleIcon

@Composable
internal fun AiSearchContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingChip: AiSearchChip? by remember { mutableStateOf(null) }
    var editingValue: String by remember { mutableStateOf("") }

    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double)
            .padding(bottom = BoltTheme.spacings.triple),
    ) {
        AiSearchHeader()
        AiSearchWarning(state.warning)
        TextInput(
            onTextChange = { onEvent(Event.OnQuestionChange(it)) },
            text = state.question,
            label = stringResource(R.string.ai_internal_search_question),
            isSingleLine = false,
            contentPadding = PaddingValues(),
            modifier = Modifier.testTag(AiSearchTestTags.QUESTION),
        )

        if (state.phase == Phase.Review && state.chips.isNotEmpty()) {
            AiSearchChipsSection(
                chips = state.chips,
                onEdit = { chip ->
                    editingChip = chip
                    editingValue = chip.value
                },
                onRemove = { onEvent(Event.OnRemoveChip(it)) },
                onClear = { onEvent(Event.OnClearFilters) },
            )
        }

        AiSearchActions(state = state, onEvent = onEvent)
    }

    val chip = editingChip
    if (chip != null) {
        AiSearchEditDialog(
            value = editingValue,
            onValueChange = { editingValue = it },
            onConfirm = {
                onEvent(Event.OnEditChip(chip, editingValue))
                editingChip = null
            },
            onDismiss = { editingChip = null },
        )
    }
}

@Composable
private fun AiSearchHeader(modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        ) {
            AiSparkleIcon(modifier = Modifier.size(22.dp))
            TextTitleMedium(text = stringResource(R.string.ai_internal_search_title))
        }
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_search_intro),
            color = BoltTheme.colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun AiSearchWarning(warning: Warning?, modifier: Modifier = Modifier) {
    if (warning == null) return

    TextBodyMedium(
        text = warningText(warning),
        color = BoltTheme.colors.error,
        modifier = modifier.testTag(AiSearchTestTags.WARNING),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSearchChipsSection(
    chips: ImmutableList<AiSearchChip>,
    onEdit: (AiSearchChip) -> Unit,
    onRemove: (AiSearchChip) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = modifier.fillMaxWidth(),
    ) {
        TextBodyMedium(text = stringResource(R.string.ai_internal_search_filters))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        ) {
            chips.forEach { chip ->
                AiSearchFilterChip(
                    chip = chip,
                    onEdit = { onEdit(chip) },
                    onRemove = { onRemove(chip) },
                )
            }
        }
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_search_clear),
            onClick = onClear,
            modifier = Modifier.testTag(AiSearchTestTags.CLEAR),
        )
    }
}

@Composable
private fun AiSearchActions(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state.phase) {
        Phase.Asking -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = modifier,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
            TextBodyMedium(text = stringResource(R.string.ai_internal_search_asking))
        }

        Phase.Input -> ButtonFilled(
            text = stringResource(R.string.ai_internal_search_ask),
            onClick = { onEvent(Event.OnAskClick) },
            enabled = state.canSearch && state.isAiAvailable && !state.isLoading,
            modifier = modifier.testTag(AiSearchTestTags.ASK),
        )

        Phase.Fallback -> ButtonFilled(
            text = stringResource(R.string.ai_internal_search_ordinary),
            onClick = { onEvent(Event.OnSearchClick) },
            enabled = state.canSearch,
            modifier = modifier.testTag(AiSearchTestTags.SEARCH),
        )

        Phase.Review -> ButtonFilled(
            text = stringResource(R.string.ai_internal_search_search),
            onClick = { onEvent(Event.OnSearchClick) },
            enabled = state.canSearch,
            modifier = modifier.testTag(AiSearchTestTags.SEARCH),
        )
    }
}

@Composable
private fun AiSearchEditDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        title = stringResource(R.string.ai_internal_search_edit_title),
        confirmText = stringResource(R.string.ai_internal_search_edit_confirm),
        onConfirmClick = onConfirm,
        onDismissRequest = onDismiss,
        dismissText = stringResource(R.string.ai_internal_search_edit_cancel),
        onDismissClick = onDismiss,
        confirmButtonEnabled = value.isNotBlank(),
    ) {
        TextInput(
            onTextChange = onValueChange,
            text = value,
            label = stringResource(R.string.ai_internal_search_edit_label),
            isSingleLine = true,
            contentPadding = PaddingValues(),
            modifier = Modifier.testTag(AiSearchTestTags.EDIT_VALUE),
        )
    }
}

@Composable
private fun AiSearchFilterChip(
    chip: AiSearchChip,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.oneHalf),
        modifier = modifier
            .clip(RoundedCornerShape(BoltTheme.spacings.default))
            .background(BoltTheme.colors.surfaceContainer)
            .padding(start = BoltTheme.spacings.default, end = BoltTheme.spacings.half),
    ) {
        TextLabelLarge(
            text = chipLabel(chip),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .clickable(enabled = chip.isEditable, role = Role.Button, onClick = onEdit)
                .testTag(AiSearchTestTags.chip(chip)),
        )
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.ai_internal_search_remove),
            tint = BoltTheme.colors.onSurfaceVariant,
            modifier = Modifier
                .size(20.dp)
                .clickable(role = Role.Button, onClick = onRemove)
                .testTag(AiSearchTestTags.remove(chip)),
        )
    }
}

@Composable
private fun chipLabel(chip: AiSearchChip): String = when (chip.kind) {
    AiSearchChipKind.Sender -> stringResource(R.string.ai_internal_search_chip_sender, chip.value)

    AiSearchChipKind.Recipient -> stringResource(R.string.ai_internal_search_chip_recipient, chip.value)

    AiSearchChipKind.Text -> stringResource(R.string.ai_internal_search_chip_text, chip.value)

    AiSearchChipKind.From -> stringResource(R.string.ai_internal_search_chip_from, formatDate(chip.value))

    AiSearchChipKind.To -> stringResource(R.string.ai_internal_search_chip_to, formatDate(chip.value))

    AiSearchChipKind.Attachment -> if (chip.value == "true") {
        stringResource(R.string.ai_internal_search_chip_attachment)
    } else {
        stringResource(R.string.ai_internal_search_chip_no_attachment)
    }

    AiSearchChipKind.AttachmentType -> stringResource(R.string.ai_internal_search_chip_attachment_type, chip.value)

    AiSearchChipKind.Unread -> if (chip.value == "true") {
        stringResource(R.string.ai_internal_search_chip_unread)
    } else {
        stringResource(R.string.ai_internal_search_chip_read)
    }

    AiSearchChipKind.Starred -> if (chip.value == "true") {
        stringResource(R.string.ai_internal_search_chip_starred)
    } else {
        stringResource(R.string.ai_internal_search_chip_not_starred)
    }

    AiSearchChipKind.Folder -> stringResource(folderLabel(chip.value))

    AiSearchChipKind.Account -> stringResource(R.string.ai_internal_search_chip_account, chip.value)
}

@Composable
private fun warningText(warning: Warning): String = when (warning) {
    Warning.NotConfigured -> stringResource(R.string.ai_internal_search_warning_not_configured)
    Warning.MonthlyLimitReached -> stringResource(R.string.ai_internal_search_warning_limit)
    Warning.NotUnderstood -> stringResource(R.string.ai_internal_search_warning_not_understood)
    Warning.RequestFailed -> stringResource(R.string.ai_internal_search_warning_failed)
}

private fun formatDate(value: String): String {
    return runCatching { LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }
        .getOrDefault(value)
}

private fun folderLabel(folder: String): Int = when (folder) {
    "Inbox" -> R.string.ai_internal_search_folder_inbox
    "Outbox" -> R.string.ai_internal_search_folder_outbox
    "Sent" -> R.string.ai_internal_search_folder_sent
    "Drafts" -> R.string.ai_internal_search_folder_drafts
    "Trash" -> R.string.ai_internal_search_folder_trash
    "Archive" -> R.string.ai_internal_search_folder_archive
    "Spam" -> R.string.ai_internal_search_folder_spam
    else -> R.string.ai_internal_search_folder_inbox
}

internal object AiSearchTestTags {
    const val QUESTION = "AiSearchQuestion"
    const val ASK = "AiSearchAsk"
    const val SEARCH = "AiSearchSearch"
    const val CLEAR = "AiSearchClear"
    const val WARNING = "AiSearchWarning"
    const val EDIT_VALUE = "AiSearchEditValue"

    fun chip(chip: AiSearchChip): String = "AiSearchChip_${chip.kind}_${chip.value}"

    fun remove(chip: AiSearchChip): String = "AiSearchRemove_${chip.kind}_${chip.value}"
}
