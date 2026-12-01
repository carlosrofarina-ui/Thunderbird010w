package net.thunderbird.feature.mail.message.autocalendar

import kotlinx.coroutines.flow.Flow

/**
 * Settings of the task extraction.
 *
 * @param enabled Master switch of the periodic check. On by default, as the feature was requested.
 */
data class TaskSettings(
    val enabled: Boolean = true,
)

interface TaskSettingsRepository {
    val settings: Flow<TaskSettings>

    /** Saves the result of [transform]. */
    suspend fun update(transform: (TaskSettings) -> TaskSettings)
}
