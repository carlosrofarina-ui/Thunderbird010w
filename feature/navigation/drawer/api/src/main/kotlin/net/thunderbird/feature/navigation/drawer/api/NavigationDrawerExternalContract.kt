package net.thunderbird.feature.navigation.drawer.api

import kotlinx.coroutines.flow.Flow

interface NavigationDrawerExternalContract {

    data class DrawerConfig(
        val showUnifiedFolders: Boolean,
        val showStarredCount: Boolean,
        val expandAllFolder: Boolean,
        /** Fork MandAI: localized names, icons and a fixed order for special folders (flag `drawer_polish`). */
        val polishFolders: Boolean = false,
    )

    fun interface DrawerConfigLoader {
        fun loadDrawerConfigFlow(): Flow<DrawerConfig>
    }

    fun interface DrawerConfigWriter {
        fun writeDrawerConfig(drawerConfig: DrawerConfig)
    }
}
