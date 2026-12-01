package net.thunderbird.feature.mail.message.signature.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

/** Named signatures, defaults and recipient-domain rules of every account. */
@Serializable
data object SignatureSettingsRoute : Route {
    override val basePath: String = "app://signatures"

    override fun route(): String = basePath
}
