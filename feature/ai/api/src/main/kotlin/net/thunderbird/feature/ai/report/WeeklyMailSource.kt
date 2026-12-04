package net.thunderbird.feature.ai.report

/**
 * What the weekly report reads from the mail database. Implemented by the legacy mail store; only local data is
 * read and no subject or body is returned.
 */
interface WeeklyMailSource {
    /** Messages dated from the start of [previous] to the end of [current], for every account. */
    suspend fun load(current: WeeklyWindow, previous: WeeklyWindow): WeeklyMailData
}

/**
 * @property accountNames display names by account id, for the screen only; they never go to the AI.
 * @property unansweredByAccount sent messages with an overdue follow-up reminder that nobody answered (PR-69).
 */
data class WeeklyMailData(
    val rows: List<WeeklyMessageRow>,
    val unansweredByAccount: Map<String, Int>,
    val accountNames: Map<String, String> = emptyMap(),
)
