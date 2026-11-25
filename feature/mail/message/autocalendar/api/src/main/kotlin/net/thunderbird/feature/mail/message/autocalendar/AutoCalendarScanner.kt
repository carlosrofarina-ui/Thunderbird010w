package net.thunderbird.feature.mail.message.autocalendar

/** Counts only, so it is safe to log. */
data class AutoCalendarScanSummary(
    val scanned: Int,
    val candidates: Int,
)

/**
 * One run of the periodic check: reads new Inbox messages of every account, applies the [BillPrefilter] and records
 * the candidates for the AI extraction. Does not call the AI and does not write to the calendar.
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
        val known = knownMessages()
        var scanned = 0
        var candidates = 0

        for (accountUuid in mailbox.accountUuids()) {
            val budget = maxMessages - scanned
            if (budget <= 0) break

            val since = AutoCalendarScanPlan.sinceMillis(scanStore.getCursor(accountUuid), nowMillis)
            val messages = mailbox.findInboxSince(accountUuid, since, budget)
            for (message in messages) {
                if ((message.accountUuid to message.messageId) !in known && record(prefilter, message, nowMillis)) {
                    candidates++
                }
            }
            scanned += messages.size

            val cursor = AutoCalendarScanPlan.nextCursor(
                sinceMillis = since,
                nowMillis = nowMillis,
                lastProcessedMillis = messages.lastOrNull()?.dateMillis,
                hitLimit = messages.size >= budget,
            )
            scanStore.setCursor(accountUuid, cursor)
        }
        return AutoCalendarScanSummary(scanned = scanned, candidates = candidates)
    }

    private suspend fun knownMessages(): Set<Pair<String, String>> {
        val pending = scanStore.getPending().map { it.accountUuid to it.messageId }
        val entries = entryStore.getAll().map { it.candidate.accountUuid to it.candidate.messageId }
        return (pending + entries).toSet()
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
}
