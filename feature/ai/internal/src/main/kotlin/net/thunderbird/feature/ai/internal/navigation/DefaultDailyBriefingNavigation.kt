package net.thunderbird.feature.ai.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.ai.internal.briefing.BriefingScreen
import net.thunderbird.feature.ai.navigation.DailyBriefingNavigation
import net.thunderbird.feature.ai.navigation.DailyBriefingRoute

internal class DefaultDailyBriefingNavigation : DailyBriefingNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (DailyBriefingRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<DailyBriefingRoute>(basePath = DailyBriefingRoute.basePath) {
            BriefingScreen(
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
