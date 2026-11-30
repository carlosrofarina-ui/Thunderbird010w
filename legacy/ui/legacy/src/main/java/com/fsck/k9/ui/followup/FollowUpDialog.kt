package com.fsck.k9.ui.followup

import android.content.Context
import android.widget.Toast
import androidx.fragment.app.FragmentManager
import com.fsck.k9.ui.snooze.ScheduleTimeDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.thunderbird.feature.mail.message.followup.FollowUpPolicy
import net.thunderbird.feature.mail.message.followup.R

/**
 * Asks after how long to be reminded if nobody replies (1, 3 or 7 days, or a date and time), then calls `onPicked`
 * with that time in epoch milliseconds.
 */
object FollowUpDialog {

    @JvmStatic
    fun show(context: Context, fragmentManager: FragmentManager, onPicked: (Long) -> Unit) {
        val presetLabels = FollowUpPolicy.PRESET_DAYS.map { context.getString(it.labelRes()) }
        val labels = presetLabels + context.getString(R.string.message_followup_option_custom)

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.message_followup_dialog_title)
            .setItems(labels.toTypedArray()) { _, which ->
                val days = FollowUpPolicy.PRESET_DAYS.getOrNull(which)
                if (days != null) {
                    val dueMillis = FollowUpPolicy.dueAfterDays(System.currentTimeMillis(), days)
                    confirm(context, dueMillis)
                    onPicked(dueMillis)
                } else {
                    ScheduleTimeDialog.showCustom(
                        context = context,
                        fragmentManager = fragmentManager,
                        titleRes = R.string.message_followup_dialog_title,
                        doneRes = R.string.message_followup_done,
                        onPicked = onPicked,
                    )
                }
            }
            .show()
    }

    private fun confirm(context: Context, dueMillis: Long) {
        val formatted = Instant.ofEpochMilli(dueMillis)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
        val text = context.getString(R.string.message_followup_done, formatted)
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    private fun Int.labelRes(): Int = when (this) {
        FollowUpPolicy.PRESET_DAYS[0] -> R.string.message_followup_option_1_day
        FollowUpPolicy.PRESET_DAYS[1] -> R.string.message_followup_option_3_days
        else -> R.string.message_followup_option_7_days
    }
}
