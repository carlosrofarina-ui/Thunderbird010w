package net.thunderbird.feature.ai.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

/** Screens of the automatic calendar (bills and invoices). */
@Serializable
sealed interface AutoCalendarRoute : Route {
    @Serializable
    data object Settings : AutoCalendarRoute {
        override val basePath: String = "app://auto_calendar_settings"

        override fun route(): String = basePath
    }

    @Serializable
    data object History : AutoCalendarRoute {
        override val basePath: String = "app://auto_calendar_history"

        override fun route(): String = basePath
    }
}
