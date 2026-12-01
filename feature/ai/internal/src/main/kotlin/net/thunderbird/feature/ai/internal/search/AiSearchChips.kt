package net.thunderbird.feature.ai.internal.search

import java.time.LocalDate
import net.thunderbird.feature.ai.search.AiSearchFilters
import net.thunderbird.feature.ai.search.AiSearchFolder

/**
 * One understood filter shown as a removable chip in the sheet. The kind decides the label and whether the value can
 * be edited.
 */
internal data class AiSearchChip(
    val kind: AiSearchChipKind,
    val value: String,
) {
    val isEditable: Boolean
        get() = kind in EDITABLE_KINDS

    private companion object {
        val EDITABLE_KINDS = setOf(
            AiSearchChipKind.Sender,
            AiSearchChipKind.Recipient,
            AiSearchChipKind.Text,
            AiSearchChipKind.AttachmentType,
            AiSearchChipKind.Account,
        )
    }
}

internal enum class AiSearchChipKind {
    Sender,
    Recipient,
    Text,
    From,
    To,
    Attachment,
    AttachmentType,
    Unread,
    Starred,
    Folder,
    Account,
}

internal fun AiSearchFilters.toChips(): List<AiSearchChip> = buildList {
    senders.filter { it.isNotBlank() }.forEach { add(AiSearchChip(AiSearchChipKind.Sender, it)) }
    recipients.filter { it.isNotBlank() }.forEach { add(AiSearchChip(AiSearchChipKind.Recipient, it)) }
    text.filter { it.isNotBlank() }.forEach { add(AiSearchChip(AiSearchChipKind.Text, it)) }
    from?.let { add(AiSearchChip(AiSearchChipKind.From, it.toString())) }
    to?.let { add(AiSearchChip(AiSearchChipKind.To, it.toString())) }
    hasAttachment?.let { add(AiSearchChip(AiSearchChipKind.Attachment, it.toString())) }
    attachmentType?.takeIf { it.isNotBlank() }?.let { add(AiSearchChip(AiSearchChipKind.AttachmentType, it)) }
    unread?.let { add(AiSearchChip(AiSearchChipKind.Unread, it.toString())) }
    starred?.let { add(AiSearchChip(AiSearchChipKind.Starred, it.toString())) }
    folder?.let { add(AiSearchChip(AiSearchChipKind.Folder, it.name)) }
    account?.takeIf { it.isNotBlank() }?.let { add(AiSearchChip(AiSearchChipKind.Account, it)) }
}

internal fun AiSearchFilters.without(chip: AiSearchChip): AiSearchFilters = when (chip.kind) {
    AiSearchChipKind.Sender -> copy(senders = senders.filterNot { it == chip.value })
    AiSearchChipKind.Recipient -> copy(recipients = recipients.filterNot { it == chip.value })
    AiSearchChipKind.Text -> copy(text = text.filterNot { it == chip.value })
    AiSearchChipKind.From -> copy(from = null)
    AiSearchChipKind.To -> copy(to = null)
    AiSearchChipKind.Attachment -> copy(hasAttachment = null)
    AiSearchChipKind.AttachmentType -> copy(attachmentType = null)
    AiSearchChipKind.Unread -> copy(unread = null)
    AiSearchChipKind.Starred -> copy(starred = null)
    AiSearchChipKind.Folder -> copy(folder = null)
    AiSearchChipKind.Account -> copy(account = null)
}

internal fun AiSearchFilters.with(chip: AiSearchChip, newValue: String): AiSearchFilters {
    val value = newValue.trim()
    if (value.isEmpty()) return without(chip)

    return when (chip.kind) {
        AiSearchChipKind.Sender -> copy(senders = senders.replace(chip.value, value))
        AiSearchChipKind.Recipient -> copy(recipients = recipients.replace(chip.value, value))
        AiSearchChipKind.Text -> copy(text = text.replace(chip.value, value))
        AiSearchChipKind.From -> copy(from = LocalDate.parse(value))
        AiSearchChipKind.To -> copy(to = LocalDate.parse(value))
        AiSearchChipKind.Attachment -> copy(hasAttachment = value.toBooleanStrictOrNull())
        AiSearchChipKind.AttachmentType -> copy(attachmentType = value)
        AiSearchChipKind.Unread -> copy(unread = value.toBooleanStrictOrNull())
        AiSearchChipKind.Starred -> copy(starred = value.toBooleanStrictOrNull())
        AiSearchChipKind.Folder -> copy(folder = AiSearchFolder.fromToken(value))
        AiSearchChipKind.Account -> copy(account = value.lowercase())
    }
}

private fun List<String>.replace(oldValue: String, newValue: String): List<String> {
    return if (oldValue in this) {
        map { if (it == oldValue) newValue else it }
    } else {
        this + newValue
    }
}
