package net.thunderbird.feature.ai.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

@Serializable
data object CopilotRoute : Route {
    override val basePath: String = "app://copilot"

    override fun route(): String = basePath
}
