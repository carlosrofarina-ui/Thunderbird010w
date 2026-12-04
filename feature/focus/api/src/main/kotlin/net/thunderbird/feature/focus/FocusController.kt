package net.thunderbird.feature.focus

import java.time.ZoneId

/**
 * Starts, stops and answers "is focus on now?".
 * All decisions are lazy against the clock, so nothing relies on a timer firing.
 */
@Suppress("TooManyFunctions")
class FocusController(
    private val store: FocusStore,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun isActive(nowMillis: Long): Boolean = effectiveEndMillis(nowMillis) != NOT_ACTIVE

    /** Latest end among the active sources; null while it lasts until turned off; [NOT_ACTIVE] when off. */
    suspend fun effectiveEndMillis(nowMillis: Long): Long? {
        val state = store.get()
        val manual = manualEnd(state, nowMillis)
        val schedule = scheduleEnd(state, nowMillis)
        return when {
            manual == NOT_ACTIVE && schedule == NOT_ACTIVE -> NOT_ACTIVE
            manual == NOT_ACTIVE -> schedule
            schedule == NOT_ACTIVE -> manual
            manual == null || schedule == null -> null
            else -> maxOf(manual, schedule)
        }
    }

    suspend fun start(duration: FocusDuration, nowMillis: Long) {
        store.update {
            it.copy(
                manualStartedAtMillis = nowMillis,
                manualEndsAtMillis = duration.endsAtMillis(nowMillis, zone),
                scheduleSuppressedUntilMillis = null,
                lastDuration = duration,
            )
        }
    }

    /** Turns focus off (manual and the current schedule block) and returns what was held, if anything. */
    suspend fun stop(nowMillis: Long): FocusExitSummary? {
        val block = store.get().schedule.currentBlockEndMillis(nowMillis, zone)
        var summary: FocusExitSummary? = null
        store.update { state ->
            summary = state.held.toSummary()
            state.copy(
                manualStartedAtMillis = null,
                manualEndsAtMillis = null,
                scheduleSuppressedUntilMillis = block ?: state.scheduleSuppressedUntilMillis,
                held = emptyList(),
            )
        }
        return summary
    }

    /** When focus is over and messages are still held, clears them and returns the summary (once). */
    suspend fun collectExitIfEnded(nowMillis: Long): FocusExitSummary? {
        if (isActive(nowMillis)) return null
        var summary: FocusExitSummary? = null
        store.update { state ->
            summary = state.held.toSummary()
            state.copy(held = emptyList())
        }
        return summary
    }

    suspend fun addHeld(message: HeldMessage) {
        store.update { state ->
            val without = state.held.filterNot { it.matches(message.accountUuid, message.messageId) }
            state.copy(held = (without + message).takeLast(MAX_HELD))
        }
    }

    suspend fun markUrgent(accountUuid: String, messageId: String) {
        store.update { state ->
            state.copy(held = state.held.map { if (it.matches(accountUuid, messageId)) it.copy(urgent = true) else it })
        }
    }

    suspend fun removeHeld(accountUuid: String, messageId: String) {
        store.update { state -> state.copy(held = state.held.filterNot { it.matches(accountUuid, messageId) }) }
    }

    @Suppress("ReturnCount")
    private fun manualEnd(state: FocusState, nowMillis: Long): Long? {
        if (state.manualStartedAtMillis == null) return NOT_ACTIVE
        val end = state.manualEndsAtMillis ?: return null
        return if (nowMillis < end) end else NOT_ACTIVE
    }

    private fun scheduleEnd(state: FocusState, nowMillis: Long): Long? {
        val blockEnd = state.schedule.currentBlockEndMillis(nowMillis, zone) ?: return NOT_ACTIVE
        val suppressed = state.scheduleSuppressedUntilMillis
        return if (suppressed != null && nowMillis < suppressed) NOT_ACTIVE else blockEnd
    }

    private fun HeldMessage.matches(account: String, id: String) = accountUuid == account && messageId == id

    private fun List<HeldMessage>.toSummary(): FocusExitSummary? =
        if (isEmpty()) null else FocusExitSummary(total = size, urgent = count { it.urgent })

    companion object {
        const val MAX_HELD = 500

        /** Sentinel for "not active"; distinct from null, which means "no end". */
        const val NOT_ACTIVE: Long = Long.MIN_VALUE
    }
}
