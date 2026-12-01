package net.thunderbird.feature.ai.internal.briefing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository

internal class DefaultDailyBriefingSettingsRepository(
    private val configStore: DailyBriefingConfigStore,
) : DailyBriefingSettingsRepository {

    override val settings: Flow<DailyBriefingSettings> = configStore.config.map { config ->
        DailyBriefingSettings(
            enabled = config.enabled,
            hour = config.hour,
            minute = config.minute,
        ).sanitized()
    }

    override suspend fun save(settings: DailyBriefingSettings) {
        val safe = settings.sanitized()
        configStore.update {
            DailyBriefingConfig(
                enabled = safe.enabled,
                hour = safe.hour,
                minute = safe.minute,
            )
        }
    }

    /** Out-of-range values are brought back into range instead of rejecting the whole setting. */
    private fun DailyBriefingSettings.sanitized(): DailyBriefingSettings = copy(
        hour = hour.coerceIn(DailyBriefingSettings.FIRST_HOUR, DailyBriefingSettings.LAST_HOUR),
        minute = minute.coerceIn(DailyBriefingSettings.FIRST_MINUTE, DailyBriefingSettings.LAST_MINUTE),
    )
}
