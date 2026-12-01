package net.thunderbird.feature.ai.briefing

import kotlinx.coroutines.flow.Flow

/**
 * When and whether the daily briefing notification is sent.
 *
 * @param enabled Master switch of the daily briefing. On by default, as the feature was requested.
 * @param hour Hour of the day, from 0 to 23, in the time zone of the device.
 * @param minute Minute of the hour, from 0 to 59.
 */
data class DailyBriefingSettings(
    val enabled: Boolean = true,
    val hour: Int = DEFAULT_HOUR,
    val minute: Int = DEFAULT_MINUTE,
) {
    val isValid: Boolean
        get() = hour in FIRST_HOUR..LAST_HOUR && minute in FIRST_MINUTE..LAST_MINUTE

    companion object {
        const val DEFAULT_HOUR = 7
        const val DEFAULT_MINUTE = 30
        const val FIRST_HOUR = 0
        const val LAST_HOUR = 23
        const val FIRST_MINUTE = 0
        const val LAST_MINUTE = 59
    }
}

/** Remembers the preferences of the daily briefing. */
interface DailyBriefingSettingsRepository {
    val settings: Flow<DailyBriefingSettings>

    /** Saves the settings it receives, bringing out-of-range values back into range. */
    suspend fun save(settings: DailyBriefingSettings)
}
