package com.fsck.k9.ui.search

import com.fsck.k9.search.folderIdFor
import java.time.ZoneId
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.feature.ai.search.AiSearchAttribute
import net.thunderbird.feature.ai.search.AiSearchCondition
import net.thunderbird.feature.ai.search.AiSearchField
import net.thunderbird.feature.ai.search.AiSearchFilters
import net.thunderbird.feature.ai.search.AiSearchFolder
import net.thunderbird.feature.ai.search.toConditions
import net.thunderbird.feature.mail.folder.FolderRole
import net.thunderbird.feature.mail.folder.api.OutboxFolderManager
import net.thunderbird.feature.search.legacy.LocalMessageSearch
import net.thunderbird.feature.search.legacy.SearchConditionTreeNode
import net.thunderbird.feature.search.legacy.api.MessageSearchField
import net.thunderbird.feature.search.legacy.api.SearchAttribute
import net.thunderbird.feature.search.legacy.api.SearchCondition

/**
 * Builds the existing local search from the filters understood by the AI.
 *
 * Without filters it reproduces the ordinary search: any of sender, recipient, subject or content containing the
 * typed text. With filters, the account and the special folder are resolved on the device and only the remaining
 * conditions go to the search engine.
 */
object AiSearchLocalSearchFactory {

    fun create(
        question: String,
        filters: AiSearchFilters?,
        accounts: List<LegacyAccount>,
        outboxFolderManager: OutboxFolderManager,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): LocalMessageSearch {
        if (filters == null || filters.isEmpty) {
            return ordinarySearch(question)
        }

        val account = filters.account?.let { requested ->
            accounts.firstOrNull {
                it.email.equals(requested, ignoreCase = true) ||
                    it.name?.equals(requested, ignoreCase = true) == true
            }
        }
        val folderRole = filters.folder?.toFolderRole()

        val search = if (account == null && folderRole != null) {
            LocalMessageSearch.createUnifiedSearch(folderRole)
        } else {
            LocalMessageSearch()
        }

        search.isManualSearch = true
        account?.let { search.addAccountId(it.id) }
        if (account != null && folderRole != null) {
            account.folderIdFor(folderRole, outboxFolderManager)?.let { search.addAllowedFolder(it) }
        }

        filters.toConditions(zoneId).forEach { condition ->
            search.and(condition.toTreeNode())
        }

        return search
    }

    private fun ordinarySearch(question: String): LocalMessageSearch {
        val query = question.trim()
        val search = LocalMessageSearch().apply {
            isManualSearch = true
        }
        if (query.isEmpty()) return search

        listOf(
            MessageSearchField.SENDER,
            MessageSearchField.TO,
            MessageSearchField.CC,
            MessageSearchField.BCC,
            MessageSearchField.SUBJECT,
            MessageSearchField.MESSAGE_CONTENTS,
        ).forEach { field ->
            search.or(SearchCondition(field, SearchAttribute.CONTAINS, query))
        }
        return search
    }

    private fun AiSearchCondition.toTreeNode(): SearchConditionTreeNode {
        val builder = when (field) {
            AiSearchField.Text -> {
                val subject = SearchCondition(MessageSearchField.SUBJECT, SearchAttribute.CONTAINS, value)
                val contents = SearchCondition(MessageSearchField.MESSAGE_CONTENTS, SearchAttribute.CONTAINS, value)
                SearchConditionTreeNode.Builder(subject).or(contents)
            }

            else -> SearchConditionTreeNode.Builder(
                SearchCondition(field.toMessageSearchField(), attribute.toSearchAttribute(), value),
            )
        }
        return builder.build()
    }

    private fun AiSearchField.toMessageSearchField(): MessageSearchField = when (this) {
        AiSearchField.Sender -> MessageSearchField.SENDER
        AiSearchField.Recipient -> MessageSearchField.TO
        AiSearchField.Date -> MessageSearchField.DATE
        AiSearchField.AttachmentCount -> MessageSearchField.ATTACHMENT_COUNT
        AiSearchField.AttachmentName -> MessageSearchField.ATTACHMENT_NAME
        AiSearchField.Read -> MessageSearchField.READ
        AiSearchField.Flagged -> MessageSearchField.FLAGGED
        AiSearchField.Text -> MessageSearchField.SUBJECT
    }

    private fun AiSearchAttribute.toSearchAttribute(): SearchAttribute = when (this) {
        AiSearchAttribute.Contains -> SearchAttribute.CONTAINS
        AiSearchAttribute.Equals -> SearchAttribute.EQUALS
        AiSearchAttribute.GreaterThanOrEqual -> SearchAttribute.GREATER_THAN_OR_EQUAL
        AiSearchAttribute.LessThanOrEqual -> SearchAttribute.LESS_THAN_OR_EQUAL
    }

    private fun AiSearchFolder.toFolderRole(): FolderRole = when (this) {
        AiSearchFolder.Inbox -> FolderRole.INBOX
        AiSearchFolder.Outbox -> FolderRole.OUTBOX
        AiSearchFolder.Sent -> FolderRole.SENT
        AiSearchFolder.Drafts -> FolderRole.DRAFTS
        AiSearchFolder.Trash -> FolderRole.TRASH
        AiSearchFolder.Archive -> FolderRole.ARCHIVE
        AiSearchFolder.Spam -> FolderRole.SPAM
    }
}
