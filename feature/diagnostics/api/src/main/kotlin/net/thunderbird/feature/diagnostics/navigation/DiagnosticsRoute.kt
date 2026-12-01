package net.thunderbird.feature.diagnostics.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

@Serializable
data object DiagnosticsRoute : Route {
    override val basePath: String = "app://diagnostics"

    override fun route(): String = basePath
}
