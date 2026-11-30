package net.thunderbird.feature.mail.message.autocalendar

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Counts only, so it is safe to log. */
data class AutoCalendarProcessSummary(
    val processed: Int = 0,
    val added: Int = 0,
    val suggested: Int = 0,
    val discarded: Int = 0,
    val cancelled: Int = 0,
)

/**
 * Second half of the periodic check: takes the messages the pre-filters left pending, gets the bill or the meeting,
 * applies the [DedupPolicy] and, by the mode, adds the event or suggests it.
 *
 * Bills and meetings in the text go to the AI; meetings that come as an `.ics` invitation are read locally, with no
 * AI, and may also update or cancel a meeting that was added before (same UID).
 *
 * At most [maxExtractions] messages go to the AI per run, on top of the per-run limit of the scan, so the cost per
 * account stays bounded. Provider failures stop the run and leave the rest pending for the next one.
 *
 * @param meetingExtractor `null` turns off the AI for meetings in the text; invitations still work.
 */
@Suppress("TooManyFunctions")
class AutoCalendarProcessor(
    private val scanStore: AutoCalendarScanStore,
    private val entryStore: AutoCalendarEntryStore,
    private val source: BillMessageSource,
    private val extractor: BillExtractor,
    private val actions: AutoCalendarEntryActions,
    private val notifier: AutoCalendarNotifier,
    private val meetingExtractor: MeetingExtractor? = null,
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
            val wasSent = if (pending.category == AutoCalendarCategory.Meetings) {
                handleMeeting(pending, run)
            } else {
                handle(pending, run)
            }
            if (wasSent) sent++
        }
        return run.summary
    }

    /** The message, or `null` when it cannot be read (the pending record is then discarded if it will never be). */
    private suspend fun loadMessage(pending: PendingBillMessage, run: Run, textRequired: Boolean): BillMessage? {
        val load = source.load(pending.accountUuid, MeetingKeys.sourceMessageId(pending.messageId))
        // A message with only an invitation has no text for a bill, which is the same as not being readable.
        val message = (load as? BillMessageLoad.Loaded)?.message?.takeIf { !textRequired || it.text.isNotBlank() }
        if (message == null) {
            val stale = run.now.toEpochMilli() - pending.recordedAtMillis > UNAVAILABLE_GRACE_MILLIS
            if (load == BillMessageLoad.Protected || stale) discard(pending, run)
        }
        return message
    }

    /** Returns whether the message was sent to the AI. */
    private suspend fun handle(pending: PendingBillMessage, run: Run): Boolean {
        val message = loadMessage(pending, run, textRequired = true) ?: return false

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
        applyCandidate(pending, message, candidate, bill.confidence, bill.paymentCode, run)
    }

    /** Returns whether the message was sent to the AI. Invitations are read locally and never count. */
    private suspend fun handleMeeting(pending: PendingBillMessage, run: Run): Boolean {
        val message = loadMessage(pending, run, textRequired = false)
        val invite = message?.invite
        return when {
            message == null -> false

            invite != null -> {
                applyInvite(pending, message, invite, run)
                false
            }

            else -> extractMeeting(pending, message, run)
        }
    }

    private suspend fun extractMeeting(pending: PendingBillMessage, message: BillMessage, run: Run): Boolean {
        val ai = meetingExtractor
        if (ai == null) {
            discard(pending, run)
            return false
        }

        val today = run.now.atZone(run.zone).toLocalDate()
        val extraction = ai.extract(pending.accountUuid, message, today)
        if (extraction is MeetingExtraction.Found) {
            val meeting = extraction.meeting
            val candidate = meetingCandidate(
                pending = pending,
                title = meeting.title,
                details = MeetingDetails(
                    startTime = meeting.start.toLocalTime().withSecond(0).withNano(0),
                    durationMinutes = meeting.durationMinutes.coerceIn(1, MeetingDetails.MAX_DURATION_MINUTES),
                    location = meeting.location,
                ),
                date = meeting.start.toLocalDate(),
            )
            applyCandidate(pending, message, candidate, meeting.confidence, null, run)
        }
        if (extraction == MeetingExtraction.NotAMeeting) discard(pending, run)
        if (extraction == MeetingExtraction.NotConfigured || extraction == MeetingExtraction.Failed) {
            run.stopped = true
        }
        return extraction is MeetingExtraction.Found || extraction == MeetingExtraction.NotAMeeting
    }

    private fun meetingCandidate(
        pending: PendingBillMessage,
        title: String,
        details: MeetingDetails,
        date: LocalDate,
    ) = AutoCalendarCandidate(
        accountUuid = pending.accountUuid,
        messageId = pending.messageId,
        category = AutoCalendarCategory.Meetings,
        dueDate = date,
        amountCents = null,
        issuer = title.trim().take(MAX_TITLE_LENGTH),
        meeting = details,
    )

    private suspend fun applyInvite(
        pending: PendingBillMessage,
        message: BillMessage,
        invite: MeetingInvite,
        run: Run,
    ) {
        val candidate = meetingCandidate(
            pending = pending,
            title = invite.title,
            details = MeetingDetails(
                startTime = invite.start.toLocalTime().withSecond(0).withNano(0),
                durationMinutes = durationOf(invite),
                location = invite.location?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_LOCATION_LENGTH),
                uid = invite.uid?.trim()?.takeIf { it.isNotEmpty() },
                sequence = invite.sequence,
            ),
            date = invite.start.toLocalDate(),
        )
        when (val action = MeetingInviteDecider.decide(invite, pending.accountUuid, entryStore.getAll())) {
            MeetingInviteAction.Ignore -> discard(pending, run)
            MeetingInviteAction.Create -> applyCandidate(pending, message, candidate, INVITE_CONFIDENCE, null, run)
            is MeetingInviteAction.Update -> applyUpdate(pending, message, candidate, action.existing, run)
            is MeetingInviteAction.Cancel -> applyCancel(pending, action.existing, run)
        }
    }

    private fun durationOf(invite: MeetingInvite): Int = invite.end
        ?.let { Duration.between(invite.start, it).toMinutes().toInt() }
        ?.coerceIn(1, MeetingDetails.MAX_DURATION_MINUTES)
        ?: MeetingDetails.DEFAULT_DURATION_MINUTES

    /** A newer version of a meeting already known: the old entry (and its event) takes the new details. */
    private suspend fun applyUpdate(
        pending: PendingBillMessage,
        message: BillMessage,
        candidate: AutoCalendarCandidate,
        old: AutoCalendarEntry,
        run: Run,
    ) {
        val key = old.candidate.messageId
        val updated = old.copy(
            candidate = candidate.copy(messageId = key),
            updatedAtMillis = run.now.toEpochMilli(),
            sender = message.sender,
            subject = message.subject,
        )
        if (old.status == AutoCalendarEntryStatus.Added) {
            entryStore.put(updated)
            val result = actions.add(pending.accountUuid, key, run.now, run.zone)
            if (result == AddToCalendarResult.Added) {
                entryStore.get(pending.accountUuid, key)?.let { notifier.notifyUpdated(it) }
                resolve(pending, run) { it.copy(added = it.added + 1) }
            } else {
                // The next run tries again, and this run stops: the cause is shared.
                entryStore.put(old)
                run.stopped = true
            }
        } else {
            val suggestion = updated.copy(status = AutoCalendarEntryStatus.Suggested)
            entryStore.put(suggestion)
            if (run.settings.mode != AutoCalendarMode.SuggestOnly) notifier.notifySuggestion(suggestion)
            resolve(pending, run) { it.copy(suggested = it.suggested + 1) }
        }
    }

    private suspend fun applyCancel(pending: PendingBillMessage, existing: AutoCalendarEntry, run: Run) {
        val key = existing.candidate.messageId
        val cancelled = actions.cancelMeeting(pending.accountUuid, key, run.now)
        if (cancelled != null) {
            notifier.cancel(pending.accountUuid, key)
            notifier.notifyCancelled(cancelled)
        }
        resolve(pending, run) { it.copy(cancelled = it.cancelled + 1) }
    }

    private suspend fun applyCandidate(
        pending: PendingBillMessage,
        message: BillMessage,
        candidate: AutoCalendarCandidate,
        confidence: Double,
        paymentCode: String?,
        run: Run,
    ) {
        val existing = entryStore.get(pending.accountUuid, pending.messageId)
        val dedup = DedupPolicy.decide(candidate, existing, entryStore.getAll())
        val local = run.now.atZone(run.zone).toLocalDateTime()
        val entry = AutoCalendarEntry(
            candidate = candidate,
            status = AutoCalendarEntryStatus.Suggested,
            eventId = existing?.eventId,
            updatedAtMillis = run.now.toEpochMilli(),
            sender = message.sender,
            subject = message.subject,
            paymentCode = paymentCode?.takeIf { run.settings.includePaymentCode },
        )

        val today = local.toLocalDate()
        when (val outcome = AutoCalendarDecider.decide(run.settings, candidate, confidence, dedup, today, local)) {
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
            // Keeps the item pending, so the next run tries again, and stops this run: the cause is shared.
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
        scanStore.markEvaluated(
            pending.accountUuid,
            listOf(MeetingKeys.sourceMessageId(pending.messageId)),
            run.now.toEpochMilli(),
        )
        run.summary = count(run.summary).let { it.copy(processed = it.processed + 1) }
    }

    companion object {
        const val MAX_EXTRACTIONS_PER_RUN = 10
        private const val MAX_TITLE_LENGTH = 80
        private const val MAX_LOCATION_LENGTH = 200

        /** An invitation is structured data, not a guess. */
        private const val INVITE_CONFIDENCE = 1.0
        private val UNAVAILABLE_GRACE_MILLIS = TimeUnit.DAYS.toMillis(3)
    }
}
