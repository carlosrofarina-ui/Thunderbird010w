package com.fsck.k9.ui.report

import app.k9mail.legacy.mailstore.MessageStoreManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.ai.report.WeeklyMailData
import net.thunderbird.feature.ai.report.WeeklyMailSource
import net.thunderbird.feature.ai.report.WeeklyMessageRow
import net.thunderbird.feature.ai.report.WeeklyWindow
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

/**
 * Reads the weekly numbers from the message store of every account. Only local data is read; a store that fails is
 * skipped instead of breaking the report.
 */
class LegacyWeeklyMailSource(
    private val accountManager: LegacyAccountManager,
    private val messageStoreManager: MessageStoreManager,
    private val followUpReminderStore: FollowUpReminderStore,
) : WeeklyMailSource {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun load(current: WeeklyWindow, previous: WeeklyWindow): WeeklyMailData =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val rows = mutableListOf<WeeklyMessageRow>()
            val unanswered = mutableMapOf<String, Int>()
            val names = mutableMapOf<String, String>()
            val overdue = followUpReminderStore.getAll().filter { it.dueMillis <= now }

            accountManager.findAll().forEach { account ->
                val accountId = account.id.toString()
                names[accountId] = account.profile.name.orEmpty()
                try {
                    val store = messageStoreManager.getMessageStore(account.id)
                    store.getWeeklyMessageRows(previous.startMillis, current.endMillis).mapTo(rows) { row ->
                        WeeklyMessageRow(
                            accountId = accountId,
                            isSent = row.isSent,
                            dateMillis = row.dateMillis,
                            sender = row.senderAddress,
                            parentArrivalMillis = row.parentArrivalMillis,
                        )
                    }
                    val count = overdue
                        .filter { it.accountId == accountId }
                        .count { !store.hasReplyTo(it.messageIdHeader) }
                    if (count > 0) unanswered[accountId] = count
                } catch (ignored: Exception) {
                    // The account has no usable store; leave it out of the report.
                }
            }
            WeeklyMailData(rows = rows, unansweredByAccount = unanswered, accountNames = names)
        }
}
