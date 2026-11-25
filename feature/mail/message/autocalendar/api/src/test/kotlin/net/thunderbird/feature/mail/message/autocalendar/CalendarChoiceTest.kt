package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class CalendarChoiceTest {

    private fun calendar(id: Long, type: String = "com.google", primary: Boolean = false) = WritableCalendar(
        id = id,
        displayName = "Agenda $id",
        accountName = "user@example.com",
        accountType = type,
        isPrimary = primary,
    )

    @Test
    fun `should return null without calendars`() {
        assertThat(CalendarChoice.suggestDefault(emptyList())).isNull()
    }

    @Test
    fun `should prefer the primary Google calendar`() {
        val result = CalendarChoice.suggestDefault(
            listOf(
                calendar(1, type = "com.local", primary = true),
                calendar(2, primary = false),
                calendar(3, primary = true),
            ),
        )

        assertThat(result?.id).isEqualTo(3L)
    }

    @Test
    fun `should prefer any Google calendar over a primary calendar of another kind`() {
        val result = CalendarChoice.suggestDefault(
            listOf(calendar(1, type = "com.local", primary = true), calendar(2)),
        )

        assertThat(result?.id).isEqualTo(2L)
    }

    @Test
    fun `should fall back to the first calendar by id`() {
        val result = CalendarChoice.suggestDefault(
            listOf(calendar(7, type = "com.local"), calendar(5, type = "com.local")),
        )

        assertThat(result?.id).isEqualTo(5L)
    }
}
