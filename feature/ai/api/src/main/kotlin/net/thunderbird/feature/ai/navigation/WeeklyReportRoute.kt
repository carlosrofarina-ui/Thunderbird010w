package net.thunderbird.feature.ai.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

/** The "Your week" screen, opened from the settings, the AssistAI and the weekly notification. */
@Serializable
data object WeeklyReportRoute : Route {
    override val basePath: String = "app://weekly_report"

    override fun route(): String = basePath
}
