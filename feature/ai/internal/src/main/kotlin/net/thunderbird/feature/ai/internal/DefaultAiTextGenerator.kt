package net.thunderbird.feature.ai.internal

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.client.AiChatClient
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageNotifier
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository

/**
 * Only sends a request when the assistant is available in this build, the user enabled it, the settings are
 * complete and the monthly spending cap (when set) allows the call.
 *
 * Automatic calls are blocked as soon as the cap is reached. Manual calls keep working, because the user explicitly
 * asked for them; they still count towards the cap and the report.
 */
internal class DefaultAiTextGenerator(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val chatClient: AiChatClient,
    private val usageRepository: AiUsageRepository,
    private val usageNotifier: AiUsageNotifier,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneId: () -> ZoneId = ZoneId::systemDefault,
) : AiTextGenerator {

    override fun generate(request: AiTextRequest): Flow<AiTextResult> = flow {
        val settings = settingsRepository.settings.first()
        if (!availability.isAssistantAvailable() || !settings.isEnabled || !settings.isComplete) {
            emit(AiTextResult.Failed(AiError.NotConfigured))
            return@flow
        }

        if (isBlockedByLimit(settings, request)) {
            emit(AiTextResult.Failed(AiError.MonthlyLimitReached))
            return@flow
        }

        var completed = false
        chatClient.streamChat(
            connection = AiConnection(
                baseUrl = settings.baseUrl,
                model = settings.model,
                apiKey = settings.apiKey,
            ),
            request = request,
        ).collect { result ->
            if (result == AiTextResult.Completed) completed = true
            emit(result)
        }

        if (completed) {
            warnIfNeeded(settings)
        }
    }

    @Suppress("ReturnCount")
    private suspend fun isBlockedByLimit(settings: AiSettings, request: AiTextRequest): Boolean {
        if (!settings.hasMonthlyLimit || !request.purpose.isAutomatic) return false
        val total = currentMonthTotal() ?: return false
        return total >= settings.monthlyLimitUsd
    }

    @Suppress("ReturnCount")
    private suspend fun warnIfNeeded(settings: AiSettings) {
        if (!settings.hasMonthlyLimit) return
        val total = currentMonthTotal() ?: return
        if (total < settings.monthlyLimitUsd * WARNING_FRACTION) return

        val month = currentMonth()
        if (runCatching { usageRepository.warnedMonth() }.getOrNull() == month) return

        runCatching { usageRepository.markWarnedMonth(month) }
        runCatching { usageNotifier.notifyWarning(total, settings.monthlyLimitUsd) }
    }

    private suspend fun currentMonthTotal(): Double? {
        return runCatching { usageRepository.totals(clock(), zoneId()).totalUsd }.getOrNull()
    }

    private fun currentMonth(): String = YearMonth.from(Instant.ofEpochMilli(clock()).atZone(zoneId())).toString()

    private companion object {
        const val WARNING_FRACTION = 0.8
    }
}
