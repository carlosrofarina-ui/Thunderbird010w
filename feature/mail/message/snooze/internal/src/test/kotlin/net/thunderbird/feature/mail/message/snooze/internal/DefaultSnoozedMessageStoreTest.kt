package net.thunderbird.feature.mail.message.snooze.internal

import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import org.junit.Test

class DefaultSnoozedMessageStoreTest {

    private val backend = TestConfigBackend()
    private val testSubject = DefaultSnoozedMessageStore(
        configStore = DefaultSnoozedMessageConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
    )

    @Test
    fun `should have nothing snoozed at first`() {
        assertThat(testSubject.getSnoozedKeys(nowMillis = 0)).isEmpty()
    }

    @Test
    fun `should return messages snoozed until a later time`() = runTest {
        // Act
        testSubject.snooze("#:a:b:c", untilMillis = 2_000)
        testSubject.snooze("#:a:b:d", untilMillis = 3_000)

        // Assert
        assertThat(testSubject.getSnoozedKeys(nowMillis = 1_000)).containsExactlyInAnyOrder("#:a:b:c", "#:a:b:d")
    }

    @Test
    fun `should stop returning a message once its time has passed`() = runTest {
        // Arrange
        testSubject.snooze("#:a:b:c", untilMillis = 2_000)
        testSubject.snooze("#:a:b:d", untilMillis = 3_000)

        // Act
        val result = testSubject.getSnoozedKeys(nowMillis = 2_500)

        // Assert
        assertThat(result).containsExactlyInAnyOrder("#:a:b:d")
    }

    @Test
    fun `should forget a message when it is unsnoozed`() = runTest {
        // Arrange
        testSubject.snooze("#:a:b:c", untilMillis = 2_000)

        // Act
        testSubject.unsnooze("#:a:b:c")

        // Assert
        assertThat(testSubject.getSnoozedKeys(nowMillis = 0)).isEmpty()
    }
}
