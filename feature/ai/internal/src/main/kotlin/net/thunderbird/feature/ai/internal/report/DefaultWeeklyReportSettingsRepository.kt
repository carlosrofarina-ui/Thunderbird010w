package net.thunderbird.feature.ai.internal.report

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.ai.report.WeeklyReportAvailability
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository

internal class DefaultWeeklyReportSettingsRepository(
    private val configStore: WeeklyReportConfigStore,
) : WeeklyReportSettingsRepository {

    override val settings: Flow<WeeklyReportSettings> = configStore.config.map { it.sanitized() }

    override suspend fun save(settings: WeeklyReportSettings) {
        val safe = settings.sanitized()
        configStore.update { safe }
    }
}

internal class DefaultWeeklyReportAvailability(
    private val featureFlagProvider: FeatureFlagProvider,
) : WeeklyReportAvailability {
    override fun isEnabled(): Boolean = featureFlagProvider.provide(GeneratedFeatureFlagKey.WEEKLY_REPORT).isEnabled()
}
