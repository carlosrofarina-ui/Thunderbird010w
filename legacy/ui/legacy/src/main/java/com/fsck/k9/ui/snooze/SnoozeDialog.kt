package com.fsck.k9.ui.snooze

import android.content.Context
import android.text.format.DateFormat
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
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
    fun show(fragment: Fragment, onPicked: (Long) -> Unit) {
        ScheduleTimeDialog.show(
            context = fragment.requireContext(),
            fragmentManager = fragment.childFragmentManager,
            titleRes = R.string.message_snooze_dialog_title,
            doneRes = R.string.message_snooze_done,
            onPicked = onPicked,
        )
    }
}

/**
 * Lets the user pick a future time from the snooze presets or a date and time picker, then calls `onPicked` with it
 * in epoch milliseconds. [doneRes] is shown as confirmation and receives the formatted time.
 */
object ScheduleTimeDialog {
    private const val DEFAULT_HOUR = 9
    private const val DATE_PICKER_TAG = "schedule_date_picker"
    private const val TIME_PICKER_TAG = "schedule_time_picker"

    @JvmStatic
    fun show(
        context: Context,
        fragmentManager: FragmentManager,
        @StringRes titleRes: Int,
        @StringRes doneRes: Int,
        onPicked: (Long) -> Unit,
    ) {
        val request = Request(context, fragmentManager, titleRes, doneRes, onPicked)
        val now = LocalDateTime.now()
        val timeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

        val presets = SnoozeOption.entries.mapNotNull { option ->
            option.resolve(now)?.let { time -> option to time }
        }
        val labels = presets.map { (option, time) ->
            context.getString(option.labelRes, time.format(timeFormatter))
        } + context.getString(R.string.message_snooze_option_custom)

        MaterialAlertDialogBuilder(context)
            .setTitle(titleRes)
            .setItems(labels.toTypedArray()) { _, which ->
                val preset = presets.getOrNull(which)
                if (preset != null) {
                    confirm(request, preset.second)
                } else {
                    pickDate(request)
                }
            }
            .show()
    }

    /**
     * Skips the presets and goes straight to the date and time pickers.
     */
    @JvmStatic
    fun showCustom(
        context: Context,
        fragmentManager: FragmentManager,
        @StringRes titleRes: Int,
        @StringRes doneRes: Int,
        onPicked: (Long) -> Unit,
    ) {
        pickDate(Request(context, fragmentManager, titleRes, doneRes, onPicked))
    }

    private class Request(
        val context: Context,
        val fragmentManager: FragmentManager,
        @StringRes val titleRes: Int,
        @StringRes val doneRes: Int,
        val onPicked: (Long) -> Unit,
    )

    private fun pickDate(request: Request) {
        val datePicker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(request.titleRes)
            .setSelection(MaterialDatePicker.todayInUtcMilliseconds())
            .setCalendarConstraints(
                CalendarConstraints.Builder().setValidator(DateValidatorPointForward.now()).build(),
            )
            .build()
        datePicker.addOnPositiveButtonClickListener { utcMillis ->
            val date = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
            pickTime(request, date.atStartOfDay())
        }
        datePicker.show(request.fragmentManager, DATE_PICKER_TAG)
    }

    private fun pickTime(request: Request, day: LocalDateTime) {
        val is24Hour = DateFormat.is24HourFormat(request.context)
        val timePicker = MaterialTimePicker.Builder()
            .setTimeFormat(if (is24Hour) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H)
            .setHour(DEFAULT_HOUR)
            .setMinute(0)
            .setTitleText(request.titleRes)
            .build()
        timePicker.addOnPositiveButtonClickListener {
            confirm(request, day.withHour(timePicker.hour).withMinute(timePicker.minute))
        }
        timePicker.show(request.fragmentManager, TIME_PICKER_TAG)
    }

    private fun confirm(request: Request, time: LocalDateTime) {
        val context = request.context
        val untilMillis = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (untilMillis <= System.currentTimeMillis()) {
            Toast.makeText(context, R.string.message_snooze_time_in_past, Toast.LENGTH_SHORT).show()
            return
        }

        val formatted = time.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
        Toast.makeText(context, context.getString(request.doneRes, formatted), Toast.LENGTH_LONG).show()
        request.onPicked(untilMillis)
    }

    private val SnoozeOption.labelRes: Int
        get() = when (this) {
            SnoozeOption.LaterToday -> R.string.message_snooze_option_later_today
            SnoozeOption.Tomorrow -> R.string.message_snooze_option_tomorrow
            SnoozeOption.Weekend -> R.string.message_snooze_option_weekend
            SnoozeOption.NextWeek -> R.string.message_snooze_option_next_week
        }
}
