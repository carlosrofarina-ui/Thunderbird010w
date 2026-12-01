package net.thunderbird.feature.diagnostics.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsScreen
import net.thunderbird.feature.diagnostics.navigation.DiagnosticsNavigation
import net.thunderbird.feature.diagnostics.navigation.DiagnosticsRoute

internal class DefaultDiagnosticsNavigation : DiagnosticsNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (DiagnosticsRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<DiagnosticsRoute>(basePath = DiagnosticsRoute.basePath) {
            DiagnosticsScreen(onBack = onBack, modifier = Modifier.fillMaxSize())
        }
    }
}
