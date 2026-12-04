package net.thunderbird.feature.ai.internal.focus

import net.thunderbird.feature.ai.copilot.FrequentCorrespondent
import net.thunderbird.feature.focus.FocusPolicy

internal object VipSuggester {
    const val MIN_COUNT = 2
    const val MAX_SUGGESTIONS = 8

    /** Most frequent correspondents who are not VIPs yet, ignoring people with a single message. */
    fun suggest(
        correspondents: List<FrequentCorrespondent>,
        currentVips: Set<String>,
        limit: Int = MAX_SUGGESTIONS,
    ): List<FrequentCorrespondent> {
        val known = currentVips.map(FocusPolicy::normalizeAddress).toSet()
        return correspondents
            .filter { it.count >= MIN_COUNT }
            .filter { FocusPolicy.normalizeAddress(it.email) !in known }
            .distinctBy { FocusPolicy.normalizeAddress(it.email) }
            .sortedByDescending { it.count }
            .take(limit)
    }
}
