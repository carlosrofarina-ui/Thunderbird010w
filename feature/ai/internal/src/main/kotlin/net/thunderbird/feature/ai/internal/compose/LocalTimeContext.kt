package net.thunderbird.feature.ai.internal.compose

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Supplies the date and time of the phone, in the phone's time zone.
 */
internal fun interface LocalDateTimeProvider {
    fun now(): LocalDateTime
}

internal enum class PartOfDay(val englishGreeting: String, val portugueseGreeting: String) {
    Morning(englishGreeting = "Good morning", portugueseGreeting = "Bom dia"),
    Afternoon(englishGreeting = "Good afternoon", portugueseGreeting = "Boa tarde"),
    Evening(englishGreeting = "Good evening", portugueseGreeting = "Boa noite"),
    ;

    companion object {
        private const val MORNING_START_HOUR = 5
        private const val AFTERNOON_START_HOUR = 12
        private const val EVENING_START_HOUR = 18

        /**
         * Morning from 05:00 to 11:59, afternoon from 12:00 to 17:59, evening from 18:00 to 04:59.
         */
        fun of(hour: Int): PartOfDay = when (hour) {
            in MORNING_START_HOUR until AFTERNOON_START_HOUR -> Morning
            in AFTERNOON_START_HOUR until EVENING_START_HOUR -> Afternoon
            else -> Evening
        }
    }
}

/**
 * Describes the phone's current time so the model can open with the right greeting and resolve words like
 * "tomorrow" or "Friday" to real dates.
 */
internal fun describeLocalTime(now: LocalDateTime): String {
    val partOfDay = PartOfDay.of(now.hour)
    val formatted = now.format(DateTimeFormatter.ofPattern("EEEE, yyyy-MM-dd HH:mm", Locale.ENGLISH))
    return "Current local time on the user's phone: $formatted (${partOfDay.name.lowercase()}). " +
        "Greeting for this time: \"${partOfDay.englishGreeting}\" in English, " +
        "\"${partOfDay.portugueseGreeting}\" in Portuguese."
}
