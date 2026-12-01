package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import org.junit.Test

class TaskScanPlanTest {

    @Test
    fun `should schedule while the feature is available and the setting is on`() {
        val decision = TaskScanPlan.scheduleFor(featureAvailable = true, settings = TaskSettings(enabled = true))

        assertThat(decision).isInstanceOf(ScheduleDecision.Schedule::class)
        assertThat((decision as ScheduleDecision.Schedule).intervalMinutes)
            .isEqualTo(TaskScanPlan.INTERVAL_MINUTES)
    }

    @Test
    fun `should cancel when the setting is off`() {
        val decision = TaskScanPlan.scheduleFor(featureAvailable = true, settings = TaskSettings(enabled = false))

        assertThat(decision).isEqualTo(ScheduleDecision.Cancel)
    }

    @Test
    fun `should cancel when the feature is unavailable`() {
        val decision = TaskScanPlan.scheduleFor(featureAvailable = false, settings = TaskSettings(enabled = true))

        assertThat(decision).isEqualTo(ScheduleDecision.Cancel)
    }
}
