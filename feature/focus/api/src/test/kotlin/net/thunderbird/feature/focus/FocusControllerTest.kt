package net.thunderbird.feature.focus

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest

private class FakeFocusStore(initial: FocusState = FocusState()) : FocusStore {
    private val flow = MutableStateFlow(initial)
    override val state: StateFlow<FocusState> get() = flow
    override suspend fun get(): FocusState = flow.value
    override suspend fun update(transform: (FocusState) -> FocusState) {
        flow.value = transform(flow.value)
    }
}

class FocusControllerTest {

    private val zone = ZoneId.of("America/Sao_Paulo")
    private val now = ZonedDateTime.of(2026, 12, 4, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val store = FakeFocusStore()
    private val controller = FocusController(store, zone)

    private fun held(id: String, urgent: Boolean = false) =
        HeldMessage("acc", id, "a@b.com", receivedAtMillis = now, urgent = urgent)

    @Test
    fun `should be active until the chosen end and not after`() = runTest {
        controller.start(FocusDuration.Hour1, now)

        assertThat(controller.isActive(now + TimeUnit.MINUTES.toMillis(59))).isTrue()
        assertThat(controller.isActive(now + TimeUnit.HOURS.toMillis(1))).isFalse()
    }

    @Test
    fun `should stay active until turned off when there is no end`() = runTest {
        controller.start(FocusDuration.UntilOff, now)

        assertThat(controller.isActive(now + TimeUnit.DAYS.toMillis(30))).isTrue()
    }

    @Test
    fun `stop should return the summary and clear held messages`() = runTest {
        controller.start(FocusDuration.UntilOff, now)
        controller.addHeld(held("1"))
        controller.addHeld(held("2", urgent = true))
        controller.markUrgent("acc", "1")

        val summary = controller.stop(now + 1)

        assertThat(summary).isEqualTo(FocusExitSummary(total = 2, urgent = 2))
        assertThat(store.get().held.size).isEqualTo(0)
        assertThat(controller.isActive(now + 1)).isFalse()
    }

    @Test
    fun `should not summarize a message that was read meanwhile`() = runTest {
        controller.start(FocusDuration.UntilOff, now)
        controller.addHeld(held("1"))
        controller.addHeld(held("2"))
        controller.removeHeld("acc", "1")

        assertThat(controller.stop(now + 1)).isEqualTo(FocusExitSummary(total = 1, urgent = 0))
    }

    @Test
    fun `stop without held messages should return no summary`() = runTest {
        controller.start(FocusDuration.UntilOff, now)

        assertThat(controller.stop(now + 1)).isNull()
    }

    @Test
    fun `should collect the summary lazily after the focus expired`() = runTest {
        controller.start(FocusDuration.Min30, now)
        controller.addHeld(held("1"))

        assertThat(controller.collectExitIfEnded(now + 1)).isNull()
        assertThat(controller.collectExitIfEnded(now + TimeUnit.MINUTES.toMillis(31)))
            .isEqualTo(FocusExitSummary(total = 1, urgent = 0))
        assertThat(controller.collectExitIfEnded(now + TimeUnit.MINUTES.toMillis(32))).isNull()
    }

    @Test
    fun `should keep at most 500 held messages dropping the oldest`() = runTest {
        controller.start(FocusDuration.UntilOff, now)
        repeat(FocusController.MAX_HELD + 5) { controller.addHeld(held("m$it")) }

        val ids = store.get().held.map { it.messageId }
        assertThat(ids.size).isEqualTo(FocusController.MAX_HELD)
        assertThat(ids.first()).isEqualTo("m5")
    }

    @Test
    fun `schedule should activate focus and manual stop should suppress the rest of the block`() = runTest {
        store.update { it.copy(schedule = FocusSchedule.Default.copy(enabled = true)) }

        assertThat(controller.isActive(now)).isTrue()

        controller.stop(now)

        assertThat(controller.isActive(now + 1)).isFalse()
        // The next block (Monday 9h) is active again.
        val monday = ZonedDateTime.of(2026, 12, 7, 9, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertThat(controller.isActive(monday)).isTrue()
    }

    @Test
    fun `manual focus should win over a schedule that is outside its block`() = runTest {
        store.update { it.copy(schedule = FocusSchedule.Default.copy(enabled = true)) }
        val sevenPm = ZonedDateTime.of(2026, 12, 4, 19, 0, 0, 0, zone).toInstant().toEpochMilli()

        controller.start(FocusDuration.Hour1, sevenPm)

        assertThat(controller.isActive(sevenPm + 1)).isTrue()
    }

    @Test
    fun `should return the effective end of the focus`() = runTest {
        controller.start(FocusDuration.Hour2, now)

        assertThat(controller.effectiveEndMillis(now)).isEqualTo(now + TimeUnit.HOURS.toMillis(2))
    }
}
