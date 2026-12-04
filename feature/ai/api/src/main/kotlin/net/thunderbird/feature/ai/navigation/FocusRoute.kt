package net.thunderbird.feature.ai.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

/** The focus mode screen: start, schedule and VIP list. */
@Serializable
data object FocusRoute : Route {
    override val basePath: String = "app://focus_mode"

    override fun route(): String = basePath
}
