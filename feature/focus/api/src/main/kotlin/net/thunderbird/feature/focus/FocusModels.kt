package net.thunderbird.feature.focus

import kotlinx.coroutines.flow.StateFlow

/** A new e-mail whose notification was held while focus was active. [messageId] is the message reference string. */
data class HeldMessage(
    val accountUuid: String,
    val messageId: String,
    val sender: String,
    val receivedAtMillis: Long,
    val urgent: Boolean = false,
)

/**
 * Everything the focus mode persists. [manualStartedAtMillis] is null when no manual focus runs;
 * [manualEndsAtMillis] null with a start means "until turned off". [scheduleSuppressedUntilMillis] keeps the
 * schedule from re-enabling focus in the block the user just turned off.
 */
data class FocusState(
    val manualStartedAtMillis: Long? = null,
    val manualEndsAtMillis: Long? = null,
    val scheduleSuppressedUntilMillis: Long? = null,
    val vips: Set<String> = emptySet(),
    val schedule: FocusSchedule = FocusSchedule.Default,
    val held: List<HeldMessage> = emptyList(),
    val lastDuration: FocusDuration = FocusDuration.Hour1,
)

data class FocusExitSummary(val total: Int, val urgent: Int)

interface FocusStore {
    val state: StateFlow<FocusState>

    suspend fun get(): FocusState

    suspend fun update(transform: (FocusState) -> FocusState)
}
