package net.thunderbird.feature.ai.report

import kotlinx.coroutines.flow.Flow

/**
 * When and whether the weekly report notification is sent.
 *
 * @param dayOfWeek 1 = Monday … 7 = Sunday.
 */
data class WeeklyReportSettings(
    val enabled: Boolean = true,
    val dayOfWeek: Int = DEFAULT_DAY,
    val hour: Int = DEFAULT_HOUR,
    val minute: Int = DEFAULT_MINUTE,
) {
    val isValid: Boolean
        get() = dayOfWeek in FIRST_DAY..LAST_DAY && hour in 0..LAST_HOUR && minute in 0..LAST_MINUTE

    fun sanitized(): WeeklyReportSettings = copy(
        dayOfWeek = dayOfWeek.coerceIn(FIRST_DAY, LAST_DAY),
        hour = hour.coerceIn(0, LAST_HOUR),
        minute = minute.coerceIn(0, LAST_MINUTE),
    )

    companion object {
        const val DEFAULT_DAY = 1
        const val DEFAULT_HOUR = 8
        const val DEFAULT_MINUTE = 0
        const val FIRST_DAY = 1
        const val LAST_DAY = 7
        const val LAST_HOUR = 23
        const val LAST_MINUTE = 59
    }
}

/** Remembers the preferences of the weekly report. */
interface WeeklyReportSettingsRepository {
    val settings: Flow<WeeklyReportSettings>

    /** Saves the settings, bringing out-of-range values back into range. */
    suspend fun save(settings: WeeklyReportSettings)
}

/** Whether the weekly report feature flag is on. Independent of the AI assistant: only the highlights need it. */
interface WeeklyReportAvailability {
    fun isEnabled(): Boolean
}
