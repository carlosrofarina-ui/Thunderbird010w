package net.thunderbird.feature.ai.search

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isTrue
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Test

class AiSearchConditionsTest {

    @Test
    fun `should convert every filter into a condition`() {
        val filters = AiSearchFilters(
            senders = listOf("fornecedor.com"),
            recipients = listOf("equipe@example.com"),
            text = listOf("boleto"),
            from = LocalDate.of(2026, 10, 1),
            to = LocalDate.of(2026, 10, 31),
            hasAttachment = true,
            attachmentType = ".PDF",
            unread = true,
            starred = true,
            folder = AiSearchFolder.Inbox,
            account = "me@example.com",
        )

        val conditions = filters.toConditions(ZoneOffset.UTC)

        assertThat(conditions).containsExactly(
            AiSearchCondition(AiSearchField.Sender, AiSearchAttribute.Contains, "fornecedor.com"),
            AiSearchCondition(AiSearchField.Recipient, AiSearchAttribute.Contains, "equipe@example.com"),
            AiSearchCondition(AiSearchField.Text, AiSearchAttribute.Contains, "boleto"),
            AiSearchCondition(AiSearchField.Date, AiSearchAttribute.GreaterThanOrEqual, "1790812800000"),
            AiSearchCondition(AiSearchField.Date, AiSearchAttribute.LessThanOrEqual, "1793491199999"),
            AiSearchCondition(AiSearchField.AttachmentCount, AiSearchAttribute.GreaterThanOrEqual, "1"),
            AiSearchCondition(AiSearchField.AttachmentName, AiSearchAttribute.Contains, "%pdf%"),
            AiSearchCondition(AiSearchField.Read, AiSearchAttribute.Equals, "0"),
            AiSearchCondition(AiSearchField.Flagged, AiSearchAttribute.Equals, "1"),
        )
    }

    @Test
    fun `should include the whole last day when converting the period`() {
        val conditions = AiSearchFilters(
            from = LocalDate.of(2026, 3, 15),
            to = LocalDate.of(2026, 3, 15),
        ).toConditions(ZoneOffset.UTC)

        assertThat(conditions).containsExactly(
            AiSearchCondition(AiSearchField.Date, AiSearchAttribute.GreaterThanOrEqual, "1773532800000"),
            AiSearchCondition(AiSearchField.Date, AiSearchAttribute.LessThanOrEqual, "1773619199999"),
        )
    }

    @Test
    fun `should treat a missing attachment as zero`() {
        val conditions = AiSearchFilters(hasAttachment = false).toConditions(ZoneOffset.UTC)

        assertThat(conditions).containsExactly(
            AiSearchCondition(AiSearchField.AttachmentCount, AiSearchAttribute.Equals, "0"),
        )
    }

    @Test
    fun `should drop blank values and duplicates`() {
        val conditions = AiSearchFilters(senders = listOf(" a@example.com ", "", "a@example.com"))
            .toConditions(ZoneOffset.UTC)

        assertThat(conditions).containsExactly(
            AiSearchCondition(AiSearchField.Sender, AiSearchAttribute.Contains, "a@example.com"),
        )
    }

    @Test
    fun `should report a filter with only blank values as empty`() {
        assertThat(AiSearchFilters(senders = listOf(" "), text = listOf("")).isEmpty).isTrue()
        assertThat(AiSearchFilters().toConditions(ZoneOffset.UTC)).isEmpty()
    }
}
