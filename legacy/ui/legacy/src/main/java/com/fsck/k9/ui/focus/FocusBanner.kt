package com.fsck.k9.ui.focus

import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.fsck.k9.ui.R
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.focus.DoNotDisturb
import net.thunderbird.feature.focus.FocusActions
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.focus.FocusStore

/**
 * Shows "Focus mode until HH:mm" with a "Turn off" button under the toolbar of the message list while focus is
 * active. Does nothing when the `focus_mode` flag is off or the layout has no banner.
 */
class FocusBanner(
    private val featureFlagProvider: FeatureFlagProvider,
    private val store: FocusStore,
    private val controller: FocusController,
    private val actions: FocusActions,
) {
    fun attach(activity: AppCompatActivity) {
        val banner = activity.findViewById<View>(R.id.focus_banner) ?: return
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.FOCUS_MODE).isEnabled()) return
        val text = banner.findViewById<TextView>(R.id.focus_banner_text)
        banner.findViewById<Button>(R.id.focus_banner_off).setOnClickListener {
            activity.lifecycleScope.launch { actions.stop() }
        }

        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                store.state.collectLatest {
                    render(activity, banner, text)
                    // Re-check every minute so the banner disappears when the focus ends while the app is open.
                    while (true) {
                        delay(RECHECK_MILLIS)
                        render(activity, banner, text)
                    }
                }
            }
        }
    }

    private suspend fun render(activity: AppCompatActivity, banner: View, text: TextView) {
        val end = controller.effectiveEndMillis(System.currentTimeMillis())
        if (end == FocusController.NOT_ACTIVE) {
            banner.visibility = View.GONE
            return
        }
        val base = if (end == null) {
            activity.getString(R.string.focus_indicator_manual)
        } else {
            activity.getString(
                R.string.focus_indicator_until,
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(end)),
            )
        }
        text.text = if (DoNotDisturb.isOn(activity)) {
            base + " · " + activity.getString(R.string.focus_indicator_dnd)
        } else {
            base
        }
        banner.visibility = View.VISIBLE
    }

    private companion object {
        const val RECHECK_MILLIS = 60_000L
    }
}
