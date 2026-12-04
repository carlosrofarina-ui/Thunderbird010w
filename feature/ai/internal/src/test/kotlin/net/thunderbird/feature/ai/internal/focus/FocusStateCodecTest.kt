package net.thunderbird.feature.ai.internal.focus

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.time.DayOfWeek
import java.time.LocalTime
import kotlin.test.Test
import net.thunderbird.feature.focus.FocusDuration
import net.thunderbird.feature.focus.FocusSchedule
import net.thunderbird.feature.focus.FocusState
import net.thunderbird.feature.focus.HeldMessage

class FocusStateCodecTest {

    @Test
    fun `should round trip the whole state`() {
        val state = FocusState(
            manualStartedAtMillis = 10L,
            manualEndsAtMillis = 20L,
            scheduleSuppressedUntilMillis = 30L,
            vips = setOf("boss@x.com"),
            schedule = FocusSchedule(true, setOf(DayOfWeek.MONDAY), LocalTime.of(8, 30), LocalTime.of(17, 0)),
            held = listOf(HeldMessage("acc", "m1", "a@b.com", 5L, urgent = true)),
            lastDuration = FocusDuration.Hour2,
        )

        assertThat(FocusStateCodec.decode(FocusStateCodec.encode(state))).isEqualTo(state)
    }

    @Test
    fun `should fall back to the default state on empty or broken data`() {
        assertThat(FocusStateCodec.decode("")).isEqualTo(FocusState())
        assertThat(FocusStateCodec.decode("{not json")).isEqualTo(FocusState())
    }
}
