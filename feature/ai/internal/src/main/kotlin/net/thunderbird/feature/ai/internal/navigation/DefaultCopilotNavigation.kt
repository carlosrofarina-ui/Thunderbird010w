package net.thunderbird.feature.ai.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.ai.internal.copilot.CopilotScreen
import net.thunderbird.feature.ai.navigation.CopilotNavigation
import net.thunderbird.feature.ai.navigation.CopilotRoute

internal class DefaultCopilotNavigation : CopilotNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (CopilotRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<CopilotRoute>(basePath = CopilotRoute.basePath) {
            CopilotScreen(
                onBack = onBack,
                onShortcutClick = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
