package net.thunderbird.feature.ai.internal.backup

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.time.DayOfWeek
import java.time.LocalTime
import kotlin.test.Test
import net.thunderbird.feature.focus.FocusDuration
import net.thunderbird.feature.focus.FocusSchedule
import net.thunderbird.feature.focus.FocusState
import net.thunderbird.feature.focus.HeldMessage

class FocusBackupMapperTest {

    private val configured = FocusState(
        vips = setOf("boss@x.com"),
        schedule = FocusSchedule(true, setOf(DayOfWeek.TUESDAY), LocalTime.of(8, 30), LocalTime.of(10, 0)),
        lastDuration = FocusDuration.Hour2,
    )

    @Test
    fun `should round trip vips, schedule and last duration`() {
        val restored = configured.toBackup().applyTo(FocusState())

        assertThat(restored).isEqualTo(configured)
    }

    @Test
    fun `should keep the active session and held messages of the current state`() {
        val current = FocusState(
            manualStartedAtMillis = 5L,
            manualEndsAtMillis = 9L,
            held = listOf(HeldMessage("acc", "m", "a@b.com", 1L)),
        )

        val restored = configured.toBackup().applyTo(current)

        assertThat(restored).isNotNull()
        assertThat(restored!!.manualStartedAtMillis).isEqualTo(5L)
        assertThat(restored.held.size).isEqualTo(1)
    }

    @Test
    fun `should refuse invalid values`() {
        assertThat(configured.toBackup().copy(scheduleDays = listOf(9)).applyTo(FocusState())).isNull()
        assertThat(configured.toBackup().copy(lastDuration = "Forever").applyTo(FocusState())).isNull()
        assertThat(configured.toBackup().copy(scheduleStartMinute = 24 * 60).applyTo(FocusState())).isNull()
        assertThat(configured.toBackup().copy(scheduleEndMinute = -1).applyTo(FocusState())).isNull()
    }

    @Test
    fun `should read a backup written without the focus fields as defaults`() {
        val serializer = MandaiBackupSerializer()
        val payload = serializer.decodePayload(
            """{"ai":{"enabled":false,"threadSummaryEnabled":false,"quickRepliesEnabled":false,""" +
                """"baseUrl":"","model":"","telegramEnabled":false}}""",
        )

        assertThat(payload.focus).isNull()
    }
}
