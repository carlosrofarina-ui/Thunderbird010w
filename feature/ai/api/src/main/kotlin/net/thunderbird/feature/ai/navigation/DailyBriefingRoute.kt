package net.thunderbird.feature.ai.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

/** The screen opened by the daily briefing notification. */
@Serializable
data object DailyBriefingRoute : Route {
    override val basePath: String = "app://daily_briefing"

    override fun route(): String = basePath
}
