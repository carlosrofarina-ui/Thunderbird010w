package net.thunderbird.feature.ai.internal.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.ai.internal.backup.MandaiBackupScreen
import net.thunderbird.feature.ai.navigation.MandaiBackupNavigation
import net.thunderbird.feature.ai.navigation.MandaiBackupRoute

internal class DefaultMandaiBackupNavigation : MandaiBackupNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (MandaiBackupRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<MandaiBackupRoute>(basePath = MandaiBackupRoute.basePath) {
            MandaiBackupScreen(
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
