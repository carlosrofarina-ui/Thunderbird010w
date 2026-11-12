package com.fsck.k9.ui.snooze

import android.text.format.DateFormat
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.thunderbird.feature.mail.message.snooze.R
import net.thunderbird.feature.mail.message.snooze.SnoozeOption

/**
 * Asks the user until when to snooze, then calls [onPicked] with that time in epoch milliseconds.
 */
object SnoozeDialog {
    private const val DEFAULT_HOUR = 9
    private const val DATE_PICKER_TAG = "snooze_date_picker"
    private const val TIME_PICKER_TAG = "snooze_time_picker"

    fun show(fragment: Fragment, onPicked: (Long) -> Unit) {
        val context = fragment.requireContext()
        val now = LocalDateTime.now()
        val timeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

        val presets = SnoozeOption.entries.mapNotNull { option ->
            option.resolve(now)?.let { time -> option to time }
        }
        val labels = presets.map { (option, time) ->
            context.getString(option.labelRes, time.format(timeFormatter))
        } + context.getString(R.string.message_snooze_option_custom)

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.message_snooze_dialog_title)
            .setItems(labels.toTypedArray()) { _, which ->
                val preset = presets.getOrNull(which)
                if (preset != null) {
                    confirm(fragment, preset.second, onPicked)
                } else {
                    pickDate(fragment, onPicked)
                }
            }
            .show()
    }

    private fun pickDate(fragment: Fragment, onPicked: (Long) -> Unit) {
        val datePicker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.message_snooze_dialog_title)
            .setSelection(MaterialDatePicker.todayInUtcMilliseconds())
            .setCalendarConstraints(
                CalendarConstraints.Builder().setValidator(DateValidatorPointForward.now()).build(),
            )
            .build()
        datePicker.addOnPositiveButtonClickListener { utcMillis ->
            val date = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
            pickTime(fragment, date.atStartOfDay(), onPicked)
        }
        datePicker.show(fragment.childFragmentManager, DATE_PICKER_TAG)
    }

    private fun pickTime(fragment: Fragment, day: LocalDateTime, onPicked: (Long) -> Unit) {
        val is24Hour = DateFormat.is24HourFormat(fragment.requireContext())
        val timePicker = MaterialTimePicker.Builder()
            .setTimeFormat(if (is24Hour) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H)
            .setHour(DEFAULT_HOUR)
            .setMinute(0)
            .setTitleText(R.string.message_snooze_dialog_title)
            .build()
        timePicker.addOnPositiveButtonClickListener {
            confirm(fragment, day.withHour(timePicker.hour).withMinute(timePicker.minute), onPicked)
        }
        timePicker.show(fragment.childFragmentManager, TIME_PICKER_TAG)
    }

    private fun confirm(fragment: Fragment, time: LocalDateTime, onPicked: (Long) -> Unit) {
        val context = fragment.context ?: return
        val untilMillis = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (untilMillis <= System.currentTimeMillis()) {
            Toast.makeText(context, R.string.message_snooze_time_in_past, Toast.LENGTH_SHORT).show()
            return
        }

        val formatted = time.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
        Toast.makeText(context, context.getString(R.string.message_snooze_done, formatted), Toast.LENGTH_SHORT).show()
        onPicked(untilMillis)
    }

    private val SnoozeOption.labelRes: Int
        get() = when (this) {
            SnoozeOption.LaterToday -> R.string.message_snooze_option_later_today
            SnoozeOption.Tomorrow -> R.string.message_snooze_option_tomorrow
            SnoozeOption.Weekend -> R.string.message_snooze_option_weekend
            SnoozeOption.NextWeek -> R.string.message_snooze_option_next_week
        }
}
