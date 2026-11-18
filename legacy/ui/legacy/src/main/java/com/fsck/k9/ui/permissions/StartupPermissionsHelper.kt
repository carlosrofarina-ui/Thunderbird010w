package com.fsck.k9.ui.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.fsck.k9.ui.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Asks, once per install, for what new-mail notifications need to arrive on time: the notification permission
 * (Android 13+) and running without battery restrictions, which keeps push connected on phones that kill
 * background apps aggressively.
 *
 * Create it in `onCreate` (it registers an activity result launcher) and call [start] when the screen is shown.
 */
class StartupPermissionsHelper(private val activity: AppCompatActivity) {
    private val preferences = activity.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val notificationPermissionLauncher: ActivityResultLauncher<String> =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { askBatteryOptimization() }

    fun start() {
        if (shouldAskNotificationPermission()) {
            preferences.edit { putBoolean(KEY_ASKED_NOTIFICATIONS, true) }
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            askBatteryOptimization()
        }
    }

    private fun shouldAskNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !preferences.getBoolean(KEY_ASKED_NOTIFICATIONS, false) &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
    }

    private fun shouldAskBatteryOptimization(): Boolean {
        val powerManager = activity.getSystemService(PowerManager::class.java)
        return !activity.isFinishing &&
            !activity.isDestroyed &&
            !preferences.getBoolean(KEY_ASKED_BATTERY, false) &&
            powerManager != null &&
            !powerManager.isIgnoringBatteryOptimizations(activity.packageName)
    }

    private fun askBatteryOptimization() {
        if (!shouldAskBatteryOptimization()) return

        preferences.edit { putBoolean(KEY_ASKED_BATTERY, true) }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.startup_battery_title)
            .setMessage(R.string.startup_battery_message)
            .setPositiveButton(R.string.startup_battery_allow) { _, _ -> openBatteryOptimizationRequest() }
            .setNegativeButton(R.string.startup_battery_later, null)
            .show()
    }

    // Email push is a real-time use case; the request is a single system dialog the user can decline.
    @SuppressLint("BatteryLife")
    private fun openBatteryOptimizationRequest() {
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${activity.packageName}"))
        try {
            activity.startActivity(request)
        } catch (expected: ActivityNotFoundException) {
            // Some devices don't offer the direct request; fall back to the battery settings list.
            try {
                activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (ignored: ActivityNotFoundException) {
                // Nothing we can open on this device.
            }
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "mandai_startup_permissions"
        const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"
        const val KEY_ASKED_BATTERY = "asked_battery"
    }
}
