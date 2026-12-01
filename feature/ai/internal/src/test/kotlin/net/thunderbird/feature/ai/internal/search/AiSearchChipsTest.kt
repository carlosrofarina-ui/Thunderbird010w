package net.thunderbird.feature.ai.internal.search

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.time.LocalDate
import kotlin.test.Test
import net.thunderbird.feature.ai.search.AiSearchFilters
import net.thunderbird.feature.ai.search.AiSearchFolder

class AiSearchChipsTest {

    @Test
    fun `should turn every filter into a chip`() {
        val chips = AiSearchFilters(
            senders = listOf("fornecedor.com"),
            recipients = listOf("equipe@example.com"),
            text = listOf("boleto"),
            from = LocalDate.of(2026, 10, 1),
            to = LocalDate.of(2026, 10, 31),
            hasAttachment = true,
            attachmentType = "pdf",
            unread = true,
            starred = false,
            folder = AiSearchFolder.Inbox,
            account = "me@example.com",
        ).toChips()

        assertThat(chips.map { it.kind }).containsExactly(
            AiSearchChipKind.Sender,
            AiSearchChipKind.Recipient,
            AiSearchChipKind.Text,
            AiSearchChipKind.From,
            AiSearchChipKind.To,
            AiSearchChipKind.Attachment,
            AiSearchChipKind.AttachmentType,
            AiSearchChipKind.Unread,
            AiSearchChipKind.Starred,
            AiSearchChipKind.Folder,
            AiSearchChipKind.Account,
        )
    }

    @Test
    fun `should remove only the selected chip`() {
        val filters = AiSearchFilters(senders = listOf("a@example.com", "b@example.com"), unread = true)

        val updated = filters.without(AiSearchChip(AiSearchChipKind.Sender, "a@example.com"))

        assertThat(updated.senders).containsExactly("b@example.com")
        assertThat(updated.unread).isEqualTo(true)
    }

    @Test
    fun `should edit the value of a text chip and keep the others`() {
        val filters = AiSearchFilters(senders = listOf("a@example.com"), unread = true)

        val updated = filters.with(AiSearchChip(AiSearchChipKind.Sender, "a@example.com"), "b@example.com")

        assertThat(updated.senders).containsExactly("b@example.com")
        assertThat(updated.unread).isEqualTo(true)
    }

    @Test
    fun `should only offer text values for editing`() {
        val chips = AiSearchFilters(
            senders = listOf("a@example.com"),
            from = LocalDate.of(2026, 10, 1),
            folder = AiSearchFolder.Inbox,
        ).toChips()

        val sender = chips.first { it.kind == AiSearchChipKind.Sender }
        val from = chips.first { it.kind == AiSearchChipKind.From }

        assertThat(sender.isEditable).isTrue()
        assertThat(from.isEditable).isFalse()
    }
}
