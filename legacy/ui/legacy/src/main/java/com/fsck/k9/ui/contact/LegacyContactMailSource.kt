package com.fsck.k9.ui.contact

import app.k9mail.legacy.mailstore.MessageStoreManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.ai.contact.ContactMailData
import net.thunderbird.feature.ai.contact.ContactMailSource
import net.thunderbird.feature.ai.contact.ContactMessageRow
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

/**
 * Reads the history with one contact from the message store of every account. Only local data is read; a store that
 * fails is skipped instead of breaking the panel.
 */
class LegacyContactMailSource(
    private val accountManager: LegacyAccountManager,
    private val messageStoreManager: MessageStoreManager,
    private val followUpReminderStore: FollowUpReminderStore,
) : ContactMailSource {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun load(address: String, sinceMillis: Long): ContactMailData = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val rows = mutableListOf<ContactMessageRow>()
        var overdue = 0
        val reminders = followUpReminderStore.getAll().filter { it.dueMillis <= now }

        accountManager.findAll().forEach { account ->
            val accountId = account.id.toString()
            try {
                val store = messageStoreManager.getMessageStore(account.id)
                val accountRows = store.getContactMessageRows(address, sinceMillis).map { row ->
                    ContactMessageRow(
                        accountId = accountId,
                        isSent = row.isSent,
                        dateMillis = row.dateMillis,
                        threadKey = row.threadKey,
                        messageIdHeader = row.messageIdHeader,
                        parentDateMillis = row.parentDateMillis,
                        subject = row.subject,
                        snippet = row.snippet,
                    )
                }
                rows += accountRows
                val sentHeaders = accountRows.mapNotNull { it.messageIdHeader?.trim() }.toSet()
                overdue += reminders
                    .filter { it.accountId == accountId && it.messageIdHeader.trim() in sentHeaders }
                    .count { !store.hasReplyTo(it.messageIdHeader) }
            } catch (ignored: Exception) {
                // The account has no usable store; leave it out of the panel.
            }
        }
        ContactMailData(rows = rows, overdueFollowUps = overdue)
    }
}
