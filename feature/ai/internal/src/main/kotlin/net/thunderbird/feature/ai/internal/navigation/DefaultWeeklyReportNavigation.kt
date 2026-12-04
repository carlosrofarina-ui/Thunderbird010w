package net.thunderbird.feature.ai.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.ai.internal.report.WeeklyReportScreen
import net.thunderbird.feature.ai.navigation.WeeklyReportNavigation
import net.thunderbird.feature.ai.navigation.WeeklyReportRoute

internal class DefaultWeeklyReportNavigation : WeeklyReportNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (WeeklyReportRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<WeeklyReportRoute>(basePath = WeeklyReportRoute.basePath) {
            WeeklyReportScreen(
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
