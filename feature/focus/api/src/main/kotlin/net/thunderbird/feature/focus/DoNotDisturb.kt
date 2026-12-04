package net.thunderbird.feature.focus

import android.app.NotificationManager
import android.content.Context

/** Reads the system Do Not Disturb state. It never changes it and needs no special permission. */
object DoNotDisturb {
    fun isOn(context: Context): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return manager.currentInterruptionFilter.let {
            it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }
    }
}
