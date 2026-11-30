package net.thunderbird.feature.ai.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.ai.internal.ui.AiSettingsScreen
import net.thunderbird.feature.ai.navigation.AiSettingsNavigation
import net.thunderbird.feature.ai.navigation.AiSettingsRoute

internal class DefaultAiSettingsNavigation : AiSettingsNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (AiSettingsRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<AiSettingsRoute>(basePath = AiSettingsRoute.basePath) {
            AiSettingsScreen(
                onBack = onBack,
                onOpenAutoCalendar = { onFinish(AiSettingsRoute) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
