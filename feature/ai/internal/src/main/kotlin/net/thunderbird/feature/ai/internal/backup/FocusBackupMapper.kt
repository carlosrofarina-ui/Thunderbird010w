@file:Suppress("MatchingDeclarationName", "MagicNumber", "ReturnCount")

package net.thunderbird.feature.ai.internal.backup

import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.serialization.Serializable
import net.thunderbird.feature.focus.FocusDuration
import net.thunderbird.feature.focus.FocusPolicy
import net.thunderbird.feature.focus.FocusSchedule
import net.thunderbird.feature.focus.FocusState

/** Focus mode settings. An active session and the held messages are never part of a backup. */
@Serializable
internal data class FocusBackup(
    val vips: List<String> = emptyList(),
    val scheduleEnabled: Boolean = false,
    val scheduleDays: List<Int> = emptyList(),
    val scheduleStartMinute: Int = 9 * MINUTES_PER_HOUR,
    val scheduleEndMinute: Int = 12 * MINUTES_PER_HOUR,
    val lastDuration: String = FocusDuration.Hour1.name,
)

internal const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
internal const val MAX_FOCUS_VIPS = 500

internal fun FocusState.toBackup() = FocusBackup(
    vips = vips.sorted(),
    scheduleEnabled = schedule.enabled,
    scheduleDays = schedule.days.map { it.value }.sorted(),
    scheduleStartMinute = schedule.start.toSecondOfDay() / SECONDS_PER_MINUTE,
    scheduleEndMinute = schedule.end.toSecondOfDay() / SECONDS_PER_MINUTE,
    lastDuration = lastDuration.name,
)

/**
 * Applies the backup over [current], keeping its session and held messages. Returns null when a value is invalid, so
 * the file is refused before anything is written.
 */
internal fun FocusBackup.applyTo(current: FocusState): FocusState? {
    val days = scheduleDays.map { value -> DayOfWeek.entries.firstOrNull { it.value == value } ?: return null }
    val duration = FocusDuration.entries.firstOrNull { it.name == lastDuration } ?: return null
    val validMinutes = scheduleStartMinute in 0 until MINUTES_PER_DAY && scheduleEndMinute in 0 until MINUTES_PER_DAY
    if (!validMinutes || vips.size > MAX_FOCUS_VIPS) return null

    return current.copy(
        vips = vips.map(FocusPolicy::normalizeAddress).filter { it.isNotBlank() }.toSet(),
        schedule = FocusSchedule(
            enabled = scheduleEnabled,
            days = days.toSet(),
            start = LocalTime.ofSecondOfDay((scheduleStartMinute * SECONDS_PER_MINUTE).toLong()),
            end = LocalTime.ofSecondOfDay((scheduleEndMinute * SECONDS_PER_MINUTE).toLong()),
        ),
        lastDuration = duration,
    )
}

private const val SECONDS_PER_MINUTE = 60
