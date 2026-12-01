package net.thunderbird.feature.mail.message.signature.internal

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import net.thunderbird.core.ui.navigation.deepLinkComposable
import net.thunderbird.feature.mail.message.signature.navigation.SignatureSettingsNavigation
import net.thunderbird.feature.mail.message.signature.navigation.SignatureSettingsRoute

internal class DefaultSignatureSettingsNavigation : SignatureSettingsNavigation {
    override fun registerRoutes(
        navGraphBuilder: NavGraphBuilder,
        onBack: () -> Unit,
        onFinish: (SignatureSettingsRoute) -> Unit,
    ) = with(navGraphBuilder) {
        deepLinkComposable<SignatureSettingsRoute>(basePath = SignatureSettingsRoute.basePath) {
            SignatureSettingsScreen(
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
