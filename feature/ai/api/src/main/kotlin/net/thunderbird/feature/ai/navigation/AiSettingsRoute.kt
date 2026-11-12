package net.thunderbird.feature.ai.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

@Serializable
data object AiSettingsRoute : Route {
    override val basePath: String = "app://ai_settings"

    override fun route(): String = basePath
}
