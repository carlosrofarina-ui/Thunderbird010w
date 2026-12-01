package net.thunderbird.feature.widget.mandai

import java.time.LocalDate
import java.time.LocalTime

internal enum class Greeting {
    Morning,
    Afternoon,
    Evening,
    ;

    companion object {
        private const val MORNING_START_HOUR = 5
        private const val MORNING_END_HOUR = 11
        private const val AFTERNOON_START_HOUR = 12
        private const val AFTERNOON_END_HOUR = 17

        fun of(hour: Int): Greeting = when (hour) {
            in MORNING_START_HOUR..MORNING_END_HOUR -> Morning
            in AFTERNOON_START_HOUR..AFTERNOON_END_HOUR -> Afternoon
            else -> Evening
        }
    }
}

internal data class WidgetMeeting(
    val title: String,
    val startTime: LocalTime,
    val eventId: Long?,
)

internal data class WidgetTask(
    val id: String,
    val messageId: String,
    val description: String,
    val dueDate: LocalDate?,
)

internal data class MandaiWidgetSnapshot(
    val importantUnread: Int,
    val importantUnreadCapped: Boolean,
    val meetings: List<WidgetMeeting>,
    val tasks: List<WidgetTask>,
    val hasBriefingLine: Boolean,
)
