package net.thunderbird.feature.ai.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.ai.internal.focus.FocusScreen
import net.thunderbird.feature.ai.navigation.FocusNavigation
import net.thunderbird.feature.ai.navigation.FocusRoute

internal class DefaultFocusNavigation : FocusNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (FocusRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<FocusRoute>(basePath = FocusRoute.basePath) {
            FocusScreen(onBack = onBack, modifier = Modifier.fillMaxSize())
        }
    }
}
