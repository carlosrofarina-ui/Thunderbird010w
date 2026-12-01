package net.thunderbird.feature.mail.message.subscription.internal

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.mail.message.subscription.navigation.SubscriptionsNavigation
import net.thunderbird.feature.mail.message.subscription.navigation.SubscriptionsRoute

internal class DefaultSubscriptionsNavigation : SubscriptionsNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (SubscriptionsRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<SubscriptionsRoute>(basePath = SubscriptionsRoute.basePath) {
            SubscriptionsScreen(
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
