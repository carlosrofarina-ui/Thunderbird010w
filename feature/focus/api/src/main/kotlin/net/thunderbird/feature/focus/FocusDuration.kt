package net.thunderbird.feature.focus

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** How long a manually started focus lasts. */
enum class FocusDuration {
    Min30,
    Hour1,
    Hour2,
    UntilTomorrow8,
    UntilOff,
    ;

    /** The epoch millis at which this focus ends, or null when it lasts until the user turns it off. */
    fun endsAtMillis(nowMillis: Long, zone: ZoneId): Long? = when (this) {
        Min30 -> nowMillis + TimeUnit.MINUTES.toMillis(MINUTES_30)

        Hour1 -> nowMillis + TimeUnit.HOURS.toMillis(1)

        Hour2 -> nowMillis + TimeUnit.HOURS.toMillis(2)

        UntilOff -> null

        UntilTomorrow8 -> {
            val now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), zone)
            now.toLocalDate().plusDays(1).atTime(TOMORROW_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        }
    }

    private companion object {
        const val TOMORROW_HOUR = 8
        const val MINUTES_30 = 30L
    }
}
