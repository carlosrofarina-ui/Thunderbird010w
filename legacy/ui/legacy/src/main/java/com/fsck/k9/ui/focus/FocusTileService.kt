package com.fsck.k9.ui.focus

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.fsck.k9.ui.R
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.focus.FocusActions
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.focus.FocusStore
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Quick Settings tile for the focus mode. A tap turns focus on with the last chosen duration, or off when it is on.
 * The tile is unavailable while the `focus_mode` flag is off.
 */
@RequiresApi(Build.VERSION_CODES.N)
class FocusTileService : TileService(), KoinComponent {
    private val controller: FocusController by inject()
    private val store: FocusStore by inject()
    private val actions: FocusActions by inject()
    private val featureFlagProvider: FeatureFlagProvider by inject()
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        refresh()
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (!isEnabled()) return
        scope?.launch {
            val now = System.currentTimeMillis()
            if (controller.isActive(now)) actions.stop() else actions.start(store.get().lastDuration)
            refresh()
        }
    }

    private fun refresh() {
        scope?.launch {
            val tile = qsTile ?: return@launch
            tile.label = getString(R.string.focus_tile_label)
            if (!isEnabled()) {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.updateTile()
                return@launch
            }
            val end = controller.effectiveEndMillis(System.currentTimeMillis())
            val active = end != FocusController.NOT_ACTIVE
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = when {
                    !active -> getString(R.string.focus_tile_subtitle_off)
                    end == null -> getString(R.string.focus_tile_subtitle_manual)
                    else -> getString(
                        R.string.focus_tile_subtitle_until,
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(end)),
                    )
                }
            }
            tile.updateTile()
        }
    }

    private fun isEnabled(): Boolean = featureFlagProvider.provide(GeneratedFeatureFlagKey.FOCUS_MODE).isEnabled()
}
