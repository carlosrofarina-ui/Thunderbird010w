package net.thunderbird.feature.mail.message.autocalendar

/** Counts only, so it is safe to log. */
data class AutoCalendarScanSummary(
    val scanned: Int,
    val candidates: Int,
)

/**
 * One run of the periodic check: reads new Inbox messages of every account, applies the [BillPrefilter] and the
 * [MeetingPrefilter] (each only when its category is on) and records the candidates for the extraction. Does not
 * call the AI and does not write to the calendar.
 */
class AutoCalendarScanner(
    private val mailbox: AutoCalendarMailbox,
    private val scanStore: AutoCalendarScanStore,
    private val entryStore: AutoCalendarEntryStore,
) {

    suspend fun scan(
        settings: AutoCalendarSettings,
        nowMillis: Long,
        maxMessages: Int = AutoCalendarScanPlan.MAX_MESSAGES_PER_RUN,
    ): AutoCalendarScanSummary {
        val prefilter = BillPrefilter(settings.allowedSenders, settings.ignoredSenders)
        val meetingPrefilter = MeetingPrefilter(settings.allowedSenders, settings.ignoredSenders)
        val bills = AutoCalendarCategory.BillsAndInvoices in settings.categories
        val meetings = AutoCalendarCategory.Meetings in settings.categories
        val known = knownMessages()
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

            val evaluated = taken.map { it.messageId }
            candidates += taken.count {
                val isBill = bills && record(prefilter, it, nowMillis)
                val isMeeting = meetings && recordMeeting(meetingPrefilter, it, nowMillis)
                isBill || isMeeting
            }
            scanned += taken.size
            if (evaluated.isNotEmpty()) scanStore.markEvaluated(accountUuid, evaluated, nowMillis)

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
        return AutoCalendarScanSummary(scanned = scanned, candidates = candidates)
    }

    private suspend fun knownMessages(): Set<Pair<String, String>> {
        val evaluated = scanStore.getEvaluated().map { it.accountUuid to it.messageId }
        val pending = scanStore.getPending().map { it.accountUuid to MeetingKeys.sourceMessageId(it.messageId) }
        val entries = entryStore.getAll()
            .map { it.candidate.accountUuid to MeetingKeys.sourceMessageId(it.candidate.messageId) }
        return (evaluated + pending + entries).toSet()
    }

    private suspend fun record(prefilter: BillPrefilter, message: ScannedMessage, nowMillis: Long): Boolean {
        val result = prefilter.evaluate(
            BillPrefilterInput(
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

    private suspend fun recordMeeting(
        prefilter: MeetingPrefilter,
        message: ScannedMessage,
        nowMillis: Long,
    ): Boolean {
        val result = prefilter.evaluate(
            MeetingPrefilterInput(
                senderName = message.senderName,
                senderEmail = message.senderEmail,
                subject = message.subject,
                preview = message.preview,
                hasAttachments = message.hasAttachments,
            ),
        )
        if (result.isCandidate) {
            scanStore.addPending(
                PendingBillMessage(
                    accountUuid = message.accountUuid,
                    messageId = MeetingKeys.entryKey(message.messageId),
                    dateMillis = message.dateMillis,
                    reason = result.reason.toPendingReason(),
                    recordedAtMillis = nowMillis,
                    category = AutoCalendarCategory.Meetings,
                ),
            )
        }
        return result.isCandidate
    }
}
