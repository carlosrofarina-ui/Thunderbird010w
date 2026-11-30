package net.thunderbird.feature.mail.message.autocalendar

import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Counts only, so it is safe to log. */
data class AutoCalendarProcessSummary(
    val processed: Int = 0,
    val added: Int = 0,
    val suggested: Int = 0,
    val discarded: Int = 0,
)

/**
 * Second half of the periodic check: takes the messages the pre-filter left pending, asks the AI for the bill, applies
 * the [DedupPolicy] and, by the mode, adds the event or suggests it.
 *
 * At most [maxExtractions] messages go to the AI per run, on top of the per-run limit of the scan, so the cost per
 * account stays bounded. Provider failures stop the run and leave the rest pending for the next one.
 */
class AutoCalendarProcessor(
    private val scanStore: AutoCalendarScanStore,
    private val entryStore: AutoCalendarEntryStore,
    private val source: BillMessageSource,
    private val extractor: BillExtractor,
    private val actions: AutoCalendarEntryActions,
    private val notifier: AutoCalendarNotifier,
) {
    private class Run(val settings: AutoCalendarSettings, val now: Instant, val zone: ZoneId) {
        var summary = AutoCalendarProcessSummary()
        var stopped = false
    }

    suspend fun process(
        settings: AutoCalendarSettings,
        now: Instant,
        zone: ZoneId,
        maxExtractions: Int = MAX_EXTRACTIONS_PER_RUN,
    ): AutoCalendarProcessSummary {
        val run = Run(settings, now, zone)
        var sent = 0
        for (pending in scanStore.getPending().sortedBy { it.dateMillis }) {
            if (sent >= maxExtractions || run.stopped) break
            if (handle(pending, run)) sent++
        }
        return run.summary
    }

    /** Returns whether the message was sent to the AI. */
    private suspend fun handle(pending: PendingBillMessage, run: Run): Boolean {
        val load = source.load(pending.accountUuid, pending.messageId)
        val message = (load as? BillMessageLoad.Loaded)?.message
        if (message == null) {
            val stale = run.now.toEpochMilli() - pending.recordedAtMillis > UNAVAILABLE_GRACE_MILLIS
            if (load == BillMessageLoad.Protected || stale) discard(pending, run)
            return false
        }

        val today = run.now.atZone(run.zone).toLocalDate()
        val extraction = extractor.extract(pending.accountUuid, message, today)
        if (extraction is BillExtraction.Found) apply(pending, message, extraction.bill, run)
        if (extraction == BillExtraction.NotABill) discard(pending, run)
        // Without consent nothing was sent and the message stays for another run. A provider failure stops the run.
        if (extraction == BillExtraction.NotConfigured || extraction == BillExtraction.Failed) run.stopped = true
        return extraction is BillExtraction.Found || extraction == BillExtraction.NotABill
    }

    private suspend fun apply(pending: PendingBillMessage, message: BillMessage, bill: ExtractedBill, run: Run) {
        val candidate = AutoCalendarCandidate(
            accountUuid = pending.accountUuid,
            messageId = pending.messageId,
            category = bill.category,
            dueDate = bill.dueDate,
            amountCents = bill.amountCents,
            issuer = bill.issuer,
        )
        val existing = entryStore.get(pending.accountUuid, pending.messageId)
        val dedup = DedupPolicy.decide(candidate, existing, entryStore.getAll())
        val today = run.now.atZone(run.zone).toLocalDate()
        val entry = AutoCalendarEntry(
            candidate = candidate,
            status = AutoCalendarEntryStatus.Suggested,
            eventId = existing?.eventId,
            updatedAtMillis = run.now.toEpochMilli(),
            sender = message.sender,
            subject = message.subject,
            paymentCode = bill.paymentCode?.takeIf { run.settings.includePaymentCode },
        )

        when (val outcome = AutoCalendarDecider.decide(run.settings, candidate, bill.confidence, dedup, today)) {
            is AutoCalendarOutcome.Discard -> discard(pending, run)

            is AutoCalendarOutcome.Suggest -> {
                entryStore.put(entry)
                if (outcome.notify) notifier.notifySuggestion(entry)
                resolve(pending, run) { it.copy(suggested = it.suggested + 1) }
            }

            AutoCalendarOutcome.AddNow -> addNow(pending, entry, run)

            is AutoCalendarOutcome.UpdateExisting ->
                addNow(pending, entry.copy(status = AutoCalendarEntryStatus.Added, eventId = outcome.eventId), run)
        }
    }

    private suspend fun addNow(pending: PendingBillMessage, entry: AutoCalendarEntry, run: Run) {
        entryStore.put(entry)
        val result = actions.add(pending.accountUuid, pending.messageId, run.now, run.zone)
        if (result == AddToCalendarResult.Added) {
            entryStore.get(pending.accountUuid, pending.messageId)?.let { added ->
                if (entry.status == AutoCalendarEntryStatus.Suggested) notifier.notifyAdded(added)
            }
            resolve(pending, run) { it.copy(added = it.added + 1) }
        } else {
            // Keeps the bill pending, so the next run tries again, and stops this run: the cause is shared.
            entryStore.put(entry.copy(status = AutoCalendarEntryStatus.Failed))
            run.stopped = true
        }
    }

    private suspend fun discard(pending: PendingBillMessage, run: Run) {
        resolve(pending, run) { it.copy(discarded = it.discarded + 1) }
    }

    private suspend fun resolve(
        pending: PendingBillMessage,
        run: Run,
        count: (AutoCalendarProcessSummary) -> AutoCalendarProcessSummary,
    ) {
        scanStore.removePending(pending.accountUuid, pending.messageId)
        scanStore.markEvaluated(pending.accountUuid, listOf(pending.messageId), run.now.toEpochMilli())
        run.summary = count(run.summary).let { it.copy(processed = it.processed + 1) }
    }

    companion object {
        const val MAX_EXTRACTIONS_PER_RUN = 10
        private val UNAVAILABLE_GRACE_MILLIS = TimeUnit.DAYS.toMillis(3)
    }
}
