package net.thunderbird.feature.mail.message.subscription.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

/** Mailing-list senders and bulk unsubscription. */
@Serializable
data object SubscriptionsRoute : Route {
    override val basePath: String = "app://subscriptions"

    override fun route(): String = basePath
}
