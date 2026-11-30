package net.thunderbird.feature.ai.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryScreen
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsScreen
import net.thunderbird.feature.ai.navigation.AutoCalendarNavigation
import net.thunderbird.feature.ai.navigation.AutoCalendarRoute

internal class DefaultAutoCalendarNavigation : AutoCalendarNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (AutoCalendarRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<AutoCalendarRoute.Settings>(basePath = AutoCalendarRoute.Settings.basePath) {
            AutoCalendarSettingsScreen(
                onBack = onBack,
                onOpenHistory = { onFinish(AutoCalendarRoute.History) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        deepLinkComposable<AutoCalendarRoute.History>(basePath = AutoCalendarRoute.History.basePath) {
            AutoCalendarHistoryScreen(
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
