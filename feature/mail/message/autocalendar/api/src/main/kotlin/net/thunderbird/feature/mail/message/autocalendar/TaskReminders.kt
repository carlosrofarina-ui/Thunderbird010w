package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

/** Pure rules for the task reminders. */
object TaskReminders {
    const val REMIND_WITHIN_DAYS = 1L

    /**
     * Open tasks that fall due today or tomorrow in the device time zone and were not warned about for this due date.
     * Overdue tasks are left alone, so a warning never turns into a repeated alarm.
     */
    fun dueForReminder(tasks: List<EmailTask>, today: LocalDate): List<EmailTask> = tasks
        .filter { task ->
            task.status == EmailTaskStatus.Open &&
                task.dueDate != null &&
                !task.dueDate.isBefore(today) &&
                !task.dueDate.isAfter(today.plusDays(REMIND_WITHIN_DAYS)) &&
                task.notifiedForDueDate != task.dueDate
        }
        .sortedWith(compareBy { it.dueDate })
}
