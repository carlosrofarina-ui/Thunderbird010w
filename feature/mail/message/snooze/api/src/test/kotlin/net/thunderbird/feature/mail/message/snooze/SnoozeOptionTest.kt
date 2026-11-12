package net.thunderbird.feature.mail.message.snooze

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDateTime
import org.junit.Test

class SnoozeOptionTest {

    // Thursday
    private val thursdayAfternoon = LocalDateTime.of(2026, 11, 12, 14, 25, 40)

    @Test
    fun `later today should be three hours later`() {
        assertThat(SnoozeOption.LaterToday.resolve(thursdayAfternoon))
            .isEqualTo(LocalDateTime.of(2026, 11, 12, 17, 25))
    }

    @Test
    fun `later today should not be offered in the evening`() {
        assertThat(SnoozeOption.LaterToday.resolve(LocalDateTime.of(2026, 11, 12, 19, 0))).isNull()
    }

    @Test
    fun `tomorrow should be the next day at nine`() {
        assertThat(SnoozeOption.Tomorrow.resolve(thursdayAfternoon))
            .isEqualTo(LocalDateTime.of(2026, 11, 13, 9, 0))
    }

    @Test
    fun `weekend should be the coming Saturday at nine`() {
        assertThat(SnoozeOption.Weekend.resolve(thursdayAfternoon))
            .isEqualTo(LocalDateTime.of(2026, 11, 14, 9, 0))
    }

    @Test
    fun `weekend on a Saturday should be the next Saturday`() {
        assertThat(SnoozeOption.Weekend.resolve(LocalDateTime.of(2026, 11, 14, 8, 0)))
            .isEqualTo(LocalDateTime.of(2026, 11, 21, 9, 0))
    }

    @Test
    fun `next week should be the coming Monday at nine`() {
        assertThat(SnoozeOption.NextWeek.resolve(thursdayAfternoon))
            .isEqualTo(LocalDateTime.of(2026, 11, 16, 9, 0))
    }
}
