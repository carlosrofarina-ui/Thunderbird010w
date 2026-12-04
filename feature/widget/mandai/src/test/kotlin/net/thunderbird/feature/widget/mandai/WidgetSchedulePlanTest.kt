package net.thunderbird.feature.widget.mandai

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.Test

class WidgetSchedulePlanTest {

    @Test
    fun `should schedule when the flag is on and a widget exists`() {
        assertThat(WidgetSchedulePlan.shouldSchedule(flagEnabled = true, instanceCount = 1)).isTrue()
    }

    @Test
    fun `should not schedule without any widget on the home screen`() {
        assertThat(WidgetSchedulePlan.shouldSchedule(flagEnabled = true, instanceCount = 0)).isFalse()
    }

    @Test
    fun `should not schedule when the flag is off even with widgets`() {
        assertThat(WidgetSchedulePlan.shouldSchedule(flagEnabled = false, instanceCount = 2)).isFalse()
    }
}
