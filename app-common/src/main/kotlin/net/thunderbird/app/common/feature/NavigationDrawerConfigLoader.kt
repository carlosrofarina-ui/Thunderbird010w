package net.thunderbird.app.common.feature

import com.fsck.k9.preferences.DrawerConfigManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.navigation.drawer.api.NavigationDrawerExternalContract

internal class NavigationDrawerConfigLoader(
    private val drawerConfigManager: DrawerConfigManager,
    private val featureFlagProvider: FeatureFlagProvider,
) : NavigationDrawerExternalContract.DrawerConfigLoader {
    override fun loadDrawerConfigFlow(): Flow<NavigationDrawerExternalContract.DrawerConfig> {
        return drawerConfigManager.getConfigFlow().map { config ->
            config.copy(
                polishFolders = featureFlagProvider.provide(GeneratedFeatureFlagKey.DRAWER_POLISH).isEnabled(),
            )
        }
    }
}
