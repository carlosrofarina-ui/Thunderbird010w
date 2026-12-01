package net.thunderbird.feature.ai.internal.telegram

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.telegram.TelegramAlertType
import org.junit.Test

class DefaultTelegramStateStoreTest {

    private val configStore = FakeTelegramStateConfigStore()
    private val testSubject = DefaultTelegramStateStore(configStore = configStore)

    @Test
    fun `should persist the last update id`() = runTest {
        // Act
        testSubject.setLastUpdateId(12L)

        // Assert
        assertThat(testSubject.lastUpdateId()).isEqualTo(12L)
    }

    @Test
    fun `should keep the mapping of a telegram message`() = runTest {
        // Act
        testSubject.saveTarget(42L, TelegramForwardTarget("message-key", TelegramAlertType.FollowUp))

        // Assert
        assertThat(testSubject.target(42L)).isEqualTo(
            TelegramForwardTarget("message-key", TelegramAlertType.FollowUp),
        )
    }

    @Test
    fun `should mark a key only once`() = runTest {
        // Act
        val first = testSubject.markForwarded("important|key")
        val second = testSubject.markForwarded("important|key")

        // Assert
        assertThat(first).isTrue()
        assertThat(second).isFalse()
        assertThat(testSubject.isForwarded("important|key")).isTrue()
    }

    @Test
    fun `should ignore a corrupted state`() = runTest {
        // Arrange
        configStore.update { TelegramStateConfig(targetsJson = "not json", forwardedKeysJson = "not json") }

        // Assert
        assertThat(testSubject.target(42L)).isNull()
        assertThat(testSubject.isForwarded("key")).isFalse()
    }
}

private class FakeTelegramStateConfigStore(
    initial: TelegramStateConfig = TelegramStateConfig(),
) : TelegramStateConfigStore {
    private val state = MutableStateFlow(initial)

    override val config: Flow<TelegramStateConfig> = state

    override suspend fun update(transform: (TelegramStateConfig?) -> TelegramStateConfig) {
        state.value = transform(state.value)
    }

    override suspend fun clear() {
        state.value = TelegramStateConfig()
    }
}
