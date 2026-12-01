package net.thunderbird.feature.mail.message.autocalendar

/** Counts only, so it is safe to log. */
data class TaskScanSummary(
    val scanned: Int,
    val candidates: Int,
)

/** Reads the local message database for the task check. Never contacts a server. */
interface TaskMailbox {
    /** Accounts that have an Inbox to look at. */
    fun accountUuids(): List<String>

    /**
     * Inbox messages of the account received at or after [sinceMillis], oldest first, at most [limit]. Only local
     * data is read.
     */
    suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<ScannedMessage>
}

/**
 * One run of the periodic task check: reads new Inbox messages of every account, applies the [TaskPrefilter] and
 * records the candidates for the AI extraction. Does not call the AI.
 */
class TaskScanner(
    private val mailbox: TaskMailbox,
    private val scanStore: TaskScanStore,
) {

    suspend fun scan(
        settings: TaskSettings,
        nowMillis: Long,
        maxMessages: Int = TaskScanPlan.MAX_MESSAGES_PER_RUN,
    ): TaskScanSummary {
        if (!settings.enabled) return TaskScanSummary(scanned = 0, candidates = 0)

        val prefilter = TaskPrefilter()
        val known = scanStore.getEvaluated().map { it.accountUuid to it.messageId }.toSet()
        val accounts = mailbox.accountUuids()
        val budget = AutoCalendarScanPlan.budgetPerAccount(maxMessages, accounts.size)
        var scanned = 0
        var candidates = 0

        for (accountUuid in accounts) {
            val since = AutoCalendarScanPlan.sinceMillis(scanStore.getCursor(accountUuid), nowMillis)
            val knownHere = known.filter { it.first == accountUuid }.mapTo(mutableSetOf()) { it.second }
            // Already known messages inside the overlap must not eat the budget, so ask for that many more.
            val fetchLimit = budget + knownHere.size
            val fetched = mailbox.findInboxSince(accountUuid, since, fetchLimit)
            val unknown = fetched.filter { it.messageId !in knownHere }
            val taken = unknown.take(budget)

            candidates += taken.count { record(prefilter, it, nowMillis) }
            scanned += taken.size
            if (taken.isNotEmpty()) scanStore.markEvaluated(accountUuid, taken.map { it.messageId }, nowMillis)

            val overBudget = unknown.size > budget
            val processed = if (overBudget) fetched.take(fetched.indexOf(taken.last()) + 1) else fetched
            val cursor = AutoCalendarScanPlan.nextCursor(
                sinceMillis = since,
                nowMillis = nowMillis,
                lastProcessedMillis = processed.lastOrNull()?.dateMillis,
                hitLimit = overBudget || fetched.size >= fetchLimit,
            )
            scanStore.setCursor(accountUuid, cursor)
        }
        return TaskScanSummary(scanned = scanned, candidates = candidates)
    }

    private suspend fun record(prefilter: TaskPrefilter, message: ScannedMessage, nowMillis: Long): Boolean {
        val result = prefilter.evaluate(
            TaskPrefilterInput(
                senderName = message.senderName,
                senderEmail = message.senderEmail,
                subject = message.subject,
                preview = message.preview,
            ),
        )
        if (result.isCandidate) {
            scanStore.addPending(
                PendingBillMessage(
                    accountUuid = message.accountUuid,
                    messageId = message.messageId,
                    dateMillis = message.dateMillis,
                    reason = result.reason,
                    recordedAtMillis = nowMillis,
                ),
            )
        }
        return result.isCandidate
    }
}
