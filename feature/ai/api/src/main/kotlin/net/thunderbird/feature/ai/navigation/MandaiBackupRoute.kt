package net.thunderbird.feature.ai.navigation

import kotlinx.serialization.Serializable
import net.thunderbird.core.ui.navigation.Route

/** Backup and restore of the MandAI settings. */
@Serializable
data object MandaiBackupRoute : Route {
    override val basePath: String = "app://mandai_backup"

    override fun route(): String = basePath
}
