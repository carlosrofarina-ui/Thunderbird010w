package net.thunderbird.feature.ai.internal.briefing

import java.time.ZoneId

/** Supplies the current time and zone, so the tests can fix the day of the briefing. */
internal interface BriefingClock {
    fun nowMillis(): Long

    fun zoneId(): ZoneId
}

internal class DefaultBriefingClock : BriefingClock {
    override fun nowMillis(): Long = System.currentTimeMillis()

    override fun zoneId(): ZoneId = ZoneId.systemDefault()
}
