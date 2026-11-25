package net.thunderbird.feature.mail.message.autocalendar.internal

import android.content.Context
import android.content.pm.PackageManager
import net.thunderbird.feature.mail.message.autocalendar.CalendarPermission

internal class AndroidCalendarPermission(
    private val context: Context,
) : CalendarPermission {

    override fun isGranted(): Boolean = CalendarPermission.REQUIRED.all { permission ->
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }
}
