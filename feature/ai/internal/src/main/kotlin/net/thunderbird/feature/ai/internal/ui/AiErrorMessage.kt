package net.thunderbird.feature.ai.internal.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.internal.R

@Composable
internal fun aiErrorMessage(error: AiError): String = stringResource(
    when (error) {
        AiError.NotConfigured -> R.string.ai_internal_settings_error_not_configured
        AiError.Unauthorized -> R.string.ai_internal_settings_error_unauthorized
        AiError.RateLimited -> R.string.ai_internal_settings_error_rate_limited
        AiError.MonthlyLimitReached -> R.string.ai_internal_settings_error_monthly_limit
        AiError.Network -> R.string.ai_internal_settings_error_network
        AiError.Server -> R.string.ai_internal_settings_error_server
        AiError.InvalidResponse -> R.string.ai_internal_settings_error_invalid_response
        AiError.Unknown -> R.string.ai_internal_error_unknown
    },
)
